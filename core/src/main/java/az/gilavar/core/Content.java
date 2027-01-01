package az.gilavar.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Все, что можно править без знания кода: вещи, ветра, люди, письма, цены.
 * Лежит в content.json, который делает tools/export-content.js. После загрузки не меняется, одного экземпляра хватает на все приложение.
 */
public final class Content {
    /** Вещь. collection: номер коллекции с единицы, 0 у своих моделей и эскизов Сафии. main и second: главный и второй стиль. */
    public static final class Garment implements Saved {
        public String id, name, category, silhouette, color, color2, print = "", main, second;
        public int collection;
        /** Эскиз Сафии; своя модель игрока. */
        public boolean sketch, own;

        @Override public void fields(Fields f) {
            id = f.text("id", id);
            name = f.text("n", name);
            category = f.text("cat", category);
            silhouette = f.text("sil", silhouette);
            color = f.text("c1", color);
            color2 = f.text("c2", color2);
            print = f.text("pr", print);
            main = f.text("main", main);
            second = f.text("second", second);
            collection = f.whole("tier", collection);
            sketch = f.flag("sketch", sketch);
            own = f.flag("own", own);
        }
    }

    /** Пожелание к образу: стиль и условие (warm, cool, light, dark, print, noprint, outer, bag или пусто). */
    public static final class Brief implements Saved {
        public String style, extra = "";

        public Brief() {}
        public Brief(String style, String extra) { this.style = style; this.extra = extra; }

        @Override public void fields(Fields f) {
            style = f.text("style", style);
            extra = f.text("extra", extra);
        }
    }

    public static final class Style {
        public final String id, name, wind, hex;
        Style(String id, Map<?, ?> m) { this.id = id; name = str(m, "n"); wind = str(m, "wind"); hex = str(m, "c"); }
    }

    /** Цвет: groups это слова warm, cool, light, dark; у нейтральных нет тона (hue == null). */
    public static final class Color {
        public final String id, name, hex, groups;
        public final Double hue;
        Color(String id, String name, List<?> a) { this.id = id; this.name = name; hex = (String) a.get(0); hue = (Double) a.get(1); groups = (String) a.get(2); }
    }

    /** Глава истории человека: сколько нужно сердец, пожелание, слова до и после. */
    public static final class Chapter {
        public final double hearts;
        public final Brief brief;
        public final String say, end;
        Chapter(List<?> a) { hearts = num(a, 0); brief = brief(a.get(1)); say = (String) a.get(2); end = (String) a.get(3); }
    }

    public static final class Person {
        public final String id, name, role;
        /** С какого уровня заходит. */
        public final int level;
        public final List<String> likes;
        /** Платья не предлагать. */
        public final boolean noDress;
        public final List<Chapter> chapters = new ArrayList<>();
        Person(String id, int level, Map<?, ?> m) {
            this.id = id;
            this.level = level;
            name = str(m, "n");
            role = str(m, "r");
            likes = strings(m.get("likes"));
            noDress = num(m, "nodress", 0) != 0;
            for (Object c : list(m, "ch")) chapters.add(new Chapter((List<?>) c));
        }
    }

    /** Гость книги: приходит один раз, удачный образ оставляет страницу. */
    public static final class Guest {
        public final String id, name, say, page;
        public final Brief brief;
        public final boolean noDress;
        Guest(Map<?, ?> m) { id = str(m, "id"); name = str(m, "n"); say = str(m, "say"); page = str(m, "end"); brief = brief(m.get("b")); noDress = num(m, "m", 0) != 0; }
    }

    /** Способ завоза. leadHours: за сколько часов заказать, hours: в какие часы приезжает, priceK: множитель закупки, extraModels: сколько моделей кладут в пару. */
    public static final class Way {
        public final int index;
        public final String id, name, text;
        public final double leadHours, quantity, priceK;
        public final int[] hours;
        public final int extraModels;
        /** Только прошлые коллекции; дальняя дорога. */
        public final boolean oldOnly, far;
        Way(int index, Map<?, ?> m) {
            this.index = index;
            id = str(m, "id");
            name = str(m, "n");
            text = str(m, "t");
            leadHours = num(m, "lead", 0);
            quantity = num(m, "q", 0);
            priceK = num(m, "k", 1);
            hours = ints(list(m, "at"));
            extraModels = (int) num(m, "mix", 0);
            oldOnly = num(m, "basic", 0) != 0;
            far = num(m, "far", 0) != 0;
        }
    }

