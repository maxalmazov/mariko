package com.example.autosubs;

import java.util.List;

/** Стоп-кадр: неподвижная часть из кадра под линией. Чистая логика — проверяется тестом. */
final class FreezeFrame {
    private FreezeFrame() { }

    static final long LENGTH_US = 2_000_000L;
    /** Ближе к краю часть не режется: иначе остался бы кусок в пару кадров. */
    static final long EDGE_US = 50_000L;

    /** Какое место исходного файла видно под линией. */
    static long sourceUs(Clip c, long localUs) {
        long l = Math.max(0, Math.min(localUs, c.durationUs - 1));
        return c.map().source(l);
    }

    /** Часть-кадр (место подвижного кадра потом ставит MovingFrame.freeze): вписан как видео вокруг, с тем же кадрированием, фильтром, коррекцией и маской. */
    static Clip still(android.net.Uri file, int w, int h, Clip of) {
        Clip n = PhotoMotion.part(file, "Стоп-кадр", w, h);
        n.durationUs = LENGTH_US;
        n.photoMotion = PhotoMotion.NONE;
        n.photoFill = false;
        n.setCrop(of.cropL, of.cropT, of.cropR, of.cropB);
        n.filter = of.filter;
        n.filterPct = of.filterPct;
        n.adj = of.adj.clone();
        n.mask = of.mask.copy();
        n.fx = of.fx;   // звука у кадра нет, но настройка звука видео читается с первой части
        return n;
    }

    /** Ставит кадр в часть c и возвращает его номер, или -1, если части уже нет. */
    static int insert(List<Clip> clips, Clip c, long localUs, Clip still) {
        int i = clips.indexOf(c);
        if (i < 0) return -1;
        if (localUs <= EDGE_US) {
            // переход стоял перед частью — теперь перед ней кадр
            still.trans = c.trans;
            still.transUs = c.transUs;
            c.trans = 0;
        } else {
            if (localUs < c.durationUs - EDGE_US) clips.add(i + 1, c.splitAt(localUs));
            i++;
        }
        clips.add(i, still);
        return i;
    }
}
