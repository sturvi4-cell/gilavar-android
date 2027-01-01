package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Garment;
import az.gilavar.core.Content.Way;
import az.gilavar.core.GameState.Lot;
import az.gilavar.core.GameState.Order;
import az.gilavar.core.GameState.Pack;
import az.gilavar.core.GameState.Sewing;
import az.gilavar.core.GameState.Wind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Завоз по настоящему времени: заказы, рейсы, коробки у двери и подсказки, когда что кончится. */
public final class Delivery extends Part {
    private static final int VAN = 2;

    Delivery(Game game) { super(game); }

    /** Сколько заказов может ехать одновременно. */
    public int slots() { return 2 + state.upgrade("slot"); }

    /** Штук в заказе этим способом: растет с длиной вешалок. */
    public int quantity(Way way) { return batch(way.quantity); }

    int batch(double forSmallestRack) { return (int) Math.max(1, Math.round(forSmallestRack * game.stock.rackCapacity() / RACK_CAP)); }

    /** Новинок на городском складе нет; пока коллекция одна, там есть все. */
    public boolean available(Garment g, Way way) { return !way.oldOnly || game.catalog.newestCollection() == 1 || g.collection < game.catalog.newestCollection(); }

    // ---- рейсы

    /** Самый первый заказ в игре привозит сосед. */
    private boolean isFirst(Way way) { return state.total.orders == 0 && !way.far; }

    private double leadMillis(Way way) {
        Content.Property car = game.life.car();
        return way.leadHours * HOUR * (state.sketch("s8") ? .9 : 1) * (car != null ? car.fast : 1);
    }

    /** Когда приедет, если заказать в момент t. Машина ходит в твердые часы местного времени. */
    public double arrival(Way way, double t) {
        if (isFirst(way)) return t + FIRST_ORDER_MINUTES * MINUTE;
        double ready = t + leadMillis(way), zone = game.time.offsetMinutes(ready) * MINUTE;
        for (double day = Math.floor((ready + zone) / DAY) * DAY; ; day += DAY) {
            for (int hour : way.hours) {
                double local = day + hour * HOUR;
                double at = local - game.time.offsetMinutes(local - zone) * MINUTE;
                if (at >= ready) return at;
            }
        }
    }

    /** До какого времени надо заказать, чтобы приехало этим же рейсом. */
    public double orderBefore(Way way, double t) { return arrival(way, t) - leadMillis(way); }

    // ---- заказ

    /** Что положат в коробку: паром и корабль добавляют к выбранной вещи другие ей в пару. */
    public List<Pack> contents(String garment, Way way) {
        Garment g = content.garment(garment);
        int total = quantity(way), extra = way.extraModels;
        List<Pack> out = new ArrayList<>();
        out.add(new Pack(garment, total));
        if (extra == 0) return out;

        Set<String> covered = new HashSet<>();
        covered.add(g.category);
        if (g.category.equals("dress")) {
            covered.add("top");
            covered.add("bottom");
        }
        if (g.category.equals("top") || g.category.equals("bottom")) covered.add("dress");

        // сначала тот же главный стиль, потом второй; новые раньше старых
        List<Garment> candidates = new ArrayList<>();
        for (Garment x : game.catalog.unlocked()) if (!x.id.equals(garment) && (x.main.equals(g.main) || x.second.equals(g.main))) candidates.add(x);
        candidates.sort(Comparator.<Garment>comparingInt(x -> x.main.equals(g.main) ? 0 : 1).thenComparingInt(x -> -x.collection));

        List<String> picked = new ArrayList<>();
        for (Garment x : candidates) if (picked.size() < extra && !covered.contains(x.category) && x.collection >= g.collection - 2) {
            picked.add(x.id);
            covered.add(x.category);
        }
        for (Garment x : candidates) if (picked.size() < extra && !picked.contains(x.id)) picked.add(x.id);

        int part = (int) Math.floor(total * (extra == 1 ? .35 : .27));
        if (part == 0) return out;
        out.get(0).count = total - part * picked.size();
        for (String id : picked) out.add(new Pack(id, part));
        return out;
    }

