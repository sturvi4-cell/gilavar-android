package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Garment;
import az.gilavar.core.Content.Way;
import az.gilavar.core.GameState.Lot;
import az.gilavar.core.GameState.Pack;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * Повторяет на Java журнал, записанный tools/trace.js, и сравнивает после каждого вызова: ответ, события, 22 ключевых числа,
 * а раз в игровой день еще состояние целиком и ответы на все вопросы к движку. В этот же момент игра сохраняется, открывается заново
 * и продолжается уже из сохранения.
 *
 * <pre>java -cp ... az.gilavar.core.TraceCheck папка-или-файлы</pre>
 */
public final class TraceCheck {
    private static final String[] KEYS = {"t", "rng", "coins", "purse", "lv", "xp", "scraps", "ribbons", "rep", "gos", "mood", "crowd", "reg", "вещей", "заказов", "просьб", "день", "продано", "вошло", "упущено", "выручка", "вкус"};
    private static final Object NO_CHECK = new Object();

    private final Content content;
    private final Compare compare;
    private TimeZoneRule zone;
    private Game game;
    private Hall.Guest guest;
    private final List<Object> events = new ArrayList<>();
    int calls, dumps, probes;
    double days;

    private TraceCheck(Content content, Compare compare) {
        this.content = content;
        this.compare = compare;
    }