    /** Улучшение лавки: levels и costs по номеру ступени. */
    public static final class Upgrade {
        public final String id, name, text;
        public final int max;
        public final int[] levels;
        public final double[] costs;
        Upgrade(String id, Map<?, ?> m) { this.id = id; name = str(m, "n"); text = str(m, "d"); max = (int) num(m, "max", 0); levels = ints(list(m, "lv")); costs = doubles(list(m, "cost")); }
    }

    /** Умение за ленты с показов. */
    public static final class Perk {
        public final String id, name, text;
        public final int max;
        public final int[] costs;
        Perk(List<?> a) { id = (String) a.get(0); name = (String) a.get(1); text = (String) a.get(2); max = (int) num(a, 3); costs = ints((List<?>) a.get(4)); }
    }

    /** Украшение зала. slot: wall, floor, lamp, glass, pet. */
    public static final class Decor {
        public final String slot, id, name;
        public final int level;
        public final double cost;
        Decor(List<?> a) { slot = (String) a.get(0); id = (String) a.get(1); name = (String) a.get(2); level = (int) num(a, 3); cost = num(a, 4); }
    }

    /** Дело для города за окном. */
    public static final class Project {
        public final String id, name, text;
        public final int level, ribbons;
        public final double cost;
        Project(Map<?, ?> m) { id = str(m, "id"); name = str(m, "n"); text = str(m, "t"); level = (int) num(m, "lv", 1); cost = num(m, "cost", 0); ribbons = (int) num(m, "rib", 0); }
    }

    /** Условие эскиза: что считать (sold, serve, hearts...), у кого или в каком стиле, сколько. */
    public static final class Need {
        public final String kind, arg;
        public final double count;
        Need(List<?> a) { kind = (String) a.get(0); arg = (String) a.get(1); count = num(a, 2); }
    }

    public static final class Sketch {
        public final String id, name, text, effect;
        public final List<Need> needs = new ArrayList<>();
        public final Garment garment;
        Sketch(Map<?, ?> m) {
            id = str(m, "id");
            name = str(m, "n");
            text = str(m, "t");
            effect = str(m, "perk");
            for (Object n : list(m, "req")) needs.add(new Need((List<?>) n));
            garment = garment(m.get("g"));
        }
    }

    /** Шаг большого дела. amount для sold в днях обычной торговли, для pay в дневных бюджетах. */
    public static final class Step {
        public final String kind, arg, text;
        public final double amount;
        Step(List<?> a) { kind = (String) a.get(0); arg = (String) a.get(1); amount = num(a, 2); text = (String) a.get(3); }
    }

    public static final class Saga {
        public final String id, name, text, poster;
        public final List<Step> steps = new ArrayList<>();
        Saga(Map<?, ?> m) { id = str(m, "id"); name = str(m, "n"); text = str(m, "t"); poster = str(m, "art"); for (Object s : list(m, "s")) steps.add(new Step((List<?>) s)); }
    }

    /** Подарок за решение: kind hearts (кому, сколько), rep, scraps, crowd или deal. */
    public static final class Gift {
        public final String kind, who;
        public final double amount;
        Gift(List<?> a) {
            kind = (String) a.get(0);
            who = a.size() > 2 ? (String) a.get(1) : null;
            amount = a.size() > 2 ? num(a, 2) : a.size() > 1 ? num(a, 1) : 0;
        }
    }

    /** Ответ на сюрприз: кнопка, доля дневного бюджета, настроение, что вышло, подарок (может быть null). */
    public static final class Choice {
        public final String name, text;
        public final double costK, mood;
        public final Gift gift;
        Choice(List<?> a) { name = (String) a.get(0); costK = num(a, 1); mood = num(a, 2); text = (String) a.get(3); gift = a.size() > 4 && a.get(4) != null ? new Gift((List<?>) a.get(4)) : null; }
    }

    public static final class Surprise {
        public final String name, text;
        public final List<Choice> choices = new ArrayList<>();
        Surprise(Map<?, ?> m) { name = str(m, "n"); text = str(m, "t"); for (Object c : list(m, "o")) choices.add(new Choice((List<?>) c)); }
    }

