package com.example.autosubs;

import java.io.DataInputStream;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Умный монтаж: поиск пауз по звуку и слов-паразитов по субтитрам. Без зависимостей от Android. */
public final class SmartCut {
    private SmartCut() {}

    /** Слова, которые чаще всего мешают. Список короткий и осторожный: «ну», «вот» и «значит» в него не входят, они бывают нужными. */
    public static final String[] FILLERS = {"э", "эм", "ээ", "эээ", "мм", "ммм", "эмм", "типа", "короче", "как бы", "в общем-то", "так сказать"};

    /** Диапазон внутри клипа, мкс. */
    public static final class Range {
        public final long a, b;
        public Range(long a, long b) { this.a = a; this.b = b; }
        @Override public String toString() { return a + ".." + b; }
    }

    /**
     * Ищет паузы в PCM (44.1 кГц стерео s16le) по громкости.
     * @param minPauseUs минимальная длина паузы
     * @param keepUs     сколько тишины оставить с каждой стороны, чтобы речь не звучала обрубленно
     */
    public static List<Range> findPauses(File pcm, long frames, long minPauseUs, long keepUs) throws IOException {
        List<Range> out = new ArrayList<>();
        if (pcm == null || !pcm.exists() || frames <= 0) return out;
        final int win = 882;   // 20 мс
        int n = (int) Math.min(frames / win, 1_000_000);
        if (n < 5) return out;
        float[] db = new float[n];
        byte[] buf = new byte[win * 4];
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(pcm), 1 << 16))) {
            for (int i = 0; i < n; i++) {
                try {
                    in.readFully(buf);
                } catch (java.io.EOFException e) {
                    n = i;
                    break;
                }
                double sum = 0;
                for (int k = 0; k < win; k++) {
                    int o = k * 4;
                    int l = (short) ((buf[o] & 0xFF) | (buf[o + 1] << 8));
                    int r = (short) ((buf[o + 2] & 0xFF) | (buf[o + 3] << 8));
                    double m = (l + r) * 0.5 / 32768.0;
                    sum += m * m;
                }
                db[i] = (float) (10 * Math.log10(sum / win + 1e-10));
            }
        }
        if (n < 5) return out;
        float[] sorted = Arrays.copyOf(db, n);
        Arrays.sort(sorted);
        float floor = sorted[(int) (n * 0.15)], loud = sorted[(int) (n * 0.90)];
        if (loud - floor < 8f) return out;   // звук ровный: ни пауз, ни речи не различить
        float thr = Math.min(loud - 22f, Math.max(floor + 8f, -50f));
        long winUs = 20000L;
        int minRun = (int) (minPauseUs / winUs);
        int i = 0;
        while (i < n) {
            if (db[i] >= thr) { i++; continue; }
            int j = i;
            while (j < n && db[j] < thr) j++;
            if (j - i >= minRun) {
                long a = i * winUs + keepUs, b = j * winUs - keepUs;
                if (i == 0) a = 0;                   // тишина в самом начале
                if (j >= n) b = frames * 1000000L / 44100L;
                if (b - a >= 150000L) out.add(new Range(a, b));
            }
            i = j;
        }
        return out;
    }

    /** Оценка длительности слова, мкс: речь идёт примерно 12–14 знаков в секунду. */
    static long wordLenUs(String w) {
        return 120000L + 75000L * Math.max(1, w.length());
    }

    /** Одно найденное слово-паразит. */
    public static final class Hit {
        public final Cue cue;
        public final int wordIdx;
        public final String word;
        public final long startUs, endUs;
        Hit(Cue cue, int wordIdx, String word, long s, long e) { this.cue = cue; this.wordIdx = wordIdx; this.word = word; this.startUs = s; this.endUs = e; }
    }

    private static String norm(String w) {
        return w.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\-]", "");
    }

    /** Ищет слова-паразиты в субтитрах клипа. Двухсловные («как бы») тоже. */
    public static List<Hit> findFillers(List<Cue> cues, java.util.Set<String> enabled) {
        List<Hit> hits = new ArrayList<>();
        for (Cue c : cues) {
            String[] w = Cue.words(c.text);
            long[] st = c.wordStarts();
            if (st.length != w.length) continue;
            for (int i = 0; i < w.length; i++) {
                String one = norm(w[i]);
                String two = i + 1 < w.length ? one + " " + norm(w[i + 1]) : null;
                int take = 0;
                String name = null;
                if (two != null && enabled.contains(two)) { take = 2; name = two; }
                else if (enabled.contains(one)) { take = 1; name = one; }
                if (take == 0) continue;
                long s = st[i];
                long nextStart = i + take < w.length ? st[i + take] : c.endUs;
                long e = Math.min(nextStart, s + wordLenUs(take == 2 ? w[i] + w[i + 1] : w[i]));
                hits.add(new Hit(c, i, name, s, e));
                i += take - 1;
            }
        }
        return hits;
    }

    /** Убирает слово из текста строки и из её меток времён. Пустую строку убирает целиком (возвращает true). */
    public static boolean removeWord(Cue c, int idx, int take) {
        String[] w = Cue.words(c.text);
        long[] st = c.wordStarts();
        if (st.length != w.length) return false;
        StringBuilder sb = new StringBuilder();
        long[] ns = new long[Math.max(0, w.length - take)];
        int k = 0;
        for (int i = 0; i < w.length; i++) {
            if (i >= idx && i < idx + take) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(w[i]);
            ns[k++] = st[i];
        }
        String t = sb.toString();
        if (!t.isEmpty()) t = Character.toUpperCase(t.charAt(0)) + t.substring(1);
        c.text = t;
        c.wordStartUs = ns;
        return t.isEmpty();
    }

    /** Склеивает пересекающиеся диапазоны и выкидывает слишком короткие. Результат отсортирован по возрастанию. */
    public static List<Range> normalize(List<Range> in, long minLenUs) {
        List<Range> r = new ArrayList<>(in);
        r.sort((x, y) -> Long.compare(x.a, y.a));
        List<Range> out = new ArrayList<>();
        for (Range x : r) {
            if (!out.isEmpty() && x.a <= out.get(out.size() - 1).b) {
                Range l = out.remove(out.size() - 1);
                out.add(new Range(l.a, Math.max(l.b, x.b)));
            } else {
                out.add(x);
            }
        }
        List<Range> res = new ArrayList<>();
        for (Range x : out) if (x.b - x.a >= minLenUs) res.add(x);
        return res;
    }

    /**
     * Готовит субтитры к вырезанию диапазонов (по возрастанию, без пересечений): строки, которые лежат поперёк выреза,
     * делятся по словам, чтобы текст не повторялся с обеих сторон.
     */
    public static void prepareCues(List<Cue> cues, List<Range> ranges) {
        for (Range r : ranges) {
            long mid = (r.a + r.b) / 2;
            for (int i = 0; i < cues.size(); i++) {
                Cue q = cues.get(i);
                if (!(q.startUs < r.b && q.endUs > r.a)) continue;
                String[] w = Cue.words(q.text);
                long[] st = q.wordStarts();
                if (w.length == 0 || st.length != w.length) continue;
                int k = 0;
                while (k < w.length && st[k] < mid) k++;
                if (k == 0) {
                    q.startUs = Math.max(q.startUs, r.b);
                    q.shiftWordsAtLeast(r.b);
                } else if (k >= w.length) {
                    q.endUs = Math.min(q.endUs, r.a);
                } else {
                    Cue tail = q.splitAfterWord(k, r.a);
                    tail.startUs = r.b;
                    cues.add(i + 1, tail);
                    i++;
                }
            }
        }
    }
}
