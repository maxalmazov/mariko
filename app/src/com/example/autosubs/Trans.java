package com.example.autosubs;

import java.util.List;

/** Переходы между частями видео. Переход принадлежит части, перед которой стоит: половина длины — конец предыдущей части, половина — начало этой. */
public final class Trans {
    private Trans() {}

    public static final String[] NAMES = {"Нет", "Затемнение", "Вспышка", "Слайд", "Зум"};
    public static final long[] LENGTHS = {300000L, 500000L, 800000L, 1200000L};
    public static final String[] LENGTH_NAMES = {"0,3 с", "0,5 с", "0,8 с", "1,2 с"};

    /**
     * Что делать с кадром части idx в момент localUs (внутри части).
     * @return {режим, сила 0..1, 1 если «уход» (конец части)}; сила 0 — без эффекта
     */
    public static float[] at(List<Clip> clips, int idx, long localUs) {
        float[] r = {0f, 0f, 0f};
        Clip c = clips.get(idx);
        if (c.trans > 0) {
            long half = Math.min(c.transUs / 2, c.durationUs / 2);
            if (half > 0 && localUs < half) {
                r[0] = c.trans;
                r[1] = 1f - localUs / (float) half;
                r[2] = 0f;
                return r;
            }
        }
        if (idx + 1 < clips.size()) {
            Clip n = clips.get(idx + 1);
            if (n.trans > 0) {
                long half = Math.min(n.transUs / 2, c.durationUs / 2);
                long from = c.durationUs - half;
                if (half > 0 && localUs > from) {
                    r[0] = n.trans;
                    r[1] = Math.min(1f, (localUs - from) / (float) half);
                    r[2] = 1f;
                }
            }
        }
        return r;
    }

    /** Плавность: медленно в начале и в конце. */
    public static float ease(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }
}
