package az.gilavar.core;

import java.util.List;

/**
 * Случайность (mulberry32). Зерно живет в сохранении, поэтому одна и та же лавка всегда продолжается одинаково,
 * а числа совпадают с веб-версией до бита.
 */
final class Rnd {
    private final GameState state;

    Rnd(GameState state) { this.state = state; }

    /** Число от 0 (включая) до 1 (не включая). */
    double next() {
        int t = state.rng += 0x6D2B79F5;
        t = (t ^ t >>> 15) * (1 | t);
        t = t + (t ^ t >>> 7) * (61 | t) ^ t;
        return ((t ^ t >>> 14) & 0xFFFFFFFFL) / 4294967296.0;
    }

    int below(int n) { return (int) (next() * n); }

    <X> X pick(List<X> list) { return list.get(below(list.size())); }
}
