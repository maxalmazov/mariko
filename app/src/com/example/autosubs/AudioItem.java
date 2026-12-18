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

    public long inUs = 0;          // для видео-окошка: с какого места исходного файла (обрезка слева)
    public long srcDurUs = 0;      // полная длина исходного видео-окошка
    public int filter = 0;         // фильтр окошка, см. Filters
    public int filterPct = 100;
    public android.graphics.Bitmap thumb;   // кадр для дорожки видео-окошка (не сохраняется)
    public long thumbIn = -1;
    public boolean thumbBusy;
    public int fx = 0;             // обработка звука при экспорте, см. AudioFx
    public File pcm;               // 44.1 кГц стерео s16le, весь файл (для экспорта)

    /** Длина отрезка в исходном файле, который занимает окошко. */
    public long srcSpanUs() { return Math.round(durUs * (double) speed); }

    public boolean hasCrop() { return cropL > 0.001f || cropT > 0.001f || cropR < 0.999f || cropB < 0.999f; }

    /** Где дорожка заканчивается на таймлайне. */
    public long endUs(long totalUs) {
        return loop ? Math.max(startUs + durUs, totalUs) : startUs + durUs;
    }

    static int nextId() { return ++counter; }

    public AudioItem copy() {
        AudioItem a = new AudioItem();
        a.id = id;
        a.uri = uri; a.name = name; a.voice = voice; a.startUs = startUs; a.durUs = durUs;
        a.volPct = volPct; a.muteVideo = muteVideo; a.loop = loop; a.pcm = pcm; a.subs = subs; a.fx = fx; a.video = video; a.inUs = inUs; a.fadeInUs = fadeInUs; a.fadeOutUs = fadeOutUs; a.srcDurUs = srcDurUs; a.filter = filter; a.filterPct = filterPct; a.speed = speed; a.cropL = cropL; a.cropT = cropT; a.cropR = cropR; a.cropB = cropB; a.thumb = thumb; a.thumbIn = thumbIn;
        for (Cue q : cues) a.cues.add(q.copy());
        return a;
    }

    public void restore(AudioItem o) {
        startUs = o.startUs; volPct = o.volPct; muteVideo = o.muteVideo; loop = o.loop; subs = o.subs; fx = o.fx; inUs = o.inUs; fadeInUs = o.fadeInUs; fadeOutUs = o.fadeOutUs; srcDurUs = o.srcDurUs; filter = o.filter; filterPct = o.filterPct; durUs = o.durUs; speed = o.speed; cropL = o.cropL; cropT = o.cropT; cropR = o.cropR; cropB = o.cropB; if (pcm != null && o.pcm == null) pcm = null;
        cues = new ArrayList<>();
        for (Cue q : o.cues) cues.add(q.copy());
    }
}
