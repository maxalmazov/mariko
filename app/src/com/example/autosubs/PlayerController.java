package com.example.autosubs;

import android.content.Context;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.view.Surface;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Предпросмотр: клипы по очереди (со скоростью), звуковые дорожки — отдельными плеерами. Время — глобальное (мкс). */
public final class PlayerController {
    public interface Listener {
        void onEnded();
        void onError(String msg);
        /** Звук забрало другое приложение (звонок, музыка): воспроизведение уже на паузе. */
        default void onInterrupted() { }
    }

    // ---- аудиофокус: не играем поверх звонка и чужой музыки, встаём на паузу при «шумной» ситуации
    private android.media.AudioFocusRequest focusReq;
    private boolean hasFocus;
    private final android.media.AudioManager.OnAudioFocusChangeListener focusCb = ch -> {
        if (ch == android.media.AudioManager.AUDIOFOCUS_LOSS || ch == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                || ch == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (this.wantPlay) {
                pause();
                Listener l = this.listener;
                if (l != null) l.onInterrupted();
            }
            if (ch == android.media.AudioManager.AUDIOFOCUS_LOSS) abandonFocus();
        }
    };

    private boolean requestFocus() {
        if (hasFocus) return true;
        android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return true;
        int r;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            if (focusReq == null) focusReq = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
                    .setOnAudioFocusChangeListener(focusCb).build();
            r = am.requestAudioFocus(focusReq);
        } else {
            r = am.requestAudioFocus(focusCb, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN);
        }
        hasFocus = r == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        return hasFocus;
    }

    private void abandonFocus() {
        if (!hasFocus) return;
        hasFocus = false;
        android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        if (android.os.Build.VERSION.SDK_INT >= 26 && focusReq != null) am.abandonAudioFocusRequest(focusReq);
        else am.abandonAudioFocus(focusCb);
    }

    private static final class AP {
        MediaPlayer mp;
        boolean ready, playing;
        long pass;   // какой по счёту повтор обрезанной дорожки звучит
        AudioItem item;
    }

    private final Context ctx;
    private Listener listener;
    private MediaPlayer mp;
    private Surface surface;
    private int idx = -1, gen;
    private boolean prepared, seeking, wantPlay;
    private long pendingLocalUs, lastPos;
    private long pendingSeekMs = -1;
    private float volOrig = 1f;
    private boolean mutedByItem, recMute;
    private final Map<Integer, AP> aps = new HashMap<>();

    public PlayerController(Context c) {
        ctx = c.getApplicationContext();
    }

    public void setListener(Listener l) { listener = l; }

    private List<Clip> clips() { return Project.clips; }

    public long total() { return Project.total(); }

    private long offset(int i) {
        long o = 0;
        for (int k = 0; k < i && k < clips().size(); k++) o += clips().get(k).durationUs;
        return o;
    }

    private int clipIndexAt(long us) {
        long o = 0;
        for (int i = 0; i < clips().size(); i++) {
            o += clips().get(i).durationUs;
            if (us < o) return i;
        }
        return Math.max(0, clips().size() - 1);
    }

    private static long srcMs(Clip c, long localUs) {
        return (c.srcStartUs + Math.round(localUs * (double) c.speed)) / 1000;
    }

    public void setSurface(Surface s) {
        surface = s;
        if (mp != null) {
            try { mp.setSurface(s); } catch (Exception ignored) { }
        }
        if (s != null && mp == null && !clips().isEmpty()) seekGlobal(lastPos);
    }

    /** Список клипов изменился (добавление, порядок, удаление, скорость). */
    public void reset() {
        gen++;
        idx = -1;
        prepared = false;
        seeking = false;
        if (mp != null) {
            try { mp.reset(); } catch (Exception ignored) { }
            try { mp.release(); } catch (Exception ignored) { }
            mp = null;
        }
        if (clips().isEmpty()) {
            wantPlay = false;
            pauseAudio();
            lastPos = 0;
        } else {
            lastPos = Math.min(lastPos, total());
            seekGlobal(lastPos);
        }
    }

    public void seekGlobal(long us) {
        if (clips().isEmpty()) return;
        us = Math.max(0, Math.min(us, total()));
        lastPos = us;
        int i = clipIndexAt(us);
        Clip c = clips().get(i);
        long local = Math.max(0, Math.min(us - offset(i), c.durationUs - 1));
        long sm = srcMs(c, local);
        if (mp != null && i == idx && prepared) {
            if (seeking) pendingSeekMs = sm;
            else doSeek(sm);
        } else if (mp != null && i == idx) {
            pendingLocalUs = local;
        } else if (mp != null && prepared && idx >= 0 && idx < clips().size() && c.uri != null && c.uri.equals(clips().get(idx).uri)) {
            // та же запись (куски одной части): перематываем без открытия файла заново
            idx = i;
            if (seeking) pendingSeekMs = sm;
            else doSeek(sm);
            applySpeed(true);
            applyVol();   // у частей одного файла громкость может быть разной
        } else {
            openClip(i, local);
        }
        if (wantPlay) audioTick(us); else pauseAudio();
    }

    private void openClip(int i, long localUs) {
        final int g = ++gen;
        idx = i;
        prepared = false;
        seeking = false;
        pendingSeekMs = -1;
        pendingLocalUs = localUs;
        try {
            if (mp == null) mp = new MediaPlayer();
            else mp.reset();
            mp.setOnPreparedListener(p -> {
                if (g != gen) return;
                prepared = true;
                applyVol();
                doSeek(srcMs(clips().get(i), pendingLocalUs));
            });
            mp.setOnSeekCompleteListener(p -> {
                if (g != gen) return;
                seeking = false;
                if (pendingSeekMs >= 0) {
                    long m = pendingSeekMs;
                    pendingSeekMs = -1;
                    doSeek(m);
                    return;
                }
                if (wantPlay && !mp.isPlaying()) startMp();
            });
            mp.setOnCompletionListener(p -> {
                if (g != gen) return;
                onComplete();
            });
            mp.setOnErrorListener((p, what, extra) -> {
                if (g == gen && listener != null) listener.onError("Не удалось воспроизвести видео (" + what + "/" + extra + ")");
                return true;
            });
            mp.setDataSource(ctx, clips().get(i).uri);
            if (surface != null) mp.setSurface(surface);
            mp.prepareAsync();
        } catch (Exception e) {
            if (listener != null) listener.onError("Не удалось открыть видео: " + e.getMessage());
        }
    }

    private void startMp() {
        try {
            mp.start();
            applySpeed(false);
        } catch (Exception ignored) { }
    }

    /** Скорость текущей части; force — выставить и обычную (при бесшовном переходе с другой скорости). */
    private void applySpeed(boolean force) {
        if (Build.VERSION.SDK_INT < 23 || mp == null || idx < 0 || idx >= clips().size()) return;
        float sp = clips().get(idx).speed;
        if (!force && Math.abs(sp - 1f) <= 0.01f) return;
        try {
            PlaybackParams pp = new PlaybackParams();
            pp.setSpeed(sp);
            pp.setPitch(1f);
            mp.setPlaybackParams(pp);
        } catch (Exception ignored) { }
    }

    /** Следующая часть продолжает тот же файл с того же места (куски плавной скорости, разрезанная часть). */
    static boolean continues(Clip a, Clip b) {
        return a.uri != null && a.uri.equals(b.uri) && Math.abs(b.srcStartUs - (a.srcStartUs + a.srcSpanUs())) < 50_000L;
    }

    private void doSeek(long ms) {
        seeking = true;
        try {
            if (Build.VERSION.SDK_INT >= 26) mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST);
            else mp.seekTo((int) ms);
        } catch (Exception e) {
            seeking = false;
        }
    }

    private void onComplete() {
        if (idx + 1 < clips().size() && prepared && !seeking && wantPlay && continues(clips().get(idx), clips().get(idx + 1))) {
            // тот же файл дальше: не открываем заново, только меняем скорость — без паузы на стыке
            idx++;
            lastPos = offset(idx);
            applySpeed(true);
            applyVol();
            return;
        }
        if (idx + 1 < clips().size()) {
            lastPos = offset(idx + 1);
            openClip(idx + 1, 0);
        } else {
            wantPlay = false;
            try { if (mp != null && prepared && mp.isPlaying()) mp.pause(); } catch (Exception ignored) { }
            pauseAudio();
            lastPos = total();
            if (listener != null) listener.onEnded();
        }
    }

    public void play() {
        if (clips().isEmpty()) return;
        refreshDucking();   // субтитры и дорожки могли измениться, пока стояла пауза
        if (!requestFocus()) {   // идёт звонок или другое приложение не отдаёт звук
            Listener l = listener;
            if (l != null) l.onError("Сейчас звук занят другим приложением (звонок?). Попробуйте позже.");
            return;
        }
        if (positionUs() >= total() - 150000) seekGlobal(0);
        wantPlay = true;
        if (mp == null) seekGlobal(lastPos);
        else if (prepared && !seeking && !mp.isPlaying()) startMp();
        audioTick(positionUs());
    }

    public void pause() {
        abandonFocus();
        long p = positionUs();
        wantPlay = false;
        try {
            if (mp != null && prepared && mp.isPlaying()) mp.pause();
        } catch (Exception ignored) { }
        pauseAudio();
        lastPos = p;
    }

    public boolean isPlaying() { return wantPlay; }

    public long positionUs() {
        if (idx < 0 || idx >= clips().size() || mp == null) return lastPos;
        Clip cur = clips().get(idx);
        long local;
        try {
            if (prepared) {
                long srcUs = mp.getCurrentPosition() * 1000L;
                local = Math.max(0, Math.round((srcUs - cur.srcStartUs) / (double) cur.speed));
            } else {
                local = pendingLocalUs;
            }
        } catch (Exception e) {
            local = pendingLocalUs;
        }
        // отрезок короче файла: дойдя до его конца, переходим к следующему
        if (wantPlay && prepared && !seeking && local >= cur.durationUs - 30000) {
            onComplete();
            return lastPos;
        }
        long p = Math.min(total(), offset(idx) + local);
        lastPos = p;
        if (wantPlay) audioTick(p);
        return p;
    }

    // ---------------- звуковые дорожки ----------------
    /** Список дорожек или их параметры изменились. */
    public void refreshAudio() {
        List<Integer> keep = new ArrayList<>();
        for (AudioItem a : Project.audios) keep.add(a.id);
        for (Integer id : new ArrayList<>(aps.keySet())) {
            if (!keep.contains(id)) releaseAp(aps.remove(id));
        }
        for (AudioItem a : Project.audios) {
            AP ap = aps.get(a.id);
            if (ap != null && ap.item != a) {
                releaseAp(aps.remove(a.id));
                ap = null;
            }
            if (ap == null) {
                final AP n = new AP();
                n.item = a;
                try {
                    n.mp = new MediaPlayer();
                    n.mp.setDataSource(ctx, a.uri);
                    n.mp.setOnPreparedListener(p -> {
                        n.ready = true;
                        applyVol();
                        if (wantPlay) audioTick(lastPos);
                    });
                    n.mp.setOnCompletionListener(p -> n.playing = false);
                    n.mp.prepareAsync();
                } catch (Exception e) {
                    releaseAp(n);
                    continue;
                }
                aps.put(a.id, n);
            }
        }
        applyVol();
        if (wantPlay) audioTick(lastPos); else pauseAudio();
    }

    private void releaseAp(AP ap) {
        if (ap == null || ap.mp == null) return;
        try { ap.mp.release(); } catch (Exception ignored) { }
        ap.mp = null;
    }

    private void pauseAudio() {
        mutedByItem = false;
        for (AP ap : aps.values()) {
            try { if (ap.mp != null && ap.ready && ap.playing) ap.mp.pause(); } catch (Exception ignored) { }
            ap.playing = false;
        }
        applyVol();
    }

    /** Включает и выключает дорожки в зависимости от положения линии. */
    /** Приглушение музыки под речь для предпросмотра; пересобирается при изменении проекта. */
    private Ducking duck;
    public void refreshDucking() { duck = Ducking.ofProject(total()); }

    /** Множитель от точек громкости звука видео в текущем месте (как в экспорте). */
    private float vkGain = 1f;

    private void audioTick(long t) {
        long total = total();
        AudioItem vs = Project.videoSound;
        float vg = vs.hasKeys() ? AudioItem.keyGain(vs.kfT, vs.kfV, t) : 1f;
        if (Math.abs(vg - vkGain) > 0.004f) { vkGain = vg; applyVol(); }
        boolean mute = false;
        for (AP ap : aps.values()) {
            AudioItem it = ap.item;
            if (ap.mp == null || !ap.ready) continue;
            boolean active = wantPlay && t >= it.startUs && t < it.endUs(total);
            if (active && it.muteVideo) mute = true;
            boolean duckIt = duck != null && duck.active() && Ducking.applies(it);
            if (active && (it.fadeInUs > 0 || it.fadeOutUs > 0 || duckIt || it.hasKeys()) && !recMute) {
                // та же огибающая, что в экспорте: громкость обновляется каждые ~33 мс
                float g = Math.min(1f, it.volPct / 100f) * AudioItem.fadeGain(t - it.startUs, it.endUs(total) - it.startUs, it.fadeInUs, it.fadeOutUs);
                if (it.hasKeys()) g *= AudioItem.keyGain(it.kfT, it.kfV, t - it.startUs);
                if (duckIt) g *= duck.gain(t);
                try { ap.mp.setVolume(g, g); } catch (Exception ignored) { }
            }
            // MediaPlayer повторяет только весь файл, поэтому обрезанную дорожку возвращаем к началу отрезка сами
            boolean ownLoop = it.loop && it.durUs > 0 && it.ranged();
            long pass = ownLoop ? (t - it.startUs) / it.durUs : 0;
            try {
                if (active && ap.playing && pass != ap.pass) {
                    ap.pass = pass;
                    ap.mp.seekTo((int) (sourceUs(it, t) / 1000));
                    if (!ap.mp.isPlaying()) ap.mp.start();
                }
                if (active && !ap.playing) {
                    int d = ap.mp.getDuration();
                    if (d > 0) ap.mp.seekTo((int) (sourceUs(it, t) / 1000 % d));
                    ap.pass = pass;
                    ap.mp.setLooping(it.loop && !ownLoop);
                    ap.mp.start();
                    if (it.video && Math.abs(it.speed - 1f) > 0.005f) {
                        try { ap.mp.setPlaybackParams(ap.mp.getPlaybackParams().setSpeed(it.speed)); } catch (Throwable ignored) { }
                    }
                    ap.playing = true;
                } else if (!active && ap.playing) {
                    ap.mp.pause();
                    ap.playing = false;
                }
            } catch (Exception ignored) { }
        }
        if (mute != mutedByItem) {
            mutedByItem = mute;
            applyVol();
        }
    }

    /** Какое место файла звучит в момент t ролика: с учётом обрезки, скорости и повтора. */
    static long sourceUs(AudioItem it, long t) {
        long into = t - it.startUs;
        if (it.loop && it.durUs > 0) into %= it.durUs;
        return it.inUs + Math.round(into * (double) it.speed);
    }

    public void setVolumes(int origPct) {
        volOrig = origPct / 100f;
        applyVol();
    }

    /** Громкость звука видео: общая × части × точки. Как в экспорте, но плеер не умеет громче 100 %. */
    static float videoGain(float orig, float part, float keys) { return Math.min(1f, orig * part * keys); }

    /** Громкость текущей части изменилась. */
    public void refreshVolume() { applyVol(); }

    private void applyVol() {
        try {
            float part = idx >= 0 && idx < clips().size() ? clips().get(idx).volPct / 100f : 1f;
            float v = (mutedByItem || recMute) ? 0f : videoGain(volOrig, part, vkGain);
            if (mp != null && prepared) mp.setVolume(v, v);
            for (AP ap : aps.values()) {
                if (ap.mp != null && ap.ready) {
                    float a = recMute ? 0f : Math.min(1f, ap.item.volPct / 100f);
                    ap.mp.setVolume(a, a);
                }
            }
        } catch (Exception ignored) { }
    }

    /** Запись голоса: звук видео на это время выключается. */
    public void setForceMute(boolean m) {
        recMute = m;
        applyVol();
    }

    public void release() {
        abandonFocus();
        gen++;
        if (mp != null) {
            try { mp.release(); } catch (Exception ignored) { }
            mp = null;
        }
        for (AP ap : aps.values()) releaseAp(ap);
        aps.clear();
    }
}