    public double cost(Garment g, Way way) {
        double sum = 0;
        for (Pack p : contents(g.id, way)) sum += game.catalog.unitCost(content.garment(p.garment), way.priceK) * p.count;
        return Math.ceil(sum);
    }

    /** Заказать вещь из коллекции. false: не открыта, нет места в очереди, нет на этом складе или не хватает денег. */
    public boolean order(String garment, Way way) {
        Garment g = content.garment(garment);
        if (g == null || g.collection == 0 || g.collection > game.catalog.newestCollection() || state.orders.size() >= slots() || !available(g, way)) return false;
        double cost = cost(g, way);
        if (state.coins < cost) return false;
        boolean first = isFirst(way);
        place(g, way, state.now, arrival(way, state.now), cost).first = first;
        state.total.orders++;
        return true;
    }

    private Order place(Garment g, Way way, double at, double arrives, double cost) {
        Order o = new Order();
        o.garment = g.id;
        o.way = way.index;
        o.packs = contents(g.id, way);
        o.orderedAt = at;
        o.arrivesAt = arrives;
        o.cost = cost;
        state.coins -= cost;
        state.book.goods += cost;
        state.total.spent += cost;
        state.orders.add(o);
        return o;
    }

    /** Айла второго уровня: хозяйки нет больше суток, раз в 6 часов разбирает коробку и повторяет заказ фургоном с наценкой 15%. */
    void autopilot(double t) {
        state.helperAt = t + 6 * HOUR;
        double realNow = state.now;
        state.now = t;
        for (int i = 0; i < state.orders.size(); i++) {
            Order o = state.orders.get(i);
            if (o.arrivesAt > t) continue;
            Garment g = content.garment(o.garment);
            if (unpack(i, false).left == 0 && state.orders.size() < slots()) {
                Way van = content.ways.get(VAN);
                double cost = Math.ceil(cost(g, van) * 1.15);
                if (state.coins > cost * 1.5) place(g, van, t, t + (arrival(van, t) - t), cost);
            }
            break;
        }
        state.now = realNow;
    }

    // ---- коробки

    /** Что вышло из коробки: сколько разложили, сколько не поместилось, успела ли она в первые 12 часов. */
    public static final class Unpacked {
        public final int placed, left;
        public final boolean inTime;
        Unpacked(int placed, int left, boolean inTime) { this.placed = placed; this.left = left; this.inTime = inTime; }
    }

    /**
     * Открыть коробку под номером index из {@link GameState#orders}. У двери коробки ждут сколько угодно: свежесть идет с открытия.
     *
     * @param onlyStore все в подсобку, вешалки не трогать
     * @return null, если еще не приехала
     */
    public Unpacked unpack(int index, boolean onlyStore) {
        if (index < 0 || index >= state.orders.size() || state.orders.get(index).arrivesAt > state.now) return null;
        Order o = state.orders.get(index);
        boolean inTime = state.now - o.arrivesAt <= OPEN_WINDOW * HOUR;
        if (o.opened == 0) {
            o.opened = state.now;
            o.bonusUntil = inTime ? state.now + OPEN_BONUS_HOURS * HOUR : 0;
        }
        int placed = 0, left = 0;
        List<Pack> rest = new ArrayList<>();
        for (Pack p : o.packs) {
            Lot lot = new Lot(p.garment, p.count, o.opened, o.bonusUntil);
            placed += game.stock.stow(lot, onlyStore);
            p.count = lot.count;
            left += lot.count;
            if (lot.count > 0) rest.add(p);
        }
        o.packs = rest;
        if (left == 0) state.orders.remove(index);
        return new Unpacked(placed, left, inTime);
    }

    // ---- календарь

    /** Строка календаря: заказ или партия из мастерской. */
    public static final class Coming {
        /** Из мастерской; index тогда в {@link GameState#sewing}, иначе в {@link GameState#orders}. */
        public final boolean sewing;
        public final int index;
        public final double orderedAt, arrivesAt, cost;
        /** Уже ждет у двери. */
        public final boolean ready, first;
        /** null у мастерской. */
        public final Way way;
        public final List<Pack> packs;
        public final int count;
        public final String when;

