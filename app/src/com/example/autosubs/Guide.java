package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;

/** Проигрывание по кускам: доиграл до конца куска — прыжок к следующему. Чистая логика — проверяется тестом. */
final class Guide {
    static final long AROUND_US = 1_500_000L;
    static final long GO = -1, STOP = -2;
    /** Экран обновляется раз в 33 мс: прыгаем чуть раньше, чтобы не зацепить вырезаемое. */
    private static final long EARLY_US = 16_000L;

    private final List<long[]> seg = new ArrayList<>();
    private int i;

    Guide(List<long[]> parts) {
        for (long[] p : parts) if (p[1] - p[0] > EARLY_US) seg.add(p.clone());
    }

    /** Как будет звучать после выреза [a, b): 1,5 с до него и сразу 1,5 с после. */
    static Guide cut(long a, long b, long total) {
        List<long[]> l = new ArrayList<>();
        l.add(new long[]{Math.max(0, a - AROUND_US), a});
        l.add(new long[]{b, Math.min(total, b + AROUND_US)});
        return new Guide(l);
    }

    boolean isEmpty() { return seg.isEmpty(); }

    long startUs() { return seg.get(0)[0]; }

    /** Линия в месте pos: GO — играть дальше, STOP — всё, иначе — куда прыгнуть. */
    long step(long pos) {
        if (i >= seg.size()) return STOP;
        if (pos < seg.get(i)[1] - EARLY_US) return GO;
        if (++i >= seg.size()) return STOP;
        // следующий кусок начинается там же: прыгать незачем
        return seg.get(i)[0] - pos >= 0 && seg.get(i)[0] - pos <= 2 * EARLY_US ? GO : seg.get(i)[0];
    }
}
