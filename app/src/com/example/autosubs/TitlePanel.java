package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.example.autosubs.Actions.Act;

/** Вкладка «Текст»: надписи в кадре, отдельно от субтитров. */
final class TitlePanel implements ActionBar.Host {
    private final EditorActivity e;
    /** Открытый раздел: «Текст», «Вид», «Появление» или «Движение». */
    private Act section = Act.TEXT;
    /** Шаг отмены для набора текста уже есть: одно открытие панели — один шаг. */
    private boolean pushed;

    TitlePanel(EditorActivity e) { this.e = e; }

    void reset() { section = Act.TEXT; }

    private Sticker sel() {
        Sticker st = e.selSticker;
        return st != null && TextTitle.is(st.key) && Project.stickers.contains(st) ? st : null;
    }

    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        final Sticker st = sel();
        pushed = false;
        if (st == null) {
            col.addView(Ui.text(e, "Текст в кадре отдельно от субтитров: любая надпись, в любом месте, на любое время.", 13, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 0));
            col.addView(addCard(), Ui.lp(e, -1, -2, 0, 10, 0, 0));
            List<Sticker> all = new ArrayList<>();
            for (Sticker o : Project.stickers) if (TextTitle.is(o.key)) all.add(o);
            if (!all.isEmpty()) {
                col.addView(e.section("Тексты в проекте"));
                for (final Sticker o : all) {
                    LinearLayout row = new LinearLayout(e);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(Ui.dp(e, 56));
                    row.setBackground(e.cardBg(false));
                    row.setPadding(Ui.dp(e, 12), Ui.dp(e, 6), Ui.dp(e, 12), Ui.dp(e, 6));
                    row.addView(Ui.icon(e, R.drawable.ic_title, 22, Ui.TEXT2), Ui.lp(e, Ui.dp(e, 22), Ui.dp(e, 22), 0, 0, 12, 0));
                    LinearLayout tx = new LinearLayout(e);
                    tx.setOrientation(LinearLayout.VERTICAL);
                    TextView nm = Ui.text(e, TextTitle.label(o.key), 15, Ui.TEXT, false);
                    nm.setSingleLine();
                    nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    tx.addView(nm);
                    tx.addView(Ui.text(e, Ui.fmtHund(o.startUs) + " – " + Ui.fmtHund(o.endUs), 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 2, 0, 0));
                    row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
                    row.setOnClickListener(v -> {
                        if (e.posUs < o.startUs || e.posUs >= o.endUs) e.setPos(o.startUs + 1000, false);
                        e.selectSticker(o);
                    });
                    col.addView(row, Ui.lp(e, -1, -2, 0, 6, 0, 0));
                }
            }
            return col;
        }
        col.addView(Ui.text(e, "«" + TextTitle.label(st.key) + "» · с " + Ui.fmtHund(st.startUs) + " до " + Ui.fmtHund(st.endUs), 13, Ui.TEXT2, false));
        col.addView(ActionBar.build(e, Actions.Kind.TITLE, this), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        switch (section) {
            case LOOK:
                col.addView(e.section(section.label));
                e.stickerPanel.animation(col, st, "Анимация текста", "text");
                e.stickerPanel.sizeAndAlpha(col, st, 8);
                col.addView(Ui.text(e, "Текст в кадре двигается пальцем, двумя пальцами меняются размер и поворот.", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 0));
                break;
            case APPEAR: appear(col, st); break;
            case MOTION:
                col.addView(e.section(section.label));
                e.stickerPanel.motion(col, st);
                break;
            default: text(col, st);
        }
        col.addView(addCard(), Ui.lp(e, -1, -2, 0, 12, 0, 4));
        return col;
    }

    @Override public boolean active(Act a) {
        Sticker st = sel();
        return a == section || (st != null && (a == Act.MOTION && !st.keys.isEmpty() || a == Act.APPEAR && st.appear != TitleAnimation.NONE));
    }

