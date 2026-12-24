package com.example.autosubs;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Отдельный экран настроек приложения. */
public class SettingsActivity extends Activity {
    private static final int REQ_MODEL = 11, REQ_GIGA = 12;
    private static final String[] ASPECT_NAMES = {"Авто (как первое видео)", "9:16", "16:9", "1:1", "4:5"};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private AppPrefs prefs;
    private LinearLayout page;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        PerfMon.resume(this);
        section = keepOnce ? keepSection : 0;
        keepOnce = false;
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        prefs = AppPrefs.load(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        top.addView(Ui.iconButton(this, R.drawable.ic_back, Ui.TEXT, v -> onBackPressed()));
        titleView = Ui.text(this, "Настройки", 20, Ui.TEXT, true);
        top.addView(titleView, Ui.lp(this, -2, -2, 4, 0, 0, 0));
        root.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        ScrollView sv = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 32));
        sv.addView(page);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        render();
    }

    @Override
    protected void onDestroy() {
        // окно прогресса принадлежит экрану; само скачивание продолжается в фоне (shutdown не прерывает задачу)
        try { if (dlDialog != null) dlDialog.dismiss(); } catch (Throwable ignored) { }
        dlDialog = null;
        super.onDestroy();
        pool.shutdown();
    }

    private WorkDialog dlDialog;

    // ---------------------------------------------------------------- построение
    private boolean advOpen = false;

    private LinearLayout card(String title) {
        TextView h = Ui.text(this, title.toUpperCase(), 12, Ui.ACCENT, true);
        page.addView(h, Ui.lp(this, -2, -2, 4, 22, 0, 8));
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.round(this, Ui.SURFACE, 22));
        c.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 12));
        page.addView(c, new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    private void toggleRow(LinearLayout c, String title, String sub, boolean on, Ui.IntCb cb) {
        c.addView(Ui.switchRow(this, title, sub, on, v -> {
            cb.on(v ? 1 : 0);
            render();
        }), Ui.lp(this, -1, -2, 0, 4, 0, 4));
    }

    /** Значок в скруглённой плитке слева от строки. */
    private View iconTile(int icon, boolean danger) {
        android.widget.FrameLayout t = new android.widget.FrameLayout(this);
        t.setBackground(Ui.round(this, danger ? 0x33E5484D : Ui.SURFACE2, 14));
        t.addView(Ui.icon(this, icon, 22, danger ? Ui.DANGER : Ui.ACCENT),
                new android.widget.FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER));
        return t;
    }

    /** Строка-действие: значок, название, подпись. Как пункты в шторках редактора. */
    private void actionRow(LinearLayout c, int icon, String title, String sub, boolean danger, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 60));
        row.setBackground(Ui.ripple(this, Ui.SURFACE2, 16));
        row.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        row.addView(iconTile(icon, danger), Ui.lp(this, Ui.dp(this, 44), Ui.dp(this, 44), 0, 0, 12, 0));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(this, title, 15, danger ? Ui.DANGER : Ui.TEXT, true));
        if (sub != null) tx.addView(Ui.text(this, sub, 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.icon(this, R.drawable.ic_forward, 18, Ui.TEXT2));
        row.setOnClickListener(l);
        c.addView(row, Ui.lp(this, -1, -2, 0, 6, 0, 0));
    }

    /** Выбор одного варианта плитками: крупная надпись или значок и подпись. */
    private void choiceRow(LinearLayout c, String title, String[] glyphs, String[] labels, int[] icons, int selected, Ui.IntCb cb) {
        c.addView(Ui.text(this, title, 14, Ui.TEXT, true), Ui.lp(this, -2, -2, 0, 10, 0, 6));
        java.util.List<View> ts = new java.util.ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            ts.add(Ui.tile(this, icons == null ? 0 : icons[i], glyphs == null ? null : glyphs[i], labels[i], i == selected, v -> {
                cb.on(k);
                render();
            }));
        }
        c.addView(Ui.grid(this, labels.length <= 4 ? labels.length : 3, ts));
    }

    private static int keepSection = 0;
    private static boolean keepOnce = false;
    private int section = 0;
    private TextView titleView;
    private static final String[] SECTION_TITLES = {"Настройки", "Распознавание речи", "Модели и диагностика", "Экспорт видео", "Оформление приложения", "Подсказки и стиль субтитров", "Память и проект", "О приложении", "Как пользоваться", "Диагностика производительности"};

    private void open(int sec) {
        section = sec;
        keepSection = sec;
        render();
        ((ScrollView) page.getParent()).scrollTo(0, 0);
    }

    @Override
    public void onBackPressed() {
        if (section == 8) open(7);   // «Как пользоваться» теперь внутри «О приложении»
        else if (section != 0) open(0);
        else super.onBackPressed();
    }

    private static int sectionIcon(int sec) {
        switch (sec) {
            case 1: return R.drawable.ic_mic;
            case 2: return R.drawable.ic_download;
            case 3: return R.drawable.ic_video;
            case 4: return R.drawable.ic_style;
            case 5: return R.drawable.ic_text;
            case 6: return R.drawable.ic_folder;
            case 7: return R.drawable.ic_settings;
            case 8: return R.drawable.ic_list;
            default: return R.drawable.ic_speed;
        }
    }

    private void menuRow(int sec, String title, String sub) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.ripple(this, Ui.SURFACE, 18));
        row.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        row.setMinimumHeight(Ui.dp(this, 64));
        row.addView(iconTile(sectionIcon(sec), false), Ui.lp(this, Ui.dp(this, 44), Ui.dp(this, 44), 0, 0, 12, 0));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(this, title, 16, Ui.TEXT, true));
        if (sub != null) tx.addView(Ui.text(this, sub, 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.icon(this, R.drawable.ic_forward, 18, Ui.TEXT2));
        row.setOnClickListener(v -> open(sec));
        page.addView(row, Ui.lp(this, -1, -2, 0, 8, 0, 0));
    }

    private void renderMenu() {
        boolean inst = ModelStore.installed(this);
        boolean giga = SpeechEngine.gigaPreferred(this);
        menuRow(1, "Распознавание речи", giga ? (inst ? "GigaAM, точная модель" : "GigaAM не скачана, работает Vosk") : "Vosk, быстрое");
        menuRow(2, "Модели и диагностика", inst ? "GigaAM " + mb(ModelStore.installedBytes(this)) : "Скачать или выбрать файлы");
        menuRow(3, "Экспорт видео", (prefs.quality >= 2160 ? "4K" : prefs.quality >= 1440 ? "2K" : prefs.quality + "p") + " · " + prefs.fps + " к/с");
        menuRow(4, "Оформление приложения", Ui.THEME_NAMES[Ui.themeIdx]);
        menuRow(5, "Подсказки и стиль субтитров", prefs.hints ? "Подсказки включены" : "Подсказки выключены");
        menuRow(6, "Память и проект", "Временные файлы: " + mb(size(getCacheDir())));
        menuRow(7, "О приложении", "Как пользоваться, версия, лицензия");
        if (PerfMon.unlocked(this)) menuRow(9, "Диагностика производительности", PerfMon.running() ? "Идёт запись" : "Для разработчика");
    }

    private void render() {
        page.removeAllViews();
        if (titleView != null) titleView.setText(SECTION_TITLES[section]);
        if (section == 0) {
            renderMenu();
            return;
        }

        boolean inst = ModelStore.installed(this);
        boolean giga = SpeechEngine.gigaPreferred(this);

        if (section == 1) {
        // ---- Главное: что сейчас распознаёт и что с этим делать
        LinearLayout hero = card("Главное");
        hero.setBackground(Ui.round(this, Ui.SURFACE, 22));
        String state = giga && inst ? "Точное распознавание включено"
                : giga ? "Выбрана точная модель, но она не скачана"
                : "Включено быстрое распознавание (Vosk)";
        hero.addView(Ui.text(this, state, 17, Ui.TEXT, true));
        hero.addView(Ui.text(this, giga && inst
                ? "GigaAM, " + mb(ModelStore.installedBytes(this)) + ". Работает без интернета, ставит запятые и точки."
                : giga ? "Пока она не скачана, речь распознаёт Vosk. Скачать нужно один раз (≈225 МБ), дальше интернет не нужен."
                : "Быстрее, но менее точно и без знаков препинания.", 13, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 4, 0, 10));
        if (!SpeechEngine.diag(this).isEmpty()) hero.addView(Ui.text(this, "Последнее распознавание: " + SpeechEngine.diag(this), 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 0, 0, 10));
        if (!inst) {
            actionRow(hero, R.drawable.ic_download, "Скачать точную модель", "Около 225 МБ, один раз", false, v -> confirmDownload());
            actionRow(hero, R.drawable.ic_add, "У меня уже есть файлы", "Отметьте сразу три: model.int8.onnx, tokens.txt, silero_vad.onnx", false, v -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(i, REQ_GIGA);
            });
        }

        // ---- Распознавание
        LinearLayout c1 = card("Распознавание речи");
        choiceRow(c1, "Движок", null, new String[]{"GigaAM — точнее", "Vosk — быстрее"},
                new int[]{R.drawable.ic_mic, R.drawable.ic_speed}, giga ? 0 : 1, k -> SpeechEngine.setGiga(this, k == 0));
        toggleRow(c1, "Сразу распознавать речь", "После добавления видео субтитры создаются сами", prefs.autoRecognize, v -> {
            prefs.autoRecognize = v == 1;
            prefs.save(this);
        });
        c1.addView(Ui.sliderFmt(this, "Длина строки субтитра", 20, 70, prefs.maxChars, v -> v + " символов", v -> {
            prefs.maxChars = v;
            prefs.save(this);
        }), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        c1.addView(Ui.sliderFmt(this, "Сдвиг подсветки слов", -500, 500, SpeechEngine.hlShiftMs(this),
                v -> (v > 0 ? "+" : "") + v + " мс", v -> SpeechEngine.setHlShiftMs(this, v)), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        c1.addView(Ui.text(this, "Если слово загорается раньше голоса, увеличьте. Действует на новые распознавания; у готовых субтитров сдвиг есть во вкладке «Субтитры».", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 0, 0, 2));

        }
        if (section == 2) {
        LinearLayout adv = card("Модели и диагностика");
        {
            adv.addView(Ui.text(this, "Точная модель (GigaAM)", 14, Ui.TEXT, true), Ui.lp(this, -2, -2, 0, 8, 0, 6));
            if (!inst) actionRow(adv, R.drawable.ic_download, "Скачать", "Около 225 МБ, докачивается при обрыве", false, v -> confirmDownload());
            actionRow(adv, R.drawable.ic_add, "Выбрать файлы", "model.int8.onnx, tokens.txt, silero_vad.onnx", false, v -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(i, REQ_GIGA);
            });
            actionRow(adv, R.drawable.ic_settings, "Адрес загрузки", "Свой сервер с файлами модели", false, v -> editBase());
            if (inst) actionRow(adv, R.drawable.ic_delete, "Удалить модель", "Освободит " + mb(ModelStore.installedBytes(this)), true, v ->
                    Ui.dialog(this).setTitle("Удалить точную модель?").setMessage("Освободится место. Потом её можно скачать снова.")
                            .setPositiveButton("Удалить", (d, w) -> {
                                ModelStore.delete(this);
                                render();
                            }).setNegativeButton("Отмена", null).show());
            adv.addView(Ui.text(this, "Запасная модель (Vosk)", 14, Ui.TEXT, true), Ui.lp(this, -2, -2, 0, 16, 0, 2));
            adv.addView(Ui.text(this, "Сейчас: " + SpeechEngine.modelTitle(this) + ". Для другого языка добавьте модель Vosk (ZIP).", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 0, 0, 6));
            actionRow(adv, R.drawable.ic_folder, "Добавить модель (ZIP)", "Модель Vosk для другого языка", false, v -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                startActivityForResult(i, REQ_MODEL);
            });
            actionRow(adv, R.drawable.ic_undo, "Встроенная русская", "Вернуть модель из приложения", false, v -> {
                SpeechEngine.useBuiltin(this);
                Toast.makeText(this, "Включена встроенная модель", Toast.LENGTH_SHORT).show();
                render();
            });
            adv.addView(Ui.text(this, "Диагностика", 14, Ui.TEXT, true), Ui.lp(this, -2, -2, 0, 16, 0, 2));
            adv.addView(Ui.text(this, SpeechEngine.diag(this).isEmpty() ? "Появится после первого распознавания." : SpeechEngine.diag(this), 12, Ui.TEXT2, false));
        }

        }

        if (section == 3) {
        LinearLayout c2 = card("Экспорт видео");
        final int[] QV = {720, 1080, 1440, 2160};
        choiceRow(c2, "Качество", new String[]{"720p", "1080p", "2K", "4K"}, new String[]{"HD", "Full HD", "QHD", "Ultra HD"}, null,
                prefs.quality >= 2160 ? 3 : prefs.quality >= 1440 ? 2 : prefs.quality == 720 ? 0 : 1, v -> {
            prefs.quality = QV[v];
            prefs.save(this);
        });
        choiceRow(c2, "Кадров в секунду", new String[]{"24", "30", "60"}, new String[]{"как в кино", "обычно", "плавно"}, null,
                prefs.fps >= 60 ? 2 : prefs.fps <= 24 ? 0 : 1, v -> {
            prefs.fps = v == 0 ? 24 : v == 1 ? 30 : 60;
            prefs.save(this);
        });
        int[] aIc = new int[ASPECT_NAMES.length];
        java.util.Arrays.fill(aIc, R.drawable.ic_crop);
        choiceRow(c2, "Формат кадра", null, ASPECT_NAMES, aIc, prefs.aspectIdx, v -> {
            prefs.aspectIdx = v;
            prefs.save(this);
        });
        choiceRow(c2, "Сжатие", null, new String[]{"Меньше файл", "Обычное", "Лучше картинка"},
                new int[]{R.drawable.ic_download, R.drawable.ic_video, R.drawable.ic_style}, prefs.bitrateLevel, v -> {
            prefs.bitrateLevel = v;
            prefs.save(this);
        });

        }

        if (section == 4) {
            LinearLayout ct = card("Тема");
            ct.addView(Ui.text(this, "Выберите оформление. Применяется сразу, редактор подхватит его при возврате.", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 0, 0, 6));
            for (int i = 0; i < Ui.THEME_NAMES.length; i++) {
                final int k = i;
                int[] pv = Ui.themePreview(i);
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(Ui.round(this, i == Ui.themeIdx ? Ui.SURFACE2 : Ui.SURFACE, 16));
                row.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
                View sw = new View(this);
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{pv[0], pv[1]});
                g.setCornerRadius(Ui.dp(this, 12));
                g.setStroke(Ui.dp(this, 2), pv[2]);
                sw.setBackground(g);
                row.addView(sw, Ui.lp(this, Ui.dp(this, 44), Ui.dp(this, 44), 0, 0, 12, 0));
                LinearLayout tx = new LinearLayout(this);
                tx.setOrientation(LinearLayout.VERTICAL);
                tx.addView(Ui.text(this, Ui.THEME_NAMES[i], 15, Ui.TEXT, true));
                tx.addView(Ui.text(this, Ui.THEME_SUB[i], 12, Ui.TEXT2, false));
                row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
                if (i == Ui.themeIdx) row.addView(Ui.text(this, "✓", 18, Ui.ACCENT, true));
                row.setOnClickListener(v -> {
                    Ui.setTheme(this, k);
                    keepSection = 4;
                    keepOnce = true;
                    recreate();
                });
                ct.addView(row, Ui.lp(this, -1, -2, 0, 4, 0, 4));
            }
        }

        if (section == 5) {
        LinearLayout c3 = card("Подсказки");
        toggleRow(c3, "Подсказки", "Короткие советы по жестам и инструментам", prefs.hints, v -> {
            prefs.hints = v == 1;
            prefs.save(this);
        });

        LinearLayout c4 = card("Оформление субтитров");
        c4.addView(Ui.text(this, "Внешний вид, положение и поворот настраиваются в редакторе: вкладка «Субтитры» → «Оформление» или жестами прямо на видео.", 13, Ui.TEXT2, false));
        actionRow(c4, R.drawable.ic_style, "Сбросить стиль к стандартному", "Шрифт, цвета, позиция субтитров", false, v -> {
            if (Project.style == null) Project.style = StyleSettings.load(this);
            StyleSettings std = new StyleSettings();
            if (!Project.style.same(std)) {
                Project.push();   // сброс можно отменить в редакторе
                Project.style.set(std);
                Project.style.save(this);   // только сам стиль: «Мои стили» лежат рядом и остаются
                Project.styleReset = true;
            }
            Toast.makeText(this, "Стиль сброшен", Toast.LENGTH_SHORT).show();
        });

        }

        if (section == 6) {
        LinearLayout c5 = card("Память и данные");
        long cache = size(getCacheDir());
        long fonts = size(new File(getFilesDir(), "fonts"));
        c5.addView(Ui.text(this, "Временные файлы: " + mb(cache) + "\nШрифты: " + mb(fonts), 14, Ui.TEXT, false));
        actionRow(c5, R.drawable.ic_delete, "Очистить временные файлы", "Звук и кадры пересоздадутся при необходимости", false, v -> {
            clearCache();
            render();
        });

        LinearLayout c6 = card("Проект");
        actionRow(c6, R.drawable.ic_delete, "Начать заново", "Убрать видео и музыку из текущего проекта", true, v ->
                Ui.dialog(this).setTitle("Убрать видео и музыку из проекта?")
                        .setPositiveButton("Убрать", (d, w) -> {
                            Project.clearAll();
                            Drafts.startNew(this);
                            Toast.makeText(this, "Проект очищен", Toast.LENGTH_SHORT).show();
                        }).setNegativeButton("Отмена", null).show());

        }


        if (section == 8) {
            page.addView(Ui.primaryButton(this, "▶  Пройти интерактивный тур", v -> {
                getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("tourPending", true).apply();
                finish();
            }), Ui.lp(this, -1, Ui.dp(this, 54), 0, 8, 0, 4));
            page.addView(Ui.text(this, "Тур подсветит каждую часть редактора и расскажет о ней. Ниже то же самое подробнее: нажимайте на разделы.", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 4, 4, 0, 6));
            String[][] g = GUIDE;
            for (String[] it : g) guideItem(it[0], it[1]);
        }

        if (section == 9) {
            LinearLayout c9 = card("Запись");
            c9.addView(Ui.switchRow(this, "Записывать производительность", "Память, процессор, плавность, время операций", PerfMon.enabled(this), v -> {
                PerfMon.setEnabled(this, v);
                render();
            }));
            final TextView live = Ui.text(this, PerfMon.live(), 13, Ui.TEXT, false);
            c9.addView(live, Ui.lp(this, -2, -2, 0, 10, 0, 0));
            final Runnable upd = new Runnable() {
                @Override public void run() {
                    if (section != 9 || isFinishing()) return;
                    live.setText(PerfMon.live());
                    live.postDelayed(this, 1000);
                }
            };
            live.post(upd);
            c9.addView(Ui.text(this, "Как пользоваться: включите запись, вернитесь в редактор и сделайте обычный сценарий: загрузите длинное видео, распознайте речь, поиграйте предпросмотр, сделайте экспорт. Затем вернитесь сюда и скопируйте отчёт.", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 10, 0, 0));
            LinearLayout c9b = card("Отчёт");
            c9b.addView(Ui.primaryButton(this, "Скопировать отчёт", v -> {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Mariko perf", PerfMon.report(this)));
                Toast.makeText(this, "Отчёт скопирован", Toast.LENGTH_SHORT).show();
            }));
            actionRow(c9b, R.drawable.ic_export, "Поделиться отчётом", null, false, v -> {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(android.content.Intent.EXTRA_TEXT, PerfMon.report(this));
                startActivity(android.content.Intent.createChooser(i, "Отчёт Mariko"));
            });
            actionRow(c9b, R.drawable.ic_list, "Показать отчёт", null, false, v -> {
                ScrollView sv = new ScrollView(this);
                TextView tv = Ui.text(this, PerfMon.report(this), 11, Ui.TEXT, false);
                tv.setTypeface(android.graphics.Typeface.MONOSPACE);
                tv.setTextIsSelectable(true);
                int p = Ui.dp(this, 16);
                tv.setPadding(p, p / 2, p, 0);
                sv.addView(tv);
                Ui.dialog(this).setTitle("Отчёт").setView(sv).setPositiveButton("Закрыть", null).show();
            });
            actionRow(c9b, R.drawable.ic_delete, "Очистить данные", null, true, v -> {
                PerfMon.clear();
                render();
            });
            actionRow(c9b, R.drawable.ic_close, "Спрятать раздел", "Снова откроется 7 нажатиями на версию", false, v -> {
                PerfMon.setEnabled(this, false);
                PerfMon.setUnlocked(this, false);
                open(0);
            });
        }

        if (section == 7) {
        LinearLayout c7 = card("О приложении");
        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView logo = new android.widget.ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        brandRow.addView(logo, Ui.lp(this, Ui.dp(this, 56), Ui.dp(this, 56), 0, 0, 12, 0));
        LinearLayout bt = new LinearLayout(this);
        bt.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.text(this, "Mariko", 20, Ui.TEXT, true);
        name.setTypeface(Ui.brandFont());
        bt.addView(name);
        String ver = "";
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            ver = pi.versionName + " (сборка " + pi.versionCode + ")";
        } catch (Throwable ignored) { }
        TextView verTv = Ui.text(this, "Версия " + ver, 13, Ui.TEXT2, false);
        final int[] taps = {0};
        verTv.setOnClickListener(v -> {
            if (PerfMon.unlocked(this)) {
                open(9);
                return;
            }
            if (++taps[0] >= 7) {
                PerfMon.setUnlocked(this, true);
                Toast.makeText(this, "Открыт раздел «Диагностика производительности»", Toast.LENGTH_SHORT).show();
                open(9);
            } else if (taps[0] >= 4) {
                Toast.makeText(this, "Ещё " + (7 - taps[0]), Toast.LENGTH_SHORT).show();
            }
        });
        bt.addView(verTv);
        bt.addView(Ui.text(this, "Конвертация редких форматов: FFmpeg (ffmpeg.org) через FFmpegKit, лицензия LGPL 3.0.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 6, 0, 0));
        brandRow.addView(bt);
        c7.addView(brandRow);
        c7.addView(Ui.text(this, "Субтитры по голосу, монтаж и музыка. Всё работает на телефоне, без интернета.", 13, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 10, 0, 0));
        int year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        c7.addView(Ui.text(this, "© 1917–" + year + " Mariko. Собственность автора.\nЧто хочу, то ворочу.", 14, Ui.TEXT, false), Ui.lp(this, -2, -2, 0, 10, 0, 8));
        actionRow(c7, R.drawable.ic_list, "Как пользоваться", "Подробное руководство и интерактивный тур", false, v -> open(8));
        actionRow(c7, R.drawable.ic_text, "Лицензия", "Условия использования", false, v -> showLicense());
        }
    }

    private static final String[][] GUIDE = {
        {"1. С чего начать", "• Нажмите «Выбрать из галереи» и выберите ролик. Можно добавить несколько — они встанут подряд. Поддерживаются MP4, MOV (в том числе с iPhone, HEVC и Dolby Vision) и другие форматы, которые открывает телефон.\n• Пока видео открывается, виден ход загрузки. Если файл не открылся, появится причина и совет.\n• Для точных субтитров скачайте модель GigaAM: Настройки → Модели и диагностика. Без неё работает быстрая модель Vosk.\n• Вкладка «Субтитры» → «Создать субтитры»: речь распознаётся прямо на телефоне, без интернета.\n• Проверьте результат в предпросмотре, поправьте текст и время, затем сохраните видео розовой стрелкой вниз в верхней панели."},
        {"2. Верхняя панель", "• Логотип и название проекта слева: нажмите — откроется список проектов (новый, сохранить, открыть, переименовать, удалить).\n• Стрелки «Отменить» и «Повторить»: любой шаг монтажа можно отменить и вернуть. Неактивная стрелка — значит, отменять или повторять нечего.\n• Розовый значок видео — «Проверка»: быстрый черновой ролик тем же способом, что и готовое видео, со всеми эффектами и звуком.\n• Шестерёнка — настройки приложения.\n• Розовая стрелка вниз — сохранить готовое видео в галерею."},
        {"3. Предпросмотр", "• Касание по кадру — пуск и пауза.\n• Субтитр, стикеры и наложения двигаются пальцем прямо по кадру. Двумя пальцами меняются размер и поворот.\n• Под превью — время с сотыми долями секунды, чтобы точно ставить границы.\n• Когда открывается нижняя панель, превью плавно уменьшается, а не обрезается.\n• Часть эффектов (стилизация, переходы) в превью упрощена, в готовом видео они будут полными. Цвет, коррекция, маски, появление текста, громкость, точки громкости, обработка звука и хромакей в превью такие же, как в готовом видео."},
        {"4. Таймлайн: основы", "• Тяните таймлайн пальцем влево-вправо — это перемотка. Касание ставит линию в это место.\n• Двумя пальцами — масштаб: ближе для точной работы, дальше для обзора.\n• Нажатие на часть видео выбирает её и открывает вкладку «Видео». Розовые края выбранной части тяните пальцем — так обрезаются начало и конец.\n• Удерживайте часть и тяните — поменяется порядок частей.\n• Ниже основной дорожки идут субтитры, наложения, стикеры, тексты и звук. Нажатие выбирает элемент, удержание и перетаскивание двигает его по времени. Края субтитров, наложений и звука тянутся для обрезки.\n• Выбранный субтитр можно растянуть за края прямо на таймлайне.\n• При обрезке край прилипает к субтитрам, краям других элементов, долям музыки и месту, где стояла линия, — как и при переносе. Прилипание выключается в шестерёнке у таймлайна."},
        {"5. Таймлайн: размер и что показывать", "• Полоска-ручка над таймлайном: потяните вверх — дорожки крупнее (превью меньше), вниз — компактнее. Нажатие переключает три размера по кругу. Выбор запоминается.\n• Шестерёнка у таймлайна открывает переключатели:\n   — Волна звука: форма звука на частях видео и дорожках, видно громкие и тихие места.\n   — Паузы и слова-паразиты: красным отмечены паузы от 0,7 с, оранжевым — «э-э», «типа» и другие паразиты (нужны субтитры).\n   — Прилипание к краям: при перетаскивании элемент прилипает к стыкам частей, линии времени, другим элементам и долям музыки. Появляется жёлтая линия-подсказка.\n   — Доли музыки: жёлтые точки на музыкальных дорожках. Приложение находит темп и ведёт по нему сетку, поэтому слабые доли не теряются. К ним удобно ставить переходы и стикеры.\n   — Свернуть дорожки: наложения, стикеры, тексты и звук по отдельности сжимаются в тонкую строку, на ней видно, где что стоит. Нажмите на строку — группа развернётся. Выбор запоминается для всех проектов.\n• Волна считается один раз и запоминается, при следующем открытии появляется сразу."},
        {"6. Вкладки и панели", "• Внизу семь вкладок: Видео, Субтитры, Звук, Наложение, Текст, Стикеры, Фильтры. Открытая вкладка подсвечена.\n• У выбранной части, дорожки, наложения, стикера или текста сверху — плитки с главными действиями. Плитка с тремя точками открывает остальные, по группам. Подсвеченная плитка — этот раздел открыт или эффект включён.\n• В шапке открытой панели тоже есть вкладки — можно переключаться, не закрывая панель.\n• Галочка справа или свайп вниз закрывают панель. Так же свайпом вниз закрываются все всплывающие окна."},
        {"7. Видео: части", "• Главные действия — плитками: «Разрезать», «Скорость», «Громкость», «Кадр», «Фильтры», «Копия», «Удалить». Действуют на часть под линией.\n• «Разрезать» делит часть там, где стоит линия (не у самого края). «Копия» встаёт сразу после части, без перехода.\n• «Скорость» — от 0,25× до 10× или кривая, см. раздел «Скорость и кривая». Субтитры сдвигаются сами.\n• «Громкость» — от 0 до 100% только для этой части. Умножается на общую громкость видео из вкладки «Звук».\n• «Кадр» — показать только часть картинки.\n• Три точки — остальное. Картинка: коррекция цвета, маска, приближение, стабилизация и слежение за лицом. Речь: вырезать паузы, слова-паразиты, монтаж по тексту, проверка звука. Порядок: левее, правее, стоп-кадр, переход.\n• «Переход» стоит перед частью (у первой части это «Появление»): затемнение, вспышка, слайд, зум и другие, с выбором длительности.\n• «Стоп-кадр» — часть делится под линией, и между половинами на 2 секунды замирает этот самый кадр, с тем же кадрированием, фильтром, коррекцией и маской. Длину потом можно поменять, как у фото.\n• «Добавить видео или фото» — под плитками. Видео встаёт в конец, фото — после текущей части.\n• Если в одном ролике сделать несколько разрезов, превью проигрывает стыки без остановки, а в готовом видео на стыках нет щелчков звука."},
        {"8. Фото в видео", "• «Видео» → «Добавить видео или фото» → «Фото»: одно или несколько сразу. Они встают после части под линией, каждое на 4 секунды. Можно собрать ролик только из фото.\n• Подходят JPEG, PNG, WebP, а на Android 9 и новее — HEIC. Фото копируется в приложение, поэтому исходник можно удалить.\n• Настройки фото открывает и закрывает плитка «Фото».\n• «Длительность» — от 0,5 до 30 секунд. Края фото на таймлайне тоже можно тянуть.\n• «Вписать»: «Заполнить кадр» — без чёрных полей, лишнее уходит за край; «Фото целиком» — видно всё фото.\n• «Движение»: «Ближе», «Дальше», «Сдвиг» или «Нет». «Длина движения» задаётся отдельно: после него фото стоит. Если разрезать фото, движение продолжится во второй половине.\n• Кадр, переходы, фильтры, коррекция, маска, стикеры, текст, наложения и музыка работают как с видео. Скорости, звука и распознавания речи у фото нет.\n• Сдвиг и зум в переходах просмотр показывает затемнением, как и у видео; в готовом ролике они настоящие."},
        {"9. Скорость и кривая", "• «Видео» → «Скорость». Действует на часть под линией. Линия остаётся на том же кадре.\n• Постоянная скорость: от 0,25× до 10×. При 8× и 10× просмотр показывает не все кадры и движется рывками, а готовое видео плавное и точное.\n• Кривая меняет скорость внутри одной части. Готовые: «Монтаж», «Герой» (замедление в середине), «Пуля» (почти вся часть медленная), «Рывок» (ускорение в середине), «Быстрый вход», «Быстрый выход».\n• Свой график: пять точек. Тяните точку вверх — быстрее, вниз — медленнее, от 0,25× до 4×. Кнопки под графиком задают точное значение. Видно, какой длины станет часть.\n• Кривая заменяет постоянную скорость. На таймлайне такая часть отмечена знаком ∿.\n• Если часть с кривой разрезать или обрезать, оставшийся кусок играет с той же скоростью, что и раньше. Паузы, слова и субтитры внутри такой части вырезаются и стоят точно.\n• Звук под кривую готовится в фоне пару секунд, до этого он звучит приблизительно.\n• «Сохранять высоту голоса» — одна настройка на весь проект. Если выключить, быстрый голос станет тонким, а медленный — низким.\n• Каждое изменение отменяется одним шагом. Старые проекты, где часть была нарезана на куски с разной скоростью, остались как были."},
        {"10. Паузы и слова-паразиты", "• «Вырезать паузы» («Видео» → три точки → «Речь»): приложение слушает звук и показывает список найденных пауз. Ползунком сверху выберите, от какой длины считать паузу (0,3–3 с): список меняется сразу.\n• У каждого куска в списке время, длина, слова и выключатель. Кнопка «Пуск» проигрывает место так, как оно будет звучать после выреза: 1,5 секунды до и сразу 1,5 секунды после. Внизу видно, сколько выбрано и на сколько станет короче.\n• Проект меняется только после «Вырезать». «Отмена» ничего не трогает.\n• «Слова-паразиты» (там же): список найденных слов с числом повторов. Явные паразиты («э-э», «типа», «короче») включены, слова, которые часто нужны по смыслу («ну», «вот», «это»), выключены — включите при желании.\n• Затем открывается такой же список: ненужное выключите. Слова включённых кусков уходят и из видео, и из текста субтитров, выключенных — остаются и там, и там. Музыка, голос, стикеры и наложения подтягиваются следом.\n• Всё отменяется одним шагом."},
        {"11. Монтаж по тексту", "• «Видео» → три точки → «Монтаж по тексту». Нужны субтитры.\n• Откроется весь текст ролика: строки субтитров со временем, каждое слово — отдельная кнопка.\n• Нажатие на слово выделяет его (розовое, зачёркнутое) или снимает выделение.\n• Чтобы выделить много, нажмите первое слово и удерживайте последнее: выделится всё между ними, даже через границы частей.\n• Жёлтым отмечены слова-паразиты, серые кнопки «пауза 1,2 с» — длинные паузы: их тоже можно выделить и вырезать.\n• «Пуск» внизу проигрывает только выделенное. Окно и выделение остаются на месте.\n• Кнопка внизу показывает, сколько слов и секунд уйдёт. Крестик снимает всё выделение. Перед вырезанием откроется список кусков, где любой можно послушать и выключить.\n• Выбранные куски вырезаются из видео со звуком, слова исчезают из субтитров, соседние слова режутся одним куском. Дорожки и стикеры сдвигаются.\n• Точность зависит от времени слов: у субтитров из распознавания она высокая, у загруженных из .srt — приблизительная."},
        {"12. Субтитры: создание и правка", "• «Создать субтитры» распознаёт речь на телефоне. Работа продолжается в фоне, даже если закрыть редактор.\n• «Добавить», «Разбить», «Склеить», «Удалить» — крупные кнопки. «Склеить» соединяет субтитр под линией со следующим.\n• Пока вы печатаете, дорожки и вкладки прячутся, а сверху остаётся маленький просмотр: видно, как меняется текст. «Готово» или системная кнопка «Назад» закрывают клавиатуру, и всё возвращается на место. Правка одной строки отменяется одним шагом.\n• Ключевые слова: коснитесь слова в карточке под кнопками — оно выделится своим цветом на всё время, пока строка видна. Ниже можно выбрать эмодзи к нему: сначала подходящие по смыслу, потом остальные, а в поле «Другой эмодзи» — любой с клавиатуры. «Снять отметку» убирает выделение.\n• «Найти ключевые слова» отмечает во всём видео числа, имена и редкие длинные слова, не больше одного в строке. Слова, отмеченные рукой, не меняются. С переключателем «Добавлять эмодзи автоматически» сразу подберётся и эмодзи. Отметки остаются на своих словах, когда вы правите, делите, склеиваете и вырезаете текст или распознаёте речь заново. В файл .srt и отдельную дорожку идёт обычный текст, без эмодзи.\n• Выберите субтитр на таймлайне: появится точное время и кнопки −0,1 / +0,1 с.\n• «Субтитры в готовом видео»: «Нет»; «На видео» — станут частью картинки; «Дорожкой» — лягут в файл отдельно, их включают и выключают в плеере, а на картинке их нет; «Оба» — и так, и так. Отдельная дорожка работает на 64-битных телефонах, её язык выбирается в окне сохранения. Соцсети такую дорожку обычно не показывают.\n• Кнопка со значком списка: список всех субтитров, правка всего текста одним полотном, сдвиг подсветки слов, сохранить или загрузить .srt, распознать заново, очистить все."},
        {"13. Субтитры: оформление", "• Разделы: Шаблоны, Подсветка, Шрифт, Цвет, Фон, Обводка, Позиция.\n• Шаблоны задают шрифт, цвета и подсветку сразу.\n• Подсветка — как выделяется слово, которое звучит сейчас. Здесь же цвет и размер ключевых слов (100–160%).\n• Шрифт — плитки с примером, можно загрузить свой.\n• Фон и обводка: перечёркнутый кружок их выключает.\n• Позиция и размер; сам субтитр можно двигать пальцем в превью."},
        {"14. Звук: дорожки", "• «Музыка из файла» или «Записать голос». Запись можно ставить на паузу и продолжать, видео на это время без звука.\n• Раздел «Звук самого видео»: громкость и точки громкости собственного звука ролика.\n• Дорожки показаны карточками. Нажмите карточку или дорожку на таймлайне — она выбрана, и вверху появляются её плитки: «Разрезать», «Начать здесь», «Копия», «Громкость», «Удалить».\n• Три точки: обработка, появление и затухание, точки громкости, «Тише под речью» (у музыки), повтор и звук видео, субтитры дорожки.\n• «Громкость дорожки» — от 0 до 200%. Обработка звука — в следующем разделе.\n• «Выключать звук видео» — видео молчит, пока играет дорожка. «Повторять» — дорожка идёт по кругу до конца видео.\n• Субтитры дорожки: создайте их по речи и выберите, что показывать там, где она звучит.\n• Дорожку двигают по времени удержанием на таймлайне.\n• Края выбранной дорожки тянутся пальцем: лишнее начало или конец не звучит (не короче 0,3 с). Субтитры и точки громкости остаются на своих словах. Если дорожка повторяется, правая ручка стоит в конце первого прохода, и повторяется только выбранный отрезок.\n• «Разрезать» — делит дорожку под линией на две, повтор при этом выключается. «Копия» — такая же дорожка следом.\n• В превью у обрезанной дорожки с повтором на стыке возможна короткая пауза, в готовом видео её нет."},
        {"15. Обработка и проверка звука", "• Настройки есть у звука видео (одни на все части) и у каждой дорожки. Всё слышно сразу в просмотре и точно так же будет в готовом видео.\n• После изменения звук обрабатывается в фоне: над видео видно «Обрабатываю звук… 40%», а пока играет оригинал. Длинная запись обрабатывается дольше, результат запоминается.\n• «Обработка звука»: чистый голос, ровная громкость, больше баса, ярче.\n• «Эквалайзер»: готовые варианты «Ровно», «Чистый голос», «Тёплый», «Яркий», «Меньше баса». «Точная настройка» открывает ползунки низких, средних и высоких частот от −12 до +12 дБ.\n• «Шумоподавление» делает тише фон между словами. Сильные значения (больше 60%) могут съедать тихие слова — послушайте результат.\n• «Проверить звук» измеряет все части и говорит, что не так: шум, тихая речь, разная громкость частей, искажения. Первые три исправляются одной кнопкой, и это можно отменить. Искажения исправить нельзя, только записать заново. На музыке и в шумных местах проверка может ошибаться."},
        {"16. Звук: появление и затухание", "• У выбранной дорожки: три точки → «Появление и затухание». Плитки «Плавное появление» и «Плавное затухание»: нет, 0,5 с, 1 с, 2 с, 3 с.\n• На таймлайне это видно как затемнённые клинья по краям дорожки.\n• Работает и в превью, и в готовом видео."},
        {"17. Точки громкости", "• Громкость можно менять по ходу ролика: для каждой дорожки (раздел «Точки громкости») и для звука самого видео («Точки громкости звука видео»).\n• Поставьте линию времени в нужное место и двиньте ползунок — у линии появится точка. Если рядом (ближе 0,15 с) точка уже есть, ползунок меняет её.\n• Переставьте линию, поставьте ещё точку — между точками громкость меняется плавно. До первой и после последней держится их значение.\n• На таймлайне — жёлтая линия громкости с точками: у дорожек поверх дорожки, у звука видео поверх основной дорожки.\n• Точку можно тянуть пальцем на таймлайне: вбок — время, вверх-вниз — громкость. Точки звука видео тянутся, когда открыта вкладка «Звук». Дорожку для этого сначала выберите.\n• «Удалить точку» убирает точку у линии, «Убрать все» — все точки.\n• Точки только приглушают (до 100%). Общая громкость выше 100% задаётся обычным ползунком."},
        {"18. Музыка под речью", "• Выберите музыкальную дорожку на вкладке «Звук» → три точки → «Тише под речью»: эта дорожка сама становится тише, пока кто-то говорит. У каждой дорожки свои настройки.\n• Варианты: «Выкл», «Слегка» (−3 дБ), «Баланс» (−7 дБ), «Голос важнее» (−13 дБ). «Настроить приглушение» открывает уровень, скорость опускания и возврата и чувствительность: чем она выше, тем более длинные паузы между словами музыка остаётся тихой.\n• Речь берётся из слов субтитров видео и записанного голоса, поэтому сначала создайте субтитры.\n• Работает и в превью, и в готовом видео. Приглушается только музыка: записанный голос и звук наложений не трогаются."},
        {"19. Наложение: основы", "• Наложение — второе видео окошком поверх основного: реакция, лицо в углу, вставка.\n• Наложения показаны карточками, выбранное подсвечено. «Добавить наложение» — ещё видео из галереи.\n• Плитки выбранного: «Разрезать», «Начать здесь» (перенести начало к линии), «Копия» (такое же следом), «Вид», «Удалить».\n• «Вид»: форма (прямоугольник, скруглённое, круг), размер, прозрачность, мягкий край (окошко плавно растворяется к краям).\n• Три точки. Картинка: фильтры, коррекция, маска, хромакей, кадр. Время: скорость, обрезка, движение. Звук: громкость и «Заглушить основное видео».\n• В кадре наложение двигается пальцем, двумя пальцами — размер и поворот. На таймлайне края тянутся для обрезки."},
        {"20. Хромакей (убрать фон)", "• «Наложение» → три точки → «Хромакей» → включите «Убрать фон».\n• Цвет фона: «Зелёный», «Синий» или «Свой» (ввести цвет).\n• «Выбрать цвет на видео»: окошко покажется таким, каким снято. Ведите пальцем по фону, над пальцем виден цвет, и отпустите на том, который нужно убрать.\n• «Порог» — сколько оттенков фона убирать. Если остаются пятна фона — увеличьте, если пропадают края лица или одежды — уменьшите.\n• «Мягкость края фона» — насколько плавный переход на границе.\n• «Убрать отсвет с краёв» — насколько приглушать цвет фона на краях человека. Обычно хватает 80%. Фон определяется по цветам до фильтра, поэтому фильтр наложения не мешает.\n• Лучше всего работает с ровным, хорошо освещённым однотонным фоном."},
        {"21. Наложение: фильтры, коррекция, скорость, движение", "• Всё под тремя точками у выбранного наложения.\n• Фильтры и коррекция работают как у частей видео и видны сразу. Стилизация окошка в просмотре примерная и обновляется несколько раз в секунду (слабый телефон её не покажет), в готовом видео — точная.\n• Движение: поставьте ключ, перейдите дальше по времени, подвиньте окошко — между ключами оно поедет само. Есть готовые влёты."},
        {"22. Текст в кадре", "• Вкладка «Текст» — надписи отдельно от субтитров: заголовок, подпись, цена, призыв — любой текст в любом месте на любое время.\n• «Добавить текст» ставит надпись у линии времени на 3 секунды. Если там уже есть текст, новый встаёт чуть ниже.\n• Текст пишется прямо в поле вверху панели, надпись в кадре меняется сразу. Можно в несколько строк.\n• Плитки: «Начать здесь», «Копия» (такой же текст сразу после), «Текст» (сама надпись, шрифт и цвета), «Удалить». Под тремя точками — «Вид», «Появление», «Закончить здесь», «Движение».\n• «Появление»: как надпись появляется и исчезает — «Плавно», «Снизу», «Прыжок» или «Нет», и за сколько (0,1–2 с). Новые тексты появляются плавно за 0,4 с. Это видно при воспроизведении; на паузе выбранный текст показан целиком. У старых надписей ничего не изменилось.\n• Шрифт — плитки с примером начертания. «Обводка», «Жирный», «Курсив» включаются нажатием.\n• Цвет текста и цвет обводки — кружки, «+» открывает свой цвет.\n• Фон: «Плотность фона» (0 — без фона) и его цвет; при выборе цвета фон включается сам.\n• «Анимация», «Размер», «Прозрачность», а также «Движение» по ключам и готовые влёты — как у стикеров.\n• В кадре текст двигается пальцем, двумя пальцами — размер и поворот. На таймлайне у текстов свои дорожки, с буквой T; удержание двигает по времени.\n• Без вкладки текст открывается нажатием на него в кадре или на таймлайне. Список всех текстов проекта — на вкладке «Текст», когда ничего не выбрано.\n• Текст попадает в готовое видео, сохраняется в проекте и отменяется кнопкой «Отменить»."},
        {"23. Стикеры", "• «Библиотека»: наборы по темам, первый набор — анимированные стикеры. «Мои / GIF» — свои картинки и GIF.\n• Коснитесь стикера, чтобы поставить его в кадр: откроется «Настройка».\n• Настройка: «Начать здесь», «Копия» (чуть ниже и правее), «Вид» (анимация, размер, прозрачность), «Удалить». Под тремя точками — «Закончить здесь» и «Движение».\n• Движение: ключи и готовые движения, как у наложения."},
        {"24. Фильтры", "• Вкладка «Фильтры» → «Цвет»: цветовые фильтры с превью. «Стилизация»: комикс, эскиз, поп-арт, неон, акварель и другие (рисует телефон, на слабых телефонах экспорт дольше).\n• «Сила фильтра» — степень эффекта.\n• «Для всех частей» — применить ко всему видео."},
        {"25. Коррекция цвета", "• У части: «Видео» → три точки → «Коррекция» или вкладка «Фильтры» → «Коррекция». У наложения: три точки → «Коррекция».\n• Семь ползунков от −100 до 100: яркость, контраст, насыщенность, температура (теплее — желтее, холоднее — синее), оттенок (зеленее или пурпурнее), светлые участки и тени. 0 — без изменений.\n• «Светлые участки» меняют только светлую половину картинки: влево — приглушить яркое небо, вправо — осветлить. «Тени» — только тёмную: вправо видно больше деталей в темноте.\n• Коррекция ложится поверх фильтра и стиля. В превью и в готовом видео результат одинаковый.\n• «Для всех частей» — сразу на всё видео. «Сбросить коррекцию» возвращает все ползунки к нулю.\n• Одно движение ползунка — один шаг отмены."},
        {"26. Маски", "• Маска оставляет видимой только часть картинки. Есть у видео, фото и наложений: три точки → «Маска».\n• Формы: прямоугольник, эллипс и граница (прямая линия, видна одна сторона — на неё показывает стрелка).\n• Прямо на видео: пальцем двигайте, кружки меняют ширину и высоту, двумя пальцами — размер и поворот.\n• Ползунки — для точных значений: место, размер, поворот, мягкий край. «Наоборот» показывает то, что снаружи.\n• За маской части видео — чёрный фон, в превью и в готовом видео. У наложения за маской видно основное видео; форма окошка, мягкий край и хромакей действуют вместе с маской.\n• Маска привязана к картинке после кадрирования: если поменять «Кадр», проверьте и маску.\n• Один жест — один шаг отмены."},
        {"27. Стабилизация и слежение за лицом", "• Оба инструмента: «Видео» → три точки → «Картинка». Работают у частей видео.\n• «Стабилизация» измеряет дрожание камеры и двигает картинку ему навстречу. Картинка немного увеличивается (не больше чем в 1,35 раза), чтобы не было видно краёв. Сила — от 10 до 100%, менять её можно без нового измерения. Поворот камеры не исправляется.\n• Если в кадре темно, гладкая стена или сменилась сцена, в этом месте картинка не двигается.\n• «Следить за лицом» делает из горизонтального видео вертикальное: кадр 9:16 сам двигается за самым заметным лицом. Формат проекта переключится на 9:16. Кто говорит, приложение не знает.\n• Кадр можно сдвинуть влево или вправо ползунком. Если лиц нет, он стоит посередине.\n• Лица ищет детектор телефона: повёрнутые в сторону, наклонённые и мелкие он может пропустить.\n• В других форматах слежение не действует, но запоминается.\n• Измерение идёт в фоне, его можно отменить. Один анализ — один шаг отмены.\n• Маска, фильтры и коррекция ложатся на готовую картинку. Стоп-кадр запоминает то место, которое было видно."},
        {"28. Приближение и автозум", "• «Видео» → три точки → «Приближение». Работает у частей видео, у фото своё движение.\n• Приближайте видео двумя пальцами, до 2×, и двигайте одним. Точка появится там, где стоит линия. Один жест — одна точка и один шаг отмены. Приближение задаёт и ползунок.\n• Одна точка приближает всю часть. Две и больше: картинка плавно движется от одной к другой. «Сменить сразу» убирает движение перед точкой.\n• Точки видны ромбами на части видео на таймлайне, пока открыто «Приближение»: их можно тянуть. Розовый ромб — ближе, белый — обычный размер. Кнопки −0,1 и +0,1 с двигают точку точно.\n• Пока открыто «Приближение», надписи, стикеры и окошки пальцем не сдвинуть.\n• Точки держатся за кадры видео: разрез, обрезка, скорость и перенос их не сбивают. Стоп-кадр запоминает приближение своего места.\n• «Автозум» показывает одни фразы ближе, другие в обычном размере, по субтитрам и паузам, и приближает к лицу, если оно есть. Выберите силу, движение, частоту и где: в этой части или во всём видео.\n• Без субтитров автозум не работает: приложение предложит их создать. Ваши точки автозум не меняет, а свои прежние заменяет."},
        {"29. Проекты и черновики", "• Нажмите на логотип или название проекта сверху: «Новый проект», «Сохранить», открыть, переименовать, удалить.\n• Проект сохраняется сам, в том числе все настройки звука, точки громкости, коррекция и хромакей.\n• Сами видеофайлы не копируются и не удаляются — хранится только монтаж."},
        {"30. Проверка и сохранение видео", "• «Проверка» (розовый значок видео) — быстрый черновик в низком качестве, чтобы увидеть всё как в готовом ролике.\n• Розовая стрелка вниз — сохранение. Сверху готовые наборы: «Социальные сети», «Высокое качество» и «Малый размер». Набор заполняет настройки ниже, и любую можно поменять: качество (до 4K) с примерным размером файла, кадры в секунду, формат кадра, сжатие, кодек и субтитры.\n• Кодек: H.264 открывается везде. HEVC даёт файл примерно на треть меньше, но его не открывают некоторые старые плееры и сайты. Если телефон не умеет HEVC в выбранном размере, плитка бледная. Если кодер не запустится, приложение предложит H.264.\n• Сохранение идёт в фоне: можно выйти из редактора, работа продолжится. Готовое видео появится в галерее.\n• «Куда сохранить»: «Галерея» (альбом Mariko) или «Папка» — выбрать место самому. На Android 7–9 место выбирается всегда.\n• После сохранения откроется экран «Видео готово»: «Поделиться» отправит ролик в другое приложение, «Открыть» покажет его.\n• Всё считается на телефоне — долгий экспорт лучше делать на зарядке."},
        {"31. Настройки", "• Распознавание речи — GigaAM (точнее) или Vosk (быстрее).\n• Модели и диагностика — скачать модель, выбрать файлы, проверить распознавание.\n• Экспорт видео — качество, кадры в секунду, формат кадра и сжатие по умолчанию.\n• Оформление приложения — шесть тем.\n• Подсказки и стиль субтитров — включить или выключить подсказки, сбросить стиль.\n• Память и проект — очистить временные файлы (звук и кадры пересоздадутся), начать заново.\n• О приложении — это руководство, интерактивный тур, версия и лицензия."},
        {"32. Если что-то не так", "• Субтитры неточные: скачайте GigaAM и создайте субтитры заново.\n• Подсветка слов идёт не в такт: «Субтитры» → кнопка со значком списка → «Сдвиг подсветки слов».\n• Видео не открывается: смотрите причину в окне загрузки. Очень большие файлы открываются дольше.\n• Хромакей оставляет фон или съедает края: подберите «Порог» и «Мягкость края фона».\n• Что-то сделали не так: «Отменить» сверху вернёт предыдущий шаг, «Повторить» — снова применит."},
    };

    private void guideItem(String title, String body) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.round(this, Ui.SURFACE, 18));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(Ui.dp(this, 56));
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        head.addView(Ui.text(this, title, 16, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        final TextView arrow = Ui.text(this, "▾", 18, Ui.TEXT2, false);
        head.addView(arrow);
        final TextView tv = Ui.text(this, body.replace("\\n", "\n"), 14, Ui.TEXT2, false);
        tv.setLineSpacing(0, 1.15f);
        tv.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 14));
        tv.setVisibility(View.GONE);
        head.setOnClickListener(v -> {
            boolean open = tv.getVisibility() == View.VISIBLE;
            tv.setVisibility(open ? View.GONE : View.VISIBLE);
            arrow.setText(open ? "▾" : "▴");
        });
        box.addView(head);
        box.addView(tv);
        page.addView(box, Ui.lp(this, -1, -2, 0, 8, 0, 0));
    }

    private void showLicense() {
        String txt;
        try (java.io.InputStream in = getAssets().open("LICENSE.txt")) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            txt = bo.toString("UTF-8");
        } catch (Throwable t) {
            txt = "Что хочу, то ворочу.";
        }
        txt = txt.replaceFirst("1917–\\d{4}", "1917–" + java.util.Calendar.getInstance().get(java.util.Calendar.YEAR));
        ScrollView sv = new ScrollView(this);
        TextView tv = Ui.text(this, txt, 13, Ui.TEXT, false);
        int p = Ui.dp(this, 20);
        tv.setPadding(p, p / 2, p, 0);
        sv.addView(tv);
        Ui.dialog(this).setTitle("Лицензия").setView(sv).setPositiveButton("Закрыть", null).show();
    }

    private static long size(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long n = 0;
        File[] l = f.listFiles();
        if (l != null) for (File x : l) n += size(x);
        return n;
    }

    private static String mb(long b) {
        return b < 1024 * 1024 ? (b / 1024) + " КБ" : String.format(java.util.Locale.ROOT, "%.1f МБ", b / 1048576.0);
    }

    private void clearCache() {
        // PCM клипов, которые сейчас в проекте, пересоздаются сами при необходимости
        for (Clip c : Project.clips) c.pcm = null;
        File[] l = getCacheDir().listFiles();
        if (l != null) for (File f : l) SpeechEngine.deleteRec(f);
        Toast.makeText(this, "Готово", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_MODEL && res == RESULT_OK && data != null && data.getData() != null) importModel(data.getData());
        if (req == REQ_GIGA && res == RESULT_OK && data != null) importGiga(data);
    }

    private void importGiga(Intent data) {
        final java.util.List<Uri> list = new java.util.ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) list.add(data.getClipData().getItemAt(i).getUri());
        } else if (data.getData() != null) {
            list.add(data.getData());
        }
        final WorkDialog wd = WorkDialog.show(this, "Добавляю модель", R.drawable.ic_add, null);
        wd.update("Копирую файлы…", -1f);
        pool.submit(() -> {
            String msg;
            try {
                msg = ModelStore.importFiles(this, list);
            } catch (Throwable t) {
                msg = "Ошибка: " + t.getMessage();
            }
            final String m = msg;
            ui.post(() -> {
                wd.dismiss();
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                render();
            });
        });
    }

    private void confirmDownload() {
        Ui.dialog(this).setTitle("Скачать точную модель?")
                .setMessage("Около 225 МБ. Лучше по Wi-Fi. Если связь оборвётся, скачивание продолжится с того же места. После скачивания интернет больше не нужен.")
                .setPositiveButton("Скачать", (d, w) -> downloadModel())
                .setNegativeButton("Отмена", null).show();
    }

    private void editBase() {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setSingleLine();
        et.setText(ModelStore.base(this));
        et.setTextColor(Ui.TEXT);
        et.setTextSize(13);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        box.setPadding(p, p / 2, p, 0);
        box.addView(Ui.text(this, "Папка в интернете, где лежат model.int8.onnx и tokens.txt. Нужно менять, только если ссылка перестала работать.", 12, Ui.TEXT2, false));
        box.addView(et);
        TypingMode.lift(Ui.dialog(this).setTitle("Адрес загрузки").setView(box)
                .setPositiveButton("Сохранить", (d, w) -> ModelStore.setBase(this, et.getText().toString()))
                .setNeutralButton("По умолчанию", (d, w) -> ModelStore.setBase(this, null))
                .setNegativeButton("Отмена", null).show());
    }

    private void downloadModel() {
        final Cancel cn = new Cancel();
        final WorkDialog wd = WorkDialog.show(this, "Скачиваю точную модель", R.drawable.ic_download, () -> cn.flag = true);
        dlDialog = wd;
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Work.start(this, "Скачиваю модель GigaAM");
        // Скачивание продолжается и после ухода с экрана настроек (уведомление остаётся), поэтому
        // фоновая задача держит только контекст приложения, а к окну обращается, лишь пока экран жив.
        final android.content.Context app = getApplicationContext();
        pool.submit(() -> {
            String result;
            try {
                ModelStore.download(app, cn, (m, f) -> {
                    Work.update(app, "Скачиваю модель GigaAM", m, f);
                    ui.post(() -> { if (!isDestroyed()) wd.update(m, f); });
                });
                result = "Модель скачана. Теперь распознавание точнее.";
            } catch (java.util.concurrent.CancellationException e) {
                result = "Скачивание остановлено. Скачанное сохранено, можно продолжить позже.";
            } catch (Throwable t) {
                result = "Не вышло скачать: " + t.getMessage() + ". Можно выбрать файлы вручную.";
            }
            final String m = result;
            Work.stop(app);
            ui.post(() -> {
                if (isDestroyed()) {
                    Toast.makeText(app, m, Toast.LENGTH_LONG).show();
                    return;
                }
                try { wd.dismiss(); } catch (Throwable ignored) { }
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                render();
            });
        });
    }

    private void importModel(final Uri uri) {
        final AlertDialog d = Ui.dialog(this).setMessage("Распаковка модели…").setCancelable(false).show();
        pool.submit(() -> {
            try {
                final String n = SpeechEngine.importZip(this, uri, (m, f) -> { });
                ui.post(() -> {
                    d.dismiss();
                    Toast.makeText(this, "Модель добавлена: " + n, Toast.LENGTH_LONG).show();
                    render();
                });
            } catch (Throwable t) {
                final String m = t.getMessage();
                ui.post(() -> {
                    d.dismiss();
                    Toast.makeText(this, "Ошибка: " + m, Toast.LENGTH_LONG).show();
                });
            }
        });
    }
}
