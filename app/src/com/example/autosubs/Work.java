package com.example.autosubs;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Держит приложение живым и показывает уведомление с прогрессом, пока идёт долгая работа (экспорт, распознавание, скачивание). */
public class Work extends Service {
    private static final String CH = "work";
    private static final int ID = 7;

    static Notification build(Context c, String title, String text, float frac) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_mic).setContentTitle(title).setContentText(text).setOnlyAlertOnce(true).setOngoing(true);
        if (frac >= 0f) b.setProgress(1000, Math.round(frac * 1000), false);
        else b.setProgress(0, 0, true);
        try {
            Intent i = new Intent(c, EditorActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            b.setContentIntent(android.app.PendingIntent.getActivity(c, 0, i, android.app.PendingIntent.FLAG_IMMUTABLE));
        } catch (Throwable ignored) {
        }
        return b.build();
    }

    private static void channel(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(CH, "Работа Mariko", NotificationManager.IMPORTANCE_LOW));
        }
    }

    /**
     * Запуски, до которых служба ещё не дошла. Остановить её в это время нельзя: Android ждёт startForeground
     * после каждого startForegroundService и иначе роняет приложение. Короткая работа успевает закончиться раньше.
     */
    private static int pending;
    private static boolean stopLater;

    public static void start(Context c, String title) {
        synchronized (Work.class) {
            pending++;
            stopLater = false;
        }
        try {
            channel(c);
            Intent i = new Intent(c, Work.class).putExtra("title", title);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable refused) {
            synchronized (Work.class) { pending--; }
        }
    }

    public static void update(Context c, String title, String text, float frac) {
        try {
            ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).notify(ID, build(c, title, text, frac));
        } catch (Throwable ignored) {
        }
    }

    public static void stop(Context c) {
        synchronized (Work.class) {
            if (pending > 0) {
                stopLater = true;   // остановится сама, как только покажет уведомление
                return;
            }
        }
        try {
            c.stopService(new Intent(c, Work.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        channel(this);
        String t = intent != null && intent.getStringExtra("title") != null ? intent.getStringExtra("title") : "Mariko";
        Notification n = build(this, t, "Работаю…", -1f);
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(ID, n);
        } catch (Throwable ignored) {
        }
        boolean over;
        synchronized (Work.class) {
            if (pending > 0) pending--;
            over = pending == 0 && stopLater;
            if (over) stopLater = false;
        }
        if (over) {
            stopForeground(true);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        stopForeground(true);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
