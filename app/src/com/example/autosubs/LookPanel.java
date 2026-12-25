package com.example.autosubs;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import static com.example.autosubs.Actions.Act;

/** Вид картинки: фильтры, стилизации и коррекция цвета — у частей видео (вкладка «Фильтры») и у окошек. */
final class LookPanel extends SectionPanel {
    /** Вкладка «Фильтры»: 0 цвет, 1 стилизация; коррекция и сила фильтра — в режиме настройки. */
    private int tab = 0;
    private boolean all = false;
    static final String[] ADJ_NAMES = {"Яркость", "Контраст", "Насыщенность", "Температура", "Оттенок", "Светлые участки", "Тени"};

    /** Панель, из которой открыли коррекцию. */
    private String from = "filters";

    LookPanel(EditorActivity e) { super(e, "filters"); }

    @Override boolean can(Act a) {
        Clip c = e.clipAt(e.posUs);
        return c != null && (a == Act.ADJUST || a == Act.FILTERS && c.filter != 0);
    }

    @Override public void run(Act a) { }

    @Override String title() { return section() == Act.FILTERS ? "Сила фильтра" : super.title(); }

    void adjust(Act a, String from) {
        this.from = from;
        adjust(a);
    }

    @Override String leave() {
        super.leave();
        return from;
    }

    @Override Runnable without() {
        final Clip c = e.clipAt(e.posUs);
        if (c == null || section() == null) return null;
        if (section() == Act.ADJUST) {
            final int[] was = c.adj;
            if (!c.hasAdj()) return null;
            c.adj = new int[was.length];
            return () -> c.adj = was;
        }
        final int f = c.filter;
        c.filter = 0;
        return () -> c.filter = f;
    }

    // ---------------------------------------------------------------- части
    View build() {
        LinearLayout col = new LinearLayout(e);
        col.setOrientation(LinearLayout.VERTICAL);
        final Clip c = e.clipAt(e.posUs);
        if (c == null) {
            col.addView(Ui.text(e, "Сначала добавьте видео.", Kit.BODY, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 8));
            return col;
        }
        if (section() == null) col.addView(Kit.choice(e, null, new String[]{"Цвет", "Стилизация", "Коррекция"}, tab, k -> {
            if (k == 2) adjust(Act.ADJUST, name);
            else {
                tab = k;
                e.showPanel(name);
            }
        }));
        if (Project.clips.size() > 1) {
            col.addView(Ui.switchRow(e, "Для всех частей", section() == Act.ADJUST ? "Коррекция применяется ко всему видео" : "Фильтр применяется ко всему видео", all,
                    v -> { all = v; e.showPanel("filters"); }), Ui.lp(e, -1, -2, 0, 8, 0, 0));
        }
        if (section() == Act.FILTERS) {
            strength(col, () -> c.filterPct, v -> {
                for (Clip o : targets(c)) if (o.filter == c.filter) o.filterPct = v;
                e.lookChanged();
            });
            return col;
        }
        if (section() == Act.ADJUST) {
            adjust(col, () -> c.adj, (k, v) -> { for (Clip o : targets(c)) o.adj[k] = v; }, "filters");
            return col;
        }
        LinearLayout row = new LinearLayout(e);
        if (tab == 0) {
            for (int i = 0; i < Filters.COLOR_NAMES.length; i++) row.addView(cell(c, i, null), Ui.lp(e, -2, -2, 0, 8, 4, 0));
        } else {
            for (int id : Filters.STYLIZED_IDS) row.addView(cell(c, id, Filters.STYLE_ICONS[id - Filters.STYLE_BASE]), Ui.lp(e, -2, -2, 0, 8, 4, 0));
        }
        col.addView(Ui.hscroll(e, row));
        if (c.filter != 0) {
            col.addView(Kit.openRow(e, R.drawable.ic_filter, "Сила фильтра", c.filterPct + "%", v -> adjust(Act.FILTERS, name)), Ui.lp(e, -1, -2, 0, 10, 0, 0));
        }
        if (tab == 1) {
            col.addView(Ui.text(e, "Стили рисует сам телефон (не нейросеть): без интернета, но на слабых телефонах экспорт медленнее.", Kit.CAPTION, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 0));
        }
        return col;
    }

    private void strength(LinearLayout col, java.util.function.IntSupplier get, Ui.IntCb set) { col.addView(e.projectSlider("Сила фильтра", 0, 100, "%", get, set), Ui.lp(e, -1, -2, 0, 4, 0, 4)); }

    private List<Clip> targets(Clip c) {
        if (all) return Project.clips;
        List<Clip> one = new ArrayList<>();
        one.add(c);
        return one;
    }

    private View cell(final Clip c, final int id, String emoji) {
        return cell(c.thumb, id, emoji, c.filter == id, Ui.dp(e, 58), v -> {
            Project.push();
            for (Clip o : targets(c)) {
                if (o.filter != id) o.filterPct = 100;
                o.filter = id;
            }
            e.updateUndoUi();
            e.lookChanged();
            e.showPanel("filters");
        });
    }

