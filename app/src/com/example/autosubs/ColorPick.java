package com.example.autosubs;

/** Цвет под пальцем на повёрнутом окошке. Чистая логика — проверяется тестом. */
final class ColorPick {
    private ColorPick() { }

    /** Одна точка может быть шумом: берём среднее по квадрату 7×7. */
    static final int RADIUS = 3;

    /** Точка просмотра → доли картинки от её левого верхнего угла или null, если палец мимо. */
    static float[] inside(MaskEdit p, float x, float y) {
        double r = Math.toRadians(-p.pr);
        double dx = x - p.px, dy = y - p.py;
        double u = (dx * Math.cos(r) - dy * Math.sin(r)) / p.pw + 0.5, v = (dx * Math.sin(r) + dy * Math.cos(r)) / p.ph + 0.5;
        return u < 0 || v < 0 || u > 1 || v > 1 ? null : new float[]{(float) u, (float) v};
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
