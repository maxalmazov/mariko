package com.example.autosubs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Автоприближение по фразам: одни фразы показаны ближе, другие в обычном размере. Правила общие с iOS
 * (docs/keywords-and-zoom.md там), общие примеры — tests/jvm/cases/zoom.json. Время здесь в секундах, как в правилах.
 */
final class AutoZoom {
    private AutoZoom() { }

    static final double[] STRENGTHS = {1.1, 1.2, 1.3};
    /** Часто, обычно, редко: сколько секунд между концом одной смены и началом следующей. */
    static final double[] SPACINGS = {1.5, 4, 7};
    /** Плавная смена, секунды таймлайна. */
    static final double GLIDE = 0.4;
    /** Такая пауза между словами начинает новую фразу. */
    static final double PAUSE = 0.3;
    /** Середина приближения, когда лица нет. */
    static final double CX = 0.5, CY = 0.45;
    private static final double E = 1e-6;

    static final class Settings {
        double strength = STRENGTHS[1], spacing = SPACINGS[1];
        boolean smooth = true;
    }

    /** Смена размера: секунды от начала части; начало и конец равны, если картинка меняется сразу. */
    static final class Change {
        double start, end;
        final boolean closer;

        Change(double start, double end, boolean closer) {
            this.start = start;
            this.end = end;
            this.closer = closer;
        }
    }

    static final class Plan {
        /** Как часть начинается; null — точка в начале не нужна. */
        Boolean entry;
        final List<Change> changes = new ArrayList<>();
    }

    private static final class Word {
        double start, before;
        boolean phrase;
    }

    /** Сказанные слова по порядку. Фразу начинает строка и слово после паузы. */
    private static List<Word> words(List<Cue> cues) {
        List<Cue> sorted = new ArrayList<>(cues);
        sorted.sort((a, b) -> Long.compare(a.startUs, b.startUs));
        List<Word> out = new ArrayList<>();
        double before = 0;
        for (Cue q : sorted) {
            String[] w = Cue.words(q.text);
            long[] st = q.wordStarts();
            double from = q.startUs / 1e6, to = q.endUs / 1e6;
            for (int k = 0; k < w.length; k++) {
                double s = st[k] / 1e6, next = k + 1 < w.length ? st[k + 1] / 1e6 : to;
                double e = Math.max(s, Math.min(Math.min(next, to), s + SmartCut.wordLenUs(w[k]) / 1e6));
                if (s >= from - 0.06 && s < to) {   // строка на стыке стоит в обеих частях: слова вне её времени здесь не звучат
                    Word x = new Word();
                    x.start = Math.max(s, before);
                    x.phrase = k == 0 || x.start - before >= PAUSE;
                    x.before = before;
                    out.add(x);
                }
                before = Math.max(before, e);
            }
        }
        return out;
    }

    /** Когда меняется размер. Части идут подряд от нуля, строки — в том же времени. Точки, поставленные рукой, остаются. */
    static List<Plan> plan(List<Clip> clips, List<Cue> cues, Settings set) {
        double spacing = Math.max(SPACINGS[0], set.spacing), total = 0, begin = 0, last = 0;
        List<Word> words = words(cues);
        for (Clip c : clips) total += c.durationUs / 1e6;
        List<Plan> out = new ArrayList<>();
        boolean closer = false;
        for (int n = 0; n < clips.size(); n++) {
            Clip c = clips.get(n);
            double end = begin + c.durationUs / 1e6;
            Plan p = new Plan();
            out.add(p);
            if (c.photo) {   // у фото своё движение: после него всё начинается заново
                closer = false;
                last = begin = end;
                continue;
            }
            ZoomKey hand = null;
            for (ZoomKey k : c.zoomKeys) if (!k.auto) hand = k;
            if (hand != null) {
                closer = hand.closer();
                last = Math.max(last, begin + c.map().localAt(hand.us) / 1e6);
            }
            boolean entry = closer;
            for (int i = 1; i < words.size(); i++) {   // первая фраза всегда в обычном размере
                Word w = words.get(i);
                if (!w.phrase || w.start < begin || w.start >= end) continue;
                Change x;
                if (n > 0 && hand == null && p.changes.isEmpty() && w.before <= begin + E && w.start - begin < GLIDE) x = new Change(begin, begin, !closer);   // стык частей — самое естественное место
                else if (set.smooth) {
                    double s = Math.max(w.before, w.start - GLIDE);   // движение занимает паузу перед фразой, насколько она есть
                    x = new Change(s, s + GLIDE, !closer);
                } else x = new Change(w.start, w.start, !closer);
                if (x.start < begin || x.end > end || x.start - last < spacing - E || total - x.end < SPACINGS[0] - E) continue;
                closer = !closer;
                last = x.end;
                if (x.start == begin && x.end == begin) entry = closer;
                else {
                    x.start -= begin;
                    x.end -= begin;
                    p.changes.add(x);
                }
            }
            if (hand == null && (entry || !p.changes.isEmpty())) p.entry = entry;
            if (hand != null && p.changes.isEmpty()) closer = ZoomPoints.at(c, c.durationUs).zoom() > 1.02;
            last = Math.min(last, end);   // точка, спрятанная за концом части, следующие части не задерживает
            begin = end;
        }
        return out;
    }

