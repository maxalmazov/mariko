package com.example.autosubs;

import android.animation.ValueAnimator;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** Вид таймлайна: размер дорожек, что на них показано и что свёрнуто. Настройки приложения, не проекта. */
final class TimelineOptions {
    private static final float[] SCALES = {0.72f, 1f, 1.4f};
    static final String[] SIZES = {"Компактный", "Обычный", "Крупный"};
    /** Самая короткая показанная пауза, десятые доли секунды. */
    static final int PAUSE_MIN = 3, PAUSE_MAX = 30, PAUSE = 7;

    private final EditorActivity e;
    private int size = 1;
    private ValueAnimator anim;
    private FrameLayout grip;
    /** Развёрнутые касанием, пока открыта панель на маленьком экране. */
    private int peek;

    TimelineOptions(EditorActivity e) { this.e = e; }

    private SharedPreferences prefs() { return e.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE); }

    int size() { return size; }

    void load() {
        SharedPreferences sp = prefs();
        e.timeline.showWave = sp.getBoolean("tlWave", true);
        // до 4.9.27 паузы и слова-паразиты были одним переключателем: оба берут его прежнее значение
        boolean speech = sp.getBoolean("tlSpeech", true);
        e.timeline.showPauses = sp.getBoolean("tlPauses", speech);
        e.timeline.showFillers = sp.getBoolean("tlFillers", speech);
        e.timeline.setPause(sp.getInt("tlPauseMin", PAUSE) * 100_000L);
        e.timeline.snapOn = sp.getBoolean("tlSnap", true);
        e.timeline.showBeats = sp.getBoolean("tlBeats", true);
        fold();
        e.timeline.invalidate();
    }

    // ---------------------------------------------------------------- свёрнутые дорожки
    void setFolded(int mask) {
        prefs().edit().putInt("tlFold", mask).apply();
        fold();
    }

    /** Нажали на свёрнутую группу. */
    void unfold(int g) {
        int mask = prefs().getInt("tlFold", 0);
        if ((mask >> g & 1) != 0) mask = LaneLayout.toggle(mask, g);
        peek |= 1 << g;
        setFolded(mask);
    }

    /** Настройка пользователя и то, чему на маленьком экране сейчас нет места. */
    void fold() {
        boolean open = e.panel != null;
        if (!open) peek = 0;
        android.util.DisplayMetrics d = e.getResources().getDisplayMetrics();
        boolean small = d.heightPixels / d.density < PanelRoom.SHORT;
        int sel = e.selAudio != null ? e.selAudio.video ? LaneLayout.WINDOWS : LaneLayout.AUDIO : e.selSticker != null ? TimelineView.groupOf(e.selSticker) : -1;
        e.timeline.setFolded(PanelRoom.folded(prefs().getInt("tlFold", 0), small, open, sel, peek), small && open);
    }

    // ---------------------------------------------------------------- размер
    /** Плавно меняет высоту дорожек; видео при этом плавно подстраивается (StageView). */
    void apply(int to, boolean animate) {
        size = Math.max(0, Math.min(2, to));
        prefs().edit().putInt("tlSize", size).apply();
        describe();
        if (anim != null) anim.cancel();
        if (!animate) {
            e.timeline.setTrackScale(SCALES[size]);
            return;
        }
        final float from = e.timeline.trackScale(), end = SCALES[size];
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(220);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        anim.addUpdateListener(a -> e.timeline.setTrackScale(from + (end - from) * (float) a.getAnimatedValue()));
        anim.start();
    }

    private void describe() { if (grip != null) grip.setContentDescription("Размер таймлайна: " + SIZES[size].toLowerCase(java.util.Locale.ROOT) + ". Потяните вверх или вниз, чтобы изменить"); }

    /** Ручка над таймлайном: вверх — дорожки крупнее, вниз — компактнее, нажатие переключает по кругу. */
    View grip() {
        final FrameLayout g = grip = new FrameLayout(e);
        final View pill = Kit.grab(e);
        g.addView(pill, new FrameLayout.LayoutParams(Ui.dp(e, 36), Ui.dp(e, 4), Gravity.CENTER));
        final float[] y0 = {0};
        final boolean[] moved = {false};
        g.setOnTouchListener((v, m) -> {
            switch (m.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    y0[0] = m.getRawY();
                    moved[0] = false;
                    pill.animate().scaleX(1.4f).setDuration(120).start();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float d = m.getRawY() - y0[0];
                    if (Math.abs(d) <= Ui.dp(e, 28)) return true;
                    int n = size + (d < 0 ? 1 : -1);
                    if (n >= 0 && n <= 2) {
                        apply(n, true);
                        g.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    }
                    y0[0] = m.getRawY();
                    moved[0] = true;
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (!moved[0]) g.performClick();
                    // дальше — как при отмене
                default:
                    pill.animate().scaleX(1f).setDuration(120).start();
                    return true;
            }
        });
        g.setOnClickListener(v -> {
            apply((size + 1) % 3, true);
            Message.show(e, SIZES[size] + " таймлайн");
        });
        describe();
        return g;
    }

    // ---------------------------------------------------------------- окно
    void show() {
        Ui.sheet(e, "Вид таймлайна", (list, close) -> {
            list.addView(Kit.section(e, "Размер"));
            final LinearLayout sizes = new LinearLayout(e);
            list.addView(sizes);
            sizes(sizes);
            list.addView(Kit.section(e, "Показывать"));
            toggle(list, "Волна звука", "На частях видео и дорожках", "tlWave", e.timeline.showWave, null);
            final View[] pause = {null};
            toggle(list, "Паузы", "Промежутки между словами", "tlPauses", e.timeline.showPauses, on -> pause[0].setVisibility(on ? View.VISIBLE : View.GONE));
            pause[0] = Ui.sliderFmt(e, "Самая короткая показанная пауза", PAUSE_MIN, PAUSE_MAX, prefs().getInt("tlPauseMin", PAUSE), v -> CutReview.sec(v * 100_000L), v -> {
                prefs().edit().putInt("tlPauseMin", v).apply();
                load();
            });
            pause[0].setVisibility(e.timeline.showPauses ? View.VISIBLE : View.GONE);
            list.addView(pause[0], Ui.lp(e, -1, -2, 0, 8, 0, 0));
            toggle(list, "Слова-паразиты", "«Э-э», «типа» и другие", "tlFillers", e.timeline.showFillers, null);
            toggle(list, "Доли музыки", "Точки на музыке", "tlBeats", e.timeline.showBeats, null);
            toggle(list, "Прилипание к краям", "К стыкам частей, линии, долям музыки и другим элементам", "tlSnap", e.timeline.snapOn, null);
            list.addView(Kit.section(e, "Свернуть дорожки"));
            for (int g = 0; g < LaneLayout.COUNT; g++) {
                final int k = g;
                list.addView(Ui.switchRow(e, LaneLayout.NAMES[g], null, (prefs().getInt("tlFold", 0) >> g & 1) != 0, on -> {
                    int m = prefs().getInt("tlFold", 0);
                    setFolded(on ? m | 1 << k : m & ~(1 << k));
                }), Ui.lp(e, -1, -2, 0, g == 0 ? 0 : Kit.GAP, 0, 0));
            }
        });
    }

    private void sizes(LinearLayout box) {
        box.removeAllViews();
        box.addView(Kit.choice(e, "Размер", SIZES, size, k -> {
            apply(k, true);
            sizes(box);
        }), new LinearLayout.LayoutParams(-1, -2));
    }

    private void toggle(LinearLayout list, String title, String sub, String key, boolean on, Ui.BoolCb also) {
        list.addView(Ui.switchRow(e, title, sub, on, v -> {
            prefs().edit().putBoolean(key, v).apply();
            load();
            if (also != null) also.on(v);
        }), Ui.lp(e, -1, -2, 0, Kit.GAP, 0, 0));
    }
}
