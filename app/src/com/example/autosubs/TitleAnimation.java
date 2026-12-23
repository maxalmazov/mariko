package com.example.autosubs;

/**
 * Появление и исчезновение надписи: одни числа для просмотра и готового видео, формулы — как в версии для iPhone.
 * Чистая логика — проверяется тестом.
 */
final class TitleAnimation {
    private TitleAnimation() { }

    static final int NONE = 0, FADE = 1, RISE = 2, POP = 3;
    static final String[] NAMES = {"Нет", "Плавно", "Снизу", "Прыжок"};
    static final long DEFAULT_US = 400_000L, MIN_US = 50_000L, MAX_US = 2_000_000L;

    /**
     * Вид в момент tUs от начала надписи длиной lenUs: out = {непрозрачность, масштаб, сдвиг вниз в долях высоты кадра}.
     * Появление и исчезновение вместе не длиннее самой надписи.
     */
    static void look(int kind, long animUs, long tUs, long lenUs, float[] out) {
        out[0] = out[1] = 1;
        out[2] = 0;
        if (kind == NONE) return;
        double len = Math.max(0.01, lenUs / 1e6), t = tUs / 1e6, d = Math.min(Math.max(0.05, animUs / 1e6), len / 2);
        // 0 на краях надписи, 1 — после появления и до исчезновения
        double k = Math.max(0, Math.min(1, Math.min(t / d, (len - t) / d))), e = 1 - Math.pow(1 - k, 3);
        switch (kind) {
            case FADE: out[0] = (float) e; break;
            case RISE: out[0] = (float) e; out[2] = (float) (0.04 * (1 - e)); break;
            case POP:
                out[0] = (float) Math.min(1, k * 2);
                out[1] = (float) (0.6 + 0.4 * e + 0.08 * Math.sin(Math.PI * e));
                break;
            default:
        }
    }
}
