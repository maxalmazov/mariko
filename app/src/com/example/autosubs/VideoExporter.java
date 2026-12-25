package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.List;

/**
 * Склейка клипов + наложение субтитров (OpenGL) + микс звука с музыкой.
 * Три этапа: видео -> temp mp4, звук -> temp m4a, сборка в итоговый mp4.
 */
public final class VideoExporter {
    public interface Progress {
        void update(String stage, float frac);
    }

    private static final int RATE = Resampler.OUT_RATE;

    private final Context ctx;
    private final List<Clip> clips;
    private final StyleSettings style;
    private final boolean burn;
    private final List<AudioItem> audios;
    private final List<Sticker> stickers;
    private final int origPct;
    private final AudioItem sound;
    private final Cancel cancel;
    private int bitrateLevel = 1;

    public void setBitrateLevel(int l) { bitrateLevel = Math.max(0, Math.min(2, l)); }

    private boolean hevc;
    /** Язык отдельной дорожки субтитров или null, если она не нужна. */
    private String subLang;

    void setHevc(boolean on) { hevc = on; }

    void setSubtitleTrack(String lang) { subLang = lang; }

    /** Кодер HEVC не запустился: спрашиваем, сохранить ли в H.264. Сами молча не переключаемся. */
    static final class HevcFailed extends IOException {
        HevcFailed(Throwable t) { super("Кодер HEVC не запустился" + (t.getMessage() == null ? "" : ": " + t.getMessage()), t); }
    }

    private int W, H;
    private final int aspectIdx, quality;
    private long[] offFrames;
    private long totalFrames;

    // GL
    private EGLDisplay dpy = EGL14.EGL_NO_DISPLAY;
    private EGLContext eglCtx = EGL14.EGL_NO_CONTEXT;
    private EGLSurface eglSurf = EGL14.EGL_NO_SURFACE;
    /** Шейдер кадра: один для видео (текстура декодера), второй такой же для фото (обычная текстура). */
    private static final class Shader {
        final int kind, prog, mvp, texM, pos, tex, samp, aspect;
        final LookUniforms look;

        Shader(int kind, String frag) {
            this.kind = kind;
            prog = program(Filters.VERT, frag);
            mvp = GLES20.glGetUniformLocation(prog, "uMVP");
            texM = GLES20.glGetUniformLocation(prog, "uTexM");
            samp = GLES20.glGetUniformLocation(prog, "sTex");
            pos = GLES20.glGetAttribLocation(prog, "aPos");
            tex = GLES20.glGetAttribLocation(prog, "aTex");
            aspect = GLES20.glGetUniformLocation(prog, "uAspect");
            look = new LookUniforms(prog);
        }
    }

