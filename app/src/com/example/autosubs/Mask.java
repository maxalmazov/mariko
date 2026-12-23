package com.example.autosubs;

/**
 * Маска: какая часть картинки видна. Прямоугольник, эллипс или прямая граница с мягким краем; значения и формулы — как
 * в версии для iPhone. Координаты — доли картинки после кадрирования, поворот — по часовой стрелке.
 * Одна формула непрозрачности здесь (окошки в просмотре) и в GLSL (всё остальное). Чистая логика — проверяется тестом.
 */
public final class Mask {
    public static final int NONE = 0, RECT = 1, ELLIPSE = 2, LINEAR = 3;
    static final String[] NAMES = {"Нет", "Прямоуг.", "Эллипс", "Граница"};
    static final float MIN = 0.05f, MAX = 1.5f, MAX_FEATHER = 0.5f;

    public int kind = NONE;
    public float cx = 0.5f, cy = 0.5f, w = 0.6f, h = 0.6f;
    /** Градусы, −180..180. */
    public float rot = 0;
    /** Ширина мягкого края, доля меньшей стороны картинки, 0..0,5. */
    public float feather = 0.05f;
    public boolean invert;

    boolean on() { return kind != NONE; }

    Mask copy() {
        Mask m = new Mask();
        m.set(this);
        return m;
    }

    void set(Mask o) {
        kind = o.kind; cx = o.cx; cy = o.cy; w = o.w; h = o.h; rot = o.rot; feather = o.feather; invert = o.invert;
    }

    @Override public boolean equals(Object x) {
        if (!(x instanceof Mask)) return false;
        Mask o = (Mask) x;
        return kind == o.kind && cx == o.cx && cy == o.cy && w == o.w && h == o.h && rot == o.rot && feather == o.feather && invert == o.invert;
    }

    @Override public int hashCode() { return java.util.Objects.hash(kind, cx, cy, w, h, rot, feather, invert); }

    /** Возвращает значения в допустимые границы. */
    void clamp() {
        kind = Math.max(NONE, Math.min(LINEAR, kind));
        cx = lim(cx, 0, 1);
        cy = lim(cy, 0, 1);
        w = lim(w, MIN, MAX);
        h = lim(h, MIN, MAX);
        feather = lim(feather, 0, MAX_FEATHER);
        rot = angle(rot);
    }

    private static float lim(float v, float a, float b) { return Float.isNaN(v) ? a : Math.max(a, Math.min(b, v)); }

    static float angle(float d) {
        if (Float.isNaN(d) || Float.isInfinite(d)) return 0;
        d %= 360;
        return d > 180 ? d - 360 : d < -180 ? d + 360 : d;
    }

    /** Черновик: {вид, cx, cy, w, h, поворот, край, наоборот}. */
    double[] values() { return new double[]{kind, cx, cy, w, h, rot, feather, invert ? 1 : 0}; }

    static Mask of(double[] v) {
        Mask m = new Mask();
        if (v == null || v.length != 8) return m;   // старый черновик
        m.kind = (int) v[0];
        m.cx = (float) v[1]; m.cy = (float) v[2]; m.w = (float) v[3]; m.h = (float) v[4];
        m.rot = (float) v[5]; m.feather = (float) v[6]; m.invert = v[7] != 0;
        m.clamp();
        return m;
    }

    // ---------------------------------------------------------------- формула
    static final String GLSL = "varying vec2 vMask; uniform int uMaskKind; uniform vec4 uMask;\n"
            + "float ms(float d){ float t = clamp((d + uMask.z) / (2.0 * uMask.z), 0.0, 1.0); return t * t * (3.0 - 2.0 * t); }\n"
            + "float maskA(){\n"
            + "  if (uMaskKind == 0) return 1.0;\n"
            + "  float a;\n"
            + "  if (uMaskKind == 1) {\n"
            + "    a = clamp(ms(uMask.x + vMask.x) + ms(uMask.x - vMask.x) - 1.0, 0.0, 1.0) * clamp(ms(uMask.y + vMask.y) + ms(uMask.y - vMask.y) - 1.0, 0.0, 1.0);\n"
            + "  } else if (uMaskKind == 2) {\n"
            + "    a = clamp((1.0 - length(vMask / uMask.xy)) / min(0.95, uMask.z / max(1.0, min(uMask.x, uMask.y))), 0.0, 1.0);\n"
            + "  } else a = clamp(0.5 - vMask.y / uMask.z, 0.0, 1.0);\n"
            + "  return uMask.w > 0.5 ? 1.0 - a : a;\n"
            + "}\n";

    /** Полуширина, полувысота и край в точках картинки W×H. Край не уже половины точки: иначе граница была бы лесенкой. */
    void size(float W, float H, float[] out) {
        out[0] = Math.max(kind == ELLIPSE ? 1f : 0f, w * W / 2);
        out[1] = Math.max(kind == ELLIPSE ? 1f : 0f, h * H / 2);
        out[2] = Math.max(0.5f, feather * Math.min(W, H));
        out[3] = invert ? 1 : 0;
    }

