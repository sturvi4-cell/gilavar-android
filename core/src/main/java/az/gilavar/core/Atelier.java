package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Garment;
import az.gilavar.core.GameState.Lot;
import az.gilavar.core.GameState.Sewing;

import java.util.List;
import java.util.Map;

/** Мастерская: свои модели и пошив. Открывается с 10 уровня. */
public final class Atelier extends Part {
    public static final int OPEN_LEVEL = 10, MAX_DESIGNS = 24;

    Atelier(Game game) { super(game); }

    /** Главный и второй стиль будущей модели: от силуэта и рисунка. */
    public String[] styles(String silhouette, String print) {
        String shape = content.silhouetteStyle(silhouette), pattern = content.printStyle(print);
        return new String[] {shape, pattern != null && !pattern.equals(shape) ? pattern : shape.equals("evening") ? "romance" : "evening"};
    }

    /** Придумать модель. flip: поменять главный и второй стиль местами. null: рано, места нет или такого силуэта не бывает. */
    public Garment design(String name, String silhouette, String color, String color2, String print, boolean flip) {
        if (state.level < OPEN_LEVEL || state.designs.size() >= MAX_DESIGNS) return null;
        String category = null;
        for (Map.Entry<String, List<String>> e : content.silhouettes.entrySet()) if (category == null && e.getValue().contains(silhouette)) category = e.getKey();
        if (category == null) return null;
        String[] styles = styles(silhouette, print);
        Garment g = new Garment();
        g.id = "d" + state.nextId++;
        g.name = name == null || name.isEmpty() ? "Без имени" : name.substring(0, Math.min(24, name.length()));
        g.category = category;
        g.silhouette = silhouette;
        g.color = color;
        g.color2 = color2;
        g.print = print;
        g.main = styles[flip ? 1 : 0];
        g.second = styles[flip ? 0 : 1];
        g.own = true;
        state.designs.add(g);
        return g;
    }

    /** Штук в партии; сколько партий шьется сразу. */
    public int batch() { return game.delivery.batch(SEW_COUNT); }
    public int machines() { return state.level >= OPEN_LEVEL ? 1 + state.upgrade("mach") : 0; }

    public double coinCost(Garment g) { return Math.round(game.catalog.base(g) * .3 * batch()); }
    public int scrapCost(Garment g) { return (int) Math.round((g.sketch ? 1.3 : 1) * (10 + state.level * .5)); }

    /** Сшить партию своей модели или эскиза. */
    public boolean sew(String garment) {
        Garment g = game.catalog.garment(garment);
        if (g == null || g.collection > 0 || state.sewing.size() >= machines()) return false;
        double coins = coinCost(g);
        int scraps = scrapCost(g);
        if (state.coins < coins || state.scraps < scraps) return false;
        state.coins -= coins;
        state.book.goods += coins;
        state.scraps -= scraps;
        state.total.spent += coins;
        Sewing s = new Sewing();
        s.garment = garment;
        s.count = batch();
        s.startedAt = state.now;
        s.doneAt = state.now + SEW_HOURS * HOUR;
        state.sewing.add(s);
        return true;
    }

    /** Забрать готовую партию. Возвращает, сколько поместилось; остаток ждет на столе. */
    public int collect(int index, boolean onlyStore) {
        if (index < 0 || index >= state.sewing.size() || state.sewing.get(index).doneAt > state.now) return 0;
        Sewing s = state.sewing.get(index);
        Lot lot = new Lot(s.garment, s.count, state.now, 0);
        int placed = game.stock.stow(lot, onlyStore);
        if (placed > 0 && !s.counted) state.total.sewn++;
        if (lot.count > 0) {
            s.count = lot.count;
            s.counted = true;
        } else state.sewing.remove(index);
        return placed;
    }
}
