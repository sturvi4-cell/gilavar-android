package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import java.util.Iterator;
import java.util.Map;

/**
 * Игра целиком: состояние и правила по темам. Экран читает {@link #state} и зовет методы частей, часы двигает {@link #advance}.
 * Своих часов и потоков нет, все вызовы из одного потока.
 */
public final class Game {
    public final Content content;
    /** Читать можно все, менять только через методы частей. */
    public final GameState state;

    public final LocalTime time;
    public final PhoneClock clock;
    public final Winds winds;
    public final Catalog catalog;
    public final Stock stock;
    public final Delivery delivery;
    public final Hall hall;
    public final Reputation reputation;
    public final Looks looks;
    public final Stylist stylist;
    public final Deals deals;
    public final Shows shows;
    public final Atelier atelier;
    public final Wardrobe wardrobe;
    public final Life life;
    public final Progress progress;
    public final Quests quests;

    final Rnd rnd;
    ShopListener listener = new ShopListener() {};

    private static final double SATURATION_TICK = StrictMath.pow(.5, TICK / DAY);

    private Game(Content content, GameState state, TimeZoneRule zone) {
        this.content = content;
        this.state = state;
        rnd = new Rnd(state);
        time = new LocalTime(this, zone);
        clock = new PhoneClock(this);
        winds = new Winds(this);
        catalog = new Catalog(this);
        stock = new Stock(this);
        delivery = new Delivery(this);
        hall = new Hall(this);
        reputation = new Reputation(this);
        looks = new Looks(this);
        stylist = new Stylist(this);
        deals = new Deals(this);
        shows = new Shows(this);
        atelier = new Atelier(this);
        wardrobe = new Wardrobe(this);
        life = new Life(this);
        progress = new Progress(this);
        quests = new Quests(this);
    }

    /** Новая игра. seed: зерно случайности, например младшие биты часов. */
    public static Game create(Content content, long now, int seed, TimeZoneRule zone) {
        GameState s = new GameState();
        s.clock = new GameState.ClockMemory(now, now);
        s.rng = seed;
        s.startedAt = s.now = s.onlineAt = now;
        s.nextRequestAt = now + MINUTE;
        s.nextLetterAt = s.nextBillAt = now + DAY;
        s.nextSurpriseAt = now + 40 * HOUR;
        s.nextDealAt = now + 6 * HOUR;
        s.book.from = now;
        s.racks.add(new GameState.Lot("t1a", 3, now, 0));
        s.racks.add(new GameState.Lot("t1b", 3, now, 0));
        s.racks.add(null);
        s.store.add(new GameState.Lot("t1d", 2, now, 0));
        for (Content.Decor d : content.decor) if (d.cost == 0) {
            s.decor.put(d.id, 1);
            s.decorInUse.put(d.slot, d.id);
        }
        for (String id : s.owner.wear) s.closet.put(id, 1);
        Game game = new Game(content, s, zone);
        game.winds.prepare(now);
        return game;
    }

    /** Открыть сохранение, свое или веб-версии. Сохранения первой версии переводятся во вторую при первом {@link #advance}. */
    public static Game load(Content content, String json, TimeZoneRule zone) {
        Map<String, Object> tree = Json.parseObject(json);
        Object version = tree.get("v");
        boolean old = !(version instanceof Number) || ((Number) version).intValue() < GameState.VERSION;
        GameState s = old ? OldSave.blank(content, tree, zone) : new GameState();
        s.fields(new Fields.Reader(tree));
        return new Game(content, s, zone);
    }

    public String save() { return state.toJson(); }

    /** Кто слушает события зала; null: никто. */
    public void setListener(ShopListener listener) { this.listener = listener != null ? listener : new ShopListener() {}; }

    /** То же, что {@link #advance(long, Long, String, boolean)}, без счетчика времени с включения. */
    public void advance(long wall, boolean online) { advance(wall, null, null, online); }