    private static float c01(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

    private static float ms(float d, float f) {
        float t = c01((d + f) / (2 * f));
        return t * t * (3 - 2 * t);
    }

    /** Непрозрачность в точке x, y относительно центра маски, уже без её поворота (y вниз). s — из size(). */
    static float alpha(int kind, float[] s, float x, float y) {
        float a;
        switch (kind) {
            case NONE: return 1;
            case RECT: a = c01(ms(s[0] + x, s[2]) + ms(s[0] - x, s[2]) - 1) * c01(ms(s[1] + y, s[2]) + ms(s[1] - y, s[2]) - 1); break;
            case ELLIPSE: a = c01((1 - (float) Math.hypot(x / s[0], y / s[1])) / Math.min(0.95f, s[2] / Math.max(1f, Math.min(s[0], s[1])))); break;
            default: a = c01(0.5f - y / s[2]);
        }
        return s[3] > 0.5f ? 1 - a : a;
    }

    /** Умножает прозрачность пикселей ARGB картинки w×h на маску. */
    void apply(int[] px, int W, int H) {
        if (!on()) return;
        float[] s = new float[4];
        size(W, H, s);
        double r = Math.toRadians(rot);
        float co = (float) Math.cos(r), si = (float) Math.sin(r);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int i = y * W + x, a = px[i] >>> 24;
            if (a == 0) continue;
            float dx = x + 0.5f - cx * W, dy = y + 0.5f - cy * H;
            px[i] = (Math.round(a * alpha(kind, s, dx * co + dy * si, -dx * si + dy * co)) << 24) | (px[i] & 0xFFFFFF);
        }
    }

    // ---------------------------------------------------------------- место картинки для шейдера
    /**
     * Где на экране лежат углы квадрата −1..1, которым рисуется кадр, и сама картинка (кадр после кадрирования).
     * Точка квадрата (x, y): экран = {q0·x + q1·y + q2, q3·x + q4·y + q5}, точки, y вниз; картинка — прямоугольник p.
     */
    static final class Place {
        final float[] q = new float[6];
        float l, t, w, h;
    }

    /** Кадр декодера: своя сторона raw, поворот rot, область кадрирования, масштаб s. square — окошко-круг берёт середину. */
    static Place video(float rawW, float rawH, int rot, float cl, float ct, float cr, float cb, float s, boolean square) {
        Place p = new Place();
        double r = Math.toRadians(rot);
        float co = (float) Math.cos(r), si = (float) Math.sin(r), hx = rawW / 2f * s, hy = rawH / 2f * s;
        p.q[0] = hx * co; p.q[1] = hy * si;
        p.q[3] = hx * si; p.q[4] = -hy * co;
        boolean side = rot % 180 != 0;
        float dw = (side ? rawH : rawW) * s, dh = (side ? rawW : rawH) * s;
        p.l = (cl - 0.5f) * dw; p.t = (ct - 0.5f) * dh;
        p.w = Math.max(1f, (cr - cl) * dw); p.h = Math.max(1f, (cb - ct) * dh);
        if (square) {
            float m = Math.min(p.w, p.h);
            p.l += (p.w - m) / 2; p.t += (p.h - m) / 2;
            p.w = p.h = m;
        }
        return p;
    }

    /** Фото: at — место из PhotoMotion.place в кадре W×H. Картинка может быть больше кадра, если она его заполняет. */
    static Place photo(Clip c, float[] at, int W, int H) {
        Place p = new Place();
        p.q[0] = (at[PhotoMotion.DR] - at[PhotoMotion.DL]) / 2; p.q[2] = (at[PhotoMotion.DR] + at[PhotoMotion.DL]) / 2;
        p.q[4] = (at[PhotoMotion.DT] - at[PhotoMotion.DB]) / 2; p.q[5] = (at[PhotoMotion.DT] + at[PhotoMotion.DB]) / 2;
        float[] r = picture(c, W, H);
        p.l = r[0]; p.t = r[1]; p.w = r[2]; p.h = r[3];
        return p;
    }

    /** Картинка части в кадре W×H: {слева, сверху, ширина, высота}. Приближение фото её не меняет. */
    static float[] picture(Clip c, float W, float H) {
        float iw = Math.max(1f, (c.cropR - c.cropL) * c.dispW()), ih = Math.max(1f, (c.cropB - c.cropT) * c.dispH());
        return fit(iw, ih, c.photo && c.photoFill, W, H);
    }

    static float[] fit(float iw, float ih, boolean fill, float W, float H) {
        float k = fill ? Math.max(W / iw, H / ih) : Math.min(W / iw, H / ih);
        return new float[]{(W - iw * k) / 2, (H - ih * k) / 2, iw * k, ih * k};
    }

    /** Строки преобразования «точка квадрата → координаты маски»: out[0..2] для x, out[3..5] для y. */
    void toMask(Place p, float[] out) {
        double r = Math.toRadians(rot);
        float co = (float) Math.cos(r), si = (float) Math.sin(r), x0 = p.l + cx * p.w, y0 = p.t + cy * p.h;
        for (int i = 0; i < 3; i++) {
            float x = p.q[i] - (i == 2 ? x0 : 0), y = p.q[3 + i] - (i == 2 ? y0 : 0);
            out[i] = x * co + y * si;
            out[3 + i] = -x * si + y * co;
        }
    }
}