        Coming(boolean sewing, int index, double orderedAt, double arrivesAt, double cost, boolean ready, boolean first, Way way, List<Pack> packs, String when) {
            this.sewing = sewing;
            this.index = index;
            this.orderedAt = orderedAt;
            this.arrivesAt = arrivesAt;
            this.cost = cost;
            this.ready = ready;
            this.first = first;
            this.way = way;
            this.packs = packs;
            this.when = when;
            int n = 0;
            for (Pack p : packs) n += p.count;
            count = n;
        }

        int countOf(String garment) {
            for (Pack p : packs) if (p.garment.equals(garment)) return p.count;
            return 0;
        }

        boolean has(String garment) {
            for (Pack p : packs) if (p.garment.equals(garment)) return true;
            return false;
        }
    }

    /** Все, что едет, шьется или уже ждет, по порядку прихода. */
    public List<Coming> coming() { return coming(state.now); }

    List<Coming> coming(double t) {
        List<Coming> out = new ArrayList<>();
        for (int i = 0; i < state.orders.size(); i++) {
            Order o = state.orders.get(i);
            List<Pack> packs = new ArrayList<>();
            for (Pack p : o.packs) packs.add(new Pack(p.garment, p.count));
            out.add(new Coming(false, i, o.orderedAt, o.arrivesAt, o.cost, o.arrivesAt <= t, o.first, content.ways.get(o.way), packs, arrivalText(o.arrivesAt, t)));
        }
        for (int i = 0; i < state.sewing.size(); i++) {
            Sewing s = state.sewing.get(i);
            List<Pack> packs = new ArrayList<>();
            packs.add(new Pack(s.garment, s.count));
            out.add(new Coming(true, i, s.startedAt, s.doneAt, 0, s.doneAt <= t, false, null, packs, arrivalText(s.doneAt, t)));
        }
        out.sort(Comparator.comparingDouble(c -> c.arrivesAt));
        return out;
    }

    private String arrivalText(double at, double t) { return at <= t ? "ждет у двери" : game.time.when(at, t, true); }

    // ---- темп и подсказки

    /** Сколько штук этой модели берут в день при нынешнем наборе вешалок. wind == null: ветер неизвестен, спрос ровный. */
    double pace(String id, double t, Wind wind) {
        double demandSum = 0, leave = game.hall.leaveWeight(), pace = 0;
        for (String s : content.styleIds) demandSum += Winds.demand(s, wind);
        Garment g = game.catalog.garment(id);
        boolean hangs = false;
        for (Lot lot : state.racks) if (lot != null && lot.count > 0 && lot.garment.equals(id)) hangs = true;
        for (String s : content.styleIds) {
            Hall.Pull pull = game.hall.pull(s, t);
            double own = 0;
            if (hangs) {
                for (int i = 0; i < pull.hanging.length; i++) if (state.racks.get(i) != null && state.racks.get(i).garment.equals(id)) own += pull.hanging[i];
            } else own = g.main.equals(s) ? 1 : s.equals(g.second) ? SECOND_STYLE : OTHER_STYLE;
            pace += Winds.demand(s, wind) / demandSum * own / (pull.hangingSum + (hangs ? 0 : own) + leave);
        }
        int total = game.stock.total();
        return pace * game.hall.visitorsPerDay(t) + (total > 0 ? state.byHandPerDay * game.stock.have(id) / total : 0);
    }

    /** Успеет ли способ завоза до того, как модель кончится. */
    public static final class Option {
        public final Way way;
        public final double arrivesAt;
        public final boolean inTime;
        Option(Way way, double arrivesAt, boolean inTime) { this.way = way; this.arrivesAt = arrivesAt; this.inTime = inTime; }
    }

