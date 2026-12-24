package com.example.autosubs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

/** Тонкая полоса времени в режимах, где таймлайна нет: линия и, если есть, точки приближения, которые можно двигать. */
final class TimeStrip extends View {
    interface Host {
        void onScrub(long us);
        /** Нажали на точку. */
        default void onMark(int i) { }
        default void onMarkStart(int i) { }
        default void onMarkMove(int i, long us) { }
        default void onMarkEnd() { }
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float dp, slop;
    private final Host host;
    private long from, to = 1, at;
    private long[] marks = {};
    private boolean[] bright = {};
    private int held = -1;
    private float x0, grab;
    private boolean moved, touched;

    TimeStrip(Context c, Host host) {
        super(c);
        this.host = host;
        dp = c.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setMinimumHeight(Ui.dp(c, Kit.TOUCH));
        setFocusable(true);
    }

    /** На полосе лежит палец: собирать её заново нельзя. */
    boolean touched() { return touched; }

    void range(long from, long to) {
        this.from = from;
        this.to = Math.max(from + 1, to);
        invalidate();
    }

    void at(long us) {
        at = Math.max(from, Math.min(to, us));
        setContentDescription("Время " + Ui.fmtTenth(at) + " из " + Ui.fmtTenth(to));
        invalidate();
    }

    void marks(long[] us, boolean[] bright) {
        marks = us;
        this.bright = bright;
        invalidate();
    }

    private float side() { return 14 * dp; }

    float x(long us) { return side() + (us - from) / (float) (to - from) * (getWidth() - 2 * side()); }

    private long time(float x) { return from + Math.round(Math.max(0, Math.min(1, (x - side()) / Math.max(1, getWidth() - 2 * side()))) * (double) (to - from)); }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(getContext(), Kit.TOUCH)); }

    @Override protected void onDraw(Canvas cv) {
        float y = getHeight() / 2f, x = x(at);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(3 * dp);
        p.setColor(0x44FFFFFF);
        cv.drawLine(side(), y, getWidth() - side(), y, p);
        p.setColor(Ui.ACCENT);
        cv.drawLine(side(), y, x, y, p);
        for (int i = 0; i < marks.length; i++) {
            float m = x(marks[i]), a = 9 * dp;
            for (int k = 0; k < 2; k++, a -= 2 * dp) {
                path.reset();
                path.moveTo(m, y - a);
                path.lineTo(m + a, y);
                path.lineTo(m, y + a);
                path.lineTo(m - a, y);
                path.close();
                p.setColor(k == 0 ? Ui.BG : bright[i] ? Ui.ACCENT : 0xFFFFFFFF);
                cv.drawPath(path, p);
            }
        }
        p.setColor(0xFFFFFFFF);
        if (marks.length == 0) cv.drawCircle(x, y, 7 * dp, p);
        else cv.drawRoundRect(x - 1.5f * dp, y - 14 * dp, x + 1.5f * dp, y + 14 * dp, 2 * dp, 2 * dp, p);   // линия не закрывает точку под собой
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                getParent().requestDisallowInterceptTouchEvent(true);
                x0 = e.getX();
                moved = false;
                touched = true;
                held = -1;
                float best = 22 * dp;
                for (int i = 0; i < marks.length; i++) {
                    float d = Math.abs(x(marks[i]) - x0);
                    if (d < best) {
                        best = d;
                        held = i;
                        grab = x(marks[i]) - x0;
                    }
                }
                if (held < 0) host.onScrub(time(e.getX()));
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (held < 0) {
                    host.onScrub(time(e.getX()));
                    return true;
                }
                if (!moved && Math.abs(e.getX() - x0) <= slop) return true;
                if (!moved) host.onMarkStart(held);
                moved = true;
                host.onMarkMove(held, time(e.getX() + grab));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                int was = held;
                held = -1;   // до вызова: он может убрать полосу с экрана, и тогда придёт ещё и отмена касания
                touched = false;
                if (was >= 0 && moved) host.onMarkEnd();
                else if (was >= 0 && e.getActionMasked() == MotionEvent.ACTION_UP) host.onMark(was);
                return true;
            default:
                return true;
        }
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo n) {
        super.onInitializeAccessibilityNodeInfo(n);
        n.setClassName("android.widget.SeekBar");
        n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int act, Bundle b) {
        int d = act == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : act == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? -1 : 0;
        if (d == 0) return super.performAccessibilityAction(act, b);
        host.onScrub(Math.max(from, Math.min(to, at + d * Math.max(100_000, (to - from) / 20))));
        return true;
    }
}
