package com.example.autosubs;

import android.net.Uri;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Звуковая дорожка поверх видео: музыка или записанный голос. Лежит на таймлайне параллельно видео. */
public class AudioItem {
    private static int counter = 0;
    public int id = ++counter;
    public Uri uri;
    public String name;
    public boolean voice;          // записано с микрофона
    public long startUs;           // где начинается на таймлайне
    public long durUs;             // длина файла
    public int volPct = 100;       // 0..200
    public boolean muteVideo;      // заглушать звук видео, пока играет эта дорожка
    public boolean loop;           // по окончании начинать сначала (до конца видео)
    public boolean subs;           // показывать субтитры этой дорожки вместо субтитров видео там, где она звучит
    public List<Cue> cues = new ArrayList<>();   // субтитры дорожки, время от её начала
    public boolean video;          // это звук видео-окошка (картинка рисуется стикером «o:…»)
    public float speed = 1f;       // окошко: 0.25..4, длина на таймлайне = отрезок файла / speed
    public float cropL = 0f, cropT = 0f, cropR = 1f, cropB = 1f;   // окошко: кадрирование, доли кадра
    /** Плавное появление и затухание дорожки, мкс (0 — нет). */
    public long fadeInUs = 0, fadeOutUs = 0;

    /**
     * Множитель громкости из-за появления/затухания в момент local от начала звучания дорожки,
     * playLen — сколько она звучит на таймлайне (с повтором). Чистая функция — проверяется тестом.
     */
    public static float fadeGain(long local, long playLen, long fadeIn, long fadeOut) {
        float g = 1f;
        if (fadeIn > 0 && local < fadeIn) g = Math.max(0f, local / (float) fadeIn);
        long left = playLen - local;
        if (fadeOut > 0 && left < fadeOut) g = Math.min(g, Math.max(0f, left / (float) fadeOut));
        return g;
    }

    /**
     * Точки громкости: время от начала звучания дорожки (мкс, по возрастанию) и множитель 0..100 %.
     * Между точками — линейно, до первой и после последней — значение крайней точки. Пусто — 100 %.
     */
    public long[] kfT = new long[0];
    public int[] kfV = new int[0];

    public boolean hasKeys() { return kfT.length > 0; }

    /** Множитель громкости из точек в момент local. Чистая функция — проверяется тестом. */
    public static float keyGain(long[] t, int[] v, long local) {
        int n = t.length;
        if (n == 0) return 1f;
        if (local <= t[0]) return v[0] / 100f;
        if (local >= t[n - 1]) return v[n - 1] / 100f;
        int lo = 0, hi = n - 1;
        while (hi - lo > 1) { int m = (lo + hi) >>> 1; if (t[m] <= local) lo = m; else hi = m; }
        float k = (local - t[lo]) / (float) Math.max(1, t[hi] - t[lo]);
        return (v[lo] + (v[hi] - v[lo]) * k) / 100f;
    }

    /** Индекс точки ближе tolUs к local или −1. */
    public int keyNear(long local, long tolUs) {
        int best = -1; long bd = tolUs + 1;
        for (int i = 0; i < kfT.length; i++) { long d = Math.abs(kfT[i] - local); if (d < bd) { bd = d; best = i; } }
        return best;
    }

    /** Ставит точку (или меняет ближайшую в пределах tolUs), сохраняя порядок. */
    public void setKey(long local, int pct, long tolUs) {
        pct = Math.max(0, Math.min(100, pct));
        int i = keyNear(local, tolUs);
        if (i >= 0) { kfV[i] = pct; return; }
        int n = kfT.length, at = 0;
        while (at < n && kfT[at] < local) at++;
        long[] nt = new long[n + 1]; int[] nv = new int[n + 1];
        System.arraycopy(kfT, 0, nt, 0, at); System.arraycopy(kfV, 0, nv, 0, at);
        nt[at] = Math.max(0, local); nv[at] = pct;
        System.arraycopy(kfT, at, nt, at + 1, n - at); System.arraycopy(kfV, at, nv, at + 1, n - at);
        kfT = nt; kfV = nv;
    }

    public void removeKey(int i) {
        if (i < 0 || i >= kfT.length) return;
        int n = kfT.length;
        long[] nt = new long[n - 1]; int[] nv = new int[n - 1];
        System.arraycopy(kfT, 0, nt, 0, i); System.arraycopy(kfV, 0, nv, 0, i);
        System.arraycopy(kfT, i + 1, nt, i, n - i - 1); System.arraycopy(kfV, i + 1, nv, i, n - i - 1);
        kfT = nt; kfV = nv;
    }

    /** Наложение: хромакей (цвет фона 0xRRGGBB, порог и мягкость 0..100) и мягкий край маски 0..100. */
    public boolean keyOn;
    public int keyColor = 0x00B140, keySim = 40, keySmooth = 10, feather = 0;
    /** Насколько убирать отсвет фона с краёв, 0..100. */
    public int keySpill = 80;

    public long inUs = 0;          // с какого места исходного файла (обрезка слева)
    public long srcDurUs = 0;      // полная длина исходного файла
    public int filter = 0;         // фильтр окошка, см. Filters
    public int filterPct = 100;
    /** Коррекция цвета окошка, как у частей. */
    public int[] adj = new int[Tone.SIZE];

    /** Маска окошка: действует вместе с формой, мягким краем и хромакеем. */
    public Mask mask = new Mask();

    boolean hasAdj() { for (int v : adj) if (v != 0) return true; return false; }

