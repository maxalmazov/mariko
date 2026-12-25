package com.example.autosubs;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Project {
    public static final List<Clip> clips = new ArrayList<>();
    public static final List<AudioItem> audios = new ArrayList<>();
    public static final List<Sticker> stickers = new ArrayList<>();
    public static int origVolPct = 100;
    /** При другой скорости голос остаётся на своей высоте; иначе высота идёт за скоростью, как у магнитофона. */
    public static boolean keepPitch = true;
    /**
     * Точки громкости собственного звука видео. Держатель того же вида, что у дорожек:
     * время от начала ролика, звучит весь ролик (loop), поэтому подходят те же функции и панель.
     */
    public static final AudioItem videoSound = newVideoSound();

    static boolean hasVideoSound() {
        for (Clip c : clips) if (c.hasAudio && !c.photo) return true;
        return false;
    }

    private static AudioItem newVideoSound() {
        AudioItem a = new AudioItem();
        a.name = "Звук видео";
        a.loop = true;
        return a;
    }
    /** Живой стиль субтитров — тот же объект, что у редактора и сцены (null, пока редактор не открыт). В черновик не входит. */
    public static StyleSettings style;
    /** Субтитры в готовом видео (см. TimedText) и язык отдельной дорожки. */
    public static int subMode = TimedText.BURNED;
    public static String subLang = TimedText.LANGS[0];

    public static boolean burn() { return TimedText.burns(subMode); }

    public static int aspectIdx = 0;     // см. OutputSpec.ASPECT_LABELS
    public static int quality = 1080;
    public static int fps = 30;

    /** Флаги для редактора: после экрана настроек нужно обновиться. */
    public static boolean cleared = false;
    public static boolean styleReset = false;
    public static boolean prefsApplied = false;

    /** Где сейчас субтитры: у клипа или у звуковой дорожки, которая их перекрывает. */
    public static final class Ctx {
        public Cue cue;
        public List<Cue> list;
        public long off, len;
        public AudioItem audio;
        public Clip clip;
    }

    /** Дорожка, чьи субтитры показываются в момент t вместо субтитров видео (или null). */
    public static AudioItem subOverride(List<AudioItem> auds, long t) {
        AudioItem r = null;
        for (AudioItem a : auds) if (a.subs && !a.cues.isEmpty() && t >= a.startUs && t < a.startUs + a.durUs) r = a;
        return r;
    }

    public static Cue findCue(List<Cue> list, long local) {
        for (Cue q : list) if (local >= q.startUs && local < q.endUs) return q;
        return null;
    }

    public static Ctx ctxAt(long t) {
        Ctx c = new Ctx();
        AudioItem ov = subOverride(audios, t);
        if (ov != null) {
            c.audio = ov;
            c.list = ov.cues;
            c.off = ov.startUs;
            c.len = ov.durUs;
            c.cue = findCue(ov.cues, t - ov.startUs);
            return c;
        }
        long o = 0;
        for (Clip k : clips) {
            if (t < o + k.durationUs || k == clips.get(clips.size() - 1)) {
                c.clip = k;
                c.list = k.cues;
                c.off = o;
                c.len = k.durationUs;
                c.cue = findCue(k.cues, t - o);
                return c;
            }
            o += k.durationUs;
        }
        return null;
    }

    public static long total() {
        long t = 0;
        for (Clip c : clips) t += c.durationUs;
        return t;
    }

    /** Ширина / высота готового видео. */
    static float aspect() {
        if (clips.isEmpty()) return 16f / 9f;
        return OutputSpec.aspect(clips.get(0).effW(), clips.get(0).effH(), aspectIdx);
    }

    /** Связывает окошки с видео и их звук: время стикера = время дорожки, сирот удаляет. Возвращает true, если что-то изменилось. */
    public static boolean syncOverlays() {
        boolean ch = false;
        long tot = total();
        for (int i = stickers.size() - 1; i >= 0; i--) {
            Sticker s = stickers.get(i);
            if (!StickerStore.isOverlay(s.key)) continue;
            int id = StickerStore.overlayId(s.key);
            AudioItem a = null;
            for (AudioItem x : audios) if (x.id == id) a = x;
            if (a == null) { stickers.remove(i); ch = true; continue; }
            long e = a.loop ? Math.max(tot, a.startUs + 100000L) : a.startUs + a.durUs;
            if (s.startUs != a.startUs || s.endUs != e) { s.startUs = a.startUs; s.endUs = e; ch = true; }
        }
        return ch;
    }

    public static void clearAll() {
        subMode = TimedText.BURNED; subLang = TimedText.LANGS[0];
        videoSound.kfT = new long[0]; videoSound.kfV = new int[0];
        videoSound.eqLow = videoSound.eqMid = videoSound.eqHigh = videoSound.noise = 0;
        keepPitch = true;
        clips.clear();
        audios.clear();
        stickers.clear();
        cleared = true;
        undo.clear();
        redo.clear();
        beginGesture();
    }

    // ---------- отмена действий
    private static final class State {
        Clip c;
        long srcStart, dur;
        float l, t, r, b, speed;
        float[] curve;
        long curveSrc, curveSpan;
        int filter, filterPct, trans, fx, volPct, photoMotion;
        boolean photo, photoFill;
        long motion, motionOff;
        int[] adj;
        Mask mask;
        Framing framing;
        ZoomKey[] zoom;
        long transUs;
        List<Cue> cues;
    }

    private static final class Snap {
        final List<State> states = new ArrayList<>();
        final List<AudioItem> audios = new ArrayList<>();
        final List<Sticker> stickers = new ArrayList<>();
        final List<AudioItem> audioRefs = new ArrayList<>();
        final List<Sticker> stickerRefs = new ArrayList<>();
        long[] vkT; int[] vkV;
        int[] sound;
        int vol, aspect;
        boolean keepPitch;
        StyleSettings style;
        int subMode; String subLang;
    }

    /** Обработка звука видео, кроме готового набора: он хранится у частей. */
    private static int[] soundSet() { return new int[]{videoSound.eqLow, videoSound.eqMid, videoSound.eqHigh, videoSound.noise}; }

    private static final ArrayDeque<Snap> undo = new ArrayDeque<>();

    /** Сколько шагов можно отменить. */
    static int undoSteps() { return undo.size(); }
    public static boolean canUndo() { return !undo.isEmpty(); }

    /** Запоминает состояние проекта перед изменением. */
    /** Вызывается после каждого изменения проекта (для автосохранения черновика). */
    public static volatile Runnable onChange;

    private static final ArrayDeque<Snap> redo = new ArrayDeque<>();

    public static boolean canRedo() { return !redo.isEmpty(); }

    /** Снимок текущего состояния проекта (клипы, субтитры, звук, стикеры). */
    private static Snap capture() {
        Snap sn = new Snap();
        for (Clip c : clips) {
            State st = new State();
            st.c = c;
            st.srcStart = c.srcStartUs;
            st.dur = c.durationUs;
            st.l = c.cropL; st.t = c.cropT; st.r = c.cropR; st.b = c.cropB;
            st.adj = c.adj.clone();
            st.mask = c.mask.copy();
            st.framing = c.framing.copy();   // измерения внутри общие, не копируются
            st.zoom = c.zoomKeys;            // массив не меняется, только заменяется
            st.photo = c.photo; st.photoFill = c.photoFill; st.photoMotion = c.photoMotion; st.motion = c.motionUs; st.motionOff = c.motionOffUs;
            st.curve = c.curve; st.curveSrc = c.curveSrcUs; st.curveSpan = c.curveSpanUs;   // массив кривой не меняется, только заменяется
            st.speed = c.speed; st.filter = c.filter; st.filterPct = c.filterPct; st.trans = c.trans; st.transUs = c.transUs; st.fx = c.fx; st.volPct = c.volPct;
            st.cues = new ArrayList<>();
            for (Cue q : c.cues) st.cues.add(q.copy());
            sn.states.add(st);
        }
        for (AudioItem a : audios) { sn.audioRefs.add(a); sn.audios.add(a.copy()); }
        for (Sticker s : stickers) { sn.stickerRefs.add(s); sn.stickers.add(s.copy()); }
        sn.vkT = videoSound.kfT.clone(); sn.vkV = videoSound.kfV.clone();
        sn.sound = soundSet();
        sn.vol = origVolPct;
        sn.aspect = aspectIdx;
        sn.keepPitch = keepPitch;
        sn.subMode = subMode; sn.subLang = subLang;
        sn.style = style == null ? null : style.copy();
        return sn;
    }

    /** Предел шагов: в длинном проекте каждый снимок тяжёлый (все субтитры со словами). */
    private static int maxSteps() {
        int cues = 0;
        for (Clip c : clips) cues += c.cues.size();
        return cues > 3000 ? 8 : cues > 1200 ? 15 : 25;
    }

    public static void push() {
        Runnable oc = onChange;
        if (oc != null) oc.run();
        undo.push(capture());
        redo.clear();   // новое действие отменяет возможность «повторить»
        int max = maxSteps();
        while (undo.size() > max) undo.removeLast();
    }

    // Непрерывное действие (движение ползунка, жест) — не больше одного шага отмены.
    private static Snap gesture;
    private static List<Snap> gestureUndo, gestureRedo;

    /** Начало движения: шаг появится только при первом изменении. */
    public static void beginGesture() { gesture = null; gestureUndo = gestureRedo = null; }

    /** Вызывать перед каждым изменением внутри движения: шаг запоминается один раз. */
    public static void gestureStep() {
        if (gesture != null) return;
        List<Snap> u = new ArrayList<>(undo), r = new ArrayList<>(redo);
        push();
        gesture = undo.peek();
        gestureUndo = u;
        gestureRedo = r;
    }

    /** Конец движения: если всё вернулось к исходному, шаг убирается, а «повторить» остаётся доступным. */
    public static void endGesture() {
        if (gesture != null && undo.peek() == gesture && same(gesture, capture())) {
            undo.clear(); undo.addAll(gestureUndo);
            redo.clear(); redo.addAll(gestureRedo);
        }
        beginGesture();
    }

    /** Состояние проекта в точности то же, что в снимке: действие ничего не изменило. */
    private static boolean same(Snap x, Snap y) {
        if (x.vol != y.vol || x.aspect != y.aspect || x.keepPitch != y.keepPitch) return false;
        if (x.subMode != y.subMode || !x.subLang.equals(y.subLang)) return false;
        if ((x.style == null) != (y.style == null) || (x.style != null && !x.style.same(y.style))) return false;
        if (!Arrays.equals(x.sound, y.sound)) return false;
        if (!Arrays.equals(x.vkT, y.vkT) || !Arrays.equals(x.vkV, y.vkV)) return false;
        if (!x.audioRefs.equals(y.audioRefs) || !x.stickerRefs.equals(y.stickerRefs) || x.states.size() != y.states.size()) return false;
        for (int i = 0; i < x.states.size(); i++) {
            State a = x.states.get(i), b = y.states.get(i);
            if (a.c != b.c || a.srcStart != b.srcStart || a.dur != b.dur || a.l != b.l || a.t != b.t || a.r != b.r || a.b != b.b || a.speed != b.speed
                    || !Arrays.equals(a.curve, b.curve) || a.curveSrc != b.curveSrc || a.curveSpan != b.curveSpan
                    || a.filter != b.filter || a.filterPct != b.filterPct || a.trans != b.trans || a.fx != b.fx || a.volPct != b.volPct || a.transUs != b.transUs
                    || a.photo != b.photo || a.photoFill != b.photoFill || a.photoMotion != b.photoMotion || a.motion != b.motion || a.motionOff != b.motionOff
                    || !Arrays.equals(a.adj, b.adj) || !a.mask.equals(b.mask) || !a.framing.same(b.framing) || !Arrays.equals(a.zoom, b.zoom) || !Cue.same(a.cues, b.cues)) return false;
        }
        for (int i = 0; i < x.audios.size(); i++) if (!x.audios.get(i).same(y.audios.get(i))) return false;
        for (int i = 0; i < x.stickers.size(); i++) if (!x.stickers.get(i).same(y.stickers.get(i))) return false;
        return true;
    }

    private static void apply(Snap sn) {
        beginGesture();
        clips.clear();
        for (State st : sn.states) {
            Clip c = st.c;
            if (c.srcStartUs != st.srcStart || c.durationUs != st.dur || c.speed != st.speed) c.dropPcm();
            c.srcStartUs = st.srcStart;
            c.durationUs = st.dur;
            c.adj = st.adj.clone();
            c.mask = st.mask.copy();
            c.framing = st.framing.copy();
            c.zoomKeys = st.zoom;
            c.photo = st.photo; c.photoFill = st.photoFill; c.photoMotion = st.photoMotion; c.motionUs = st.motion; c.motionOffUs = st.motionOff;
            c.curve = st.curve; c.curveSrcUs = st.curveSrc; c.curveSpanUs = st.curveSpan;
            c.speed = st.speed; c.filter = st.filter; c.filterPct = st.filterPct; c.trans = st.trans; c.transUs = st.transUs; c.fx = st.fx; c.volPct = st.volPct;
            c.setCrop(st.l, st.t, st.r, st.b);
            c.cues = st.cues;
            clips.add(c);
        }
        videoSound.kfT = sn.vkT.clone(); videoSound.kfV = sn.vkV.clone();
        videoSound.eqLow = sn.sound[0]; videoSound.eqMid = sn.sound[1]; videoSound.eqHigh = sn.sound[2]; videoSound.noise = sn.sound[3];
        origVolPct = sn.vol;
        aspectIdx = sn.aspect;
        keepPitch = sn.keepPitch;
        subMode = sn.subMode; subLang = sn.subLang;
        if (style != null && sn.style != null) style.set(sn.style);
        audios.clear();
        for (int i = 0; i < sn.audioRefs.size(); i++) {
            AudioItem a = sn.audioRefs.get(i);
            a.restore(sn.audios.get(i));
            audios.add(a);
        }
        stickers.clear();
        for (int i = 0; i < sn.stickerRefs.size(); i++) {
            Sticker s = sn.stickerRefs.get(i), o = sn.stickers.get(i);
            s.key = o.key;   // текст и оформление надписи, форма окошка
            s.startUs = o.startUs; s.endUs = o.endUs; s.cx = o.cx; s.cy = o.cy; s.scale = o.scale; s.rot = o.rot; s.anim = o.anim; s.appear = o.appear; s.appearUs = o.appearUs; s.alpha = o.alpha;
            s.keys.clear(); s.keys.addAll(o.keys);
            stickers.add(s);
        }
    }

    /** Отменить: текущее состояние уходит в «повторить». */
    public static boolean pop() {
        if (undo.isEmpty()) return false;
        redo.push(capture());
        apply(undo.pop());
        Runnable oc = onChange;
        if (oc != null) oc.run();
        return true;
    }

    /** Повторить отменённое: текущее состояние уходит обратно в «отменить». */
    public static boolean redo() {
        if (redo.isEmpty()) return false;
        undo.push(capture());
        apply(redo.pop());
        Runnable oc = onChange;
        if (oc != null) oc.run();
        return true;
    }

    /** Состояние до режима, в котором правят картинку: закрыли — всё как было, приняли — один шаг отмены. */
    static final class Mark {
        private Snap state;
        private List<Snap> undo, redo;
    }

    static Mark mark() {
        Mark m = new Mark();
        m.state = capture();
        m.undo = new ArrayList<>(undo);
        m.redo = new ArrayList<>(redo);
        return m;
    }

    private static void history(Mark m) {
        beginGesture();
        undo.clear(); undo.addAll(m.undo);
        redo.clear(); redo.addAll(m.redo);
    }

    /** Все изменения после отметки становятся одним шагом. @return false, если проект остался прежним */
    static boolean keep(Mark m) {
        boolean changed = !same(m.state, capture());
        history(m);
        if (changed) {
            undo.push(m.state);
            redo.clear();
            int max = maxSteps();
            while (undo.size() > max) undo.removeLast();
        }
        return changed;
    }

    /** Проект и история отмены в точности такие, как при отметке. */
    static void revert(Mark m) {
        apply(m.state);
        history(m);
        Runnable oc = onChange;
        if (oc != null) oc.run();
    }

    /** Файлы фото открытого проекта и всех шагов отмены: удалять их нельзя. Только с главного потока. */
    static java.util.Set<String> photoFiles() {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (Clip c : clips) addPhoto(out, c);
        List<Snap> all = new ArrayList<>(undo);
        all.addAll(redo);
        if (gestureUndo != null) all.addAll(gestureUndo);
        if (gestureRedo != null) all.addAll(gestureRedo);
        for (Sticker s : stickers) addPhoto(out, s);
        for (Snap s : all) {
            for (State st : s.states) addPhoto(out, st.c);
            for (Sticker q : s.stickers) addPhoto(out, q);
        }
        return out;
    }

    private static void addPhoto(java.util.Set<String> out, Sticker s) { if (StickerStore.isPhoto(s.key)) out.add(s.key.substring(s.key.lastIndexOf('/') + 1)); }

    private static void addPhoto(java.util.Set<String> out, Clip c) {
        if (c.photo && c.uri != null) out.add(String.valueOf(c.uri).substring(String.valueOf(c.uri).lastIndexOf('/') + 1));
    }

    public static void clearUndo() { undo.clear(); redo.clear(); beginGesture(); }

    private Project() {}
}
