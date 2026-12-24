package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Режим для правки пальцем на картинке (docs/design.md, 11.2): остаются видео, строка сверху и низкая полоса снизу.
 * Просмотр остаётся тем же самым и на том же месте в дереве, поэтому плеер не перезапускается и кадр не пропадает.
 */
final class FocusMode {
    static final int HEAD = 48;
    /** Низ занимает не больше этой доли экрана. */
    static final float FOOT = 0.25f, PICTURE = 0.6f;

    /** Инструмент режима. */
    abstract static class Tool {
        abstract String title();
        /** Подсказка и не больше трёх элементов; остальное — на страницах, см. pages. */
        abstract void fill(LinearLayout col);
        /** Названия страниц или null. */
        String[] pages() { return null; }
        int page() { return 0; }
        void page(int i) { }
        /** Своя картинка вместо просмотра. */
        View canvas() { return null; }
        /** Полоса времени: от и до, или null. */
        long[] time() { return null; }
        /** Точки на полосе времени. */
        void marks(TimeStrip s) { }
        TimeStrip.Host strip(TimeStrip.Host h) { return h; }
        /** Два пальца увеличивают вид: сам инструмент их не занимает. */
        boolean zooms() { return true; }
        /** Вместо «Закрыть» — «Отменить», каждый жест — свой шаг. */
        boolean undoes() { return false; }
        /** Что из слоёв видно. */
        boolean shows(Sticker st) { return false; }
        boolean subtitles() { return false; }
        Sticker selected() { return null; }
        void open() { }
        /** Экран разложен: можно подогнать вид. */
        void placed() { }
        /** Перед тем как результат станет шагом отмены. */
        void done() { }
        /** Режим закрыт, с галочкой или без. */
        void closed() { }
        /** Линия времени сдвинулась. */
        void moved() { }
    }

    private final EditorActivity e;
    private final LinearLayout root;
    private final FrameLayout frame;
    private final View[] others;
    private final FrameLayout head, foot;
    private final TextView one;
    /** Увеличение вида, общее для просмотра и своих картинок инструментов. */
    final ViewZoom lens = new ViewZoom();
    private Tool tool;
    private Project.Mark mark;
    private long posBefore;
    private View canvas;
    private TimeStrip strip;
    private ImageView play;
    private boolean fresh;

