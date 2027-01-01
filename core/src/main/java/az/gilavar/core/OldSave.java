package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Step;
import az.gilavar.core.GameState.Book;
import az.gilavar.core.GameState.Deal;
import az.gilavar.core.GameState.Lot;
import az.gilavar.core.GameState.Order;
import az.gilavar.core.GameState.Pack;
import az.gilavar.core.GameState.SagaRun;

import java.util.Map;

/**
 * Перевод сохранения первой версии. Там штук было раз в шесть больше, а деньги другого масштаба.
 * Уровень, звезды, люди, дом и репутация остаются, заказы в пути приедут тогда, когда было обещано.
 */
final class OldSave {
    private OldSave() {}

    private static final int[] STARS_V1 = {40, 160, 500, 1500, 4000};
    /** Прежний способ завоза: нынешний. */
    private static final int[] WAYS_V1 = {0, 2, 3, 4, 4};

    private static double incomeV1(int level) { return Math.min(9e5, 1000 * StrictMath.pow(1.21, level)); }

    private static double xpToNextV1(int level) {
        double boost = level < 27 ? 1.7 : Math.max(1.1, 1.7 - (level - 26) * .1);
        return Math.round(.24 * (.12 + StrictMath.pow(level / 17.0, 2.6)) * Math.min(1e6, incomeV1(level) * boost) * Math.min(1, .24 + level / 15.0));
    }

    /** Новая игра с тем же началом: из нее берется все, чего в старом сохранении не было. */
    static GameState blank(Content content, Map<String, Object> tree, TimeZoneRule zone) {
        Object start = tree.get("start");
        GameState s = Game.create(content, start instanceof Number ? ((Number) start).longValue() : 0, 1, zone).state;
        s.version = 1;
        s.clock = null;
        return s;
    }

    static void migrate(Game game, double wall) {
        GameState s = game.state;
        int level = s.level;
        double k = game.content.income(level) / incomeV1(level), t = s.now;

        s.xp = Math.floor(Math.min(.98, s.xp / xpToNextV1(level)) * game.progress.xpToNext(level));
        money(s, k);
        stock(game);
        sales(game, t);
        orders(s, k);
        if (s.deal != null) deal(s.deal, game.catalog.newestPrice());
        saga(game);

        s.clock = new GameState.ClockMemory(Math.max(wall, t), t);
        s.version = GameState.VERSION;
        s.migrated = true;
    }

    private static void money(GameState s, double k) {
        s.coins = Math.round(s.coins * k);
        s.purse = Math.round(s.purse * k);
        s.taxDue = Math.round(s.taxDue * k);
        s.weeklyIncome = Math.round(s.weeklyIncome * k);
        s.earnedBefore = Math.round(s.earnedBefore * k);
        s.total.earned = Math.round(s.total.earned * k);
        s.total.spent = Math.round(s.total.spent * k);
        s.total.burn = Math.round(s.total.burn * k);
        book(s.book, k);
        for (Book b : s.oldBooks) book(b, k);
        for (GameState.Return r : s.returns) r.money = Math.round(r.money * k);
        for (GameState.Trouble x : s.troubles) {
            x.money = Math.round(x.money * k);
            x.fine = Math.round(x.fine * k);
        }
        if (s.surprise != null) s.surprise.budget = Math.round(s.surprise.budget * k);
    }

    private static void book(Book b, double k) {
        b.sales = Math.round(b.sales * k);
        b.goods = Math.round(b.goods * k);
        b.rent = Math.round(b.rent * k);
        b.wage = Math.round(b.wage * k);
        b.upgrades = Math.round(b.upgrades * k);
        b.draw = Math.round(b.draw * k);
        b.living = Math.round(b.living * k);
        b.clothes = Math.round(b.clothes * k);
        b.events = Math.round(b.events * k);
        b.home = Math.round(b.home * k);
        b.tax = Math.round(b.tax * k);
        b.property = Math.round(b.property * k);
        b.returned = Math.round(b.returned * k);
        b.coins = Math.round(b.coins * k);
        b.purse = Math.round(b.purse * k);
    }

