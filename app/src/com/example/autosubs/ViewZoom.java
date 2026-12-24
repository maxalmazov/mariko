package com.example.autosubs;

/** Лупа просмотра: увеличивает и сдвигает только вид, проекта не касается. Чистая логика — проверяется тестом. */
final class ViewZoom {
    static final float MAX = 8;
    float z = 1, x, y;
    private float z0, x0, y0, cx0, cy0, d0;
    /** Вид изменился. */
    Runnable changed;

    boolean on() { return z > 1.001f; }

    float mapX(float v) { return v * z + x; }

    float mapY(float v) { return v * z + y; }

    float backX(float v) { return (v - x) / z; }

    float backY(float v) { return (v - y) / z; }

    private void tell() { if (changed != null) changed.run(); }

    void reset() { set(1, 0, 0, 1, 1); }

    /** Края картинки w×h никогда не отходят от краёв места. */
    void set(float zoom, float left, float top, float w, float h) {
        z = Math.max(1, Math.min(MAX, zoom));
        x = Math.max(w * (1 - z), Math.min(0, left));
        y = Math.max(h * (1 - z), Math.min(0, top));
        tell();
    }

    /** Два пальца легли: середина и расстояние между ними. */
    void start(float cx, float cy, float dist) {
        z0 = z;
        x0 = x;
        y0 = y;
        cx0 = cx;
        cy0 = cy;
        d0 = Math.max(1, dist);
    }

    /** Точка под серединой пальцев идёт за ними. */
    void move(float cx, float cy, float dist, float w, float h) {
        float n = Math.max(1, Math.min(MAX, z0 * dist / d0));
        set(n, cx - (cx0 - x0) / z0 * n, cy - (cy0 - y0) / z0 * n, w, h);
    }

    /** Вид, в котором прямоугольник с этой серединой занимает долю share места w×h: {увеличение, x, y}. */
    static float[] fit(float cx, float cy, float rw, float rh, float w, float h, float share) {
        float n = Math.max(1, Math.min(MAX, Math.min(w * share / Math.max(1, rw), h * share / Math.max(1, rh))));
        return new float[]{n, Math.max(w * (1 - n), Math.min(0, w / 2 - cx * n)), Math.max(h * (1 - n), Math.min(0, h / 2 - cy * n))};
    }
}
