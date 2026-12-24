package com.example.autosubs;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.view.TextureView;
import android.widget.Toast;

/**
 * Окно видео в просмотре: кто в него рисует — сам плеер или шейдер — и какой вид у части под линией.
 * Шейдер включается, только если он нужен хоть одной части: фильтр-стиль, светлые и тени, маска, подвижный кадр.
 */
final class StageLook implements TextureView.SurfaceTextureListener {
    private final EditorActivity e;
    private Surface surface;
    private SurfaceTexture target;
    private int w = 1, h = 1;
    private GlPreview gl;
    private boolean failed;
    private int colorKey = -1;
    /** Идёт освобождение GL: до его конца новый GL не создаём и плеер к окну не подключаем. */
    private boolean releasing;
    private SurfaceTexture releaseAfterGl;

    StageLook(EditorActivity e) { this.e = e; }

    private final Runnable redraw = new Runnable() {
        @Override public void run() { if (!e.isDestroyed() && !e.player.isPlaying()) e.player.seekGlobal(e.posUs); }
    };

    /** На паузе плеер сам кадр не пришлёт. */
    private void redrawSoon() {
        e.ui.removeCallbacks(redraw);
        e.ui.postDelayed(redraw, 60);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        target = st;
        this.w = w;
        this.h = h;
        surface = new Surface(st);
        e.player.setSurface(surface);
        colorKey = -1;
        apply();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
        this.w = w;
        this.h = h;
        if (gl != null) gl.setSize(w, h);
        // Превью уменьшилось (открылась панель) или выросло: на паузе плеер не присылает новый кадр,
        // и старый кадр другого размера отображался обрезанным до нажатия «Пуск». Перерисовываем кадр.
        if (!e.player.isPlaying() && !Project.clips.isEmpty()) redrawSoon();
    }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        e.player.setSurface(null);
        if (surface != null) surface.release();
        surface = null;
        target = null;
        if (gl != null) {
            // GL-поток ещё может держать окно: освобождаем SurfaceTexture сами, когда он закончит
            GlPreview g = gl;
            gl = null;
            g.release(st::release);
            return false;
        }
        if (releasing) {   // старый GL ещё держит окно — освободим после него
            releaseAfterGl = st;
            return false;
        }
        return true;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture st) {
        if (gl == null) e.player.clock.seenNs = System.nanoTime();   // с шейдером о кадрах сообщает он сам
    }

    /** Подвижный кадр части или null. Без шейдера его не нарисовать: на таком телефоне в просмотре видна вся картинка. */
    private MovingFrame moving(Clip c) { return failed ? null : MovingFrame.of(c, Project.aspect()); }

    /** Размер и область кадра под линией: у подвижного окно занимает готовая картинка, а не кадр с вырезом. */
    void place(Clip c) {
        MovingFrame m = moving(c);
        if (m == null) {
            e.stage.setCrop(c.cropL, c.cropT, c.cropR, c.cropB);
            e.stage.setVideoDims(c.dispW(), c.dispH());
        } else {
            e.stage.setCrop(0, 0, 1, 1);
            e.stage.setVideoDims(Math.max(2, (int) Math.round(m.w)), Math.max(2, (int) Math.round(m.h)));
        }
    }

    /** Части или вид изменились: цветовой фильтр поставить заново. */
    void reset() { colorKey = Integer.MIN_VALUE; }

    /** Другой проект: если шейдер не запустился в прошлый раз, пробуем снова. */
    void retry() { failed = false; }

    void apply() {
        e.stage.ph.refresh();
        Clip c = e.videoAt(e.posUs);
        if (c == null || target == null) return;
        boolean want = false;
        // если шейдер нужен хоть одной части, через него идёт всё видео: на стыке частей окно не переключается
        if (!failed) for (Clip o : Project.clips) if (!o.photo && (PhotoStage.needsGl(o) || moving(o) != null || e.zoomPanel.opened())) want = true;
        if (releasing) return;   // предыдущий GL ещё отпускает окно: решим заново, когда он закончит
        if (want && gl == null) start();
        else if (!want && gl != null) stop();
        if (gl != null) {
            gl.setLook(c, c.dispW(), c.dispH(), moving(c));
            return;
        }
        int key = (c.filter == 0 || Filters.isStyle(c.filter) ? 0 : c.filter * 1000 + c.filterPct) * 31 + java.util.Arrays.hashCode(c.adj);
        boolean plain = (c.filter == 0 || Filters.isStyle(c.filter)) && !c.hasAdj();
        if (key == colorKey) return;
        colorKey = key;
        if (plain) {
            e.stage.tv.setLayerPaint(null);
        } else {
            // цветовой фильтр и цветокоррекция одной матрицей — та же, что в экспорте
            Paint pt = new Paint();
            pt.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(Filters.previewMatrix(c.filter, c.filterPct, c.adjMatrix()))));
            e.stage.tv.setLayerPaint(pt);
        }
    }

    private void start() {
        e.stage.tv.setLayerPaint(null);
        colorKey = -1;
        e.player.setSurface(null);   // у окна может быть только один источник кадров
        final GlPreview g = new GlPreview(target, w, h);
        g.setClock(e.player.clock);
        gl = g;
        g.start(new GlPreview.Callback() {
            @Override public void onReady(Surface in) {
                if (gl != g || e.isDestroyed()) return;   // устаревший запуск
                e.player.setSurface(in);
                Clip c = e.videoAt(e.posUs);
                if (c != null) g.setLook(c, c.dispW(), c.dispH(), moving(c));
                redrawSoon();
            }
            @Override public void onError(Exception x) {
                if (gl != g || e.isDestroyed()) return;
                failed = true;
                gl = null;
                PerfMon.event("GL предпросмотр не запустился: " + x.getMessage());
                if (surface != null) e.player.setSurface(surface);
                Clip c = e.videoAt(e.posUs);
                if (c != null) place(c);
                Toast.makeText(e, "Предпросмотр этого эффекта недоступен на этом телефоне, но в готовом видео он будет", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void stop() {
        e.player.setSurface(null);
        final GlPreview g = gl;
        gl = null;
        colorKey = -1;
        if (g == null) return;
        releasing = true;
        g.release(() -> {
            releasing = false;
            if (releaseAfterGl != null) {
                releaseAfterGl.release();
                releaseAfterGl = null;
            }
            if (e.isDestroyed()) return;
            if (gl == null && surface != null) e.player.setSurface(surface);
            apply();   // фильтр могли сменить, пока GL освобождался
        });
    }

    /** Экран закрывается. */
    void close() {
        if (gl != null) gl.release(null);
        gl = null;
    }
}
