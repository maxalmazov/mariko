package com.example.autosubs;

/**
 * Светлые участки и тени (−100..100). В отличие от остальной коррекции кривая нелинейна, матрицей цвета её не выразить.
 * Формула одна: здесь для окошек в просмотре и в GLSL для всего остального. Чистая логика — проверяется тестом.
 *
 * Чёрный, белый и середина стоят на месте; светлые меняют только верхнюю половину, тени — нижнюю.
 * Наибольший сдвиг 0,15 в точках 0,75 и 0,25, как у светлых участков в версии для iPhone. Кривая всегда возрастает.
 */
final class Tone {
    private Tone() { }

    /** Места в массиве коррекции: после яркости, контраста, насыщенности, температуры и оттенка. */
    static final int HIGHLIGHTS = 5, SHADOWS = 6, SIZE = 7;

    static final String GLSL = "uniform vec2 uTone;\n"
            + "float tone(float x){\n"
            + "  float u = abs(x - 0.5) * 2.0;\n"
            + "  return x + (x > 0.5 ? uTone.x : uTone.y) * u * u * (1.0 - u) * (2.0 - 1.6 * u);\n"
            + "}\n";

    static boolean on(int[] adj) { return adj.length > SHADOWS && (adj[HIGHLIGHTS] != 0 || adj[SHADOWS] != 0); }

    static float highlights(int[] adj) { return adj.length > HIGHLIGHTS ? adj[HIGHLIGHTS] / 100f : 0; }

    static float shadows(int[] adj) { return adj.length > SHADOWS ? adj[SHADOWS] / 100f : 0; }

    /** Кривая для канала 0..1; highlights и shadows −1..1. */
    static float curve(float x, float highlights, float shadows) {
        float u = Math.abs(x - 0.5f) * 2f;
        return x + (x > 0.5f ? highlights : shadows) * u * u * (1f - u) * (2f - 1.6f * u);
    }

    /** Любая длина (старый черновик — пять чисел) превращается в семь: недостающие — ноль. */
    static int[] full(int[] adj) { return java.util.Arrays.copyOf(adj, SIZE); }

    private static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

    /**
     * Цвет пикселей ARGB на месте, как в шейдере: фильтр с силой, коррекция, светлые и тени. Стилизации здесь не рисуются.
     */
    static void apply(int[] px, int filter, int filterPct, int[] adj) {
        boolean f = filter != 0 && !Filters.isStyle(filter) && filterPct > 0;
        float[] a = Filters.adjust(adj[0], adj[1], adj[2], adj[3], adj[4]);
        boolean m = !Filters.isIdentity(a), t = on(adj);
        if (!f && !m && !t) return;
        float[] cm = Filters.matrix(filter), c = new float[3];
        float s = Math.max(0, Math.min(100, filterPct)) / 100f, hi = highlights(adj), sh = shadows(adj);
        int last = 0, res = 0;
        boolean any = false;
        for (int i = 0; i < px.length; i++) {
            int rgb = px[i] & 0xFFFFFF;
            if (!any || rgb != last) {
                any = true;
                last = rgb;
                c[0] = (rgb >> 16) / 255f;
                c[1] = ((rgb >> 8) & 255) / 255f;
                c[2] = (rgb & 255) / 255f;
                if (f) mul(cm, c, s);
                if (m) mul(a, c, 1f);
                if (t) for (int k = 0; k < 3; k++) c[k] = curve(c[k], hi, sh);
                res = (Math.round(clamp(c[0]) * 255) << 16) | (Math.round(clamp(c[1]) * 255) << 8) | Math.round(clamp(c[2]) * 255);
            }
            px[i] = (px[i] & 0xFF000000) | res;
        }
    }

    private static void mul(float[] m, float[] c, float s) {
        float r = c[0], g = c[1], b = c[2];
        for (int i = 0; i < 3; i++) {
            int q = i * 5;
            float v = clamp(m[q] * r + m[q + 1] * g + m[q + 2] * b + m[q + 4] / 255f), o = c[i];
            c[i] = o + (v - o) * s;
        }
    }
}
