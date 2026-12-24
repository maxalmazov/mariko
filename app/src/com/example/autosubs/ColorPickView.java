package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Кадр одного окошка во весь экран: под пальцем лупа, на месте выбора остаётся метка, её можно сдвинуть точнее. */
final class ColorPickView extends View {
    interface Host { void onPicked(int rgb); }

    /** Радиус лупы и её место над пальцем, dp. */
    static final int LOUPE = 48, GAP = 40;

    private final Host host;
    private final ViewZoom lens;
    private Bitmap frame;
    private int[] px;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), raw = new Paint();
    private final RectF box = new RectF();
    private final Path circle = new Path();
    private final float dp;
    private final float[] at = new float[2];
    /** Метка в долях кадра; u < 0 — ещё не ставили. */
    private float u = -1, v, u0, v0;
    private float x, y, x0, y0;
    private boolean down, fine, pinch;

    ColorPickView(Context c, ViewZoom lens, Host host) {
        super(c);
        this.lens = lens;
        this.host = host;
        dp = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(Ui.BG);
        setContentDescription("Кадр окошка. Ведите пальцем по фону и отпустите на цвете, который нужно убрать.");
    }

    void frame(Bitmap b, int[] pixels) {
        frame = b;
        px = pixels;
        invalidate();
    }

    /** Кадр на экране без лупы вида. */
    RectF place() {
        float w = getWidth(), h = getHeight();
        if (frame == null || w < 2 || h < 2) return null;
        float k = Math.min(w / frame.getWidth(), h / frame.getHeight());
        box.set((w - frame.getWidth() * k) / 2, (h - frame.getHeight() * k) / 2, (w + frame.getWidth() * k) / 2, (h + frame.getHeight() * k) / 2);
        return box;
    }

    private int color() { return px == null || u < 0 ? -1 : ColorPick.average(px, frame.getWidth(), frame.getHeight(), u, v); }

    private float markX() { return lens.mapX(box.left + u * box.width()); }

    private float markY() { return lens.mapY(box.top + v * box.height()); }

    @Override protected void onDraw(Canvas cv) {
        if (place() == null) return;
        float l = lens.mapX(box.left), t = lens.mapY(box.top), k = box.width() * lens.z / frame.getWidth();
        cv.save();
        cv.translate(l, t);
        cv.scale(k, k);
        cv.drawBitmap(frame, 0, 0, k > 3 ? raw : p);
        cv.restore();
        if (u < 0) return;
        float mx = markX(), my = markY();
        int c = 0xFF000000 | color();
        ring(cv, mx, my, 11 * dp, 4 * dp, 0xFF000000);
        ring(cv, mx, my, 11 * dp, 2.5f * dp, 0xFFFFFFFF);
        p.setStyle(Paint.Style.FILL);
        p.setColor(c);
        cv.drawCircle(mx, my, 6 * dp, p);
        if (!down) return;
        // лупа: точки кадра крупнее, чем на экране, в восемь раз, но не меньше 6 и не больше 14 dp
        float r = LOUPE * dp, big = Math.max(6 * dp, Math.min(14 * dp, 8 * k));
        ColorPick.loupe(mx, my, r, GAP * dp, getWidth(), getHeight(), at);
        cv.save();
        circle.reset();
        circle.addCircle(at[0], at[1], r, Path.Direction.CW);
        cv.clipPath(circle);
        cv.drawColor(0xFF000000);
        cv.translate(at[0], at[1]);
        cv.scale(big, big);
        cv.translate(-u * frame.getWidth(), -v * frame.getHeight());
        cv.drawBitmap(frame, 0, 0, raw);
        cv.restore();
        ring(cv, at[0], at[1], r - 3 * dp, 6 * dp, c);
        ring(cv, at[0], at[1], r, 1.5f * dp, 0xFFFFFFFF);
        for (int i = 0; i < 2; i++) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth((i == 0 ? 3 : 1.5f) * dp);
            p.setColor(i == 0 ? 0xAA000000 : 0xFFFFFFFF);
            cv.drawLine(at[0] - 9 * dp, at[1], at[0] + 9 * dp, at[1], p);
            cv.drawLine(at[0], at[1] - 9 * dp, at[0], at[1] + 9 * dp, p);
        }
    }

    private void ring(Canvas cv, float cx, float cy, float r, float w, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setColor(color);
        cv.drawCircle(cx, cy, r, p);
    }

    private static float unit(float a) { return Math.max(0, Math.min(1, a)); }

    private static float dist(MotionEvent e) { return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (place() == null) return true;
        x = e.getX();
        y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                pinch = false;
                u0 = u;
                v0 = v;
                x0 = x;
                y0 = y;
                fine = u >= 0 && Math.hypot(x - markX(), y - markY()) < 26 * dp;
                down = true;
                if (!fine) finger();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() != 2) break;
                pinch = true;   // двумя пальцами увеличивают: метка возвращается, где была
                down = false;
                u = u0;
                v = v0;
                lens.start((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2, dist(e));
                break;
            case MotionEvent.ACTION_MOVE:
                if (pinch) {
                    if (e.getPointerCount() >= 2) lens.move((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2, dist(e), getWidth(), getHeight());
                } else if (fine) {   // взялись за метку: она идёт вчетверо медленнее пальца
                    u = unit(u0 + (x - x0) / 4 / lens.z / box.width());
                    v = unit(v0 + (y - y0) / 4 / lens.z / box.height());
                } else finger();
                break;
            case MotionEvent.ACTION_UP:
                if (down && u >= 0) {
                    down = false;
                    host.onPicked(color());
                }
                down = false;
                break;
            case MotionEvent.ACTION_CANCEL:
                if (down) {
                    u = u0;
                    v = v0;
                }
                down = false;
                break;
            default:
        }
        invalidate();
        return true;
    }

    private void finger() {
        u = unit((lens.backX(x) - box.left) / box.width());
        v = unit((lens.backY(y) - box.top) / box.height());
    }
}
