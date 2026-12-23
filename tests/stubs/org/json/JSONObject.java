package org.json;

import java.util.LinkedHashMap;
import java.util.Map;

/** Test stand-in for the Android class (android.jar only has stubs that throw). */
public class JSONObject {
    final Map<String, Object> m = new LinkedHashMap<>();

    public JSONObject() { }
    public JSONObject(String s) throws JSONException { m.putAll(((JSONObject) parse(s)).m); }

    public JSONObject put(String k, Object o) { if (o == null) m.remove(k); else m.put(k, o); return this; }
    public JSONObject put(String k, int o) { m.put(k, o); return this; }
    public JSONObject put(String k, long o) { m.put(k, o); return this; }
    public JSONObject put(String k, double o) { m.put(k, o); return this; }
    public JSONObject put(String k, boolean o) { m.put(k, o); return this; }
    public Object remove(String k) { return m.remove(k); }
    public boolean has(String k) { return m.containsKey(k); }
    public Object opt(String k) { return m.get(k); }
    private Object get(String k, Class<?> c) throws JSONException {
        if (c.isInstance(m.get(k))) return m.get(k);
        throw new JSONException("no " + c.getSimpleName() + " for " + k);
    }
    public String getString(String k) throws JSONException { return (String) get(k, String.class); }
    public JSONObject getJSONObject(String k) throws JSONException { return (JSONObject) get(k, JSONObject.class); }
    public JSONArray getJSONArray(String k) throws JSONException { return (JSONArray) get(k, JSONArray.class); }
    public String optString(String k) { return optString(k, ""); }
    public String optString(String k, String d) { return m.containsKey(k) ? String.valueOf(m.get(k)) : d; }
    public int optInt(String k) { return optInt(k, 0); }
    public int optInt(String k, int d) { return m.get(k) instanceof Number ? ((Number) m.get(k)).intValue() : d; }
    public long optLong(String k) { return optLong(k, 0); }
    public long optLong(String k, long d) { return m.get(k) instanceof Number ? ((Number) m.get(k)).longValue() : d; }
    public double optDouble(String k) { return optDouble(k, Double.NaN); }
    public double optDouble(String k, double d) { return m.get(k) instanceof Number ? ((Number) m.get(k)).doubleValue() : d; }
    public boolean optBoolean(String k) { return optBoolean(k, false); }
    public boolean optBoolean(String k, boolean d) { return m.get(k) instanceof Boolean ? (Boolean) m.get(k) : d; }
    public JSONArray optJSONArray(String k) { return m.get(k) instanceof JSONArray ? (JSONArray) m.get(k) : null; }
    public JSONObject optJSONObject(String k) { return m.get(k) instanceof JSONObject ? (JSONObject) m.get(k) : null; }

    @Override public String toString() {
        StringBuilder b = new StringBuilder("{");
        for (Map.Entry<String, Object> e : m.entrySet()) b.append(b.length() > 1 ? "," : "").append(text(e.getKey())).append(':').append(text(e.getValue()));
        return b.append('}').toString();
    }

    static String text(Object o) {
        if (!(o instanceof String)) return String.valueOf(o);
        StringBuilder b = new StringBuilder("\"");
        for (char c : ((String) o).toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    // ---- a small strict parser
    static Object parse(String s) throws JSONException {
        int[] p = {0};
        Object o = value(s, p);
        ws(s, p);
        if (p[0] != s.length()) throw new JSONException("trailing text at " + p[0]);
        return o;
    }

    private static void ws(String s, int[] p) { while (p[0] < s.length() && Character.isWhitespace(s.charAt(p[0]))) p[0]++; }

    private static char next(String s, int[] p) throws JSONException {
        ws(s, p);
        if (p[0] >= s.length()) throw new JSONException("unexpected end");
        return s.charAt(p[0]);
    }

    private static Object value(String s, int[] p) throws JSONException {
        char c = next(s, p);
        if (c == '{') {
            JSONObject o = new JSONObject();
            p[0]++;
            if (next(s, p) == '}') { p[0]++; return o; }
            while (true) {
                next(s, p);
                String k = string(s, p);
                if (next(s, p) != ':') throw new JSONException("expected : at " + p[0]);
                p[0]++;
                Object v = value(s, p);
                if (v != null) o.m.put(k, v);
                char e = next(s, p);
                p[0]++;
                if (e == '}') return o;
                if (e != ',') throw new JSONException("expected , at " + p[0]);
            }
        }
        if (c == '[') {
            JSONArray a = new JSONArray();
            p[0]++;
            if (next(s, p) == ']') { p[0]++; return a; }
            while (true) {
                a.v.add(value(s, p));
                char e = next(s, p);
                p[0]++;
                if (e == ']') return a;
                if (e != ',') throw new JSONException("expected , at " + p[0]);
            }
        }
        if (c == '"') return string(s, p);
        int from = p[0];
        while (p[0] < s.length() && ",]} \n\r\t".indexOf(s.charAt(p[0])) < 0) p[0]++;
        String w = s.substring(from, p[0]);
        if (w.equals("true")) return true;
        if (w.equals("false")) return false;
        if (w.equals("null")) return null;
        try {
            if (w.matches("-?\\d+")) return Long.parseLong(w);
            return Double.parseDouble(w);
        } catch (NumberFormatException e) {
            throw new JSONException("bad value " + w);
        }
    }

    private static String string(String s, int[] p) throws JSONException {
        if (s.charAt(p[0]) != '"') throw new JSONException("expected a string at " + p[0]);
        StringBuilder b = new StringBuilder();
        for (p[0]++; p[0] < s.length(); p[0]++) {
            char c = s.charAt(p[0]);
            if (c == '"') { p[0]++; return b.toString(); }
            if (c != '\\') { b.append(c); continue; }
            c = s.charAt(++p[0]);
            if (c == 'u') { b.append((char) Integer.parseInt(s.substring(p[0] + 1, p[0] + 5), 16)); p[0] += 4; }
            else b.append(c == 'n' ? '\n' : c == 't' ? '\t' : c == 'r' ? '\r' : c);
        }
        throw new JSONException("unterminated string");
    }
}
