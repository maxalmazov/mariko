package com.example.autosubs;

import android.content.Context;
import android.graphics.Rect;
import android.text.Layout;
import android.view.View;
import android.widget.EditText;
import android.widget.ScrollView;

/**
 * Содержимое панели с прокруткой. Не выше 40% экрана и уступает место просмотру: он не бывает уже полоски.
 * Пока открыта клавиатура, делит с просмотром то, что осталось над ней, и держит поле на виду.
 */
final class PanelScroll extends ScrollView {
    private final TypingMode typing;
    private final View screen;
    private final View[] others;
    private int seenTop = -1, seenBottom, seenHeight;

    /** screen — всё место редактора, others — что ещё стоит по высоте, кроме просмотра. */
    PanelScroll(EditorActivity e, TypingMode typing, View screen, View... others) {
        super(e);
        this.typing = typing;
        this.screen = screen;
        this.others = others;
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
    }

    static int margin(Context c) { return Ui.dp(c, 8); }

    /** Высота панели: full — весь экран, room — место редактора, used — остальные части, head — шапка панели. */
    static int limit(int full, int room, int used, int head) {
        int max = Math.round(full * 0.40f);
        if (room <= 0) return max;   // ещё не измерено
        return Math.max(Math.round(full * 0.22f), Math.min(max, room - used - head - Math.round(full * 0.22f)));
    }

    /** Убрана с экрана сама или вместе с тем, в чём лежит. */
    private static boolean gone(View v) {
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) if (((View) p).getVisibility() == GONE) return true;
        return false;
    }

    @Override public void requestChildFocus(View child, View focused) {
        typing.focused(getScrollY());
        super.requestChildFocus(child, focused);
    }

    @Override protected void onMeasure(int w, int h) {
        int used = 0;
        for (View v : others) if (v != null && !gone(v)) used += v.getMeasuredHeight();
        if (!typing.on()) {
            int max = limit(getResources().getDisplayMetrics().heightPixels, screen.getHeight(), used, Ui.dp(getContext(), 88));
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            return;
        }
        // над панелью строка «Готово», вокруг — отступы панели и просмотра
        used += Ui.dp(getContext(), 48 + 16 + 6);
        EditText f = typing.field();
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(typing.limit(used, f), MeasureSpec.AT_MOST));
        int max = typing.limit(used, f);   // поле могло вырасти на строку
        if (getMeasuredHeight() < max && getChildAt(0).getMeasuredHeight() > getMeasuredHeight()) super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        EditText f = typing.on() ? typing.field() : null;
        if (f == null) {
            seenTop = -1;
            return;
        }
        Rect p = new Rect(0, 0, f.getWidth(), f.getHeight());
        offsetDescendantRectToMyCoords(f, p);
        // крутим, только когда поле сдвинулось или место изменилось: иначе не дали бы прокрутить пальцем
        if (p.top == seenTop && p.bottom == seenBottom && getHeight() == seenHeight) return;
        seenTop = p.top;
        seenBottom = p.bottom;
        seenHeight = getHeight();
        int m = margin(getContext()), caretTop = p.top, caretBottom = p.bottom;
        Layout x = f.getLayout();
        if (x != null && f.getSelectionEnd() >= 0) {
            int line = x.getLineForOffset(f.getSelectionEnd()), y = p.top + f.getTotalPaddingTop() - f.getScrollY();
            caretTop = y + x.getLineTop(line);
            caretBottom = y + x.getLineBottom(line);
        }
        scrollTo(0, TypingRoom.scroll(getScrollY(), getHeight(), getChildAt(0).getHeight(), p.top - m, p.bottom + m, caretTop, caretBottom));
    }
}
