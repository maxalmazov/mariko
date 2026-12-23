package com.example.autosubs;

/**
 * Кривая скорости части: скорости в равноотстоящих местах отрезка файла, между ними — прямые. Числа готовых кривых — из
 * версии для iPhone. Чистая логика — проверяется тестом.
 */
final class SpeedCurve {
    private SpeedCurve() { }

    static final int NODES = 5;
    static final float MIN = 0.25f, MAX = 4f;
    static final String[] NAMES = {"Монтаж", "Герой", "Пуля", "Рывок", "Быстрый вход", "Быстрый выход"};
    static final float[][] PRESETS = {
            {2, 1.5f, 0.5f, 1.5f, 2}, {1, 1, 0.3f, 1, 1}, {1.8f, 0.3f, 0.3f, 0.3f, 1.8f},
            {0.5f, 0.5f, 2.5f, 0.5f, 0.5f}, {3, 2, 1, 1, 1}, {1, 1, 1, 2, 3}};

    /** Место точки на графике: 0 — внизу (0,25×), 1 — наверху (4×); шкала логарифмическая. */
    static float height(float v) { return (float) (Math.log(Math.max(MIN, Math.min(MAX, v)) / MIN) / Math.log(MAX / MIN)); }

    /** Обратно, с шагом 0,05. */
    static float speed(float height) {
        double v = MIN * Math.pow(MAX / MIN, Math.max(0, Math.min(1, height)));
        return Math.max(MIN, Math.min(MAX, Math.round(v * 20) / 20f));
    }

    static boolean constant(float[] v) {
        for (float x : v) if (Math.abs(x - v[0]) > 1e-4f) return false;
        return true;
    }

    /** Номер готовой кривой или −1. */
    static int preset(float[] v) {
        for (int i = 0; v != null && i < PRESETS.length; i++) if (java.util.Arrays.equals(PRESETS[i], v)) return i;
        return -1;
    }

    /** Кривая лежит ровно на этой части, а не на большем отрезке, от которого её отрезали. */
    static boolean whole(Clip c) { return Math.abs(c.curveSrcUs - c.srcStartUs) < 1000 && Math.abs(c.curveSpanUs - c.srcSpanUs()) < 1000; }

    /** Точки для графика: у нетронутой кривой — её собственные, у куска или постоянной скорости — снятые с части. */
    static float[] nodes(Clip c) {
        if (c.curve != null && c.curve.length == NODES && whole(c)) return c.curve.clone();
        float[] v = new float[NODES];
        TimeMap m = c.map();
        for (int i = 0; i < NODES; i++) v[i] = Math.max(MIN, Math.min(MAX, (float) m.speed(c.srcStartUs + c.srcSpanUs() * (double) i / (NODES - 1))));
        return v;
    }

    /** Сколько будет длиться отрезок файла spanUs с такими точками. */
    static long lengthUs(float[] v, long spanUs) { return new TimeMap(0, 0, v, 0, spanUs).local(spanUs); }
}
