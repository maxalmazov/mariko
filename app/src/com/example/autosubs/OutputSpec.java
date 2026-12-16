package com.example.autosubs;

/** Формат и размер итогового кадра. Без зависимостей от Android. */
public final class OutputSpec {
    public static final String[] ASPECT_LABELS = {"Авто", "9:16", "16:9", "1:1", "4:5"};
    private static final float[] ASPECT_VALUES = {0f, 9f / 16f, 16f / 9f, 1f, 4f / 5f};

    private OutputSpec() {}

    public static float aspect(int dispW, int dispH, int idx) {
        if (idx <= 0 || idx >= ASPECT_VALUES.length) return dispW / (float) dispH;
        return ASPECT_VALUES[idx];
    }

    /** @param quality короткая сторона: 720 или 1080 */
    public static int[] size(int dispW, int dispH, int idx, int quality) {
        float r = aspect(dispW, dispH, idx);
        float longCap = quality <= 720 ? 1280f : quality <= 1080 ? 1920f : quality <= 1440 ? 2560f : 3840f;
        float w, h;
        if (r >= 1f) {
            h = quality;
            w = h * r;
            if (w > longCap) {
                w = longCap;
                h = w / r;
            }
        } else {
            w = quality;
            h = w / r;
            if (h > longCap) {
                h = longCap;
                w = h * r;
            }
        }
        if (idx <= 0) {   // «Авто»: не увеличиваем выше исходника
            float s = Math.min(1f, Math.min(dispW / w, dispH / h));
            w *= s;
            h *= s;
        }
        return new int[]{Math.max(2, ((int) w) / 2 * 2), Math.max(2, ((int) h) / 2 * 2)};
    }
}