    @Override public void run(Act a) {
        final Sticker st = sel();
        if (st == null) return;
        switch (a) {
            case START:
                if (e.posUs >= st.endUs - 200000) {
                    Toast.makeText(e, "Поставьте линию левее конца текста", Toast.LENGTH_SHORT).show();
                    return;
                }
                Project.push();
                st.startUs = e.posUs;
                e.afterStickerEdit();
                break;
            case END: e.stickerPanel.endHere(st, "текста"); break;
            case COPY: {
                Project.push();
                Sticker c = st.copy();
                c.id = new Sticker().id;
                long len = st.endUs - st.startUs;
                c.startUs = Math.min(st.endUs, Math.max(0, e.total() - 200000));
                c.endUs = Math.min(e.total(), c.startUs + len);
                for (Sticker.Key k : c.keys) k.t = Math.min(k.t, Math.max(0, c.endUs - c.startUs));
                Project.stickers.add(c);
                e.selSticker = c;
                e.timeline.setSelection(null, c);
                e.afterStickerEdit();
                break;
            }
            case DELETE:
                Project.push();
                Project.stickers.remove(st);
                e.selSticker = null;
                e.afterStickerEdit();
                break;
            case TEXT:
            case LOOK:
            case APPEAR:
            case MOTION: section = a; e.showPanel("text"); break;
            default: throw new IllegalArgumentException(a.name());
        }
    }

    private void appear(LinearLayout col, final Sticker st) {
        e.exportTiles(col, "Появление и исчезновение", TitleAnimation.NAMES, null, st.appear, k -> {
            if (k == st.appear) return;
            Project.push();
            st.appear = k;
            e.afterStickerEdit();
            e.scheduleAutosave();
        });
        if (st.appear != TitleAnimation.NONE) {
            col.addView(Ui.sliderFmt(e, "Длительность", 1, 20, Math.round(st.appearUs / 100_000f), v -> String.format(Locale.ROOT, "%.1f с", v / 10f).replace('.', ','),
                    Project::beginGesture, e::endSettingsGesture, v -> {
                        if (v * 100_000L == st.appearUs) return;
                        Project.gestureStep();
                        st.appearUs = v * 100_000L;
                        e.updateUndoUi();
                        e.scheduleAutosave();
                    }), Ui.lp(e, -1, -2, 0, 6, 0, 0));
            col.addView(Ui.text(e, "Видно при воспроизведении. На паузе выбранный текст показан целиком, чтобы его было удобно править.", 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
        }
    }

    /** Сам текст, шрифт и цвета. */
    private void text(LinearLayout col, final Sticker st) {
        final TextTitle t = TextTitle.parse(st.key);
        // текст: правится прямо здесь, одна отмена на одно открытие панели
        final EditText et = new EditText(e);
        et.setTag("title");
        et.setText(t.text);
        et.setTextColor(Ui.TEXT);
        et.setHintTextColor(Ui.TEXT2);
        et.setHint("Текст");
        et.setTextSize(16);
        et.setMinLines(1);
        et.setMaxLines(4);
        et.setBackground(Ui.round(e, Ui.SURFACE2, 14));
        et.setPadding(Ui.dp(e, 14), Ui.dp(e, 12), Ui.dp(e, 14), Ui.dp(e, 12));
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                final String v = s.toString();
                if (editTitle(st, !pushed, x -> x.text = v)) pushed = true;
            }
        });
        col.addView(et, Ui.lp(e, -1, -2, 0, 8, 0, 0));
        col.addView(e.section("Шрифт"));
        LinearLayout fr = new LinearLayout(e);
        for (String[] f : e.FONTS) {
            final String fam = f[1];
            TextView ch = Ui.chip(e, f[0], fam.equals(t.family), v -> {
                editTitle(st, true, x -> x.family = fam);
                e.showPanel("text");
            });
            StyleSettings ss = new StyleSettings();
            ss.family = fam;
            ss.bold = t.bold();
            ch.setTypeface(SubtitleRenderer.typeface(ss));
            fr.addView(ch, Ui.lp(e, -2, -2, 0, 0, 6, 0));
        }
        col.addView(Ui.hscroll(e, fr), Ui.lp(e, -1, -2, 0, 2, 0, 0));
        LinearLayout tg = new LinearLayout(e);
        String[] tn = {"Обводка", "Жирный", "Курсив"};
        int[] tf = {TextTitle.OUTLINE, TextTitle.BOLD, TextTitle.ITALIC};
        for (int i = 0; i < tn.length; i++) {
            final int fl = tf[i];
            tg.addView(Ui.chip(e, tn[i], (t.flags & fl) != 0, v -> {
                editTitle(st, true, x -> x.flags ^= fl);
                e.showPanel("text");
            }), Ui.lp(e, -2, -2, 0, 0, 6, 0));
        }
        col.addView(Ui.hscroll(e, tg), Ui.lp(e, -1, -2, 0, 8, 0, 0));

