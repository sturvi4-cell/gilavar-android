package az.gilavar.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Все, что сохраняется. Только данные, правила живут в {@link Game} и его частях.
 * Время в миллисекундах от 1970 года, но double: сроки бывают с дробной частью.
 */
public final class GameState implements Saved {
    public static final int VERSION = 2;

    /** Партия одной модели на вешалке или в подсобке. */
    public static final class Lot implements Saved {
        public String garment;
        public int count;
        /** Когда вынули из коробки (среднее по партии); до какого часа действует надбавка за вовремя открытую коробку, 0 если ее нет. */
        public double opened, bonusUntil;

        Lot() {}
        Lot(String garment, int count, double opened, double bonusUntil) { this.garment = garment; this.count = count; this.opened = opened; this.bonusUntil = bonusUntil; }

        /** Слить сюда n вещей из другой партии: возраст усредняется по штукам. */
        void mix(Lot from, int n) {
            opened = (opened * count + from.opened * n) / (count + n);
            bonusUntil = Math.max(bonusUntil, from.bonusUntil);
            count += n;
        }

        @Override public void fields(Fields f) {
            garment = f.text("g", garment);
            count = f.whole("n", count);
            opened = f.time("b", opened);
            bonusUntil = f.time("w", bonusUntil);
        }
    }

    /** Столько-то вещей одной модели в коробке. */
    public static final class Pack {
        public final String garment;
        public int count;
        Pack(String garment, int count) { this.garment = garment; this.count = count; }
    }

    public static final class Order implements Saved {
        public String garment;
        public int way;
        public List<Pack> packs = new ArrayList<>();
        public double orderedAt, arrivesAt, cost;
        /** Когда открыли коробку, если в ней еще что-то осталось. */
        public double opened, bonusUntil;
        /** Самый первый заказ в игре. */
        public boolean first;

        @Override public void fields(Fields f) {
            garment = f.text("g", garment);
            way = f.whole("w", way);
            packs = f.packs("it", packs);
            orderedAt = f.time("at", orderedAt);
            arrivesAt = f.time("done", arrivesAt);
            cost = f.number("cost", cost);
            first = f.flag("first", first);
            opened = f.time("b", opened);
            bonusUntil = f.time("w8", bonusUntil);
        }
    }

    /** Партия в мастерской. */
    public static final class Sewing implements Saved {
        public String garment;
        public int count;
        public double startedAt, doneAt;
        /** Часть уже забрали: вторым разом партию не считать. */
        public boolean counted;

        @Override public void fields(Fields f) {
            garment = f.text("g", garment);
            count = f.whole("q", count);
            startedAt = f.time("at", startedAt);
            doneAt = f.time("done", doneAt);
            counted = f.flag("cn", counted);
        }
    }

    /** Ветер моды: что в цене, что нет, и ложный след для прогноза. */
    public static final class Wind implements Saved {
        public String hot, cold, decoy;
        boolean flip;
        public double at, lasts;

        public double until() { return at + lasts; }

        @Override public void fields(Fields f) {
            hot = f.text("s", hot);
            cold = f.text("cold", cold);
            decoy = f.text("decoy", decoy);
            flip = f.bool("flip", flip);
            at = f.time("at", at);
            lasts = f.number("dur", lasts);
        }
    }

    /** Просьба об образе: от постоянного человека, гостя книги или случайного прохожего. */
    public static final class Request implements Saved {
        public int id;
        /** Кто из {@link Content#people}, пусто у остальных. */
        public String person = "";
        /** Кто из {@link Content#guests}, иначе null. */
        public String guest;
        /** Зерно внешности незнакомца; номер главы, если это глава истории. */
        public Integer look, chapter;
        public Content.Brief brief;
        public String say;
        /** Дает второй шанс после неудачного образа. */
        public boolean secondChance;
        public double at;
        transient boolean gone;

