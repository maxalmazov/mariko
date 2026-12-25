package com.example.autosubs;

import android.graphics.Bitmap;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;

import static com.example.autosubs.Actions.Act;

/** Вкладка «Видео»: действия с частью под линией — видео или фото. */
final class VideoPanel extends SectionPanel {
    VideoPanel(EditorActivity e) { super(e, "video"); }

    @Override boolean can(Act a) {
        Clip c = e.clipAt(e.posUs);
        return c != null && (a == Act.VOLUME ? c.hasAudio && !c.photo : a == Act.PHOTO && c.photo);
    }

    /** Скорость, стабилизация, слежение и коррекция — отдельные страницы. */
    @Override public void adjust(Act a) {
        if (a == Act.ADJUST) {
            e.lookPanel.adjust(Act.ADJUST, name);
            return;
        }
        String page = a == Act.SPEED ? "speed" : a == Act.STEADY ? "steady" : a == Act.FACES ? "faces" : null;
        if (page == null) {
            super.adjust(a);
            return;
        }
        e.forceTop = true;
        e.showPanel(page);
    }

    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        int idx = e.clipIndexAtPos();
        if (idx < 0) {
            col.addView(Ui.text(e, "Пока нет видео.", Kit.BODY, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 8));
            col.addView(Kit.secondary(e, R.drawable.ic_add, "Выбрать из галереи", v -> e.pickVideo()));
            return col;
        }
        final Clip c = Project.clips.get(idx);
        if (section() == Act.PHOTO) {
            photo(col, c);
            return col;
        }
        if (section() == Act.VOLUME) {
            col.addView(e.projectSlider("Громкость части " + (idx + 1), 0, 100, "%", () -> c.volPct, v -> {
                c.volPct = v;
                e.player.refreshVolume();
            }));
            return col;
        }
        String info = (c.photo ? "Фото, часть " : "Часть ") + (idx + 1) + " из " + Project.clips.size() + " · " + (c.photo ? Ui.fmtHund(c.durationUs) : Ui.fmtClock(c.durationUs))
                + " · " + c.effW() + "×" + c.effH() + (c.hasCrop() ? " (кадр обрезан)" : "") + (c.hasAudio && !c.photo ? "" : " · без звука");
        col.addView(Ui.text(e, info, Kit.SMALL, Ui.TEXT2, false));
        col.addView(ActionBar.build(e, c.photo ? Actions.Kind.PHOTO : Actions.Kind.VIDEO, this), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        col.addView(Kit.secondary(e, R.drawable.ic_add, "Добавить видео или фото", v -> e.pickVideo()), Ui.lp(e, -1, -2, 0, 10, 0, 0));
        e.hint("hintSplit", "Края части на таймлайне тянутся пальцем: так она обрезается");
        return col;
    }

    @Override public String label(Act a) {
        Clip c = e.clipAt(e.posUs);
        if (c == null) return a.label;
        switch (a) {
            case SPEED: return c.curve != null ? "Кривая скорости" : a.label + " " + SpeedPanel.name(Math.round(c.speed * 100) / 100f);
            case VOLUME: return a.label + " " + c.volPct + "%";
            case TRANSITION: return e.clipIndexAtPos() == 0 ? "Появление" : a.label;
            default: return a.label;
        }
    }

    @Override public boolean enabled(Act a) {
        Clip c = e.clipAt(e.posUs);
        int i = e.clipIndexAtPos();
        switch (a) {
            case VOLUME: return c != null && c.hasAudio;
            case PAUSES: case CHECK: return Project.hasVideoSound();
            case FILLERS: case TRANSCRIPT: return e.cueCount() > 0;
            case LEFT: return i > 0;
            case RIGHT: return i < Project.clips.size() - 1;
            default: return true;
        }
    }

