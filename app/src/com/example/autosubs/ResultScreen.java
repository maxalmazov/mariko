package com.example.autosubs;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Экран после сохранения видео: где лежит файл, «Поделиться» и «Открыть». */
final class ResultScreen {
    private ResultScreen() { }

    static void show(final Activity a, final Uri video, String where, String info, Bitmap thumb) {
        final Dialog d = Ui.fullDialog(a);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Ui.dp(a, 20);
        col.setPadding(p, Ui.dp(a, 8), p, p);
        LinearLayout top = new LinearLayout(a);
        ImageView close = Ui.iconButton(a, R.drawable.ic_close, Ui.TEXT, v -> d.dismiss());
        close.setContentDescription("Закрыть и вернуться к монтажу");
        top.addView(close);
        col.addView(top, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout mid = new LinearLayout(a);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        if (thumb != null) {
            ImageView iv = new ImageView(a);
            iv.setImageBitmap(thumb);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            mid.addView(iv, Ui.lp(a, Ui.dp(a, 220), Ui.dp(a, 220), 0, 0, 0, 18));
        }
        mid.addView(Ui.icon(a, R.drawable.ic_check, 36, Ui.ACCENT), Ui.lp(a, Ui.dp(a, 36), Ui.dp(a, 36), 0, 0, 0, 8));
        TextView t = Ui.text(a, "Видео готово", 22, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        mid.addView(t);
        TextView w = Ui.text(a, where + "\n" + info, 14, Ui.TEXT2, false);
        w.setGravity(Gravity.CENTER);
        mid.addView(w, Ui.lp(a, -2, -2, 0, 8, 0, 0));
        col.addView(mid, new LinearLayout.LayoutParams(-1, 0, 1f));

        col.addView(Ui.primaryButton(a, "Поделиться", v -> share(a, video)), Ui.lp(a, -1, Ui.dp(a, 52), 0, 0, 0, 10));
        View open = Ui.actionChip(a, R.drawable.ic_play, "Открыть", false, v -> open(a, video));
        col.addView(open, Ui.lp(a, -1, Ui.dp(a, 52), 0, 0, 0, 0));
        d.setContentView(col);
        d.show();
    }

    private static void share(Activity a, Uri u) {
        try {
            Intent i = new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, u)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(ClipData.newRawUri(null, u));   // без этого система не передаёт право чтения через окно выбора
            a.startActivity(Intent.createChooser(i, "Поделиться видео"));
        } catch (Throwable t) {
            Toast.makeText(a, "Не удалось поделиться: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static void open(Activity a, Uri u) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Throwable t) {
            Toast.makeText(a, "Нет приложения для просмотра", Toast.LENGTH_SHORT).show();
        }
    }
}