        @Override public void fields(Fields f) {
            person = f.text("who", person);
            guest = f.text("u", guest);
            look = f.wholeOrNull("look", look);
            chapter = f.wholeOrNull("c", chapter);
            brief = f.one("b", brief, Content.Brief::new);
            say = f.text("say", say);
            secondChance = f.flag("again", secondChance);
            id = f.whole("id", id);
            at = f.time("at", at);
        }
    }

    public static final class ShopWindow implements Saved {
        public List<String> garments = new ArrayList<>();
        public double score, at;

        @Override public void fields(Fields f) {
            garments = f.texts("ids", garments);
            score = f.number("sc", score);
            at = f.time("at", at);
        }
    }

    public static final class ShowResult implements Saved {
        public int week, score, crowns, ribbons;

        @Override public void fields(Fields f) {
            week = f.whole("w", week);
            score = f.whole("sc", score);
            crowns = f.whole("cr", crowns);
            ribbons = f.whole("rib", ribbons);
        }
    }

    /** Неприятность, о которой стоит рассказать: kind left, back, deal, move или tax. */
    public static final class Trouble implements Saved {
        public String kind, person, name;
        /** Чем не угодил образ: [что, подробность]. */
        public List<String> why;
        public double at, money, fine;

        Trouble() {}
        Trouble(String kind, double at) { this.kind = kind; this.at = at; }

        @Override public void fields(Fields f) {
            kind = f.text("k", kind);
            at = f.time("at", at);
            person = f.text("who", person);
            name = f.text("n", name);
            why = f.texts("why", why);
            money = f.number("v", money);
            fine = f.number("fine", fine);
        }
    }

    public static final class Gossip implements Saved {
        public double at;
        public String person;
        public List<String> why;
        public int stars;

        @Override public void fields(Fields f) {
            at = f.time("at", at);
            person = f.text("who", person);
            why = f.texts("why", why);
            stars = f.whole("st", stars);
        }
    }

    /** Вещи, которые скоро принесут назад. */
    public static final class Return implements Saved {
        public double at, money;
        public String person;
        public List<String> why;

        @Override public void fields(Fields f) {
            at = f.time("at", at);
            money = f.number("v", money);
            person = f.text("who", person);
            why = f.texts("why", why);
        }
    }

    /** Обещание: сшить или собрать столько-то вещей стиля к сроку. */
    public static final class Deal implements Saved {
        public String name, text, style;
        public int need, given;
        /** Сколько дней на все; в первой версии бывало и полтора. */
        public double days;
        public double offerUntil, pay, fine, until;
        public boolean taken;

        @Override public void fields(Fields f) {
            name = f.text("n", name);
            text = f.text("t", text);
            style = f.text("style", style);
            need = f.whole("q", need);
            given = f.whole("got", given);
            days = f.number("days", days);
            offerUntil = f.time("off", offerUntil);
            pay = f.number("pay", pay);
            fine = f.number("fine", fine);
            taken = f.flag("on", taken);
            until = f.time("until", until);
        }
    }

    /** Текущий шаг большого дела. startsAt не ноль, пока следующий шаг еще не начался. */
    public static final class SagaRun implements Saved {
        public int step;
        public double from, need, startsAt;
        public boolean fresh;

        @Override public void fields(Fields f) {
            step = f.whole("k", step);
            from = f.number("c0", from);
            need = f.number("q", need);
            fresh = f.flag("nw", fresh);
            startsAt = f.time("at", startsAt);
        }
    }

    public static final class SurpriseRun implements Saved {
        public int index;
        public double at, budget;

        @Override public void fields(Fields f) {
            index = f.whole("i", index);
            at = f.time("at", at);
            budget = f.number("bud", budget);
        }
    }

    /** Счетчики на начало суток, чтобы посчитать темп. */
    static final class DayStart implements Saved {
        int bestLooks, sewn;

        @Override public void fields(Fields f) {
            bestLooks = f.whole("s", bestLooks);
            sewn = f.whole("w", sewn);
        }
    }

