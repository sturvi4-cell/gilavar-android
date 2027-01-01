package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Choice;
import az.gilavar.core.Content.Property;
import az.gilavar.core.Content.Rent;
import az.gilavar.core.GameState.Book;
import az.gilavar.core.GameState.SurpriseRun;

import java.util.ArrayList;
import java.util.List;

/**
 * Жизнь хозяйки: два кошелька. Из выручки доля идет ей, из ее кошелька платится жизнь.
 * Долга не бывает: нет денег, живет скромнее и устает.
 */
public final class Life extends Part {
    Life(Game game) { super(game); }

    // ---- из чего складывается

    /** Дневной бюджет: сглаженный доход за неделю, но не меньше трех вещей новой коллекции. */
    public double budget() { return Math.max(game.catalog.newestPrice() * BUDGET_MIN, state.weeklyIncome); }

    /** Насколько охотнее платят хозяйке в хорошем настроении. */
    public double charm() { return 1 + CHARM * (state.mood - 55) / 100; }

    /** Во сколько в день обходится такая жизнь (0..4). */
    public double cost(int lifeLevel) { return Math.round(budget() * LIFE_COST[lifeLevel]); }

    /** Аренда лавки и зарплата Айлы за день. */
    public double shopRent() { return Math.round(budget() * RENT); }
    public double wages() { return Math.round(budget() * WAGE * state.upgrade("help")); }

    public List<Property> owned(String type) {
        List<Property> out = new ArrayList<>();
        for (String id : state.owned.keySet()) {
            Property p = content.property(id);
            if (p != null && (type == null || p.type.equals(type))) out.add(p);
        }
        return out;
    }

    /** Самая дорогая из своих машин: на ней и ездят за товаром. */
    public Property car() {
        if (state.owned.isEmpty()) return null;
        Property best = null;
        for (Property p : owned("car")) if (best == null || p.price > best.price) best = p;
        return best;
    }

    /** Где живет сейчас. */
    public Content.Home home() { return state.livesIn.isEmpty() ? content.rent(state.rent) : content.property(state.livesIn); }

    /** За съемное жилье в день; в своем доме ноль. */
    public double homeRent() { return state.livesIn.isEmpty() ? content.rent(state.rent).perDay : 0; }

    public double upkeep() {
        double sum = 0;
        for (Property p : owned(null)) sum += p.price * p.dailyKeep;
        return Math.round(sum);
    }

    public double weeklyTax() {
        double sum = 0;
        for (Property p : owned(null)) sum += p.price * p.weeklyTax;
        return Math.round(sum);
    }

    /** Через сколько миллисекунд закроется неделя и придет налог. */
    public double untilTax() { return state.book.from + 7 * DAY - state.now; }

    /** К какому настроению ведет такая жизнь. */
    public double moodGoal(int lifeLevel) {
        Property car = car();
        return Math.min(100, Math.max(0, LIFE_MOOD[lifeLevel] + home().mood() + (car != null ? car.mood : 0)));
    }

    // ---- сутки и неделя

    /** Закрыть сутки. t: когда они кончились. */
    void closeDay(double t) {
        cityForgets();
        payForShop();
        updatePace(t);

        boolean away = t - state.onlineAt > AWAY_HOURS * HOUR;
        if (!away) payForHome(t);
        int asLived = away ? Math.min(state.lifeLevel, 1) : state.lifeLevel;
        while (asLived > 0 && state.purse < cost(asLived)) asLived--;
        double spent = Math.min(Math.floor(state.purse), cost(asLived));
        boolean poor = spent < cost(0) * .7;
        state.purse -= spent;
        state.book.living += spent;
        state.livedAs = poor ? -1 : asLived;
        state.mood += ((poor ? 12 : moodGoal(asLived)) - state.mood) * MOOD_SPEED;
        state.mood = Math.max(5, Math.min(100, state.mood));

        if (t - state.book.from >= 7 * DAY - 1e3) closeWeek(t, away);
        else if (!away && state.taxDue != 0) payTax();
    }

    /** Постоянные понемногу отвыкают, плохая репутация забывается, старые потери тоже. */
    private void cityForgets() {
        state.regulars *= REGULAR_KEEP;
        if (state.reputation < REP_FORGIVE_BELOW) state.reputation += (REP_FORGIVE_BELOW - state.reputation) * REP_DRIFT;
        state.byHandPerDay = state.byHandKnown ? state.byHandPerDay * .75 + state.byHandToday * .25 : state.byHandToday;
        state.byHandKnown = true;
        state.byHandToday = 0;
        state.lostByGarment.replaceAll((id, n) -> n * .8);
        state.lostByGarment.values().removeIf(n -> n < .3);
    }

