package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Garment;
import az.gilavar.core.GameState.Lot;
import az.gilavar.core.GameState.Wind;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Торговый зал: сколько людей зайдет, на что они смотрят, что покупают и почему уходят ни с чем. */
public final class Hall extends Part {
    Hall(Game game) { super(game); }

    // ---- поток

    /** Людей в день: улица (размер, вывеска, витрина, репутация) и постоянные, которые возвращаются сами. */
    public double visitorsPerDay(double t) {
        double street = FOOT * StrictMath.pow(state.racks.size() / 3.0, SIZE_POWER) * StrictMath.pow(SIGN, state.upgrade("sign")) * (1 + game.stylist.windowBonus(t))
                * (1 + .015 * (state.decor.size() - 5)) * (state.sketch("s1") ? 1.05 : 1) * (1 + .04 * state.perk("p_foot")) * game.reputation.footFactor();
        return (street + state.regulars * REGULAR_VISITS) * game.reputation.gossipFactor() * (1 + MOOD_FOOT * (state.mood - 55) / 100);
    }

    /** Первые два часа игры лавка открыта, даже если на часах ночь. */
    private boolean firstHours(double t) { return t - state.startedAt < 2 * HOUR; }

    public boolean isOpen(double t) { return firstHours(t) || HOURS[game.time.hourIndex(t)] > .01; }

    /** Людей в час. Когда хозяйка на месте, заходят чаще. */
    double visitorsPerHour(double t, boolean online) {
        boolean first = firstHours(t);
        double share = HOURS[game.time.hourIndex(t)], people = visitorsPerDay(t) * (first ? Math.max(share, .06) : share);
        if (!online || !(share > 0 || first)) return people;
        return Math.max(people * ONLINE, ONLINE_MIN * (share > .01 || first ? 1 : .4));
    }

    /** Сколько людей лавка вмещает на экране. */
    public int crowdCapacity() { return Math.min(CROWD_TOP, CROWD_MIN + (int) Math.floor((state.racks.size() - 3) * .6)); }

    /** Сколько человек ждут именно хозяйку, пока ее нет. */
    public int waitCapacity() { return Math.min(4, 1 + (state.racks.size() - 1) / 5 + state.perk("p_crowd") / 3); }

    /** Сколько людей в зале сейчас, вместе с ждущими хозяйку. */
    public int people() { return people(state.now); }

    int people(double t) { return (int) Math.min(crowdCapacity(), state.visits.countYounger(t, STAY_MIN * MINUTE) + Math.floor(state.crowd)); }

    // ---- выбор

    /** На что смотрит покупательница: вес каждой вешалки. Пустая помнит, что на ней висело, и весит столько же: это упущенная продажа. */
    static final class Pull {
        final double[] hanging, missing;
        double hangingSum, missingSum;
        Pull(int racks) { hanging = new double[racks]; missing = new double[racks]; }
    }

    Pull pull(String wanted, double t) {
        List<Lot> racks = state.racks;
        Pull pull = new Pull(racks.size());
        String ownerStyle = ownerStyle();
        double plenty = Math.max(SATURATION_MIN, visitorsPerDay(t) * SATURATION);
        for (int i = 0; i < racks.size(); i++) {
            Lot lot = racks.get(i);
            if (lot != null && lot.count > 0) pull.hanging[i] = interest(lot.garment, lot, wanted, ownerStyle, plenty, t);
            else {
                String last = state.lastOnRack.get(i);
                if (last != null && !game.stock.onRack(last)) pull.missing[i] = interest(last, null, wanted, ownerStyle, plenty, t);
            }
            pull.hangingSum += pull.hanging[i];
            pull.missingSum += pull.missing[i];
        }
        return pull;
    }

    private double interest(String id, Lot lot, String wanted, String ownerStyle, double plenty, double t) {
        Garment g = game.catalog.garment(id);
        if (g == null) return 0;
        return match(g, wanted) * (state.owner.wear.contains(id) ? WEAR_ITEM : 1) * (g.main.equals(ownerStyle) ? WEAR_STYLE : 1)
                * (lot != null ? game.stock.fresh(lot, t) : 1) / (1 + state.saturation.getOrDefault(id, 0.0) / plenty);
    }

    private static double match(Garment g, String wanted) { return g.main.equals(wanted) ? 1 : wanted.equals(g.second) ? SECOND_STYLE : OTHER_STYLE; }

