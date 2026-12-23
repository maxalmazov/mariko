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
    /** Все запинки (э-э, м-м, а-а, ну-у…) собираются под одним названием. */
    public static final String HESITATION = "э-э / м-м / а-а (запинки)";

    /** Почти всегда паразиты: по умолчанию включены. */
    public static final String[] FILLERS = {HESITATION,
            "типа", "тип", "короче", "короче говоря", "как бы", "как бы так", "в общем", "в общем-то", "вообщем", "так сказать",
            "это самое", "как его", "как ее", "ну типа", "ну короче", "ну вот", "ну как бы", "ну это",
            "собственно", "собственно говоря", "по сути", "по сути дела", "грубо говоря", "скажем так", "честно говоря",
            "в принципе", "вроде как", "как бы вот", "блин", "походу", "прикинь", "слышь", "ваще", "типо", "короч"};

    /** Часто нужны по смыслу: показываются, но по умолчанию выключены. */
    public static final String[] WEAK = {"ну", "вот", "это", "значит", "вообще", "на самом деле", "то есть", "получается",
            "просто", "реально", "буквально", "кстати", "слушай", "смотри", "понимаешь", "знаешь", "видишь", "ладно", "ага",
            "угу", "допустим", "так", "вроде", "в целом", "конкретно", "чисто", "щас", "как это", "как бы сказать", "что называется"};

    /** Все фразы для поиска. */
    public static java.util.Set<String> allFillers() {
        java.util.Set<String> s = new java.util.LinkedHashSet<>(java.util.Arrays.asList(FILLERS));
        s.addAll(java.util.Arrays.asList(WEAK));
        return s;
    }

    public static boolean isWeak(String name) {
        for (String w : WEAK) if (w.equals(name)) return true;
        return false;
    }

    /** «эээ», «э-э-э», «ммм», «хм», «а-а-а», «ну-у», «ыы»: звуки-запинки любой длины. */
    static boolean isHesitation(String w) {
        String t = w.replace("-", "");
        if (t.isEmpty()) return false;
        return t.matches("э+м*|м+|ы+|х+м+|г+м+|кх+м*|а{2,}м*|у{2,}|о{2,}|ну{2,}|э+х*|ам{2,}|мх+");
    }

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
        public final int take;      // сколько слов подряд занимает фраза
        public final String word;
        public final long startUs, endUs;
        Hit(Cue cue, int wordIdx, int take, String word, long s, long e) { this.cue = cue; this.wordIdx = wordIdx; this.take = take; this.word = word; this.startUs = s; this.endUs = e; }
    }

    private static String norm(String w) {
        String n = w.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[^\\p{L}\\-]", "");
        while (n.startsWith("-")) n = n.substring(1);
        while (n.endsWith("-")) n = n.substring(0, n.length() - 1);
        return n;
    }

    /** Ищет слова-паразиты в субтитрах клипа. Фразы из двух и трёх слов («как бы», «на самом деле») тоже. */
    public static List<Hit> findFillers(List<Cue> cues, java.util.Set<String> enabled) {
        List<Hit> hits = new ArrayList<>();
        for (Cue c : cues) {
            String[] w = Cue.words(c.text);
            long[] st = c.wordStarts();
            if (st.length != w.length) continue;
            for (int i = 0; i < w.length; i++) {
                String one = norm(w[i]);
                if (one.isEmpty()) continue;
                String two = i + 1 < w.length ? one + " " + norm(w[i + 1]) : null;
                String three = i + 2 < w.length ? two + " " + norm(w[i + 2]) : null;
                int take = 0;
                String name = null;
                // сначала самая длинная фраза: «ну как бы» раньше, чем «ну»
                if (three != null && enabled.contains(three)) { take = 3; name = three; }
                else if (two != null && enabled.contains(two)) { take = 2; name = two; }
                else if (isHesitation(one) && enabled.contains(HESITATION)) { take = 1; name = HESITATION; }
                else if (enabled.contains(one)) { take = 1; name = one; }
                if (take == 0) continue;
                long s = st[i];
                long nextStart = i + take < w.length ? st[i + take] : c.endUs;
                StringBuilder joined = new StringBuilder();
                for (int q = 0; q < take; q++) joined.append(w[i + q]);
                long e = Math.min(nextStart, s + wordLenUs(joined.toString()));
                hits.add(new Hit(c, i, take, name, s, e));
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

    /** Убирает найденные слова-паразиты из текста строк; опустевшие строки удаляет. */
    public static void removeFillers(List<Cue> cues, java.util.Set<String> enabled) {
        List<Hit> hits = findFillers(cues, enabled);
        for (int i = hits.size() - 1; i >= 0; i--) {   // с конца, чтобы номера слов не съезжали
            Hit h = hits.get(i);
            removeWord(h.cue, h.wordIdx, h.take);
        }
        for (int i = cues.size() - 1; i >= 0; i--) if (cues.get(i).text.trim().isEmpty()) cues.remove(i);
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