    public android.graphics.Bitmap thumb;   // кадр для дорожки видео-окошка (не сохраняется)
    public long thumbIn = -1;
    public boolean thumbBusy;
    public int fx = 0;             // обработка звука, см. AudioFx
    /** Тише под речью (только музыка): уровень %, скорость опускания и возврата, чувствительность к паузам между словами 0..100. */
    public boolean duckOn;
    public int duckPct = 45, duckAttackMs = 180, duckReleaseMs = 450, duckSens = 50;
    /** Эквалайзер, дБ −12..12: низкие, средние, высокие. */
    public int eqLow, eqMid, eqHigh;
    /** Шумоподавление, 0..100 %. */
    public int noise;
    public File pcm;               // 44.1 кГц стерео s16le, весь файл (для экспорта)

    /** Длина отрезка в исходном файле, который занимает окошко. */
    public long srcSpanUs() { return Math.round(durUs * (double) speed); }

    public boolean hasCrop() { return cropL > 0.001f || cropT > 0.001f || cropR < 0.999f || cropB < 0.999f; }

    /** Где дорожка заканчивается на таймлайне. */
    public long endUs(long totalUs) {
        return loop ? Math.max(startUs + durUs, totalUs) : startUs + durUs;
    }

    /** Звучит не весь файл: обрезан край или изменена скорость. Тогда звук для экспорта берётся отрезком. */
    boolean ranged() {
        return srcDurUs > 0 && (inUs > 0 || srcSpanUs() < srcDurUs - 1000L || Math.abs(speed - 1f) > 0.005f);
    }

    static int nextId() { return ++counter; }

    public AudioItem copy() {
        AudioItem a = new AudioItem();
        a.id = id;
        a.uri = uri; a.name = name; a.voice = voice; a.startUs = startUs; a.durUs = durUs;
        a.volPct = volPct; a.muteVideo = muteVideo; a.loop = loop; a.pcm = pcm; a.subs = subs; a.fx = fx; a.eqLow = eqLow; a.eqMid = eqMid; a.eqHigh = eqHigh; a.noise = noise; a.duckOn = duckOn; a.duckPct = duckPct; a.duckAttackMs = duckAttackMs; a.duckReleaseMs = duckReleaseMs; a.duckSens = duckSens; a.video = video; a.inUs = inUs; a.fadeInUs = fadeInUs; a.fadeOutUs = fadeOutUs; a.kfT = kfT.clone(); a.kfV = kfV.clone(); a.keyOn = keyOn; a.keyColor = keyColor; a.keySim = keySim; a.keySmooth = keySmooth; a.keySpill = keySpill; a.feather = feather; a.srcDurUs = srcDurUs; a.filter = filter; a.filterPct = filterPct; a.adj = adj.clone(); a.mask = mask.copy(); a.speed = speed; a.cropL = cropL; a.cropT = cropT; a.cropR = cropR; a.cropB = cropB; a.thumb = thumb; a.thumbIn = thumbIn;
        for (Cue q : cues) a.cues.add(q.copy());
        return a;
    }

    /** Копия без субтитров: для сведения звука нужны только настройки. */
    AudioItem copySound() {
        List<Cue> q = cues;
        cues = new ArrayList<>();
        AudioItem a = copy();
        cues = q;
        return a;
    }

    /** Все изменяемые пользователем поля равны. */
    boolean same(AudioItem o) {
        return startUs == o.startUs && durUs == o.durUs && inUs == o.inUs && srcDurUs == o.srcDurUs && speed == o.speed && volPct == o.volPct
                && muteVideo == o.muteVideo && loop == o.loop && subs == o.subs && fx == o.fx && eqLow == o.eqLow && eqMid == o.eqMid && eqHigh == o.eqHigh && noise == o.noise
                && duckOn == o.duckOn && duckPct == o.duckPct && duckAttackMs == o.duckAttackMs && duckReleaseMs == o.duckReleaseMs && duckSens == o.duckSens && fadeInUs == o.fadeInUs && fadeOutUs == o.fadeOutUs
                && java.util.Arrays.equals(kfT, o.kfT) && java.util.Arrays.equals(kfV, o.kfV)
                && keyOn == o.keyOn && keyColor == o.keyColor && keySim == o.keySim && keySmooth == o.keySmooth && keySpill == o.keySpill && feather == o.feather
                && filter == o.filter && filterPct == o.filterPct && java.util.Arrays.equals(adj, o.adj) && mask.equals(o.mask) && cropL == o.cropL && cropT == o.cropT && cropR == o.cropR && cropB == o.cropB
                && Cue.same(cues, o.cues);
    }

    public void restore(AudioItem o) {
        // готовый звук годится, только если отрезок файла тот же
        if (o.pcm == null || inUs != o.inUs || durUs != o.durUs || speed != o.speed) pcm = null;
        startUs = o.startUs; volPct = o.volPct; muteVideo = o.muteVideo; loop = o.loop; subs = o.subs; fx = o.fx; eqLow = o.eqLow; eqMid = o.eqMid; eqHigh = o.eqHigh; noise = o.noise; duckOn = o.duckOn; duckPct = o.duckPct; duckAttackMs = o.duckAttackMs; duckReleaseMs = o.duckReleaseMs; duckSens = o.duckSens; inUs = o.inUs; fadeInUs = o.fadeInUs; fadeOutUs = o.fadeOutUs; kfT = o.kfT.clone(); kfV = o.kfV.clone(); keyOn = o.keyOn; keyColor = o.keyColor; keySim = o.keySim; keySmooth = o.keySmooth; keySpill = o.keySpill; feather = o.feather; srcDurUs = o.srcDurUs; filter = o.filter; filterPct = o.filterPct; adj = o.adj.clone(); mask = o.mask.copy(); durUs = o.durUs; speed = o.speed; cropL = o.cropL; cropT = o.cropT; cropR = o.cropR; cropB = o.cropB;
        cues = new ArrayList<>();
        for (Cue q : o.cues) cues.add(q.copy());
    }
}
