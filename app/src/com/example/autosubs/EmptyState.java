package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Пустой проект: название и две кнопки на месте видео. */
final class EmptyState {
    private EmptyState() { }

    static View build(EditorActivity e) {
        LinearLayout l = new LinearLayout(e);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(Ui.BG);
        ImageView logo = new ImageView(e);
        logo.setImageResource(R.drawable.ic_launcher);
        android.util.DisplayMetrics dm = e.getResources().getDisplayMetrics();
        boolean small = dm.heightPixels / dm.density < PanelRoom.SHORT;   // место нужно кнопкам, а знак есть и в верхней панели
        if (!small || e.getResources().getConfiguration().fontScale < 1.15f) l.addView(logo, new LinearLayout.LayoutParams(Ui.dp(e, small ? 40 : 96), Ui.dp(e, small ? 40 : 96)));
        TextView brand = Ui.text(e, "Mariko", Kit.LOGO, Ui.TEXT, true);
        brand.setTypeface(Ui.brandFont());
        l.addView(brand, Ui.lp(e, -2, -2, 0, 10, 0, 0));
        TextView sub = Ui.text(e, "Субтитры по голосу, монтаж и музыка.\nВсё на телефоне, без интернета.", Kit.BODY, Ui.TEXT2, false);
        sub.setGravity(Gravity.CENTER);
        l.addView(sub, Ui.lp(e, -2, -2, 24, 8, 24, 0));
        l.addView(Kit.primary(e, "Выбрать видео из галереи", v -> e.pickVideo()), Ui.lp(e, -2, -2, 0, small ? 8 : 22, 0, 0));
        l.addView(Kit.secondary(e, R.drawable.ic_photo, "Собрать из фото", v -> e.pickPhotos()), Ui.lp(e, -2, -2, 0, small ? 2 : 10, 0, 0));
        return l;
    }
}
