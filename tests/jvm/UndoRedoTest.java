package com.example.autosubs;

/** Undo/redo history: redo restores what undo removed; a new edit clears redo. */
public class UndoRedoTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    /** A tool on the large video: closing restores everything, accepting is one step or none. */
    static void focus() {
        Project.clearAll();
        Clip c = new Clip();
        c.durationUs = 5_000_000;
        Project.clips.add(c);
        Project.push();
        c.speed = 2f;
        Project.push();
        c.volPct = 40;
        Project.pop();                        // one step back, one to repeat
        Project.Mark m = Project.mark();
        Project.push();
        c.mask.kind = Mask.ELLIPSE;
        Project.push();
        c.mask.w = 0.2f;
        Project.revert(m);
        check(!c.mask.on() && c.speed == 2f && Project.undoSteps() == 1 && Project.canRedo(), "closed: the project and both histories are as before");
        Project.redo();
        check(c.volPct == 40, "the step to repeat still works");
        Project.pop();
        m = Project.mark();
        Project.push();
        c.mask.kind = Mask.ELLIPSE;
        Project.push();
        c.mask.w = 0.2f;
        check(Project.keep(m) && Project.undoSteps() == 2 && !Project.canRedo(), "accepted: one step");
        Project.pop();
        check(!c.mask.on() && Project.undoSteps() == 1, "and one step undoes it");
        Project.redo();
        check(c.mask.on() && c.mask.w == 0.2f, "and repeats it");
        m = Project.mark();
        Project.push();
        c.mask.w = 0.4f;
        c.mask.w = 0.2f;
        check(!Project.keep(m) && Project.undoSteps() == 2, "nothing changed: no step");
        Project.clearAll();
    }

    public static void main(String[] a) throws Exception {
        Project.clearAll();
        Clip c = new Clip();
        c.durationUs = 5_000_000;
        Project.clips.add(c);
        c.cues.add(new Cue(0, 1_000_000, "один"));

        Project.push();                       // before edit 1
        c.speed = 2f;
        Project.push();                       // before edit 2
        c.cues.add(new Cue(1_000_000, 2_000_000, "два"));
        check(!Project.canRedo(), "nothing to redo yet");

        check(Project.pop(), "undo edit 2");
        check(c.cues.size() == 1 && c.speed == 2f, "edit 2 undone");
        check(Project.canRedo(), "redo available");
        check(Project.pop(), "undo edit 1");
        check(c.speed == 1f, "edit 1 undone");

        check(Project.redo(), "redo edit 1");
        check(c.speed == 2f && c.cues.size() == 1, "edit 1 back");
        check(Project.redo(), "redo edit 2");
        check(c.cues.size() == 2 && "два".equals(c.cues.get(1).text), "edit 2 back");
        check(!Project.canRedo() && Project.canUndo(), "redo exhausted");

        Project.pop();                        // undo edit 2 again
        Project.push();                       // a new edit
        c.filter = 3;
        check(!Project.canRedo(), "new edit clears redo");
        Project.clearAll();
        check(!Project.canUndo() && !Project.canRedo(), "clear resets history");
        focus();
        stickerKeys();
        soundSettings();
        gestures();
        styleHistory();
        photoHistory();
        processingHistory();
        lookHistory();
        speedHistory();
        framingHistory();
        keywordHistory();
        System.out.println("UndoRedoTest ok: " + ok);
    }

    /** Key words: marks, their emoji and the style come back step by step. */
    static void keywordHistory() {
        Project.clearAll();
        Clip c = new Clip();
        c.durationUs = 5_000_000;
        c.cues.add(new Cue(0, 1_000_000, "one two"));
        Project.clips.add(c);
        StyleSettings was = Project.style;
        Project.style = new StyleSettings();
        Project.push(); c.cues.get(0).setMark(new WordMark(1, null, false));
        Project.push(); c.cues.get(0).setMark(new WordMark(1, "x", false));
        Project.push(); c.cues.get(0).setText("on one two");
        Project.push(); Project.style.keywordPct = 140;
        check(c.cues.get(0).mark(2) != null, "the mark follows its word");
        Project.pop();
        check(Project.style.keywordPct == 100, "the size of key words is undone");
        Project.pop();
        check("x".equals(c.cues.get(0).mark(1).emoji) && c.cues.get(0).text.equals("one two"), "text and mark together");
        Project.pop();
        check(c.cues.get(0).mark(1).emoji == null, "the emoji is undone");
        Project.pop();
        check(c.cues.get(0).marks().isEmpty() && !Project.canUndo(), "and the mark");
        while (Project.redo()) { }
        check("x".equals(c.cues.get(0).mark(2).emoji) && Project.style.keywordPct == 140, "all redone");
        check("x".equals(c.duplicate().cues.get(0).mark(2).emoji), "a copy of the part");
        Project.style = was;
        Project.clearAll();
    }

    /** Stabilization and face following: measurements, settings and the format come back together. */
    static void framingHistory() {
        Project.clearAll();
        Project.aspectIdx = 0;
        Clip c = new Clip();
        c.rawW = 1920; c.rawH = 1080;
        c.durationUs = 5_000_000;
        Project.clips.add(c);
        FaceTrack faces = new FaceTrack(new long[]{0, 300_000}, new int[][]{{1000, 1000, 2000, 2000}, {}});
        Shake shake = new Shake(new long[]{0, 100_000}, new int[]{0, 50}, new int[]{0, -50});
        // the analysis and the switch to 9:16 are one step
        Project.push();
        c.framing.faces = faces; c.framing.follow = true; Project.aspectIdx = 1;
        Project.push();
        c.framing.shake = shake; c.framing.steady = true;
        Project.push();
        c.framing.steadyPct = 40;
        check(Project.pop() && c.framing.steadyPct == Framing.PCT && c.framing.shake == shake, "strength undone, the measurement stays");
        check(Project.pop() && c.framing.shake == null && !c.framing.steady && c.framing.follow, "stabilization undone");
        check(Project.pop() && !c.framing.follow && c.framing.faces == null && Project.aspectIdx == 0, "following and the format undone together");
        check(Project.redo() && c.framing.faces == faces && Project.aspectIdx == 1 && Project.redo() && Project.redo() && c.framing.steadyPct == 40 && c.framing.shake == shake, "redo");
        // the same result measured again adds no step
        Project.clearUndo();
        Project.beginGesture();
        Project.gestureStep();
        c.framing.shake = new Shake(shake.t.clone(), shake.x.clone(), shake.y.clone());
        Project.endGesture();
        check(!Project.canUndo(), "an equal measurement is not a step");
        Project.beginGesture();
        Project.gestureStep();
        c.framing.shiftPct = 10;
        Project.gestureStep();
        c.framing.shiftPct = 12;
        Project.endGesture();
        check(Project.canUndo() && Project.pop() && !Project.canUndo() && c.framing.shiftPct == 0, "one slider move is one step");
        Project.clearAll();
        Project.aspectIdx = 0;
    }

    /** Sticker.key holds the title text and look, and the shape of an overlay window
     *  ("o:id:shape", see StickerStore.overlayKey; that class needs Android, so the key is written out here). */
    static void stickerKeys() {
        Project.clearAll();
        Sticker title = new Sticker();
        TextTitle t = new TextTitle();
        t.text = "Before";
        title.key = t.key();
        String before = title.key;
        Sticker overlay = new Sticker();
        overlay.key = "o:7:0";
        Project.stickers.add(title);
        Project.stickers.add(overlay);

        Project.push();
        TextTitle n = t.copy();
        n.text = "After | two\nlines";
        n.family = "asset:fonts/Lobster-Regular.ttf";
        n.flags = TextTitle.ITALIC;
        n.color = 0xFFFFE600;
        n.outlineColor = 0xFF112233;
        n.boxColor = 0xFF445566;
        n.boxOpacity = 40;
        title.key = n.key();
        String after = title.key;
        Project.push();
        overlay.key = "o:7:2";

        check(Project.pop(), "undo shape");
        check(overlay.key.equals("o:7:0"), "overlay shape undone");
        check(title.key.equals(after), "title untouched by the shape step");
        check(Project.pop(), "undo title");
        check(title.key.equals(before), "title text and look undone");
        check(Project.redo(), "redo title");
        TextTitle r = TextTitle.parse(title.key);
        check(r.text.equals(n.text) && r.family.equals(n.family) && r.flags == n.flags, "title text, font and flags redone");
        check(r.color == n.color && r.outlineColor == n.outlineColor && r.boxColor == n.boxColor && r.boxOpacity == 40, "title colours redone");
        check(Project.redo(), "redo shape");
        check(overlay.key.equals("o:7:2"), "overlay shape redone");
        check(Project.stickers.get(0) == title && Project.stickers.get(1) == overlay, "same sticker objects are kept");
        Project.clearAll();
    }

    static void photoHistory() {
        Project.clearAll();
        Clip p = PhotoMotion.part(android.net.Uri.parse("file:///p/a.img"), "a", 400, 300);
        Project.push();                       // several photos are one step
        Project.clips.add(p);
        Project.clips.add(p.duplicate());
        check(Project.pop() && Project.clips.isEmpty() && Project.redo() && Project.clips.size() == 2, "adding photos");

        Project.push();
        p.photoFill = false; p.photoMotion = PhotoMotion.PAN; p.motionUs = 1_000_000; p.motionOffUs = 5;
        check(Project.pop() && p.photoFill && p.photoMotion == PhotoMotion.ZOOM_IN && p.motionUs == 0 && p.motionOffUs == 0, "photo settings undone");
        check(Project.redo() && !p.photoFill && p.photoMotion == PhotoMotion.PAN && p.motionUs == 1_000_000 && p.motionOffUs == 5, "photo settings redone");
        Project.pop();

        Project.push();
        Project.clips.add(1, p.splitAt(1_000_000));
        check(Project.pop() && Project.clips.size() == 2 && p.durationUs == 4_000_000 && p.motionUs == 0, "split undone with its motion");

        Project.clearUndo();
        Project.beginGesture();               // the length slider
        for (long d = 3_900_000; d >= 2_000_000; d -= 100_000) { Project.gestureStep(); p.trimTo(p.srcStartUs, d); }
        Project.endGesture();
        check(Project.pop() && p.durationUs == 4_000_000 && !Project.canUndo(), "one move is one step");
        Project.beginGesture();
        Project.gestureStep(); PhotoMotion.setLength(p, 1_000_000);
        Project.gestureStep(); PhotoMotion.setLength(p, 4_000_000);
        Project.endGesture();
        check(!Project.canUndo(), "back to the start: no step");

        Project.push();
        Project.subMode = TimedText.TRACK;
        Project.subLang = "eng";
        check(Project.pop() && Project.subMode == TimedText.BURNED && Project.subLang.equals("rus"), "subtitle mode undone");
        check(Project.redo() && Project.subMode == TimedText.TRACK && Project.subLang.equals("eng"), "subtitle mode redone");
        Project.clearAll();
        check(Project.subMode == TimedText.BURNED && Project.subLang.equals("rus"), "a new project starts with burned-in subtitles");
    }

    /** Colour correction of parts and windows. */
    static void lookHistory() {
        Project.clearAll();
        Clip c = new Clip();
        c.durationUs = 5_000_000;
        AudioItem w = new AudioItem();
        w.video = true;
        Project.clips.add(c);
        Project.audios.add(w);
        Project.beginGesture();
        for (int v = 1; v <= 40; v++) { Project.gestureStep(); c.adj[Tone.SHADOWS] = v; }
        Project.endGesture();
        Project.beginGesture();
        Project.gestureStep(); w.adj[Tone.HIGHLIGHTS] = -30;
        Project.endGesture();
        check(Project.pop() && w.adj[Tone.HIGHLIGHTS] == 0 && c.adj[Tone.SHADOWS] == 40, "window correction undone");
        check(Project.pop() && c.adj[Tone.SHADOWS] == 0 && !Project.canUndo(), "one move, one step");
        check(Project.redo() && Project.redo() && w.adj[Tone.HIGHLIGHTS] == -30 && c.adj[Tone.SHADOWS] == 40, "both redone");
        Clip tail = c.splitAt(2_000_000);
        check(tail.adj[Tone.SHADOWS] == 40 && tail.adj != c.adj && c.duplicate().adj[Tone.SHADOWS] == 40, "split and copy carry it");
        // mask: a gesture is one step, going back to the start is none, copies do not share the object
        Project.clearUndo();
        Project.beginGesture();
        for (int v = 1; v <= 30; v++) { Project.gestureStep(); c.mask.kind = Mask.RECT; c.mask.cx = v / 100f; }
        Project.endGesture();
        Project.push(); w.mask.kind = Mask.LINEAR;
        Clip half = c.splitAt(1_000_000);
        half.mask.cx = 0.9f;
        check(c.mask.cx == 0.3f && half.mask.kind == Mask.RECT && Duplicates.window(w, 5_000_000).mask.kind == Mask.LINEAR, "split and copy carry the mask");
        check(Project.pop() && !w.mask.on() && c.mask.cx == 0.3f && Project.pop() && !c.mask.on() && c.mask.cx == 0.5f && !Project.canUndo(), "masks undone");
        check(Project.redo() && c.mask.cx == 0.3f && Project.redo() && w.mask.kind == Mask.LINEAR, "masks redone");
        Project.beginGesture();
        Project.gestureStep(); c.mask.rot = 40;
        Project.gestureStep(); c.mask.rot = 0;
        Project.endGesture();
        Project.pop(); Project.pop();
        check(!Project.canUndo(), "a mask put back leaves no step");
        check(Duplicates.window(w, 5_000_000).adj[Tone.HIGHLIGHTS] == -30, "window copy carries it");
        Project.clearAll();
    }

    static void speedHistory() {
        Project.clearAll();
        Clip c = new Clip();
        c.durationUs = 8_000_000;
        c.cues.add(new Cue(4_000_000, 5_000_000, "слово"));
        Project.clips.add(c);
        Project.push(); c.changeCurve(SpeedCurve.PRESETS[1]);
        long len = c.durationUs, at = c.cues.get(0).startUs;
        Project.push(); Project.clips.add(c.splitAt(3_000_000));
        Project.push(); c.changeCurve(SpeedCurve.PRESETS[2]);
        Project.push(); Project.keepPitch = false;
        check(Project.pop() && Project.keepPitch && Project.pop() && SpeedCurve.preset(c.curve) == 1 && c.durationUs == 3_000_000, "pitch and the second curve undone");
        check(Project.pop() && Project.clips.size() == 1 && c.durationUs == len && c.cues.get(0).startUs == at, "split undone");
        check(Project.pop() && c.curve == null && c.speed == 1f && c.durationUs == 8_000_000 && c.cues.get(0).startUs == 4_000_000, "curve undone");
        while (Project.redo()) { }
        check(!Project.keepPitch && SpeedCurve.preset(c.curve) == 2 && Project.clips.get(1).curve != null, "all redone");
        check(c.duplicate().curve != null && c.duplicate().durationUs == c.durationUs, "copy");
        c.changeCurve(SpeedCurve.PRESETS[0]);
        Project.clearUndo();
        Project.beginGesture();
        Project.gestureStep(); c.changeCurve(c.curve);
        Project.endGesture();
        check(!Project.canUndo(), "the same curve again leaves no step");
        Project.clearAll();
        check(Project.keepPitch, "a new project keeps the pitch");
    }

    static final AudioItem MUSIC = new AudioItem();

    static void sound(int vol, int pct, int attack, int release, int preset) {
        Project.origVolPct = vol;
        MUSIC.duckOn = preset > 0; MUSIC.duckPct = pct; MUSIC.duckAttackMs = attack; MUSIC.duckReleaseMs = release; MUSIC.duckSens = 50 + preset;
        if (!Project.audios.contains(MUSIC)) Project.audios.add(MUSIC);
    }

    static boolean soundIs(int vol, int pct, int attack, int release, int preset) {
        return Project.origVolPct == vol && MUSIC.duckPct == pct && MUSIC.duckAttackMs == attack
                && MUSIC.duckReleaseMs == release && MUSIC.duckOn == preset > 0 && MUSIC.duckSens == 50 + preset;
    }

    static void processing(int low, int mid, int high, int noise) {
        AudioItem v = Project.videoSound;
        v.eqLow = low; v.eqMid = mid; v.eqHigh = high; v.noise = noise;
    }

    /** Equalizer and noise reduction of the video sound and of a track. */
    static void processingHistory() {
        Project.clearAll();
        AudioItem v = Project.videoSound, t = new AudioItem();
        Project.audios.add(t);
        Project.push();
        processing(-4, 3, 2, 60);
        t.eqLow = 5; t.noise = 35;
        check(Project.pop() && v.eqLow == 0 && v.eqMid == 0 && v.eqHigh == 0 && v.noise == 0 && t.eqLow == 0 && t.noise == 0, "processing undone");
        check(Project.redo() && v.eqLow == -4 && v.eqMid == 3 && v.eqHigh == 2 && v.noise == 60 && t.eqLow == 5 && t.noise == 35, "processing redone");
        Project.clearUndo();
        Project.beginGesture();
        Project.gestureStep(); v.noise = 65;
        Project.gestureStep(); v.noise = 60;
        Project.endGesture();
        check(!Project.canUndo(), "a slider put back adds no step");
        Project.clearAll();
        check(v.eqLow == 0 && v.noise == 0, "a new project has no processing");
    }

    /** Original video volume and music ducking. */
    static void soundSettings() {
        Project.clearAll();
        sound(100, 100, 180, 450, 0);
        Project.push();
        Project.origVolPct = 35;
        Project.push();
        sound(35, 22, 120, 350, 3);
        check(Project.pop() && soundIs(35, 100, 180, 450, 0), "ducking undone, volume kept");
        check(Project.pop() && soundIs(100, 100, 180, 450, 0), "video volume undone");
        check(Project.redo() && soundIs(35, 100, 180, 450, 0), "video volume redone");
        check(Project.redo() && soundIs(35, 22, 120, 350, 3), "ducking redone");
        Project.clearAll();
        Project.origVolPct = 100;
    }

    /** One slider move is one step; a move that ends where it began leaves the history alone. */
    static void gestures() {
        Project.clearAll();
        sound(100, 100, 180, 450, 0);
        Project.beginGesture();
        for (int v = 99; v >= 60; v--) { Project.gestureStep(); Project.origVolPct = v; }
        Project.endGesture();
        Project.beginGesture();
        Project.endGesture();                 // touched, not moved
        check(Project.pop() && Project.origVolPct == 100, "the whole move is undone at once");
        check(!Project.canUndo(), "no extra steps");

        Project.beginGesture();               // away and back while redo is available
        Project.gestureStep(); Project.origVolPct = 80;
        Project.gestureStep(); Project.origVolPct = 100;
        Project.endGesture();
        check(!Project.canUndo() && Project.canRedo(), "a move back to the start adds no step and keeps redo");
        check(Project.redo() && Project.origVolPct == 60, "redo still works after it");

        Project.beginGesture();
        Project.gestureStep(); Project.origVolPct = 50;
        Project.endGesture();
        Project.beginGesture();
        Project.gestureStep(); Project.origVolPct = 40;
        Project.endGesture();
        check(Project.pop() && Project.origVolPct == 50 && Project.pop() && Project.origVolPct == 60, "two moves are two steps");
        Project.clearAll();
        Project.origVolPct = 100;
    }

    /** Changes every instance field, so that a field forgotten in set() or same() is caught. */
    static void changeAll(StyleSettings s) throws Exception {
        for (java.lang.reflect.Field f : StyleSettings.class.getFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            StyleSettings was = s.copy();
            if (f.getType() == boolean.class) f.setBoolean(s, !f.getBoolean(s));
            else if (f.getType() == int.class) f.setInt(s, f.getInt(s) + 1);
            else if (f.getType() == float.class) f.setFloat(s, f.getFloat(s) + 1);
            else f.set(s, f.get(s) + "x");
            check(!s.same(was), "same() sees " + f.getName());
        }
    }

    /** Subtitle style: one live object is shared, so undo changes its values and keeps the object. */
    static void styleHistory() throws Exception {
        Project.clearAll();
        StyleSettings live = new StyleSettings();
        Project.style = live;
        StyleSettings first = live.copy();
        Project.push();
        changeAll(live);
        StyleSettings second = live.copy();
        Project.push();
        live.set(new StyleSettings());
        live.textColor = 0xFF00FF00;
        StyleSettings third = live.copy();

        check(Project.pop() && live.same(second), "last style change undone");
        check(Project.pop() && live.same(first), "all style fields undone");
        check(Project.redo() && live.same(second), "all style fields redone");
        check(Project.redo() && live.same(third), "last style change redone");
        check(Project.style == live, "the shared style object is kept");

        Project.clearUndo();
        Project.beginGesture();               // moving the subtitle writes several fields many times
        for (int i = 0; i < 20; i++) { Project.gestureStep(); live.posPct = 30 + i; live.sizePct = 5 + i * 0.1f; }
        Project.endGesture();
        check(Project.pop() && live.same(third) && !Project.canUndo(), "one gesture is one step");
        Project.beginGesture();
        Project.gestureStep(); live.rotDeg = 10;
        Project.gestureStep(); live.set(third);
        Project.endGesture();
        check(!Project.canUndo() && Project.canRedo(), "a gesture back to the start adds no step");

        Project.clearAll();
        check(Project.style == live && live.same(third), "clearing the project keeps the style");
        Project.style = null;                 // history must work before the editor is created
        Project.push();
        check(Project.pop() && Project.redo(), "no style yet");
        Project.clearAll();
    }
}