    /** Место, где живут: съемное или свое. */
    public interface Home {
        String id();
        String name();
        double mood();
    }

    public static final class Rent implements Home {
        public final String id, name, text;
        public final int level;
        public final double perDay, mood;
        Rent(Map<?, ?> m) { id = str(m, "id"); name = str(m, "n"); text = str(m, "t"); level = (int) num(m, "lv", 1); perDay = num(m, "day", 0); mood = num(m, "mood", 0); }
        @Override public String id() { return id; }
        @Override public String name() { return name; }
        @Override public double mood() { return mood; }
    }

    /** Собственность. resale: доля цены при продаже, weeklyTax и dailyKeep: доли цены, fast и cheap: множители времени и цены завоза. */
    public static final class Property implements Home {
        public final String id, type, name, text;
        public final int level;
        public final double price, resale, weeklyTax, dailyKeep, mood, joy, fast, cheap;
        Property(Map<?, ?> m) {
            id = str(m, "id");
            type = str(m, "type");
            name = str(m, "n");
            text = str(m, "t");
            level = (int) num(m, "lv", 1);
            price = num(m, "price", 0);
            resale = num(m, "resale", 0);
            weeklyTax = num(m, "tax", 0);
            dailyKeep = num(m, "keep", 0);
            mood = num(m, "mood", 0);
            joy = num(m, "joy", 0);
            fast = num(m, "fast", 1);
            cheap = num(m, "cheap", 1);
        }
        @Override public String id() { return id; }
        @Override public String name() { return name; }
        @Override public double mood() { return mood; }
    }

    public static final class Letter {
        public final String from, text, kind;
        Letter(List<?> a) { from = (String) a.get(0); text = (String) a.get(1); kind = (String) a.get(2); }
    }

    /** Находка на прогулке: kind coins или scraps. */
    public static final class Find {
        public final String text, kind;
        public final double amount;
        Find(List<?> a) { text = (String) a.get(0); kind = (String) a.get(1); amount = num(a, 2); }
    }

    /** Что открывает вкус: kind pose, place или frame. */
    public static final class TasteStep {
        public final int from;
        public final String kind, id, text;
        TasteStep(List<?> a) { from = (int) num(a, 0); kind = (String) a.get(1); id = (String) a.get(2); text = (String) a.get(3); }
    }

    public final Map<String, Style> styles = new LinkedHashMap<>();
    public final Map<String, Color> colors = new LinkedHashMap<>();
    /** Категории: имя и множитель цены. */
    public final Map<String, String> categoryNames = new LinkedHashMap<>();
    final Map<String, Double> categoryPrice = new HashMap<>();
    /** Вещи из коллекций, от первой к последней. */
    public final List<Garment> garments = new ArrayList<>();
    public final Map<String, Person> people = new LinkedHashMap<>();
    public final List<Guest> guests = new ArrayList<>();
    public final List<Way> ways = new ArrayList<>();
    public final Map<String, Upgrade> upgrades = new LinkedHashMap<>();
    public final List<Perk> perks = new ArrayList<>();
    public final List<Decor> decor = new ArrayList<>();
    public final List<Project> projects = new ArrayList<>();
    public final List<Sketch> sketches = new ArrayList<>();
    public final List<Saga> sagas = new ArrayList<>();
    public final List<Surprise> surprises = new ArrayList<>();
    public final List<Rent> rents = new ArrayList<>();
    public final List<Property> properties = new ArrayList<>();
    public final List<Letter> letters = new ArrayList<>();
    public final List<Find> finds = new ArrayList<>();
    public final List<TasteStep> taste = new ArrayList<>();
    /** Условия образа с подписями; силуэты по категориям. */
    public final Map<String, String> extras = new LinkedHashMap<>();
    public final Map<String, List<String>> silhouettes = new LinkedHashMap<>();

