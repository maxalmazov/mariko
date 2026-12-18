package com.example.autosubs;

/** Прилипание при перетаскивании на таймлайне. Чистая Java — проверяется тестом. */
final class TimelineSnap {
    private TimelineSnap() {}

    /** Ближайшая цель в пределах tolUs или -1. */
    static long nearest(long t, long[] targets, int n, long tolUs) {
        long best = -1, bd = tolUs + 1;
        for (int i = 0; i < n; i++) {
            long d = Math.abs(targets[i] - t);
            if (d < bd) { bd = d; best = targets[i]; }
        }
        return bd <= tolUs ? best : -1;
    }

    /**
     * Новое начало элемента длиной len: прилипает начало или конец, что ближе.
     * out[0] — начало, out[1] — время линии-подсказки (или -1, если не прилипло).
     */
    static void snapRange(long start, long len, long[] targets, int n, long tolUs, long[] out) {
        long a = nearest(start, targets, n, tolUs);
        long b = nearest(start + len, targets, n, tolUs);
        long da = a < 0 ? Long.MAX_VALUE : Math.abs(a - start);
        long db = b < 0 ? Long.MAX_VALUE : Math.abs(b - (start + len));
        if (a < 0 && b < 0) { out[0] = start; out[1] = -1; }
        else if (da <= db) { out[0] = a; out[1] = a; }
        else { out[0] = b - len; out[1] = b; }
    }
}
