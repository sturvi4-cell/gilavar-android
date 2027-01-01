package az.gilavar.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Обход полей состояния. Три режима: {@link Writer} собирает дерево для JSON, {@link Reader} раскладывает его обратно,
 * {@link Shifter} двигает все отметки времени разом. Короткие ключи те же, что у веб-версии, поэтому ее сохранения читаются здесь и наоборот.
 */
abstract class Fields {
    /** Единственная операция режима: что делать со значением под этим ключом. */
    abstract Object exchange(String key, Object value, Kind kind);

    /** Вложенный объект: null остается null. */
    abstract <X extends Saved> X nested(Object item, Supplier<X> make);

    enum Kind { PLAIN, TIME, TIMES, TIME_MAP }

    // ---- простые поля
    double number(String key, double v) { return ((Number) orElse(exchange(key, v, Kind.PLAIN), v)).doubleValue(); }
    int whole(String key, int v) { return ((Number) orElse(exchange(key, v, Kind.PLAIN), v)).intValue(); }
    Integer wholeOrNull(String key, Integer v) { Number n = (Number) exchange(key, v, Kind.PLAIN); return n == null ? null : n.intValue(); }
    Long longOrNull(String key, Long v) { Number n = (Number) exchange(key, v, Kind.PLAIN); return n == null ? null : n.longValue(); }
    /** Отметка времени: сдвигается вместе с часами. */
    double time(String key, double v) { return ((Number) orElse(exchange(key, v, Kind.TIME), v)).doubleValue(); }
    String text(String key, String v) { return (String) exchange(key, v, Kind.PLAIN); }
    /** В сохранении 1 и 0, как в веб-версии, но понимает и true. */
    boolean flag(String key, boolean v) { return truth(exchange(key, v ? 1 : 0, Kind.PLAIN)); }
    boolean bool(String key, boolean v) { return truth(exchange(key, v, Kind.PLAIN)); }

    // ---- списки и таблицы
    @SuppressWarnings("unchecked")
    List<String> texts(String key, List<String> v) { List<String> got = (List<String>) exchange(key, v, Kind.PLAIN); return got == v || got == null ? got : new ArrayList<>(got); }
    @SuppressWarnings("unchecked")
    Map<String, Object> free(String key, Map<String, Object> v) { return orElse((Map<String, Object>) exchange(key, v, Kind.PLAIN), v); }
    @SuppressWarnings("unchecked")
    Map<String, String> names(String key, Map<String, String> v) { return orElse((Map<String, String>) exchange(key, v, Kind.PLAIN), v); }

