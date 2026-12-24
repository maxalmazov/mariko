package com.example.autosubs;

/** Цвет под пальцем . Чистая логика — проверяется тестом. */
final class ColorPick {
    private ColorPick() { }

    /** Одна точка может быть шумом: берём среднее по квадрату 7×7. */
    static final int RADIUS = 3;

    /**
     * Середина лупы радиуса r для места x, y на экране W×H: над пальцем; у верхнего края — сбоку, где свободно, или снизу.
     * За экран не выходит и палец не закрывает.
     */
    static void loupe(float x, float y, float r, float gap, float W, float H, float[] out) {
        float cx = x, cy = y - gap - r;
        if (cy - r < 0) {
            cy = y;
            cx = x > W / 2 ? x - gap - r : x + gap + r;
            if (cx - r < 0 || cx + r > W) {
                cx = x;
                cy = y + gap + r;
            }
        }
        out[0] = Math.max(r, Math.min(W - r, cx));
        out[1] = Math.max(r, Math.min(H - r, cy));
    }

    /** Средний цвет 0xRRGGBB вокруг места (доли картинки w×h). */
    static int average(int[] px, int w, int h, float u, float v) {
        int x = Math.max(0, Math.min(w - 1, (int) (u * w))), y = Math.max(0, Math.min(h - 1, (int) (v * h))), n = 0;
        long r = 0, g = 0, b = 0;
        for (int yy = Math.max(0, y - RADIUS); yy <= Math.min(h - 1, y + RADIUS); yy++)
            for (int xx = Math.max(0, x - RADIUS); xx <= Math.min(w - 1, x + RADIUS); xx++) {
                int c = px[yy * w + xx];
                r += (c >> 16) & 255;
                g += (c >> 8) & 255;
                b += c & 255;
                n++;
            }
        return (int) Math.round(r / (double) n) << 16 | (int) Math.round(g / (double) n) << 8 | (int) Math.round(b / (double) n);
    }
}
