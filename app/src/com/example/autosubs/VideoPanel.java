package com.example.autosubs;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;

import static com.example.autosubs.Actions.Act;

/** Вкладка «Видео»: действия с частью под линией — видео или фото. */
final class VideoPanel implements ActionBar.Host {
    private final EditorActivity e;
    private static final float[] SPEEDS = {0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f};
    /** Раскрытые разделы под панелью. */
    private boolean volumeOpen, photoOpen = true;

    VideoPanel(EditorActivity e) { this.e = e; }

    static String spd(float v) {
        return (Math.abs(v - Math.round(v)) < 0.01f ? String.valueOf(Math.round(v)) : String.valueOf(v).replace('.', ',')) + "×";
    }

    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        int idx = e.clipIndexAtPos();
        if (idx < 0) {
            col.addView(Ui.text(e, "Пока нет видео.", 14, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 8));
            col.addView(Ui.actionChip(e, R.drawable.ic_add, "Выбрать из галереи", false, v -> e.pickVideo()));
            return col;
        }
        final Clip c = Project.clips.get(idx);
        String info = (c.photo ? "Фото, часть " : "Часть ") + (idx + 1) + " из " + Project.clips.size() + " · " + (c.photo ? Ui.fmtHund(c.durationUs) : Ui.fmtClock(c.durationUs))
                + " · " + c.effW() + "×" + c.effH() + (c.hasCrop() ? " (кадр обрезан)" : "") + (c.hasAudio && !c.photo ? "" : " · без звука");
        col.addView(Ui.text(e, info, 13, Ui.TEXT2, false));
        col.addView(ActionBar.build(e, c.photo ? Actions.Kind.PHOTO : Actions.Kind.VIDEO, this), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        if (c.photo && photoOpen) photo(col, c);
        if (!c.photo && c.hasAudio && volumeOpen) {
            col.addView(e.projectSlider("Громкость части " + (idx + 1), 0, 100, "%", () -> c.volPct, v -> {
                c.volPct = v;
                e.player.refreshVolume();
            }), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        }
        col.addView(Ui.actionChip(e, R.drawable.ic_add, "Добавить видео или фото", false, v -> e.pickVideo()), Ui.lp(e, -1, -2, 0, 10, 0, 0));
        e.hint("hintSplit", "Края выделенной части на таймлайне можно тянуть пальцем — так обрезаются начало и конец.");
        return col;
    }

    @Override public String label(Act a) {
        Clip c = e.clipAt(e.posUs);
        if (c == null) return a.label;
        switch (a) {
            case SPEED: return Math.abs(c.speed - 1f) < 0.005f ? a.label : a.label + " " + spd(Math.round(c.speed * 100) / 100f);
            case VOLUME: return c.volPct == 100 ? a.label : a.label + " " + c.volPct + "%";
            case TRANSITION: return e.clipIndexAtPos() == 0 ? "Появление" : a.label;
            default: return a.label;
        }
    }

    @Override public boolean enabled(Act a) {
        Clip c = e.clipAt(e.posUs);
        int i = e.clipIndexAtPos();
        switch (a) {
            case VOLUME: return c != null && c.hasAudio;
            case LEFT: return i > 0;
            case RIGHT: return i < Project.clips.size() - 1;
            default: return true;
        }
    }

    @Override public boolean active(Act a) {
        Clip c = e.clipAt(e.posUs);
        if (c == null) return false;
        switch (a) {
            case VOLUME: return volumeOpen;
            case PHOTO: return photoOpen;
            case FRAME: return c.hasCrop();
            case FILTERS: return c.filter != 0;
            case ADJUST: return c.hasAdj();
            case MASK: return c.mask.on();
            case TRANSITION: return c.trans != 0;
            default: return false;
        }
    }

    @Override public void run(Act a) {
        final int idx = e.clipIndexAtPos();
        if (idx < 0) return;
        final Clip c = Project.clips.get(idx);
        switch (a) {
            case SPLIT: splitClip(); break;
            case SPEED: showSpeedSheet(c.speed, this::showRampSheet, this::setSpeed); break;
            case VOLUME: volumeOpen = !volumeOpen; e.showPanel("video"); break;
            case PHOTO: photoOpen = !photoOpen; e.showPanel("video"); break;
            case FRAME: showCrop(); break;
            case FILTERS: e.lookPanel.open(false); break;
            case ADJUST: e.lookPanel.open(true); break;
            case MASK: e.maskPanel.open(null); break;
            case COPY: duplicateClip(); break;
            case DELETE: deleteClipAtPos(); break;
            case PAUSES: e.speech.pauses(); break;
            case FILLERS: e.speech.fillers(); break;
            case TRANSCRIPT: e.speech.transcript(); break;
            case CHECK: e.speech.check(); break;
            case LEFT: moveClip(-1); break;
            case RIGHT: moveClip(1); break;
            case FREEZE: freezeFrame(); break;
            case TRANSITION: showTransitions(c, idx); break;
            default: throw new IllegalArgumentException(a.name());
        }
    }

    /** Настройки фото: длина, вписывание и движение. */
    private void photo(LinearLayout col, final Clip c) {
        // шаг ползунков — десятая доля секунды; одно движение — один шаг отмены
        final List<Cue> cues = new ArrayList<>();   // укоротили и вернули обратно — субтитры на месте
        for (Cue q : c.cues) cues.add(q.copy());
        col.addView(secondsSlider("Длительность", PhotoMotion.MAX_US, () -> c.durationUs, us -> {
            c.cues = new ArrayList<>();
            for (Cue q : cues) c.cues.add(q.copy());
            c.trimTo(c.srcStartUs, us);
            e.posUs = Math.min(e.posUs, e.offsetOf(c) + us - 1000);   // линия остаётся на этом фото
            photoChanged();
        }), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        e.exportTiles(col, "Вписать", new String[]{"Заполнить кадр", "Фото целиком"}, null, c.photoFill ? 0 : 1, k -> editPhoto(c.photoFill != (k == 0), () -> c.photoFill = k == 0));
        e.exportTiles(col, "Движение", PhotoMotion.NAMES, null, c.photoMotion, k -> editPhoto(c.photoMotion != k, () -> c.photoMotion = k));
        if (c.photoMotion != PhotoMotion.NONE && c.durationUs > PhotoMotion.MIN_US)
            col.addView(secondsSlider("Длина движения", c.durationUs, () -> Math.min(c.durationUs, PhotoMotion.lengthUs(c)), us -> {
                PhotoMotion.setLength(c, us);
                photoChanged();
            }), Ui.lp(e, -1, -2, 0, 8, 0, 0));
    }

    /** Постоянная скорость; ramp — ещё и «Плавная скорость» последним пунктом (только у частей видео). */
    void showSpeedSheet(float cur, final Runnable ramp, final java.util.function.Consumer<Float> cb) {
        int m = SPEEDS.length, all = m + (ramp == null ? 0 : 1);
        String[] n = new String[all], sb = new String[all];
        int[] ic = new int[all];
        int sel = -1;
        java.util.Arrays.fill(ic, R.drawable.ic_speed);
        if (ramp != null) {
            n[m] = "Плавная скорость";
            sb[m] = "Разгон, торможение, замедление";
        }
        for (int i = 0; i < m; i++) {
            n[i] = spd(SPEEDS[i]);
            sb[i] = SPEEDS[i] < 1 ? "Замедление" : SPEEDS[i] > 1 ? "Ускорение" : "Обычная";
            if (Math.abs(cur - SPEEDS[i]) < 0.01f) sel = i;
        }
        Ui.sheet(e, "Скорость", ic, n, sb, null, sel, k -> {
            if (k == m) ramp.run(); else cb.accept(SPEEDS[k]);
        });
    }

    private void showTransitions(final Clip cl, final int idx) {
        int[] ti = new int[Trans.NAMES.length];
        java.util.Arrays.fill(ti, R.drawable.ic_video);
        Ui.sheet(e, idx == 0 ? "Появление" : "Переход перед частью", ti, Trans.NAMES, null, null, cl.trans, k -> {
            setTransition(k);
            if (k > 0) {
                int[] li = new int[Trans.LENGTHS.length];
                java.util.Arrays.fill(li, R.drawable.ic_speed);
                int cur = -1;
                for (int q = 0; q < Trans.LENGTHS.length; q++) if (cl.transUs == Trans.LENGTHS[q]) cur = q;
                Ui.sheet(e, "Длительность", li, Trans.LENGTH_NAMES, null, null, cur, q -> {
                    Project.push();
                    cl.transUs = Trans.LENGTHS[q];
                    e.updateUndoUi();
                    e.updateStageTrans();
                    e.showPanel("video");
                });
            }
        });
    }

    private void setTransition(int mode) {
        Clip c = e.clipAt(e.posUs);
        if (c == null) return;
        Project.push();
        c.trans = mode;
        e.updateUndoUi();
        e.updateStageTrans();
        e.showPanel("video");
    }

    private void showRampSheet() {
        int[] ic = new int[SpeedRamp.NAMES.length];
        java.util.Arrays.fill(ic, R.drawable.ic_speed);
        Ui.sheet(e, "Плавная скорость", ic, SpeedRamp.NAMES, SpeedRamp.SUBS, null, -1, this::applyRamp);
    }

    /** Кривая скорости: часть под линией делится на куски с плавно меняющейся скоростью. */
    private void applyRamp(int preset) {
        Clip c = e.clipAt(e.posUs);
        if (c == null || c.photo) return;
        if (c.durationUs < SpeedRamp.MIN_CLIP_US) {
            Toast.makeText(e, "Часть слишком короткая для плавной скорости (нужно от 1,2 с)", Toast.LENGTH_LONG).show();
            return;
        }
        e.player.pause();
        Project.push();
        float[] sp = SpeedRamp.plan(preset, c.speed, c.durationUs);
        int at = Project.clips.indexOf(c);
        long piece = Math.round(c.srcSpanUs() / (double) sp.length);
        List<Clip> parts = new ArrayList<>();
        Clip cur = c;
        for (int k = 0; k < sp.length - 1; k++) {
            Clip tail = cur.splitAt(Math.round(piece / (double) cur.speed));
            parts.add(cur);
            cur = tail;
        }
        parts.add(cur);
        for (int k = 1; k < parts.size(); k++) Project.clips.add(at + k, parts.get(k));
        for (int k = 0; k < parts.size(); k++) if (Math.abs(parts.get(k).speed - sp[k]) > 0.001f) parts.get(k).changeSpeed(sp[k]);
        e.posUs = e.offsetOf(parts.get(0));
        e.onClipsChanged();
        e.showPanel("video");
        Toast.makeText(e, SpeedRamp.NAMES[preset] + ": часть разделена на " + parts.size() + " кусков с плавной скоростью", Toast.LENGTH_LONG).show();
    }

    private View secondsSlider(String title, long maxUs, final java.util.function.LongSupplier get, final java.util.function.LongConsumer set) {
        int max = (int) Math.max(6, maxUs / 100_000L);
        return Ui.sliderFmt(e, title, (int) (PhotoMotion.MIN_US / 100_000L), max, (int) Math.round(get.getAsLong() / 1e5),
                v -> String.format(Locale.ROOT, "%.1f с", v / 10f).replace('.', ','), Project::beginGesture, () -> {
                    e.endSettingsGesture();
                    e.onClipsChanged();
                }, v -> {
                    long us = Math.min(maxUs, v * 100_000L);
                    if (us == get.getAsLong()) return;
                    Project.gestureStep();
                    set.accept(us);
                    e.updateUndoUi();
                    e.scheduleAutosave();
                });
    }

    /** Пока ползунок тянут, панель не пересобирается: обновляем только кадр и таймлайн. */
    private void photoChanged() {
        e.timeline.invalidate();
        e.setPos(e.posUs, true);
        e.timeLabel.setText(Ui.fmtHund(e.posUs) + " / " + Ui.fmtClock(e.total()));
    }

    private void editPhoto(boolean changed, Runnable edit) {
        if (!changed) return;
        Project.push();
        edit.run();
        e.updateUndoUi();
        photoChanged();
        e.showPanel("video");
    }

    /** Неподвижный кадр на 2 секунды из места под линией. */
    private void freezeFrame() {
        final Clip c = e.clipAt(e.posUs);
        if (c == null || c.photo || e.busyElsewhere()) return;
        e.player.pause();
        e.updatePlayUi();
        final long local = e.posUs - e.offsetOf(c), src = FreezeFrame.sourceUs(c, local);
        e.showProgress("Стоп-кадр");
        final Cancel cn = e.cancel;
        e.pool.submit(() -> {
            File f = null;
            try {
                e.progress("Снимаю кадр", -1f);
                Bitmap b = FrameShot.take(e, c, src, cn);
                f = PhotoStore.saveStill(e, b);
                final Clip still = FreezeFrame.still(Uri.fromFile(f), b.getWidth(), b.getHeight(), c);
                b.recycle();
                still.thumb = PhotoStore.decode(f, 200, new int[2]);
                cn.check();
                final File made = f;
                e.hideProgress();
                e.ui.post(() -> {
                    if (e.isDestroyed() || !Project.clips.contains(c)) {
                        made.delete();
                        return;
                    }
                    Project.push();
                    FreezeFrame.insert(Project.clips, c, local, still);
                    e.posUs = e.offsetOf(still) + 1000;
                    e.onClipsChanged();
                    Toast.makeText(e, "Стоп-кадр добавлен: 2 секунды", Toast.LENGTH_SHORT).show();
                });
            } catch (Throwable t) {
                if (f != null) f.delete();
                e.fail(t instanceof CancellationException ? t : new Exception("Не удалось снять кадр: " + t.getMessage(), t));
            }
        });
    }

    private void splitClip() {
        Clip c = e.clipAt(e.posUs);
        if (c == null) return;
        long local = e.posUs - e.offsetOf(c);
        if (local < 300000 || c.durationUs - local < 300000) {
            Toast.makeText(e, "Поставьте линию внутрь части — не у самого края", Toast.LENGTH_SHORT).show();
            return;
        }
        e.player.pause();
        Project.push();
        Clip tail = c.splitAt(local);
        Project.clips.add(Project.clips.indexOf(c) + 1, tail);
        e.onClipsChanged();
        Toast.makeText(e, "Разрезано на две части", Toast.LENGTH_SHORT).show();
    }

    /** Копия части под линией сразу после неё. */
    private void duplicateClip() {
        Clip c = e.clipAt(e.posUs);
        if (c == null) return;
        e.player.pause();
        Project.push();
        Clip n = c.duplicate();
        Project.clips.add(Project.clips.indexOf(c) + 1, n);
        e.posUs = e.offsetOf(n) + 1000;
        e.onClipsChanged();
        Toast.makeText(e, "Копия добавлена следом", Toast.LENGTH_SHORT).show();
    }

    private void deleteClipAtPos() {
        int i = e.clipIndexAtPos();
        if (i < 0) return;
        Clip c = Project.clips.get(i);
        long off = e.offsetOf(c);
        e.player.pause();
        Project.push();
        Project.clips.remove(i);
        e.posUs = Math.min(off, Math.max(0, e.total() - 1));
        e.onClipsChanged();
    }

    private void moveClip(int d) {
        int i = e.clipIndexAtPos(), j = i + d;
        if (i < 0 || j < 0 || j >= Project.clips.size()) return;
        e.player.pause();
        Project.push();
        Clip t = Project.clips.get(i);
        Project.clips.set(i, Project.clips.get(j));
        Project.clips.set(j, t);
        e.posUs = e.offsetOf(t) + Math.min(t.durationUs - 1, Math.max(0, 1000));
        e.onClipsChanged();
    }

    private void showCrop() {
        final Clip c = e.clipAt(e.posUs);
        if (c == null) return;
        e.player.pause();
        e.updatePlayUi();
        final long srcTime = FreezeFrame.sourceUs(c, e.posUs - e.offsetOf(c));
        final Dialog dlg = Ui.fullDialog(e);
        Ui.hookReopen(dlg);
        LinearLayout root = new LinearLayout(e);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout top = new LinearLayout(e);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(e, 4), Ui.dp(e, 4), Ui.dp(e, 14), Ui.dp(e, 4));
        top.addView(Ui.iconButton(e, R.drawable.ic_close, Ui.TEXT, v -> dlg.dismiss()));
        top.addView(Ui.text(e, "Кадр", 18, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(e, 56)));
        final CropView cv = new CropView(e);
        cv.setFrameAspect(c.dispW() / (float) c.dispH());
        cv.setCrop(c.cropL, c.cropT, c.cropR, c.cropB);
        if (c.thumb != null) cv.setFrame(c.thumb);
        root.addView(cv, new LinearLayout.LayoutParams(-1, 0, 1));
        e.pool.submit(() -> {   // кадр побольше для точной обрезки
            Bitmap got = null;
            if (c.photo) try { got = PhotoStore.decode(PhotoStore.file(c.uri), 1280, new int[2]); } catch (Exception ignored) { }
            else got = FrameGrab.one(e, c.uri, srcTime, 1280);
            final Bitmap bm = got;
            if (bm != null) e.ui.post(() -> cv.setFrame(bm));
        });
        LinearLayout bottom = new LinearLayout(e);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(Ui.dp(e, 14), Ui.dp(e, 10), Ui.dp(e, 14), Ui.dp(e, 14));
        bottom.addView(Ui.text(e, "Тяните углы и стороны рамки, двигайте её целиком. Пропорции можно зафиксировать:", 12, Ui.TEXT2, false));
        LinearLayout pr = new LinearLayout(e);
        String[] names = {"Свободно", "Как есть", "9:16", "1:1", "4:5", "16:9", "Сброс"};
        final float[] vals = {0f, c.dispW() / (float) c.dispH(), 9f / 16f, 1f, 4f / 5f, 16f / 9f, -1f};
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            pr.addView(Ui.chip(e, names[i], false, v -> {
                if (vals[k] < 0) cv.reset();
                else if (vals[k] == 0f) cv.setLock(0f);
                else cv.setLock(vals[k]);
            }), Ui.lp(e, -2, -2, 0, 0, 6, 0));
        }
        bottom.addView(Ui.hscroll(e, pr), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        int same = 0;
        for (Clip o : Project.clips) if (o != c && o.uri.equals(c.uri)) same++;
        final boolean[] all = {same > 0};
        final TextView allChip = Ui.chip(e, c.photo ? "Для всех частей этого фото" : "Для всех частей этого видео", all[0], null);
        allChip.setOnClickListener(v -> {
            all[0] = !all[0];
            allChip.setBackground(Ui.round(e, all[0] ? Ui.ACCENT : Ui.SURFACE2, 18));
            allChip.setTextColor(all[0] ? Ui.ON_ACCENT : Ui.TEXT);
        });
        if (same > 0) bottom.addView(allChip, Ui.lp(e, -2, -2, 0, 8, 0, 0));
        TextView ok = Ui.primaryButton(e, "Готово", v -> {
            float[] q = cv.getCrop();
            Project.push();
            for (Clip o : Project.clips) {
                if (o == c || (all[0] && o.uri.equals(c.uri))) o.setCrop(q[0], q[1], q[2], q[3]);
            }
            dlg.dismiss();
            e.onClipsChanged();
        });
        bottom.addView(ok, Ui.lp(e, -1, Ui.dp(e, 46), 0, 12, 0, 0));
        root.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(root);
        dlg.show();
    }

    private void setSpeed(float v) {
        Clip c = e.clipAt(e.posUs);
        if (c == null || c.photo || Math.abs(c.speed - v) < 0.01f) return;
        e.player.pause();
        Project.push();
        long local = e.posUs - e.offsetOf(c);
        double k = c.speed / (double) v;
        c.changeSpeed(v);
        e.posUs = e.offsetOf(c) + Math.min(c.durationUs - 1, Math.round(local * k));
        e.onClipsChanged();
        e.showPanel("video");
        Toast.makeText(e, v < 1 ? "Замедление " + v + "×" : v > 1 ? "Ускорение " + v + "×" : "Обычная скорость", Toast.LENGTH_SHORT).show();
    }
}
