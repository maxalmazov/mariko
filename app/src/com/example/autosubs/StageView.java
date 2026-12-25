package com.example.autosubs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** Окно предпросмотра: видео + субтитры, которые рисуются тем же кодом, что и при экспорте. */
public class StageView extends ViewGroup {
    public interface Callback {
        void onTap();
        void onSubtitleTap();
        /** «Расположение»: выбран слой, субтитр или ничего. */
        default void onChosen(Sticker st, boolean text) { }
        /** Палец держат на видео. @return false, если показывать «без эффекта» нечего */
        default boolean onCompare(boolean on) { return false; }
        /** Субтитр двигают/масштабируют/вращают пальцами: значения уже записаны в style. */
        void onTransforming();
        /** Перед первым изменением style в этом жесте. */
        default void onTransformStart() { }
        void onDragEnd();
        default void onStickerTap(Sticker s) { }
        default void onStickerStart(Sticker s) { }
        default void onStickerChanged(Sticker s) { }
        default void onStickerDragEnd(Sticker s) { }
    }

    public final TextureView tv;
    public final SubtitleOverlay ov;
    /** Фото: слой между видео и субтитрами, во весь кадр. */
    final PhotoStage ph;
    /** Контур маски: поверх всего, виден только в инструменте «Маска». */
    final MaskView mask;
    /** Приближение пальцами, виден только в инструменте «Приближение». */
    final ZoomView zoom;
    /** Слой для инструментов: не больше одного видимого сразу. */
    private final android.widget.FrameLayout tools;
    private final ImageView badge;
    private float canvasAspect = 16f / 9f;
    private int vidW = 16, vidH = 9;
    private float cropL = 0f, cropT = 0f, cropR = 1f, cropB = 1f;
    private int cl, ct, cw, ch, vl, vt, vw, vh, fullW, fullH;

    public StageView(Context c) {
        super(c);
        setBackgroundColor(0xFF000000);
        tv = new TextureView(c);
        ov = new SubtitleOverlay(c);
        ph = new PhotoStage(c);
        mask = new MaskView(c);
        zoom = new ZoomView(c);
        tools = new android.widget.FrameLayout(c);
        tools.addView(mask);
        tools.addView(zoom);
        badge = new ImageView(c);
        badge.setImageResource(R.drawable.ic_play);
        badge.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        int p = Ui.dp(c, 16);
        badge.setPadding(p, p, p, p);
        Kit.playBadge(badge);
        addView(tv);
        addView(ph);
        addView(ov);
        addView(tools);
        addView(badge);
    }

    public void setCallback(Callback cb) { ov.cb = cb; }

    public void setCanvasAspect(float a) {
        if (a > 0 && Math.abs(a - canvasAspect) > 0.001f) {
            canvasAspect = a;
            requestLayout();
        }
    }

    public void setVideoDims(int w, int h) {
        if (w > 0 && h > 0 && (w != vidW || h != vidH)) {
            vidW = w;
            vidH = h;
            requestLayout();
        }
    }

    /** Кадрирование (доли исходного кадра): в предпросмотре показывается только выбранная область. */
    public void setCrop(float l, float t, float r, float b) {
        if (l != cropL || t != cropT || r != cropR || b != cropB) {
            cropL = l; cropT = t; cropR = r; cropB = b;
            requestLayout();
        }
    }

