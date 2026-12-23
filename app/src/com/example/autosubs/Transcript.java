package com.example.autosubs;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Весь текст ролика словами и длинными паузами, по порядку частей. Чистая логика — проверяется тестом. */
final class Transcript {
    /** Такая пауза между словами показывается отдельной кнопкой. */
    static final long PAUSE_US = 700_000L;
    /** Самый короткий кусок на одно слово. */
    private static final long MIN_US = 160_000L;

    static final class Token {
        Clip clip;
        /** Номер части и её начало на таймлайне. */
        int part;
        long offUs;
        /** Строка субтитров; у паузы — строка, перед которой она стоит. */
        Cue cue;
        /** Номер слова в строке, −1 — пауза. */
        int word;
        /** Время внутри части. */
        long a, b;
        String text;
        boolean filler;

        boolean pause() { return word < 0; }
    }

    final List<Token> tokens = new ArrayList<>();
    /** Строки: номера слов [от, до). */
    final List<int[]> lines = new ArrayList<>();

    Transcript(List<Clip> clips) {
        long off = 0;
        for (int p = 0; p < clips.size(); p++) {
            Clip c = clips.get(p);
            Map<Cue, boolean[]> weak = new IdentityHashMap<>();
            for (SmartCut.Hit h : SmartCut.findFillers(c.cues, new java.util.HashSet<>(java.util.Arrays.asList(SmartCut.FILLERS)))) {
                boolean[] f = weak.computeIfAbsent(h.cue, k -> new boolean[Cue.words(k.text).length]);
                java.util.Arrays.fill(f, h.wordIdx, h.wordIdx + h.take, true);
            }
            long said = -1;   // где кончилось прошлое слово
            for (Cue q : c.cues) {
                String[] w = Cue.words(q.text);
                long[] st = q.wordStarts();
                if (w.length == 0 || st.length != w.length || q.startUs >= c.durationUs) continue;
                int from = tokens.size();
                boolean[] f = weak.get(q);
                for (int k = 0; k < w.length; k++) {
                    if (said >= 0 && st[k] - said >= PAUSE_US) {
                        // пауза начинается там, где кончилось слово, а не со следующего
                        Token prev = tokens.get(tokens.size() - 1);
                        prev.b = Math.min(prev.b, said);
                        Token t = add(c, p, off, q, -1, said, st[k]);
                        t.text = String.format(java.util.Locale.ROOT, "%.1f с", (st[k] - said) / 1e6).replace('.', ',');
                    }
                    long next = k + 1 < w.length ? st[k + 1] : q.endUs, end = Math.min(next, st[k] + SmartCut.wordLenUs(w[k]));
                    said = Math.max(end, st[k] + MIN_US);
                    // слово звучит до следующего, последнее — до конца строки, но не дольше оценки
                    Token t = add(c, p, off, q, k, st[k], Math.max(k + 1 < w.length ? next : Math.min(q.endUs, end + 250_000L), st[k] + MIN_US));
                    t.text = w[k];
                    t.filler = f != null && f[k];
                }
                lines.add(new int[]{from, tokens.size()});
            }
            off += c.durationUs;
        }
    }

    private Token add(Clip c, int part, long off, Cue q, int word, long a, long b) {
        Token t = new Token();
        t.clip = c; t.part = part; t.offUs = off; t.cue = q; t.word = word; t.a = a; t.b = b;
        tokens.add(t);
        return t;
    }

    /** Всё от одного слова до другого, в том числе через границы частей. */
    static void range(boolean[] sel, int x, int y) { java.util.Arrays.fill(sel, Math.min(x, y), Math.max(x, y) + 1, true); }

    /** Выделенное кусками: подряд идущие слова одной части. */
    List<List<Token>> runs(boolean[] sel) {
        List<List<Token>> out = new ArrayList<>();
        int last = -2;
        for (int i = 0; i < sel.length; i++) {
            if (!sel[i]) continue;
            Token t = tokens.get(i);
            // не склеиваем через большую дыру: в ней может быть смех или музыка, о которых текст молчит
            if (last == i - 1 && tokens.get(last).clip == t.clip && t.a - tokens.get(last).b < PAUSE_US) out.get(out.size() - 1).add(t);
            else {
                List<Token> l = new ArrayList<>();
                l.add(t);
                out.add(l);
            }
            last = i;
        }
        return out;
    }

    /** Те же куски временем ролика — для прослушивания. */
    List<long[]> times(boolean[] sel) {
        List<long[]> out = new ArrayList<>();
        for (List<Token> r : runs(sel)) {
            Token f = r.get(0), l = r.get(r.size() - 1);
            out.add(new long[]{f.offUs + f.a, f.offUs + Math.min(f.clip.durationUs, l.b)});
        }
        return out;
    }
}
