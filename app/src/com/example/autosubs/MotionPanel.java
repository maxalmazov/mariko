package com.example.autosubs;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Инструменты «Стабилизация» и «Следить за лицом» у части видео: измерение в фоне и настройки готового. */
final class MotionPanel {
    private final EditorActivity e;

    MotionPanel(EditorActivity e) { this.e = e; }

    private Clip clip() {
        Clip c = e.clipAt(e.posUs);
        return c == null || c.photo ? null : c;
    }

    /** Отмена подменяет настройки части, поэтому каждый раз берём нынешние. */
    private Framing now() {
        Clip c = clip();
        return c == null ? new Framing() : c.framing;
    }

    private LinearLayout start(String title) {
        LinearLayout col = new LinearLayout(e), hd = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        View back = Ui.iconButton(e, R.drawable.ic_back, Ui.TEXT, v -> e.showPanel("video"));
        back.setContentDescription("Назад к видео");
        hd.addView(back);
        hd.addView(Ui.text(e, title, 17, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(hd);
        return col;
    }

    private void note(LinearLayout col, String s) { col.addView(Ui.text(e, s, 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 0)); }

    private void changed(Runnable edit, String panel) {
        Project.push();
        edit.run();
        e.updateUndoUi();
        e.setPos(e.posUs, false);
        e.scheduleAutosave();
        e.showPanel(panel);
    }

    private static boolean covered(Clip c, boolean shake) {
        long a = c.srcStartUs, b = a + c.srcSpanUs();
        return shake ? c.framing.shake.covers(a, b) : c.framing.faces.covers(a, b);
    }

    // ---------------------------------------------------------------- стабилизация
    View steady() {
        LinearLayout col = start("Стабилизация");
        final Clip c = clip();
        if (c == null) {
            note(col, "Стабилизация есть у частей видео. Поставьте линию на видео.");
            return col;
        }
        final Framing f = c.framing;
        if (f.shake == null) {
            note(col, "Измеряет дрожание камеры и сдвигает картинку ему навстречу. Картинка немного увеличится, чтобы не было видно краёв. Поворот камеры не исправляется.");
            col.addView(Ui.primaryButton(e, "Стабилизировать", v -> measureShake(c)), Ui.lp(e, -1, Ui.dp(e, 46), 0, 12, 0, 0));
            return col;
        }
        col.addView(Ui.switchRow(e, "Стабилизация", f.steady ? "Включена" : "Выключена", f.steady, on -> changed(() -> now().steady = on, "steady")), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        if (f.steady) {
            col.addView(Ui.sliderFmt(e, "Сила", 1, 10, Math.round(f.steadyPct / 10f), v -> v * 10 + "%", Project::beginGesture, () -> {
                e.endSettingsGesture();
                e.setPos(e.posUs, false);
                e.showPanel("steady");   // увеличение стало другим
            }, v -> {
                if (v * 10 == now().steadyPct) return;
                Project.gestureStep();
                now().steadyPct = v * 10;
                e.updateUndoUi();
                e.setPos(e.posUs, true);
                e.scheduleAutosave();
            }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
            MovingFrame m = MovingFrame.of(c, Project.aspect());
            if (m != null) note(col, "Картинка увеличена до " + Math.round(m.zoom * 100) + "%." + (m.zoom >= Shake.MAX_ZOOM ? " Это предел: самые сильные рывки исправлены не полностью." : ""));
        }
        if (!covered(c, true)) note(col, "Часть стала длиннее, чем была при измерении. Измерьте дрожание заново.");
        col.addView(Ui.actionChip(e, R.drawable.ic_redo, "Измерить заново", false, v -> measureShake(c)), Ui.lp(e, -2, -2, 0, 10, 0, 0));
        return col;
    }

    private void measureShake(final Clip c) {
        run("Стабилизация", "Измеряю дрожание", c, (cn, p) -> {
            final ShiftMeter.Path path = new ShiftMeter.Path();
            FrameWalk.run(e, c.uri, c.srcStartUs, c.srcStartUs + c.srcSpanUs(), Shake.RATE, 320, cn, path::add, p);
            if (path.sure() == 0) return () -> toast("Дрожание измерить не удалось: в кадре темно, гладкий фон или слишком мало деталей. Часть не изменилась.");
            final Shake s = path.done();
            return () -> {
                c.framing.shake = s;
                c.framing.steady = true;
            };
        }, "steady");
    }

    // ---------------------------------------------------------------- лицо
    View faces() {
        LinearLayout col = start("Следить за лицом");
        final Clip c = clip();
        if (c == null) {
            note(col, "Следить за лицом можно в частях видео. Поставьте линию на видео.");
            return col;
        }
        final Framing f = c.framing;
        boolean wide = c.effW() / (double) c.effH() > 9 / 16.0 / 0.999;
        if (!wide && f.faces == null) {
            note(col, "Эта часть не шире 9:16: она и так помещается в вертикальный кадр целиком.");
            return col;
        }
        if (f.faces == null) {
            note(col, "Вертикальный кадр 9:16 сам двигается за самым заметным лицом: крупным и ближе к середине. Кто говорит, приложение не знает.");
            note(col, "Лица ищет встроенный детектор телефона. Он видит лица анфас, а повёрнутые в сторону, наклонённые и мелкие может пропустить.");
            col.addView(Ui.primaryButton(e, "Найти лица", v -> findFaces(c)), Ui.lp(e, -1, Ui.dp(e, 46), 0, 12, 0, 0));
            return col;
        }
        col.addView(Ui.switchRow(e, "Следить за лицом", f.follow ? "Включено" : "Выключено", f.follow, on -> changed(() -> now().follow = on, "faces")), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        if (f.follow) {
            col.addView(Ui.slider(e, "Сдвинуть кадр влево – вправо", -Framing.MAX_SHIFT, Framing.MAX_SHIFT, f.shiftPct, "%", Project::beginGesture, () -> {
                e.endSettingsGesture();
                e.setPos(e.posUs, false);
            }, v -> {
                if (v == now().shiftPct) return;
                Project.gestureStep();
                now().shiftPct = v;
                e.updateUndoUi();
                e.setPos(e.posUs, true);
                e.scheduleAutosave();
            }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
            if (!wide) note(col, "Эта часть не шире 9:16, поэтому кадр не двигается.");
            else if (!Reframe.vertical(Project.aspect())) note(col, "Кадр следит за лицом только в вертикальном формате. Выберите формат 9:16.");
            else if (!f.faces.any()) note(col, "Лица не найдены: кадр стоит посередине. Его можно сдвинуть ползунком.");
        }
        if (!covered(c, false)) note(col, "Часть стала длиннее, чем была при поиске. Найдите лица заново.");
        col.addView(Ui.actionChip(e, R.drawable.ic_redo, "Найти лица заново", false, v -> findFaces(c)), Ui.lp(e, -2, -2, 0, 10, 0, 0));
        note(col, "Повёрнутые в сторону, наклонённые и мелкие лица детектор может пропустить. Тогда кадр остаётся там, где лицо было в последний раз.");
        return col;
    }

    private void findFaces(final Clip c) {
        run("Следить за лицом", "Ищу лица", c, (cn, p) -> {
            final FaceFinder finder = new SystemFaces();
            final List<Reframe.Sample> all = new ArrayList<>();
            FrameWalk.run(e, c.uri, c.srcStartUs, c.srcStartUs + c.srcSpanUs(), Reframe.RATE, 480, cn, (us, g) -> all.add(new Reframe.Sample(us, finder.find(g))), p);
            final FaceTrack t = FaceTrack.of(Reframe.steady(all));
            return () -> {
                c.framing.faces = t;
                c.framing.follow = true;
                boolean turned = !Reframe.vertical(Project.aspect());
                if (turned) Project.aspectIdx = 1;
                String s = (turned ? "Формат проекта переключён на 9:16. " : "") + (t.any() ? "" : "Лица не найдены: кадр останется посередине.");
                if (!s.isEmpty()) toast(s.trim());
            };
        }, "faces");
    }

    // ---------------------------------------------------------------- работа в фоне
    /** Измеряет не в главном потоке и возвращает, что записать в проект. */
    private interface Job { Runnable run(Cancel cn, FrameWalk.Progress p) throws Exception; }

    private void toast(String s) { Toast.makeText(e.getApplicationContext(), s, Toast.LENGTH_LONG).show(); }

    private void run(String title, final String what, final Clip c, final Job job, final String panel) {
        if (e.busyElsewhere()) return;
        e.player.pause();
        e.updatePlayUi();
        e.showProgress(title);
        final Cancel cn = e.cancel;
        e.pool.submit(() -> {
            try {
                e.progress(what, 0f);
                final int[] shown = {-1};
                final Runnable result = job.run(cn, f -> {
                    int k = Math.round(f * 100);
                    if (k == shown[0]) return;
                    shown[0] = k;
                    e.progress(what, f);
                });
                cn.check();
                e.ui.post(() -> {   // до hideProgress: если экран уже закрыт, он сохранит черновик вместе с результатом
                    if (!Project.clips.contains(c)) return;   // часть удалили или открыли другой проект
                    Project.beginGesture();
                    Project.gestureStep();
                    result.run();
                    Project.endGesture();   // получилось то же самое — шага отмены нет
                    if (e.isDestroyed()) return;
                    e.onClipsChanged();
                    e.scheduleAutosave();
                    e.showPanel(panel);
                });
                e.hideProgress();
            } catch (Throwable t) {
                e.fail(t instanceof java.util.concurrent.CancellationException ? t : new Exception(what + " не получилось: " + t.getMessage(), t));
            }
        });
    }
}
