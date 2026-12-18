package com.example.autosubs;

/**
 * Плавная скорость (готовые кривые). Часть делится на куски равной длины в файле, и у каждого
 * куска своя постоянная скорость по кривой. Так кривая работает везде, где уже работает обычная
 * скорость: в превью, в экспорте, со звуком без изменения высоты и с субтитрами.
 * Чистая логика — проверяется тестом.
 */
public final class SpeedRamp {
    private SpeedRamp() { }

    public static final String[] NAMES = {"Разгон", "Торможение", "Быстрая середина", "Замедление в середине"};
    public static final String[] SUBS = {"От обычной к ×3", "От ×3 к обычной", "Обычная → ×3 → обычная", "Обычная → ×0,3 → обычная"};
    /** Кусок не короче этого на таймлайне при исходной скорости части. */
    public static final long PIECE_US = 400_000L;
    public static final int MIN_PIECES = 4, MAX_PIECES = 12;
    public static final long MIN_CLIP_US = 1_200_000L;

    static float ease(float u) { return u * u * (3 - 2 * u); }

    /** Множитель скорости в доле u (0..1) части. */
    public static float factor(int preset, float u) {
        u = Math.max(0f, Math.min(1f, u));
        switch (preset) {
            case 0: return 1f + 2f * ease(u);
            case 1: return 3f - 2f * ease(u);
            case 2: return 1f + 2f * (float) Math.sin(Math.PI * u);
            default: return 1f - 0.7f * (float) Math.sin(Math.PI * u);
        }
    }

    public static int pieces(long durUs) {
        return (int) Math.max(MIN_PIECES, Math.min(MAX_PIECES, durUs / PIECE_US));
    }

    /** Скорости кусков (по порядку) для части длиной durUs со скоростью base. Округлены до 0,05, 0,25..4. */
    public static float[] plan(int preset, float base, long durUs) {
        int k = pieces(durUs);
        float[] s = new float[k];
        for (int i = 0; i < k; i++) {
            float v = base * factor(preset, (i + 0.5f) / k);
            v = Math.round(v * 20f) / 20f;
            s[i] = Math.max(0.25f, Math.min(4f, v));
        }
        return s;
    }

    /** Длина на таймлайне после кривой: у каждого куска своя скорость. */
    public static long resultUs(float base, long durUs, float[] speeds) {
        double src = durUs * (double) base / speeds.length, t = 0;
        for (float v : speeds) t += src / v;
        return Math.round(t);
    }
}
