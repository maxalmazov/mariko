package com.example.autosubs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Находит слова одного текста в другом, чтобы метки оставались на своих словах. Правила общие с iOS
 * (docs/keywords-and-zoom.md там), общие примеры — tests/jvm/cases/keywords.json.
 */
final class WordMatching {
    private WordMatching() {}

    private static boolean sign(int c) {
        int t = Character.getType(c);
        return Character.isLetter(c) || t == Character.DECIMAL_DIGIT_NUMBER || t == Character.LETTER_NUMBER || t == Character.OTHER_NUMBER;
    }

    /** Слово без регистра, знаков вокруг и разницы между «е» и «ё». */
    static String key(String word) {
        String s = word.toLowerCase(Locale.ROOT).replace('ё', 'е');
        int a = 0, b = s.length();
        while (a < b && !sign(s.codePointAt(a))) a += Character.charCount(s.codePointAt(a));
        while (b > a && !sign(s.codePointBefore(b))) b -= Character.charCount(s.codePointBefore(b));
        return s.substring(a, b);
    }

    private static String[] keys(String[] words) {
        String[] k = new String[words.length];
        for (int i = 0; i < k.length; i++) {
            k[i] = key(words[i]);
            if (k[i].isEmpty()) k[i] = words[i];
        }
        return k;
    }

    /**
     * Для каждого слова old — его номер в now или −1. Сначала по порядку находятся одинаковые слова; между ними слово,
     * в котором поменялось не больше половины букв, — это то же слово с исправлением.
     */
    static int[] indices(String[] old, String[] now) {
        String[] a = keys(old), b = keys(now);
        int[][] common = new int[a.length + 1][b.length + 1];   // сколько одинаковых по порядку, начиная с i и j
        for (int i = a.length - 1; i >= 0; i--)
            for (int j = b.length - 1; j >= 0; j--)
                common[i][j] = a[i].equals(b[j]) ? common[i + 1][j + 1] + 1 : Math.max(common[i + 1][j], common[i][j + 1]);
        int[] out = new int[a.length];
        java.util.Arrays.fill(out, -1);
        List<Integer> lost = new ArrayList<>(), added = new ArrayList<>();
        int i = 0, j = 0;
        while (i < a.length || j < b.length) {
            if (i < a.length && j < b.length && a[i].equals(b[j])) {
                corrected(a, b, lost, added, out);
                out[i++] = j++;
            } else if (j >= b.length || (i < a.length && common[i + 1][j] >= common[i][j + 1])) lost.add(i++);
            else added.add(j++);
        }
        corrected(a, b, lost, added, out);
        return out;
    }

    private static void corrected(String[] a, String[] b, List<Integer> lost, List<Integer> added, int[] out) {
        int from = 0;
        for (int x : lost) {
            int best = -1, bestD = 0;
            for (int p = from; p < added.size(); p++) {
                String y = b[added.get(p)];
                int d = distance(a[x], y);
                if (d * 2 <= Math.max(a[x].length(), y.length()) && (best < 0 || d < bestD)) {
                    best = p;
                    bestD = d;
                }
            }
            if (best >= 0) {
                out[x] = added.get(best);
                from = best + 1;
            }
        }
        lost.clear();
        added.clear();
    }

    /** Сколько букв вставить, убрать или заменить, чтобы из x вышло y. */
    static int distance(String x, String y) {
        int[] prev = new int[y.length() + 1];
        for (int j = 0; j < prev.length; j++) prev[j] = j;
        for (int i = 0; i < x.length(); i++) {
            int[] row = new int[prev.length];
            row[0] = i + 1;
            for (int j = 0; j < y.length(); j++)
                row[j + 1] = Math.min(Math.min(prev[j + 1], row[j]) + 1, prev[j] + (x.charAt(i) == y.charAt(j) ? 0 : 1));
            prev = row;
        }
        return prev[y.length()];
    }

    /** Насколько могут разойтись времена одного слова в двух распознаваниях одного звука. */
    private static final long SAME_WORD_US = 2_000_000L;

    /** Новые распознанные строки получают метки старых: то же слово примерно в то же время. Меняет и возвращает now. */
    static List<Cue> keepMarks(List<Cue> old, List<Cue> now) {
        Map<String, List<long[]>> places = null;   // слово → {строка, номер слова, начало}
        for (Cue o : old) {
            if (o.marks().isEmpty()) continue;
            if (places == null) {
                places = new HashMap<>();
                for (int n = 0; n < now.size(); n++) {
                    String[] w = Cue.words(now.get(n).text);
                    long[] st = now.get(n).wordStarts();
                    for (int k = 0; k < w.length; k++) places.computeIfAbsent(key(w[k]), x -> new ArrayList<>()).add(new long[]{n, k, st[k]});
                }
            }
            String[] w = Cue.words(o.text);
            long[] st = o.wordStarts();
            for (WordMark m : o.marks()) {
                if (m.word >= w.length) continue;
                long[] best = null;
                for (long[] p : places.getOrDefault(key(w[m.word]), new ArrayList<>())) {
                    long d = Math.abs(p[2] - st[m.word]);
                    if (d <= SAME_WORD_US && now.get((int) p[0]).mark((int) p[1]) == null && (best == null || d < Math.abs(best[2] - st[m.word]))) best = p;
                }
                if (best != null) now.get((int) best[0]).setMark(m.at((int) best[1]));
            }
        }
        return now;
    }
}