    /** Что надето на хозяйке, то и хотят: главный стиль ее наряда. */
    String ownerStyle() {
        Map<String, Integer> points = new LinkedHashMap<>();
        for (String id : state.owner.wear) {
            Garment g = game.catalog.garment(id);
            if (g == null) continue;
            points.merge(g.main, 2, Integer::sum);
            points.merge(g.second, 1, Integer::sum);
        }
        String best = null;
        for (Map.Entry<String, Integer> e : points.entrySet()) if (best == null || e.getValue() > points.get(best)) best = e.getKey();
        return best;
    }

    /** Вес «уйти ни с чем». */
    double leaveWeight() { return LEAVE * StrictMath.pow(LEAVE_STEP, state.upgrade("fit")); }

    /** Одна покупательница: чего хочет, что нашла, купила или ушла. */
    void visitor(double t) {
        state.total.visitors++;
        String wanted = wantedStyle(t);
        Pull pull = pull(wanted, t);
        double leave = leaveWeight(), point = game.rnd.next() * (pull.hangingSum + pull.missingSum + leave);
        String missed = null;
        if (point >= pull.hangingSum && point < pull.hangingSum + pull.missingSum) {
            // пришла за тем, чего больше нет: половина посмотрит другое
            point -= pull.hangingSum;
            for (int i = 0; i < pull.missing.length && missed == null; i++) {
                point -= pull.missing[i];
                if (pull.missing[i] != 0 && point <= 0) missed = state.lastOnRack.get(i);
            }
            point = game.rnd.next() < SUBSTITUTE ? game.rnd.next() * (pull.hangingSum + leave) : Double.POSITIVE_INFINITY;
        }
        if (point < pull.hangingSum) {
            for (int i = 0; i < pull.hanging.length; i++) {
                point -= pull.hanging[i];
                if (pull.hanging[i] != 0 && point <= 0) {
                    sellFromRack(i, wanted, t);
                    return;
                }
            }
        }
        leftEmptyHanded(wanted, missed);
    }

    private String wantedStyle(double t) {
        List<String> styles = content.styleIds;
        Wind wind = game.winds.at(t);
        double sum = 0;
        for (String s : styles) sum += Winds.demand(s, wind);
        double point = game.rnd.next() * sum;
        for (String s : styles) {
            point -= Winds.demand(s, wind);
            if (point <= 0) return s;
        }
        return styles.get(0);
    }

    private void sellFromRack(int rack, String wanted, double t) {
        Lot lot = state.racks.get(rack);
        Garment g = game.catalog.garment(lot.garment);
        double paid = Math.round(game.catalog.sellPrice(g, lot, t));
        lot.count--;
        state.saturation.merge(g.id, 1.0, Double::sum);
        game.catalog.countSold(g, 1, false);
        game.reputation.addRegulars(REGULAR_BUY);
        game.progress.gain(paid, Math.max(1, game.catalog.price(g) * XP));
        game.listener.onSale(rack, g, paid, wanted);
        if (lot.count == 0) {
            state.racks.set(rack, null);
            state.lastOnRack.put(rack, g.id);
            if (!state.manualRefill) game.stock.refill(rack, g.id);
        }
    }

    private void leftEmptyHanded(String wanted, String missed) {
        boolean bare = true;
        for (Lot lot : state.racks) if (lot != null && lot.count > 0) bare = false;
        if (bare && missed == null) missed = state.lastOnRack.isEmpty() ? "t1a" : state.lastOnRack.firstEntry().getValue();
        if (missed == null) {
            game.listener.onVisitorLeft(wanted, null, false, null);
            return;
        }
        Garment g = game.catalog.garment(missed);
        double price = game.catalog.price(g);
        state.total.lost++;
        state.total.lostValue += price;
        state.book.lostCount++;
        state.book.lostValue += price;
        state.lostByGarment.merge(missed, 1.0, Double::sum);
        game.reputation.addRegulars(-.1);
        if (bare) {
            state.total.emptyShop++;
            game.reputation.add(-EMPTY_REP, REP_FLOOR);
        }
        List<String> lines = bare ? content.bare : content.soldOut;
        game.listener.onVisitorLeft(wanted, g, bare, lines.get(state.total.lost % lines.size()));
    }

    // ---- ждущие у прилавка

    /** Покупательница у прилавка: просьба и до четырех вещей на выбор. */
    public static final class Guest {
        public final String category, style, extra, say;
        public final List<Garment> options;
        /** Насколько подходит каждая, от 0 до 3. */
        final int[] fit;
        Guest(String category, String style, String extra, String say, List<Garment> options, int[] fit) { this.category = category; this.style = style; this.extra = extra; this.say = say; this.options = options; this.fit = fit; }
    }

