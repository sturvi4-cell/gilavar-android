package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import java.util.List;

/** Репутация, слухи и постоянные покупательницы. */
public final class Reputation extends Part {
    Reputation(Game game) { super(game); }

    /** Сдвинуть репутацию (0..100), вернуть, на сколько вышло. Вверх идет медленнее, после 70 еще вдвое медленнее. */
    double add(double points) { return add(points, 0); }

    /** То же, но вниз не дальше floor. */
    double add(double points, double floor) {
        double before = state.reputation;
        state.reputation = points < 0
                ? Math.min(before, Math.max(floor, before + points))
                : Math.min(100, before + points * REP_UP * (before > 70 ? .5 : 1));
        return state.reputation - before;
    }

    /** Множитель потока прохожих от репутации. */
    double footFactor() { return REP_LOW + REP_K * state.reputation; }

    /** Множитель потока от слухов: каждый уводит часть прохожих. */
    public double gossipFactor() { return 1 - GOSSIP * Math.min(GOSSIP_MAX, state.gossip); }

    /**
     * Слухи начинаются с третьего уровня. Плохой совет прибавляет, удачный гасит, остальное стирает время.
     *
     * @param why чем не угодил совет, нужно только когда points больше нуля
     */
    double gossip(double points, String person, List<String> why, int stars) {
        if (state.level < 3) return 0;
        double before = state.gossip;
        state.gossip = Math.max(0, Math.min(GOSSIP_MAX, before + points));
        if (points > 0 && why != null) {
            GameState.Gossip g = new GameState.Gossip();
            g.at = state.now;
            g.person = person;
            g.why = why;
            g.stars = stars;
            state.gossipList.add(0, g);
            while (state.gossipList.size() > 4) state.gossipList.remove(4);
        }
        if (state.gossip == 0) state.gossipList.clear();
        return state.gossip - before;
    }

    /** Сколько постоянных лавка может удержать. */
    public double regularsCap() { return REGULAR_CAP * state.racks.size(); }

    /** Чем ближе к пределу, тем медленнее прибавляются; убывают как есть. */
    void addRegulars(double n) {
        state.regulars = Math.max(0, n > 0 ? state.regulars + n * Math.max(0, 1 - state.regulars / regularsCap()) : state.regulars + n);
    }
}
