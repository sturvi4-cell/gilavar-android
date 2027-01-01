package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Brief;
import az.gilavar.core.Content.Garment;
import az.gilavar.core.Content.Property;
import az.gilavar.core.Content.Rent;
import az.gilavar.core.Content.Way;
import az.gilavar.core.GameState.Lot;
import az.gilavar.core.GameState.Order;
import az.gilavar.core.GameState.Pack;
import az.gilavar.core.GameState.Request;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Игрок-бот: тот же, что в sim.js, со всеми привычками и ошибками. Нужен для проверок, замеров и чтобы подбирать баланс прямо на Java.
 * При одном зерне играет ход в ход как на JavaScript, поэтому конец прогона сверяется с golden.json.
 */
final class Bot {
    /** Когда заходит, сколько минут сидит, сколько внимания залу, как закупает. */
    static final class Rhythm {
        final String name, buyer;
        final double[] hours;
        final int minutes;
        final boolean hall;
        Rhythm(String name, int minutes, boolean hall, String buyer, double... hours) { this.name = name; this.minutes = minutes; this.hall = hall; this.buyer = buyer; this.hours = hours; }
    }

    private static final String RAGGED = "рваный ритм";
    static final List<Rhythm> RHYTHMS = Arrays.asList(
            new Rhythm("раз в день, 4 мин", 4, true, "", 21),
            new Rhythm("утро и вечер, по 5 мин", 5, true, "", 8.5, 21.5),
            new Rhythm("6 заходов, по 5 мин", 5, false, "", 8, 11, 13.5, 17, 20, 23),
            new Rhythm("14 заходов, по 6 мин", 6, false, "", fourteen()),
            new Rhythm("один вечер, 45 мин", 45, true, "", 20),
            new Rhythm("2 захода по 30 мин", 30, true, "", 9, 20),
            new Rhythm(RAGGED, 6, false, ""),
            new Rhythm("забывчивая, 2 захода", 5, true, "forget", 8.5, 21.5),
            new Rhythm("гребет впрок, 2 захода", 5, true, "hoard", 8.5, 21.5),
            new Rhythm("ночная, 1 заход в 23:30", 8, true, "", 23.5));

    private static double[] fourteen() {
        double[] h = new double[14];
        for (int i = 0; i < h.length; i++) h[i] = 8 + i * 1.15;
        return h;
    }

    /** Отклонения от разумной игры. */
    static final class Options {
        int seed = 7;
        Integer zone = 0;
        /** wind3 читает ветер; random, rich, mono, chase закупают иначе; nostyle не делает образов. */
        String strategy = "wind3";
        String living = "разумно";
        boolean sloppy, neverKeeps;
        double skill = .75;
        /** Дни от и до: плохая неделя, отъезд. */
        int[] bad, away;

        static Options of(int seed) { Options o = new Options(); o.seed = seed; return o; }
    }

    /** Звать после каждого игрового дня. */
    interface EachDay { void day(Game game, int day); }

    private final Rhythm rhythm;
    private final Options options;
    private final boolean forgetful, hoarder;
    final Game game;
    private final GameState state;
    private final Content content;
    private final double t0;
    private final boolean fresh;
    private long seed;
    /** Сделано за заход; случилось при ней в зале. */
    private int did, seen;
    private String monoGarment;
    private int monoCollection;
    int mostPeople;

    private Bot(Content content, int rhythm, Options options, Game saved) {
        this.rhythm = RHYTHMS.get(rhythm);
        this.options = options;
        this.content = content;
        forgetful = this.rhythm.buyer.equals("forget");
        hoarder = this.rhythm.buyer.equals("hoard");
        seed = options.seed;
        fresh = saved == null;
        t0 = fresh ? 1799049600000.0 : Math.ceil(saved.state.now / DAY) * DAY + 8 * HOUR;
        game = fresh ? Game.create(content, (long) t0, options.seed, t -> 0) : saved;
        if (fresh) game.time.setTimeZone(options.zone);
        state = game.state;
        state.lastShowWeek = -1;
        game.setListener(new ShopListener() {
            @Override public void onSale(int rack, Garment garment, double paid, String wanted) { seen++; }
            @Override public void onVisitorLeft(String wanted, Garment missed, boolean bare, String line) { seen++; }
        });
    }

    static Bot play(Content content, int rhythm, int days, Options options) { return play(content, rhythm, days, options, null, null); }