    /** Недельная книга: куда ушли и откуда пришли деньги. Последние пять полей заполняются при закрытии недели. */
    public static final class Book implements Saved {
        public double from, sales, goods, rent, wage, upgrades, draw, living, clothes, events, home, tax, property, returned, lostValue;
        public int lostCount;
        public double to, coins, purse, mood;

        Book() {}
        Book(double from) { this.from = from; }

        @Override public void fields(Fields f) {
            from = f.time("from", from);
            sales = f.number("sales", sales);
            goods = f.number("goods", goods);
            rent = f.number("rent", rent);
            wage = f.number("wage", wage);
            upgrades = f.number("up", upgrades);
            draw = f.number("draw", draw);
            living = f.number("live", living);
            clothes = f.number("wear", clothes);
            events = f.number("event", events);
            home = f.number("home", home);
            tax = f.number("tax", tax);
            property = f.number("prop", property);
            returned = f.number("back", returned);
            lostCount = f.whole("lostN", lostCount);
            lostValue = f.number("lostV", lostValue);
            to = f.time("to", to);
            coins = f.number("coins", coins);
            purse = f.number("purse", purse);
            mood = f.number("mood", mood);
        }
    }

    /** Счетчики за всю игру. */
    public static final class Counters implements Saved {
        public int looks, bestLooks, shows, windows, windowDays, sewn, sold, orders, visitors, lost, emptyShop, recycled, hall, photos, deals, dealsBroken, leftWaiting, returns;
        public double earned, spent, lostValue;
        /** Остались от первой версии, ни на что не влияют. */
        double burn, pure;

        @Override public void fields(Fields f) {
            looks = f.whole("serve", looks);
            bestLooks = f.whole("star3", bestLooks);
            shows = f.whole("show", shows);
            windows = f.whole("window", windows);
            sewn = f.whole("sew", sewn);
            sold = f.whole("sold", sold);
            burn = f.number("burn", burn);
            earned = f.number("earn", earned);
            orders = f.whole("ord", orders);
            visitors = f.whole("vis", visitors);
            lost = f.whole("lost", lost);
            lostValue = f.number("lostV", lostValue);
            emptyShop = f.whole("empty", emptyShop);
            spent = f.number("spent", spent);
            pure = f.number("pure", pure);
            recycled = f.whole("recyc", recycled);
            windowDays = f.whole("winD", windowDays);
            hall = f.whole("hall", hall);
            photos = f.whole("photo", photos);
            deals = f.whole("deal", deals);
            dealsBroken = f.whole("broken", dealsBroken);
            leftWaiting = f.whole("left", leftWaiting);
            returns = f.whole("ret", returns);
        }
    }

    /** Хозяйка: прическа, поза и что на ней надето. */
    public static final class Owner implements Saved {
        public int skin = 1;
        public String tone = "brown", hair = "long", lip = "soft", pose = "stand";
        public List<String> wear = new ArrayList<>(Arrays.asList("t1a", "t1b", "t1d"));

        @Override public void fields(Fields f) {
            skin = f.whole("skin", skin);
            tone = f.text("tone", tone);
            hair = f.text("hair", hair);
            lip = f.text("lip", lip);
            pose = f.text("pose", pose);
            wear = f.texts("wear", wear);
        }
    }

    public static final class Photo implements Saved {
        /** Наряд одной строкой: по ней видно повтор. */
        String key;
        public String place, pose, hair, tone, lip;
        public List<String> wear = new ArrayList<>();
        public int skin;
        public double at;

        @Override public void fields(Fields f) {
            key = f.text("k", key);
            wear = f.texts("wear", wear);
            place = f.text("place", place);
            pose = f.text("pose", pose);
            hair = f.text("hair", hair);
            tone = f.text("tone", tone);
            lip = f.text("lip", lip);
            skin = f.whole("skin", skin);
            at = f.time("at", at);
        }
    }

    /** Память о часах телефона, см. {@link PhoneClock}. Сдвигается отдельно от остального. */
    static final class ClockMemory implements Saved {
        double wall, shop, lagFrom, frozenFrom;
        Long uptime;
        String boot;

