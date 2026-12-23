package com.example.autosubs;

import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Окна для речи: вырезать паузы, слова-паразиты, монтаж по тексту и проверка звука. */
final class SpeechTools {
    private final EditorActivity e;

    SpeechTools(EditorActivity e) { this.e = e; }

    private void toast(String t) { Toast.makeText(e, t, Toast.LENGTH_LONG).show(); }

    // ---------------------------------------------------------------- паузы
    void pauses() {
        if (!Project.hasVideoSound()) {
            toast("В проекте нет видео со звуком: паузы искать не в чем");
            return;
        }
        if (e.busyElsewhere()) return;
        e.player.pause();
        e.updatePlayUi();
        e.showProgress("Ищу паузы");
        final Cancel cn = e.cancel;
        final List<Clip> snap = new ArrayList<>(Project.clips);
        e.pool.submit(() -> {
            try {
                final Map<Clip, float[]> db = new IdentityHashMap<>();
                for (Map.Entry<Clip, SoundLevels> x : measure(snap, cn).entrySet()) db.put(x.getKey(), x.getValue().db);
                e.hideProgress();
                e.ui.post(() -> {
                    if (e.isDestroyed()) return;
                    final long min = 700_000L;
                    CutPlan p = CutPlan.pauses(snap, db, min, null);
                    CutReview.show(e, p, db, min, null);
                });
            } catch (Throwable t) {
                e.fail(t);
            }
        });
    }

    /** Громкость исходного звука каждой части; файл декодируется один раз, сколько бы частей из него ни было. */
    Map<Clip, SoundLevels> measure(List<Clip> clips, Cancel cn) throws Exception {
        e.progress("Читаю звук", 0f);
        SoundStore.Ready r = SoundStore.get(e).prepare(clips, new ArrayList<>(), SoundStore.Need.RAW, cn, f -> e.progress("Читаю звук", f * 0.8f));
        Map<Clip, SoundLevels> out = new IdentityHashMap<>();
        for (int i = 0; i < clips.size(); i++) {
            SoundMix.Pcm p = r.of(clips.get(i));
            if (p == null) continue;
            e.progress("Слушаю часть " + (i + 1) + " из " + clips.size(), 0.8f + 0.2f * i / clips.size());
            out.put(clips.get(i), SoundLevels.read(p.file, p.off, p.frames, cn));
        }
        return out;
    }

    // ---------------------------------------------------------------- проверка звука
    void check() {
        if (e.busyElsewhere()) return;
        e.player.pause();
        e.updatePlayUi();
        e.showProgress("Проверяю звук");
        final Cancel cn = e.cancel;
        final List<Clip> snap = new ArrayList<>(Project.clips);
        e.pool.submit(() -> {
            try {
                final Map<Clip, SoundCheck.Measure> m = new IdentityHashMap<>();
                for (Map.Entry<Clip, SoundLevels> x : measure(snap, cn).entrySet()) {
                    SoundCheck.Measure q = SoundCheck.measure(x.getValue());
                    if (q != null) m.put(x.getKey(), q);
                }
                e.hideProgress();
                e.ui.post(() -> { if (!e.isDestroyed()) showCheck(m); });
            } catch (Throwable t) {
                e.fail(t);
            }
        });
    }

    private void showCheck(final Map<Clip, SoundCheck.Measure> m) {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(e, 20);
        col.setPadding(p, p / 2, p, 0);
        android.widget.ScrollView sv = new android.widget.ScrollView(e);
        sv.addView(col);
        fillCheck(col, m);
        Ui.dialog(e).setTitle("Проверка звука").setView(sv).setPositiveButton("Закрыть", null).show();
    }