    /** saved: продолжить чужую игру, null: начать новую. */
    static Bot play(Content content, int rhythm, int days, Options options, Game saved, EachDay each) {
        Bot bot = new Bot(content, rhythm, options, saved);
        for (int d = 0; d < days; d++) {
            bot.day(d);
            if (each != null) each.day(bot.game, d);
        }
        return bot;
    }

    private double random() { return (seed = seed * 16807 % 2147483647) / 2147483647.0; }
    private <X> X any(List<X> list) { return list.get((int) (random() * list.size())); }
    private boolean between(int[] days) { return days != null && state.now > t0 + days[0] * DAY && state.now < t0 + days[1] * DAY; }

    // ---- день

    private void advance(double t, boolean online) { game.advance((long) Math.floor(t), online); mostPeople = Math.max(mostPeople, game.hall.people()); }

    private double[] hours(int day) {
        if (options.away != null && day >= options.away[0] && day < options.away[1]) return new double[0];
        if (!rhythm.name.equals(RAGGED)) return rhythm.hours;
        if (day >= 40 && day < 48 || random() >= .45) return new double[0];
        return random() < .5 ? new double[] {20 + random() * 3} : new double[] {9 + random() * 4, 20 + random() * 3};
    }

    private void day(int d) {
        double[] hours = hours(d);
        if (d == 0 && fresh) firstMeeting();
        for (int i = 0; i < hours.length; i++) {
            double t = t0 + d * DAY + (hours[i] - 8) * HOUR + (d == 0 ? HOUR : 0);
            if (t <= state.now) continue;
            while (state.now + 15 * MINUTE < t) advance(state.now + 15 * MINUTE, false);
            advance(t, false);
            visit(t, i + 1 < hours.length ? (hours[i + 1] - hours[i]) * HOUR : (24 - hours[i] + hours[0]) * HOUR * (rhythm.name.equals(RAGGED) ? 2 : 1));
        }
        double evening = t0 + (d + 1) * DAY - 9 * HOUR;
        if (hours.length == 0 && evening > state.now) advance(evening, false);
    }

    private void firstMeeting() {
        advance(t0 + 5e3, true);
        for (double m : new double[] {0, .6, 2, 4, 7, 10, 13, 17}) {
            advance(t0 + m * MINUTE + 1e4, true);
            work(5 * MINUTE);
        }
        advance(t0 + 18 * MINUTE, true);
        work(3 * HOUR);
    }

    private void visit(double t, double untilNext) {
        did = 0;
        work(untilNext);
        seen = 0;
        int atStart = seen;
        for (int minute = 1; minute <= rhythm.minutes; minute++) {
            for (int half = 1; half <= 2; half++) advance(t + (minute - 1) * MINUTE + half * 30e3, true);
            if (state.crowd >= 1 && (rhythm.hall || minute % 2 == 1)) talkToGuest();
            if (minute % 12 == 0) work(untilNext);
        }
        int happened = seen - atStart;
        work(untilNext);
        if (did == 0 && happened == 0) game.wardrobe.walk();
    }

    private void talkToGuest() {
        Hall.Guest guest = game.hall.nextGuest();
        if (guest.options.isEmpty()) return;
        int choice = 0;
        for (int i = 1; i < guest.fit.length; i++) if (guest.fit[i] > guest.fit[choice]) choice = i;
        if (random() > .8) choice = (int) (random() * guest.fit.length);
        if (game.hall.advise(guest, choice).pay > 0) did++;
    }

    // ---- дела за один заход

    private void work(double untilNext) {
        live();
        promises(untilNext);
        for (int i = state.orders.size() - 1; i >= 0; i--) {
            Delivery.Unpacked box = game.delivery.unpack(i, false);
            if (box != null && box.placed > 0) did++;
        }
        for (int i = state.sewing.size() - 1; i >= 0; i--) if (game.atelier.collect(i, false) > 0) did++;
        while (game.progress.openLetter() != null) did++;
        if (!options.strategy.equals("nostyle")) for (Request r : new ArrayList<>(state.requests)) answer(r);
        if (state.level > 2) dressUp();
        if (state.window == null || state.now - state.window.at > 24 * HOUR) {
            List<Look> looks = looks(new Brief(game.winds.at(state.now).hot, ""), false, Collections.emptyMap());
            if (!looks.isEmpty()) {
                game.stylist.setWindow(looks.get(0).ids());
                did++;
            }
        }
        show();
        if (state.level >= 10) sewing();
        if (game.stock.stored() > game.stock.storeCapacity() * .8 && state.level >= 10) for (Lot lot : state.store) if (game.stock.fresh(lot, state.now) < .6) {
            game.stock.recycle(lot.garment);
            break;
        }
        saga();
        hangUp();
        if (game.progress.isBroke()) game.progress.takeLoan();
        buy();
        order(untilNext);
    }

