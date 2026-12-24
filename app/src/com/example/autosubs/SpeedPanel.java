package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Скорость части под линией: постоянная, готовые кривые, свой график и высота голоса. */
final class SpeedPanel {
    private final EditorActivity e;
    static final float[] SPEEDS = {0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f, 8f, 10f};
    private CurveView graph;
    private Clip shown;

    SpeedPanel(EditorActivity e) { this.e = e; }

    static String name(float v) {
        float r = Math.round(v * 100) / 100f;
        return (Math.abs(r - Math.round(r)) < 0.01f ? String.valueOf(Math.round(r)) : String.valueOf(r).replace('.', ',')) + "×";
    }

    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout hd = new LinearLayout(e);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.addView(Ui.iconButton(e, R.drawable.ic_back, Ui.TEXT, v -> e.showPanel("video")));
        hd.addView(Ui.text(e, "Скорость части", 17, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(hd);
        graph = null;
        final Clip c = shown = e.clipAt(e.posUs);
        if (c == null || c.photo) {
            col.addView(Ui.text(e, c == null ? "Сначала добавьте видео." : "У фото нет скорости. Поставьте линию на видео.", 14, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 8));
            return col;
        }
        List<View> t = new ArrayList<>();
        for (final float v : SPEEDS) {
            boolean on = c.curve == null && Math.abs(c.speed - v) < 0.01f;
            View b = Ui.miniTile(e, name(v), null, on, x -> { if (!on) set(k -> k.changeSpeed(v)); });
            b.setMinimumHeight(Ui.dp(e, 48));
            b.setContentDescription("Скорость " + name(v) + (on ? ", выбрана" : ""));
            t.add(b);
        }
        col.addView(Ui.grid(e, 5, t));
        if (c.curve == null && (c.speed > PlayerController.MAX_SMOOTH || c.tooFast))
            col.addView(Ui.text(e, "При такой скорости просмотр показывает не все кадры, движение выглядит рывками. В готовом видео всё будет плавно и точно.", 12, Ui.ACCENT, false), Ui.lp(e, -2, -2, 0, 8, 0, 0));

        col.addView(e.section("Кривая скорости"));
        List<View> ps = new ArrayList<>();
        final int now = SpeedCurve.preset(SpeedCurve.nodes(c));
        for (int i = 0; i < SpeedCurve.NAMES.length; i++) {
            final int k = i;
            boolean on = c.curve != null && now == i;
            View b = Ui.miniTile(e, SpeedCurve.NAMES[i], null, on, x -> { if (!on) set(q -> q.changeCurve(SpeedCurve.PRESETS[k])); });
            b.setMinimumHeight(Ui.dp(e, 48));
            b.setContentDescription("Кривая «" + SpeedCurve.NAMES[i] + "»" + (on ? ", выбрана" : ""));
            ps.add(b);
        }
        col.addView(Ui.grid(e, 3, ps));
        final long span = c.srcSpanUs();
        final TextView len = Ui.text(e, length(c.durationUs), 12, Ui.TEXT2, false);
        final float[] v = SpeedCurve.nodes(c);
        graph = new CurveView(e, v, new CurveView.Listener() {
            @Override public void onMove(float[] n) { len.setText(length(SpeedCurve.lengthUs(n, span))); }
            @Override public void onDone(float[] n) { if (!java.util.Arrays.equals(n, v)) set(q -> q.changeCurve(n)); }
        });
        tick();
        col.addView(graph, Ui.lp(e, -1, Ui.dp(e, 170), 0, 10, 0, 0));
        LinearLayout row = new LinearLayout(e);
        for (int i = 0; i < v.length; i++) {
            final int k = i;
            View b = Ui.miniTile(e, name(v[i]), null, false, x -> pick(k, v));
            b.setMinimumHeight(Ui.dp(e, 48));
            b.setContentDescription("Точка " + (i + 1) + ": " + name(v[i]) + ". Выбрать значение");
            row.addView(b, Ui.lp(e, 0, -2, i == 0 ? 0 : 6, 0, 0, 0, 1f));
        }
        col.addView(row, Ui.lp(e, -1, -2, 0, 6, 0, 0));
        col.addView(len, Ui.lp(e, -2, -2, 0, 8, 0, 0));
        col.addView(Ui.text(e, "Тяните точку вверх, чтобы ускорить, вниз — чтобы замедлить. Часть остаётся одна, её длина меняется. Звук под кривую готовится пару секунд, до этого он звучит приблизительно.", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));

        col.addView(Ui.switchRow(e, "Сохранять высоту голоса", "Для всего проекта. Если выключить, быстрый голос станет тонким, медленный — низким", Project.keepPitch, on -> {
            Project.push();
            Project.keepPitch = on;
            e.onClipsChanged();
            e.showPanel("speed");
        }), Ui.lp(e, -1, -2, 0, 10, 0, 0));
        return col;
    }

    private static String length(long us) { return "Длина части: " + Ui.fmtHund(us); }

    /** Линия воспроизведения на графике. */
    void tick() {
        if (graph == null || shown == null || shown.photo || e.clipAt(e.posUs) != shown) return;
        graph.head((float) ((shown.map().source(e.posUs - e.offsetOf(shown)) - shown.srcStartUs) / (double) Math.max(1, shown.srcSpanUs())));
    }

    private void pick(final int k, final float[] v) {
        final float[] vals = {0.25f, 0.3f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.8f, 2f, 2.5f, 3f, 4f};
        String[] n = new String[vals.length];
        int sel = -1;
        for (int i = 0; i < n.length; i++) {
            n[i] = name(vals[i]);
            if (Math.abs(vals[i] - v[k]) < 0.01f) sel = i;
        }
        Ui.sheet(e, "Точка " + (k + 1), null, n, null, null, sel, i -> {
            float[] q = v.clone();
            q[k] = vals[i];
            if (!java.util.Arrays.equals(q, v)) set(c -> c.changeCurve(q));
        });
    }

    /** Одно изменение — один шаг отмены; линия остаётся на том же кадре. */
    private void set(java.util.function.Consumer<Clip> change) {
        Clip c = e.clipAt(e.posUs);
        if (c == null || c.photo || c != shown) return;
        e.player.pause();
        long src = c.map().source(e.posUs - e.offsetOf(c));
        Project.push();
        change.accept(c);
        e.posUs = e.offsetOf(c) + Math.max(0, Math.min(c.durationUs - 1, c.map().local(src)));
        e.onClipsChanged();
        e.showPanel("speed");
    }
}