    interface Center {
        /** Середина приближения {x, y} в этом месте файла или null. */
        double[] at(long us) throws Exception;
    }

    /** Места файла, где картинка становится ближе: лица ищем только там. */
    static List<Long> closerAt(Plan p, Clip c) {
        List<Long> l = new ArrayList<>();
        if (Boolean.TRUE.equals(p.entry)) l.add(c.map().source(0));
        for (Change x : p.changes) if (x.closer) l.add(c.map().source(Math.round(x.end * 1e6)));
        return l;
    }

    /** Точки части: поставленные рукой и новые автоматические. */
    static ZoomKey[] keys(Plan p, Clip c, Settings set, Center center) throws Exception {
        if (c.photo) return c.zoomKeys;
        List<ZoomKey> l = new ArrayList<>();
        for (ZoomKey k : c.zoomKeys) if (!k.auto) l.add(k);
        if (p.entry != null) l.add(key(c.map().source(0), p.entry, 0, set, center));
        for (Change x : p.changes) {
            long at = c.map().source(Math.round(x.end * 1e6));
            l.add(key(at, x.closer, at - c.map().source(Math.round(x.start * 1e6)), set, center));
        }
        l.sort((a, b) -> Long.compare(a.us, b.us));
        ZoomKey[] a = l.toArray(ZoomKey.NONE);
        return Arrays.equals(a, c.zoomKeys) ? c.zoomKeys : a;
    }

    private static ZoomKey key(long us, boolean closer, long travel, Settings set, Center center) throws Exception {
        if (!closer) return new ZoomKey(us, 1, 0.5, 0.5, travel, true);
        double[] m = center.at(us);
        ZoomWindow w = new ZoomWindow(set.strength, m == null ? CX : m[0], m == null ? CY : m[1]);   // запоминаем то место, которое видно на самом деле
        return new ZoomKey(us, set.strength, w.cx(), w.cy(), travel, true);
    }

    static final long LOOK_BEFORE = 350_000, LOOK_AFTER = 1_200_000;

    /** Середина самого заметного лица около места us, в долях картинки, которую часть показывает там без приближения; null — лица нет. */
    static double[] face(FaceTrack faces, Clip c, long us, double aspect) {
        if (faces == null) return null;
        Clip plain = c.duplicate();
        plain.zoomKeys = ZoomKey.NONE;
        MovingFrame m = MovingFrame.of(plain, aspect);
        double[] r = m == null ? new double[]{c.cropL, c.cropT, c.cropR, c.cropB} : m.at(us);
        double[] best = null;
        for (Reframe.Sample s : faces.inside(r[0], r[1], r[2], r[3])) {
            if (s.us < us - LOOK_BEFORE || s.us > us + LOOK_AFTER) continue;
            for (double[] f : s.faces) if (best == null || Reframe.prominence(f) > Reframe.prominence(best)) best = f;
        }
        return best == null ? null : new double[]{best[0] + best[2] / 2, best[1] + best[3] / 2};
    }

    /** Все строки проекта в порядке показа, со временем слов; дорожка с субтитрами закрывает субтитры видео. */
    static List<Cue> shown(List<Clip> clips, List<AudioItem> audios) {
        List<Cue> out = new ArrayList<>();
        long off = 0;
        for (Clip c : clips) {
            for (Cue q : c.cues) if (Project.subOverride(audios, off + (q.startUs + q.endUs) / 2) == null) out.add(moved(q, off));
            off += c.durationUs;
        }
        for (AudioItem a : audios) if (a.subs) for (Cue q : a.cues) out.add(moved(q, a.startUs));
        return out;
    }

    private static Cue moved(Cue q, long by) {
        Cue c = q.copy();
        c.shift(by);
        return c;
    }

    /** Часть c осталась такой же, какой была, когда сняли копию was. */
    static boolean untouched(Clip c, Clip was) {
        return c.uri.equals(was.uri) && c.srcStartUs == was.srcStartUs && c.durationUs == was.durationUs && c.speed == was.speed && c.curve == was.curve
                && c.curveSrcUs == was.curveSrcUs && c.curveSpanUs == was.curveSpanUs && c.zoomKeys == was.zoomKeys && c.framing.same(was.framing)
                && c.cropL == was.cropL && c.cropT == was.cropT && c.cropR == was.cropR && c.cropB == was.cropB && Cue.same(c.cues, was.cues);
    }

    /** Строки, видные над частями [from, to) таймлайна, во времени от from. */
    static List<Cue> over(List<Cue> shown, long from, long to) {
        List<Cue> l = new ArrayList<>();
        for (Cue q : shown) {
            if (q.endUs <= from || q.startUs >= to) continue;
            Cue c = q.copy();
            c.startUs = Math.max(from, c.startUs);
            c.endUs = Math.min(to, c.endUs);
            c.shift(-from);
            l.add(c);
        }
        return l;
    }
}