    public static void main(String[] args) throws IOException {
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, "UTF-8"));
        Content content = Content.bundled();
        List<File> files = new ArrayList<>();
        for (String a : args) {
            File f = new File(a);
            if (f.isDirectory()) files.addAll(Arrays.asList(f.listFiles((d, n) -> n.endsWith(".jsonl"))));
            else files.add(f);
        }
        files.sort((a, b) -> a.getName().compareTo(b.getName()));
        int bad = 0;
        long calls = 0, dumps = 0, probes = 0;
        double days = 0;
        Compare compare = new Compare();
        for (File f : files) {
            TraceCheck check = new TraceCheck(content, compare);
            String error = check.replay(f);
            calls += check.calls;
            dumps += check.dumps;
            probes += check.probes;
            days += check.days;
            System.out.println((error == null ? "ok   " : "СБОЙ ") + f.getName() + ": " + check.calls + " вызовов, " + Math.round(check.days) + " дней" + (error == null ? "" : "\n" + error));
            if (error != null) bad++;
        }
        System.out.println("\nпрогонов " + files.size() + ", с расхождением " + bad + "; вызовов " + calls + ", дней " + Math.round(days) + ", полных состояний " + dumps + ", наборов вопросов " + probes
                + "\nсверено значений " + compare.values + ", из них не бит в бит " + compare.inexact + ", наибольшее относительное расхождение " + compare.worst + " " + compare.worstPath);
        System.exit(bad == 0 && !files.isEmpty() ? 0 : 1);
    }

    private String replay(File file) throws IOException {
        Deque<String> context = new ArrayDeque<>();
        int number = 0;
        try (BufferedReader in = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            for (String text; (text = in.readLine()) != null; ) {
                number++;
                Map<String, Object> line = Json.parseObject(text);
                String op = (String) line.get("op"), error;
                try {
                    error = step(op, line);
                } catch (RuntimeException e) {
                    error = e + " " + Arrays.toString(Arrays.copyOf(e.getStackTrace(), 6));
                }
                if (error != null) return "  строка " + number + ", " + op + ": " + error + "\n  перед этим:\n    " + String.join("\n    ", context);
                if (!op.equals("dump") && !op.equals("probe")) context.add(text.length() > 400 ? text.substring(0, 400) + "..." : text);
                if (context.size() > 6) context.remove();
            }
        }
        days = game == null ? 0 : (game.state.now - game.state.startedAt) / DAY;
        return null;
    }

    private String step(String op, Map<String, Object> line) {
        switch (op) {
            case "head":
                TimeZone tz = TimeZone.getTimeZone((String) line.get("zone"));
                zone = t -> tz.getOffset(t) / 60000;
                return null;
            case "create": {
                List<?> a = (List<?>) line.get("a");
                open(Game.create(content, ((Number) a.get(0)).longValue(), ((Number) a.get(1)).intValue(), zone));
                if (a.get(2) != null) game.time.setTimeZone(((Number) a.get(2)).intValue());
                return null;
            }
            case "load":
                open(Game.load(content, Json.write(line.get("s")), zone));
                return null;
            case "set":
                set((Map<?, ?>) line.get("d"));
                return null;
            case "dump":
                dumps++;
                return checkState(line.get("s"));
            case "probe":
                probes++;
                return compare.diff("вопросы", "", line.get("q"), new Probe(game).answers((Map<?, ?>) line.get("q")));
            default:
                calls++;
                events.clear();
                Object result = call(op, (List<?>) line.get("a"));
                String d = compare.diff("числа", "", named((List<?>) line.get("k")), named(keys(game.state)));
                if (d == null && result != NO_CHECK) d = compare.diff("ответ", "", line.get("r"), result);
                if (d == null && op.equals("advance")) d = compare.diff("события", "", line.get("ev"), events);
                return d;
        }
    }

    private String checkState(Object js) {
        Map<String, Object> java = Json.parseObject(game.save());
        // внешность для экрана движок не заполняет, это дело экрана
        ((Map<?, ?>) js).remove("m");
        java.remove("m");
        String d = compare.diff("состояние", "", js, java);
        if (d != null) return d;
        String saved = game.save();
        open(Game.load(content, saved, zone));
        return game.save().equals(saved) ? null : "сохранение читается не так, как записано";
    }

    private void open(Game g) {
        game = g;
        game.setListener(new ShopListener() {
            @Override public void onLevelUp(int level, double gift) { events.add(map("k", "lv", "lv", level, "g", gift)); }
            @Override public void onSale(int rack, Garment g, double paid, String wanted) { events.add(map("k", "sale", "i", rack, "g", g.id, "p", paid, "want", wanted)); }
            @Override public void onVisitorLeft(String wanted, Garment missed, boolean bare, String say) { events.add(map("k", "miss", "want", wanted, "lost", missed == null ? null : missed.id, "bare", bare, "say", say)); }
            @Override public void onRequest(GameState.Request r) { events.add(map("k", "req", "id", r.id)); }
            @Override public void onReturn(GameState.Trouble t) { events.add(map("k", "back", "who", t.person, "why", t.why, "v", t.money)); }
        });
    }

    private void set(Map<?, ?> d) {
        GameState s = game.state;
        for (Map.Entry<?, ?> e : d.entrySet()) {
            Object v = e.getValue();
            switch ((String) e.getKey()) {
                case "pay": s.pay = number(v); break;
                case "stmt": s.statementReady = number(v) != 0; break;
                case "hand": s.manualRefill = number(v) != 0; break;
                case "showWk": s.lastShowWeek = (int) number(v); break;
                case "scraps": s.scraps = (int) number(v); break;
                case "ribbons": s.ribbons = (int) number(v); break;
                case "coins": s.coins = number(v); break;
                case "purse": s.purse = number(v); break;
                case "rep": s.reputation = number(v); break;
                case "mood": s.mood = number(v); break;
                case "wear": s.owner.wear = strings(v); break;
                case "pose": s.owner.pose = (String) v; break;
                default: throw new IllegalStateException("не знаю поле " + e.getKey());
            }
        }
    }

    static List<Object> keys(GameState s) {
        int pieces = 0;
        for (Lot lot : s.racks) if (lot != null) pieces += lot.count;
        for (Lot lot : s.store) pieces += lot.count;
        return new ArrayList<>(Arrays.asList(s.now, s.rng, s.coins, s.purse, s.level, s.xp, s.scraps, s.ribbons, s.reputation, s.gossip, s.mood, s.crowd, s.regulars, pieces, s.orders.size(), s.requests.size(),
                Math.floor((s.now - s.startedAt) / DAY), s.total.sold, s.total.visitors, s.total.lost, s.total.earned, s.taste));
    }

    static Map<String, Object> named(List<?> values) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < KEYS.length; i++) m.put(KEYS[i], values.get(i));
        return m;
    }

    /** Вызов движка по имени из веб-версии. Ответ приводится к тому же виду, что в журнале. */
    private Object call(String op, List<?> a) {
        Game g = game;
        switch (op) {
            case "advance": g.advance((long) num(a, 0), a.get(2) == null ? null : (Long) (long) num(a, 2), (String) a.get(3), num(a, 1) != 0); return NO_CHECK;
            case "order": return g.delivery.order(str(a, 0), content.ways.get((int) num(a, 1)));
            case "unpack": { Delivery.Unpacked r = g.delivery.unpack((int) num(a, 0), flag(a, 1)); return r == null ? null : map("placed", r.placed, "left", r.left, "on", r.inTime); }
            case "hang": return g.stock.hang((int) num(a, 0), str(a, 1));
            case "refill": return g.stock.refill((int) num(a, 0));
            case "serve": {
                Stylist.Result r = g.stylist.serve((int) num(a, 0), strings(a.get(1)));
                return r == null ? null : map("pay", r.pay, "scr", r.scraps, "hearts", r.hearts, "chapter", r.chapterEnd, "rep", r.reputation, "retry", r.retryChapter, "why", r.why, "gos", r.gossip, "ret", r.willReturn, "page", r.guestPage, "made", r.forgiven,
                        "sc", r.score.total, "st", r.score.stars, "style", r.score.style, "col", r.score.color, "ex", r.score.extra);
            }
            case "dismiss": g.stylist.dismiss((int) num(a, 0)); return null;
            case "recycle": return g.stock.recycle(str(a, 0));
            case "upgrade": return g.progress.upgrade(str(a, 0));
            case "buyDecor": return g.progress.decorate(str(a, 0));
            case "setWindow": { Looks.Score s = g.stylist.setWindow(strings(a.get(0))); return s == null ? null : map("ok", true, "sc", s.total, "st", s.stars, "style", s.style, "col", s.color, "ex", s.extra); }
            case "buyPerk": return g.progress.buyPerk(str(a, 0));
            case "letter": { Progress.Opened r = g.progress.openLetter(); return r == null ? null : map("from", r.letter.from, "v", r.amount); }
            case "enterShow": {
                List<List<String>> looks = new ArrayList<>();
                for (Object l : (List<?>) a.get(0)) looks.add(strings(l));
                Shows.Outcome r = g.shows.enter(looks);
                return r == null ? null : map("sc", r.score, "cr", r.crowns, "rib", r.ribbons, "coins", r.coins, "rival", r.rival, "win", r.won);
            }
            case "design": { Map<?, ?> d = (Map<?, ?>) a.get(0); Garment r = g.atelier.design((String) d.get("n"), (String) d.get("sil"), (String) d.get("c1"), (String) d.get("c2"), (String) d.get("pr"), Boolean.TRUE.equals(d.get("flip"))); return r == null ? null : r.id; }
            case "sew": return g.atelier.sew(str(a, 0));
            case "sewDone": return g.atelier.collect((int) num(a, 0), flag(a, 1));
            case "dealTake": return g.deals.take();
            case "dealSkip": g.deals.skip(); return null;
            case "dealGive": { Deals.Given r = g.deals.give(); return r == null ? null : map("m", r.count, "done", r.done, "pay", r.pay, "rep", r.reputation); }
            case "keep": return taste(g.wardrobe.keep(str(a, 0)));
            case "wear": return g.wardrobe.wear(strings(a.get(0)));
            case "hallGuest": {
                guest = g.hall.nextGuest();
                if (guest == null) return null;
                List<Object> options = new ArrayList<>(), fit = new ArrayList<>();
                for (Garment x : guest.options) options.add(x.id);
                for (int x : guest.fit) fit.add(x);
                return map("cat", guest.category, "style", guest.style, "extra", guest.extra, "opts", options, "val", fit, "say", guest.say);
            }
            case "hallServe": { Hall.Advice r = g.hall.advise(guest, (int) num(a, 0)); return r == null ? null : map("r", r.result, "pay", r.pay, "rep", r.reputation, "gos", r.gossip, "from", r.fromStock, "chain", r.chain, "news", taste(r.unlocked)); }
            case "find": { Wardrobe.Found r = g.wardrobe.walk(); return r == null ? null : map("t", r.find.text, "v", r.amount); }
            case "photo": { Wardrobe.Shot r = g.wardrobe.photo(str(a, 0)); return map("fresh", r.fresh, "news", taste(r.unlocked)); }
            case "project": return g.progress.buildProject(str(a, 0));
            case "tour": return g.progress.goOnTour();
            case "loan": return g.progress.takeLoan();
            case "restore": return g.progress.restoreSketch(str(a, 0));
            case "sagaStep": { Quests.Closed r = g.quests.finishStep(); return r == null ? null : map("text", r.text, "last", r.last, "rib", r.ribbons, "coins", r.coins, "g", r.saga.id); }
            case "setRent": return g.life.rentHome(str(a, 0));
            case "buyProp": return g.life.buy(str(a, 0));
            case "sellProp": return g.life.sell(str(a, 0));
            case "liveIn": return g.life.liveIn(str(a, 0));
            case "setLife": return g.life.setLifeLevel((int) num(a, 0));
            case "move": return g.life.move(num(a, 0));
            case "lifeChoose": { Life.Outcome r = g.life.choose((int) num(a, 0)); return r == null ? null : map("c", r.paid, "text", r.choice.text); }
            case "addRep": return g.reputation.add(num(a, 0));
            case "gain": g.progress.gain(num(a, 0), num(a, 1)); return null;
            case "setTz": g.time.setTimeZone(a.isEmpty() || a.get(0) == null ? null : (Integer) (int) num(a, 0)); return null;
            default: throw new IllegalStateException("не знаю вызов " + op);
        }
    }

    private static List<Object> taste(List<Content.TasteStep> steps) {
        if (steps == null) return null;
        List<Object> out = new ArrayList<>();
        for (Content.TasteStep s : steps) out.add(s.id);
        return out;
    }

    static Map<String, Object> map(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]);
        return m;
    }

    static List<Object> list(Object... items) { return new ArrayList<>(Arrays.asList(items)); }
    static List<String> strings(Object o) { List<String> out = new ArrayList<>(); for (Object x : (Collection<?>) o) out.add((String) x); return out; }
    private static double number(Object o) { return o instanceof Boolean ? (Boolean) o ? 1 : 0 : ((Number) o).doubleValue(); }
    private static double num(List<?> a, int i) { return number(a.get(i)); }
    private static boolean flag(List<?> a, int i) { return a.size() > i && a.get(i) != null && number(a.get(i)) != 0; }
    private static String str(List<?> a, int i) { return (String) a.get(i); }

    /** Ответы на те же вопросы, что задает probe() в trace.js. */
    private static final class Probe {
        private final Game g;
        private final GameState s;
        private final double t;

        Probe(Game g) {
            this.g = g;
            s = g.state;
            t = s.now;
        }

        Map<String, Object> answers(Map<?, ?> js) {
            Map<String, Object> q = new LinkedHashMap<>();
            people(q);
            money(q);
            forecast(q);
            plans(q);
            goods(q);
            q.put("scores", scores((List<?>) js.get("scores")));
            return q;
        }

        private void people(Map<String, Object> q) {
            q.putAll(map("footDay", g.hall.visitorsPerDay(t), "people", g.hall.people(), "waitMax", g.hall.waitCapacity(), "crowdMax", g.hall.crowdCapacity(), "regCap", g.reputation.regularsCap(), "reqCap", g.stylist.capacity(), "reqGap", g.stylist.gapMillis(),
                    "storeCap", g.stock.storeCapacity(), "stored", g.stock.stored(), "cap", g.stock.rackCapacity(), "slots", g.delivery.slots(), "stock", g.stock.counts(), "gosF", g.reputation.gossipFactor(),
                    "open", g.hall.isOpen(t), "hour", g.time.hour(t), "footH", list(g.hall.visitorsPerHour(t, true), g.hall.visitorsPerHour(t, false)), "winBonus", g.stylist.windowBonus(t), "wearStyle", g.hall.ownerStyle(),
                    "clock", map("frozen", g.clock.frozen(), "until", g.clock.frozenUntil(), "lag", g.clock.lagging(), "say", g.clock.message())));
        }

        private void money(Map<String, Object> q) {
            Content.Property car = g.life.car();
            List<Object> life = new ArrayList<>(), props = new ArrayList<>(), lost = new ArrayList<>();
            for (int k = 0; k < 5; k++) life.add(list(g.life.cost(k), g.life.moodGoal(k)));
            for (Content.Property p : g.content.properties) props.add(list(g.life.canBuy(p), g.life.resale(p), g.life.weeklyCost(p)));
            for (Pack p : g.delivery.missed()) lost.add(list(p.garment, p.count));
            q.putAll(map("budget", g.life.budget(), "charm", g.life.charm(), "life", life, "bill", map("rent", g.life.shopRent(), "wage", g.life.wages()), "home", g.life.home().id(), "car", car == null ? null : car.id, "rentCost", g.life.homeRent(), "upkeep", g.life.upkeep(),
                    "taxWeek", g.life.weeklyTax(), "taxIn", g.life.untilTax(), "need", g.progress.xpToNext(), "mastery", g.catalog.allStars(), "tier", g.catalog.newestCollection(), "frozen", g.delivery.frozenMoney(), "lost", lost, "freshMs", g.stock.freshMillis(), "props", props));
            if (s.surprise == null) return;
            List<Object> costs = new ArrayList<>();
            for (Content.Choice c : g.life.surprise().choices) costs.add(g.life.choiceCost(c));
            q.put("ev", costs);
        }

        private static Object wind(GameState.Wind w) { return w == null ? null : list(w.hot, w.at); }

        private void forecast(Map<String, Object> q) {
            Winds.Forecast f = g.winds.forecast(t);
            q.put("forecast", map("now", wind(f.now), "next", wind(f.next), "left", f.left, "sure", f.sure, "p", f.chance, "list", f.styles, "after", wind(f.after)));
            List<Object> hints = new ArrayList<>(), coming = new ArrayList<>();
            for (Delivery.Hint h : g.delivery.hints()) {
                List<Object> ways = new ArrayList<>();
                for (Delivery.Option o : h.options) ways.add(list(o.way.index, o.arrivesAt, o.inTime));
                hints.add(map("id", h.garment, "n", h.count, "pace", h.perDay, "days", Double.isInfinite(h.daysLeft) ? "inf" : h.daysLeft, "at", h.endsAt, "coming", h.coming == null ? null : list(h.coming.arrivesAt, h.comingCount, h.comingInTime), "ways", ways,
                        "cheap", h.cheapest == null ? -1 : h.cheapest.way.index, "inTime", h.cheapest != null && h.cheapest.inTime, "best", h.best == null ? -1 : h.best.way.index, "lost", h.lost, "say", h.text));
            }
            for (Delivery.Coming c : g.delivery.coming()) {
                List<Object> items = new ArrayList<>();
                for (Pack p : c.packs) items.add(list(p.garment, p.count));
                coming.add(map("kind", c.sewing ? "sew" : "order", "i", c.index, "at", c.orderedAt, "done", c.arrivesAt, "ready", c.ready, "w", c.way == null ? -1 : c.way.index, "items", items, "n", c.count, "cost", c.cost, "first", c.first, "when", c.when));
            }
            q.put("hints", hints);
            q.put("coming", coming);
        }

        private void plans(Map<String, Object> q) {
            Shows.Poster p = g.shows.poster();
            q.put("show", map("w", p.week, "gala", p.gala, "name", p.name, "b", map("style", p.brief.style, "extra", p.brief.extra), "done", p.done, "open", p.open, "left", p.left, "rival", p.rival));
            Quests.View v = g.quests.current();
            q.put("saga", v == null ? null : map("g", v.saga.id, "k", v.index, "wait", v.waitUntil, "a", v.done, "q", v.need, "ok", v.ready));
            List<Object> up = new ArrayList<>(), perks = new ArrayList<>(), sketches = new ArrayList<>(), sew = list(g.atelier.batch(), g.atelier.machines()), when = new ArrayList<>(), looks = new ArrayList<>();
            for (String id : g.content.upgrades.keySet()) { Progress.Offer o = g.progress.offer(id); up.add(o == null ? null : list(o.have, o.level, o.cost, o.unlocked)); }
            for (Content.Perk x : g.content.perks) perks.add(g.progress.perkCost(x.id));
            for (Content.Sketch x : g.progress.nextSketches()) {
                List<Object> done = new ArrayList<>();
                for (Content.Need n : x.needs) done.add(g.progress.done(n));
                sketches.add(list(x.id, g.progress.ready(x), done));
            }
            for (Garment d : s.designs.subList(Math.max(0, s.designs.size() - 3), s.designs.size())) sew.add(map("coins", g.atelier.coinCost(d), "scraps", g.atelier.scrapCost(d)));
            for (int h : new int[] {0, 3, 11, 26, 50, 24 * 6, 24 * 9, 24 * 40, -30}) when.add(g.time.when(t + h * HOUR, t, true));
            for (String kind : new String[] {"pose", "place", "frame"}) looks.add(g.wardrobe.unlocked(kind));
            q.putAll(map("up", up, "perks", perks, "sk", sketches, "skCost", g.progress.sketchCost(), "tour", g.progress.toursOpen() ? list(g.progress.tourCost(), g.progress.tourCity()) : null, "broke", g.progress.isBroke(), "sew", sew, "when", when, "looks", looks));
        }

        private void goods(Map<String, Object> q) {
            List<Garment> unlocked = g.catalog.unlocked();
            List<Object> goods = new ArrayList<>(), boxes = new ArrayList<>(), ways = new ArrayList<>(), lots = new ArrayList<>(), fit = new ArrayList<>();
            int i = 0;
            for (Garment x : unlocked) {
                List<Object> unit = new ArrayList<>(), cost = new ArrayList<>(), ok = new ArrayList<>();
                for (Way w : g.content.ways) {
                    unit.add(g.catalog.unitCost(x, w.priceK));
                    cost.add(g.delivery.cost(x, w));
                    ok.add(g.delivery.available(x, w));
                }
                goods.add(list(g.catalog.price(x), g.catalog.stars(x.id), g.catalog.isNew(x), g.winds.demand(x.main, t), g.winds.priceFactor(x, t), unit, cost, ok, g.wardrobe.keepCost(x.id)));
                if (i++ % 3 != (s.level + s.total.sold) % 3) continue;
                List<Object> three = new ArrayList<>();
                for (int w : new int[] {3, 2, 4}) {
                    List<Object> box = new ArrayList<>();
                    for (Pack p : g.delivery.contents(x.id, g.content.ways.get(w))) box.add(list(p.garment, p.count));
                    three.add(box);
                }
                boxes.add(three);
            }
            for (Way w : g.content.ways) {
                List<Object> times = new ArrayList<>();
                for (int k = 0; k < 3; k++) { double u = t + k * 5.3 * HOUR; times.add(list(g.delivery.arrival(w, u), g.delivery.orderBefore(w, u), g.delivery.quantity(w))); }
                ways.add(times);
            }
            List<Lot> all = new ArrayList<>(s.racks);
            all.addAll(s.store);
            for (Lot lot : all) lots.add(lot == null ? null : list(g.catalog.sellPrice(g.catalog.garment(lot.garment), lot, t), g.stock.fresh(lot, t)));
            for (String id : g.stock.counts().keySet()) fit.add(g.deals.fits(g.catalog.garment(id)));
            q.putAll(map("goods", goods, "boxes", boxes, "ways", ways, "lots", lots, "fit", fit));
        }

        /** Образы берем из журнала, считаем сами. */
        private List<Object> scores(List<?> js) {
            List<Object> out = new ArrayList<>();
            for (Object row : js) {
                List<?> a = (List<?>) row;
                Map<?, ?> b = (Map<?, ?>) a.get(1);
                List<Garment> look = g.catalog.garments(strings(a.get(0)));
                Content.Brief brief = new Content.Brief((String) b.get("style"), (String) b.get("extra"));
                Looks.Score r = g.looks.score(look, brief);
                out.add(list(a.get(0), b, r.complete, r.total, r.stars, r.style, r.color, r.extra, r.complete ? g.stylist.pay(look, r.stars) : 0, r.complete ? g.looks.why(look, brief, r) : null));
            }
            return out;
        }
    }
}
