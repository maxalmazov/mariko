package com.example.autosubs;

/**
 * Какое место файла показывает кадр, который плеер только что отдал в просмотр. Главный поток отмечает, где плеер сейчас
 * и с какой скоростью идёт; поток рисования продолжает эту отметку до момента показа кадра.
 */
final class FrameClock {
    private static final class Mark {
        final long src, ns;
        final double rate;

        Mark(long src, long ns, double rate) {
            this.src = src;
            this.ns = ns;
            this.rate = rate;
        }
    }

    private volatile Mark m = new Mark(0, 0, 0);

    /** Когда плеер в последний раз прислал новый кадр; 0 — ещё ни разу. */
    volatile long seenNs;

    /** Видео стоит на этом месте. */
    void hold(long srcUs) { m = new Mark(srcUs, 0, 0); }

    void run(long srcUs, long nowNs, double rate) { m = new Mark(srcUs, nowNs, rate); }

    /** Пауза: место, до которого дошли. */
    void stop(long nowNs) { hold(at(nowNs, nowNs)); }

    /** shownNs — когда кадр показывают (отметка кадра); если она не похожа на часы телефона, берётся nowNs. */
    long at(long shownNs, long nowNs) {
        Mark k = m;
        if (k.rate == 0) return k.src;
        long ns = Math.abs(shownNs - nowNs) < 150_000_000L ? shownNs : nowNs;
        long d = Math.max(-200_000_000L, Math.min(1_000_000_000L, ns - k.ns));
        return k.src + Math.round(d / 1000.0 * k.rate);
    }
}
