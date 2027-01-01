package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Decor;
import az.gilavar.core.Content.Garment;
import az.gilavar.core.Content.Need;
import az.gilavar.core.Content.Perk;
import az.gilavar.core.Content.Project;
import az.gilavar.core.Content.Sketch;
import az.gilavar.core.Content.Upgrade;
import az.gilavar.core.Content.Way;

import java.util.ArrayList;
import java.util.List;

/** Выручка и уровни, покупки для лавки и города, эскизы Сафии, письма, страховка от тупика. */
public final class Progress extends Part {
    Progress(Game game) { super(game); }

    /** Опыт до следующего уровня: сколько дней уровень должен длиться, умноженное на доход на нем. */
    public double xpToNext() { return xpToNext(state.level); }

    double xpToNext(int level) {
        return Math.max(20, Math.round(XP * content.income(level) * (NEED_BASE + NEED_LEVEL * level + NEED_LATE * StrictMath.pow(level / NEED_LATE_FROM, 3))));
    }

    /** Выручка: доля сразу уходит хозяйке, за новый уровень подарок. */
    void gain(double coins, double xp) {
        double own = coins * state.pay;
        state.coins += coins - own;
        state.purse += own;
        state.book.sales += coins;
        state.book.draw += own;
        state.total.earned += coins;
        state.xp += xp;
        while (state.xp >= xpToNext()) {
            state.xp -= xpToNext();
            state.level++;
            state.eventAt = state.now;
            double gift = Math.round(game.catalog.newestPrice() * LEVEL_GIFT);
            state.coins += gift;
            game.listener.onLevelUp(state.level, gift);
        }
    }

    private boolean spend(double cost) {
        if (state.coins < cost) return false;
        state.coins -= cost;
        state.book.upgrades += cost;
        return true;
    }

    // ---- лавка

    /** Следующая ступень улучшения. */
    public static final class Offer {
        public final Upgrade upgrade;
        /** Сколько уже куплено. */
        public final int have;
        /** С какого уровня и за сколько. */
        public final int level;
        public final double cost;
        public final boolean unlocked;
        Offer(Upgrade upgrade, int have, boolean unlocked) { this.upgrade = upgrade; this.have = have; this.level = upgrade.levels[have]; this.cost = upgrade.costs[have]; this.unlocked = unlocked; }
    }

    /** null, если улучшать больше некуда. */
    public Offer offer(String upgrade) {
        Upgrade u = content.upgrades.get(upgrade);
        int have = state.upgrade(upgrade);
        return have >= u.max ? null : new Offer(u, have, state.level >= u.levels[have]);
    }

    public boolean upgrade(String id) {
        Offer o = offer(id);
        if (o == null || !o.unlocked || !spend(o.cost)) return false;
        state.upgrades.put(id, o.have + 1);
        if (id.equals("rack")) state.racks.add(null);
        return true;
    }

    /** Купить украшение или поставить уже купленное. */
    public boolean decorate(String id) {
        Decor d = content.decor(id);
        if (d == null) return false;
        if (!state.decor.containsKey(id)) {
            if (state.level < d.level || !spend(d.cost)) return false;
            state.decor.put(id, 1);
        }
        state.decorInUse.put(d.slot, id);
        return true;
    }

    /** Сколько лент стоит следующая ступень умения; 0, если дальше некуда. */
    public int perkCost(String id) {
        Perk p = content.perk(id);
        int have = state.perk(id);
        return have >= p.max ? 0 : p.costs[have];
    }

    public boolean buyPerk(String id) {
        int cost = perkCost(id);
        if (cost == 0 || state.ribbons < cost) return false;
        state.ribbons -= cost;
        state.perks.merge(id, 1, Integer::sum);
        return true;
    }

    // ---- город

    public boolean buildProject(String id) {
        Project p = content.project(id);
        if (p == null || state.projects.containsKey(id) || state.level < p.level || !spend(p.cost)) return false;
        state.ribbons += p.ribbons;
        state.projects.put(id, state.now);
        state.eventAt = state.now;
        return true;
    }

