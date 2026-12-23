package com.example.autosubs;

import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import static com.example.autosubs.Actions.Act;

/** Вкладка «Звук»: запись голоса, звук видео, дорожки и их обработка. */
final class SoundPanel implements ActionBar.Host {
    private final EditorActivity e;

    SoundPanel(EditorActivity e) { this.e = e; }

    View build() {
        if (e.selAudio != null && e.selAudio.video) e.selAudio = null;
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        if (e.recorder != null) {
            col.addView(Ui.text(e, e.recPaused ? "Запись на паузе" : "Идёт запись голоса…", 13, e.recPaused ? Ui.TEXT2 : Ui.ACCENT, true), Ui.lp(e, -2, -2, 0, 4, 0, 2));
            e.recTimeView = Ui.text(e, Ui.fmtPrecise(e.recElapsedMs() * 1000L), 30, Ui.TEXT, true);
            e.recTimeView.setTypeface(Ui.brandFont());
            col.addView(e.recTimeView, Ui.lp(e, -2, -2, 0, 0, 0, 6));
            LinearLayout r = new LinearLayout(e);
            r.addView(Ui.actionChip(e, e.recPaused ? R.drawable.ic_record : R.drawable.ic_pause, e.recPaused ? "Продолжить" : "Пауза", false, v -> {
                if (e.recPaused) e.resumeRecording(); else e.pauseRecording();
                e.showPanel("sound");
            }));
            r.addView(Ui.actionChip(e, R.drawable.ic_stop, "Готово", false, v -> {
                e.stopRecording();
                e.showPanel("sound");
            }), Ui.lp(e, -2, -2, 8, 0, 0, 0));
            r.addView(Ui.actionChip(e, R.drawable.ic_close, "Отмена", true, v -> {
                e.abortRecording();
                e.showPanel("sound");
            }), Ui.lp(e, -2, -2, 8, 0, 0, 0));
            col.addView(r);
            col.addView(Ui.text(e, "Видео идёт без звука, чтобы микрофон его не записал. Запись начнётся с места, где стояла линия.", 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 0));
            e.ui.removeCallbacks(e.recTick);
            e.ui.post(e.recTick);
            return col;
        }
        final AudioItem a = e.selAudio;
        if (a != null) track(col, a);
        boolean any = false;
        for (final AudioItem x : Project.audios) {
            if (x.video) continue;
            if (!any) col.addView(e.section("Дорожки"));
            any = true;
            col.addView(e.trackCard(x), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        }
        if (any && a == null) col.addView(Ui.text(e, "Выберите дорожку, чтобы настроить её.", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 0));
        col.addView(e.section("Добавить"));
        col.addView(e.tiles(e.bigAction(R.drawable.ic_music, "Музыка из файла", false, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*");
            e.startActivityForResult(i, EditorActivity.REQ_MUSIC);
        }), e.bigAction(R.drawable.ic_mic, "Записать голос", false, v -> e.startRecordingFlow())));
        col.addView(e.section("Звук самого видео"));
        col.addView(e.projectSlider("Громкость", 0, 200, "%", () -> Project.origVolPct, v -> {
            Project.origVolPct = v;
            e.player.setVolumes(Project.origVolPct);
        }));
        buildVolumeKeys(col, Project.videoSound, "Точки громкости звука видео");
        if (Project.hasVideoSound()) {
            processing(col, Project.videoSound, "Обработка звука видео", Project.clips.get(0).fx, v -> {
                for (Clip c : Project.clips) c.fx = v;
            });
            View b = Ui.actionChip(e, R.drawable.ic_check, "Проверить звук", false, v -> e.speech.check());
            b.setContentDescription("Проверить звук: шум, тихая речь, искажения, разная громкость");
            col.addView(b, Ui.lp(e, -1, -2, 0, 10, 0, 0));
        }
        if (!any) col.addView(Ui.text(e, "Добавленные дорожки появятся на таймлайне под видео. Чтобы подвинуть дорожку, нажмите на неё, подержите и тяните.", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 10, 0, 0));
        return col;
    }

    // ---------------------------------------------------------------- выбранная дорожка
    /** Открытый раздел под панелью действий. */
    private Act section = Act.VOLUME;

