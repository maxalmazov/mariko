package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import static com.example.autosubs.Actions.Act;

/** Панель действий выбранного объекта (см. Actions): крупные плитки и шторка с остальными под тремя точками. */
final class ActionBar {
    private ActionBar() { }

    interface Host {
        void run(Act a);
        /** Подпись с нынешним значением («Скорость 2×»). */
        default String label(Act a) { return a.label; }
        default boolean enabled(Act a) { return true; }
        /** Плитка подсвечена: раздел открыт или эффект включён. */
        default boolean active(Act a) { return false; }
    }

    static View build(EditorActivity e, Actions.Kind kind, Host h) {
        Act[] acts = Actions.bar(kind);
        return rows(e, acts, Actions.columns(acts.length), h, a -> {
            if (a == Act.MORE) more(e, kind, h); else h.run(a);
        });
    }

    private interface Pick { void on(Act a); }

    private static LinearLayout rows(EditorActivity e, Act[] acts, int cols, Host h, Pick pick) {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < acts.length; i += cols) {
            LinearLayout r = new LinearLayout(e);
            r.setBaselineAligned(false);
            for (int j = 0; j < cols; j++) {
                View v = i + j < acts.length ? tile(e, acts[i + j], h, pick) : new View(e);
                r.addView(v, Ui.lp(e, 0, -1, j == 0 ? 0 : 6, 0, 0, 0, 1f));
            }
            col.addView(r, Ui.lp(e, -1, -2, 0, i == 0 ? 0 : 6, 0, 0));
        }
        return col;
    }

    private static View tile(EditorActivity e, final Act a, Host h, final Pick pick) {
        boolean on = a != Act.MORE && h.active(a), can = a == Act.MORE || h.enabled(a);
        String label = a == Act.MORE ? a.label : h.label(a);
        int color = a == Act.DELETE ? Ui.DANGER : on ? Ui.ACCENT : Ui.TEXT;
        LinearLayout b = new LinearLayout(e);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.ripple(e, on ? Ui.blend(Ui.SURFACE2, Ui.ACCENT, 0.18f) : Ui.SURFACE2, 16));
        b.setPadding(Ui.dp(e, 2), Ui.dp(e, 7), Ui.dp(e, 2), Ui.dp(e, 7));
        b.setMinimumHeight(Ui.dp(e, 62));
        b.addView(Ui.icon(e, a.icon, a == Act.MORE ? 28 : 22, color));
        if (a != Act.MORE) {
            TextView t = Ui.text(e, label, 12, color, on);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(2);
            t.setLineSpacing(0, 0.95f);
            b.addView(t, Ui.lp(e, -1, -2, 0, 3, 0, 0));
        }
        b.setContentDescription(label + (on ? ", включено" : "") + (can ? "" : ", недоступно"));
        b.setEnabled(can);
        b.setAlpha(can ? 1f : 0.4f);
        if (can) b.setOnClickListener(v -> pick.on(a));
        return b;
    }

    private static void more(final EditorActivity e, Actions.Kind kind, final Host h) {
        final List<Actions.Group> groups = Actions.more(kind);
        Ui.sheet(e, Act.MORE.label, (list, close) -> {
            for (Actions.Group g : groups) {
                TextView t = e.section(g.title);
                if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
                list.addView(t);
                list.addView(rows(e, g.acts, Math.min(4, Math.max(3, g.acts.length)), h, a -> {
                    close.run();
                    h.run(a);
                }), Ui.lp(e, -1, -2, 0, 4, 0, 6));
            }
        });
    }
}