    private static int fewer(int n, double times) { return n > 0 ? (int) Math.max(1, Math.round(n / times)) : 0; }

    private static void stock(Game game) {
        GameState s = game.state;
        for (int i = 0; i < s.racks.size(); i++) {
            Lot lot = s.racks.get(i);
            if (lot == null || lot.count == 0) s.racks.set(i, null);
            else lot.count = Math.min(game.stock.rackCapacity(), fewer(lot.count, 6));
        }
        for (Lot lot : s.store) lot.count = fewer(lot.count, 6);
        while (game.stock.stored() > game.stock.storeCapacity()) {
            Lot most = null;
            for (Lot lot : s.store) if (most == null || lot.count > most.count) most = lot;
            most.count--;
        }
        s.store.removeIf(lot -> lot.count <= 0);
    }

    /** Звезды те же, хотя порог теперь ниже: внутри ступени сохраняется доля пути. */
    private static int soldNow(int sold) {
        int from = 0, to = 0;
        for (int i = 0; i < STARS_V1.length; i++) {
            if (sold < STARS_V1[i]) return (int) Math.floor(to + (sold - from) / (double) (STARS_V1[i] - from) * (STARS[i] - to));
            from = STARS_V1[i];
            to = STARS[i];
        }
        return (int) Math.round(to * (double) sold / from);
    }

    private static void sales(Game game, double t) {
        GameState s = game.state;
        s.soldByGarment.replaceAll((id, n) -> soldNow(n));
        s.soldByStyle.replaceAll((id, n) -> (int) Math.round(n / 20.0));
        double days = Math.max(1, (t - s.startedAt) / DAY);
        int soldBefore = s.total.sold;
        s.total.sold = 0;
        for (int n : s.soldByGarment.values()) s.total.sold += n;
        s.soldBefore = s.total.sold;
        s.saturation.clear();
        s.regulars = Math.round(game.reputation.regularsCap() * Math.min(.6, days / 60) * s.reputation / 100);
        s.crowd = Math.min(s.crowd, game.hall.waitCapacity());
        s.soldPerDay = Math.round((s.soldPerDay != 0 ? s.soldPerDay : soldBefore / days) / 25);
    }

    private static void orders(GameState s, double k) {
        for (Order o : s.orders) {
            o.way = o.way >= 0 && o.way < WAYS_V1.length ? WAYS_V1[o.way] : 2;
            for (Pack p : o.packs) p.count = fewer(p.count, 6);
            o.cost = Math.round(o.cost * k);
            o.opened = o.bonusUntil = 0;
        }
        for (GameState.Sewing x : s.sewing) x.count = fewer(x.count, 10);
        s.total.orders = Math.max(1, s.total.orders);
    }

    private static void deal(Deal d, double price) {
        double done = d.given / (double) d.need;
        d.need = Math.max(2, fewer(d.need, 6));
        d.given = (int) Math.min(d.need - 1, Math.floor(done * d.need));
        d.pay = Math.round(price * d.need * DEAL_PRICE);
        d.fine = Math.round(price * d.need * DEAL_FINE);
        if (d.taken) d.until += 2 * DAY;
        else d.days = Math.max(2, d.days);
    }

    private static void saga(Game game) {
        GameState s = game.state;
        SagaRun run = s.saga;
        if (run == null || run.startsAt != 0) return;
        Step step = game.content.sagas.get(s.sagaIndex).steps.get(run.step);
        if (step.kind.equals("pay")) run.need = game.quests.goal(step);
        if (!step.kind.equals("sold")) return;
        double done = Math.min(1, (s.soldByStyle.getOrDefault(step.arg, 0) - run.from / 20) * 20 / run.need);
        if (Double.isNaN(done)) done = 0;
        run.need = game.quests.goal(step);
        run.from = Math.round(game.quests.counter(step) - Math.max(0, done) * run.need);
    }
}
