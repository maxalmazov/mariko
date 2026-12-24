package com.example.autosubs;

import android.graphics.Bitmap;
import android.net.Uri;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Отрезок видео на таймлайне. Все времена внутри клипа (субтитры, длительность) отсчитываются
 * от начала ОТРЕЗКА, а не от начала файла. srcStartUs — где отрезок начинается в исходном файле.
 */
public class Clip {
    private static int counter = 0;
    public int id = ++counter;
    public Uri uri;
    public String name;
    public long durationUs;     // длина отрезка
    public long srcStartUs;     // начало отрезка в файле
    public long srcDurUs;       // полная длина файла
    public int rawW, rawH, rot;
    public boolean hasAudio;
    public File pcm;            // 44.1 kHz stereo s16le, длина ровно frames()
    public List<Cue> cues = new ArrayList<>();
    public Bitmap thumb;
    /** 0.25..10: длина отрезка на таймлайне = длина в файле / speed. С кривой — средняя скорость части. */
    public float speed = 1f;
    /** Кривая скорости или null: скорости в равноотстоящих местах отрезка файла [curveSrcUs, curveSrcUs + curveSpanUs]. См. TimeMap. */
    public float[] curve;
    public long curveSrcUs, curveSpanUs;
    static final float MIN_SPEED = 0.25f, MAX_SPEED = 10f;
    public int filter = 0;          // см. Filters
    public int filterPct = 100;     // сила фильтра, %
    /** Цветокоррекция: яркость, контраст, насыщенность, температура, оттенок, светлые, тени (−100..100). */
    public int[] adj = new int[Tone.SIZE];

    public Mask mask = new Mask();
    /** Стабилизация и слежение за лицом. */
    Framing framing = new Framing();
    /** Точки приближения по времени файла. Массив не меняется, а заменяется, см. ZoomPoints. */
    ZoomKey[] zoomKeys = ZoomKey.NONE;
    /** Декодер телефона не успевает за этой скоростью: просмотр берёт отдельные кадры. В проект не пишется. */
    boolean tooFast;
    /** Готовый подвижный кадр, см. MovingFrame.of. */
    volatile MovingFrame moving;

    public boolean hasAdj() { for (int v : adj) if (v != 0) return true; return false; }

    public float[] adjMatrix() { return Filters.adjust(adj[0], adj[1], adj[2], adj[3], adj[4]); }
    public int trans = 0;           // переход перед этой частью, см. Trans
    public long transUs = 500000L;  // длина перехода
    public int fx = 0;              // обработка звука, см. AudioFx
    public int volPct = 100;        // громкость звука части, 0..100 % от общей громкости видео
    /** Фото вместо видео: uri — файл картинки, скорости и звука нет. См. PhotoMotion. */
    public boolean photo;
    public boolean photoFill = true;    // заполнить кадр; false — фото целиком
    public int photoMotion = PhotoMotion.ZOOM_IN;
    public long motionUs = 0;           // длина движения, 0 — на всю часть
    public long motionOffUs = 0;        // сколько движения уже прошло к началу части
    // кадрирование: доли кадра (с учётом поворота), 0..1
    public float cropL = 0f, cropT = 0f, cropR = 1f, cropB = 1f;

    public int dispW() { return rot % 180 == 0 ? rawW : rawH; }
    public int dispH() { return rot % 180 == 0 ? rawH : rawW; }
    /** Сколько файла занимает отрезок, мкс. */
    public long srcSpanUs() { return curve == null ? Math.round(durationUs * (double) speed) : map().source(durationUs) - srcStartUs; }

    /** Время части ↔ время файла. Всё, что переводит одно в другое, идёт через эту карту. */
    TimeMap map() {
        if (curve == null) return new TimeMap(srcStartUs, speed);
        Object[] k = mapKey;
        if (k != null && k[0] == curve && (long) k[1] == srcStartUs && (long) k[2] == curveSrcUs && (long) k[3] == curveSpanUs) return (TimeMap) k[4];
        TimeMap m = new TimeMap(srcStartUs, speed, curve, curveSrcUs, curveSpanUs);
        mapKey = new Object[]{curve, srcStartUs, curveSrcUs, curveSpanUs, m};
        return m;
    }

    private Object[] mapKey;   // последняя карта: рисованию таймлайна она нужна много раз в кадре

    /** После разреза или обрезки средняя скорость куска с кривой другая. */
    private void average() { if (curve != null && durationUs > 0) speed = (float) (srcSpanUs() / (double) durationUs); }
    public long frames() { return durationUs * Resampler.OUT_RATE / 1000000L; }

    public boolean hasCrop() { return cropL > 0.001f || cropT > 0.001f || cropR < 0.999f || cropB < 0.999f; }
    /** Размер кадра после кадрирования, пиксели. */
    public int effW() { return Math.max(2, Math.round((cropR - cropL) * dispW())); }
    public int effH() { return Math.max(2, Math.round((cropB - cropT) * dispH())); }

    public void setCrop(float l, float t, float r, float b) {
        cropL = l; cropT = t; cropR = r; cropB = b;
    }

    /** Звук придётся декодировать заново (отрезок изменился). */
    public void dropPcm() {
        if (pcm != null) {
            try { pcm.delete(); } catch (Throwable ignored) { }
            pcm = null;
        }
    }

