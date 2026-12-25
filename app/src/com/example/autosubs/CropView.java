package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Выбор области кадра: рамка с ручками по углам и сторонам, можно двигать целиком и фиксировать пропорции. */
public class CropView extends View {
    private Bitmap frame;
    private float frameAspect = 9f / 16f;
    /** Область в долях кадра. */
    private float l = 0f, t = 0f, r = 1f, b = 1f;
    /** Пропорции рамки (ширина / высота), 0 — свободно. */
    private float lock = 0f;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF img = new RectF();
    private final float dp;
    private int mode;               // 0 нет, 1 перенос, 2 угол, 3 сторона
    private int cornerX, cornerY;   // для угла/стороны: -1 левая/верхняя, 1 правая/нижняя, 0 не участвует
    private float lastX, lastY;
    private static final float MIN = 0.08f;

    private final ViewZoom lens;
    private boolean pinch;

    CropView(Context c, ViewZoom lens) {
        super(c);
        this.lens = lens;
        setContentDescription("Область кадра. Тяните углы и стороны рамки, двигайте её целиком, двумя пальцами приближайте.");
        dp = c.getResources().getDisplayMetrics().density;
    }

    public void setFrame(Bitmap bmp) {
        frame = bmp;
        if (bmp != null) frameAspect = bmp.getWidth() / (float) bmp.getHeight();
        invalidate();
    }

    public void setFrameAspect(float a) {
        if (frame == null && a > 0) frameAspect = a;
    }

    public void setCrop(float l, float t, float r, float b) {
        this.l = l; this.t = t; this.r = r; this.b = b;
        invalidate();
    }

    public float[] getCrop() { return new float[]{l, t, r, b}; }

    public void setLock(float aspect) {
        lock = aspect;
        if (aspect > 0) fitAspect(aspect);
        invalidate();
    }

    /** Самая большая рамка нужных пропорций с центром в центре текущей. */
    private void fitAspect(float a) {
        float cx = (l + r) / 2f, cy = (t + b) / 2f;
        // в долях: ширина_доли * frameAspect / высота_доли = a
        float w = 1f, h = frameAspect / a;
        if (h > 1f) {
            h = 1f;
            w = a / frameAspect;
        }
        float cw = r - l, ch = b - t;   // не больше, чем сейчас, если рамка уже меньше
        float k = Math.min(1f, Math.min(Math.max(cw, 0.2f) / w, Math.max(ch, 0.2f) / h));
        if (cw >= 0.98f && ch >= 0.98f) k = 1f;
        w *= k;
        h *= k;
        l = Math.max(0f, Math.min(1f - w, cx - w / 2f));
        t = Math.max(0f, Math.min(1f - h, cy - h / 2f));
        r = l + w;
        b = t + h;
    }

    public void reset() {
        l = 0; t = 0; r = 1; b = 1;
        lock = 0;
        invalidate();
    }

    private void layoutImg() {
        float W = getWidth() - 24 * dp, H = getHeight() - 24 * dp;
        float w = W, h = W / frameAspect;
        if (h > H) {
            h = H;
            w = H * frameAspect;
        }
        img.set(lens.mapX((getWidth() - w) / 2f), lens.mapY((getHeight() - h) / 2f), lens.mapX((getWidth() + w) / 2f), lens.mapY((getHeight() + h) / 2f));
    }

    private RectF box() {
        return new RectF(img.left + l * img.width(), img.top + t * img.height(), img.left + r * img.width(), img.top + b * img.height());
    }

