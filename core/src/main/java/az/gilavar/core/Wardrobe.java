package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.TasteStep;
import az.gilavar.core.GameState.Owner;
import az.gilavar.core.GameState.Photo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Гардероб хозяйки, вкус, снимки и прогулки. Без таймеров, не заканчивается и денег почти не приносит. */
public final class Wardrobe extends Part {
    Wardrobe(Game game) { super(game); }

    /** Открытые вкусом позы (pose), места (place) или рамки (frame). */
    public List<String> unlocked(String kind) {
        List<String> out = new ArrayList<>();
        for (TasteStep s : content.taste) if (s.kind.equals(kind) && state.taste >= s.from) out.add(s.id);
        return out;
    }

    /** Прибавить вкус, вернуть, что открылось. */
    List<TasteStep> addTaste(int n) {
        int before = state.taste;
        state.taste += n;
        List<TasteStep> out = new ArrayList<>();
        for (TasteStep s : content.taste) if (before < s.from && state.taste >= s.from) out.add(s);
        return out;
    }

    /** Взять вещь из лавки себе стоит закупки. */
    public double keepCost(String garment) { return Math.ceil(game.catalog.unitCost(game.catalog.garment(garment), 1)); }

    /** Забрать вещь из лавки в свой шкаф. null: уже есть, нет в лавке или не хватает своих денег. */
    public List<TasteStep> keep(String garment) {
        if (state.closet.containsKey(garment) || game.stock.have(garment) == 0) return null;
        double cost = keepCost(garment);
        if (state.purse < cost || !game.stock.take(garment)) return null;
        state.purse -= cost;
        state.coins += cost;
        state.book.clothes += cost;
        state.closet.put(garment, 1);
        state.mood = Math.min(100, state.mood + 1.5);
        return addTaste(3);
    }

    /** Надеть. Только из своего шкафа. */
    public boolean wear(List<String> garments) {
        for (String id : garments) if (!state.closet.containsKey(id)) return false;
        state.owner.wear = new ArrayList<>(garments);
        return true;
    }

    /** Снимок в альбом. fresh: такого наряда в этом месте еще не было, он прибавляет вкус. */
    public static final class Shot {
        public final boolean fresh;
        public final List<TasteStep> unlocked;
        Shot(boolean fresh, List<TasteStep> unlocked) { this.fresh = fresh; this.unlocked = unlocked; }
    }

    public Shot photo(String place) {
        Owner me = state.owner;
        List<String> sorted = new ArrayList<>(me.wear);
        Collections.sort(sorted);
        Photo p = new Photo();
        p.key = String.join(",", sorted);
        p.wear = new ArrayList<>(me.wear);
        p.place = place;
        p.pose = me.pose;
        p.hair = me.hair;
        p.tone = me.tone;
        p.lip = me.lip;
        p.skin = me.skin;
        p.at = state.now;
        boolean fresh = true;
        for (Photo old : state.album) if (old.key.equals(p.key) && old.place.equals(place)) fresh = false;
        state.album.add(0, p);
        if (state.album.size() > 60) state.album.remove(60);
        if (fresh) state.total.photos++;
        return new Shot(fresh, addTaste(fresh ? 4 : 0));
    }

    /** Находка на прогулке. */
    public static final class Found {
        public final Content.Find find;
        public final double amount;
        Found(Content.Find find, double amount) { this.find = find; this.amount = amount; }
    }

    /** Сколько находок еще осталось на сегодня. */
    public int walksLeft() { return state.findDay == today() ? FINDS_A_DAY - state.findsToday : FINDS_A_DAY; }

    private int today() { return (int) Math.floor((state.now - state.startedAt) / DAY); }

    /** Прогуляться: до пяти находок в день, потом null. */
    public Found walk() {
        int day = today();
        if (state.findDay != day) {
            state.findDay = day;
            state.findsToday = 0;
        }
        if (state.findsToday >= FINDS_A_DAY) return null;
        state.findsToday++;
        Content.Find find = game.rnd.pick(content.finds);
        if (!find.kind.equals("coins")) {
            state.scraps += (int) find.amount;
            return new Found(find, find.amount);
        }
        double coins = Math.round(game.catalog.newestPrice() * find.amount * FIND);
        state.coins += coins;
        return new Found(find, coins);
    }
}