    /** Гастроли открываются с 30 уровня и не кончаются. */
    public boolean toursOpen() { return state.level >= 30; }
    public double tourCost() { return content.tourCost(state.tours); }
    public String tourCity() { return content.tours.get(state.tours % content.tours.size()); }

    public boolean goOnTour() {
        if (!toursOpen() || !spend(tourCost())) return false;
        state.tours++;
        state.eventAt = state.now;
        state.ribbons += 5;
        return true;
    }

    // ---- эскизы Сафии

    /** Какие эскизы можно восстанавливать сейчас: первые три из оставшихся, с 7 уровня. */
    public List<Sketch> nextSketches() {
        List<Sketch> out = new ArrayList<>();
        if (state.level < 7) return out;
        for (Sketch s : content.sketches) if (out.size() < 3 && !state.sketches.containsKey(s.id)) out.add(s);
        return out;
    }

    /** Сколько уже сделано по условию эскиза. */
    public double done(Need need) {
        switch (need.kind) {
            case "sold": return state.soldByStyle.getOrDefault(need.arg, 0);
            case "serve": return state.total.looks;
            case "hearts": return state.hearts.getOrDefault(need.arg, 0);
            case "window": return state.total.windows;
            case "star3": return state.total.bestLooks;
            case "sew":
            case "pure": return state.total.sewn;
            case "show": return state.total.shows;
            case "mast": return game.catalog.allStars();
            case "sketches": return state.sketches.size();
            default: throw new IllegalStateException("неизвестное условие " + need.kind);
        }
    }

    public boolean ready(Sketch s) {
        for (Need n : s.needs) if (done(n) < n.count) return false;
        return true;
    }

    /** Цена следующего эскиза, каким бы он ни был; 0, когда восстановлены все. */
    public double sketchCost() {
        int done = state.sketches.size();
        return done < content.sketchCosts.length ? content.sketchCosts[done] : 0;
    }

    public boolean restoreSketch(String id) {
        for (Sketch s : nextSketches()) {
            if (!s.id.equals(id)) continue;
            if (!ready(s) || !spend(sketchCost())) return false;
            state.sketches.put(id, state.now);
            state.eventAt = state.now;
            return true;
        }
        return false;
    }

    // ---- письма

    /** Открытое письмо: сколько монет или клочков внутри. */
    public static final class Opened {
        public final Content.Letter letter;
        public final double amount;
        Opened(Content.Letter letter, double amount) { this.letter = letter; this.amount = amount; }
    }

    /** Письмо приходит раз в сутки, больше трех не копится. null, если писем нет. */
    public Opened openLetter() {
        if (state.letters == 0) return null;
        state.letters--;
        Content.Letter letter = content.letters.get(state.letterIndex++ % content.letters.size());
        if (letter.kind.equals("coins")) {
            double coins = Math.round(game.catalog.newestPrice() * LETTER);
            state.coins += coins;
            return new Opened(letter, coins);
        }
        int scraps = 8 + state.level;
        state.scraps += scraps;
        return new Opened(letter, scraps);
    }

    void deliverLetters(double t) {
        if (t < state.nextLetterAt) return;
        state.nextLetterAt += DAY;
        if (state.letters < 3) state.letters++;
    }

    // ---- страховка от тупика

    /** Самый дешевый заказ из возможных. */
    private double cheapestOrder() {
        double min = Double.POSITIVE_INFINITY;
        for (Garment g : game.catalog.unlocked()) for (Way way : content.ways) if (!way.far && game.delivery.available(g, way)) min = Math.min(min, game.delivery.cost(g, way));
        return min;
    }

    /** Торговать нечем и заказать не на что. */
    public boolean isBroke() { return state.orders.isEmpty() && state.sewing.isEmpty() && game.stock.total() < 3 && state.coins < cheapestOrder(); }

    /** Поставщик верит в долг: деньги ровно на один фургон новой коллекции. Возвращать не надо. 0, если дела не так плохи. */
    public double takeLoan() {
        if (!isBroke()) return 0;
        for (Garment g : game.catalog.unlocked()) {
            if (!game.catalog.isNew(g)) continue;
            double money = game.delivery.cost(g, content.ways.get(2));
            state.coins += money;
            state.loans++;
            return money;
        }
        return 0;
    }
}
