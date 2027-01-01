package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import az.gilavar.core.Content.Brief;
import az.gilavar.core.Content.Chapter;
import az.gilavar.core.Content.Garment;
import az.gilavar.core.Content.Guest;
import az.gilavar.core.Content.Person;
import az.gilavar.core.GameState.Request;

import java.util.ArrayList;
import java.util.List;

/** Просьбы об образах: кто приходит, чего хочет, что выходит из удачного и неудачного ответа. И витрина. */
public final class Stylist extends Part {
    private static final double[] REP_FRIEND = {-6, -1, 1, 3}, REP_STRANGER = {-4, -1, .5, 1.5}, GOSSIP_BY_STARS = {1, .6, 0, -.7};
    private static final int[] HEARTS = {-1, 0, 1, 2};

    Stylist(Game game) { super(game); }

    /** Сколько просьб может ждать одновременно. */
    public int capacity() { return Math.min(REQUEST_CAP, state.level < 5 ? 2 : state.level < 10 ? 3 : 4) + (state.sketch("s7") ? 1 : 0); }

    /** Через сколько придет следующая: первые в игре быстро, дальше чаще с уровнем. */
    double gapMillis() {
        if (state.nextId < 3) return 45 * MINUTE;
        if (state.nextId < 4) return 90 * MINUTE;
        return REQUEST_MINUTES * MINUTE / (1 + Math.min(1.2, state.level * .06));
    }

    // ---- кто приходит

    /** Гостю книги пора: долго ничего не случалось, место есть. */
    boolean guestIsDue(double t) {
        if (state.level < GUEST_BOOK_LEVEL || !(t - state.eventAt > QUIET * HOUR) || t < state.nextGuestAt) return false;
        int waiting = 0;
        for (int i = 0; i < state.requests.size(); i++) if (state.requests.get(i).guest != null) waiting++;
        return waiting < 2 && nextGuest() != null;
    }

    /** Кто еще не записан в книгу. Спрашивают на каждом шаге часов, поэтому список пересобирается только после новой страницы. */
    private final List<Guest> guestsLeft = new ArrayList<>();
    private int guestsLeftAt = -1;

    private Guest nextGuest() {
        if (guestsLeftAt != state.guestBook.size()) {
            guestsLeftAt = state.guestBook.size();
            guestsLeft.clear();
            for (Guest g : content.guests) if (!state.guestBook.containsKey(g.id)) guestsLeft.add(g);
        }
        for (int i = 0; i < guestsLeft.size(); i++) {
            Guest g = guestsLeft.get(i);
            if (!g.id.equals(state.lastGuest) && !isWaiting(g)) return g;
        }
        return null;
    }

    private boolean isWaiting(Guest g) {
        for (int i = 0; i < state.requests.size(); i++) if (g.id.equals(state.requests.get(i).guest)) return true;
        return false;
    }

    private boolean isWaiting(Person p) {
        for (Request r : state.requests) if (r.person.equals(p.id)) return true;
        return false;
    }

    /** Кто из постоянных свободен: был больше 20 часов назад. Вперед пускаем обиженного, потом того, у кого готова глава, потом кого давно не было. */
    private Person nextPerson(double t) {
        Person best = null;
        for (Person p : content.people.values()) {
            if (state.level < p.level || !(t - state.seenAt.getOrDefault(p.id, 0.0) > 20 * HOUR) || isWaiting(p)) continue;
            if (best == null || urgency(p) > urgency(best)
                    || urgency(p) == urgency(best) && state.seenAt.getOrDefault(p.id, 0.0) < state.seenAt.getOrDefault(best.id, 0.0)) best = p;
        }
        return best;
    }

    private int urgency(Person p) { return state.grudges.containsKey(p.id) ? 2 : readyChapter(p) != null ? 1 : 0; }

    private Chapter readyChapter(Person p) {
        int next = state.chapters.getOrDefault(p.id, 0);
        if (next >= p.chapters.size()) return null;
        Chapter c = p.chapters.get(next);
        return state.hearts.getOrDefault(p.id, 0) >= c.hearts ? c : null;
    }