    /** Разумная жизнь: уровень по карману, дом когда хватает, сюрпризы по средствам. */
    private void live() {
        if (options.living.equals("нет")) return;
        boolean stingy = options.living.equals("скупо"), lavish = options.living.equals("транжира");
        state.pay = stingy ? .04 : lavish ? .45 : .15;
        double flow = state.pay * game.life.budget();
        int level = 0;
        for (int i = 0; i < 5; i++) if (game.life.cost(i) * 1.25 <= flow && state.purse > game.life.cost(i) * 2) level = i;
        game.life.setLifeLevel(stingy ? 0 : lavish ? 4 : level);
        if (state.surprise != null) {
            List<Content.Choice> choices = game.life.surprise().choices;
            int j = stingy ? choices.size() - 1 : 0;
            while (j < choices.size() - 1 && game.life.choiceCost(choices.get(j)) > state.purse * (lavish ? 1 : .4)) j++;
            game.life.choose(j);
            did++;
        }
        if (!stingy) {
            buyProperty();
            if (state.livesIn.isEmpty()) moveHouse(flow, lavish);
        }
        state.statementReady = false;
    }

    private void buyProperty() {
        for (int i = content.properties.size() - 1; i >= 0; i--) {
            Property p = content.properties.get(i);
            if (state.owned.containsKey(p.id) || state.level < p.level) continue;
            Property old = null;
            for (Property x : game.life.owned(p.type)) if (old == null || x.price > old.price) old = x;
            if (old != null && old.price >= p.price) continue;
            if (!(state.purse > p.price * 1.12 || old != null && state.purse > (p.price - old.price * old.resale) * 1.12)) continue;
            if (old != null) game.life.sell(old.id);
            if (game.life.buy(p.id)) {
                did++;
                return;
            }
        }
    }

    private void moveHouse(double flow, boolean lavish) {
        double now = content.rent(state.rent).perDay;
        for (int i = content.rents.size() - 1; i >= 0; i--) {
            Rent r = content.rents.get(i);
            if (state.level < r.level || r.perDay > flow * (lavish ? .6 : .22) + 20 || state.purse <= r.perDay * 4) continue;
            if (r.perDay > now && game.life.rentHome(r.id)) did++;
            return;
        }
    }

    private int fitting(Map<String, Integer> counts) {
        int n = 0;
        for (Map.Entry<String, Integer> e : counts.entrySet()) if (game.deals.fits(game.catalog.garment(e.getKey()))) n += e.getValue();
        return n;
    }

    private Garment newest() { List<Garment> all = game.catalog.unlocked(); return all.get(all.size() - 1); }
    private double travel(Way way) { return game.delivery.arrival(way, state.now) - state.now; }

    private void promises(double untilNext) {
        GameState.Deal d = state.deal;
        if (d == null) return;
        if (!d.taken && !options.strategy.equals("random")) {
            int have = fitting(game.stock.counts());
            Way van = content.ways.get(2);
            double money = game.catalog.price(newest()) * .55 * (d.need - have), arrives = state.now + travel(van);
            boolean sure = have >= d.need || state.coins > money * 1.2 && (game.delivery.slots() - state.orders.size()) * game.delivery.quantity(van) * .7 >= d.need - have && arrives + untilNext < state.now + d.days * DAY;
            if (forgetful ? random() < .02 : sure) {
                game.deals.take();
                did++;
            }
        }
        if (d.taken && fitting(game.stock.counts()) + d.given >= d.need) game.deals.give();
    }

