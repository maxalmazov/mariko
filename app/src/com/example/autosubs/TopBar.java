package com.example.autosubs;

import android.content.Intent;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Верхняя строка: логотип, название проекта, отмена и повтор, настройки, экспорт. */
final class TopBar extends LinearLayout {
    static final int HEIGHT = 56;
    private final TextView name;
    private final LinearLayout project;
    private final ImageView undo, redo;

    TopBar(EditorActivity e) {
        super(e);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Ui.dp(e, Kit.SIDE), 0, Ui.dp(e, 4), 0);
        ImageView logo = new ImageView(e);
        logo.setImageResource(R.drawable.ic_launcher);
        logo.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(logo, Ui.lp(e, Ui.dp(e, 30), Ui.dp(e, 30), 0, 0, 8, 0));
        project = new LinearLayout(e);
        project.setGravity(Gravity.CENTER_VERTICAL);
        name = Ui.text(e, "", Kit.BODY, Ui.TEXT, true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        project.addView(name, new LayoutParams(-2, -2, 1));
        project.addView(Ui.icon(e, R.drawable.ic_down, 16, Ui.TEXT2), Ui.lp(e, Ui.dp(e, 16), Ui.dp(e, 16), 4, 0, 4, 0));
        project.setOnClickListener(v -> e.showProjects());
        Kit.states(project);
        LinearLayout slot = new LinearLayout(e);   // нажимается вся высота строки, а стрелка стоит сразу за названием
        slot.addView(project, new LayoutParams(-2, -1));
        addView(slot, new LayoutParams(0, -1, 1));
        addView(undo = Kit.icon(e, R.drawable.ic_undo, Ui.TEXT, "Отменить", v -> e.undo()));
        addView(redo = Kit.icon(e, R.drawable.ic_redo, Ui.TEXT, "Повторить", v -> e.redo()));
        addView(Kit.icon(e, R.drawable.ic_settings, Ui.TEXT, "Настройки", v -> e.startActivity(new Intent(e, SettingsActivity.class))));
        addView(Kit.icon(e, R.drawable.ic_download, Ui.ACCENT, "Экспорт видео", v -> e.startExport()));
    }

    void title(String s) {
        name.setText(s);
        project.setContentDescription("Проект: " + s + ". Открыть список проектов");
    }

    void history(boolean canUndo, boolean canRedo) {
        undo.setEnabled(canUndo);
        redo.setEnabled(canRedo);
    }
}
