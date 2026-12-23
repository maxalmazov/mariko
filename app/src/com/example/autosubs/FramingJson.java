package com.example.autosubs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Подвижный кадр в черновике. Измерения разрезанных частей общие, поэтому лежат одним списком, а у части — номер в нём. */
final class FramingJson {
    private final List<Object> list = new ArrayList<>();
    private final JSONArray json = new JSONArray();

    /** Все измерения проекта; null — их нет, и черновик такой же, как раньше. */
    JSONArray tracks() { return list.isEmpty() ? null : json; }

    void put(JSONObject clip, Framing f) throws Exception {
        if (f.blank()) return;
        JSONObject o = new JSONObject().put("steady", f.steady).put("pct", f.steadyPct).put("follow", f.follow).put("shift", f.shiftPct);
        if (f.shake != null) o.put("shake", index(f.shake));
        if (f.faces != null) o.put("faces", index(f.faces));
        clip.put("move", o);
    }

    private int index(Object track) throws Exception {
        for (int i = 0; i < list.size(); i++) if (list.get(i) == track) return i;
        JSONObject o = new JSONObject();
        if (track instanceof Shake) {
            Shake s = (Shake) track;
            o.put("t", longs(s.t)).put("x", ints(s.x)).put("y", ints(s.y));
        } else {
            FaceTrack s = (FaceTrack) track;
            JSONArray a = new JSONArray();
            for (int[] f : s.f) a.put(ints(f));
            o.put("t", longs(s.t)).put("f", a);
        }
        list.add(track);
        json.put(o);
        return list.size() - 1;
    }

    /** Измерения из черновика по порядку; испорченное становится null. */
    static List<Object> read(JSONArray a) {
        List<Object> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            Object r = null;
            try {
                JSONObject o = a.getJSONObject(i);
                long[] t = new long[o.getJSONArray("t").length()];
                for (int k = 0; k < t.length; k++) {
                    t[k] = o.getJSONArray("t").optLong(k);
                    if (k > 0 && t[k] <= t[k - 1]) throw new IllegalArgumentException("time");
                }
                JSONArray f = o.optJSONArray("f");
                if (f == null) r = new Shake(t, ints(o.getJSONArray("x")), ints(o.getJSONArray("y")));
                else {
                    int[][] v = new int[f.length()][];
                    for (int k = 0; k < v.length; k++) v[k] = ints((JSONArray) f.opt(k));
                    r = new FaceTrack(t, v);
                }
            } catch (Exception broken) {
                PerfMon.event("Черновик: измерения кадра не читаются");
            }
            out.add(r);
        }
        return out;
    }

    static Framing of(JSONObject clip, List<Object> tracks) {
        Framing f = new Framing();
        JSONObject o = clip.optJSONObject("move");
        if (o == null) return f;   // до 4.9.23 подвижного кадра не было
        Object s = at(tracks, o.optInt("shake", -1)), a = at(tracks, o.optInt("faces", -1));
        if (s instanceof Shake) f.shake = (Shake) s;
        if (a instanceof FaceTrack) f.faces = (FaceTrack) a;
        f.steady = o.optBoolean("steady", false);
        f.steadyPct = o.optInt("pct", Framing.PCT);
        f.follow = o.optBoolean("follow", false);
        f.shiftPct = o.optInt("shift", 0);
        f.clamp();
        return f;
    }

    private static Object at(List<Object> l, int i) { return i >= 0 && i < l.size() ? l.get(i) : null; }

    private static JSONArray longs(long[] v) {
        JSONArray a = new JSONArray();
        for (long x : v) a.put(x);
        return a;
    }

    private static JSONArray ints(int[] v) {
        JSONArray a = new JSONArray();
        for (int x : v) a.put(x);
        return a;
    }

    private static int[] ints(JSONArray a) {
        int[] v = new int[a.length()];
        for (int i = 0; i < v.length; i++) v[i] = a.optInt(i);
        return v;
    }
}
