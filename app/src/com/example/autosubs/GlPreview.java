package com.example.autosubs;

import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Предпросмотр с эффектами, которых нет у обычного окна (стилизации, светлые и тени): кадры плеера идут в OES-текстуру, шейдер рисует их
 * в SurfaceTexture окна предпросмотра. Тот же шейдер (Filters.FRAG), что и при экспорте.
 */
public final class GlPreview {
    private final SurfaceTexture target;
    private final HandlerThread ht = new HandlerThread("glpreview");
    private Handler h;
    private EGLDisplay dpy = EGL14.EGL_NO_DISPLAY;
    private EGLContext ctx = EGL14.EGL_NO_CONTEXT;
    private EGLSurface surf = EGL14.EGL_NO_SURFACE;
    private Surface targetSurface;
    private SurfaceTexture in;
    private Surface inSurface;
    private int prog, tex, aPos, aTex, uMvp, uTexM, uAspect, uSamp;
    private LookUniforms look;
    private final FloatBuffer pos = buf(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
    private final FloatBuffer tc = buf(new float[]{0, 0, 1, 0, 0, 1, 1, 1});
    private final float[] texM = new float[16];
    private final float[] mvp = new float[16];
    private volatile boolean released;
    /** true — рисуем фото (обычная картинка), а не кадры плеера. */
    private final boolean still;
    private final int kind;
    private boolean haveFrame;
    private int width = 1, height = 1;
    // параметры (читаются в потоке GL)
    private volatile int filter, strengthPct = 100, dispW = 1080, dispH = 1920;
    private volatile int[] adj = new int[Tone.SIZE];
    private volatile Mask mask = new Mask();
    private volatile float[] crop = {0, 0, 1, 1};
    /** Подвижный кадр части или null; clock говорит, какое место файла на пришедшем кадре. */
    private volatile MovingFrame move;
    private FrameClock clock;
    private long shownUs;
    private final double[] view = new double[4];
    private final float[] viewM = new float[16];
    private Mask.Place place;   // у фото место приходит вместе с картинкой

    private static FloatBuffer buf(float[] a) {
        FloatBuffer fb = ByteBuffer.allocateDirect(a.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(a).position(0);
        return fb;
    }

    public GlPreview(SurfaceTexture target, int w, int h) { this(target, w, h, false); }

    GlPreview(SurfaceTexture target, int w, int h, boolean still) {
        this.still = still;
        this.kind = still ? GLES20.GL_TEXTURE_2D : GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
        this.target = target;
        this.width = Math.max(1, w);
        this.height = Math.max(1, h);
    }

    /** Результат запуска приходит на главный поток. */
    public interface Callback {
        void onReady(Surface playerSurface);
        void onError(Exception e);
    }

    private final Handler main = new Handler(android.os.Looper.getMainLooper());
    private boolean started;

    /**
     * Запускает GL-поток и сразу возвращается: главный поток не ждёт инициализации EGL
     * (раньше ждал до 4 с). Ответ — через callback на главном потоке. После release() ответа не будет.
     */
    public void start(final Callback cb) {
        if (started || released) return;
        started = true;
        ht.start();
        h = new Handler(ht.getLooper());
        h.post(() -> {
            try {
                init();
                if (released) return;   // release() уже поставил очистку в очередь после нас
                final Surface s = inSurface;
                main.post(() -> { if (!released) cb.onReady(s); });
            } catch (final Exception e) {
                cleanupGl();             // частично созданные EGL-объекты не должны остаться
                released = true;
                ht.quitSafely();
                main.post(() -> cb.onError(e));
            }
        });
    }

    private void init() throws Exception {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2];
        if (!EGL14.eglInitialize(dpy, v, 0, v, 1)) throw new Exception("EGL");
        int[] attribs = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE};
        EGLConfig[] cfg = new EGLConfig[1];
        int[] n = new int[1];
        EGL14.eglChooseConfig(dpy, attribs, 0, cfg, 0, 1, n, 0);
        if (n[0] <= 0) throw new Exception("EGL config");
        ctx = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        targetSurface = new Surface(target);
        surf = EGL14.eglCreateWindowSurface(dpy, cfg[0], targetSurface, new int[]{EGL14.EGL_NONE}, 0);
        if (surf == null || surf == EGL14.EGL_NO_SURFACE) throw new Exception("EGL surface");
        if (!EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) throw new Exception("eglMakeCurrent");

        prog = link(Filters.VERT, still ? Filters.stillFrag() : Filters.FRAG);
        aPos = GLES20.glGetAttribLocation(prog, "aPos");
        aTex = GLES20.glGetAttribLocation(prog, "aTex");
        uMvp = GLES20.glGetUniformLocation(prog, "uMVP");
        uTexM = GLES20.glGetUniformLocation(prog, "uTexM");
        look = new LookUniforms(prog);
        uAspect = GLES20.glGetUniformLocation(prog, "uAspect");
        uSamp = GLES20.glGetUniformLocation(prog, "sTex");
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        tex = t[0];
        GLES20.glBindTexture(kind, tex);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        android.opengl.Matrix.setIdentityM(mvp, 0);
        if (still) return;
        in = new SurfaceTexture(tex);
        in.setOnFrameAvailableListener(st -> {
            if (released) return;
            h.post(() -> {
                if (released) return;
                try {
                    in.updateTexImage();
                    in.getTransformMatrix(texM);
                    haveFrame = true;
                    if (clock != null) {
                        shownUs = clock.at(in.getTimestamp(), System.nanoTime());
                        clock.seenNs = System.nanoTime();
                    }
                    draw();
                } catch (Throwable ignored) { }
            });
        }, h);
        inSurface = new Surface(in);
    }

