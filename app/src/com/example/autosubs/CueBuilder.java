package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Сборка строк субтитров из слов с таймингами. Без зависимостей от Android. */
public final class CueBuilder {
    public static class Word {
        public String w;
        public double s, e;

        public Word(String w, double s, double e) {
            this.w = w;
            this.s = s;
            this.e = e;
        }
    }

    public static List<Cue> build(List<Word> words, int maxChars, double maxDur, double maxGap) {
        List<Cue> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        List<Long> starts = new ArrayList<>();
        double cs = 0, ce = 0;
        boolean open = false;
        for (Word w : words) {
            if (w.w == null || w.w.isEmpty()) continue;
            if (open) {
                boolean split = sb.length() + 1 + w.w.length() > maxChars
                        || (w.e - cs) > maxDur || (w.s - ce) > maxGap;
                if (split) {
                    out.add(make(cs, ce, sb, starts));
                    open = false;
                }
            }
            if (!open) {
                cs = w.s;
                sb.setLength(0);
                starts.clear();
                open = true;
            } else {
                sb.append(' ');
            }
            sb.append(w.w);
            starts.add(us(w.s));
            ce = w.e;
        }
        if (open) out.add(make(cs, ce, sb, starts));

        for (int i = 0; i < out.size(); i++) {
            Cue c = out.get(i);
            long end = Math.max(c.endUs + 250000L, c.startUs + 700000L);
            if (i + 1 < out.size()) end = Math.min(end, out.get(i + 1).startUs);
            if (end <= c.startUs) end = c.startUs + 300000L;
            c.endUs = end;
        }
        return out;
    }

    private static Cue make(double cs, double ce, StringBuilder sb, List<Long> starts) {
        Cue c = new Cue(us(cs), us(ce), cap(sb.toString()));
        c.wordStartUs = new long[starts.size()];
        for (int i = 0; i < c.wordStartUs.length; i++) c.wordStartUs[i] = starts.get(i);
        return c;
    }

    private static long us(double sec) {
        return Math.round(sec * 1000000.0);
    }

    private static String cap(String s) {
        if (s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    public static String srtTime(long us) {
        long ms = Math.max(0, us) / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d",
                ms / 3600000, (ms / 60000) % 60, (ms / 1000) % 60, ms % 1000);
    }

    public static String toSrt(List<Cue> cues) {
        StringBuilder sb = new StringBuilder();
        int i = 1;
        for (Cue c : cues) {
            sb.append(i++).append('\n')
                    .append(srtTime(c.startUs)).append(" --> ").append(srtTime(c.endUs)).append('\n')
                    .append(c.text).append("\n\n");
        }
        return sb.toString();
    }
}
