package com.example.autosubs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Контур маски поверх видео: пальцем двигается, ручками меняются ширина и высота, двумя пальцами — размер и поворот. */
final class MaskView extends View {
    interface Host {
        /** Маска, которую правят, или null, если сейчас нечего. */
        Mask mask();
        /** Где картинка в окне W×H. @return false, если её сейчас не видно */
        boolean place(MaskEdit e, int W, int H);
        void onStart();
        /** Перед первым изменением жеста вызывающий запоминает шаг отмены сам. */
        void onChange(Mask m);
        void onEnd();
        void onTap();
    }

    Host host;
    private final MaskEdit edit = new MaskEdit();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), dark = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float slop0, dp0;
    /** dp и порог движения в точках слоя: он растянут вместе с видео. */
    private float slop, dp;
    private final float[] a = new float[2];
    private float downX, downY;
    private boolean moved, pinch, live;

    MaskView(Context c) {
        super(c);
        dp0 = c.getResources().getDisplayMetrics().density;
        slop0 = ViewConfiguration.get(c).getScaledTouchSlop();
        dark.setStyle(Paint.Style.STROKE);
        dark.setColor(0x99000000);
        line.setStyle(Paint.Style.STROKE);
        dot.setColor(0xFFFFFFFF);
        setContentDescription("Маска. Двигайте пальцем, двумя пальцами меняются размер и поворот. Точные значения — внизу.");
        setVisibility(GONE);
    }

    /** null — маску не правят. */
    void show(Host h) {
        host = h;
        live = false;
        setVisibility(h == null ? GONE : VISIBLE);
        invalidate();
    }

    private void scale() {
        float k = Math.max(0.01f, ((View) getParent()).getScaleX());
        dp = dp0 / k;
        slop = slop0 / k;
        edit.least = 40 * dp;
        dark.setStrokeWidth(3.5f * dp);
        line.setStrokeWidth(1.8f * dp);
    }

    @Override protected void onDraw(Canvas cv) {
        scale();
        Mask m = host == null ? null : host.mask();
        if (m == null || !m.on() || !host.place(edit, getWidth(), getHeight())) return;
        line.setColor(Ui.ACCENT);
        edit.toScreen(m, 0, 0, a);
        float cx = a[0], cy = a[1];
        cv.save();
        cv.translate(cx, cy);
        cv.rotate(edit.pr + m.rot);
        for (Paint p : new Paint[]{dark, line}) {
            if (m.kind == Mask.LINEAR) {
                float L = 2 * (getWidth() + getHeight()), f = Math.max(0.5f, m.feather * Math.min(edit.pw, edit.ph)) / 2;
                cv.drawLine(-L, 0, L, 0, p);
                if (f > 3 * dp) {   // границы мягкого края
                    p.setPathEffect(new DashPathEffect(new float[]{5 * dp, 5 * dp}, 0));
                    cv.drawLine(-L, -f, L, -f, p);
                    cv.drawLine(-L, f, L, f, p);
                    p.setPathEffect(null);
                }
                float s = m.invert ? 1 : -1;   // стрелка — на видимую сторону
                cv.drawLine(0, 0, 0, s * 26 * dp, p);
                cv.drawLine(0, s * 26 * dp, -6 * dp, s * 19 * dp, p);
                cv.drawLine(0, s * 26 * dp, 6 * dp, s * 19 * dp, p);
            } else {
                float w = edit.halfW(m), h = edit.halfH(m);
                if (m.kind == Mask.RECT) cv.drawRect(-w, -h, w, h, p);
                else cv.drawOval(-w, -h, w, h, p);
            }
        }
        cv.restore();
        dot.setColor(0xFFFFFFFF);
        cv.drawCircle(cx, cy, 4 * dp, dot);
        if (m.kind != Mask.LINEAR) for (int k = MaskEdit.WIDTH; k <= MaskEdit.HEIGHT; k++) {
            edit.handle(m, k, a);
            float half = k == MaskEdit.WIDTH ? edit.halfW(m) : edit.halfH(m);
            if (half < edit.least) {   // ручка снаружи: видно, к какому краю она относится
                float hx = a[0], hy = a[1];
                edit.toScreen(m, k == MaskEdit.WIDTH ? half : 0, k == MaskEdit.HEIGHT ? half : 0, a);
                cv.drawLine(a[0], a[1], hx, hy, line);
                a[0] = hx;
                a[1] = hy;
            }
            dot.setColor(0xFFFFFFFF);
            cv.drawCircle(a[0], a[1], 8 * dp, dot);
            dot.setColor(Ui.ACCENT);
            cv.drawCircle(a[0], a[1], 5.5f * dp, dot);
        }
    }

    private interface Move { void to(Mask m); }

    private void change(Move mv) {
        Mask m = host.mask();
        if (m == null) return;
        Mask n = m.copy();
        mv.to(n);
        if (!n.equals(m)) host.onChange(n);
        invalidate();
    }

    @Override public boolean onTouchEvent(final MotionEvent e) {
        Mask m = host == null ? null : host.mask();
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            scale();
            moved = pinch = false;
            live = m != null && m.on() && host.place(edit, getWidth(), getHeight());
            downX = e.getX();
            downY = e.getY();
            if (live) {
                getParent().requestDisallowInterceptTouchEvent(true);
                host.onStart();
                edit.down(m, downX, downY, 28 * dp);
            }
            return true;
        }
        if (!live || m == null) {
            if (act == MotionEvent.ACTION_UP && host != null) host.onTap();
            return true;
        }
        switch (act) {
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() == 2) {
                    pinch = moved = true;
                    edit.pinchStart(m, e.getX(0), e.getY(0), e.getX(1), e.getY(1));
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pinch && e.getPointerCount() >= 2) change(n -> edit.pinch(n, e.getX(0), e.getY(0), e.getX(1), e.getY(1)));
                else if (!pinch && (moved || Math.hypot(e.getX() - downX, e.getY() - downY) > slop)) {
                    moved = true;
                    change(n -> edit.drag(n, e.getX(), e.getY()));
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (pinch && e.getPointerCount() == 2) {
                    pinch = false;
                    int rest = e.getActionIndex() == 0 ? 1 : 0;
                    edit.lift(m, e.getX(rest), e.getY(rest));
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                live = false;
                host.onEnd();
                if (!moved && act == MotionEvent.ACTION_UP) host.onTap();
                return true;
            default:
                return true;
        }
    }
}
