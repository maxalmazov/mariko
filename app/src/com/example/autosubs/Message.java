package com.example.autosubs;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

/**
 * Короткое сообщение (docs/design.md, раздел 9): в редакторе — вверху видео, в окне — в строке его заголовка.
 * Касания пропускает, исчезает само. То, что в две строки не помещается, показывается окном: см. problem.
 */
final class Message {
    private Message() { }

    /** Экран, у которого есть место для сообщений. */
    interface Host { View messageAnchor(); }

    static final int MS = 3000;
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final ArrayList<WeakReference<Dialog>> windows = new ArrayList<>();
    private static WeakReference<TextView> now = new WeakReference<>(null);
    private static final Runnable hide = () -> remove(now.get());

    /** Окно приложения открывается: пока оно на экране, сообщения показываются в нём. */
    static void window(Dialog d) {
        for (int i = windows.size() - 1; i >= 0; i--) if (windows.get(i).get() == null) windows.remove(i);
        windows.add(new WeakReference<>(d));
    }

    static Activity activity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    private static Dialog top(Activity a) {
        for (int i = windows.size() - 1; i >= 0; i--) {
            Dialog d = windows.get(i).get();
            if (d != null && d.isShowing() && d.getWindow() != null && activity(d.getContext()) == a) return d;
        }
        return null;
    }

    static void show(Context c, String text) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            UI.post(() -> show(c, text));
            return;
        }
        Activity a = activity(c);
        if (a == null || a.isDestroyed() || a.isFinishing()) {
            background(c, text);
            return;
        }
        remove(now.get());
        Dialog d = top(a);
        ViewGroup in = d != null ? (ViewGroup) d.getWindow().getDecorView() : a.findViewById(android.R.id.content);
        View over = d == null && a instanceof Host ? ((Host) a).messageAnchor() : null;
        TextView t = Ui.text(a, text, Kit.CHIP, Ui.TEXT, false);
        t.setTag("message");
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setBackground(Ui.round(a, Ui.SURFACE2, 28));
        t.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), Ui.dp(a, 8));
        t.setElevation(Ui.dp(a, 8));
        // в заголовке окна по краям стоят кнопки, над видео их нет
        int side = Ui.dp(a, over == null ? 54 : 24), top = Ui.dp(a, 6);
        if (over != null) {
            int[] p = new int[2], q = new int[2];
            over.getLocationOnScreen(p);
            in.getLocationOnScreen(q);
            top = p[1] - q[1] + Ui.dp(a, 8);
        } else if (d != null && in.getRootWindowInsets() != null && in.getHeight() > a.getResources().getDisplayMetrics().heightPixels * 0.9f) top += in.getRootWindowInsets().getSystemWindowInsetTop();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.setMargins(side, top, side, 0);
        in.addView(t, lp);
        now = new WeakReference<>(t);
        t.setAlpha(0f);
        t.animate().alpha(1f).setDuration(150).start();
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        t.announceForAccessibility(text);
        UI.removeCallbacks(hide);
        UI.postDelayed(hide, MS);
    }

    /** Экран закрыт, а фоновая работа закончилась: кроме системного сообщения, показать его негде. */
    static void background(Context c, String text) {
        UI.post(() -> Toast.makeText(c.getApplicationContext(), text, Toast.LENGTH_LONG).show());
    }

    /** Столько знаков помещается в две строки и на узком экране. */
    static final int FITS = 70;

    /** Заранее неизвестный текст: короткий — сообщением, длинный — окном с этим заголовком. */
    static void tell(Context c, String title, String text) {
        if (text != null && text.length() <= FITS) show(c, text);
        else problem(c, title, text);
    }

    /** Ошибка с подробностями: в две строки не помещается, поэтому окно. */
    static void problem(Context c, String title, String detail) {
        Activity a = activity(c);
        if (a == null || a.isDestroyed() || a.isFinishing()) {
            background(c, title);
            return;
        }
        Ui.dialog(a).setTitle(title).setMessage(detail).setPositiveButton("Понятно", null).show();
    }

    private static void remove(TextView t) {
        if (t == null || !(t.getParent() instanceof ViewGroup)) return;
        ((ViewGroup) t.getParent()).removeView(t);
    }
}
