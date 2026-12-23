package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;

/** Строка субтитров. Времена — внутри клипа. Если известны времена слов, их можно подсвечивать по ходу речи. */
public class Cue {
    public long startUs, endUs;
    public String text;
    /** Начало каждого слова, мкс (может быть null — тогда время слов оценивается по длине). */
    public long[] wordStartUs;

    public Cue(long startUs, long endUs, String text) {
        this.startUs = startUs;
        this.endUs = endUs;
        this.text = text;
    }

    public Cue copy() {
        Cue c = new Cue(startUs, endUs, text);
        c.wordStartUs = wordStartUs == null ? null : wordStartUs.clone();
        return c;
    }

    static boolean same(List<Cue> x, List<Cue> y) {
        if (x.size() != y.size()) return false;
        for (int i = 0; i < x.size(); i++) {
            Cue a = x.get(i), b = y.get(i);
            if (a.startUs != b.startUs || a.endUs != b.endUs || !a.text.equals(b.text) || !java.util.Arrays.equals(a.wordStartUs, b.wordStartUs)) return false;
        }
        return true;
    }

    /** Копия, сдвинутая по времени на d. */
    public Cue copyShifted(long d) {
        Cue c = copy();
        c.shift(d);
        return c;
    }

    public void shift(long d) {
        startUs += d;
        endUs += d;
        if (wordStartUs != null) for (int i = 0; i < wordStartUs.length; i++) wordStartUs[i] += d;
    }

    /** Метки слов не выходят за границы строки. */
    void clampWords() {
        if (wordStartUs != null) for (int i = 0; i < wordStartUs.length; i++) wordStartUs[i] = Math.max(startUs, Math.min(endUs - 1, wordStartUs[i]));
    }

    /** Слова не могут начинаться раньше t (нужно, когда начало строки сдвинуто). */
    public void shiftWordsAtLeast(long t) {
        if (wordStartUs != null) for (int i = 0; i < wordStartUs.length; i++) wordStartUs[i] = Math.max(wordStartUs[i], t);
    }

    public static String[] words(String text) {
        String t = text == null ? "" : text.trim();
        return t.isEmpty() ? new String[0] : t.split("\\s+");
    }

    /** Начала слов: настоящие, если число слов совпало с записанным, иначе поровну по длине слов. */
    public long[] wordStarts() {
        String[] w = words(text);
        if (w.length == 0) return new long[0];
        if (wordStartUs != null && wordStartUs.length == w.length) return wordStartUs;
        long[] r = new long[w.length];
        int total = 0;
        for (String s : w) total += Math.max(1, s.length());
        long span = Math.max(1, endUs - startUs);
        int cum = 0;
        for (int i = 0; i < w.length; i++) {
            r[i] = startUs + span * cum / total;
            cum += Math.max(1, w[i].length());
        }
        return r;
    }

    /** Номер слова, которое звучит в момент localUs (до первого слова — первое); -1, если слов нет. */
    public int activeWord(long localUs) {
        long[] ws = wordStarts();
        if (ws.length == 0) return -1;
        int idx = 0;
        for (int i = 0; i < ws.length; i++) if (ws[i] <= localUs) idx = i;
        return idx;
    }

    /** Присоединяет следующую строку: одна строка на оба времени. Метки слов остаются, если они точные у обеих. */
    public void mergeWith(Cue next) {
        int a = words(text).length, b = words(next.text).length;
        long[] ws = null;
        if (wordStartUs != null && next.wordStartUs != null && wordStartUs.length == a && next.wordStartUs.length == b) {
            ws = java.util.Arrays.copyOf(wordStartUs, a + b);
            System.arraycopy(next.wordStartUs, 0, ws, a, b);
        }
        String x = text.trim(), y = next.text.trim();
        text = x.isEmpty() ? y : y.isEmpty() ? x : x + " " + y;
        startUs = Math.min(startUs, next.startUs);
        endUs = Math.max(endUs, next.endUs);
        wordStartUs = ws;
    }

    /** Следующая по времени строка того же списка или null. */
    static Cue nextOf(List<Cue> list, Cue q) {
        Cue r = null;
        for (Cue c : list) if (c != q && c.startUs >= q.startUs && (r == null || c.startUs < r.startUs)) r = c;
        return r;
    }

    /** Делит строку после k-го слова: этот объект остаётся первой частью (до момента at), возвращается вторая. */
    public Cue splitAfterWord(int k, long at) {
        String[] w = words(text);
        long[] ws = wordStarts();
        StringBuilder a = new StringBuilder(), b = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            StringBuilder t = i < k ? a : b;
            if (t.length() > 0) t.append(' ');
            t.append(w[i]);
        }
        Cue tail = new Cue(at, endUs, b.toString());
        if (ws.length == w.length) {
            tail.wordStartUs = java.util.Arrays.copyOfRange(ws, k, ws.length);
            wordStartUs = java.util.Arrays.copyOfRange(ws, 0, k);
        } else {
            wordStartUs = null;
        }
        text = a.toString();
        endUs = at;
        return tail;
    }
}