    private void answer(Request r) {
        List<Look> looks = looks(r.brief, game.stylist.noDress(r), Collections.emptyMap());
        if (looks.isEmpty()) return;
        boolean bad = between(options.bad), careless = bad || options.sloppy;
        Look best = looks.get(0);
        Look chosen = bad ? looks.get(looks.size() - 1) : options.sloppy ? any(looks) : random() < options.skill ? best : looks.get((int) (random() * Math.min(8, looks.size())));
        double waited = state.now - r.at;
        if (!careless && r.guest != null && chosen.score.stars < 2 && best.score.stars < 2 && waited < 80 * HOUR) return;
        if (!careless && !forgetful && best.score.stars < 2 && waited < 30 * HOUR) return;
        if (!careless && chosen.score.stars < 1) return;
        if (game.stylist.serve(r.id, chosen.ids()) != null) did++;
    }

    private void dressUp() {
        if (!options.neverKeeps) for (Map.Entry<String, Integer> e : game.stock.counts().entrySet()) {
            if (state.closet.containsKey(e.getKey()) || e.getValue() <= 2 || state.purse <= game.wardrobe.keepCost(e.getKey()) * (options.living.equals("скупо") ? 1e9 : 3)) continue;
            game.wardrobe.keep(e.getKey());
            break;
        }
        String hot = game.winds.at(state.now).hot;
        List<String> wear = new ArrayList<>();
        Set<String> categories = new HashSet<>();
        for (String id : state.closet.keySet()) {
            Garment g = game.catalog.garment(id);
            if (g != null && g.main.equals(hot) && categories.add(g.category)) wear.add(id);
        }
        if (!wear.isEmpty()) game.wardrobe.wear(wear.subList(0, Math.min(4, wear.size())));
    }

    private void show() {
        Shows.Poster poster = game.shows.poster();
        if (!poster.open || poster.done || poster.left >= 5 * DAY) return;
        List<List<String>> chosen = new ArrayList<>();
        Map<String, Integer> used = new HashMap<>();
        for (int k = 0; k < 3; k++) {
            List<String> look = null;
            for (Look l : looks(poster.brief, false, used)) if (look == null && Collections.disjoint(l.ids(), used.keySet())) look = l.ids();
            if (look == null) return;
            chosen.add(look);
            for (String id : look) used.merge(id, 1, Integer::sum);
        }
        if (game.shows.enter(chosen) != null) did++;
    }

    private void sewing() {
        if (state.designs.size() < Math.min(24, (state.level - 8) / 2)) {
            List<String> shapes = content.silhouettes.get(Arrays.asList("dress", "top", "bottom", "outer").get(state.designs.size() % 4)), colors = new ArrayList<>(content.colors.keySet());
            List<String> prints = new ArrayList<>();
            for (Object p : ((Map<?, ?>) content.section("PRINTS")).keySet()) prints.add((String) p);
            game.atelier.design(null, any(shapes), any(colors), any(colors), any(prints), false);
        }
        while (state.sewing.size() < game.atelier.machines()) {
            List<Garment> all = new ArrayList<>(state.designs);
            for (Content.Sketch s : content.sketches) if (state.sketches.containsKey(s.id)) all.add(s.garment);
            Garment rarest = null;
            for (Garment g : all) if (rarest == null || game.stock.have(g.id) < game.stock.have(rarest.id)) rarest = g;
            if (rarest == null || !game.atelier.sew(rarest.id)) return;
            did++;
        }
    }

    private void saga() {
        for (int z = 0; z < 2; z++) {
            Quests.View v = game.quests.current();
            if (v == null || v.waitUntil != 0) return;
            if (v.step.kind.equals("photo")) takePhoto();
            if (!v.ready || v.step.kind.equals("pay") && state.coins <= v.need * 1.3) return;
            if (game.quests.finishStep() != null) did++;
        }
    }

    private void takePhoto() {
        List<String> tops = new ArrayList<>();
        for (String id : state.closet.keySet()) {
            Garment g = game.catalog.garment(id);
            if (g != null && (g.category.equals("top") || g.category.equals("dress"))) tops.add(id);
        }
        if (tops.isEmpty()) return;
        List<String> before = state.owner.wear;
        state.owner.wear = Collections.singletonList(tops.get(state.album.size() % tops.size()));
        game.wardrobe.photo(state.album.size() % 2 == 0 ? "quay" : "market");
        state.owner.wear = before;
    }

