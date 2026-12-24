package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Открытая панель: заголовок (стрелка назад у вложенных страниц, название, галочка) и содержимое с прокруткой. */
final class PanelHost extends FrameLayout {
    static final int HEAD = 44;
    private final EditorActivity e;
    private final View[] others;
    private PanelScroll scroll;
    private String shown;

    /** others — всё, что стоит по высоте, кроме видео и панели. */
    PanelHost(EditorActivity e, View... others) {
        super(e);
        this.e = e;
        this.others = others;
    }

    void relayout() { if (scroll != null) scroll.requestLayout(); }

    void clear() {
        removeAllViews();
        scroll = null;
        shown = null;
        folded = false;
    }

    /** Панель перестраивается при каждом нажатии: страница остаётся на том же месте, если не просили начать сверху. */
    void show(String name, String title, String parent, View content, boolean fromTop, boolean adjust) {
        final int keep = !fromTop && scroll != null && name.equals(shown) ? scroll.getScrollY() : 0;
        if (!name.equals(shown)) folded = false;
        removeAllViews();
        LinearLayout l = new LinearLayout(e);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(Ui.dp(e, Kit.SIDE), 0, Ui.dp(e, Kit.SIDE), 0);
        View head = head(title, parent);
        l.addView(head, new LinearLayout.LayoutParams(-1, -2));
        View bar = e.typing.bar();
        l.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        final PanelScroll s = new PanelScroll(e, e.typing, adjust, others);
        FrameLayout in = new FrameLayout(e);
        in.setPadding(0, Ui.dp(e, 8), 0, Ui.dp(e, 12));
        in.addView(content, new FrameLayout.LayoutParams(-1, -2));
        s.addView(in, new ViewGroup.LayoutParams(-1, -2));
        l.addView(s, new LinearLayout.LayoutParams(-1, -2));
        scroll = s;
        shown = name;
        if (keep > 0) s.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                s.getViewTreeObserver().removeOnPreDrawListener(this);
                s.scrollTo(0, keep);
                return true;
            }
        });
        addView(l);
        e.syncActive(true);
        e.typing.rebuilt(head, bar, s);
        e.aside.hide(Aside.FOLDED, folded, s);
    }

    // ---------------------------------------------------------------- свёрнутая панель
    private boolean folded;
    private View grab;

    boolean folded() { return folded; }

    /** Свёрнутая панель — один заголовок: остальное место у видео. */
    void fold(boolean on) {
        if (folded == on) return;
        folded = on;
        if (scroll != null) e.aside.hide(Aside.FOLDED, on, scroll);
        describe();
        e.timelineView.fold();
    }

    private void describe() { if (grab != null) grab.setContentDescription(folded ? "Развернуть панель" : "Свернуть панель"); }

    /** Движение по заголовку вниз сворачивает панель, вверх — возвращает; касание ручки меняет одно на другое. */
    private final class Head extends FrameLayout {
        private float y0;
        private boolean pulled;

        Head() { super(e); }

        private boolean track(android.view.MotionEvent m) {
            switch (m.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    y0 = m.getRawY();
                    pulled = false;
                    break;
                case android.view.MotionEvent.ACTION_MOVE:
                    float d = m.getRawY() - y0;
                    if (pulled || Math.abs(d) < Ui.dp(e, 14)) break;
                    pulled = true;
                    fold(d > 0);
                    break;
                default:
            }
            return pulled;
        }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent m) { return track(m); }

        @Override public boolean onTouchEvent(android.view.MotionEvent m) {
            track(m);
            return true;
        }
    }

    private View head(String title, String parent) {
        FrameLayout f = new Head();
        FrameLayout.LayoutParams g = new FrameLayout.LayoutParams(Ui.dp(e, 36), Ui.dp(e, 4), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        g.topMargin = Ui.dp(e, 4);
        f.addView(Kit.grab(e), g);
        LinearLayout row = new LinearLayout(e);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (parent != null) {
            LinearLayout.LayoutParams b = Ui.lp(e, Ui.dp(e, 48), -1, -12, 0, 0, 0);
            row.addView(Kit.icon(e, R.drawable.ic_back, Ui.TEXT, "Назад", v -> e.leaveTo(parent)), b);
        }
        TextView t = Ui.text(e, title, Kit.PANEL, Ui.TEXT, true);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Kit.icon(e, R.drawable.ic_check, Ui.ACCENT, "Готово, закрыть " + title, v -> e.closePanel()), Ui.lp(e, Ui.dp(e, 48), -1, 0, 0, -12, 0));
        f.addView(row, new FrameLayout.LayoutParams(-1, Ui.dp(e, HEAD)));
        grab = new View(e);   // область касания ручки: сама она тоньше пальца
        grab.setOnClickListener(v -> fold(!folded));
        describe();
        f.addView(grab, new FrameLayout.LayoutParams(Ui.dp(e, 96), Ui.dp(e, HEAD), Gravity.CENTER_HORIZONTAL));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, Math.max(1, Ui.dp(e, 0.7f)), Gravity.BOTTOM);
        f.addView(Kit.line(e), p);
        return f;
    }
}
