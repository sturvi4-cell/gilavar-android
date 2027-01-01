package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Brief;
import az.gilavar.core.Content.Garment;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Показ недели: три образа на одну тему, соперница и ленты. */
public final class Shows extends Part {
    private static final int[] RIBBONS = {1, 3, 5, 8};

    Shows(Game game) { super(game); }

    /** Афиша. gala: каждый четвертый показ, лент в полтора раза больше. */
    public static final class Poster {
        public int week;
        public boolean gala, done, open;
        public String name;
        public Brief brief;
        /** Сколько миллисекунд осталось; сколько наберет соперница. */
        public double left, rival;
    }

    /** Чем кончилось. */
    public static final class Outcome {
        public int score, crowns, ribbons;
        public double coins;
        public long rival;
        public boolean won;
    }

    int week(double t) { return (int) Math.floor((t - state.startedAt) / (7 * DAY)); }

    /** Тема и соперница известны заранее: они считаются из номера недели. */
    public Poster poster() {
        Poster p = new Poster();
        int w = p.week = week(state.now);
        long mix = (w * 2654435761L + (long) (state.startedAt % 9973)) & 0xFFFFFFFFL;
        p.gala = w % 4 == 3;
        p.name = content.shows.get(w % content.shows.size());
        p.brief = new Brief(content.styleIds.get((int) ((mix >>> 4) % 6)), content.extraIds.get((int) ((mix >>> 9) % 8)));
        p.done = state.lastShowWeek == w;
        p.open = state.level >= 6;
        p.left = state.startedAt + (w + 1) * 7 * DAY - state.now;
        p.rival = Math.min(92, 46 + w * 2.2 + mix % 9);
        return p;
    }

    /** Сколько наберут эти образы из 100. Повтор вещи отнимает 9, звезды и свои модели прибавляют. */
    public double score(List<List<String>> looks) {
        Brief brief = poster().brief;
        Set<String> used = new HashSet<>();
        double total = 0;
        for (List<String> ids : looks) {
            List<Garment> look = game.catalog.garments(ids);
            int stars = 0;
            boolean own = false;
            for (Garment g : look) {
                stars += game.catalog.stars(g.id);
                own |= g.collection == 0;
            }
            double points = game.looks.score(look, brief).total * 78 + Math.min(12, stars * 1.4) + (own ? 10 : 0);
            for (String id : ids) if (!used.add(id)) points -= 9;
            total += Math.max(0, points);
        }
        return Math.min(100, total / 3 * (state.sketch("s6") ? 1.05 : 1));
    }

    /** Выйти на показ с тремя образами. Вещи уходят. null: показа нет, уже была или вещей не хватает. */
    public Outcome enter(List<List<String>> looks) {
        Poster poster = poster();
        if (!poster.open || poster.done || looks.size() != 3) return null;
        Map<String, Integer> needed = new LinkedHashMap<>();
        for (List<String> look : looks) {
            if (!game.looks.complete(game.catalog.garments(look))) return null;
            for (String id : look) needed.merge(id, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> e : needed.entrySet()) if (game.stock.have(e.getKey()) < e.getValue()) return null;

        Outcome out = new Outcome();
        out.score = (int) Math.round(score(looks));
        for (List<String> look : looks) for (String id : look) game.stock.take(id);
        out.crowns = out.score >= 82 ? 3 : out.score >= 65 ? 2 : out.score >= 45 ? 1 : 0;
        out.won = out.score > poster.rival;
        out.ribbons = RIBBONS[out.crowns] + (out.won ? 2 : 0);
        if (poster.gala) out.ribbons = (int) Math.round(out.ribbons * 1.5);
        out.rival = Math.round(poster.rival);
        out.coins = Math.round(game.catalog.newestPrice() * SHOW * (20 + out.score) * (1 + .05 * state.level));
        state.ribbons += out.ribbons;
        state.lastShowWeek = poster.week;
        state.eventAt = state.now;
        GameState.ShowResult result = new GameState.ShowResult();
        result.week = poster.week;
        result.score = out.score;
        result.crowns = out.crowns;
        result.ribbons = out.ribbons;
        state.shows.add(result);
        state.total.shows++;
        game.progress.gain(out.coins, out.coins * .15);
        return out;
    }
}
