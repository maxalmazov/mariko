package com.example.autosubs;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Что вырезать: паузы, слова-паразиты или выделенные слова. Каждый кусок включается отдельно, проект меняет
 * только apply. Из субтитров уходят лишь слова включённых кусков. Чистая логика — проверяется тестом.
 */
final class CutPlan {
    enum Kind { PAUSES, FILLERS, WORDS }

    /** Самый короткий вырез: меньше не слышно, а стык остаётся. */
    static final long MIN_US = 150_000L;
    /** Сколько тишины оставить с каждой стороны, чтобы речь не звучала обрубленно. */
    private static final long KEEP_US = 150_000L;

    static final class Item {
        final Clip clip;
        /** Время внутри части. */
        final long a, b;
        /** Начало на таймлайне. */
        final long atUs;
        /** Слова, которые уйдут из звука. */
        String words = "";
        /** Слова, которые уйдут из текста: строка и номер слова. */
        final List<Object[]> drop = new ArrayList<>();
        boolean on = true;

        Item(Clip clip, long off, long a, long b) { this.clip = clip; this.a = a; this.b = b; atUs = off + a; }

        long lenUs() { return b - a; }

        void word(Cue q, int k, String text) {
            drop.add(new Object[]{q, k});
            words += (words.isEmpty() ? "" : " ") + text;
        }
    }

    final Kind kind;
    final List<Item> items = new ArrayList<>();

    CutPlan(Kind kind) { this.kind = kind; }

    // ---------------------------------------------------------------- поиск
    /**
     * Паузы не короче minUs. sound — уровни исходного звука частей (SoundLevels), поэтому порог меняется мгновенно.
     * was — прошлый список: выключенное в нём остаётся выключенным.
     */
    static CutPlan pauses(List<Clip> clips, Map<Clip, float[]> sound, long minUs, CutPlan was) {
        CutPlan p = new CutPlan(Kind.PAUSES);
        long off = 0;
        for (Clip c : clips) {
            float[] db = sound.get(c);
            if (db != null) pauses(p, c, off, db, minUs);
            off += c.durationUs;
        }
        for (Item i : p.items) i.words = spoken(i.clip, i.a, i.b);
        if (was != null) for (Item o : was.items) if (!o.on) for (Item i : p.items) if (i.clip == o.clip && i.a < o.b && o.a < i.b) i.on = false;
        return p;
    }

    /** Длина паузы — как она слышна в ролике: с учётом скорости, постоянной или по кривой. */
    private static void pauses(CutPlan p, Clip c, long off, float[] db, long minUs) {
        TimeMap m = c.map();
        long span = c.srcSpanUs();
        if (!m.curved()) {
            for (SmartCut.Range r : SmartCut.findPauses(db, span, Math.round(minUs * (double) c.speed), Math.round(KEEP_US * (double) c.speed)))
                p.add(c, off, Math.round(r.a / (double) c.speed), Math.round(r.b / (double) c.speed));
            return;
        }
        long min = Math.round(minUs * m.slowest(c.srcStartUs, c.srcStartUs + span));
        for (SmartCut.Range r : SmartCut.findPauses(db, span, min, 0)) {
            long a = m.local(c.srcStartUs + r.a), b = m.local(c.srcStartUs + r.b);
            if (b - a < minUs) continue;
            p.add(c, off, r.a == 0 ? 0 : a + KEEP_US, r.b >= span ? c.durationUs : b - KEEP_US);
        }
    }

    static CutPlan fillers(List<Clip> clips, Set<String> enabled) {
        CutPlan p = new CutPlan(Kind.FILLERS);
        long off = 0;
        for (Clip c : clips) {
            for (SmartCut.Hit h : SmartCut.findFillers(c.cues, enabled)) {
                long a = Math.max(0, h.startUs + 30_000), b = Math.min(c.durationUs, h.endUs - 30_000);
                Item last = p.items.isEmpty() ? null : p.items.get(p.items.size() - 1);
                Item i;
                if (last != null && last.clip == c && a <= last.b) {   // соседние паразиты режутся одним куском
                    i = new Item(c, off, last.a, Math.max(b, last.b));
                    i.words = last.words;
                    i.drop.addAll(last.drop);
                    p.items.set(p.items.size() - 1, i);
                } else {
                    i = p.add(c, off, a, b);
                    if (i == null) continue;   // слишком коротко, чтобы вырезать: слово остаётся и в тексте
                }
                String[] w = Cue.words(h.cue.text);
                for (int k = h.wordIdx; k < h.wordIdx + h.take; k++) i.word(h.cue, k, w[k]);
            }
            off += c.durationUs;
        }
        return p;
    }

    /** Выделенное в тексте: соседние слова и паузы — один кусок. */
    static CutPlan words(Transcript t, boolean[] sel) {
        CutPlan p = new CutPlan(Kind.WORDS);
        for (List<Transcript.Token> run : t.runs(sel)) {
            Transcript.Token f = run.get(0), l = run.get(run.size() - 1);
            Item i = p.add(f.clip, f.offUs, f.a, Math.min(f.clip.durationUs, Math.max(l.b, f.a + MIN_US + 10_000)));
            if (i != null) for (Transcript.Token x : run) if (!x.pause()) i.word(x.cue, x.word, x.text);
        }
        return p;
    }