        ClockMemory() {}
        ClockMemory(double wall, double shop) { this.wall = wall; this.shop = shop; }

        @Override public void fields(Fields f) {
            wall = f.number("w", wall);
            uptime = f.longOrNull("m", uptime);
            boot = f.text("b", boot);
            shop = f.number("t", shop);
            lagFrom = f.number("lag", lagFrom);
            frozenFrom = f.number("fz", frozenFrom);
        }
    }

    // ---- часы и случайность
    int version = VERSION;
    /** Минуты к востоку от Гринвича; null: берется у телефона. */
    Integer timeZone;
    ClockMemory clock;
    int rng;
    public double startedAt;
    /** До какого времени досчитана лавка. */
    public double now;
    /** Когда хозяйка была тут в последний раз. */
    public double onlineAt;

    // ---- лавка
    public double coins = 260;
    public double xp;
    public int level = 1;
    public int scraps, ribbons;
    /** Вешалки по порядку, null у пустой. */
    public List<Lot> racks = new ArrayList<>();
    public List<Lot> store = new ArrayList<>();
    public List<Order> orders = new ArrayList<>();
    public Map<String, Integer> upgrades = new LinkedHashMap<>(), perks = new LinkedHashMap<>();
    /** Восстановленные эскизы, когда. */
    public Map<String, Double> sketches = new LinkedHashMap<>();
    public Map<String, Integer> soldByGarment = new LinkedHashMap<>(), soldByStyle = new LinkedHashMap<>();
    /** Сколько недавно купили этой модели: чем больше, тем меньше ее хотят. Гаснет вдвое за сутки. */
    Map<String, Double> saturation = new LinkedHashMap<>();
    /** Что висело на вешалке, пока она не опустела. */
    public TreeMap<Integer, String> lastOnRack = new TreeMap<>();
    /** Не доливать проданное из подсобки самой. */
    public boolean manualRefill;
    public Map<String, Integer> decor = new LinkedHashMap<>();
    public Map<String, String> decorInUse = new LinkedHashMap<>();
    public ShopWindow window;
    Integer windowDay;

    // ---- люди
    /** Ждут хозяйку (в отсутствие копится дробями). */
    public double crowd = 1;
    TimeList visits = new TimeList();
    /** Постоянные покупательницы. */
    public double regulars;
    /** Сколько вещей в день уходит из рук хозяйки: сглаженное, было ли посчитано, за сегодня. */
    double byHandPerDay;
    boolean byHandKnown;
    int byHandToday;
    /** Упущено по моделям, недавнее. */
    public Map<String, Double> lostByGarment = new LinkedHashMap<>();
    public double reputation = Balance.REP_START;
    public double gossip;
    public List<Gossip> gossipList = new ArrayList<>();
    public List<Request> requests = new ArrayList<>();
    double nextRequestAt;
    int nextId = 1;
    Map<String, Double> seenAt = new LinkedHashMap<>();
    public Map<String, Integer> hearts = new LinkedHashMap<>(), chapters = new LinkedHashMap<>();
    Map<String, Integer> grudges = new LinkedHashMap<>();
    /** Страницы книги гостей, когда. */
    public Map<String, Double> guestBook = new LinkedHashMap<>();
    double nextGuestAt;
    String lastGuest;
    List<Return> returns = new ArrayList<>();
    public List<Trouble> troubles = new ArrayList<>();
    public Deal deal;
    double nextDealAt;
    /** Удачных ответов в зале подряд. */
    public int chain;

    // ---- мода, показы, мастерская, большие дела
    List<Wind> winds = new ArrayList<>();
    public int lastShowWeek = -1;
    public List<ShowResult> shows = new ArrayList<>();
    public List<Content.Garment> designs = new ArrayList<>();
    public List<Sewing> sewing = new ArrayList<>();
    public Map<String, Double> projects = new LinkedHashMap<>();
    public int tours, loans;
    SagaRun saga;
    int sagaIndex;
    double nextSagaAt;
    public Map<String, Double> sagasDone = new LinkedHashMap<>();
    /** Последнее событие: уровень, глава, покупка. После долгой тишины приходит гость книги. */
    double eventAt;

