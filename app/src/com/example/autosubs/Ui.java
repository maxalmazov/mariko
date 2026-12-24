package com.example.autosubs;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

final class Ui {
    // Палитра Mariko: глубокий графит + фирменный градиент фиолетовый → розовый → коралловый
    static int BG = 0xFF0B0C10;
    static int SURFACE = 0xFF15171E;
    static int SURFACE2 = 0xFF21242D;
    static int ACCENT = 0xFFE9449F;
    static int ACCENT2 = 0xFF6A3DFF;
    static final int ON_ACCENT = 0xFFFFFFFF;
    static int TEXT = 0xFFF4F5F8;
    static int TEXT2 = 0xFF9AA0AD;
    static int DANGER = 0xFFFF6B7A;
    static int CUE = 0xFF3C4A7A;
    static int MUSIC = 0xFF1F7A6B;

    // Шрифты: Onest — интерфейс (кириллица + латиница), Unbounded — логотип и заголовки
    private static android.graphics.Typeface fReg, fSemi, fBold, fBrand;

    // Оформление приложения: 0 — основное (графит + фирменный градиент)
    static final String[] THEME_NAMES = {"Mariko (основная)", "AMOLED чёрная", "Полночь", "Лес", "Закат", "Сливочная ночь"};
    static final String[] THEME_SUB = {"Графит, розово-фиолетовый акцент", "Чистый чёрный, экономит батарею", "Глубокий синий, голубой акцент", "Тёмно-зелёный, мятный акцент", "Тёплый тёмный, оранжевый акцент", "Мягкий коричневый, кремовый акцент"};
    // BG, SURFACE, SURFACE2, ACCENT, ACCENT2, TEXT, TEXT2
    private static final int[][] THEMES = {
            {0xFF0B0C10, 0xFF15171E, 0xFF21242D, 0xFFE9449F, 0xFF6A3DFF, 0xFFF4F5F8, 0xFF9AA0AD},
            {0xFF000000, 0xFF0E0E10, 0xFF1B1B1F, 0xFFE9449F, 0xFF6A3DFF, 0xFFF4F5F8, 0xFF9AA0AD},
            {0xFF080E1C, 0xFF111A2E, 0xFF1B2745, 0xFF4DA3FF, 0xFF6A5CFF, 0xFFEAF1FF, 0xFF93A3C4},
            {0xFF08110E, 0xFF101C17, 0xFF1A2B24, 0xFF3DDBA4, 0xFF1AA37A, 0xFFEAF7F1, 0xFF8FA89D},
            {0xFF140B0B, 0xFF21130F, 0xFF33201A, 0xFFFF8A4C, 0xFFE5484D, 0xFFFFF1EA, 0xFFBFA298},
            {0xFF15110E, 0xFF211B16, 0xFF312922, 0xFFF2C879, 0xFFD98E5B, 0xFFFBF3E6, 0xFFB5A794},
    };
    static int themeIdx = 0;

    /** Цвета для плитки предпросмотра темы: фон, поверхность, акцент. */
    static int[] themePreview(int i) {
        int[] t = THEMES[i];
        return new int[]{t[0], t[1], t[3]};
    }

    static int theme(Context c) {
        return c.getApplicationContext().getSharedPreferences("ui", Context.MODE_PRIVATE).getInt("theme", 0);
    }

    static void setTheme(Context c, int idx) {
        c.getApplicationContext().getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putInt("theme", idx).apply();
        applyTheme(c);
    }

    static void applyTheme(Context c) {
        int i = Math.max(0, Math.min(THEMES.length - 1, theme(c)));
        int[] t = THEMES[i];
        themeIdx = i;
        BG = t[0]; SURFACE = t[1]; SURFACE2 = t[2]; ACCENT = t[3]; ACCENT2 = t[4]; TEXT = t[5]; TEXT2 = t[6];
    }

