package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Way;
import az.gilavar.core.GameState.Lot;
import az.gilavar.core.GameState.Order;

import java.io.ByteArrayOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Проверки завоза, часов, сохранений, подсказок и ботов: те же, что в tests.js, плюс сверка ботов с эталоном из JavaScript.
 *
 * <pre>java -cp ... az.gilavar.core.EngineTests [way,clock,old,same,hint,nan,golden,save]</pre>
 */
public final class EngineTests {
    private static final Content CONTENT = Content.bundled();
    /** 4 января 2027, 8:00 по Гринвичу. */
    private static final long T0 = 1799049600000L, MIN = 60_000, H = 3_600_000, D = 86_400_000;
    private static int bad;

    public static void main(String[] args) throws IOException {
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, "UTF-8"));
        Set<String> parts = new HashSet<>(Arrays.asList((args.length > 0 ? args[0] : "way,clock,old,same,hint,nan,golden,save").split(",")));
        if (parts.contains("way")) delivery();
        if (parts.contains("clock")) clock();
        if (parts.contains("old")) oldSaves();
        if (parts.contains("same")) sameSeed();
        if (parts.contains("hint")) hints();
        if (parts.contains("golden")) golden();
        if (parts.contains("save")) saves();
        if (parts.contains("nan")) longRuns();
        System.out.println(bad > 0 ? "\nСБОЕВ: " + bad : "\nвсе прошло");
        System.exit(bad > 0 ? 1 : 0);
    }

    // ---- помощники

    private static void ok(String what, boolean value, Object more) {
        if (!value) bad++;
        System.out.println((value ? "ok   " : "СБОЙ ") + what + " " + more);
    }

    private static void part(String name) { System.out.println("\n== " + name); }

    private static Game start(int zone) {
        Game g = Game.create(CONTENT, T0, 5, t -> 0);
        g.time.setTimeZone(zone);
        g.state.total.orders = 1;
        g.state.coins = 5000;
        g.state.level = 5;
        return g;
    }

    private static Game copy(Game g) { return Game.load(CONTENT, g.save(), t -> 0); }

    private static void step(Game g, double from, double to, boolean online) { for (long t = (long) from; t <= to; t += 5 * MIN) g.advance(t, online); }

    private static Way way(int i) { return CONTENT.ways.get(i); }

    /** Пусто, если состояние здоровое: нет NaN, минусов и дробных вещей. */
    private static String sick(Game g) {
        String nan = nan(Fields.Writer.tree(g.state), "S");
        if (!nan.isEmpty()) return nan;
        if (g.state.coins < 0 || g.state.purse < 0) return "минус";
        for (Lot lot : g.state.racks) if (lot != null && lot.count <= 0) return "пустая партия на вешалке";
        for (Lot lot : g.state.store) if (lot.count <= 0) return "пустая партия в подсобке";
        return "";
    }

    private static String nan(Object o, String path) {
        if (o instanceof Double && (((Double) o).isNaN() || ((Double) o).isInfinite())) return path;
        if (o instanceof Map) for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) {
            String r = nan(e.getValue(), path + "." + e.getKey());
            if (!r.isEmpty()) return r;
        }
        if (o instanceof List) for (Object x : (List<?>) o) {
            String r = nan(x, path + "[]");
            if (!r.isEmpty()) return r;
        }
        return "";
    }

    private static Object resource(String name) throws IOException {
        try (InputStream in = EngineTests.class.getResourceAsStream(name)) {
            if (in == null) throw new IOException("нет файла " + name + ": node tools/trace.js --golden");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[8192];
            for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
            return Json.parse(out.toString("UTF-8"));
        }
    }

    // ---- завоз

    private static void delivery() {
        part("way");
        Game g = start(0);
        double fastest = 1e12;
        int back = 0, off = 0;
        for (Way w : CONTENT.ways) {
            double before = 0;
            for (long t = T0; t < T0 + 9 * D; t += 7 * MIN) {
                double at = g.delivery.arrival(w, t), hour = g.time.hour(at);
                fastest = Math.min(fastest, at - t);
                if (at < before) back++;
                before = at;
                boolean onTime = false;
                for (int h : w.hours) onTime |= h == hour;
                if (!onTime) off++;
            }
        }
        ok("ничего не приезжает раньше 90 минут, рейсы в свои часы, позже заказала, не раньше приедет", fastest >= 1.5 * H && back == 0 && off == 0, "самое быстрое " + fastest / MIN + " мин");

        Game baku = start(240);
        baku.delivery.order("t1c", way(2));
        ok("Баку: фургон в 9:00 по местному", baku.time.hour(baku.state.orders.get(0).arrivesAt) == 9, baku.delivery.coming().get(0).when);

        Game first = Game.create(CONTENT, T0, 5, t -> 0);
        first.delivery.order("t1c", way(0));
        ok("первый заказ за 45 минут", first.state.orders.get(0).arrivesAt - first.state.now == 45 * MIN, "");
        first.delivery.order("t1c", way(0));
        ok("второй уже обычный", first.state.orders.size() < 2 || first.state.orders.get(1).arrivesAt - first.state.now >= 90 * MIN, first.state.orders.size() + " заказа");

        ok("новинок на городском складе нет", !g.delivery.order("t2a", way(1)) && g.delivery.order("t1a", way(1)), "");
        g.delivery.order("t1c", way(3));
        List<Delivery.Coming> coming = g.delivery.coming();
        ok("календарь по порядку", coming.size() == 2 && coming.get(0).arrivesAt < coming.get(1).arrivesAt, coming.get(0).way.name + " " + coming.get(0).when + "; " + coming.get(1).way.name + " " + coming.get(1).when);

        step(g, g.state.now, T0 + 40 * D, false);
        int boxes = g.state.orders.size(), before = g.stock.total();
        Set<String> had = new HashSet<>(g.stock.counts().keySet());
        for (int i = boxes; i-- > 0; ) g.delivery.unpack(i, false);
        boolean fresh = true;
        List<Lot> all = new ArrayList<>(g.state.store);
        all.addAll(g.state.racks);
        for (Lot lot : all) if (lot != null && g.stock.fresh(lot, g.state.now) != 1 && !had.contains(lot.garment)) fresh = false;
        ok("коробки простояли месяц и целы, вещи свежие", boxes == 2 && g.stock.total() - before > 8 && fresh, g.stock.total() - before + " шт.");

        Game empty = Game.create(CONTENT, T0, 3, t -> 0);
        empty.time.setTimeZone(0);
        Collections.fill(empty.state.racks, null);
        empty.state.store.clear();
        empty.state.lastOnRack.put(0, "t1a");
        empty.state.lastOnRack.put(1, "t1b");
        empty.state.lastOnRack.put(2, "t1c");
        empty.state.coins = 0;
        int[] lines = {0};
        empty.setListener(new ShopListener() { @Override public void onVisitorLeft(String wanted, Content.Garment missed, boolean bare, String line) { if (line != null) lines[0]++; } });
        for (long t = T0; t < T0 + 3 * D; t += 5 * MIN) empty.advance(t, false);
        GameState.Counters n = empty.state.total;
        ok("пустая лавка: потери считаются, людям есть что сказать", n.lost > 3 && n.emptyShop == n.lost && lines[0] > 0 && n.sold == 0, "упущено " + n.lost + " на " + n.lostValue + ", репутация " + empty.state.reputation);
    }

    // ---- часы

    private static Game withOrder() {
        Game g = start(0);
        g.advance(T0 + H, true);
        g.delivery.order("t1c", way(2));
        return g;
    }

    private static void clock() {
        part("clock");
        Game honest = withOrder();
        step(honest, T0 + H, T0 + 30 * H, false);
        {
            Game g = withOrder();
            double done = g.state.orders.get(0).arrivesAt;
            g.advance(T0 + H + 3 * D, false);
            int sold = g.state.total.sold;
            double coins = g.state.coins;
            g.advance(T0 + H + 10 * MIN, false);
            ok("вперед на 3 дня и назад: лавка замерла", g.clock.frozen() && g.state.total.sold == sold && g.state.coins == coins, g.clock.message());
            step(g, T0 + H, T0 + 20 * H, true);
            ok("пока ждет, ничего не прибавилось", g.state.total.sold == sold && g.state.coins == coins && g.state.orders.get(0).arrivesAt == done, "");
            step(g, T0 + 20 * H, T0 + 26 * H, false);
            ok("через сутки ожила, часы сошлись", !g.clock.frozen() && Math.abs(g.state.now - T0 - 26 * H) < MIN && sick(g).isEmpty(), sick(g));
        }
        {
            Game g = withOrder();
            g.advance(T0 + 6 * H, false);
            step(g, T0 + 2 * H, T0 + 30 * H, false);
            ok("вперед на 5 часов и назад: к концу следующего дня все как у честной", Math.abs(g.state.total.sold - honest.state.total.sold) <= 4 && g.state.now == honest.state.now, g.state.total.sold + " против " + honest.state.total.sold);
        }
        {
            Game g = withOrder();
            long up = 10_000_000;
            g.advance(T0 + H, up, "b", true);
            g.advance(T0 + H + MIN, up + MIN, "b", true);
            g.advance(T0 + 3 * D, up + 2 * MIN, "b", true);
            ok("скачок вперед при живом счетчике: завоз не приехал", g.state.now < T0 + 1.2 * H && g.state.orders.get(0).arrivesAt > g.state.now && g.clock.lagging(), g.clock.message());
            g.advance(T0 + H + 5 * MIN, up + 5 * MIN, "b", true);
            ok("часы вернули: идет дальше без заморозки", !g.clock.frozen() && !g.clock.lagging() && Math.abs(g.state.now - T0 - H - 5 * MIN) < 20_000, "");
        }
        {
            Game g = withOrder();
            g.advance(T0 + H, H, "b", true);
            g.advance(T0 + 5 * H, H + MIN, "b", true);
            for (int k = 1; k < 14 * 12; k++) g.advance(T0 + 5 * H + k * 5 * MIN, H + MIN + k * 5 * MIN, "b", false);
            ok("часы и правда стояли неверно: через 12 часов поверили", !g.clock.lagging() && Math.abs(g.state.now - (T0 + 5 * H + 167 * 5 * MIN)) < MIN, "");
        }
        {
            Game g = withOrder();
            for (int i = 0; i < 40; i++) {
                g.advance(T0 + H + 2 * D, false);
                g.advance(T0 + H + i * MIN, false);
            }
            ok("туда-сюда 40 раз: прибавки только за первый скачок", g.state.now <= T0 + H + 2 * D + MIN && g.state.total.sold < 20 && sick(g).isEmpty(), "продано " + g.state.total.sold);
        }
        {
            Game g = withOrder();
            g.advance(T0 + H - 3 * MIN, true);
            ok("сеть поправила часы на 3 минуты: незаметно", !g.clock.frozen(), "");
            double done = g.state.orders.get(0).arrivesAt;
            g.time.setTimeZone(600);
            ok("перелет в другой пояс: завоз не сдвинулся", g.state.orders.get(0).arrivesAt == done && !g.clock.frozen(), g.delivery.coming().get(0).when);
            step(g, T0 + H, done + H, false);
            ok("и приехал", g.state.orders.get(0).arrivesAt <= g.state.now, "");
        }
        {
            Game g = withOrder(), moved = copy(g);
            moved.clock.shift(7 * H);
            ok("сдвиг: сроки те же", moved.state.orders.get(0).arrivesAt - moved.state.now == g.state.orders.get(0).arrivesAt - g.state.now && moved.state.nextBillAt - moved.state.now == g.state.nextBillAt - g.state.now
                    && moved.state.now == g.state.now + 7 * H && moved.state.coins == g.state.coins && moved.state.rng == g.state.rng, "");
        }
        {
            TimeZone berlin = TimeZone.getTimeZone("Europe/Berlin");
            long eve = 1806145200000L; // 27 марта 2027, 11:00 по Гринвичу
            Game g = Game.create(CONTENT, eve, 5, t -> berlin.getOffset(t) / 60000);
            g.state.total.orders = 1;
            double at = g.delivery.arrival(way(2), eve);
            ok("ночь перевода часов: фургон в 9 по новому времени", g.time.hour(at) == 9 && at == eve + 20 * H && berlin.getOffset((long) at) == 2 * H, g.time.when(at, eve, true));
        }
    }

    // ---- сохранения

    private static void oldSaves() throws IOException {
        part("old");
        int number = 0;
        for (Object tree : (List<?>) resource("old-saves.json")) {
            Map<?, ?> was = (Map<?, ?>) tree;
            Game g = Game.load(CONTENT, Json.write(was), t -> 0);
            int level = g.state.level, closet = g.state.closet.size(), owned = g.state.owned.size(), orders = g.state.orders.size();
            double reputation = g.state.reputation;
            List<Double> arrivals = arrivals(g);
            g.advance((long) g.state.now + MIN, true);
            boolean same = g.state.version == GameState.VERSION && g.state.level >= level && g.state.reputation >= reputation - 3 && g.state.closet.size() == closet && g.state.owned.size() == owned && g.state.orders.size() == orders && arrivals(g).equals(arrivals);
            String sick = sick(g);
            Bot bot = Bot.play(CONTENT, number % 7, 30, Bot.Options.of(3), g, null);
            ok("сохранение первой версии " + number++ + ": все на месте, месяц дальше", same && sick.isEmpty() && sick(bot.game).isEmpty(), "ур " + level + " → " + bot.game.state.level + ", монет " + Math.round(bot.game.state.coins) + " " + sick + sick(bot.game));
        }
        Game g = Game.create(CONTENT, T0, 1, t -> 0);
        String before = g.save();
        ok("новое сохранение не трогаем", copy(g).save().equals(before), "");
    }

    private static List<Double> arrivals(Game g) { List<Double> out = new ArrayList<>(); for (Order o : g.state.orders) out.add(o.arrivesAt); return out; }

    private static void saves() {
        part("save");
        for (int rhythm : new int[] {1, 3}) {
            // одна игра идет без остановки, другая каждый день сохраняется и открывается заново
            Game one = Bot.play(CONTENT, rhythm, 30, Bot.Options.of(13)).game, two = copy(one);
            ok("открылась такой же", one.save().equals(two.save()), one.save().length() / 1024 + " КБ");
            for (int d = 1; d <= 20; d++) {
                long t = (long) one.state.now + D;
                one.advance(t, d % 3 == 0);
                two.advance(t, d % 3 == 0);
                two = copy(two);
            }
            ok("двадцать дней с перезапуском каждый день: то же самое", one.save().equals(two.save()), "");
        }
        boolean thrown = false;
        try {
            Game.load(CONTENT, "{\"v\":2,\"coins\":12", t -> 0);
        } catch (IllegalArgumentException e) {
            thrown = true;
        }
        ok("оборванный файл: понятная ошибка", thrown, "");
    }

    private static void sameSeed() {
        part("same");
        for (int i : new int[] {1, 6, 7}) {
            String a = Bot.play(CONTENT, i, 45, Bot.Options.of(11)).game.save(), b = Bot.play(CONTENT, i, 45, Bot.Options.of(11)).game.save(), c = Bot.play(CONTENT, i, 45, Bot.Options.of(12)).game.save();
            ok("одно зерно, одна игра: " + Bot.RHYTHMS.get(i).name, a.equals(b) && !a.equals(c), "");
        }
        Game g = Bot.play(CONTENT, 1, 20, Bot.Options.of(5)).game, a = copy(g), b = copy(g);
        long t0 = (long) g.state.now;
        a.advance(t0 + 8 * H, false);
        for (long t = t0; t <= t0 + 8 * H; t += 10_000) b.advance(t, false);
        ok("одним куском и по 10 секунд: разница только в долях", Math.abs(a.state.total.sold - b.state.total.sold) <= 12, a.state.total.sold - g.state.total.sold + " и " + (b.state.total.sold - g.state.total.sold));
    }

    // ---- подсказки

    private static void hints() {
        part("hint");
        List<Double> errors = new ArrayList<>();
        for (int rhythm : new int[] {0, 1, 2, 5}) for (int seed : new int[] {7, 11, 23}) Bot.play(CONTENT, rhythm, 60, Bot.Options.of(seed), null, (game, day) -> { if (day % 9 == 5) compareHints(copy(game), errors); });
        Collections.sort(errors);
        int all = errors.size(), close = 0;
        for (double e : errors) if (Math.abs(e) <= 1) close++;
        ok("подсказка «кончится примерно в четверг»: не дальше дня в большинстве случаев", close > all * .5, "в пределах дня " + Math.round(100.0 * close / all) + "% из " + all + ", медиана ошибки " + errors.get(all / 2));
    }

    /** Пять раз проиграть двенадцать дней без завоза и посмотреть, когда модель кончилась на самом деле. */
    private static void compareHints(Game g, List<Double> errors) {
        g.state.byHandPerDay = 0;
        List<Delivery.Hint> hints = new ArrayList<>();
        for (Delivery.Hint h : g.delivery.hints()) if (h.count > 0 && h.endsAt != 0 && h.daysLeft < 9 && g.stock.onRack(h.garment)) hints.add(h);
        List<Map<String, Double>> futures = new ArrayList<>();
        for (int k = 0; k < 5; k++) {
            Game z = copy(g);
            z.state.rng += k * 77777;
            z.state.orders.clear();
            z.state.sewing.clear();
            Map<String, Double> gone = new HashMap<>();
            long t = (long) z.state.now;
            for (long u = t; u < t + 12 * D; u += H) {
                z.advance(u, false);
                for (Delivery.Hint h : hints) if (!gone.containsKey(h.garment) && z.stock.have(h.garment) == 0) gone.put(h.garment, (u - t) / (double) D);
            }
            futures.add(gone);
        }
        for (Delivery.Hint h : hints) {
            List<Double> days = new ArrayList<>();
            for (Map<String, Double> f : futures) days.add(f.getOrDefault(h.garment, 12.0));
            Collections.sort(days);
            errors.add(h.daysLeft - days.get(2));
        }
    }

    // ---- боты

    /** Боты на Java должны кончить ровно там же, где на JavaScript. */
    private static void golden() throws IOException {
        part("golden");
        for (Object row : (List<?>) resource("golden.json")) {
            Map<?, ?> run = (Map<?, ?>) row, js = (Map<?, ?>) run.get("keys"), o = (Map<?, ?>) run.get("options");
            Bot.Options options = Bot.Options.of(((Number) run.get("seed")).intValue());
            if (o.containsKey("strat")) options.strategy = (String) o.get("strat");
            if (o.containsKey("living")) options.living = (String) o.get("living");
            if (o.containsKey("skill")) options.skill = ((Number) o.get("skill")).doubleValue();
            if (o.containsKey("tz")) options.zone = ((Number) o.get("tz")).intValue();
            options.sloppy = o.containsKey("sloppy");
            options.neverKeeps = o.containsKey("nowear");
            options.bad = pair(o.get("bad"));
            options.away = pair(o.get("away"));
            int rhythm = ((Number) run.get("player")).intValue(), days = ((Number) run.get("days")).intValue();
            GameState s = Bot.play(CONTENT, rhythm, days, options).game.state;
            String diff = new Compare().diff("", "", js, TraceCheck.named(TraceCheck.keys(s)));
            ok(Bot.RHYTHMS.get(rhythm).name + ", зерно " + options.seed + ", " + days + " дней " + Json.write(o), diff == null, diff == null ? "уровень " + s.level + ", продано " + s.total.sold : diff);
        }
    }

    private static int[] pair(Object o) { return o == null ? null : new int[] {((Number) ((List<?>) o).get(0)).intValue(), ((Number) ((List<?>) o).get(1)).intValue()}; }

    private static void longRuns() {
        part("nan");
        for (int i = 0; i < Bot.RHYTHMS.size(); i++) for (int seed : new int[] {3, 99}) {
            String[] sick = {""};
            Bot bot = Bot.play(CONTENT, i, 180, Bot.Options.of(seed), null, (game, day) -> {
                if (sick[0].isEmpty() && !sick(game).isEmpty()) sick[0] = "день " + day + " " + sick(game);
                for (Delivery.Hint h : game.delivery.hints()) if (sick[0].isEmpty() && (!(h.perDay >= 0) || !(h.daysLeft >= 0))) sick[0] = "подсказка " + h.garment;
            });
            if (sick[0].isEmpty() && bot.mostPeople > 8) sick[0] = "толпа";
            ok(Bot.RHYTHMS.get(i).name + " " + seed + ", 180 дней без сбоев и минусов", sick[0].isEmpty(), sick[0]);
        }
    }
}