    /**
     * Досчитать лавку до времени телефона. Звать раз в несколько секунд, пока открыт экран, и один раз при возвращении: пропущенное досчитается.
     *
     * @param wall   System.currentTimeMillis()
     * @param uptime SystemClock.elapsedRealtime() или null, защищает от перевода часов вперед
     * @param boot   номер включения телефона, нужен вместе с uptime
     * @param online хозяйка на месте
     */
    public void advance(long wall, Long uptime, String boot, boolean online) {
        if (state.version < GameState.VERSION) OldSave.migrate(this, wall);
        double now = clock.read(wall, uptime, boot);
        if (now <= state.now) return;
        double t = state.now;
        boolean open = hall.isOpen(t);
        if (online) state.onlineAt = now;
        double perTick = 0;
        int untilRound = 0, sinceRound = 0;
        while (t + TICK <= now) {
            t += TICK;
            sinceRound++;
            if (untilRound-- <= 0) {
                // раз в пять минут: все, что не требует точности до шага
                untilRound = ROUND - 1;
                winds.prepare(t);
                perTick = hall.visitorsPerHour(t, online) * TICK / HOUR;
                open = hall.isOpen(t);
                round(t, sinceRound);
                sinceRound = 0;
            }
            step(t, online, open, perTick);
        }
        if (sinceRound > 0) fadeSaturation(sinceRound, 0);
        state.now = t;
    }

    /** Сколько шагов часов в одном круге. */
    private static final int ROUND = 31;

    private void round(double t, int ticks) {
        state.visits.dropOlder(t, STAY_MIN * MINUTE);
        fadeSaturation(ticks, .2);
        stock.helper(t);
        stylist.dropImpatient(t);
        deals.tick(t);
        if (state.gossip != 0) {
            state.gossip = Math.max(0, state.gossip - ROUND * TICK / (GOSSIP_HOURS * HOUR));
            if (state.gossip == 0) state.gossipList.clear();
        }
        stylist.takeReturns(t);
        quests.tick(t);
        while (t >= state.nextBillAt) {
            life.closeDay(state.nextBillAt);
            state.nextBillAt += DAY;
        }
        life.surprises(t);
        if (state.reputation > 50) state.reputation -= (state.reputation - 50) * REP_DRIFT * ROUND * TICK / DAY;
        while (state.troubles.size() > 6) state.troubles.remove(0);
        if (state.upgrade("help") > 1 && t - state.onlineAt > 26 * HOUR && t > state.helperAt) delivery.autopilot(t);
    }

    /** Один шаг часов: зашла ли покупательница, не устала ли ждать, не пришла ли просьба или письмо. */
    private void step(double t, boolean online, boolean open, double perTick) {
        if (rnd.next() < perTick && hall.people(t) < hall.crowdCapacity()) {
            if (online && state.crowd < hall.waitCapacity() && rnd.next() < ASK) state.crowd++;
            else enter(t);
        }
        if (online && state.crowd >= 1) {
            if (rnd.next() < GIVE_UP) {
                state.crowd--;
                enter(t);
            }
        } else if (!online && state.crowd < hall.waitCapacity()) state.crowd = Math.min(hall.waitCapacity(), state.crowd + perTick * CROWD_WAIT);

        if (stylist.guestIsDue(t)) stylist.spawn(t);
        if (open && t >= state.nextRequestAt && state.requests.size() < stylist.capacity()) {
            stylist.spawn(t);
            state.nextRequestAt = t + stylist.gapMillis();
        }
        progress.deliverLetters(t);
    }

    private void enter(double t) {
        state.visits.add(t);
        hall.visitor(t);
    }

    /** Интерес к проданному возвращается: за сутки наполовину. Остатки меньше least забываем. */
    private void fadeSaturation(int ticks, double least) {
        if (state.saturation.isEmpty()) return;
        double k = StrictMath.pow(SATURATION_TICK, ticks);
        for (Iterator<Map.Entry<String, Double>> it = state.saturation.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Double> e = it.next();
            double left = e.getValue() * k;
            if (left < least) it.remove();
            else e.setValue(left);
        }
    }
}