    @Override public boolean active(Act a) {
        Clip c = e.clipAt(e.posUs);
        if (c == null) return false;
        switch (a) {
            case SPEED: return c.curve != null;
            case FRAME: return c.hasCrop();
            case FILTERS: return c.filter != 0;
            case ADJUST: return c.hasAdj();
            case MASK: return c.mask.on();
            case STEADY: return c.framing.steadies();
            case FACES: return c.framing.follows();
            case ZOOM: return ZoomPoints.on(c);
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
            case FRAME: showCrop(); break;
            case FILTERS: e.switchTo("filters"); break;
            case MASK: e.maskPanel.open(null); break;
            case ZOOM: e.zoomPanel.start(); break;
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
        Kit.choice(col, "Вписать", new String[]{"Заполнить кадр", "Фото целиком"}, null, c.photoFill ? 0 : 1, null, k -> editPhoto(c.photoFill != (k == 0), () -> c.photoFill = k == 0));
        Kit.choice(col, "Движение", PhotoMotion.NAMES, null, c.photoMotion, null, k -> editPhoto(c.photoMotion != k, () -> c.photoMotion = k));
        if (c.photoMotion != PhotoMotion.NONE && c.durationUs > PhotoMotion.MIN_US)
            col.addView(secondsSlider("Длина движения", c.durationUs, () -> Math.min(c.durationUs, PhotoMotion.lengthUs(c)), us -> {
                PhotoMotion.setLength(c, us);
                photoChanged();
            }), Ui.lp(e, -1, -2, 0, 8, 0, 0));
    }

    /** Переход и его длительность: видно сразу, окно остаётся открытым. */
    private void showTransitions(final Clip cl, final int idx) {
        e.small.show(idx == 0 ? "Появление" : "Переход перед частью", col -> {
            Kit.choice(col, null, Trans.NAMES, null, cl.trans, null, k -> {
                if (k == cl.trans) return;
                setTransition(k);
                e.small.refresh();
            });
            if (cl.trans == 0) return;
            int cur = -1;
            for (int q = 0; q < Trans.LENGTHS.length; q++) if (cl.transUs == Trans.LENGTHS[q]) cur = q;
            final int now = cur;
            Kit.choice(col, "Длительность", Trans.LENGTH_NAMES, null, now, null, q -> {
                if (q == now) return;
                Project.push();
                cl.transUs = Trans.LENGTHS[q];
                e.updateUndoUi();
                e.updateStageTrans();
                e.small.refresh();
            });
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
        e.controls.at(e.posUs, e.total());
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
        final float aspect = Project.aspect();
        e.showProgress("Стоп-кадр");
        final Cancel cn = e.cancel;
        e.pool.submit(() -> {
            File f = null;
            try {
                e.progress("Снимаю кадр", -1f);
                Bitmap b = FrameShot.take(e, c, src, cn);
                f = PhotoStore.saveStill(e, b);
                final Clip still = FreezeFrame.still(Uri.fromFile(f), b.getWidth(), b.getHeight(), c);
                MovingFrame.freeze(still, c, aspect, src);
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
                    Message.show(e, "Стоп-кадр добавлен: 2 секунды");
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
            Message.show(e, "Поставьте линию внутрь части — не у самого края");
            return;
        }
        e.player.pause();
        Project.push();
        Clip tail = c.splitAt(local);
        Project.clips.add(Project.clips.indexOf(c) + 1, tail);
        e.onClipsChanged();
        Message.show(e, "Разрезано на две части");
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
        Message.show(e, "Копия добавлена следом");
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
        final long src = FreezeFrame.sourceUs(c, e.posUs - e.offsetOf(c));
        boolean same = false;
        for (Clip o : Project.clips) if (o != c && o.uri.equals(c.uri)) same = true;
        final CropTool[] t = {null};
        t[0] = new CropTool(e, new float[]{c.cropL, c.cropT, c.cropR, c.cropB}, c.dispW() / (float) c.dispH(), c.thumb,
                () -> c.photo ? PhotoStore.decode(PhotoStore.file(c.uri), 1280, new int[2]) : FrameGrab.one(e, c.uri, src, 1280),
                same ? c.photo ? "Для всех частей этого фото" : "Для всех частей этого видео" : null, (l, u, r, b) -> {
            for (Clip o : Project.clips) if (o == c || t[0].all && o.uri.equals(c.uri)) o.setCrop(l, u, r, b);
        });
        e.focus.start(t[0]);
    }
}