    private Item add(Clip c, long off, long a, long b) {
        a = Math.max(0, a);
        b = Math.min(c.durationUs, b);
        if (b - a < MIN_US) return null;
        Item i = new Item(c, off, a, b);
        items.add(i);
        return i;
    }

    /** Слова, которые звучат в отрезке части. */
    private static String spoken(Clip c, long a, long b) {
        StringBuilder s = new StringBuilder();
        for (Cue q : c.cues) {
            if (q.startUs >= b || q.endUs <= a) continue;
            String[] w = Cue.words(q.text);
            long[] st = q.wordStarts();
            for (int k = 0; k < w.length; k++) if (st[k] >= a && st[k] < b) s.append(s.length() > 0 ? " " : "").append(w[k]);
        }
        return s.toString();
    }

    // ---------------------------------------------------------------- итог
    int chosen() { int n = 0; for (Item i : items) if (i.on) n++; return n; }

    long savedUs() { long s = 0; for (Item i : items) if (i.on) s += i.lenUs(); return s; }

    void all(boolean on) { for (Item i : items) i.on = on; }

    // ---------------------------------------------------------------- вырезание
    /**
     * Вырезает включённое и подтягивает дорожки, наложения, стикеры и точки громкости. Шаг отмены запоминает вызывающий.
     * @return сколько кусков вырезано
     */
    int apply(List<Clip> clips, List<AudioItem> audios, List<Sticker> stickers, AudioItem videoSound) {
        Map<Clip, List<Item>> by = new IdentityHashMap<>();
        for (Item i : items) if (i.on) by.computeIfAbsent(i.clip, k -> new ArrayList<>()).add(i);
        int pieces = 0;
        for (Clip c : new ArrayList<>(clips)) {
            List<Item> l = by.get(c);
            if (l != null) dropWords(c, l);
        }
        List<Clip> was = new ArrayList<>(clips);
        for (int n = was.size() - 1; n >= 0; n--) {   // с конца: начала ранних частей не съезжают
            Clip c = was.get(n);
            List<Item> l = by.get(c);
            if (l == null) continue;
            List<SmartCut.Range> rs = new ArrayList<>();
            for (Item i : l) rs.add(new SmartCut.Range(i.a, i.b));
            SmartCut.prepareCues(c.cues, rs);
            long off = 0;
            for (Clip k : clips) { if (k == c) break; off += k.durationUs; }
            for (int r = rs.size() - 1; r >= 0; r--) {
                long a = rs.get(r).a, b = Math.min(c.durationUs, rs.get(r).b);
                Clip tail = null;
                if (b < c.durationUs - 40_000L) clips.add(clips.indexOf(c) + 1, tail = c.splitAt(b));
                else b = c.durationUs;
                pieces++;
                if (a > 40_000L) {
                    c.splitAt(a);   // вырезанная половина никуда не добавляется
                } else {
                    if (tail != null) {   // переход стоял перед началом части
                        tail.trans = c.trans;
                        tail.transUs = c.transUs;
                    }
                    a = 0;
                    clips.remove(c);
                }
                pull(audios, stickers, videoSound, off + a, b - a);
                if (a == 0) break;
            }
        }
        return pieces;
    }

    private static void dropWords(Clip c, List<Item> l) {
        Map<Cue, java.util.TreeSet<Integer>> idx = new IdentityHashMap<>();
        for (Item i : l) for (Object[] d : i.drop) idx.computeIfAbsent((Cue) d[0], k -> new java.util.TreeSet<>()).add((Integer) d[1]);
        for (Map.Entry<Cue, java.util.TreeSet<Integer>> e : idx.entrySet())
            for (int k : e.getValue().descendingSet()) SmartCut.removeWord(e.getKey(), k, 1);   // с конца: номера не съезжают
        for (int i = c.cues.size() - 1; i >= 0; i--) if (c.cues.get(i).text.trim().isEmpty()) c.cues.remove(i);
    }

    /** После выреза [g, g + len) всё, что позже, подтягивается к началу. */
    private static void pull(List<AudioItem> audios, List<Sticker> stickers, AudioItem videoSound, long g, long len) {
        for (AudioItem a : audios) a.startUs = shift(a.startUs, g, len);
        for (int i = stickers.size() - 1; i >= 0; i--) {
            Sticker s = stickers.get(i);
            s.startUs = shift(s.startUs, g, len);
            s.endUs = shift(s.endUs, g, len);
            if (s.endUs - s.startUs < 100_000L) stickers.remove(i);
        }
        if (videoSound == null || !videoSound.hasKeys()) return;
        long[] t = videoSound.kfT;
        int[] v = videoSound.kfV;
        videoSound.kfT = new long[0];
        videoSound.kfV = new int[0];
        for (int i = 0; i < t.length; i++) videoSound.setKey(shift(t[i], g, len), v[i], 0);
    }

    private static long shift(long t, long g, long len) { return t >= g + len ? t - len : Math.min(t, g); }
}