    final List<String> styleIds, extraIds, categoryIds, shows, tours, secondChance, bare, soldOut, clock, days, months;
    final Map<String, List<String>> smallTalk, smallTalkNoDress = new HashMap<>(), hallTalk;
    final List<String[]> deals = new ArrayList<>();
    final int[] collectionLevels;
    final double[] collectionPrices, sketchCosts;
    private final double[] tourCosts, income;
    private final Map<String, String> silhouetteStyle = new HashMap<>(), printStyle = new HashMap<>();
    private final Map<String, Garment> garmentById = new HashMap<>();
    private final Map<String, Guest> guestById = new HashMap<>();
    private final Map<String, Object> raw;

    private Content(String json) {
        raw = Json.parseObject(json);
        map("STYLES").forEach((id, v) -> styles.put((String) id, new Style((String) id, (Map<?, ?>) v)));
        map("PAL").forEach((id, v) -> colors.put((String) id, new Color((String) id, str(map("COLOR_NAMES"), (String) id), (List<?>) v)));
        map("CATS").forEach((id, v) -> {
            categoryNames.put((String) id, str((Map<?, ?>) v, "n"));
            categoryPrice.put((String) id, num((Map<?, ?>) v, "k", 1));
        });
        map("G").forEach((id, v) -> garments.add(garment(v)));
        // порядок как в FOLK_LV: он решает, кто придет первым при прочих равных
        map("FOLK_LV").forEach((id, level) -> people.put((String) id, new Person((String) id, ((Number) level).intValue(), (Map<?, ?>) map("PEOPLE").get(id))));
        map("UP").forEach((id, v) -> upgrades.put((String) id, new Upgrade((String) id, (Map<?, ?>) v)));
        map("EXTRA").forEach((id, v) -> extras.put((String) id, (String) v));
        map("SILS").forEach((id, v) -> silhouettes.put((String) id, strings(v)));
        map("SIL_ST").forEach((id, v) -> silhouetteStyle.put((String) id, (String) v));
        map("PRINTS").forEach((id, v) -> printStyle.put((String) id, (String) ((List<?>) v).get(1)));
        for (Object o : rows("GUEST")) guests.add(new Guest((Map<?, ?>) o));
        for (Object o : rows("WAYS")) ways.add(new Way(ways.size(), (Map<?, ?>) o));
        for (Object o : rows("PERKS")) perks.add(new Perk((List<?>) o));
        for (Object o : rows("DECOR")) decor.add(new Decor((List<?>) o));
        for (Object o : rows("PROJ")) projects.add(new Project((Map<?, ?>) o));
        for (Object o : rows("SK")) sketches.add(new Sketch((Map<?, ?>) o));
        for (Object o : rows("SAGA")) sagas.add(new Saga((Map<?, ?>) o));
        for (Object o : rows("LIFE_EV")) surprises.add(new Surprise((Map<?, ?>) o));
        for (Object o : rows("RENTS")) rents.add(new Rent((Map<?, ?>) o));
        for (Object o : rows("PROPS")) properties.add(new Property((Map<?, ?>) o));
        for (Object o : rows("LETTERS")) letters.add(new Letter((List<?>) o));
        for (Object o : rows("FINDS")) finds.add(new Find((List<?>) o));
        for (Object o : rows("TASTE")) taste.add(new TasteStep((List<?>) o));
        for (Object o : rows("DEALS")) deals.add(strings(o).toArray(new String[0]));
        styleIds = new ArrayList<>(styles.keySet());
        extraIds = new ArrayList<>(extras.keySet());
        categoryIds = new ArrayList<>(categoryNames.keySet());
        shows = lines("SHOWS");
        tours = lines("TOURS");
        secondChance = lines("AGAIN");
        bare = lines("BARE");
        soldOut = lines("NOTHING");
        clock = lines("CLOCK");
        days = lines("DAYS");
        months = lines("MONTHS");
        smallTalk = linesByKey("SMALL");
        hallTalk = linesByKey("ASK");
        smallTalk.forEach((style, all) -> smallTalkNoDress.put(style, withoutFeminine(all)));
        collectionLevels = ints(rows("TIER_LV"));
        collectionPrices = doubles(rows("TIER_P"));
        sketchCosts = doubles(rows("SKC"));
        tourCosts = doubles(rows("TOUR_COST"));
        income = doubles(rows("INCOME"));
        for (Garment g : garments) garmentById.put(g.id, g);
        for (Sketch s : sketches) garmentById.put(s.id, s.garment);
        for (Guest g : guests) guestById.put(g.id, g);
    }

