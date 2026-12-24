package com.example.autosubs;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** «Субтитры» → «Оформление»: шаблоны, подсветка слов, шрифт, цвета и место. */
final class StylePanel {
    static final String[][] FONTS = {
            {"Montserrat", "asset:fonts/Montserrat-ExtraBold.ttf"}, {"Inter", "asset:fonts/Inter-ExtraBold.ttf"},
            {"Manrope", "asset:fonts/Manrope-ExtraBold.ttf"}, {"Golos", "asset:fonts/GolosText-ExtraBold.ttf"},
            {"Nunito", "asset:fonts/Nunito-Black.ttf"}, {"Roboto Cond.", "asset:fonts/RobotoCondensed-ExtraBold.ttf"},
            {"Exo 2", "asset:fonts/Exo2-ExtraBold.ttf"}, {"Playfair", "asset:fonts/PlayfairDisplay-ExtraBold.ttf"},
            {"Lobster", "asset:fonts/Lobster-Regular.ttf"}, {"Marck Script", "asset:fonts/MarckScript-Regular.ttf"},
            {"Rubik Mono", "asset:fonts/RubikMonoOne-Regular.ttf"}, {"Пиксели", "asset:fonts/PressStart2P-Regular.ttf"},
            {"Unbounded", "asset:fonts/Unbounded-Bold.ttf"},
            {"Rubik", "asset:fonts/Rubik-ExtraBold.ttf"}, {"Oswald", "asset:fonts/Oswald-Bold.ttf"},
            {"Russo One", "asset:fonts/RussoOne-Regular.ttf"}, {"Caveat", "asset:fonts/Caveat-Bold.ttf"},
            {"Pacifico", "asset:fonts/Pacifico-Regular.ttf"}, {"Onest", "asset:fonts/Onest-ExtraBold.ttf"},
            {"Обычный", "sans-serif"}, {"Тонкий", "sans-serif-light"}, {"Средний", "sans-serif-medium"},
            {"Узкий", "sans-serif-condensed"}, {"С засечками", "serif"}, {"Моно", "monospace"},
            {"Рукописный", "casual"}, {"Курсив", "cursive"}};
    private static final String[] HL_NAMES = {"Нет", "Цвет", "Плашка", "Поп", "Накопление", "Фокус", "Линия", "По слову"};

    private final EditorActivity e;
    private int tab = 0;
    private LinearLayout box;

    StylePanel(EditorActivity e) { this.e = e; }