    public void setSize(int w, int hh) {
        width = Math.max(1, w);
        height = Math.max(1, hh);
        redraw();
    }

    void setClock(FrameClock c) { clock = c; }

    /** Вид части целиком: фильтр или стиль, коррекция, маска. dw×dh — размер картинки в точках, m — подвижный кадр или null. */
    void setLook(Clip c, int dw, int dh, MovingFrame m) {
        move = m;
        filter = c.filter;
        strengthPct = c.filterPct;
        adj = c.adj.clone();
        mask = c.mask.copy();
        crop = new float[]{c.cropL, c.cropT, c.cropR, c.cropB};
        dispW = Math.max(1, dw);
        dispH = Math.max(1, dh);
        redraw();
    }

    public void redraw() {
        if (h == null || released || still) return;   // фото рисует setStill
        h.post(() -> {
            if (!released && haveFrame) draw();
        });
    }

    private android.graphics.Bitmap loaded;   // что сейчас в текстуре

    /** Фото и его место в кадре W×H (см. PhotoMotion.place). */
    void setStill(final android.graphics.Bitmap b, final float[] p, final Mask.Place pl, final int W, final int H) {
        if (h == null || released || b == null) return;
        h.removeCallbacksAndMessages(this);   // не успели нарисовать прошлое положение — уже не нужно
        h.postAtTime(() -> {
            if (released || prog == 0) return;
            try {
                if (b != loaded) {
                    GLES20.glBindTexture(kind, tex);
                    android.opengl.GLUtils.texImage2D(kind, 0, b, 0);
                    loaded = b;
                }
                System.arraycopy(Filters.stillTex(p[0], p[1], p[2], p[3]), 0, texM, 0, 16);
                System.arraycopy(Filters.stillMvp(p[4], p[5], p[6], p[7], W, H), 0, mvp, 0, 16);
                place = pl;
                haveFrame = true;
                draw();
            } catch (Throwable ignored) { }
        }, this, android.os.SystemClock.uptimeMillis());
    }