    public void setPlayBadge(boolean visible) {
        badge.setVisibility(visible ? VISIBLE : GONE);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec), h = MeasureSpec.getSize(hSpec);
        setMeasuredDimension(w, h);
        cw = w;
        ch = Math.round(w / canvasAspect);
        if (ch > h) {
            ch = h;
            cw = Math.round(h * canvasAspect);
        }
        cl = (w - cw) / 2;
        ct = (h - ch) / 2;
        float cwf = Math.max(0.02f, cropR - cropL), chf = Math.max(0.02f, cropB - cropT);
        float va = (vidW * cwf) / (vidH * chf);
        vw = cw;
        vh = Math.round(cw / va);
        if (vh > ch) {
            vh = ch;
            vw = Math.round(ch * va);
        }
        vl = cl + (cw - vw) / 2;
        vt = ct + (ch - vh) / 2;
        fullW = Math.max(1, Math.round(vw / cwf));
        fullH = Math.max(1, Math.round(vh / chf));
        // Базовый размер: видео и оверлей рисуются в нём, а уменьшение области (открыли панель)
        // делается масштабом вида. Буфер видео не пересоздаётся — кадр не пропадает и не обрезается,
        // а переход анимируется плавно.
        String key = vidW + "x" + vidH + "|" + cropL + "," + cropT + "," + cropR + "," + cropB + "|" + canvasAspect;
        if (!key.equals(baseKey) || baseCw == 0) {
            baseKey = key;
            baseCw = Math.max(1, cw);
            baseCh = Math.max(1, ch);
            baseFullW = fullW;
            baseFullH = fullH;
            baseVw = vw;
            baseVh = vh;
            snap = true;   // геометрия изменилась по-настоящему: без анимации
        } else if (cw > baseCw + 1) {   // место выросло больше прежнего: рисуем в новом размере, а на экране картинка растёт с того же места
            float k = baseCw / (float) cw;
            curS *= k;
            baseCw = cw;
            baseCh = Math.max(1, ch);
            baseFullW = fullW;
            baseFullH = fullH;
            baseVw = vw;
            baseVh = vh;
        }
        tv.measure(MeasureSpec.makeMeasureSpec(baseFullW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(baseFullH, MeasureSpec.EXACTLY));
        ov.measure(MeasureSpec.makeMeasureSpec(baseCw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(baseCh, MeasureSpec.EXACTLY));
        tools.measure(MeasureSpec.makeMeasureSpec(baseCw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(baseCh, MeasureSpec.EXACTLY));
        ph.measure(MeasureSpec.makeMeasureSpec(baseCw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(baseCh, MeasureSpec.EXACTLY));
        badge.measure(MeasureSpec.makeMeasureSpec(Ui.dp(getContext(), 64), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Ui.dp(getContext(), 64), MeasureSpec.EXACTLY));
    }

    /** Переход между размерами видео. */
    static final int MS = 200;
    private String baseKey;
    private int baseCw, baseCh, baseFullW, baseFullH, baseVw, baseVh;
    private boolean snap = true;
    /** Текущие значения на экране: масштаб и левые верхние углы оверлея и видео. */
    private float curS = 1f, curOx, curOy, curTx, curTy;
    private android.animation.ValueAnimator anim;

    private void apply(float sc, float ox, float oy, float tx, float ty) {
        curS = sc; curOx = ox; curOy = oy; curTx = tx; curTy = ty;
        applyLens();
    }

    /** Увеличение вида в режиме фокуса. */
    ViewZoom lens = new ViewZoom();

    void applyLens() {
        float k = curS * lens.z, ox = lens.mapX(curOx), oy = lens.mapY(curOy);
        for (View v : new View[]{ov, tools, ph}) { v.setScaleX(k); v.setScaleY(k); v.setTranslationX(ox); v.setTranslationY(oy); }
        // видео масштабируется тем же коэффициентом, что и кадр
        tv.setScaleX(k); tv.setScaleY(k); tv.setTranslationX(lens.mapX(curTx)); tv.setTranslationY(lens.mapY(curTy));
    }

    /** Точек экрана в точке слоя инструментов: линии и ручки на нём не должны ни сжиматься, ни расти. */
    float unit() { return Math.max(0.01f, curS * lens.z); }

    /** Место картинки после анимации, без лупы: масштаб, слева, сверху. */
    float[] rest() { return new float[]{cw / (float) Math.max(1, baseCw), cl, ct}; }

    /** Картинка на экране сейчас. */
    android.graphics.RectF picture() { return new android.graphics.RectF(lens.mapX(cl), lens.mapY(ct), lens.mapX(cl + cw), lens.mapY(ct + ch)); }

    /** Экран разложен заново. */
    Runnable settled;

    // ---------------------------------------------------------------- режим фокуса
    private boolean free, arrange, lensing;
    private final android.graphics.Matrix back = new android.graphics.Matrix();

    /** free — два пальца увеличивают вид, arrange — пальцы двигают слои, см. SubtitleOverlay.arrange. */
    void hold(boolean free, boolean arrange) {
        this.free = free;
        this.arrange = arrange;
        ov.arrange = arrange;
        ov.invalidate();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) { return free || arrange; }

    private void toLayer(MotionEvent e) {
        MotionEvent m = MotionEvent.obtain(e);
        back.setTranslate(-lens.mapX(curOx), -lens.mapY(curOy));
        back.postScale(1 / unit(), 1 / unit());
        m.transform(back);
        ov.arrangeTouch(m);
        m.recycle();
    }

    private boolean focusTouch(MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) lensing = false;
        if (act == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2 && !(arrange && ov.chosen())) {
            lensing = true;
            if (arrange) {
                MotionEvent c = MotionEvent.obtain(e);
                c.setAction(MotionEvent.ACTION_CANCEL);
                toLayer(c);
                c.recycle();
            }
            lens.start((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2, SubtitleOverlay.dist(e));
            return true;
        }
        if (lensing) {
            if (act == MotionEvent.ACTION_MOVE && e.getPointerCount() >= 2) lens.move((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2, SubtitleOverlay.dist(e), getWidth(), getHeight());
            return true;
        }
        if (arrange) toLayer(e);
        return true;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        tv.setPivotX(0); tv.setPivotY(0);
        ov.setPivotX(0); ov.setPivotY(0);
        tools.setPivotX(0); tools.setPivotY(0);
        ph.setPivotX(0); ph.setPivotY(0);
        tv.layout(0, 0, baseFullW, baseFullH);
        tv.setClipBounds(new Rect(Math.round(cropL * baseFullW), Math.round(cropT * baseFullH),
                Math.round(cropL * baseFullW) + baseVw, Math.round(cropT * baseFullH) + baseVh));
        ov.layout(0, 0, baseCw, baseCh);
        ph.layout(0, 0, baseCw, baseCh);
        tools.layout(0, 0, baseCw, baseCh);
        final float ts = cw / (float) baseCw;
        final float tox = cl, toy = ct;
        // положение всего кадра видео (с учётом обрезки) в масштабе ts
        final float ttx = vl - cropL * baseFullW * ts, tty = vt - cropT * baseFullH * ts;
        if (anim != null) anim.cancel();
        if (!snap) apply(curS, curOx, curOy, curTx, curTy);   // размер слоёв мог вырасти: до анимации картинка там же
        if (snap || !isAttachedToWindow() || getWidth() == 0) {
            snap = false;
            apply(ts, tox, toy, ttx, tty);
        } else if (Math.abs(ts - curS) > 0.001f || Math.abs(tox - curOx) > 0.5f || Math.abs(toy - curOy) > 0.5f
                || Math.abs(ttx - curTx) > 0.5f || Math.abs(tty - curTy) > 0.5f) {
            final float s0 = curS, ox0 = curOx, oy0 = curOy, tx0 = curTx, ty0 = curTy;
            anim = android.animation.ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(MS);
            anim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
            anim.addUpdateListener(va -> {
                float f = (float) va.getAnimatedValue();
                apply(s0 + (ts - s0) * f, ox0 + (tox - ox0) * f, oy0 + (toy - oy0) * f, tx0 + (ttx - tx0) * f, ty0 + (tty - ty0) * f);
            });
            anim.start();
        }
        int bs = badge.getMeasuredWidth();
        badge.layout(cl + (cw - bs) / 2, ct + (ch - bs) / 2, cl + (cw + bs) / 2, ct + (ch + bs) / 2);
        if (settled != null) post(settled);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (free || arrange) return focusTouch(e);
        // касания за пределами кадра тоже переключают воспроизведение
        if (e.getAction() == MotionEvent.ACTION_UP && ov.cb != null) ov.cb.onTap();
        return true;
    }

    // ==================================================================================
    /** Субтитры поверх видео. Жесты как в сторис: тянуть — двигать, щипок — размер и поворот. */
    public static class SubtitleOverlay extends View {
        public StyleSettings style = new StyleSettings();
        Callback cb;
        private String text = "";
        private java.util.List<WordMark> marks = java.util.Collections.emptyList();
        private boolean frame;
        private Bitmap bmp;
        private int bx, by;
        private String key = "";
        private int ver;
        private final Rect rect = new Rect();
        private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float slop, hitPad;   // в точках экрана, см. slop() и pad()
        // состояние жеста
        private float downX, downY, startCx, startCy;
        private boolean dragging, downOnText, pinching;
        private float startDist, startAngle, startSize, startRot, startMidX, startMidY;
        private boolean snapX, snapY, snapRot;

        public SubtitleOverlay(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            hitPad = Ui.dp(c, 24);
            framePaint.setStyle(Paint.Style.STROKE);
            framePaint.setColor(0xFFFFFFFF);
            framePaint.setStrokeWidth(Ui.dp(c, 1.5f));
            framePaint.setPathEffect(new DashPathEffect(new float[]{Ui.dp(c, 6), Ui.dp(c, 4)}, 0));
            guidePaint.setColor(0xFF35D0BA);
            guidePaint.setStrokeWidth(Ui.dp(c, 1.5f));
        }

        /** Слой растянут или сжат: расстояния для пальца от этого не меняются. */
        private float slop() { return slop / Math.max(0.01f, getScaleX()); }

        private float pad() { return hitPad / Math.max(0.01f, getScaleX()); }

        private int activeWord = -1;
        // стикеры, видимые в этот момент
        public final java.util.List<Sticker> stickers = new java.util.ArrayList<>();
        public Sticker selSticker;
        public long timeUs;
        private final float[] an = new float[4], look = new float[3];
        /** Видео стоит. */
        boolean still = true;
        private long lastT = -1, lastChangeNs;
        private boolean liveDrawn;
        public void setTime(long t) {
            if (t != lastT) { lastT = t; lastChangeNs = System.nanoTime(); }
            timeUs = t;
            for (Sticker st : stickers) {
                if (!st.keys.isEmpty() && st != dragSticker) st.applyEval(t - st.startUs);
                if (st.anim != 0 || st.key.startsWith("g:") || st.key.startsWith("a:") || !st.keys.isEmpty()) invalidate();
            }
        }
        private Sticker dragSticker;
        private float sDownX, sDownY, sStartCx, sStartCy, sStartScale, sStartRot, sStartDist, sStartAng;
        private boolean sMoved, sPinch, sStarted;
        private final Paint stickerPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        public void setStickers(java.util.List<Sticker> list, Sticker sel) {
            boolean same = list.size() == stickers.size() && sel == selSticker;
            if (same) for (int i = 0; i < list.size(); i++) if (list.get(i) != stickers.get(i)) same = false;
            if (same) return;
            stickers.clear();
            stickers.addAll(list);
            selSticker = sel;
            invalidate();
        }

        private float stickerH(Sticker st, float w) {
            Bitmap b = StickerStore.bitmap(st.key, 128);
            return w * b.getHeight() / Math.max(1f, b.getWidth());
        }

        // ---------------------------------------------------------------- «Расположение»
        /** Слои двигают на крупном видео: рамка у выбранного, пустое место двигает его же. */
        boolean arrange;
        /** Выбран субтитр. */
        boolean textSel;
        private boolean onEmpty, textHeld;

        private boolean stickerSel() { return selSticker != null && stickers.contains(selSticker); }

        private boolean textShown() { return !rect.isEmpty(); }

        /** Есть что двигать двумя пальцами: только выбранное, а не то, на что лёг первый палец. */
        boolean chosen() { return stickerSel() || textSel && textShown(); }

        private void take(Sticker st, boolean text, MotionEvent e) {
            dragSticker = null;
            textHeld = false;
            if (st != null) hold(st, e);
            else if (text) {
                textHeld = true;
                textTouch(e, true);
            }
        }

        private void choose(Sticker st, boolean text) {
            if (st == selSticker && text == textSel) return;
            selSticker = st;
            textSel = text;
            invalidate();
            if (cb != null) cb.onChosen(st, text);
        }

        void arrangeTouch(MotionEvent e) {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                Sticker hit = stickerAt(e.getX(), e.getY());
                boolean text = hit == null && onText(e);
                sMoved = sStarted = dragging = pinching = false;
                onEmpty = hit == null && !text;
                take(onEmpty ? stickerSel() ? selSticker : null : hit, onEmpty ? !stickerSel() && textSel && textShown() : text, e);
                return;
            }
            // второй палец всегда у выбранного, даже если первый лёг на другой слой
            if (act == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2 && !sMoved && !dragging) {
                if (stickerSel() && dragSticker != selSticker) take(selSticker, false, e);
                else if (!stickerSel() && textSel && textShown() && !textHeld) take(null, true, e);
            }
            if (dragSticker != null) {
                Sticker st = dragSticker;
                boolean up = act == MotionEvent.ACTION_UP;
                stickerTouch(e);
                if (sStarted) choose(st, false);
                else if (up && !sMoved) choose(onEmpty ? null : st, false);
            } else if (textHeld) {
                boolean was = dragging;
                textTouch(e, false);
                if (dragging) choose(null, true);
                else if (act == MotionEvent.ACTION_UP && !was) choose(null, !onEmpty);
                if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) textHeld = false;
            }
        }

        private boolean onText(MotionEvent e) {
            return textShown() && rect.left - pad() <= e.getX() && e.getX() <= rect.right + pad() && rect.top - pad() <= e.getY() && e.getY() <= rect.bottom + pad();
        }

        private Sticker stickerAt(float x, float y) {
            for (int i = stickers.size() - 1; i >= 0; i--) {
                Sticker st = stickers.get(i);
                float w = st.scale * getWidth(), hh = stickerH(st, w);
                float dx = x - st.cx * getWidth(), dy = y - st.cy * getHeight();
                double a = Math.toRadians(-st.rot);
                float lx = (float) (dx * Math.cos(a) - dy * Math.sin(a)), ly = (float) (dx * Math.sin(a) + dy * Math.cos(a));
                float pad = pad() / 3f;
                if (Math.abs(lx) <= w / 2 + pad && Math.abs(ly) <= hh / 2 + pad) return st;
            }
            return null;
        }

        /** Где сейчас видно окошко с номером из ключа: с движением и анимацией. @return false, если его нет в кадре времени */
        boolean windowPlace(String key, MaskEdit e) {
            int id = StickerStore.overlayId(key), w = getWidth(), h = getHeight();
            for (Sticker st : stickers) {
                if (!StickerStore.isOverlay(st.key) || StickerStore.overlayId(st.key) != id) continue;
                float sw = st.scale * w, sh = stickerH(st, sw);
                StickerStore.anim(st.anim, timeUs - st.startUs, an);
                e.place(st.cx * w + an[0] * sh, st.cy * h + an[1] * sh, sw * an[2], sh * an[2], st.rot + an[3]);
                return true;
            }
            return false;
        }

        private void drawStickers(Canvas cv) {
            int w = getWidth(), h = getHeight();
            boolean live = false;
            for (Sticker st : stickers) {
                float sw = st.scale * w;
                int px = StickerStore.bucket(st.key, Math.round(sw));
                long extra = 0;
                if (st.key.startsWith("a:")) {
                    live = true;
                    long idle = (System.nanoTime() - lastChangeNs) / 1000;
                    if (idle > 150000) extra = idle;   // видео стоит: анимация идёт по часам
                }
                Bitmap b = StickerStore.frame(st.key, px, timeUs - st.startUs + extra);
                float sh = sw * b.getHeight() / Math.max(1f, b.getWidth());
                StickerStore.anim(st.anim, timeUs - st.startUs, an);
                cv.save();
                // надпись, которую правят на паузе, видна целиком: иначе в самом её начале править было бы нечего
                TitleAnimation.look(st == selSticker && still ? TitleAnimation.NONE : st.appear, st.appearUs, timeUs - st.startUs, st.endUs - st.startUs, look);
                cv.translate(st.cx * w + an[0] * sh, st.cy * h + an[1] * sh + look[2] * h);
                cv.rotate(st.rot + an[3]);
                cv.scale(an[2] * look[1], an[2] * look[1]);
                RectF dst = new RectF(-sw / 2, -sh / 2, sw / 2, sh / 2);
                stickerPaint.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, st.alpha)) * look[0]));
                cv.drawBitmap(b, null, dst, stickerPaint);
                stickerPaint.setAlpha(255);
                if (st == selSticker) {
                    float pad = Ui.dp(getContext(), 3);
                    dst.inset(-pad, -pad);
                    cv.drawRoundRect(dst, pad * 2, pad * 2, framePaint);
                }
                cv.restore();
            }
            if (live) postInvalidateOnAnimation();
        }

        void setContent(String t, boolean showFrame, int word, java.util.List<WordMark> m) {
            if (t == null) t = "";
            if (!t.equals(text) || showFrame != frame || word != activeWord || !m.equals(marks)) {
                text = t;
                marks = m;
                frame = showFrame;
                activeWord = word;
                invalidate();
            }
        }

        public void styleChanged() {
            ver++;
            invalidate();
        }

        private float trMode, trAmt;
        private final Paint trPaint = new Paint();

        /** Предпросмотр перехода: затемнение или вспышка поверх кадра (слайд и зум в предпросмотре показываются затемнением). */
        public void setTransition(float mode, float amt) {
            if (mode != trMode || Math.abs(amt - trAmt) > 0.01f) {
                trMode = mode;
                trAmt = amt;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas cv) {
            drawMain(cv);
            if (trMode > 0f && trAmt > 0f) {
                float a = trMode == 2f ? trAmt : trMode == 4f ? trAmt * 0.85f : trMode == 3f ? trAmt * 0.6f : trAmt;
                trPaint.setColor(trMode == 2f ? 0xFFFFFFFF : 0xFF000000);
                trPaint.setAlpha(Math.round(255 * Math.min(1f, a)));
                cv.drawRect(0, 0, getWidth(), getHeight(), trPaint);
            }
        }

        private void drawMain(Canvas cv) {
            int w = getWidth(), h = getHeight();
            if (dragging) {   // направляющие по центру
                if (snapX) cv.drawLine(w / 2f, 0, w / 2f, h, guidePaint);
                if (snapY) cv.drawLine(0, h / 2f, w, h / 2f, guidePaint);
            }
            if (text.trim().isEmpty() || w < 2 || h < 2) {
                rect.setEmpty();
                drawStickers(cv);
                return;
            }
            String k = text + "|" + ver + "|" + w + "x" + h + "|" + activeWord + "|" + marks;
            if (bmp == null || !k.equals(key)) {
                SubtitleRenderer.Result r = SubtitleRenderer.render(text, style, w, h, activeWord, marks);
                if (bmp != null) bmp.recycle();
                if (r == null) {
                    bmp = null;
                    rect.setEmpty();
                    return;
                }
                bmp = r.bmp;
                bx = r.x;
                by = r.y;
                key = k;
            }
            cv.drawBitmap(bmp, bx, by, null);
            drawStickers(cv);
            rect.set(bx, by, bx + bmp.getWidth(), by + bmp.getHeight());
            if (frame || dragging || arrange && textSel && !stickerSel()) {   // рамка видна только пока субтитр трогают
                float pad = Ui.dp(getContext(), 3);
                cv.drawRoundRect(new RectF(rect.left - pad, rect.top - pad, rect.right + pad, rect.bottom + pad), pad * 2, pad * 2, framePaint);
            }
        }

        private void hold(Sticker st, MotionEvent e) {
            dragSticker = st;
            sMoved = false;
            sPinch = false;
            sStarted = false;
            if (st == null) return;
            sDownX = e.getX();
            sDownY = e.getY();
            sStartCx = st.cx;
            sStartCy = st.cy;
        }

        /** Жесты над стикером: двигать, щипок — размер и поворот. Возвращает true, если событие съедено. */
        private boolean stickerTouch(MotionEvent e) {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                hold(stickerAt(e.getX(), e.getY()), e);
                return dragSticker != null;
            }
            if (dragSticker == null) return false;
            Sticker st = dragSticker;
            switch (act) {
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (e.getPointerCount() == 2) {
                        sPinch = true;
                        sMoved = true;
                        sStartDist = Math.max(1f, dist(e));
                        sStartAng = angle(e);
                        sStartScale = st.scale;
                        sStartRot = st.rot;
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (sPinch && e.getPointerCount() >= 2) {
                        if (!sStarted) { sStarted = true; if (cb != null) cb.onStickerStart(st); }
                        st.scale = Math.max(0.04f, Math.min(1.5f, sStartScale * dist(e) / sStartDist));
                        float rot = sStartRot + (angle(e) - sStartAng);
                        while (rot > 180f) rot -= 360f;
                        while (rot < -180f) rot += 360f;
                        for (int a : new int[]{-90, 0, 90}) if (Math.abs(rot - a) < 4f) rot = a;
                        st.rot = rot;
                    } else if (!sPinch && e.getPointerCount() == 1) {
                        float dx = e.getX() - sDownX, dy = e.getY() - sDownY;
                        if (sMoved || Math.hypot(dx, dy) > slop()) {
                            sMoved = true;
                            if (!sStarted) { sStarted = true; if (cb != null) cb.onStickerStart(st); }
                            float cx = sStartCx + dx / Math.max(1, getWidth()), cy = sStartCy + dy / Math.max(1, getHeight());
                            if (Math.abs(cx - 0.5f) < 0.02f) cx = 0.5f;
                            if (Math.abs(cy - 0.5f) < 0.02f) cy = 0.5f;
                            st.cx = Math.max(0f, Math.min(1f, cx));
                            st.cy = Math.max(0f, Math.min(1f, cy));
                        }
                    }
                    if (sMoved) {
                        invalidate();
                        if (cb != null) cb.onStickerChanged(st);
                    }
                    return true;
                case MotionEvent.ACTION_POINTER_UP:
                    if (sPinch && e.getPointerCount() == 2) {
                        sPinch = false;
                        int rest = e.getActionIndex() == 0 ? 1 : 0;
                        sDownX = e.getX(rest);
                        sDownY = e.getY(rest);
                        sStartCx = st.cx;
                        sStartCy = st.cy;
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    dragSticker = null;
                    if (cb != null) {
                        if (sMoved) cb.onStickerDragEnd(st);
                        else if (!arrange) cb.onStickerTap(st);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragSticker = null;
                    if (sMoved && cb != null) cb.onStickerDragEnd(st);
                    return true;
                default:
                    return true;
            }
        }

        private void beginDrag(float x, float y) {
            downX = x;
            downY = y;
            startCx = getWidth() * style.posXPct / 100f;
            startCy = getHeight() * style.posPct / 100f;
        }

        static float dist(MotionEvent e) {
            return (float) Math.hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0));
        }

        private static float angle(MotionEvent e) {
            return (float) Math.toDegrees(Math.atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0)));
        }

        private boolean styleStarted;   // в этом жесте стиль уже менялся

        /** Записывает новое положение или размер в style; перед первым изменением жеста сообщает редактору. */
        private void applyStyle(StyleSettings n) {
            if (n.same(style)) return;
            if (!styleStarted) {
                styleStarted = true;
                if (cb != null) cb.onTransformStart();
            }
            style.set(n);
        }

        private void applyCenter(StyleSettings n, float cx, float cy) {
            float w = Math.max(1, getWidth()), h = Math.max(1, getHeight());
            float px = 100f * cx / w, py = 100f * cy / h;
            snapX = Math.abs(px - 50f) < 2.5f;
            snapY = Math.abs(py - 50f) < 2.5f;
            if (snapX) px = 50f;
            if (snapY) py = 50f;
            n.posXPct = Math.max(0, Math.min(100, Math.round(px)));
            n.posPct = Math.max(0, Math.min(100, Math.round(py)));
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (compareTouch(e) || stickerTouch(e)) return true;
            return textTouch(e, false);
        }

        // ---------------------------------------------------------------- сравнение: держат палец на видео
        private boolean comparing;
        private float hx, hy;
        private final Runnable compare = () -> {
            if (sMoved || dragging || cb == null || !cb.onCompare(true)) return;
            comparing = true;
            dragSticker = null;
        };

        private boolean compareTouch(MotionEvent e) {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                hx = e.getX();
                hy = e.getY();
                removeCallbacks(compare);
                postDelayed(compare, 350);
            } else if (act == MotionEvent.ACTION_POINTER_DOWN || act == MotionEvent.ACTION_MOVE && Math.hypot(e.getX() - hx, e.getY() - hy) > slop()) removeCallbacks(compare);
            else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) removeCallbacks(compare);
            if (!comparing) return false;
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                comparing = false;
                if (cb != null) cb.onCompare(false);
            }
            return true;
        }

        /** Жесты над субтитром. start — начать их с этого места, хотя палец лёг раньше. */
        private boolean textTouch(MotionEvent e, boolean start) {
            switch (start ? MotionEvent.ACTION_DOWN : e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = false;
                    pinching = false;
                    styleStarted = false;
                    downOnText = start || onText(e);
                    beginDrag(e.getX(), e.getY());
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (!rect.isEmpty() && e.getPointerCount() == 2) {
                        pinching = true;
                        dragging = true;
                        downOnText = true;
                        startDist = Math.max(1f, dist(e));
                        startAngle = angle(e);
                        startSize = style.sizePct;
                        startRot = style.rotDeg;
                        startMidX = (e.getX(0) + e.getX(1)) / 2f;
                        startMidY = (e.getY(0) + e.getY(1)) / 2f;
                        startCx = getWidth() * style.posXPct / 100f;
                        startCy = getHeight() * style.posPct / 100f;
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (pinching && e.getPointerCount() >= 2) {
                        StyleSettings n = style.copy();
                        float size = startSize * (dist(e) / startDist);   // без движения множитель ровно 1
                        n.sizePct = Math.max(2f, Math.min(16f, size));
                        float rot = startRot + (angle(e) - startAngle);
                        while (rot > 180f) rot -= 360f;
                        while (rot < -180f) rot += 360f;
                        snapRot = false;
                        for (int a : new int[]{-180, -90, 0, 90, 180}) {
                            if (Math.abs(rot - a) < 4f) {
                                rot = a == 180 || a == -180 ? 180 : a;
                                snapRot = true;
                            }
                        }
                        n.rotDeg = Math.round(rot);
                        float mx = (e.getX(0) + e.getX(1)) / 2f, my = (e.getY(0) + e.getY(1)) / 2f;
                        applyCenter(n, startCx + (mx - startMidX), startCy + (my - startMidY));
                        applyStyle(n);
                        ver++;
                        invalidate();
                        if (cb != null) cb.onTransforming();
                    } else if (!pinching && downOnText && e.getPointerCount() == 1
                            && (dragging || Math.hypot(e.getX() - downX, e.getY() - downY) > slop())) {
                        dragging = true;
                        StyleSettings n = style.copy();
                        applyCenter(n, startCx + (e.getX() - downX), startCy + (e.getY() - downY));
                        applyStyle(n);
                        ver++;
                        invalidate();
                        if (cb != null) cb.onTransforming();
                    }
                    return true;
                case MotionEvent.ACTION_POINTER_UP:
                    if (pinching && e.getPointerCount() == 2) {
                        // остался один палец: продолжаем перетаскивание от текущего положения
                        pinching = false;
                        int rest = e.getActionIndex() == 0 ? 1 : 0;
                        beginDrag(e.getX(rest), e.getY(rest));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    boolean was = dragging;
                    dragging = false;
                    pinching = false;
                    snapX = snapY = false;
                    if (was) {
                        invalidate();
                        if (cb != null) cb.onDragEnd();
                    } else if (cb != null) {
                        if (arrange) return true;
                        if (downOnText) cb.onSubtitleTap();
                        else cb.onTap();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging && cb != null) cb.onDragEnd();
                    dragging = false;
                    pinching = false;
                    snapX = snapY = false;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }
    }
}
