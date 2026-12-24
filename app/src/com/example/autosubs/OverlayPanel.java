package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

import static com.example.autosubs.Actions.Act;

/** Вкладка «Наложение»: видео-окошки поверх основного. */
final class OverlayPanel extends SectionPanel {
    private static final int[] KEY_COLORS = {ChromaTool.GREEN, ChromaTool.BLUE};

    OverlayPanel(EditorActivity e) { super(e, "overlay"); }

    @Override boolean can(Act a) { return sel() != null && e.overlaySticker(sel()) != null; }

    @Override Runnable without() {
        final AudioItem a = sel();
        if (a == null || section() == null) return null;
        switch (section()) {
            case FILTERS: {
                final int f = a.filter;
                a.filter = 0;
                return f == 0 ? null : () -> a.filter = f;
            }
            case ADJUST: {
                if (!a.hasAdj()) return null;
                final int[] was = a.adj;
                a.adj = new int[was.length];
                return () -> a.adj = was;
            }
            case CHROMA:
                if (!a.keyOn) return null;
                a.keyOn = false;
                return () -> a.keyOn = true;
            default: return null;
        }
    }

    private AudioItem sel() { return e.selAudio != null && e.selAudio.video && Project.audios.contains(e.selAudio) ? e.selAudio : null; }

    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        final List<AudioItem> ovs = new ArrayList<>();
        for (AudioItem x : Project.audios) if (x.video) ovs.add(x);
        if (ovs.isEmpty()) {
            col.addView(Ui.text(e, "Добавьте второе видео в маленьком окошке поверх основного: реакция, лицо в углу, вставка. Его можно двигать, менять форму и размер, обрезать, разрезать, ускорять и накладывать фильтры.", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 10));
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
        if (section() != null) {
            switch (section()) {
                case VOLUME: volume(col, a); break;
                case CHROMA: chroma(col, a); break;
                case FILTERS: e.lookPanel.windowFilters(col, a); break;
                case ADJUST: e.lookPanel.windowAdjust(col, a); break;
                case TRIM: trim(col, a); break;
                case MOTION: e.stickerPanel.motion(col, st); break;
                case LOOK: look(col, a, st); break;
                default:
            }
            return col;
        }
        if (st != null) {
            col.addView(Ui.text(e, "Наложение " + (ovs.indexOf(a) + 1) + " из " + ovs.size() + " · с " + Ui.fmtHund(a.startUs) + " до " + Ui.fmtHund(a.startUs + a.durUs), Kit.SMALL, Ui.TEXT2, false));
            col.addView(ActionBar.build(e, Actions.Kind.WINDOW, this), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        }
        col.addView(Kit.section(e, "Наложения"));
        for (int i = 0; i < ovs.size(); i++) {
            final AudioItem o = ovs.get(i);
            col.addView(overlayCard(o, i + 1, o == a), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        }
        col.addView(addOverlayCard(), Ui.lp(e, -1, -2, 0, 6, 0, 4));
        return col;
    }

    private void look(LinearLayout col, final AudioItem a, final Sticker st) {
        col.addView(Kit.choice(e, null, new String[]{"Прямоуг.", "Скруглённое", "Круг"}, StickerStore.overlayShape(st.key), k -> {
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
            default: throw new IllegalArgumentException(a.name());
        }
    }

    /** Карточка наложения: значок, название, место на таймлайне, галочка у выбранного. */
    private View overlayCard(final AudioItem a, int n, boolean sel) {
        Kit.Row row = Kit.row(e, R.drawable.ic_overlay, "Наложение " + n + (a.name != null ? " · " + e.shortName(a.name) : ""),
                Ui.fmtHund(a.startUs) + " – " + Ui.fmtHund(a.startUs + a.durUs) + " · " + Ui.fmtClock(a.durUs), sel).single().tap(v -> e.selectOverlay(a));
        if (sel) row.end(Kit.tick(e));
        row.setContentDescription("Наложение " + n + (sel ? ", выбрано" : ""));
        return row;
    }

    private View addOverlayCard() { return Kit.secondary(e, R.drawable.ic_add, "Добавить наложение", v -> e.pickOverlay()); }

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
        Kit.choice(col, "Цвет фона", new String[]{"Зелёный", "Синий", "Свой"}, null, sel, null, k -> {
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
        LinearLayout row = new LinearLayout(e);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(Kit.secondary(e, R.drawable.ic_style, "Взять цвет с видео", v -> e.focus.start(new ChromaTool(e, a))));
        row.addView(Kit.dot(e, 0xFF000000 | a.keyColor, "Убираемый цвет"), Ui.lp(e, Ui.dp(e, 28), Ui.dp(e, 28), 10, 0, 0, 0));
        col.addView(row, Ui.lp(e, -1, -2, 0, 10, 0, 0));
        col.addView(e.projectSlider("Порог", 0, 100, "", () -> a.keySim, v -> {
            a.keySim = v;
            refreshOverlayLook();
        }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
        col.addView(e.projectSlider("Мягкость края", 0, 100, "", () -> a.keySmooth, v -> {
            a.keySmooth = v;
            refreshOverlayLook();
        }), Ui.lp(e, -1, -2, 0, 2, 0, 0));
        col.addView(e.projectSlider("Убрать оттенок", 0, 100, "%", () -> a.keySpill, v -> {
            a.keySpill = v;
            refreshOverlayLook();
        }), Ui.lp(e, -1, -2, 0, 2, 0, 0));
        col.addView(Ui.text(e, "Больше порог — убирается больше оттенков фона. Если пропадают края лица или одежды, уменьшите порог.", Kit.CAPTION, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
    }

    /** Разрезает окошко на две части в месте линии: у каждой своя обрезка, фильтр, кадр и движение. */
    private void splitOverlay(AudioItem a) {
        final long off = e.posUs - a.startUs;
        final Sticker st = e.overlaySticker(a);
        if (st == null || off < 300000L || off > a.durUs - 300000L) {
            Message.show(e, "Поставьте линию внутри окошка, не у самого края");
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
        String[] n = new String[v.length];
        for (int i = 0; i < v.length; i++) n[i] = SpeedPanel.name(v[i]);
        e.small.choose("Скорость", n, null, () -> {
            for (int i = 0; i < v.length; i++) if (Math.abs(o.speed - v[i]) < 0.01f) return i;
            return -1;
        }, k -> setOverlaySpeed(o, v[k]));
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
        float aspect = a.thumb == null ? 16 / 9f : a.thumb.getWidth() / (float) a.thumb.getHeight();
        e.focus.start(new CropTool(e, new float[]{a.cropL, a.cropT, a.cropR, a.cropB}, aspect, null, () -> FrameGrab.one(e, a.uri, a.inUs, 1280), null, (l, t, r, b) -> {
            a.cropL = l; a.cropT = t; a.cropR = r; a.cropB = b;
        }));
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
        e.controls.at(newIn >= 0 ? a.startUs : a.startUs + a.durUs, e.total());
        a.pcm = null;   // звук нарезается заново при экспорте
        Project.syncOverlays();
        e.player.refreshAudio();
        e.timeline.refreshLanes();
        e.updateStageStickers();
    }

    /** Обработка видео-окошка: обрезка, фильтр и его сила. */
    private void trim(LinearLayout col, final AudioItem a) {
        if (a.srcDurUs <= 0) return;
        col.addView(Ui.text(e, "Края удобно тянуть и прямо на дорожке таймлайна.", Kit.SMALL, Ui.TEXT2, false));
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