    /** frame — место видео, others — всё, что уходит. */
    FocusMode(EditorActivity e, LinearLayout root, FrameLayout frame, View... others) {
        this.e = e;
        this.root = root;
        this.frame = frame;
        this.others = others;
        head = new FrameLayout(e);
        foot = new FrameLayout(e);
        head.setVisibility(View.GONE);
        foot.setVisibility(View.GONE);
        root.addView(head, 0, new LinearLayout.LayoutParams(-1, Ui.dp(e, HEAD)));
        root.addView(foot, new LinearLayout.LayoutParams(-1, -2));
        one = Kit.chip(e, "1:1", false, v -> lens.reset());
        one.setContentDescription("Вернуть обычный размер");
        one.setVisibility(View.GONE);
        FrameLayout.LayoutParams op = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.LEFT);
        op.setMargins(Ui.dp(e, 8), 0, 0, Ui.dp(e, 4));
        frame.addView(one, op);
        lens.changed = this::lensChanged;
        e.stage.lens = lens;
        e.stage.settled = () -> { if (tool != null && fresh) { fresh = false; tool.placed(); } };
    }

    boolean on() { return tool != null; }

    Tool tool() { return tool; }

    View canvas() { return canvas; }

    private void lensChanged() {
        e.stage.applyLens();
        if (canvas != null) canvas.invalidate();
        one.setVisibility(tool != null && tool.zooms() && lens.on() ? View.VISIBLE : View.GONE);
    }

    void start(Tool t) {
        if (tool != null) finish(true);
        e.player.pause();
        e.typing.close();
        mark = t.undoes() ? null : Project.mark();
        posBefore = e.posUs;
        tool = t;
        fresh = true;
        e.aside.hide(Aside.FOCUS, true, others);
        layout(true);
        head.setVisibility(View.VISIBLE);
        foot.setVisibility(View.VISIBLE);
        e.stage.hold(t.zooms(), t.undoes());
        t.open();
        refresh();
        shown();
        if (android.os.Build.VERSION.SDK_INT >= 28) root.setAccessibilityPaneTitle(t.title());
        else root.announceForAccessibility(t.title());
    }

    /** Во время фокуса видео во всю ширину и без скруглений. */
    private void layout(boolean full) {
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) frame.getLayoutParams();
        int side = Ui.dp(e, full ? 0 : 10);
        p.setMargins(side, 0, side, Ui.dp(e, full ? 0 : 6));
        frame.setLayoutParams(p);
        Kit.video(frame, full ? 0 : Kit.WINDOW);
    }

    private void shown() {
        e.updatePlayUi();
        e.updateStageStickers();
        e.updateStageText();
        e.stageLook.apply();
    }

    /** Высота полосы под временем: не больше четверти экрана, и картинке остаётся не меньше 60 %. */
    private int bar(boolean strip) {
        int full = e.getResources().getDisplayMetrics().heightPixels, room = e.typing.room(), most = Math.round(full * FOOT);
        if (room > 0) most = Math.min(most, room - Ui.dp(e, HEAD) - (strip ? Ui.dp(e, Kit.TOUCH) : 0) - Math.round(full * PICTURE));
        return Math.max(most, Ui.dp(e, 80));
    }

    private boolean tight;
    private final java.util.List<View> later = new java.util.ArrayList<>();

    /** Подсказка: сверху, а когда места совсем мало — под элементами, чтобы они были видны без прокрутки. */
    void note(LinearLayout col, String s) {
        View v = Ui.text(e, s, Kit.SMALL, Ui.TEXT2, false);
        v.setLayoutParams(Ui.lp(e, -1, -2, 0, 4, 0, 4));
        if (tight) later.add(v); else col.addView(v);
    }

    private View chips() {
        LinearLayout chips = new LinearLayout(e);
        String[] names = tool.pages();
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            chips.addView(Kit.chip(e, names[i], i == tool.page(), v -> {
                tool.page(k);
                refresh();
            }), Ui.lp(e, -2, -2, 0, 0, 6, 0));
        }
        final View all = Ui.hscrollReal(e, chips);
        all.post(() -> {   // выбранная страница видна, даже если она в конце ряда
            View on = chips.getChildAt(tool == null ? 0 : tool.page());
            if (on != null) all.scrollTo(Math.max(0, on.getLeft() + on.getWidth() / 2 - all.getWidth() / 2), 0);
        });
        return all;
    }

    /** На маленьком экране страницы стоят вместо названия: оно и так на первой из них. */
    private View top() {
        LinearLayout row = new LinearLayout(e);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(tool.undoes() ? Kit.icon(e, R.drawable.ic_undo, Ui.TEXT, "Отменить", v -> e.undo()) : Kit.icon(e, R.drawable.ic_close, Ui.TEXT, "Закрыть без изменений", v -> finish(false)));
        TextView t = Ui.text(e, tool.title(), Kit.PANEL, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(1);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        row.addView(tight ? chips() : t, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Kit.icon(e, R.drawable.ic_check, Ui.ACCENT, "Готово", v -> finish(true)));
        return row;
    }

    /** Собирает низ заново и показывает нужную картинку. */
    void refresh() {
        if (tool == null) return;
        View c = tool.canvas();
        if (c != canvas) {
            if (canvas != null) frame.removeView(canvas);
            canvas = c;
            if (c != null) frame.addView(c, frame.indexOfChild(e.stage) + 1, new FrameLayout.LayoutParams(-1, -1));
        }
        long[] span = tool.time();
        final int most = bar(span != null);
        tight = tool.pages() != null && most < Ui.dp(e, 130 * Math.max(1, e.getResources().getConfiguration().fontScale));
        head.removeAllViews();
        head.addView(top());
        foot.removeAllViews();
        strip = null;
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        if (span != null) {
            LinearLayout row = new LinearLayout(e);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(play = Kit.icon(e, R.drawable.ic_play, Ui.TEXT, "Воспроизвести", v -> e.togglePlay()));
            strip = new TimeStrip(e, tool.strip(this::scrub));
            strip.range(span[0], span[1]);
            row.addView(strip, new LinearLayout.LayoutParams(0, -2, 1));
            col.addView(row, new LinearLayout.LayoutParams(-1, -2));
            tick();
        }
        LinearLayout in = new LinearLayout(e);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(Ui.dp(e, Kit.SIDE), 0, Ui.dp(e, Kit.SIDE), Ui.dp(e, 6));
        if (tool.pages() != null && !tight) in.addView(chips(), new LinearLayout.LayoutParams(-1, -2));
        later.clear();
        tool.fill(in);
        for (View v : later) in.addView(v);
        // на очень маленьком экране с крупным шрифтом низ прокручивается, но выше своей доли не становится
        ScrollView sv = new ScrollView(e) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST)); }
        };
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(in, new ViewGroup.LayoutParams(-1, -2));
        col.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        foot.addView(col, new FrameLayout.LayoutParams(-1, -2));
    }

    boolean scrubbing() { return strip != null && strip.touched(); }

    private void scrub(long us) {
        e.player.pause();
        e.updatePlayUi();
        e.setPos(us, false);
    }

    /** Линия времени или пуск изменились. */
    void tick() {
        if (tool == null) return;
        if (strip != null) {
            strip.at(e.posUs);
            tool.marks(strip);
            boolean on = e.player.isPlaying();
            play.setImageResource(on ? R.drawable.ic_pause : R.drawable.ic_play);
            play.setContentDescription(on ? "Пауза" : "Воспроизвести");
        }
    }

    /** keep — оставить результат одним шагом отмены, иначе вернуть проект таким, каким он был. */
    void finish(boolean keep) {
        if (tool == null) return;
        Tool t = tool;
        e.player.pause();
        if (keep) t.done();
        tool = null;
        lens.reset();
        e.stage.hold(false, false);
        if (canvas != null) frame.removeView(canvas);
        canvas = null;
        strip = null;
        foot.removeAllViews();
        head.setVisibility(View.GONE);
        foot.setVisibility(View.GONE);
        layout(false);
        e.aside.hide(Aside.FOCUS, false, others);
        if (android.os.Build.VERSION.SDK_INT >= 28) root.setAccessibilityPaneTitle(null);
        t.closed();
        if (mark != null) {
            if (keep) Project.keep(mark);
            else {
                Project.revert(mark);
                e.posUs = posBefore;
            }
            mark = null;
            e.restored();
        } else if (e.panel != null) e.showPanel(e.panel);
        shown();
        e.scheduleAutosave();
    }

    /** Плавно показывает место крупнее: прямоугольник в точках просмотра с серединой cx, cy. */
    void frameOn(float cx, float cy, float w, float h) {
        final float W = e.stage.getWidth(), H = e.stage.getHeight();
        final float[] to = ViewZoom.fit(cx, cy, w, h, W, H, 0.7f), was = {lens.z, lens.x, lens.y};
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(StageView.MS);
        final Tool t = tool;
        a.addUpdateListener(v -> {
            if (tool != t) return;
            float f = (float) v.getAnimatedValue();
            lens.set(was[0] + (to[0] - was[0]) * f, was[1] + (to[1] - was[1]) * f, was[2] + (to[2] - was[2]) * f, W, H);
        });
        a.start();
    }
}
