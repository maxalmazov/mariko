package com.example.autosubs;

/**
 * Точка приближения части: насколько близко картинка в этом месте файла и вокруг чего. Время — в исходном файле, поэтому
 * разрез, обрезка, перенос и скорость ничего не пересчитывают. Неизменяемая; массив точек тоже не меняется, а заменяется.
 */
final class ZoomKey {
    static final double MAX = 2;
    static final ZoomKey[] NONE = {};
    /** Движение идёт всю дорогу от прошлой точки. */
    static final long WHOLE_WAY = -1;

    /** Место в исходном файле. */
    final long us;
    /** 1 (вся картинка) … 2. */
    final double zoom;
    /** Середина видимого места, доли картинки после кадрирования, стабилизации и слежения. */
    final double cx, cy;
    /** Сколько времени файла занимает движение к точке; 0 — картинка меняется сразу. */
    final long travelUs;
    /** Поставлена автоприближением, а не рукой: новый запуск может её заменить. */
    final boolean auto;

    ZoomKey(long us, double zoom, double cx, double cy, long travelUs, boolean auto) {
        this.us = us;
        this.zoom = zoom;
        this.cx = cx;
        this.cy = cy;
        this.travelUs = travelUs;
        this.auto = auto;
    }

    boolean closer() { return zoom > 1.02; }

    ZoomWindow window() { return new ZoomWindow(zoom, cx, cy); }

    @Override public boolean equals(Object o) {
        if (!(o instanceof ZoomKey)) return false;
        ZoomKey k = (ZoomKey) o;
        return us == k.us && zoom == k.zoom && cx == k.cx && cy == k.cy && travelUs == k.travelUs && auto == k.auto;
    }

    @Override public int hashCode() { return java.util.Objects.hash(us, zoom, cx, cy, travelUs, auto); }

    @Override public String toString() { return us + ":" + zoom + "@" + cx + "," + cy + (travelUs < 0 ? "" : "/" + travelUs) + (auto ? "*" : ""); }

    // ---------------------------------------------------------------- черновик
    /** По шесть чисел на точку: время, приближение, середина, движение, поставлена сама. null — точек нет. */
    static org.json.JSONArray json(ZoomKey[] a) throws Exception {
        if (a.length == 0) return null;
        org.json.JSONArray r = new org.json.JSONArray();
        for (ZoomKey k : a) r.put(new org.json.JSONArray().put(k.us).put(k.zoom).put(k.cx).put(k.cy).put(k.travelUs).put(k.auto ? 1 : 0));
        return r;
    }

    /** Испорченная точка пропускается. */
    static ZoomKey[] of(org.json.JSONArray a) {
        if (a == null) return NONE;   // до 4.9.26 приближения не было
        java.util.List<ZoomKey> l = new java.util.ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            if (!(a.opt(i) instanceof org.json.JSONArray)) continue;
            org.json.JSONArray k = (org.json.JSONArray) a.opt(i);
            double z = k.optDouble(1), x = k.optDouble(2), y = k.optDouble(3);
            if (k.length() != 6 || Double.isNaN(z + x + y)) continue;
            l.add(new ZoomKey(k.optLong(0), Math.max(1, Math.min(MAX, z)), x, y, Math.max(WHOLE_WAY, k.optLong(4)), k.optInt(5) == 1));
        }
        l.sort((p, q) -> Long.compare(p.us, q.us));
        return l.toArray(NONE);
    }
}
