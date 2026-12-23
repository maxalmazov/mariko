package com.example.autosubs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Проверка звука видео по измерениям: шум, тихая речь, искажения, разная громкость частей. Чистая логика — проверяется тестом. */
final class SoundCheck {
    enum Kind { NOISE, QUIET, CLIPPING, UNEVEN }

    /** Сколько шумоподавления включает исправление. */
    static final int NOISE_FIX = 60;
    /** Набор «Выровнять громкость». */
    static final int EVEN_FX = 2;

    /** Измерение части: уровень фона и речи (дБ, окна 20 мс) и доля звука на пределе. */
    static final class Measure {
        final float floor, speech;
        final double clipped;
        Measure(float floor, float speech, double clipped) { this.floor = floor; this.speech = speech; this.clipped = clipped; }
    }

    static final class Issue {
        final Kind kind;
        /** Число для пояснения: дБ или проценты. */
        final double value;
        Issue(Kind kind, double value) { this.kind = kind; this.value = value; }
    }

    private SoundCheck() { }

    /** null — слишком коротко, чтобы судить. */
    static Measure measure(SoundLevels l) {
        if (l.db.length < 25) return null;
        float[] s = l.db.clone();
        java.util.Arrays.sort(s);
        return new Measure(s[(int) (s.length * 0.1)], s[(int) (s.length * 0.9)], l.clipped);
    }

    static List<Issue> issues(List<Clip> clips, Map<Clip, Measure> m) {
        List<Issue> out = new ArrayList<>();
        if (m.isEmpty()) return out;
        double gap = 1e9, loud = -1e9, hi = -1e9, lo = 1e9, clip = 0;
        for (Clip c : clips) {
            Measure x = m.get(c);
            if (x == null) continue;
            gap = Math.min(gap, x.speech - x.floor);
            loud = Math.max(loud, x.speech);
            clip = Math.max(clip, x.clipped);
            if (c.volPct <= 0) continue;   // выключенная часть не «тише», её не слышно
            double heard = x.speech + 20 * Math.log10(c.volPct / 100.0);
            hi = Math.max(hi, heard);
            lo = Math.min(lo, heard);
        }
        if (gap < 22) out.add(new Issue(Kind.NOISE, gap));
        if (loud < -30) out.add(new Issue(Kind.QUIET, loud));
        if (clip > 0.001) out.add(new Issue(Kind.CLIPPING, clip * 100));
        if (hi - lo > 6) out.add(new Issue(Kind.UNEVEN, hi - lo));
        return out;
    }

    /**
     * Громкость частей, при которой куски одной записи звучат одинаково. Готовый набор измеряет запись целиком,
     * поэтому разные записи он выравнивает сам, а внутри одной громкие куски делаем тише до уровня самого тихого.
     */
    static Map<Clip, Integer> even(List<Clip> clips, Map<Clip, Measure> m) {
        Map<String, Float> low = new HashMap<>();
        for (Clip c : clips) if (m.get(c) != null && c.volPct > 0) low.merge(String.valueOf(c.uri), m.get(c).speech, Math::min);
        Map<Clip, Integer> out = new IdentityHashMap<>();
        for (Clip c : clips) {
            if (m.get(c) == null || c.volPct <= 0) continue;
            double d = low.get(String.valueOf(c.uri)) - m.get(c).speech;
            out.put(c, (int) Math.max(20, Math.min(100, Math.round(100 * Math.pow(10, d / 20)))));
        }
        return out;
    }

    /** Исправление уже включено. */
    static boolean fixed(Kind k, List<Clip> clips, Map<Clip, Measure> m) {
        if (k == Kind.CLIPPING) return false;
        if (k == Kind.NOISE) return Project.videoSound.noise >= NOISE_FIX;
        for (Clip c : clips) if (m.get(c) != null && c.fx != EVEN_FX) return false;
        if (k == Kind.UNEVEN) for (Map.Entry<Clip, Integer> e : even(clips, m).entrySet()) if (e.getKey().volPct != e.getValue()) return false;
        return true;
    }

    /** Исправляет. Шаг отмены запоминает вызывающий; если уже исправлено, ничего не меняет и возвращает false. */
    static boolean fix(Kind k, List<Clip> clips, Map<Clip, Measure> m) {
        if (k == Kind.CLIPPING || fixed(k, clips, m)) return false;
        if (k == Kind.NOISE) {
            Project.videoSound.noise = Math.max(Project.videoSound.noise, NOISE_FIX);
            return true;
        }
        for (Clip c : clips) c.fx = EVEN_FX;
        if (k == Kind.UNEVEN) for (Map.Entry<Clip, Integer> e : even(clips, m).entrySet()) e.getKey().volPct = e.getValue();
        return true;
    }
}
