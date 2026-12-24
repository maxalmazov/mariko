package com.example.autosubs;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

/** Пока держат ползунок или двигают что-то на видео, всё остальное на экране почти прозрачно. Места ничего не меняет. */
final class Spotlight {
    private Spotlight() { }

    static final float DIM = 0.1f;
    private static final int MS = 120;
    private static final List<View> dimmed = new ArrayList<>();
    private static final List<Float> before = new ArrayList<>();

    /** keep остаётся видимым; видео — всегда. В окнах поверх редактора ничего не гаснет. */
    static void hold(View keep) {
        release();
        Activity a = Message.activity(keep.getContext());
        if (!(a instanceof EditorActivity) || keep.getRootView() != a.getWindow().getDecorView()) return;
        View video = ((EditorActivity) a).messageAnchor(), root = a.findViewById(android.R.id.content);
        for (View v = keep; v != root && v.getParent() instanceof ViewGroup; v = (View) v.getParent()) {
            ViewGroup p = (ViewGroup) v.getParent();
            for (int i = 0; i < p.getChildCount(); i++) {
                View x = p.getChildAt(i);
                if (x == v || x == video || x.getVisibility() != View.VISIBLE) continue;
                dimmed.add(x);
                before.add(x.getAlpha());
                x.animate().alpha(DIM).setDuration(MS).start();
            }
        }
    }

    static void release() {
        for (int i = 0; i < dimmed.size(); i++) dimmed.get(i).animate().alpha(before.get(i)).setDuration(MS).start();
        dimmed.clear();
        before.clear();
    }
}
