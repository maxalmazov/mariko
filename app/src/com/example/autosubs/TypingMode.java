package com.example.autosubs;

import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Набор текста в панели. Пока клавиатура прижата к низу, дорожки, управление и вкладки уступают место полю,
 * сверху остаётся маленький просмотр; закрылась — всё возвращается, как было.
 */
final class TypingMode {
    /** Меньше просмотр не нужен, пока поле помещается. */
    private static final int PREVIEW_DP = 110;

    private final EditorActivity e;
    private final Screen root;
    private final View[] aside;   // уходят на время набора
    private View tabs, bar;       // заголовок открытой панели и строка с «Готово» вместо них
    private PanelScroll scroll;
    private boolean on;
    private int scrollBefore;
    // поле, в котором печатали, когда панель начали собирать заново
    private String keepField;
    private int keepFrom, keepTo;

    TypingMode(EditorActivity e, Screen root, View... aside) {
        this.e = e;
        this.root = root;
        this.aside = aside;
        root.getViewTreeObserver().addOnGlobalLayoutListener(this::update);
    }

    /** Корень экрана: помнит высоту, которую система дала в этот раз, — клавиатура её уже вычла. */
    static final class Screen extends LinearLayout {
        int room;
        private View window;
        private Runnable miss;
        private boolean missed;

        /** Пока открыто маленькое окно, касание мимо него закрывает его и больше ничего не делает. */
        void outside(View window, Runnable miss) {
            this.window = window;
            this.miss = miss;
        }

        @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) missed = window != null && e.getY() < window.getTop();
            if (!missed) return super.dispatchTouchEvent(e);
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP && miss != null) miss.run();
            return true;
        }

        Screen(android.content.Context c) { super(c); }

        @Override protected void onMeasure(int w, int h) {
            room = MeasureSpec.getSize(h);
            super.onMeasure(w, h);
        }
    }

    boolean on() { return on; }

    /** Место редактора по высоте, как его дала система. */
    int room() { return root.room; }

    /** Сколько места снизу заняла клавиатура. */
    static int keyboard(View v) {
        WindowInsets in = v.getRootWindowInsets();
        if (in == null) return 0;
        if (Build.VERSION.SDK_INT >= 30) {
            if (!in.isVisible(WindowInsets.Type.ime())) return 0;
            return Math.max(0, in.getInsets(WindowInsets.Type.ime()).bottom - in.getInsets(WindowInsets.Type.navigationBars()).bottom);
        }
        // до Android 11 клавиатура — часть нижнего отступа; ровно на неё уменьшается содержимое окна
        return Math.max(0, in.getSystemWindowInsetBottom() - in.getStableInsetBottom());
    }

    /** Поле панели, в котором сейчас печатают. */
    EditText field() {
        View f = e.getCurrentFocus();
        if (!(f instanceof EditText) || scroll == null) return null;
        for (android.view.ViewParent p = f.getParent(); p != null; p = p.getParent()) if (p == scroll) return (EditText) f;
        return null;
    }

    private void update() {
        // поле потеряло фокус раньше, чем клавиатура уехала: ждём её, чтобы экран не дёрнулся дважды
        boolean now = (on || field() != null) && TypingRoom.docked(keyboard(root), root.getRootView().getHeight());
        if (now == on) return;
        on = now;
        show();
        final PanelScroll s = scroll;
        if (!on && s != null) s.post(() -> { if (s == scroll && !on) s.scrollTo(0, scrollBefore); });
    }

    private void show() {
        e.aside.hide(Aside.TYPING, on, aside);
        e.aside.hide(Aside.TYPING, on, tabs);
        if (bar != null) bar.setVisibility(on ? View.VISIBLE : View.GONE);
        if (scroll != null) scroll.requestLayout();
    }

    /** Строка с кнопкой, которая закрывает клавиатуру. */
    View bar() {
        LinearLayout l = new LinearLayout(e);
        l.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(Ui.dp(e, 48));
        TextView b = Ui.text(e, "Готово", Kit.BODY, Ui.ACCENT, true);
        Kit.link(b);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(e, 12), 0, Ui.dp(e, 4), 0);
        b.setOnClickListener(v -> close());
        b.setContentDescription("Закрыть клавиатуру");
        l.addView(b);
        l.setVisibility(on ? View.VISIBLE : View.GONE);
        return l;
    }

    /** Поле выбрано, но панель ещё не сдвинулась: сюда она вернётся после набора. */
    void focused(int scrollY) { if (!on) scrollBefore = scrollY; }

    /** Панель собирается заново: запоминает поле и место курсора. */
    void rebuilding() {
        EditText f = on ? field() : null;
        keepField = f != null && f.getTag() instanceof String ? (String) f.getTag() : null;
        if (keepField == null) return;
        keepFrom = f.getSelectionStart();
        keepTo = f.getSelectionEnd();
    }

    /** Панель собрана: курсор возвращается на место, клавиатура остаётся открытой. */
    void rebuilt(View tabs, View bar, PanelScroll scroll) {
        this.tabs = tabs;
        this.bar = bar;
        this.scroll = scroll;
        EditText f = keepField == null ? null : (EditText) scroll.findViewWithTag(keepField);
        keepField = null;
        if (f != null && f.isEnabled()) {
            f.requestFocus();
            int n = f.length();
            f.setSelection(Math.max(0, Math.min(keepFrom, n)), Math.max(0, Math.min(keepTo, n)));
            open(f);
        }
        if (on) show();
    }

    /** Открытых панелей нет. */
    void gone() {
        tabs = bar = null;
        scroll = null;
        if (on) {
            on = false;
            show();
        }
    }

    void open(EditText f) {
        ((InputMethodManager) e.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).showSoftInput(f, 0);
    }

    void close() {
        try {
            View f = e.getCurrentFocus();
            if (f == null) return;
            ((InputMethodManager) e.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0);
            f.clearFocus();
        } catch (Throwable ignored) {
        }
    }

    /** Высота панели, пока открыта клавиатура. taken — что ещё стоит по высоте, кроме просмотра и самой панели. */
    int limit(int taken, View field) {
        int left = root.room - taken;
        return TypingRoom.panel(left, Ui.dp(e, PREVIEW_DP), field == null ? 0 : field.getMeasuredHeight() + 2 * PanelScroll.margin(e));
    }

    /** Окно с полем ввода поднимается над клавиатурой целиком, вместе с кнопками. */
    static <T extends android.app.Dialog> T lift(T d) {
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        return d;
    }
}