        col.addView(e.section("Цвет текста"));
        col.addView(Ui.swatches(e, t.color, c -> {
            editTitle(st, true, x -> x.color = c);
            e.showPanel("text");
        }), Ui.lp(e, -1, -2, 0, 2, 0, 0));
        if (t.outline()) {
            col.addView(Ui.text(e, "Цвет обводки", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 4));
            col.addView(Ui.swatches(e, t.outlineColor, c -> {
                editTitle(st, true, x -> x.outlineColor = c);
                e.showPanel("text");
            }));
        }
        col.addView(e.section("Фон"));
        // каждое движение ползунка — свой шаг отмены, отдельно от набора текста
        final Runnable newStep = () -> pushed = false;
        col.addView(Ui.slider(e, "Плотность фона", 0, 100, t.boxOpacity, "%", newStep, newStep, v -> {
            if (editTitle(st, !pushed, x -> x.boxOpacity = v)) pushed = true;
        }), Ui.lp(e, -1, -2, 0, 2, 0, 0));
        col.addView(Ui.swatches(e, t.boxColor, c -> {
            editTitle(st, true, x -> { x.boxColor = c; if (x.boxOpacity == 0) x.boxOpacity = 70; });
            e.showPanel("text");
        }), Ui.lp(e, -1, -2, 0, 6, 0, 0));
    }


    private View addCard() {
        LinearLayout row = new LinearLayout(e);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(e, 52));
        row.setBackground(e.cardBg(false));
        row.setPadding(Ui.dp(e, 12), Ui.dp(e, 6), Ui.dp(e, 12), Ui.dp(e, 6));
        row.addView(Ui.icon(e, R.drawable.ic_add, 22, Ui.ACCENT), Ui.lp(e, Ui.dp(e, 22), Ui.dp(e, 22), 0, 0, 12, 0));
        row.addView(Ui.text(e, "Добавить текст", 15, Ui.ACCENT, true), new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> add());
        return row;
    }

    /** Новый текст у линии времени: 3 секунды, чуть ниже прошлого, если они пересекаются. */
    void add() {
        if (Project.clips.isEmpty()) {
            Toast.makeText(e, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        e.player.pause();
        e.updatePlayUi();
        Project.push();
        Sticker st = new Sticker();
        TextTitle t = new TextTitle();
        st.key = t.key();
        st.startUs = Math.min(e.posUs, Math.max(0, e.total() - 500000));
        st.endUs = Math.min(e.total(), st.startUs + 3000000L);
        st.cx = 0.5f;
        st.cy = 0.3f;
        for (Sticker o : Project.stickers)
            if (TextTitle.is(o.key) && o.endUs > st.startUs && o.startUs < st.startUs + 3000000L) st.cy = Math.min(0.9f, Math.max(st.cy, o.cy + 0.12f));
        st.scale = 0.42f;
        st.anim = 0;
        st.appear = TitleAnimation.FADE;
        reset();
        Project.stickers.add(st);
        e.selSticker = st;
        e.selAudio = null;
        e.timeline.setSelection(null, st);
        e.timeline.refreshLanes();
        e.updateUndoUi();
        e.showPanel("text");
        e.updateStageStickers();
        e.scheduleAutosave();
    }

    /** Меняет текст или оформление выбранного текста; push — один шаг отмены. @return false, если ничего не изменилось */
    private boolean editTitle(Sticker st, boolean push, java.util.function.Consumer<TextTitle> change) {
        TextTitle t = TextTitle.parse(st.key);
        change.accept(t);
        String k = t.key();
        if (k.equals(st.key)) return false;
        if (push) Project.push();
        st.key = k;
        e.updateUndoUi();
        e.timeline.invalidate();
        e.updateStageStickers();
        e.scheduleAutosave();
        return true;
    }
}
