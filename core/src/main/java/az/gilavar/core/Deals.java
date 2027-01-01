package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Garment;
import az.gilavar.core.GameState.Deal;

import java.util.Arrays;
import java.util.List;

/** Обещания: собрать столько-то вещей одного стиля к сроку. Берешь сама, а если не успела, платишь и теряешь репутацию. */
public final class Deals extends Part {
    private static final List<Integer> DAYS = Arrays.asList(2, 3, 4, 5);

    Deals(Game game) { super(game); }

    void tick(double t) {
        Deal d = state.deal;
        if (d != null && d.taken && t > d.until) {
            state.coins = Math.max(0, state.coins - d.fine);
            game.reputation.add(-8);
            GameState.Trouble trouble = new GameState.Trouble("deal", t);
            trouble.fine = d.fine;
            trouble.name = d.name;
            state.troubles.add(trouble);
            state.total.dealsBroken++;
            close(t + 40 * HOUR);
        } else if (d != null && !d.taken && t > d.offerUntil) close(t + 6 * HOUR);
        if (state.deal == null && t > state.nextDealAt && state.level >= 4) state.deal = offer(t);
    }

    private void close(double nextAt) {
        state.deal = null;
        state.nextDealAt = nextAt;
    }

    private Deal offer(double t) {
        Deal d = new Deal();
        String[] who = game.rnd.pick(content.deals);
        d.name = who[0];
        d.text = who[1];
        d.style = game.rnd.pick(content.styleIds);
        d.need = (int) Math.round(game.stock.rackCapacity() * (.7 + game.rnd.next() * .8));
        d.days = game.rnd.pick(DAYS);
        d.offerUntil = t + 30 * HOUR;
        d.pay = Math.round(game.catalog.newestPrice() * d.need * DEAL_PRICE);
        d.fine = Math.round(game.catalog.newestPrice() * d.need * DEAL_FINE);
        return d;
    }

    /** Пообещать. */
    public boolean take() {
        Deal d = state.deal;
        if (d == null || d.taken) return false;
        d.taken = true;
        d.until = state.now + d.days * DAY;
        return true;
    }

    /** Отказаться от предложения. Данное обещание назад не взять. */
    public void skip() { if (state.deal != null && !state.deal.taken) close(state.now + 14 * HOUR); }

    /** Годится ли вещь: нужный стиль, не старше двух коллекций, свои модели всегда. */
    public boolean fits(Garment g) {
        return state.deal != null && g.main.equals(state.deal.style) && (g.collection == 0 || g.collection >= game.catalog.newestCollection() - 2);
    }

    /** Сколько отдали сейчас; выполнено ли, тогда плата и прибавка репутации. */
    public static final class Given {
        public int count;
        public boolean done;
        public double pay, reputation;
    }

    /** Отдать все, что подходит, сколько еще нужно. null, если обещания нет. */
    public Given give() {
        Deal d = state.deal;
        if (d == null || !d.taken) return null;
        Given out = new Given();
        for (String id : game.stock.counts().keySet()) {
            Garment g = game.catalog.garment(id);
            if (!fits(g)) continue;
            while (d.given < d.need && game.stock.take(id)) {
                d.given++;
                out.count++;
                game.catalog.countSold(g, 1, true);
            }
        }
        if (d.given < d.need) return out;
        out.done = true;
        out.pay = d.pay;
        game.progress.gain(d.pay, d.pay * XP * .6);
        out.reputation = game.reputation.add(5);
        close(state.now + 20 * HOUR);
        state.total.deals++;
        return out;
    }
}
