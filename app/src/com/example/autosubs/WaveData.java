package com.example.autosubs;

/**
 * Огибающая звука для таймлайна: пики громкости 0..255 по корзинам 10 мс и уменьшенные уровни (×4, ×16, ×64…),
 * чтобы при отдалённом таймлайне не перебирать каждую корзину. Чистая Java — проверяется тестом.
 */
final class WaveData {
    static final long BUCKET_US = 10_000;
    private static final int FACTOR = 4;

    /** levels[0] — исходные корзины по 10 мс, levels[k] — по 10 мс × 4^k. */
    final byte[][] levels;
    /** Доли музыки в исходном файле, мкс (считаются в фоне после построения). */
    volatile long[] beats = new long[0];

    WaveData(byte[] base) {
        int n = 1;
        for (int len = base.length; len > 64; len = (len + FACTOR - 1) / FACTOR) n++;
        levels = new byte[n][];
        levels[0] = base;
        for (int k = 1; k < n; k++) {
            byte[] prev = levels[k - 1];
            byte[] cur = new byte[(prev.length + FACTOR - 1) / FACTOR];
            for (int i = 0; i < cur.length; i++) {
                int m = 0;
                for (int j = i * FACTOR; j < Math.min(prev.length, (i + 1) * FACTOR); j++) m = Math.max(m, prev[j] & 0xFF);
                cur[i] = (byte) m;
            }
            levels[k] = cur;
        }
    }

    long durationUs() { return levels[0].length * BUCKET_US; }

    long bytes() {
        long b = 0;
        for (byte[] l : levels) b += l.length;
        return b;
    }

    /** Наибольший пик (0..255) на отрезке исходного файла [fromUs, toUs). */
    int peak(long fromUs, long toUs) {
        if (toUs <= fromUs) toUs = fromUs + BUCKET_US;
        long span = toUs - fromUs;
        // уровень, у которого на отрезок приходится хотя бы пара корзин
        int k = 0;
        long bucket = BUCKET_US;
        while (k + 1 < levels.length && bucket * FACTOR * 2 <= span) {
            bucket *= FACTOR;
            k++;
        }
        byte[] l = levels[k];
        int a = (int) Math.max(0, fromUs / bucket);
        int b = (int) Math.min(l.length, (toUs + bucket - 1) / bucket);
        int m = 0;
        for (int i = a; i < b; i++) m = Math.max(m, l[i] & 0xFF);
        return m;
    }

    /** Перевод амплитуды 0..1 в байт с подъёмом тихих мест, чтобы речь была видна. */
    static byte level(double amp) {
        double v = Math.pow(Math.max(0, Math.min(1, amp)), 0.6);
        return (byte) Math.round(v * 255);
    }
}
