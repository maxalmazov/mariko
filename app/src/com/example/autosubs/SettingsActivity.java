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
            getSharedPreferences("style", MODE_PRIVATE).edit().clear().apply();
            Project.styleReset = true;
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
        {"1. С чего начать", "• Нажмите «Выбрать из галереи» (или «Добавить видео» на вкладке «Видео») и выберите ролик. Можно добавить несколько: они встанут подряд.\n• Для субтитров по голосу скачайте точную модель: Настройки → Модели и диагностика. Без неё работает быстрая модель Vosk.\n• Нажмите «Создать субтитры» на вкладке «Субтитры»: речь распознаётся прямо на телефоне, интернет не нужен.\n• Проверьте результат в предпросмотре, при необходимости поправьте текст и время, затем экспорт — розовая стрелка вниз в верхней панели."},
        {"2. Предпросмотр", "• Касание — пуск и пауза.\n• Субтитр, стикеры и окошко «Наложение» двигаются пальцем по кадру. Двумя пальцами меняются размер и поворот.\n• Время под превью показывается с сотыми долями секунды, чтобы точно ставить границы.\n• Часть эффектов (комикс, эскиз и другие стили, переходы) в предпросмотре упрощены, а в готовом видео будут настоящими."},
        {"3. Таймлайн", "• Тяните линию времени для перемотки, касание по полосе ставит линию в это место.\n• Края выбранной части видео (розовые) тяните пальцем: так обрезаются начало и конец. Время обновляется под превью.\n• Удерживайте часть и тяните, чтобы поменять порядок частей.\n• Ниже основной дорожки идут субтитры, звук, стикеры и окошки «Наложение». Нажмите на элемент, чтобы выбрать, удерживайте и тяните, чтобы сдвинуть. Края тянутся для обрезки по времени.\n• Любое действие отменяется стрелкой в верхней панели, а соседняя стрелка повторяет отменённое."},
        {"4. Вкладка «Видео»", "• Разрезать — делит часть там, где стоит линия. Удалить часть — убирает выбранную. Добавить видео — ещё ролик из галереи.\n• Скорость — от 0,25× до 4× для части.\n• Убрать слова-паразиты — находит «э-э», «типа», «короче» по субтитрам и показывает, сколько будет вырезано.\n• Кнопка со значком списка: обрезка кадра, переход перед частью (затемнение, вспышка, слайд, зум) и длительность, вырезание пауз по звуку."},
        {"5. Субтитры", "• Добавить, Разбить и Удалить — крупные кнопки. Выберите субтитр на таймлайне: появится блок с точным временем и кнопками −0,1 / +0,1 с. Края выбранного субтитра можно тянуть пальцем, удержание двигает его целиком.\n• Переключатель «Показывать субтитры на видео» включает и выключает показ.\n• Кнопка со значком списка: список всех субтитров, правка всего текста, сдвиг подсветки слов, сохранить или загрузить .srt, распознать заново, очистить.\n• Вкладка «Оформление»: шаблоны, подсветка говорящего слова, шрифт (есть свой), цвет, фон и обводка (перечёркнутый кружок выключает), позиция и размер."},
        {"6. Звук", "• Музыка из файла или запись голоса с микрофоном: запись можно ставить на паузу и продолжать.\n• Громкость и «Обработка звука» (чистый голос, выровнять громкость, больше баса, ярче) есть и для звука видео, и для каждой дорожки. Обработка применяется при сохранении видео.\n• Дорожки идут списком, выбранная подсвечена рамкой и галочкой.\n• «Выключать звук видео» приглушает видео, пока играет дорожка. «Повторять» зацикливает дорожку до конца видео.\n• Субтитры дорожки: создайте по речи и выберите, что показывать там, где она звучит: субтитры дорожки или видео."},
        {"7. Наложение", "• Добавьте второе видео из галереи: оно появится маленьким окошком.\n• Двигайте и меняйте размер пальцем, форма: прямоугольник, скруглённое или круг. Есть прозрачность и громкость.\n• Обрезайте края на таймлайне или ползунками (точность до сотых секунды), разрезайте кнопкой «Разрезать».\n• Кнопка со значком списка: фильтры для окошка, скорость, кадр (обрезка) и движение: ключевые точки и готовые влёты."},
        {"8. Стикеры", "• «Библиотека»: наборы по темам, первый набор — анимированные стикеры, они двигаются сами. «Мои / GIF» — свои картинки и GIF.\n• Коснитесь стикера, чтобы поставить его в кадр: откроется «Настройка».\n• Настройка: начать и закончить показ там, где стоит линия, анимация (для обычных стикеров), размер, прозрачность.\n• Движение: поставьте ключ, перейдите дальше по времени, подвиньте стикер — получится второй ключ, между ними он поедет сам. Есть и готовые движения."},
        {"9. Фильтры", "• «Цвет»: быстрые цветовые фильтры, у каждого есть превью.\n• «Стилизация»: комикс, эскиз, поп-арт, неон, акварель и другие. Телефон рисует их сам, без интернета, на слабых телефонах экспорт медленнее.\n• Ползунок «Сила фильтра» подбирает степень.\n• «Для всех частей» применяет фильтр ко всему видео сразу."},
        {"10. Проекты и черновики", "• Нажмите на название проекта сверху: откроется список. Там «Новый проект», «Сохранить», а также открыть, переименовать и удалить проект.\n• Проект сохраняется сам. Сами видеофайлы не копируются и не удаляются: сохраняется только монтаж."},
        {"11. Проверка и экспорт", "• Кнопка с видео сверху делает «Проверку»: быстрый черновик в низком качестве, чтобы увидеть всё как в готовом ролике.\n• «Экспорт»: выберите качество (до 4K), частоту кадров, формат кадра. Готовое видео сохраняется в галерею.\n• Всё считается на телефоне: долгий экспорт лучше делать с зарядкой."},
        {"12. Если что-то не так", "• Нет субтитров или они неточные: скачайте GigaAM (Настройки → Модели) и создайте субтитры заново. Диагностика покажет, что распозналось.\n• Подсветка слов идёт не в такт: на вкладке «Субтитры» нажмите кнопку со значком списка и выберите «Сдвиг подсветки слов».\n• Что-то сделали не так: стрелка отмены сверху вернёт предыдущий шаг.\n• Настройки → Оформление приложения: шесть тем."},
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
        Ui.dialog(this).setTitle("Адрес загрузки").setView(box)
                .setPositiveButton("Сохранить", (d, w) -> ModelStore.setBase(this, et.getText().toString()))
                .setNeutralButton("По умолчанию", (d, w) -> ModelStore.setBase(this, null))
                .setNegativeButton("Отмена", null).show();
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
