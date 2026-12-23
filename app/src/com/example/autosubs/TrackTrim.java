package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;

/**
 * Обрезка и разрезание звуковых дорожек. Обрезка всегда считается от состояния до жеста (orig),
 * поэтому, если вернуть край назад, субтитры и точки громкости возвращаются. Чистая логика — проверяется тестом.
 */
final class TrackTrim {
    private TrackTrim() { }

    static final long MIN_US = 300_000L;

    /** Насколько можно сдвинуть левый край на d: не раньше начала файла и ролика и не короче минимума. */
    static long startDelta(AudioItem o, long d) {
        long back = Math.min(Math.round(o.inUs / (double) o.speed), o.startUs);
        return Math.max(-back, Math.min(Math.max(0, o.durUs - MIN_US), d));
    }

    /** Длина после сдвига правого края на d: не короче минимума и не дальше конца файла. */
    static long endDuration(AudioItem o, long d) {
        long longest = Math.max(MIN_US, Math.round((o.srcDurUs - o.inUs) / (double) o.speed));
        return Math.max(MIN_US, Math.min(longest, o.durUs + d));
    }

    /** Левый край: правый остаётся на месте, субтитры и точки громкости — на своих словах. */
    static void start(AudioItem a, AudioItem orig, long d) {
        d = startDelta(orig, d);
        a.startUs = orig.startUs + d;
        a.inUs = orig.inUs + Math.round(d * (double) orig.speed);
        a.durUs = orig.durUs - d;
        a.cues = cuesFrom(orig.cues, d, a.durUs);
        shiftKeys(a, orig, d);
        a.pcm = null;
    }

    static void end(AudioItem a, AudioItem orig, long d) {
        a.startUs = orig.startUs;
        a.inUs = orig.inUs;
        a.durUs = endDuration(orig, d);
        a.cues = cuesFrom(orig.cues, 0, a.durUs);
        shiftKeys(a, orig, 0);
        a.pcm = null;
    }

    /** Режет дорожку в local от её начала: a остаётся первой частью, возвращается вторая. Повтор выключается. */
    static AudioItem split(AudioItem a, long local) {
        AudioItem orig = a.copy(), t = a.copy();
        t.id = AudioItem.nextId();
        t.loop = false;
        t.startUs = orig.startUs + local;
        t.inUs = orig.inUs + Math.round(local * (double) orig.speed);
        t.durUs = orig.durUs - local;
        t.cues = cuesFrom(orig.cues, local, t.durUs);
        shiftKeys(t, orig, local);
        t.fadeInUs = 0;    // на разрезе звук не проваливается
        t.pcm = null;
        a.loop = false;
        a.durUs = local;
        a.cues = cuesFrom(orig.cues, 0, local);
        a.fadeOutUs = 0;
        a.pcm = null;
        return t;
    }

    /** Субтитры, которые видны в окне [d, d + len) старого времени, во времени нового начала. */
    private static List<Cue> cuesFrom(List<Cue> src, long d, long len) {
        List<Cue> out = new ArrayList<>();
        for (Cue s : src) {
            Cue q = s.copyShifted(-d);
            if (q.endUs <= 0 || q.startUs >= len) continue;
            q.startUs = Math.max(0, q.startUs);
            q.endUs = Math.min(len, q.endUs);
            q.clampWords();
            out.add(q);
        }
        return out;
    }

    /** Точки громкости во времени нового начала; значение на новом крае сохраняется. */
    private static void shiftKeys(AudioItem a, AudioItem orig, long d) {
        a.kfT = orig.kfT.clone();
        a.kfV = orig.kfV.clone();
        if (d == 0 || !orig.hasKeys()) return;
        int cut = 0;
        while (cut < orig.kfT.length && orig.kfT[cut] < d) cut++;
        int edge = cut > 0 ? 1 : 0, n = orig.kfT.length - cut;
        if (edge == 1 && n > 0 && orig.kfT[cut] == d) edge = 0;
        a.kfT = new long[n + edge];
        a.kfV = new int[n + edge];
        if (edge == 1) a.kfV[0] = Math.round(AudioItem.keyGain(orig.kfT, orig.kfV, d) * 100);
        for (int i = 0; i < n; i++) {
            a.kfT[i + edge] = orig.kfT[cut + i] - d;
            a.kfV[i + edge] = orig.kfV[cut + i];
        }
    }
}
