package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Garment;
import az.gilavar.core.GameState.Lot;

import java.util.ArrayList;
import java.util.List;

/** Вещи и цены: сколько стоит, за сколько закупается, сколько звезд заработала модель. */
public final class Catalog extends Part {
    Catalog(Game game) { super(game); }

    /** Вещь из коллекции, эскиз или своя модель; null, если такой нет. */
    public Garment garment(String id) {
        Garment g = content.garment(id);
        if (g != null) return g;
        for (int i = 0; i < state.designs.size(); i++) if (state.designs.get(i).id.equals(id)) return state.designs.get(i);
        return null;
    }

    List<Garment> garments(List<String> ids) {
        List<Garment> out = new ArrayList<>(ids.size());
        for (String id : ids) out.add(garment(id));
        return out;
    }

    public int newestCollection() { return content.newestCollection(state.level); }

    /** Цена простой вещи новой коллекции: мера для подарков и выплат. */
    double newestPrice() { return content.collectionPrices[newestCollection() - 1]; }

    /** Все, что уже можно заказать, от старых коллекций к новой. */
    public List<Garment> unlocked() {
        int newest = newestCollection();
        List<Garment> out = new ArrayList<>();
        for (Garment g : content.garments) if (g.collection <= newest) out.add(g);
        return out;
    }

    public boolean isNew(Garment g) { return g.collection == newestCollection(); }

    /** Звезды модели от 0 до 5: по числу проданных. */
    public int stars(String id) {
        int sold = state.soldByGarment.getOrDefault(id, 0), stars = 0;
        for (int step : STARS) if (sold >= step) stars++;
        return stars;
    }

    public int allStars() {
        int sum = 0;
        for (String id : state.soldByGarment.keySet()) sum += stars(id);
        return sum;
    }

    double base(Garment g) {
        double k = content.categoryPrice.get(g.category);
        return g.collection > 0 ? content.collectionPrices[g.collection - 1] * k : newestPrice() * k * (g.sketch ? SKETCH_PRICE : SEW_PRICE);
    }

    /** Цена на бирке, без моды и свежести. */
    public double price(Garment g) {
        return Math.round(base(g) * (1 + STAR_PRICE * stars(g.id)) * (1 + .03 * state.perk("p_price")) * (state.sketch("s10") ? 1.05 : 1) * (1 + .02 * state.tours));
    }

    /** Сколько заплатят за вещь из этой партии прямо сейчас. */
    public double sellPrice(Garment g, Lot lot, double t) {
        return price(g) * game.winds.priceFactor(g, t) * game.stock.fresh(lot, t) * (lot.bonusUntil != 0 && t < lot.bonusUntil ? 1 + OPEN_BONUS : 1)
                * (1 + MOOD_SELL * (state.mood - 55) / 100);
    }

    /** Закупка одной вещи. wayK: множитель способа завоза. */
    public double unitCost(Garment g, double wayK) {
        Content.Property car = game.life.car();
        return base(g) * COST * wayK * (1 - .02 * state.perk("p_cost")) * (state.sketch("s4") ? .96 : 1) * (car != null ? car.cheap : 1);
    }

    /** Записать продажу. byHand: продала хозяйка (образ, совет в зале, обещание), а не вешалка сама. */
    void countSold(Garment g, int n, boolean byHand) {
        if (byHand) state.byHandToday += n;
        state.soldByGarment.merge(g.id, n, Integer::sum);
        state.soldByStyle.merge(g.main, n, Integer::sum);
        state.total.sold += n;
    }
}
