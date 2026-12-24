package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Выбор цвета фона пальцем: окошко показано таким, каким снято, над пальцем — кружок с цветом под ним. */
final class ColorPickView extends View {
    interface Host {
        /** Где окошко в просмотре. @return false, если его сейчас не видно */
        boolean place(MaskEdit e);
        void onPicked(int rgb);
    }

    private Host host;
    private Bitmap frame;
    private int[] px;
    private final MaskEdit at = new MaskEdit();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final float dp;
    private float x, y;
    private boolean down;

    ColorPickView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        setContentDescription("Выбор цвета. Ведите пальцем по фону в окошке и отпустите на цвете, который нужно убрать.");
        setVisibility(GONE);
    }

    /** null — цвет не выбирают. */
    void show(Host h) {
        host = h;
        frame = null;
        px = null;
        down = false;
        setVisibility(h == null ? GONE : VISIBLE);
        invalidate();
    }

    void frame(Bitmap b, int[] pixels) {
        frame = b;
        px = pixels;
        invalidate();
    }

    /** Цвет под точкой или −1. */
    private int color(float x, float y) {
        if (px == null || host == null || !host.place(at)) return -1;
        float[] u = ColorPick.inside(at, x, y);
        return u == null ? -1 : ColorPick.average(px, frame.getWidth(), frame.getHeight(), u[0], u[1]);
    }

    @Override protected void onDraw(Canvas cv) {
        cv.drawColor(0x59000000);
        if (frame == null || host == null || !host.place(at)) return;
        cv.save();
        cv.rotate(at.pr, at.px, at.py);
        box.set(at.px - at.pw / 2, at.py - at.ph / 2, at.px + at.pw / 2, at.py + at.ph / 2);
        cv.drawBitmap(frame, null, box, p);
        cv.restore();
        int c = down ? color(x, y) : -1;
        if (c < 0) return;
        float cy = y - 60 * dp;   // выше пальца, чтобы он не закрывал
        p.setColor(0xFFFFFFFF);
        cv.drawCircle(x, cy, 29 * dp, p);
        p.setColor(0xFF000000 | c);
        cv.drawCircle(x, cy, 26 * dp, p);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * dp);
        cv.drawCircle(x, y, 7 * dp, p);
        p.setStyle(Paint.Style.FILL);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        x = e.getX();
        y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                down = true;
                break;
            case MotionEvent.ACTION_UP: {
                int c = down ? color(x, y) : -1;
                down = false;
                if (c >= 0) host.onPicked(c);
                break;
            }
            case MotionEvent.ACTION_CANCEL: down = false; break;
            default:
        }
        invalidate();
        return true;
    }
}
