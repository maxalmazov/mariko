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

    Ducking(int levelPct, long attackUs, long releaseUs, List<long[]> speech) {
        this.levelPct = levelPct;
        this.attackUs = Math.max(1, attackUs);
        this.releaseUs = Math.max(1, releaseUs);
        List<long[]> s = new ArrayList<>(speech);
        Collections.sort(s, (a, b) -> Long.compare(a[0], b[0]));
        List<long[]> m = new ArrayList<>();
        for (long[] x : s) {
            if (!m.isEmpty() && x[0] <= m.get(m.size() - 1)[1]) m.get(m.size() - 1)[1] = Math.max(m.get(m.size() - 1)[1], x[1]);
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

    /** Речь проекта: субтитры частей видео (с учётом порядка частей) и дорожки голоса целиком. */
    static List<long[]> speechOf(List<Clip> clips, List<AudioItem> audios, long totalUs) {
        List<long[]> out = new ArrayList<>();
        long off = 0;
        for (Clip c : clips) {
            for (Cue q : c.cues) out.add(new long[]{off + q.startUs, off + Math.min(q.endUs, c.durationUs)});
            off += c.durationUs;
        }
        for (AudioItem a : audios) {
            if (!a.voice || a.video) continue;
            if (!a.cues.isEmpty()) for (Cue q : a.cues) out.add(new long[]{a.startUs + q.startUs, a.startUs + q.endUs});
            else out.add(new long[]{a.startUs, a.endUs(totalUs)});
        }
        return out;
    }

    static Ducking ofProject(long totalUs) { return of(Project.clips, Project.audios, totalUs); }

    static Ducking of(List<Clip> clips, List<AudioItem> audios, long totalUs) {
        return new Ducking(Project.duckPct, Project.duckAttackMs * 1000L, Project.duckReleaseMs * 1000L, speechOf(clips, audios, totalUs));
    }

    /** Приглушается только музыка (не голос и не звук окошек). */
    static boolean applies(AudioItem a) { return !a.voice && !a.video; }
}