    Map<String, Integer> counts(String key, Map<String, Integer> v) {
        Object got = exchange(key, v, Kind.PLAIN);
        if (got == v || got == null) return v;
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) got).entrySet()) out.put((String) e.getKey(), ((Number) e.getValue()).intValue());
        return out;
    }

    Map<String, Double> numbers(String key, Map<String, Double> v) { return doubles(key, v, Kind.PLAIN); }
    Map<String, Double> times(String key, Map<String, Double> v) { return doubles(key, v, Kind.TIME_MAP); }

    private Map<String, Double> doubles(String key, Map<String, Double> v, Kind kind) {
        Object got = exchange(key, v, kind);
        if (got == v || got == null) return v;
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) got).entrySet()) out.put((String) e.getKey(), ((Number) e.getValue()).doubleValue());
        return out;
    }

    /** Таблица «номер вешалки: модель». */
    TreeMap<Integer, String> byIndex(String key, TreeMap<Integer, String> v) {
        Map<String, Object> flat = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : v.entrySet()) flat.put(String.valueOf(e.getKey()), e.getValue());
        Object got = exchange(key, flat, Kind.PLAIN);
        if (got == flat || got == null) return v;
        TreeMap<Integer, String> out = new TreeMap<>();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) got).entrySet()) out.put(Integer.valueOf((String) e.getKey()), (String) e.getValue());
        return out;
    }

    /** Список отметок времени. */
    TimeList timeList(String key, TimeList v) {
        Object got = exchange(key, v, Kind.TIMES);
        if (got == v || got == null) return v;
        TimeList out = new TimeList();
        for (Object x : (List<?>) got) out.add(((Number) x).doubleValue());
        return out;
    }

    /** Коробки в заказе: в сохранении пары [модель, сколько]. */
    List<GameState.Pack> packs(String key, List<GameState.Pack> v) {
        List<Object> flat = new ArrayList<>();
        for (GameState.Pack p : v) {
            List<Object> pair = new ArrayList<>();
            pair.add(p.garment);
            pair.add(p.count);
            flat.add(pair);
        }
        Object got = exchange(key, flat, Kind.PLAIN);
        if (got == flat || got == null) return v;
        List<GameState.Pack> out = new ArrayList<>();
        for (Object x : (List<?>) got) out.add(new GameState.Pack((String) ((List<?>) x).get(0), ((Number) ((List<?>) x).get(1)).intValue()));
        return out;
    }

    abstract <X extends Saved> X one(String key, X v, Supplier<X> make);

    abstract <X extends Saved> List<X> many(String key, List<X> v, Supplier<X> make);

    private static <X> X orElse(X got, X v) { return got == null ? v : got; }
    private static boolean truth(Object o) { return o instanceof Boolean ? (Boolean) o : o instanceof Number && ((Number) o).doubleValue() != 0; }

    /** Собирает дерево для JSON. Пустые (null) поля не пишет. */
    static final class Writer extends Fields {
        final Map<String, Object> out = new LinkedHashMap<>();

        static Map<String, Object> tree(Saved item) {
            Writer w = new Writer();
            item.fields(w);
            return w.out;
        }

        @Override Object exchange(String key, Object value, Kind kind) {
            if (value != null) out.put(key, value instanceof TimeList ? ((TimeList) value).boxed() : value);
            return value;
        }

        @Override <X extends Saved> X nested(Object item, Supplier<X> make) { throw new IllegalStateException(); }

        @Override <X extends Saved> X one(String key, X v, Supplier<X> make) {
            if (v != null) out.put(key, tree(v));
            return v;
        }

        @Override <X extends Saved> List<X> many(String key, List<X> v, Supplier<X> make) {
            List<Object> list = new ArrayList<>();
            for (X x : v) list.add(x == null ? null : tree(x));
            out.put(key, list);
            return v;
        }
    }

    /** Читает дерево. Чего в сохранении нет, остается как было. */
    static final class Reader extends Fields {
        private final Map<?, ?> in;

        Reader(Map<?, ?> in) { this.in = in; }

        @Override Object exchange(String key, Object value, Kind kind) { return in.containsKey(key) ? in.get(key) : value; }

        @Override <X extends Saved> X nested(Object item, Supplier<X> make) {
            if (item == null) return null;
            X x = make.get();
            x.fields(new Reader((Map<?, ?>) item));
            return x;
        }

        @Override <X extends Saved> X one(String key, X v, Supplier<X> make) {
            if (!in.containsKey(key)) return v;
            Object got = in.get(key);
            if (got == null || v == null) return nested(got, make);
            v.fields(new Reader((Map<?, ?>) got));
            return v;
        }

        @Override <X extends Saved> List<X> many(String key, List<X> v, Supplier<X> make) {
            Object got = in.get(key);
            if (got == null) return v;
            List<X> out = new ArrayList<>();
            for (Object x : (List<?>) got) out.add(nested(x, make));
            return out;
        }
    }

    /** Двигает отметки времени на delta. Маленькие числа (ноль вместо «не было») не трогает. */
    static final class Shifter extends Fields {
        private final double delta;

        Shifter(double delta) { this.delta = delta; }

        private double moved(double v) { return v > 1e12 && v < 4e12 ? v + delta : v; }

        @SuppressWarnings("unchecked")
        @Override Object exchange(String key, Object value, Kind kind) {
            switch (kind) {
                case TIME: return moved((Double) value);
                case TIMES: ((TimeList) value).replaceAll(this::moved); return value;
                case TIME_MAP:
                    for (Map.Entry<String, Double> e : ((Map<String, Double>) value).entrySet()) e.setValue(moved(e.getValue()));
                    return value;
                default: return value;
            }
        }

        @Override <X extends Saved> X nested(Object item, Supplier<X> make) { throw new IllegalStateException(); }

        @Override <X extends Saved> X one(String key, X v, Supplier<X> make) {
            if (v != null) v.fields(this);
            return v;
        }

        @Override <X extends Saved> List<X> many(String key, List<X> v, Supplier<X> make) {
            for (X x : v) if (x != null) x.fields(this);
            return v;
        }
    }
}
