package com.example.autosubs;

import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Готовый звук для просмотра и экспорта. Каждый исходный файл декодируется и обрабатывается один раз, сплошным
 * отрезком от первой до последней используемой части: части берут из него свои куски. Поэтому после вырезания пауз
 * состояние фильтров и измеренная громкость не начинаются заново на каждом разрезе.
 */
final class SoundStore {
    interface Part { void on(float frac); }

    /** Декодер исходного файла: PCM 44.1 кГц стерео без дополнения тишиной. Возвращает число кадров или −1, если звука нет. */
    interface Decoder { long decode(Uri u, File out, long startUs, long frames, Cancel cancel, Part part) throws Exception; }

    /** Что готовить: только обработанное (просмотр), всё (экспорт), исходный звук без обработки (поиск пауз, проверка). */
    enum Need { PROCESSED, ALL, RAW }

    /** Части исходного файла дальше друг от друга, чем это, без обработки декодируются отдельно. */
    private static final long FAR_US = 60_000_000L;
    /** Границы отрезка округляются: небольшая обрезка краёв не требует новой обработки. */
    private static final long GRID_US = 30_000_000L;

    private final PcmCache cache;
    private final Decoder dec;
    /** Файлы без звука. */
    private final Set<String> mute = java.util.Collections.synchronizedSet(new HashSet<>());

    SoundStore(File dir, long budget, Decoder dec) {
        cache = new PcmCache(dir, budget);
        this.dec = dec;
    }

    /** Один звук: отрезок файла с одними настройками. */
    private static final class Group {
        Uri uri;
        SoundFx fx;
        long from, to;
        String raw() { return "raw|" + uri; }
        String key() { return fx.neutral() ? raw() : "fx|" + uri + "|" + fx.key(); }
        long fromMs() { return from / 1000; }
        long toMs() { return to / 1000; }
    }

    private static final class Use {
        Object item;
        Uri uri;
        SoundFx fx;
        long from, to, src, dur;
        float speed;
        /** Кривая скорости части или null. */
        TimeMap curve;
        String curveKey = "";
        boolean pitch = true;
        Group g;
    }

    /** Что готово. Нет элемента — его звук ещё не готов или не нужен. */
    static final class Ready {
        private final Map<Object, SoundMix.Pcm> map = new IdentityHashMap<>();
        final Set<File> files = new HashSet<>();
        /** Всё, что просили, готово. */
        boolean complete = true;

        SoundMix.Pcm of(Object item) { return map.get(item); }
        boolean isEmpty() { return map.isEmpty(); }
    }

    static long frame(long us) { return us * Resampler.OUT_RATE / 1_000_000L; }

    private static List<Use> uses(List<Clip> clips, List<AudioItem> audios, Need need) {
        List<Use> out = new ArrayList<>();
        for (Clip c : clips) if (c.hasAudio && !c.photo && c.durationUs > 0) add(out, c, c.uri, SoundFx.of(c), c.srcStartUs, c.srcSpanUs(), c.durationUs, c.speed, c.srcDurUs, need, c);
        for (AudioItem a : audios) add(out, a, a.uri, SoundFx.of(a), a.inUs, a.srcSpanUs(), a.durUs, a.speed, a.srcDurUs, need, null);
        // отрезки по файлам и настройкам
        Map<String, List<Use>> by = new LinkedHashMap<>();
        for (Use u : out) by.computeIfAbsent(u.uri + "|" + u.fx.key(), k -> new ArrayList<>()).add(u);
        for (List<Use> l : by.values()) {
            l.sort((x, y) -> Long.compare(x.from, y.from));
            Group g = null;
            for (Use u : l) {
                if (g == null || (g.fx.neutral() && u.from - g.to > FAR_US)) {
                    g = new Group();
                    g.uri = u.uri;
                    g.fx = u.fx;
                    g.from = u.from / GRID_US * GRID_US;
                    g.to = u.from;
                }
                long to = (u.to + GRID_US - 1) / GRID_US * GRID_US;
                if (u.src > 0) to = Math.min(to, Math.max(u.to, u.src + 1_000_000L));   // запас: длина в файле бывает неточной
                g.to = Math.max(g.to, to);
                u.g = g;
            }
        }
        return out;
    }

