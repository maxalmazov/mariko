package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;
import android.widget.Toast;

/**
 * Фото в предпросмотре: слой над видео. Место и движение — из PhotoMotion, как в экспорте.
 * Обычные фильтры и коррекция рисуются матрицей цвета, остальное — тем же шейдером, что в готовом видео.
 */
final class PhotoStage extends FrameLayout {
    private Clip clip;
    private long local;
    private final float[] at = new float[8];
    private final Matrix mx = new Matrix();
    private final RectF src = new RectF(), dst = new RectF();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private int colorKey;
    private TextureView glView;
    private GlPreview gl;
    private boolean glFailed;

    PhotoStage(Context c) {
        super(c);
        setWillNotDraw(false);
        setVisibility(INVISIBLE);
    }

    boolean shown() { return getVisibility() == VISIBLE; }

    void show(Clip c, long localUs) {
        clip = c;
        local = localUs;
        if (!shown()) setVisibility(VISIBLE);
        style();
        invalidate();
    }

    void hide() {
        if (!shown()) return;
        setVisibility(INVISIBLE);
        clip = null;
    }

    /** Картинка дочиталась. */
    void refresh() {
        if (clip != null) show(clip, local);
    }

    @Override protected void onDraw(Canvas cv) {
        cv.drawColor(0xFF000000);
        Clip c = clip;
        if (c == null) return;
        Bitmap b = PhotoStore.preview(c);
        if (b == null) b = c.thumb;   // пока читается большая картинка
        if (b == null) return;
        PhotoMotion.place(c, local, getWidth(), getHeight(), at);
        src.set(at[0] * b.getWidth(), at[1] * b.getHeight(), at[2] * b.getWidth(), at[3] * b.getHeight());
        dst.set(at[4], at[5], at[6], at[7]);
        mx.setRectToRect(src, dst, Matrix.ScaleToFit.FILL);   // матрицей, а не целыми координатами: движение без дрожания
        int key = (Filters.isStyle(c.filter) ? 0 : c.filter * 1000 + c.filterPct) * 31 + java.util.Arrays.hashCode(c.adj);
        if (key != colorKey) {
            colorKey = key;
            paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(Filters.previewMatrix(c.filter, c.filterPct, c.adjMatrix()))));
        }
        cv.save();
        cv.clipRect(dst);
        cv.drawBitmap(b, mx, paint);
        cv.restore();
    }

    /** Матрицей цвета такой вид не нарисовать — нужен шейдер. Подвижный кадр видео проверяется отдельно, в StageLook. */
    static boolean needsGl(Clip c) { return (Filters.isStyle(c.filter) && c.filterPct > 0) || Tone.on(c.adj) || c.mask.on(); }

    private void style() {
        Clip c = clip;
        boolean want = needsGl(c) && !glFailed;
        if (want && glView == null) makeGl();
        if (glView != null) glView.setVisibility(want ? VISIBLE : INVISIBLE);
        if (!want || gl == null || getWidth() == 0) return;
        Bitmap b = PhotoStore.preview(c);
        if (b == null) b = c.thumb;
        float[] p = new float[8];
        PhotoMotion.place(c, local, getWidth(), getHeight(), p);
        float[] s = PhotoMotion.styleSize(c.dispW(), c.dispH());
        gl.setLook(c, Math.round(s[0]), Math.round(s[1]), null);
        gl.setStill(b, p, Mask.photo(c, p, getWidth(), getHeight()), getWidth(), getHeight());
    }

    private void makeGl() {
        glView = new TextureView(getContext());
        addView(glView, new LayoutParams(-1, -1));
        glView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                final GlPreview g = new GlPreview(st, w, h, true);
                gl = g;
                g.start(new GlPreview.Callback() {
                    @Override public void onReady(Surface none) { refresh(); }
                    @Override public void onError(Exception e) {
                        if (gl != g) return;
                        gl = null;
                        glFailed = true;
                        glView.setVisibility(INVISIBLE);
                        PerfMon.event("GL предпросмотр фото не запустился: " + e.getMessage());
                        Toast.makeText(getContext(), "Предпросмотр этого эффекта недоступен на этом телефоне, но в готовом видео он будет", Toast.LENGTH_LONG).show();
                    }
                });
            }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
                if (gl != null) gl.setSize(w, h);
                refresh();
            }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                GlPreview g = gl;
                gl = null;
                if (g == null) return true;
                g.release(st::release);
                return false;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) { }
        });
    }
}
