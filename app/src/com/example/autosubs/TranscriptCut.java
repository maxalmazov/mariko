package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;

/**
 * Монтаж по тексту: выделенные слова субтитров части превращаются в отрезки для вырезания,
 * а сами слова убираются из текста. Чистая логика без Android — проверяется тестом.
 */
public final class TranscriptCut {
    private TranscriptCut() { }

    /** Отрезки ближе этого склеиваются в один, чтобы не оставлять обрывков звука между словами. */
    public static final long JOIN_US = 250_000L;
    /** Самый короткий вырез на одно слово (вырезы короче 150 мс редактор не делает). */
    public static final long MIN_US = 160_000L;

    /**
     * Отрезки времени (внутри части) для выделенных слов. sel[i][k] — выделено ли слово k строки i.
     * Слово длится до начала следующего слова строки, а последнее — до конца строки, но не дольше оценки длины.
     */
    public static List<SmartCut.Range> ranges(List<Cue> cues, boolean[][] sel) {
        List<SmartCut.Range> out = new ArrayList<>();
        for (int i = 0; i < cues.size() && i < sel.length; i++) {
            Cue c = cues.get(i);
            String[] w = Cue.words(c.text);
            long[] st = c.wordStarts();
            if (st.length != w.length || sel[i] == null) continue;
            for (int k = 0; k < w.length && k < sel[i].length; k++) {
                if (!sel[i][k]) continue;
                long a = st[k];
                long b = k + 1 < w.length ? st[k + 1] : Math.min(c.endUs, a + SmartCut.wordLenUs(w[k]) + 250_000L);
                b = Math.max(b, a + MIN_US);   // короче — вырез отбросится, а слово из текста уже уйдёт
                out.add(new SmartCut.Range(a, b));
            }
        }
        return join(out, JOIN_US);
    }

    /** Сортирует и склеивает отрезки, между которыми меньше gapUs. */
    public static List<SmartCut.Range> join(List<SmartCut.Range> in, long gapUs) {
        List<SmartCut.Range> r = new ArrayList<>(in);
        r.sort((x, y) -> Long.compare(x.a, y.a));
        List<SmartCut.Range> out = new ArrayList<>();
        for (SmartCut.Range x : r) {
            if (!out.isEmpty() && x.a - out.get(out.size() - 1).b < gapUs) {
                SmartCut.Range l = out.remove(out.size() - 1);
                out.add(new SmartCut.Range(l.a, Math.max(l.b, x.b)));
            } else {
                out.add(x);
            }
        }
        return out;
    }

    /** Убирает выделенные слова из текста; пустые строки удаляются. Вызывать до вырезания отрезков. */
    public static void removeWords(List<Cue> cues, boolean[][] sel) {
        for (int i = Math.min(cues.size(), sel.length) - 1; i >= 0; i--) {
            if (sel[i] == null) continue;
            Cue c = cues.get(i);
            int n = Cue.words(c.text).length;
            for (int k = Math.min(n, sel[i].length) - 1; k >= 0; k--) if (sel[i][k]) SmartCut.removeWord(c, k, 1);
            if (c.text.trim().isEmpty()) cues.remove(i);
        }
    }

    public static int count(boolean[][] sel) {
        int n = 0;
        for (boolean[] r : sel) if (r != null) for (boolean b : r) if (b) n++;
        return n;
    }
}
