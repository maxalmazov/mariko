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
        System.out.println("FillerWordsTest ok: " + h.size());
    }
}
