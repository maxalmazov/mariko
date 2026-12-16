package com.example.autosubs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Интерактивный тур: затемняет экран, подсвечивает нужный элемент и рассказывает о нём. */
final class TourOverlay extends FrameLayout {
    interface Target { View get(); }

    static final class Step {
        final String title, text;
        final Target target;
        final Runnable enter;
        Step(String title, String text, Target target, Runnable enter) {
            this.title = title;
            this.text = text;
            this.target = target;
            this.enter = enter;
        }
    }

    private final List<Step> steps = new ArrayList<>();
    private int idx = -1;
    private final Runnable onFinish;
    private final Paint dim = new Paint(), clear = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF hole = new RectF();
    private boolean hasHole;
    private final LinearLayout card;
    private final TextView title, body, counter;
    private final TextView back, next;

    TourOverlay(Context c, List<Step> list, Runnable onFinish) {
        super(c);
        steps.addAll(list);
        this.onFinish = onFinish;
        setWillNotDraw(false);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        dim.setColor(0xD9000000);
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Ui.dp(c, 2.5f));
        ring.setColor(Ui.ACCENT);

        card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(c, Ui.SURFACE, 22));
        card.setPadding(Ui.dp(c, 18), Ui.dp(c, 16), Ui.dp(c, 18), Ui.dp(c, 12));
        counter = Ui.text(c, "", 12, Ui.ACCENT, true);
        card.addView(counter);
        title = Ui.text(c, "", 19, Ui.TEXT, true);
        card.addView(title, Ui.lp(c, -2, -2, 0, 4, 0, 0));
        body = Ui.text(c, "", 14, Ui.TEXT2, false);
        card.addView(body, Ui.lp(c, -2, -2, 0, 6, 0, 10));
        LinearLayout btns = new LinearLayout(c);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        TextView skip = Ui.chip(c, "Пропустить", false, v -> finish());
        btns.addView(skip);
        btns.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
        back = Ui.chip(c, "Назад", false, v -> go(idx - 1));
        btns.addView(back, Ui.lp(c, -2, -2, 0, 0, 8, 0));
        next = Ui.primaryButton(c, "Далее", v -> go(idx + 1));
        btns.addView(next);
        card.addView(btns);
        addView(card, new FrameLayout.LayoutParams(-1, -2));
        go(0);
    }

    void go(int i) {
        if (i < 0) return;
        if (i >= steps.size()) {
            finish();
            return;
        }
        idx = i;
        Step s = steps.get(i);
        if (s.enter != null) s.enter.run();
        counter.setText("Шаг " + (i + 1) + " из " + steps.size());
        title.setText(s.title);
        body.setText(s.text);
        back.setVisibility(i == 0 ? View.INVISIBLE : View.VISIBLE);
        next.setText(i == steps.size() - 1 ? "Готово" : "Далее");
        // после смены панели даём интерфейсу перестроиться, потом ставим подсветку
        post(this::place);
        postDelayed(this::place, 200);
    }

    private void place() {
        Step s = steps.get(idx);
        View t = s.target == null ? null : s.target.get();
        int[] me = new int[2], tl = new int[2];
        getLocationOnScreen(me);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
        int m = Ui.dp(getContext(), 14);
        lp.setMargins(m, m, m, m);
        if (t != null && t.getWidth() > 0) {
            t.getLocationOnScreen(tl);
            float p = Ui.dp(getContext(), 4);
            hole.set(tl[0] - me[0] - p, tl[1] - me[1] - p, tl[0] - me[0] + t.getWidth() + p, tl[1] - me[1] + t.getHeight() + p);
            hasHole = true;
            float centerY = hole.centerY();
            lp.gravity = centerY > getHeight() / 2f ? Gravity.TOP : Gravity.BOTTOM;
            if (hole.height() > getHeight() * 0.5f) lp.gravity = hole.top > getHeight() / 2f ? Gravity.TOP : Gravity.BOTTOM;
        } else {
            hasHole = false;
            lp.gravity = Gravity.CENTER;
        }
        card.setLayoutParams(lp);
        invalidate();
    }

    @Override protected void onDraw(Canvas cv) {
        cv.drawRect(0, 0, getWidth(), getHeight(), dim);
        if (hasHole) {
            float r = Ui.dp(getContext(), 18);
            cv.drawRoundRect(hole, r, r, clear);
            cv.drawRoundRect(hole, r, r, ring);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) { return true; }

    void finish() {
        ViewGroup p = (ViewGroup) getParent();
        if (p != null) p.removeView(this);
        if (onFinish != null) onFinish.run();
    }
}
