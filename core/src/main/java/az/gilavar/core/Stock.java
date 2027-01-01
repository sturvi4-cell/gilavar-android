package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.GameState.Lot;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Вешалки и подсобка. */
public final class Stock extends Part {
    Stock(Game game) { super(game); }

    /** Сколько вещей помещается на одну вешалку. */
    public int rackCapacity() { return RACK_CAP + state.upgrade("cap"); }

    public int storeCapacity() { return (int) Math.round((STORE_CAP + STORE_STEP * state.upgrade("store")) * (state.sketch("s9") ? 1.25 : 1)); }

    public int stored() {
        int n = 0;
        for (Lot lot : state.store) n += lot.count;
        return n;
    }

    /** Все, что есть в лавке: модель и сколько. Сначала вешалки, потом подсобка. */
    public Map<String, Integer> counts() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Lot lot : state.racks) if (lot != null && lot.count > 0) out.merge(lot.garment, lot.count, Integer::sum);
        for (Lot lot : state.store) if (lot.count > 0) out.merge(lot.garment, lot.count, Integer::sum);
        return out;
    }

    public int have(String id) {
        int n = 0;
        for (int i = 0; i < state.racks.size(); i++) {
            Lot lot = state.racks.get(i);
            if (lot != null && lot.garment.equals(id)) n += lot.count;
        }
        for (int i = 0; i < state.store.size(); i++) if (state.store.get(i).garment.equals(id)) n += state.store.get(i).count;
        return n;
    }

    public int total() {
        int n = stored();
        for (Lot lot : state.racks) if (lot != null) n += lot.count;
        return n;
    }

    /** Взять одну вещь: сначала из подсобки, потом с вешалки. */
    boolean take(String id) {
        for (Lot lot : state.store) {
            if (!lot.garment.equals(id) || lot.count == 0) continue;
            lot.count--;
            dropEmpty();
            return true;
        }
        for (int i = 0; i < state.racks.size(); i++) {
            Lot lot = state.racks.get(i);
            if (lot == null || !lot.garment.equals(id) || lot.count == 0) continue;
            if (--lot.count == 0) state.racks.set(i, null);
            return true;
        }
        return false;
    }

    private void dropEmpty() {
        for (Iterator<Lot> it = state.store.iterator(); it.hasNext(); ) if (it.next().count <= 0) it.remove();
    }

    private void put(int rack, Lot from, int n) {
        Lot lot = state.racks.get(rack);
        if (lot == null) state.racks.set(rack, new Lot(from.garment, n, from.opened, from.bonusUntil));
        else lot.mix(from, n);
    }

    /** Долить на вешалку ту же модель из подсобки. Возвращает, сколько добавилось. */
    public int refill(int rack) { return refill(rack, null); }

    /** То же, но пустую вешалку занять моделью garment. */
    int refill(int rack, String garment) {
        Lot hanging = state.racks.get(rack);
        String id = hanging != null ? hanging.garment : garment;
        if (id == null) return 0;
        int room = rackCapacity() - (hanging != null ? hanging.count : 0), moved = 0;
        for (Lot lot : state.store) {
            if (!lot.garment.equals(id) || room <= 0) continue;
            int n = Math.min(room, lot.count);
            put(rack, lot, n);
            lot.count -= n;
            room -= n;
            moved += n;
        }
        dropEmpty();
        return moved;
    }

    /** Повесить модель из подсобки. То, что висело, уходит обратно. */
    public int hang(int rack, String garment) {
        Lot old = state.racks.get(rack);
        if (old != null && !old.garment.equals(garment)) {
            state.racks.set(rack, null);
            if (old.count > 0) state.store.add(old);
        }
        return refill(rack, garment);
    }

    /** Разложить партию: на вешалку с той же моделью или пустую, остальное в подсобку. Уменьшает lot.count, возвращает, сколько поместилось. */
    int stow(Lot lot, boolean onlyStore) {
        int moved = 0, rack = -1;
        if (!onlyStore) {
            for (int i = 0; i < state.racks.size() && rack < 0; i++) if (state.racks.get(i) != null && state.racks.get(i).garment.equals(lot.garment)) rack = i;
            if (rack < 0) rack = state.racks.indexOf(null);
        }
        if (rack >= 0) {
            Lot hanging = state.racks.get(rack);
            int n = Math.min(lot.count, rackCapacity() - (hanging != null ? hanging.count : 0));
            if (n > 0) {
                put(rack, lot, n);
                lot.count -= n;
                moved += n;
            }
        }
        int n = Math.min(Math.max(0, storeCapacity() - stored()), lot.count);
        if (n > 0) {
            Lot same = null;
            for (Lot x : state.store) if (same == null && x.garment.equals(lot.garment)) same = x;
            if (same != null) same.mix(lot, n);
            else state.store.add(new Lot(lot.garment, n, lot.opened, lot.bonusUntil));
            lot.count -= n;
            moved += n;
        }
        return moved;
    }

    /** Разобрать модель из подсобки на клочки ткани. Возвращает, сколько клочков вышло. */
    public int recycle(String garment) {
        int n = 0;
        for (Lot lot : state.store) {
            if (!lot.garment.equals(garment)) continue;
            n += lot.count;
            lot.count = 0;
        }
        dropEmpty();
        int scraps = (int) Math.round(n * .4 * (state.sketch("s11") ? 1.5 : 1));
        state.scraps += scraps;
        state.total.recycled += n;
        return scraps;
    }

    /** Сколько миллисекунд вещь не теряет в цене. */
    public double freshMillis() { return FRESH_HOURS * HOUR * (1 + .12 * state.perk("p_fresh")) * (state.sketch("s5") ? 1.33 : 1); }

    /** Свежесть партии: 1, потом убывает до половины. */
    public double fresh(Lot lot, double t) {
        double age = t - lot.opened, limit = freshMillis();
        return age <= limit ? 1 : Math.max(STALE_MIN, 1 - STALE_DAY * (age - limit) / DAY * (FRESH_HOURS * HOUR / limit));
    }

    /** Айла: сама занимает пустые вешалки тем, что сейчас нужнее и дороже. */
    void helper(double t) {
        if (state.upgrade("help") == 0) return;
        List<Lot> racks = state.racks;
        for (int i = 0; i < racks.size() && !state.store.isEmpty(); i++) {
            if (racks.get(i) != null) continue;
            Lot best = null;
            double bestValue = 0;
            for (Lot lot : state.store) {
                if (onRack(lot.garment)) continue;
                Content.Garment g = game.catalog.garment(lot.garment);
                double value = game.catalog.sellPrice(g, lot, t) * game.winds.demand(g.main, t);
                if (best == null || value > bestValue) {
                    best = lot;
                    bestValue = value;
                }
            }
            if (best != null) hang(i, best.garment);
        }
    }

    boolean onRack(String garment) {
        for (Lot lot : state.racks) if (lot != null && lot.garment.equals(garment)) return true;
        return false;
    }
}
