package com.example.autosubs;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Сведение звука: части видео и дорожки с громкостью, точками, затуханием, приглушением и повтором.
 * Один и тот же код для экспорта и для обработанного звука в просмотре. Время — в кадрах 44.1 кГц от начала ролика.
 * Настройки копируются при создании: проект можно менять, пока идёт экспорт. Чистая Java — проверяется тестом.
 */
final class SoundMix {
    static final int RATE = Resampler.OUT_RATE;
    /** Плавный край у стыка частей, ~3 мс. */
    static final int EDGE = 128;

    /** Кусок звукового файла: кадры [off, off + frames). */
    static final class Pcm {
        final File file;
        final long off, frames;
        Pcm(File file, long off, long frames) { this.file = file; this.off = off; this.frames = frames; }
    }

    /** Открытые файлы: переживают смену настроек, закрываются, когда больше не нужны. */
    static final class Files {
        private final Map<File, RandomAccessFile> open = new HashMap<>();

        RandomAccessFile get(File f) throws IOException {
            RandomAccessFile r = open.get(f);
            if (r == null) open.put(f, r = new RandomAccessFile(f, "r"));
            return r;
        }

        void keep(java.util.Collection<File> used) {
            java.util.Iterator<Map.Entry<File, RandomAccessFile>> it = open.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<File, RandomAccessFile> e = it.next();
                if (used.contains(e.getKey())) continue;
                try { e.getValue().close(); } catch (IOException ignored) { }
                it.remove();
            }
        }