    // ---- письма, прогулки, подсказки экрана
    public int letters = 1;
    double nextLetterAt;
    int letterIndex;
    int findDay, findsToday;
    /** Отметки экрана: показанная история, шаг обучения. Движок их не читает. */
    public int story, tutorial;
    double helperAt;

    // ---- хозяйка
    /** Ее кошелек и какую долю выручки она берет себе (0..1). */
    public double purse = 40, pay = Balance.PAY;
    /** Как живет, от 0 (скромно) до 4; как вышло на деле за последние сутки: -1, если не хватило и на скромно. */
    public int lifeLevel = 1;
    public Integer livedAs;
    public double mood = 60;
    public String rent = "r0";
    /** Своя собственность, когда куплена; в каком из своих домов живет, пусто если снимает. */
    public Map<String, Double> owned = new LinkedHashMap<>();
    public String livesIn = "";
    int lateRent;
    double taxDue, weeklyIncome, earnedBefore, nextBillAt;
    public Book book = new Book();
    public List<Book> oldBooks = new ArrayList<>();
    /** Готов недельный отчет; экран снимает, когда показал. */
    public boolean statementReady;
    public SurpriseRun surprise;
    double nextSurpriseAt;
    int surpriseCount;
    public Owner owner = new Owner();
    /** Внешность для экрана: движок хранит ее как есть. */
    public Map<String, Object> appearance = new LinkedHashMap<>(), layout = new LinkedHashMap<>();
    public Map<String, Integer> closet = new LinkedHashMap<>();
    public int taste;
    public List<Photo> album = new ArrayList<>();

    // ---- темп
    public Counters total = new Counters();
    double soldPerDay, bestLooksPerDay, sewnPerDay;
    int soldBefore;
    DayStart dayStart;
    /** Переведено из первой версии: экран может рассказать, что изменилось. */
    public boolean migrated;

    GameState() {}

