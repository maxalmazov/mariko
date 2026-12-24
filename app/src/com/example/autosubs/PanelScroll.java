package com.example.autosubs;

import android.content.Context;
import android.graphics.Rect;
import android.text.Layout;
import android.view.View;
import android.widget.EditText;
import android.widget.ScrollView;

/**
 * Содержимое панели с прокруткой. Высота у всех вкладок одна (см. PanelRoom), поэтому видео не прыгает.
 * Пока открыта клавиатура, делит с просмотром то, что осталось над ней, и держит поле на виду.
 */
final class PanelScroll extends ScrollView {
    private final TypingMode typing;
    /** Настройка одного инструмента: панель не выше своего содержимого. */
    private final boolean adjust;
    private final View[] others;
    private int seenTop = -1, seenBottom, seenHeight;

    /** others — что ещё стоит по высоте, кроме просмотра; последним таймлайн. */
    PanelScroll(EditorActivity e, TypingMode typing, boolean adjust, View... others) {
        super(e);
        this.typing = typing;
        this.adjust = adjust;
        this.others = others;
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
    }

    static int margin(Context c) { return Ui.dp(c, 8); }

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
        // пока не печатают, высота панели от таймлайна не зависит: место ему уступает видео
        for (View v : others) if (v != null && !gone(v) && (typing.on() || v != others[others.length - 1])) used += v.getLayoutParams().height > 0 ? v.getLayoutParams().height : v.getMeasuredHeight();
        if (!typing.on()) {
            Context c = getContext();
            int head = Ui.dp(c, PanelHost.HEAD);
            int tall = PanelRoom.content(getResources().getDisplayMetrics().heightPixels, typing.room(), used + Ui.dp(c, 6), head, Ui.dp(c, PanelRoom.TIMELINE), Ui.dp(c, PanelRoom.VIDEO), Ui.dp(c, PanelRoom.CONTENT));
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(tall, adjust ? MeasureSpec.AT_MOST : MeasureSpec.EXACTLY));
            return;
        }
        // над панелью строка «Готово», вокруг — отступы панели и просмотра
        used += Ui.dp(getContext(), 48 + 6);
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
