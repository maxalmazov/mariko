package com.example.autosubs;

/**
 * Хромакей и мягкая маска для наложений. Те же формулы записаны в шейдере экспорта
 * (VideoExporter.PIP_FRAG), поэтому превью и готовое видео совпадают. Чистая Java — проверяется тестом.
 */
public final class Keying {
    private Keying() { }

    /** Порог и мягкость (0..100) переводятся в расстояние на плоскости цветности CbCr. */
    public static final float SIM_SCALE = 0.4f, SMOOTH_SCALE = 0.3f, SMOOTH_MIN = 0.005f, SPILL_EXTRA = 0.15f;

    public static float sim(int pct) { return clamp01(pct / 100f) * SIM_SCALE; }

    public static float smooth(int pct) { return clamp01(pct / 100f) * SMOOTH_SCALE + SMOOTH_MIN; }

    public static float cb(float r, float g, float b) { return -0.168736f * r - 0.331264f * g + 0.5f * b; }

    public static float cr(float r, float g, float b) { return 0.5f * r - 0.418688f * g - 0.081312f * b; }

    static float clamp01(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

    static float smoothstep(float e0, float e1, float x) {
        float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3 - 2 * t);
    }

    /** Непрозрачность пикселя после хромакея: 0 — цвет ключа, 1 — далеко от него. */
    public static float keyAlpha(float r, float g, float b, float kcb, float kcr, float sim, float smooth) {
        float d = (float) Math.hypot(cb(r, g, b) - kcb, cr(r, g, b) - kcr);
        return smoothstep(sim, sim + smooth, d);
    }

    /** Насколько обесцветить пиксель, чтобы убрать отсвет фона на краях (0 — не трогать). */
    public static float spill(float r, float g, float b, float kcb, float kcr, float sim, float smooth) {
        float d = (float) Math.hypot(cb(r, g, b) - kcb, cr(r, g, b) - kcr);
        return 1f - smoothstep(sim, sim + smooth + SPILL_EXTRA, d);
    }

    /**
     * Расстояние до края формы (отрицательное — внутри), точка относительно центра, половины сторон hx, hy.
     * shape: 0 — прямоугольник, 1 — скруглённый, 2 — круг (радиус = меньшая половина).
     */
    public static float sdf(float px, float py, float hx, float hy, int shape) {
        if (shape == 2) return (float) Math.hypot(px, py) - Math.min(hx, hy);
        float rr = shape == 1 ? 0.12f * Math.min(hx, hy) * 2f : 0f;
        float dx = Math.abs(px) - (hx - rr), dy = Math.abs(py) - (hy - rr);
        float out = (float) Math.hypot(Math.max(dx, 0), Math.max(dy, 0));
        return out + Math.min(Math.max(dx, dy), 0) - rr;
    }

    /** Непрозрачность маски: сглаженный край в 1 px и мягкий край feather (0..100 % меньшей половины). */
    public static float maskAlpha(float dist, float hx, float hy, int featherPct, float pxScale) {
        float a = clamp01(0.5f - dist * pxScale);
        if (featherPct > 0) {
            float fe = featherPct / 100f * Math.min(hx, hy);
            a *= smoothstep(0f, 1f, clamp01(-dist / fe));
        }
        return a;
    }

    /**
     * Применяет маску и хромакей к пикселям ARGB (без premultiply, как у Bitmap.getPixels) на месте.
     * key — цвет фона 0xRRGGBB. src — исходные цвета до фильтра (по ним ищется фон, как в шейдере),
     * px — цвета после фильтра, они и меняются. src может быть тем же массивом.
     */
    public static void apply(int[] src, int[] px, int w, int h, int shape, int featherPct, boolean chroma, int key, int simPct, int smoothPct, int spillPct) {
        float kr = ((key >> 16) & 255) / 255f, kg = ((key >> 8) & 255) / 255f, kb = (key & 255) / 255f;
        float kcb = cb(kr, kg, kb), kcr = cr(kr, kg, kb);
        float sim = sim(simPct), sm = smooth(smoothPct), clean = clamp01(spillPct / 100f);
        float hx = w / 2f, hy = h / 2f;
        for (int y = 0; y < h; y++) {
            float py = y + 0.5f - hy;
            for (int x = 0; x < w; x++) {
                int i = y * w + x, c = px[i];
                float a = ((c >>> 24) / 255f) * maskAlpha(sdf(x + 0.5f - hx, py, hx, hy, shape), hx, hy, featherPct, 1f);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (chroma && a > 0f) {
                    int o = src[i];
                    float or = ((o >> 16) & 255) / 255f, og = ((o >> 8) & 255) / 255f, ob = (o & 255) / 255f;
                    a *= keyAlpha(or, og, ob, kcb, kcr, sim, sm);
                    float sp = spill(or, og, ob, kcb, kcr, sim, sm) * clean;
                    float rf = r / 255f, gf = g / 255f, bf = b / 255f;
                    if (sp > 0f) {
                        float l = 0.299f * rf + 0.587f * gf + 0.114f * bf;
                        r = Math.round((rf + (l - rf) * sp) * 255f);
                        g = Math.round((gf + (l - gf) * sp) * 255f);
                        b = Math.round((bf + (l - bf) * sp) * 255f);
                    }
                }
                px[i] = (Math.round(clamp01(a) * 255f) << 24) | (r << 16) | (g << 8) | b;
            }
        }
    }
}
