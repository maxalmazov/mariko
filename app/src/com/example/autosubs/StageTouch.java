package com.example.autosubs;

/** Что делают касания видео: выбор, перемещение слоёв и субтитра, сравнение «без эффекта». */
final class StageTouch implements StageView.Callback {
    private final EditorActivity e;
    private Runnable back;

    StageTouch(EditorActivity e) { this.e = e; }

    @Override public void onTap() { e.togglePlay(); }

    private void pause() {
        e.player.pause();
        e.updatePlayUi();
    }

    /** Выбранное касанием на видео собираются двигать: панель открывается свёрнутой. */
    private void open(boolean fresh, Runnable show) {
        pause();
        show.run();
        if (fresh) e.foldPanel(true);
    }

    @Override public void onSubtitleTap() {
        if ("captions".equals(e.panel) || "style".equals(e.panel)) pause();
        else open(true, () -> e.switchTo("captions"));
    }

    @Override public void onStickerTap(Sticker st) { open(st != e.selSticker || e.panel == null, () -> e.selectSticker(st)); }

    @Override public void onStickerStart(Sticker st) {
        Project.push();
        e.updateUndoUi();
        Spotlight.hold(e.messageAnchor());
    }

    @Override public void onStickerChanged(Sticker st) {
        if (!st.keys.isEmpty()) st.setKey(e.posUs - st.startUs);
        e.timeline.invalidate();
    }

    @Override public void onStickerDragEnd(Sticker st) {
        Spotlight.release();
        e.timeline.invalidate();
        e.scheduleAutosave();
    }

    @Override public void onTransformStart() {   // до первого изменения стиля пальцами
        Project.beginGesture();
        Project.gestureStep();
        e.updateUndoUi();
        Spotlight.hold(e.messageAnchor());
    }

    @Override public void onTransforming() { }

    @Override public void onDragEnd() {
        Spotlight.release();
        e.endSettingsGesture();
        e.styleMoved();
    }

    @Override public void onChosen(Sticker st, boolean text) { if (e.focus.tool() instanceof ArrangeTool) ((ArrangeTool) e.focus.tool()).choose(st, text); }

    /** Эффект убирается только на экране: пока палец держат, проект не сохраняется. */
    @Override public boolean onCompare(boolean on) {
        if (on) {
            SectionPanel p = e.focus.on() ? null : e.section(e.panel);
            back = p == null ? null : p.without();
            if (back == null) return false;
            e.stage.ov.announceForAccessibility("Без эффекта");
        } else {
            if (back == null) return false;
            back.run();
            back = null;
        }
        e.lookChanged();
        return true;
    }

    /** Идёт сравнение. */
    boolean comparing() { return back != null; }

    /** Экран уходит: эффект на месте в любом случае. */
    void stop() { if (back != null) onCompare(false); }
}
