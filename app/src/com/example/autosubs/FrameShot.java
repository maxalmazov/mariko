package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Один кадр видео в полном размере для стоп-кадра. Идёт тем же путём, что и экспорт (декодер → текстура → шейдер),
 * поэтому цвета, в том числе HDR, такие же, как у соседнего видео. FrameGrab для этого не годится: он считает цвет сам.
 */
final class FrameShot {
    private FrameShot() { }

    private static final String VS = "uniform mat4 uM; uniform mat4 uT; attribute vec4 aP; attribute vec4 aT; varying vec2 v;\n"
            + "void main(){ gl_Position = uM * aP; v = (uT * aT).xy; }";
    private static final String FS = "#extension GL_OES_EGL_image_external : require\nprecision highp float;\n"
            + "varying vec2 v; uniform samplerExternalOES s; void main(){ gl_FragColor = vec4(texture2D(s, v).rgb, 1.0); }";

    /** Кадр, ближайший к месту srcUs файла. Не с главного потока. */
    static Bitmap take(Context ctx, Clip c, long srcUs, Cancel cancel) throws Exception {
        EGLDisplay dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        EGLContext ec = EGL14.EGL_NO_CONTEXT;
        EGLSurface es = EGL14.EGL_NO_SURFACE;
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        SurfaceTexture st = null;
        Surface surf = null;
        HandlerThread ht = null;
        try {
            int[] v = new int[2], n = new int[1];
            if (!EGL14.eglInitialize(dpy, v, 0, v, 1)) throw new IOException("EGL");
            EGLConfig[] cfg = new EGLConfig[1];
            EGL14.eglChooseConfig(dpy, new int[]{EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE}, 0, cfg, 0, 1, n, 0);
            if (n[0] <= 0) throw new IOException("EGL config");
            ec = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            es = EGL14.eglCreatePbufferSurface(dpy, cfg[0], new int[]{EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE}, 0);
            if (!EGL14.eglMakeCurrent(dpy, es, es, ec)) throw new IOException("eglMakeCurrent");

            ex.setDataSource(ctx, c.uri, null);
            int t = Media.track(ex, "video/");
            if (t < 0) throw new IOException("нет видеодорожки");
            ex.selectTrack(t);
            ex.seekTo(srcUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            MediaFormat f = ex.getTrackFormat(t);
            f.setInteger(MediaFormat.KEY_ROTATION, 0);   // поворачиваем сами, как в экспорте

            int[] tex = new int[2];
            GLES20.glGenTextures(2, tex, 0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0]);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            final Object lock = new Object();
            final boolean[] fresh = {false};
            ht = new HandlerThread("still");
            ht.start();
            st = new SurfaceTexture(tex[0]);
            st.setOnFrameAvailableListener(x -> { synchronized (lock) { fresh[0] = true; lock.notifyAll(); } }, new Handler(ht.getLooper()));
            surf = new Surface(st);
            dec = Media.openDecoder(f, surf);
            dec.start();

            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            boolean inDone = false;
            long prev = Long.MIN_VALUE, last = System.currentTimeMillis();
            while (true) {
                cancel.check();
                if (System.currentTimeMillis() - last > VideoExporter.STALL_MS) throw new IOException("декодер завис");
                if (!inDone) {
                    int ii = dec.dequeueInputBuffer(5000);
                    if (ii >= 0) {
                        int r = ex.readSampleData(dec.getInputBuffer(ii), 0);
                        if (r < 0) {
                            dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            dec.queueInputBuffer(ii, 0, r, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = dec.dequeueOutputBuffer(bi, 5000);
                if (oi < 0) continue;
                last = System.currentTimeMillis();
                boolean end = (bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                long pts = bi.presentationTimeUs;
                // прошлый кадр уже в текстуре: если он ближе к линии, чем этот, берём его
                boolean use = bi.size > 0 && (pts <= srcUs || prev == Long.MIN_VALUE || pts - srcUs < srcUs - prev);
                dec.releaseOutputBuffer(oi, use);
                if (use) {
                    synchronized (lock) {
                        long until = System.currentTimeMillis() + 4000;
                        while (!fresh[0]) {
                            long left = until - System.currentTimeMillis();
                            if (left <= 0) throw new IOException("декодер не отдал кадр");
                            lock.wait(left);
                        }
                        fresh[0] = false;
                    }
                    st.updateTexImage();
                    prev = pts;
                }
                if (end || (bi.size > 0 && pts >= srcUs)) break;
            }
            if (prev == Long.MIN_VALUE) throw new IOException("в этом месте нет кадра");
            float[] texM = new float[16];
            st.getTransformMatrix(texM);
            return read(c, tex, texM);
        } finally {
            if (dec != null) {
                try { dec.stop(); } catch (Throwable ignored) { }
                try { dec.release(); } catch (Throwable ignored) { }
            }
            if (st != null) st.release();
            if (surf != null) surf.release();
            if (ht != null) ht.quitSafely();
            ex.release();
            try {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                if (es != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, es);
                if (ec != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ec);   // вместе с ним уходят текстуры и шейдер
                EGL14.eglReleaseThread();
                EGL14.eglTerminate(dpy);
            } catch (Throwable ignored) { }
        }
    }

    private static Bitmap read(Clip c, int[] tex, float[] texM) throws Exception {
        int[] max = new int[1];
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, max, 0);
        float k = Math.min(1f, max[0] / (float) Math.max(c.dispW(), c.dispH()));
        while (true) {
            int w = Math.max(2, Math.round(c.dispW() * k)), h = Math.max(2, Math.round(c.dispH() * k));
            try {
                Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                ByteBuffer px = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
                draw(c, tex, texM, w, h);
                GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, px);
                int err = GLES20.glGetError();
                if (err != GLES20.GL_NO_ERROR) throw new IOException("GL " + err);
                px.rewind();
                bm.copyPixelsFromBuffer(px);
                return bm;
            } catch (OutOfMemoryError e) {
                k /= 2;
                if (Math.max(w, h) < 720) throw new IOException("не хватает памяти для кадра");
            }
        }
    }

    private static void draw(Clip c, int[] tex, float[] texM, int w, int h) throws IOException {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[1]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        int[] fb = new int[1];
        GLES20.glGenFramebuffers(1, fb, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fb[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex[1], 0);
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) throw new IOException("GL framebuffer");
        int p = GLES20.glCreateProgram();
        for (int i = 0; i < 2; i++) {
            int s = GLES20.glCreateShader(i == 0 ? GLES20.GL_VERTEX_SHADER : GLES20.GL_FRAGMENT_SHADER);
            GLES20.glShaderSource(s, i == 0 ? VS : FS);
            GLES20.glCompileShader(s);
            GLES20.glAttachShader(p, s);
        }
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IOException("shader");
        // как в экспорте, но вверх ногами: glReadPixels отдаёт строки снизу вверх, а картинке нужна верхняя первой
        float[] m = new float[16];
        Matrix.setIdentityM(m, 0);
        Matrix.scaleM(m, 0, 2f / c.dispW(), -2f / c.dispH(), 1f);
        Matrix.rotateM(m, 0, -c.rot, 0, 0, 1);
        Matrix.scaleM(m, 0, c.rawW / 2f, c.rawH / 2f, 1f);
        GLES20.glViewport(0, 0, w, h);
        GLES20.glUseProgram(p);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(p, "uM"), 1, false, m, 0);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(p, "uT"), 1, false, texM, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0]);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(p, "s"), 0);
        attr(p, "aP", new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
        attr(p, "aT", new float[]{0, 0, 1, 0, 0, 1, 1, 1});
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private static void attr(int p, String name, float[] a) {
        FloatBuffer b = ByteBuffer.allocateDirect(a.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(a).position(0);
        int l = GLES20.glGetAttribLocation(p, name);
        GLES20.glEnableVertexAttribArray(l);
        GLES20.glVertexAttribPointer(l, 2, GLES20.GL_FLOAT, false, 8, b);
    }
}
