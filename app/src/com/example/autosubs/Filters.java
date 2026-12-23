package com.example.autosubs;

/**
 * Фильтры видео. Цветовые — матрицы 4x5 (как у ColorMatrix), стилизованные — шейдер.
 * Один и тот же шейдер работает и в предпросмотре, и при экспорте.
 */
public final class Filters {
    private Filters() {}

    public static final int STYLE_BASE = 100;

    public static final String[] COLOR_NAMES = {
            "Оригинал", "Ярко", "Тёплый", "Холодный", "Ч/Б", "Нуар", "Сепия", "Винтаж", "Кино",
            "Выцветший", "Мягкий", "Золотой час", "Пастель", "Полароид", "Закат", "Арктика", "Неон", "Негатив", "Киберпанк"};

    // номера шейдера: 1 аниме, 2 комикс, 6 эскиз (остальные стили убраны из интерфейса)
    public static final String[] STYLE_NAMES = {"Аниме", "Комикс", "", "", "", "Эскиз", "", "Поп-арт", "Неон-контур", "Акварель", "Масло", "Глитч", "Рельеф", "Дуотон", "Манга"};
    public static final String[] STYLE_ICONS = {"🎌", "💥", "", "", "", "✏️", "", "🎨", "💡", "🖌️", "🖼️", "📺", "🗿", "🌗", "📖"};
    /** Аниме лежит среди обычных фильтров, а «Стилизованные» — комикс и эскиз. */
    public static final int ANIME = STYLE_BASE, COMIC = STYLE_BASE + 1, SKETCH = STYLE_BASE + 5;
    public static final int[] STYLIZED_IDS = {COMIC, SKETCH, STYLE_BASE + 7, STYLE_BASE + 8, STYLE_BASE + 9, STYLE_BASE + 10, STYLE_BASE + 11, STYLE_BASE + 12, STYLE_BASE + 13, STYLE_BASE + 14};

    public static boolean isStyle(int id) { return id >= STYLE_BASE; }
    public static int styleIndex(int id) { return id >= STYLE_BASE ? id - STYLE_BASE + 1 : 0; }   // 1..7 для шейдера
    public static String name(int id) {
        if (isStyle(id)) return STYLE_NAMES[id - STYLE_BASE];
        return COLOR_NAMES[Math.max(0, Math.min(COLOR_NAMES.length - 1, id))];
    }

    // ---------- строительные блоки (матрицы 4x5, строки R,G,B,A; смещения в 0..255)
    static float[] identity() {
        return new float[]{1, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 1, 0};
    }

