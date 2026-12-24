package com.example.autosubs;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.function.Consumer;

/**
 * Маленькое окно короткого выбора (docs/design.md, 11.4): поднимается снизу вместо таймлайна и панели, видео не темнеет
 * и остаётся целиком. Выбор сразу виден; закрывает касание мимо окна, движение вниз или «Назад».
 */
final class SmallWindow {
    /** Не выше этой доли экрана. */
    static final float SHARE = 0.4f;

    private final EditorActivity e;
    private final TypingMode.Screen root;
    private final View[] others;
    private final Ui.Pull box;
    private Consumer<LinearLayout> fill;
    private String title;

    SmallWindow(EditorActivity e, TypingMode.Screen root, View... others) {
        this.e = e;
        this.root = root;
        this.others = others;
        box = new Ui.Pull(e, this::close) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.round(getResources().getDisplayMetrics().heightPixels * SHARE), MeasureSpec.AT_MOST)); }
        };
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Kit.sheet(e));
        box.setPadding(Ui.dp(e, Kit.SIDE), Ui.dp(e, 8), Ui.dp(e, Kit.SIDE), Ui.dp(e, 12));
        box.setVisibility(View.GONE);
        root.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    boolean on() { return fill != null; }

    void show(String title, Consumer<LinearLayout> fill) {
        this.title = title;
        this.fill = fill;
        box.setTranslationY(0);
        e.aside.hide(Aside.WINDOW, true, others);
        refresh();
        box.setVisibility(View.VISIBLE);
        root.outside(box, this::close);
        if (android.os.Build.VERSION.SDK_INT >= 28) box.setAccessibilityPaneTitle(title);
    }

    /** Выбор изменился: окно показывает его и остаётся открытым. */
    void refresh() {
        if (fill == null) return;
        int y = box.scroll == null ? 0 : box.scroll.getScrollY();
        box.removeAllViews();
        LinearLayout.LayoutParams g = Ui.lp(e, Ui.dp(e, 36), Ui.dp(e, 4), 0, 2, 0, 8);
        g.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        box.addView(Kit.grab(e), g);
        box.addView(Ui.text(e, title, Kit.PANEL, Ui.TEXT, true), Ui.lp(e, -1, -2, 0, 0, 0, 4));
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        fill.accept(col);
        ScrollView sv = new ScrollView(e);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        box.scroll = sv;
        sv.post(() -> sv.scrollTo(0, y));
    }

    void close() {
        if (fill == null) return;
        fill = null;
        root.outside(null, null);
        box.setVisibility(View.GONE);
        box.removeAllViews();
        box.scroll = null;
        e.aside.hide(Aside.WINDOW, false, others);
        if (e.panel != null) e.showPanel(e.panel);
    }

    /** Один вариант из нескольких; применяется сразу. subs — пояснение к выбранному. */
    void choose(String title, String[] names, String[] subs, java.util.function.IntSupplier now, Ui.IntCb cb) {
        show(title, col -> {
            int k = now.getAsInt();
            Kit.choice(col, null, names, subs, k, null, i -> {
                if (i != now.getAsInt()) cb.on(i);
                refresh();
            });
        });
    }

    /** Строки, после которых окно закрывается: дальше открывается системный выбор файла. */
    void menu(String title, int[] icons, String[] names, String[] subs, Ui.IntCb cb) {
        show(title, col -> {
            for (int i = 0; i < names.length; i++) {
                final int k = i;
                col.addView(Kit.row(e, icons[i], names[i], subs[i], false).tap(v -> {
                    close();
                    cb.on(k);
                }), Ui.lp(e, -1, -2, 0, 0, 0, 6));
            }
        });
    }
}