    static void initFonts(Context c) {
        applyTheme(c);
        if (fReg != null) return;
        android.content.res.AssetManager am = c.getApplicationContext().getAssets();
        try {
            fReg = android.graphics.Typeface.createFromAsset(am, "fonts/Onest-Regular.ttf");
            fSemi = android.graphics.Typeface.createFromAsset(am, "fonts/Onest-SemiBold.ttf");
            fBold = android.graphics.Typeface.createFromAsset(am, "fonts/Onest-ExtraBold.ttf");
            fBrand = android.graphics.Typeface.createFromAsset(am, "fonts/Unbounded-Bold.ttf");
        } catch (Throwable t) {
            fReg = android.graphics.Typeface.DEFAULT;
            fSemi = fBold = fBrand = android.graphics.Typeface.DEFAULT_BOLD;
        }
        SubtitleRenderer.init(c);
    }

    static android.graphics.Typeface brandFont() { return fBrand; }

    /** Фирменный градиент для главных кнопок и акцентов. */
    static GradientDrawable brandGradient(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{ACCENT2, ACCENT, 0xFFFF8A4C});
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    interface IntCb { void on(int v); }

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static LinearLayout.LayoutParams lp(Context c, int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    static LinearLayout.LayoutParams lp(Context c, int w, int h, int l, int t, int r, int b, float weight) {
        LinearLayout.LayoutParams p = lp(c, w, h, l, t, r, b);
        p.weight = weight;
        return p;
    }

    /** Цвет между a и b. */
    static int blend(int a, int b, float k) {
        int r = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) r |= Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return r;
    }

