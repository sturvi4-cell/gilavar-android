package az.gilavar.core;

import static az.gilavar.core.Balance.*;

/**
 * Часы телефона. Верим им, пока они идут вперед.
 * <ul>
 * <li>Ушли назад: лавка замирает, пока время не догонит, но не дольше суток. Потом все сроки сдвигаются разом, ничего не прибавляется.
 * <li>Прыгнули вперед: если известен счетчик с включения телефона, прыжок не засчитывается. Держится 12 часов, значит, часы и правда стояли неверно.
 * </ul>
 */
public final class PhoneClock extends Part {
    PhoneClock(Game game) { super(game); }

    /**
     * Время лавки по часам телефона.
     *
     * @param uptime миллисекунды с включения, считая сон (SystemClock.elapsedRealtime), или null
     * @param boot   номер включения (Settings.Global.BOOT_COUNT); без него счетчик не используется
     */
    double read(double wall, Long uptime, String boot) {
        if (state.clock == null) state.clock = new GameState.ClockMemory(state.now, state.now);
        GameState.ClockMemory c = state.clock;
        double grace = CLOCK_GRACE * MINUTE;
        boolean sameBoot = uptime != null && c.uptime != null && boot != null && boot.equals(c.boot) && uptime >= c.uptime;
        if (c.shop < state.now) c.shop = state.now;
        double next = wall;
        if (sameBoot || c.lagFrom != 0) {
            next = c.shop + (sameBoot ? uptime - c.uptime : Math.max(0, wall - c.wall));
            if (wall - next <= grace) {
                c.lagFrom = 0;
                if (wall >= c.shop) next = Math.max(c.shop, wall);
            } else {
                if (c.lagFrom == 0) c.lagFrom = next;
                if (next - c.lagFrom > CLOCK_LAG * HOUR) {
                    next = wall;
                    c.lagFrom = 0;
                }
            }
        }
        if (wall < c.shop) {
            next = c.shop;
            if (c.shop - wall > grace) {
                if (c.frozenFrom == 0 || wall < c.frozenFrom) c.frozenFrom = wall;
                if (wall - c.frozenFrom >= CLOCK_FREEZE * HOUR) {
                    shift(wall - c.shop);
                    next = wall;
                    c.frozenFrom = 0;
                }
            }
        } else c.frozenFrom = 0;
        c.wall = wall;
        c.uptime = uptime;
        c.boot = boot;
        c.shop = next;
        return next;
    }

    /** Сдвинуть все отметки времени разом: сроки остаются прежними. */
    void shift(double delta) {
        state.fields(new Fields.Shifter(delta));
        state.clock.shop += delta;
    }

    /** Лавка ждет, пока часы догонят. */
    public boolean frozen() { return state.clock != null && state.clock.frozenFrom != 0; }

    /** До какого времени самое большее ждать; 0, если лавка не ждет. */
    public double frozenUntil() { return frozen() ? Math.min(state.clock.shop, state.clock.frozenFrom + CLOCK_FREEZE * HOUR) : 0; }

    /** Часы убежали вперед, лавка идет по счетчику телефона. */
    public boolean lagging() { return state.clock != null && state.clock.lagFrom != 0; }

    /** Что сказать игроку; пусто, если все в порядке. */
    public String message() { return frozen() ? content.clock.get(0) : lagging() ? content.clock.get(1) : ""; }
}