    @Override
    protected void onDraw(Canvas cv) {
        layoutImg();
        cv.drawColor(0xFF000000);
        if (frame != null) {
            cv.drawBitmap(frame, null, img, null);
        } else {
            p.setColor(0xFF222222);
            cv.drawRect(img, p);
        }
        RectF bx = box();
        p.setColor(0xAA000000);
        cv.drawRect(img.left, img.top, img.right, bx.top, p);
        cv.drawRect(img.left, bx.bottom, img.right, img.bottom, p);
        cv.drawRect(img.left, bx.top, bx.left, bx.bottom, p);
        cv.drawRect(bx.right, bx.top, img.right, bx.bottom, p);
        // сетка третей
        p.setColor(0x66FFFFFF);
        p.setStrokeWidth(1f * dp);
        for (int i = 1; i < 3; i++) {
            cv.drawLine(bx.left + bx.width() * i / 3f, bx.top, bx.left + bx.width() * i / 3f, bx.bottom, p);
            cv.drawLine(bx.left, bx.top + bx.height() * i / 3f, bx.right, bx.top + bx.height() * i / 3f, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFFFFFFFF);
        p.setStrokeWidth(2f * dp);
        cv.drawRect(bx, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.ACCENT);
        float hs = 10 * dp;
        float[] xs = {bx.left, bx.right}, ys = {bx.top, bx.bottom};
        for (float x : xs) for (float y : ys) cv.drawCircle(x, y, hs * 0.8f, p);
        float mx = (bx.left + bx.right) / 2f, my = (bx.top + bx.bottom) / 2f;
        float a = 12 * dp, th = 3 * dp;
        cv.drawRoundRect(mx - a, bx.top - th, mx + a, bx.top + th, th, th, p);
        cv.drawRoundRect(mx - a, bx.bottom - th, mx + a, bx.bottom + th, th, th, p);
        cv.drawRoundRect(bx.left - th, my - a, bx.left + th, my + a, th, th, p);
        cv.drawRoundRect(bx.right - th, my - a, bx.right + th, my + a, th, th, p);
    }

    private static float dist(MotionEvent e) { return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)); }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() == 2) {
                    pinch = true;
                    lens.start((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2, dist(e));
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                return true;
            case MotionEvent.ACTION_DOWN: {
                getParent().requestDisallowInterceptTouchEvent(true);
                pinch = false;
                layoutImg();
                RectF bx = box();
                float near = 28 * dp;
                // у маленькой рамки зоны касания лежат снаружи: середина всегда двигает её целиком
                float inW = Math.min(near, bx.width() / 4), inH = Math.min(near, bx.height() / 4);
                boolean nl = x > bx.left - near && x < bx.left + inW, nr = x < bx.right + near && x > bx.right - inW;
                boolean nt = y > bx.top - near && y < bx.top + inH, nb = y < bx.bottom + near && y > bx.bottom - inH;
                boolean inX = x > bx.left - near && x < bx.right + near, inY = y > bx.top - near && y < bx.bottom + near;
                mode = 0;
                if ((nl || nr) && (nt || nb)) {
                    mode = 2;
                    cornerX = nl ? -1 : 1;
                    cornerY = nt ? -1 : 1;
                } else if ((nl || nr) && inY && lock == 0) {
                    mode = 3;
                    cornerX = nl ? -1 : 1;
                    cornerY = 0;
                } else if ((nt || nb) && inX && lock == 0) {
                    mode = 3;
                    cornerX = 0;
                    cornerY = nt ? -1 : 1;
                } else if (bx.contains(x, y)) {
                    mode = 1;
                }
                lastX = x;
                lastY = y;
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (pinch) {
                    if (e.getPointerCount() >= 2) lens.move((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2, dist(e), getWidth(), getHeight());
                    return true;
                }
                if (mode == 0) return true;
                float dx = (x - lastX) / img.width(), dy = (y - lastY) / img.height();
                lastX = x;
                lastY = y;
                if (mode == 1) {
                    float w = r - l, h = b - t;
                    l = Math.max(0f, Math.min(1f - w, l + dx));
                    t = Math.max(0f, Math.min(1f - h, t + dy));
                    r = l + w;
                    b = t + h;
                } else if (mode == 3) {
                    if (cornerX < 0) l = Math.max(0f, Math.min(r - MIN, l + dx));
                    if (cornerX > 0) r = Math.min(1f, Math.max(l + MIN, r + dx));
                    if (cornerY < 0) t = Math.max(0f, Math.min(b - MIN, t + dy));
                    if (cornerY > 0) b = Math.min(1f, Math.max(t + MIN, b + dy));
                } else {
                    if (lock > 0) {
                        // противоположный угол неподвижен, ширина следует за пальцем, высота — из пропорций
                        float fx = cornerX < 0 ? r : l, fy = cornerY < 0 ? b : t;
                        float px = (cornerX < 0 ? l : r) + dx;
                        float w = Math.abs(px - fx);
                        float maxW = cornerX < 0 ? fx : 1f - fx;
                        float maxH = cornerY < 0 ? fy : 1f - fy;
                        w = Math.max(MIN, Math.min(w, Math.min(maxW, maxH * lock / frameAspect)));
                        float h = w * frameAspect / lock;
                        if (cornerX < 0) { l = fx - w; r = fx; } else { l = fx; r = fx + w; }
                        if (cornerY < 0) { t = fy - h; b = fy; } else { t = fy; b = fy + h; }
                    } else {
                        if (cornerX < 0) l = Math.max(0f, Math.min(r - MIN, l + dx)); else r = Math.min(1f, Math.max(l + MIN, r + dx));
                        if (cornerY < 0) t = Math.max(0f, Math.min(b - MIN, t + dy)); else b = Math.min(1f, Math.max(t + MIN, b + dy));
                    }
                }
                invalidate();
                return true;
            }
            default:
                mode = 0;
                return true;
        }
    }
}