    private static void add(List<Use> out, Object item, Uri uri, SoundFx fx, long from, long span, long dur, float speed, long src, Need need, Clip clip) {
        if (uri == null || (need == Need.PROCESSED && fx.neutral() && (clip == null || !ownSpeed(clip)))) return;
        Use u = new Use();
        u.item = item;
        u.uri = uri;
        u.fx = need == Need.RAW ? SoundFx.NONE : fx;
        u.from = from;
        u.to = from + span;
        u.dur = dur;
        u.speed = need == Need.RAW ? 1f : speed;
        u.src = src;
        u.pitch = Project.keepPitch;
        if (need != Need.RAW && clip != null && clip.curve != null) {
            u.curve = clip.map();
            u.curveKey = java.util.Arrays.toString(clip.curve) + clip.curveSrcUs + "+" + clip.curveSpanUs;
        }
        out.add(u);
    }

    /** Такую скорость обычный плеер сам верно не сыграет: в просмотре звук готовим мы, даже без обработки. */
    static boolean ownSpeed(Clip c) { return c.curve != null || c.speed > PlayerController.MAX_SMOOTH || c.tooFast; }

    /** Собирает то, что уже лежит на диске. Ничего не считает — можно звать с главного потока. */
    Ready ready(List<Clip> clips, List<AudioItem> audios, Need need) { return collect(uses(clips, audios, need)); }

    private Ready collect(List<Use> us) {
        Ready r = new Ready();
        Map<Group, File> found = new HashMap<>();
        for (Use u : us) {
            if (mute.contains(u.uri.toString())) continue;
            if (!found.containsKey(u.g)) found.put(u.g, cache.find(u.g.key(), u.g.fromMs(), u.g.toMs()));
            File f = found.get(u.g);
            if (f != null) r.files.add(f);
            SoundMix.Pcm p = f == null ? null : pcm(u, f);
            if (p == null) r.complete = false;
            else {
                r.map.put(u.item, p);
                r.files.add(p.file);
            }
        }
        return r;
    }

    /** Описание недостающей работы: одинаковое описание — та же работа. */
    String key(List<Clip> clips, List<AudioItem> audios) {
        StringBuilder b = new StringBuilder();
        for (Use u : uses(clips, audios, Need.PROCESSED)) b.append(u.g.key()).append(u.g.from).append('-').append(u.g.to).append(fast(u) ? "|" + u.from + "|" + u.dur + "|" + u.speed + "|" + u.pitch + u.curveKey : "").append('\n');
        return b.toString();
    }

    private static boolean fast(Use u) { return u.curve != null || Math.abs(u.speed - 1f) > 0.005f; }

    private SoundMix.Pcm pcm(Use u, File f) {
        long base = frame(PcmCache.fromMs(f) * 1000);
        if (fast(u)) {
            File s = cache.find(stretchKey(u, f), 0, 0);
            return s == null ? null : new SoundMix.Pcm(s, 0, s.length() / 4);
        }
        long off = frame(u.from) - base, len = Math.min(frame(u.to) - frame(u.from), f.length() / 4 - off);
        return new SoundMix.Pcm(f, off, Math.max(0, len));
    }

    /** Растянутый звук делается из готового отрезка: сначала обработка, потом скорость. */
    private static String stretchKey(Use u, File f) { return "speed|" + f.getName() + "|" + u.from + "|" + u.dur + "|" + (u.curve != null ? u.curveKey : Math.round(u.speed * 1000)) + (u.pitch ? "" : "|tape"); }

    private static TimeStretch.Warp warp(Use u, long in, long out) {
        if (u.curve == null) {
            final double ratio = in / (double) out;
            return o -> o * ratio;
        }
        final TimeMap m = u.curve;
        final double us = 1e6 / Resampler.OUT_RATE, from = u.from;
        return o -> (m.sourceAt(o * us) - from) / us;
    }

