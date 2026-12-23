package com.example.autosubs;

import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static com.example.autosubs.Actions.Act;

/** Вкладка «Стикеры»: библиотека и настройка выбранного стикера. Движение по ключам — общее для стикеров, окошек и текста. */
final class StickerPanel implements ActionBar.Host {
    private final EditorActivity e;
    private int pack = 0;
    private boolean library;
    /** Открытый раздел: «Вид» или «Движение». */
    private Act section = Act.LOOK;

    StickerPanel(EditorActivity e) { this.e = e; }

    /** Стикер только что выбран или поставлен: показываем его настройки. */
    void reset() {
        library = false;
        section = Act.LOOK;
    }

    /** Библиотека на вкладке со своими картинками. */
    void openMine() { pack = StickerStore.PACK_NAMES.length; }

    private Sticker sel() {
        Sticker st = e.selSticker;
        return st == null || StickerStore.isOverlay(st.key) || TextTitle.is(st.key) ? null : st;
    }

    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        final Sticker st = sel();
        if (st == null) {   // нет выбранного стикера: только библиотека
            library(col);
            return col;
        }
        col.addView(Ui.segmented(e, new String[]{"Настройка", "Библиотека"}, library ? 1 : 0, k -> {
            library = k == 1;
            e.showPanel("stickers");
        }));
        if (library) {
            library(col);
            return col;
        }
        LinearLayout head = new LinearLayout(e);   // что именно редактируем
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView pv = liveImage(st.key);
        pv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        head.addView(pv, Ui.lp(e, Ui.dp(e, 44), Ui.dp(e, 44), 0, 0, 12, 0));
        String kind = st.key.startsWith("a:") ? "Анимированный стикер" : st.key.startsWith("g:") ? "GIF" : st.key.startsWith("t:") ? "Надпись" : st.key.startsWith("e:") ? "Смайлик" : st.key.startsWith("v:") ? "Стикер" : "Своя картинка";
        head.addView(Ui.text(e, kind + "\nНа видео с " + Ui.fmtHund(st.startUs) + " до " + Ui.fmtHund(st.endUs), 13, Ui.TEXT2, false), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(head, Ui.lp(e, -1, -2, 0, 10, 0, 0));
        col.addView(ActionBar.build(e, Actions.Kind.STICKER, this), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        col.addView(e.section(section.label));
        if (section == Act.MOTION) {
            motion(col, st);
            return col;
        }
        if (!st.key.startsWith("g:") && !st.key.startsWith("a:")) animation(col, st, "Анимация стикера", "stickers");
        else col.addView(Ui.text(e, st.key.startsWith("a:") ? "Анимация встроена и идёт по кругу, пока стикер виден." : "GIF играет по кругу, пока стикер виден.", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
        sizeAndAlpha(col, st, 4);
        return col;
    }

    @Override public boolean active(Act a) {
        Sticker st = sel();
        return a == section || (a == Act.MOTION && st != null && !st.keys.isEmpty());
    }

    @Override public void run(Act a) {
        final Sticker st = sel();
        if (st == null) return;
        switch (a) {
            case START: {
                Project.push();
                long len = st.endUs - st.startUs;
                st.startUs = e.posUs;
                st.endUs = Math.max(st.endUs, e.posUs + 300000);
                if (st.endUs - st.startUs < 300000) st.endUs = st.startUs + len;
                e.afterStickerEdit();
                break;
            }
            case END: endHere(st, "стикера"); break;
            case COPY: duplicateSticker(st); break;
            case DELETE:
                Project.push();
                Project.stickers.remove(st);
                e.selSticker = null;
                e.afterStickerEdit();
                break;
            case LOOK:
            case MOTION: section = a; e.showPanel("stickers"); break;
            default: throw new IllegalArgumentException(a.name());
        }
    }

    // ---------------------------------------------------------------- общее для стикеров, окошек и текста
    void endHere(Sticker st, String of) {
        if (e.posUs <= st.startUs + 200000) {
            Toast.makeText(e, "Поставьте линию правее начала " + of, Toast.LENGTH_SHORT).show();
            return;
        }
        Project.push();
        st.endUs = e.posUs;
        e.afterStickerEdit();
    }

    void animation(LinearLayout col, final Sticker st, final String title, final String panel) {
        col.addView(settingRow(R.drawable.ic_sticker, "Анимация", StickerStore.ANIM_NAMES[st.anim], v -> {
            int[] ic = new int[StickerStore.ANIM_NAMES.length];
            java.util.Arrays.fill(ic, R.drawable.ic_sticker);
            Ui.sheet(e, title, ic, StickerStore.ANIM_NAMES, null, null, st.anim, k -> {
                if (k == st.anim) return;
                Project.push();
                st.anim = k;
                e.updateUndoUi();
                e.updateStageStickers();
                e.showPanel(panel);
            });
        }), Ui.lp(e, -1, -2, 0, 4, 0, 0));
    }

    void sizeAndAlpha(LinearLayout col, final Sticker st, int minSize) {
        slider(col, st, "Размер", minSize, () -> Math.round(st.scale * 100), v -> st.scale = v / 100f);
        slider(col, st, "Прозрачность", 10, () -> Math.round(st.alpha * 100), v -> st.alpha = v / 100f);
    }

    /** Если у элемента есть движение, меняется ключ под линией. */
    private void slider(LinearLayout col, final Sticker st, String title, int min, java.util.function.IntSupplier get, final Ui.IntCb set) {
        col.addView(e.projectSlider(title, min, 100, "%", get, v -> {
            set.on(v);
            if (!st.keys.isEmpty()) st.setKey(e.posUs - st.startUs);
            e.updateStageStickers();
        }), Ui.lp(e, -1, -2, 0, 6, 0, 0));
    }


    private void library(LinearLayout col) {
        int packs = StickerStore.PACK_NAMES.length;
        LinearLayout tabs = new LinearLayout(e);
        for (int i = 0; i <= packs; i++) {
            final int k = i;
            tabs.addView(Ui.chip(e, i < packs ? StickerStore.PACK_NAMES[i] : "Мои / GIF", i == pack, v -> {
                pack = k;
                e.showPanel("stickers");
            }), Ui.lp(e, -2, -2, 0, 0, 6, 0));
        }
        col.addView(Ui.hscrollReal(e, tabs), Ui.lp(e, -1, -2, 0, 10, 0, 4));
        LinearLayout grid = new LinearLayout(e);
        grid.setGravity(Gravity.CENTER_VERTICAL);
        int sz = Ui.dp(e, 64);
        if (pack < packs) {
            for (final String key : StickerStore.PACKS[pack]) {
                int wdt = key.startsWith("t:") ? sz * 2 : sz;
                grid.addView(stickerCell(key), Ui.lp(e, wdt, sz, 0, 8, 6, 0));
            }
        } else {
            TextView add = Ui.text(e, "+", 28, Ui.TEXT, true);
            add.setGravity(Gravity.CENTER);
            add.setBackground(Ui.round(e, Ui.ACCENT, 14));
            add.setTextColor(Ui.ON_ACCENT);
            add.setOnClickListener(v -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                e.startActivityForResult(i, EditorActivity.REQ_STICKER);
            });
            grid.addView(add, Ui.lp(e, sz, sz, 0, 8, 6, 0));
            for (File f : StickerStore.mine(e)) grid.addView(stickerCell(StickerStore.keyFor(f)), Ui.lp(e, sz, sz, 0, 8, 6, 0));
        }
        col.addView(Ui.hscroll(e, grid));
        if (pack == packs) {
            col.addView(Ui.text(e, "Нажмите «+»: можно добавить свою картинку (PNG, WebP, JPG) или анимированный GIF из галереи или файлов — они сохранятся в приложении и будут работать без интернета.", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 8, 0, 0));
        }
        col.addView(Ui.text(e, "Коснитесь стикера, чтобы поставить его в кадр. После этого откроется «Настройка».", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 10, 0, 0));
    }

    private View stickerCell(final String key) {
        ImageView iv = liveImage(key);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(Ui.dp(e, 3), Ui.dp(e, 3), Ui.dp(e, 3), Ui.dp(e, 3));
        iv.setBackground(Ui.round(e, Ui.SURFACE2, 14));
        iv.setOnClickListener(v -> e.addSticker(key));
        return iv;
    }

    /** Картинка стикера; анимированные («a:») крутятся прямо в списке. */
    private ImageView liveImage(final String key) {
        final ImageView iv = new ImageView(e);
        iv.setImageBitmap(StickerStore.frame(key, 120, key.startsWith("a:") ? 300000 : 0));
        if (key.startsWith("a:") || key.startsWith("g:")) {   // GIF тоже: показывается, как только разберётся
            final long t0 = android.os.SystemClock.uptimeMillis();
            final Runnable r = new Runnable() {
                @Override public void run() {
                    if (!iv.isAttachedToWindow()) return;
                    iv.setImageBitmap(StickerStore.frame(key, 120, (android.os.SystemClock.uptimeMillis() - t0) * 1000L));
                    iv.postDelayed(this, 70);
                }
            };
            iv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { v.post(r); }
                @Override public void onViewDetachedFromWindow(View v) { v.removeCallbacks(r); }
            });
        }
        return iv;
    }