    /** Когда кончится модель и как успеть. */
    public static final class Hint {
        public String garment;
        public int count;
        /** Штук в день сейчас; дней до конца (бесконечность, если хватит надолго); когда кончится, 0 если не скоро. */
        public double perDay, daysLeft, endsAt;
        /** Ближайший приход этой модели или null; сколько в нем штук и успеет ли. */
        public Coming coming;
        public int comingCount;
        public boolean comingInTime;
        /** Все доступные способы; у своих моделей пусто. */
        public List<Option> options = new ArrayList<>();
        /** Самый дешевый способ и самый дешевый из успевающих; null, если таких нет. */
        public Option cheapest, best;
        /** Сколько раз за этой моделью недавно пришли зря. */
        public long lost;
        public String text;
    }

    /** Считает вперед по часам дня и по известному ветру. */
    public Hint hint(String id) { return hint(id, state.now); }

    Hint hint(String id, double t) {
        Winds.Forecast f = game.winds.forecast(t);
        double paceNow = pace(id, t, f.now), paceNext = pace(id, t, f.sure ? f.next : null), paceLater = f.sure ? pace(id, t, null) : paceNext;
        Hint h = new Hint();
        h.garment = id;
        h.count = game.stock.have(id);
        h.perDay = paceNow;
        double left = h.count, x = t, limit = t + 45 * DAY;
        while (left > 0 && x < limit) {
            double pace = x < f.next.at ? paceNow : x < f.next.until() ? paceNext : paceLater;
            left -= pace * HOURS[game.time.hourIndex(x)];
            x += HOUR;
        }
        h.endsAt = h.count == 0 ? t : left > 0 ? 0 : x;
        boolean never = h.endsAt == 0;
        h.daysLeft = never ? Double.POSITIVE_INFINITY : (h.endsAt - t) / DAY;

        Garment g = game.catalog.garment(id);
        if (g.collection > 0) for (Way way : content.ways) {
            if (!available(g, way)) continue;
            double at = arrival(way, t);
            Option o = new Option(way, at, never || at <= h.endsAt);
            h.options.add(o);
            if (h.cheapest == null || way.priceK < h.cheapest.way.priceK) h.cheapest = o;
            if (o.inTime && (h.best == null || way.priceK < h.best.way.priceK)) h.best = o;
        }
        for (Coming c : coming(t)) if (h.coming == null && c.has(id)) {
            h.coming = c;
            h.comingCount = c.countOf(id);
            h.comingInTime = never || c.arrivesAt <= h.endsAt;
        }
        h.lost = Math.round(state.lostByGarment.getOrDefault(id, 0.0));
        h.text = h.count == 0 ? "Кончилось" : never ? "Хватит надолго" : "Кончится примерно " + game.time.when(h.endsAt, t, false);
        return h;
    }

    /** Подсказки по всему, что есть или недавно было: сначала то, что кончится раньше. */
    public List<Hint> hints() {
        Set<String> ids = new LinkedHashSet<>(game.stock.counts().keySet());
        for (String id : state.lastOnRack.values()) if (state.lostByGarment.containsKey(id)) ids.add(id);
        List<Hint> out = new ArrayList<>();
        for (String id : ids) out.add(hint(id));
        out.sort(Comparator.comparingDouble(h -> h.daysLeft));
        return out;
    }

    /** Деньги, которые висят, лежат и едут. */
    public double frozenMoney() {
        double inShop = 0, onTheWay = 0;
        for (Map.Entry<String, Integer> e : game.stock.counts().entrySet()) inShop += game.catalog.unitCost(game.catalog.garment(e.getKey()), 1) * e.getValue();
        for (Order o : state.orders) onTheWay += o.cost;
        return Math.round(inShop + onTheWay);
    }

    /** За чем недавно пришли зря: модель и сколько раз, сначала самые обидные. */
    public List<Pack> missed() {
        List<Pack> out = new ArrayList<>();
        List<Map.Entry<String, Double>> all = new ArrayList<>(state.lostByGarment.entrySet());
        all.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        for (Map.Entry<String, Double> e : all) if (Math.round(e.getValue()) > 0) out.add(new Pack(e.getKey(), (int) Math.round(e.getValue())));
        return out;
    }
}
