package com.example.autosubs;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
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

import java.util.Locale;

final class Ui {
    // Палитра Mariko: глубокий графит + фирменный градиент фиолетовый → розовый → коралловый
    static int BG = 0xFF0B0C10;
    static int SURFACE = 0xFF15171E;
    static int SURFACE2 = 0xFF21242D;
    static int ACCENT = 0xFFE9449F;
    static int ACCENT2 = 0xFF6A3DFF;
    /** Текст на акценте и градиенте: белый, если читается, иначе фон темы. */
    static int ON_ACCENT = 0xFFFFFFFF;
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
        ON_ACCENT = onAccent(i);
    }

    static int onAccent(int theme) { return contrast(0xFFFFFFFF, THEMES[theme][3]) >= 3 ? 0xFFFFFFFF : THEMES[theme][0]; }

    static int accent(int theme) { return THEMES[theme][3]; }

    /** Контраст двух цветов по WCAG. */
    static double contrast(int a, int b) {
        double x = light(a), y = light(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double light(int c) {
        double r = 0;
        double[] k = {0.0722, 0.7152, 0.2126};
        for (int i = 0; i < 3; i++) {
            double v = (c >> 8 * i & 255) / 255.0;
            r += k[i] * (v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
        return r;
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

    static android.graphics.Typeface semibold() { return fSemi; }

    static android.graphics.Typeface regular() { return fReg; }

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

    static View slider(Context c, String title, int min, int max, int val, String suffix, IntCb cb) {
        return slider(c, title, min, max, val, suffix, null, null, cb);
    }

    /** То же, но сообщает о начале и конце каждого движения — чтобы одно движение было одним шагом отмены. */
    static View slider(Context c, String title, int min, int max, int val, String suffix, Runnable onStart, Runnable onStop, IntCb cb) {
        return sliderFmt(c, title, min, max, val, v -> v + suffix, onStart, onStop, cb);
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
        sb.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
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
            @Override public void onStartTrackingTouch(SeekBar s) {
                touching = true;
                Spotlight.hold(l);
                if (onStart != null) onStart.run();
            }
            @Override public void onStopTrackingTouch(SeekBar s) {
                touching = false;
                Spotlight.release();
                if (onStop != null) onStop.run();
            }
        });
        l.addView(head);
        l.addView(sb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return l;
    }

    interface BoolCb { void on(boolean v); }

    static android.widget.Switch toggle(Context c) {
        android.widget.Switch sw = new android.widget.Switch(c);
        sw.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
        sw.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ACCENT, 0x55FFFFFF}));
        return sw;
    }

    /** Строка-переключатель: заголовок, пояснение и крупный выключатель справа. */
    static LinearLayout switchRow(Context c, String title, String sub, boolean on, BoolCb cb) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(round(c, SURFACE2, Kit.CARD));
        row.setMinimumHeight(dp(c, 56));
        row.setPadding(dp(c, Kit.SIDE), dp(c, 8), dp(c, 10), dp(c, 8));
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(c, title, 15, TEXT, true));
        if (sub != null) tx.addView(text(c, sub, Kit.SMALL, TEXT2, false), lp(c, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        android.widget.Switch sw = toggle(c);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, v) -> cb.on(v));
        row.addView(sw);
        sw.setContentDescription(title);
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
        private final int gap, line;
        Flow(Context c) { this(c, 8); }

        /** Между элементами gap; у капсул есть своё поле сверху и снизу, поэтому строки стоят плотнее. */
        Flow(Context c, int gap) {
            super(c);
            this.gap = dp(c, gap);
            line = dp(c, gap == 0 ? 0 : 2);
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
                if (x > 0 && x + gap + w > maxW) {
                    y += rowH + line;
                    x = 0;
                    rowH = 0;
                }
                x += (x > 0 ? gap : 0) + w;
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
                if (x > 0 && x + gap + w > maxW) {
                    y += rowH + line;
                    x = 0;
                    rowH = 0;
                }
                if (x > 0) x += gap;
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
                float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f - dp(c, 6);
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
            row.addView(noneSwatch(c, selected == 0, none), lp(c, dp(c, 48), dp(c, 48), 0, 0, 0, 0));
        }
        for (final int col : PALETTE) {
            View sw = new View(c);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(col);
            boolean sel = (col & 0xFFFFFF) == (selected & 0xFFFFFF);
            g.setStroke(dp(c, sel ? 3 : 1), sel ? ACCENT : 0x66FFFFFF);
            sw.setBackground(new android.graphics.drawable.InsetDrawable(g, dp(c, 5)));
            sw.setContentDescription("Цвет " + String.format(Locale.ROOT, "#%06X", col & 0xFFFFFF) + (sel ? ", выбран" : ""));
            sw.setOnClickListener(v -> cb.on(col));
            row.addView(sw, lp(c, dp(c, 48), dp(c, 48), 0, 0, 0, 0));
        }
        FrameLayout plus = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(SURFACE2);
        plus.setBackground(new android.graphics.drawable.InsetDrawable(g, dp(c, 5)));
        plus.setContentDescription("Свой цвет");
        ImageView ic = icon(c, R.drawable.ic_add, 18, TEXT);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(c, 18), dp(c, 18), Gravity.CENTER);
        plus.addView(ic, ip);
        plus.setOnClickListener(v -> pickColor(c, selected, cb));
        row.addView(plus, lp(c, dp(c, 48), dp(c, 48), 0, 0, 0, 0));
        Flow f = new Flow(c, 0);
        while (row.getChildCount() > 0) {
            View v = row.getChildAt(0);
            row.removeViewAt(0);
            f.addView(v, new ViewGroup.MarginLayoutParams(dp(c, 48), dp(c, 48)));
        }
        return f;
    }

    private static android.app.Dialog activeSheet;

    /**
     * Полноэкранное окно поверх редактора (проекты, обрезка, проверка). Строка состояния остаётся как в
     * редакторе: раньше окна прятали её, и при открытии/закрытии она мигала («появлялся трей»).
     */
    static android.app.Dialog fullDialog(Context c) {
        android.app.Dialog d = new android.app.Dialog(c, android.R.style.Theme_DeviceDefault_NoActionBar);
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
        d.getWindow().setWindowAnimations(0);
        Message.window(d);
        return d;
    }

    /** Кнопки внизу окна; close закрывает его. */
    interface Bottom { View[] of(Runnable close); }

    /** Окно (docs/design.md, раздел 10): заголовок с крестиком, прокрутка, внизу кнопки во всю ширину, главная — последней. */
    static android.app.Dialog window(Context c, String title, View body, Bottom bottom) {
        ScrollView sv = new ScrollView(c);
        sv.addView(body, new ViewGroup.LayoutParams(-1, -2));
        return page(c, title, sv, bottom);
    }

    /** То же, но прокручивается само содержимое: длинное поле видно вместе с кнопкой. */
    static android.app.Dialog page(final Context c, String title, View body, Bottom bottom) {
        final android.app.Dialog d = new android.app.Dialog(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout col = new LinearLayout(c) {
            @Override protected void onMeasure(int w, int h) {
                android.util.DisplayMetrics m = getResources().getDisplayMetrics();
                int high = Math.round(m.heightPixels * 0.92f);
                if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) high = Math.min(high, MeasureSpec.getSize(h));
                super.onMeasure(MeasureSpec.makeMeasureSpec(Math.min(m.widthPixels - dp(c, 24), dp(c, 560)), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(high, MeasureSpec.AT_MOST));
            }
        };
        col.setOrientation(LinearLayout.VERTICAL);
        Kit.window(col);
        col.setPadding(dp(c, Kit.SIDE), dp(c, 8), dp(c, Kit.SIDE), dp(c, 16));
        col.addView(Kit.head(c, title, d::dismiss));
        col.addView(body, new LinearLayout.LayoutParams(-1, -2, 1));   // не помещается — ужимается только прокрутка
        if (bottom != null) for (View v : bottom.of(d::dismiss)) col.addView(v, lp(c, -1, -2, 0, 8, 0, 0));
        d.setContentView(col);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.setLayout(-2, -2);
        Message.window(d);
        if (!(c instanceof android.app.Activity) || !((android.app.Activity) c).isFinishing() && !((android.app.Activity) c).isDestroyed()) d.show();
        return d;
    }

    /** Короткий вопрос или сообщение: пара кнопок вместо окна. */
    static AlertDialog.Builder dialog(Context c) {
        return new AlertDialog.Builder(c, android.R.style.Theme_DeviceDefault_Dialog_Alert) {
            @Override
            public AlertDialog show() {
                AlertDialog d = create();
                // окно нельзя показать от закрытого экрана (фоновая работа доделалась без него)
                if (c instanceof android.app.Activity && (((android.app.Activity) c).isFinishing() || ((android.app.Activity) c).isDestroyed())) return d;
                // Оформление — до показа: раньше фон и кнопки менялись уже на экране, и окно «прыгало»
                try {
                    d.getWindow().setBackgroundDrawable(round(c, SURFACE, 24));
                    d.create();   // строит кнопки без показа окна
                    int[] which = {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL};
                    for (int w : which) {
                        android.widget.Button b = d.getButton(w);
                        if (b != null) {
                            Kit.link(b);
                        }
                    }
                } catch (Throwable ignored) { }
                Message.window(d);
                d.show();
                return d;
            }
        };
    }

    /** Шторка со списком: выбор закрывает её. */
    static android.app.Dialog sheet(final Context c, final String title, final int[] icons, final String[] names, final String[] subs, final boolean[] danger, final int selected, final IntCb cb) {
        return sheet(c, title, (list, close) -> {
            for (int i = 0; i < names.length; i++) {
                final int k = i;
                boolean dg = danger != null && danger[i];
                String sub = subs == null || subs[i] == null || subs[i].isEmpty() ? null : subs[i];
                int icon = icons == null ? 0 : icons[i];
                Kit.Row row = dg ? Kit.dangerRow(c, icon, names[i], sub) : Kit.row(c, icon, names[i], sub, i == selected);
                if (i == selected) row.end(Kit.tick(c));
                row.tap(v -> {
                    close.run();
                    cb.on(k);
                });
                list.addView(row, lp(c, -1, -2, 0, 4, 0, 4));
            }
        });
    }

    /** Нижнее окно, которое закрывается движением вниз, когда содержимое прокручено к началу. */
    static class Pull extends LinearLayout {
        ScrollView scroll;
        private final Runnable close;
        private float y0;
        private boolean dragging;

        Pull(Context c, Runnable close) {
            super(c);
            this.close = close;
        }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                y0 = e.getRawY();
                dragging = false;
            } else if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && e.getRawY() - y0 > dp(getContext(), 10) && (scroll == null || !scroll.canScrollVertically(-1))) return dragging = true;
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
                    if (dragging && getTranslationY() > Math.min(dp(getContext(), 90), getHeight() / 3f)) close.run();
                    else animate().translationY(0).setDuration(150).start();
                    dragging = false;
                    return true;
                default: return true;
            }
        }
    }

    /** Содержимое шторки; close закрывает её после выбора. */
    interface Fill { void into(LinearLayout list, Runnable close); }

    /** Нижняя шторка: одна на экране, закрывается одним движением вниз. */
    static android.app.Dialog sheet(final Context c, final String title, final Fill fill) {
        final android.app.Dialog dlg = new android.app.Dialog(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        // одновременно показывается только одна шторка: лишние закрываем молча
        if (activeSheet != null && activeSheet != dlg && activeSheet.isShowing()) {
            activeSheet.setOnDismissListener(null);
            activeSheet.dismiss();
        }
        activeSheet = dlg;
        Pull root = new Pull(c, dlg::dismiss);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Kit.sheet(c));
        root.setPadding(dp(c, Kit.SIDE), dp(c, 8), dp(c, Kit.SIDE), dp(c, 16));
        View grab = new View(c);
        grab.setBackground(round(c, TEXT2, 3));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(c, 40), dp(c, 5));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.topMargin = dp(c, 4);
        gp.bottomMargin = dp(c, 2);
        root.addView(grab, gp);
        dlg.setOnDismissListener(x -> { if (activeSheet == dlg) activeSheet = null; });
        root.addView(Kit.head(c, title, dlg::dismiss), lp(c, -1, -2, 0, 0, 0, 4));
        ScrollView sv = new ScrollView(c);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        root.scroll = sv;
        fill.into(list, dlg::dismiss);
        root.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(root);
        android.view.Window w = dlg.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.setLayout(-1, -2);
        w.setGravity(Gravity.BOTTOM);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);
        Message.window(dlg);
        dlg.show();
        return dlg;
    }

    static void pickColor(Context c, int initial, IntCb cb) {
        final EditText hex = Kit.field(c, "#RRGGBB");
        hex.setSingleLine();
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setText(String.format(Locale.ROOT, "#%06X", initial & 0xFFFFFF));
        LinearLayout box = Kit.inWindow(c, text(c, "Код цвета в формате #RRGGBB", Kit.SMALL, TEXT2, false), hex);
        TypingMode.lift(window(c, "Свой цвет", box, close -> new View[]{Kit.primary(c, "Применить", v -> {
            try {
                String t = hex.getText().toString().trim();
                int k = Color.parseColor(t.startsWith("#") ? t : "#" + t) | 0xFF000000;
                close.run();
                cb.on(k);
            } catch (Exception e) {
                Message.show(c, "Неверный код цвета");
            }
        })}));
    }

    static String fmtClock(long us) {
        long s = Math.max(0, us) / 1000000;
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Время с десятыми долями: 0:03,2. */
    static String fmtTenth(long us) { return fmtPrecise(us).replace('.', ','); }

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