    /** Чем кончился совет. result: 2 в точку, 1 сойдет, 0 мимо. */
    public static final class Advice {
        public int result;
        public double pay, reputation, gossip;
        /** Вещь была в лавке; иначе это заказ за четверть цены. */
        public boolean fromStock;
        public int chain;
        public List<Content.TasteStep> unlocked = new ArrayList<>();
    }

    /**
     * Подойти к той, кто ждет; null, если никто не ждет.
     * До 4 уровня верхней одежды и колготок еще нет, и такая просьба придет с пустым {@link Guest#options}.
     */
    public Guest nextGuest() {
        if (state.crowd < 1) return null;
        Rnd rnd = game.rnd;
        state.crowd--;
        state.total.visitors++;
        state.visits.add(state.now);
        String category = rnd.pick(content.categoryIds);
        String style = rnd.next() < .45 ? game.winds.at(state.now).hot : rnd.pick(content.styleIds);
        String extra = rnd.next() < .6 ? rnd.pick(Looks.TONES) : "";

        List<Garment> rest = new ArrayList<>();
        for (Garment g : game.catalog.unlocked()) if (g.category.equals(category)) rest.add(g);
        for (Garment g : state.designs) if (g.category.equals(category)) rest.add(g);
        // порядок сравнений здесь важен: каждое тянет случайные числа
        NoisySort.sort(rest, (a, b) -> {
            double fb = attraction(b, style, extra), fa = attraction(a, style, extra);
            return fb - fa;
        });
        List<Garment> options = new ArrayList<>();
        if (!rest.isEmpty()) options.add(rest.remove(0));
        while (options.size() < 4 && !rest.isEmpty()) options.add(rest.remove(rnd.below(rest.size())));
        for (int i = options.size() - 1; i > 0; i--) {
            int j = rnd.below(i + 1);
            Garment g = options.get(i);
            options.set(i, options.get(j));
            options.set(j, g);
        }
        int[] fit = new int[options.size()];
        for (int i = 0; i < fit.length; i++) fit[i] = stylePoints(options.get(i), style) + (extra.isEmpty() || hasTone(options.get(i), extra) ? 1 : 0);
        return new Guest(category, style, extra, rnd.pick(content.hallTalk.get(category)), options, fit);
    }

    private static int stylePoints(Garment g, String style) { return g.main.equals(style) ? 2 : style.equals(g.second) ? 1 : 0; }

    private boolean hasTone(Garment g, String tone) { return content.colors.get(g.color).groups.contains(tone); }

    private double attraction(Garment g, String style, String extra) {
        return stylePoints(g, style) + (!extra.isEmpty() && hasTone(g, extra) ? 1 : 0) + (game.stock.have(g.id) > 0 ? .3 : 0) + game.rnd.next() * .2;
    }

    /** Предложить ей вещь под номером choice. */
    public Advice advise(Guest guest, int choice) {
        if (guest == null || choice < 0 || choice >= guest.options.size()) return null;
        int best = 0;
        for (int f : guest.fit) best = Math.max(best, f);
        int fit = guest.fit[choice];
        Garment g = guest.options.get(choice);
        Advice out = new Advice();
        out.result = fit == 0 ? 0 : fit == best ? 2 : fit >= best - 1 ? 1 : 0;
        state.chain = out.result == 2 ? Math.min(10, state.chain + 1) : out.result == 1 ? state.chain : 0;
        if (out.result > 0) {
            out.fromStock = game.stock.take(g.id);
            double k = !out.fromStock ? HALL_NO_STOCK : out.result == 2 ? HALL_BEST : 1;
            out.pay = Math.round(game.catalog.price(g) * k * (1 + .03 * state.chain) * game.life.charm());
            if (out.fromStock) {
                game.catalog.countSold(g, 1, true);
                game.reputation.addRegulars(out.result == 2 ? .2 : .05);
            }
            game.progress.gain(out.pay, out.fromStock ? out.pay * XP * .8 : out.pay * XP);
        }
        state.total.hall++;
        out.reputation = game.reputation.add(out.result == 2 ? .15 : out.result == 1 ? 0 : -1);
        out.gossip = out.result > 0 ? 0 : game.reputation.gossip(.4, "", Arrays.asList("hall", guest.style), 0);
        out.chain = state.chain;
        out.unlocked = game.wardrobe.addTaste(out.result);
        return out;
    }
}
