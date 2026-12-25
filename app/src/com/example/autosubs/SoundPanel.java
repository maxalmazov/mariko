package com.example.autosubs;

import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import static com.example.autosubs.Actions.Act;

/** Вкладка «Звук»: запись голоса, звук видео, дорожки и их обработка. */
final class SoundPanel extends SectionPanel {
    SoundPanel(EditorActivity e) { super(e, "sound"); }

    /** Дорожка, чьё действие открыто; null — звук самого видео. */
    private AudioItem track() { return e.selAudio != null && !e.selAudio.video && Project.audios.contains(e.selAudio) ? e.selAudio : null; }

    @Override boolean can(Act x) {
        if (e.recorder != null) return false;
        AudioItem a = track();
        if (a == null) return x == Act.FX && Project.hasVideoSound();
        return x != Act.DUCK || Ducking.music(a);
    }

    @Override String title() { return track() == null ? "Обработка звука видео" : super.title(); }

    View build() {
        if (e.selAudio != null && e.selAudio.video) e.selAudio = null;
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        if (e.recorder != null) {
            col.addView(Ui.text(e, e.recPaused ? "Запись на паузе" : "Идёт запись голоса…", Kit.SMALL, e.recPaused ? Ui.TEXT2 : Ui.ACCENT, true), Ui.lp(e, -2, -2, 0, 4, 0, 2));
            e.recTimeView = Ui.text(e, Ui.fmtPrecise(e.recElapsedMs() * 1000L), Kit.DIGITS, Ui.TEXT, true);
            e.recTimeView.setTypeface(Ui.brandFont());
            col.addView(e.recTimeView, Ui.lp(e, -2, -2, 0, 0, 0, 6));
            col.addView(Kit.flow(e, Kit.secondary(e, e.recPaused ? R.drawable.ic_record : R.drawable.ic_pause, e.recPaused ? "Продолжить" : "Пауза", v -> {
                if (e.recPaused) e.resumeRecording(); else e.pauseRecording();
                e.showPanel("sound");
            }), Kit.secondary(e, R.drawable.ic_stop, "Готово", v -> {
                e.stopRecording();
                e.showPanel("sound");
            }), Kit.danger(e, R.drawable.ic_close, "Отмена", v -> {
                e.abortRecording();
                e.showPanel("sound");
            })));
            col.addView(Ui.text(e, "Видео идёт без звука, чтобы микрофон его не записал. Запись начнётся с места, где стояла линия.", Kit.CAPTION, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 0));
            e.ui.removeCallbacks(e.recTick);
            e.ui.post(e.recTick);
            return col;
        }
        final AudioItem a = e.selAudio;
        if (section() != null) {
            if (a != null) adjusting(col, a);
            else processing(col, Project.videoSound, "Готовый набор", Project.clips.get(0).fx, v -> {
                for (Clip c : Project.clips) c.fx = v;
            });
            return col;
        }
        if (a != null) {
            col.addView(Ui.text(e, "Выбрана: " + e.shortName(a.name) + " · с " + Ui.fmtHund(a.startUs) + " до " + Ui.fmtHund(a.startUs + a.durUs), Kit.SMALL, Ui.TEXT2, false));
            col.addView(ActionBar.build(e, a.voice ? Actions.Kind.VOICE : Actions.Kind.MUSIC, this), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        }
        boolean any = false;
        for (final AudioItem x : Project.audios) {
            if (x.video) continue;
            if (!any) col.addView(Kit.section(e, "Дорожки"));
            any = true;
            col.addView(card(x), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        }
        if (any && a == null) col.addView(Ui.text(e, "Выберите дорожку, чтобы настроить её.", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 0));
        col.addView(Kit.section(e, "Добавить"));
        col.addView(Kit.tiles(e, Kit.tile(e, R.drawable.ic_music, "Музыка из файла", v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*");
            e.startActivityForResult(i, EditorActivity.REQ_MUSIC);
        }), Kit.tile(e, R.drawable.ic_mic, "Записать голос", v -> e.startRecordingFlow())));
        col.addView(Kit.section(e, "Звук самого видео"));
        col.addView(e.projectSlider("Громкость", 0, 200, "%", () -> Project.origVolPct, v -> {
            Project.origVolPct = v;
            e.player.setVolumes(Project.origVolPct);
        }));
        buildVolumeKeys(col, Project.videoSound, "Точки громкости звука видео");
        if (Project.hasVideoSound()) {
            col.addView(Kit.openRow(e, R.drawable.ic_settings, "Обработка звука видео", AudioFx.NAMES[Project.clips.get(0).fx], v -> adjust(Act.FX)), Ui.lp(e, -1, -2, 0, 10, 0, 0));
            View b = Kit.secondary(e, R.drawable.ic_check, "Проверить звук", v -> e.speech.check());
            b.setContentDescription("Проверить звук: шум, тихая речь, искажения, разная громкость");
            col.addView(b, Ui.lp(e, -1, -2, 0, 10, 0, 0));
        }
        if (!any) col.addView(Ui.text(e, "Добавленные дорожки появятся на таймлайне под видео. Чтобы подвинуть дорожку, нажмите на неё, подержите и тяните.", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 10, 0, 0));
        return col;
    }

    /** Карточка дорожки: выбранная подсвечена рамкой и галочкой. */
    private View card(final AudioItem a) {
        boolean on = a == e.selAudio;
        Kit.Row row = Kit.row(e, a.voice ? R.drawable.ic_mic : R.drawable.ic_music, e.shortName(a.name), "с " + Ui.fmtTenth(a.startUs) + " · " + Ui.fmtClock(a.durUs), on).single().tap(v -> {
            e.selAudio = a;
            e.selSticker = null;
            e.timeline.setSelection(a, null);
            e.showPanel("sound");
        });
        if (on) row.end(Kit.tick(e));
        return row;
    }

    // ---------------------------------------------------------------- выбранная дорожка
    private void adjusting(LinearLayout col, final AudioItem a) {
        switch (section()) {
            case FX: processing(col, a, "Готовый набор", a.fx, v -> a.fx = v); break;
            case FADES: fades(col, a); break;
            case POINTS: buildVolumeKeys(col, a, "Точки громкости"); break;
            case DUCK: ducking(col, a); break;
            case PLAYBACK: playback(col, a); break;
            case SUBS: subtitles(col, a); break;
            case VOLUME:
                col.addView(e.projectSlider("Громкость дорожки", 0, 200, "%", () -> a.volPct, v -> {
                    a.volPct = v;
                    e.player.setVolumes(Project.origVolPct);
                }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
                break;
            default:
        }
    }

    @Override public String label(Act x) {
        AudioItem a = e.selAudio;
        return x == Act.VOLUME && a != null && a.volPct != 100 ? x.label + " " + a.volPct + "%" : x.label;
    }

    @Override public boolean active(Act x) {
        AudioItem a = e.selAudio;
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
            default: throw new IllegalArgumentException(x.name());
        }
    }

    private void fades(LinearLayout col, final AudioItem a) {
        final long[] FADES = {0, 500_000, 1_000_000, 2_000_000, 3_000_000};
        final String[] FN = {"Нет", "0,5 с", "1 с", "2 с", "3 с"};
        Kit.choice(col, "Плавное появление", FN, null, fadeIdx(FADES, a.fadeInUs), null, k -> {
            Project.push();
            a.fadeInUs = FADES[k];
            fadeChanged();
        });
        Kit.choice(col, "Плавное затухание", FN, null, fadeIdx(FADES, a.fadeOutUs), null, k -> {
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
                : "Дорожка играет поверх звука видео и один раз."), Kit.CAPTION, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
    }

    private void subtitles(LinearLayout col, final AudioItem a) {
        View recBtn = Kit.tile(e, R.drawable.ic_mic, a.cues.isEmpty() ? "Создать по речи" : "Создать заново", v -> e.recognizeAudio(a));
        if (a.cues.isEmpty()) {
            col.addView(Kit.tiles(e, recBtn));
            return;
        }
        col.addView(Kit.tiles(e, recBtn, Kit.dangerTile(e, R.drawable.ic_close, "Убрать", v -> {
            Project.push();
            a.cues.clear();
            e.updateUndoUi();
            e.timeline.invalidate();
            e.syncActive(true);
            e.showPanel("sound");
        })));
        col.addView(Ui.text(e, "Там, где звучит эта дорожка, показывать субтитры:", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 4));
        col.addView(Kit.choice(e, null, new String[]{"Дорожки", "Видео"}, a.subs ? 0 : 1, k -> setSubSource(a, k == 0)));
        col.addView(Ui.text(e, a.subs ? "Субтитры видео в этих местах скрыты. Править текст — вкладка «Субтитры»."
                : "Субтитры дорожки сохранены, но сейчас показываются субтитры видео.", Kit.CAPTION, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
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

    /** Готовый набор обработки: выбирают в маленьком окне. */
    private View fxButton(String title, int cur, Ui.IntCb cb) {
        final String[] sb = {"Как есть", "Убирает гул и шум", "Ровная громкость без провалов", "Плотнее низкие частоты", "Чище верхние частоты"};
        final int[] now = {cur};
        return Kit.openRow(e, R.drawable.ic_volume, title, AudioFx.NAMES[cur], v -> e.small.choose(title, AudioFx.NAMES, sb, () -> now[0], k -> cb.on(now[0] = k)));
    }

    /** Допуск, в пределах которого точка громкости считается «под курсором». */
    private static final long KEY_TOL_US = 150_000;
    private boolean keyPushed;

    /** Точки громкости: ставятся и меняются в месте курсора, линия видна на таймлайне. */
    private void buildVolumeKeys(LinearLayout col, final AudioItem a, String title) {
        col.addView(Kit.section(e, title));
        final long all = Project.total();
        final long local = e.posUs - a.startUs;
        boolean inside = e.posUs >= a.startUs && e.posUs < a.endUs(all);
        keyPushed = false;
        if (!inside) {
            col.addView(Ui.text(e, "Поставьте курсор на дорожку, чтобы добавить точку. Точек: " + a.kfT.length + ".", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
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
            View one = null, all2 = null;
            if (near >= 0) {
                one = Kit.danger(e, R.drawable.ic_delete, "Удалить точку", v -> {
                    Project.push();
                    a.removeKey(a.keyNear(e.posUs - a.startUs, KEY_TOL_US));
                    e.updateUndoUi(); e.timeline.invalidate(); e.scheduleAutosave();
                    e.showPanel("sound");
                });
            }
            if (a.hasKeys()) {
                all2 = Kit.danger(e, R.drawable.ic_delete, "Убрать все (" + a.kfT.length + ")", v -> {
                    Project.push();
                    a.kfT = new long[0]; a.kfV = new int[0];
                    e.updateUndoUi(); e.timeline.invalidate(); e.scheduleAutosave();
                    e.showPanel("sound");
                });
            }
            if (one != null || all2 != null) col.addView(Kit.flow(e, one, all2), Ui.lp(e, -2, -2, 0, 6, 0, 0));
        }
        col.addView(Ui.text(e, "Сдвиньте курсор и поставьте ещё точку — громкость между точками меняется плавно. Точку на таймлайне можно тянуть пальцем: вбок — время, вверх-вниз — громкость.", Kit.CAPTION, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
    }

    private static int fadeIdx(long[] vals, long v) {
        for (int i = 0; i < vals.length; i++) if (vals[i] == v) return i;
        return 0;
    }


    // ---------------------------------------------------------------- тише под речью
    private boolean duckOpen;

    private void ducking(LinearLayout col, final AudioItem a) {
        final int now = Ducking.preset(a);
        Kit.choice(col, null, Ducking.PRESET_NAMES, new String[]{"как есть", "−3 дБ", "−7 дБ", "−13 дБ"}, now, null, k -> {
            if (k == now) return;
            Project.push();
            Ducking.setPreset(a, k);
            duckChanged();
        });
        if (!a.duckOn) return;
        col.addView(Ui.text(e, Ducking.speechOf(Project.clips, Project.audios, Project.total()).isEmpty()
                ? "Речи пока нет: создайте субтитры или запишите голос. Без них громкость музыки не меняется."
                : "Речь берётся из слов субтитров и дорожек голоса. У каждой музыкальной дорожки свои настройки.", Kit.CAPTION, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 0));
        col.addView(Kit.secondary(e, duckOpen ? R.drawable.ic_up : R.drawable.ic_down, "Настроить приглушение", v -> {
            duckOpen = !duckOpen;
            e.showPanel("sound");
        }), Ui.lp(e, -2, -2, 0, 6, 0, 0));
        if (!duckOpen) return;
        duckSlider(col, "Уровень музыки под речью", 5, 95, "%", () -> a.duckPct, v -> a.duckPct = v);
        duckSlider(col, "Опускание перед речью", 50, 1000, " мс", () -> a.duckAttackMs, v -> a.duckAttackMs = v);
        duckSlider(col, "Возврат после речи", 100, 2000, " мс", () -> a.duckReleaseMs, v -> a.duckReleaseMs = v);
        duckSlider(col, "Чувствительность к речи", 0, 100, "%", () -> a.duckSens, v -> a.duckSens = v);
        col.addView(Ui.text(e, "Чем выше чувствительность, тем более длинные паузы между словами музыка остаётся тихой.", Kit.CAPTION, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 2, 0, 0));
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
        Kit.choice(col, "Эквалайзер", names, null, now, null, k -> {
            if (k == now) return;
            int[] q = SoundFx.EQ[k];
            Project.push();
            s.eqLow = q[0]; s.eqMid = q[1]; s.eqHigh = q[2];
            changed();
        });
        col.addView(Kit.secondary(e, eqOpen ? R.drawable.ic_up : R.drawable.ic_down, "Точная настройка", v -> {
            eqOpen = !eqOpen;
            e.showPanel("sound");
        }), Ui.lp(e, -2, -2, 0, 8, 0, 0));
        if (eqOpen) {
            col.addView(slider("Низкие, до 150 Гц", -12, 12, 1, " дБ", () -> s.eqLow, v -> s.eqLow = v));
            col.addView(slider("Средние, около 1200 Гц", -12, 12, 1, " дБ", () -> s.eqMid, v -> s.eqMid = v));
            col.addView(slider("Высокие, от 6000 Гц", -12, 12, 1, " дБ", () -> s.eqHigh, v -> s.eqHigh = v));
        }
        col.addView(slider("Шумоподавление", 0, 100, 5, "%", () -> s.noise, v -> s.noise = v), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        col.addView(Ui.text(e, s.noise > 60 ? "Сильное шумоподавление может съедать тихие слова. Послушайте результат." : "Делает тише фон между словами. Сильные значения могут съедать тихие слова.", Kit.CAPTION, s.noise > 60 ? Ui.ACCENT : Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 2, 0, 0));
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