    private void track(LinearLayout col, final AudioItem a) {
        if (section == Act.DUCK && !Ducking.music(a)) section = Act.VOLUME;
        col.addView(Ui.text(e, "Выбрана: " + e.shortName(a.name) + " · с " + Ui.fmtHund(a.startUs) + " до " + Ui.fmtHund(a.startUs + a.durUs), 13, Ui.TEXT2, false));
        col.addView(ActionBar.build(e, a.voice ? Actions.Kind.VOICE : Actions.Kind.MUSIC, this), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        if (section != Act.POINTS) col.addView(e.section(section.label));
        switch (section) {
            case FX: processing(col, a, "Обработка звука дорожки", a.fx, v -> a.fx = v); break;
            case FADES: fades(col, a); break;
            case POINTS: buildVolumeKeys(col, a, "Точки громкости"); break;
            case DUCK: ducking(col, a); break;
            case PLAYBACK: playback(col, a); break;
            case SUBS: subtitles(col, a); break;
            default:
                col.addView(e.projectSlider("Громкость дорожки", 0, 200, "%", () -> a.volPct, v -> {
                    a.volPct = v;
                    e.player.setVolumes(Project.origVolPct);
                }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
        }
    }

    @Override public String label(Act x) {
        AudioItem a = e.selAudio;
        return x == Act.VOLUME && a != null && a.volPct != 100 ? x.label + " " + a.volPct + "%" : x.label;
    }

    @Override public boolean active(Act x) {
        AudioItem a = e.selAudio;
        if (x == section) return true;
        if (a == null) return false;
        switch (x) {
            case FX: return a.fx != 0 || a.eqLow != 0 || a.eqMid != 0 || a.eqHigh != 0 || a.noise != 0;
            case FADES: return a.fadeInUs > 0 || a.fadeOutUs > 0;
            case POINTS: return a.hasKeys();
            case DUCK: return a.duckOn;
            case PLAYBACK: return a.loop || a.muteVideo;
            case SUBS: return !a.cues.isEmpty();
            default: return false;
        }
    }

    @Override public void run(Act x) {
        final AudioItem a = e.selAudio;
        if (a == null) return;
        switch (x) {
            case SPLIT: e.splitTrack(a); break;
            case START:
                Project.push();
                a.startUs = Math.min(e.posUs, Math.max(0, e.total() - 200000));
                e.updateUndoUi();
                e.timeline.refreshLanes();
                e.showPanel("sound");
                break;
            case COPY: e.duplicateTrack(a); break;
            case DELETE:
                Project.push();
                Project.audios.remove(a);
                e.selAudio = null;
                e.onClipsChanged();
                e.showPanel("sound");
                break;
            case VOLUME:
            case FX:
            case FADES:
            case POINTS:
            case DUCK:
            case PLAYBACK:
            case SUBS: section = x; e.showPanel("sound"); break;
            default: throw new IllegalArgumentException(x.name());
        }
    }

    private void fades(LinearLayout col, final AudioItem a) {
        final long[] FADES = {0, 500_000, 1_000_000, 2_000_000, 3_000_000};
        final String[] FN = {"Нет", "0,5 с", "1 с", "2 с", "3 с"};
        e.exportTiles(col, "Плавное появление", FN, null, fadeIdx(FADES, a.fadeInUs), k -> {
            Project.push();
            a.fadeInUs = FADES[k];
            fadeChanged();
        });
        e.exportTiles(col, "Плавное затухание", FN, null, fadeIdx(FADES, a.fadeOutUs), k -> {
            Project.push();
            a.fadeOutUs = FADES[k];
            fadeChanged();
        });
    }

    private void fadeChanged() {
        e.updateUndoUi();
        e.timeline.invalidate();
        e.showPanel("sound");
    }

    private void playback(LinearLayout col, final AudioItem a) {
        col.addView(Ui.switchRow(e, "Повторять до конца видео", "После окончания дорожки", a.loop, on -> {
            Project.push();
            a.loop = on;
            e.updateUndoUi();
            e.timeline.refreshLanes();
            e.showPanel("sound");
        }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
        col.addView(Ui.switchRow(e, "Выключать звук видео", "Пока играет эта дорожка", a.muteVideo, on -> {
            Project.push();
            a.muteVideo = on;
            fadeChanged();
        }), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        col.addView(Ui.text(e, a.loop ? "Дорожка зацикливается до конца видео."
                : (a.muteVideo ? "Пока дорожка играет, звук видео выключен; когда она закончится, звук видео включится."
                : "Дорожка играет поверх звука видео и один раз."), 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
    }

    private void subtitles(LinearLayout col, final AudioItem a) {
        View recBtn = e.bigAction(R.drawable.ic_mic, a.cues.isEmpty() ? "Создать по речи" : "Создать заново", false, v -> e.recognizeAudio(a));
        if (a.cues.isEmpty()) {
            col.addView(recBtn);
            return;
        }
        col.addView(e.tiles(recBtn, e.bigAction(R.drawable.ic_close, "Убрать", true, v -> {
            Project.push();
            a.cues.clear();
            e.updateUndoUi();
            e.timeline.invalidate();
            e.syncActive(true);
            e.showPanel("sound");
        })));
        col.addView(Ui.text(e, "Там, где звучит эта дорожка, показывать субтитры:", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 4));
        col.addView(Ui.segmented(e, new String[]{"Дорожки", "Видео"}, a.subs ? 0 : 1, k -> setSubSource(a, k == 0)));
        col.addView(Ui.text(e, a.subs ? "Субтитры видео в этих местах скрыты. Править текст — вкладка «Субтитры»."
                : "Субтитры дорожки сохранены, но сейчас показываются субтитры видео.", 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
    }

    private void setSubSource(AudioItem a, boolean own) {
        if (a.subs == own) return;
        Project.push();
        a.subs = own;
        e.updateUndoUi();
        e.timeline.invalidate();
        e.syncActive(true);
        e.showPanel("sound");
    }

    /** Кнопка «Обработка звука»: показывает текущий режим, по нажатию открывает шторку. */
    private View fxButton(String title, int cur, Ui.IntCb cb) {
        final String[] sb = {"Как есть", "Убирает гул и шум", "Ровная громкость без провалов", "Плотнее низкие частоты", "Чище верхние частоты"};
        final int[] ic = {R.drawable.ic_close, R.drawable.ic_mic, R.drawable.ic_volume, R.drawable.ic_music, R.drawable.ic_style};
        LinearLayout row = new LinearLayout(e);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(e, 60));
        row.setBackground(Ui.ripple(e, Ui.SURFACE2, 16));
        row.setPadding(Ui.dp(e, 14), Ui.dp(e, 8), Ui.dp(e, 14), Ui.dp(e, 8));
        row.addView(Ui.icon(e, R.drawable.ic_volume, 24, Ui.ACCENT), Ui.lp(e, Ui.dp(e, 24), Ui.dp(e, 24), 0, 0, 14, 0));
        LinearLayout tx = new LinearLayout(e);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(e, title, 15, Ui.TEXT, true));
        tx.addView(Ui.text(e, AudioFx.NAMES[cur], 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.icon(e, R.drawable.ic_forward, 20, Ui.TEXT2));
        row.setOnClickListener(v -> Ui.sheet(e, "Обработка звука", ic, AudioFx.NAMES, sb, null, cur, cb));
        return row;
    }

    /** Допуск, в пределах которого точка громкости считается «под курсором». */
    private static final long KEY_TOL_US = 150_000;
    private boolean keyPushed;

    /** Точки громкости: ставятся и меняются в месте курсора, линия видна на таймлайне. */
    private void buildVolumeKeys(LinearLayout col, final AudioItem a, String title) {
        col.addView(e.section(title));
        final long all = Project.total();
        final long local = e.posUs - a.startUs;
        boolean inside = e.posUs >= a.startUs && e.posUs < a.endUs(all);
        keyPushed = false;
        if (!inside) {
            col.addView(Ui.text(e, "Поставьте курсор на дорожку, чтобы добавить точку. Точек: " + a.kfT.length + ".", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
        } else {
            final int near = a.keyNear(local, KEY_TOL_US);
            int cur = Math.round(AudioItem.keyGain(a.kfT, a.kfV, local) * 100);
            col.addView(Ui.slider(e, near >= 0 ? "Громкость в точке" : "Новая точка у курсора", 0, 100, cur, "%", v -> {
                long here = e.posUs - a.startUs;   // курсор мог сдвинуться, пока панель открыта
                if (e.posUs < a.startUs || e.posUs >= a.endUs(Project.total())) return;
                if (!keyPushed) { Project.push(); keyPushed = true; e.updateUndoUi(); }
                a.setKey(here, v, KEY_TOL_US);
                e.timeline.invalidate();
                e.scheduleAutosave();
            }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
            LinearLayout row = new LinearLayout(e);
            if (near >= 0) {
                row.addView(Ui.actionChip(e, R.drawable.ic_delete, "Удалить точку", true, v -> {
                    Project.push();
                    a.removeKey(a.keyNear(e.posUs - a.startUs, KEY_TOL_US));
                    e.updateUndoUi(); e.timeline.invalidate(); e.scheduleAutosave();
                    e.showPanel("sound");
                }), Ui.lp(e, -2, -2, 0, 0, 8, 0));
            }
            if (a.hasKeys()) {
                row.addView(Ui.actionChip(e, R.drawable.ic_undo, "Убрать все (" + a.kfT.length + ")", false, v -> {
                    Project.push();
                    a.kfT = new long[0]; a.kfV = new int[0];
                    e.updateUndoUi(); e.timeline.invalidate(); e.scheduleAutosave();
                    e.showPanel("sound");
                }));
            }
            if (row.getChildCount() > 0) col.addView(row, Ui.lp(e, -2, -2, 0, 6, 0, 0));
        }
        col.addView(Ui.text(e, "Сдвиньте курсор и поставьте ещё точку — громкость между точками меняется плавно. Точку на таймлайне можно тянуть пальцем: вбок — время, вверх-вниз — громкость.", 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
    }

    private static int fadeIdx(long[] vals, long v) {
        for (int i = 0; i < vals.length; i++) if (vals[i] == v) return i;
        return 0;
    }


    // ---------------------------------------------------------------- тише под речью
    private boolean duckOpen;

    private void ducking(LinearLayout col, final AudioItem a) {
        final int now = Ducking.preset(a);
        e.exportTiles(col, null, Ducking.PRESET_NAMES, new String[]{"как есть", "−3 дБ", "−7 дБ", "−13 дБ"}, now, k -> {
            if (k == now) return;
            Project.push();
            Ducking.setPreset(a, k);
            duckChanged();
        });
        if (!a.duckOn) return;
        col.addView(Ui.text(e, Ducking.speechOf(Project.clips, Project.audios, Project.total()).isEmpty()
                ? "Речи пока нет: создайте субтитры или запишите голос. Без них громкость музыки не меняется."
                : "Речь берётся из слов субтитров и дорожек голоса. У каждой музыкальной дорожки свои настройки.", 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 0));
        col.addView(Ui.actionChip(e, duckOpen ? R.drawable.ic_up : R.drawable.ic_down, "Настроить приглушение", false, v -> {
            duckOpen = !duckOpen;
            e.showPanel("sound");
        }), Ui.lp(e, -2, -2, 0, 6, 0, 0));
        if (!duckOpen) return;
        duckSlider(col, "Уровень музыки под речью", 5, 95, "%", () -> a.duckPct, v -> a.duckPct = v);
        duckSlider(col, "Опускание перед речью", 50, 1000, " мс", () -> a.duckAttackMs, v -> a.duckAttackMs = v);
        duckSlider(col, "Возврат после речи", 100, 2000, " мс", () -> a.duckReleaseMs, v -> a.duckReleaseMs = v);
        duckSlider(col, "Чувствительность к речи", 0, 100, "%", () -> a.duckSens, v -> a.duckSens = v);
        col.addView(Ui.text(e, "Чем выше чувствительность, тем более длинные паузы между словами музыка остаётся тихой.", 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 2, 0, 0));
    }

    private void duckSlider(LinearLayout col, String title, int min, int max, String unit, java.util.function.IntSupplier get, final Ui.IntCb set) {
        col.addView(e.projectSlider(title, min, max, unit, get, v -> {
            set.on(v);
            e.player.refreshDucking();
        }), Ui.lp(e, -1, -2, 0, 2, 0, 0));
    }

    private void duckChanged() {
        e.updateUndoUi();
        e.player.refreshDucking();
        e.scheduleAutosave();
        e.showPanel("sound");
    }

    // ---------------------------------------------------------------- обработка
    /** «Точная настройка» эквалайзера открыта: остаётся открытой, пока панель пересобирается. */
    private boolean eqOpen;

    /** Готовый набор, эквалайзер, шумоподавление. s — звук видео целиком или дорожка: у обоих настройки лежат одинаково. */
    private void processing(LinearLayout col, final AudioItem s, String title, final int fx, final Ui.IntCb setFx) {
        col.addView(fxButton(title, fx, v -> {
            if (v == fx) return;
            Project.push();
            setFx.on(v);
            changed();
        }), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        String[] names = new String[SoundFx.EQ.length];
        int cur = -1;
        for (int i = 0; i < names.length; i++) {
            names[i] = SoundFx.EQ_NAMES[i];
            if (SoundFx.EQ[i][0] == s.eqLow && SoundFx.EQ[i][1] == s.eqMid && SoundFx.EQ[i][2] == s.eqHigh) cur = i;
        }
        final int now = cur;
        // пять длинных названий в один ряд не помещаются
        for (int row = 0; row < 2; row++) {
            final int from = row * 3, n = row == 0 ? 3 : 2;
            e.exportTiles(col, row == 0 ? "Эквалайзер" : null, java.util.Arrays.copyOfRange(names, from, from + n), null, now - from, k -> {
                if (from + k == now) return;
                int[] q = SoundFx.EQ[from + k];
                Project.push();
                s.eqLow = q[0]; s.eqMid = q[1]; s.eqHigh = q[2];
                changed();
            });
        }
        col.addView(Ui.actionChip(e, eqOpen ? R.drawable.ic_up : R.drawable.ic_down, "Точная настройка", false, v -> {
            eqOpen = !eqOpen;
            e.showPanel("sound");
        }), Ui.lp(e, -2, -2, 0, 8, 0, 0));
        if (eqOpen) {
            col.addView(slider("Низкие, до 150 Гц", -12, 12, 1, " дБ", () -> s.eqLow, v -> s.eqLow = v));
            col.addView(slider("Средние, около 1200 Гц", -12, 12, 1, " дБ", () -> s.eqMid, v -> s.eqMid = v));
            col.addView(slider("Высокие, от 6000 Гц", -12, 12, 1, " дБ", () -> s.eqHigh, v -> s.eqHigh = v));
        }
        col.addView(slider("Шумоподавление", 0, 100, 5, "%", () -> s.noise, v -> s.noise = v), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        col.addView(Ui.text(e, s.noise > 60 ? "Сильное шумоподавление может съедать тихие слова. Послушайте результат." : "Делает тише фон между словами. Сильные значения могут съедать тихие слова.", 11, s.noise > 60 ? Ui.ACCENT : Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 2, 0, 0));
    }

    /** Ползунок обработки: одно движение — один шаг отмены, пересчёт звука — когда палец отпущен. */
    private View slider(String title, int min, int max, final int step, final String unit, final java.util.function.IntSupplier get, final Ui.IntCb set) {
        return Ui.sliderFmt(e, title, min / step, max / step, Math.round(get.getAsInt() / (float) step), v -> (min < 0 && v > 0 ? "+" : "") + v * step + unit,
                Project::beginGesture, () -> {
                    e.endSettingsGesture();
                    changed();
                }, v -> {
                    if (v * step == get.getAsInt()) return;
                    Project.gestureStep();
                    set.on(v * step);
                    e.updateUndoUi();
                });
    }

    private void changed() {
        e.updateUndoUi();
        e.soundPrep.refresh();
        e.scheduleAutosave();
        e.showPanel("sound");
    }
}