    // ---------------------------------------------------------------- окошки
    void windowFilters(LinearLayout col, final AudioItem a) {
        final int tw = Ui.dp(e, 64);
        if (a.filter != 0) {
            strength(col, () -> a.filterPct, v -> {
                a.filterPct = v;
                e.updateStageStickers();
            });
        }
        col.addView(Ui.text(e, "Цвет", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 6));
        List<View> t1 = new ArrayList<>(), t2 = new ArrayList<>();
        for (int i = 0; i < Filters.COLOR_NAMES.length; i++) {
            final int id = i;
            t1.add(cell(a.thumb, id, null, a.filter == id, tw, v -> setWindowFilter(a, id)));
        }
        col.addView(Kit.tiles(e, t1));
        col.addView(Ui.text(e, "Стилизация", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 12, 0, 6));
        for (final int id : Filters.STYLIZED_IDS) t2.add(cell(null, id, Filters.STYLE_ICONS[id - Filters.STYLE_BASE], a.filter == id, tw, v -> setWindowFilter(a, id)));
        col.addView(Kit.tiles(e, t2));
        if (Filters.isStyle(a.filter)) {
            col.addView(Ui.text(e, OverlayFrames.stylesShown() ? "В просмотре стилизация окошка примерная и обновляется несколько раз в секунду. В готовом видео — точная и плавная."
                    : "Этот телефон не успевает показать стилизацию окошка в просмотре. В готовом видео она будет.", Kit.CAPTION, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 4, 0, 0));
        }
    }

    private void setWindowFilter(AudioItem a, int id) {
        Project.push();
        a.filter = id;
        if (id != 0 && a.filterPct <= 0) a.filterPct = 100;
        e.updateUndoUi();
        e.updateStageStickers();
        e.showPanel(LayersPanel.NAME);
    }

    void windowAdjust(LinearLayout col, final AudioItem a) { adjust(col, () -> a.adj, (k, v) -> a.adj[k] = v, LayersPanel.NAME); }

    // ---------------------------------------------------------------- коррекция
    private interface Put { void set(int k, int v); }

    /** Семь ползунков коррекции. get отдаёт массив каждый раз заново: отмена подменяет его. */
    private void adjust(LinearLayout col, final java.util.function.Supplier<int[]> get, final Put put, final String panel) {
        for (int i = 0; i < ADJ_NAMES.length; i++) {
            final int k = i;
            col.addView(e.projectSlider(ADJ_NAMES[i], -100, 100, "", () -> get.get()[k], v -> {
                put.set(k, v);
                e.lookChanged();
            }), Ui.lp(e, -1, -2, 0, i == 0 ? 8 : 2, 0, 0));
        }
        col.addView(Kit.secondary(e, R.drawable.ic_undo, "Сбросить коррекцию", v -> {
            Project.beginGesture();
            Project.gestureStep();
            for (int k = 0; k < Tone.SIZE; k++) put.set(k, 0);
            e.endSettingsGesture();   // и так всё по нулям — шага отмены не будет
            e.lookChanged();
            e.showPanel(panel);
        }), Ui.lp(e, -2, -2, 0, 8, 0, 0));
        col.addView(Ui.text(e, "Применяется после фильтра, одинаково в просмотре и в готовом видео.", Kit.CAPTION, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 6, 0, 0));
    }

    // ---------------------------------------------------------------- плитка
    /** Плитка фильтра с маленьким превью (кадр с наложенным цветовым фильтром или значок стиля). */
    private View cell(Bitmap frame, int id, String emoji, boolean sel, int tw, View.OnClickListener click) {
        LinearLayout cell = new LinearLayout(e);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setOnClickListener(click);
        cell.setContentDescription("Фильтр «" + Filters.name(id) + "»" + (sel ? ", выбран" : ""));
        View thumb;
        if (emoji != null) {
            thumb = Kit.emoji(e, emoji, 0, null);
        } else {
            ImageView iv = new ImageView(e);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (frame != null) {
                int s = Math.min(frame.getWidth(), frame.getHeight()), x = (frame.getWidth() - s) / 2, y = (frame.getHeight() - s) / 2;
                Bitmap out = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
                p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(Filters.matrix(id))));
                new Canvas(out).drawBitmap(frame, new Rect(x, y, x + s, y + s), new Rect(0, 0, 96, 96), p);
                iv.setImageBitmap(out);
            }
            int b = Ui.dp(e, sel ? 3 : 0);
            iv.setPadding(b, b, b, b);
            thumb = iv;
        }
        Kit.thumb(thumb, sel);
        Kit.states(cell);
        cell.addView(thumb, new LinearLayout.LayoutParams(tw, tw));
        TextView lab = Ui.text(e, Filters.name(id), Kit.CAPTION, sel ? Ui.TEXT : Ui.TEXT2, sel);
        lab.setSingleLine(true);
        lab.setGravity(Gravity.CENTER);
        cell.addView(lab, Ui.lp(e, -2, -2, 0, 3, 0, 0));
        // с крупным шрифтом название шире картинки: плитка растёт вместе с ним
        cell.setMinimumWidth(Math.max(tw + Ui.dp(e, 10), (int) Math.ceil(lab.getPaint().measureText(Filters.name(id))) + Ui.dp(e, 4)));
        return cell;
    }
}