    /** Делает всё недостающее. Долго: только в фоне. */
    Ready prepare(List<Clip> clips, List<AudioItem> audios, Need need, Cancel cancel, Part part) throws Exception {
        List<Use> us = uses(clips, audios, need);
        Set<Group> groups = new java.util.LinkedHashSet<>();
        Set<File> keep = new HashSet<>();
        double all = 1, done = 0;
        for (Use u : us) if (groups.add(u.g)) all += u.g.to - u.g.from;
        for (Group g : groups) {
            final double at = done / all, share = (g.to - g.from) / all;
            File f = make(g, keep, cancel, x -> { if (part != null) part.on((float) (at + share * x)); });
            done += g.to - g.from;
            if (f == null) continue;
            for (Use u : us) {
                if (u.g != g || !fast(u)) continue;
                cancel.check();
                String key = stretchKey(u, f);
                File s = cache.find(key, 0, 0);
                if (s == null) {
                    File t = cache.temp();
                    try {
                        long off = frame(u.from) - frame(PcmCache.fromMs(f) * 1000);
                        long in = frame(u.to) - frame(u.from), out = frame(u.dur);
                        TimeStretch.run(f, off, in, t, out, warp(u, in, out), u.pitch, cancel);
                        s = cache.done(t, cache.file(key, 0, 0));
                    } finally {
                        t.delete();
                    }
                }
                keep.add(s);
            }
        }
        cache.trim(keep, 0);
        return collect(us);   // по тем же настройкам, что были в начале: проект за это время могли изменить
    }

    private File make(Group g, Set<File> keep, Cancel cancel, Part part) throws Exception {
        cancel.check();
        if (mute.contains(g.uri.toString())) return null;
        File f = cache.find(g.key(), g.fromMs(), g.toMs());
        if (f != null) {
            keep.add(f);
            return f;
        }
        final boolean fx = !g.fx.neutral();
        File raw = cache.find(g.raw(), g.fromMs(), g.toMs());
        if (raw == null) {
            long frames = frame(g.to) - frame(g.from), need = frames * 4 * (fx ? 2 : 1);
            cache.trim(keep, need);
            if (cache.dir.getUsableSpace() < need + (50L << 20)) throw new IOException("мало места на телефоне: для звука нужно " + (need >> 20) + " МБ");
            File t = cache.temp();
            try {
                long n = dec.decode(g.uri, t, g.from, frames, cancel, x -> part.on(fx ? x * 0.6f : x));
                if (n < 0) {
                    mute.add(g.uri.toString());
                    return null;
                }
                raw = cache.done(t, cache.file(g.raw(), g.fromMs(), g.toMs()));
            } finally {
                t.delete();
            }
        }
        keep.add(raw);
        if (!fx) return raw;
        File t = cache.temp();
        try {
            AudioFx.apply(raw, t, g.fx, cancel, x -> part.on(0.6f + x * 0.4f));
            // отрезок у готового файла тот же, что у исходного: он мог быть больше нужного
            String[] p = raw.getName().substring(0, raw.getName().length() - 4).split("_");
            f = cache.done(t, cache.file(g.key(), Long.parseLong(p[1]), Long.parseLong(p[2])));
        } finally {
            t.delete();
        }
        keep.add(f);
        return f;
    }

    // ---------------------------------------------------------------- приложение
    private static SoundStore app;

    static synchronized SoundStore get(android.content.Context c) {
        if (app == null) {
            final android.content.Context a = c.getApplicationContext();
            File dir = new File(a.getCacheDir(), "sound");
            long free = a.getCacheDir().getUsableSpace();
            app = new SoundStore(dir, Math.max(300L << 20, Math.min(2L << 30, free / 4)),
                    (u, out, start, frames, cancel, part) -> AudioDecoder.decodeSpan(a, u, out, start, frames, cancel, part));
        }
        return app;
    }
}
