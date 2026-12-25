package com.example.autosubs;

import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/**
 * Все кнопки, плитки, карточки и поля приложения (docs/design.md, раздел 1). Экраны только собирают их:
 * своих фонов, размеров текста и кнопок нигде нет, за этим следит DesignCheck в tests/run.sh.
 */
final class Kit {
    private Kit() { }

    // ---------------------------------------------------------------- размеры текста
    static final int DIGITS = 32, LOGO = 28, TITLE = 20, PANEL = 16, BODY = 15, CHIP = 14, SMALL = 13, LABEL = 12, CAPTION = 11;
    /** Боковые поля и промежутки. */
    static final int SIDE = 14, GAP = 8;
    static final int CARD = 16, WINDOW = 24, TILE = 14;
    /** Меньше этого пальцем не попасть, даже если кнопка выглядит ниже. */
    static final int TOUCH = 48;

    // ---------------------------------------------------------------- состояния
    /** Нажатая кнопка — 60 %, недоступная — 40 %. Одинаково у всех. */
    static <T extends View> T states(T v) {
        StateListAnimator a = new StateListAnimator();
        a.addState(new int[]{-android.R.attr.state_enabled}, alpha(0.4f, 0));
        a.addState(new int[]{android.R.attr.state_pressed}, alpha(0.6f, 0));
        a.addState(new int[]{}, alpha(1f, 120));
        v.setStateListAnimator(a);
        return v;
    }

    private static ObjectAnimator alpha(float to, int ms) { return ObjectAnimator.ofFloat(null, View.ALPHA, to).setDuration(ms); }

    /** Кнопка высотой h внутри зоны касания не ниже TOUCH. */
    private static void capsule(View v, Drawable bg, int h) {
        Context c = v.getContext();
        int in = Ui.dp(c, Math.max(0, TOUCH - h) / 2f);
        int l = v.getPaddingLeft(), r = v.getPaddingRight();
        v.setBackground(in == 0 ? bg : new InsetDrawable(bg, 0, in, 0, in));
        v.setPadding(l, 0, r, 0);   // фон с полями подменяет собственные отступы кнопки
        v.setMinimumHeight(Ui.dp(c, Math.max(TOUCH, h)));
        if (v instanceof TextView) ((TextView) v).setMinHeight(Ui.dp(c, Math.max(TOUCH, h)));
        states(v);
    }

    /** Фон выбранной плитки или карточки: акцент на 20 % и рамка. */
    static GradientDrawable selected(Context c, int base, float radius) {
        GradientDrawable g = Ui.round(c, Ui.blend(base, Ui.ACCENT, 0.2f), radius);
        g.setStroke(Ui.dp(c, 2), Ui.ACCENT);
        return g;
    }

