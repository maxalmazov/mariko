package com.example.autosubs;

import java.util.List;

/**
 * Вертикальный кадр, который следит за лицом. Перенос Reframe.swift с теми же числами. Кто говорит, программа не знает:
 * выбирается самое заметное лицо (крупное и ближе к середине), и на другое кадр переходит не сразу.
 */
final class Reframe {
    private Reframe() { }

    /** Проверок в секунду. */
    static final int RATE = 3;
    /** Кадр стоит, пока лицо не ушло от его середины дальше этой доли ширины кадра. */
    static final double DEAD_ZONE = 0.18;
    /** Самое быстрое движение, ширин картинки в секунду. */
    static final double MAX_SPEED = 0.35;
    /** Постоянная сглаживания, с. */
    static final double SMOOTHING = 0.45;
    /** Другое лицо должно быть во столько раз заметнее и столько секунд подряд. */
    static final double SWITCH_RATIO = 1.6, SWITCH_HOLD = 0.8;

    /** Лица одного кадра: {слева, сверху, ширина, высота}, доли картинки. */
    static final class Sample {
        final long us;
        final List<double[]> faces;

        Sample(long us, List<double[]> faces) {
            this.us = us;
            this.faces = faces;
        }
    }

    /** Путь: середина видимого окна, доля ширины картинки. */
    static final class Path {
        final long[] t;
        final double[] cx;

        Path(long[] t, double[] cx) {
            this.t = t;
            this.cx = cx;
        }
    }

    /** Кадр уже 9:16 и подобные: слежение работает только в них. */
    static boolean vertical(double aspect) { return aspect < 0.75; }

    /** Ширина видимого окна, доля ширины картинки (1 — картинка не шире кадра). */
    static double window(double source, double output) { return source <= 0 || output <= 0 ? 1 : Math.min(1, output / source); }

    static double clamp(double cx, double window) {
        double half = window / 2;
        return half >= 0.5 ? 0.5 : Math.max(half, Math.min(1 - half, cx));
    }

    private static double midX(double[] f) { return f[0] + f[2] / 2; }

    private static double midY(double[] f) { return f[1] + f[3] / 2; }

    static double prominence(double[] f) {
        double off = Math.abs(midX(f) - 0.5) + 0.5 * Math.abs(midY(f) - 0.45);
        return f[2] * f[3] * Math.max(0.2, 1 - off);
    }

    private static double apart(double[] a, double[] b) { return Math.abs(midX(a) - midX(b)) + Math.abs(midY(a) - midY(b)); }

    static Path path(List<Sample> samples, double source, double output) {
        double w = window(source, output);
        long[] t = new long[samples.size()];
        double[] out = new double[t.length];
        double[] subject = null, rival = null;
        long since = 0;
        double target = 0.5, cx = 0.5;
        for (int i = 0; i < t.length; i++) {
            Sample s = samples.get(i);
            t[i] = s.us;
            if (w >= 0.999) {
                out[i] = 0.5;
                continue;
            }
            // 1. За каким лицом следить
            double[] best = null, same = null;
            for (double[] f : s.faces) {
                if (best == null || prominence(f) > prominence(best)) best = f;
                if (subject != null && (same == null || apart(f, subject) < apart(same, subject))) same = f;
            }
            if (best != null) {
                if (same != null && Math.abs(midX(same) - midX(subject)) < 0.25) {
                    subject = same;
                    if (best != same && prominence(best) > prominence(same) * SWITCH_RATIO) {
                        if (rival != null && Math.abs(midX(rival) - midX(best)) < 0.15) {
                            rival = best;
                            if (s.us - since >= SWITCH_HOLD * 1e6 - 1) {
                                subject = best;
                                rival = null;
                            }
                        } else {
                            rival = best;
                            since = s.us;
                        }
                    } else rival = null;
                } else {   // прежнего лица нет (или его ещё не было)
                    subject = best;
                    rival = null;
                }
            }
            // 2. Цель сдвигается, только когда лицо вышло из спокойной зоны; лица нет — кадр стоит
            if (subject != null && (i == 0 || Math.abs(midX(subject) - target) > DEAD_ZONE * w)) target = midX(subject);
            target = clamp(target, w);
            // 3. Плавно и не быстрее предела
            double dt = i == 0 ? 0 : Math.max(0, (s.us - samples.get(i - 1).us) / 1e6);
            if (i == 0) cx = target;
            else {
                double lim = MAX_SPEED * dt;
                cx += Math.max(-lim, Math.min(lim, (target - cx) * (1 - Math.exp(-dt / SMOOTHING))));
            }
            cx = clamp(cx, w);
            out[i] = cx;
        }
        return new Path(t, out);
    }

    /** Середина окна в этом месте файла вместе с ручным сдвигом. */
    static double center(Path p, double us, double shift, double window) {
        if (p == null || p.t.length == 0) return clamp(0.5 + shift, window);
        int i = Track.before(p.t, us), k = Math.min(i + 1, p.t.length - 1);
        return clamp(p.cx[i] + (p.cx[k] - p.cx[i]) * Track.part(p.t, i, us) + shift, window);
    }

    /**
     * Убирает случайные «лица»: детектор иногда видит лицо в узоре на одном кадре. Настоящее есть и в соседних (через один — тоже).
     */
    static List<Sample> steady(List<Sample> in) {
        if (in.size() < 3) return in;
        List<Sample> out = new java.util.ArrayList<>(in.size());
        for (int i = 0; i < in.size(); i++) {
            List<double[]> l = new java.util.ArrayList<>();
            for (double[] f : in.get(i).faces) {
                boolean seen = false;
                for (int k = Math.max(0, i - 2); k <= Math.min(in.size() - 1, i + 2) && !seen; k++) if (k != i) for (double[] g : in.get(k).faces)
                    if (apart(f, g) < 0.2 && f[2] < g[2] * 1.8 && g[2] < f[2] * 1.8) seen = true;
                if (seen) l.add(f);
            }
            out.add(new Sample(in.get(i).us, l));
        }
        return out;
    }
}