    /** Из текста content.json. */
    public static Content parse(String json) { return new Content(json); }

    /** Из потока в UTF-8, например из assets. Поток закрывает вызывающий. */
    public static Content load(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 17);
        byte[] part = new byte[8192];
        for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
        return parse(out.toString("UTF-8"));
    }

    /** Та копия, что лежит рядом с классами библиотеки. */
    public static Content bundled() {
        try (InputStream in = Content.class.getResourceAsStream("/az/gilavar/core/content.json")) {
            if (in == null) throw new IllegalStateException("content.json не попал в сборку");
            return load(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Вещь из коллекций или эскиз; null, если это своя модель игрока или такой нет. */
    public Garment garment(String id) { return garmentById.get(id); }
    public Guest guest(String id) { return guestById.get(id); }
    public Property property(String id) { for (Property p : properties) if (p.id.equals(id)) return p; return null; }
    public Rent rent(String id) { for (Rent r : rents) if (r.id.equals(id)) return r; return null; }
    public Project project(String id) { for (Project p : projects) if (p.id.equals(id)) return p; return null; }
    public Perk perk(String id) { for (Perk p : perks) if (p.id.equals(id)) return p; return null; }
    public Decor decor(String id) { for (Decor d : decor) if (d.id.equals(id)) return d; return null; }

    /** Реплики и подписи, которые нужны только экрану: THANKS_M, WOW, OKAY, NOPE, PRAISE, LEAVE... */
    public List<String> lines(String key) { return Collections.unmodifiableList(strings(raw.get(key))); }
    /** Любой раздел content.json как есть: STORY, THANKS, LIFE, HAIRS, TONES и другие. */
    public Object section(String key) { return raw.get(key); }

    /** Доход опытной хозяйки за день на этом уровне: от него считаются цены и опыт. */
    double income(int level) { return income[Math.min(level, income.length - 1)]; }
    double tourCost(int done) { return tourCosts[Math.min(done, tourCosts.length - 1)]; }
    /** Самая новая коллекция на этом уровне, с единицы. */
    int newestCollection(int level) {
        int newest = 1;
        for (int i = 0; i < collectionLevels.length; i++) if (level >= collectionLevels[i]) newest = i + 1;
        return newest;
    }
    String silhouetteStyle(String silhouette) { return silhouetteStyle.get(silhouette); }
    String printStyle(String print) { return printStyle.get(print); }

    /** Реплики, которые подходят и мужчине: без «самая младшая» и «написала». */
    private static List<String> withoutFeminine(List<String> all) {
        List<String> out = new ArrayList<>();
        for (String s : all) if (!(s.contains("ая.") || s.contains("ая,") || s.contains("ла.") || s.contains("ла,"))) out.add(s);
        return out;
    }

    // ---- разбор
    private Map<?, ?> map(String key) { return (Map<?, ?>) raw.get(key); }
    private List<?> rows(String key) { return (List<?>) raw.get(key); }
    private Map<String, List<String>> linesByKey(String key) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        map(key).forEach((k, v) -> out.put((String) k, strings(v)));
        return out;
    }
    private static String str(Map<?, ?> m, String key) { return (String) m.get(key); }
    private static double num(Map<?, ?> m, String key, double other) { Object v = m.get(key); return v == null ? other : ((Number) v).doubleValue(); }
    private static double num(List<?> a, int i) { return ((Number) a.get(i)).doubleValue(); }
    private static List<?> list(Map<?, ?> m, String key) { return (List<?>) m.get(key); }
    private static Brief brief(Object o) { return new Brief(str((Map<?, ?>) o, "style"), str((Map<?, ?>) o, "extra")); }
    private static Garment garment(Object o) { Garment g = new Garment(); g.fields(new Fields.Reader((Map<?, ?>) o)); return g; }
    private static List<String> strings(Object o) { List<String> out = new ArrayList<>(); for (Object x : (List<?>) o) out.add((String) x); return out; }
    private static int[] ints(List<?> a) { int[] out = new int[a.size()]; for (int i = 0; i < out.length; i++) out[i] = (int) num(a, i); return out; }
    private static double[] doubles(List<?> a) { double[] out = new double[a.size()]; for (int i = 0; i < out.length; i++) out[i] = num(a, i); return out; }
}
