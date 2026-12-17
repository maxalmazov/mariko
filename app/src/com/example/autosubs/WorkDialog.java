package com.example.autosubs;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Красивое окно длительной работы: распознавание, экспорт, скачивание модели. Большие проценты, градиентная полоса, оставшееся время. */
final class WorkDialog {
    /** Полоса прогресса с градиентом и плавным движением; без значения (frac < 0) — бегущий блик. */
    static final class Bar extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float shown = 0f, target = 0f, sweep = 0f;
        private boolean indeterminate = true;
        private final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);

        Bar(Context c) {
            super(c);
            track.setColor(Ui.SURFACE2);
            anim.setDuration(1100);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a -> {
                sweep = (float) a.getAnimatedValue();
                shown += (target - shown) * 0.18f;
                invalidate();
            });
        }

        void set(float frac) {
            indeterminate = frac < 0f;
            if (!indeterminate) target = Math.max(0f, Math.min(1f, frac));
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            anim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            anim.cancel();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), rad = h / 2f;
            r.set(0, 0, w, h);
            cv.drawRoundRect(r, rad, rad, track);
            if (indeterminate) {
                float bw = w * 0.35f, x = -bw + (w + bw) * sweep;
                fill.setShader(new LinearGradient(x, 0, x + bw, 0, new int[]{0x00E9449F, Ui.ACCENT, 0x006A3DFF}, null, Shader.TileMode.CLAMP));
                cv.save();
                cv.clipRect(0, 0, w, h);
                r.set(x, 0, x + bw, h);
                cv.drawRoundRect(r, rad, rad, fill);
                cv.restore();
            } else {
                float fw = Math.max(h, w * shown);
                fill.setShader(new LinearGradient(0, 0, w, 0, new int[]{Ui.ACCENT2, Ui.ACCENT, 0xFFFF8A4C}, null, Shader.TileMode.CLAMP));
                r.set(0, 0, fw, h);
                cv.drawRoundRect(r, rad, rad, fill);
            }
        }
    }

    private final Dialog dlg;
    private final TextView stage, pct, eta, badge;
    private final Bar bar;
    private final long t0 = System.currentTimeMillis();
    private long lastEtaMs = 0;
    private final ObjectAnimator pulse;

    private WorkDialog(Activity a, String title, int iconRes, Runnable onCancel) {
        dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(false);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Ui.dp(a, 24);
        card.setPadding(p, Ui.dp(a, 26), p, Ui.dp(a, 18));
        GradientDrawable bg = Ui.round(a, Ui.SURFACE, 28);
        bg.setStroke(Ui.dp(a, 1), Ui.SURFACE2);
        card.setBackground(bg);

        FrameLayout badgeBox = new FrameLayout(a);
        badgeBox.setBackground(Ui.brandGradient(a, 36));
        ImageView ic = Ui.icon(a, iconRes, 30, 0xFFFFFFFF);
        badgeBox.addView(ic, new FrameLayout.LayoutParams(Ui.dp(a, 30), Ui.dp(a, 30), Gravity.CENTER));
        card.addView(badgeBox, Ui.lp(a, Ui.dp(a, 72), Ui.dp(a, 72), 0, 0, 0, 14));
        pulse = ObjectAnimator.ofPropertyValuesHolder(badgeBox,
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.1f),
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.1f));
        pulse.setDuration(900);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.start();

        TextView t = Ui.text(a, title, 19, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        card.addView(t);

        badge = Ui.text(a, "", 11, Ui.ACCENT, true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(Ui.dp(a, 10), Ui.dp(a, 3), Ui.dp(a, 10), Ui.dp(a, 3));
        badge.setBackground(Ui.round(a, 0x33E9449F, 12));
        badge.setVisibility(View.GONE);
        card.addView(badge, Ui.lp(a, -2, -2, 0, 8, 0, 0));

        pct = Ui.text(a, "", 34, Ui.TEXT, true);
        pct.setTypeface(Ui.brandFont());
        pct.setGravity(Gravity.CENTER);
        card.addView(pct, Ui.lp(a, -1, -2, 0, 12, 0, 6));

        bar = new Bar(a);
        card.addView(bar, Ui.lp(a, -1, Ui.dp(a, 10), 0, 0, 0, 12));

        stage = Ui.text(a, "Подготовка…", 14, Ui.TEXT, false);
        // TalkBack зачитывает смену этапа без перехода фокуса
        stage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        stage.setGravity(Gravity.CENTER);
        card.addView(stage, Ui.lp(a, -1, -2, 0, 0, 0, 4));

        eta = Ui.text(a, " ", 12, Ui.TEXT2, false);
        eta.setGravity(Gravity.CENTER);
        card.addView(eta, Ui.lp(a, -1, -2, 0, 0, 0, 18));

        TextView cancel = Ui.text(a, "Отмена", 14, Ui.TEXT, true);
        cancel.setGravity(Gravity.CENTER);
        GradientDrawable st = Ui.round(a, 0x00000000, 22);
        st.setStroke(Ui.dp(a, 1), Ui.TEXT2);
        cancel.setBackground(st);
        cancel.setOnClickListener(v -> {
            cancel.setText("Останавливаю…");
            cancel.setEnabled(false);
            if (onCancel != null) onCancel.run();
        });
        card.addView(cancel, Ui.lp(a, -1, Ui.dp(a, 44), 0, 0, 0, 0));

        dlg.setContentView(card);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.88f), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(0.6f);
        }
        dlg.show();
    }

    static WorkDialog show(Activity a, String title, int iconRes, Runnable onCancel) {
        return new WorkDialog(a, title, iconRes, onCancel);
    }

    /** Показать подпись движка (например «GigaAM»); пусто — скрыть. */
    void setBadge(String s) {
        if (s == null || s.isEmpty()) {
            badge.setVisibility(View.GONE);
        } else {
            badge.setText(s);
            badge.setVisibility(View.VISIBLE);
        }
    }

    void update(String msg, float frac) {
        stage.setText(msg);
        bar.set(frac);
        if (frac < 0f) {
            pct.setText("");
            eta.setText(" ");
            return;
        }
        pct.setText(String.format(Locale.ROOT, "%d%%", Math.round(frac * 100)));
        long now = System.currentTimeMillis();
        long el = now - t0;
        if (frac >= 0.03f && el > 4000 && now - lastEtaMs > 1000) {
            lastEtaMs = now;
            long left = (long) (el / frac - el) / 1000;
            eta.setText(left < 5 ? "Почти готово" : "Осталось примерно " + fmt(left));
        }
    }

    private static String fmt(long s) {
        if (s < 60) return s + " с";
        long m = s / 60;
        if (m < 60) return m + " мин " + (s % 60) + " с";
        return (m / 60) + " ч " + (m % 60) + " мин";
    }

    void dismiss() {
        pulse.cancel();
        try {
            dlg.dismiss();
        } catch (Throwable ignored) {
        }
    }
}