    private void payForShop() {
        double rentDue = shopRent(), wageDue = wages(), had = state.coins;
        double rent = Math.min(state.coins, rentDue);
        state.coins -= rent;
        state.book.rent += rent;
        double wage = Math.min(state.coins, wageDue);
        state.coins -= wage;
        state.book.wage += wage;
        if (rent < rentDue * .5 && had < rentDue) game.reputation.add(-1, REP_FLOOR);
    }

    /** Сглаженный темп: продано, лучших образов и партий в день. По нему считаются большие дела. */
    private void updatePace(double t) {
        int soldToday = state.total.sold - state.soldBefore;
        state.soldPerDay = state.soldPerDay != 0 ? state.soldPerDay * .85 + soldToday * .15 : state.total.sold / Math.max(1, (t - state.startedAt) / DAY);
        state.soldBefore = state.total.sold;
        int looksBefore = state.dayStart != null ? state.dayStart.bestLooks : state.total.bestLooks, sewnBefore = state.dayStart != null ? state.dayStart.sewn : state.total.sewn;
        state.bestLooksPerDay = state.bestLooksPerDay * .85 + (state.total.bestLooks - looksBefore) * .15;
        state.sewnPerDay = state.sewnPerDay * .85 + (state.total.sewn - sewnBefore) * .15;
        state.dayStart = new GameState.DayStart();
        state.dayStart.bestLooks = state.total.bestLooks;
        state.dayStart.sewn = state.total.sewn;
    }

    /** Жилье. Вторая просрочка подряд на съемном: переезд туда, где дешевле. */
    private void payForHome(double t) {
        double due = homeRent() + upkeep(), paid = Math.min(Math.floor(state.purse), due);
        state.purse -= paid;
        state.book.home += paid;
        if (paid >= due) {
            state.lateRent = 0;
            return;
        }
        state.lateRent++;
        if (state.lateRent < 2 || !state.livesIn.isEmpty()) {
            state.mood -= 3;
            return;
        }
        int i = content.rents.indexOf(content.rent(state.rent));
        if (i > 0) {
            Rent cheaper = content.rents.get(i - 1);
            state.rent = cheaper.id;
            state.mood -= 8;
            GameState.Trouble trouble = new GameState.Trouble("move", t);
            trouble.name = cheaper.name;
            state.troubles.add(trouble);
        }
        state.lateRent = 0;
    }

    private void closeWeek(double t, boolean away) {
        double perDay = (state.total.earned - state.earnedBefore) / 7;
        state.earnedBefore = state.total.earned;
        state.weeklyIncome = Math.round(state.weeklyIncome != 0 ? state.weeklyIncome * .35 + perDay * .65 : perDay);
        state.taxDue = away ? Math.max(state.taxDue, weeklyTax()) : state.taxDue + weeklyTax();
        if (!away) payTax();
        Book closed = state.book;
        closed.to = t;
        closed.coins = Math.round(state.coins);
        closed.purse = Math.round(state.purse);
        closed.mood = Math.round(state.mood);
        state.oldBooks.add(0, closed);
        if (state.oldBooks.size() > 26) state.oldBooks.remove(26);
        state.book = new Book(t);
        state.statementReady = true;
    }

    /** Налог: сначала из кошелька, потом из лавки. Чего не хватило, прощается, но стоит репутации. */
    private void payTax() {
        double own = Math.min(Math.floor(state.purse), state.taxDue);
        state.purse -= own;
        double rest = state.taxDue - own, fromShop = Math.min(Math.floor(state.coins), rest);
        state.coins -= fromShop;
        rest -= fromShop;
        state.book.tax += own + fromShop;
        state.book.draw += fromShop;
        if (rest > state.taxDue * .1) {
            game.reputation.add(-4);
            state.troubles.add(new GameState.Trouble("tax", state.now));
        }
        state.taxDue = 0;
    }

    // ---- решения

    /** Переложить деньги: больше нуля из лавки себе, меньше нуля обратно. Возвращает, сколько вышло. */
    public double move(double amount) {
        double n = Math.round(amount);
        if (n > 0) {
            n = Math.min(n, Math.floor(state.coins));
            state.coins -= n;
            state.purse += n;
            state.book.draw += n;
        } else {
            n = -Math.min(-n, Math.floor(state.purse));
            state.coins -= n;
            state.purse += n;
            state.book.returned -= n;
        }
        return n;
    }

    /** Какую долю выручки брать себе, от 0 до 1. */
    public void setPay(double share) { state.pay = Math.max(0, Math.min(1, share)); }

    /** Выбрать, как жить (0..4). Возвращает, во сколько это обойдется в день. */
    public double setLifeLevel(int level) {
        state.lifeLevel = Math.max(0, Math.min(4, level));
        return cost(state.lifeLevel);
    }

