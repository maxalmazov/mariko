package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Таймлайн как в видеоредакторах: дорожки движутся под неподвижной линией воспроизведения по центру. */
public class TimelineView extends View {
    public interface Listener {
        void onScrubStart();
        void onScrub(long us);
        void onScrubEnd();
        void onCueTap(Clip clip, Cue cue);
        void onAudioCueTap(AudioItem a, Cue cue);
        void onAddClip();
        void onSeekTap(long us);
        /** Нажатие по части видео: перемотка и открытие инструментов видео. */
        default void onClipTap(long us) { onSeekTap(us); }
        void onEmptyCuesTap();
        /** Начало перетаскивания края части (обрезка прямо на таймлайне). */
        void onTrimStart(Clip c);
        void onTrim(Clip c, long newSrcStartUs, long newDurUs, boolean left);
        void onTrimEnd(Clip c, boolean left);
        /** Долгое нажатие и перетаскивание части: переставить. */
        void onReorder(int from, int to);
        void onItemDragStart();
        void onAudioSelect(AudioItem a);
        void onAudioMoved(AudioItem a);
        void onStickerSelect(Sticker s);
        void onStickerMoved(Sticker s);
        void onOverlaySelect(AudioItem a);
        /** Выбранный субтитр потянули пальцем (края или целиком). */
        void onCueEdited(Cue q);
        void onOverlayTrim(AudioItem a, long newInUs, long newStartUs, long newDurUs);
        void onOverlayTrimEnd(AudioItem a);
        /** Тянут край выбранной звуковой дорожки (время уже изменено). */
        void onAudioTrim(AudioItem a, boolean left);
        void onAudioTrimEnd(AudioItem a);
        void onItemDragEnd();
        /** Нажали на свёрнутую группу дорожек. */
        void onUnfold(int group);
        /** Нажали на подсказку «Нет звука». */
        void onEmptySoundTap();
        /** Можно ли тянуть точки громкости звука видео (открыта вкладка «Звук»). */
        default boolean videoKeysEditable() { return false; }
        /** Часть, чьи точки приближения видны и двигаются, или null. */
        default Clip zoomClip() { return null; }
        /** Точку приближения тянут (время уже изменено). */
        default void onZoomMoved() { }
    }

    private Listener listener;
    private long posUs;
    private float pxPerSec = 60f;
    private Cue active;
    public AudioItem selAudio;
    public Sticker selSticker;
    /** Цвета дорожек, одни и те же на Android и iOS (docs/design.md, раздел 8). */
    static final int CUE = 0xFF3C4A7A, WINDOW = 0xFF7B4DFF, STICKER = 0xFFFF8A1F, TITLE = 0xFF3A7BD5, MUSIC = 0xFF1F7A6B, VOICE = 0xFFE5484D, PAUSE = 0xFFFFA23A, FILLER = 0xFFFFE600;
    // перетаскивание
    private final Runnable longPress = this::beginLongPress;
    private int dragKind;                // 0 нет, 1 часть видео, 2 звук, 3 стикер
    private Clip dragClip;
    private int dragFrom, dragTo;
    private float dragX, dragGrab;
    private AudioItem dragAudio;
    private Sticker dragSticker;
    private long dragItemStart0;
    private float dragDownX;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF tile = new RectF();
    private final Path clipPath = new Path();
    private final ScaleGestureDetector sgd;
    private final float slop, dp;
    private boolean moved, scaling;
    private Clip trimClip, trimClipOrig;
    private boolean trimLeft;
    private float downX, downY, lastX;