    // ---------------------------------------------------------------- кнопки
    /** Главное действие: одно на панель или окно. */
    static TextView primary(Context c, String label, View.OnClickListener l) {
        TextView t = Ui.text(c, label, BODY, Ui.ON_ACCENT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 22), 0, Ui.dp(c, 22), 0);
        capsule(t, Ui.brandGradient(c, 40), 52);
        t.setOnClickListener(l);
        return t;
    }

    static LinearLayout secondary(Context c, int icon, String label, View.OnClickListener l) { return button(c, icon, label, Ui.TEXT, l); }

    /** Любое «удалить» и «убрать». */
    static LinearLayout danger(Context c, int icon, String label, View.OnClickListener l) { return button(c, icon, label, Ui.DANGER, l); }

    private static LinearLayout button(Context c, int icon, String label, int color, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER);
        r.setPadding(Ui.dp(c, 18), 0, Ui.dp(c, 18), 0);
        if (icon != 0) r.addView(Ui.icon(c, icon, 20, color), Ui.lp(c, Ui.dp(c, 20), Ui.dp(c, 20), 0, 0, 8, 0));
        TextView t = Ui.text(c, label, BODY, color, false);
        t.setGravity(Gravity.CENTER);
        r.addView(t);
        capsule(r, Ui.round(c, Ui.SURFACE2, 40), 46);
        r.setOnClickListener(l);
        return r;
    }

    /** Один из нескольких вариантов; выбранный — акцентный. */
    static TextView chip(Context c, String label, boolean on, View.OnClickListener l) {
        TextView t = Ui.text(c, label, CHIP, on ? Ui.ON_ACCENT : Ui.TEXT, on);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 16), 0, Ui.dp(c, 16), 0);
        capsule(t, Ui.round(c, on ? Ui.ACCENT : Ui.SURFACE2, 40), 40);
        t.setSelected(on);
        t.setOnClickListener(l);
        return t;
    }

    /** Кнопка внутри карточки: на её фоне обычная не видна. */
    static <T extends View> T onCard(T v) {
        if (!v.isSelected()) capsule(v, Ui.round(v.getContext(), Ui.SURFACE, 40), v instanceof TextView ? 40 : 46);
        return v;
    }

    static ImageView icon(Context c, int res, int tint, String label, View.OnClickListener l) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(android.content.res.ColorStateList.valueOf(tint));
        int p = Ui.dp(c, (TOUCH - 24) / 2f);
        v.setPadding(p, p, p, p);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, TOUCH), Ui.dp(c, TOUCH)));
        v.setContentDescription(label);
        v.setOnClickListener(l);
        return states(v);
    }

    /** Кнопки системных окон: только акцентный текст. */
    static void link(TextView b) {
        b.setTextColor(Ui.ACCENT);
        b.setAllCaps(false);
        b.setTextSize(BODY);
        b.setTypeface(Ui.semibold());
        b.setMinHeight(Ui.dp(b.getContext(), TOUCH));
    }

    // ---------------------------------------------------------------- плитки
    /** Плитка действия: значок (или знак) сверху, подпись снизу. */
    static final class Tile extends LinearLayout {
        final TextView label;
        private final View face;
        private final boolean danger;

        private Tile(Context c, int icon, String glyph, Typeface font, String text, boolean danger) {
            super(c);
            this.danger = danger;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setMinimumHeight(Ui.dp(c, 64));
            setPadding(Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 8));
            int color = danger ? Ui.DANGER : Ui.TEXT;
            if (glyph != null) {
                TextView g = Ui.text(c, glyph, 22, color, false);
                if (font != null) g.setTypeface(font);
                g.setIncludeFontPadding(false);
                face = g;
                addView(g);
            } else {
                face = Ui.icon(c, icon, 22, color);
                addView(face);
            }
            // после дефиса и перед «.srt» переносить можно, внутри слова — никогда
            label = text == null ? null : Ui.text(c, text.replace("-", "-\u200B").replace(" .", "\n."), LABEL, color, false);
            if (label != null) {
                label.setGravity(Gravity.CENTER);
                label.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
                label.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
                addView(label, Ui.lp(c, -1, -2, 0, 6, 0, 0));
            }
            setContentDescription(text);
            select(false);
            states(this);
        }

        Tile select(boolean on) {
            Context c = getContext();
            setBackground(on ? Kit.selected(c, Ui.SURFACE2, TILE) : Ui.round(c, Ui.SURFACE2, TILE));
            if (!danger && face instanceof ImageView) ((ImageView) face).setImageTintList(android.content.res.ColorStateList.valueOf(on ? Ui.ACCENT : Ui.TEXT));
            setSelected(on);
            return this;
        }

        /** Ни одно слово не рвётся, и строк не больше двух. */
        boolean fits(int width) {
            if (label == null) return true;
            int w = width - getPaddingLeft() - getPaddingRight();
            TextPaint p = label.getPaint();
            for (String s : label.getText().toString().split("[\u200B ]")) if (p.measureText(s) > w) return false;
            return w > 0 && new StaticLayout(label.getText(), p, w, Layout.Alignment.ALIGN_CENTER, 1, 0, true).getLineCount() <= 2;
        }
    }

    static Tile tile(Context c, int icon, String label, View.OnClickListener l) { return tile(new Tile(c, icon, null, null, label, false), l); }

    static Tile dangerTile(Context c, int icon, String label, View.OnClickListener l) { return tile(new Tile(c, icon, null, null, label, true), l); }

    /** Вместо значка — крупный знак своим шрифтом. */
    static Tile glyph(Context c, String glyph, Typeface font, String label, View.OnClickListener l) { return tile(new Tile(c, 0, glyph, font, label, false), l); }

    private static Tile tile(Tile t, View.OnClickListener l) {
        t.setOnClickListener(l);
        return t;
    }

    static TileGrid tiles(Context c, View... v) { return new TileGrid(c, v); }

    static TileGrid tiles(Context c, List<? extends View> v) { return new TileGrid(c, v.toArray(new View[0])); }

    /**
     * Плитки одной группы: до четырёх в ряду, если хоть одно слово не помещается — три. С очень крупным системным
     * шрифтом и трёх бывает мало, тогда две: слова не рвутся никогда. Пустых мест нет: плитки делятся по рядам поровну,
     * и каждый ряд занимает всю ширину. Картинки (фильтры) стоят обычной сеткой: они все одного размера.
     */
    static final class TileGrid extends ViewGroup {
        private final int gap;
        private final boolean fill;
        private int cols = 4;

        private TileGrid(Context c, View... v) {
            super(c);
            gap = Ui.dp(c, GAP);
            boolean f = true;
            for (View x : v) {
                addView(x);
                f &= x instanceof Tile;
            }
            fill = f;
        }

        /** Сколько плиток в каждом ряду: 5 — это 3 и 2, 8 — 4 и 4 или 3, 3 и 2. */
        static int[] rows(int n, int cols, boolean fill) {
            int[] r = new int[(n + cols - 1) / cols];
            for (int i = 0; i < r.length; i++) r[i] = fill ? n / r.length + (i < n % r.length ? 1 : 0) : Math.min(cols, n - i * cols);
            return r;
        }

        private int cell(int w, int n) { return (w - gap * (n - 1)) / n; }

        private int wide(int row) { return fill ? row : cols; }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), h = 0, k = 0;
            for (cols = 4; cols > 2; cols--) if (fits(w)) break;
            for (int n : rows(getChildCount(), cols, fill)) {
                int cw = MeasureSpec.makeMeasureSpec(cell(w, wide(n)), MeasureSpec.EXACTLY), row = 0;
                for (int j = k; j < k + n; j++) {
                    getChildAt(j).measure(cw, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    row = Math.max(row, getChildAt(j).getMeasuredHeight());
                }
                for (int j = k; j < k + n; j++) getChildAt(j).measure(cw, MeasureSpec.makeMeasureSpec(row, MeasureSpec.EXACTLY));
                h += row + (k == 0 ? 0 : gap);
                k += n;
            }
            setMeasuredDimension(w, h);
        }

        private boolean fits(int w) {
            int k = 0;
            for (int n : rows(getChildCount(), cols, fill)) for (int j = 0; j < n; j++) {
                View v = getChildAt(k++);
                if (v instanceof Tile ? !((Tile) v).fits(cell(w, wide(n))) : v.getMinimumWidth() > cell(w, wide(n))) return false;
            }
            return true;
        }

        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
            int y = 0, k = 0;
            for (int n : rows(getChildCount(), cols, fill)) {
                int x = 0, h = 0;
                for (int j = 0; j < n; j++) {
                    View v = getChildAt(k++);
                    v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
                    x += v.getMeasuredWidth() + gap;
                    h = v.getMeasuredHeight();
                }
                y += h + gap;
            }
        }
    }

    // ---------------------------------------------------------------- выбор одного из нескольких
    /** Переключатель на всю ширину: 2–4 равных варианта. on = −1 — ничего не выбрано. */
    private static LinearLayout segments(Context c, String[] names, int on, boolean[] off, Ui.IntCb cb) {
        LinearLayout row = new LinearLayout(c);
        row.setBackground(Ui.round(c, Ui.SURFACE2, 16));
        int p = Ui.dp(c, 3);
        row.setPadding(p, 0, p, 0);
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView t = Ui.text(c, names[i], CHIP, i == on ? Ui.ON_ACCENT : Ui.TEXT, i == on);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(1);
            if (i == on) {
                t.setBackground(new InsetDrawable(Ui.round(c, Ui.ACCENT, 13), 0, p, 0, p));
                t.setPadding(0, 0, 0, 0);
            }
            t.setSelected(i == on);
            t.setOnClickListener(v -> cb.on(k));
            if (off != null && off[i]) t.setAlpha(0.4f);
            else states(t);
            row.addView(t, new LinearLayout.LayoutParams(0, Ui.dp(c, TOUCH), 1));
        }
        return row;
    }

    /** Выбор: переключатель, а если подписи в него не помещаются или вариантов больше четырёх — чипы. */
    static final class Choice extends FrameLayout {
        private final LinearLayout row;
        private final Ui.Flow flow;
        private final int widest;

        private Choice(Context c, String title, String[] names, int on, boolean[] off, Ui.IntCb cb) {
            super(c);
            row = names.length > 4 ? null : segments(c, names, on, off, cb);
            if (row != null) addView(row, new FrameLayout.LayoutParams(-1, -2));
            flow = new Ui.Flow(c);
            float w = 0;
            for (int i = 0; i < names.length; i++) {
                final int k = i;
                TextView t = chip(c, names[i], i == on, v -> cb.on(k));
                if (off != null && off[i]) {   // нажать можно: приложение объяснит, почему недоступно
                    t.setStateListAnimator(null);
                    t.setAlpha(0.4f);
                }
                flow.addView(t);
                Paint p = new Paint(t.getPaint());
                p.setTypeface(Ui.semibold());
                w = Math.max(w, p.measureText(names[i]));
                String say = (title == null ? "" : title + ": ") + names[i] + (i == on ? ", выбрано" : "") + (off != null && off[i] ? ", недоступно" : "");
                t.setContentDescription(say);
                if (row != null) row.getChildAt(i).setContentDescription(say);
            }
            widest = (int) Math.ceil(w) + Ui.dp(c, 8);
            addView(flow, new FrameLayout.LayoutParams(-1, -2));
        }

        @Override protected void onMeasure(int w, int h) {
            boolean one = row != null && widest * row.getChildCount() <= MeasureSpec.getSize(w) - row.getPaddingLeft() * 2;
            if (row != null) row.setVisibility(one ? VISIBLE : GONE);
            flow.setVisibility(one ? GONE : VISIBLE);
            super.onMeasure(w, h);
        }
    }

    static View choice(Context c, String title, String[] names, int on, Ui.IntCb cb) { return new Choice(c, title, names, on, null, cb); }

    /** Выбор с названием сверху и пояснением к выбранному снизу. */
    static void choice(LinearLayout col, String title, String[] names, String[] subs, int on, boolean[] off, Ui.IntCb cb) {
        Context c = col.getContext();
        if (title != null) col.addView(Ui.text(c, title, SMALL, Ui.TEXT2, false), Ui.lp(c, -2, -2, 0, 10, 0, 2));
        col.addView(new Choice(c, title, names, on, off, cb), Ui.lp(c, -1, -2, 0, title == null ? 4 : 0, 0, 0));
        if (subs != null && on >= 0 && subs[on] != null && !subs[on].isEmpty())
            col.addView(Ui.text(c, subs[on], CAPTION, Ui.TEXT2, false), Ui.lp(c, -1, -2, 0, 2, 0, 0));
    }

    /** Кнопки и чипы в ряд; что не поместилось — на следующей строке. */
    static Ui.Flow flow(Context c, View... v) {
        Ui.Flow f = new Ui.Flow(c);
        for (View x : v) if (x != null) f.addView(x, new ViewGroup.MarginLayoutParams(-2, -2));
        return f;
    }

    // ---------------------------------------------------------------- карточки, строки, поля
    static LinearLayout card(Context c) { return card(c, Ui.SURFACE2); }

    static LinearLayout card(Context c, int color) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(Ui.round(c, color, CARD));
        l.setPadding(Ui.dp(c, SIDE), Ui.dp(c, 12), Ui.dp(c, SIDE), Ui.dp(c, 12));
        return l;
    }

    /** Строка списка: слева значок или картинка, название и подпись, справа — что нужно. Фон — карточка. */
    static final class Row extends LinearLayout {
        final TextView name, sub;

        private Row(Context c, View lead, String title, String text, int color, boolean on, int base) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Ui.dp(c, 56));
            setBackground(on ? Kit.selected(c, base, CARD) : Ui.round(c, base, CARD));
            setPadding(Ui.dp(c, SIDE), Ui.dp(c, 8), Ui.dp(c, SIDE), Ui.dp(c, 8));
            if (lead != null) addView(lead, Ui.lp(c, lead.getLayoutParams() == null ? Ui.dp(c, 24) : lead.getLayoutParams().width,
                    lead.getLayoutParams() == null ? Ui.dp(c, 24) : lead.getLayoutParams().height, 0, 0, 12, 0));
            LinearLayout tx = new LinearLayout(c);
            tx.setOrientation(VERTICAL);
            name = Ui.text(c, title, BODY, color, true);
            tx.addView(name);
            sub = Ui.text(c, text == null ? "" : text, SMALL, Ui.TEXT2, false);
            if (text == null) sub.setVisibility(GONE);
            tx.addView(sub, Ui.lp(c, -2, -2, 0, 2, 0, 0));
            addView(tx, new LayoutParams(0, -2, 1));
            setSelected(on);
        }

        Row end(View v) {
            addView(v);
            return this;
        }

        Row tap(OnClickListener l) {
            setOnClickListener(l);
            states(this);
            return this;
        }

        /** Длинное имя файла — в одну строку. */
        Row single() {
            name.setSingleLine();
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            return this;
        }
    }

    static Row row(Context c, int icon, String title, String sub, boolean on) {
        return new Row(c, icon == 0 ? null : Ui.icon(c, icon, 24, on ? Ui.ACCENT : Ui.TEXT2), title, sub, Ui.TEXT, on, Ui.SURFACE2);
    }

    static Row row(Context c, View lead, String title, String sub, boolean on) { return new Row(c, lead, title, sub, Ui.TEXT, on, Ui.SURFACE2); }

    static Row dangerRow(Context c, int icon, String title, String sub) { return new Row(c, Ui.icon(c, icon, 24, Ui.DANGER), title, sub, Ui.DANGER, false, Ui.SURFACE2); }

    /** Строка, за которой открывается окно или раздел. */
    static Row openRow(Context c, int icon, String title, String sub, View.OnClickListener l) {
        return new Row(c, Ui.icon(c, icon, 24, Ui.ACCENT), title, sub, Ui.TEXT, false, Ui.SURFACE2).end(Ui.icon(c, R.drawable.ic_forward, 20, Ui.TEXT2)).tap(l);
    }

    static ImageView tick(Context c) { return Ui.icon(c, R.drawable.ic_check, 22, Ui.ACCENT); }

    static EditText field(Context c, String hint) {
        EditText t = new EditText(c);
        t.setTextSize(BODY);
        t.setTextColor(Ui.TEXT);
        t.setTypeface(Ui.regular());
        t.setHintTextColor(Ui.TEXT2);
        t.setHint(hint);
        t.setBackground(Ui.round(c, Ui.SURFACE2, CARD));
        t.setPadding(Ui.dp(c, SIDE), Ui.dp(c, 10), Ui.dp(c, SIDE), Ui.dp(c, 10));
        t.setMinimumHeight(Ui.dp(c, TOUCH));   // не setMinHeight: число строк его отменяет
        return t;
    }

    /** Поле внутри карточки. */
    static EditText cardField(Context c, String hint) {
        EditText t = field(c, hint);
        t.setBackground(Ui.round(c, Ui.SURFACE, CARD));
        return t;
    }

    /** Заголовок любого окна: название слева, крестик справа. */
    static LinearLayout head(Context c, String title, Runnable close) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(c, title, TITLE, Ui.TEXT, true);
        t.setTag("windowTitle");
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(icon(c, R.drawable.ic_close, Ui.TEXT, "Закрыть", v -> close.run()), Ui.lp(c, Ui.dp(c, TOUCH), Ui.dp(c, TOUCH), 4, 0, -12, 0));
        return l;
    }

    /** Содержимое окна столбиком. */
    static LinearLayout inWindow(Context c, View... v) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        for (View x : v) l.addView(x, Ui.lp(c, -1, -2, 0, 4, 0, 4));
        return l;
    }

    /** Фон панели и нижнего окна: скруглены только верхние углы. */
    static Drawable sheet(Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Ui.SURFACE);
        float r = Ui.dp(c, WINDOW);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    static void plate(View v) { v.setBackground(Ui.round(v.getContext(), Ui.SURFACE2, CARD)); }

    static void window(View v) { v.setBackground(Ui.round(v.getContext(), Ui.SURFACE, WINDOW)); }

    /** Круглый значок на фирменном градиенте. */
    static void badge(View v) { v.setBackground(Ui.brandGradient(v.getContext(), 40)); }

    /** Вкладка внизу: подложка и полоска у открытой. */
    static void tab(LinearLayout t, boolean on) {
        t.setBackground(on ? Ui.round(t.getContext(), Ui.blend(Ui.SURFACE, Ui.ACCENT, 0.16f), TILE) : null);
        t.getChildAt(2).setBackground(on ? Ui.round(t.getContext(), Ui.ACCENT, 2) : null);
    }

    static void size(TextView t, float px) { if (Math.abs(t.getTextSize() - px) > 0.5f) t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px); }

    /** Видео: чёрный кадр со скруглёнными углами. */
    static void video(View v) { video(v, WINDOW); }

    static void video(View v, float radius) {
        v.setBackground(Ui.round(v.getContext(), 0xFF000000, radius));
        v.setClipToOutline(true);
    }

    /** Большая кнопка пуска на видео. */
    static void playBadge(View v) { v.setBackground(Ui.round(v.getContext(), 0x88000000, 32)); }

    /** Ширина самой длинной надписи полужирным. */
    static float widest(String[] names, float px) {
        Paint p = new Paint();
        p.setTypeface(Ui.semibold());
        p.setTextSize(px);
        float w = 0;
        for (String s : names) w = Math.max(w, p.measureText(s));
        return w;
    }

    /** Подпись прямо на видео. */
    static TextView overVideo(Context c) {
        TextView t = Ui.text(c, "", SMALL, 0xFFFFFFFF, true);
        t.setBackground(Ui.round(c, 0x99000000, 12));
        t.setPadding(Ui.dp(c, 10), Ui.dp(c, 5), Ui.dp(c, 10), Ui.dp(c, 5));
        return t;
    }

    /** Круглая кнопка на видео: область касания 48. */
    static ImageView onVideo(Context c, int res, String label, View.OnClickListener l) {
        ImageView v = icon(c, res, 0xFFFFFFFF, label, l);
        int in = Ui.dp(c, 5), p = v.getPaddingLeft();
        v.setBackground(new InsetDrawable(Ui.round(c, 0x99000000, TOUCH / 2f), in));
        v.setPadding(p, p, p, p);
        return v;
    }

    /** Чёрточка-ручка: за неё тянут. */
    static View grab(Context c) {
        View v = new View(c);
        v.setBackground(Ui.round(c, Ui.blend(Ui.SURFACE, Ui.TEXT2, 0.6f), 3));
        return v;
    }

    /** Тонкая линия под заголовком. */
    static View line(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Ui.blend(Ui.SURFACE, Ui.TEXT2, 0.2f));
        return v;
    }

    /** Слово в тексте: выделенное, паразит или пауза. */
    static void mark(TextView t, int color) { t.setBackground(color == 0 ? null : Ui.round(t.getContext(), color, 8)); }

    static TextView section(Context c, String title) {
        TextView v = Ui.text(c, title.toUpperCase(Locale.ROOT), CAPTION, Ui.TEXT2, true);
        v.setLetterSpacing(0.08f);
        v.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 6));
        if (Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true);
        return v;
    }

    // ---------------------------------------------------------------- картинки и знаки в списках
    /** Маленькая картинка: рамка у выбранной. */
    static <T extends View> T thumb(T v, boolean on) {
        Context c = v.getContext();
        v.setBackground(on ? selected(c, Ui.SURFACE2, TILE) : Ui.round(c, Ui.SURFACE2, TILE));
        v.setClipToOutline(true);
        return v;
    }

    /** Эмодзи или знак значка: сам по себе кнопка. */
    static TextView emoji(Context c, String s, int bg, View.OnClickListener l) {
        TextView t = Ui.text(c, s, 26, Ui.TEXT, false);
        t.setGravity(Gravity.CENTER);
        if (bg != 0) t.setBackground(Ui.round(c, bg, TILE));
        t.setOnClickListener(l);
        if (l != null) states(t);
        return t;
    }

    /** Образец темы: два её фона и акцентная рамка. */
    static View swatch(Context c, int a, int b, int accent) {
        View v = new View(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setCornerRadius(Ui.dp(c, TILE));
        g.setStroke(Ui.dp(c, 2), accent);
        v.setBackground(g);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40)));
        return v;
    }

    /** Цвет, который можно выбрать: кружок 36 в области касания 48. */
    static View colour(Context c, int color, boolean on, View.OnClickListener l) {
        View v = new View(c);
        GradientDrawable g = Ui.round(c, 0xFF000000 | color, 24);
        g.setStroke(Ui.dp(c, on ? 3 : 1), on ? Ui.ACCENT : 0x66FFFFFF);
        v.setBackground(new InsetDrawable(g, Ui.dp(c, 6)));
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, TOUCH), Ui.dp(c, TOUCH)));
        v.setOnClickListener(l);
        return states(v);
    }

    /** Кружок цвета. */
    static View dot(Context c, int color, String label) {
        View v = new View(c);
        GradientDrawable g = Ui.round(c, color, 14);
        g.setStroke(Ui.dp(c, 1), 0x66FFFFFF);
        v.setBackground(g);
        v.setContentDescription(label);
        return v;
    }
}