    private void saveMine() {
        final EditText et = Kit.field(e, "Название, например «Мой жёлтый»");
        et.setSingleLine();
        TypingMode.lift(Ui.dialog(e).setTitle("Сохранить стиль").setView(Kit.inWindow(e, et))
                .setPositiveButton("Сохранить", (d, w) -> {
                    String n = et.getText().toString().trim();
                    if (n.isEmpty()) return;
                    java.util.LinkedHashMap<String, StyleSettings> m = StyleSettings.mine(e);
                    m.put(n, e.style.copy());
                    StyleSettings.saveMine(e, m);
                    render();
                    Message.show(e, "Сохранено. Долгое нажатие на стиль — удалить.");
                }).setNegativeButton("Отмена", null).show());
    }

    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        String[] tabs = {"Шаблоны", "Подсветка", "Шрифт", "Цвет", "Фон", "Обводка", "Позиция"};
        col.addView(Kit.choice(e, "Раздел", tabs, tab, k -> {
            tab = k;
            e.showPanel("style");
        }));
        box = new LinearLayout(e);
        box.setOrientation(LinearLayout.VERTICAL);
        col.addView(box, Ui.lp(e, -1, -2, 0, 10, 0, 0));
        render();
        return col;
    }

    /** Ползунок стиля: одно движение — один шаг отмены. */
    private View styleSlider(String title, int min, int max, int val, String suffix, java.util.function.ObjIntConsumer<StyleSettings> set) {
        return Ui.slider(e, title, min, max, val, suffix, Project::beginGesture, e::endSettingsGesture, v -> e.dragStyle(s -> set.accept(s, v)));
    }

    void render() {
        if (box == null) return;
        box.removeAllViews();
        switch (tab) {
            case 0: {
                LinearLayout quick = new LinearLayout(e);
                quick.addView(Kit.chip(e, "Без фона", e.style.boxOpacity == 0, v -> e.editStyle(s -> s.boxOpacity = s.boxOpacity == 0 ? 60 : 0)));
                quick.addView(Kit.chip(e, "Обводка", e.style.outline, v -> e.editStyle(s -> s.outline = !s.outline)), Ui.lp(e, -2, -2, 8, 0, 0, 0));
                box.addView(quick, Ui.lp(e, -2, -2, 0, 0, 0, 8));
                box.addView(Ui.text(e, "Шаблоны: шрифт, цвета и подсветка слов сразу", Kit.SMALL, Ui.TEXT2, false));
                LinearLayout trow = new LinearLayout(e);
                for (int i = 0; i < Presets.TEMPLATE_NAMES.length; i++) {
                    final int ti = i;
                    LinearLayout card = new LinearLayout(e);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setGravity(Gravity.CENTER_HORIZONTAL);
                    StyleSettings tp = Presets.makeTemplate(e.style, i);
                    PresetView pv = new PresetView(e, tp, "Это слово", 1, false);
                    pv.setOnClickListener(v -> e.editStyle(s -> Presets.applyFull(s, Presets.makeTemplate(s, ti))));
                    card.addView(pv, new LinearLayout.LayoutParams(Ui.dp(e, 104), Ui.dp(e, 64)));
                    card.addView(Ui.text(e, Presets.TEMPLATE_NAMES[i], Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 3, 0, 0));
                    trow.addView(card, Ui.lp(e, -2, -2, 0, 4, 8, 0));
                }
                box.addView(Ui.hscroll(e, trow), Ui.lp(e, -1, -2, 0, 0, 0, 6));
                box.addView(Ui.text(e, "Мои стили", Kit.SMALL, Ui.TEXT2, false));
                LinearLayout mrow = new LinearLayout(e);
                mrow.addView(Kit.secondary(e, R.drawable.ic_add, "Сохранить текущий", v -> saveMine()), Ui.lp(e, -2, -2, 0, 4, 8, 0));
                for (final java.util.Map.Entry<String, StyleSettings> m0 : StyleSettings.mine(e).entrySet()) {
                    TextView ch = Kit.chip(e, m0.getKey(), false, v -> e.editStyle(s -> Presets.applyFull(s, m0.getValue())));
                    ch.setOnLongClickListener(v -> {
                        Ui.dialog(e).setTitle("Удалить стиль «" + m0.getKey() + "»?")
                                .setPositiveButton("Удалить", (d, w) -> {
                                    java.util.LinkedHashMap<String, StyleSettings> m = StyleSettings.mine(e);
                                    m.remove(m0.getKey());
                                    StyleSettings.saveMine(e, m);
                                    render();
                                }).setNegativeButton("Отмена", null).show();
                        return true;
                    });
                    mrow.addView(ch, Ui.lp(e, -2, -2, 0, 4, 6, 0));
                }
                box.addView(Ui.hscroll(e, mrow), Ui.lp(e, -1, -2, 0, 0, 0, 6));
                box.addView(Ui.text(e, "Готовые стили (только вид)", Kit.SMALL, Ui.TEXT2, false));
                LinearLayout row = new LinearLayout(e);
                for (int i = 0; i < Presets.NAMES.length; i++) {
                    final int pi = i;
                    LinearLayout card = new LinearLayout(e);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setGravity(Gravity.CENTER_HORIZONTAL);
                    PresetView pv = new PresetView(e, Presets.make(e.style, i));
                    pv.setOnClickListener(v -> e.editStyle(s -> Presets.apply(s, pi)));
                    card.addView(pv, new LinearLayout.LayoutParams(Ui.dp(e, 104), Ui.dp(e, 64)));
                    card.addView(Ui.text(e, Presets.NAMES[i], Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 3, 0, 0));
                    row.addView(card, Ui.lp(e, -2, -2, 0, 0, 8, 0));
                }
                box.addView(Ui.hscroll(e, row));
                break;
            }
            case 1: {
                box.addView(Ui.text(e, "Слово, которое сейчас звучит, выделяется в субтитре:", Kit.SMALL, Ui.TEXT2, false));
                LinearLayout row = new LinearLayout(e);
                for (int i = 0; i < HL_NAMES.length; i++) {
                    final int mode = i;
                    LinearLayout card = new LinearLayout(e);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setGravity(Gravity.CENTER_HORIZONTAL);
                    StyleSettings demo = e.style.copy();
                    demo.hlMode = mode;
                    PresetView pv = new PresetView(e, demo, "Это слово", 1, mode == e.style.hlMode);
                    pv.setOnClickListener(v -> e.editStyle(s -> s.hlMode = mode));
                    card.addView(pv, new LinearLayout.LayoutParams(Ui.dp(e, 104), Ui.dp(e, 64)));
                    card.addView(Ui.text(e, HL_NAMES[i], Kit.SMALL, mode == e.style.hlMode ? Ui.TEXT : Ui.TEXT2, mode == e.style.hlMode), Ui.lp(e, -2, -2, 0, 3, 0, 0));
                    row.addView(card, Ui.lp(e, -2, -2, 0, 0, 8, 0));
                }
                box.addView(Ui.hscroll(e, row), Ui.lp(e, -1, -2, 0, 8, 0, 0));
                if (e.style.hlMode != 0 && e.style.hlMode != 5) {
                    box.addView(Ui.text(e, "Цвет подсветки", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 10, 0, 0));
                    box.addView(Ui.swatches(e, e.style.hlColor, c -> e.editStyle(s -> s.hlColor = c)), Ui.lp(e, -1, -2, 0, 6, 0, 0));
                }
                e.captionPanel.words.style(box);
                break;
            }
            case 2: {
                List<String[]> all = new ArrayList<>();
                for (String[] f : FONTS) all.add(f);
                File[] files = new File(e.getFilesDir(), "fonts").listFiles();
                if (files != null) for (File f : files) all.add(new String[]{f.getName(), "file:" + f.getAbsolutePath()});
                List<View> ft = new ArrayList<>();
                for (final String[] f : all) {
                    LinearLayout t = Kit.glyph(e, "Аа", null, f[0], v -> e.editStyle(s -> s.family = f[1])).select(f[1].equals(e.style.family));
                    StyleSettings tmp = new StyleSettings();
                    tmp.family = f[1];
                    tmp.bold = false;
                    ((TextView) t.getChildAt(0)).setTypeface(SubtitleRenderer.typeface(tmp));
                    ft.add(t);
                }
                ft.add(Kit.tile(e, R.drawable.ic_add, "Свой шрифт", v -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                    e.startActivityForResult(i, EditorActivity.REQ_FONT);
                }));
                box.addView(Kit.tiles(e, ft));
                box.addView(Kit.tiles(e, Kit.glyph(e, "Ж", Typeface.DEFAULT_BOLD, "Жирный", v -> e.editStyle(x -> x.bold = !x.bold)).select(e.style.bold),
                        Kit.glyph(e, "К", Typeface.defaultFromStyle(Typeface.ITALIC), "Курсив", v -> e.editStyle(x -> x.italic = !x.italic)).select(e.style.italic)), Ui.lp(e, -1, -2, 0, 8, 0, 0));
                box.addView(styleSlider("Размер текста (% высоты кадра)", 2, 16, Math.round(e.style.sizePct), "%", (s, v) -> s.sizePct = v), Ui.lp(e, -1, -2, 0, 6, 0, 0));
                break;
            }
            case 3:
                box.addView(Ui.text(e, "Цвет текста", Kit.SMALL, Ui.TEXT2, false));
                box.addView(Ui.swatches(e, e.style.textColor, c -> e.editStyle(s -> s.textColor = c)), Ui.lp(e, -1, -2, 0, 6, 0, 0));
                break;
            case 4:
                box.addView(Ui.text(e, "Цвет плашки под текстом (перечёркнутый — без фона)", Kit.SMALL, Ui.TEXT2, false));
                box.addView(Ui.swatches(e, e.style.boxOpacity == 0 ? 0 : e.style.boxColor, true, () -> e.editStyle(s -> s.boxOpacity = 0), c -> e.editStyle(s -> {
                    s.boxColor = c;
                    if (s.boxOpacity == 0) s.boxOpacity = 60;
                })), Ui.lp(e, -1, -2, 0, 6, 0, 0));
                box.addView(styleSlider("Непрозрачность плашки (0 — без фона)", 0, 100, e.style.boxOpacity, "%", (s, v) -> s.boxOpacity = v), Ui.lp(e, -1, -2, 0, 8, 0, 0));
                break;
            case 5: {
                box.addView(Ui.text(e, "Цвет обводки (перечёркнутый — без обводки)", Kit.SMALL, Ui.TEXT2, false));
                box.addView(Ui.swatches(e, e.style.outline ? e.style.outlineColor : 0, true, () -> e.editStyle(s -> s.outline = false), c -> e.editStyle(s -> {
                    s.outlineColor = c;
                    s.outline = true;
                })), Ui.lp(e, -1, -2, 0, 6, 0, 0));
                break;
            }
            default: {
                box.addView(Ui.text(e, "Тяните субтитр пальцем по видео. Двумя пальцами — размер и поворот, как в сторис.", Kit.SMALL, Ui.TEXT2, false));
                String[] names = {"Сверху", "По центру", "Снизу", "Сбросить"};
                int[] icons = {R.drawable.ic_up, R.drawable.ic_record, R.drawable.ic_down, R.drawable.ic_undo};
                int[] vals = {12, 50, 80, -1};
                List<View> pt = new ArrayList<>();
                for (int i = 0; i < names.length; i++) {
                    final int val = vals[i];
                    boolean sel = val >= 0 && Math.abs(e.style.posPct - val) < 3 && e.style.posXPct == 50;
                    pt.add(Kit.tile(e, icons[i], names[i], v -> e.editStyle(s -> {
                        if (val < 0) {
                            s.posPct = 80;
                            s.rotDeg = 0;
                        } else s.posPct = val;
                        s.posXPct = 50;
                    })).select(sel));
                }
                box.addView(Kit.tiles(e, pt), Ui.lp(e, -1, -2, 0, 8, 0, 0));
                box.addView(styleSlider("По горизонтали", 0, 100, e.style.posXPct, "%", (s, v) -> s.posXPct = v), Ui.lp(e, -1, -2, 0, 6, 0, 0));
                box.addView(styleSlider("По вертикали", 0, 100, e.style.posPct, "%", (s, v) -> s.posPct = v), Ui.lp(e, -1, -2, 0, 4, 0, 0));
                box.addView(styleSlider("Поворот", -180, 180, e.style.rotDeg, "°", (s, v) -> s.rotDeg = v), Ui.lp(e, -1, -2, 0, 4, 0, 0));
                box.addView(styleSlider("Максимальная ширина", 40, 100, e.style.maxWidthPct, "%", (s, v) -> s.maxWidthPct = v), Ui.lp(e, -1, -2, 0, 4, 0, 0));
            }
        }
    }

    /** Карточка шаблона: тот же рендерер, что и в видео. */
    static class PresetView extends View {
        private final StyleSettings st;
        private final String text;
        private final int active;
        private final boolean selected;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        PresetView(Context c, StyleSettings s) {
            this(c, s, "Привет", -1, false);
        }

        PresetView(Context c, StyleSettings s, String text, int active, boolean selected) {
            super(c);
            st = s;
            this.text = text;
            this.active = active;
            this.selected = selected;
            st.sizePct = active >= 0 ? 17 : 20;
            st.posPct = 50;
            st.posXPct = 50;
            st.rotDeg = 0;
            st.maxWidthPct = 96;
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float r = Ui.dp(getContext(), 16);
            p.setShader(new LinearGradient(0, 0, w, h, 0xFF5B7BA8, 0xFF2B3550, Shader.TileMode.CLAMP));
            cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            p.setShader(null);
            SubtitleRenderer.Result res = SubtitleRenderer.render(text, st, (int) w, (int) h, active);
            if (res != null) {
                cv.drawBitmap(res.bmp, res.x, res.y, null);
                res.bmp.recycle();
            }
            if (selected) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dp(getContext(), 2.5f));
                p.setColor(Ui.ACCENT);
                cv.drawRoundRect(new RectF(2, 2, w - 2, h - 2), r, r, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
    }
}