        void close() { keep(java.util.Collections.emptySet()); }
    }

    private static final class Part {
        long start, end, off;
        float vol;
        RandomAccessFile f;
        File file;
        boolean smoothIn = true, smoothOut = true;
    }

    private static final class Track {
        AudioItem a;
        long start, len, off, end;
        RandomAccessFile f;
        boolean duck;
    }

    final long total;
    private final List<Part> parts = new ArrayList<>();
    private final List<Track> tracks = new ArrayList<>();
    private final float orig;
    private final long[] vkT;
    private final int[] vkV;
    private final Ducking ducker;
    private float mute = 1f;
    private long next = -1;
    private byte[] raw = new byte[0];
    private float[] acc = new float[0];

    /**
     * @param ready готовый звук; у чего его нет, то не звучит (в просмотре это играет обычный плеер)
     * @param sound звук видео целиком: точки громкости
     */
    SoundMix(List<Clip> clips, List<AudioItem> audios, AudioItem sound, int origPct, SoundStore.Ready ready, Files files) throws IOException {
        long us = 0;
        Part prev = null;
        for (Clip c : clips) {
            Part p = new Part();
            p.start = SoundStore.frame(us);
            us += c.durationUs;
            p.end = SoundStore.frame(us);
            p.vol = c.volPct / 100f;
            Pcm s = ready.of(c);
            if (s != null) {
                p.f = files.get(s.file);
                p.file = s.file;
                p.off = s.off;
                // та же запись продолжается без пропуска: стыка на слух быть не должно, и сглаживать его нечем
                if (prev != null && s.file.equals(prev.file) && Math.abs(prev.off + prev.end - prev.start - p.off) <= 1 && prev.vol == p.vol) {
                    p.off = prev.off + prev.end - prev.start;
                    prev.smoothOut = p.smoothIn = false;
                }
            }
            parts.add(p);
            prev = p;
        }
        total = SoundStore.frame(us);
        for (AudioItem x : audios) {
            Track t = new Track();
            t.a = x.copySound();
            t.start = SoundStore.frame(x.startUs);
            t.len = Math.max(1, SoundStore.frame(x.durUs));
            Pcm s = ready.of(x);
            if (s != null) {
                t.f = files.get(s.file);
                t.off = s.off;
                // длина в файле бывает заявлена чуть больше настоящей: повтор идёт по настоящей, без тишины на стыке
                if (s.frames > 0 && t.len - s.frames < RATE / 5) t.len = Math.min(t.len, s.frames);
            }
            t.end = x.loop ? Math.max(total, t.start + t.len) : t.start + t.len;
            t.duck = Ducking.applies(x);
            tracks.add(t);
        }
        orig = origPct / 100f;
        vkT = sound.kfT.clone();
        vkV = sound.kfV.clone();
        ducker = Ducking.of(clips, audios, us);
    }

    private boolean muted(long f) {
        for (Track t : tracks) if (t.a.muteVideo && f >= t.start && f < t.end) return true;
        return false;
    }

    /** n кадров с места pos: video — звук частей, music — дорожки. out — стерео чередованием. */
    void render(long pos, int n, boolean video, boolean music, short[] out) throws IOException {
        if (acc.length < n * 2) {
            acc = new float[n * 2];
            raw = new byte[n * 4];
        }
        Arrays.fill(acc, 0, n * 2, 0f);
        if (pos != next) mute = muted(pos) ? 0f : 1f;   // перемотка: громкость сразу верная
        next = pos + n;
        if (video) video(pos, n);
        if (music) for (Track t : tracks) if (t.f != null) track(t, pos, n);
        for (int k = 0; k < n * 2; k++) out[k] = (short) Math.max(-32768, Math.min(32767, Math.round(acc[k])));
    }

    private void video(long pos, int n) throws IOException {
        long end = pos + n;
        // громкость оригинала с плавным приглушением, пока играет дорожка с «выключать звук видео»
        float[] gv = new float[n];
        final float step = 1f / (0.02f * RATE);
        float vk = 1f;
        for (int k = 0; k < n; k++) {
            float tgt = muted(pos + k) ? 0f : 1f;
            mute += Math.max(-step, Math.min(step, tgt - mute));
            if (vkT.length > 0 && (k & 127) == 0) vk = AudioItem.keyGain(vkT, vkV, us(pos + k));
            gv[k] = mute * orig * vk;
        }
        for (Part p : parts) {
            if (p.f == null || p.end <= pos || p.start >= end) continue;
            long a = Math.max(p.start, pos), b = Math.min(p.end, end);
            int cnt = (int) (b - a), dst = (int) (a - pos);
            read(p.f, p.off + a - p.start, cnt);
            for (int k = 0; k < cnt; k++) {
                float g = gv[dst + k] * p.vol;
                // без щелчков на резах и между кусками плавной скорости
                long fi = a + k - p.start, fo = p.end - (a + k);
                if (p.smoothIn && fi < EDGE) g *= fi / (float) EDGE;
                else if (p.smoothOut && fo < EDGE) g *= fo / (float) EDGE;
                acc[(dst + k) * 2] += s16(k * 4) * g;
                acc[(dst + k) * 2 + 1] += s16(k * 4 + 2) * g;
            }
        }
    }

    private void track(Track t, long pos, int n) throws IOException {
        AudioItem it = t.a;
        long ef = Math.min(total, t.end);
        if (ef <= pos || t.start >= pos + n) return;
        float vol = it.volPct / 100f, dg = 1f, kg = 1f;
        boolean keys = it.hasKeys(), duck = t.duck && ducker.active();
        long f = Math.max(t.start, pos), b = Math.min(ef, pos + n);
        while (f < b) {
            long ip = (f - t.start) % t.len;
            int take = (int) Math.min(b - f, t.len - ip);
            read(t.f, t.off + ip, take);
            for (int k = 0; k < take; k++) {
                long left = total - (f + k);
                float g = vol * (left >= RATE ? 1f : Math.max(0f, left / (float) RATE));   // в конце ролика музыка не обрывается
                if (it.fadeInUs > 0 || it.fadeOutUs > 0) g *= AudioItem.fadeGain(us(f + k - t.start), us(t.end - t.start), it.fadeInUs, it.fadeOutUs);
                if (keys) {
                    if ((k & 127) == 0) kg = AudioItem.keyGain(it.kfT, it.kfV, us(f + k - t.start));
                    g *= kg;
                }
                if (duck) {
                    if ((k & 127) == 0) dg = ducker.gain(us(f + k));
                    g *= dg;
                }
                int d = (int) (f + k - pos);
                acc[d * 2] += s16(k * 4) * g;
                acc[d * 2 + 1] += s16(k * 4 + 2) * g;
            }
            f += take;
        }
    }

    private static long us(long frame) { return frame * 1_000_000L / RATE; }

    private short s16(int o) { return (short) ((raw[o] & 0xFF) | (raw[o + 1] << 8)); }

    /** Читает кадры в raw; за краем файла — тишина. */
    private void read(RandomAccessFile f, long frame, int n) throws IOException {
        int len = n * 4, got = 0;
        if (frame >= 0 && frame * 4 < f.length()) {
            f.seek(frame * 4);
            while (got < len) {
                int r = f.read(raw, got, len - got);
                if (r < 0) break;
                got += r;
            }
        }
        if (got < len) Arrays.fill(raw, got, len, (byte) 0);
    }
}