    /** Место картинки, которая занимает всё окно w×h, а целый кадр больше окна. */
    static Mask.Place windowPlace(double[] r, float w, float h) {
        return Mask.video((float) (w / (r[2] - r[0])), (float) (h / (r[3] - r[1])), 0, (float) r[0], (float) r[1], (float) r[2], (float) r[3], 1f, false);
    }

    private void draw() {
        if (released || surf == EGL14.EGL_NO_SURFACE) return;
        GLES20.glViewport(0, 0, width, height);
        if (still) {
            GLES20.glClearColor(0f, 0f, 0f, 1f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        }
        GLES20.glUseProgram(prog);
        final MovingFrame mf = still ? null : move;
        if (mf != null) {   // окно просмотра — вся видимая картинка, кадр едет под ней
            mf.at(shownUs, view);
            MovingFrame.fill(view, viewM);
        }
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mf == null ? mvp : viewM, 0);
        GLES20.glUniformMatrix4fv(uTexM, 1, false, texM, 0);
        look.set(filter, strengthPct, adj, dispW, dispH);
        // окно просмотра — весь кадр уже повёрнутого видео
        float[] cr = crop;
        look.mask(mask, still ? place : mf != null ? windowPlace(view, width, height) : Mask.video(width, height, 0, cr[0], cr[1], cr[2], cr[3], 1f, false));
        GLES20.glUniform1f(uAspect, width / (float) height);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(kind, tex);
        GLES20.glUniform1i(uSamp, 0);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 8, pos);
        GLES20.glEnableVertexAttribArray(aTex);
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 8, tc);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aTex);
        EGL14.eglSwapBuffers(dpy, surf);
    }

    /** Освобождает EGL, текстуры и поверхности. Только в GL-потоке. */
    private void cleanupGl() {
        try { if (inSurface != null) inSurface.release(); } catch (Throwable ignored) { }
        try { if (in != null) { in.setOnFrameAvailableListener(null); in.release(); } } catch (Throwable ignored) { }
        inSurface = null;
        in = null;
        try {
            if (dpy != EGL14.EGL_NO_DISPLAY) {
                if (ctx != EGL14.EGL_NO_CONTEXT && surf != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglMakeCurrent(dpy, surf, surf, ctx);
                    if (prog != 0) GLES20.glDeleteProgram(prog);
                    if (tex != 0) GLES20.glDeleteTextures(1, new int[]{tex}, 0);
                }
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf);
                if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx);
                EGL14.eglReleaseThread();
                EGL14.eglTerminate(dpy);
            }
        } catch (Throwable ignored) { }
        prog = 0;
        tex = 0;
        surf = EGL14.EGL_NO_SURFACE;
        ctx = EGL14.EGL_NO_CONTEXT;
        dpy = EGL14.EGL_NO_DISPLAY;
        try { if (targetSurface != null) targetSurface.release(); } catch (Throwable ignored) { }
        targetSurface = null;
    }

    /**
     * Освобождение без ожидания: очистка ставится в очередь GL-потока, затем поток завершается.
     * done (может быть null) вызывается на главном потоке, когда EGL отпустил окно предпросмотра —
     * только после этого к тому же SurfaceTexture можно снова подключить плеер или освободить его.
     */
    public void release(final Runnable done) {
        if (released && h == null) {
            if (done != null) main.post(done);
            return;
        }
        released = true;
        if (h == null || !ht.isAlive()) {
            if (done != null) main.post(done);
            return;
        }
        boolean posted = h.post(() -> {
            cleanupGl();
            ht.quitSafely();
            if (done != null) main.post(done);
        });
        if (!posted && done != null) main.post(done);   // поток уже завершился (ошибка запуска)
    }

    private static int link(String vs, String fs) throws Exception {
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, sh(GLES20.GL_VERTEX_SHADER, vs));
        GLES20.glAttachShader(p, sh(GLES20.GL_FRAGMENT_SHADER, fs));
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new Exception("shader: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }

    private static int sh(int type, String src) throws Exception {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new Exception("shader: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }
}
