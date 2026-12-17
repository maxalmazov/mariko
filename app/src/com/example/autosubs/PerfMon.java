package com.example.autosubs;

import android.content.Context;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Скрытая диагностика производительности (Настройки → О приложении → 7 нажатий на версию).
 * Раз в секунду пишет память и загрузку процессора, считает кадры интерфейса и засекает долгие операции.
 */
final class PerfMon {
    private PerfMon() {}

    private static final String PREFS = "perf";
    private static volatile boolean on;
    private static Context app;
    private static HandlerThread thread;
    private static Handler h;

    static final class Sample {
        long t;            // мс от начала записи
        int heapMb, nativeMb, pssMb, threads;
        float cpu;         // % одного ядра
        float fps;
        int janks;
    }

    private static final ArrayDeque<Sample> SAMPLES = new ArrayDeque<>();
    private static final List<String> EVENTS = new ArrayList<>();
    private static long t0;
    private static long lastCpuTicks = -1, lastCpuWall;
    // кадры интерфейса (только главный поток)
    private static int frames, janks;
    private static long lastFrameNs;
    private static long totalFrames, totalJanks;
    private static int peakHeap, peakNative, peakPss, peakThreads;
    private static float peakCpu, sumCpu;
    private static int cpuN;

    static boolean unlocked(Context c) { return c.getSharedPreferences(PREFS, 0).getBoolean("unlocked", false); }
    static void setUnlocked(Context c, boolean v) { c.getSharedPreferences(PREFS, 0).edit().putBoolean("unlocked", v).apply(); }
    static boolean enabled(Context c) { return c.getSharedPreferences(PREFS, 0).getBoolean("on", false); }
    static boolean running() { return on; }

    static void setEnabled(Context c, boolean v) {
        c.getSharedPreferences(PREFS, 0).edit().putBoolean("on", v).apply();
        if (v) start(c); else stop();
    }

    /** Вызывается при запуске экранов: если запись включена, продолжает её. */
    static void resume(Context c) {
        if (enabled(c)) start(c);
    }

    static synchronized void start(Context c) {
        if (on) return;
        app = c.getApplicationContext();
        on = true;
        if (t0 == 0) {
            t0 = SystemClock.elapsedRealtime();
            event("Запись начата");
        }
        thread = new HandlerThread("perfmon");
        thread.start();
        h = new Handler(thread.getLooper());
        h.post(sampler);
        new Handler(Looper.getMainLooper()).post(() -> {
            lastFrameNs = 0;
            Choreographer.getInstance().postFrameCallback(frameCb);
        });
    }

    static synchronized void stop() {
        if (!on) return;
        on = false;
        event("Запись остановлена");
        if (thread != null) thread.quitSafely();
        thread = null;
        h = null;
    }

    static synchronized void clear() {
        SAMPLES.clear();
        EVENTS.clear();
        t0 = on ? SystemClock.elapsedRealtime() : 0;
        totalFrames = totalJanks = 0;
        peakHeap = peakNative = peakPss = peakThreads = 0;
        peakCpu = sumCpu = 0;
        cpuN = 0;
        lastCpuTicks = -1;
    }

    private static final Choreographer.FrameCallback frameCb = new Choreographer.FrameCallback() {
        @Override public void doFrame(long ns) {
            if (!on) return;
            if (lastFrameNs != 0) {
                long d = ns - lastFrameNs;
                // кадр дольше ~2 обычных (при 60 Гц) — заметное подтормаживание; простой дольше 0,5 с не считаем
                if (d < 500_000_000L) {
                    synchronized (PerfMon.class) {
                        frames++;
                        if (d > 34_000_000L) janks++;
                    }
                }
            }
            lastFrameNs = ns;
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private static final Runnable sampler = new Runnable() {
        int n;
        @Override public void run() {
            if (!on || h == null) return;
            try {
                sample(n++ % 5 == 0);
            } catch (Throwable ignored) {
            }
            Handler hh = h;
            if (hh != null) hh.postDelayed(this, 1000);
        }
    };

    private static int lastPss;

    private static void sample(boolean withPss) {
        Sample s = new Sample();
        s.t = SystemClock.elapsedRealtime() - t0;
        Runtime rt = Runtime.getRuntime();
        s.heapMb = (int) ((rt.totalMemory() - rt.freeMemory()) >> 20);
        s.nativeMb = (int) (Debug.getNativeHeapAllocatedSize() >> 20);
        if (withPss) {   // PSS — вся память процесса (с графикой и кодеками); считается дольше, поэтому раз в 5 с
            Debug.MemoryInfo mi = new Debug.MemoryInfo();
            Debug.getMemoryInfo(mi);
            lastPss = mi.getTotalPss() / 1024;
        }
        s.pssMb = lastPss;
        s.threads = threads();
        long ticks = cpuTicks();
        long wall = SystemClock.elapsedRealtime();
        if (ticks >= 0 && lastCpuTicks >= 0 && wall > lastCpuWall) {
            // тики в сотых долях секунды (USER_HZ = 100 на Android)
            s.cpu = (ticks - lastCpuTicks) * 10f * 100f / (wall - lastCpuWall);
        }
        lastCpuTicks = ticks;
        lastCpuWall = wall;
        synchronized (PerfMon.class) {
            s.fps = frames;
            s.janks = janks;
            totalFrames += frames;
            totalJanks += janks;
            frames = 0;
            janks = 0;
            SAMPLES.addLast(s);
            while (SAMPLES.size() > 7200) SAMPLES.removeFirst();
            peakHeap = Math.max(peakHeap, s.heapMb);
            peakNative = Math.max(peakNative, s.nativeMb);
            peakPss = Math.max(peakPss, s.pssMb);
            peakThreads = Math.max(peakThreads, s.threads);
            peakCpu = Math.max(peakCpu, s.cpu);
            sumCpu += s.cpu;
            cpuN++;
        }
    }

    private static long cpuTicks() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/stat"))) {
            String l = r.readLine();
            String[] f = l.substring(l.lastIndexOf(')') + 2).split(" ");
            return Long.parseLong(f[11]) + Long.parseLong(f[12]);   // utime + stime
        } catch (Throwable t) {
            return -1;
        }
    }

