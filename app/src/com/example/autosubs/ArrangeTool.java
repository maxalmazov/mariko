package com.example.autosubs;

import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** «Расположение»: крупное видео со всеми слоями этого места, на котором их двигают пальцами. */
final class ArrangeTool extends FocusMode.Tool {
    private final EditorActivity e;
    private Sticker sticker;
    private boolean text;
    private TextView name;

    ArrangeTool(EditorActivity e) {
        this.e = e;
        sticker = e.selSticker;
        text = sticker == null && ("captions".equals(e.panel) || "style".equals(e.panel));
    }

    @Override String title() { return "Расположение"; }

    @Override boolean undoes() { return true; }

    @Override long[] time() { return new long[]{0, e.total()}; }

    @Override boolean shows(Sticker st) { return true; }

    @Override boolean subtitles() { return true; }

    @Override Sticker selected() { return sticker != null && Project.stickers.contains(sticker) ? sticker : null; }

    @Override void open() { e.stage.ov.textSel = text; }

    @Override void closed() { e.stage.ov.textSel = false; }

    void choose(Sticker st, boolean text) {
        sticker = st;
        this.text = text;
        label();
    }

    private void label() {
        if (name == null) return;
        Sticker st = selected();
        String s = st == null ? text ? "Субтитры" : "Коснитесь того, что хотите подвинуть" : TextTitle.is(st.key) ? "Текст «" + TextTitle.label(st.key) + "»" : "Стикер";
        if (st != null && StickerStore.isOverlay(st.key)) {
            s = "Видео";
            for (AudioItem a : Project.audios) if (a.id == StickerStore.overlayId(st.key) && a.name != null) s += " · " + e.shortName(a.name);
        }
        name.setText(s);
    }

    @Override void fill(LinearLayout col) {
        name = Ui.text(e, "", Kit.SMALL, Ui.TEXT, false);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(name, Ui.lp(e, -1, -2, 0, 0, 0, 6));
        label();
    }
}
