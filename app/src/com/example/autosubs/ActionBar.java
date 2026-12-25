package com.example.autosubs;

import android.view.View;

import java.util.List;

import static com.example.autosubs.Actions.Act;

/** Панель действий выбранного объекта (см. Actions): крупные плитки и шторка с остальными под тремя точками. */
final class ActionBar {
    private ActionBar() { }

    interface Host {
        void run(Act a);
        /** Открывает действие в режиме настройки. */
        void adjust(Act a);
        /** Подпись с нынешним значением («Скорость 2×»). */
        default String label(Act a) { return a.label; }
        default boolean enabled(Act a) { return true; }
        /** Плитка подсвечена: раздел открыт или эффект включён. */
        default boolean active(Act a) { return false; }
    }

    static View build(EditorActivity e, Actions.Kind kind, Host h) {
        return rows(e, Actions.bar(kind), h, a -> {
            if (a == Act.MORE) more(e, kind, h); else go(kind, h, a);
        });
    }

    private static void go(Actions.Kind kind, Host h, Act a) { if (Actions.mode(kind, a) == Actions.Mode.ADJUST) h.adjust(a); else h.run(a); }

    private interface Pick { void on(Act a); }

    private static View rows(EditorActivity e, Act[] acts, Host h, Pick pick) {
        View[] v = new View[acts.length];
        for (int i = 0; i < acts.length; i++) v[i] = tile(e, acts[i], h, pick);
        return Kit.tiles(e, v);
    }

    private static View tile(EditorActivity e, final Act a, Host h, final Pick pick) {
        boolean on = a != Act.MORE && h.active(a), can = a == Act.MORE || h.enabled(a);
        String label = a == Act.MORE ? a.label : h.label(a);
        View.OnClickListener l = v -> pick.on(a);
        Kit.Tile b = a == Act.DELETE || a == Act.CLEAR ? Kit.dangerTile(e, a.icon, label, l) : Kit.tile(e, a.icon, a == Act.MORE ? null : label, l).select(on);
        b.setContentDescription(label + (on ? ", включено" : "") + (can ? "" : ", недоступно"));
        b.setEnabled(can);
        return b;
    }

    private static void more(final EditorActivity e, Actions.Kind kind, final Host h) {
        final List<Actions.Group> groups = Actions.more(kind);
        Ui.sheet(e, Act.MORE.label, (list, close) -> {
            for (Actions.Group g : groups) {
                list.addView(Kit.section(e, g.title));
                list.addView(rows(e, g.acts, h, a -> {
                    close.run();
                    go(kind, h, a);
                }), Ui.lp(e, -1, -2, 0, 4, 0, 6));
            }
        });
    }
}
