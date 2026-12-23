package com.example.autosubs;

import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;
import java.util.Map;

/** Список найденных кусков: каждый можно послушать и выключить. До «Вырезать» проект не меняется. */
final class CutReview {
    private final EditorActivity e;
    private final Map<Clip, float[]> sound;   // только у пауз
    private final Runnable done;
    private final Dialog d;
    private CutPlan plan;
    private long minUs;
    private int playing = -1;
    private TextView total, cut, title;
    private final Rows rows = new Rows();

    /** done — после вырезания (не после отмены). */
    static void show(EditorActivity e, CutPlan plan, Map<Clip, float[]> sound, long minUs, Runnable done) { new CutReview(e, plan, sound, minUs, done).open(); }

    private CutReview(EditorActivity e, CutPlan plan, Map<Clip, float[]> sound, long minUs, Runnable done) {
        this.e = e;
        this.plan = plan;
        this.sound = sound;
        this.minUs = minUs;
        this.done = done;
        d = new Dialog(e, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
    }

    private void open() {
        final long back = e.posUs;
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        float r = Ui.dp(e, 24);
        bg.setColor(Ui.SURFACE);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        col.setBackground(bg);
        int p = Ui.dp(e, 16);
        col.setPadding(p, Ui.dp(e, 12), p, Ui.dp(e, 14));

        LinearLayout head = new LinearLayout(e);
        head.setGravity(Gravity.CENTER_VERTICAL);
        title = Ui.text(e, "", 18, Ui.TEXT, true);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.chip(e, "Все", false, v -> all(true)));
        head.addView(Ui.chip(e, "Ни одного", false, v -> all(false)), Ui.lp(e, -2, -2, 6, 0, 0, 0));
        col.addView(head);
        if (sound != null) col.addView(Ui.sliderFmt(e, "Паузы не короче", 3, 30, (int) (minUs / 100_000), v -> String.format(Locale.ROOT, "%.1f с", v / 10f).replace('.', ','),
                null, () -> {
                    stop();
                    plan = CutPlan.pauses(Project.clips, sound, minUs, plan);
                    refresh();
                }, v -> minUs = v * 100_000L), Ui.lp(e, -1, -2, 0, 6, 0, 0));

        ListView list = new ListView(e);
        list.setAdapter(rows);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        TextView none = Ui.text(e, "Таких пауз нет. Сдвиньте ползунок влево.", 14, Ui.TEXT2, false);
        none.setGravity(Gravity.CENTER);
        android.widget.FrameLayout mid = new android.widget.FrameLayout(e);
        mid.addView(list, new android.widget.FrameLayout.LayoutParams(-1, -1));
        mid.addView(none, new android.widget.FrameLayout.LayoutParams(-1, -1));
        list.setEmptyView(none);
        col.addView(mid, new LinearLayout.LayoutParams(-1, 0, 1));

        total = Ui.text(e, "", 14, Ui.TEXT, true);
        total.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(total, Ui.lp(e, -1, -2, 0, 8, 0, 2));
        col.addView(Ui.text(e, "Поиск может ошибаться: сомнительные места послушайте. Вырезание можно отменить.", 11, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 0, 0, 8));
        LinearLayout bar = new LinearLayout(e);
        View no = Ui.actionChip(e, R.drawable.ic_close, "Отмена", false, v -> d.dismiss());
        bar.addView(no, new LinearLayout.LayoutParams(-2, Ui.dp(e, 48)));
        cut = Ui.primaryButton(e, "Вырезать", v -> {
            if (plan.chosen() == 0) return;
            d.dismiss();
            e.applyCuts(plan);
            if (done != null) done.run();
        });
        bar.addView(cut, Ui.lp(e, 0, Ui.dp(e, 48), 10, 0, 0, 0, 1f));
        col.addView(bar);

        d.setContentView(col);
        d.setOnDismissListener(x -> {
            stop();
            if (e.posUs != back) e.setPos(back, false);
        });
        Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);   // видно, как играет кусок
        w.setGravity(Gravity.BOTTOM);
        refresh();
        d.show();
        w.setLayout(-1, Math.round(e.getResources().getDisplayMetrics().heightPixels * 0.62f));
    }

    private void all(boolean on) {
        plan.all(on);
        refresh();
    }

    private void refresh() {
        title.setText(plan.kind == CutPlan.Kind.PAUSES ? "Найденные паузы" : plan.kind == CutPlan.Kind.FILLERS ? "Слова-паразиты" : "Что вырезать");
        int n = plan.chosen();
        total.setText("Выбрано " + n + " из " + plan.items.size() + " · короче на " + sec(plan.savedUs()));
        cut.setAlpha(n > 0 ? 1f : 0.4f);
        cut.setEnabled(n > 0);
        rows.notifyDataSetChanged();
    }

    private void stop() {
        playing = -1;
        e.stopGuide();
    }

    private void play(int i) {
        if (playing == i) {
            stop();
            rows.notifyDataSetChanged();
            return;
        }
        CutPlan.Item it = plan.items.get(i);
        playing = i;
        rows.notifyDataSetChanged();
        e.playGuide(Guide.cut(it.atUs, it.atUs + it.lenUs(), Project.total()), () -> {
            playing = -1;
            rows.notifyDataSetChanged();
        });
    }

    static String sec(long us) { return String.format(Locale.ROOT, "%.1f с", us / 1e6).replace('.', ','); }

    private static final class Row {
        Switch on;
        TextView time, words;
        ImageView play;
    }

    /** Строки переиспользуются: сотни кусков листаются без задержек. */
    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return plan.items.size(); }
        @Override public Object getItem(int i) { return plan.items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(final int i, View v, ViewGroup parent) {
            Row r;
            if (v == null) {
                r = new Row();
                LinearLayout l = new LinearLayout(e);
                l.setGravity(Gravity.CENTER_VERTICAL);
                l.setMinimumHeight(Ui.dp(e, 56));
                r.on = new Switch(e);
                r.on.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
                r.on.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Ui.ACCENT, 0x55FFFFFF}));
                r.on.setMinimumHeight(Ui.dp(e, 48));
                l.addView(r.on);
                LinearLayout t = new LinearLayout(e);
                t.setOrientation(LinearLayout.VERTICAL);
                r.time = Ui.text(e, "", 14, Ui.TEXT, true);
                r.words = Ui.text(e, "", 12, Ui.TEXT2, false);
                r.words.setSingleLine();
                r.words.setEllipsize(android.text.TextUtils.TruncateAt.END);
                t.addView(r.time);
                t.addView(r.words);
                l.addView(t, Ui.lp(e, 0, -2, 10, 0, 6, 0, 1f));
                r.play = Ui.iconButton(e, R.drawable.ic_play, Ui.ACCENT, null);
                l.addView(r.play);
                l.setTag(r);
                v = l;
            } else r = (Row) v.getTag();
            final CutPlan.Item it = plan.items.get(i);
            r.time.setText(Ui.fmtHund(it.atUs) + " · " + sec(it.lenUs()));
            r.time.setAlpha(it.on ? 1f : 0.5f);
            r.words.setText(it.words.isEmpty() ? "" : "«" + it.words + "»");
            r.words.setVisibility(it.words.isEmpty() ? View.GONE : View.VISIBLE);
            r.on.setOnCheckedChangeListener(null);   // строка могла принадлежать другому куску
            r.on.setChecked(it.on);
            r.on.setContentDescription("Вырезать кусок " + (i + 1) + ", " + sec(it.lenUs()) + (it.words.isEmpty() ? "" : ", " + it.words));
            r.on.setOnCheckedChangeListener((b, on) -> { it.on = on; refresh(); });
            r.play.setImageResource(playing == i ? R.drawable.ic_stop : R.drawable.ic_play);
            r.play.setContentDescription(playing == i ? "Остановить" : "Послушать, как будет звучать без этого куска");
            r.play.setOnClickListener(x -> play(i));
            return v;
        }
    }
}
