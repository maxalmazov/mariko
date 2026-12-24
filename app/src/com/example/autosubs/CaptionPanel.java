package com.example.autosubs;

import android.content.Intent;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Вкладка «Субтитры», раздел «Текст и время»: строка под линией и действия со всеми строками. */
final class CaptionPanel {
    private final EditorActivity e;
    private EditText cueEdit;
    private TextView tvStart, tvEnd;
    private boolean suppressWatch;
    private Cue typed;   // строка, в которой сейчас печатают: шаг отмены для неё уже есть
    private LinearLayout timingCard;

    final KeywordPanel words;

    CaptionPanel(EditorActivity e, KeywordPanel words) {
        this.e = e;
        this.words = words;
    }

    /** Панель убрана с экрана. */
    void close() {
        cueEdit = null;
        words.close();
    }

    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);

        if (e.cueCount() == 0) {
            col.addView(Ui.text(e, "Субтитров пока нет. Приложение распознает речь на телефоне, интернет не нужен.", 13, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 0, 0, 8));
            col.addView(Ui.primaryButton(e, "Создать субтитры по речи", v -> e.askRecognize()), Ui.lp(e, -1, Ui.dp(e, 46), 0, 0, 0, 10));
        }
        cueEdit = new EditText(e);
        cueEdit.setTag("cue");
        cueEdit.setTextColor(Ui.TEXT);
        cueEdit.setHintTextColor(Ui.TEXT2);
        cueEdit.setHint("Здесь нет субтитра — нажмите «Добавить»");
        cueEdit.setTextSize(16);
        cueEdit.setBackground(Ui.round(e, Ui.SURFACE2, 10));
        cueEdit.setPadding(Ui.dp(e, 12), Ui.dp(e, 8), Ui.dp(e, 12), Ui.dp(e, 8));
        cueEdit.setMinLines(1);
        cueEdit.setMaxLines(3);
        cueEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        cueEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (suppressWatch || e.activeCue == null) return;
                if (s.toString().equals(e.activeCue.text)) return;
                if (typed != e.activeCue) {   // набор в одной строке — один шаг отмены
                    Project.push();
                    e.updateUndoUi();
                    typed = e.activeCue;
                }
                e.activeCue.setText(s.toString());
                e.scheduleAutosave();
                words.show(e.activeCue);
                e.timeline.invalidate();
                e.updateStageText();
            }
        });
        cueEdit.setOnFocusChangeListener((v, has) -> {
            if (has) {
                e.player.pause();
                e.updatePlayUi();
            }
        });
        col.addView(cueEdit, new LinearLayout.LayoutParams(-1, -2));

        // главные действия — крупные кнопки в ряд
        LinearLayout main = new LinearLayout(e);
        main.addView(e.bigAction(R.drawable.ic_add, "Добавить", false, v -> addCue()), new LinearLayout.LayoutParams(0, -2, 1));
        main.addView(e.bigAction(R.drawable.ic_cut, "Разбить", false, v -> splitCue()), Ui.lp(e, 0, -2, 8, 0, 0, 0, 1));
        main.addView(e.bigAction(R.drawable.ic_text, "Склеить", false, v -> mergeCue()), Ui.lp(e, 0, -2, 8, 0, 0, 0, 1));
        main.addView(e.bigAction(R.drawable.ic_delete, "Удалить", true, v -> deleteCue()), Ui.lp(e, 0, -2, 8, 0, 0, 0, 1));
        col.addView(main, Ui.lp(e, -1, -2, 0, 10, 0, 0));

        col.addView(words.editor(), Ui.lp(e, -1, -2, 0, 10, 0, 0));

        // время выбранного субтитра: появляется, только когда субтитр выбран
        timingCard = new LinearLayout(e);
        timingCard.setOrientation(LinearLayout.VERTICAL);
        timingCard.setBackground(Ui.round(e, Ui.SURFACE2, 16));
        timingCard.setPadding(Ui.dp(e, 14), Ui.dp(e, 10), Ui.dp(e, 14), Ui.dp(e, 10));
        tvStart = Ui.text(e, "", 15, Ui.TEXT, true);
        tvEnd = Ui.text(e, "", 15, Ui.TEXT, true);
        timingCard.addView(Ui.text(e, "Время субтитра — тяните края на дорожке пальцем или подправьте кнопками", 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 0, 0, 6));
        timingCard.addView(timingGroup("Начало", tvStart, true));
        timingCard.addView(timingGroup("Конец", tvEnd, false), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        col.addView(timingCard, Ui.lp(e, -1, -2, 0, 10, 0, 0));
        timingCard.setVisibility(e.activeCue == null ? View.GONE : View.VISIBLE);

        final String[] subNote = {"В готовом видео субтитров не будет.", "Субтитры станут частью картинки.",
                "Субтитры лягут в файл отдельно: их включают в плеере. На картинке их нет.", "И на картинке, и отдельной дорожкой."};
        e.exportTiles(col, "Субтитры в готовом видео", TimedText.MODE_NAMES, null, Project.subMode, k -> {
            if (TimedText.tracks(k) && !Convert.available()) Toast.makeText(e, "Отдельная дорожка субтитров работает только на 64-битных телефонах", Toast.LENGTH_LONG).show();
            else e.setSubtitles(k, Project.subLang);
        });
        col.addView(Ui.text(e, subNote[Project.subMode], 12, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        if (e.cueCount() > 0) words.search(col);
        col.addView(Ui.actionChip(e, R.drawable.ic_list, "Список, весь текст, .srt, сдвиг слов…", false, v -> showCaptionMore()), Ui.lp(e, -1, -2, 0, 10, 0, 0));
        return col;
    }

    private void showCaptionMore() {
        final String[] names = {"Список всех субтитров", "Редактировать весь текст", "Сдвиг подсветки слов", "Сохранить .srt", "Загрузить .srt", "Распознать речь заново", "Очистить все субтитры"};
        final String[] subs = {"Перейти к любому месту", "Одним полотном", "Подсветка раньше или позже", "Файл субтитров", "Из файла .srt", "Заново по голосу", "Удалить все"};
        final int[] ics = {R.drawable.ic_list, R.drawable.ic_text, R.drawable.ic_forward, R.drawable.ic_save, R.drawable.ic_download, R.drawable.ic_mic, R.drawable.ic_delete};
        final boolean[] dg = {false, false, false, false, false, false, true};
        Ui.sheet(e, "Субтитры", ics, names, subs, dg, -1, i -> {
            switch (i) {
                case 0: showCueList(); break;
                case 1: editAllText(); break;
                case 2: shiftWordsDialog(); break;
                case 3: e.saveSrt(); break;
                case 4: e.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), EditorActivity.REQ_IMPORT_SRT); break;
                case 5: e.askRecognize(); break;
                default: clearAllCues();
            }
        }, true);
    }

    private View timingGroup(String label, TextView value, boolean isStart) {
        LinearLayout g = new LinearLayout(e);
        g.setGravity(Gravity.CENTER_VERTICAL);
        g.addView(Ui.text(e, label, 13, Ui.TEXT2, false), Ui.lp(e, Ui.dp(e, 64), -2, 0, 0, 0, 0));
        g.addView(value, new LinearLayout.LayoutParams(0, -2, 1));
        TextView minus = Ui.chip(e, "−0,1 с", false, v -> nudge(isStart, -100000));
        TextView plus = Ui.chip(e, "+0,1 с", false, v -> nudge(isStart, 100000));
        g.addView(minus);
        g.addView(plus, Ui.lp(e, -2, -2, 8, 0, 0, 0));
        return g;
    }

    void refresh() {
        if (cueEdit == null) return;
        typed = null;
        String t = e.activeCue == null ? "" : e.activeCue.text;
        if (!t.contentEquals(cueEdit.getText())) {   // то же самое не трогаем: курсор остаётся на месте
            suppressWatch = true;
            cueEdit.setText(t);
            cueEdit.setSelection(cueEdit.length());
            suppressWatch = false;
        }
        words.show(e.activeCue);
        cueEdit.setEnabled(e.activeCue != null);
        tvStart.setText(e.activeCue == null ? "—" : Ui.fmtPrecise(e.activeCue.startUs));
        tvEnd.setText(e.activeCue == null ? "—" : Ui.fmtPrecise(e.activeCue.endUs));
        if (timingCard != null) timingCard.setVisibility(e.activeCue == null ? View.GONE : View.VISIBLE);
    }

    private void nudge(boolean start, long delta) {
        Project.Ctx cx = e.activeCtx;
        if (e.activeCue == null || cx == null) return;
        Cue q = e.activeCue;
        if (start) q.startUs = Math.max(0, Math.min(q.startUs + delta, q.endUs - 200000));
        else q.endUs = Math.min(cx.len, Math.max(q.endUs + delta, q.startUs + 200000));
        long lo = cx.off + q.startUs + 1000, hi = cx.off + q.endUs - 1000;
        e.timeline.invalidate();
        e.setPos(Math.max(lo, Math.min(e.posUs, hi)), false);
        e.syncActive(true);
    }

    private void addCue() {
        Project.Ctx cx = Project.clips.isEmpty() ? null : Project.ctxAt(e.posUs);
        if (cx == null) {
            Toast.makeText(e, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        long local = e.posUs - cx.off;
        long end = Math.min(local + 2000000, cx.len);
        long start = Math.max(0, Math.min(local, end - 500000));
        Project.push();
        e.updateUndoUi();
        Cue q = new Cue(start, end, "Новый субтитр");
        cx.list.add(q);
        Collections.sort(cx.list, (x, y) -> Long.compare(x.startUs, y.startUs));
        e.timeline.invalidate();
        e.setPos(cx.off + start + 1000, false);
        e.syncActive(true);
        if (cueEdit != null) {
            cueEdit.requestFocus();
            cueEdit.selectAll();
            e.typing.open(cueEdit);
        }
    }

    private void splitCue() {
        Project.Ctx cx = e.activeCtx;
        Cue q = e.activeCue;
        if (cx == null || q == null) {
            Toast.makeText(e, "Поставьте линию внутрь субтитра", Toast.LENGTH_SHORT).show();
            return;
        }
        long local = e.posUs - cx.off;
        String[] w = q.text.trim().split("\\s+");
        if (local <= q.startUs + 200000 || local >= q.endUs - 200000 || w.length < 2) {
            Toast.makeText(e, "Нужна линия внутри субтитра и минимум два слова", Toast.LENGTH_LONG).show();
            return;
        }
        long[] ws = q.wordStarts();
        int k = 1;   // слов в первой части: те, что начались до линии
        for (int i = 0; i < ws.length; i++) if (ws[i] < local) k = i + 1;
        k = Math.max(1, Math.min(w.length - 1, k));
        Project.push();
        e.updateUndoUi();
        Cue n = q.splitAfterWord(k, local);
        cx.list.add(cx.list.indexOf(q) + 1, n);
        e.timeline.invalidate();
        e.syncActive(true);
    }

    /** Склеивает субтитр под линией со следующим. */
    private void mergeCue() {
        Project.Ctx cx = e.activeCtx;
        Cue q = e.activeCue;
        if (cx == null || q == null) {
            Toast.makeText(e, "Поставьте линию внутрь субтитра", Toast.LENGTH_SHORT).show();
            return;
        }
        Cue next = Cue.nextOf(cx.list, q);
        if (next == null) {
            Toast.makeText(e, "Дальше нет субтитра, с которым можно склеить", Toast.LENGTH_SHORT).show();
            return;
        }
        Project.push();
        e.updateUndoUi();
        q.mergeWith(next);
        cx.list.remove(next);
        e.timeline.invalidate();
        e.syncActive(true);
        e.scheduleAutosave();
    }

    private void deleteCue() {
        if (e.activeCtx == null || e.activeCue == null) return;
        Project.push();
        e.updateUndoUi();
        e.activeCtx.list.remove(e.activeCue);
        e.timeline.invalidate();
        e.syncActive(true);
    }

    private void clearAllCues() {
        Ui.dialog(e).setTitle("Удалить все субтитры?")
                .setPositiveButton("Удалить", (d, w) -> {
                    Ui.skipReopen();
                    Project.push();
                    e.updateUndoUi();
                    for (Clip c : Project.clips) c.cues.clear();
                    for (AudioItem au : Project.audios) au.cues.clear();
                    e.timeline.invalidate();
                    e.syncActive(true);
                }).setNegativeButton("Отмена", null).show();
    }

    /** Сдвигает подсветку слов у всех готовых субтитров: плюс — позже, минус — раньше. */
    private void shiftWordsDialog() {
        if (e.cueCount() == 0) {
            Toast.makeText(e, "Сначала создайте субтитры", Toast.LENGTH_SHORT).show();
            return;
        }
        final int[] val = {0};
        LinearLayout box = new LinearLayout(e);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(e, 20);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(Ui.text(e, "Если выделенное слово бежит раньше голоса, сдвиньте вправо (плюс). Если отстаёт, влево.", 13, Ui.TEXT2, false));
        box.addView(Ui.sliderFmt(e, "Сдвиг", -500, 500, 0, v -> (v > 0 ? "+" : "") + v + " мс", v -> val[0] = v), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        Ui.dialog(e).setTitle("Сдвиг подсветки слов").setView(box)
                .setPositiveButton("Применить", (d, w) -> {
                    if (val[0] == 0) return;
                    Project.push();
                    long dl = val[0] * 1000L;
                    for (Clip c : Project.clips) for (Cue q : c.cues) shiftWords(q, dl);
                    for (AudioItem a : Project.audios) for (Cue q : a.cues) shiftWords(q, dl);
                    e.updateUndoUi();
                    e.syncActive(true);
                    Toast.makeText(e, "Подсветка сдвинута на " + val[0] + " мс", Toast.LENGTH_SHORT).show();
                }).setNegativeButton("Отмена", null).show();
    }

    private static void shiftWords(Cue q, long d) {
        if (q.wordStartUs == null) return;
        long prev = q.startUs;
        for (int i = 0; i < q.wordStartUs.length; i++) {
            long v = Math.max(prev, Math.min(q.endUs - 1, q.wordStartUs[i] + d));
            q.wordStartUs[i] = v;
            prev = v;
        }
    }

    /** Весь текст субтитров одним полем: быстро поправить опечатки. Строки нельзя добавлять и удалять, только менять. */
    private void editAllText() {
        final List<Cue> all = new ArrayList<>();
        for (Clip c : Project.clips) all.addAll(c.cues);
        if (all.isEmpty()) {
            Toast.makeText(e, "Субтитров пока нет", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Cue q : all) sb.append(q.text.replace('\n', ' ')).append('\n');
        final EditText et = new EditText(e);
        et.setText(sb.toString().trim());
        et.setTextColor(Ui.TEXT);
        et.setTextSize(15);
        et.setMinLines(8);
        et.setGravity(Gravity.TOP);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        LinearLayout box = new LinearLayout(e);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(e, 16);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(Ui.text(e, "Одна строка текста = один субтитр. Меняйте слова, но не добавляйте и не удаляйте строки.", 12, Ui.TEXT2, false));
        box.addView(et, Ui.lp(e, -1, -2, 0, 6, 0, 0));
        TypingMode.lift(Ui.dialog(e).setTitle("Весь текст (" + all.size() + ")").setView(box)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String[] lines = et.getText().toString().split("\n", -1);
                    int n = lines.length;
                    while (n > 0 && lines[n - 1].trim().isEmpty()) n--;
                    if (n != all.size()) {
                        Toast.makeText(e, "Число строк изменилось (" + n + " вместо " + all.size() + "), ничего не сохранила", Toast.LENGTH_LONG).show();
                        return;
                    }
                    Project.push();
                    for (int i = 0; i < n; i++) {
                        String t = lines[i].trim();
                        Cue q = all.get(i);
                        if (!t.equals(q.text.trim())) q.setText(t);
                    }
                    e.updateUndoUi();
                    e.timeline.invalidate();
                    e.syncActive(true);
                }).setNegativeButton("Отмена", null).show());
    }

    /** Загружает субтитры из .srt: они заменяют текущие, времена считаются от начала всего видео. */
    void importSrt(Uri u) {
        try (InputStream in = e.getContentResolver().openInputStream(u)) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            List<Cue> cues = Srt.parse(bo.toString("UTF-8"));
            if (cues.isEmpty()) {
                Toast.makeText(e, "В файле нет субтитров в формате .srt", Toast.LENGTH_LONG).show();
                return;
            }
            Project.push();
            for (Clip c : Project.clips) c.cues = new ArrayList<>();
            int placed = 0;
            for (Cue q : cues) {
                long mid = (q.startUs + q.endUs) / 2;
                long off = 0;
                for (Clip c : Project.clips) {
                    if (mid < off + c.durationUs) {
                        long s0 = Math.max(0, q.startUs - off), e0 = Math.min(c.durationUs, q.endUs - off);
                        if (e0 > s0) {
                            c.cues.add(new Cue(s0, e0, q.text));
                            placed++;
                        }
                        break;
                    }
                    off += c.durationUs;
                }
            }
            e.updateUndoUi();
            e.timeline.invalidate();
            e.syncActive(true);
            e.showPanel("captions");
            Toast.makeText(e, "Загружено строк: " + placed + " из " + cues.size(), Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(e, "Не открыть файл: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showCueList() {
        final List<Long> times = new ArrayList<>();
        final List<String> lines = new ArrayList<>();
        long off = 0;
        for (Clip c : Project.clips) {
            for (Cue q : c.cues) {
                times.add(off + q.startUs);
                lines.add(Ui.fmtPrecise(off + q.startUs) + "   " + q.text.replace('\n', ' '));
            }
            off += c.durationUs;
        }
        for (AudioItem au : Project.audios) {
            for (Cue q : au.cues) {
                times.add(au.startUs + q.startUs);
                lines.add(Ui.fmtPrecise(au.startUs + q.startUs) + "  ♪ " + q.text.replace('\n', ' '));
            }
        }
        if (lines.isEmpty()) {
            Toast.makeText(e, "Субтитров пока нет", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] nm = new String[lines.size()];
        final String[] sb = new String[lines.size()];
        for (int i = 0; i < nm.length; i++) {
            String l = lines.get(i);
            int sp = l.indexOf("   ");
            if (sp < 0) sp = l.indexOf("  ♪ ");
            nm[i] = l.substring(sp < 0 ? 0 : sp).trim();
            sb[i] = sp < 0 ? null : l.substring(0, sp);
        }
        Ui.sheet(e, "Все субтитры (" + lines.size() + ")", null, nm, sb, null, -1, which -> {
            e.player.pause();
            e.updatePlayUi();
            e.setPos(times.get(which) + 1000, false);
        });
    }
}
