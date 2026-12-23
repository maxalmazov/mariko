package com.example.autosubs;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashMap;
import java.util.Map;

/** Окно «Сохранить видео»: готовые наборы, все настройки по отдельности и примерный размер файла. */
final class ExportSheet {
    /** Что выбрано. */
    static final class Choice {
        ExportPlan plan;
        int aspect, dest, subMode;
        String subLang;
    }

    interface Sizes { int[] of(int aspect, int quality); }
    interface Done { void on(Choice c); }

    private final Activity a;
    private final Sizes sizes;
    private final long durUs;
    private final boolean hasCues;
    private final Choice c;
    private final LinearLayout box;
    private final Map<String, Boolean> known = new HashMap<>();
    private String codecNote = "";

    private ExportSheet(Activity a, Choice c, Sizes sizes, long durUs, boolean hasCues) {
        this.a = a;
        this.c = c;
        this.sizes = sizes;
        this.durUs = durUs;
        this.hasCues = hasCues;
        box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 20);
        box.setPadding(pad, pad / 2, pad, 0);
    }

    static void show(Activity a, Choice c, Sizes sizes, long durUs, boolean hasCues, Done done) {
        ExportSheet s = new ExportSheet(a, c, sizes, durUs, hasCues);
        s.keepCodecHonest();
        s.draw();
        ScrollView sv = new ScrollView(a);
        sv.addView(s.box);
        Ui.dialog(a).setTitle("Сохранить видео").setView(sv)
                .setPositiveButton("Сохранить", (d, w) -> done.on(c))
                .setNegativeButton("Отмена", null).show();
    }

    private boolean ok(boolean hevc, int w, int h, int fps) {
        String k = hevc + "|" + w + "x" + h + "|" + fps;
        Boolean v = known.get(k);
        if (v == null) known.put(k, v = Codecs.ok(hevc, w, h, fps));
        return v;
    }

    private int[] size(int quality) { return sizes.of(c.aspect, quality); }

    private boolean hevcOk() {
        int[] s = size(c.plan.quality);
        return ok(true, s[0], s[1], c.plan.fps);
    }

    /** Выбранный HEVC не подходит к новому размеру: возвращаемся к H.264 и говорим об этом в окне. */
    private void keepCodecHonest() {
        if (!c.plan.hevc || hevcOk()) return;
        c.plan.hevc = false;
        codecNote = "Для такого размера телефон не кодирует HEVC, поэтому выбран H.264.";
    }

    private void change(Runnable r) {
        codecNote = "";
        r.run();
        keepCodecHonest();
        draw();
    }

    private void draw() {
        final ExportPlan p = c.plan;
        box.removeAllViews();
        title("Готовые наборы");
        int cur = ExportPlan.match(p, this::size, this::ok);
        for (int i = 0; i < ExportPlan.PRESETS.length; i++) box.addView(preset(i, i == cur), Ui.lp(a, -1, -2, 0, i == 0 ? 0 : 6, 0, 0));
        note("Набор заполняет настройки ниже, любую из них можно поменять.");

        String[] qs = new String[ExportPlan.QUALITY.length];
        for (int i = 0; i < qs.length; i++) {
            int[] s = size(ExportPlan.QUALITY[i]);
            qs[i] = sizeText(ExportPlan.bytes(s[0], s[1], p.fps, p.level, p.hevc, durUs));
        }
        tiles("Качество", ExportPlan.QUALITY_NAMES, qs, index(ExportPlan.QUALITY, p.quality), null, k -> change(() -> p.quality = ExportPlan.QUALITY[k]));
        tiles("Кадров в секунду", new String[]{"24", "30", "60"}, null, index(ExportPlan.FPS, p.fps), null, k -> change(() -> p.fps = ExportPlan.FPS[k]));
        tiles("Формат кадра", OutputSpec.ASPECT_LABELS, null, c.aspect, null, k -> change(() -> c.aspect = k));
        tiles("Сжатие", ExportPlan.LEVEL_NAMES, new String[]{"меньше файл", "", "больше файл"}, p.level, null, k -> change(() -> p.level = k));
        final boolean can = hevcOk();
        tiles("Кодек", new String[]{"H.264", "HEVC"}, new String[]{"откроется везде", can ? "файл меньше на треть" : "недоступен"}, p.hevc ? 1 : 0,
                new boolean[]{false, !can}, k -> {
                    if (k == 1 && !can) toast("Телефон не умеет кодировать HEVC в таком размере и с такой частотой кадров. Попробуйте качество ниже.");
                    else change(() -> p.hevc = k == 1);
                });
        if (!codecNote.isEmpty()) note(codecNote);
        else if (!can) note("HEVC: в телефоне нет кодера для этого размера и частоты кадров.");
        else if (p.hevc) note("Некоторые старые плееры и сайты не открывают HEVC.");

        final boolean track = Convert.available();
        tiles("Субтитры", TimedText.MODE_NAMES, new String[]{"", "в картинке", "в плеере", "сразу два"}, c.subMode, new boolean[]{false, false, !track, !track}, k -> {
            if (TimedText.tracks(k) && !track) toast("Отдельная дорожка субтитров работает только на 64-битных телефонах.");
            else change(() -> c.subMode = k);
        });
        if (!track) note("Отдельная дорожка доступна только на 64-битных телефонах.");
        if (TimedText.tracks(c.subMode)) {
            note(hasCues ? "Дорожку включают и выключают в плеере (например, VLC). Соцсети её обычно не показывают."
                    : "В проекте пока нет субтитров, поэтому дорожки в файле не будет.");
            int l = 0;
            for (int i = 0; i < TimedText.LANGS.length; i++) if (TimedText.LANGS[i].equals(c.subLang)) l = i;
            tiles("Язык дорожки", new String[]{"Рус", "Укр", "Англ", "Нем"}, null, l, null, k -> change(() -> c.subLang = TimedText.LANGS[k]));
        }
        if (GallerySaver.available())
            tiles("Куда сохранить", new String[]{"Галерея", "Папка"}, new String[]{"альбом Mariko", "выбрать место"}, c.dest, null, k -> change(() -> c.dest = k));

        int[] wh = size(p.quality);
        TextView sum = Ui.text(a, "Итог: " + wh[0] + "×" + wh[1] + ", " + p.fps + " к/с, " + (p.hevc ? "HEVC" : "H.264") + ", " + Ui.fmtClock(durUs)
                + ", файл " + sizeText(ExportPlan.bytes(wh[0], wh[1], p.fps, p.level, p.hevc, durUs)) + " (примерно)"
                + (p.quality >= 1440 ? "\nЭто тяжело для телефона: дольше и больше файл." : "")
                + (ok(p.hevc, wh[0], wh[1], p.fps) ? "" : "\nТелефон не обещает такой размер: если не получится, выберите качество ниже."), 13, Ui.TEXT, false);
        box.addView(sum, Ui.lp(a, -1, -2, 0, 12, 0, 8));
    }

    /** Карточка набора: что в нём будет именно на этом телефоне. */
    private View preset(final int i, boolean on) {
        ExportPlan.Preset ps = ExportPlan.PRESETS[i];
        final ExportPlan r = ExportPlan.of(ps, this::size, this::ok);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(a, 56));
        row.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dp(a, 16));
        g.setColor(on ? (Ui.ACCENT & 0x00FFFFFF) | 0x33000000 : Ui.SURFACE2);
        if (on) g.setStroke(Ui.dp(a, 2), Ui.ACCENT);
        row.setBackground(g);
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(a, ps.name, 15, Ui.TEXT, true));
        String what = ExportPlan.QUALITY_NAMES[index(ExportPlan.QUALITY, r.quality)] + ", " + r.fps + " к/с, " + (r.hevc ? "HEVC" : "H.264")
                + (i == 0 ? ": откроется везде" : i == 1 ? ": лучшая картинка" : ": небольшой файл")
                + (r.lowered ? ". " + ExportPlan.QUALITY_NAMES[index(ExportPlan.QUALITY, ps.quality)] + " этот телефон не кодирует" : "");
        tx.addView(Ui.text(a, what, 12, Ui.TEXT2, false), Ui.lp(a, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        if (on) row.addView(Ui.icon(a, R.drawable.ic_check, 22, Ui.ACCENT));
        row.setContentDescription(ps.name + ", " + what + (on ? ", выбрано" : ""));
        row.setOnClickListener(v -> change(() -> c.plan = new ExportPlan(r.quality, r.fps, r.level, r.hevc)));
        return row;
    }

    private void title(String t) { box.addView(Ui.text(a, t, 12, Ui.TEXT2, false), Ui.lp(a, -2, -2, 0, 10, 0, 6)); }

    private void note(String t) { box.addView(Ui.text(a, t, 11, Ui.TEXT2, false), Ui.lp(a, -1, -2, 0, 6, 0, 0)); }

    private void toast(String t) { Toast.makeText(a, t, Toast.LENGTH_LONG).show(); }

    private void tiles(String t, String[] names, String[] subs, int sel, boolean[] off, Ui.IntCb cb) {
        title(t);
        LinearLayout row = new LinearLayout(a);
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            boolean no = off != null && off[i];
            LinearLayout m = Ui.miniTile(a, names[i], subs == null ? null : subs[i], i == sel, v -> cb.on(k));
            if (no) m.setAlpha(0.4f);
            m.setContentDescription(t + ": " + names[i] + (i == sel ? ", выбрано" : "") + (no ? ", недоступно" : ""));
            row.addView(m, Ui.lp(a, 0, -1, i == 0 ? 0 : 6, 0, 0, 0, 1f));
        }
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Ближайшее значение из списка. */
    static int index(int[] vals, int v) {
        int best = 0;
        for (int i = 1; i < vals.length; i++) if (Math.abs(vals[i] - v) < Math.abs(vals[best] - v)) best = i;
        return best;
    }

    /** «≈ 85 МБ» / «≈ 1,2 ГБ». */
    static String sizeText(long bytes) {
        double mb = bytes / 1e6;
        if (mb >= 1000) return String.format(java.util.Locale.ROOT, "≈ %.1f ГБ", mb / 1000).replace('.', ',');
        return "≈ " + Math.max(1, Math.round(mb)) + " МБ";
    }
}
