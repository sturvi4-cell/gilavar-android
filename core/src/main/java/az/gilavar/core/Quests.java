package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Saga;
import az.gilavar.core.Content.Step;
import az.gilavar.core.GameState.SagaRun;

/** Большие дела: двенадцать историй по три шага. Сколько нужно, считается от того, сколько ты продаешь сама. */
public final class Quests extends Part {
    Quests(Game game) { super(game); }

    /** Где сейчас история. */
    public static final class View {
        public final Saga saga;
        /** Номер шага с нуля и сам шаг. */
        public final int index;
        public final Step step;
        /** Не ноль: следующий шаг начнется тогда, остальное пока пусто. */
        public final double waitUntil;
        public final double done, need;
        public final boolean ready;
        View(Saga saga, int index, double waitUntil, double done, double need, boolean ready) {
            this.saga = saga;
            this.index = index;
            this.step = saga.steps.get(index);
            this.waitUntil = waitUntil;
            this.done = done;
            this.need = need;
            this.ready = ready;
        }
    }

    /** Шаг закрыт: что вышло и награда. */
    public static final class Closed {
        public final Saga saga;
        public final String text;
        public final boolean last;
        public final int ribbons;
        public final double coins;
        Closed(Saga saga, String text, boolean last, int ribbons, double coins) { this.saga = saga; this.text = text; this.last = last; this.ribbons = ribbons; this.coins = coins; }
    }

    double goal(Step s) {
        switch (s.kind) {
            case "sold":
                double perDay = state.soldPerDay != 0 ? state.soldPerDay : state.total.sold / Math.max(1, (state.now - state.startedAt) / DAY);
                return Math.max(6, Math.round(perDay * s.amount));
            case "pay": return Math.max(500, Math.round(game.life.budget() * s.amount / 100) * 100);
            case "star3": return Math.max(s.amount, Math.round(state.bestLooksPerDay * s.amount * .5));
            case "sew": return Math.max(s.amount, Math.round(state.sewnPerDay * s.amount * .6));
            default: return s.amount;
        }
    }

    double counter(Step s) {
        switch (s.kind) {
            case "window": return state.total.windowDays;
            case "sold": return state.soldByStyle.getOrDefault(s.arg, 0);
            case "pay": return 0;
            case "star3": return state.total.bestLooks;
            case "sew": return state.total.sewn;
            case "show": return state.total.shows;
            case "deal": return state.total.deals;
            case "photo": return state.total.photos;
            default: throw new IllegalStateException("неизвестный шаг " + s.kind);
        }
    }

    private SagaRun begin(int index) {
        Step s = content.sagas.get(state.sagaIndex).steps.get(index);
        SagaRun run = new SagaRun();
        run.step = index;
        run.from = counter(s);
        run.need = goal(s);
        run.fresh = true;
        return run;
    }

    void tick(double t) {
        if (state.saga != null && state.saga.startsAt != 0 && t >= state.saga.startsAt) state.saga = begin(state.saga.step);
        if (state.level >= SAGA_LEVEL && state.saga == null && state.sagaIndex < content.sagas.size() && t >= state.nextSagaAt) state.saga = begin(0);
    }

    /** null, если истории сейчас нет. */
    public View current() {
        SagaRun run = state.saga;
        if (run == null) return null;
        Saga saga = content.sagas.get(state.sagaIndex);
        if (run.startsAt != 0) return new View(saga, run.step, run.startsAt, 0, 0, false);
        Step s = saga.steps.get(run.step);
        boolean pay = s.kind.equals("pay");
        double done = pay ? 0 : Math.min(run.need, counter(s) - run.from);
        return new View(saga, run.step, 0, done, run.need, pay ? state.coins >= run.need : done >= run.need);
    }

    /** Шаг показан игроку впервые; экран снимает отметку через {@link #seen}. */
    public boolean isFresh() { return state.saga != null && state.saga.fresh; }
    public void seen() { if (state.saga != null) state.saga.fresh = false; }

    /** Закрыть выполненный шаг; null, если он еще не готов. Шаг с оплатой спишет деньги. */
    public Closed finishStep() {
        View v = current();
        if (v == null || !v.ready) return null;
        if (v.step.kind.equals("pay")) {
            state.coins -= v.need;
            state.book.upgrades += v.need;
        }
        state.eventAt = state.now;
        boolean last = v.index == 2;
        int ribbons = last ? 6 : 2;
        double coins = last ? Math.round(game.life.budget() * .5) : 0;
        state.ribbons += ribbons;
        if (coins > 0) game.progress.gain(coins, coins * .15);
        game.reputation.add(last ? 4 : 1);
        if (last) {
            state.sagasDone.put(v.saga.id, state.now);
            state.sagaIndex++;
            state.saga = null;
            state.nextSagaAt = state.now + 42 * HOUR;
        } else {
            SagaRun next = new SagaRun();
            next.step = v.index + 1;
            next.startsAt = state.now + 18 * HOUR;
            state.saga = next;
        }
        return new Closed(v.saga, v.step.text, last, ribbons, coins);
    }
}
