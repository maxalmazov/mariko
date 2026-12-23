package com.example.autosubs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

/** График скорости части: пять точек, вверх — быстрее, вниз — медленнее. Шкала от 0,25× до 4×, посередине — 1×. */
final class CurveView extends View {
    interface Listener {
        void onMove(float[] v);
        /** Палец отпущен. */
        void onDone(float[] v);
    }

    private final Listener listener;
    private float[] v;
    private int drag = -1;
    private float grab;
    private final float dp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), dash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    /** Где линия воспроизведения, доля отрезка файла, или −1. */
    private float head = -1;

    CurveView(Context c, float[] v, Listener l) {
        super(c);
        this.v = v;
        listener = l;
        dp = c.getResources().getDisplayMetrics().density;
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(dp);
        dash.setPathEffect(new DashPathEffect(new float[]{4 * dp, 4 * dp}, 0));
        p.setTextSize(11 * dp);
        setBackground(Ui.round(c, Ui.SURFACE2, 16));
        describe();
    }

    void head(float at) {
        head = at;
        invalidate();
    }

    private void describe() {
        StringBuilder b = new StringBuilder("График скорости, точки: ");
        for (int i = 0; i < v.length; i++) b.append(i > 0 ? ", " : "").append(SpeedPanel.name(v[i]));
        setContentDescription(b.append(". Точное значение задаётся кнопками под графиком.").toString());
    }

    private float x(int i) { return 24 * dp + (getWidth() - 48 * dp) * i / (v.length - 1); }

    private float y(float speed) { return getHeight() - 20 * dp - (getHeight() - 40 * dp) * SpeedCurve.height(speed); }

    @Override protected void onDraw(Canvas cv) {
        dash.setColor(0x55FFFFFF);
        cv.drawLine(12 * dp, y(1), getWidth() - 12 * dp, y(1), dash);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.TEXT2);
        cv.drawText("4×", 6 * dp, 14 * dp, p);
        cv.drawText("1×", 6 * dp, y(1) - 4 * dp, p);
        cv.drawText("0,25×", 6 * dp, getHeight() - 6 * dp, p);
        if (head >= 0 && head <= 1) {
            p.setColor(0x88FFFFFF);
            float hx = x(0) + (x(v.length - 1) - x(0)) * head;
            cv.drawRect(hx - dp / 2, 0, hx + dp / 2, getHeight(), p);
        }
        // между точками скорость меняется по прямой, а шкала логарифмическая: рисуем настоящий ход
        path.reset();
        for (int i = 0; i + 1 < v.length; i++) for (int k = 0; k <= 12; k++) {
            float f = k / 12f, px = x(i) + (x(i + 1) - x(i)) * f, py = y(v[i] + (v[i + 1] - v[i]) * f);
            if (i == 0 && k == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3 * dp);
        p.setColor(Ui.ACCENT);
        cv.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < v.length; i++) {
            p.setColor(Ui.ACCENT);
            cv.drawCircle(x(i), y(v[i]), (drag == i ? 14 : 11) * dp, p);
            p.setColor(0xFFFFFFFF);
            cv.drawCircle(x(i), y(v[i]), 6 * dp, p);
        }
        if (drag >= 0) {
            p.setColor(Ui.TEXT);
            p.setTextAlign(Paint.Align.CENTER);
            float ty = y(v[drag]) - 20 * dp;
            cv.drawText(SpeedPanel.name(v[drag]), x(drag), ty < 12 * dp ? y(v[drag]) + 30 * dp : ty, p);
            p.setTextAlign(Paint.Align.LEFT);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                drag = -1;
                float best = 32 * dp;
                for (int i = 0; i < v.length; i++) {
                    float d = Math.abs(e.getX() - x(i));
                    if (d < best && Math.abs(e.getY() - y(v[i])) < 36 * dp) {
                        best = d;
                        drag = i;
                    }
                }
                if (drag < 0) return false;   // мимо точек: панель прокручивается
                grab = e.getY() - y(v[drag]);
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (drag < 0) return false;
                float h = (getHeight() - 20 * dp - (e.getY() - grab)) / (getHeight() - 40 * dp);
                float s = SpeedCurve.speed(h);
                if (Math.abs(s - v[drag]) < 0.01f) return true;
                v = v.clone();
                v[drag] = s;
                listener.onMove(v);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (drag < 0) return false;
                drag = -1;
                describe();
                invalidate();
                listener.onDone(v);
                return true;
            default:
                return drag >= 0;
        }
    }
}