    private void hangUp() {
        for (int i = 0; i < state.racks.size(); i++) {
            if (state.racks.get(i) != null) {
                game.stock.refill(i);
                continue;
            }
            Lot best = null;
            for (Lot lot : state.store) if (!game.stock.onRack(lot.garment) && (best == null || worth(lot) > worth(best))) best = lot;
            if (best == null) continue;
            game.stock.hang(i, best.garment);
            did++;
        }
    }

    private double worth(Lot lot) { Garment g = game.catalog.garment(lot.garment); return game.catalog.sellPrice(g, lot, state.now) * game.winds.demand(g.main, state.now); }

    // ---- покупки

    private static final class Wish {
        final char kind;
        final String id;
        final double weight, cost;
        Wish(char kind, String id, double weight, double cost) { this.kind = kind; this.id = id; this.weight = weight; this.cost = cost; }
    }

    /** Покупает самое дешевое из доступного, пока остается запас на закупку. */
    private void buy() {
        for (int k = 0; k < 40; k++) {
            List<Wish> wishes = new ArrayList<>();
            for (String id : content.upgrades.keySet()) {
                Progress.Offer o = game.progress.offer(id);
                if (o != null && o.unlocked) wishes.add(new Wish('u', id, o.cost, o.cost));
            }
            for (Content.Decor d : content.decor) if (!state.decor.containsKey(d.id) && state.level >= d.level) wishes.add(new Wish('d', d.id, d.cost * 2.2, d.cost));
            for (Content.Sketch s : game.progress.nextSketches()) if (game.progress.ready(s)) {
                wishes.add(new Wish('s', s.id, game.progress.sketchCost() * .8, game.progress.sketchCost()));
                break;
            }
            for (Content.Project p : content.projects) if (!state.projects.containsKey(p.id) && state.level >= p.level) wishes.add(new Wish('p', p.id, p.cost, p.cost));
            if (game.progress.toursOpen()) wishes.add(new Wish('t', "", game.progress.tourCost(), game.progress.tourCost()));
            if (wishes.isEmpty()) break;
            Wish w = Collections.min(wishes, Comparator.comparingDouble(x -> x.weight));
            double reserve = game.delivery.cost(newest(), content.ways.get(3)) * Math.max(.3, game.delivery.slots() - state.orders.size() - 1) * (state.level < 4 ? .15 : .55);
            if (state.coins < w.cost + reserve) break;
            boolean ok = w.kind == 'u' ? game.progress.upgrade(w.id) : w.kind == 'd' ? game.progress.decorate(w.id) : w.kind == 'p' ? game.progress.buildProject(w.id) : w.kind == 't' ? game.progress.goOnTour() : game.progress.restoreSketch(w.id);
            if (!ok) break;
            did++;
        }
        for (Content.Perk p : content.perks) if (game.progress.buyPerk(p.id)) did++;
    }

    // ---- закупка

    /** Гостю книги нечего надеть: заказать недостающее курьером. */
    private void orderForGuests() {
        for (Request r : new ArrayList<>(state.requests)) {
            if (r.guest == null) continue;
            boolean noDress = game.stylist.noDress(r);
            List<Look> looks = looks(r.brief, noDress, Collections.emptyMap());
            if (!looks.isEmpty() && looks.get(0).score.stars > 1 || state.orders.size() >= game.delivery.slots()) continue;
            Set<String> have = new HashSet<>();
            Set<String> ids = new HashSet<>(game.stock.counts().keySet());
            for (Order o : state.orders) for (Pack p : o.packs) ids.add(p.garment);
            for (String id : ids) if (match(game.catalog.garment(id), r.brief, 1) >= 2) have.add(game.catalog.garment(id).category);
            List<String> want = new ArrayList<>();
            if (noDress) want.addAll(Arrays.asList("top", "bottom"));
            else if (!have.contains("top") || !have.contains("bottom")) want.add("dress");
            want.add("shoes");
            if (r.brief.extra.equals("bag") || r.brief.extra.equals("outer")) want.add(r.brief.extra);
            for (String category : want) {
                if (have.contains(category) || state.orders.size() >= game.delivery.slots()) continue;
                Garment best = null;
                for (Garment g : game.catalog.unlocked()) if (g.category.equals(category)) {
                    double d = best == null ? 1 : match(g, r.brief, 1) - match(best, r.brief, 1);
                    if (d > 0 || d == 0 && g.collection < best.collection) best = g;
                }
                if (best != null) game.delivery.order(best.id, content.ways.get(0));
            }
        }
    }

