package com.example.autosubs;

import android.view.View;
import android.widget.LinearLayout;

/** Вкладка «Слои»: пока только вход к трём видам слоёв; общий список появится вместе с разделом 5 docs/design.md. */
final class LayersPanel {
    private LayersPanel() { }

    static View build(EditorActivity e) {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(e, "То, что лежит поверх видео", Kit.SMALL, Ui.TEXT2, false));
        col.addView(Kit.tiles(e, Kit.tile(e, R.drawable.ic_overlay, "Видео поверх", v -> e.openLayer("overlay")),
                Kit.tile(e, R.drawable.ic_title, "Текст", v -> e.openLayer("text")),
                Kit.tile(e, R.drawable.ic_sticker, "Стикер", v -> e.openLayer("stickers"))), Ui.lp(e, -1, -2, 0, Kit.GAP, 0, 0));
        col.addView(Ui.text(e, "Слой на видео или на таймлайне открывается касанием.", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 12, 0, 0));
        return col;
    }
}
