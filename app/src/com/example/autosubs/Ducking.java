package com.example.autosubs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Приглушение музыки под речь. Речь берётся из субтитров видео и из дорожек голоса.
 * Одна и та же функция громкости используется в предпросмотре и в экспорте. Чистая Java — проверяется тестом.
 */
final class Ducking {
    /** Уровень музыки под речью, % (100 — выключено). */
    final int levelPct;
    final long attackUs, releaseUs;
    /** Отсортированные непересекающиеся отрезки речи [start, end] на таймлайне. */
    final long[] starts, ends;

    static final String[] PRESET_NAMES = {"Выкл", "Слегка", "Баланс", "Голос важнее"};
    static final int[] PRESET_LEVEL = {100, 70, 45, 22};
    static final int[] PRESET_ATTACK_MS = {0, 250, 180, 120};
    static final int[] PRESET_RELEASE_MS = {0, 600, 450, 350};

    Ducking(int levelPct, long attackUs, long releaseUs, List<long[]> speech) { this(levelPct, attackUs, releaseUs, speech, 0); }

    /** Паузы короче gapUs речь не прерывают: музыка между словами остаётся тихой. */
    Ducking(int levelPct, long attackUs, long releaseUs, List<long[]> speech, long gapUs) {
        this.levelPct = levelPct;
        this.attackUs = Math.max(1, attackUs);
        this.releaseUs = Math.max(1, releaseUs);
        List<long[]> s = new ArrayList<>(speech);
        Collections.sort(s, (a, b) -> Long.compare(a[0], b[0]));
        List<long[]> m = new ArrayList<>();
        for (long[] x : s) {
            if (!m.isEmpty() && x[0] <= m.get(m.size() - 1)[1] + Math.max(0, gapUs - 1)) m.get(m.size() - 1)[1] = Math.max(m.get(m.size() - 1)[1], x[1]);
            else m.add(new long[]{x[0], x[1]});
        }
        starts = new long[m.size()];
        ends = new long[m.size()];
        for (int i = 0; i < m.size(); i++) { starts[i] = m.get(i)[0]; ends[i] = m.get(i)[1]; }
    }

    boolean active() { return levelPct < 100 && starts.length > 0; }

    /** Множитель громкости музыки в момент t: плавно опускается перед речью и плавно возвращается после. */
    float gain(long t) {
        if (!active()) return 1f;
        float level = levelPct / 100f;
        // последний отрезок, начавшийся не позже t
        int lo = 0, hi = starts.length - 1, k = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (starts[mid] <= t) { k = mid; lo = mid + 1; } else hi = mid - 1;
        }
        if (k >= 0 && t <= ends[k]) return level;
        float r = 1f;
        if (k >= 0) r = Math.min(r, (t - ends[k]) / (float) releaseUs);              // после речи — возврат
        if (k + 1 < starts.length) r = Math.min(r, (starts[k + 1] - t) / (float) attackUs);   // перед речью — опускание
        r = Math.max(0f, Math.min(1f, r));
        return level + (1f - level) * r;
    }

    /** Какие паузы считать частью речи: 0,05–0,65 с, как в версии для iPhone. */
    static long gapUs(int sensPct) { return 50_000L + 6_000L * Math.max(0, Math.min(100, sensPct)); }

    /** Настройки дорожки. speech — из speechOf: он один на все дорожки. */
    static Ducking of(AudioItem a, List<long[]> speech) {
        return new Ducking(applies(a) ? a.duckPct : 100, a.duckAttackMs * 1000L, a.duckReleaseMs * 1000L, speech, gapUs(a.duckSens));
    }

    /** Речь проекта: слова субтитров видео (с учётом порядка частей) и дорожек голоса; голос без субтитров — целиком. */
    static List<long[]> speechOf(List<Clip> clips, List<AudioItem> audios, long totalUs) {
        List<long[]> out = new ArrayList<>();
        long off = 0;
        for (Clip c : clips) {
            for (Cue q : c.cues) words(out, q, off, off + c.durationUs);
            off += c.durationUs;
        }
        for (AudioItem a : audios) {
            if (!a.voice || a.video) continue;
            if (!a.cues.isEmpty()) for (Cue q : a.cues) words(out, q, a.startUs, a.startUs + a.durUs);
            else out.add(new long[]{a.startUs, a.endUs(totalUs)});
        }
        return out;
    }

    /** Время каждого слова строки; если времена слов неизвестны — вся строка. */
    private static void words(List<long[]> out, Cue q, long off, long limit) {
        String[] w = Cue.words(q.text);
        if (w.length == 0 || q.endUs <= q.startUs) return;
        long[] s = q.wordStartUs;
        if (s == null || s.length != w.length) {
            add(out, off + q.startUs, Math.min(limit, off + q.endUs));
            return;
        }
        for (int i = 0; i < w.length; i++) {
            long next = i + 1 < w.length ? s[i + 1] : q.endUs;
            long e = Math.min(Math.min(next, q.endUs), s[i] + SmartCut.wordLenUs(w[i]));
            add(out, off + s[i], Math.min(limit, off + Math.max(e, s[i] + 50_000)));
        }
    }

    private static void add(List<long[]> out, long a, long b) { if (b > a) out.add(new long[]{a, b}); }

    /** Музыка: не голос и не звук окошек. Только её можно приглушать. */
    static boolean music(AudioItem a) { return !a.voice && !a.video; }

    static boolean applies(AudioItem a) { return a.duckOn && music(a); }

    /** Номер готового набора у дорожки, 0 — выключено, −1 — свои значения. */
    static int preset(AudioItem a) {
        if (!a.duckOn) return 0;
        for (int i = 1; i < PRESET_LEVEL.length; i++)
            if (a.duckPct == PRESET_LEVEL[i] && a.duckAttackMs == PRESET_ATTACK_MS[i] && a.duckReleaseMs == PRESET_RELEASE_MS[i]) return i;
        return -1;
    }

    static void setPreset(AudioItem a, int i) {
        a.duckOn = i > 0;
        if (i <= 0) return;   // значения запоминаются до следующего включения
        a.duckPct = PRESET_LEVEL[i];
        a.duckAttackMs = PRESET_ATTACK_MS[i];
        a.duckReleaseMs = PRESET_RELEASE_MS[i];
    }
}
