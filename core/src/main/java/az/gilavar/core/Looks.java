package az.gilavar.core;

import az.gilavar.core.Content.Brief;
import az.gilavar.core.Content.Garment;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Оценка образа: одна формула для просьб, витрины и показов. */
public final class Looks extends Part {
    static final List<String> TONES = Collections.unmodifiableList(Arrays.asList("light", "dark", "warm", "cool"));

    Looks(Game game) { super(game); }

    /** complete: образ собран (платье или верх с низом, без повторов). stars от 0 до 3, остальное доли от 0 до 1. */
    public static final class Score {
        public final boolean complete, extra;
        public final double total, style, color;
        public final int stars;
        Score(boolean complete, double total, int stars, double style, double color, boolean extra) { this.complete = complete; this.total = total; this.stars = stars; this.style = style; this.color = color; this.extra = extra; }
    }

    /** Сочетание главных цветов по кругу: рядом или напротив хорошо, нейтральные подходят ко всему. */
    public double harmony(List<Garment> look) {
        double sum = 0;
        int pairs = 0;
        for (int i = 0; i < look.size(); i++) {
            Double a = content.colors.get(look.get(i).color).hue;
            if (a == null) continue;
            for (int j = i + 1; j < look.size(); j++) {
                Double b = content.colors.get(look.get(j).color).hue;
                if (b == null) continue;
                double d = Math.abs(a - b);
                d = Math.min(d, 360 - d);
                sum += d <= 45 ? 1 : d >= 145 ? .85 : d <= 75 ? .5 : .2;
                pairs++;
            }
        }
        return pairs == 0 ? 1 : sum / pairs;
    }

    public boolean complete(List<Garment> look) {
        Set<String> categories = new HashSet<>();
        for (Garment g : look) if (g == null || !categories.add(g.category)) return false;
        boolean dress = categories.contains("dress"), top = categories.contains("top"), bottom = categories.contains("bottom");
        return dress ? !top && !bottom : top && bottom;
    }

    /** Выполнено ли условие просьбы. Тон считается выполненным, если он у половины вещей. */
    public boolean extraMet(List<Garment> look, String extra) {
        if (extra == null || extra.isEmpty()) return true;
        int n = 0;
        switch (extra) {
            case "print":
                for (Garment g : look) if (!g.print.isEmpty()) return true;
                return false;
            case "noprint":
                for (Garment g : look) if (!g.print.isEmpty()) return false;
                return true;
            case "outer":
            case "bag":
                for (Garment g : look) if (g.category.equals(extra)) return true;
                return false;
            default:
                for (Garment g : look) if (content.colors.get(g.color).groups.contains(extra)) n++;
                return n * 2 >= look.size();
        }
    }

    public Score score(List<Garment> look, Brief brief) {
        if (!complete(look)) return new Score(false, 0, 0, 0, 0, false);
        double style = 0;
        for (Garment g : look) style += g.main.equals(brief.style) ? 1 : brief.style.equals(g.second) ? .6 : 0;
        style /= look.size();
        double color = harmony(look);
        boolean extra = extraMet(look, brief.extra);
        double full = Math.min(1, look.size() / 3.0);
        double total = (style * .5 + color * .2 + (extra ? .3 : 0)) * (.7 + .3 * full);
        int stars = total >= .8 ? 3 : total >= .58 ? 2 : total >= .36 ? 1 : 0;
        return new Score(true, total, stars, style, color, extra);
    }

    /** Чего не хватило образу: [style, нужный стиль], [extra, условие], [col, ""] или [few, ""]. */
    List<String> why(List<Garment> look, Brief brief, Score score) {
        if (score.style < .55) return Arrays.asList("style", brief.style);
        if (!score.extra) return Arrays.asList("extra", brief.extra);
        if (score.color < .55) return Arrays.asList("col", "");
        if (look.size() < 3) return Arrays.asList("few", "");
        return Arrays.asList("style", brief.style);
    }
}
