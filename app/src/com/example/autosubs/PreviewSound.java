package com.example.autosubs;

import java.util.List;

/**
 * Обработанный звук в просмотре: две дорожки вывода — звук видео и остальное. Звук видео замолкает, пока плеер
 * перематывает, музыка при этом идёт дальше. Необработанное по-прежнему играют обычные плееры.
 */
final class PreviewSound {
    interface Sinks { LanePlayer.Sink make(); }

    private final Sinks sinks;
    private final SoundMix.Files files = new SoundMix.Files();
    private SoundStore.Ready ready;
    private SoundMix mixV, mixM;
    private boolean hasV, hasM;
    private LanePlayer video, music;
    private Thread thread;
    private volatile boolean closed;
    private boolean broken;

    PreviewSound(Sinks sinks) { this.sinks = sinks; }

    /** Что готово; null — играть как раньше. */
    void ready(SoundStore.Ready r) {
        ready = r == null || r.isEmpty() || broken ? null : r;
        cut = ready == null ? 0 : cuts();
        refresh();
    }

    boolean active() { return ready != null; }

    /** Звук этой части или дорожки играем мы, обычный плеер молчит. */
    boolean plays(Object item) { return ready != null && ready.of(item) != null; }

    private long cut, look;

    /** Какие куски файлов где стоят: другой набор — готовое больше не подходит. */
    private static long cuts() {
        long h = Project.keepPitch ? 17 : 19;
        for (Clip c : Project.clips) h = ((h * 31 + c.id) * 31 + c.srcStartUs) * 31 + c.durationUs + Float.floatToIntBits(c.speed) + java.util.Arrays.hashCode(c.curve) * 7L + c.curveSrcUs + c.curveSpanUs + SoundFx.of(c).key().hashCode();
        for (AudioItem a : Project.audios) h = ((h * 31 + a.id) * 31 + a.inUs) * 31 + a.durUs + Float.floatToIntBits(a.speed) + SoundFx.of(a).key().hashCode();
        return h;
    }

    /** Громкость, точки, затухание, место: меняются на ходу без новой обработки. */
    private static long looks() {
        long h = Project.origVolPct;
        for (Clip c : Project.clips) h = h * 31 + c.volPct;
        h = h * 31 + java.util.Arrays.hashCode(Project.videoSound.kfT) + 7L * java.util.Arrays.hashCode(Project.videoSound.kfV);
        for (AudioItem a : Project.audios) {
            h = ((((h * 31 + a.startUs) * 31 + a.volPct) * 31 + a.fadeInUs) * 31 + a.fadeOutUs) * 31 + (a.loop ? 1 : 0) + (a.muteVideo ? 2 : 0);
            h = h * 31 + java.util.Arrays.hashCode(a.kfT) + 7L * java.util.Arrays.hashCode(a.kfV);
        }
        return h;
    }

    /** Громкость, точки или приглушение изменились: берём свежие значения, место не меняется. */
    void refresh() {
        look = looks();
        SoundMix v = null, m = null;
        boolean hv = false, hm = false;
        synchronized (files) {
            if (ready != null) {
                List<Clip> clips = Project.clips;
                for (Clip c : clips) hv |= plays(c);
                for (AudioItem a : Project.audios) hm |= plays(a);
                try {
                    if (hv) v = new SoundMix(clips, Project.audios, Project.videoSound, Project.origVolPct, ready, files);
                    if (hm) m = new SoundMix(clips, Project.audios, Project.videoSound, Project.origVolPct, ready, files);
                    if (video == null) {
                        video = new LanePlayer(sinks.make());
                        music = new LanePlayer(sinks.make());
                        video.source((f, n, out) -> { synchronized (files) { if (mixV != null) mixV.render(f, n, true, false, out); else java.util.Arrays.fill(out, (short) 0); } });
                        music.source((f, n, out) -> { synchronized (files) { if (mixM != null) mixM.render(f, n, false, true, out); else java.util.Arrays.fill(out, (short) 0); } });
                    }
                } catch (Exception e) {   // файл пропал или вывод занят: играем оригинал
                    PerfMon.event("Обработанный звук недоступен: " + e);
                    broken = video == null;
                    ready = null;
                    v = m = null;
                    hv = hm = false;
                }
            }
            files.keep(ready == null ? java.util.Collections.emptySet() : ready.files);
            mixV = v;
            mixM = m;
            hasV = hv;
            hasM = hm;
        }
        if (video == null) return;
        if (!hv) video.stop();
        if (!hm) music.stop();
    }

    /**
     * Идёт воспроизведение, картинка в месте us. moving — она движется, а не ждёт перемотки или открытия файла.
     * @return false — готовое перестало подходить, дальше играет оригинал
     */
    boolean tick(long us, boolean moving) {
        if (ready == null) return true;
        if (cut != cuts()) {
            ready(null);
            return false;
        }
        if (look != looks()) refresh();
        if (hasV) {
            if (!moving) video.stop();
            else if (!video.running()) video.start(us);
            else video.follow(us);
        }
        if (hasM && moving) {
            if (!music.running()) music.start(us);
            else music.follow(us);
        }
        wake();
        return true;
    }

    /** Перемотка на ходу. */
    void seek(long us) {
        if (ready == null) return;
        video.stop();
        if (hasM && music.running()) music.start(us);
    }

    void stop() {
        if (video == null) return;
        video.stop();
        music.stop();
    }

    /** Дописывает звук. В приложении — свой поток, в тесте — вызывается вручную. */
    void pump() {
        if (video == null) return;
        video.pump();
        music.pump();
    }

    boolean threaded = true;

    private void wake() {
        if (!threaded || closed || thread != null) return;
        thread = new Thread(() -> {
            try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO); } catch (Throwable ignored) { }
            while (!closed) {
                boolean on = false;
                try {
                    pump();
                    on = video.running() || music.running();
                } catch (Throwable t) {
                    PerfMon.event("Вывод звука: " + t);
                }
                try { Thread.sleep(on ? 8 : 40); } catch (InterruptedException e) { return; }
            }
        }, "preview-sound");
        thread.start();
    }

    void close() {
        closed = true;
        ready = null;
        if (video != null) {
            video.close();
            music.close();
        }
        synchronized (files) { mixV = mixM = null; files.close(); }
    }
}
