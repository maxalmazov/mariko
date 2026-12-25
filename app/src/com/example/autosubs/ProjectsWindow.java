package com.example.autosubs;

import android.app.Dialog;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.io.File;
import java.util.List;

/** Окно «Проекты»: список, в нём переименование и удаление; внизу «Сохранить» и «Новый проект». */
final class ProjectsWindow {
    private final EditorActivity e;
    private final Dialog d;
    private final LinearLayout list;

    ProjectsWindow(EditorActivity e) {
        this.e = e;
        d = Ui.fullDialog(e);
        list = new LinearLayout(e);
        list.setOrientation(LinearLayout.VERTICAL);
    }

    void show() {
        LinearLayout root = new LinearLayout(e);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(e, Kit.SIDE), Ui.dp(e, 4), Ui.dp(e, Kit.SIDE), Ui.dp(e, 12));
        root.addView(Kit.head(e, "Проекты", d::dismiss));
        ScrollView sv = new ScrollView(e);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = new LinearLayout(e);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(Kit.secondary(e, R.drawable.ic_save, "Сохранить", v -> {
            Drafts.save(e, e.posUs);
            e.updateProjectTitle();
            Message.show(e, Project.clips.isEmpty() ? "Нечего сохранять: проект пуст" : "Проект сохранён");
            fill();
        }));
        bar.addView(Kit.primary(e, "Новый проект", v -> {
            d.dismiss();
            e.newProject();
        }), Ui.lp(e, 0, -2, 8, 0, 0, 0, 1f));
        root.addView(bar, Ui.lp(e, -1, -2, 0, 8, 0, 0));
        fill();
        d.setContentView(root);
        d.show();
    }

    private void fill() {
        list.removeAllViews();
        final String cur = Drafts.curId(e);
        List<Drafts.Info> all = Drafts.list(e);
        if (all.isEmpty())
            list.addView(Ui.text(e, "Сохранённых проектов пока нет. Проект сохраняется сам, как только вы добавите видео.", Kit.SMALL, Ui.TEXT2, false), Ui.lp(e, -2, -2, 0, 12, 0, 0));
        java.text.DateFormat df = new java.text.SimpleDateFormat("d MMM, HH:mm", new java.util.Locale("ru"));
        for (final Drafts.Info i : all) {
            final boolean open = i.id.equals(cur);
            ImageView th = new ImageView(e);
            th.setScaleType(ImageView.ScaleType.CENTER_CROP);
            th.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(e, 84), Ui.dp(e, 56)));
            Kit.thumb(th, false);
            File tf = Drafts.thumbOf(e, i.id);
            if (tf.isFile()) th.setImageBitmap(android.graphics.BitmapFactory.decodeFile(tf.getPath()));
            Kit.Row card = Kit.row(e, th, i.name, (open ? "Открыт · " : "") + i.clips + " " + (i.clips == 1 ? "часть" : "части") + " · " + Ui.fmtClock(i.total) + " · " + df.format(new java.util.Date(i.saved)), open).single();
            card.end(Kit.icon(e, R.drawable.ic_text, Ui.TEXT2, "Переименовать", v -> rename(i)));
            card.end(Kit.icon(e, R.drawable.ic_delete, Ui.DANGER, "Удалить", v -> delete(i)));
            card.tap(v -> {
                d.dismiss();
                if (!open) e.openProject(i.id);
            });
            list.addView(card, Ui.lp(e, -1, -2, 0, 8, 0, 0));
        }
    }

    private void rename(Drafts.Info i) {
        final EditText et = Kit.field(e, "Название");
        et.setSingleLine();
        et.setText(i.name);
        et.setSelectAllOnFocus(true);
        TypingMode.lift(Ui.window(e, "Название проекта", Kit.inWindow(e, et), close -> new android.view.View[]{Kit.primary(e, "Сохранить", v -> {
            close.run();
            String name = et.getText().toString().trim();
            if (!name.isEmpty()) Drafts.rename(e, i.id, name);
            e.updateProjectTitle();
            fill();
        })}));
    }

    private void delete(Drafts.Info i) {
        Ui.dialog(e).setTitle("Удалить проект «" + i.name + "»?")
                .setMessage("Сами видеофайлы на телефоне не удаляются, пропадёт только монтаж.")
                .setPositiveButton("Удалить", (x, w) -> {
                    boolean open = i.id.equals(Drafts.curId(e));
                    Drafts.remove(e, i.id);
                    if (open) e.projectGone();
                    e.updateProjectTitle();
                    fill();
                }).setNegativeButton("Отмена", null).show();
    }
}
