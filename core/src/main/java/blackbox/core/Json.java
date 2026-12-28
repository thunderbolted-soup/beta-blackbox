package blackbox.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Just enough JSON for manifests and command output: maps, lists, strings, numbers, booleans, null. */
public final class Json {
    private final String s;
    private int i;

    private Json(String s) {
        this.s = s;
    }

    public static String write(Object v) {
        StringBuilder b = new StringBuilder();
        write(b, v);
        return b.toString();
    }

    private static void write(StringBuilder b, Object v) {
        if (v instanceof Map) {
            b.append('{');
            String comma = "";
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                b.append(comma);
                write(b, String.valueOf(e.getKey()));
                b.append(':');
                write(b, e.getValue());
                comma = ",";
            }
            b.append('}');
        } else if (v instanceof Iterable) {
            b.append('[');
            String comma = "";
            for (Object o : (Iterable<?>) v) {
                b.append(comma);
                write(b, o);
                comma = ",";
            }
            b.append(']');
        } else if (v instanceof Double && !Double.isFinite((Double) v) || v instanceof Float && !Float.isFinite((Float) v)) {
            write(b, v.toString());
        } else if (v == null || v instanceof Number || v instanceof Boolean) {
            b.append(v);
        } else {
            b.append('"');
            for (char c : v.toString().toCharArray()) {
                if (c == '"' || c == '\\') b.append('\\').append(c);
                else if (c == '\n') b.append("\\n");
                else if (c < 32) b.append(String.format("\\u%04x", (int) c));
                else b.append(c);
            }
            b.append('"');
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> object(String text) {
        return (Map<String, Object>) new Json(text).value();
    }

    private char peek() {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        if (i >= s.length()) throw new IllegalArgumentException("JSON ends too early");
        return s.charAt(i);
    }

    private Object value() {
        char c = peek();
        if (c == '{') {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            while (peek() != '}') {
                String key = (String) value();
                if (peek() != ':') throw new IllegalArgumentException("JSON: no ':' at " + i);
                i++;
                m.put(key, value());
                if (peek() == ',') i++;
            }
            i++;
            return m;
        }
        if (c == '[') {
            List<Object> l = new ArrayList<>();
            i++;
            while (peek() != ']') {
                l.add(value());
                if (peek() == ',') i++;
            }
            i++;
            return l;
        }
        if (c == '"') {
            StringBuilder b = new StringBuilder();
            i++;
            while ((c = s.charAt(i++)) != '"') {
                if (c == '\\') {
                    c = s.charAt(i++);
                    if (c == 'n') c = '\n';
                    else if (c == 't') c = '\t';
                    else if (c == 'r') c = '\r';
                    else if (c == 'u') {
                        c = (char) Integer.parseInt(s.substring(i, i + 4), 16);
                        i += 4;
                    }
                }
                b.append(c);
            }
            return b.toString();
        }
        int start = i;
        while (i < s.length() && ",]} \n\r\t".indexOf(s.charAt(i)) < 0) i++;
        String word = s.substring(start, i);
        if (word.equals("true")) return true;
        if (word.equals("false")) return false;
        if (word.equals("null")) return null;
        if (word.isEmpty()) throw new IllegalArgumentException("JSON: unexpected '" + c + "' at " + i);
        if (word.indexOf('.') < 0 && word.indexOf('e') < 0 && word.indexOf('E') < 0) return Long.parseLong(word);
        return Double.parseDouble(word);
    }
}
