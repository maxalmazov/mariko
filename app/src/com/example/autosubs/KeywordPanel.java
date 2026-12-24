package com.example.autosubs;

import android.graphics.Paint;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Ключевые слова субтитров: отметить слово, выбрать эмодзи, найти во всём видео, цвет и размер. */
final class KeywordPanel {
    private final EditorActivity e;
    private final Paint probe = new Paint();
    private LinearLayout box;
    // что сейчас показано: перестраиваем, только когда строка изменилась
    private Cue shown;
    private String text;
    private List<WordMark> marks;
    private int selected = -1;   // слово, чьи эмодзи открыты
    private HorizontalScrollView strip;

    KeywordPanel(EditorActivity e) { this.e = e; }

    /** Умеет ли этот телефон нарисовать эмодзи: на старых Android нет новых. */
    boolean drawable(String s) { return probe.hasGlyph(s); }

    // ---------------------------------------------------------------- слова строки под линией
    View editor() {
        box = new LinearLayout(e);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.round(e, Ui.SURFACE2, 16));
        box.setPadding(Ui.dp(e, 14), Ui.dp(e, 10), Ui.dp(e, 14), Ui.dp(e, 12));
        text = null;
        show(e.activeCue);
        return box;
    }

    void close() { box = null; }

    void show(Cue q) {
        if (box == null || (q == shown && q != null && q.text.equals(text) && q.marks().equals(marks))) return;
        if (q != shown) selected = -1;
        boolean same = q == shown;
        shown = q;
        text = q == null ? null : q.text;
        marks = q == null ? null : q.marks();
        String[] w = Cue.words(text);
        box.setVisibility(w.length == 0 ? View.GONE : View.VISIBLE);
        final int x = same && strip != null ? strip.getScrollX() : 0;
        strip = null;
        box.removeAllViews();
        if (w.length == 0) return;
        box.addView(Ui.text(e, "Ключевые слова — коснитесь слова, чтобы отметить его", 11, Ui.TEXT2, false));
        LinearLayout row = new LinearLayout(e);
        for (int i = 0; i < w.length; i++) {
            final int k = i;
            final WordMark m = q.mark(i);
            TextView c = Ui.chip(e, m == null || m.emoji == null ? w[i] : w[i] + " " + m.emoji, m != null, v -> {
                boolean open = m != null && selected == k;
                selected = open ? -1 : k;
                if (m == null) change(l -> l.setMark(new WordMark(k, null, false)));
                else reopen();
            });
            if (m == null) c.setBackground(Ui.ripple(e, Ui.SURFACE, 40));
            c.setTextSize(14);
            c.setMinHeight(Ui.dp(e, 40));
            c.setPadding(Ui.dp(e, 14), 0, Ui.dp(e, 14), 0);
            c.setContentDescription(m == null ? w[i] + ". Отметить как ключевое слово" : "Ключевое слово: " + w[i] + (m.emoji == null ? "" : " " + m.emoji) + ". Открыть эмодзи");
            row.addView(c, Ui.lp(e, -2, -2, 0, 6, 6, 0));
        }
        box.addView(Ui.hscroll(e, row), new LinearLayout.LayoutParams(-1, -2));
        WordMark m = selected >= 0 && selected < w.length ? q.mark(selected) : null;
        if (m != null) options(m, w[selected], x);
    }

    private void reopen() {
        text = null;
        show(shown);
    }

    private void options(final WordMark m, String word, final int x) {
        box.addView(Ui.text(e, "Эмодзи для «" + word + "»", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 10, 0, 0));
        Lexicon lex = Lexicon.get(e);
        List<String> fit = lex.suggest(word), all = new ArrayList<>(fit);
        for (String s : lex.palette()) if (!all.contains(s)) all.add(s);
        LinearLayout row = new LinearLayout(e);
        for (final String s : all) {
            if (!drawable(s)) continue;
            boolean on = s.equals(m.emoji);
            TextView t = Ui.text(e, s, 26, Ui.TEXT, false);
            t.setGravity(Gravity.CENTER);
            t.setBackground(Ui.ripple(e, on ? Ui.ACCENT : fit.contains(s) ? Ui.SURFACE : 0, 12));
            t.setContentDescription("Эмодзи " + s + (on ? ", выбрано" : ""));
            t.setOnClickListener(v -> emoji(m.word, s));
            row.addView(t, Ui.lp(e, Ui.dp(e, 48), Ui.dp(e, 48), 0, 0, 4, 0));
        }
        strip = (HorizontalScrollView) Ui.hscrollReal(e, row);
        box.addView(strip, Ui.lp(e, -1, -2, 0, 4, 0, 0));
        final HorizontalScrollView s = strip;
        s.post(() -> s.scrollTo(x, 0));

        LinearLayout own = new LinearLayout(e);
        own.setGravity(Gravity.CENTER_VERTICAL);
        final EditText et = new EditText(e);
        et.setTag("emoji");
        et.setSingleLine();
        et.setHint("Другой эмодзи");
        et.setContentDescription("Другой эмодзи: введите его с клавиатуры");
        et.setTextSize(15);
        et.setTextColor(Ui.TEXT);
        et.setHintTextColor(Ui.TEXT2);
        et.setBackground(Ui.round(e, Ui.SURFACE, 12));
        et.setPadding(Ui.dp(e, 12), 0, Ui.dp(e, 12), 0);
        et.setMinHeight(Ui.dp(e, 48));
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable c) {
                if (c.length() == 0) return;
                final String found = EmojiText.last(c.toString());
                c.clear();   // букв здесь не бывает
                if (found == null) return;
                if (!drawable(found)) {
                    Toast.makeText(e, "Этот телефон не умеет рисовать такой эмодзи", Toast.LENGTH_SHORT).show();
                    return;
                }
                // не изнутри набора: поле сейчас исчезнет вместе со всей строкой
                et.post(() -> {
                    e.typing.close();
                    emoji(m.word, found);
                });
            }
        });
        own.addView(et, new LinearLayout.LayoutParams(0, -2, 1));
        if (m.emoji != null) own.addView(light(Ui.chip(e, "Без эмодзи", false, v -> emoji(m.word, null))), Ui.lp(e, -2, -2, 8, 0, 0, 0));
        box.addView(own, Ui.lp(e, -1, -2, 0, 8, 0, 0));
        box.addView(light(Ui.actionChip(e, R.drawable.ic_close, "Снять отметку", false, v -> {
            selected = -1;
            change(q -> q.removeMark(m.word));
        })), Ui.lp(e, -2, -2, 0, 8, 0, 0));
    }

    /** Кнопка внутри карточки: на её фоне обычная не видна. */
    private View light(View v) {
        v.setBackground(Ui.ripple(e, Ui.SURFACE, 40));
        return v;
    }

    /** Метка, которую тронули рукой, больше не заменяется поиском. */
    private void emoji(int word, String s) {
        change(q -> {
            WordMark m = q.mark(word);
            if (m != null && !java.util.Objects.equals(m.emoji, s)) q.setMark(new WordMark(word, s, false));
        });
    }

    /** Меняет строку под линией одним шагом отмены; если ничего не изменилось, шага нет. */
    private void change(java.util.function.Consumer<Cue> c) {
        Cue q = e.activeCue;
        if (q == null) return;
        Cue n = q.copy();
        c.accept(n);
        if (!n.marks().equals(q.marks())) {
            Project.push();
            q.setMarks(n.marks());
            e.updateUndoUi();
            e.syncActive(true);
            e.scheduleAutosave();
        }
        reopen();
    }

    // ---------------------------------------------------------------- поиск по всему видео
    void search(LinearLayout col) {
        col.addView(e.section("Ключевые слова"));
        col.addView(Ui.actionChip(e, R.drawable.ic_style, "Найти ключевые слова", false, v -> find()), Ui.lp(e, -1, -2, 0, 2, 0, 0));
        col.addView(Ui.switchRow(e, "Добавлять эмодзи автоматически", "«Найти ключевые слова» сразу подберёт подходящий эмодзи", e.app.autoEmoji, on -> {
            e.app.autoEmoji = on;
            e.app.save(e);
        }), Ui.lp(e, -1, -2, 0, 8, 0, 0));
    }

    /** Все строки: сначала частей, потом звуковых дорожек. */
    private static List<Cue> all() {
        List<Cue> l = new ArrayList<>();
        for (Clip c : Project.clips) l.addAll(c.cues);
        for (AudioItem a : Project.audios) l.addAll(a.cues);
        return l;
    }

    private static List<Cue> copies(List<Cue> l) {
        List<Cue> o = new ArrayList<>();
        for (Cue q : l) o.add(q.copy());
        return o;
    }

    private void find() {
        if (e.busyElsewhere()) return;
        e.player.pause();
        e.updatePlayUi();
        final List<Cue> live = all(), was = copies(live);
        e.showProgress("Поиск ключевых слов");
        final Cancel cn = e.cancel;
        final boolean emoji = e.app.autoEmoji;
        e.pool.submit(() -> {
            try {
                final List<List<WordMark>> r = new KeywordFinder(Lexicon.get(e), this::drawable).mark(was, emoji, cn);
                e.hideProgress();
                e.ui.post(() -> apply(live, was, r));
            } catch (Throwable t) {
                e.fail(t);
            }
        });
    }

    private void apply(List<Cue> live, List<Cue> was, List<List<WordMark>> found) {
        List<Cue> now = all();
        if (now.size() != live.size() || !Cue.same(now, was)) return;   // строки успели поменяться
        int n = 0;
        boolean changed = false;
        for (int i = 0; i < now.size(); i++) {
            n += found.get(i).size();
            changed |= !found.get(i).equals(now.get(i).marks());
        }
        if (changed) {
            Project.push();
            for (int i = 0; i < now.size(); i++) now.get(i).setMarks(found.get(i));
            e.updateUndoUi();
            e.syncActive(true);
            e.scheduleAutosave();
        }
        Toast.makeText(e, n == 0 ? "Ключевых слов не нашлось" : changed ? "Отмечено ключевых слов: " + n + ". Чтобы изменить, коснитесь слова." : "Ключевые слова уже отмечены", Toast.LENGTH_LONG).show();
    }

    // ---------------------------------------------------------------- оформление
    void style(LinearLayout col) {
        col.addView(Ui.text(e, "Цвет ключевых слов", 13, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 12, 0, 0));
        col.addView(Ui.swatches(e, e.style.keywordColor, c -> e.editStyle(s -> s.keywordColor = c)), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        col.addView(Ui.sliderFmt(e, "Размер ключевых слов", 20, 32, e.style.keywordPct / 5, v -> v * 5 + "%", Project::beginGesture, e::endSettingsGesture,
                v -> e.dragStyle(s -> s.keywordPct = v * 5)), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        col.addView(Ui.text(e, "Отметить слова можно в разделе «Текст и время»: коснитесь слова в строке.", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
    }
}