    @Override public void fields(Fields f) {
        version = f.whole("v", version);
        timeZone = f.wholeOrNull("tz", timeZone);
        clock = f.one("ck", clock, ClockMemory::new);
        rng = f.whole("rng", rng);
        startedAt = f.time("start", startedAt);
        now = f.time("t", now);
        onlineAt = f.time("on", onlineAt);

        coins = f.number("coins", coins);
        xp = f.number("xp", xp);
        level = f.whole("lv", level);
        scraps = f.whole("scraps", scraps);
        ribbons = f.whole("ribbons", ribbons);
        racks = f.many("racks", racks, Lot::new);
        store = f.many("store", store, Lot::new);
        orders = f.many("orders", orders, Order::new);
        upgrades = f.counts("up", upgrades);
        perks = f.counts("perks", perks);
        sketches = f.times("sketches", sketches);
        soldByGarment = f.counts("sold", soldByGarment);
        soldByStyle = f.counts("st", soldByStyle);
        saturation = f.numbers("sat", saturation);
        lastOnRack = f.byIndex("last", lastOnRack);
        manualRefill = f.flag("hand", manualRefill);
        decor = f.counts("decor", decor);
        decorInUse = f.names("use", decorInUse);
        window = f.one("win", window, ShopWindow::new);
        windowDay = f.wholeOrNull("winDay", windowDay);

        crowd = f.number("crowd", crowd);
        visits = f.timeList("vis", visits);
        regulars = f.number("reg", regulars);
        byHandPerDay = f.number("ex", byHandPerDay);
        byHandKnown = f.flag("ex0", byHandKnown);
        byHandToday = f.whole("exN", byHandToday);
        lostByGarment = f.numbers("lostBy", lostByGarment);
        reputation = f.number("rep", reputation);
        gossip = f.number("gos", gossip);
        gossipList = f.many("gosL", gossipList, Gossip::new);
        requests = f.many("reqs", requests, Request::new);
        nextRequestAt = f.time("reqAt", nextRequestAt);
        nextId = f.whole("rid", nextId);
        seenAt = f.times("seen", seenAt);
        hearts = f.counts("hearts", hearts);
        chapters = f.counts("chap", chapters);
        grudges = f.counts("grudge", grudges);
        guestBook = f.times("gb", guestBook);
        nextGuestAt = f.time("gbAt", nextGuestAt);
        lastGuest = f.text("gbLast", lastGuest);
        returns = f.many("back", returns, Return::new);
        troubles = f.many("lost", troubles, Trouble::new);
        deal = f.one("deal", deal, Deal::new);
        nextDealAt = f.time("dealAt", nextDealAt);
        chain = f.whole("chain", chain);

        winds = f.many("winds", winds, Wind::new);
        lastShowWeek = f.whole("showWk", lastShowWeek);
        shows = f.many("shows", shows, ShowResult::new);
        designs = f.many("designs", designs, Content.Garment::new);
        sewing = f.many("sew", sewing, Sewing::new);
        projects = f.times("proj", projects);
        tours = f.whole("tours", tours);
        loans = f.whole("loans", loans);
        saga = f.one("sg", saga, SagaRun::new);
        sagaIndex = f.whole("sgI", sagaIndex);
        nextSagaAt = f.time("sgAt", nextSagaAt);
        sagasDone = f.times("sgDone", sagasDone);
        eventAt = f.time("evAt", eventAt);

        letters = f.whole("letters", letters);
        nextLetterAt = f.time("letterAt", nextLetterAt);
        letterIndex = f.whole("letterN", letterIndex);
        findDay = f.whole("findDay", findDay);
        findsToday = f.whole("findN", findsToday);
        story = f.whole("story", story);
        tutorial = f.whole("tut", tutorial);
        helperAt = f.time("helpAt", helperAt);

        purse = f.number("purse", purse);
        pay = f.number("pay", pay);
        lifeLevel = f.whole("life", lifeLevel);
        livedAs = f.wholeOrNull("lived", livedAs);
        mood = f.number("mood", mood);
        rent = f.text("rent", rent);
        owned = f.times("own", owned);
        livesIn = f.text("livein", livesIn);
        lateRent = f.whole("late", lateRent);
        taxDue = f.number("taxDue", taxDue);
        weeklyIncome = f.number("bud", weeklyIncome);
        earnedBefore = f.number("earn0", earnedBefore);
        nextBillAt = f.time("billAt", nextBillAt);
        book = f.one("bk", book, Book::new);
        oldBooks = f.many("bkOld", oldBooks, Book::new);
        statementReady = f.flag("stmt", statementReady);
        surprise = f.one("lev", surprise, SurpriseRun::new);
        nextSurpriseAt = f.time("levAt", nextSurpriseAt);
        surpriseCount = f.whole("levN", surpriseCount);
        owner = f.one("me", owner, Owner::new);
        appearance = f.free("m", appearance);
        layout = f.free("lay", layout);
        closet = f.counts("closet", closet);
        taste = f.whole("taste", taste);
        album = f.many("album", album, Photo::new);

        total = f.one("n", total, Counters::new);
        soldPerDay = f.number("avg", soldPerDay);
        bestLooksPerDay = f.number("av3", bestLooksPerDay);
        sewnPerDay = f.number("avS", sewnPerDay);
        soldBefore = f.whole("sd0", soldBefore);
        dayStart = f.one("a0", dayStart, DayStart::new);
        migrated = f.flag("moved", migrated);
    }

    public String toJson() { return Json.write(Fields.Writer.tree(this)); }

    // ---- короткие вопросы к состоянию
    int upgrade(String id) { return upgrades.getOrDefault(id, 0); }
    int perk(String id) { return perks.getOrDefault(id, 0); }
    boolean sketch(String id) { return sketches.containsKey(id); }
}