    /** Новая просьба. */
    void spawn(double t) {
        Rnd rnd = game.rnd;
        Request r = new Request();
        Person person;
        if (guestIsDue(t)) {
            Guest g = nextGuest();
            state.nextGuestAt = t + (t - state.startedAt < 85 * DAY ? 80 : 20) * HOUR;
            state.lastGuest = g.id;
            r.guest = g.id;
            r.look = rnd.below(1000000);
            r.brief = g.brief;
            r.say = g.say;
        } else if ((person = nextPerson(t)) != null) {
            state.seenAt.put(person.id, t);
            r.person = person.id;
            Chapter c = readyChapter(person);
            if (c != null) {
                r.chapter = state.chapters.getOrDefault(person.id, 0);
                r.brief = c.brief;
                r.say = c.say;
            } else {
                String style = rnd.pick(person.likes);
                r.brief = new Brief(style, rnd.pick(content.extraIds));
                r.secondChance = state.grudges.containsKey(person.id);
                r.say = rnd.pick(r.secondChance ? content.secondChance : (person.noDress ? content.smallTalkNoDress : content.smallTalk).get(style));
            }
        } else {
            String style = rnd.pick(content.styleIds);
            r.look = rnd.below(1000000);
            r.brief = new Brief(style, rnd.next() < .7 ? rnd.pick(content.extraIds) : "");
            r.say = rnd.pick(content.smallTalk.get(style));
        }
        // новичкам только тон: остальные условия пока нечем выполнить
        if (state.level < 3 && r.chapter == null && !Looks.TONES.contains(r.brief.extra)) r.brief = new Brief(r.brief.style, "");
        r.id = state.nextId++;
        r.at = t;
        state.requests.add(r);
        game.listener.onRequest(r);
    }

    /** Не дождались: уходят с обидой. */
    void dropImpatient(double t) {
        boolean anyone = false;
        for (Request r : state.requests) {
            double patience = !r.person.isEmpty() ? WAIT_FRIEND : r.guest != null ? WAIT_BOOK : WAIT_STRANGER;
            if (!(t - r.at > patience * HOUR)) continue;
            r.gone = anyone = true;
            game.reputation.add(r.person.isEmpty() ? -1 : -2, REP_FLOOR);
            if (!r.person.isEmpty()) state.hearts.put(r.person, Math.max(0, state.hearts.getOrDefault(r.person, 0) - 1));
            GameState.Trouble trouble = new GameState.Trouble("left", t);
            trouble.person = r.person;
            state.troubles.add(trouble);
            state.total.leftWaiting++;
        }
        if (!anyone) return;
        state.requests.removeIf(r -> r.gone);
        state.nextRequestAt = Math.max(state.nextRequestAt, t + gapMillis());
    }

    // ---- ответ

    /** Что вышло из образа. */
    public static final class Result {
        public Looks.Score score;
        public double pay, reputation, gossip;
        public int scraps, hearts;
        /** Текст главы, если это была глава и образ удался; можно попробовать снова, если нет. */
        public String chapterEnd;
        public boolean retryChapter;
        /** Страница книги гостей. */
        public String guestPage;
        /** Чем не угодил, если меньше двух звезд. */
        public List<String> why;
        /** Вещи скоро принесут назад; старая обида забыта. */
        public boolean willReturn, forgiven;
    }

    /** Сколько заплатят за образ с таким числом звезд. */
    public double pay(List<Garment> look, int stars) {
        double sum = 0;
        for (Garment g : look) sum += game.catalog.price(g);
        return Math.round(sum * REQUEST_PAY[stars] * (1 + REQUEST_LEVEL * (state.level - 1)) * (1 + .06 * state.perk("p_tip")) * game.life.charm() * (state.sketch("s2") ? 1.1 : 1));
    }

    public Request request(int id) {
        for (Request r : state.requests) if (r.id == id) return r;
        return null;
    }

    /** Этому гостю платьев не предлагать. */
    public boolean noDress(Request r) { return !r.person.isEmpty() ? content.people.get(r.person).noDress : r.guest != null && content.guest(r.guest).noDress; }

