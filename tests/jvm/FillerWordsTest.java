package com.example.autosubs;
import java.util.*;
public class FillerWordsTest {
    public static void main(String[] a) {
        String[] t = {"Ну эээ короче я, как бы, э-э-э пошёл", "Это самое ммм вот хм а-а-а", "А потом мы пошли домой", "ну-у типа ваще"};
        List<Cue> cues = new ArrayList<>();
        long s = 0;
        for (String x : t) {
            Cue q = new Cue(s, s + 3000000L, x);
            cues.add(q);
            s += 3000000L;
        }
        List<SmartCut.Hit> h = SmartCut.findFillers(cues, SmartCut.allFillers());
        for (SmartCut.Hit x : h) System.out.println(x.word + " @" + x.startUs);
        Set<String> found = new HashSet<>();
        for (SmartCut.Hit x : h) found.add(x.word);
        if (!found.contains(SmartCut.HESITATION) || !found.contains("короче") || !found.contains("как бы") || !found.contains("это самое") || !found.contains("типа") || !found.contains("ваще")) throw new RuntimeException("missing " + found);
        for (SmartCut.Hit x : h) if (x.cue == cues.get(2)) throw new RuntimeException("false positive in plain sentence: " + x.word);
        removal();
        System.out.println("FillerWordsTest ok: " + h.size());
    }

    /** Removes every filler from one line; null means the emptied line was dropped. */
    static void removed(String text, String expected) {
        String[] w = Cue.words(text);
        Cue c = new Cue(0, w.length * 500_000L, text);
        c.wordStartUs = new long[w.length];
        for (int i = 0; i < w.length; i++) c.wordStartUs[i] = i * 500_000L;
        List<Cue> cues = new ArrayList<>(Collections.singletonList(c));
        SmartCut.removeFillers(cues, SmartCut.allFillers());
        if (expected == null) {
            if (!cues.isEmpty()) throw new RuntimeException("line should be dropped: " + text + " -> " + cues.get(0).text);
            return;
        }
        if (cues.size() != 1 || !cues.get(0).text.equals(expected)) throw new RuntimeException(text + " -> " + (cues.isEmpty() ? "(dropped)" : cues.get(0).text));
        String[] left = Cue.words(expected);
        if (c.wordStartUs.length != left.length) throw new RuntimeException("marks " + c.wordStartUs.length + " for " + left.length + " words: " + text);
        // every remaining word keeps its own time
        int from = 0;
        for (int i = 0; i < left.length; i++) {
            while (!w[from].equalsIgnoreCase(left[i])) from++;
            if (c.wordStartUs[i] != from * 500_000L) throw new RuntimeException("time of " + left[i] + " in: " + text);
            from++;
        }
    }

    /** Phrases of one, two and three words at the start, in the middle and at the end of a line. */
    static void removal() {
        removed("короче мы пошли домой", "Мы пошли домой");
        removed("Мы короче пошли домой", "Мы пошли домой");
        removed("Мы пошли домой короче", "Мы пошли домой");
        removed("как бы мы пошли домой", "Мы пошли домой");
        removed("Мы как бы пошли домой", "Мы пошли домой");
        removed("Мы пошли домой как бы", "Мы пошли домой");
        removed("на самом деле мы пошли домой", "Мы пошли домой");
        removed("Мы на самом деле пошли домой", "Мы пошли домой");
        removed("Мы пошли домой на самом деле", "Мы пошли домой");
        removed("Мы как бы так пошли домой", "Мы пошли домой");
        removed("Мы, по сути дела, пошли домой", "Мы, пошли домой");
        removed("короче мы на самом деле как бы пошли эээ домой", "Мы пошли домой");
        removed("на самом деле", null);
        removed("Мы пошли домой", "Мы пошли домой");
    }
}