    /** Насколько вещь сама по себе подходит к просьбе. */
    private double match(Garment g, Brief b, double extraPoints) {
        boolean categoryExtra = b.extra.equals("bag") || b.extra.equals("outer");
        return (g.main.equals(b.style) ? 2 : 0) + (g.second.equals(b.style) ? 1 : 0) + (game.looks.extraMet(Collections.singletonList(g), categoryExtra ? "" : b.extra) ? extraPoints : 0);
    }

    private double soldPerDay() {
        double n = state.soldPerDay != 0 ? state.soldPerDay : 3, lost = state.book.lostCount / Math.max(1, (state.now - state.book.from) / DAY);
        return Math.max(game.hall.visitorsPerDay(state.now) * .35, n + Math.min(lost, n));
    }

    private void order(double untilNext) {
        if (forgetful) {
            if (random() > .3 || state.orders.size() > 1) return;
        } else orderForGuests();
        for (int guard = 0; guard < 12 && state.orders.size() < game.delivery.slots(); guard++) {
            Map<String, Integer> coming = new LinkedHashMap<>(game.stock.counts());
            int here = 0, way = 0, all = 1;
            for (int n : coming.values()) here += n;
            for (Order o : state.orders) for (Pack p : o.packs) {
                coming.merge(p.garment, p.count, Integer::sum);
                way += p.count;
            }
            Map<String, Integer> byStyle = new HashMap<>(), byCategory = new HashMap<>();
            for (Map.Entry<String, Integer> e : coming.entrySet()) {
                Garment g = game.catalog.garment(e.getKey());
                byStyle.merge(g.main, e.getValue(), Integer::sum);
                byCategory.merge(g.category, e.getValue(), Integer::sum);
                all += e.getValue();
            }
            if (all > (game.stock.rackCapacity() * state.racks.size() + game.stock.storeCapacity()) * .85) return;
            int index = chooseWay(untilNext, all, here, way, state.deal != null && state.deal.taken && fitting(coming) + state.deal.given < state.deal.need);
            if (index < 0) return;
            Garment best = null;
            Way bestWay = null;
            double bestValue = 0;
            for (int w = index; w >= 0 && best == null; w--) for (Garment g : game.catalog.unlocked()) {
                Way x = content.ways.get(w);
                if (!game.delivery.available(g, x) || game.delivery.cost(g, x) > state.coins * .92) continue;
                double value = value(g, x, coming, byStyle, byCategory, all);
                if (best != null && value <= bestValue) continue;
                best = g;
                bestWay = x;
                bestValue = value;
            }
            if (best == null || !game.delivery.order(best.id, bestWay)) return;
            did++;
            if (forgetful) return;
        }
    }

    /** Чем дальше хватит запаса, тем дешевле способ. Меньше нуля: заказывать не надо. */
    private int chooseWay(double untilNext, int all, int here, int onTheWay, boolean owe) {
        if (hoarder) return 4;
        if (forgetful) return 2;
        double gap = untilNext / DAY, perDay = soldPerDay();
        int way = all >= enough(3, perDay, gap) * .9 && state.coins > 0 ? 4 : all >= enough(2, perDay, gap) * .9 ? 3 : 2;
        if (here < perDay * .4 && onTheWay == 0 && gap < .3) way = 1;
        if (all >= enough(way, perDay, gap) && !owe) return -1;
        return owe && state.deal.until < state.now + travel(content.ways.get(way)) + untilNext ? 2 : way;
    }

    private double enough(int way, double perDay, double gap) { return perDay * (travel(content.ways.get(way)) / DAY + Math.min(gap, 2) + 1.2) + state.racks.size() * 1.3; }

