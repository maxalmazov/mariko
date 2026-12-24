package com.example.autosubs;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import static com.example.autosubs.Actions.Act;

/** Вкладка «Наложение»: видео-окошки поверх основного. */
final class OverlayPanel implements ActionBar.Host {
    private final EditorActivity e;
    private static final int[] KEY_COLORS = {0x00B140, 0x0047BB};
    /** Открытый раздел под панелью действий. */
    private Act section = Act.LOOK;

    OverlayPanel(EditorActivity e) { this.e = e; }

    void reset() { section = Act.LOOK; }

    private AudioItem sel() { return e.selAudio != null && e.selAudio.video && Project.audios.contains(e.selAudio) ? e.selAudio : null; }

    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        final List<AudioItem> ovs = new ArrayList<>();
        for (AudioItem x : Project.audios) if (x.video) ovs.add(x);
        if (ovs.isEmpty()) {
            col.addView(Ui.text(e, "Добавьте второе видео в маленьком окошке поверх основного: реакция, лицо в углу, вставка. Его можно двигать, менять форму и размер, обрезать, разрезать, ускорять и накладывать фильтры.", 13, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 10));
            col.addView(addOverlayCard(), Ui.lp(e, -1, -2, 0, 0, 0, 4));
            return col;
        }
        if (sel() == null) {
            e.selAudio = ovs.get(0);
            e.selSticker = e.overlaySticker(e.selAudio);
            e.timeline.setSelection(e.selAudio, e.selSticker);
        }
        final AudioItem a = e.selAudio;
        final Sticker st = e.overlaySticker(a);
        if (picking != null && (picking != a || section != Act.CHROMA || !a.keyOn)) stopPick();
        if (st != null) {
            col.addView(Ui.text(e, "Наложение " + (ovs.indexOf(a) + 1) + " из " + ovs.size() + " · с " + Ui.fmtHund(a.startUs) + " до " + Ui.fmtHund(a.startUs + a.durUs), 13, Ui.TEXT2, false));
            col.addView(ActionBar.build(e, Actions.Kind.WINDOW, this), Ui.lp(e, -1, -2, 0, 8, 0, 0));
            col.addView(e.section(section.label));
            switch (section) {
                case VOLUME: volume(col, a); break;
                case CHROMA: chroma(col, a); break;
                case FILTERS: e.lookPanel.windowFilters(col, a); break;
                case ADJUST: e.lookPanel.windowAdjust(col, a); break;
                case TRIM: trim(col, a); break;
                case MOTION: e.stickerPanel.motion(col, st); break;
                default: look(col, a, st);
            }
        }
        col.addView(e.section("Наложения"));
        for (int i = 0; i < ovs.size(); i++) {
            final AudioItem o = ovs.get(i);
            col.addView(overlayCard(o, i + 1, o == a), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        }
        col.addView(addOverlayCard(), Ui.lp(e, -1, -2, 0, 6, 0, 4));
        return col;
    }

