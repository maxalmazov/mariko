package com.example.autosubs;

import java.nio.ByteBuffer;

/** Уменьшенный чёрно-белый кадр в правильном положении: для измерения дрожания и поиска лиц. */
final class Gray {
    final int w, h;
    /** Яркость по строкам, 0..255. */
    final byte[] p;

    Gray(int w, int h, byte[] p) {
        this.w = w;
        this.h = h;
        this.p = p;
    }

    /**
     * Из плоскости яркости декодера. Берётся среднее нескольких точек, а не одна: иначе при уменьшении 4K мелкие детали
     * прыгали бы с точки на точку и выглядели как дрожание. Стороны чётные, поворот rot — по часовой стрелке.
     */
    static Gray shrink(ByteBuffer b, int at, int row, int pixel, int W, int H, int maxSide, int rot) {
        double k = Math.max(1, Math.max(W, H) / (double) maxSide);
        int sw = Math.max(2, (int) (W / k) / 2 * 2), sh = Math.max(2, (int) (H / k) / 2 * 2);
        int nx = Math.max(1, Math.min(4, (int) Math.ceil(W / (double) sw))), ny = Math.max(1, Math.min(4, (int) Math.ceil(H / (double) sh)));
        int[] cols = new int[sw * nx];
        for (int i = 0; i < cols.length; i++) cols[i] = Math.min(W - 1, (int) ((i + 0.5) * W / cols.length)) * pixel;
        boolean side = rot % 180 != 0;
        byte[] out = new byte[sw * sh];
        int[] sum = new int[sw];
        for (int y = 0; y < sh; y++) {
            java.util.Arrays.fill(sum, 0);
            for (int j = 0; j < ny; j++) {
                int r = at + Math.min(H - 1, (int) ((y * ny + j + 0.5) * H / (sh * ny))) * row;
                for (int x = 0, i = 0; x < sw; x++) for (int q = 0; q < nx; q++, i++) sum[x] += b.get(r + cols[i]) & 0xFF;
            }
            for (int x = 0; x < sw; x++) {
                int to;
                switch ((rot % 360 + 360) % 360) {
                    case 90: to = x * sh + sh - 1 - y; break;
                    case 180: to = (sh - 1 - y) * sw + sw - 1 - x; break;
                    case 270: to = (sw - 1 - x) * sh + y; break;
                    default: to = y * sw + x;
                }
                out[to] = (byte) (sum[x] / (nx * ny));
            }
        }
        return side ? new Gray(sh, sw, out) : new Gray(sw, sh, out);
    }

    /** Вдвое меньше: среднее четырёх точек. */
    Gray half() {
        int a = Math.max(1, w / 2), b = Math.max(1, h / 2);
        byte[] o = new byte[a * b];
        for (int y = 0; y < b; y++) for (int x = 0; x < a; x++) {
            int i = Math.min(h - 1, 2 * y) * w + Math.min(w - 1, 2 * x), r = 2 * x + 1 < w ? 1 : 0, d = 2 * y + 1 < h ? w : 0;
            o[y * a + x] = (byte) (((p[i] & 0xFF) + (p[i + r] & 0xFF) + (p[i + d] & 0xFF) + (p[i + r + d] & 0xFF) + 2) / 4);
        }
        return new Gray(a, b, o);
    }
}
