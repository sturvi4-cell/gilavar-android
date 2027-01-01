package az.gilavar.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Сравнивает два дерева JSON. Целые, деньги и тексты точно, дробные до 1e-9. Ноль, пусто и «нет такого поля» считаются одним и тем же. */
final class Compare {
    /** Поля, где ноль и «нет» значат разное. */
    private static final Set<String> STRICT = new HashSet<>(Arrays.asList("c", "look", "winDay", "lived", "tz"));
    /** Таблицы, где важен порядок ключей: от него зависит, кто будет первым при прочих равных. */
    private static final Set<String> ORDERED = new HashSet<>(Arrays.asList("sold", "st", "sat", "lostBy", "hearts", "chap", "seen", "closet", "decor", "own", "gb", "sketches", "proj", "up", "perks", "grudge", "sgDone", "last", "stock"));
    /** Деньги: сверяются до последнего бита. */
    private static final Set<String> MONEY = new HashSet<>(Arrays.asList("coins", "purse", "sales", "goods", "draw", "earn", "spent", "cost", "pay", "выручка", "taxDue", "bud", "v", "fine"));

    long values, inexact;
    double worst;
    String worstPath = "";

    /** null, если равны, иначе путь и два значения. */
    String diff(String path, String key, Object js, Object java) {
        if (js instanceof Map || java instanceof Map) {
            if (empty(js) && empty(java)) return null;
            if (!(js instanceof Map) || !(java instanceof Map)) return found(path, js, java);
            Map<?, ?> a = (Map<?, ?>) js, b = (Map<?, ?>) java;
            if (ORDERED.contains(key) && !new ArrayList<>(a.keySet()).equals(new ArrayList<>(b.keySet()))) return found(path + " (порядок ключей)", a.keySet(), b.keySet());
            Set<Object> keys = new LinkedHashSet<>(a.keySet());
            keys.addAll(b.keySet());
            for (Object k : keys) {
                String d = diff(path + "." + k, (String) k, a.get(k), b.get(k));
                if (d != null) return d;
            }
            return null;
        }
        if (js instanceof List || java instanceof List) {
            if (empty(js) && empty(java)) return null;
            if (!(js instanceof List) || !(java instanceof List) || ((List<?>) js).size() != ((List<?>) java).size()) return found(path, js, java);
            Iterator<?> b = ((List<?>) java).iterator();
            int i = 0;
            for (Object x : (List<?>) js) {
                String d = diff(path + "[" + i++ + "]", key, x, b.next());
                if (d != null) return d;
            }
            return null;
        }
        values++;
        if (STRICT.contains(key) && (js == null) != (java == null)) return found(path, js, java);
        if (empty(js) && empty(java)) return null;
        if (js instanceof String || java instanceof String) return js != null && js.equals(java) ? null : found(path, js, java);
        double a = number(js), b = number(java);
        if (a == b) return null;
        inexact++;
        double error = Math.abs(a - b) / Math.max(1e-300, Math.max(Math.abs(a), Math.abs(b)));
        if (error > worst) {
            worst = error;
            worstPath = path;
        }
        boolean whole = a == Math.rint(a) && b == Math.rint(b) && Math.abs(a) < 1e12;
        return error > 1e-9 || whole || MONEY.contains(key) ? found(path, js, java) : null;
    }

    private static String found(String path, Object js, Object java) { return path + ": в JS " + js + ", в Java " + java; }
    private static double number(Object o) { return o == null ? 0 : o instanceof Boolean ? (Boolean) o ? 1 : 0 : ((Number) o).doubleValue(); }
    private static boolean empty(Object o) {
        return o == null || "".equals(o) || Boolean.FALSE.equals(o) || o instanceof Number && ((Number) o).doubleValue() == 0 || o instanceof List && ((List<?>) o).isEmpty() || o instanceof Map && ((Map<?, ?>) o).isEmpty();
    }
}
