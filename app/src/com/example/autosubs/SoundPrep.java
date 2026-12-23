package com.example.autosubs;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Готовит обработанный звук для просмотра в фоне. Новая настройка отменяет старую работу. */
final class SoundPrep {
    interface Status { void show(String text); }

    private final Context ctx;
    private final PlayerController player;
    private final Status status;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private Cancel job;
    private String jobKey = "";
    private boolean closed;

    SoundPrep(Context c, PlayerController player, Status status) {
        ctx = c.getApplicationContext();
        this.player = player;
        this.status = status;
    }

    /** Части, дорожки или обработка изменились. Готовое звучит сразу, остальное считается, а пока играет оригинал. */
    void refresh() {
        if (closed) return;
        final SoundStore store = SoundStore.get(ctx);
        final List<Clip> clips = new ArrayList<>(Project.clips);
        final List<AudioItem> audios = new ArrayList<>(Project.audios);
        SoundStore.Ready r = store.ready(clips, audios, SoundStore.Need.PROCESSED);
        player.setSounds(r);
        final String key = r.complete ? "" : store.key(clips, audios);
        if (key.equals(jobKey)) return;   // именно это уже считается
        if (job != null) job.flag = true;
        jobKey = key;
        job = null;
        if (r.complete) {
            status.show(null);
            return;
        }
        final Cancel c = job = new Cancel();
        status.show("Обрабатываю звук…");
        final int[] shown = {-1};
        main.postDelayed(() -> {   // ползунок могут ещё двигать
            if (c.flag || closed) return;
            pool.submit(() -> {
                String err = null;
                try {
                    store.prepare(clips, audios, SoundStore.Need.PROCESSED, c, f -> {
                        int p = Math.min(99, Math.round(f * 100));
                        if (p == shown[0]) return;
                        shown[0] = p;
                        main.post(() -> { if (!c.flag) status.show("Обрабатываю звук… " + p + "%"); });
                    });
                } catch (CancellationException e) {
                    return;
                } catch (Throwable t) {
                    err = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                    PerfMon.event("Обработка звука: " + t);
                }
                final String e = err;
                main.post(() -> {
                    if (c.flag || closed) return;
                    job = null;
                    jobKey = "";
                    if (e != null) {
                        status.show("Звук не обработан: " + e);
                        return;
                    }
                    status.show(null);
                    player.setSounds(store.ready(Project.clips, Project.audios, SoundStore.Need.PROCESSED));
                });
            });
        }, 250);
    }

    void close() {
        closed = true;
        if (job != null) job.flag = true;
        pool.shutdown();
    }
}
