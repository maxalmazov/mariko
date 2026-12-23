package com.example.autosubs;

import android.graphics.Bitmap;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Стилизация кадра окошка для просмотра: тот же шейдер, что в готовом видео, рисует картинку в память.
 * Работает целиком в одном фоновом потоке: где создан, там и рисует, и закрывается.
 */
final class StyleShot implements AutoCloseable {
    /** Медленнее этого не показываем: кадры окошка перестали бы успевать. */
    private static final long SLOW_MS = 150;

    private EGLDisplay dpy = EGL14.EGL_NO_DISPLAY;
    private EGLContext ctx = EGL14.EGL_NO_CONTEXT;
    private EGLSurface surf = EGL14.EGL_NO_SURFACE;
    private int prog, w, h, maxView;
    private final int[] tex = new int[2], fb = new int[1];
    private LookUniforms look;
    private ByteBuffer px;
    private int slow;

    StyleShot() throws Exception {
        try {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] v = new int[2], n = new int[1];
            if (!EGL14.eglInitialize(dpy, v, 0, v, 1)) throw new IOException("EGL");
            EGLConfig[] cfg = new EGLConfig[1];
            EGL14.eglChooseConfig(dpy, new int[]{EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE}, 0, cfg, 0, 1, n, 0);
            if (n[0] <= 0) throw new IOException("EGL config");
            ctx = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            surf = EGL14.eglCreatePbufferSurface(dpy, cfg[0], new int[]{EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE}, 0);
            if (!EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) throw new IOException("eglMakeCurrent");
            prog = GLES20.glCreateProgram();
            for (int i = 0; i < 2; i++) {
                int s = GLES20.glCreateShader(i == 0 ? GLES20.GL_VERTEX_SHADER : GLES20.GL_FRAGMENT_SHADER);
                GLES20.glShaderSource(s, i == 0 ? Filters.VERT : Filters.stillFrag());
                GLES20.glCompileShader(s);
                GLES20.glAttachShader(prog, s);
            }
            GLES20.glLinkProgram(prog);
            GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, n, 0);
            if (n[0] == 0) throw new IOException("shader");
            look = new LookUniforms(prog);
            GLES20.glGetIntegerv(GLES20.GL_MAX_VIEWPORT_DIMS, v, 0);
            maxView = Math.min(v[0], v[1]);
            GLES20.glGenTextures(2, tex, 0);
            GLES20.glGenFramebuffers(1, fb, 0);
            for (int t : tex) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            }
        } catch (Exception e) {
            close();
            throw e;
        }
    }

    /**
     * Какую часть ширины и высоты готового видео занял бы целый кадр окошка: от этого зависит размер точек и штрихов.
     * scale — ширина окошка в долях ширины видео, dw×dh — кадр окошка, aspect — ширина / высота видео.
     */
    static float[] share(float scale, int shape, AudioItem a, int dw, int dh, float aspect) {
        float cw = Math.max(2, (a.cropR - a.cropL) * dw), ch = Math.max(2, (a.cropB - a.cropT) * dh);
        float x = scale * dw / (shape == 2 ? Math.min(cw, ch) : cw);
        return new float[]{x, x * dh / dw * aspect};
    }

    /** Кадр — в левом углу видео, строки вверх ногами: glReadPixels отдаёт их снизу вверх. */
    static float[] corner(float x, float y) { return new float[]{x, 0, 0, 0, 0, -y, 0, 0, 0, 0, 1, 0, x - 1, y - 1, 0, 1}; }

    /** @return картинка того же размера с фильтром и коррекцией окошка, непрозрачная; null — телефон не успевает */
    Bitmap draw(Bitmap b, AudioItem a, int srcW, int srcH, float[] share, float aspect) throws Exception {
        long t0 = System.nanoTime();
        if (b.getWidth() != w || b.getHeight() != h) {
            w = b.getWidth();
            h = b.getHeight();
            px = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[1]);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fb[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex[1], 0);
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) throw new IOException("GL framebuffer");
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0]);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
        float x = Math.max(share[0], w / (float) maxView), y = Math.max(share[1], h / (float) maxView);
        GLES20.glViewport(0, 0, Math.round(w / x), Math.round(h / y));
        GLES20.glUseProgram(prog);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "uMVP"), 1, false, corner(x, y), 0);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(prog, "uTexM"), 1, false, Filters.stillTex(0, 0, 1, 1), 0);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "sTex"), 0);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uAspect"), aspect);
        look.set(a.filter, a.filterPct, a.adj, srcW, srcH);
        look.mask(new Mask(), null);   // маска, форма и хромакей — потом, вместе с обычными окошками
        attr("aPos", new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
        attr("aTex", new float[]{0, 0, 1, 0, 0, 1, 1, 1});
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        px.rewind();
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, px);
        int err = GLES20.glGetError();
        if (err != GLES20.GL_NO_ERROR) throw new IOException("GL " + err);
        px.rewind();
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.copyPixelsFromBuffer(px);
        slow = System.nanoTime() - t0 > SLOW_MS * 1_000_000 ? slow + 1 : 0;
        return slow >= 4 ? null : out;   // четыре подряд: первый кадр медленный у всех
    }

    private void attr(String name, float[] a) {
        FloatBuffer b = ByteBuffer.allocateDirect(a.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(a).position(0);
        int l = GLES20.glGetAttribLocation(prog, name);
        GLES20.glEnableVertexAttribArray(l);
        GLES20.glVertexAttribPointer(l, 2, GLES20.GL_FLOAT, false, 8, b);
    }

    @Override public void close() {
        try {
            if (dpy == EGL14.EGL_NO_DISPLAY) return;
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf);
            if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx);   // вместе с ним уходят текстуры и шейдер
            EGL14.eglReleaseThread();
            EGL14.eglTerminate(dpy);
        } catch (Throwable ignored) { }
        dpy = EGL14.EGL_NO_DISPLAY;
    }
}