    private void look(LinearLayout col, final AudioItem a, final Sticker st) {
        col.addView(Ui.segmented(e, new String[]{"Прямоуг.", "Скруглённое", "Круг"}, StickerStore.overlayShape(st.key), k -> {
            if (k == StickerStore.overlayShape(st.key)) return;   // та же форма — шаг отмены не нужен
            Project.push();
            st.key = StickerStore.overlayKey(StickerStore.overlayId(st.key), k);
            e.afterStickerEdit();
        }), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        e.stickerPanel.sizeAndAlpha(col, st, 4);
        col.addView(e.projectSlider("Мягкий край", 0, 100, "%", () -> a.feather, v -> {
            a.feather = v;
            refreshOverlayLook();
        }), Ui.lp(e, -1, -2, 0, 6, 0, 0));
    }

    private void volume(LinearLayout col, final AudioItem a) {
        col.addView(e.projectSlider("Громкость", 0, 200, "%", () -> a.volPct, v -> {
            a.volPct = v;
            e.player.refreshAudio();
        }), Ui.lp(e, -1, -2, 0, 2, 0, 0));
        col.addView(Ui.switchRow(e, "Заглушить основное видео", "Пока играет окошко", a.muteVideo, on -> {
            Project.push();
            a.muteVideo = on;
            e.player.refreshAudio();
            e.updateUndoUi();
            e.showPanel("overlay");
        }), Ui.lp(e, -1, -2, 0, 8, 0, 0));
    }

    @Override public String label(Act a) {
        AudioItem o = sel();
        if (o == null) return a.label;
        switch (a) {
            case SPEED: return Math.abs(o.speed - 1f) < 0.005f ? a.label : a.label + " " + SpeedPanel.name(o.speed);
            case VOLUME: return o.volPct == 100 ? a.label : a.label + " " + o.volPct + "%";
            default: return a.label;
        }
    }

    @Override public boolean active(Act a) {
        AudioItem o = sel();
        if (a == section) return true;
        if (o == null) return false;
        switch (a) {
            case FILTERS: return o.filter != 0;
            case ADJUST: return o.hasAdj();
            case MASK: return o.mask.on();
            case CHROMA: return o.keyOn;
            case FRAME: return o.hasCrop();
            case MOTION: {
                Sticker st = e.overlaySticker(o);
                return st != null && !st.keys.isEmpty();
            }
            default: return false;
        }
    }

    @Override public void run(Act a) {
        final AudioItem o = sel();
        if (o == null) return;
        switch (a) {
            case SPLIT: splitOverlay(o); break;
            case START:
                Project.push();
                o.startUs = Math.min(e.posUs, Math.max(0, e.total() - 200000));
                e.afterStickerEdit();
                break;
            case COPY: duplicateOverlay(o); break;
            case DELETE: deleteOverlay(o); break;
            case MASK: e.maskPanel.open(o); break;
            case FRAME: showOverlayCrop(o); break;
            case SPEED: showSpeedSheet(o); break;
            case LOOK:
            case FILTERS:
            case ADJUST:
            case CHROMA:
            case TRIM:
            case MOTION:
            case VOLUME: section = a; e.showPanel("overlay"); break;
            default: throw new IllegalArgumentException(a.name());
        }
    }

    /** Карточка наложения: значок, название, место на таймлайне, галочка у выбранного. */
    private View overlayCard(final AudioItem a, int n, boolean sel) {
        LinearLayout row = new LinearLayout(e);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(e, 56));
        row.setBackground(e.cardBg(sel));
        row.setPadding(Ui.dp(e, 12), Ui.dp(e, 6), Ui.dp(e, 12), Ui.dp(e, 6));
        row.addView(Ui.icon(e, R.drawable.ic_overlay, 22, sel ? Ui.ACCENT : Ui.TEXT2), Ui.lp(e, Ui.dp(e, 22), Ui.dp(e, 22), 0, 0, 12, 0));
        LinearLayout tx = new LinearLayout(e);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView nm = Ui.text(e, "Наложение " + n + (a.name != null ? " · " + e.shortName(a.name) : ""), 15, Ui.TEXT, sel);
        nm.setSingleLine();
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(nm);
        tx.addView(Ui.text(e, Ui.fmtHund(a.startUs) + " – " + Ui.fmtHund(a.startUs + a.durUs) + " · " + Ui.fmtClock(a.durUs), 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        if (sel) row.addView(Ui.icon(e, R.drawable.ic_check, 22, Ui.ACCENT));
        row.setOnClickListener(v -> e.selectOverlay(a));
        row.setContentDescription("Наложение " + n + (sel ? ", выбрано" : ""));
        return row;
    }

    private View addOverlayCard() {
        LinearLayout row = new LinearLayout(e);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(e, 48));
        row.setBackground(e.cardBg(false));
        row.setPadding(Ui.dp(e, 12), Ui.dp(e, 6), Ui.dp(e, 12), Ui.dp(e, 6));
        row.addView(Ui.icon(e, R.drawable.ic_add, 22, Ui.ACCENT), Ui.lp(e, Ui.dp(e, 22), Ui.dp(e, 22), 0, 0, 12, 0));
        row.addView(Ui.text(e, "Добавить наложение", 15, Ui.ACCENT, true), new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> e.pickOverlay());
        return row;
    }

    /** Хромакей: убрать однотонный фон наложения (зелёный, синий или свой цвет). */
    private void chroma(LinearLayout col, final AudioItem a) {
        col.addView(Ui.switchRow(e, "Убрать фон", "Однотонный зелёный или синий фон станет прозрачным", a.keyOn, on -> {
            Project.push();
            a.keyOn = on;
            e.updateUndoUi();
            refreshOverlayLook();
            e.showPanel("overlay");
        }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
        if (!a.keyOn) return;
        int sel = a.keyColor == KEY_COLORS[0] ? 0 : a.keyColor == KEY_COLORS[1] ? 1 : 2;
        e.exportTiles(col, "Цвет фона", new String[]{"Зелёный", "Синий", "Свой"}, null, sel, k -> {
            if (k < 2) {
                Project.push();
                a.keyColor = KEY_COLORS[k];
                e.updateUndoUi();
                refreshOverlayLook();
                e.showPanel("overlay");
            } else {
                Ui.pickColor(e, 0xFF000000 | a.keyColor, c -> {
                    Project.push();
                    a.keyColor = c & 0xFFFFFF;
                    e.updateUndoUi();
                    refreshOverlayLook();
                    e.showPanel("overlay");
                });
            }
        });
        if (picking == a) {
            col.addView(Ui.text(e, "Ведите пальцем по фону в окошке и отпустите на цвете, который нужно убрать.", 13, Ui.TEXT, false), Ui.lp(e, -2, -2, 0, 10, 0, 0));
            col.addView(Ui.actionChip(e, R.drawable.ic_close, "Не выбирать", false, v -> {
                stopPick();
                e.showPanel("overlay");
            }), Ui.lp(e, -2, -2, 0, 8, 0, 0));
        } else {
            LinearLayout row = new LinearLayout(e);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(Ui.actionChip(e, R.drawable.ic_style, "Выбрать цвет на видео", false, v -> startPick(a)));
            View dot = new View(e);
            dot.setBackground(Ui.round(e, 0xFF000000 | a.keyColor, 14));
            dot.setContentDescription("Убираемый цвет");
            row.addView(dot, Ui.lp(e, Ui.dp(e, 28), Ui.dp(e, 28), 10, 0, 0, 0));
            col.addView(row, Ui.lp(e, -1, -2, 0, 10, 0, 0));
        }
        col.addView(e.projectSlider("Порог", 0, 100, "", () -> a.keySim, v -> {
            a.keySim = v;
            refreshOverlayLook();
        }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
        col.addView(e.projectSlider("Мягкость края фона", 0, 100, "", () -> a.keySmooth, v -> {
            a.keySmooth = v;
            refreshOverlayLook();
        }), Ui.lp(e, -1, -2, 0, 2, 0, 0));
        col.addView(e.projectSlider("Убрать отсвет с краёв", 0, 100, "%", () -> a.keySpill, v -> {
            a.keySpill = v;
            refreshOverlayLook();
        }), Ui.lp(e, -1, -2, 0, 2, 0, 0));
        col.addView(Ui.text(e, "Больше порог — убирается больше оттенков фона. Если пропадают края лица или одежды, уменьшите порог.", 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
    }

    /** Окошко, на котором сейчас выбирают цвет фона. */
    private volatile AudioItem picking;

    void stopPick() {
        if (picking == null) return;
        picking = null;
        e.stage.pick.show(null);
    }

    private void startPick(final AudioItem a) {
        final Sticker st = e.overlaySticker(a);
        if (st == null) return;
        e.player.pause();
        e.updatePlayUi();
        if (e.posUs < st.startUs || e.posUs >= st.endUs) e.setPos(Math.min(st.startUs + 50_000, Math.max(st.startUs, st.endUs - 10_000)), false);   // до окошка надо дотянуться
        picking = a;
        e.stage.pick.show(new ColorPickView.Host() {
            @Override public boolean place(MaskEdit m) { return e.stage.ov.windowPlace(StickerStore.overlayKey(a.id, 0), m); }
            @Override public void onPicked(int rgb) {
                stopPick();
                if (!Project.audios.contains(a)) return;
                if (a.keyColor != rgb) {
                    Project.push();
                    a.keyColor = rgb;
                    e.updateUndoUi();
                    refreshOverlayLook();
                }
                e.showPanel("overlay");
            }
        });
        final Object ticket = pickTicket = new Object();
        final AudioItem copy = a.copy();
        final int shape = StickerStore.overlayShape(st.key);
        final long local = e.posUs - st.startUs;
        e.pool.submit(() -> {
            if (pickTicket != ticket || picking != a) return;   // выбор уже закрыли
            Bitmap b = null;
            try { b = OverlayFrames.plain(e, copy, shape, local); } catch (Exception ignored) { }
            final Bitmap f = b;
            final int[] px = f == null ? null : new int[f.getWidth() * f.getHeight()];
            if (f != null) f.getPixels(px, 0, f.getWidth(), 0, 0, f.getWidth(), f.getHeight());
            e.ui.post(() -> {
                if (e.isDestroyed() || pickTicket != ticket || picking != a) return;
                if (f != null) {
                    e.stage.pick.frame(f, px);
                    return;
                }
                stopPick();
                Toast.makeText(e, "Не удалось прочитать кадр", Toast.LENGTH_SHORT).show();
                e.showPanel("overlay");
            });
        });
        e.showPanel("overlay");
    }

    private volatile Object pickTicket;

    /** Разрезает окошко на две части в месте линии: у каждой своя обрезка, фильтр, кадр и движение. */
    private void splitOverlay(AudioItem a) {
        final long off = e.posUs - a.startUs;
        final Sticker st = e.overlaySticker(a);
        if (st == null || off < 300000L || off > a.durUs - 300000L) {
            Toast.makeText(e, "Поставьте линию внутри окошка, не у самого края", Toast.LENGTH_SHORT).show();
            return;
        }
        Project.push();
        AudioItem b = a.copy();
        b.id = AudioItem.nextId();
        b.pcm = null;
        b.startUs = a.startUs + off;
        b.inUs = a.inUs + Math.round(off * (double) a.speed);
        b.durUs = a.durUs - off;
        b.thumb = null;
        b.thumbIn = -1;
        a.durUs = off;
        a.pcm = null;
        Sticker sb = st.copy();
        sb.key = StickerStore.overlayKey(b.id, StickerStore.overlayShape(st.key));
        if (!sb.keys.isEmpty()) {
            sb.applyEval(off);
            java.util.Iterator<Sticker.Key> it = sb.keys.iterator();
            while (it.hasNext()) {
                Sticker.Key k = it.next();
                k.t -= off;
                if (k.t < 0) it.remove();
            }
            sb.setKey(0);
        }
        Project.audios.add(Project.audios.indexOf(a) + 1, b);
        Project.stickers.add(Project.stickers.indexOf(st) + 1, sb);
        Project.syncOverlays();
        e.selAudio = b;
        e.selSticker = sb;
        e.player.refreshAudio();
        e.timeline.setSelection(e.selAudio, e.selSticker);
        e.onClipsChanged();
        e.updateUndoUi();
        e.showPanel("overlay");
        e.updateStageStickers();
    }

    private void deleteOverlay(AudioItem a) {
        Project.push();
        Sticker st = e.overlaySticker(a);
        if (st != null) Project.stickers.remove(st);
        Project.audios.remove(a);
        e.selAudio = null;
        e.selSticker = null;
        e.player.refreshAudio();
        e.timeline.setSelection(null, null);
        e.onClipsChanged();
        e.updateUndoUi();
        e.showPanel("overlay");
        e.updateStageStickers();
    }

    private void duplicateOverlay(AudioItem a) {
        Sticker st = e.overlaySticker(a);
        if (st == null) return;
        e.player.pause();
        Project.push();
        AudioItem n = Duplicates.window(a, e.total());
        Sticker ns = Duplicates.windowSticker(st, n);
        Project.audios.add(n);
        Project.stickers.add(ns);
        e.selAudio = n;
        e.selSticker = ns;
        e.onClipsChanged();
        e.showPanel("overlay");
    }

    /** Скорость окошка: 8× и 10× только у частей, звук окошка играет обычный плеер. */
    private void showSpeedSheet(final AudioItem o) {
        final float[] v = java.util.Arrays.copyOf(SpeedPanel.SPEEDS, 8);
        String[] n = new String[v.length], sb = new String[v.length];
        int[] ic = new int[v.length];
        java.util.Arrays.fill(ic, R.drawable.ic_speed);
        int sel = -1;
        for (int i = 0; i < v.length; i++) {
            n[i] = SpeedPanel.name(v[i]);
            sb[i] = v[i] < 1 ? "Замедление" : v[i] > 1 ? "Ускорение" : "Обычная";
            if (Math.abs(o.speed - v[i]) < 0.01f) sel = i;
        }
        Ui.sheet(e, "Скорость", ic, n, sb, null, sel, k -> setOverlaySpeed(o, v[k]));
    }

    private void setOverlaySpeed(AudioItem a, float sp) {
        Project.push();
        long span = a.srcSpanUs();
        a.speed = sp;
        a.durUs = Math.max(125000L, Math.round(span / (double) sp));
        a.pcm = null;
        Project.syncOverlays();
        e.player.refreshAudio();
        e.timeline.refreshLanes();
        e.updateUndoUi();
        e.updateStageStickers();
        e.showPanel("overlay");
    }

    private void showOverlayCrop(final AudioItem a) {
        e.player.pause();
        e.updatePlayUi();
        final Dialog dlg = Ui.fullDialog(e);
        Ui.hookReopen(dlg);
        LinearLayout root = new LinearLayout(e);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout top = new LinearLayout(e);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(e, 4), Ui.dp(e, 4), Ui.dp(e, 14), Ui.dp(e, 4));
        top.addView(Ui.iconButton(e, R.drawable.ic_close, Ui.TEXT, v -> dlg.dismiss()));
        top.addView(Ui.text(e, "Кадр окошка", 18, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(e, 56)));
        final CropView cv = new CropView(e);
        cv.setFrameAspect(16f / 9f);
        cv.setCrop(a.cropL, a.cropT, a.cropR, a.cropB);
        root.addView(cv, new LinearLayout.LayoutParams(-1, 0, 1));
        final float[] asp = {16f / 9f};
        e.pool.submit(() -> {
            try {
                final Bitmap bm = FrameGrab.one(e, a.uri, a.inUs, 1280);
                if (bm != null) {
                    asp[0] = bm.getWidth() / (float) bm.getHeight();
                    e.ui.post(() -> {
                        cv.setFrameAspect(asp[0]);
                        cv.setCrop(a.cropL, a.cropT, a.cropR, a.cropB);
                        cv.setFrame(bm);
                    });
                }
            } catch (Throwable ignored) {
            }
        });
        LinearLayout bottom = new LinearLayout(e);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(Ui.dp(e, 14), Ui.dp(e, 10), Ui.dp(e, 14), Ui.dp(e, 14));
        bottom.addView(Ui.text(e, "Тяните углы и стороны рамки. Пропорции можно зафиксировать:", 12, Ui.TEXT2, false));
        LinearLayout pr = new LinearLayout(e);
        String[] names = {"Свободно", "9:16", "1:1", "4:5", "16:9", "Сброс"};
        final float[] vals = {0f, 9f / 16f, 1f, 4f / 5f, 16f / 9f, -1f};
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            pr.addView(Ui.chip(e, names[i], false, v -> {
                if (vals[k] < 0) cv.reset();
                else cv.setLock(vals[k]);
            }), Ui.lp(e, -2, -2, 0, 0, 6, 0));
        }
        bottom.addView(Ui.hscroll(e, pr), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        bottom.addView(Ui.primaryButton(e, "Готово", v -> {
            float[] q = cv.getCrop();
            Project.push();
            a.cropL = q[0]; a.cropT = q[1]; a.cropR = q[2]; a.cropB = q[3];
            dlg.dismiss();
            e.updateUndoUi();
            e.updateStageStickers();
            e.showPanel("overlay");
        }), Ui.lp(e, -1, Ui.dp(e, 46), 0, 12, 0, 0));
        root.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(root);
        dlg.show();
    }

    /** newIn / newOut в микросекундах от начала исходного файла; -1 — не менять. */
    private void trimOverlay(AudioItem a, long newIn, long newOut) {
        long in = newIn >= 0 ? newIn : a.inUs;
        long out = newOut >= 0 ? newOut : a.inUs + a.srcSpanUs();
        final long MIN = 500000L;
        if (newIn >= 0 && in > out - MIN) out = Math.min(a.srcDurUs, in + MIN);
        if (newOut >= 0 && out < in + MIN) in = Math.max(0, out - MIN);
        a.inUs = in;
        a.durUs = Math.max(MIN / 4, Math.round((out - in) / (double) a.speed));
        e.timeLabel.setText(Ui.fmtHund(newIn >= 0 ? a.startUs : a.startUs + a.durUs) + " / " + Ui.fmtClock(e.total()));
        a.pcm = null;   // звук нарезается заново при экспорте
        Project.syncOverlays();
        e.player.refreshAudio();
        e.timeline.refreshLanes();
        e.updateStageStickers();
    }

    /** Обработка видео-окошка: обрезка, фильтр и его сила. */
    private void trim(LinearLayout col, final AudioItem a) {
        if (a.srcDurUs <= 0) return;
        col.addView(Ui.text(e, "Края удобно тянуть и прямо на дорожке таймлайна.", 12, Ui.TEXT2, false));
        final int src = (int) (a.srcDurUs / 10000L);   // в сотых долях секунды
        edge(col, "Начало", 0, Math.max(1, src - 1), () -> (int) (a.inUs / 10000L), v -> trimOverlay(a, v * 10000L, -1));
        edge(col, "Конец", 1, Math.max(2, src), () -> (int) ((a.inUs + a.srcSpanUs()) / 10000L), v -> trimOverlay(a, -1, v * 10000L));
    }

    private void edge(LinearLayout col, String title, int min, final int max, final java.util.function.IntSupplier get, final Ui.IntCb set) {
        col.addView(Ui.sliderFmt(e, title, min, max, Math.min(max, get.getAsInt()), v -> String.format(java.util.Locale.ROOT, "%.2f с", v / 100f).replace('.', ','),
                Project::beginGesture, () -> {
                    e.endSettingsGesture();
                    e.showPanel("overlay");
                }, v -> {
                    if (v == get.getAsInt()) return;
                    Project.gestureStep();
                    set.on(v);
                    e.updateUndoUi();
                    e.scheduleAutosave();
                }), Ui.lp(e, -1, -2, 0, 2, 0, 0));
    }

    private void refreshOverlayLook() {
        e.updateStageStickers();
        if (e.stage != null) e.stage.ov.invalidate();
        e.scheduleAutosave();
    }
}