    public TimelineView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        tp.setTextSize(Kit.CAPTION * dp);
        sgd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                pxPerSec = Math.max(12f, Math.min(500f, pxPerSec * d.getScaleFactor()));
                invalidate();
                return true;
            }
        });
    }

    public void setListener(Listener l) { listener = l; }

    public void setPos(long us) {
        posUs = us;
        invalidate();
    }

    public void setActiveCue(Cue c) {
        if (c != active) {
            active = c;
            invalidate();
        }
    }

    /** Список дорожек или стикеров изменился: пересчитать высоту. */
    public void refreshLanes() {
        requestLayout();
        invalidate();
    }

    public void setSelection(AudioItem a, Sticker s) {
        selAudio = a;
        selSticker = s;
        invalidate();
    }

    private int[] lanes(List<long[]> iv) {
        int[] lane = new int[iv.size()];
        List<Long> ends = new ArrayList<>();
        for (int i = 0; i < iv.size(); i++) {
            int l = 0;
            while (l < ends.size() && ends.get(l) > iv.get(i)[0]) l++;
            if (l == ends.size()) ends.add(iv.get(i)[1]); else ends.set(l, iv.get(i)[1]);
            lane[i] = l;
        }
        return lane;
    }

    /** Строки звука или окошек: у остальных элементов −1. */
    private int[] audioLaneOf(boolean video) {
        List<long[]> iv = new ArrayList<>();
        List<Integer> idx = new ArrayList<>();
        long total = total();
        for (int i = 0; i < Project.audios.size(); i++) {
            AudioItem a = Project.audios.get(i);
            if (a.video != video) continue;
            idx.add(i);
            iv.add(new long[]{a.startUs, a.endUs(total)});
        }
        int[] sub = lanes(iv);
        int[] out = new int[Project.audios.size()];
        java.util.Arrays.fill(out, -1);
        for (int k = 0; k < idx.size(); k++) out[idx.get(k)] = sub[k];
        return out;
    }

    /** Строки стикеров или текстов; остальные элементы — −1. */
    private int[] stickerLane(boolean titles) {
        List<long[]> iv = new ArrayList<>();
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < Project.stickers.size(); i++) {
            Sticker st = Project.stickers.get(i);
            if (StickerStore.isOverlay(st.key) || TextTitle.is(st.key) != titles) continue;
            idx.add(i);
            iv.add(new long[]{st.startUs, st.endUs});
        }
        int[] sub = lanes(iv);
        int[] out = new int[Project.stickers.size()];
        java.util.Arrays.fill(out, -1);
        for (int k = 0; k < idx.size(); k++) out[idx.get(k)] = sub[k];
        return out;
    }

    /** Строка каждого элемента и место групп. Пересчитывается перед рисованием, измерением и касанием. */
    private final LaneLayout lay = new LaneLayout();
    private int[] ovLane = {}, auLane = {}, stLane = {}, tiLane = {};
    /** Свёрнутые группы дорожек, бит на группу (см. LaneLayout). */
    private int foldMask;
    /** На маленьком экране открыта панель: дорожки компактные, свёрнутые не видны вовсе, подсказок нет. */
    private boolean tight;
    /** Видна дорожка субтитров. */
    private boolean subs = true;

    void setFolded(int mask, boolean small, boolean cues) {
        if (mask == foldMask && small == tight && cues == subs) return;
        foldMask = mask;
        tight = small;
        subs = cues;
        refreshLanes();
    }

    private void layoutLanes() {
        ovLane = audioLaneOf(true);
        auLane = audioLaneOf(false);
        stLane = stickerLane(false);
        tiLane = stickerLane(true);
        int[] used = {maxOf(ovLane) + 1, maxOf(stLane) + 1, maxOf(tiLane) + 1, maxOf(auLane) + 1};
        lay.set(subs ? subY() + subH() + 6 * dp : subY(), dp, ovH(), laneH(), foldMask, used, new boolean[]{false, false, false, !tight && !Project.clips.isEmpty()}, tight);
    }

    static int groupOf(Sticker st) { return TextTitle.is(st.key) ? LaneLayout.TITLES : LaneLayout.STICKERS; }

    private static int colorOf(Sticker st) { return TextTitle.is(st.key) ? TITLE : STICKER; }

    private static int colorOf(AudioItem a) { return a.video ? WINDOW : a.voice ? VOICE : MUSIC; }

    private int laneOf(int i) { return Math.max(stLane[i], tiLane[i]); }

    private static int maxOf(int[] a) {
        int m = -1;
        for (int v : a) m = Math.max(m, v);
        return m;
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        layoutLanes();
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(lay.bottom + 3 * dp));
    }

    /** Часть, у которой видны ручки обрезки: пока тянут край — она, иначе та, что под линией. */
    private Clip selectedClip() {
        if (trimClip != null) return trimClip;
        if (Project.clips.isEmpty()) return null;
        long o = 0;
        for (Clip c : Project.clips) {
            o += c.durationUs;
            if (posUs < o) return c;
        }
        return Project.clips.get(Project.clips.size() - 1);
    }

    private long offsetOf(Clip target) {
        long o = 0;
        for (Clip c : Project.clips) {
            if (c == target) return o;
            o += c.durationUs;
        }
        return 0;
    }

    private long total() {
        long t = 0;
        for (Clip c : Project.clips) t += c.durationUs;
        return t;
    }

    private float xOf(long us) {
        return getWidth() / 2f + (us - posUs) * pxPerSec / 1e6f;
    }

    /** Разметка речи на дорожке субтитров: паузы (по промежуткам между субтитрами) и слова-паразиты. */
    boolean showPauses = true, showFillers = true;
    private long pauseUs = TimelineOptions.PAUSE * 100_000L;

    /** Паузы короче не отмечаются. */
    void setPause(long us) {
        if (us == pauseUs) return;
        pauseUs = us;
        speechSig = Long.MIN_VALUE;
    }

    private long speechSig = Long.MIN_VALUE;
    private final ArrayList<long[]> pauses = new ArrayList<>(), fillers = new ArrayList<>();
    private static final java.util.Set<String> STRONG = new java.util.HashSet<>(java.util.Arrays.asList(SmartCut.FILLERS));

    /** Пересчитывает разметку, только когда изменились субтитры или части (дёшево сверяется каждый кадр). */
    private void updateSpeechMarks() {
        long sig = 17;
        for (Clip c : Project.clips) {
            sig = sig * 31 + c.durationUs + c.cues.size();
            for (Cue q : c.cues) sig = sig * 31 + q.startUs + q.endUs * 7 + q.text.hashCode();
        }
        if (sig == speechSig) return;
        speechSig = sig;
        pauses.clear();
        fillers.clear();
        long off = 0;
        for (Clip c : Project.clips) {
            long prevEnd = -1;
            for (Cue q : c.cues) {
                if (prevEnd >= 0 && q.startUs - prevEnd >= pauseUs) pauses.add(new long[]{off + prevEnd, off + q.startUs});
                prevEnd = Math.max(prevEnd, q.endUs);
            }
            for (SmartCut.Hit h : SmartCut.findFillers(c.cues, STRONG)) fillers.add(new long[]{off + h.startUs, off + h.endUs});
            off += c.durationUs;
        }
    }

    private void drawSpeechMarks(Canvas cv, int w) {
        updateSpeechMarks();
        float top = subY(), bot = subY() + subH();
        if (showPauses) for (long[] pz : pauses) {
            float x0 = xOf(pz[0]), x1 = xOf(pz[1]);
            if (x1 < 0 || x0 > w) continue;
            r.set(x0 + 2 * dp, top + subH() * 0.3f, x1 - 2 * dp, bot - subH() * 0.3f);
            if (r.width() < 2 * dp) continue;
            p.setColor(PAUSE & 0x00FFFFFF | 0x33000000);
            cv.drawRoundRect(r, 4 * dp, 4 * dp, p);
            if (r.width() > 44 * dp) {
                tp.setColor(PAUSE & 0x00FFFFFF | 0xCC000000);
                cv.drawText("пауза " + String.format(java.util.Locale.ROOT, "%.1f", (pz[1] - pz[0]) / 1e6).replace('.', ',') + " с", r.left + 4 * dp, r.centerY() + 4 * dp, tp);
            }
        }
        p.setColor(FILLER);
        if (showFillers) for (long[] f : fillers) {
            float x0 = xOf(f[0]), x1 = xOf(f[1]);
            if (x1 < 0 || x0 > w) continue;
            cv.drawRoundRect(x0, top - 1 * dp, Math.max(x0 + 3 * dp, x1), top + 2.5f * dp, dp, dp, p);
        }
    }

    /** Показывать огибающую звука на дорожках. */
    boolean showWave = true;
    private final RectF waveRect = new RectF();
    private final Path fadePath = new Path();
    private final Path keyPath = new Path();
    private final RectF vkRect = new RectF();

    /** Линия точек громкости поверх дорожки: верх — 100 %, низ — тишина. */
    private void drawVolumeKeys(Canvas cv, AudioItem a, RectF r, float x0) {
        float top = r.top + 4 * dp, h = r.height() - 8 * dp;
        keyPath.reset();
        keyPath.moveTo(r.left, top + h * (1f - a.kfV[0] / 100f));
        for (int i = 0; i < a.kfT.length; i++) keyPath.lineTo(x0 + a.kfT[i] * pxPerSec / 1e6f, top + h * (1f - a.kfV[i] / 100f));
        keyPath.lineTo(r.right, top + h * (1f - a.kfV[a.kfV.length - 1] / 100f));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * dp);
        p.setColor(0xFFFFD54F);
        cv.drawPath(keyPath, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < a.kfT.length; i++) cv.drawCircle(x0 + a.kfT[i] * pxPerSec / 1e6f, top + h * (1f - a.kfV[i] / 100f), 3.5f * dp, p);
    }

    /**
     * Огибающая звука столбиками через 2 dp. x0 — где на экране начало элемента, src переводит
     * время от его начала во время исходного файла, loopUs > 0 — дорожка повторяется с таким периодом.
     */
    private void drawWave(Canvas cv, WaveData wd, RectF box, float x0, java.util.function.LongUnaryOperator src, long loopUs, int color, boolean fromBottom) {
        if (wd == null || box.width() < 2) return;
        float step = 2 * dp;
        float from = Math.max(box.left, 0), to = Math.min(box.right, getWidth());
        float h = box.height();
        p.setColor(color);
        float usPerPx = 1e6f / pxPerSec;
        for (float x = from; x < to; x += step) {
            long l0 = (long) ((x - x0) * usPerPx), l1 = (long) ((x + step - x0) * usPerPx);
            if (loopUs > 0) {
                l0 %= loopUs;
                l1 = l0 + (long) (step * usPerPx);
            }
            long s0 = src.applyAsLong(l0), s1 = src.applyAsLong(l1);
            float v = wd.peak(s0, s1) / 255f;
            if (v <= 0.02f) continue;
            float bh = Math.max(1 * dp, v * h);
            if (fromBottom) cv.drawRect(x, box.bottom - bh, x + step * 0.6f, box.bottom, p);
            else cv.drawRect(x, box.centerY() - bh / 2, x + step * 0.6f, box.centerY() + bh / 2, p);
        }
    }

    // геометрия дорожек
    private float rulerH() { return 22 * dp; }
    private float clipY() { return rulerH() + 4 * dp; }
    /** Высота дорожек: 0,75 — компактно, 1 — обычно, 1,4 — крупно (выбирается ручкой над таймлайном). */
    private float trackScale = 1f;

    void setTrackScale(float s) {
        if (Math.abs(s - trackScale) < 0.001f) return;
        trackScale = s;
        requestLayout();
        invalidate();
    }

    float trackScale() { return trackScale; }

    private float scale() { return tight ? Math.min(trackScale, 0.72f) : trackScale; }
    private float clipH() { return 52 * dp * scale(); }
    private float subY() { return clipY() + clipH() + 6 * dp; }
    private float subH() { return 28 * dp * Math.max(0.85f, scale()); }
    private float ovH() { return 40 * dp * scale(); }
    private float laneH() { return 22 * dp * Math.max(0.85f, scale()); }
    @Override
    protected void onDraw(Canvas cv) {
        layoutLanes();
        int w = getWidth();
        cv.drawColor(Ui.BG);
        long total = total();

        // линейка
        double[] steps = {0.1, 0.2, 0.5, 1, 2, 5, 10, 15, 30, 60, 120, 300, 600};
        double step = steps[steps.length - 1];
        for (double s : steps) {
            if (s * pxPerSec >= 56 * dp) {
                step = s;
                break;
            }
        }
        double startSec = Math.max(0, (posUs / 1e6) - (w / 2f) / pxPerSec);
        double endSec = (posUs / 1e6) + (w / 2f) / pxPerSec;
        tp.setColor(Ui.TEXT2);
        p.setColor(0x44FFFFFF);
        for (double s = Math.floor(startSec / step) * step; s <= endSec; s += step) {
            if (s < 0 || s * 1e6 > total) continue;
            float x = xOf((long) (s * 1e6));
            cv.drawRect(x - 0.5f * dp, rulerH() - 7 * dp, x + 0.5f * dp, rulerH() - 2 * dp, p);
            String label = step < 1
                    ? String.format(Locale.ROOT, "%d:%02d.%d", (int) s / 60, (int) s % 60, (int) Math.round((s - Math.floor(s)) * 10))
                    : String.format(Locale.ROOT, "%d:%02d", (int) s / 60, (int) s % 60);
            cv.drawText(label, x + 3 * dp, rulerH() - 7 * dp, tp);
        }

        // дорожка видео
        long off = 0;
        int n = 0;
        float lastEnd = xOf(0);
        List<Clip> order = new ArrayList<>(Project.clips);
        if (dragKind == 1 && dragClip != null) {
            order.remove(dragClip);
            order.add(Math.max(0, Math.min(order.size(), dragTo)), dragClip);
        }
        for (Clip c : order) {
            n++;
            float x0 = xOf(off), x1 = xOf(off + c.durationUs);
            long coff = off;
            off += c.durationUs;
            if (c == dragClip && dragKind == 1) {   // поднятая часть следует за пальцем
                float wdt = x1 - x0;
                x0 = dragX - dragGrab;
                x1 = x0 + wdt;
            } else {
                lastEnd = x1;
            }
            if (x1 < 0 || x0 > w) continue;
            r.set(x0 + 1 * dp, clipY(), x1 - 1 * dp, clipY() + clipH());
            p.setColor(Ui.SURFACE2);
            cv.drawRoundRect(r, 10 * dp, 10 * dp, p);
            if (c.thumb != null && r.width() > 2) {
                cv.save();
                clipPath.reset();
                clipPath.addRoundRect(r, 10 * dp, 10 * dp, Path.Direction.CW);
                cv.clipPath(clipPath);
                Bitmap t = c.thumb;
                float tw = clipH() * t.getWidth() / t.getHeight();
                float x = r.left;
                if (x < -tw) x += (float) Math.floor((-tw - x) / tw) * tw;
                for (; x < Math.min(r.right, w + tw); x += tw) {
                    // кадр из того места исходного файла, которое попадает в середину плитки
                    long local = (long) ((x + tw / 2 - x0) / pxPerSec * 1e6);
                    long src = c.map().source(Math.max(0, Math.min(c.durationUs, local)));
                    Bitmap f = c.photo ? null : FilmStrip.frame(c.uri, src);   // у фото везде одна картинка
                    tile.set(x, r.top, x + tw, r.bottom);
                    cv.drawBitmap(f != null ? f : t, null, tile, null);
                }
                p.setColor(0x55000000);
                cv.drawRect(r, p);
                // звук части: огибающая в нижней трети плитки
                if (c.hasAudio && showWave) {
                    waveRect.set(r.left, r.bottom - r.height() * 0.42f, r.right, r.bottom - 2 * dp);
                    drawWave(cv, Waveform.get(c.uri), waveRect, x0, c.map()::source, 0, 0x99FFFFFF, true);
                }
                cv.restore();
            }
            if (c == selectedClip()) {
                frame(cv, 10 * dp);
                drawHandle(cv, r.left, r.top, r.bottom, true);
                drawHandle(cv, r.right, r.top, r.bottom, false);
            }
            if (c == dragClip && dragKind == 1) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.5f * dp);
                p.setColor(0xFFFFFFFF);
                cv.drawRoundRect(r, 10 * dp, 10 * dp, p);
                p.setStyle(Paint.Style.FILL);
            }
            tp.setColor(0xFFFFFFFF);
            tp.setFakeBoldText(true);
            if (listener != null && c == listener.zoomClip()) drawZoom(cv, c, x0);
            tp.setColor(0xFFFFFFFF);
            String tag = (c.hasCrop() ? " ▣" : "") + (c.curve != null ? " ∿" : Math.abs(c.speed - 1f) > 0.01f ? " " + speedLabel(c.speed) : "") + (c.filter != 0 ? " ◐" : "");
            cv.drawText(String.valueOf(n) + "  " + Ui.fmtClock(c.durationUs) + tag, Math.max(r.left, 0) + 6 * dp, r.top + 14 * dp, tp);
            tp.setFakeBoldText(false);
        }
        // точки громкости звука видео — поверх основной дорожки
        if (Project.videoSound.hasKeys() && total > 0) {
            vkRect.set(Math.max(xOf(0), -10 * dp), clipY(), Math.min(xOf(total), w + 10 * dp), clipY() + clipH());
            cv.save();
            cv.clipRect(vkRect);
            drawVolumeKeys(cv, Project.videoSound, vkRect, xOf(0));
            cv.restore();
        }

        // кнопка «+» в конце дорожки
        if (!Project.clips.isEmpty()) {
            r.set(lastEnd + 6 * dp, clipY(), lastEnd + 6 * dp + clipH(), clipY() + clipH());
            p.setColor(Ui.SURFACE2);
            cv.drawRoundRect(r, 6 * dp, 6 * dp, p);
            p.setColor(Ui.TEXT);
            float cx = r.centerX(), cy = r.centerY(), a = 9 * dp, t = 1.5f * dp;
            cv.drawRect(cx - a, cy - t, cx + a, cy + t, p);
            cv.drawRect(cx - t, cy - a, cx + t, cy + a, p);
        }

        // дорожка субтитров
        off = 0;
        for (Clip c : dragKind == 1 || !subs ? new ArrayList<Clip>() : Project.clips) {
            for (Cue q : c.cues) {
                float x0 = xOf(off + q.startUs), x1 = xOf(off + Math.min(q.endUs, c.durationUs));
                if (x1 < 0 || x0 > w) continue;
                r.set(x0 + 1 * dp, subY(), Math.max(x0 + 3 * dp, x1 - 1 * dp), subY() + subH());
                boolean sel = q == active;
                boolean over = Project.subOverride(Project.audios, off + (q.startUs + q.endUs) / 2) != null;   // перекрыт субтитрами дорожки
                p.setColor(over ? 0x33FFFFFF : CUE);
                cv.drawRoundRect(r, 6 * dp, 6 * dp, p);
                if (sel) frame(cv, 6 * dp);
                cv.save();
                cv.clipRect(r);
                tp.setColor(0xFFFFFFFF);
                cv.drawText(q.text.replace('\n', ' '), r.left + 5 * dp, r.centerY() + 4 * dp, tp);
                cv.restore();
            }
            off += c.durationUs;
        }
        if (subs && (showPauses || showFillers) && dragKind != 1) drawSpeechMarks(cv, w);
        for (AudioItem a : Project.audios) {   // субтитры звуковых дорожек — на той же дорожке, другим цветом
            if (!a.subs || !subs) continue;
            for (Cue q : a.cues) {
                float x0 = xOf(a.startUs + q.startUs), x1 = xOf(a.startUs + q.endUs);
                if (x1 < 0 || x0 > w) continue;
                r.set(x0 + 1 * dp, subY(), Math.max(x0 + 3 * dp, x1 - 1 * dp), subY() + subH());
                boolean sel = q == active;
                p.setColor(VOICE);
                cv.drawRoundRect(r, 6 * dp, 6 * dp, p);
                if (sel) frame(cv, 6 * dp);
                cv.save();
                cv.clipRect(r);
                tp.setColor(0xFFFFFFFF);
                cv.drawText(q.text.replace('\n', ' '), r.left + 5 * dp, r.centerY() + 4 * dp, tp);
                cv.restore();
            }
        }
        if (subs && active != null && dragKind != 1 && findActiveCtx()) {
            float x0 = xOf(cueOff + active.startUs), x1 = xOf(cueOff + active.endUs);
            if (x1 > 0 && x0 < w) {
                drawHandle(cv, x0 + dp, subY(), subY() + subH(), true);
                drawHandle(cv, x1 - dp, subY(), subY() + subH(), false);
            }
        }
        if (subs && total > 0 && countCues() == 0 && dragKind != 1) {
            hint(cv, "Нет субтитров · создать", subY(), subH(), w);
        }

        // дорожка видео поверх: широкая, с кадрами, как основная
        for (int i = 0; i < Project.audios.size() && !lay.folded(LaneLayout.WINDOWS); i++) {
            AudioItem a = Project.audios.get(i);
            if (!a.video || ovLane[i] < 0) continue;
            float x0 = xOf(a.startUs), x1 = xOf(a.endUs(total));
            if (x1 < 0 || x0 > w) continue;
            float y = lay.y(LaneLayout.WINDOWS, ovLane[i]);
            r.set(x0 + dp, y, Math.max(x0 + 10 * dp, x1 - dp), y + ovH());
            p.setColor(Ui.SURFACE2);
            cv.drawRoundRect(r, 9 * dp, 9 * dp, p);
            if (a.thumb != null && r.width() > 2) {
                cv.save();
                clipPath.reset();
                clipPath.addRoundRect(r, 9 * dp, 9 * dp, Path.Direction.CW);
                cv.clipPath(clipPath);
                Bitmap t = a.thumb;
                float tw = ovH() * t.getWidth() / t.getHeight();
                float x = r.left;
                if (x < -tw) x += (float) Math.floor((-tw - x) / tw) * tw;
                for (; x < Math.min(r.right, w + tw); x += tw) {
                    long local = (long) ((x + tw / 2 - x0) / pxPerSec * 1e6);
                    if (a.loop && a.durUs > 0) local %= a.durUs;
                    long src = a.inUs + (long) (Math.max(0, Math.min(a.durUs, local)) * (double) a.speed);
                    Bitmap f = FilmStrip.frame(a.uri, src);
                    tile.set(x, r.top, x + tw, r.bottom);
                    cv.drawBitmap(f != null ? f : t, null, tile, null);
                }
                p.setColor(0x66000000);
                cv.drawRect(r, p);
                cv.restore();
            }
            if (a == selAudio) {
                frame(cv, 9 * dp);
                drawHandle(cv, r.left, r.top, r.bottom, true);
                drawHandle(cv, r.right, r.top, r.bottom, false);
            }
            cv.save();
            cv.clipRect(r);
            tp.setColor(0xFFFFFFFF);
            tp.setFakeBoldText(true);
            String tag = (a.hasCrop() ? " ▣" : "") + (Math.abs(a.speed - 1f) > 0.01f ? " " + speedLabel(a.speed) : "") + (a.filter != 0 ? " ◐" : "");
            cv.drawText("▶ " + Ui.fmtClock(a.durUs) + tag, Math.max(r.left, 0) + 16 * dp, r.bottom - 6 * dp, tp);
            tp.setFakeBoldText(false);
            cv.restore();
        }

        // дорожка стикеров
        for (int i = 0; i < Project.stickers.size(); i++) {
            Sticker st = Project.stickers.get(i);
            if (laneOf(i) < 0 || lay.folded(groupOf(st))) continue;
            float x0 = xOf(st.startUs), x1 = xOf(st.endUs);
            if (x1 < 0 || x0 > w) continue;
            float y = lay.y(groupOf(st), laneOf(i));
            r.set(x0, y, Math.max(x0 + 6 * dp, x1), y + laneH());
            p.setColor(colorOf(st));
            cv.drawRoundRect(r, 6 * dp, 6 * dp, p);
            if (st == selSticker) {
                frame(cv, 6 * dp);
            }
            cv.save();
            cv.clipRect(r);
            tp.setColor(0xFFFFFFFF);
            String lab = st.key.startsWith("e:") ? st.key.substring(2) : TextTitle.is(st.key) ? "T " + TextTitle.label(st.key) : "▣";
            cv.drawText(lab, r.left + 5 * dp, r.centerY() + 4 * dp, tp);
            cv.restore();
        }

        // дорожки звука — параллельно видео
        if (lay.rows[LaneLayout.AUDIO] > 0 && maxOf(auLane) < 0 && total > 0) hint(cv, "Нет звука · добавить", lay.top[LaneLayout.AUDIO], laneH(), w);
        for (int i = 0; i < Project.audios.size() && !lay.folded(LaneLayout.AUDIO); i++) {
            AudioItem a = Project.audios.get(i);
            if (auLane[i] < 0) continue;
            float x0 = xOf(a.startUs), x1 = xOf(a.endUs(total));
            if (x1 < 0 || x0 > w) continue;
            float y = lay.y(LaneLayout.AUDIO, auLane[i]);
            r.set(x0, y, Math.max(x0 + 8 * dp, x1), y + laneH());
            p.setColor(colorOf(a));
            cv.drawRoundRect(r, 6 * dp, 6 * dp, p);
            if (a.loop) {   // повтор: тонкие деления на местах стыка
                p.setColor(0x55FFFFFF);
                float seg = a.durUs * pxPerSec / 1e6f;
                if (seg > 8 * dp) for (float x = x0 + seg; x < r.right - 2 * dp; x += seg) cv.drawRect(x - dp * 0.75f, r.top + 3 * dp, x + dp * 0.75f, r.bottom - 3 * dp, p);
            }
            if (a == selAudio) {
                frame(cv, 6 * dp);
            }
            cv.save();
            cv.clipRect(r);
            if (showWave) drawWave(cv, Waveform.get(a.uri), r, x0, t -> a.inUs + (long) (t * (double) a.speed), a.loop ? a.durUs : 0, 0x66FFFFFF, false);
            if (showBeats && Ducking.music(a)) drawBeats(cv, a, r, x0, total);
            if (a.fadeInUs > 0 || a.fadeOutUs > 0) {   // появление/затухание — затемнённые клинья по краям
                p.setColor(0x66000000);
                fadePath.reset();
                if (a.fadeInUs > 0) {
                    float fx = Math.min(r.right, x0 + a.fadeInUs * pxPerSec / 1e6f);
                    fadePath.moveTo(r.left, r.top); fadePath.lineTo(fx, r.top); fadePath.lineTo(r.left, r.bottom); fadePath.close();
                }
                if (a.fadeOutUs > 0) {
                    float fx = Math.max(r.left, r.right - a.fadeOutUs * pxPerSec / 1e6f);
                    fadePath.moveTo(r.right, r.top); fadePath.lineTo(fx, r.top); fadePath.lineTo(r.right, r.bottom); fadePath.close();
                }
                cv.drawPath(fadePath, p);
            }
            if (a.hasKeys()) drawVolumeKeys(cv, a, r, x0);
            tp.setColor(0xFFFFFFFF);
            cv.drawText((a.voice ? "● " : "♪ ") + a.name + (a.muteVideo ? "  ✕видео" : "") + (a.loop ? "  ⟳" : ""),
                    Math.max(r.left, 0) + (a == selAudio ? 16 : 6) * dp, r.centerY() + 4 * dp, tp);
            cv.restore();
            if (a == selAudio) {   // у повторяемой дорожки правый край — конец первого прохода
                drawHandle(cv, r.left, r.top, r.bottom, true);
                drawHandle(cv, Math.min(r.right, xOf(a.startUs + a.durUs)), r.top, r.bottom, false);
            }
        }

        drawFolded(cv, w, total);

        // линия прилипания
        if (snapLineUs >= 0) {
            float sx = xOf(snapLineUs);
            p.setColor(0xCCFFD43B);
            cv.drawRect(sx - 0.75f * dp, 0, sx + 0.75f * dp, getHeight(), p);
        }

        // линия воспроизведения
        float cx = w / 2f;
        p.setColor(0xFFFFFFFF);
        cv.drawRect(cx - 1 * dp, 0, cx + 1 * dp, getHeight(), p);
        cv.drawCircle(cx, 4 * dp, 4 * dp, p);
    }

    /** Рамка выбранного элемента вокруг r. */
    private void frame(Canvas cv, float radius) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * dp);
        p.setColor(Ui.ACCENT);
        cv.drawRoundRect(r, radius, radius, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Пустая дорожка: одна подсказка, её можно нажать. */
    private void hint(Canvas cv, String s, float y, float h, int w) {
        r.set(Math.max(xOf(0), 4 * dp), y, Math.min(xOf(total()), w - 4 * dp), y + h);
        p.setColor(Ui.SURFACE);
        cv.drawRoundRect(r, 6 * dp, 6 * dp, p);
        tp.setColor(Ui.TEXT2);
        cv.save();
        cv.clipRect(r);
        cv.drawText(s, r.left + 8 * dp, r.centerY() + 4 * dp, tp);
        cv.restore();
    }

    /** Свёрнутые группы: тонкая строка с отрезками всех элементов, стрелка — «развернуть». */
    private void drawFolded(Canvas cv, int w, long total) {
        for (int g = 0; g < LaneLayout.COUNT; g++) {
            if (!lay.folded(g) || lay.rows[g] == 0) continue;
            float y = lay.top[g], h = lay.row[g];
            p.setColor(0x14FFFFFF);
            r.set(0, y, w, y + h);
            cv.drawRect(r, p);
            if (g == LaneLayout.WINDOWS || g == LaneLayout.AUDIO) {
                for (AudioItem a : Project.audios) if (a.video == (g == LaneLayout.WINDOWS)) foldedBar(cv, y, h, a.startUs, a.endUs(total), colorOf(a), a == selAudio, w);
            } else {
                for (Sticker st : Project.stickers) if (!StickerStore.isOverlay(st.key) && groupOf(st) == g) foldedBar(cv, y, h, st.startUs, st.endUs, colorOf(st), st == selSticker, w);
            }
            tp.setColor(0xFFFFFFFF);
            cv.drawText("▸", 4 * dp, y + h - 2 * dp, tp);
        }
    }

    private void foldedBar(Canvas cv, float y, float h, long from, long to, int color, boolean sel, int w) {
        float x0 = xOf(from), x1 = Math.max(x0 + 3 * dp, xOf(to));
        if (x1 < 0 || x0 > w) return;
        r.set(x0, y + 2 * dp, x1, y + h - 2 * dp);
        p.setColor(color);
        cv.drawRoundRect(r, 3 * dp, 3 * dp, p);
        if (sel) frame(cv, 3 * dp);
        p.setColor(0x66000000);   // граница: соседние отрезки не сливаются
        cv.drawRect(x1 - dp, r.top, x1, r.bottom, p);
    }

    /** Ручка обрезки: акцентная планка по краю части с двумя белыми штрихами. */
    private void drawHandle(Canvas cv, float edge, float top, float bottom, boolean left) {
        float hw = 14 * dp;
        float l = left ? edge - 1 * dp : edge - hw + 1 * dp;
        RectF h = new RectF(l, top - 3 * dp, l + hw, bottom + 3 * dp);
        p.setColor(Ui.ACCENT);
        cv.drawRoundRect(h, 6 * dp, 6 * dp, p);
        p.setColor(0xFFFFFFFF);
        float cx = h.centerX(), cy = h.centerY();
        cv.drawRoundRect(cx - 3 * dp, cy - 9 * dp, cx - 1.2f * dp, cy + 9 * dp, dp, dp, p);
        cv.drawRoundRect(cx + 1.2f * dp, cy - 9 * dp, cx + 3 * dp, cy + 9 * dp, dp, dp, p);
    }

    static String speedLabel(float sp) {
        return (Math.abs(sp - Math.round(sp)) < 0.01f ? String.valueOf(Math.round(sp)) : String.valueOf(sp)) + "×";
    }

    private int countCues() {
        int n = 0;
        for (Clip c : Project.clips) n += c.cues.size();
        return n;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        layoutLanes();
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) headAtDown = posUs;
        if (audioTrimTouch(e)) return true;   // раньше точек громкости: точка на самом краю не должна мешать обрезке
        if (keyTouch(e)) return true;
        if (zoomTouch(e)) return true;
        if (cueTrimTouch(e)) return true;
        if (trimTouch(e)) return true;
        sgd.onTouchEvent(e);
        if (sgd.isInProgress() || e.getPointerCount() > 1) {
            scaling = true;
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                scaling = false;
                moved = false;
                dragKind = 0;
                downX = lastX = e.getX();
                downY = e.getY();
                removeCallbacks(longPress);
                if (hitDraggable(downX, downY)) postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragKind != 0) {
                    dragMove(e.getX());
                    return true;
                }
                if (Math.abs(e.getX() - downX) > slop || Math.abs(e.getY() - downY) > slop) removeCallbacks(longPress);
                if (scaling) {
                    lastX = e.getX();
                    return true;
                }
                if (!moved && Math.abs(e.getX() - downX) > slop) {
                    moved = true;
                    if (listener != null) listener.onScrubStart();
                }
                if (moved) {
                    posUs -= (long) ((e.getX() - lastX) / pxPerSec * 1e6f);
                    posUs = Math.max(0, Math.min(total(), posUs));
                    invalidate();
                    if (listener != null) listener.onScrub(posUs);
                }
                lastX = e.getX();
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                if (dragKind != 0) endDrag(true);
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPress);
                if (dragKind != 0) {
                    endDrag(false);
                    return true;
                }
                if (scaling) {
                    scaling = false;
                    return true;
                }
                if (moved) {
                    if (listener != null) listener.onScrubEnd();
                } else {
                    tap(e.getX(), e.getY());
                }
                return true;
            default:
                return true;
        }
    }

    // ---- точки приближения: ромбы у нижнего края части, верх остаётся ручкам обрезки ----
    private Clip zoomOf;
    private ZoomKey[] zoomWas;
    private int zoomIdx;
    private float zoomX0, zoomGrab;
    private boolean zoomMoved;
    private final Path rhomb = new Path();

    private float zoomY() { return clipY() + clipH() - 11 * dp; }

    private void drawZoom(Canvas cv, Clip c, float x0) {
        for (ZoomPoints.Shown s : ZoomPoints.shown(c)) {
            float x = x0 + s.local * pxPerSec / 1e6f, y = zoomY(), a = 8 * dp;
            for (int k = 0; k < 2; k++, a -= 2 * dp) {
                rhomb.reset();
                rhomb.moveTo(x, y - a);
                rhomb.lineTo(x + a, y);
                rhomb.lineTo(x, y + a);
                rhomb.lineTo(x - a, y);
                rhomb.close();
                p.setColor(k == 0 ? 0xFF000000 : s.key.closer() ? Ui.ACCENT : 0xFFFFFFFF);
                cv.drawPath(rhomb, p);
            }
        }
    }

    private boolean zoomTouch(MotionEvent e) {
        int act = e.getActionMasked();
        float x = e.getX();
        if (act == MotionEvent.ACTION_DOWN) {
            zoomOf = null;
            Clip c = listener == null ? null : listener.zoomClip();
            if (c == null || e.getY() < clipY() + clipH() / 2 || e.getY() > clipY() + clipH() + 4 * dp) return false;
            zoomX0 = xOf(offsetOf(c));
            float best = 18 * dp;
            for (ZoomPoints.Shown s : ZoomPoints.shown(c)) {
                float px = zoomX0 + s.local * pxPerSec / 1e6f;
                if (Math.abs(px - x) >= best) continue;
                best = Math.abs(px - x);
                zoomOf = c;
                zoomIdx = s.index;
                zoomGrab = px - x;
            }
            if (zoomOf == null) return false;
            zoomWas = c.zoomKeys;
            zoomMoved = false;
            downX = x;
            getParent().requestDisallowInterceptTouchEvent(true);
            listener.onItemDragStart();
            return true;
        }
        if (zoomOf == null) return false;
        if (act == MotionEvent.ACTION_MOVE) {
            if (!zoomMoved && Math.abs(x - downX) <= slop) return true;
            zoomMoved = true;
            zoomOf.zoomKeys = zoomWas;   // каждый раз от начала жеста: вернули на место — ничего не изменилось
            ZoomPoints.move(zoomOf, zoomIdx, (long) ((x + zoomGrab - zoomX0) / pxPerSec * 1e6f));
            listener.onZoomMoved();
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            Clip c = zoomOf;
            zoomOf = null;
            listener.onItemDragEnd();
            if (!zoomMoved && act == MotionEvent.ACTION_UP) for (ZoomPoints.Shown s : ZoomPoints.shown(c))
                if (s.index == zoomIdx) listener.onClipTap(offsetOf(c) + Math.min(s.local + 1000, Math.max(0, c.durationUs - 10_000)));
        }
        return true;
    }

    // ---- перетаскивание точек громкости пальцем ----
    private AudioItem keyItem;
    private int keyIdx;
    private float keyX0, keyDownY;
    private int keyV0;

    /** Верх дорожки выбранного звука на таймлайне или NaN, если её не видно. */
    private float audioLaneTop(AudioItem a) {
        int idx = Project.audios.indexOf(a);
        if (idx < 0 || auLane[idx] < 0 || lay.folded(LaneLayout.AUDIO)) return Float.NaN;
        return lay.y(LaneLayout.AUDIO, auLane[idx]);
    }

    /** Ищет точку под пальцем у дорожки a в полосе top..top+h, начало дорожки в x0. */
    private int keyHit(AudioItem a, float x0, float top, float h, float x, float y) {
        if (!a.hasKeys() || y < top - 12 * dp || y > top + h + 12 * dp) return -1;
        float in = top + 4 * dp, hh = h - 8 * dp, best = 18 * dp;
        int bi = -1;
        for (int i = 0; i < a.kfT.length; i++) {
            float px = x0 + a.kfT[i] * pxPerSec / 1e6f, py = in + hh * (1f - a.kfV[i] / 100f);
            float d = (float) Math.hypot(px - x, (py - y) * 0.6f);
            if (d < best) { best = d; bi = i; }
        }
        return bi;
    }

    private boolean keyTouch(MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            keyItem = null;
            if (listener == null) return false;
            float x = e.getX(), y = e.getY();
            AudioItem a = selAudio;
            if (a != null && !a.video) {
                float top = audioLaneTop(a);
                if (!Float.isNaN(top)) {
                    int i = keyHit(a, xOf(a.startUs), top, laneH(), x, y);
                    if (i >= 0) { keyItem = a; keyIdx = i; keyX0 = xOf(a.startUs); }
                }
            }
            AudioItem vs = Project.videoSound;
            if (keyItem == null && listener.videoKeysEditable()) {
                int i = keyHit(vs, xOf(0), clipY(), clipH(), x, y);
                if (i >= 0) { keyItem = vs; keyIdx = i; keyX0 = xOf(0); }
            }
            if (keyItem == null) return false;
            keyDownY = y;
            keyV0 = keyItem.kfV[keyIdx];
            getParent().requestDisallowInterceptTouchEvent(true);
            listener.onItemDragStart();
            invalidate();
            return true;
        }
        if (keyItem == null) return false;
        AudioItem a = keyItem;
        if (act == MotionEvent.ACTION_MOVE) {
            if (keyIdx >= a.kfT.length) return true;
            long t = (long) ((e.getX() - keyX0) / pxPerSec * 1e6f);
            long lo = keyIdx > 0 ? a.kfT[keyIdx - 1] + 10_000 : 0;
            long hi = keyIdx < a.kfT.length - 1 ? a.kfT[keyIdx + 1] - 10_000 : Long.MAX_VALUE;
            a.kfT[keyIdx] = Math.max(lo, Math.min(hi, t));
            // по вертикали — относительный ход: дорожка низкая, 60 dp пальцем = 100 %
            int v = Math.round(keyV0 - (e.getY() - keyDownY) / (60 * dp) * 100f);
            a.kfV[keyIdx] = Math.max(0, Math.min(100, v));
            invalidate();
            return true;
        }
        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            keyItem = null;
            listener.onItemDragEnd();
            invalidate();
            return true;
        }
        return true;
    }

    /** Перетаскивание краёв выбранной части. @return true, если событие обработано как обрезка */
    private long cueOff, cueLen;
    private int cueEdge;   // 0 нет, 1 левый край, 2 правый
    private long dragCue0;
    private long cueRaw;   // где был бы край без прилипания, время внутри владельца

    /** Где лежит выбранный субтитр: смещение и длина его владельца (части или звуковой дорожки). */
    private boolean findActiveCtx() {
        if (active == null) return false;
        long off = 0;
        for (Clip c : Project.clips) {
            if (c.cues.contains(active)) {
                cueOff = off;
                cueLen = c.durationUs;
                return true;
            }
            off += c.durationUs;
        }
        for (AudioItem a : Project.audios) {
            if (a.cues.contains(active)) {
                cueOff = a.startUs;
                cueLen = a.durUs;
                return true;
            }
        }
        return false;
    }

    private boolean cueTrimTouch(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            cueEdge = 0;
            if (active == null || listener == null || !findActiveCtx()) return false;
            float x = e.getX(), y = e.getY();
            if (!subs || y < subY() - 8 * dp || y > subY() + subH() + 8 * dp) return false;
            float x0 = xOf(cueOff + active.startUs), x1 = xOf(cueOff + active.endUs);
            boolean nearL = x >= x0 - 14 * dp && x <= x0 + 22 * dp;
            boolean nearR = x >= x1 - 22 * dp && x <= x1 + 14 * dp;
            if (!nearL && !nearR) return false;
            cueEdge = nearL && (!nearR || Math.abs(x - x0) <= Math.abs(x - x1)) ? 1 : 2;
            cueRaw = cueEdge == 1 ? active.startUs : active.endUs;
            lastX = x;
            getParent().requestDisallowInterceptTouchEvent(true);
            listener.onItemDragStart();
            return true;
        }
        if (cueEdge == 0) return false;
        Cue q = active;
        if (q == null) {
            cueEdge = 0;
            return false;
        }
        if (a == MotionEvent.ACTION_MOVE) {
            float x = e.getX();
            cueRaw += (long) ((x - lastX) / pxPerSec * 1e6f);
            lastX = x;
            long want = snapEdge(cueOff + cueRaw, edgeTargets(q), null) - cueOff;
            if (cueEdge == 1) q.startUs = Math.max(0, Math.min(want, q.endUs - 200000));
            else q.endUs = Math.min(cueLen, Math.max(want, q.startUs + 200000));
            snapped(want != cueRaw && (cueEdge == 1 ? q.startUs : q.endUs) == want, cueOff + want);
            listener.onCueEdited(q);
            invalidate();
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            cueEdge = 0;
            snapLineUs = -1;
            listener.onItemDragEnd();
            invalidate();
            return true;
        }
        return true;
    }

    private boolean activeCueAt(float x, float y) {
        if (active == null || !findActiveCtx()) return false;
        if (!subs || y < subY() || y > subY() + subH()) return false;
        return x >= xOf(cueOff + active.startUs) && x <= xOf(cueOff + active.endUs);
    }

    private AudioItem trimAu, trimAuOrig;

    /** Перетаскивание краёв выбранной звуковой дорожки. */
    private boolean audioTrimTouch(MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            trimAu = null;
            AudioItem a = selAudio;
            if (a == null || a.video || listener == null) return false;
            float top = audioLaneTop(a), x = e.getX(), y = e.getY();
            if (Float.isNaN(top) || y < top - 8 * dp || y > top + laneH() + 8 * dp) return false;
            float x0 = xOf(a.startUs), x1 = Math.min(xOf(a.endUs(total())), xOf(a.startUs + a.durUs));
            boolean nearL = x >= x0 - 16 * dp && x <= x0 + 14 * dp;
            boolean nearR = x >= x1 - 14 * dp && x <= x1 + 16 * dp;
            if (!nearL && !nearR) return false;
            trimLeft = nearL && (!nearR || Math.abs(x - x0) <= Math.abs(x - x1));
            trimAu = a;
            trimAuOrig = a.copy();
            downX = x;
            getParent().requestDisallowInterceptTouchEvent(true);
            listener.onItemDragStart();
            return true;
        }
        if (trimAu == null) return false;
        if (act == MotionEvent.ACTION_MOVE) {
            AudioItem o = trimAuOrig;
            long d = (long) ((e.getX() - downX) / pxPerSec * 1e6f);
            long raw = (trimLeft ? o.startUs : o.startUs + o.durUs) + d;
            long want = snapEdge(raw, edgeTargets(trimAu), trimAu);
            if (trimLeft) TrackTrim.start(trimAu, o, want - o.startUs);
            else TrackTrim.end(trimAu, o, want - o.startUs - o.durUs);
            snapped(want != raw && (trimLeft ? trimAu.startUs : trimAu.startUs + trimAu.durUs) == want, want);
            listener.onAudioTrim(trimAu, trimLeft);
            invalidate();
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            AudioItem a = trimAu;
            trimAu = null;
            trimAuOrig = null;
            snapLineUs = -1;
            listener.onAudioTrimEnd(a);
            invalidate();
        }
        return true;
    }

    private AudioItem trimOv, trimOvOrig;

    private boolean overlayTrimTouch(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            AudioItem o = selAudio;
            if (o == null || !o.video || listener == null || lay.folded(LaneLayout.WINDOWS)) return false;
            int idx = Project.audios.indexOf(o);
            if (idx < 0 || ovLane[idx] < 0) return false;
            float yy = lay.y(LaneLayout.WINDOWS, ovLane[idx]);
            float x = e.getX(), y = e.getY();
            if (y < yy - 10 * dp || y > yy + ovH() + 10 * dp) return false;
            float x0 = xOf(o.startUs), x1 = xOf(o.endUs(total()));
            boolean nearL = x >= x0 - 10 * dp && x <= x0 + 28 * dp;
            boolean nearR = x >= x1 - 28 * dp && x <= x1 + 10 * dp;
            if (!nearL && !nearR) return false;
            trimLeft = nearL && (!nearR || Math.abs(x - x0) <= Math.abs(x - x1));
            trimOv = o;
            trimOvOrig = o.copy();
            downX = x;
            getParent().requestDisallowInterceptTouchEvent(true);
            listener.onItemDragStart();
            return true;
        }
        if (trimOv == null) return false;
        AudioItem o = trimOv;
        if (a == MotionEvent.ACTION_MOVE) {
            AudioItem q = trimOvOrig;   // состояние до жеста: край считается от него
            long raw = (trimLeft ? q.startUs : q.startUs + q.durUs) + (long) ((e.getX() - downX) / pxPerSec * 1e6f);
            long want = snapEdge(raw, edgeTargets(o), o);
            if (trimLeft) {
                long d = TrackTrim.startDelta(q, want - q.startUs);
                listener.onOverlayTrim(o, q.inUs + Math.round(d * (double) q.speed), q.startUs + d, q.durUs - d);
                snapped(want != raw && o.startUs == want, want);
            } else {
                listener.onOverlayTrim(o, q.inUs, q.startUs, TrackTrim.endDuration(q, want - q.startUs - q.durUs));
                snapped(want != raw && o.startUs + o.durUs == want, want);
            }
            invalidate();
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            trimOv = null;
            trimOvOrig = null;
            snapLineUs = -1;
            listener.onOverlayTrimEnd(o);
            invalidate();
            return true;
        }
        return true;
    }

    private boolean trimTouch(MotionEvent e) {
        if (overlayTrimTouch(e)) return true;
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            Clip sc = selectedClip();
            if (sc == null || listener == null) return false;
            float x = e.getX(), y = e.getY();
            if (y < clipY() - 10 * dp || y > clipY() + clipH() + 10 * dp) return false;
            long off = offsetOf(sc);
            float x0 = xOf(off), x1 = xOf(off + sc.durationUs);
            boolean nearL = x >= x0 - 10 * dp && x <= x0 + 28 * dp;
            boolean nearR = x >= x1 - 28 * dp && x <= x1 + 10 * dp;
            if (!nearL && !nearR) return false;
            trimLeft = nearL && (!nearR || Math.abs(x - x0) <= Math.abs(x - x1));
            trimClip = sc;
            trimClipOrig = sc.duplicate();
            downX = x;
            getParent().requestDisallowInterceptTouchEvent(true);
            listener.onTrimStart(sc);
            invalidate();
            return true;
        }
        if (trimClip == null) return false;
        Clip c = trimClip;
        if (a == MotionEvent.ACTION_MOVE) {
            float x = e.getX();
            Clip q = trimClipOrig;
            long off = offsetOf(c), d = (long) ((x - downX) / pxPerSec * 1e6f);
            TimelineSnap.Targets tg = new TimelineSnap.Targets();
            TimelineSnap.collectOwn(tg, q.cues, off);
            tg.add(headAtDown);
            // каждый раз от состояния до жеста: если вернуть край назад, субтитры возвращаются
            c.srcStartUs = q.srcStartUs;
            c.durationUs = q.durationUs;
            c.motionOffUs = q.motionOffUs;
            c.cues = new ArrayList<>();
            for (Cue cue : q.cues) c.cues.add(cue.copy());
            if (trimLeft) {
                // начало липнет к своим субтитрам и к линии, как они стояли до обрезки
                long want = TimelineSnap.trimClipStart(q, snapOn ? TimelineSnap.nearestOr(off + d, tg, snapTol()) - off : d);
                boolean hit = snapOn && want != d && TimelineSnap.nearest(off + want, tg.t, tg.n, 0) >= 0;
                listener.onTrim(c, q.map().source(want), q.durationUs - want, true);
                snapped(hit, off);
                // край остаётся под пальцем: прокручиваем таймлайн
                posUs = Math.min(total(), (long) (off - (x - getWidth() / 2f) / pxPerSec * 1e6f));
            } else {
                TimelineSnap.collect(tg, Project.clips, Project.audios, Project.stickers, c, -1, false);
                long raw = off + q.durationUs + d;
                long want = snapEdge(raw, tg, null);
                listener.onTrim(c, q.srcStartUs, TimelineSnap.trimClipEnd(q, want - off), false);
                snapped(want != raw && off + c.durationUs == want, want);
            }
            invalidate();
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            trimClip = null;
            trimClipOrig = null;
            snapLineUs = -1;
            listener.onTrimEnd(c, trimLeft);
            invalidate();
            return true;
        }
        return true;
    }

    private void tap(float x, float y) {
        if (listener == null) return;
        int g = lay.at(y);
        if (g >= 0) {
            if (lay.folded(g)) {
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                listener.onUnfold(g);
                return;
            }
            AudioItem a = g == LaneLayout.WINDOWS ? overlayAtPoint(x, y) : g == LaneLayout.AUDIO ? audioAtPoint(x, y) : null;
            Sticker st = stickerAtPoint(x, y);
            if (a != null && a.video) listener.onOverlaySelect(a);
            else if (a != null) listener.onAudioSelect(a);
            else if (st != null) listener.onStickerSelect(st);
            else if (g == LaneLayout.AUDIO && maxOf(auLane) < 0 && !Project.clips.isEmpty()) listener.onEmptySoundTap();
            return;
        }
        if (subs && y >= subY() && y <= subY() + subH()) {
            for (AudioItem a : Project.audios) {
                if (!a.subs) continue;
                for (Cue q : a.cues) {
                    if (x >= xOf(a.startUs + q.startUs) && x <= xOf(a.startUs + q.endUs)) {
                        listener.onAudioCueTap(a, q);
                        return;
                    }
                }
            }
            long off = 0;
            for (Clip c : Project.clips) {
                for (Cue q : c.cues) {
                    if (x >= xOf(off + q.startUs) && x <= xOf(off + q.endUs)) {
                        listener.onCueTap(c, q);
                        return;
                    }
                }
                off += c.durationUs;
            }
            if (countCues() == 0 && !Project.clips.isEmpty()) listener.onEmptyCuesTap();
        } else if (y >= clipY() && y <= clipY() + clipH() && !Project.clips.isEmpty()) {
            float end = xOf(total());
            if (x >= end + 6 * dp && x <= end + 6 * dp + clipH()) listener.onAddClip();
            else if (x < end) listener.onClipTap(posUs + (long) ((x - getWidth() / 2f) / pxPerSec * 1e6f));
        }
    }

    // ---------- попадание в элементы и перетаскивание
    private AudioItem audioAtPoint(float x, float y) {
        if (lay.folded(LaneLayout.AUDIO)) return null;
        long total = total();
        for (int i = Project.audios.size() - 1; i >= 0; i--) {
            AudioItem a = Project.audios.get(i);
            if (auLane[i] < 0) continue;
            float yy = lay.y(LaneLayout.AUDIO, auLane[i]);
            if (y >= yy - 2 * dp && y <= yy + laneH() + 2 * dp && x >= xOf(a.startUs) - 4 * dp && x <= Math.max(xOf(a.startUs) + 8 * dp, xOf(a.endUs(total))) + 4 * dp) return a;
        }
        return null;
    }

    private AudioItem overlayAtPoint(float x, float y) {
        if (lay.folded(LaneLayout.WINDOWS)) return null;
        long total = total();
        for (int i = Project.audios.size() - 1; i >= 0; i--) {
            AudioItem a = Project.audios.get(i);
            if (!a.video || ovLane[i] < 0) continue;
            float yy = lay.y(LaneLayout.WINDOWS, ovLane[i]);
            if (y >= yy - 2 * dp && y <= yy + ovH() + 2 * dp && x >= xOf(a.startUs) - 4 * dp && x <= xOf(a.endUs(total)) + 4 * dp) return a;
        }
        return null;
    }

    private Sticker stickerAtPoint(float x, float y) {
        for (int i = Project.stickers.size() - 1; i >= 0; i--) {
            Sticker st = Project.stickers.get(i);
            if (laneOf(i) < 0 || lay.folded(groupOf(st))) continue;
            float yy = lay.y(groupOf(st), laneOf(i));
            if (y >= yy - 2 * dp && y <= yy + laneH() + 2 * dp && x >= xOf(st.startUs) - 4 * dp && x <= Math.max(xOf(st.startUs) + 6 * dp, xOf(st.endUs)) + 4 * dp) return st;
        }
        return null;
    }

    private Clip clipAtPoint(float x, float y) {
        if (y < clipY() || y > clipY() + clipH()) return null;
        long off = 0;
        for (Clip c : Project.clips) {
            if (x >= xOf(off) && x <= xOf(off + c.durationUs)) return c;
            off += c.durationUs;
        }
        return null;
    }

    private boolean hitDraggable(float x, float y) {
        if (listener == null) return false;
        if (clipAtPoint(x, y) != null && Project.clips.size() > 1) return true;
        return activeCueAt(x, y) || overlayAtPoint(x, y) != null || audioAtPoint(x, y) != null || stickerAtPoint(x, y) != null;
    }

    private void beginLongPress() {
        if (listener == null || moved || scaling) return;
        layoutLanes();
        float x = downX, y = downY;
        if (activeCueAt(x, y)) {   // удержание на выбранном субтитре — перенести целиком
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            getParent().requestDisallowInterceptTouchEvent(true);
            listener.onItemDragStart();
            dragKind = 5;
            dragDownX = x;
            dragCue0 = active.startUs;
            invalidate();
            return;
        }
        AudioItem a = overlayAtPoint(x, y);
        if (a == null) a = audioAtPoint(x, y);
        Sticker st = a == null ? stickerAtPoint(x, y) : null;
        Clip c = a == null && st == null ? clipAtPoint(x, y) : null;
        if (a == null && st == null && (c == null || Project.clips.size() < 2)) return;
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        getParent().requestDisallowInterceptTouchEvent(true);
        listener.onItemDragStart();
        dragDownX = x;
        if (a != null) {
            dragKind = 2;
            dragAudio = a;
            dragItemStart0 = a.startUs;
            if (a.video) listener.onOverlaySelect(a); else listener.onAudioSelect(a);
        } else if (st != null) {
            dragKind = 3;
            dragSticker = st;
            dragItemStart0 = st.startUs;
            listener.onStickerSelect(st);
        } else {
            dragKind = 1;
            dragClip = c;
            dragFrom = Project.clips.indexOf(c);
            dragTo = dragFrom;
            dragGrab = x - xOf(offsetOf(c));
            dragX = x;
        }
        invalidate();
    }

    private void dragMove(float x) {
        if (dragKind == 1) {
            dragX = x;
            // целевая позиция: по центру поднятой части относительно середин остальных
            float center = x - dragGrab + xOf(0) * 0f + (xOf(dragClip.durationUs) - xOf(0)) / 2f;
            int to = 0;
            long off = 0;
            for (Clip c : Project.clips) {
                if (c == dragClip) continue;
                float mid = xOf(off + c.durationUs / 2);
                if (center > mid) to++;
                off += c.durationUs;
            }
            dragTo = to;
        } else if (dragKind == 5 && active != null) {
            long dur = active.endUs - active.startUs;
            long ns = Math.max(0, Math.min(dragCue0 + (long) ((x - dragDownX) / pxPerSec * 1e6f), Math.max(0, cueLen - dur)));
            ns = snapItem(cueOff + ns, dur, active) - cueOff;
            ns = Math.max(0, Math.min(ns, Math.max(0, cueLen - dur)));
            long d = ns - active.startUs;
            active.startUs = ns;
            active.endUs = ns + dur;
            if (active.wordStartUs != null) for (int i = 0; i < active.wordStartUs.length; i++) active.wordStartUs[i] += d;
            listener.onCueEdited(active);
        } else if (dragKind == 2 && dragAudio != null) {
            long ns = dragItemStart0 + (long) ((x - dragDownX) / pxPerSec * 1e6f);
            ns = snapItem(ns, dragAudio.endUs(total()) - dragAudio.startUs, dragAudio);
            dragAudio.startUs = Math.max(0, Math.min(ns, Math.max(0, total() - 200000)));
            listener.onAudioMoved(dragAudio);
        } else if (dragKind == 3 && dragSticker != null) {
            long len = dragSticker.endUs - dragSticker.startUs;
            long ns = dragItemStart0 + (long) ((x - dragDownX) / pxPerSec * 1e6f);
            ns = snapItem(ns, len, dragSticker);
            ns = Math.max(0, Math.min(ns, Math.max(0, total() - 200000)));
            dragSticker.startUs = ns;
            dragSticker.endUs = ns + len;
            listener.onStickerMoved(dragSticker);
        }
        invalidate();
    }

    /** Доли музыки: отметки на дорожке и цели прилипания. */
    boolean showBeats = true;

    /** Перебирает доли дорожки a во времени таймлайна в окне [from, to] (с учётом обрезки, скорости и повтора). */
    private int forBeats(AudioItem a, long total, long from, long to, java.util.function.LongPredicate out) {
        return Beats.each(a, BeatStore.get(a.uri), total, from, to, out);
    }

    private void drawBeats(Canvas cv, AudioItem a, RectF lane, float x0, long total) {
        long from = (long) (posUs - getWidth() / 2f / pxPerSec * 1e6f), to = (long) (posUs + getWidth() / 2f / pxPerSec * 1e6f);
        // при сильном отдалении доли сливаются — не рисуем
        if (pxPerSec < 12 * dp) return;
        p.setColor(0xCCFFE14D);
        forBeats(a, total, from, to, t -> {
            float x = xOf(t);
            cv.drawCircle(x, lane.top + 3 * dp, 1.6f * dp, p);
            return true;
        });
    }

    /** Прилипание к краям: начало и конец видео, стыки частей, линия воспроизведения, края других элементов. */
    boolean snapOn = true;
    private long snapLineUs = -1;
    private final long[] snapOut = new long[2];
    /** Где стояла линия в начале жеста: при обрезке таймлайн прокручивается, и текущее место целью быть не может. */
    private long headAtDown;

    private void addBeats(TimelineSnap.Targets tg, Object self, long from, long to) {
        if (!showBeats) return;
        long tot = total(), win = (long) (getWidth() / pxPerSec * 1e6f);
        for (AudioItem a : Project.audios) {
            if (a == self || !Ducking.music(a)) continue;
            forBeats(a, tot, from - win, to + win, t -> {
                if (tg.n > 20_000) return false;
                tg.add(t);
                return true;
            });
        }
    }

    private long snapTol() { return (long) (10 * dp / pxPerSec * 1e6f); }

    private void snapLine(long t) {
        if (t >= 0 && t != snapLineUs) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        snapLineUs = t;
    }

    /** Перенос целиком: липнет начало или конец. */
    private long snapItem(long start, long len, Object self) {
        if (!snapOn) { snapLineUs = -1; return start; }
        TimelineSnap.Targets tg = new TimelineSnap.Targets();
        TimelineSnap.collect(tg, Project.clips, Project.audios, Project.stickers, self, headAtDown, true);
        addBeats(tg, self, start, start + len);
        TimelineSnap.snapRange(start, len, tg.t, tg.n, snapTol(), snapOut);
        snapLine(snapOut[1]);
        return snapOut[0];
    }

    /** Один край при обрезке: ближайшая цель или t. Линию-подсказку рисует snapped() после проверки границ. */
    private long snapEdge(long t, TimelineSnap.Targets tg, Object self) {
        if (!snapOn) return t;
        addBeats(tg, self, t, t);
        long x = TimelineSnap.nearest(t, tg.t, tg.n, snapTol());
        return x < 0 ? t : x;
    }

    /** Край встал ровно на цель (want), а не упёрся в границу раньше неё. line — где показать подсказку. */
    private void snapped(boolean hit, long line) { snapLine(hit ? line : -1); }

    private TimelineSnap.Targets edgeTargets(Object self) {
        TimelineSnap.Targets tg = new TimelineSnap.Targets();
        TimelineSnap.collect(tg, Project.clips, Project.audios, Project.stickers, self, headAtDown, true);
        return tg;
    }

    private void endDrag(boolean cancel) {
        snapLineUs = -1;
        int kind = dragKind;
        Clip c = dragClip;
        int from = dragFrom, to = dragTo;
        dragKind = 0;
        dragClip = null;
        dragAudio = null;
        dragSticker = null;
        invalidate();
        if (listener == null) return;
        if (kind == 1 && c != null && !cancel && from != to) listener.onReorder(from, to);
        listener.onItemDragEnd();
    }
}
