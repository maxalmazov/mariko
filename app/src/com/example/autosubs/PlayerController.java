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
        /** Кадр видео под линией показан: слой с фото можно убрать. */
        default void onVideoReady() { }
        /** Декодер не успевает за скоростью части: дальше показываются отдельные кадры, звук нужен готовый. */
        default void onTooFast() { }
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
    /**
     * Какую часть держит плеер видео. Обычно это idx, но пока на экране фото, он уже открыл следующее видео
     * и стоит на его первом кадре (primed), чтобы смена прошла без паузы.
     */
    private int held = -1;
    private boolean primed;
    /** Фото плеер не показывает: пока оно на экране, время идёт по этим часам. */
    private final StillClock still = new StillClock();
    java.util.function.LongSupplier nano = System::nanoTime;   // тест подставляет свои часы
    private boolean prepared, seeking, wantPlay;
    private long pendingLocalUs, lastPos;
    private long pendingSeekMs = -1;
    private float volOrig = 1f;
    private boolean mutedByItem, recMute;
    private final Map<Integer, AP> aps = new HashMap<>();

    /** Обработанный звук; без обработки не участвует. */
    final PreviewSound sound;

    public PlayerController(Context c) { this(c, new PreviewSound(TrackSink::new)); }

    PlayerController(Context c, PreviewSound sound) {
        ctx = c.getApplicationContext();
        this.sound = sound;
    }

    /** Обработанный звук готов (или больше не нужен: null). Можно и во время воспроизведения. */
    void setSounds(SoundStore.Ready r) {
        sound.ready(r);
        applyVol();
    }

    /** Картинка движется: видео играет или на экране фото. */
    private boolean moving() { return wantPlay && (photo(idx) || (held == idx && prepared && (skipping(idx) ? still.running() : !seeking))); }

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

    private static long srcMs(Clip c, long localUs) { return c.map().source(localUs) / 1000; }

    /**
     * Быстрее этого просмотр не проигрывает видео, а показывает отдельные кадры: MediaPlayer пришлось бы декодировать
     * все кадры подряд (30 к/с × 10 = 300 в секунду), и на большинстве телефонов картинка отстала бы от звука.
     */
    static final float MAX_SMOOTH = 4f;

    private boolean skipping(int i) {
        if (i < 0 || i >= clips().size()) return false;
        Clip c = clips().get(i);
        return !c.photo && c.curve == null && (c.speed > MAX_SMOOTH + 0.01f || c.tooFast);
    }

    /** Под линией часть, у которой просмотр показывает не все кадры. */
    boolean skipping() { return skipping(idx); }

    /** Сколько ждать нового кадра, прежде чем решить, что декодер не успевает. */
    private static final long FROZEN_NS = 1_200_000_000L;
    private long calmNs;   // последний миг, когда видео не должно было идти

    /** Ускоренная часть играет, а картинка стоит: декодер не успевает (4K, старый телефон). Берём кадры перемоткой, как при 8×. */
    private boolean frozen(Clip c, boolean running) {
        long now = nano.getAsLong();
        if (!running || c.curve != null || c.speed < 1.5f || clock.seenNs == 0) calmNs = now;
        if (now - Math.max(calmNs, clock.seenNs) < FROZEN_NS) return false;
        c.tooFast = true;
        PerfMon.event("Декодер не успевает за скоростью " + c.speed + ": просмотр берёт отдельные кадры");
        return true;
    }

    /** Часть начнётся с места localUs: часы стоят, пока кадр не готов. */
    private void arm(long localUs) {
        still.stop(nano.getAsLong());
        still.set(localUs, nano.getAsLong());
        shownMs = -1;
        paceNs = -1;
    }

    private long shownMs = -1;
    /** Место файла на кадре, который сейчас показывает плеер: по нему двигается подвижный кадр. */
    final FrameClock clock = new FrameClock();

    private boolean photo(int i) { return i >= 0 && i < clips().size() && clips().get(i).photo; }

    /** Под линией видео, и его кадр уже на экране. */
    boolean videoReady() { return idx >= 0 && !photo(idx) && held == idx && prepared && (!seeking || (skipping(idx) && still.running())); }

    /** Показывает фото с места localUs и заранее открывает следующее видео. */
    private void enterPhoto(int i, long localUs) {
        idx = i;
        try { if (mp != null && prepared && mp.isPlaying()) mp.pause(); } catch (Exception ignored) { }
        still.set(localUs, nano.getAsLong());
        if (wantPlay) still.run(nano.getAsLong()); else still.stop(nano.getAsLong());
        int n = i + 1;
        while (photo(n)) n++;
        if (n >= clips().size()) return;
        if (held == n && primed) return;
        if (mp != null && prepared && holds(n)) {
            held = n;
            seekHeld(srcMs(clips().get(n), 0));
        } else {
            load(n, 0);
        }
        primed = true;
    }

    /** Плеер уже открыл файл этой части. */
    private boolean holds(int i) {
        Clip c = clips().get(i);
        return held >= 0 && held < clips().size() && c.uri != null && c.uri.equals(clips().get(held).uri);
    }

    private void seekHeld(long ms) {
        if (seeking) pendingSeekMs = ms;
        else doSeek(ms);
    }

    public void setSurface(Surface s) {
        surface = s;
        if (mp != null) {
            try { mp.setSurface(s); } catch (Exception ignored) { }
            // новое окно пустое: следующее видео под фото должно снова нарисовать свой первый кадр
            if (s != null && primed && prepared && held >= 0 && held < clips().size()) seekHeld(srcMs(clips().get(held), 0));
        }
        if (s != null && mp == null && !clips().isEmpty()) seekGlobal(lastPos);
    }

    /** Список клипов изменился (добавление, порядок, удаление, скорость). */
    public void reset() {
        sound.ready(null);   // части изменились: готовое соберут заново
        sound.stop();
        gen++;
        idx = held = -1;
        primed = false;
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
        if (wantPlay) sound.seek(us); else sound.stop();
        int i = clipIndexAt(us);
        Clip c = clips().get(i);
        long local = Math.max(0, Math.min(us - offset(i), c.durationUs - 1));
        if (c.photo) {
            enterPhoto(i, local);
            if (wantPlay) audioTick(us); else pauseAudio();
            return;
        }
        long sm = srcMs(c, local);
        idx = i;
        primed = false;
        if (skipping(i)) quiet();
        arm(local);
        if (mp != null && i == held && prepared) {
            seekHeld(sm);
        } else if (mp != null && i == held) {
            pendingLocalUs = local;
        } else if (mp != null && prepared && holds(i)) {
            // та же запись (куски одной части): перематываем без открытия файла заново
            held = i;
            seekHeld(sm);
            applySpeed(true);
            applyVol();   // у частей одного файла громкость может быть разной
        } else {
            openClip(i, local);
        }
        if (wantPlay) audioTick(us); else pauseAudio();
    }

    private void openClip(int i, long localUs) {
        idx = i;
        primed = false;
        arm(localUs);
        load(i, localUs);
    }

    /** Открывает файл части в плеере видео; на экране при этом может быть фото. */
    private void load(int i, long localUs) {
        final int g = ++gen;
        held = i;
        prepared = false;
        seeking = false;
        pendingSeekMs = -1;
        loadedNs = askedNs = nano.getAsLong();
        asks = 0;
        pendingLocalUs = localUs;
        try {
            if (mp == null) mp = new MediaPlayer();
            else mp.reset();
            mpSpeed = 1f;
            mp.setOnPreparedListener(p -> {
                if (g != gen) return;
                prepared = true;
                applyVol();
                if (held < 0 || held >= clips().size()) return;
                doSeek(srcMs(clips().get(held), pendingLocalUs));
            });
            mp.setOnSeekCompleteListener(p -> {
                if (g != gen) return;
                seeking = false;
                askedNs = nano.getAsLong();
                if (pendingSeekMs >= 0) {
                    long m = pendingSeekMs;
                    pendingSeekMs = -1;
                    doSeek(m);
                    return;
                }
                if (held != idx) return;   // на экране фото: ждём своей очереди на первом кадре
                if (wantPlay && !mp.isPlaying()) startMp();
                if (listener != null) listener.onVideoReady();
            });
            mp.setOnCompletionListener(p -> {
                if (g != gen || held != idx) return;
                onComplete();
            });
            mp.setOnErrorListener((p, what, extra) -> {
                if (g != gen) return true;
                if (held != idx) {   // не открылось следующее видео: скажем, когда до него дойдёт
                    held = -1;
                    prepared = primed = false;
                    gen++;
                } else if (listener != null) listener.onError("Не удалось воспроизвести видео (" + what + "/" + extra + ")");
                return true;
            });
            mp.setDataSource(ctx, clips().get(i).uri);
            if (surface != null) mp.setSurface(surface);
            mp.prepareAsync();
        } catch (Exception e) {
            if (listener != null) listener.onError("Не удалось открыть видео: " + e.getMessage());
        }
    }

    // ---- первый кадр: на Android 14 плеер после открытия файла иногда так и стоит с пустым окном
    private static final long BLANK_NS = 500_000_000L;
    private long loadedNs, askedNs;
    private int asks;

    /** Вызывается на паузе: файл открыт и перемотан, а картинки всё нет, — просим кадр ещё раз. true — попросили. */
    boolean wakeFrame() {
        long now = nano.getAsLong();
        if (wantPlay || surface == null || mp == null || !prepared || seeking || photo(idx) || held != idx || clock.seenNs > loadedNs) return false;
        if (asks >= 8 || now - askedNs < BLANK_NS) return false;
        asks++;
        askedNs = now;
        PerfMon.event("Окно пустое после открытия файла, прошу кадр: " + asks);
        doSeek(srcMs(clips().get(idx), Math.max(0, lastPos - offset(idx))));
        return true;
    }

    private void quiet() { try { if (mp != null && prepared && mp.isPlaying()) mp.pause(); } catch (Exception ignored) { } }

    private void startMp() {
        paceNs = -1;
        if (skipping(idx)) {   // видео стоит, время идёт по часам, кадры берём перемоткой
            still.run(nano.getAsLong());
            positionUs();
            return;
        }
        try {
            mp.start();
            applySpeed(false);
        } catch (Exception ignored) { }
        positionUs();   // звук запускаем сразу, не ждём следующего обновления экрана
    }

    /** Скорость, с которой плеер играет сейчас. */
    private float mpSpeed = 1f;

    /** Скорость текущей части; force — выставить и обычную (при бесшовном переходе с другой скорости). */
    private void applySpeed(boolean force) {
        if (Build.VERSION.SDK_INT < 23 || mp == null || idx != held || idx < 0 || idx >= clips().size()) return;
        if (!wantPlay) return;   // установка скорости сама запускает плеер; при пуске startMp выставит её
        Clip c = clips().get(idx);
        float sp = c.curve == null ? c.speed : (float) c.map().speed(c.srcStartUs);
        if (!force && Math.abs(sp - 1f) <= 0.01f && Math.abs(mpSpeed - 1f) <= 0.01f) return;
        setSpeed(sp);
    }

    private void setSpeed(float sp) {
        try {
            PlaybackParams pp = new PlaybackParams();
            pp.setSpeed(sp);
            pp.setPitch(Project.keepPitch ? 1f : sp);
            mp.setPlaybackParams(pp);
            mpSpeed = sp;
        } catch (Exception ignored) { }
    }

    // ---- часть с кривой: скорость плеера всё время подстраивается так, чтобы картинка шла по часам
    private static final long PACE_NS = 80_000_000L, AHEAD_US = 100_000L, LOST_US = 150_000L;
    private long paceNs = -1, paceAtNs, paceLocal;

    private void pace(Clip c, long local, long srcUs) {
        long now = nano.getAsLong();
        TimeMap m = c.map();
        boolean first = paceNs < 0;
        long want = first ? local : paceLocal + (now - paceAtNs) / 1000;
        if (first || Math.abs(want - local) > LOST_US) {   // пуск или остановка декодера: часы — от картинки
            paceAtNs = now;
            paceLocal = want = local;
        } else if (now - paceNs < PACE_NS) return;
        paceNs = now;
        // скорость ближайшего участка кривой; накопленный уход исправляется плавно, за полсекунды: показания плеера дрожат
        double due = m.sourceAt(want), v = (m.sourceAt(want + AHEAD_US) - due) / AHEAD_US + (due - srcUs) / 500_000.0, at = m.speed(srcUs);
        v = Math.max(Math.max(0.1, at * 0.6), Math.min(at * 1.6, v));
        if (Math.abs(v / mpSpeed - 1) > 0.02) setSpeed((float) v);
    }

    /** Следующая часть продолжает тот же файл с того же места (разрезанная часть). */
    static boolean continues(Clip a, Clip b) {
        return !a.photo && !b.photo && a.uri != null && a.uri.equals(b.uri) && Math.abs(b.srcStartUs - (a.srcStartUs + a.srcSpanUs())) < 50_000L;
    }

    private void doSeek(long ms) {
        seeking = true;
        clock.hold(ms * 1000L);
        try {
            if (Build.VERSION.SDK_INT >= 26) mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST);
            else mp.seekTo((int) ms);
        } catch (Exception e) {
            seeking = false;
        }
    }

    private void onComplete() { onComplete(0); }

    /** over — на сколько часы фото уже ушли за его конец: следующее фото начинается с этого места, чтобы не отстать от музыки. */
    private void onComplete(long over) {
        if (idx + 1 < clips().size() && held == idx && prepared && !seeking && wantPlay && !skipping(idx) && !skipping(idx + 1) && continues(clips().get(idx), clips().get(idx + 1))) {
            // тот же файл дальше: не открываем заново, только меняем скорость — без паузы на стыке
            held = ++idx;
            lastPos = offset(idx);
            arm(0);
            applySpeed(true);
            applyVol();
            return;
        }
        if (idx + 1 < clips().size()) {
            int n = idx + 1;
            lastPos = offset(n);
            if (photo(n)) {
                enterPhoto(n, Math.max(0, Math.min(over, clips().get(n).durationUs - 1)));
                lastPos += still.at(nano.getAsLong());
            } else if (held == n && primed) {   // видео уже стоит на первом кадре под фото
                idx = n;
                primed = false;
                arm(0);
                applyVol();
                if (prepared && !seeking) startMp();   // иначе запустится само, когда откроется
            } else if (mp != null && prepared && holds(n)) {   // тот же файл (вырезана пауза, другая скорость): перематываем, не открывая заново
                // обычное видео перематываем на ходу: пауза и новый пуск стоили бы полсекунды на каждом вырезе
                boolean go = !skipping(n) && !skipping(held);
                if (!go) quiet();
                held = idx = n;
                arm(0);
                seekHeld(srcMs(clips().get(n), 0));
                if (go) applySpeed(true);
                applyVol();
            } else {
                openClip(n, 0);
            }
        } else {
            wantPlay = false;
            sound.stop();
            still.stop(nano.getAsLong());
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
        if (photo(idx)) still.run(nano.getAsLong());
        else if (mp == null || idx < 0 || held != idx) seekGlobal(lastPos);
        else if (held == idx && prepared && !seeking && !mp.isPlaying()) startMp();
        audioTick(positionUs());
    }

    public void pause() {
        abandonFocus();
        long p = positionUs();
        wantPlay = false;
        sound.stop();
        still.stop(nano.getAsLong());
        try {
            if (mp != null && prepared && mp.isPlaying()) mp.pause();
        } catch (Exception ignored) { }
        clock.stop(nano.getAsLong());
        pauseAudio();
        lastPos = p;
    }

    public boolean isPlaying() { return wantPlay; }

    public long positionUs() {
        long p = position();
        // запись голоса идёт в тишине
        if (recMute || !wantPlay) sound.stop();
        else if (!sound.tick(p, moving())) applyVol();
        return p;
    }

    private long position() {
        if (photo(idx)) {
            long at = still.at(nano.getAsLong()), len = clips().get(idx).durationUs;
            if (wantPlay && at >= len) {
                onComplete(at - len);
                return lastPos;
            }
            lastPos = offset(idx) + Math.min(at, len);
            if (wantPlay) audioTick(lastPos);
            return lastPos;
        }
        if (idx < 0 || idx >= clips().size() || mp == null || held != idx) return lastPos;
        Clip cur = clips().get(idx);
        if (skipping(idx)) {
            long at = prepared || !wantPlay ? still.at(nano.getAsLong()) : pendingLocalUs;
            if (wantPlay && still.running()) {
                if (at >= cur.durationUs) {
                    onComplete();
                    return lastPos;
                }
                long ms = srcMs(cur, at);
                if (!seeking && Math.abs(ms - shownMs) >= 30) {
                    shownMs = ms;
                    doSeek(ms);
                }
            }
            lastPos = Math.min(total(), offset(idx) + Math.min(at, cur.durationUs));
            if (wantPlay) audioTick(lastPos);
            return lastPos;
        }
        long local;
        try {
            if (prepared) {
                long srcUs = mp.getCurrentPosition() * 1000L;
                local = Math.max(0, cur.map().local(srcUs));
                boolean running = wantPlay && !seeking && mp.isPlaying();
                if (frozen(cur, running)) {
                    seekGlobal(Math.min(total() - 1, offset(idx) + Math.min(local, cur.durationUs - 1)));
                    if (listener != null) listener.onTooFast();
                    return lastPos;
                }
                if (running) {
                    if (cur.curve != null) pace(cur, local, srcUs);
                    clock.run(srcUs, nano.getAsLong(), mpSpeed);
                }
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
    private final Map<Integer, Ducking> duck = new HashMap<>();
    public void refreshDucking() {
        duck.clear();
        List<long[]> speech = Ducking.speechOf(clips(), Project.audios, total());
        for (AudioItem a : Project.audios) if (Ducking.applies(a)) duck.put(a.id, Ducking.of(a, speech));
        sound.refresh();
    }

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
            boolean ours = sound.plays(it);
            if (active && it.muteVideo) mute = true;
            if (ours) active = false;   // эту дорожку играет обработанный звук
            Ducking dk = duck.get(it.id);
            boolean duckIt = dk != null && dk.active();
            if (active && (it.fadeInUs > 0 || it.fadeOutUs > 0 || duckIt || it.hasKeys()) && !recMute) {
                // та же огибающая, что в экспорте: громкость обновляется каждые ~33 мс
                float g = Math.min(1f, it.volPct / 100f) * AudioItem.fadeGain(t - it.startUs, it.endUs(total) - it.startUs, it.fadeInUs, it.fadeOutUs);
                if (it.hasKeys()) g *= AudioItem.keyGain(it.kfT, it.kfV, t - it.startUs);
                if (duckIt) g *= dk.gain(t);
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
                        try { ap.mp.setPlaybackParams(ap.mp.getPlaybackParams().setSpeed(it.speed).setPitch(Project.keepPitch ? 1f : it.speed)); } catch (Throwable ignored) { }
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
        sound.refresh();
        applyVol();
    }

    /** Громкость звука видео: общая × части × точки. Как в экспорте, но плеер не умеет громче 100 %. */
    static float videoGain(float orig, float part, float keys) { return Math.min(1f, orig * part * keys); }

    /** Громкость текущей части изменилась. */
    public void refreshVolume() {
        sound.refresh();
        applyVol();
    }

    private void applyVol() {
        try {
            float part = held >= 0 && held < clips().size() ? clips().get(held).volPct / 100f : 1f;
            boolean ours = held >= 0 && held < clips().size() && sound.plays(clips().get(held));
            float v = (mutedByItem || recMute || ours) ? 0f : videoGain(volOrig, part, vkGain);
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
        sound.close();
        gen++;
        if (mp != null) {
            try { mp.release(); } catch (Exception ignored) { }
            mp = null;
        }
        for (AP ap : aps.values()) releaseAp(ap);
        aps.clear();
    }
}