    private void fillCheck(final LinearLayout col, final Map<Clip, SoundCheck.Measure> m) {
        col.removeAllViews();
        List<SoundCheck.Issue> all = SoundCheck.issues(Project.clips, m);
        if (m.isEmpty()) col.addView(Ui.text(e, "Части слишком короткие, чтобы судить о звуке.", 15, Ui.TEXT, false));
        else if (all.isEmpty()) col.addView(Ui.text(e, "Всё хорошо: речь чистая и ровная, ничего исправлять не нужно.", 15, Ui.TEXT, false));
        for (final SoundCheck.Issue i : all) {
            LinearLayout box = new LinearLayout(e);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(Ui.round(e, Ui.SURFACE2, 16));
            int q = Ui.dp(e, 14);
            box.setPadding(q, q, q, q);
            String title, text, fix = null;
            long v = Math.round(i.value);
            switch (i.kind) {
                case NOISE:
                    title = "Заметный шум";
                    text = "Речь громче фона всего на " + Math.max(0, v) + " дБ.";
                    fix = "Шумоподавление " + SoundCheck.NOISE_FIX + "%";
                    break;
                case QUIET:
                    title = "Тихая речь";
                    text = "Самое громкое место — около " + v + " дБ.";
                    fix = "Выровнять громкость";
                    break;
                case UNEVEN:
                    title = "Разная громкость";
                    text = "Части отличаются на " + v + " дБ.";
                    fix = "Выровнять громкость";
                    break;
                default:
                    title = "Искажения на громких местах";
                    text = String.format(java.util.Locale.ROOT, "%.1f%% звука упирается в предел.", i.value).replace('.', ',').replaceAll(",$", ".")
                            + " Исправить это при монтаже нельзя: если можно, запишите заново, подальше от микрофона.";
            }
            box.addView(Ui.text(e, title, 15, Ui.TEXT, true));
            box.addView(Ui.text(e, text, 13, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 4, 0, 0));
            if (fix != null && SoundCheck.fixed(i.kind, Project.clips, m))
                box.addView(Ui.text(e, "Исправление включено: " + fix.toLowerCase(java.util.Locale.ROOT) + ".", 13, Ui.ACCENT, false), Ui.lp(e, -1, -2, 0, 8, 0, 0));
            else if (fix != null) box.addView(Ui.actionChip(e, R.drawable.ic_check, fix, false, x -> {
                Project.push();
                SoundCheck.fix(i.kind, Project.clips, m);
                e.onClipsChanged();
                e.scheduleAutosave();
                if ("sound".equals(e.panel)) e.showPanel("sound");
                toast("Готово. Вернуть можно стрелкой «Отменить»");
                fillCheck(col, m);
            }), Ui.lp(e, -2, -2, 0, 10, 0, 0));
            col.addView(box, Ui.lp(e, -1, -2, 0, 0, 0, 8));
        }
        col.addView(Ui.text(e, "Проверка только измеряет громкость. На музыке и в шумных местах она может ошибаться, поэтому доверяйте слуху.", 11, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 6, 0, 4));
    }

    // ---------------------------------------------------------------- слова-паразиты
    void fillers() {
        if (e.cueCount() == 0) {
            toast("Сначала создайте субтитры: слова-паразиты ищутся по ним");
            return;
        }
        final Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        for (Clip c : Project.clips) for (SmartCut.Hit h : SmartCut.findFillers(c.cues, SmartCut.allFillers())) counts.merge(h.word, 1, Integer::sum);
        if (counts.isEmpty()) {
            toast("Слов-паразитов в субтитрах не нашла");
            return;
        }
        // сначала явные паразиты (включены), потом слова, которые часто нужны по смыслу (выключены)
        final List<String> order = new ArrayList<>(counts.keySet());
        java.util.Collections.sort(order, (x, y) -> {
            boolean wx = SmartCut.isWeak(x), wy = SmartCut.isWeak(y);
            return wx != wy ? (wx ? 1 : -1) : counts.get(y) - counts.get(x);
        });
        final String[] labels = new String[order.size()];
        final boolean[] on = new boolean[labels.length];
        boolean anyWeak = false;
        for (int i = 0; i < labels.length; i++) {
            String w = order.get(i);
            boolean weak = SmartCut.isWeak(w);
            anyWeak |= weak;
            labels[i] = (w.equals(SmartCut.HESITATION) ? w : "«" + w + "»") + " — " + counts.get(w) + " раз" + (weak ? " (часто по смыслу)" : "");
            on[i] = !weak;
        }
        Ui.dialog(e).setTitle(anyWeak ? "Какие слова искать? Помеченные «по смыслу» проверьте сами" : "Какие слова искать?")
                .setMultiChoiceItems(labels, on, (d, i, c) -> on[i] = c)
                .setPositiveButton("Дальше", (d, w) -> {
                    java.util.Set<String> en = new java.util.HashSet<>();
                    for (int i = 0; i < on.length; i++) if (on[i]) en.add(order.get(i));
                    if (!en.isEmpty()) review(CutPlan.fillers(Project.clips, en), null);
                }).setNegativeButton("Отмена", null).show();
    }

