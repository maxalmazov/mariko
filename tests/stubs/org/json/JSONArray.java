package org.json;

import java.util.ArrayList;
import java.util.List;

/** Test stand-in for the Android class (android.jar only has stubs that throw). */
public class JSONArray {
    final List<Object> v = new ArrayList<>();

    public JSONArray() { }
    public JSONArray(String s) throws JSONException { v.addAll(((JSONArray) JSONObject.parse(s)).v); }

    public int length() { return v.size(); }
    public JSONArray put(Object o) { v.add(o); return this; }
    public JSONArray put(int o) { v.add(o); return this; }
    public JSONArray put(long o) { v.add(o); return this; }
    public JSONArray put(double o) { v.add(o); return this; }
    public JSONArray put(boolean o) { v.add(o); return this; }
    public Object opt(int i) { return i >= 0 && i < v.size() ? v.get(i) : null; }
    public int optInt(int i) { return optInt(i, 0); }
    public int optInt(int i, int d) { return opt(i) instanceof Number ? ((Number) opt(i)).intValue() : d; }
    public long optLong(int i) { return opt(i) instanceof Number ? ((Number) opt(i)).longValue() : 0; }
    public double optDouble(int i) { return opt(i) instanceof Number ? ((Number) opt(i)).doubleValue() : Double.NaN; }
    public double getDouble(int i) throws JSONException {
        if (opt(i) instanceof Number) return ((Number) opt(i)).doubleValue();
        throw new JSONException("no number at " + i);
    }
    public JSONObject optJSONObject(int i) { return opt(i) instanceof JSONObject ? (JSONObject) opt(i) : null; }
    public JSONObject getJSONObject(int i) throws JSONException {
        if (opt(i) instanceof JSONObject) return (JSONObject) opt(i);
        throw new JSONException("no object at " + i);
    }
    public JSONArray getJSONArray(int i) throws JSONException {
        if (opt(i) instanceof JSONArray) return (JSONArray) opt(i);
        throw new JSONException("no array at " + i);
    }
    public String getString(int i) throws JSONException {
        if (opt(i) != null) return String.valueOf(opt(i));
        throw new JSONException("no string at " + i);
    }
    public int getInt(int i) throws JSONException { return (int) getDouble(i); }
    public boolean isNull(int i) { return opt(i) == null; }
    @Override public String toString() {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < v.size(); i++) b.append(i > 0 ? "," : "").append(JSONObject.text(v.get(i)));
        return b.append(']').toString();
    }
}