    /** Новая часть из того же отрезка с тем же видом; без перехода, субтитров и готового звука (файл звука у каждой части свой). */
    private Clip twin() {
        Clip n = new Clip();
        n.uri = uri;
        n.name = name;
        n.srcStartUs = srcStartUs;
        n.durationUs = durationUs;
        n.srcDurUs = srcDurUs;
        n.rawW = rawW; n.rawH = rawH; n.rot = rot;
        n.hasAudio = hasAudio;
        n.thumb = thumb;
        n.setCrop(cropL, cropT, cropR, cropB);
        n.speed = speed; n.curve = curve; n.curveSrcUs = curveSrcUs; n.curveSpanUs = curveSpanUs; n.filter = filter; n.filterPct = filterPct; n.adj = adj.clone(); n.mask = mask.copy(); n.framing = framing.copy(); n.zoomKeys = zoomKeys; n.tooFast = tooFast; n.fx = fx; n.transUs = transUs; n.volPct = volPct;
        n.photo = photo; n.photoFill = photoFill; n.photoMotion = photoMotion; n.motionUs = motionUs; n.motionOffUs = motionOffUs;
        return n;
    }

    /** Копия части вместе с субтитрами, без перехода. */
    public Clip duplicate() {
        Clip n = twin();
        for (Cue q : cues) n.cues.add(q.copy());
        return n;
    }

    /** Разрезает отрезок: этот клип становится первой частью, возвращается вторая. */
    public Clip splitAt(long localUs) {
        Clip n = twin();
        n.srcStartUs = map().source(localUs);
        n.durationUs = durationUs - localUs;
        List<Cue> head = new ArrayList<>(), tail = new ArrayList<>();
        for (Cue q : cues) {
            if (q.endUs <= localUs) head.add(q);
            else if (q.startUs >= localUs) tail.add(q.copyShifted(-localUs));
            else {   // субтитр на границе — делим по времени
                Cue t = q.copyShifted(-localUs);   // субтитр на границе: слова и тайминги остаются у обеих частей
                t.startUs = 0;
                q.endUs = localUs;
                head.add(q);
                tail.add(t);
            }
        }
        cues = head;
        n.cues = tail;
        if (photo) PhotoMotion.onSplit(this, n, localUs, durationUs);
        durationUs = localUs;
        average();
        n.average();
        dropPcm();
        return n;
    }

    /** Постоянная скорость; отрезок файла остаётся тем же, поэтому длина и субтитры пересчитываются. */
    public void changeSpeed(float ns) {
        if (photo) return;   // у фото нет скорости, его длина задаётся прямо
        ns = Math.max(MIN_SPEED, Math.min(MAX_SPEED, ns));
        TimeMap was = map();
        long dur = Math.round((curve == null ? durationUs * (double) speed : srcSpanUs()) / ns);
        curve = null;
        curveSrcUs = curveSpanUs = 0;
        if (speed != ns) tooFast = false;
        speed = ns;
        retime(was, dur);
    }

    /** Скорость по точкам (см. SpeedCurve) на всём отрезке файла. Одинаковые точки — просто постоянная скорость. */
    void changeCurve(float[] v) {
        if (photo) return;
        float[] n = v.clone();
        for (int i = 0; i < n.length; i++) n[i] = Math.max(SpeedCurve.MIN, Math.min(SpeedCurve.MAX, n[i]));
        if (SpeedCurve.constant(n)) {
            changeSpeed(n[0]);
            return;
        }
        if (curve != null && java.util.Arrays.equals(curve, n) && SpeedCurve.whole(this)) return;   // та же кривая на том же отрезке
        TimeMap was = map();
        long span = Math.max(1, srcSpanUs());
        curve = n;
        tooFast = false;
        curveSrcUs = srcStartUs;
        curveSpanUs = span;
        retime(was, map().local(srcStartUs + span));
        average();
    }

    /** Субтитры и слова остаются на своих местах в файле. */
    private void retime(TimeMap was, long dur) {
        TimeMap now = map();
        durationUs = dur;
        for (Cue q : cues) {
            q.startUs = Math.round(now.localAt(was.sourceAt(q.startUs)));
            q.endUs = Math.round(now.localAt(was.sourceAt(q.endUs)));
            if (q.wordStartUs != null) for (int i = 0; i < q.wordStartUs.length; i++) q.wordStartUs[i] = Math.round(now.localAt(was.sourceAt(q.wordStartUs[i])));
        }
        dropPcm();
    }

    /** Субтитры, распознанные по звуку отрезка с обычной скоростью: переводит их время во время части. */
    List<Cue> fromSource(List<Cue> heard) {
        TimeMap m = map();
        for (Cue q : heard) {
            q.startUs = Math.max(0, m.local(srcStartUs + q.startUs));
            q.endUs = Math.min(durationUs, m.local(srcStartUs + q.endUs));
            if (q.wordStartUs != null) for (int i = 0; i < q.wordStartUs.length; i++) q.wordStartUs[i] = m.local(srcStartUs + q.wordStartUs[i]);
        }
        heard.removeIf(q -> q.endUs <= q.startUs);
        return heard;
    }

    /** Новые границы отрезка в файле; субтитры сдвигаются вместе с началом. */
    public void trimTo(long newSrcStartUs, long newDurUs) {
        long shift = map().local(newSrcStartUs);
        srcStartUs = newSrcStartUs;
        durationUs = newDurUs;
        average();
        if (photo) PhotoMotion.onTrim(this, shift);
        if (shift != 0) for (Cue q : cues) q.shift(-shift);
        for (int i = cues.size() - 1; i >= 0; i--) {
            Cue q = cues.get(i);
            if (q.endUs <= 0 || q.startUs >= durationUs) { cues.remove(i); continue; }
            q.startUs = Math.max(0, q.startUs);
            q.endUs = Math.min(durationUs, q.endUs);
        }
        dropPcm();
    }
}