    private void review(CutPlan p, Runnable done) {
        if (p.items.isEmpty()) toast("Эти слова слишком короткие, чтобы вырезать их отдельно");
        else CutReview.show(e, p, null, 0, done);
    }

    // ---------------------------------------------------------------- монтаж по тексту
    void transcript() {
        if (e.cueCount() == 0) {
            toast("Сначала создайте субтитры: монтаж идёт по их тексту");
            return;
        }
        final Transcript t = new Transcript(Project.clips);
        if (t.tokens.isEmpty()) {
            toast("В частях видео нет субтитров: монтаж идёт по их тексту");
            return;
        }
        e.player.pause();
        e.updatePlayUi();
        new Page(t).open();
    }

    private final class Page extends BaseAdapter {
        private final Transcript t;
        private final boolean[] sel;
        private int anchor = -1;
        private boolean playing;
        private final Dialog d = Ui.fullDialog(e);
        private TextView cut;
        private ImageView clear, listen;

        Page(Transcript t) {
            this.t = t;
            sel = new boolean[t.tokens.size()];
        }

        void open() {
            final long back = e.posUs;
            LinearLayout root = new LinearLayout(e);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(Ui.dp(e, 12), Ui.dp(e, 8), Ui.dp(e, 12), Ui.dp(e, 12));
            LinearLayout hd = new LinearLayout(e);
            hd.setGravity(Gravity.CENTER_VERTICAL);
            ImageView x = Ui.iconButton(e, R.drawable.ic_back, Ui.TEXT, v -> d.dismiss());
            x.setContentDescription("Закрыть");
            hd.addView(x);
            hd.addView(Ui.text(e, "Монтаж по тексту", 18, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
            root.addView(hd);
            root.addView(Ui.text(e, "Нажмите на слово, чтобы выделить его. Чтобы выделить много, нажмите первое слово и удерживайте последнее: выделится всё между ними, даже через части. Жёлтым отмечены слова-паразиты, серым — длинные паузы.", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 4, 2, 4, 8));
            ListView list = new ListView(e);
            list.setDivider(null);
            list.setSelector(new android.graphics.drawable.ColorDrawable(0));
            list.setItemsCanFocus(true);
            list.setAdapter(this);
            root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

            LinearLayout bar = new LinearLayout(e);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            clear = round(R.drawable.ic_close, "Снять выделение", v -> {
                java.util.Arrays.fill(sel, false);
                anchor = -1;
                refresh();
            });
            bar.addView(clear, Ui.lp(e, Ui.dp(e, 52), Ui.dp(e, 52), 0, 0, 10, 0));
            listen = round(R.drawable.ic_play, "Прослушать выделенное", v -> listen());
            bar.addView(listen, Ui.lp(e, Ui.dp(e, 52), Ui.dp(e, 52), 0, 0, 10, 0));
            cut = Ui.primaryButton(e, "", v -> {
                stop();
                review(CutPlan.words(t, sel), d::dismiss);   // отмена возвращает сюда же, выделение на месте
            });
            bar.addView(cut, new LinearLayout.LayoutParams(0, Ui.dp(e, 52), 1f));
            root.addView(bar, Ui.lp(e, -1, -2, 0, 8, 0, 0));
            d.setContentView(root);
            d.setOnDismissListener(v -> {
                stop();
                if (e.posUs != back) e.setPos(Math.min(back, Math.max(0, Project.total() - 1)), false);
            });
            refresh();
            d.show();
        }

        private ImageView round(int icon, String label, View.OnClickListener l) {
            ImageView v = Ui.iconButton(e, icon, Ui.TEXT, l);
            v.setBackground(Ui.ripple(e, Ui.SURFACE2, 26));
            v.setContentDescription(label);
            return v;
        }

        private void listen() {
            if (playing) {
                stop();
                refresh();
                return;
            }
            Guide g = new Guide(t.times(sel));
            if (g.isEmpty()) return;
            playing = true;
            refresh();
            e.playGuide(g, () -> {
                playing = false;
                refresh();
            });
        }

        private void stop() {
            playing = false;
            e.stopGuide();
        }

        private void refresh() {
            int n = 0;
            for (int i = 0; i < sel.length; i++) if (sel[i] && !t.tokens.get(i).pause()) n++;
            long len = 0;
            for (long[] r : t.times(sel)) len += r[1] - r[0];
            boolean any = len > 0;
            cut.setText(!any ? "Выделите слова" : n == 0 ? "Вырезать паузы · " + CutReview.sec(len) : "Вырезать: " + n + " сл. · " + CutReview.sec(len));
            cut.setEnabled(any);
            cut.setAlpha(any ? 1f : 0.5f);
            clear.setVisibility(any ? View.VISIBLE : View.GONE);
            listen.setVisibility(any ? View.VISIBLE : View.GONE);
            listen.setImageResource(playing ? R.drawable.ic_stop : R.drawable.ic_play);
            listen.setContentDescription(playing ? "Остановить" : "Прослушать выделенное");
            notifyDataSetChanged();
        }

        @Override public int getCount() { return t.lines.size(); }
        @Override public Object getItem(int i) { return t.lines.get(i); }
        @Override public long getItemId(int i) { return i; }

        /** Строка субтитров. Собираются только видимые строки, поэтому длинный текст листается легко. */
        @Override public View getView(int i, View v, ViewGroup parent) {
            LinearLayout l = v == null ? new LinearLayout(e) : (LinearLayout) v;
            l.setOrientation(LinearLayout.VERTICAL);
            l.removeAllViews();
            int[] r = t.lines.get(i);
            Transcript.Token f = t.tokens.get(r[0]);
            boolean first = i == 0 || t.tokens.get(t.lines.get(i - 1)[0]).part != f.part;
            if (first && Project.clips.size() > 1) l.addView(e.section("Часть " + (f.part + 1)));
            l.addView(Ui.text(e, Ui.fmtClock(f.offUs + f.cue.startUs), 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 4, 8, 0, 2));
            FlowLayout fl = new FlowLayout(e, Ui.dp(e, 2), Ui.dp(e, 2));
            for (int k = r[0]; k < r[1]; k++) fl.addView(word(k));
            l.addView(fl, new LinearLayout.LayoutParams(-1, -2));
            return l;
        }

        private View word(final int k) {
            Transcript.Token x = t.tokens.get(k);
            boolean on = sel[k];
            TextView tv = Ui.text(e, x.pause() ? "пауза " + x.text : x.text, x.pause() ? 12 : 16, on || x.pause() ? Ui.TEXT2 : Ui.TEXT, false);
            tv.setPadding(Ui.dp(e, 5), Ui.dp(e, x.pause() ? 6 : 4), Ui.dp(e, 5), Ui.dp(e, 4));
            if (on) {
                tv.setBackground(Ui.round(e, (Ui.ACCENT & 0x00FFFFFF) | 0x55000000, 8));
                tv.setPaintFlags(tv.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            } else if (x.filler) tv.setBackground(Ui.round(e, 0x44FFE14D, 8));
            else if (x.pause()) tv.setBackground(Ui.round(e, Ui.SURFACE2, 8));
            tv.setContentDescription((x.pause() ? "Пауза " : "") + x.text + (x.filler ? ", слово-паразит" : "") + (on ? ", выделено" : ""));
            tv.setOnClickListener(v -> {
                sel[k] = !sel[k];
                anchor = k;
                changed();
            });
            tv.setOnLongClickListener(v -> {
                Transcript.range(sel, anchor < 0 ? k : anchor, k);
                anchor = k;
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                changed();
                return true;
            });
            return tv;
        }

        private void changed() {
            if (playing) stop();
            refresh();
        }
    }
}