    private void duplicateSticker(Sticker st) {
        Project.push();
        Sticker n = Duplicates.sticker(st);
        Project.stickers.add(n);
        e.selSticker = n;
        e.timeline.setSelection(null, n);
        e.afterStickerEdit();
        e.scheduleAutosave();
    }

    void motion(LinearLayout col, final Sticker st) {
        long tl = e.posUs - st.startUs;
        boolean inside = e.posUs >= st.startUs && e.posUs < st.endUs;
        List<View> kf = new ArrayList<>();
        kf.add(e.bigAction(R.drawable.ic_add, st.hasKeyNear(tl) ? "Обновить ключ" : "Ключ здесь", false, v -> {
            if (!inside) {
                Toast.makeText(e, "Поставьте линию на время, когда виден стикер", Toast.LENGTH_SHORT).show();
                return;
            }
            Project.push();
            st.applyEval(tl);
            st.setKey(tl);
            e.afterStickerEdit();
        }));
        if (st.hasKeyNear(tl)) kf.add(e.bigAction(R.drawable.ic_close, "Убрать ключ", true, v -> {
            Project.push();
            st.removeKeyNear(tl);
            e.afterStickerEdit();
        }));
        if (!st.keys.isEmpty()) kf.add(e.bigAction(R.drawable.ic_delete, "Убрать движение", true, v -> {
            Project.push();
            st.keys.clear();
            e.afterStickerEdit();
        }));
        col.addView(e.tiles(kf.toArray(new View[0])));
        col.addView(Ui.text(e, st.keys.isEmpty()
                ? "Поставьте ключ в одном месте, перейдите дальше по времени, подвиньте стикер — появится второй ключ, а между ними он поедет сам."
                : "Ключей: " + st.keys.size() + ". Двигайте, масштабируйте или меняйте прозрачность в любой момент — ключ создастся сам.", 11, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
        String[] mn = {"Влёт слева", "Влёт справа", "Всплыть", "Приблизить", "Мигнуть"};
        int[] mi = {R.drawable.ic_forward, R.drawable.ic_back, R.drawable.ic_up, R.drawable.ic_add, R.drawable.ic_sticker};
        col.addView(Ui.text(e, "Готовые движения", 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 10, 0, 6));
        List<View> mp = new ArrayList<>();
        for (int i = 0; i < mn.length; i++) {
            final int k = i;
            mp.add(Ui.tile(e, mi[i], null, mn[i], false, v -> {
                Project.push();
                motionPreset(st, k);
                e.afterStickerEdit();
            }));
        }
        col.addView(Ui.grid(e, 3, mp));
    }

    /** Готовые движения: ставят два-три ключа от начала стикера. */
    private void motionPreset(Sticker st, int kind) {
        st.keys.clear();
        long len = Math.max(400000L, st.endUs - st.startUs);
        long d = Math.min(900000L, len / 2);
        float cx = st.cx, cy = st.cy, sc = st.scale, rot = st.rot, al = 1f;
        Sticker.Key a = new Sticker.Key(), b = new Sticker.Key();
        a.t = 0; b.t = d;
        a.cx = b.cx = cx; a.cy = b.cy = cy; a.scale = b.scale = sc; a.rot = b.rot = rot; a.alpha = b.alpha = al;
        switch (kind) {
            case 0: a.cx = -0.2f; break;
            case 1: a.cx = 1.2f; break;
            case 2: a.cy = Math.min(1.2f, cy + 0.35f); a.alpha = 0f; break;
            case 3: a.scale = sc * 0.3f; a.alpha = 0f; break;
            default:
                a.alpha = 0f; b.alpha = 1f;
                Sticker.Key c = new Sticker.Key();
                c.t = d * 2; c.cx = cx; c.cy = cy; c.scale = sc; c.rot = rot; c.alpha = 0.2f;
                st.keys.add(a); st.keys.add(b);
                if (len > d * 3) st.keys.add(c);
                st.applyEval(Math.max(0, e.posUs - st.startUs));
                return;
        }
        st.keys.add(a);
        st.keys.add(b);
        st.applyEval(Math.max(0, e.posUs - st.startUs));
    }

    /** Строка-кнопка с иконкой, названием и текущим значением. */
    View settingRow(int icon, String title, String sub, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(e);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(e, 60));
        row.setBackground(Ui.ripple(e, Ui.SURFACE2, 16));
        row.setPadding(Ui.dp(e, 14), Ui.dp(e, 8), Ui.dp(e, 14), Ui.dp(e, 8));
        row.addView(Ui.icon(e, icon, 24, Ui.ACCENT), Ui.lp(e, Ui.dp(e, 24), Ui.dp(e, 24), 0, 0, 14, 0));
        LinearLayout tx = new LinearLayout(e);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(e, title, 15, Ui.TEXT, true));
        tx.addView(Ui.text(e, sub, 12, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.icon(e, R.drawable.ic_forward, 20, Ui.TEXT2));
        row.setOnClickListener(l);
        return row;
    }
}