    /** Отдать образ. null: просьбы нет, образ не собран, вещей нет в лавке или это платье для того, кто их не носит. */
    public Result serve(int requestId, List<String> garments) {
        Request r = request(requestId);
        List<Garment> look = game.catalog.garments(garments);
        if (r == null || !game.looks.complete(look)) return null;
        for (String id : garments) if (game.stock.have(id) == 0) return null;
        if (noDress(r)) for (Garment g : look) if (g.category.equals("dress")) return null;

        Result out = new Result();
        Looks.Score score = out.score = game.looks.score(look, r.brief);
        int stars = score.stars;
        boolean friend = !r.person.isEmpty();
        out.pay = pay(look, stars);
        out.scraps = (int) Math.round(stars * (state.sketch("s11") ? 1.5 : 1));
        for (String id : garments) game.stock.take(id);
        for (Garment g : look) game.catalog.countSold(g, 1, true);
        if (stars > 1) game.reputation.addRegulars(stars > 2 ? .6 : .3);
        state.requests.remove(r);
        state.scraps += out.scraps;
        state.total.looks++;
        if (stars == 3) state.total.bestLooks++;
        out.reputation = game.reputation.add((friend ? REP_FRIEND : REP_STRANGER)[stars]);

        if (friend) {
            out.hearts = HEARTS[stars];
            state.hearts.put(r.person, Math.max(0, state.hearts.getOrDefault(r.person, 0) + out.hearts));
            if (r.chapter != null) {
                if (stars >= 2) {
                    state.chapters.put(r.person, r.chapter + 1);
                    state.eventAt = state.now;
                    out.chapterEnd = content.people.get(r.person).chapters.get(r.chapter).end;
                } else out.retryChapter = true;
            }
        }
        if (stars < 2) out.why = game.looks.why(look, r.brief, score);
        out.gossip = game.reputation.gossip(GOSSIP_BY_STARS[stars], r.person, out.why, stars);
        if (stars == 0 && state.level >= 3) {
            GameState.Return back = new GameState.Return();
            back.at = state.now + (5 + game.rnd.next() * 6) * HOUR;
            back.money = Math.round(out.pay * 1.15);
            back.person = r.person;
            back.why = out.why;
            state.returns.add(back);
            out.willReturn = true;
        }
        if (r.guest != null && stars > 1) {
            state.guestBook.put(r.guest, state.now);
            state.eventAt = state.now;
            out.guestPage = content.guest(r.guest).page;
            state.ribbons++;
        }
        if (friend) {
            if (stars < 2 && state.level >= 3) state.grudges.put(r.person, 1);
            else if (stars > 1 && state.grudges.remove(r.person) != null) {
                out.forgiven = true;
                state.hearts.merge(r.person, 1, Integer::sum);
                out.hearts++;
                out.gossip += game.reputation.gossip(-1, null, null, 0);
            }
        }
        if (state.requests.size() == capacity() - 1) state.nextRequestAt = state.now + gapMillis();
        game.progress.gain(out.pay, out.pay * XP * .6);
        return out;
    }

    /** Отказать. Обиды нет, но следующий придет не сразу. */
    public void dismiss(int requestId) {
        if (state.requests.size() == capacity()) state.nextRequestAt = state.now + gapMillis();
        state.requests.removeIf(r -> r.id == requestId);
    }

    /** Недовольные приносят вещи назад: деньги возвращаем, сколько есть. */
    void takeReturns(double t) {
        while (!state.returns.isEmpty() && state.returns.get(0).at <= t) {
            GameState.Return back = state.returns.remove(0);
            double money = Math.min(Math.floor(state.coins), back.money);
            state.coins -= money;
            state.book.goods += money;
            GameState.Trouble trouble = new GameState.Trouble("back", t);
            trouble.person = back.person;
            trouble.why = back.why;
            trouble.money = money;
            state.troubles.add(trouble);
            state.total.returns++;
            game.listener.onReturn(trouble);
        }
    }

    // ---- витрина

    /** Поставить образ в витрину. Вещи остаются в лавке. null, если образ не собран. */
    public Looks.Score setWindow(List<String> garments) {
        List<Garment> look = game.catalog.garments(garments);
        if (!game.looks.complete(look)) return null;
        Looks.Score score = game.looks.score(look, new Brief(game.winds.at(state.now).hot, ""));
        GameState.ShopWindow w = state.window = new GameState.ShopWindow();
        w.garments = new ArrayList<>(garments);
        w.score = score.total;
        w.at = state.now;
        state.total.windows++;
        int day = (int) Math.floor((state.now - state.startedAt) / DAY);
        if (state.windowDay == null || state.windowDay != day) {
            state.windowDay = day;
            state.total.windowDays++;
        }
        return score;
    }

    /** Прибавка к потоку от витрины: до четверти, тает за двое суток. */
    public double windowBonus(double t) {
        if (state.window == null) return 0;
        double left = 1 - (t - state.window.at) / (WINDOW_HOURS * HOUR * (state.sketch("s3") ? 2 : 1));
        return left > 0 ? WINDOW * state.window.score * (.4 + .6 * left) : 0;
    }
}