    private static int threads() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/status"))) {
            String l;
            while ((l = r.readLine()) != null) if (l.startsWith("Threads:")) return Integer.parseInt(l.substring(8).trim());
        } catch (Throwable ignored) {
        }
        return 0;
    }

    static synchronized void event(String e) {
        if (t0 == 0 && !on) return;
        long t = t0 == 0 ? 0 : SystemClock.elapsedRealtime() - t0;
        EVENTS.add(clock(t) + "  " + e);
        while (EVENTS.size() > 400) EVENTS.remove(0);
    }

    /** Засечь долгую операцию: begin(...) → end(token, итог). */
    static long begin(String what) {
        if (!on) return 0;
        event("▶ " + what);
        return SystemClock.elapsedRealtime();
    }

    static void end(long token, String what) {
        if (!on || token == 0) return;
        long ms = SystemClock.elapsedRealtime() - token;
        event("■ " + what + String.format(Locale.ROOT, " — %.1f с", ms / 1000f));
    }

    /** Отношение «длина материала / время обработки»: >1 — быстрее реального времени. */
    static String speed(long mediaUs, long token) {
        if (token == 0) return "";
        long ms = Math.max(1, SystemClock.elapsedRealtime() - token);
        return String.format(Locale.ROOT, ", материал %.1f с, скорость %.2f×", mediaUs / 1e6, mediaUs / 1000.0 / ms);
    }

    private static String clock(long ms) {
        long s = ms / 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
    }

    /** Короткая строка для экрана настроек. */
    static synchronized String live() {
        Sample s = SAMPLES.peekLast();
        if (s == null) return on ? "Собираю данные…" : "Запись выключена";
        return String.format(Locale.ROOT, "Java %d МБ · native %d МБ · всего %d МБ\nCPU %.0f%% · потоков %d · кадров/с %.0f",
                s.heapMb, s.nativeMb, s.pssMb, s.cpu, s.threads, s.fps);
    }

    static synchronized String report(Context c) {
        StringBuilder b = new StringBuilder();
        String ver = "";
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            ver = pi.versionName + " (" + pi.versionCode + ")";
        } catch (Throwable ignored) { }
        Runtime rt = Runtime.getRuntime();
        android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        b.append("Mariko perf report\n");
        b.append("App ").append(ver).append('\n');
        b.append("Device ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        b.append("Cores ").append(rt.availableProcessors())
                .append(", heap limit ").append(rt.maxMemory() >> 20).append(" MB")
                .append(", memoryClass ").append(am.getMemoryClass()).append(" MB")
                .append(", RAM ").append(mi.totalMem >> 20).append(" MB, free ").append(mi.availMem >> 20).append(" MB")
                .append(mi.lowMemory ? " (LOW)" : "").append('\n');
        long dur = SAMPLES.isEmpty() ? 0 : SAMPLES.peekLast().t;
        b.append("\n== Summary (").append(clock(dur)).append(") ==\n");
        b.append(String.format(Locale.ROOT, "Peak: java %d MB, native %d MB, PSS %d MB, threads %d\n", peakHeap, peakNative, peakPss, peakThreads));
        b.append(String.format(Locale.ROOT, "CPU: avg %.0f%%, peak %.0f%% (100%% = one core)\n", cpuN == 0 ? 0 : sumCpu / cpuN, peakCpu));
        b.append(String.format(Locale.ROOT, "UI frames: %d, janky %d (%.1f%%)\n", totalFrames, totalJanks, totalFrames == 0 ? 0 : totalJanks * 100f / totalFrames));
        // рост памяти: среднее первых и последних 30 замеров
        if (SAMPLES.size() >= 60) {
            Sample[] a = SAMPLES.toArray(new Sample[0]);
            long f = 0, l = 0;
            for (int i = 0; i < 30; i++) { f += a[i].pssMb; l += a[a.length - 1 - i].pssMb; }
            b.append(String.format(Locale.ROOT, "PSS first 30 s avg %d MB → last 30 s avg %d MB\n", f / 30, l / 30));
        }
        try {
            b.append("Caches: ").append(StickerStore.memoryInfo()).append("; ").append(FilmStrip.memoryInfo()).append('\n');
        } catch (Throwable ignored) { }
        b.append("\n== Events ==\n");
        for (String e : EVENTS) b.append(e).append('\n');
        b.append("\n== Samples (every 5 s): time heap/native/pss MB, cpu%, threads, fps, janks ==\n");
        int i = 0;
        for (Sample s : SAMPLES) {
            if (i++ % 5 != 0) continue;
            b.append(String.format(Locale.ROOT, "%s %d/%d/%d %.0f%% t%d %.0ffps j%d\n", clock(s.t), s.heapMb, s.nativeMb, s.pssMb, s.cpu, s.threads, s.fps, s.janks));
        }
        return b.toString();
    }
}
