package com.example.autosubs;

import java.util.Arrays;

/** Место в ряду измерений по времени файла. */
final class Track {
    private Track() { }

    /** Номер последнего измерения не позже us (0, если раньше всех). */
    static int before(long[] t, double us) {
        int i = Arrays.binarySearch(t, (long) Math.floor(us));
        return i >= 0 ? i : Math.max(0, -i - 2);
    }

    /** Доля пути от измерения i к следующему; за краями — 0: держится крайнее значение. */
    static double part(long[] t, int i, double us) {
        if (i + 1 >= t.length || us <= t[i]) return 0;
        return Math.min(1, (us - t[i]) / Math.max(1, t[i + 1] - t[i]));
    }
}
