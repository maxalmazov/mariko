package com.example.autosubs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Приближение пальцами: лежит поверх просмотра, пока открыто «Приближение», поэтому надписи, стикеры и окошки не сдвинуть. */
final class ZoomView extends View {
    interface Host {
        /** Место картинки в окне W×H {слева, сверху, ширина, высота} или null, если приближать нечего. */
        float[] picture(int W, int H);
        ZoomWindow window();
        void onStart();
        void onChange(ZoomWindow w);
        void onEnd();
        void onTap();
    }

    private Host host;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp0, slop0;
    private float dp, slop;
    private float[] pic;
    private ZoomWindow from;
    private float x0, y0, dist;
    private boolean live, moved, pinch;

    ZoomView(Context c) {
        super(c);
        dp0 = c.getResources().getDisplayMetrics().density;
        slop0 = ViewConfiguration.get(c).getScaledTouchSlop();
        text.setFakeBoldText(true);
        setContentDescription("Приближение. Щипком приближайте, пальцем двигайте картинку. Приближение задаёт и ползунок внизу.");
        setVisibility(GONE);
    }

    /** null — приближение не правят. */
    void show(Host h) {
        host = h;
        live = false;
        setVisibility(h == null ? GONE : VISIBLE);
        invalidate();
    }

    static String label(double zoom) { return String.format(java.util.Locale.ROOT, "%.2f×", zoom).replace('.', ','); }

    private void scale() {
        float k = Math.max(0.01f, ((View) getParent()).getScaleX());
        dp = dp0 / k;
        slop = slop0 / k;
    }

    @Override protected void onDraw(Canvas cv) {
        scale();
        text.setTextSize(Kit.SMALL * dp);
        float[] p = host == null ? null : host.picture(getWidth(), getHeight());
        if (p == null) return;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2 * dp);
        line.setColor(Ui.ACCENT);
        cv.drawRect(p[0] + dp, p[1] + dp, p[0] + p[2] - dp, p[1] + p[3] - dp, line);
        String s = label(host.window().zoom());
        float w = text.measureText(s), l = p[0] + 8 * dp, t = p[1] + 8 * dp;
        line.setStyle(Paint.Style.FILL);
        line.setColor(0xAA000000);
        cv.drawRoundRect(l, t, l + w + 16 * dp, t + 24 * dp, 12 * dp, 12 * dp, line);
        text.setColor(0xFFFFFFFF);
        cv.drawText(s, l + 8 * dp, t + 17 * dp, text);
    }

    /** Отсчёт заново от того, что видно: палец добавился или ушёл. */
    private void restart(MotionEvent e, int skip) {
        from = host.window();
        float x = 0, y = 0;
        int n = 0, a = -1, b = -1;
        for (int i = 0; i < e.getPointerCount() && n < 2; i++) {
            if (i == skip) continue;
            x += e.getX(i);
            y += e.getY(i);
            if (n++ == 0) a = i; else b = i;
        }
        pinch = n == 2;
        x0 = x / Math.max(1, n);
        y0 = y / Math.max(1, n);
        dist = pinch ? spread(e, a, b) : 0;
    }

    private float spread(MotionEvent e, int a, int b) { return Math.max(10 * dp, (float) Math.hypot(e.getX(a) - e.getX(b), e.getY(a) - e.getY(b))); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            scale();
            pic = host == null ? null : host.picture(getWidth(), getHeight());
            live = pic != null;
            moved = false;
            if (live) {
                getParent().requestDisallowInterceptTouchEvent(true);
                host.onStart();
                restart(e, -1);
            }
            return true;
        }
        if (!live) {
            if (act == MotionEvent.ACTION_UP && host != null) host.onTap();
            return true;
        }
        switch (act) {
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() == 2) {
                    moved = true;
                    restart(e, -1);
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (e.getActionIndex() < 2) restart(e, e.getActionIndex());
                return true;
            case MotionEvent.ACTION_MOVE: {
                boolean two = pinch && e.getPointerCount() >= 2;
                float x = two ? (e.getX(0) + e.getX(1)) / 2 : e.getX(), y = two ? (e.getY(0) + e.getY(1)) / 2 : e.getY();
                if (!moved && Math.hypot(x - x0, y - y0) <= slop) return true;
                if (!moved) {   // без рывка на величину порога
                    moved = true;
                    x0 = x;
                    y0 = y;
                }
                ZoomWindow w = two ? from.pinched(spread(e, 0, 1) / dist, (x0 - pic[0]) / pic[2], (y0 - pic[1]) / pic[3]) : from;
                host.onChange(w.dragged((x - x0) / pic[2], (y - y0) / pic[3]));
                invalidate();
                return true;
            }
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
