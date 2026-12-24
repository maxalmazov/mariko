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
        graph = null;
        final Clip c = shown = e.clipAt(e.posUs);
        if (c == null || c.photo) {
            col.addView(Ui.text(e, c == null ? "Сначала добавьте видео." : "У фото нет скорости. Поставьте линию на видео.", Kit.BODY, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 8));
            return col;
        }
        String[] names = new String[SPEEDS.length];
        int on = -1;
        for (int i = 0; i < SPEEDS.length; i++) {
            names[i] = name(SPEEDS[i]);
            if (c.curve == null && Math.abs(c.speed - SPEEDS[i]) < 0.01f) on = i;
        }
        final int was = on;
        col.addView(Kit.choice(e, "Скорость", names, on, i -> { if (i != was) set(k -> k.changeSpeed(SPEEDS[i])); }));
        if (c.curve == null && (c.speed > PlayerController.MAX_SMOOTH || c.tooFast))
            col.addView(Ui.text(e, "При такой скорости просмотр показывает не все кадры, движение выглядит рывками. В готовом видео всё будет плавно и точно.", Kit.SMALL, Ui.ACCENT, false), Ui.lp(e, -2, -2, 0, 8, 0, 0));

        col.addView(Kit.section(e, "Кривая скорости"));
        final int now = SpeedCurve.preset(SpeedCurve.nodes(c));
        final int curve = c.curve == null ? -1 : now;
        col.addView(Kit.choice(e, "Кривая", SpeedCurve.NAMES, curve, i -> { if (i != curve) set(q -> q.changeCurve(SpeedCurve.PRESETS[i])); }));
        final long span = c.srcSpanUs();
        final TextView len = Ui.text(e, length(c.durationUs), Kit.SMALL, Ui.TEXT2, false);
        final float[] v = SpeedCurve.nodes(c);
        graph = new CurveView(e, v, new CurveView.Listener() {
            @Override public void onMove(float[] n) { len.setText(length(SpeedCurve.lengthUs(n, span))); }
            @Override public void onDone(float[] n) { if (!java.util.Arrays.equals(n, v)) set(q -> q.changeCurve(n)); }
        });
        tick();
        col.addView(graph, Ui.lp(e, -1, Ui.dp(e, 170), 0, 10, 0, 0));
        View[] row = new View[v.length];
        for (int i = 0; i < v.length; i++) {
            final int k = i;
            row[i] = Kit.chip(e, name(v[i]), false, x -> pick(k));
            row[i].setContentDescription("Точка " + (i + 1) + ": " + name(v[i]) + ". Выбрать значение");
        }
        col.addView(Kit.flow(e, row), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        col.addView(len, Ui.lp(e, -2, -2, 0, 8, 0, 0));
        col.addView(Ui.text(e, "Тяните точку вверх, чтобы ускорить, вниз — чтобы замедлить. Часть остаётся одна, её длина меняется. Звук под кривую готовится пару секунд, до этого он звучит приблизительно.", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));

        col.addView(Ui.switchRow(e, "Сохранять высоту голоса", "Для всего проекта. Если выключить, быстрый голос станет тонким, медленный — низким", Project.keepPitch, yes -> {
            Project.push();
            Project.keepPitch = yes;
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

    private void pick(final int k) {
        final float[] vals = {0.25f, 0.3f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.8f, 2f, 2.5f, 3f, 4f};
        String[] n = new String[vals.length];
        for (int i = 0; i < n.length; i++) n[i] = name(vals[i]);
        e.small.choose("Точка " + (k + 1), n, null, () -> {
            float[] v = nodes();
            for (int i = 0; i < vals.length && v != null; i++) if (Math.abs(vals[i] - v[k]) < 0.01f) return i;
            return -1;
        }, i -> {
            float[] q = nodes();
            if (q == null) return;
            q = q.clone();
            q[k] = vals[i];
            final float[] to = q;
            set(c -> c.changeCurve(to));
        });
    }

    private float[] nodes() {
        Clip c = e.clipAt(e.posUs);
        return c == null || c.photo ? null : SpeedCurve.nodes(c);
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
