package com.example.autosubs;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Вкладка «Слои» (docs/design.md, раздел 5): без выбора — три плитки и общий список по времени, с выбранным слоем — его
 * действия и настройки. Стрелка назад ведёт к списку. Библиотека стикеров — страница внутри.
 */
final class LayersPanel {
    static final String NAME = "layers";

    private final EditorActivity e;
    private final OverlayPanel video;
    private final TitlePanel text;
    private final StickerPanel sticker;
    private boolean library;

    LayersPanel(EditorActivity e, OverlayPanel video, TitlePanel text, StickerPanel sticker) {
        this.e = e;
        this.video = video;
        this.text = text;
        this.sticker = sticker;
    }

    /** Выбранный слой или null. Окошко выбирается вместе со своей дорожкой. */
    Sticker selected() {
        Sticker st = e.selSticker;
        if (st == null || library || !Project.stickers.contains(st)) return null;
        return StickerStore.isOverlay(st.key) && (e.selAudio == null || !e.selAudio.video) ? null : st;
    }

    /** Панель выбранного слоя или null: открыт список или библиотека. */
    SectionPanel panel() {
        Sticker st = selected();
        return st == null ? null : StickerStore.isOverlay(st.key) ? video : TextTitle.is(st.key) ? text : sticker;
    }

    /** Открыто не начало вкладки: в заголовке есть стрелка. */
    boolean inner() { return library || selected() != null; }

    /** Страница вкладки: у каждой своё место прокрутки. */
    String page() { return library ? "library" : selected() == null ? "list" : panel().getClass().getSimpleName(); }

    String title() {
        SectionPanel p = panel();
        return !library && p == sticker && StickerStore.isPhoto(selected().key) ? "Фото" : library || p == sticker ? "Стикер" : p == null ? "Слои" : p == text ? "Текст" : "Видео";
    }

    /** Выбран слой не того, что было: он откроется с плиток. */
    void picked(Sticker st) {
        library = false;
        if (st != e.selSticker) reset();
    }

    void reset() {
        video.reset();
        text.reset();
        sticker.reset();
    }

    /** Уходят с вкладки. */
    void leave() {
        library = false;
        reset();
    }

    /** К списку слоёв: ничего не выбрано. */
    void deselect() {
        leave();
        e.selSticker = null;
        e.selAudio = null;
        e.timeline.setSelection(null, null);
        e.updateStageStickers();
    }

    void openLibrary() {
        reset();
        library = true;
        e.forceTop = true;
        e.showPanel(NAME);
    }

    View build() {
        if (library) return sticker.library();
        SectionPanel p = panel();
        return p == null ? list() : p == video ? video.build() : p == text ? text.build() : sticker.build();
    }

    private View list() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(e, "Всё, что лежит поверх видео", Kit.SMALL, Ui.TEXT2, false));
        col.addView(Kit.tiles(e, Kit.tile(e, R.drawable.ic_overlay, "Видео", v -> e.pickOverlay()),
                Kit.tile(e, R.drawable.ic_photo, "Фото", v -> pickPhoto()),
                Kit.tile(e, R.drawable.ic_title, "Текст", v -> text.add()),
                Kit.tile(e, R.drawable.ic_sticker, "Стикер", v -> openLibrary())), Ui.lp(e, -1, -2, 0, Kit.GAP, 0, 0));
        List<Sticker> all = order(Project.stickers);
        if (all.isEmpty()) {
            col.addView(Ui.text(e, "Слоёв пока нет. Добавьте второе видео в окошке, фото, надпись или стикер: они встанут у линии времени.", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -1, -2, 0, 12, 0, 0));
            return col;
        }
        col.addView(Kit.section(e, "В проекте"));
        for (Sticker st : all) col.addView(row(st), Ui.lp(e, -1, -2, 0, 6, 0, 0));
        return col;
    }

    private void pickPhoto() {
        if (Project.clips.isEmpty()) {
            Message.show(e, "Сначала добавьте видео");
            return;
        }
        Intent i = android.os.Build.VERSION.SDK_INT >= 33 ? new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*")
                : Intent.createChooser(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), "Выберите фото");
        try {
            e.startActivityForResult(i, EditorActivity.REQ_LAYER_PHOTO);
        } catch (Throwable t) {   // нет выбора фото: обычный выбор файла
            e.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), EditorActivity.REQ_LAYER_PHOTO);
        }
    }

    /** Фото копируется в приложение в фоне и встаёт у линии времени. */
    void addPhoto(Uri u) {
        final android.content.Context app = e.getApplicationContext();
        e.pool.submit(() -> {
            try {
                final String key = "p:" + PhotoStore.layer(app, u).getPath();
                e.ui.post(() -> { if (!e.isDestroyed()) e.addSticker(key); });
            } catch (Throwable t) {
                e.ui.post(() -> { if (!e.isDestroyed()) Message.problem(e, "Не удалось открыть фото", t.getMessage()); });
            }
        });
    }

    /** По времени начала; одновременные — в том порядке, в каком лежат. */
    static List<Sticker> order(List<Sticker> in) {
        List<Sticker> all = new ArrayList<>(in);
        Collections.sort(all, (a, b) -> Long.compare(a.startUs, b.startUs));
        return all;
    }

    private View row(final Sticker st) {
        View lead;
        if (StickerStore.isOverlay(st.key)) {
            AudioItem a = track(st);
            lead = a == null || a.thumb == null ? icon(R.drawable.ic_overlay) : picture(a.thumb);
        } else lead = TextTitle.is(st.key) ? icon(R.drawable.ic_title) : picture(StickerStore.frame(st.key, 96, 0));
        String when = Ui.fmtTenth(st.startUs) + " – " + Ui.fmtTenth(st.endUs), name = name(st);
        View v = Kit.row(e, lead, name, when, false).single().tap(x -> {
            if (e.posUs < st.startUs || e.posUs >= st.endUs) e.setPos(Math.min(st.startUs + 1000, Math.max(st.startUs, st.endUs - 1000)), false);
            e.selectSticker(st);
            e.foldPanel(false);
        });
        v.setContentDescription(name + ", " + when);
        return v;
    }

    private View icon(int res) { return Ui.icon(e, res, 24, Ui.TEXT); }

    private View picture(Bitmap b) {
        ImageView v = new ImageView(e);
        v.setImageBitmap(b);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(e, 40), Ui.dp(e, 32)));
        return v;
    }

    private static AudioItem track(Sticker st) {
        for (AudioItem a : Project.audios) if (a.id == StickerStore.overlayId(st.key)) return a;
        return null;
    }

    /** Имя слоя в списке и в «Расположении». */
    String name(Sticker st) {
        if (TextTitle.is(st.key)) return "«" + TextTitle.label(st.key) + "»";
        if (!StickerStore.isOverlay(st.key)) return kind(st);
        AudioItem a = track(st);
        return a == null || a.name == null ? "Видео" : "Видео · " + e.shortName(a.name);
    }

    static String kind(Sticker st) {
        return StickerStore.isPhoto(st.key) ? "Фото" : st.key.startsWith("a:") ? "Анимированный стикер" : st.key.startsWith("g:") ? "GIF" : st.key.startsWith("t:") ? "Надпись" : st.key.startsWith("e:") ? "Смайлик" : st.key.startsWith("v:") ? "Стикер" : "Своя картинка";
    }
}