    private Shader forVideo, forPhoto;
    private int sProg, sPos, sTex, sSamp, sAlpha;
    private int pProg, pMvp, pTexM, pPos, pTex, pSamp, pAlpha, pShape, pFeather, pKeyOn, pKey, pKeySim, pKeySm, pSpill, pAspect, pRawHalf, pRotCS, pCenter, pHalf, pS;
    private LookUniforms pLook;
    private final java.util.HashMap<Integer, Ovl> ovls = new java.util.HashMap<>();
    private final java.util.HashSet<Integer> ovlFailed = new java.util.HashSet<>();
    private final int[] solidTex = new int[2];
    private final FloatBuffer fullPos = buf(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
    private int fps = 30;
    public void setFps(int f) { fps = f <= 0 ? 30 : Math.max(15, Math.min(60, f)); }
    private int subTex;
    private final FloatBuffer quadPos = buf(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
    private final FloatBuffer quadTex = buf(new float[]{0, 0, 1, 0, 0, 1, 1, 1});
    private final FloatBuffer subPos = buf(new float[8]);
    private final FloatBuffer subTexC = buf(new float[]{0, 1, 1, 1, 0, 0, 1, 0});
    private Cue curCue;
    private int curWord = -1;
    private int scX, scY, scW, scH;
    private boolean curHasSub;

    // encoder state
    private MediaCodec venc;
    private MediaMuxer vmux;
    private int vTrack = -1;
    private boolean vStarted = false;
    private StallGuard guard;

    // frame wait
    private final Object frameLock = new Object();
    private boolean frameAvail;

    public VideoExporter(Context ctx, List<Clip> clips, StyleSettings style, boolean burn,
                         List<AudioItem> audios, List<Sticker> stickers, int origVolPct, int aspectIdx, int quality, Cancel cancel) {
        this.aspectIdx = aspectIdx;
        this.quality = quality;
        this.ctx = ctx.getApplicationContext();
        this.clips = clips;
        this.style = style;
        this.burn = burn;
        this.audios = new java.util.ArrayList<>(audios);
        this.stickers = new java.util.ArrayList<>(stickers);
        this.origPct = origVolPct;
        this.sound = Project.videoSound.copy();   // снимок: проект можно править, пока идёт экспорт
        this.cancel = cancel;
    }

    private static FloatBuffer buf(float[] a) {
        FloatBuffer fb = ByteBuffer.allocateDirect(a.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(a).position(0);
        return fb;
    }

    // ======================================================================================
    /** Время без единого кадра от декодера/кодера, после которого считаем, что он завис. */
    static final long STALL_MS = 15_000;

    /**
     * Удаляет рабочую папку экспорта вместе с результатом. Вызывать, когда файл скопирован или больше не нужен.
     * У каждого экспорта своя папка, поэтому проверка и экспорт не удаляют файлы друг друга.
     */
    public static void discard(File result) {
        if (result == null) return;
        File dir = result.getParentFile();
        if (dir != null && "export".equals(dir.getParentFile() == null ? null : dir.getParentFile().getName())) SpeechEngine.deleteRec(dir);
        else result.delete();
    }

    /** Старые рабочие папки экспорта (после вылета приложения). Текущие экспорты моложе maxAgeMs не трогаются. */
    public static void cleanStale(Context c, long maxAgeMs) {
        File[] ds = new File(c.getCacheDir(), "export").listFiles();
        if (ds == null) return;
        long now = System.currentTimeMillis();
        for (File d : ds) if (now - d.lastModified() > maxAgeMs) SpeechEngine.deleteRec(d);
    }

    public File export(Progress p) throws Exception {
        File base = new File(ctx.getCacheDir(), "export");
        if (base.isFile()) base.delete();
        File work = new File(base, "e" + System.currentTimeMillis() + "_" + System.nanoTime() % 100000);
        if (!work.mkdirs()) throw new IOException("Не удалось создать временную папку для экспорта");
        try {
            return exportIn(work, p);
        } catch (Throwable t) {
            SpeechEngine.deleteRec(work);   // незаконченный файл не остаётся в памяти телефона
            throw t;
        }
    }

    private File exportIn(File work, Progress p) throws Exception {

        // начала частей в кадрах звука — от общего времени: округление не копится
        offFrames = new long[clips.size()];
        long us = 0;
        for (int i = 0; i < clips.size(); i++) {
            offFrames[i] = SoundStore.frame(us);
            us += clips.get(i).durationUs;
        }
        totalFrames = SoundStore.frame(us);
        if (totalFrames <= 0) throw new IOException("Нет видео для экспорта");

        p.update("Подготовка звука", 0f);
        SoundStore.Ready ready = SoundStore.get(ctx).prepare(clips, audios, SoundStore.Need.ALL, cancel,
                f -> p.update("Подготовка звука " + Math.round(f * 100) + "%", 0f));
        // файлы открыты до конца экспорта: даже если кэш почистят, они дочитаются
        final SoundMix.Files files = new SoundMix.Files();
        try {
            return exportWith(work, p, ready.isEmpty() ? null : new SoundMix(clips, audios, sound, origPct, ready, files));
        } finally {
            files.close();
        }
    }

    private File exportWith(File work, Progress p, SoundMix mix) throws Exception {
        Clip first = clips.get(0);
        int[] wh = OutputSpec.size(first.effW(), first.effH(), aspectIdx, quality);
        W = wh[0];
        H = wh[1];

        File vtmp = new File(work, "v.mp4");
        try {
            renderVideo(vtmp, p);
        } catch (StallGuard.Stalled t) {   // кодер встал посреди записи: одна новая попытка с начала
            android.util.Log.w("Mariko", "encoder stalled, writing again");
            PerfMon.event("Экспорт: " + t.getMessage() + ", пишу заново");
            vtmp.delete();
            renderVideo(vtmp, p);
        }

        File atmp = null;
        if (mix != null) {
            atmp = new File(work, "a.m4a");
            mixAudio(atmp, mix, p);
        }

        p.update("Сборка файла", 0.97f);
        File fin = new File(work, "out.mp4");
        remux(vtmp, atmp, fin);
        vtmp.delete();
        if (atmp != null) atmp.delete();
        return subLang == null ? fin : addSubtitles(work, fin, p);
    }

    // ============================== ВИДЕО ===============================================
    private void renderVideo(File out, Progress p) throws Exception {
        int bitrate = ExportPlan.bitrate(W, H, fps, bitrateLevel, hevc);
        MediaFormat vf = MediaFormat.createVideoFormat(hevc ? MediaFormat.MIMETYPE_VIDEO_HEVC : MediaFormat.MIMETYPE_VIDEO_AVC, W, H);
        vf.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        vf.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        vf.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        vf.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

        venc = null;
        vmux = null;
        stkTex.clear();   // текстуры прошлой попытки остались в её контексте
        Surface encSurface = null;
        boolean encStarted = false;
        try {
            try {
                if (hevc) {
                    String name = Codecs.encoder(true, W, H, fps);   // тот самый кодер, который обещал этот размер
                    if (name == null) throw new IOException("нет кодера для " + W + "×" + H + ", " + fps + " к/с");
                    venc = MediaCodec.createByCodecName(name);
                } else {
                    venc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
                }
                venc.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            } catch (Throwable t) {
                if (hevc) throw new HevcFailed(t);
                throw new IOException("Телефон не умеет записывать видео " + W + "×" + H + " " + fps + " к/с. Выберите качество ниже.");
            }
            try {
                encSurface = venc.createInputSurface();
                venc.start();
            } catch (Throwable t) {
                if (hevc) throw new HevcFailed(t);
                throw t;
            }
            encStarted = true;
            vmux = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            vTrack = -1;
            vStarted = false;

            initEgl(encSurface);
            initPrograms();
            final MediaCodec enc = venc;
            guard = new StallGuard(STALL_MS, 100, cancel, () -> drainVideo(false), enc::release);

            long lastPts = -1;
            for (int i = 0; i < clips.size(); i++) {
                cancel.check();
                long off = offFrames[i] * 1000000L / RATE;
                lastPts = clips.get(i).photo ? renderPhoto(clips.get(i), off, i, lastPts, p) : renderClip(clips.get(i), off, i, lastPts, p);
            }
            venc.signalEndOfInputStream();
            drainVideo(true);
        } finally {
            if (guard != null) {
                guard.close();
                if (guard.relieved > 0) android.util.Log.w("Mariko", "encoder relieved while a frame waited: " + guard.relieved);
            }
            guard = null;
            // очистка не должна подменять исходную ошибку: каждый шаг отдельно и с проверкой на null
            if (venc != null) {
                if (encStarted) try { venc.stop(); } catch (Throwable ignored) { }
                try { venc.release(); } catch (Throwable ignored) { }
            }
            if (vmux != null) {
                if (vStarted) try { vmux.stop(); } catch (Throwable ignored) { }
                try { vmux.release(); } catch (Throwable ignored) { }
            }
            for (Ovl o : ovls.values()) if (o != null) try { o.release(); } catch (Throwable ignored) { }
            ovls.clear();
            try { releaseEgl(); } catch (Throwable ignored) { }
            if (encSurface != null) try { encSurface.release(); } catch (Throwable ignored) { }
            heldGifs.clear();
        }
    }

    private long renderClip(Clip clip, long offsetUs, int index, long lastPts, Progress p) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        SurfaceTexture st = null;
        Surface decSurface = null;
        HandlerThread ht = null;
        int[] tex = new int[1];
        try {
            ex.setDataSource(ctx, clip.uri, null);
            int track = -1;
            MediaFormat fmt = null;
            track = Media.track(ex, "video/");
            if (track >= 0) fmt = ex.getTrackFormat(track);
            if (track < 0) throw new IOException("В файле «" + clip.name + "» нет видеодорожки");
            ex.selectTrack(track);
            if (clip.srcStartUs > 0) ex.seekTo(clip.srcStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            // поворот применяем сами, поэтому просим декодер его не применять
            fmt.setInteger(MediaFormat.KEY_ROTATION, 0);

            GLES20.glGenTextures(1, tex, 0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0]);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

            ht = new HandlerThread("frames");
            ht.start();
            st = new SurfaceTexture(tex[0]);
            synchronized (frameLock) { frameAvail = false; }
            st.setOnFrameAvailableListener(t -> {
                synchronized (frameLock) {
                    frameAvail = true;
                    frameLock.notifyAll();
                }
            }, new Handler(ht.getLooper()));
            decSurface = new Surface(st);

            dec = Media.openDecoder(fmt, decSurface);
            dec.start();

            // матрица: единичный квадрат -> размер клипа, поворот, сдвиг области кадрирования в центр, вписывание в кадр
            final MovingFrame move = MovingFrame.of(clip, OutputSpec.aspect(clips.get(0).effW(), clips.get(0).effH(), aspectIdx));
            final float cw = move == null ? clip.effW() : (float) move.w, ch = move == null ? clip.effH() : (float) move.h;
            float s = Math.min(W / cw, H / ch);
            float[] mvp = new float[16];
            place(mvp, clip, clip.cropL, clip.cropT, clip.cropR, clip.cropB, s);
            scX = Math.max(0, Math.round((W - cw * s) / 2f));
            scY = Math.max(0, Math.round((H - ch * s) / 2f));
            scW = Math.min(W - 2 * scX, Math.round(cw * s));
            scH = Math.min(H - 2 * scY, Math.round(ch * s));
            float[] texM = new float[16];
            Mask.Place place = Mask.video(clip.rawW, clip.rawH, clip.rot, clip.cropL, clip.cropT, clip.cropR, clip.cropB, s, false);
            final double[] view = new double[4];

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            long clipLimitUs = clip.durationUs;
            final TimeMap time = clip.map();
            curCue = null;
            curWord = -1;
            curHasSub = false;
            long lastOut = System.currentTimeMillis();
            while (!outDone) {
                cancel.check();
                if (System.currentTimeMillis() - lastOut > STALL_MS)
                    throw new IOException("Декодер видео завис на части «" + clip.name + "» (" + Media.describe(fmt) + ")");
                if (!inDone) {
                    int ii = dec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer ib = dec.getInputBuffer(ii);
                        int n = ex.readSampleData(ib, 0);
                        if (n < 0) {
                            dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = dec.dequeueOutputBuffer(info, 10000);
                if (oi < 0) continue;
                lastOut = System.currentTimeMillis();
                boolean render = info.size != 0;
                long local = time.local(info.presentationTimeUs);
                long global = offsetUs + local;
                boolean useFrame = render && local >= 0 && local < clipLimitUs && global > lastPts
                        && (lastPts < 0 || global - lastPts >= Math.max(!time.curved() && clip.speed <= 1.01f ? 0L : 26000L, (long) (1000000.0 / fps * 0.92)));
                dec.releaseOutputBuffer(oi, render);
                if (render) {
                    awaitFrame();
                    if (useFrame) {
                        st.updateTexImage();
                        st.getTransformMatrix(texM);
                        if (move != null) {   // подвижный кадр: своё место у каждого кадра
                            move.at(info.presentationTimeUs, view);
                            final float l = (float) view[0], t = (float) view[1], r = (float) view[2], b = (float) view[3];
                            final float zs = s * (float) move.enlarged(view);
                            place(mvp, clip, l, t, r, b, zs);
                            place = Mask.video(clip.rawW, clip.rawH, clip.rot, l, t, r, b, zs, false);
                        }
                        drawFrame(forVideo, tex[0], mvp, texM, place, clip, index, local, global);
                        EGLExt.eglPresentationTimeANDROID(dpy, eglSurf, global * 1000L);
                        sendFrame();
                        lastPts = global;
                        drainVideo(false);
                        p.update("Кадры: клип " + (index + 1) + "/" + clips.size(),
                                Math.min(1f, global / (totalFrames * 1000000f / RATE)) * 0.8f);
                    } else {
                        st.updateTexImage();   // освободить буфер
                    }
                }
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || local >= clipLimitUs) outDone = true;
            }
            return lastPts;
        } finally {
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Throwable ignored) { }
            if (st != null) st.release();
            if (decSurface != null) decSurface.release();
            if (ht != null) ht.quitSafely();
            if (tex[0] != 0) GLES20.glDeleteTextures(1, tex, 0);
            ex.release();
        }
    }

    /** Место кадра декодера в готовом видео: прямоугольник l, t, r, b (доли повёрнутого кадра) — посередине, в масштабе s. */
    private void place(float[] mvp, Clip c, float l, float t, float r, float b, float s) {
        float cdu = ((l + r) / 2f - 0.5f) * c.dispW(), cdv = ((t + b) / 2f - 0.5f) * c.dispH();
        Matrix.setIdentityM(mvp, 0);
        Matrix.scaleM(mvp, 0, 2f / W, 2f / H, 1f);
        Matrix.translateM(mvp, 0, -cdu * s, cdv * s, 0f);
        Matrix.rotateM(mvp, 0, -c.rot, 0, 0, 1);
        Matrix.scaleM(mvp, 0, s * c.rawW / 2f, s * c.rawH / 2f, 1f);
    }

    /** Часть-фото: кадры рисуем сами, место фото в каждом — из PhotoMotion, как в предпросмотре. */
    private long renderPhoto(Clip clip, long offsetUs, int index, long lastPts, Progress p) throws Exception {
        if (forPhoto == null) forPhoto = new Shader(GLES20.GL_TEXTURE_2D, Filters.stillFrag());
        int[] max = new int[1], tex = new int[1];
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, max, 0);
        p.update("Фото: часть " + (index + 1) + "/" + clips.size(), Math.min(1f, offsetUs / (totalFrames * 1000000f / RATE)) * 0.8f);
        Bitmap bm;
        try {
            bm = PhotoStore.decodeFor(clip, W, H, Math.max(2048, max[0]));
        } catch (Exception e) {
            throw new IOException("Фото «" + clip.name + "»: " + e.getMessage(), e);
        }
        try {
            GLES20.glGenTextures(1, tex, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0]);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bm, 0);
            bm.recycle();
            curCue = null;
            curWord = -1;
            curHasSub = false;
            float[] at = new float[8];
            for (long k = 0; ; k++) {
                cancel.check();
                long local = PhotoMotion.frameUs(k, fps), global = offsetUs + local;
                if (local >= clip.durationUs) break;
                if (global <= lastPts) continue;   // этот миг уже занял последний кадр прошлой части
                PhotoMotion.place(clip, local, W, H, at);
                scX = Math.max(0, Math.round(at[PhotoMotion.DL]));
                scY = Math.max(0, Math.round(H - at[PhotoMotion.DB]));
                scW = Math.min(W - 2 * scX, Math.round(at[PhotoMotion.DR] - at[PhotoMotion.DL]));
                scH = Math.min(H - 2 * scY, Math.round(at[PhotoMotion.DB] - at[PhotoMotion.DT]));
                drawFrame(forPhoto, tex[0], Filters.stillMvp(at[4], at[5], at[6], at[7], W, H), Filters.stillTex(at[0], at[1], at[2], at[3]), Mask.photo(clip, at, W, H), clip, index, local, global);
                EGLExt.eglPresentationTimeANDROID(dpy, eglSurf, global * 1000L);
                sendFrame();
                lastPts = global;
                drainVideo(false);
                p.update("Кадры: часть " + (index + 1) + "/" + clips.size(), Math.min(1f, global / (totalFrames * 1000000f / RATE)) * 0.8f);
            }
            return lastPts;
        } finally {
            if (!bm.isRecycled()) bm.recycle();
            if (tex[0] != 0) GLES20.glDeleteTextures(1, tex, 0);
        }
    }

    private void awaitFrame() throws IOException, InterruptedException {
        synchronized (frameLock) {
            long deadline = System.currentTimeMillis() + 4000;
            while (!frameAvail) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) throw new IOException("Декодер не отдал кадр (формат видео не поддерживается?)");
                frameLock.wait(left);
            }
            frameAvail = false;
        }
    }

    private void drawFrame(Shader sh, int srcTex, float[] mvp0, float[] texM, Mask.Place place, Clip clip, int clipIndex, long localUs, long globalUs) {
        float[] tr = Trans.at(clips, clipIndex, localUs);
        float[] mvp = mvp0;
        float tAmt = Trans.ease(tr[1]);
        if (tr[0] == 3f && tAmt > 0f) {          // слайд
            float[] T = new float[16], R = new float[16];
            Matrix.setIdentityM(T, 0);
            Matrix.translateM(T, 0, tr[2] > 0.5f ? -2f * tAmt : 2f * tAmt, 0f, 0f);
            Matrix.multiplyMM(R, 0, T, 0, mvp0, 0);
            mvp = R;
        } else if (tr[0] == 4f && tAmt > 0f) {   // зум
            float[] T = new float[16], R = new float[16];
            Matrix.setIdentityM(T, 0);
            float k = 1f + 0.35f * tAmt;
            Matrix.scaleM(T, 0, k, k, 1f);
            Matrix.multiplyMM(R, 0, T, 0, mvp0, 0);
            mvp = R;
        }
        GLES20.glViewport(0, 0, W, H);
        GLES20.glClearColor(0f, 0f, 0f, 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
        GLES20.glScissor(scX, scY, Math.max(1, scW), Math.max(1, scH));

        GLES20.glUseProgram(sh.prog);
        GLES20.glUniformMatrix4fv(sh.mvp, 1, false, mvp, 0);
        GLES20.glUniformMatrix4fv(sh.texM, 1, false, texM, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(sh.kind, srcTex);
        GLES20.glUniform1i(sh.samp, 0);
        float[] px = clip.photo ? PhotoMotion.styleSize(clip.dispW(), clip.dispH()) : new float[]{Math.max(1, clip.rawW), Math.max(1, clip.rawH)};
        sh.look.set(clip.filter, clip.filterPct, clip.adj, px[0], px[1]);
        sh.look.mask(clip.mask, place);
        GLES20.glUniform1f(sh.aspect, W / (float) H);
        GLES20.glEnableVertexAttribArray(sh.pos);
        GLES20.glVertexAttribPointer(sh.pos, 2, GLES20.GL_FLOAT, false, 8, quadPos);
        GLES20.glEnableVertexAttribArray(sh.tex);
        GLES20.glVertexAttribPointer(sh.tex, 2, GLES20.GL_FLOAT, false, 8, quadTex);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(sh.pos);
        GLES20.glDisableVertexAttribArray(sh.tex);
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST);

        if (burn) drawSubtitle(clip, localUs, globalUs);
        drawStickers(globalUs);
        if (tAmt > 0f && tr[0] > 0f) {   // затемнение / вспышка / зум: поверх всего кадра
            float a = tr[0] == 2f ? tAmt : tr[0] == 4f ? tAmt * 0.85f : tr[0] == 1f ? tAmt : 0f;
            if (a > 0f) {
                GLES20.glViewport(0, 0, W, H);
                GLES20.glEnable(GLES20.GL_BLEND);
                GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
                GLES20.glUseProgram(sProg);
                GLES20.glUniform1f(sAlpha, a);
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, solidTex[tr[0] == 2f ? 1 : 0]);
                GLES20.glUniform1i(sSamp, 0);
                GLES20.glEnableVertexAttribArray(sPos);
                GLES20.glVertexAttribPointer(sPos, 2, GLES20.GL_FLOAT, false, 8, fullPos);
                GLES20.glEnableVertexAttribArray(sTex);
                GLES20.glVertexAttribPointer(sTex, 2, GLES20.GL_FLOAT, false, 8, quadTex2);
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
                GLES20.glDisableVertexAttribArray(sPos);
                GLES20.glDisableVertexAttribArray(sTex);
                GLES20.glDisable(GLES20.GL_BLEND);
            }
        }
    }

    private void drawSubtitle(Clip clip, long localUs, long globalUs) {
        Cue cue;
        long cl = localUs;
        AudioItem ov = Project.subOverride(audios, globalUs);
        if (ov != null) {   // там, где звучит дорожка со своими субтитрами, показываем их
            cl = globalUs - ov.startUs;
            cue = Project.findCue(ov.cues, cl);
        } else {
            cue = Project.findCue(clip.cues, localUs);
        }
        int word = cue == null ? -1 : cue.activeWord(cl);
        if (cue != curCue || word != curWord) {
            curCue = cue;
            curWord = word;
            curHasSub = false;
            if (cue != null) {
                SubtitleRenderer.Result r = SubtitleRenderer.render(cue.text, style, W, H, word, cue.marks());
                if (r != null) {
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, subTex);
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, r.bmp, 0);
                    float x0 = r.x * 2f / W - 1f, x1 = (r.x + r.bmp.getWidth()) * 2f / W - 1f;
                    float yt = 1f - r.y * 2f / H, yb = 1f - (r.y + r.bmp.getHeight()) * 2f / H;
                    subPos.position(0);
                    subPos.put(new float[]{x0, yb, x1, yb, x0, yt, x1, yt});
                    subPos.position(0);
                    r.bmp.recycle();
                    curHasSub = true;
                }
            }
        }
        if (curHasSub) {
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glUseProgram(sProg);
            GLES20.glUniform1f(sAlpha, 1f);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, subTex);
            GLES20.glUniform1i(sSamp, 0);
            GLES20.glEnableVertexAttribArray(sPos);
            GLES20.glVertexAttribPointer(sPos, 2, GLES20.GL_FLOAT, false, 8, subPos);
            GLES20.glEnableVertexAttribArray(sTex);
            GLES20.glVertexAttribPointer(sTex, 2, GLES20.GL_FLOAT, false, 8, subTexC);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(sPos);
            GLES20.glDisableVertexAttribArray(sTex);
            GLES20.glDisable(GLES20.GL_BLEND);
        }
    }

    private final java.util.HashMap<String, int[]> stkTex = new java.util.HashMap<>();
    private final java.util.HashMap<String, StickerStore.GifAnim> heldGifs = new java.util.HashMap<>();
    private final FloatBuffer stkPos = buf(new float[8]);
    private final float[] anim4 = new float[4], title3 = new float[3];

    private void drawStickers(long globalUs) {
        float[] ev = new float[5];
        for (Sticker st : stickers) {
            if (globalUs < st.startUs || globalUs >= st.endUs) continue;
            st.eval(globalUs - st.startUs, ev);
            if (StickerStore.isOverlay(st.key)) {
                try {
                    drawOverlay(st, globalUs, ev);
                } catch (Throwable t) {
                    ovlFailed.add(StickerStore.overlayId(st.key));
                }
                continue;
            }
            int px = StickerStore.bucket(st.key, Math.round(ev[2] * W));
            long tl = globalUs - st.startUs;
            // GIF держим сами на всё время экспорта: его не вытеснит кэш и не будет пустой заглушки
            StickerStore.GifAnim ga = null;
            if (st.key.startsWith("g:")) {
                ga = heldGifs.get(st.key);
                if (ga == null) {
                    try {
                        ga = StickerStore.gifBlocking(st.key);
                        heldGifs.put(st.key, ga);
                    } catch (Exception e) {
                        continue;   // файл GIF пропал или испорчен: стикер пропускаем, экспорт продолжается
                    }
                }
            }
            int fi = ga != null ? ga.index(tl) : StickerStore.frameIndex(st.key, tl);
            // одна текстура на стикер: раньше при изменении размера по ключам на каждый кадр создавалась новая
            String ck = String.valueOf(st.id);
            int[] t = stkTex.get(ck);
            if (t == null || t[3] != fi || t[4] != px) {
                Bitmap bm = ga != null ? ga.frame(tl) : StickerStore.frame(st.key, px, tl);
                if (t == null) {
                    int[] id = new int[1];
                    GLES20.glGenTextures(1, id, 0);
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0]);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                    t = new int[]{id[0], 0, 0, -1, -1};
                    stkTex.put(ck, t);
                }
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bm, 0);
                t[1] = bm.getWidth();
                t[2] = bm.getHeight();
                t[3] = fi;
                t[4] = px;
            }
            StickerStore.anim(st.anim, tl, anim4);
            TitleAnimation.look(st.appear, st.appearUs, tl, st.endUs - st.startUs, title3);
            if (title3[0] <= 0.001f) continue;
            float w = ev[2] * W * anim4[2], h = w * t[2] / t[1];
            double a = -Math.toRadians(ev[3] + anim4[3]);   // положительный угол — по часовой стрелке, как в предпросмотре
            float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
            float cx = ev[0] * W + anim4[0] * h, cy = ev[1] * H + anim4[1] * h + title3[2] * H;
            w *= title3[1];
            h *= title3[1];
            float[] lx = {-w / 2, w / 2, -w / 2, w / 2}, ly = {h / 2, h / 2, -h / 2, -h / 2};   // порядок: ЛВ ПВ ЛН ПН
            float[] o = new float[8];
            for (int i = 0; i < 4; i++) {
                float rx = lx[i] * cs - ly[i] * sn, ry = lx[i] * sn + ly[i] * cs;   // ry вверх
                float px2 = cx + rx, py2 = cy - ry;                                   // экранные пиксели, y вниз
                o[i * 2] = px2 * 2f / W - 1f;
                o[i * 2 + 1] = 1f - py2 * 2f / H;
            }
            stkPos.position(0);
            stkPos.put(o);
            stkPos.position(0);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glUseProgram(sProg);
            GLES20.glUniform1f(sAlpha, Math.max(0f, Math.min(1f, ev[4])) * title3[0]);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
            GLES20.glUniform1i(sSamp, 0);
            GLES20.glEnableVertexAttribArray(sPos);
            GLES20.glVertexAttribPointer(sPos, 2, GLES20.GL_FLOAT, false, 8, stkPos);
            GLES20.glEnableVertexAttribArray(sTex);
            GLES20.glVertexAttribPointer(sTex, 2, GLES20.GL_FLOAT, false, 8, quadTex2);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(sPos);
            GLES20.glDisableVertexAttribArray(sTex);
            GLES20.glDisable(GLES20.GL_BLEND);
        }
    }

    static final String PIP_VERT = Filters.VERT
            .replace("varying vec2 vTex; varying vec2 vScr;", "varying vec2 vTex; varying vec2 vScr; varying vec2 vLoc;")
            .replace("vScr = gl_Position.xy * 0.5 + 0.5;", "vScr = gl_Position.xy * 0.5 + 0.5; vLoc = aPos.xy;");
    static final String PIP_FRAG = Filters.FRAG
            .replace("varying vec2 vTex; varying vec2 vScr;", "varying vec2 vTex; varying vec2 vScr; varying vec2 vLoc; uniform float uAlpha; uniform int uShape;\n"
                    + "uniform vec2 uRawHalf; uniform vec2 uRotCS; uniform vec2 uCenter; uniform vec2 uHalf; uniform float uS;\n"
                    + "uniform float uFeather; uniform int uKeyOn; uniform vec2 uKey; uniform float uKeySim; uniform float uKeySm; uniform float uSpill;")
            .replace("gl_FragColor = vec4(c * maskA(), 1.0);",
                    // координаты точки в «физических» пикселях кадра после поворота видео, относительно центра области кадрирования
                    "vec2 pr = vLoc * uRawHalf;\n"
                            + "  vec2 pd = vec2(pr.x * uRotCS.x + pr.y * uRotCS.y, -pr.x * uRotCS.y + pr.y * uRotCS.x) - uCenter;\n"
                            // те же формулы, что в Keying.sdf / maskAlpha / keyAlpha / spill
                            + "  float dist;\n"
                            + "  if (uShape == 2) { dist = length(pd) - min(uHalf.x, uHalf.y); }\n"
                            + "  else { float rr = uShape == 1 ? 0.12 * min(uHalf.x, uHalf.y) * 2.0 : 0.0; vec2 dd = abs(pd) - (uHalf - vec2(rr));\n"
                            + "    dist = length(max(dd, 0.0)) + min(max(dd.x, dd.y), 0.0) - rr; }\n"
                            + "  float am = clamp(0.5 - dist * uS, 0.0, 1.0);\n"
                            + "  if (uFeather > 0.0) { float fe = uFeather * min(uHalf.x, uHalf.y); am *= smoothstep(0.0, 1.0, clamp(-dist / fe, 0.0, 1.0)); }\n"
                            + "  if (uKeyOn == 1) {\n"
                            + "    vec2 cc = vec2(dot(orig, vec3(-0.168736, -0.331264, 0.5)), dot(orig, vec3(0.5, -0.418688, -0.081312)));\n"
                            + "    float kd = length(cc - uKey);\n"
                            + "    am *= smoothstep(uKeySim, uKeySim + uKeySm, kd);\n"
                            + "    float sp = (1.0 - smoothstep(uKeySim, uKeySim + uKeySm + 0.15, kd)) * uSpill;\n"
                            + "    c = mix(c, vec3(dot(c, vec3(0.299, 0.587, 0.114))), sp);\n"
                            + "  }\n"
                            + "  gl_FragColor = vec4(c, 1.0) * (am * maskA() * uAlpha);");

    /** Окошко с видео: свой декодер, кадры берутся по времени проекта. */
    private void drawOverlay(Sticker st, long globalUs, float[] ev) throws Exception {
        int id = StickerStore.overlayId(st.key), shape = StickerStore.overlayShape(st.key);
        if (ovlFailed.contains(id)) return;
        AudioItem a = null;
        for (AudioItem x : audios) if (x.id == id) a = x;
        if (a == null) return;
        long tl = globalUs - st.startUs;
        if (a.loop && a.durUs > 0) tl = tl % a.durUs;
        Ovl o = ovls.get(id);
        long srcT = a.inUs + Math.round(Math.min(tl, Math.max(0, a.durUs - 1)) * (double) a.speed);
        if (o != null && o.needsRestart(srcT)) {
            o.release();
            ovls.remove(id);
            o = null;
        }
        if (o == null) {
            o = new Ovl(a.uri, a.inUs);
            ovls.put(id, o);
        }
        if (!o.advanceTo(srcT)) return;
        StickerStore.anim(st.anim, globalUs - st.startUs, anim4);
        int dw = o.rot % 180 == 0 ? o.rawW : o.rawH, dh = o.rot % 180 == 0 ? o.rawH : o.rawW;
        float cw = Math.max(2f, (a.cropR - a.cropL) * dw), ch = Math.max(2f, (a.cropB - a.cropT) * dh);
        float cdx = ((a.cropL + a.cropR) / 2f - 0.5f) * dw, cdy = (0.5f - (a.cropT + a.cropB) / 2f) * dh;
        float base = shape == 2 ? Math.min(cw, ch) : cw;
        float s = ev[2] * anim4[2] * W / base;
        float hpx = s * (shape == 2 ? Math.min(cw, ch) : ch);
        float[] m = new float[16];
        Matrix.setIdentityM(m, 0);
        Matrix.scaleM(m, 0, 2f / W, 2f / H, 1f);
        Matrix.translateM(m, 0, ev[0] * W - W / 2f, H / 2f - ev[1] * H - anim4[1] * hpx, 0f);
        Matrix.rotateM(m, 0, -(ev[3] + anim4[3]), 0, 0, 1);
        Matrix.scaleM(m, 0, s, s, 1f);
        Matrix.translateM(m, 0, -cdx, -cdy, 0f);
        Matrix.rotateM(m, 0, -o.rot, 0, 0, 1);
        Matrix.scaleM(m, 0, o.rawW / 2f, o.rawH / 2f, 1f);
        GLES20.glViewport(0, 0, W, H);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glUseProgram(pProg);
        GLES20.glUniformMatrix4fv(pMvp, 1, false, m, 0);
        GLES20.glUniformMatrix4fv(pTexM, 1, false, o.texM, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, o.tex[0]);
        GLES20.glUniform1i(pSamp, 0);
        GLES20.glUniform1f(pAlpha, Math.max(0f, Math.min(1f, ev[4])));
        GLES20.glUniform1i(pShape, shape);
        double rr = Math.toRadians(o.rot);
        GLES20.glUniform2f(pRawHalf, o.rawW / 2f, o.rawH / 2f);
        GLES20.glUniform2f(pRotCS, (float) Math.cos(rr), (float) Math.sin(rr));
        GLES20.glUniform2f(pCenter, cdx, cdy);
        GLES20.glUniform2f(pHalf, cw / 2f, ch / 2f);
        GLES20.glUniform1f(pS, s);
        GLES20.glUniform1f(pFeather, a.feather / 100f);
        GLES20.glUniform1i(pKeyOn, a.keyOn ? 1 : 0);
        float kr = ((a.keyColor >> 16) & 255) / 255f, kg = ((a.keyColor >> 8) & 255) / 255f, kb = (a.keyColor & 255) / 255f;
        GLES20.glUniform2f(pKey, Keying.cb(kr, kg, kb), Keying.cr(kr, kg, kb));
        GLES20.glUniform1f(pKeySim, Keying.sim(a.keySim));
        GLES20.glUniform1f(pKeySm, Keying.smooth(a.keySmooth));
        GLES20.glUniform1f(pSpill, Keying.clamp01(a.keySpill / 100f));
        pLook.set(a.filter, a.filterPct, a.adj, o.rawW, o.rawH);
        pLook.mask(a.mask, Mask.video(o.rawW, o.rawH, o.rot, a.cropL, a.cropT, a.cropR, a.cropB, s, shape == 2));
        GLES20.glUniform1f(pAspect, W / (float) H);
        GLES20.glEnableVertexAttribArray(pPos);
        GLES20.glVertexAttribPointer(pPos, 2, GLES20.GL_FLOAT, false, 8, quadPos);
        GLES20.glEnableVertexAttribArray(pTex);
        GLES20.glVertexAttribPointer(pTex, 2, GLES20.GL_FLOAT, false, 8, quadTex);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(pPos);
        GLES20.glDisableVertexAttribArray(pTex);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    /** Декодер видео для окошка: отдаёт последний кадр, время которого уже наступило. */
    private final class Ovl {
        final MediaExtractor ex = new MediaExtractor();
        MediaCodec dec;
        SurfaceTexture stex;
        Surface surf;
        HandlerThread ht;
        final int[] tex = new int[1];
        final Object lk = new Object();
        boolean avail;
        int rawW, rawH, rot;
        final float[] texM = new float[16];
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean inDone, eos, any;
        int pend = -1;
        long pendPts, shownPts = -1;

        Ovl(android.net.Uri uri, long inUs) throws Exception {
            ex.setDataSource(ctx, uri, null);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (i == Media.track(ex, "video/")) { track = i; fmt = f; break; }
            }
            if (track < 0) throw new IOException("В файле нет видео");
            ex.selectTrack(track);
            if (inUs > 0) ex.seekTo(inUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            rawW = fmt.getInteger(MediaFormat.KEY_WIDTH);
            rawH = fmt.getInteger(MediaFormat.KEY_HEIGHT);
            rot = fmt.containsKey(MediaFormat.KEY_ROTATION) ? fmt.getInteger(MediaFormat.KEY_ROTATION) : 0;
            fmt.setInteger(MediaFormat.KEY_ROTATION, 0);
            GLES20.glGenTextures(1, tex, 0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0]);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            ht = new HandlerThread("ovl");
            ht.start();
            stex = new SurfaceTexture(tex[0]);
            stex.setOnFrameAvailableListener(t -> {
                synchronized (lk) {
                    avail = true;
                    lk.notifyAll();
                }
            }, new Handler(ht.getLooper()));
            surf = new Surface(stex);
            dec = Media.openDecoder(fmt, surf);
            dec.start();
        }

        boolean needsRestart(long tUs) {
            return shownPts >= 0 && tUs + 500000L < shownPts;
        }

        boolean advanceTo(long tUs) throws Exception {
            int spins = 0;
            while (true) {
                cancel.check();
                if (pend < 0) {
                    if (eos) break;
                    for (int k = 0; k < 6 && !inDone; k++) {
                        int ii = dec.dequeueInputBuffer(0);
                        if (ii < 0) break;
                        ByteBuffer ib = dec.getInputBuffer(ii);
                        int n = ex.readSampleData(ib, 0);
                        if (n < 0) {
                            dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                    int oi = dec.dequeueOutputBuffer(info, 10000);
                    if (oi < 0) {
                        if (++spins > 200) break;
                        continue;
                    }
                    spins = 0;
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        eos = true;
                        dec.releaseOutputBuffer(oi, false);
                        break;
                    }
                    if (info.size == 0) {
                        dec.releaseOutputBuffer(oi, false);
                        continue;
                    }
                    pend = oi;
                    pendPts = info.presentationTimeUs;
                }
                if (pendPts <= tUs + 1000L) {
                    long pts = pendPts;
                    dec.releaseOutputBuffer(pend, true);
                    pend = -1;
                    synchronized (lk) {
                        long deadline = System.currentTimeMillis() + 4000;
                        while (!avail) {
                            long left = deadline - System.currentTimeMillis();
                            if (left <= 0) throw new IOException("Декодер окошка не отдал кадр");
                            lk.wait(left);
                        }
                        avail = false;
                    }
                    stex.updateTexImage();
                    stex.getTransformMatrix(texM);
                    shownPts = pts;
                    any = true;
                } else {
                    break;
                }
            }
            return any;
        }

        void release() {
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Throwable ignored) { }
            if (stex != null) stex.release();
            if (surf != null) surf.release();
            if (ht != null) ht.quitSafely();
            if (tex[0] != 0) GLES20.glDeleteTextures(1, tex, 0);
            ex.release();
        }
    }

    private final FloatBuffer quadTex2 = buf(new float[]{0, 0, 1, 0, 0, 1, 1, 1});   // верх-лево .. низ-право (изображение сверху вниз)

    /** Отдаёт кадр кодеру. Вызов ждёт свободного места без срока, поэтому идёт под присмотром. */
    private void sendFrame() throws Exception {
        guard.call(() -> EGL14.eglSwapBuffers(dpy, eglSurf));
    }

    /** Забирает готовое у кодера. true — что-то было. */
    private boolean drainVideo(boolean end) throws IOException {
        boolean any = false;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        int idle = 0;
        while (true) {
            int idx;
            try {
                idx = venc.dequeueOutputBuffer(info, end ? 10000 : 0);
            } catch (IllegalStateException e) {
                if (hevc && !vStarted) throw new HevcFailed(e);   // сломался, не выдав ни одного кадра
                throw e;
            }
            if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!end) return any;
                cancel.check();
                if (++idle > 3000) throw new StallGuard.Stalled("Кодер видео завис");
            } else if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                vTrack = vmux.addTrack(venc.getOutputFormat());
                vmux.start();
                vStarted = true;
            } else if (idx >= 0) {
                idle = 0;
                any = true;
                ByteBuffer b = venc.getOutputBuffer(idx);
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                if (info.size > 0 && vStarted) {
                    b.position(info.offset);
                    b.limit(info.offset + info.size);
                    vmux.writeSampleData(vTrack, b, info);
                }
                venc.releaseOutputBuffer(idx, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return true;
            }
        }
    }

    // ============================== EGL / шейдеры =======================================
    private void initEgl(Surface surface) {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2];
        if (!EGL14.eglInitialize(dpy, v, 0, v, 1)) throw new RuntimeException("EGL не инициализирован");
        int[] attribs = {
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142, 1,   // EGL_RECORDABLE_ANDROID
                EGL14.EGL_NONE};
        EGLConfig[] cfg = new EGLConfig[1];
        int[] n = new int[1];
        EGL14.eglChooseConfig(dpy, attribs, 0, cfg, 0, 1, n, 0);
        if (n[0] <= 0) throw new RuntimeException("Нет подходящей конфигурации EGL");
        eglCtx = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        eglSurf = EGL14.eglCreateWindowSurface(dpy, cfg[0], surface, new int[]{EGL14.EGL_NONE}, 0);
        if (!EGL14.eglMakeCurrent(dpy, eglSurf, eglSurf, eglCtx)) throw new RuntimeException("eglMakeCurrent не удался");
    }

    private void releaseEgl() {
        if (dpy != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (eglSurf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, eglSurf);
            if (eglCtx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, eglCtx);
            EGL14.eglReleaseThread();
            EGL14.eglTerminate(dpy);
        }
        dpy = EGL14.EGL_NO_DISPLAY;
        eglCtx = EGL14.EGL_NO_CONTEXT;
        eglSurf = EGL14.EGL_NO_SURFACE;
    }

    private void initPrograms() {
        forVideo = new Shader(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, Filters.FRAG);
        forPhoto = null;   // понадобится — соберём

        sProg = program(
                "attribute vec2 aPos; attribute vec2 aTex; varying vec2 vTex;"
                        + "void main(){ gl_Position = vec4(aPos, 0.0, 1.0); vTex = aTex; }",
                "precision mediump float; varying vec2 vTex; uniform sampler2D sTex; uniform float uAlpha;"
                        + "void main(){ gl_FragColor = texture2D(sTex, vTex) * uAlpha; }");
        sSamp = GLES20.glGetUniformLocation(sProg, "sTex");
        sAlpha = GLES20.glGetUniformLocation(sProg, "uAlpha");
        GLES20.glGenTextures(2, solidTex, 0);
        for (int i = 0; i < 2; i++) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, solidTex[i]);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
            byte v = (byte) (i == 0 ? 0 : 255);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE,
                    ByteBuffer.wrap(new byte[]{v, v, v, (byte) 255}));
        }
        sPos = GLES20.glGetAttribLocation(sProg, "aPos");
        sTex = GLES20.glGetAttribLocation(sProg, "aTex");

        pProg = program(PIP_VERT, PIP_FRAG);
        pMvp = GLES20.glGetUniformLocation(pProg, "uMVP");
        pTexM = GLES20.glGetUniformLocation(pProg, "uTexM");
        pSamp = GLES20.glGetUniformLocation(pProg, "sTex");
        pAlpha = GLES20.glGetUniformLocation(pProg, "uAlpha");
        pShape = GLES20.glGetUniformLocation(pProg, "uShape");
        pRawHalf = GLES20.glGetUniformLocation(pProg, "uRawHalf");
        pRotCS = GLES20.glGetUniformLocation(pProg, "uRotCS");
        pCenter = GLES20.glGetUniformLocation(pProg, "uCenter");
        pHalf = GLES20.glGetUniformLocation(pProg, "uHalf");
        pS = GLES20.glGetUniformLocation(pProg, "uS");
        pFeather = GLES20.glGetUniformLocation(pProg, "uFeather");
        pKeyOn = GLES20.glGetUniformLocation(pProg, "uKeyOn");
        pKey = GLES20.glGetUniformLocation(pProg, "uKey");
        pKeySim = GLES20.glGetUniformLocation(pProg, "uKeySim");
        pKeySm = GLES20.glGetUniformLocation(pProg, "uKeySm");
        pSpill = GLES20.glGetUniformLocation(pProg, "uSpill");
        pLook = new LookUniforms(pProg);
        pAspect = GLES20.glGetUniformLocation(pProg, "uAspect");
        pPos = GLES20.glGetAttribLocation(pProg, "aPos");
        pTex = GLES20.glGetAttribLocation(pProg, "aTex");

        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        subTex = t[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, subTex);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
    }

    private static int program(String vs, String fs) {
        int v = shader(GLES20.GL_VERTEX_SHADER, vs), f = shader(GLES20.GL_FRAGMENT_SHADER, fs);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("Ошибка шейдера: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("Ошибка шейдера: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    // ============================== ЗВУК ================================================
    private void mixAudio(File out, SoundMix mix, Progress p) throws Exception {
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 160000);
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 65536);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        MediaMuxer mux = null;
        boolean started = false;
        try {
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();
            mux = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            final int CH = 4096;
            byte[] outb = new byte[CH * 4];
            short[] pcm = new short[CH * 2];
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long pos = 0;
            int track = -1;
            boolean inDone = false, outDone = false;
            long lastOut = System.currentTimeMillis();
            while (!outDone) {
                cancel.check();
                if (System.currentTimeMillis() - lastOut > STALL_MS) throw new IOException("Кодер звука завис");
                if (!inDone) {
                    int ii = enc.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer ib = enc.getInputBuffer(ii);
                        ib.clear();
                        long remain = totalFrames - pos;
                        long pts = pos * 1000000L / RATE;
                        if (remain <= 0) {
                            enc.queueInputBuffer(ii, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            int n = (int) Math.min(Math.min(remain, CH), ib.capacity() / 4);
                            mix.render(pos, n, true, true, pcm);
                            for (int k = 0; k < n * 2; k++) {
                                outb[k * 2] = (byte) pcm[k];
                                outb[k * 2 + 1] = (byte) (pcm[k] >> 8);
                            }
                            ib.put(outb, 0, n * 4);
                            enc.queueInputBuffer(ii, 0, n * 4, pts, 0);
                            pos += n;
                            p.update("Звук", 0.8f + 0.17f * (pos / (float) totalFrames));
                        }
                    }
                }
                int oi = enc.dequeueOutputBuffer(info, 10000);
                if (oi >= 0 || oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) lastOut = System.currentTimeMillis();
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.getOutputFormat());
                    mux.start();
                    started = true;
                } else if (oi >= 0) {
                    ByteBuffer b = enc.getOutputBuffer(oi);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                    if (info.size > 0 && started) {
                        b.position(info.offset);
                        b.limit(info.offset + info.size);
                        mux.writeSampleData(track, b, info);
                    }
                    enc.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
        } finally {
            try { enc.stop(); } catch (Throwable ignored) { }
            try { enc.release(); } catch (Throwable ignored) { }
            try { if (started) mux.stop(); } catch (Throwable ignored) { }
            try { if (mux != null) mux.release(); } catch (Throwable ignored) { }
        }
    }

    // ============================== СБОРКА ==============================================
    /** Добавляет субтитры отдельной дорожкой: MediaMuxer этого не умеет, поэтому встроенным FFmpeg, без перекодирования. */
    private File addSubtitles(File work, File video, Progress p) throws Exception {
        List<Cue> lines = TimedText.lines(clips, audios);
        if (lines.isEmpty()) return video;
        File vtt = new File(work, "subs.vtt"), out = new File(work, "out_subs.mp4");
        try (java.io.FileOutputStream os = new java.io.FileOutputStream(vtt)) {
            os.write(TimedText.vtt(lines).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        p.update("Дорожка субтитров", 0.98f);
        String err = Convert.run(TimedText.command(video.getPath(), vtt.getPath(), subLang, out.getPath()), cancel);
        if (err != null || out.length() == 0) throw new IOException("Не удалось добавить дорожку субтитров. " + (err == null ? "" : err));
        try (RandomAccessFile f = new RandomAccessFile(out, "rw")) {
            if (TimedText.switchOff(f) != 1) throw new IOException("В готовом файле нет дорожки субтитров");
        }
        video.delete();
        return out;
    }

    private void remux(File video, File audio, File out) throws IOException {
        MediaMuxer mux = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        MediaExtractor ve = new MediaExtractor();
        MediaExtractor ae = null;
        try {
            ve.setDataSource(video.getPath());
            int vsrc = firstTrack(ve, "video/");
            ve.selectTrack(vsrc);
            int vt = mux.addTrack(ve.getTrackFormat(vsrc));
            int at = -1;
            if (audio != null) {
                ae = new MediaExtractor();
                ae.setDataSource(audio.getPath());
                int asrc = firstTrack(ae, "audio/");
                ae.selectTrack(asrc);
                at = mux.addTrack(ae.getTrackFormat(asrc));
            }
            mux.start();
            copy(ve, mux, vt);
            if (ae != null) copy(ae, mux, at);
            mux.stop();
        } finally {
            ve.release();
            if (ae != null) ae.release();
            mux.release();
        }
    }

    private static int firstTrack(MediaExtractor e, String prefix) throws IOException {
        for (int i = 0; i < e.getTrackCount(); i++) {
            String m = e.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith(prefix)) return i;
        }
        throw new IOException("Нет дорожки " + prefix);
    }

    private static void copy(MediaExtractor e, MediaMuxer m, int track) {
        ByteBuffer b = ByteBuffer.allocateDirect(8 * 1024 * 1024);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            b.clear();
            int n = e.readSampleData(b, 0);
            if (n < 0) break;
            info.set(0, n, e.getSampleTime(), (e.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                    ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
            m.writeSampleData(track, b, info);
            e.advance();
        }
    }
}
