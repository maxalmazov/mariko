package com.example.autosubs;

import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Строка под видео: время, пуск посередине, вид таймлайна и формат кадра. */
final class ControlsBar extends LinearLayout {
    static final int HEIGHT = 46;
    final TextView time, format;
    private final ImageView play;

    ControlsBar(EditorActivity e) {
        super(e);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Ui.dp(e, Kit.SIDE), 0, Ui.dp(e, Kit.SIDE), 0);
        time = Ui.text(e, "0:00,0 / 0:00", Kit.SMALL, Ui.TEXT2, false);
        time.setFontFeatureSettings("tnum");
        addView(time, new LayoutParams(0, -2, 1));
        addView(play = Kit.icon(e, R.drawable.ic_play, Ui.TEXT, "Воспроизвести", v -> e.togglePlay()));
        LinearLayout right = new LinearLayout(e);
        right.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        right.addView(Kit.icon(e, R.drawable.ic_list, Ui.TEXT, "Вид таймлайна", v -> e.timelineView.show()));
        right.addView(format = Kit.chip(e, OutputSpec.ASPECT_LABELS[0], false, v -> choose(e)));
        addView(right, new LayoutParams(0, -2, 1));
    }

    void at(long us, long total) { time.setText(Ui.fmtTenth(us) + " / " + Ui.fmtClock(total)); }

    void playing(boolean on) {
        play.setImageResource(on ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(on ? "Пауза" : "Воспроизвести");
    }

    void format(int i) {
        format.setText(OutputSpec.ASPECT_LABELS[i]);
        format.setContentDescription("Формат кадра: " + OutputSpec.ASPECT_LABELS[i]);
    }

    private static final String[] ASPECT_DESC = {"Авто (как первое видео)", "9:16 (Reels, TikTok, Shorts)",
            "16:9 (YouTube, горизонтальное)", "1:1 (квадрат)", "4:5 (Instagram-пост)"};

    private static void choose(EditorActivity e) {
        String[] names = OutputSpec.ASPECT_LABELS;
        e.small.choose("Формат кадра", names, ASPECT_DESC, () -> Project.aspectIdx, which -> {
            Project.push();
            Project.aspectIdx = which;
            e.onClipsChanged();
        });
    }
}
