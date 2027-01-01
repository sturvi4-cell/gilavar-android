package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Garment;
import az.gilavar.core.GameState.Wind;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Ветра моды: один стиль в цене, один нет, остальные как обычно. Смена раз в 3–5 дней, следующий видно заранее. */
public final class Winds extends Part {
    Winds(Game game) { super(game); }

    /** Прогноз: только то, что игрок вправе знать. */
    public static final class Forecast {
        public final Wind now, next;
        /** Через сколько миллисекунд сменится. */
        public final double left;
        /** Виден точно. Иначе в {@link #styles} две догадки, одна из них верная. */
        public final boolean sure;
        /** Число для бота, не для экрана: когда ветер не виден точно, догадки в списке равноценны. */
        final double chance;
        public final List<String> styles;
        /** Ветер после следующего, виден только с полным барометром; иначе null. */
        public final Wind after;

        Forecast(Wind now, Wind next, double left, boolean sure, List<String> styles, Wind after) {
            this.now = now;
            this.next = next;
            this.left = left;
            this.sure = sure;
            this.chance = sure ? 1 : .65;
            this.styles = styles;
            this.after = after;
        }
    }

    /** Ветра известны на девять дней вперед, прошедшие забываем. */
    void prepare(double now) {
        List<Wind> winds = state.winds;
        while (winds.isEmpty() || winds.get(winds.size() - 1).at < now + 9 * DAY) {
            Wind last = winds.isEmpty() ? null : winds.get(winds.size() - 1);
            Wind beforeLast = winds.size() < 2 ? null : winds.get(winds.size() - 2);
            Wind w = new Wind();
            w.hot = last == null ? "sea" : game.rnd.pick(stylesExcept(last.hot, beforeLast == null ? null : beforeLast.hot, null));
            w.cold = game.rnd.pick(stylesExcept(w.hot, last == null ? null : last.hot, null));
            w.decoy = game.rnd.pick(stylesExcept(w.hot, last == null ? null : last.hot, beforeLast == null ? null : beforeLast.hot));
            w.lasts = last == null ? 3 * DAY : (3 + game.rnd.below(3)) * DAY;
            w.flip = game.rnd.next() < .5;
            w.at = last == null ? now : last.until();
            winds.add(w);
        }
        while (winds.size() > 2 && winds.get(1).until() < now) winds.remove(0);
    }

    private List<String> stylesExcept(String a, String b, String c) {
        List<String> out = new ArrayList<>(content.styleIds);
        out.removeAll(Arrays.asList(a, b, c));
        return out;
    }

    public Wind at(double t) {
        List<Wind> winds = state.winds;
        for (int i = 0; i < winds.size(); i++) {
            Wind w = winds.get(i);
            if (t >= w.at && t < w.until()) return w;
        }
        return winds.get(0);
    }

    public Forecast forecast(double t) {
        Wind now = at(t);
        int index = state.winds.indexOf(now), barometer = state.upgrade("baro");
        Wind next = state.winds.get(index + 1);
        double left = next.at - t;
        boolean sure = left <= FORECAST_HOURS[barometer] * HOUR;
        List<String> styles = sure ? Collections.singletonList(next.hot) : next.flip ? Arrays.asList(next.hot, next.decoy) : Arrays.asList(next.decoy, next.hot);
        Wind after = barometer >= 3 && index + 2 < state.winds.size() ? state.winds.get(index + 2) : null;
        return new Forecast(now, next, left, sure, styles, after);
    }

    /** Во сколько раз чаще спрашивают этот стиль. */
    public double demand(String style, double t) { return demand(style, at(t)); }

    /** То же для известного ветра; null: ветер неизвестен, считаем спрос ровным. */
    static double demand(String style, Wind w) {
        return w == null ? 1 : style.equals(w.hot) ? HOT_DEMAND : style.equals(w.cold) ? COLD_DEMAND : 1;
    }

    /** Во сколько раз дороже покупают. В первые сутки ветра еще чуть выше. */
    public double priceFactor(Garment g, double t) {
        Wind w = at(t);
        return g.main.equals(w.hot) ? HOT_PRICE * (t - w.at < DAY ? FIRST_DAY_WAVE : 1) : g.main.equals(w.cold) ? COLD_PRICE : 1;
    }
}