    /** a после b: сначала применяется b? Здесь: результат = a ∘ b (b применяется первой). */
    static float[] mul(float[] a, float[] b) {
        float[] r = new float[20];
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 5; j++) {
                float v = 0;
                for (int k = 0; k < 4; k++) v += a[i * 5 + k] * b[k * 5 + j];
                if (j == 4) v += a[i * 5 + 4];
                r[i * 5 + j] = v;
            }
        }
        return r;
    }

    static float[] sat(float s) {
        float lr = 0.2126f, lg = 0.7152f, lb = 0.0722f;
        return new float[]{
                lr * (1 - s) + s, lg * (1 - s), lb * (1 - s), 0, 0,
                lr * (1 - s), lg * (1 - s) + s, lb * (1 - s), 0, 0,
                lr * (1 - s), lg * (1 - s), lb * (1 - s) + s, 0, 0,
                0, 0, 0, 1, 0};
    }

    /** Контраст c вокруг середины и сдвиг яркости b (в долях 0..1). */
    static float[] contrast(float c, float b) {
        float t = (0.5f * (1 - c) + b) * 255f;
        return new float[]{c, 0, 0, 0, t, 0, c, 0, 0, t, 0, 0, c, 0, t, 0, 0, 0, 1, 0};
    }

    static float[] gain(float r, float g, float b, float dr, float dg, float db) {
        return new float[]{r, 0, 0, 0, dr, 0, g, 0, 0, dg, 0, 0, b, 0, db, 0, 0, 0, 1, 0};
    }

    static float[] chain(float[]... ms) {   // применяются слева направо
        float[] r = identity();
        for (float[] m : ms) r = mul(m, r);
        return r;
    }

    private static final float[] SEPIA = {
            0.393f, 0.769f, 0.189f, 0, 0,
            0.349f, 0.686f, 0.168f, 0, 0,
            0.272f, 0.534f, 0.131f, 0, 0,
            0, 0, 0, 1, 0};

    private static float[] mix(float[] a, float[] b, float t) {
        float[] r = new float[20];
        for (int i = 0; i < 20; i++) r[i] = a[i] * (1 - t) + b[i] * t;
        return r;
    }

    /** Матрица цветового фильтра (для стилизованных — единичная). */
    public static float[] matrix(int id) {
        switch (id) {
            case 1: return chain(sat(1.35f), contrast(1.1f, 0.01f));
            case 2: return chain(gain(1.08f, 1.0f, 0.9f, 4, 0, -4), sat(1.05f));
            case 3: return chain(gain(0.92f, 1.0f, 1.1f, -4, 0, 5), sat(1.02f));
            case 4: return sat(0f);
            case 5: return chain(sat(0f), contrast(1.4f, -0.04f));
            case 6: return mix(identity(), SEPIA, 1f);
            case 7: return chain(mix(identity(), SEPIA, 0.45f), sat(0.8f), contrast(0.94f, 0.03f));
            case 8: return chain(contrast(1.15f, -0.01f), gain(1.05f, 0.99f, 0.96f, -2, 0, 8), sat(1.1f));
            case 9: return chain(sat(0.82f), contrast(0.82f, 0.07f));
            case 10: return chain(sat(0.95f), contrast(0.9f, 0.035f));
            case 11: return chain(gain(1.14f, 1.03f, 0.84f, 4, 0, -2), sat(1.18f), contrast(1.05f, 0.01f));
            case 12: return chain(sat(0.78f), contrast(0.78f, 0.1f));
            case 13: return chain(contrast(1.1f, 0.03f), gain(1.05f, 1.0f, 0.93f, 3, 3, 6), sat(0.88f));
            case 14: return chain(gain(1.2f, 0.95f, 0.88f, 6, -2, 8), sat(1.15f), contrast(1.05f, 0f));
            case 15: return chain(gain(0.9f, 1.04f, 1.18f, -3, 2, 6), sat(0.9f));
            case 16: return chain(gain(1.1f, 0.88f, 1.28f, 0, -4, 6), sat(1.4f), contrast(1.2f, -0.02f));
            case 18: return chain(contrast(1.2f, -0.03f), gain(1.1f, 0.85f, 1.3f, 0, -6, 12), sat(1.35f));
            case 17: return new float[]{-1, 0, 0, 0, 255, 0, -1, 0, 0, 255, 0, 0, -1, 0, 255, 0, 0, 0, 1, 0};
            default: return identity();
        }
    }

    /**
     * Цветокоррекция: яркость, контраст, насыщенность, температура, оттенок, каждая −100..100 (0 — без изменений).
     * Линейная, поэтому одна матрица работает и в предпросмотре (ColorMatrix), и в экспорте (шейдер). Светлые и тени — в Tone.
     */
    public static float[] adjust(int exposure, int contrastV, int saturation, int temperature, int tint) {
        float e = exposure / 100f, c = contrastV / 100f, s = saturation / 100f, t = temperature / 100f, ti = tint / 100f;
        float ex = (float) Math.pow(2, e * 1.2);                     // до ±1,2 ступени экспозиции
        float[] m = gain(ex, ex, ex, 0, 0, 0);
        m = mul(contrast(1f + c * (c > 0 ? 0.8f : 0.6f), 0), m);
        m = mul(sat(1f + s * (s > 0 ? 1.0f : 1.0f)), m);
        m = mul(gain(1f + t * 0.18f, 1f + t * 0.03f, 1f - t * 0.18f, 0, 0, 0), m);   // теплее — краснее и желтее
        m = mul(gain(1f + ti * 0.08f, 1f - ti * 0.14f, 1f + ti * 0.08f, 0, 0, 0), m); // оттенок: зелёный ↔ пурпурный
        return m;
    }

    public static boolean isIdentity(float[] m) {
        float[] id = identity();
        for (int i = 0; i < 20; i++) if (Math.abs(m[i] - id[i]) > 1e-4f) return false;
        return true;
    }

    /** Цвет для предпросмотра без GL: фильтр с силой, затем коррекция. */
    public static float[] previewMatrix(int id, int pct, float[] adj) {
        return mul(adj, isStyle(id) ? identity() : matrixFor(id, pct));
    }

    /** Матрица с учётом силы фильтра (0..100). */
    public static float[] matrixFor(int id, int pct) {
        return mix(identity(), matrix(id), Math.max(0, Math.min(100, pct)) / 100f);
    }

    /** Для OpenGL: 4x4 по столбцам + смещение. */
    public static float[] glMat4(float[] m) {
        return new float[]{
                m[0], m[5], m[10], 0,
                m[1], m[6], m[11], 0,
                m[2], m[7], m[12], 0,
                0, 0, 0, 1};
    }

    public static float[] glOffset(float[] m) {
        return new float[]{m[4] / 255f, m[9] / 255f, m[14] / 255f, 0f};
    }

    // ================================ шейдеры ============================================
    public static final String VERT =
            "uniform mat4 uMVP; uniform mat4 uTexM; uniform vec3 uMaskX; uniform vec3 uMaskY; attribute vec4 aPos; attribute vec4 aTex; varying vec2 vMask;\n"
                    + "varying vec2 vTex; varying vec2 vScr;\n"
                    + "void main(){ gl_Position = uMVP * aPos; vTex = (uTexM * aTex).xy; vScr = gl_Position.xy * 0.5 + 0.5; vMask = vec2(dot(uMaskX, vec3(aPos.xy, 1.0)), dot(uMaskY, vec3(aPos.xy, 1.0))); }";

    public static final String FRAG =
            "#extension GL_OES_EGL_image_external : require\n"
                    + "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n"
                    + "varying vec2 vTex; varying vec2 vScr;\n"
                    + "uniform samplerExternalOES sTex;\n"
                    + "uniform mat4 uCM; uniform vec4 uOff; uniform float uStrength; uniform int uStyle;\n"
                    + "uniform mat4 uAM; uniform vec4 uAO;\n"
                    + "uniform vec2 uTexel; uniform float uAspect; uniform float uBlur;\n"
                    + "vec3 tap(vec2 o){ return texture2D(sTex, vTex + o * uTexel).rgb; }\n"
                    + "float lum(vec3 c){ return dot(c, vec3(0.299, 0.587, 0.114)); }\n"
                    + "float edge(float s){\n"
                    + "  float tl = lum(tap(vec2(-1.,-1.)*s)), t = lum(tap(vec2(0.,-1.)*s)), tr = lum(tap(vec2(1.,-1.)*s));\n"
                    + "  float l = lum(tap(vec2(-1.,0.)*s)), r = lum(tap(vec2(1.,0.)*s));\n"
                    + "  float bl = lum(tap(vec2(-1.,1.)*s)), b = lum(tap(vec2(0.,1.)*s)), br = lum(tap(vec2(1.,1.)*s));\n"
                    + "  float gx = -tl - 2.*l - bl + tr + 2.*r + br;\n"
                    + "  float gy = -tl - 2.*t - tr + bl + 2.*b + br;\n"
                    + "  return sqrt(gx*gx + gy*gy);\n"
                    + "}\n"
                    + "vec3 blur5(){\n"
                    + "  vec3 s = tap(vec2(0.));\n"
                    + "  s += tap(vec2(uBlur, 0.)) + tap(vec2(-uBlur, 0.)) + tap(vec2(0., uBlur)) + tap(vec2(0., -uBlur));\n"
                    + "  return s / 5.0;\n"
                    + "}\n"
                    + "vec3 post(vec3 c, float n){ return floor(c * n + 0.5) / n; }\n"
                    + "vec3 satur(vec3 c, float s){ return mix(vec3(lum(c)), c, s); }\n"
                    + "vec4 quad(vec2 s){\n"
                    + "  vec3 a = tap(vec2(s.x, s.y) * uBlur), b = tap(vec2(s.x * 2., s.y) * uBlur), d = tap(vec2(s.x, s.y * 2.) * uBlur), e = tap(vec2(s.x * 2., s.y * 2.) * uBlur);\n"
                    + "  vec3 m = (a + b + d + e) * 0.25;\n"
                    + "  float v = (lum(a) * lum(a) + lum(b) * lum(b) + lum(d) * lum(d) + lum(e) * lum(e)) * 0.25 - lum(m) * lum(m);\n"
                    + "  return vec4(m, v);\n"
                    + "}\n"
                    + Tone.GLSL
                    + Mask.GLSL
                    + "float rnd(vec2 p){ return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }\n"
                    + "void main(){\n"
                    + "  vec3 c = tap(vec2(0.));\n"
                    + "  vec3 orig = c;\n"
                    + "  if (uStyle == 1) {            // аниме: плоские цвета и чёрные контуры\n"
                    + "    c = post(satur(c, 1.4), 5.0);\n"
                    + "    float ink = smoothstep(0.28, 0.65, edge(1.3));\n"
                    + "    c = mix(c * 1.07, vec3(0.04, 0.03, 0.07), ink);\n"
                    + "  } else if (uStyle == 2) {     // комикс: растр и контуры\n"
                    + "    vec2 g = vScr * vec2(uAspect, 1.0) * 80.0;\n"
                    + "    float d = length(fract(g) - 0.5);\n"
                    + "    float dots = step(d, (1.0 - lum(c)) * 0.62);\n"
                    + "    vec3 base = post(satur(c, 1.3), 4.0);\n"
                    + "    c = mix(base, base * 0.25, dots * 0.7);\n"
                    + "    c = mix(c, vec3(0.0), smoothstep(0.3, 0.7, edge(1.2)));\n"
                    + "  } else if (uStyle == 3) {     // пряник: карамель и белая глазурь\n"
                    + "    float l = floor(lum(blur5()) * 6.0 + 0.5) / 6.0;\n"
                    + "    vec3 dark = vec3(0.22, 0.10, 0.04), mid = vec3(0.72, 0.41, 0.16), hi = vec3(0.98, 0.84, 0.60);\n"
                    + "    c = l < 0.5 ? mix(dark, mid, l * 2.0) : mix(mid, hi, (l - 0.5) * 2.0);\n"
                    + "    c = mix(c, vec3(1.0, 0.98, 0.93), smoothstep(0.32, 0.7, edge(1.1)));\n"
                    + "  } else if (uStyle == 4) {     // вязаное: петли\n"
                    + "    vec3 b = post(satur(blur5(), 1.15), 6.0);\n"
                    + "    vec2 g = vScr * vec2(uAspect, 1.0) * 56.0;\n"
                    + "    vec2 f = fract(g);\n"
                    + "    float x = abs(f.x - 0.5);\n"
                    + "    float v = smoothstep(0.0, 0.18, f.y * 0.9 - x * 1.5 + 0.12) * smoothstep(0.0, 0.18, 0.95 - f.y - x * 0.3);\n"
                    + "    float groove = smoothstep(0.0, 0.12, x) * 0.2 + 0.0;\n"
                    + "    float shade = 0.62 + 0.5 * v - groove;\n"
                    + "    c = b * shade;\n"
                    + "  } else if (uStyle == 5) {     // киберпанк: неон, сдвиг каналов, строки\n"
                    + "    vec3 sp = vec3(tap(vec2(1.8, 0.)).r, c.g, tap(vec2(-1.8, 0.)).b);\n"
                    + "    float g = lum(sp);\n"
                    + "    vec3 toned = mix(vec3(0.04, 0.08, 0.38), vec3(1.0, 0.32, 0.85), smoothstep(0.1, 0.9, g));\n"
                    + "    c = mix(sp, toned, 0.62);\n"
                    + "    c += vec3(0.0, 0.85, 1.0) * smoothstep(0.22, 0.7, edge(1.0)) * 0.85;\n"
                    + "    c = (c - 0.5) * 1.18 + 0.5;\n"
                    + "    c *= 0.93 + 0.07 * sin(vScr.y * 900.0);\n"
                    + "  } else if (uStyle == 6) {     // эскиз карандашом\n"
                    + "    float e = edge(1.0);\n"
                    + "    float sh = lum(blur5());\n"
                    + "    float hatch = step(0.5, fract((vScr.x * uAspect + vScr.y) * 110.0));\n"
                    + "    float line = 1.0 - smoothstep(0.1, 0.5, e);\n"
                    + "    float pa = 1.0 - 0.4 * hatch * (1.0 - smoothstep(0.15, 0.6, sh));\n"
                    + "    c = vec3(0.97, 0.95, 0.9) * line * pa;\n"
                    + "  } else if (uStyle == 7) {     // пиксель-арт\n"
                    + "    vec3 b = post(satur(blur5(), 1.25), 5.0);\n"
                    + "    vec2 f = fract(vScr * vec2(uAspect, 1.0) * 90.0);\n"
                    + "    float gl = 1.0 - 0.12 * (step(f.x, 0.08) + step(f.y, 0.08));\n"
                    + "    c = b * gl;\n"
                    + "  } else if (uStyle == 8) {     // поп-арт: яркие плашки и крупный растр\n"
                    + "    vec3 b = post(satur(blur5(), 1.7), 3.0);\n"
                    + "    float dd = length(fract(vScr * vec2(uAspect, 1.0) * 64.0) - 0.5);\n"
                    + "    float dots = step(dd, (1.0 - lum(orig)) * 0.5);\n"
                    + "    c = mix(b, vec3(0.02, 0.06, 0.32), dots * 0.6);\n"
                    + "    c = mix(c, vec3(0.0), smoothstep(0.3, 0.8, edge(1.3)));\n"
                    + "  } else if (uStyle == 9) {     // неон-контур: светящиеся линии на тёмном\n"
                    + "    float e = smoothstep(0.12, 0.8, edge(1.0));\n"
                    + "    vec3 hue = 0.5 + 0.5 * sin(vec3(0.0, 2.1, 4.2) + lum(blur5()) * 7.0 + vScr.x * 2.0);\n"
                    + "    c = vec3(0.015, 0.02, 0.05) + hue * e * 1.5 + orig * 0.1;\n"
                    + "  } else if (uStyle == 10) {    // акварель: мягкие пятна и бумага\n"
                    + "    vec3 b = post(satur(blur5(), 1.25), 8.0);\n"
                    + "    float paper = 0.93 + 0.07 * rnd(floor(vScr * vec2(uAspect, 1.0) * 260.0));\n"
                    + "    c = mix(b, vec3(1.0), 0.14) * paper;\n"
                    + "    c = mix(c, c * 0.72, smoothstep(0.2, 0.8, edge(1.5)) * 0.55);\n"
                    + "  } else if (uStyle == 11) {    // масло: мазки, выбираем самый ровный сектор\n"
                    + "    vec4 q0 = quad(vec2(-1., -1.)), q1 = quad(vec2(1., -1.)), q2 = quad(vec2(-1., 1.)), q3 = quad(vec2(1., 1.));\n"
                    + "    vec4 bq = q0;\n"
                    + "    if (q1.w < bq.w) bq = q1;\n"
                    + "    if (q2.w < bq.w) bq = q2;\n"
                    + "    if (q3.w < bq.w) bq = q3;\n"
                    + "    c = satur(bq.rgb, 1.25);\n"
                    + "    c = (c - 0.5) * 1.08 + 0.5;\n"
                    + "  } else if (uStyle == 12) {    // глитч: полосы со сдвигом и разнос каналов\n"
                    + "    float band = floor(vScr.y * 22.0);\n"
                    + "    float rr = rnd(vec2(band, 3.0));\n"
                    + "    float sh = (rr - 0.5) * 34.0 * step(0.78, rr);\n"
                    + "    c = vec3(tap(vec2(sh + 3.5, 0.)).r, tap(vec2(sh, 0.)).g, tap(vec2(sh - 3.5, 0.)).b);\n"
                    + "    c *= 0.95 + 0.05 * sin(vScr.y * 700.0);\n"
                    + "  } else if (uStyle == 13) {    // рельеф\n"
                    + "    float e = lum(tap(vec2(-1., -1.) * uBlur)) - lum(tap(vec2(1., 1.) * uBlur));\n"
                    + "    c = mix(vec3(0.5 + e * 2.4), orig * (0.6 + e * 2.4), 0.35);\n"
                    + "  } else if (uStyle == 14) {    // дуотон\n"
                    + "    c = mix(vec3(0.08, 0.02, 0.30), vec3(1.0, 0.62, 0.18), smoothstep(0.05, 0.95, lum(orig)));\n"
                    + "  } else if (uStyle == 15) {    // манга: чёрно-белый растр и тушь\n"
                    + "    float g = lum(blur5());\n"
                    + "    float dd = length(fract(vScr * vec2(uAspect, 1.0) * 95.0) - 0.5);\n"
                    + "    float ink = step(dd, (1.0 - g) * 0.72);\n"
                    + "    c = vec3(0.98, 0.97, 0.94) * (1.0 - ink);\n"
                    + "    c = mix(c, vec3(0.0), smoothstep(0.25, 0.7, edge(1.0)));\n"
                    + "  } else {\n"
                    + "    c = (uCM * vec4(c, 1.0)).rgb + uOff.rgb;\n"
                    + "  }\n"
                    + "  c = mix(orig, clamp(c, 0.0, 1.0), uStrength);\n"
                    + "  c = clamp((uAM * vec4(c, 1.0)).rgb + uAO.rgb, 0.0, 1.0);\n"
                    + "  c = vec3(tone(c.r), tone(c.g), tone(c.b));\n"
                    + "  gl_FragColor = vec4(c * maskA(), 1.0);\n"   // за маской основной части — чёрный
                    + "}\n";

    /** Количество ячеек для размытия при стилизации (px в долях кадра): ~ полклетки. */
    public static float blurPx(int style, int dispH) {
        switch (style) {
            case 3: return Math.max(1f, dispH / 100f);
            case 4: return Math.max(1f, dispH / 112f);
            case 6: return Math.max(1f, dispH / 300f);
            case 7: return Math.max(1f, dispH / 190f);
            case 8: return Math.max(1f, dispH / 300f);
            case 10: return Math.max(1f, dispH / 160f);
            case 11: return Math.max(1f, dispH / 270f);
            case 13: return Math.max(1f, dispH / 540f);
            case 15: return Math.max(1f, dispH / 300f);
            default: return 1f;
        }
    }

    /** Тот же шейдер для обычной картинки (фото), а не кадра декодера: отличается только вид текстуры. */
    static String stillFrag() {
        return FRAG.replace("#extension GL_OES_EGL_image_external : require\n", "").replace("samplerExternalOES", "sampler2D");
    }

    /** Матрица текстуры: на прямоугольник ложится область l..r × t..b картинки, у которой первая строка — верхняя. */
    static float[] stillTex(float l, float t, float r, float b) {
        return new float[]{r - l, 0, 0, 0, 0, t - b, 0, 0, 0, 0, 1, 0, l, b, 0, 1};
    }

    /** Матрица места: квадрат −1..1 ложится на прямоугольник кадра W×H в пикселях, y вниз. */
    static float[] stillMvp(float l, float t, float r, float b, float W, float H) {
        return new float[]{(r - l) / W, 0, 0, 0, 0, (b - t) / H, 0, 0, 0, 0, 1, 0, (l + r) / W - 1, 1 - (t + b) / H, 0, 1};
    }
}