    private double value(Garment g, Way way, Map<String, Integer> coming, Map<String, Integer> byStyle, Map<String, Integer> byCategory, double all) {
        boolean wind = options.strategy.equals("wind3");
        double demand = wind ? demandAhead(g, state.now + travel(way)) : options.strategy.equals("chase") ? Math.pow(game.winds.demand(g.main, state.now), 3) : 1;
        int same = coming.getOrDefault(g.id, 0), style = byStyle.getOrDefault(g.main, 0);
        double v = Math.pow(game.catalog.price(g), wind || options.strategy.equals("rich") ? 2 : .8) * demand / (.12 + style / all + .35 * byCategory.getOrDefault(g.category, 0) / all + 2 * same / all);
        if (state.deal != null && state.deal.taken && game.deals.fits(g) && style < state.deal.need * 1.4 && state.deal.until > state.now + travel(way) + 2 * HOUR) v *= 5;
        for (Request r : state.requests) if (r.guest != null && r.brief.style.equals(g.main) && (style < 5 || same == 0 && game.looks.extraMet(Collections.singletonList(g), r.brief.extra))) {
            v *= 1.8;
            break;
        }
        if (options.strategy.equals("random") || between(options.bad)) return random();
        if (!options.strategy.equals("mono")) return v;
        if (monoCollection != game.catalog.newestCollection()) {
            monoCollection = game.catalog.newestCollection();
            Garment dearest = null;
            for (Garment x : game.catalog.unlocked()) if (x.collection == monoCollection && (dearest == null || game.catalog.price(x) > game.catalog.price(dearest))) dearest = x;
            monoGarment = dearest.id;
        }
        return g.id.equals(monoGarment) ? 1 : 0;
    }

    /** Средний спрос за четыре дня после прихода: нынешний ветер, следующий по прогнозу, дальше ровно. */
    private double demandAhead(Garment g, double arrives) {
        Winds.Forecast f = game.winds.forecast(state.now);
        double span = 4 * DAY, before = Math.max(0, Math.min(1, (f.next.at - arrives) / span));
        double next = f.sure ? Winds.demand(g.main, f.next) : f.styles.contains(g.main) ? 1.7 : 1;
        double during = Math.max(0, Math.min(1 - before, (f.next.until() - Math.max(arrives, f.next.at)) / span));
        double demand = before * game.winds.demand(g.main, state.now) + during * next + (1 - before - during);
        return Math.pow(demand, .8) * (.7 + .3 * demand / 2);
    }

    // ---- образы

    private static final class Look {
        final List<Garment> garments;
        final Looks.Score score;
        final double rank;
        Look(List<Garment> garments, Looks.Score score) { this.garments = garments; this.score = score; rank = score.total - garments.size() * .02; }
        List<String> ids() { List<String> out = new ArrayList<>(); for (Garment g : garments) out.add(g.id); return out; }
    }

    /** Образы из того, что есть, от лучшего к худшему. spent: сколько таких вещей уже занято. */
    private List<Look> looks(Brief brief, boolean noDress, Map<String, Integer> spent) {
        List<Garment> have = new ArrayList<>();
        for (Map.Entry<String, Integer> e : game.stock.counts().entrySet()) if (e.getValue() > spent.getOrDefault(e.getKey(), 0)) have.add(game.catalog.garment(e.getKey()));
        List<List<Garment>> cores = new ArrayList<>();
        if (!noDress) for (Garment g : six(have, "dress", brief)) cores.add(Collections.singletonList(g));
        for (Garment top : six(have, "top", brief)) for (Garment bottom : six(have, "bottom", brief)) cores.add(Arrays.asList(top, bottom));
        List<Garment> extras = new ArrayList<>(six(have, "shoes", brief));
        extras.addAll(six(have, "bag", brief));
        extras.addAll(six(have, "outer", brief));
        List<Look> out = new ArrayList<>();
        for (List<Garment> core : cores) {
            add(out, brief, core);
            for (int i = 0; i < extras.size(); i++) {
                add(out, brief, core, extras.get(i));
                for (int j = i + 1; j < extras.size(); j++) if (!extras.get(i).category.equals(extras.get(j).category)) add(out, brief, core, extras.get(i), extras.get(j));
            }
        }
        out.sort((a, b) -> Double.compare(b.rank, a.rank));
        return out;
    }

    private void add(List<Look> out, Brief brief, List<Garment> core, Garment... more) {
        List<Garment> look = new ArrayList<>(core);
        look.addAll(Arrays.asList(more));
        Looks.Score score = game.looks.score(look, brief);
        if (score.complete) out.add(new Look(look, score));
    }

    private List<Garment> six(List<Garment> have, String category, Brief brief) {
        List<Garment> out = new ArrayList<>();
        for (Garment g : have) if (g.category.equals(category)) out.add(g);
        double points = brief.extra.isEmpty() ? 0 : 1.2;
        out.sort((a, b) -> Double.compare(match(b, brief, points), match(a, brief, points)));
        return out.subList(0, Math.min(6, out.size()));
    }
}
