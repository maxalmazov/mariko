package com.example.autosubs;

import java.util.ArrayList;
import java.util.List;

/** Настройки обработки одного звука: готовый набор, эквалайзер и шумоподавление. Неизменяемые; key различает готовые файлы. */
final class SoundFx {
    static final SoundFx NONE = new SoundFx(0, 0, 0, 0, 0);

    /** Эквалайзер: низкие, средние и высокие частоты, дБ. */
    static final String[] EQ_NAMES = {"Ровно", "Чистый голос", "Тёплый", "Яркий", "Меньше баса"};
    static final int[][] EQ = {{0, 0, 0}, {-4, 3, 2}, {4, 0, -2}, {-1, 0, 5}, {-8, 0, 0}};

    final int preset, low, mid, high;
    /** Сила шумоподавления, 0..100 %. */
    final int noise;

    SoundFx(int preset, int low, int mid, int high, int noise) {
        this.preset = preset;
        this.low = low; this.mid = mid; this.high = high;
        this.noise = noise;
    }

    private static SoundFx of(int preset, AudioItem s) { return new SoundFx(preset, s.eqLow, s.eqMid, s.eqHigh, s.noise); }

    /** У звука видео эквалайзер и шумоподавление общие на все части. */
    static SoundFx of(Clip c) { return of(c.fx, Project.videoSound); }

    static SoundFx of(AudioItem a) { return of(a.fx, a); }

    /** Звук остаётся как есть. */
    boolean neutral() { return preset <= 0 && low == 0 && mid == 0 && high == 0 && noise <= 0; }

    String key() { return neutral() ? "" : "p" + preset + "e" + low + "," + mid + "," + high + "n" + noise; }

    /** Фильтры эквалайзера; ровная полоса фильтра не требует. */
    AudioFx.Bi[] eq() {
        List<AudioFx.Bi> l = new ArrayList<>();
        if (low != 0) l.add(AudioFx.Bi.lowshelf(150, low));
        if (mid != 0) l.add(AudioFx.Bi.peak(1200, mid, 0.8));
        if (high != 0) l.add(AudioFx.Bi.highshelf(6000, high));
        return l.toArray(new AudioFx.Bi[0]);
    }
}
