package com.example.autosubs;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Пять вкладок внизу экрана. Открытая: акцентный значок, жирная подпись, подложка и полоска под ней. */
final class ToolTabs extends LinearLayout {
    static final String[] KEYS = {"video", "captions", "sound", "layers", "filters"};
    static final String[] NAMES = {"Видео", "Субтитры", "Звук", "Слои", "Фильтры"};
    private static final int[] ICONS = {R.drawable.ic_video, R.drawable.ic_text, R.drawable.ic_music, R.drawable.ic_layers, R.drawable.ic_filter};
    /** Без открытой панели и с ней. */
    static final int HEIGHT = 66, COMPACT = 58;

    interface Pick { void on(String key); }

    ToolTabs(Context c, Pick pick) {
        super(c);
        setPadding(Ui.dp(c, 4), 0, Ui.dp(c, 4), 0);
        for (int i = 0; i < KEYS.length; i++) {
            final String key = KEYS[i];
            LinearLayout t = new LinearLayout(c);
            t.setOrientation(VERTICAL);
            t.setGravity(Gravity.CENTER);
            t.addView(Ui.icon(c, ICONS[i], 26, Ui.TEXT2));
            TextView s = Ui.text(c, NAMES[i], Kit.LABEL, Ui.TEXT2, false);
            s.setGravity(Gravity.CENTER);
            s.setMaxLines(1);
            t.addView(s, new LayoutParams(-1, -2));
            t.addView(new View(c), Ui.lp(c, Ui.dp(c, 18), Ui.dp(c, 3), 0, 2, 0, 0));
            t.setOnClickListener(v -> pick.on(key));
            addView(Kit.states(t), Ui.lp(c, 0, -1, 2, 3, 2, 3, 1f));
        }
        select(null);
    }

    /** null — панель закрыта. */
    void select(String key) {
        Context c = getContext();
        for (int i = 0; i < KEYS.length; i++) {
            boolean on = KEYS[i].equals(key);
            LinearLayout t = (LinearLayout) getChildAt(i);
            Kit.tab(t, on);
            ImageView ic = (ImageView) t.getChildAt(0);
            int s = Ui.dp(c, key == null ? 26 : 22);
            ic.setLayoutParams(new LayoutParams(s, s));
            ic.setImageTintList(android.content.res.ColorStateList.valueOf(on ? Ui.ACCENT : key == null ? Ui.TEXT : Ui.TEXT2));
            TextView n = (TextView) t.getChildAt(1);
            n.setTypeface(on ? Ui.semibold() : Ui.regular());
            n.setTextColor(on ? Ui.TEXT : Ui.TEXT2);
            t.setSelected(on);
            t.setContentDescription(NAMES[i] + (on ? ", открыто" : ""));
        }
        if (getLayoutParams() != null) {
            getLayoutParams().height = Ui.dp(c, key == null ? HEIGHT : COMPACT);
            requestLayout();
        }
    }

    /** С очень крупным системным шрифтом все подписи вместе становятся меньше: размер один, и ничего не обрезано. */
    @Override protected void onMeasure(int w, int h) {
        float full = getResources().getDisplayMetrics().scaledDensity * Kit.LABEL, cell = MeasureSpec.getSize(w) / (float) KEYS.length - Ui.dp(getContext(), 8), widest = Kit.widest(NAMES, full);
        float size = widest > cell ? full * cell / widest : full;
        for (int i = 0; i < getChildCount(); i++) Kit.size((TextView) ((LinearLayout) getChildAt(i)).getChildAt(1), size);
        super.onMeasure(w, h);
    }
}
