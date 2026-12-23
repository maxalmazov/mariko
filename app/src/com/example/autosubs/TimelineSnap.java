package com.example.autosubs;

/** Прилипание при перетаскивании на таймлайне. Чистая Java — проверяется тестом. */
final class TimelineSnap {
    private TimelineSnap() {}

    /** Растущий список целей без лишних объектов. */
    static final class Targets {
        long[] t = new long[64];
        int n;

        void add(long v) {
            if (n >= t.length) t = java.util.Arrays.copyOf(t, n * 2);
            t[n++] = v;
        }
    }

    /**
     * Края, к которым липнет перетаскиваемое. self — что двигают (его края не цели). playhead — линия или -1.
     * parts = false при обрезке части справа: всё, что после неё на основной дорожке, едет вместе с краем.
     */
    static void collect(Targets out, java.util.List<Clip> clips, java.util.List<AudioItem> audios, java.util.List<Sticker> stickers,
                        Object self, long playhead, boolean parts) {
        if (playhead >= 0) out.add(playhead);
        long off = 0;
        if (parts) out.add(0);
        for (Clip c : clips) {
            if (parts) for (Cue q : c.cues) if (q != self && q.startUs < c.durationUs) {
                out.add(off + q.startUs);
                out.add(off + Math.min(q.endUs, c.durationUs));
            }
            off += c.durationUs;
            if (parts) out.add(off);
        }
        for (AudioItem a : audios) {
            if (a == self) continue;
            out.add(a.startUs);
            out.add(parts || !a.loop ? a.endUs(off) : a.startUs + a.durUs);
            if (a.subs) for (Cue q : a.cues) if (q != self) { out.add(a.startUs + q.startUs); out.add(a.startUs + q.endUs); }
        }
        // окошки наложений — это те же дорожки, вторые края им не нужны
        for (Sticker s : stickers) if (s != self && !s.key.startsWith("o:")) { out.add(s.startUs); out.add(s.endUs); }
    }

    /** Субтитры самой части — цели при её обрезке; off — начало части на таймлайне. */
    static void collectOwn(Targets out, java.util.List<Cue> cues, long off) {
        for (Cue q : cues) { out.add(off + q.startUs); out.add(off + q.endUs); }
    }

    /** Ближайшая цель в пределах tolUs или -1. */
    static long nearest(long t, long[] targets, int n, long tolUs) {
        long best = -1, bd = tolUs + 1;
        for (int i = 0; i < n; i++) {
            long d = Math.abs(targets[i] - t);
            if (d < bd) { bd = d; best = targets[i]; }
        }
        return bd <= tolUs ? best : -1;
    }

    static long nearestOr(long t, Targets tg, long tolUs) {
        long x = nearest(t, tg.t, tg.n, tolUs);
        return x < 0 ? t : x;
    }

    /** Допустимый сдвиг начала части: в пределах файла и не короче 0,3 с. */
    static long trimClipStart(Clip c, long d) {
        if (c.photo) return Math.max(Math.min(0, c.durationUs - PhotoMotion.MAX_US), Math.min(Math.max(0, c.durationUs - PhotoMotion.MIN_US), d));
        return Math.max(-Math.round(c.srcStartUs / (double) c.speed), Math.min(Math.max(0, c.durationUs - TrackTrim.MIN_US), d));
    }

    /** Допустимая длина части при обрезке справа. */
    static long trimClipEnd(Clip c, long dur) {
        if (c.photo) return Math.max(PhotoMotion.MIN_US, Math.min(dur, PhotoMotion.MAX_US));
        return Math.max(TrackTrim.MIN_US, Math.min(dur, Math.round((c.srcDurUs - c.srcStartUs) / (double) c.speed)));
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