    static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static Drawable ripple(Context c, int color, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), round(c, color, radiusDp), round(c, 0xFFFFFFFF, radiusDp));
    }

    static TextView text(Context c, String s, int sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        initFonts(c);
        t.setTypeface(bold ? fSemi : fReg);
        return t;
    }

    static ImageView icon(Context c, int res, int sizeDp, int tint) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(tint));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return v;
    }

    static ImageView iconButton(Context c, int res, int tint, View.OnClickListener l) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(tint));
        int p = dp(c, 10);
        v.setPadding(p, p, p, p);
        TypedValue tv = new TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        v.setBackgroundResource(tv.resourceId);
        v.setOnClickListener(l);
        // 48 dp — минимальная зона касания по рекомендациям Android; подпись для TalkBack по значку
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
        v.setContentDescription(describeIcon(res));
        return v;
    }

    /** Подпись для кнопки-значка без текста (TalkBack). */
    static String describeIcon(int res) {
        if (res == R.drawable.ic_undo) return "Отменить";
        if (res == R.drawable.ic_redo) return "Повторить";
        if (res == R.drawable.ic_video) return "Проверка: быстрый черновик видео";
        if (res == R.drawable.ic_settings) return "Настройки";
        if (res == R.drawable.ic_play) return "Воспроизвести";
        if (res == R.drawable.ic_pause) return "Пауза";
        if (res == R.drawable.ic_close) return "Закрыть";
        if (res == R.drawable.ic_back) return "Назад";
        if (res == R.drawable.ic_text) return "Переименовать";
        if (res == R.drawable.ic_delete) return "Удалить";
        if (res == R.drawable.ic_check) return "Готово";
        return null;
    }

    /** Закруглённая «таблетка»: выбранная — акцентная. */
    static TextView chip(Context c, String label, boolean selected, View.OnClickListener l) {
        TextView t = text(c, label, 15, selected ? ON_ACCENT : TEXT, selected);
        t.setGravity(Gravity.CENTER);
        t.setBackground(ripple(c, selected ? ACCENT : SURFACE2, 40));
        t.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        t.setMinHeight(dp(c, 46));
        t.setSingleLine();
        t.setOnClickListener(l);
        return t;
    }

    static LinearLayout actionChip(Context c, int iconRes, String label, boolean danger, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ripple(c, SURFACE2, 40));
        r.setPadding(dp(c, 16), 0, dp(c, 18), 0);
        int col = danger ? DANGER : TEXT;
        ImageView ic = icon(c, iconRes, 20, col);
        r.addView(ic);
        TextView t = text(c, label, 15, col, false);
        t.setSingleLine();
        r.addView(t, lp(c, -2, -2, 8, 0, 0, 0));
        r.setMinimumHeight(dp(c, 46));
        r.setOnClickListener(l);
        return r;
    }

    static TextView primaryButton(Context c, String label, View.OnClickListener l) {
        TextView t = text(c, label, 15, ON_ACCENT, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), brandGradient(c, 40), null));
        t.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        t.setMinHeight(dp(c, 52));
        t.setOnClickListener(l);
        return t;
    }

    /** Подпись в одну строку по центру; длинная («Наложение») чуть уменьшается, а не обрезается. */
    static void fitLabel(TextView t, int minSp, int maxSp) {
        t.setGravity(Gravity.CENTER);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            t.setMaxLines(1);   // не setSingleLine: с ней строка считается бесконечной и размер не подбирается
            t.setAutoSizeTextTypeUniformWithConfiguration(minSp, maxSp, 1, TypedValue.COMPLEX_UNIT_SP);
        } else {
            t.setSingleLine();
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
    }

    static LinearLayout toolItem(Context c, int iconRes, String label, View.OnClickListener l) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, dp(c, 10), 0, dp(c, 10));
        TypedValue tv = new TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        v.setBackgroundResource(tv.resourceId);
        ImageView ic = icon(c, iconRes, 28, TEXT);
        v.addView(ic);
        TextView lb = text(c, label, 12, TEXT2, false);
        fitLabel(lb, 9, 12);
        v.addView(lb, lp(c, -1, -2, 0, 3, 0, 0));
        v.setOnClickListener(l);
        return v;
    }

    /**
     * Вкладка инструмента в шапке панели. Активная видна не только цветом: плашка, жирная подпись
     * и полоска снизу; TalkBack слышит «выбрано».
     */
    static LinearLayout toolTab(Context c, int iconRes, String label, boolean active, View.OnClickListener l) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setPadding(0, dp(c, 6), 0, 0);
        v.setMinimumHeight(dp(c, 52));
        LinearLayout pill = new LinearLayout(c);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 3));
        if (active) pill.setBackground(round(c, SURFACE2, 12));
        pill.addView(icon(c, iconRes, 20, active ? ACCENT : TEXT2));
        TextView t = text(c, label, 10, active ? TEXT : TEXT2, active);
        fitLabel(t, 7, 10);
        pill.addView(t, lp(c, -1, -2, 0, 1, 0, 0));
        v.addView(pill, new LinearLayout.LayoutParams(-1, -2));
        View bar = new View(c);
        bar.setBackground(round(c, active ? ACCENT : 0x00000000, 2));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(c, 18), dp(c, 3));
        bp.gravity = Gravity.CENTER_HORIZONTAL;
        bp.topMargin = dp(c, 3);
        v.addView(bar, bp);
        v.setSelected(active);
        v.setContentDescription(label + (active ? ", выбрано" : ""));
        v.setOnClickListener(l);
        return v;
    }

    static View slider(Context c, String title, int min, int max, int val, String suffix, IntCb cb) {
        return slider(c, title, min, max, val, suffix, null, null, cb);
    }

    /** То же, но сообщает о начале и конце каждого движения — чтобы одно движение было одним шагом отмены. */
    static View slider(Context c, String title, int min, int max, int val, String suffix, Runnable onStart, Runnable onStop, IntCb cb) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(c);
        TextView t = text(c, title, 13, TEXT2, false);
        final TextView v = text(c, val + suffix, 13, TEXT, true);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(v);
        SeekBar sb = new SeekBar(c);
        sb.setContentDescription(title);
        sb.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        sb.setMax(max - min);
        sb.setProgress(val - min);
        sb.setProgressTintList(ColorStateList.valueOf(ACCENT));
        sb.setThumbTintList(ColorStateList.valueOf(ACCENT));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(0x44FFFFFF));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                v.setText((min + p) + suffix);
                if (!user) return;
                // клавиатура и TalkBack меняют значение без касания: каждый такой шаг — отдельное движение
                boolean single = !touching;
                if (single && onStart != null) onStart.run();
                cb.on(min + p);
                if (single && onStop != null) onStop.run();
            }
            private boolean touching;
            @Override public void onStartTrackingTouch(SeekBar s) { touching = true; if (onStart != null) onStart.run(); }
            @Override public void onStopTrackingTouch(SeekBar s) { touching = false; if (onStop != null) onStop.run(); }
        });
        l.addView(head);
        l.addView(sb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return l;
    }

    interface Fmt { String f(int v); }

    /** Ползунок со своим форматом значения (например, секунды). Возвращает контейнер; SeekBar — через getTag(). */
    static View sliderFmt(Context c, String title, int min, int max, int val, Fmt fmt, IntCb cb) {
        return sliderFmt(c, title, min, max, val, fmt, null, null, cb);
    }

    static View sliderFmt(Context c, String title, int min, int max, int val, Fmt fmt, Runnable onStart, Runnable onStop, IntCb cb) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(c);
        TextView t = text(c, title, 13, TEXT2, false);
        final TextView v = text(c, fmt.f(val), 13, TEXT, true);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(v);
        SeekBar sb = new SeekBar(c);
        sb.setContentDescription(title);
        sb.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        sb.setMax(Math.max(1, max - min));
        sb.setProgress(Math.max(0, Math.min(max - min, val - min)));
        sb.setProgressTintList(ColorStateList.valueOf(ACCENT));
        sb.setThumbTintList(ColorStateList.valueOf(ACCENT));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(0x44FFFFFF));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                v.setText(fmt.f(min + p));
                if (!user) return;
                boolean single = !touching;   // клавиатура и TalkBack: каждый шаг — отдельное движение
                if (single && onStart != null) onStart.run();
                cb.on(min + p);
                if (single && onStop != null) onStop.run();
            }
            private boolean touching;
            @Override public void onStartTrackingTouch(SeekBar s) { touching = true; if (onStart != null) onStart.run(); }
            @Override public void onStopTrackingTouch(SeekBar s) { touching = false; if (onStop != null) onStop.run(); }
        });
        l.addView(head);
        l.addView(sb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return l;
    }

    /** Сегментный переключатель на всю ширину: крупные равные части, выбранная — акцентная. sel = -1 — ничего не выбрано. */
    static LinearLayout segmented(Context c, String[] names, int sel, IntCb cb) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackground(round(c, SURFACE2, 16));
        row.setPadding(dp(c, 3), dp(c, 3), dp(c, 3), dp(c, 3));
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            boolean on = i == sel;
            TextView t = text(c, names[i], 14, on ? ON_ACCENT : TEXT, on);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine();
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setBackground(on ? round(c, ACCENT, 13) : null);
            t.setOnClickListener(v -> cb.on(k));
            row.addView(t, new LinearLayout.LayoutParams(0, dp(c, 42), 1));
        }
        return row;
    }

    interface BoolCb { void on(boolean v); }

    /** Строка-переключатель: заголовок, пояснение и крупный выключатель справа. */
    static LinearLayout switchRow(Context c, String title, String sub, boolean on, BoolCb cb) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(ripple(c, SURFACE2, 16));
        row.setPadding(dp(c, 16), dp(c, 10), dp(c, 12), dp(c, 10));
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(c, title, 15, TEXT, true));
        if (sub != null) tx.addView(text(c, sub, 12, TEXT2, false), lp(c, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        android.widget.Switch sw = new android.widget.Switch(c);
        sw.setChecked(on);
        sw.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
        sw.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ACCENT, 0x55FFFFFF}));
        sw.setOnCheckedChangeListener((b, v) -> cb.on(v));
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    /** Настоящая горизонтальная прокрутка — только там, где она нужна (наборы стикеров). */
    static View hscrollReal(Context c, View inner) {
        HorizontalScrollView h = new HorizontalScrollView(c);
        h.setHorizontalScrollBarEnabled(false);
        h.setOverScrollMode(View.OVER_SCROLL_NEVER);
        h.addView(inner);
        return h;
    }

    /** Раньше прокручивалась вбок, теперь кнопки переносятся на следующую строку. */
    static View hscroll(Context c, View inner) {
        if (!(inner instanceof LinearLayout) || ((LinearLayout) inner).getOrientation() != LinearLayout.HORIZONTAL) return inner;
        Flow f = new Flow(c);
        LinearLayout row = (LinearLayout) inner;
        while (row.getChildCount() > 0) {
            View v = row.getChildAt(0);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            row.removeViewAt(0);
            if (lp == null) lp = new ViewGroup.MarginLayoutParams(-2, -2);
            if (lp.width == 0 || lp.width == -1) lp.width = -2;
            f.addView(v, lp);
        }
        return f;
    }

    /** Контейнер с переносом: элементы идут слева направо и переходят на новую строку. */
    static final class Flow extends ViewGroup {
        private final int gap;
        Flow(Context c) {
            super(c);
            gap = dp(c, 8);
        }

        @Override protected LayoutParams generateDefaultLayoutParams() { return new MarginLayoutParams(-2, -2); }
        @Override public LayoutParams generateLayoutParams(android.util.AttributeSet a) { return new MarginLayoutParams(getContext(), a); }
        @Override protected LayoutParams generateLayoutParams(LayoutParams p) { return new MarginLayoutParams(p); }
        @Override protected boolean checkLayoutParams(LayoutParams p) { return p instanceof MarginLayoutParams; }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int maxW = MeasureSpec.getSize(wSpec);
            int x = 0, y = 0, rowH = 0, used = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                MarginLayoutParams lp = (MarginLayoutParams) v.getLayoutParams();
                measureChildWithMargins(v, MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), 0, MeasureSpec.UNSPECIFIED, 0);
                int w = v.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
                int h = v.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
                if (x > 0 && x + w > maxW) {
                    y += rowH + gap;
                    x = 0;
                    rowH = 0;
                }
                x += w;
                used = Math.max(used, x);
                rowH = Math.max(rowH, h);
            }
            setMeasuredDimension(MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY ? maxW : Math.min(maxW, used), y + rowH);
        }

        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
            int maxW = r - l;
            int x = 0, y = 0, rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                MarginLayoutParams lp = (MarginLayoutParams) v.getLayoutParams();
                int w = v.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
                int h = v.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
                if (x > 0 && x + w > maxW) {
                    y += rowH + gap;
                    x = 0;
                    rowH = 0;
                }
                v.layout(x + lp.leftMargin, y + lp.topMargin, x + lp.leftMargin + v.getMeasuredWidth(), y + lp.topMargin + v.getMeasuredHeight());
                x += w;
                rowH = Math.max(rowH, h);
            }
        }
    }

    static final int[] PALETTE = {
            0xFFFFFFFF, 0xFFFFEB3B, 0xFFFFC107, 0xFFFF9800, 0xFFFF5722, 0xFFF44336, 0xFFE91E63, 0xFFB388FF,
            0xFF3F51B5, 0xFF2196F3, 0xFF00E5FF, 0xFF35D0BA, 0xFF4CAF50, 0xFFCDDC39,
            0xFF000000, 0xFF424242, 0xFF9E9E9E, 0xFFD7CCC8};

    static View swatches(Context c, int selected, IntCb cb) {
        return swatches(c, selected, false, null, cb);
    }

    /** Кружок «нет»: перечёркнутый, как остальные цвета. */
    static View noneSwatch(Context c, boolean sel, Runnable onClick) {
        View sw = new View(c) {
            @Override protected void onDraw(android.graphics.Canvas cv) {
                float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f - 2f;
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(dp(c, sel ? 3 : 1));
                p.setColor(sel ? ACCENT : 0x66FFFFFF);
                cv.drawCircle(w / 2, h / 2, r, p);
                p.setStrokeWidth(dp(c, 2.5f));
                p.setColor(DANGER);
                p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                float d = r * 0.7071f;
                cv.drawLine(w / 2 - d, h / 2 + d, w / 2 + d, h / 2 - d, p);
            }
        };
        sw.setOnClickListener(v -> onClick.run());
        return sw;
    }

    /** Ряд цветных кружков; первый (если нужен) — «нет», последний «+» открывает выбор своего цвета. */
    static View swatches(Context c, int selected, boolean withNone, Runnable none, IntCb cb) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (withNone) {
            row.addView(noneSwatch(c, selected == 0, none), lp(c, dp(c, 38), dp(c, 38), 4, 4, 4, 4));
        }
        for (final int col : PALETTE) {
            View sw = new View(c);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(col);
            boolean sel = (col & 0xFFFFFF) == (selected & 0xFFFFFF);
            g.setStroke(dp(c, sel ? 3 : 1), sel ? ACCENT : 0x66FFFFFF);
            sw.setBackground(g);
            sw.setOnClickListener(v -> cb.on(col));
            row.addView(sw, lp(c, dp(c, 38), dp(c, 38), 4, 4, 4, 4));
        }
        FrameLayout plus = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(SURFACE2);
        plus.setBackground(g);
        ImageView ic = icon(c, R.drawable.ic_add, 18, TEXT);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(c, 18), dp(c, 18), Gravity.CENTER);
        plus.addView(ic, ip);
        plus.setOnClickListener(v -> pickColor(c, selected, cb));
        row.addView(plus, lp(c, dp(c, 34), dp(c, 34), 4, 4, 8, 4));
        return hscroll(c, row);
    }

    /** Что открыть заново, когда закроется окно, вызванное из шторки. */
    static Runnable pendingReopen;
    private static android.app.Dialog activeSheet;
    private static boolean suppressReopen;

    /** Вызвать из кнопки, после которой возвращаться к шторке не нужно (например, запуск долгой работы). */
    static void skipReopen() { suppressReopen = true; }

    /** Привязывает к окну возврат к шторке-родителю: при закрытии любым способом шторка открывается снова. */
    static void hookReopen(final android.app.Dialog d) {
        final Runnable r = pendingReopen;
        pendingReopen = null;
        d.setOnDismissListener(x -> {
            boolean skip = suppressReopen;
            suppressReopen = false;
            if (r != null && !skip) new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (activeSheet == null || !activeSheet.isShowing()) r.run();
            });
        });
    }

    /** Диалог в стиле приложения: скруглённая карточка и цветные кнопки. */
    /**
     * Полноэкранное окно поверх редактора (проекты, обрезка, проверка). Строка состояния остаётся как в
     * редакторе: раньше окна прятали её, и при открытии/закрытии она мигала («появлялся трей»).
     */
    static android.app.Dialog fullDialog(Context c) {
        android.app.Dialog d = new android.app.Dialog(c, android.R.style.Theme_DeviceDefault_NoActionBar);
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
        d.getWindow().setWindowAnimations(0);
        return d;
    }

    static AlertDialog.Builder dialog(Context c) {
        return new AlertDialog.Builder(c, android.R.style.Theme_DeviceDefault_Dialog_Alert) {
            @Override
            public AlertDialog show() {
                AlertDialog d = create();
                // окно нельзя показать от закрытого экрана (фоновая работа доделалась без него)
                if (c instanceof android.app.Activity && (((android.app.Activity) c).isFinishing() || ((android.app.Activity) c).isDestroyed())) return d;
                hookReopen(d);
                // Оформление — до показа: раньше фон и кнопки менялись уже на экране, и окно «прыгало»
                try {
                    d.getWindow().setBackgroundDrawable(round(c, SURFACE, 24));
                    d.create();   // строит кнопки без показа окна
                    int[] which = {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL};
                    for (int w : which) {
                        android.widget.Button b = d.getButton(w);
                        if (b != null) {
                            b.setTextColor(ACCENT);
                            b.setAllCaps(false);
                            b.setTextSize(15);
                            b.setMinHeight(dp(c, 48));
                        }
                    }
                } catch (Throwable ignored) { }
                d.show();
                return d;
            }
        };
    }

    /** Нижняя шторка со списком действий: иконка-плитка, название, подпись. */
    /** Плитка: значок или крупный символ сверху, подпись снизу. Выбранная подсвечена. */
    /** Компактная плитка для диалогов: строка названия и мелкая подпись, тонкая рамка у выбранной. */
    static LinearLayout miniTile(Context c, String title, String sub, boolean sel, View.OnClickListener l) {
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setMinimumHeight(dp(c, sub == null ? 38 : 46));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(c, 12));
        g.setColor(sel ? (ACCENT & 0x00FFFFFF) | 0x26000000 : SURFACE2);
        g.setStroke(dp(c, sel ? 1.5f : 1f), sel ? ACCENT : 0x14FFFFFF);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), g, null));
        t.setPadding(dp(c, 4), dp(c, 5), dp(c, 4), dp(c, 5));
        TextView tt = text(c, title, 14, sel ? ACCENT : TEXT, true);
        tt.setGravity(Gravity.CENTER);
        tt.setSingleLine();
        t.addView(tt);
        if (sub != null) {
            TextView st = text(c, sub, 10, TEXT2, false);
            st.setGravity(Gravity.CENTER);
            st.setSingleLine();
            st.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.addView(st);
        }
        t.setOnClickListener(l);
        return t;
    }

    static LinearLayout tile(Context c, int iconRes, String glyph, String label, boolean sel, View.OnClickListener l) {
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setMinimumHeight(dp(c, 64));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(c, 14));
        g.setColor(sel ? (ACCENT & 0x00FFFFFF) | 0x33000000 : SURFACE2);
        if (sel) g.setStroke(dp(c, 2), ACCENT);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), g, null));
        t.setPadding(dp(c, 4), dp(c, 8), dp(c, 4), dp(c, 8));
        if (iconRes != 0) t.addView(icon(c, iconRes, 22, sel ? ACCENT : TEXT));
        else if (glyph != null) {
            TextView gt = text(c, glyph, 22, sel ? ACCENT : TEXT, false);
            gt.setGravity(Gravity.CENTER);
            t.addView(gt);
        }
        TextView lb = text(c, label, 12, sel ? TEXT : TEXT2, sel);
        lb.setGravity(Gravity.CENTER);
        lb.setSingleLine();
        lb.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(lb, lp(c, -2, -2, 0, 3, 0, 0));
        t.setOnClickListener(l);
        return t;
    }

    /** Сетка плиток одинаковой ширины в cols колонок. */
    static LinearLayout grid(Context c, int cols, java.util.List<View> items) {
        LinearLayout g = new LinearLayout(c);
        g.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < items.size(); i += cols) {
            LinearLayout r = new LinearLayout(c);
            for (int j = 0; j < cols; j++) {
                View v = i + j < items.size() ? items.get(i + j) : new View(c);
                r.addView(v, lp(c, 0, -2, j == 0 ? 0 : 6, 0, 0, 0, 1f));
            }
            g.addView(r, lp(c, -1, -2, 0, i == 0 ? 0 : 6, 0, 0));
        }
        return g;
    }

    static android.app.Dialog sheet(Context c, String title, int[] icons, String[] names, String[] subs, boolean[] danger, int selected, IntCb cb) {
        return sheet(c, title, icons, names, subs, danger, selected, cb, false);
    }

    /** returns = true: после выбора пункта окно, которое он откроет, при закрытии вернёт эту шторку. */
    static android.app.Dialog sheet(final Context c, final String title, final int[] icons, final String[] names, final String[] subs, final boolean[] danger, final int selected, final IntCb cb, final boolean returns) {
        final Runnable again = () -> sheet(c, title, icons, names, subs, danger, selected, cb, returns);
        return sheet(c, title, (list, close) -> {
            for (int i = 0; i < names.length; i++) {
                final int k = i;
                boolean dg = danger != null && danger[i];
                LinearLayout row = new LinearLayout(c);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(c, 60));
                row.setBackground(ripple(c, i == selected ? SURFACE2 : 0x00000000, 16));
                row.setPadding(dp(c, 8), dp(c, 6), dp(c, 12), dp(c, 6));
                if (icons != null && icons[i] != 0) {
                    FrameLayout tile = new FrameLayout(c);
                    tile.setBackground(round(c, dg ? 0x33E5484D : SURFACE2, 14));
                    tile.addView(icon(c, icons[i], 22, dg ? DANGER : ACCENT), new FrameLayout.LayoutParams(dp(c, 22), dp(c, 22), Gravity.CENTER));
                    row.addView(tile, lp(c, dp(c, 44), dp(c, 44), 0, 0, 14, 0));
                }
                LinearLayout tx = new LinearLayout(c);
                tx.setOrientation(LinearLayout.VERTICAL);
                tx.addView(text(c, names[i], 16, dg ? DANGER : TEXT, false));
                if (subs != null && subs[i] != null && !subs[i].isEmpty())
                    tx.addView(text(c, subs[i], 12, TEXT2, false), lp(c, -2, -2, 0, 2, 0, 0));
                row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
                if (i == selected) row.addView(icon(c, R.drawable.ic_check, 22, ACCENT));
                row.setOnClickListener(v -> {
                    close.run();
                    if (returns) {
                        pendingReopen = again;
                        cb.on(k);
                        if (pendingReopen == again) pendingReopen = null;
                    } else cb.on(k);
                });
                list.addView(row, lp(c, -1, -2, 0, 2, 0, 2));
            }
        });
    }

    /** Содержимое шторки; close закрывает её после выбора. */
    interface Fill { void into(LinearLayout list, Runnable close); }

    /** Нижняя шторка: одна на экране, закрывается одним движением вниз. */
    static android.app.Dialog sheet(final Context c, final String title, final Fill fill) {
        final android.app.Dialog dlg = new android.app.Dialog(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        final Runnable parent = pendingReopen;
        pendingReopen = null;
        // одновременно показывается только одна шторка: лишние закрываем молча
        if (activeSheet != null && activeSheet != dlg && activeSheet.isShowing()) {
            activeSheet.setOnDismissListener(null);
            activeSheet.dismiss();
        }
        activeSheet = dlg;
        final boolean[] picked = {false};
        final ScrollView[] svh = new ScrollView[1];
        final int slop = dp(c, 10);
        LinearLayout root = new LinearLayout(c) {
            float y0;
            boolean dragging;
            @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN: y0 = e.getRawY(); dragging = false; break;
                    case android.view.MotionEvent.ACTION_MOVE: {
                        float d = e.getRawY() - y0;
                        if (d > slop && (svh[0] == null || !svh[0].canScrollVertically(-1))) { dragging = true; return true; }
                        break;
                    }
                    default: break;
                }
                return false;
            }
            @Override public boolean onTouchEvent(android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN: y0 = e.getRawY(); dragging = true; return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        if (dragging) setTranslationY(Math.max(0, e.getRawY() - y0));
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        if (dragging && getTranslationY() > dp(c, 90)) dlg.dismiss();
                        else animate().translationY(0).setDuration(150).start();
                        dragging = false;
                        return true;
                    default: return true;
                }
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        float r = dp(c, 24);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        root.setBackground(bg);
        root.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 16));
        View grab = new View(c);
        grab.setBackground(round(c, TEXT2, 3));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(c, 40), dp(c, 5));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.topMargin = dp(c, 4);
        gp.bottomMargin = dp(c, 14);
        root.addView(grab, gp);
        dlg.setOnDismissListener(x -> {
            if (activeSheet == dlg) activeSheet = null;
            if (!picked[0] && parent != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (activeSheet == null || !activeSheet.isShowing()) parent.run();
            });
        });
        if (title != null) root.addView(text(c, title, 18, TEXT, true), lp(c, -2, -2, 10, 0, 10, 8));
        ScrollView sv = new ScrollView(c);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        svh[0] = sv;
        fill.into(list, () -> {
            picked[0] = true;
            dlg.dismiss();
        });
        root.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(root);
        android.view.Window w = dlg.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.setLayout(-1, -2);
        w.setGravity(Gravity.BOTTOM);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);
        dlg.show();
        return dlg;
    }

    static void pickColor(Context c, int initial, IntCb cb) {
        final EditText hex = new EditText(c);
        hex.setSingleLine();
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setText(String.format(Locale.ROOT, "#%06X", initial & 0xFFFFFF));
        hex.setTextColor(TEXT);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 20);
        box.setPadding(p, p / 2, p, 0);
        box.addView(text(c, "Код цвета в формате #RRGGBB", 13, TEXT2, false));
        box.addView(hex);
        TypingMode.lift(dialog(c).setTitle("Свой цвет").setView(box)
                .setPositiveButton("Применить", (d, w) -> {
                    try {
                        String s = hex.getText().toString().trim();
                        if (!s.startsWith("#")) s = "#" + s;
                        cb.on(Color.parseColor(s) | 0xFF000000);
                    } catch (Exception e) {
                        Toast.makeText(c, "Неверный код цвета", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null).show());
    }

    static String fmtClock(long us) {
        long s = Math.max(0, us) / 1000000;
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Время с сотыми долями: 0:03,27. */
    static String fmtHund(long us) {
        long cs = Math.max(0, us) / 10000;
        return String.format(Locale.ROOT, "%d:%02d,%02d", cs / 6000, (cs / 100) % 60, cs % 100);
    }

    static String fmtPrecise(long us) {
        long ds = Math.max(0, us) / 100000;
        return String.format(Locale.ROOT, "%d:%02d.%d", ds / 600, (ds / 10) % 60, ds % 10);
    }
}
