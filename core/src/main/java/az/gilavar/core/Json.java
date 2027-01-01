package az.gilavar.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Маленький JSON без зависимостей и без рефлексии: объекты превращаются в {@code Map<String, Object>} с порядком ключей,
 * массивы в {@code List<Object>}, числа в {@code Double}.
 */
public final class Json {
    private Json() {}

    /** Разбирает строку целиком. Ошибка в тексте бросает {@link IllegalArgumentException} с номером позиции. */
    public static Object parse(String text) {
        Parser parser = new Parser(text);
        Object value = parser.value();
        parser.skipSpaces();
        if (parser.pos < text.length()) throw parser.error("лишний текст");
        return value;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object value = parse(text);
        if (!(value instanceof Map)) throw new IllegalArgumentException("JSON: нужен объект");
        return (Map<String, Object>) value;
    }

    public static String write(Object value) {
        StringBuilder out = new StringBuilder(4096);
        write(value, out);
        return out.toString();
    }

    private static void write(Object value, StringBuilder out) {
        if (value == null) out.append("null");
        else if (value instanceof String) quote((String) value, out);
        else if (value instanceof Boolean) out.append(value);
        else if (value instanceof Number) number(((Number) value).doubleValue(), out);
        else if (value instanceof List) {
            out.append('[');
            String comma = "";
            for (Object item : (List<?>) value) {
                out.append(comma);
                write(item, out);
                comma = ",";
            }
            out.append(']');
        } else if (value instanceof Map) {
            out.append('{');
            String comma = "";
            for (Map.Entry<?, ?> e : ((Map<?, ?>) value).entrySet()) {
                out.append(comma);
                quote(String.valueOf(e.getKey()), out);
                out.append(':');
                write(e.getValue(), out);
                comma = ",";
            }
            out.append('}');
        } else throw new IllegalArgumentException("JSON: не умею записать " + value.getClass());
    }

    /** Целые пишутся без точки, как в JavaScript. Бесконечность и NaN в JSON не бывают, вместо них null. */
    private static void number(double d, StringBuilder out) {
        if (Double.isNaN(d) || Double.isInfinite(d)) out.append("null");
        else if (d == Math.rint(d) && Math.abs(d) < 9e15) out.append((long) d);
        else out.append(d);
    }

    private static void quote(String s, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < ' ') {
                String hex = Integer.toHexString(c);
                out.append("\\u").append("0000", 0, 4 - hex.length()).append(hex);
            } else out.append(c);
        }
        out.append('"');
    }

    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) { this.text = text; }

        IllegalArgumentException error(String what) { return new IllegalArgumentException("JSON: " + what + ", позиция " + pos); }

        void skipSpaces() { while (pos < text.length() && text.charAt(pos) <= ' ') pos++; }

        char next() {
            if (pos >= text.length()) throw error("текст оборвался");
            return text.charAt(pos++);
        }

        char peek() {
            if (pos >= text.length()) throw error("текст оборвался");
            return text.charAt(pos);
        }

        Object value() {
            skipSpaces();
            switch (peek()) {
                case '{': return object();
                case '[': return array();
                case '"': return string();
                case 't': return word("true", true);
                case 'f': return word("false", false);
                case 'n': return word("null", null);
                default: return number();
            }
        }

        private Object word(String word, Object value) {
            if (!text.startsWith(word, pos)) throw error("непонятное слово");
            pos += word.length();
            return value;
        }

        private Double number() {
            int from = pos;
            while (pos < text.length() && "+-.eE0123456789".indexOf(text.charAt(pos)) >= 0) pos++;
            if (from == pos) throw error("непонятный знак");
            return Double.valueOf(text.substring(from, pos));
        }

        private Map<String, Object> object() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++;
            skipSpaces();
            if (peek() == '}') { pos++; return map; }
            while (true) {
                skipSpaces();
                String key = string();
                skipSpaces();
                if (next() != ':') throw error("нет двоеточия");
                map.put(key, value());
                skipSpaces();
                char c = next();
                if (c == '}') return map;
                if (c != ',') throw error("нет запятой");
            }
        }

        private List<Object> array() {
            List<Object> list = new ArrayList<>();
            pos++;
            skipSpaces();
            if (peek() == ']') { pos++; return list; }
            while (true) {
                list.add(value());
                skipSpaces();
                char c = next();
                if (c == ']') return list;
                if (c != ',') throw error("нет запятой");
            }
        }

        private String string() {
            if (next() != '"') throw error("нужна строка");
            StringBuilder out = new StringBuilder();
            while (true) {
                char c = next();
                if (c == '"') return out.toString();
                if (c != '\\') { out.append(c); continue; }
                c = next();
                switch (c) {
                    case 'n': out.append('\n'); break;
                    case 't': out.append('\t'); break;
                    case 'r': out.append('\r'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'u':
                        if (pos + 4 > text.length()) throw error("текст оборвался");
                        out.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                        pos += 4;
                        break;
                    default: out.append(c);
                }
            }
        }
    }
}