    /** Снять жилье. Нужно денег на два дня, первый платится сразу. */
    public boolean rentHome(String id) {
        Rent r = content.rent(id);
        if (r == null || state.level < r.level || state.purse < r.perDay * 2) return false;
        double oldMood = home().mood();
        state.purse -= r.perDay;
        state.book.home += r.perDay;
        state.rent = id;
        state.livesIn = "";
        if (r.mood > oldMood) state.mood = Math.min(100, state.mood + 5);
        return true;
    }

    public boolean canBuy(Property p) { return state.level >= p.level && state.purse >= p.price && !state.owned.containsKey(p.id); }

    /** Сколько вернется при продаже; сколько стоит держать в неделю. */
    public double resale(Property p) { return Math.round(p.price * p.resale); }
    public double weeklyCost(Property p) { return Math.round(p.price * (p.weeklyTax + p.dailyKeep * 7)); }

    /** Купить дом или машину из своего кошелька. В новый дом переезжает сразу. */
    public boolean buy(String id) {
        Property p = content.property(id);
        if (p == null || !canBuy(p)) return false;
        state.purse -= p.price;
        state.book.property += p.price;
        state.eventAt = state.now;
        state.owned.put(id, state.now);
        if (p.type.equals("home")) state.livesIn = id;
        state.mood = Math.min(100, state.mood + p.joy);
        return true;
    }

    /** Продать. Если жила там, переезжает в лучший из оставшихся домов или в съемное. Возвращает вырученное. */
    public double sell(String id) {
        Property p = content.property(id);
        if (p == null || state.owned.remove(id) == null) return 0;
        double money = resale(p);
        state.purse += money;
        state.book.property -= money;
        state.mood = Math.max(5, state.mood - 3);
        if (state.livesIn.equals(id)) {
            Property best = null;
            for (Property h : owned("home")) if (best == null || h.mood > best.mood) best = h;
            state.livesIn = best == null ? "" : best.id;
        }
        return money;
    }

    /** Переехать в свой дом; пустая строка: в съемное. */
    public boolean liveIn(String id) {
        if (!id.isEmpty() && !state.owned.containsKey(id)) return false;
        state.livesIn = id;
        return true;
    }

    // ---- сюрпризы

    /** Что вышло из решения. */
    public static final class Outcome {
        public final double paid;
        public final Choice choice;
        Outcome(double paid, Choice choice) { this.paid = paid; this.choice = choice; }
    }

    /** Какой сюрприз ждет решения; null, если никакой. */
    public Content.Surprise surprise() { return state.surprise == null ? null : content.surprises.get(state.surprise.index); }

    public double choiceCost(Choice c) { return Math.round((state.surprise != null ? state.surprise.budget : budget()) * c.costK); }

    /** Сюрприз ждет четыре дня, потом проходит по самому скромному варианту. Новые приходят, только если хозяйка бывает в лавке. */
    void surprises(double t) {
        if (state.surprise != null) {
            if (t - state.surprise.at > 4 * DAY) choose(surprise().choices.size() - 1);
            return;
        }
        if (t < state.nextSurpriseAt || t - state.onlineAt > AWAY_HOURS * HOUR) return;
        SurpriseRun run = new SurpriseRun();
        run.index = (int) ((state.surpriseCount * 5 + state.startedAt % 7) % content.surprises.size());
        run.at = t;
        run.budget = budget();
        state.surpriseCount++;
        state.surprise = run;
    }

    /** Решить. null: сюрприза нет или не хватает денег в кошельке. */
    public Outcome choose(int index) {
        Content.Surprise surprise = surprise();
        if (surprise == null || index < 0 || index >= surprise.choices.size()) return null;
        Choice c = surprise.choices.get(index);
        double cost = choiceCost(c);
        if (state.purse < cost) return null;
        state.purse -= cost;
        state.book.events += cost;
        state.mood = Math.max(0, Math.min(100, state.mood + c.mood));
        state.surprise = null;
        state.nextSurpriseAt = state.now + (EVENT_HOURS + game.rnd.next() * EVENT_SPREAD) * HOUR;
        if (c.gift != null) give(c.gift);
        return new Outcome(cost, c);
    }

    private void give(Content.Gift gift) {
        switch (gift.kind) {
            case "hearts": state.hearts.merge(gift.who, (int) gift.amount, Integer::sum); break;
            case "rep": game.reputation.add(gift.amount); break;
            case "scraps": state.scraps += (int) gift.amount; break;
            case "crowd": state.crowd += gift.amount; break;
            case "deal":
                if (state.deal == null || !state.deal.taken) state.nextDealAt = Math.min(state.nextDealAt, state.now + MINUTE);
                break;
            default: throw new IllegalStateException("неизвестный подарок " + gift.kind);
        }
    }
}
