package com.example.autosubs;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.TextureView;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.vosk.Model;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class EditorActivity extends Activity {
    private static final int REQ_VIDEO = 1, REQ_MUSIC = 2, REQ_SAVE_VIDEO = 3, REQ_SAVE_SRT = 4, REQ_FONT = 5, REQ_MODEL = 6, REQ_STICKER = 7, REQ_PERM = 8, REQ_IMPORT_SRT = 10, REQ_OVERLAY = 13, REQ_PHOTO = 14;
    private static final String[][] FONTS = {
            {"Montserrat", "asset:fonts/Montserrat-ExtraBold.ttf"}, {"Inter", "asset:fonts/Inter-ExtraBold.ttf"},
            {"Manrope", "asset:fonts/Manrope-ExtraBold.ttf"}, {"Golos", "asset:fonts/GolosText-ExtraBold.ttf"},
            {"Nunito", "asset:fonts/Nunito-Black.ttf"}, {"Roboto Cond.", "asset:fonts/RobotoCondensed-ExtraBold.ttf"},
            {"Exo 2", "asset:fonts/Exo2-ExtraBold.ttf"}, {"Playfair", "asset:fonts/PlayfairDisplay-ExtraBold.ttf"},
            {"Lobster", "asset:fonts/Lobster-Regular.ttf"}, {"Marck Script", "asset:fonts/MarckScript-Regular.ttf"},
            {"Rubik Mono", "asset:fonts/RubikMonoOne-Regular.ttf"}, {"Пиксели", "asset:fonts/PressStart2P-Regular.ttf"},
            {"Unbounded", "asset:fonts/Unbounded-Bold.ttf"},
            {"Rubik", "asset:fonts/Rubik-ExtraBold.ttf"}, {"Oswald", "asset:fonts/Oswald-Bold.ttf"},
            {"Russo One", "asset:fonts/RussoOne-Regular.ttf"}, {"Caveat", "asset:fonts/Caveat-Bold.ttf"},
            {"Pacifico", "asset:fonts/Pacifico-Regular.ttf"}, {"Onest", "asset:fonts/Onest-ExtraBold.ttf"},
            {"Обычный", "sans-serif"}, {"Тонкий", "sans-serif-light"}, {"Средний", "sans-serif-medium"},
            {"Узкий", "sans-serif-condensed"}, {"С засечками", "serif"}, {"Моно", "monospace"},
            {"Рукописный", "casual"}, {"Курсив", "cursive"}};
    private static final String[] HL_NAMES = {"Нет", "Цвет", "Плашка", "Поп", "Накопление", "Фокус", "Линия", "По слову"};
    private static final String[] ASPECT_DESC = {"Авто (как первое видео)", "9:16 (Reels, TikTok, Shorts)",
            "16:9 (YouTube, горизонтальное)", "1:1 (квадрат)", "4:5 (Instagram-пост)"};

    /** Признак уничтоженного экрана: фоновые задачи после этого ничего не делают с его интерфейсом. */
    private volatile boolean destroyed;
    /** Все обратные вызовы фоновых задач идут через этот обработчик; после onDestroy они отбрасываются. */
    private final Handler ui = new Handler(Looper.getMainLooper()) {
        @Override public void dispatchMessage(android.os.Message m) {
            // После закрытия экрана сообщения выполняются, только пока идёт фоновая работа:
            // она должна дойти до конца (сохранить видео, записать субтитры в проект, снять WakeLock).
            if (destroyed && !workRunning) return;
            super.dispatchMessage(m);
        }
    };
    /** Идёт долгая работа (экспорт, распознавание, конвертация). Продолжается и после закрытия экрана. */
    private volatile boolean workRunning;
    /** Название фоновой работы на всё приложение: новый экран редактора не запускает вторую параллельно. */
    static volatile String runningJob;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    private StageView stage;
    private TimelineView timeline;
    private FrameLayout bottomHost;
    private View emptyState;
    private ImageView playBtn;
    private TextView timeLabel, aspectChip;
    private PlayerController player;
    private StyleSettings style;
    private AppPrefs app;
    private ImageView undoBtn;
    private android.view.Surface surface;
    private SurfaceTexture stageST;
    private int stageW = 1, stageH = 1;
    private GlPreview glPrev;
    private boolean glFailed;
    private int lastFilterKey = -1;
    private AudioItem selAudio;
    private Sticker selSticker;
    private int stickerPack = 0;
    private int stickerTab = 0;
    /** Открытый подраздел вкладки «Наложение»: null, "filter" или "motion". */
    private String ovSection = null;
    private boolean forceTop;
    private int filterTab = 0;
    private boolean filterAll = false;
    // запись голоса
    private android.media.MediaRecorder recorder;
    private File recFile;
    private boolean recPaused;
    private long recStartPos, recAccumMs, recSegStart;
    private int recCounter = 0;
    private TextView recTimeView;

    private long posUs;
    private Cue activeCue;
    private String panel;          // null — главная панель инструментов
    private int styleTab = 0;
    private Project.Ctx activeCtx;
    private final int[] noop = new int[0];

    // панель субтитров
    private EditText cueEdit;
    private TextView tvStart, tvEnd;
    private boolean suppressWatch;
    private LinearLayout styleContent;

    // прогресс
    private WorkDialog workDlg;
    private String workTitle = "";
    private Cancel cancel;
    private PowerManager.WakeLock wake;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            boolean on = player.isPlaying();
            if (on) setPos(player.positionUs(), true);
            ui.postDelayed(this, on ? 33 : 300);   // на паузе не будим процессор 30 раз в секунду
        }
    };

    // ====================================================================================
    // Создание экрана
    // ====================================================================================
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.initFonts(this);
        themeAtCreate = Ui.themeIdx;
        OverlayFrames.init(this);
        PhotoStore.onReady = () -> { if (!isDestroyed() && stage != null) stage.ph.refresh(); };
        new Thread(() -> { Codecs.ok(true, 1920, 1080, 30); Convert.available(); }, "warm").start();   // чтобы окно экспорта открылось сразу
        FilmStrip.init(this);
        Waveform.init(this);
        Waveform.onUpdate = () -> runOnUiThread(() -> { if (timeline != null) timeline.postInvalidate(); });
        FilmStrip.onUpdate = () -> runOnUiThread(() -> { if (timeline != null) timeline.postInvalidate(); });
        StickerStore.onGifReady = () -> runOnUiThread(() -> { if (!isDestroyed()) updateStageStickers(); });
        cleanAudioCache();
        OverlayFrames.onFrame = () -> runOnUiThread(() -> { if (stage != null) stage.ov.invalidate(); });
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        style = StyleSettings.load(this);
        Project.style = style;
        app = AppPrefs.load(this);
        if (!Project.prefsApplied) {
            Project.prefsApplied = true;
            Project.quality = app.quality;
            Project.fps = app.fps;
            Project.aspectIdx = app.aspectIdx;
        }
        player = new PlayerController(this);
        player.setListener(new PlayerController.Listener() {
            @Override public void onEnded() {
                ui.post(() -> {
                    if (recorder != null) { stopRecording(); showPanel("sound"); }
                    updatePlayUi();
                });
            }
            @Override public void onError(String m) { ui.post(() -> Toast.makeText(EditorActivity.this, m, Toast.LENGTH_LONG).show()); }
            @Override public void onVideoReady() { ui.post(hidePhoto); }
            @Override public void onInterrupted() { ui.post(() -> { updatePlayUi(); PerfMon.event("Пауза: звук забрало другое приложение"); }); }
        });

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);

        // --- верхняя панель
        LinearLayout top = new LinearLayout(this);
        topBar = top;
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        top.addView(logo, Ui.lp(this, Ui.dp(this, 30), Ui.dp(this, 30), 0, 0, 8, 0));
        brand = Ui.text(this, Drafts.title(this) + " ▾", 17, Ui.TEXT, true);
        brand.setTypeface(Ui.brandFont());
        brand.setSingleLine();
        brand.setEllipsize(android.text.TextUtils.TruncateAt.END);
        brand.setPadding(0, Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        brand.setOnClickListener(v -> showProjects());
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        undoBtn = Ui.iconButton(this, R.drawable.ic_undo, Ui.TEXT, v -> undo());
        top.addView(undoBtn);
        redoBtn = Ui.iconButton(this, R.drawable.ic_redo, Ui.TEXT, v -> redo());
        top.addView(redoBtn);
        top.addView(Ui.iconButton(this, R.drawable.ic_video, Ui.ACCENT, v -> checkResult()));
        top.addView(Ui.iconButton(this, R.drawable.ic_settings, Ui.TEXT, v -> startActivity(new Intent(this, SettingsActivity.class))));
        // Экспорт — значок «скачать» розового (акцентного) цвета, такого же размера, как настройки
        ImageView exp = Ui.iconButton(this, R.drawable.ic_download, Ui.ACCENT, v -> startExport());
        exp.setContentDescription("Экспорт видео");
        top.addView(exp);
        // в верхней панели значки уже: иначе на узком экране не остаётся места для названия проекта
        for (int i = 0; i < top.getChildCount(); i++) {
            View ch = top.getChildAt(i);
            if (ch instanceof ImageView && ch != logo) ch.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 48)));
        }
        root.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));

        // --- предпросмотр
        FrameLayout stageFrame = new FrameLayout(this);
        stageFrameV = stageFrame;
        stageFrame.setBackground(Ui.round(this, 0xFF000000, 26));
        stageFrame.setClipToOutline(true);
        stage = new StageView(this);
        stage.ov.style = style;
        stage.setCallback(new StageView.Callback() {
            @Override public void onTap() { togglePlay(); }
            @Override public void onSubtitleTap() {
                player.pause();
                updatePlayUi();
                if (!"captions".equals(panel)) showPanel("captions");
            }
            @Override public void onStickerStart(Sticker st) {
                Project.push();
                updateUndoUi();
            }
            @Override public void onStickerTap(Sticker st) {
                player.pause();
                updatePlayUi();
                selectSticker(st);
            }
            @Override public void onStickerChanged(Sticker st) {
                if (!st.keys.isEmpty()) st.setKey(posUs - st.startUs);
                timeline.invalidate();
            }
            @Override public void onStickerDragEnd(Sticker st) { timeline.invalidate(); }
            @Override public void onTransformStart() {   // до первого изменения стиля пальцами
                Project.beginGesture();
                Project.gestureStep();
                updateUndoUi();
            }
            @Override public void onTransforming() { }
            @Override public void onDragEnd() {
                endSettingsGesture();
                style.save(EditorActivity.this);
                if ("style".equals(panel)) renderStyleTab();
            }
        });
        stage.tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                stageST = st;
                stageW = w;
                stageH = h;
                surface = new android.view.Surface(st);
                player.setSurface(surface);
                lastFilterKey = -1;
                applyFilterPreview();
            }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
                stageW = w;
                stageH = h;
                if (glPrev != null) glPrev.setSize(w, h);
                // Превью уменьшилось (открылась панель) или выросло: на паузе плеер не присылает новый кадр,
                // и старый кадр другого размера отображался обрезанным до нажатия «Пуск». Перерисовываем кадр.
                if (!player.isPlaying() && !Project.clips.isEmpty()) {
                    ui.removeCallbacks(redrawFrame);
                    ui.postDelayed(redrawFrame, 60);
                }
            }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                player.setSurface(null);
                if (surface != null) surface.release();
                surface = null;
                stageST = null;
                if (glPrev != null) {
                    // GL-поток ещё может держать окно: освобождаем SurfaceTexture сами, когда он закончит
                    GlPreview g = glPrev;
                    glPrev = null;
                    g.release(st::release);
                    return false;
                }
                if (glReleasing) {   // старый GL ещё держит окно — освободим после него
                    releaseAfterGl = st;
                    return false;
                }
                return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) { }
        });
        stageFrame.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        emptyState = buildEmptyState();
        stageFrame.addView(emptyState, new FrameLayout.LayoutParams(-1, -1));
        root.addView(stageFrame, Ui.lp(this, -1, 0, 10, 0, 10, 6));
        ((LinearLayout.LayoutParams) stageFrame.getLayoutParams()).weight = 1;

        // --- строка управления
        LinearLayout controls = new LinearLayout(this);
        controlsV = controls;
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 10), 0);
        timeLabel = Ui.text(this, "0:00 / 0:00", 13, Ui.TEXT2, false);
        controls.addView(timeLabel, new LinearLayout.LayoutParams(0, -2, 1));
        playBtn = Ui.iconButton(this, R.drawable.ic_play, Ui.TEXT, v -> togglePlay());
        controls.addView(playBtn);
        LinearLayout right = new LinearLayout(this);
        right.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        aspectChip = Ui.chip(this, "Формат: Авто", false, v -> chooseAspect());
        aspectChip.setTextSize(13);
        aspectChip.setMinHeight(Ui.dp(this, 32));
        right.addView(aspectChip);
        controls.addView(right, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(controls, new LinearLayout.LayoutParams(-1, Ui.dp(this, 46)));

        // --- таймлайн
        timeline = new TimelineView(this);
        timeline.setListener(new TimelineView.Listener() {
            @Override public void onScrubStart() {
                player.pause();
                updatePlayUi();
            }
            @Override public void onScrub(long us) { setPos(us, false); }
            @Override public void onScrubEnd() { }
            @Override public void onCueTap(Clip c, Cue q) {
                player.pause();
                updatePlayUi();
                setPos(offsetOf(c) + q.startUs + 1000, false);
                if (!"captions".equals(panel)) showPanel("captions");
            }
            @Override public void onAudioCueTap(AudioItem a, Cue q) {
                player.pause();
                updatePlayUi();
                setPos(a.startUs + q.startUs + 1000, false);
                if (!"captions".equals(panel)) showPanel("captions");
            }
            @Override public void onAddClip() { pickVideo(); }
            @Override public void onSeekTap(long us) {
                player.pause();
                updatePlayUi();
                setPos(us, false);
            }
            @Override public void onClipTap(long us) {
                player.pause();
                updatePlayUi();
                setPos(us, false);
                // выбор части видео открывает её инструменты (как дорожка звука, стикер или субтитр)
                if (!"video".equals(panel) && !"trim".equals(panel)) showPanel("video");
            }
            @Override public void onEmptyCuesTap() { askRecognize(); }
            @Override public void onTrimStart(Clip c) {
                player.pause();
                updatePlayUi();
                Project.beginGesture();
                Project.gestureStep();   // вернули край на место — шаг отмены уберётся сам
                updateUndoUi();
            }
            @Override public void onTrim(Clip c, long ns, long nd, boolean left) {
                c.trimTo(ns, nd);
                if (c.photo) stage.ph.show(c, left ? 0 : nd);
                stage.setCanvasAspect(OutputSpec.aspect(Project.clips.get(0).effW(), Project.clips.get(0).effH(), Project.aspectIdx));
                timeLabel.setText(Ui.fmtHund(offsetOf(c) + (left ? 0 : nd)) + " / " + Ui.fmtClock(total()));
                player.seekGlobal(offsetOf(c) + (left ? 1000 : Math.max(1000, nd - 100000)));
            }
            @Override public void onReorder(int from, int to) {
                Clip c = Project.clips.remove(from);
                Project.clips.add(to, c);
                posUs = offsetOf(c) + 1000;
                onClipsChanged();
                Toast.makeText(EditorActivity.this, "Часть перемещена", Toast.LENGTH_SHORT).show();
            }
            @Override public void onItemDragStart() {
                player.pause();
                updatePlayUi();
                Project.beginGesture();
                Project.gestureStep();   // вернули край на место — шаг отмены уберётся сам
                updateUndoUi();
            }
            @Override public void onAudioSelect(AudioItem a) {
                selAudio = a;
                selSticker = null;
                timeline.setSelection(selAudio, selSticker);
                if (!"sound".equals(panel)) showPanel("sound"); else showPanel("sound");
            }
            @Override public void onAudioMoved(AudioItem a) {
                if (a.video) {
                    Project.syncOverlays();
                    updateStageStickers();
                }
            }
            @Override public void onOverlaySelect(AudioItem a) { selectOverlay(a); }
            @Override public void onCueEdited(Cue q) {
                if (q.wordStartUs != null) {
                    for (int i = 0; i < q.wordStartUs.length; i++) q.wordStartUs[i] = Math.max(q.startUs, Math.min(q.endUs - 1, q.wordStartUs[i]));
                }
                Project.Ctx cx = activeCtx;
                if (cx != null) {
                    long lo = cx.off + q.startUs + 1000, hi = cx.off + q.endUs - 1000;
                    setPos(Math.max(lo, Math.min(posUs, hi)), false);
                }
                updateCaptionUi();
                updateStageText();
            }
            @Override public void onOverlayTrim(AudioItem a, long newIn, long newStart, long newDur) {
                boolean left = newStart != a.startUs;
                timeLabel.setText(Ui.fmtHund(left ? newStart : newStart + newDur) + " / " + Ui.fmtClock(total()));
                a.inUs = newIn;
                a.startUs = newStart;
                a.durUs = newDur;
                a.pcm = null;
                Project.syncOverlays();
                timeline.invalidate();
                updateStageStickers();
            }
            @Override public void onOverlayTrimEnd(AudioItem a) {
                Project.endGesture();
                player.refreshAudio();
                onClipsChanged();
                updateUndoUi();
                if ("overlay".equals(panel)) showPanel("overlay");
            }
            @Override public void onAudioTrim(AudioItem a, boolean left) {
                timeLabel.setText(Ui.fmtHund(left ? a.startUs : a.startUs + a.durUs) + " / " + Ui.fmtClock(total()));
                syncActive(true);
            }
            @Override public void onAudioTrimEnd(AudioItem a) {
                Project.endGesture();
                onClipsChanged();
                scheduleAutosave();
                if ("sound".equals(panel)) showPanel("sound");
            }
            @Override public void onStickerSelect(Sticker st) { selectSticker(st); }
            @Override public void onStickerMoved(Sticker st) { updateStageStickers(); }
            @Override public boolean videoKeysEditable() { return "sound".equals(panel); }
            @Override public void onItemDragEnd() {
                Project.endGesture();
                updateUndoUi();
                scheduleAutosave();
                if ("sound".equals(panel) || "stickers".equals(panel) || "overlay".equals(panel) || "text".equals(panel)) showPanel(panel);
            }
            @Override public void onTrimEnd(Clip c, boolean left) {
                Project.endGesture();
                updateUndoUi();
                setPos(offsetOf(c) + (left ? 1000 : Math.max(1000, c.durationUs - 150000)), false);
                syncActive(true);
                if ("video".equals(panel)) showPanel("video");
            }
        });
        root.addView(buildTimelineGrip(), new LinearLayout.LayoutParams(-1, Ui.dp(this, 20)));
        FrameLayout tlWrap = new FrameLayout(this);
        tlWrap.addView(timeline, new FrameLayout.LayoutParams(-1, -2));
        root.addView(tlWrap, new LinearLayout.LayoutParams(-1, -2));
        applyTimelineSize(getSharedPreferences("ui", MODE_PRIVATE).getInt("tlSize", 1), false);
        loadTimelineOptions();

        // --- нижняя область: инструменты / панели
        bottomHost = new FrameLayout(this);
        bottomHost.setBackground(topRounded(Ui.SURFACE, 28));
        root.addView(bottomHost, new LinearLayout.LayoutParams(-1, -2));

        showToolbar();
        onClipsChanged();
        player.setVolumes(Project.origVolPct);
        player.refreshAudio();
        Project.onChange = this::scheduleAutosave;
        ui.post(this::offerRestore);
    }

    private android.graphics.drawable.Drawable topRounded(int color, float r) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        float rr = Ui.dp(this, r);
        g.setCornerRadii(new float[]{rr, rr, rr, rr, 0, 0, 0, 0});
        return g;
    }

    private View buildEmptyState() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(Ui.BG);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        l.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 96)));
        TextView brand = Ui.text(this, "Mariko", 28, Ui.TEXT, true);
        brand.setTypeface(Ui.brandFont());
        l.addView(brand, Ui.lp(this, -2, -2, 0, 10, 0, 0));
        TextView sub = Ui.text(this, "Субтитры по голосу, монтаж и музыка.\nВсё на телефоне, без интернета.", 14, Ui.TEXT2, false);
        sub.setGravity(Gravity.CENTER);
        l.addView(sub, Ui.lp(this, -2, -2, 24, 8, 24, 0));
        l.addView(Ui.primaryButton(this, "Выбрать видео из галереи", v -> pickVideo()), Ui.lp(this, -2, Ui.dp(this, 50), 0, 22, 0, 0));
        l.addView(Ui.actionChip(this, R.drawable.ic_photo, "Собрать из фото", false, v -> pickPhotos()), Ui.lp(this, -2, -2, 0, 10, 0, 0));
        return l;
    }

    // ====================================================================================
    // Время, позиция, воспроизведение
    // ====================================================================================
    private View topBar, stageFrameV, controlsV;
    private TourOverlay tour;

    // ---- размер таймлайна: компактный / обычный / крупный
    private static final float[] TL_SCALES = {0.72f, 1f, 1.4f};
    private static final String[] TL_NAMES = {"Компактный таймлайн", "Обычный таймлайн", "Крупный таймлайн"};
    private int tlSize = 1;
    private android.animation.ValueAnimator tlAnim;

    /** Плавно меняет высоту дорожек; превью при этом плавно подстраивается (StageView). */
    private void applyTimelineSize(int size, boolean animate) {
        tlSize = Math.max(0, Math.min(2, size));
        getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("tlSize", tlSize).apply();
        final float to = TL_SCALES[tlSize];
        if (tlAnim != null) tlAnim.cancel();
        if (!animate) {
            timeline.setTrackScale(to);
            return;
        }
        final float from = timeline.trackScale();
        tlAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        tlAnim.setDuration(220);
        tlAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        tlAnim.addUpdateListener(va -> timeline.setTrackScale(from + (to - from) * (float) va.getAnimatedValue()));
        tlAnim.start();
        if (gripView != null) gripView.setContentDescription(TL_NAMES[tlSize] + ". Потяните вверх или вниз, чтобы изменить");
    }

    private View gripView;

    private void loadTimelineOptions() {
        android.content.SharedPreferences sp = getSharedPreferences("ui", MODE_PRIVATE);
        timeline.showWave = sp.getBoolean("tlWave", true);
        timeline.showSpeech = sp.getBoolean("tlSpeech", true);
        timeline.snapOn = sp.getBoolean("tlSnap", true);
        timeline.showBeats = sp.getBoolean("tlBeats", true);
    }

    /** Переключатели видимости: волна звука, разметка речи, прилипание. */
    private void showTimelineOptions() {
        final String[] keys = {"tlWave", "tlSpeech", "tlSnap", "tlBeats"};
        final boolean[] on = {timeline.showWave, timeline.showSpeech, timeline.snapOn, timeline.showBeats};
        String[] names = {"Волна звука", "Паузы и слова-паразиты", "Прилипание к краям", "Доли музыки"};
        String[] subs = new String[4];
        String[] hints = {"на частях видео и дорожках", "красным — паузы от 0,7 с, оранжевым — «э-э», «типа»…", "к стыкам частей, линии и другим элементам", "жёлтые точки на музыке, к ним тоже прилипает"};
        for (int i = 0; i < 4; i++) subs[i] = (on[i] ? "Включено · " : "Выключено · ") + hints[i];
        int[] icons = {R.drawable.ic_music, R.drawable.ic_text, R.drawable.ic_cut, R.drawable.ic_speed};
        Ui.sheet(this, "Таймлайн", icons, names, subs, null, -1, k -> {
            getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean(keys[k], !on[k]).apply();
            loadTimelineOptions();
            timeline.invalidate();
            showTimelineOptions();   // остаёмся в шторке, видно новое состояние
        });
    }

    /**
     * Ручка над таймлайном: потянуть вверх — дорожки крупнее (меньше превью), вниз — компактнее,
     * нажатие переключает по кругу. Позиция и выбор при этом не меняются.
     */
    private View buildTimelineGrip() {
        final FrameLayout g = new FrameLayout(this);
        View pill = new View(this);
        pill.setBackground(Ui.round(this, 0x55FFFFFF, 3));
        g.addView(pill, new FrameLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 4), Gravity.CENTER));
        final float[] y0 = {0};
        final boolean[] moved = {false};
        g.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    y0[0] = e.getRawY();
                    moved[0] = false;
                    pill.animate().scaleX(1.4f).setDuration(120).start();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float d = e.getRawY() - y0[0];
                    int step = Ui.dp(this, 28);
                    if (Math.abs(d) > step) {
                        int ns = tlSize + (d < 0 ? 1 : -1);
                        if (ns >= 0 && ns <= 2 && ns != tlSize) {
                            applyTimelineSize(ns, true);
                            g.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        }
                        y0[0] = e.getRawY();
                        moved[0] = true;
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    pill.animate().scaleX(1f).setDuration(120).start();
                    if (!moved[0]) {
                        applyTimelineSize((tlSize + 1) % 3, true);
                        Toast.makeText(this, TL_NAMES[tlSize], Toast.LENGTH_SHORT).show();
                    }
                    return true;
                default:
                    pill.animate().scaleX(1f).setDuration(120).start();
                    return true;
            }
        });
        g.setContentDescription(TL_NAMES[tlSize] + ". Потяните вверх или вниз, чтобы изменить");
        gripView = g;
        // справа — что показывать на таймлайне
        FrameLayout wrap = new FrameLayout(this);
        wrap.addView(g, new FrameLayout.LayoutParams(-1, -1));
        ImageView opt = Ui.iconButton(this, R.drawable.ic_settings, Ui.TEXT2, v -> showTimelineOptions());
        opt.setContentDescription("Что показывать на таймлайне");
        int pp = Ui.dp(this, 3);
        opt.setPadding(pp, pp, pp, pp);
        wrap.addView(opt, new FrameLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 20), Gravity.END | Gravity.CENTER_VERTICAL));
        return wrap;
    }

    /** Интерактивный тур по редактору. */
    private void startTour() {
        if (tour != null && tour.getParent() != null) return;
        player.pause();
        updatePlayUi();
        List<TourOverlay.Step> st = new ArrayList<>();
        st.add(new TourOverlay.Step("Добро пожаловать в Mariko", "Это короткий тур по редактору. Он займёт пару минут: я подсвечу каждую часть экрана и объясню, что она делает. Можно в любой момент нажать «Пропустить».", null, () -> showToolbar()));
        st.add(new TourOverlay.Step("Предпросмотр", "Здесь видно результат: субтитры, стикеры, фильтры и окошки «Наложение» уже наложены. Касание — пуск и пауза. Субтитр и стикеры можно двигать пальцем, а двумя пальцами менять размер и поворот.", () -> stageFrameV, null));
        st.add(new TourOverlay.Step("Управление", "Слева время с сотыми долями секунды и общая длина. Справа пуск и пауза, а также выбор формата кадра (Reels, квадрат и другие).", () -> controlsV, null));
        st.add(new TourOverlay.Step("Таймлайн", "Тяните линию времени для перемотки. Края части видео тяните пальцем, чтобы обрезать начало и конец. Удерживайте часть и тяните, чтобы поменять порядок. Ниже идут дорожки субтитров, звука, стикеров и окон «Наложение»: нажмите на элемент, чтобы выбрать его, удерживайте и тяните, чтобы сдвинуть.", () -> timeline, null));
        st.add(new TourOverlay.Step("Инструменты", "Внизу шесть вкладок: Видео, Субтитры, Звук, Наложение, Стикеры, Фильтры. Сейчас пройдёмся по каждой.", () -> bottomHost, () -> showToolbar()));
        st.add(new TourOverlay.Step("Видео", "Разрезать часть в месте линии, удалить часть, добавить ещё видео из галереи. Ниже скорость части (от 0,25× до 4×), «Убрать слова-паразиты» и «Монтаж по тексту»: выделите слова — они вырежутся из видео. Кнопка со значком списка открывает кадр, переходы между частями и вырезание пауз.", () -> bottomHost, () -> showPanel("video")));
        st.add(new TourOverlay.Step("Субтитры", "Субтитры создаются по голосу без интернета. Добавить, разбить и удалить субтитр можно крупными кнопками. Выберите субтитр на таймлайне: появятся точные время и кнопки сдвига, а края можно тянуть пальцем. Кнопка со значком списка: список всех субтитров, правка всего текста, .srt, сдвиг подсветки слов. Вторая вкладка «Оформление» задаёт шаблоны, подсветку слов, шрифт, цвет, фон, обводку и позицию.", () -> bottomHost, () -> showPanel("captions")));
        st.add(new TourOverlay.Step("Звук", "Добавьте музыку из файла или запишите голос с микрофоном (с паузой). Дорожки идут списком, выбранная подсвечена. Для каждой настраиваются громкость, обработка звука (чистый голос, бас и другое), повтор до конца видео и приглушение звука видео. Дорожку можно двигать по таймлайну.", () -> bottomHost, () -> showPanel("sound")));
        st.add(new TourOverlay.Step("Наложение", "Второе видео маленьким окошком поверх основного: реакция, лицо в углу, вставка. Двигайте его по кадру, меняйте форму и размер, обрезайте и разрезайте на таймлайне. Кнопка со значком списка: фильтры, скорость, кадр и движение.", () -> bottomHost, () -> showPanel("overlay")));
        st.add(new TourOverlay.Step("Текст", "Надписи отдельно от субтитров: «Добавить текст», напишите что угодно, выберите шрифт, цвет, обводку и фон. В кадре текст двигается пальцем, двумя пальцами — размер и поворот.", () -> bottomHost, () -> showPanel("text")));
        st.add(new TourOverlay.Step("Стикеры", "Библиотека: наборы по темам и анимированные стикеры, они двигаются сами. Свои картинки и GIF добавляются во вкладке «Мои / GIF». После выбора открывается «Настройка»: время показа, анимация, размер, прозрачность и движение по ключевым точкам.", () -> bottomHost, () -> showPanel("stickers")));
        st.add(new TourOverlay.Step("Фильтры", "Цветовые фильтры и «Стилизация» (комикс, эскиз, неон и другие). Ползунок регулирует силу. Переключатель «Для всех частей» применяет фильтр ко всему видео.", () -> bottomHost, () -> showPanel("filters")));
        st.add(new TourOverlay.Step("Верхняя панель", "Название проекта открывает список проектов: можно вести несколько, создавать новые и сохранять черновики. Стрелки отменяют и повторяют действия. Кнопка с видео делает «Проверку»: быстрый черновик в низком качестве. Шестерёнка — настройки и это руководство. Розовая стрелка вниз — экспорт: сохраняет готовое видео.", () -> topBar, () -> showToolbar()));
        st.add(new TourOverlay.Step("Готово!", "Руководство всегда доступно в «Настройки → О приложении → Как пользоваться»: там то же самое подробнее, а тур можно пройти снова. Приятного монтажа!", null, () -> showToolbar()));
        tour = new TourOverlay(this, st, () -> showToolbar());
        ((ViewGroup) findViewById(android.R.id.content)).addView(tour, new FrameLayout.LayoutParams(-1, -1));
    }

    @Override protected void onResume() {
        super.onResume();
        PerfMon.resume(this);
        Ui.applyTheme(this);
        if (getSharedPreferences("ui", MODE_PRIVATE).getBoolean("tourPending", false)) {
            getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("tourPending", false).apply();
            ui.postDelayed(this::startTour, 500);
        }
        if (Ui.themeIdx != themeAtCreate) {
            Drafts.save(this, posUs);
            recreate();
            return;
        }
        app = AppPrefs.load(this);
        if (Project.styleReset) {
            Project.styleReset = false;
            style = Project.style;   // сброшен в настройках, там же записан и шаг отмены
            stage.ov.style = style;
            stage.ov.styleChanged();
            updateUndoUi();
            if ("style".equals(panel)) renderStyleTab();
        }
        if (Project.cleared) {
            Project.cleared = false;
            posUs = 0;
            selAudio = null;
            selSticker = null;
            player.refreshAudio();
            if (panel != null) showToolbar();
            onClipsChanged();
        }
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    private TextView brand;

    private void updateProjectTitle() {
        if (brand != null) brand.setText(Drafts.title(this) + " ▾");
    }

    /** Сохраняет текущий проект и открывает пустой. */
    private void newProject() {
        player.pause();
        updatePlayUi();
        Drafts.save(this, posUs);
        Drafts.startNew(this);
        Project.clearAll();
        Project.cleared = false;
        selAudio = null;
        selSticker = null;
        posUs = 0;
        glFailed = false;
        onClipsChanged();
        setPos(0, false);
        showToolbar();
        updateProjectTitle();
        updateUndoUi();
        Toast.makeText(this, "Новый проект. Прошлый сохранён в списке", Toast.LENGTH_SHORT).show();
    }

    private void openProject(String id) {
        player.pause();
        updatePlayUi();
        Drafts.save(this, posUs);
        Drafts.setCur(this, id);
        selAudio = null;
        selSticker = null;
        showToolbar();
        restoreDraft();
    }

    private void showProjects() {
        player.pause();
        updatePlayUi();
        Drafts.save(this, posUs);
        final Dialog dlg = Ui.fullDialog(this);
        final Runnable[] refreshHolder = new Runnable[1];
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        top.addView(Ui.iconButton(this, R.drawable.ic_close, Ui.TEXT, v -> dlg.dismiss()));
        top.addView(Ui.text(this, "Проекты", 20, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        LinearLayout btns = new LinearLayout(this);
        btns.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8));
        btns.addView(Ui.primaryButton(this, "Новый проект", v -> {
            dlg.dismiss();
            newProject();
        }), new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(Ui.actionChip(this, R.drawable.ic_save, "Сохранить", false, v -> {
            Drafts.save(this, posUs);
            updateProjectTitle();
            Toast.makeText(this, Project.clips.isEmpty() ? "Нечего сохранять: проект пуст" : "Проект сохранён", Toast.LENGTH_SHORT).show();
            refreshHolder[0].run();
        }), Ui.lp(this, -2, -2, 8, 0, 0, 0));
        root.addView(btns);
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 24));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            list.removeAllViews();
            final String cur = Drafts.curId(this);
            List<Drafts.Info> all = Drafts.list(this);
            if (all.isEmpty()) {
                list.addView(Ui.text(this, "Сохранённых проектов пока нет. Проект сохраняется сам, как только вы добавите видео.", 13, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 12, 0, 0));
            }
            java.text.DateFormat df = new java.text.SimpleDateFormat("d MMM, HH:mm", new java.util.Locale("ru"));
            for (final Drafts.Info i : all) {
                LinearLayout card = new LinearLayout(this);
                card.setGravity(Gravity.CENTER_VERTICAL);
                boolean isCur = i.id.equals(cur);
                card.setBackground(Ui.ripple(this, isCur ? Ui.SURFACE2 : Ui.SURFACE, 18));
                card.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
                ImageView th = new ImageView(this);
                th.setScaleType(ImageView.ScaleType.CENTER_CROP);
                th.setBackground(Ui.round(this, Ui.BG, 12));
                th.setClipToOutline(true);
                File tf = Drafts.thumbOf(this, i.id);
                if (tf.isFile()) th.setImageBitmap(android.graphics.BitmapFactory.decodeFile(tf.getPath()));
                card.addView(th, Ui.lp(this, Ui.dp(this, 84), Ui.dp(this, 56), 0, 0, 12, 0));
                LinearLayout tx = new LinearLayout(this);
                tx.setOrientation(LinearLayout.VERTICAL);
                TextView nm = Ui.text(this, i.name, 15, Ui.TEXT, true);
                nm.setSingleLine();
                nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tx.addView(nm);
                tx.addView(Ui.text(this, (isCur ? "Открыт · " : "") + i.clips + " " + (i.clips == 1 ? "часть" : "части") + " · " + Ui.fmtClock(i.total) + " · " + df.format(new java.util.Date(i.saved)), 12, isCur ? Ui.ACCENT : Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
                card.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
                card.addView(Ui.iconButton(this, R.drawable.ic_text, Ui.TEXT2, v -> {
                    final EditText et = new EditText(this);
                    et.setText(i.name);
                    et.setSelectAllOnFocus(true);
                    Ui.dialog(this).setTitle("Название проекта").setView(et)
                            .setPositiveButton("Сохранить", (d, w) -> {
                                String nn = et.getText().toString().trim();
                                if (!nn.isEmpty()) Drafts.rename(this, i.id, nn);
                                updateProjectTitle();
                                refresh[0].run();   // обновляем список на месте, без закрытия окна
                            }).setNegativeButton("Отмена", null).show();
                }));
                card.addView(Ui.iconButton(this, R.drawable.ic_delete, Ui.DANGER, v ->
                        Ui.dialog(this).setTitle("Удалить проект «" + i.name + "»?")
                                .setMessage("Сами видеофайлы на телефоне не удаляются, пропадёт только монтаж.")
                                .setPositiveButton("Удалить", (d, w) -> {
                                    boolean wasCur = i.id.equals(Drafts.curId(this));
                                    Drafts.remove(this, i.id);
                                    if (wasCur) {
                                        Project.clearAll();
                                        Project.cleared = false;
                                        posUs = 0;
                                        onClipsChanged();
                                        setPos(0, false);
                                        showToolbar();
                                    }
                                    updateProjectTitle();
                                    refresh[0].run();
                                }).setNegativeButton("Отмена", null).show()));
                card.setOnClickListener(v -> {
                    dlg.dismiss();
                    if (!isCur) openProject(i.id);
                });
                list.addView(card, Ui.lp(this, -1, -2, 0, 8, 0, 0));
            }
        };
        refresh[0].run();
        refreshHolder[0] = refresh[0];
        dlg.setContentView(root);
        dlg.show();
    }

    private final Runnable autosave = () -> Drafts.save(this, posUs);

    private void scheduleAutosave() {
        ui.removeCallbacks(autosave);
        ui.postDelayed(autosave, 2500);
    }

    /** После перезапуска приложения предлагает продолжить прошлый проект. */
    private void offerRestore() {
        if (!Project.clips.isEmpty() || !Drafts.exists(this)) return;
        final String sum = Drafts.summary(this);
        if (sum == null) return;
        Ui.dialog(this).setTitle("Продолжить прошлый проект?")
                .setMessage(sum + "\n\nМонтаж, субтитры, музыка и стикеры сохранены. Видеофайлы должны остаться на телефоне.")
                .setPositiveButton("Продолжить", (d, w) -> restoreDraft())
                .setNegativeButton("Новый проект", (d, w) -> Drafts.startNew(this))
                .setCancelable(false).show();
    }

    private void restoreDraft() {
        showProgress("Открываю проект");
        pool.submit(() -> {
            final StringBuilder problems = new StringBuilder();
            try {
                final long pos = Drafts.restore(this, new Drafts.ClipLoader() {
                    @Override public Clip load(Uri u) throws Exception { return loadClip(u); }
                    @Override public Clip photo(Uri u) throws Exception { return PhotoStore.open(u, "фото"); }
                }, problems);
                hideProgress();
                ui.post(() -> {
                    updateProjectTitle();
                    posUs = pos;
                    onClipsChanged();
                    setPos(pos, false);
                    if (problems.length() > 0)
                        Toast.makeText(this, "Не открылись (система закрыла доступ): " + problems + ". Добавьте их заново из галереи.", Toast.LENGTH_LONG).show();
                });
            } catch (Throwable t) {
                fail(t);
            }
        });
    }

    @Override protected void onPause() {
        super.onPause();
        Drafts.save(this, posUs);
        if (recorder != null && !recPaused) pauseRecording();
        player.pause();
        updatePlayUi();
        ui.removeCallbacks(tick);
    }

    /**
     * Согласованный ответ на нехватку памяти. Отпускаем только то, что легко восстановить и не используется
     * прямо сейчас: кэши стикеров и GIF, раскадровки, кадры окошек (не во время воспроизведения), модели
     * распознавания (если оно не идёт). Экспорт держит свои GIF и декодеры сам и не затрагивается.
     */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        StickerStore.trimMemory(level);
        boolean hard = level >= TRIM_MEMORY_MODERATE || level == TRIM_MEMORY_RUNNING_CRITICAL;
        boolean bg = level >= TRIM_MEMORY_BACKGROUND || level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL;
        if (bg) { FilmStrip.trim(); Waveform.trim(); }
        if (bg && !player.isPlaying()) { OverlayFrames.trim(); PhotoStore.trim(); }
        boolean unloaded = hard && workDlg == null && SpeechEngine.unloadIfIdle();
        PerfMon.event("Нехватка памяти, уровень " + level + ": освобождено " + (bg ? "кэши, раскадровки" : "кэши")
                + (unloaded ? ", модели распознавания" : "") + " · " + StickerStore.memoryInfo());
    }

    @Override public void onLowMemory() {
        super.onLowMemory();
        onTrimMemory(TRIM_MEMORY_COMPLETE);
    }

    /**
     * Звук для экспорта хранится в кэше как несжатый PCM (≈10 МБ на минуту). Файлы старых частей и обрезок окошек
     * раньше копились до ручной очистки: на длинных видео это гигабайты. Удаляем всё, на что проект уже не ссылается.
     */
    private void cleanAudioCache() {
        final java.util.HashSet<String> keep = new java.util.HashSet<>();
        for (Clip c : Project.clips) if (c.pcm != null) keep.add(c.pcm.getName());
        for (AudioItem a : Project.audios) if (a.pcm != null) keep.add(a.pcm.getName());
        final File dir = getCacheDir();
        final android.content.Context appCtx = getApplicationContext();
        final java.util.Set<String> photos = Project.photoFiles();
        final boolean idle = runningJob == null;   // фоновый экспорт ещё читает фото закрытого проекта
        pool.submit(() -> {
            if (idle) PhotoStore.cleanup(appCtx, photos);
            VideoExporter.cleanStale(appCtx, 6 * 3600_000L);   // остатки экспорта после вылета
            File[] fs = dir.listFiles();
            if (fs == null) return;
            for (File f : fs) {
                String n = f.getName();
                boolean audio = (n.startsWith("clip_") || n.startsWith("audio_")) && (n.endsWith(".pcm") || n.endsWith(".src"));
                if (audio && !keep.contains(n)) f.delete();
            }
        });
    }

    @Override protected void onDestroy() {
        destroyed = true;
        if (workRunning) {
            // Работа продолжается в фоне: уведомление и WakeLock остаются до её конца (их снимет hideProgress),
            // окно прогресса закрываем — оно принадлежит этому экрану. Очередь задач не прерываем.
            try { if (workDlg != null) workDlg.dismiss(); } catch (Throwable ignored) { }
            workDlg = null;
            PerfMon.event("Редактор закрыт, работа «" + workTitle + "» продолжается в фоне");
        } else {
            releaseWorkResources();
            ui.removeCallbacksAndMessages(null);
        }
        super.onDestroy();
        pool.shutdown();   // новые задачи не принимаются, текущая доделывается
        Project.onChange = null;
        OverlayFrames.onFrame = null;
        FilmStrip.onUpdate = null;
        PhotoStore.onReady = null;
        Waveform.onUpdate = null;
        StickerStore.onGifReady = null;
        OverlayFrames.release();
        ui.removeCallbacks(tick);
        abortRecording();
        player.release();
        if (glPrev != null) {
            glPrev.release(null);
            glPrev = null;
        }
    }

    private long total() {
        long t = 0;
        for (Clip c : Project.clips) t += c.durationUs;
        return t;
    }

    private Clip clipAt(long us) {
        long o = 0;
        for (Clip c : Project.clips) {
            o += c.durationUs;
            if (us < o) return c;
        }
        return Project.clips.isEmpty() ? null : Project.clips.get(Project.clips.size() - 1);
    }

    private long offsetOf(Clip target) {
        long o = 0;
        for (Clip c : Project.clips) {
            if (c == target) return o;
            o += c.durationUs;
        }
        return 0;
    }

    private Cue cueAt(Clip c, long local) {
        if (c == null) return null;
        for (Cue q : c.cues) if (local >= q.startUs && local < q.endUs) return q;
        return null;
    }

    private void setPos(long us, boolean fromPlayer) {
        posUs = Math.max(0, Math.min(us, total()));
        timeline.setPos(posUs);
        timeLabel.setText(Ui.fmtHund(posUs) + " / " + Ui.fmtClock(total()));
        if (!player.isPlaying() && timeline != null)   // во время воспроизведения не перегружаем TalkBack
            timeline.setContentDescription("Таймлайн. Позиция " + Ui.fmtClock(posUs) + " из " + Ui.fmtClock(total())
                    + ". Части, субтитры, звук и стикеры редактируются кнопками на вкладках внизу.");
        Clip c = clipAt(posUs);
        if (c != null) {
            showPhotoLayer(c);
            Clip v = videoAt(posUs);
            if (v != null) {
                stage.setCrop(v.cropL, v.cropT, v.cropR, v.cropB);
                stage.setVideoDims(v.dispW(), v.dispH());
            }
            applyFilterPreview();
        }
        updateStageStickers();
        updateStageTrans();
        if (!fromPlayer) player.seekGlobal(posUs);
        syncActive(false);
        // линия перешла на другую часть — панель показывает её скорость и громкость
        if (!fromPlayer && "video".equals(panel) && c != null && c != shownClip) showPanel("video");
    }

    /** Видео под линией; если там фото — следующее видео: оно уже готовится под слоем с фото. */
    private Clip videoAt(long us) {
        Clip c = clipAt(us);
        if (c == null || !c.photo) return c;
        for (int i = Project.clips.indexOf(c) + 1; i < Project.clips.size(); i++) if (!Project.clips.get(i).photo) return Project.clips.get(i);
        return null;
    }

    private boolean photoHideWaits;
    private final Runnable hidePhoto = () -> {
        photoHideWaits = false;
        Clip c = clipAt(posUs);
        if (c == null || !c.photo) stage.ph.hide();
    };

    private void showPhotoLayer(Clip c) {
        if (c.photo) {
            stage.ph.show(c, posUs - offsetOf(c));
        } else if (stage.ph.shown()) {
            // фото остаётся, пока видео не покажет свой кадр: иначе на стыке мелькнул бы чужой
            if (player.videoReady()) stage.ph.hide();
            else if (!photoHideWaits) {
                photoHideWaits = true;
                ui.postDelayed(hidePhoto, 1500);
            }
        }
        int i = Project.clips.indexOf(c) + 1;
        if (i < Project.clips.size() && Project.clips.get(i).photo) PhotoStore.preview(Project.clips.get(i));   // читаем заранее
    }

    private void updateStageTrans() {
        Clip c = clipAt(posUs);
        if (c == null) {
            stage.ov.setTransition(0f, 0f);
            return;
        }
        float[] t = Trans.at(Project.clips, Project.clips.indexOf(c), posUs - offsetOf(c));
        stage.ov.setTransition(t[0], Trans.ease(t[1]));
    }

    private void syncActive(boolean force) {
        Project.Ctx cx = Project.clips.isEmpty() ? null : Project.ctxAt(posUs);
        Cue q = cx == null ? null : cx.cue;
        activeCtx = cx;
        if (q != activeCue || force) {
            activeCue = q;
            timeline.setActiveCue(q);
            updateCaptionUi();
        }
        updateStageText();
    }

    private void updateStageText() {
        String t = (Project.burn() && activeCue != null) ? activeCue.text : "";
        int word = -1;
        if (!t.trim().isEmpty() && activeCue != null && activeCtx != null) word = activeCue.activeWord(posUs - activeCtx.off);
        if (t.trim().isEmpty() && "style".equals(panel) && !Project.clips.isEmpty()) {
            t = "Пример субтитров";
            word = 1;
        }
        stage.ov.setContent(t, false, word);   // рамка рисуется только пока субтитр трогают
    }

    private void togglePlay() {
        if (Project.clips.isEmpty()) {
            pickVideo();
            return;
        }
        if (player.isPlaying()) {
            player.pause();
            PerfMon.event("Пауза");
        } else {
            PerfMon.event("Пуск с " + Ui.fmtHund(posUs));
            hideKeyboard();
            player.play();
            ui.removeCallbacks(tick);
            ui.post(tick);
        }
        updatePlayUi();
    }

    private void updatePlayUi() {
        boolean p = player.isPlaying();
        playBtn.setImageResource(p ? R.drawable.ic_pause : R.drawable.ic_play);
        playBtn.setContentDescription(p ? "Пауза" : "Воспроизвести");
        stage.setPlayBadge(!p && !Project.clips.isEmpty());
    }

    private int themeAtCreate;

    private void onClipsChanged() {
        // раскадровки старых файлов (другой проект, удалённые части) больше не нужны
        java.util.HashSet<String> live = new java.util.HashSet<>();
        for (Clip c : Project.clips) if (c.uri != null && !c.photo) live.add(c.uri.toString());
        for (AudioItem a : Project.audios) if (a.video && a.uri != null) live.add(a.uri.toString());
        FilmStrip.retain(live);
        for (AudioItem a : Project.audios) if (a.uri != null) live.add(a.uri.toString());
        Waveform.retain(live);
        Project.syncOverlays();
        loadOverlayThumbs();
        boolean empty = Project.clips.isEmpty();
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) stage.ph.hide();
        if (!empty) {
            Clip f = Project.clips.get(0);
            stage.setCanvasAspect(OutputSpec.aspect(f.effW(), f.effH(), Project.aspectIdx));
        }
        aspectChip.setText("Формат: " + OutputSpec.ASPECT_LABELS[Project.aspectIdx]);
        player.reset();
        if (selAudio != null && !Project.audios.contains(selAudio)) selAudio = null;
        if (selSticker != null && !Project.stickers.contains(selSticker)) selSticker = null;
        timeline.setSelection(selAudio, selSticker);
        timeline.refreshLanes();
        player.setVolumes(Project.origVolPct);
        player.refreshAudio();
        lastFilterKey = -1;
        applyFilterPreview();
        updateStageStickers();
        setPos(posUs, false);
        syncActive(true);
        updatePlayUi();
        updateUndoUi();
        if ("video".equals(panel)) showPanel("video");
    }

    private void chooseAspect() {
        int[] ic = new int[ASPECT_DESC.length];
        java.util.Arrays.fill(ic, R.drawable.ic_crop);
        Ui.sheet(this, "Формат кадра", ic, ASPECT_DESC, null, null, Project.aspectIdx, which -> {
            Project.aspectIdx = which;
            onClipsChanged();
        });
    }

    private void hideKeyboard() {
        try {
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            View f = getCurrentFocus();
            if (f != null) {
                im.hideSoftInputFromWindow(f.getWindowToken(), 0);
                f.clearFocus();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onBackPressed() {
        if (panel != null) closePanel();
        else super.onBackPressed();
    }

    // ====================================================================================
    // Нижняя область: инструменты и панели
    // ====================================================================================
    private void showToolbar() {
        panel = null;
        cueEdit = null;
        bottomHost.removeAllViews();
        LinearLayout row = new LinearLayout(this);
        row.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 8));
        row.addView(Ui.toolItem(this, R.drawable.ic_video, "Видео", v -> showPanel("video")), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.toolItem(this, R.drawable.ic_text, "Субтитры", v -> showPanel("captions")), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.toolItem(this, R.drawable.ic_music, "Звук", v -> showPanel("sound")), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.toolItem(this, R.drawable.ic_overlay, "Наложение", v -> showPanel("overlay")), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.toolItem(this, R.drawable.ic_title, "Текст", v -> showPanel("text")), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.toolItem(this, R.drawable.ic_sticker, "Стикеры", v -> showPanel("stickers")), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.toolItem(this, R.drawable.ic_filter, "Фильтры", v -> showPanel("filters")), new LinearLayout.LayoutParams(0, -2, 1));
        bottomHost.addView(row);
        updateStageText();
    }

    /** Убирает пустые субтитры при уходе с вкладки субтитров. */
    private void closePanelCleanup() {
        for (Clip c : Project.clips) {
            for (int i = c.cues.size() - 1; i >= 0; i--) if (c.cues.get(i).text.trim().isEmpty()) c.cues.remove(i);
        }
        timeline.invalidate();
    }

    private void closePanel() {
        if ("trim".equals(panel)) {
            showPanel("video");
            return;
        }
        if (panel != null && panel.equals("captions")) {
            for (Clip c : Project.clips) {
                for (int i = c.cues.size() - 1; i >= 0; i--) if (c.cues.get(i).text.trim().isEmpty()) c.cues.remove(i);
            }
            timeline.invalidate();
        }
        if (recorder != null) stopRecording();
        hideKeyboard();
        showToolbar();
        syncActive(true);
        updateStageStickers();
    }

    /** Блок панели не выше 40% экрана, дальше — прокрутка. */
    private static final class CappedScroll extends ScrollView {
        CappedScroll(android.content.Context c) {
            super(c);
            setVerticalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
        }
        @Override protected void onMeasure(int w, int h) {
            int max = Math.round(getResources().getDisplayMetrics().heightPixels * 0.40f);
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
        }
    }

    private TextView section(String t) {
        TextView v = Ui.text(this, t.toUpperCase(Locale.ROOT), 11, Ui.TEXT2, true);
        v.setLetterSpacing(0.08f);
        v.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        return v;
    }

    private CappedScroll curScroll;
    private String curScrollPanel;

    private void showPanel(String name) {
        // Панель перестраивается при каждом нажатии: запоминаем прокрутку, чтобы страница не прыгала вверх
        final int keepY = (!forceTop && curScroll != null && name.equals(curScrollPanel) && bottomHost.getChildCount() > 0) ? curScroll.getScrollY() : 0;
        forceTop = false;
        panel = name;
        if (!"overlay".equals(name)) ovSection = null;
        cueEdit = null;
        bottomHost.removeAllViews();
        String title;
        View content;
        switch (name) {
            case "video": title = "Видео"; content = buildVideoPanel(); break;
            case "captions": title = "Субтитры"; content = withSubTabs(buildCaptionsPanel(), 0); break;
            case "style": title = "Субтитры"; content = withSubTabs(buildStylePanel(), 1); break;
            case "stickers": title = "Стикеры"; content = buildStickersPanel(); break;
            case "text": title = "Текст"; content = buildTextPanel(); break;
            case "overlay": title = "Наложение"; content = buildOverlayPanel(); break;
            case "filters": title = "Фильтры"; content = buildFiltersPanel(); break;
            default: title = "Звук"; content = buildSoundPanel(); break;
        }
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 12));
        // Шапка панели — вкладки всех инструментов: видно, какой открыт, и можно сразу перейти к другому
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        String act = "style".equals(name) ? "captions" : "trim".equals(name) ? "video" : name;
        String[] keys = {"video", "captions", "sound", "overlay", "text", "stickers", "filters"};
        String[] labels = {"Видео", "Субтитры", "Звук", "Наложение", "Текст", "Стикеры", "Фильтры"};
        int[] icons = {R.drawable.ic_video, R.drawable.ic_text, R.drawable.ic_music, R.drawable.ic_overlay, R.drawable.ic_title, R.drawable.ic_sticker, R.drawable.ic_filter};
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            head.addView(Ui.toolTab(this, icons[i], labels[i], k.equals(act), v -> {
                if (!k.equals(panel)) {
                    if (recorder != null) stopRecording();
                    if ("captions".equals(panel)) closePanelCleanup();
                    showPanel(k);
                }
            }), new LinearLayout.LayoutParams(0, -2, 1));
        }
        ImageView done = Ui.iconButton(this, R.drawable.ic_check, Ui.ACCENT, v -> closePanel());
        done.setContentDescription("Готово, закрыть " + title);
        head.addView(done);
        l.addView(head, new LinearLayout.LayoutParams(-1, -2));
        CappedScroll sc = new CappedScroll(this);
        sc.addView(content, new ViewGroup.LayoutParams(-1, -2));
        l.addView(sc, new LinearLayout.LayoutParams(-1, -2));
        curScroll = sc;
        curScrollPanel = name;
        if (keepY > 0) {
            sc.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    sc.getViewTreeObserver().removeOnPreDrawListener(this);
                    sc.scrollTo(0, keepY);
                    return true;
                }
            });
        }
        bottomHost.addView(l);
        syncActive(true);
    }

    /** Субтитры: два раздела — «Текст» (что и когда сказано) и «Оформление» (как выглядит). */
    private View withSubTabs(View content, int tab) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout seg = Ui.segmented(this, new String[]{"Текст и время", "Оформление"}, tab, k -> showPanel(k == 0 ? "captions" : "style"));
        col.addView(seg, Ui.lp(this, -1, -2, 0, 0, 0, 10));
        col.addView(content);
        return col;
    }

    // ------------------------------------------------------------------ Видео
    private int clipIndexAtPos() {
        Clip c = clipAt(posUs);
        return c == null ? -1 : Project.clips.indexOf(c);
    }

    private Clip shownClip;   // часть, чьи параметры сейчас на вкладке «Видео»

    private View buildVideoPanel() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int idx = clipIndexAtPos();
        if (idx < 0) {
            col.addView(Ui.text(this, "Пока нет видео.", 14, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 6, 0, 8));
            col.addView(Ui.actionChip(this, R.drawable.ic_add, "Выбрать из галереи", false, v -> pickVideo()));
            return col;
        }
        Clip cl = Project.clips.get(idx);
        shownClip = cl;
        if (cl.photo) return buildPhotoPanel(col, cl, idx);
        String info = "Часть " + (idx + 1) + " из " + Project.clips.size() + " · " + Ui.fmtClock(cl.durationUs)
                + " · " + cl.effW() + "×" + cl.effH() + (cl.hasCrop() ? " (кадр обрезан)" : "") + (cl.hasAudio ? "" : " · без звука");
        col.addView(Ui.text(this, info, 13, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 0, 0, 0));

        col.addView(tiles(bigAction(R.drawable.ic_cut, "Разрезать", false, v -> splitClip()),
                bigAction(R.drawable.ic_overlay, "Копия", false, v -> duplicateClip()),
                bigAction(R.drawable.ic_delete, "Удалить часть", true, v -> deleteClipAtPos())), Ui.lp(this, -1, -2, 0, 10, 0, 0));
        col.addView(tiles(bigAction(R.drawable.ic_add, "Добавить", false, v -> pickVideo()),
                bigAction(R.drawable.ic_speed, "Скорость " + spd(cl.speed), false, v -> showSpeedSheet(cl.speed, k -> setSpeed(SPEEDS[k])))), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        col.addView(tiles(bigAction(R.drawable.ic_text, "Слова-паразиты", false, v -> smartFillers()),
                bigAction(R.drawable.ic_cut, "Монтаж по тексту", false, v -> showTranscriptEditor()),
                bigAction(R.drawable.ic_photo, "Стоп-кадр", false, v -> freezeFrame())), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        if (cl.hasAudio) {
            col.addView(projectSlider("Громкость части " + (idx + 1), 0, 100, "%", () -> cl.volPct, v -> {
                cl.volPct = v;
                player.refreshVolume();
            }), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        }
        col.addView(Ui.actionChip(this, R.drawable.ic_list, "Кадр, переходы, вырезать паузы…", false, v -> showVideoMore(cl, idx)), Ui.lp(this, -1, -2, 0, 10, 0, 0));
        hint("hintSplit", "Края выделенной части на таймлайне можно тянуть пальцем — так обрезаются начало и конец.");
        return col;
    }

    /** Инструменты фото: длина, вписывание и движение. Скорости, звука, речи и пауз у фото нет. */
    private View buildPhotoPanel(LinearLayout col, final Clip c, final int idx) {
        col.addView(Ui.text(this, "Фото, часть " + (idx + 1) + " из " + Project.clips.size() + " · " + Ui.fmtHund(c.durationUs) + " · " + c.effW() + "×" + c.effH()
                + (c.hasCrop() ? " (кадр обрезан)" : "") + " · без звука", 13, Ui.TEXT2, false));
        col.addView(tiles(bigAction(R.drawable.ic_cut, "Разрезать", false, v -> splitClip()),
                bigAction(R.drawable.ic_overlay, "Копия", false, v -> duplicateClip()),
                bigAction(R.drawable.ic_delete, "Удалить часть", true, v -> deleteClipAtPos())), Ui.lp(this, -1, -2, 0, 10, 0, 0));
        col.addView(tiles(bigAction(R.drawable.ic_add, "Добавить", false, v -> pickVideo()),
                bigAction(R.drawable.ic_crop, "Обрезать кадр", false, v -> showCrop()),
                bigAction(R.drawable.ic_video, idx == 0 ? "Появление" : "Переход", false, v -> showTransitions(c, idx))), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        // шаг ползунков — десятая доля секунды; одно движение — один шаг отмены
        final List<Cue> cues = new ArrayList<>();   // укоротили и вернули обратно — субтитры на месте
        for (Cue q : c.cues) cues.add(q.copy());
        col.addView(secondsSlider("Длительность", PhotoMotion.MAX_US, () -> c.durationUs, us -> {
            c.cues = new ArrayList<>();
            for (Cue q : cues) c.cues.add(q.copy());
            c.trimTo(c.srcStartUs, us);
            posUs = Math.min(posUs, offsetOf(c) + us - 1000);   // линия остаётся на этом фото
            photoChanged();
        }), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        exportTiles(col, "Вписать", new String[]{"Заполнить кадр", "Фото целиком"}, null, c.photoFill ? 0 : 1, k -> editPhoto(c.photoFill != (k == 0), () -> c.photoFill = k == 0));
        exportTiles(col, "Движение", PhotoMotion.NAMES, null, c.photoMotion, k -> editPhoto(c.photoMotion != k, () -> c.photoMotion = k));
        if (c.photoMotion != PhotoMotion.NONE && c.durationUs > PhotoMotion.MIN_US)
            col.addView(secondsSlider("Длина движения", c.durationUs, () -> Math.min(c.durationUs, PhotoMotion.lengthUs(c)), us -> {
                PhotoMotion.setLength(c, us);
                photoChanged();
            }), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        return col;
    }

    private View secondsSlider(String title, long maxUs, final java.util.function.LongSupplier get, final java.util.function.LongConsumer set) {
        int max = (int) Math.max(6, maxUs / 100_000L);
        return Ui.sliderFmt(this, title, (int) (PhotoMotion.MIN_US / 100_000L), max, (int) Math.round(get.getAsLong() / 1e5),
                v -> String.format(Locale.ROOT, "%.1f с", v / 10f).replace('.', ','), Project::beginGesture, () -> {
                    endSettingsGesture();
                    onClipsChanged();
                }, v -> {
                    long us = Math.min(maxUs, v * 100_000L);
                    if (us == get.getAsLong()) return;
                    Project.gestureStep();
                    set.accept(us);
                    updateUndoUi();
                    scheduleAutosave();
                });
    }

    /** Пока ползунок тянут, панель не пересобирается: обновляем только кадр и таймлайн. */
    private void photoChanged() {
        timeline.invalidate();
        setPos(posUs, true);
        timeLabel.setText(Ui.fmtHund(posUs) + " / " + Ui.fmtClock(total()));
    }

    private void editPhoto(boolean changed, Runnable edit) {
        if (!changed) return;
        Project.push();
        edit.run();
        updateUndoUi();
        photoChanged();
        showPanel("video");
    }

    /** Неподвижный кадр на 2 секунды из места под линией. */
    private void freezeFrame() {
        final Clip c = clipAt(posUs);
        if (c == null || c.photo || busyElsewhere()) return;
        player.pause();
        updatePlayUi();
        final long local = posUs - offsetOf(c), src = FreezeFrame.sourceUs(c, local);
        showProgress("Стоп-кадр");
        final Cancel cn = cancel;
        pool.submit(() -> {
            File f = null;
            try {
                progress("Снимаю кадр", -1f);
                Bitmap b = FrameShot.take(this, c, src, cn);
                f = PhotoStore.saveStill(this, b);
                final Clip still = FreezeFrame.still(Uri.fromFile(f), b.getWidth(), b.getHeight(), c);
                b.recycle();
                still.thumb = PhotoStore.decode(f, 200, new int[2]);
                cn.check();
                final File made = f;
                hideProgress();
                ui.post(() -> {
                    if (isDestroyed() || !Project.clips.contains(c)) {
                        made.delete();
                        return;
                    }
                    Project.push();
                    FreezeFrame.insert(Project.clips, c, local, still);
                    posUs = offsetOf(still) + 1000;
                    onClipsChanged();
                    Toast.makeText(this, "Стоп-кадр добавлен: 2 секунды", Toast.LENGTH_SHORT).show();
                });
            } catch (Throwable t) {
                if (f != null) f.delete();
                fail(t instanceof CancellationException ? t : new Exception("Не удалось снять кадр: " + t.getMessage(), t));
            }
        });
    }

    private void setTransition(int mode) {
        Clip c = clipAt(posUs);
        if (c == null) return;
        Project.push();
        c.trans = mode;
        updateUndoUi();
        updateStageTrans();
        showPanel("video");
    }

    // ------------------------------------------------------------------ Умный монтаж
    private void smartPauses() {
        if (Project.clips.isEmpty()) return;
        final String[] opts = {"Короткие паузы", "Обычные паузы", "Только длинные"};
        final String[] subs = {"от 0,4 секунды", "от 0,7 секунды", "от 1,2 секунды"};
        final long[] mins = {400000L, 700000L, 1200000L};
        Ui.sheet(this, "Какие паузы вырезать?", new int[]{R.drawable.ic_cut, R.drawable.ic_cut, R.drawable.ic_cut}, opts, subs, null, -1, w -> runPauseSearch(mins[w]));
    }

    private void runPauseSearch(final long minUs) {
        if (busyElsewhere()) return;
        player.pause();
        updatePlayUi();
        showProgress("Ищу паузы");
        final Cancel cn = cancel;
        final List<Clip> snap = new ArrayList<>(Project.clips);
        pool.submit(() -> {
            try {
                final List<List<SmartCut.Range>> found = new ArrayList<>();
                for (int i = 0; i < snap.size(); i++) {
                    cn.check();
                    progress("Слушаю звук: часть " + (i + 1) + " из " + snap.size(), i / (float) snap.size());
                    Clip c = snap.get(i);
                    AudioDecoder.ensureClipPcm(this, c, cn);
                    found.add(c.hasAudio && c.pcm != null ? SmartCut.findPauses(c.pcm, c.frames(), minUs, 150000L) : new ArrayList<SmartCut.Range>());
                }
                hideProgress();
                ui.post(() -> confirmCuts(snap, found, "пауз"));
            } catch (Throwable t) {
                fail(t);
            }
        });
    }

    private void smartFillers() {
        if (cueCount() == 0) {
            Toast.makeText(this, "Сначала создайте субтитры: слова-паразиты ищутся по ним", Toast.LENGTH_LONG).show();
            return;
        }
        final java.util.Set<String> all = SmartCut.allFillers();
        final java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        for (Clip c : Project.clips) for (SmartCut.Hit h : SmartCut.findFillers(c.cues, all)) {
            Integer n = counts.get(h.word);
            counts.put(h.word, n == null ? 1 : n + 1);
        }
        if (counts.isEmpty()) {
            Toast.makeText(this, "Слов-паразитов в субтитрах не нашла", Toast.LENGTH_LONG).show();
            return;
        }
        // сначала явные паразиты (включены), потом слова, которые часто нужны по смыслу (выключены)
        List<String> order = new ArrayList<>(counts.keySet());
        java.util.Collections.sort(order, (x, y) -> {
            boolean wx = SmartCut.isWeak(x), wy = SmartCut.isWeak(y);
            if (wx != wy) return wx ? 1 : -1;
            return counts.get(y) - counts.get(x);
        });
        final String[] words = order.toArray(new String[0]);
        final String[] labels = new String[words.length];
        final boolean[] on = new boolean[words.length];
        boolean anyWeak = false;
        for (int i = 0; i < words.length; i++) {
            boolean weak = SmartCut.isWeak(words[i]);
            anyWeak |= weak;
            labels[i] = (words[i].equals(SmartCut.HESITATION) ? words[i] : "«" + words[i] + "»") + " — " + counts.get(words[i]) + " раз" + (weak ? " (часто по смыслу)" : "");
            on[i] = !weak;
        }
        Ui.dialog(this).setTitle(anyWeak ? "Какие слова убрать? Помеченные «по смыслу» проверьте сами" : "Какие слова убрать?")
                .setMultiChoiceItems(labels, on, (d, i, c) -> on[i] = c)
                .setPositiveButton("Дальше", (d, w) -> {
                    java.util.Set<String> en = new java.util.HashSet<>();
                    for (int i = 0; i < words.length; i++) if (on[i]) en.add(words[i]);
                    if (!en.isEmpty()) prepareFillerCuts(en);
                }).setNegativeButton("Отмена", null).show();
    }

    private void prepareFillerCuts(java.util.Set<String> en) {
        final List<Clip> snap = new ArrayList<>(Project.clips);
        final List<List<SmartCut.Range>> found = new ArrayList<>();
        for (Clip c : snap) {
            List<SmartCut.Range> rs = new ArrayList<>();
            for (SmartCut.Hit h : SmartCut.findFillers(c.cues, en)) {
                long a = h.startUs + 30000L, b = h.endUs - 30000L;
                if (b - a >= 120000L) rs.add(new SmartCut.Range(a, b));
            }
            found.add(rs);
        }
        pendingFillers = en;
        confirmCuts(snap, found, "слов");
    }

    private java.util.Set<String> pendingFillers;
    private Runnable pendingTextEdit;
    private View clearRef;

    /** Монтаж по тексту: слова субтитров плиткой, выделенные вырезаются из видео вместе со звуком. */
    private void showTranscriptEditor() {
        if (cueCount() == 0) {
            Toast.makeText(this, "Сначала создайте субтитры: монтаж идёт по их тексту", Toast.LENGTH_LONG).show();
            return;
        }
        player.pause();
        updatePlayUi();
        final List<Clip> snap = new ArrayList<>(Project.clips);
        final boolean[][][] sel = new boolean[snap.size()][][];
        final TextView[][][] views = new TextView[snap.size()][][];
        final android.app.Dialog d = Ui.fullDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 12));
        LinearLayout hd = new LinearLayout(this);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.addView(Ui.iconButton(this, R.drawable.ic_back, Ui.TEXT, v -> d.dismiss()));
        hd.addView(Ui.text(this, "Монтаж по тексту", 18, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(hd);
        root.addView(Ui.text(this, "Нажмите на слова, которые нужно убрать из видео. Удерживайте слово — выделится всё от прошлого нажатого до него.", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 4, 2, 4, 8));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        final TextView cutBtn = Ui.primaryButton(this, "Выделите слова", null);
        final int[] anchor = {-1, -1, -1};
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            int n = 0;
            long len = 0;
            for (int ci = 0; ci < snap.size(); ci++) {
                n += TranscriptCut.count(sel[ci]);
                for (SmartCut.Range r : TranscriptCut.ranges(snap.get(ci).cues, sel[ci])) len += r.b - r.a;
                for (int i = 0; i < views[ci].length; i++) for (int k = 0; k < views[ci][i].length; k++) {
                    TextView tv = views[ci][i][k];
                    boolean on = sel[ci][i][k];
                    tv.setBackground(on ? Ui.round(this, (Ui.ACCENT & 0x00FFFFFF) | 0x55000000, 8) : null);
                    tv.setTextColor(on ? Ui.TEXT2 : Ui.TEXT);
                    tv.setPaintFlags(on ? tv.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG : tv.getPaintFlags() & ~android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
                }
            }
            cutBtn.setText(n == 0 ? "Выделите слова" : "Вырезать: " + n + " сл. · " + String.format(Locale.ROOT, "%.1f", len / 1e6) + " с");
            cutBtn.setEnabled(n > 0);
            if (clearRef != null) clearRef.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
            cutBtn.setAlpha(n > 0 ? 1f : 0.5f);
        };
        long off = 0;
        for (int ci = 0; ci < snap.size(); ci++) {
            Clip c = snap.get(ci);
            sel[ci] = new boolean[c.cues.size()][];
            views[ci] = new TextView[c.cues.size()][];
            if (snap.size() > 1) body.addView(section("Часть " + (ci + 1)));
            for (int i = 0; i < c.cues.size(); i++) {
                Cue q = c.cues.get(i);
                String[] w = Cue.words(q.text);
                sel[ci][i] = new boolean[w.length];
                views[ci][i] = new TextView[w.length];
                body.addView(Ui.text(this, Ui.fmtClock(off + q.startUs), 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 4, 8, 0, 2));
                FlowLayout fl = new FlowLayout(this, Ui.dp(this, 2), Ui.dp(this, 2));
                for (int k = 0; k < w.length; k++) {
                    final int fci = ci, fi = i, fk = k;
                    TextView tv = Ui.text(this, w[k], 16, Ui.TEXT, false);
                    tv.setPadding(Ui.dp(this, 5), Ui.dp(this, 4), Ui.dp(this, 5), Ui.dp(this, 4));
                    tv.setOnClickListener(v -> {
                        sel[fci][fi][fk] = !sel[fci][fi][fk];
                        anchor[0] = fci; anchor[1] = fi; anchor[2] = fk;
                        refresh[0].run();
                    });
                    tv.setOnLongClickListener(v -> {
                        if (anchor[0] == fci) {   // диапазон внутри одной части: от прошлого нажатого до этого
                            int a1 = anchor[1], a2 = anchor[2], b1 = fi, b2 = fk;
                            if (a1 > b1 || (a1 == b1 && a2 > b2)) { int t = a1; a1 = b1; b1 = t; t = a2; a2 = b2; b2 = t; }
                            for (int ii = a1; ii <= b1; ii++)
                                for (int kk = ii == a1 ? a2 : 0; kk <= (ii == b1 ? b2 : sel[fci][ii].length - 1); kk++) sel[fci][ii][kk] = true;
                        } else {
                            sel[fci][fi][fk] = true;
                        }
                        anchor[0] = fci; anchor[1] = fi; anchor[2] = fk;
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                        refresh[0].run();
                        return true;
                    });
                    views[ci][i][k] = tv;
                    fl.addView(tv);
                }
                body.addView(fl, new LinearLayout.LayoutParams(-1, -2));
            }
            off += c.durationUs;
        }
        final ImageView clearBtn = Ui.iconButton(this, R.drawable.ic_close, Ui.TEXT, v -> {
            for (boolean[][] a : sel) for (boolean[] r : a) java.util.Arrays.fill(r, false);
            refresh[0].run();
        });
        clearBtn.setBackground(Ui.ripple(this, Ui.SURFACE2, 26));
        clearBtn.setContentDescription("Снять выделение");
        bar.addView(clearBtn, Ui.lp(this, Ui.dp(this, 52), Ui.dp(this, 52), 0, 0, 10, 0));
        bar.addView(cutBtn, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f));
        clearRef = clearBtn;
        cutBtn.setOnClickListener(v -> {
            final List<List<SmartCut.Range>> found = new ArrayList<>();
            for (int ci = 0; ci < snap.size(); ci++) found.add(TranscriptCut.ranges(snap.get(ci).cues, sel[ci]));
            pendingTextEdit = () -> {
                for (int ci = 0; ci < snap.size(); ci++) TranscriptCut.removeWords(snap.get(ci).cues, sel[ci]);
            };
            d.dismiss();
            confirmCuts(snap, found, "слов");
        });
        root.addView(bar, Ui.lp(this, -1, -2, 0, 8, 0, 0));
        refresh[0].run();
        d.setContentView(root);
        d.show();
    }

    private void confirmCuts(final List<Clip> snap, final List<List<SmartCut.Range>> found, final String what) {
        long total = 0;
        int n = 0;
        final List<List<SmartCut.Range>> norm = new ArrayList<>();
        for (List<SmartCut.Range> rs : found) {
            List<SmartCut.Range> r = SmartCut.normalize(rs, 150000L);
            norm.add(r);
            n += r.size();
            for (SmartCut.Range x : r) total += x.b - x.a;
        }
        if (n == 0) {
            pendingFillers = null;
            pendingTextEdit = null;
            Toast.makeText(this, "Ничего подходящего не нашла", Toast.LENGTH_LONG).show();
            return;
        }
        long all = Project.total();
        Ui.dialog(this).setTitle("Вырезать " + n + " " + (what.equals("пауз") ? "пауз" : "кусков") + "?")
                .setMessage("Уйдёт " + String.format(Locale.ROOT, "%.1f", total / 1e6) + " с из " + Ui.fmtClock(all)
                        + " (" + Math.round(total * 100f / Math.max(1, all)) + "%). Звук и субтитры сдвинутся сами; музыку, голос и стикеры я тоже подтяну.")
                .setPositiveButton("Вырезать", (d, w) -> applyCuts(snap, norm))
                .setNegativeButton("Не надо", (d, w) -> { pendingFillers = null; pendingTextEdit = null; }).show();
    }

    /** Вырезает диапазоны (время внутри каждой части) и подтягивает дорожки и стикеры. */
    private void applyCuts(List<Clip> snap, List<List<SmartCut.Range>> cuts) {
        player.pause();
        Project.push();
        if (pendingTextEdit != null) {   // монтаж по тексту: слова убираются из субтитров в том же шаге отмены
            pendingTextEdit.run();
            pendingTextEdit = null;
        }
        // слова-паразиты убираем из текста до резки
        if (pendingFillers != null) {
            for (Clip c : snap) SmartCut.removeFillers(c.cues, pendingFillers);
            pendingFillers = null;
        }
        long removed = 0;
        int pieces = 0;
        for (int ci = snap.size() - 1; ci >= 0; ci--) {
            Clip c = snap.get(ci);
            List<SmartCut.Range> rs = cuts.get(ci);
            if (rs.isEmpty()) continue;
            long clipOff = offsetOf(c);
            SmartCut.prepareCues(c.cues, rs);
            for (int ri = rs.size() - 1; ri >= 0; ri--) {
                long a = Math.max(0, rs.get(ri).a), b = Math.min(c.durationUs, rs.get(ri).b);
                if (b - a < 100000L) continue;
                long len = b - a;
                if (b < c.durationUs - 40000L) {
                    Clip tail = c.splitAt(b);
                    Project.clips.add(Project.clips.indexOf(c) + 1, tail);
                } else {
                    b = c.durationUs;
                    len = b - a;
                }
                if (a > 40000L) {
                    c.splitAt(a);   // вторая половина (вырезанная) никуда не добавляется
                } else {
                    Project.clips.remove(c);
                    rippleAfter(clipOff + a, len);
                    removed += len;
                    pieces++;
                    break;
                }
                rippleAfter(clipOff + a, len);
                removed += len;
                pieces++;
            }
        }
        posUs = Math.min(posUs, Math.max(0, total() - 1));
        onClipsChanged();
        Toast.makeText(this, "Вырезано кусков: " + pieces + ", короче на " + String.format(Locale.ROOT, "%.1f", removed / 1e6) + " с", Toast.LENGTH_LONG).show();
    }

    /** После выреза [g, g+len) всё, что позже, подтягивается к началу. */
    private void rippleAfter(long g, long len) {
        for (AudioItem a : Project.audios) a.startUs = shiftT(a.startUs, g, len);
        for (int i = Project.stickers.size() - 1; i >= 0; i--) {
            Sticker s = Project.stickers.get(i);
            s.startUs = shiftT(s.startUs, g, len);
            s.endUs = shiftT(s.endUs, g, len);
            if (s.endUs - s.startUs < 100000L) Project.stickers.remove(i);
        }
    }

    private static long shiftT(long t, long g, long len) {
        if (t >= g + len) return t - len;
        if (t > g) return g;
        return t;
    }

    /** Подсказка показывается один раз. */
    private void hint(String key, String text) {
        if (!app.hints) return;
        android.content.SharedPreferences sp = getSharedPreferences("hints", MODE_PRIVATE);
        if (sp.getBoolean(key, false)) return;
        sp.edit().putBoolean(key, true).apply();
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private ImageView redoBtn;

    private void updateUndoUi() {
        if (undoBtn == null) return;
        undoBtn.setAlpha(Project.canUndo() ? 1f : 0.3f);
        undoBtn.setEnabled(Project.canUndo());
        if (redoBtn != null) {
            redoBtn.setAlpha(Project.canRedo() ? 1f : 0.3f);
            redoBtn.setEnabled(Project.canRedo());
        }
    }

    private void undo() {
        player.pause();
        if (!Project.pop()) return;
        afterHistory();
        Toast.makeText(this, "Отменено", Toast.LENGTH_SHORT).show();
    }

    private void redo() {
        player.pause();
        if (!Project.redo()) return;
        afterHistory();
        Toast.makeText(this, "Повторено", Toast.LENGTH_SHORT).show();
    }

    private void afterHistory() {
        onClipsChanged();   // здесь же player.setVolumes
        player.refreshDucking();
        styleChanged();   // стиль мог вернуться: сохраняем его и перерисовываем субтитр
        syncActive(true);
        updateUndoUi();
        // открытая панель показывает значения из проекта — собираем её заново (вкладку «Видео» обновил onClipsChanged)
        if ("text".equals(panel) || "overlay".equals(panel) || "sound".equals(panel)) showPanel(panel);
        else if ("style".equals(panel)) renderStyleTab();
    }

    private void endSettingsGesture() {
        Project.endGesture();
        updateUndoUi();
    }

    /** Ползунок настройки проекта: одно движение — один шаг отмены, без изменения шага нет. */
    private View projectSlider(String title, int min, int max, String suffix, java.util.function.IntSupplier get, Ui.IntCb set) {
        return Ui.slider(this, title, min, max, get.getAsInt(), suffix, Project::beginGesture, this::endSettingsGesture, v -> {
            if (v == get.getAsInt()) return;
            Project.gestureStep();
            set.on(v);
            updateUndoUi();
            scheduleAutosave();
        });
    }

    private void setSpeed(float v) {
        Clip c = clipAt(posUs);
        if (c == null || c.photo || Math.abs(c.speed - v) < 0.01f) return;
        player.pause();
        Project.push();
        long local = posUs - offsetOf(c);
        double k = c.speed / (double) v;
        c.changeSpeed(v);
        posUs = offsetOf(c) + Math.min(c.durationUs - 1, Math.round(local * k));
        onClipsChanged();
        showPanel("video");
        Toast.makeText(this, v < 1 ? "Замедление " + v + "×" : v > 1 ? "Ускорение " + v + "×" : "Обычная скорость", Toast.LENGTH_SHORT).show();
    }

    private void splitClip() {
        Clip c = clipAt(posUs);
        if (c == null) return;
        long local = posUs - offsetOf(c);
        if (local < 300000 || c.durationUs - local < 300000) {
            Toast.makeText(this, "Поставьте линию внутрь части — не у самого края", Toast.LENGTH_SHORT).show();
            return;
        }
        player.pause();
        Project.push();
        Clip tail = c.splitAt(local);
        Project.clips.add(Project.clips.indexOf(c) + 1, tail);
        onClipsChanged();
        Toast.makeText(this, "Разрезано на две части", Toast.LENGTH_SHORT).show();
    }

    /** Копия части под линией сразу после неё. */
    private void duplicateClip() {
        Clip c = clipAt(posUs);
        if (c == null) return;
        player.pause();
        Project.push();
        Clip n = c.duplicate();
        Project.clips.add(Project.clips.indexOf(c) + 1, n);
        posUs = offsetOf(n) + 1000;
        onClipsChanged();
        Toast.makeText(this, "Копия добавлена следом", Toast.LENGTH_SHORT).show();
    }

    /** Режет дорожку под линией на две. У повторяемой режется только первый проход, повтор выключается. */
    private void splitTrack(AudioItem a) {
        long local = posUs - a.startUs;
        if (local < TrackTrim.MIN_US || local > a.durUs - TrackTrim.MIN_US) {
            Toast.makeText(this, "Поставьте линию внутри дорожки, не у самого края", Toast.LENGTH_SHORT).show();
            return;
        }
        player.pause();
        Project.push();
        AudioItem tail = TrackTrim.split(a, local);
        Project.audios.add(Project.audios.indexOf(a) + 1, tail);
        selAudio = tail;
        onClipsChanged();
        showPanel("sound");
    }

    private void duplicateTrack(AudioItem a) {
        player.pause();
        Project.push();
        AudioItem n = Duplicates.track(a, total());
        Project.audios.add(n);
        selAudio = n;
        onClipsChanged();
        showPanel("sound");
    }

    private void duplicateOverlay(AudioItem a) {
        Sticker st = overlaySticker(a);
        if (st == null) return;
        player.pause();
        Project.push();
        AudioItem n = Duplicates.window(a, total());
        Sticker ns = Duplicates.windowSticker(st, n);
        Project.audios.add(n);
        Project.stickers.add(ns);
        selAudio = n;
        selSticker = ns;
        onClipsChanged();
        showPanel("overlay");
    }

    private void duplicateSticker(Sticker st) {
        Project.push();
        Sticker n = Duplicates.sticker(st);
        Project.stickers.add(n);
        selSticker = n;
        timeline.setSelection(null, n);
        afterStickerEdit();
        scheduleAutosave();
    }

    private void deleteClipAtPos() {
        int i = clipIndexAtPos();
        if (i < 0) return;
        Clip c = Project.clips.get(i);
        long off = offsetOf(c);
        player.pause();
        Project.push();
        Project.clips.remove(i);
        posUs = Math.min(off, Math.max(0, total() - 1));
        onClipsChanged();
    }

    private void moveClip(int d) {
        int i = clipIndexAtPos(), j = i + d;
        if (i < 0 || j < 0 || j >= Project.clips.size()) return;
        player.pause();
        Project.push();
        Clip t = Project.clips.get(i);
        Project.clips.set(i, Project.clips.get(j));
        Project.clips.set(j, t);
        posUs = offsetOf(t) + Math.min(t.durationUs - 1, Math.max(0, 1000));
        onClipsChanged();
    }

    // ----------------------------------------------------------------- Кадр
    private void showCrop() {
        final Clip c = clipAt(posUs);
        if (c == null) return;
        player.pause();
        updatePlayUi();
        final long srcTime = c.srcStartUs + Math.max(0, Math.min(c.durationUs - 1, posUs - offsetOf(c)));
        final Dialog dlg = Ui.fullDialog(this);
        Ui.hookReopen(dlg);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        top.addView(Ui.iconButton(this, R.drawable.ic_close, Ui.TEXT, v -> dlg.dismiss()));
        top.addView(Ui.text(this, "Кадр", 18, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        final CropView cv = new CropView(this);
        cv.setFrameAspect(c.dispW() / (float) c.dispH());
        cv.setCrop(c.cropL, c.cropT, c.cropR, c.cropB);
        if (c.thumb != null) cv.setFrame(c.thumb);
        root.addView(cv, new LinearLayout.LayoutParams(-1, 0, 1));
        pool.submit(() -> {   // кадр побольше для точной обрезки
            Bitmap got = null;
            if (c.photo) try { got = PhotoStore.decode(PhotoStore.file(c.uri), 1280, new int[2]); } catch (Exception ignored) { }
            else got = FrameGrab.one(this, c.uri, srcTime, 1280);
            final Bitmap bm = got;
            if (bm != null) ui.post(() -> cv.setFrame(bm));
        });
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 14));
        bottom.addView(Ui.text(this, "Тяните углы и стороны рамки, двигайте её целиком. Пропорции можно зафиксировать:", 12, Ui.TEXT2, false));
        LinearLayout pr = new LinearLayout(this);
        String[] names = {"Свободно", "Как есть", "9:16", "1:1", "4:5", "16:9", "Сброс"};
        final float[] vals = {0f, c.dispW() / (float) c.dispH(), 9f / 16f, 1f, 4f / 5f, 16f / 9f, -1f};
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            pr.addView(Ui.chip(this, names[i], false, v -> {
                if (vals[k] < 0) cv.reset();
                else if (vals[k] == 0f) cv.setLock(0f);
                else cv.setLock(vals[k]);
            }), Ui.lp(this, -2, -2, 0, 0, 6, 0));
        }
        bottom.addView(Ui.hscroll(this, pr), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        int same = 0;
        for (Clip o : Project.clips) if (o != c && o.uri.equals(c.uri)) same++;
        final boolean[] all = {same > 0};
        final TextView allChip = Ui.chip(this, c.photo ? "Для всех частей этого фото" : "Для всех частей этого видео", all[0], null);
        allChip.setOnClickListener(v -> {
            all[0] = !all[0];
            allChip.setBackground(Ui.round(this, all[0] ? Ui.ACCENT : Ui.SURFACE2, 18));
            allChip.setTextColor(all[0] ? Ui.ON_ACCENT : Ui.TEXT);
        });
        if (same > 0) bottom.addView(allChip, Ui.lp(this, -2, -2, 0, 8, 0, 0));
        TextView ok = Ui.primaryButton(this, "Готово", v -> {
            float[] q = cv.getCrop();
            Project.push();
            for (Clip o : Project.clips) {
                if (o == c || (all[0] && o.uri.equals(c.uri))) o.setCrop(q[0], q[1], q[2], q[3]);
            }
            dlg.dismiss();
            onClipsChanged();
        });
        bottom.addView(ok, Ui.lp(this, -1, Ui.dp(this, 46), 0, 12, 0, 0));
        root.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(root);
        dlg.show();
    }

    // ------------------------------------------------------------------ Звук
    private View buildSoundPanel() {
        if (selAudio != null && selAudio.video) selAudio = null;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        if (recorder != null) {
            col.addView(Ui.text(this, recPaused ? "Запись на паузе" : "Идёт запись голоса…", 13, recPaused ? Ui.TEXT2 : Ui.ACCENT, true), Ui.lp(this, -2, -2, 0, 4, 0, 2));
            recTimeView = Ui.text(this, Ui.fmtPrecise(recElapsedMs() * 1000L), 30, Ui.TEXT, true);
            recTimeView.setTypeface(Ui.brandFont());
            col.addView(recTimeView, Ui.lp(this, -2, -2, 0, 0, 0, 6));
            LinearLayout r = new LinearLayout(this);
            r.addView(Ui.actionChip(this, recPaused ? R.drawable.ic_record : R.drawable.ic_pause, recPaused ? "Продолжить" : "Пауза", false, v -> {
                if (recPaused) resumeRecording(); else pauseRecording();
                showPanel("sound");
            }));
            r.addView(Ui.actionChip(this, R.drawable.ic_stop, "Готово", false, v -> {
                stopRecording();
                showPanel("sound");
            }), Ui.lp(this, -2, -2, 8, 0, 0, 0));
            r.addView(Ui.actionChip(this, R.drawable.ic_close, "Отмена", true, v -> {
                abortRecording();
                showPanel("sound");
            }), Ui.lp(this, -2, -2, 8, 0, 0, 0));
            col.addView(r);
            col.addView(Ui.text(this, "Видео идёт без звука, чтобы микрофон его не записал. Запись начнётся с места, где стояла линия.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 8, 0, 0));
            ui.removeCallbacks(recTick);
            ui.post(recTick);
            return col;
        }
        col.addView(section("Добавить"));
        col.addView(tiles(bigAction(R.drawable.ic_music, "Музыка из файла", false, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*");
            startActivityForResult(i, REQ_MUSIC);
        }), bigAction(R.drawable.ic_mic, "Записать голос", false, v -> startRecordingFlow())));
        col.addView(section("Звук самого видео"));
        col.addView(projectSlider("Громкость", 0, 200, "%", () -> Project.origVolPct, v -> {
            Project.origVolPct = v;
            player.setVolumes(Project.origVolPct);
        }));
        buildVolumeKeys(col, Project.videoSound, "Точки громкости звука видео");
        // приглушение музыки под речь: пресеты, дальше — тонкая настройка
        exportTiles(col, "Музыка под речью", Ducking.PRESET_NAMES, new String[]{"как есть", "−3 дБ", "−7 дБ", "−13 дБ"}, Project.duckPreset, k -> {
            int pct = Ducking.PRESET_LEVEL[k];
            int at = k > 0 ? Ducking.PRESET_ATTACK_MS[k] : Project.duckAttackMs, rl = k > 0 ? Ducking.PRESET_RELEASE_MS[k] : Project.duckReleaseMs;
            if (k == Project.duckPreset && pct == Project.duckPct && at == Project.duckAttackMs && rl == Project.duckReleaseMs) return;
            Project.push();
            Project.duckPreset = k;
            Project.duckPct = pct;
            Project.duckAttackMs = at;
            Project.duckReleaseMs = rl;
            updateUndoUi();
            player.refreshDucking();
            scheduleAutosave();
            showPanel("sound");
        });
        if (Project.duckPreset > 0) {
            col.addView(Ui.text(this, "Речь берётся из субтитров видео и дорожек голоса. Работает и в предпросмотре, и в готовом видео.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 6, 0, 0));
            col.addView(projectSlider("Уровень музыки под речью", 5, 95, "%", () -> Project.duckPct, v -> {
                Project.duckPct = v;
                player.refreshDucking();
            }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
            col.addView(projectSlider("Опускание перед речью", 50, 1000, " мс", () -> Project.duckAttackMs, v -> {
                Project.duckAttackMs = v;
                player.refreshDucking();
            }), Ui.lp(this, -1, -2, 0, 2, 0, 0));
            col.addView(projectSlider("Возврат после речи", 100, 2000, " мс", () -> Project.duckReleaseMs, v -> {
                Project.duckReleaseMs = v;
                player.refreshDucking();
            }), Ui.lp(this, -1, -2, 0, 2, 0, 0));
        }
        col.addView(fxButton("Обработка звука видео", Project.clips.isEmpty() ? 0 : Project.clips.get(0).fx, v -> {
            Project.push();
            for (Clip c : Project.clips) c.fx = v;
            updateUndoUi();
            showPanel("sound");
        }), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        if (Project.audios.isEmpty()) {
            col.addView(Ui.text(this, "Добавленные дорожки появятся на таймлайне под видео. Чтобы подвинуть дорожку, нажмите на неё, подержите и тяните.", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 10, 0, 0));
            return col;
        }
        col.addView(section("Дорожки"));
        for (final AudioItem x : Project.audios) {
            if (x.video) continue;
            col.addView(trackCard(x), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        }
        final AudioItem a = selAudio;
        if (a == null) {
            col.addView(Ui.text(this, "Выберите дорожку, чтобы настроить её.", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 8, 0, 0));
            return col;
        }
        col.addView(section("Выбрана: " + shortName(a.name)));
        col.addView(Ui.slider(this, "Громкость дорожки", 0, 200, a.volPct, "%", v -> {
            a.volPct = v;
            player.setVolumes(Project.origVolPct);
        }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        final long[] FADES = {0, 500_000, 1_000_000, 2_000_000, 3_000_000};
        final String[] FN = {"Нет", "0,5 с", "1 с", "2 с", "3 с"};
        exportTiles(col, "Плавное появление", FN, null, fadeIdx(FADES, a.fadeInUs), k -> {
            Project.push();
            a.fadeInUs = FADES[k];
            updateUndoUi();
            timeline.invalidate();
            showPanel("sound");
        });
        exportTiles(col, "Плавное затухание", FN, null, fadeIdx(FADES, a.fadeOutUs), k -> {
            Project.push();
            a.fadeOutUs = FADES[k];
            updateUndoUi();
            timeline.invalidate();
            showPanel("sound");
        });
        buildVolumeKeys(col, a);
        col.addView(fxButton("Обработка звука дорожки", a.fx, v -> {
            Project.push();
            a.fx = v;
            updateUndoUi();
            showPanel("sound");
        }), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        col.addView(Ui.switchRow(this, "Выключать звук видео", "Пока играет эта дорожка", a.muteVideo, on -> {
            Project.push();
            a.muteVideo = on;
            updateUndoUi();
            timeline.invalidate();
            showPanel("sound");
        }), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        col.addView(Ui.switchRow(this, "Повторять до конца видео", "После окончания дорожки", a.loop, on -> {
            Project.push();
            a.loop = on;
            updateUndoUi();
            timeline.refreshLanes();
            showPanel("sound");
        }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        col.addView(Ui.text(this, a.loop ? "Дорожка зацикливается до конца видео."
                : (a.muteVideo ? "Пока дорожка играет, звук видео выключен; когда она закончится, звук видео включится."
                : "Дорожка играет поверх звука видео и один раз."), 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 4, 0, 0));
        col.addView(tiles(bigAction(R.drawable.ic_cut, "Разрезать", false, v -> splitTrack(a)), bigAction(R.drawable.ic_back, "Начать с линии", false, v -> {
            Project.push();
            a.startUs = Math.min(posUs, Math.max(0, total() - 200000));
            updateUndoUi();
            timeline.invalidate();
            showPanel("sound");
        }), bigAction(R.drawable.ic_overlay, "Копия", false, v -> duplicateTrack(a)), bigAction(R.drawable.ic_delete, "Удалить", true, v -> {
            Project.push();
            Project.audios.remove(a);
            selAudio = null;
            onClipsChanged();
            showPanel("sound");
        })), Ui.lp(this, -1, -2, 0, 10, 0, 0));

        col.addView(section("Субтитры дорожки"));
        View recBtn = bigAction(R.drawable.ic_mic, a.cues.isEmpty() ? "Создать по речи" : "Создать заново", false, v -> recognizeAudio(a));
        if (a.cues.isEmpty()) col.addView(recBtn);
        else col.addView(tiles(recBtn, bigAction(R.drawable.ic_close, "Убрать", true, v -> {
            Project.push();
            a.cues.clear();
            updateUndoUi();
            timeline.invalidate();
            syncActive(true);
            showPanel("sound");
        })));
        if (!a.cues.isEmpty()) {
            col.addView(Ui.text(this, "Там, где звучит эта дорожка, показывать субтитры:", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 8, 0, 4));
            col.addView(Ui.segmented(this, new String[]{"Дорожки", "Видео"}, a.subs ? 0 : 1, k -> setSubSource(a, k == 0)));
            col.addView(Ui.text(this, a.subs ? "Субтитры видео в этих местах скрыты. Править текст — вкладка «Субтитры»."
                    : "Субтитры дорожки сохранены, но сейчас показываются субтитры видео.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 4, 0, 0));
        }
        return col;
    }

    /** Ряд кнопок обработки звука; обработка применяется при сохранении видео, в предпросмотре её не слышно. */
    private View fxRow(int cur, Ui.IntCb cb) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout r = new LinearLayout(this);
        for (int i = 0; i < AudioFx.NAMES.length; i++) {
            final int k = i;
            r.addView(Ui.chip(this, AudioFx.NAMES[i], cur == i, v -> cb.on(k)), Ui.lp(this, -2, -2, 0, 0, 6, 0));
        }
        box.addView(Ui.hscroll(this, r));
        box.addView(Ui.text(this, cur == 1 ? "Убирает гул и шум между словами, выравнивает громкость. Слышно только в готовом видео."
                : cur == 0 ? "Применяется при сохранении видео, в предпросмотре не слышно." : "Применится при сохранении видео.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 4, 0, 0));
        return box;
    }

    private void setSubSource(AudioItem a, boolean own) {
        if (a.subs == own) return;
        Project.push();
        a.subs = own;
        updateUndoUi();
        timeline.invalidate();
        syncActive(true);
        showPanel("sound");
    }

    private void recognizeAudio(final AudioItem a) {
        if (offerModel(() -> doRecognizeAudio(a))) return;
        doRecognizeAudio(a);
    }

    private void doRecognizeAudio(final AudioItem a) {
        if (busyElsewhere()) return;
        player.pause();
        updatePlayUi();
        showProgress("Субтитры к дорожке");
        final Cancel cn = cancel;
        final int maxChars = app.maxChars;
        pool.submit(() -> {
            try {
                progress("извлекаю звук…", 0f);
                AudioDecoder.ensureAudioPcm(this, a, cn);
                long pt = PerfMon.begin("Распознавание дорожки");
                final List<Cue> cues = SpeechEngine.transcribe(this, a.pcm, cn, maxChars, this::progress);
                PerfMon.end(pt, "Распознавание дорожки: " + cues.size() + " субтитров" + PerfMon.speed(a.durUs, pt));
                hideProgress();
                ui.post(() -> {
                    Project.push();
                    a.cues = cues;
                    a.subs = !cues.isEmpty();
                    updateUndoUi();
                    timeline.invalidate();
                    if (!cues.isEmpty()) setPos(a.startUs + cues.get(0).startUs + 1000, false);
                    syncActive(true);
                    Toast.makeText(this, cues.isEmpty() ? "Речь не найдена" : "Готово: строк " + cues.size() + ". Они показываются вместо субтитров видео там, где звучит дорожка.", Toast.LENGTH_LONG).show();
                    showPanel("sound");
                });
            } catch (Throwable t) {
                fail(t);
            }
        });
    }

    private String shortName(String n) {
        if (n == null) return "";
        return n.length() > 18 ? n.substring(0, 17) + "…" : n;
    }

    private void addAudio(Uri u, String name, boolean voice) {
        long dur = 0;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(this, u);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null) dur = Long.parseLong(d) * 1000L;
        } catch (Throwable ignored) {
        } finally {
            try { r.release(); } catch (Throwable ignored) { }
        }
        if (dur <= 0) {
            Toast.makeText(this, "Не удалось прочитать звук", Toast.LENGTH_LONG).show();
            return;
        }
        AudioItem a = new AudioItem();
        a.uri = u;
        a.name = name;
        a.voice = voice;
        a.durUs = dur;
        a.srcDurUs = dur;
        a.startUs = voice ? recStartPos : (Project.clips.isEmpty() ? 0 : Math.min(posUs, Math.max(0, total() - 200000)));
        a.volPct = voice ? 100 : 60;
        a.loop = !voice;      // музыку по умолчанию повторяем, голос — нет
        Project.push();
        Project.audios.add(a);
        selAudio = a;
        selSticker = null;
        onClipsChanged();
        if ("sound".equals(panel)) showPanel("sound");
        if (voice) hint("hintVoiceSubs", "Для записи можно создать субтитры: «Субтитры дорожки» → «Создать по речи».");
    }

    // ---- запись голоса
    private final Runnable recTick = new Runnable() {
        @Override public void run() {
            if (recorder == null || !"sound".equals(panel)) return;
            if (recTimeView != null) recTimeView.setText(Ui.fmtPrecise(recElapsedMs() * 1000L));
            ui.postDelayed(this, 100);
        }
    };

    private long recElapsedMs() {
        return recAccumMs + (recorder != null && !recPaused ? android.os.SystemClock.elapsedRealtime() - recSegStart : 0);
    }

    private void startRecordingFlow() {
        if (Project.clips.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_PERM);
            return;
        }
        beginRecording();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_PERM) {
            if (res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) beginRecording();
            else Toast.makeText(this, "Без доступа к микрофону голос записать нельзя", Toast.LENGTH_LONG).show();
        }
    }

    private void beginRecording() {
        try {
            File dir = new File(getFilesDir(), "recordings");
            dir.mkdirs();
            recFile = new File(dir, "voice_" + System.currentTimeMillis() + ".m4a");
            android.media.MediaRecorder r = new android.media.MediaRecorder();
            r.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
            r.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
            r.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
            r.setAudioSamplingRate(44100);
            r.setAudioEncodingBitRate(128000);
            r.setAudioChannels(1);
            r.setOutputFile(recFile.getPath());
            r.prepare();
            r.start();
            recorder = r;
            recPaused = false;
            recAccumMs = 0;
            recSegStart = android.os.SystemClock.elapsedRealtime();
            recStartPos = posUs;
            player.pause();
            player.setForceMute(true);
            player.play();
            ui.removeCallbacks(tick);
            ui.post(tick);
            updatePlayUi();
            showPanel("sound");
        } catch (Throwable t) {
            recorder = null;
            Toast.makeText(this, "Не удалось начать запись: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void pauseRecording() {
        if (recorder == null || recPaused) return;
        try {
            recorder.pause();
            recAccumMs += android.os.SystemClock.elapsedRealtime() - recSegStart;
            recPaused = true;
            player.pause();
            updatePlayUi();
        } catch (Throwable ignored) {
        }
    }

    private void resumeRecording() {
        if (recorder == null || !recPaused) return;
        try {
            recorder.resume();
            recSegStart = android.os.SystemClock.elapsedRealtime();
            recPaused = false;
            player.play();
            ui.removeCallbacks(tick);
            ui.post(tick);
            updatePlayUi();
        } catch (Throwable t) {
            Toast.makeText(this, "Не удалось продолжить запись", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopRecording() {
        if (recorder == null) return;
        long elapsed = recElapsedMs();
        File f = recFile;
        try {
            recorder.stop();
        } catch (Throwable t) {
            elapsed = 0;
        }
        try { recorder.release(); } catch (Throwable ignored) { }
        recorder = null;
        recPaused = false;
        player.pause();
        player.setForceMute(false);
        updatePlayUi();
        if (f != null && f.exists() && elapsed > 300) {
            addAudio(Uri.fromFile(f), "Голос " + (++recCounter), true);
        } else {
            Toast.makeText(this, "Запись слишком короткая", Toast.LENGTH_SHORT).show();
            if (f != null) f.delete();
        }
    }

    private void abortRecording() {
        if (recorder == null) return;
        try { recorder.stop(); } catch (Throwable ignored) { }
        try { recorder.release(); } catch (Throwable ignored) { }
        recorder = null;
        recPaused = false;
        player.pause();
        player.setForceMute(false);
        if (recFile != null) recFile.delete();
        updatePlayUi();
    }

    // ------------------------------------------------------------------ Стикеры
    private void selectSticker(Sticker st) {
        if (st != null && TextTitle.is(st.key)) {   // текст в кадре — своя вкладка
            selSticker = st;
            selAudio = null;
            timeline.setSelection(null, st);
            showPanel("text");
            updateStageStickers();
            return;
        }
        if (st != null && StickerStore.isOverlay(st.key)) {
            for (AudioItem a : Project.audios) if (a.id == StickerStore.overlayId(st.key)) { selectOverlay(a); return; }
        }
        selSticker = st;
        selAudio = null;
        if (st != null) stickerTab = 0;
        timeline.setSelection(selAudio, selSticker);
        showPanel("stickers");
        updateStageStickers();
    }

    private void updateStageStickers() {
        Project.syncOverlays();
        List<Sticker> act = new ArrayList<>();
        for (Sticker st : Project.stickers) if (posUs >= st.startUs && posUs < st.endUs) act.add(st);
        stage.ov.setStickers(act, "stickers".equals(panel) || "overlay".equals(panel) || "text".equals(panel) ? selSticker : null);
        stage.ov.setTime(posUs);
        stage.ov.invalidate();
    }

    /** Картинка стикера; анимированные («a:») крутятся прямо в списке. */
    private ImageView liveImage(final String key) {
        final ImageView iv = new ImageView(this);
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

    private View stickerCell(final String key) {
        ImageView iv = liveImage(key);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        iv.setBackground(Ui.round(this, Ui.SURFACE2, 14));
        iv.setOnClickListener(v -> addSticker(key));
        return iv;
    }

    // ------------------------------------------------------------------ Текст в кадре
    private boolean textPushed;

    /** Новый текст у линии времени: 3 секунды, чуть ниже прошлого, если они пересекаются. */
    private void addTextTitle() {
        if (Project.clips.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        player.pause();
        updatePlayUi();
        Project.push();
        Sticker st = new Sticker();
        TextTitle t = new TextTitle();
        st.key = t.key();
        st.startUs = Math.min(posUs, Math.max(0, total() - 500000));
        st.endUs = Math.min(total(), st.startUs + 3000000L);
        st.cx = 0.5f;
        st.cy = 0.3f;
        for (Sticker o : Project.stickers)
            if (TextTitle.is(o.key) && o.endUs > st.startUs && o.startUs < st.startUs + 3000000L) st.cy = Math.min(0.9f, Math.max(st.cy, o.cy + 0.12f));
        st.scale = 0.42f;
        st.anim = 0;
        Project.stickers.add(st);
        selSticker = st;
        selAudio = null;
        timeline.setSelection(null, st);
        timeline.refreshLanes();
        updateUndoUi();
        showPanel("text");
        updateStageStickers();
        scheduleAutosave();
    }

    /** Меняет текст или оформление выбранного текста; push — один шаг отмены. @return false, если ничего не изменилось */
    private boolean editTitle(Sticker st, boolean push, java.util.function.Consumer<TextTitle> change) {
        TextTitle t = TextTitle.parse(st.key);
        change.accept(t);
        String k = t.key();
        if (k.equals(st.key)) return false;
        if (push) Project.push();
        st.key = k;
        updateUndoUi();
        timeline.invalidate();
        updateStageStickers();
        scheduleAutosave();
        return true;
    }

    private View buildTextPanel() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        final Sticker st = selSticker != null && TextTitle.is(selSticker.key) && Project.stickers.contains(selSticker) ? selSticker : null;
        textPushed = false;
        if (st == null) {
            col.addView(Ui.text(this, "Текст в кадре отдельно от субтитров: любая надпись, в любом месте, на любое время.", 13, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 8, 0, 0));
            col.addView(addTextCard(), Ui.lp(this, -1, -2, 0, 10, 0, 0));
            List<Sticker> all = new ArrayList<>();
            for (Sticker o : Project.stickers) if (TextTitle.is(o.key)) all.add(o);
            if (!all.isEmpty()) {
                col.addView(section("Тексты в проекте"));
                for (final Sticker o : all) {
                    LinearLayout row = new LinearLayout(this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(Ui.dp(this, 56));
                    row.setBackground(cardBg(false));
                    row.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
                    row.addView(Ui.icon(this, R.drawable.ic_title, 22, Ui.TEXT2), Ui.lp(this, Ui.dp(this, 22), Ui.dp(this, 22), 0, 0, 12, 0));
                    LinearLayout tx = new LinearLayout(this);
                    tx.setOrientation(LinearLayout.VERTICAL);
                    TextView nm = Ui.text(this, TextTitle.label(o.key), 15, Ui.TEXT, false);
                    nm.setSingleLine();
                    nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    tx.addView(nm);
                    tx.addView(Ui.text(this, Ui.fmtHund(o.startUs) + " – " + Ui.fmtHund(o.endUs), 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
                    row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
                    row.setOnClickListener(v -> {
                        if (posUs < o.startUs || posUs >= o.endUs) setPos(o.startUs + 1000, false);
                        selectSticker(o);
                    });
                    col.addView(row, Ui.lp(this, -1, -2, 0, 6, 0, 0));
                }
            }
            return col;
        }
        final TextTitle t = TextTitle.parse(st.key);
        // текст: правится прямо здесь, одна отмена на одно открытие панели
        final EditText et = new EditText(this);
        et.setText(t.text);
        et.setTextColor(Ui.TEXT);
        et.setHintTextColor(Ui.TEXT2);
        et.setHint("Текст");
        et.setTextSize(16);
        et.setMinLines(1);
        et.setMaxLines(4);
        et.setBackground(Ui.round(this, Ui.SURFACE2, 14));
        et.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                final String v = s.toString();
                if (editTitle(st, !textPushed, x -> x.text = v)) textPushed = true;
            }
        });
        col.addView(et, Ui.lp(this, -1, -2, 0, 8, 0, 0));
        col.addView(Ui.text(this, "На видео с " + Ui.fmtHund(st.startUs) + " до " + Ui.fmtHund(st.endUs), 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 4, 6, 0, 0));

        col.addView(tiles(bigAction(R.drawable.ic_back, "Начать здесь", false, v -> {
            if (posUs >= st.endUs - 200000) {
                Toast.makeText(this, "Поставьте линию левее конца текста", Toast.LENGTH_SHORT).show();
                return;
            }
            Project.push();
            st.startUs = posUs;
            afterStickerEdit();
        }), bigAction(R.drawable.ic_forward, "Закончить здесь", false, v -> {
            if (posUs <= st.startUs + 200000) {
                Toast.makeText(this, "Поставьте линию правее начала текста", Toast.LENGTH_SHORT).show();
                return;
            }
            Project.push();
            st.endUs = posUs;
            afterStickerEdit();
        }), bigAction(R.drawable.ic_overlay, "Копия", false, v -> {
            Project.push();
            Sticker c = st.copy();
            c.id = new Sticker().id;
            long len = st.endUs - st.startUs;
            c.startUs = Math.min(st.endUs, Math.max(0, total() - 200000));
            c.endUs = Math.min(total(), c.startUs + len);
            for (Sticker.Key k : c.keys) k.t = Math.min(k.t, Math.max(0, c.endUs - c.startUs));
            Project.stickers.add(c);
            selSticker = c;
            timeline.setSelection(null, c);
            afterStickerEdit();
        }), bigAction(R.drawable.ic_delete, "Удалить", true, v -> {
            Project.push();
            Project.stickers.remove(st);
            selSticker = null;
            afterStickerEdit();
        })), Ui.lp(this, -1, -2, 0, 10, 0, 0));

        col.addView(section("Шрифт"));
        LinearLayout fr = new LinearLayout(this);
        for (String[] f : FONTS) {
            final String fam = f[1];
            TextView ch = Ui.chip(this, f[0], fam.equals(t.family), v -> {
                editTitle(st, true, x -> x.family = fam);
                showPanel("text");
            });
            StyleSettings ss = new StyleSettings();
            ss.family = fam;
            ss.bold = t.bold();
            ch.setTypeface(SubtitleRenderer.typeface(ss));
            fr.addView(ch, Ui.lp(this, -2, -2, 0, 0, 6, 0));
        }
        col.addView(Ui.hscroll(this, fr), Ui.lp(this, -1, -2, 0, 2, 0, 0));
        LinearLayout tg = new LinearLayout(this);
        String[] tn = {"Обводка", "Жирный", "Курсив"};
        int[] tf = {TextTitle.OUTLINE, TextTitle.BOLD, TextTitle.ITALIC};
        for (int i = 0; i < tn.length; i++) {
            final int fl = tf[i];
            tg.addView(Ui.chip(this, tn[i], (t.flags & fl) != 0, v -> {
                editTitle(st, true, x -> x.flags ^= fl);
                showPanel("text");
            }), Ui.lp(this, -2, -2, 0, 0, 6, 0));
        }
        col.addView(Ui.hscroll(this, tg), Ui.lp(this, -1, -2, 0, 8, 0, 0));

        col.addView(section("Цвет текста"));
        col.addView(Ui.swatches(this, t.color, c -> {
            editTitle(st, true, x -> x.color = c);
            showPanel("text");
        }), Ui.lp(this, -1, -2, 0, 2, 0, 0));
        if (t.outline()) {
            col.addView(Ui.text(this, "Цвет обводки", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 8, 0, 4));
            col.addView(Ui.swatches(this, t.outlineColor, c -> {
                editTitle(st, true, x -> x.outlineColor = c);
                showPanel("text");
            }));
        }
        col.addView(section("Фон"));
        // каждое движение ползунка — свой шаг отмены, отдельно от набора текста
        final Runnable newStep = () -> textPushed = false;
        col.addView(Ui.slider(this, "Плотность фона", 0, 100, t.boxOpacity, "%", newStep, newStep, v -> {
            if (editTitle(st, !textPushed, x -> x.boxOpacity = v)) textPushed = true;
        }), Ui.lp(this, -1, -2, 0, 2, 0, 0));
        col.addView(Ui.swatches(this, t.boxColor, c -> {
            editTitle(st, true, x -> { x.boxColor = c; if (x.boxOpacity == 0) x.boxOpacity = 70; });
            showPanel("text");
        }), Ui.lp(this, -1, -2, 0, 6, 0, 0));

        col.addView(section("Вид"));
        col.addView(settingRow(R.drawable.ic_sticker, "Анимация", StickerStore.ANIM_NAMES[st.anim], v -> {
            int[] ic = new int[StickerStore.ANIM_NAMES.length];
            java.util.Arrays.fill(ic, R.drawable.ic_sticker);
            Ui.sheet(this, "Анимация текста", ic, StickerStore.ANIM_NAMES, null, null, st.anim, k -> {
                Project.push();
                st.anim = k;
                updateUndoUi();
                updateStageStickers();
                showPanel("text");
            });
        }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        col.addView(Ui.slider(this, "Размер", 8, 100, Math.round(st.scale * 100), "%", newStep, newStep, v -> {
            if (!textPushed) { Project.push(); textPushed = true; updateUndoUi(); }
            st.scale = v / 100f;
            if (!st.keys.isEmpty()) st.setKey(posUs - st.startUs);
            updateStageStickers();
            scheduleAutosave();
        }), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        col.addView(Ui.slider(this, "Прозрачность", 10, 100, Math.round(st.alpha * 100), "%", newStep, newStep, v -> {
            if (!textPushed) { Project.push(); textPushed = true; updateUndoUi(); }
            st.alpha = v / 100f;
            if (!st.keys.isEmpty()) st.setKey(posUs - st.startUs);
            updateStageStickers();
            scheduleAutosave();
        }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        col.addView(Ui.text(this, "Текст в кадре двигается пальцем, двумя пальцами меняются размер и поворот.", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 6, 0, 0));
        addMotionSection(col, st);
        col.addView(addTextCard(), Ui.lp(this, -1, -2, 0, 12, 0, 4));
        return col;
    }

    private View addTextCard() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 52));
        row.setBackground(cardBg(false));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        row.addView(Ui.icon(this, R.drawable.ic_add, 22, Ui.ACCENT), Ui.lp(this, Ui.dp(this, 22), Ui.dp(this, 22), 0, 0, 12, 0));
        row.addView(Ui.text(this, "Добавить текст", 15, Ui.ACCENT, true), new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> addTextTitle());
        return row;
    }

    private View buildStickersPanel() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        final Sticker st = selSticker != null && (StickerStore.isOverlay(selSticker.key) || TextTitle.is(selSticker.key)) ? null : selSticker;
        if (st == null) {
            // нет выбранного стикера: только библиотека
            buildStickerLibrary(col);
            return col;
        }
        col.addView(Ui.segmented(this, new String[]{"Настройка", "Библиотека"}, stickerTab, k -> {
            stickerTab = k;
            showPanel("stickers");
        }));
        if (stickerTab == 1) buildStickerLibrary(col);
        else buildStickerSettings(col, st);
        return col;
    }

    private void buildStickerLibrary(LinearLayout col) {
        int packs = StickerStore.PACK_NAMES.length;
        LinearLayout tabs = new LinearLayout(this);
        for (int i = 0; i <= packs; i++) {
            final int k = i;
            tabs.addView(Ui.chip(this, i < packs ? StickerStore.PACK_NAMES[i] : "Мои / GIF", i == stickerPack, v -> {
                stickerPack = k;
                showPanel("stickers");
            }), Ui.lp(this, -2, -2, 0, 0, 6, 0));
        }
        col.addView(Ui.hscrollReal(this, tabs), Ui.lp(this, -1, -2, 0, 10, 0, 4));
        LinearLayout grid = new LinearLayout(this);
        grid.setGravity(Gravity.CENTER_VERTICAL);
        int sz = Ui.dp(this, 64);
        if (stickerPack < packs) {
            for (final String key : StickerStore.PACKS[stickerPack]) {
                int wdt = key.startsWith("t:") ? sz * 2 : sz;
                grid.addView(stickerCell(key), Ui.lp(this, wdt, sz, 0, 8, 6, 0));
            }
        } else {
            TextView add = Ui.text(this, "+", 28, Ui.TEXT, true);
            add.setGravity(Gravity.CENTER);
            add.setBackground(Ui.round(this, Ui.ACCENT, 14));
            add.setTextColor(Ui.ON_ACCENT);
            add.setOnClickListener(v -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                startActivityForResult(i, REQ_STICKER);
            });
            grid.addView(add, Ui.lp(this, sz, sz, 0, 8, 6, 0));
            for (File f : StickerStore.mine(this)) grid.addView(stickerCell(StickerStore.keyFor(f)), Ui.lp(this, sz, sz, 0, 8, 6, 0));
        }
        col.addView(Ui.hscroll(this, grid));
        if (stickerPack == packs) {
            col.addView(Ui.text(this, "Нажмите «+»: можно добавить свою картинку (PNG, WebP, JPG) или анимированный GIF из галереи или файлов — они сохранятся в приложении и будут работать без интернета.", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 8, 0, 0));
        }
        col.addView(Ui.text(this, "Коснитесь стикера, чтобы поставить его в кадр. После этого откроется «Настройка».", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 10, 0, 0));
    }

    private void buildStickerSettings(LinearLayout col, final Sticker st) {
        // шапка: что именно редактируем
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackground(Ui.round(this, Ui.SURFACE2, 16));
        head.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        ImageView pv = liveImage(st.key);
        pv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        head.addView(pv, Ui.lp(this, Ui.dp(this, 64), Ui.dp(this, 64), 0, 0, 12, 0));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        String kind = st.key.startsWith("a:") ? "Анимированный стикер" : st.key.startsWith("g:") ? "GIF" : st.key.startsWith("t:") ? "Надпись" : st.key.startsWith("e:") ? "Смайлик" : st.key.startsWith("v:") ? "Стикер" : "Своя картинка";
        tx.addView(Ui.text(this, kind, 16, Ui.TEXT, true));
        tx.addView(Ui.text(this, "На видео с " + Ui.fmtHund(st.startUs) + " до " + Ui.fmtHund(st.endUs), 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
        head.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(head, Ui.lp(this, -1, -2, 0, 10, 0, 0));

        col.addView(tiles(bigAction(R.drawable.ic_back, "Начать здесь", false, v -> {
            Project.push();
            long len = st.endUs - st.startUs;
            st.startUs = posUs;
            st.endUs = Math.max(st.endUs, posUs + 300000);
            if (st.endUs - st.startUs < 300000) st.endUs = st.startUs + len;
            afterStickerEdit();
        }), bigAction(R.drawable.ic_forward, "Закончить здесь", false, v -> {
            if (posUs <= st.startUs + 200000) {
                Toast.makeText(this, "Поставьте линию правее начала стикера", Toast.LENGTH_SHORT).show();
                return;
            }
            Project.push();
            st.endUs = posUs;
            afterStickerEdit();
        }), bigAction(R.drawable.ic_overlay, "Копия", false, v -> duplicateSticker(st)), bigAction(R.drawable.ic_delete, "Удалить", true, v -> {
            Project.push();
            Project.stickers.remove(st);
            if (StickerStore.isOverlay(st.key)) {
                int oid = StickerStore.overlayId(st.key);
                for (int q = Project.audios.size() - 1; q >= 0; q--) if (Project.audios.get(q).id == oid) Project.audios.remove(q);
            }
            selSticker = null;
            afterStickerEdit();
            showPanel("stickers");
        })), Ui.lp(this, -1, -2, 0, 10, 0, 0));

        if (!st.key.startsWith("g:") && !st.key.startsWith("a:")) {
            col.addView(settingRow(R.drawable.ic_sticker, "Анимация", StickerStore.ANIM_NAMES[st.anim], v -> {
                int[] ic = new int[StickerStore.ANIM_NAMES.length];
                java.util.Arrays.fill(ic, R.drawable.ic_sticker);
                Ui.sheet(this, "Анимация стикера", ic, StickerStore.ANIM_NAMES, null, null, st.anim, k -> {
                    Project.push();
                    st.anim = k;
                    updateUndoUi();
                    updateStageStickers();
                    showPanel("stickers");
                });
            }), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        } else {
            col.addView(Ui.text(this, st.key.startsWith("a:") ? "Анимация встроена и идёт по кругу, пока стикер виден." : "GIF играет по кругу, пока стикер виден.", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 8, 0, 0));
        }
        col.addView(Ui.slider(this, "Размер", 4, 100, Math.round(st.scale * 100), "%", v -> {
            st.scale = v / 100f;
            if (!st.keys.isEmpty()) st.setKey(posUs - st.startUs);
            updateStageStickers();
        }), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        col.addView(Ui.slider(this, "Прозрачность", 10, 100, Math.round(st.alpha * 100), "%", v -> {
            st.alpha = v / 100f;
            if (!st.keys.isEmpty()) st.setKey(posUs - st.startUs);
            updateStageStickers();
        }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        addMotionSection(col, st);
    }

    /** Строка-кнопка с иконкой, названием и текущим значением. */
    private View settingRow(int icon, String title, String sub, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 60));
        row.setBackground(Ui.ripple(this, Ui.SURFACE2, 16));
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        row.addView(Ui.icon(this, icon, 24, Ui.ACCENT), Ui.lp(this, Ui.dp(this, 24), Ui.dp(this, 24), 0, 0, 14, 0));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(this, title, 15, Ui.TEXT, true));
        tx.addView(Ui.text(this, sub, 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.icon(this, R.drawable.ic_forward, 20, Ui.TEXT2));
        row.setOnClickListener(l);
        return row;
    }

    private void addMotionSection(LinearLayout col, final Sticker st) {
        col.addView(section("Движение"));
        long tl = posUs - st.startUs;
        boolean inside = posUs >= st.startUs && posUs < st.endUs;
        List<View> kf = new ArrayList<>();
        kf.add(bigAction(R.drawable.ic_add, st.hasKeyNear(tl) ? "Обновить ключ" : "Ключ здесь", false, v -> {
            if (!inside) {
                Toast.makeText(this, "Поставьте линию на время, когда виден стикер", Toast.LENGTH_SHORT).show();
                return;
            }
            Project.push();
            st.applyEval(tl);
            st.setKey(tl);
            afterStickerEdit();
        }));
        if (st.hasKeyNear(tl)) kf.add(bigAction(R.drawable.ic_close, "Убрать ключ", true, v -> {
            Project.push();
            st.removeKeyNear(tl);
            afterStickerEdit();
        }));
        if (!st.keys.isEmpty()) kf.add(bigAction(R.drawable.ic_delete, "Убрать движение", true, v -> {
            Project.push();
            st.keys.clear();
            afterStickerEdit();
        }));
        col.addView(tiles(kf.toArray(new View[0])));
        col.addView(Ui.text(this, st.keys.isEmpty()
                ? "Поставьте ключ в одном месте, перейдите дальше по времени, подвиньте стикер — появится второй ключ, а между ними он поедет сам."
                : "Ключей: " + st.keys.size() + ". Двигайте, масштабируйте или меняйте прозрачность в любой момент — ключ создастся сам.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 4, 0, 0));
        String[] mn = {"Влёт слева", "Влёт справа", "Всплыть", "Приблизить", "Мигнуть"};
        int[] mi = {R.drawable.ic_forward, R.drawable.ic_back, R.drawable.ic_up, R.drawable.ic_add, R.drawable.ic_sticker};
        col.addView(Ui.text(this, "Готовые движения", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 10, 0, 6));
        List<View> mp = new ArrayList<>();
        for (int i = 0; i < mn.length; i++) {
            final int k = i;
            mp.add(Ui.tile(this, mi[i], null, mn[i], false, v -> {
                Project.push();
                motionPreset(st, k);
                afterStickerEdit();
            }));
        }
        col.addView(Ui.grid(this, 3, mp));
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
                st.applyEval(Math.max(0, posUs - st.startUs));
                return;
        }
        st.keys.add(a);
        st.keys.add(b);
        st.applyEval(Math.max(0, posUs - st.startUs));
    }

    private Sticker overlaySticker(AudioItem a) {
        for (Sticker st : Project.stickers) if (StickerStore.isOverlay(st.key) && StickerStore.overlayId(st.key) == a.id) return st;
        return null;
    }

    private void selectOverlay(AudioItem a) {
        selAudio = a;
        selSticker = overlaySticker(a);
        timeline.setSelection(selAudio, selSticker);
        showPanel("overlay");
        updateStageStickers();
    }

    /** Отмена для ползунков наложения: одно состояние на одно открытие панели. */
    private boolean ovPushed;
    private static final int[] KEY_COLORS = {0x00B140, 0x0047BB};

    private void refreshOverlayLook() {
        updateStageStickers();
        if (stage != null) stage.ov.invalidate();
        scheduleAutosave();
    }

    /** Хромакей: убрать однотонный фон наложения (зелёный, синий или свой цвет). */
    private void addChromaSection(LinearLayout col, final AudioItem a) {
        col.addView(section("Хромакей"));
        col.addView(Ui.switchRow(this, "Убрать фон", "Однотонный зелёный или синий фон станет прозрачным", a.keyOn, on -> {
            Project.push();
            a.keyOn = on;
            updateUndoUi();
            refreshOverlayLook();
            showPanel("overlay");
        }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        if (!a.keyOn) return;
        int sel = a.keyColor == KEY_COLORS[0] ? 0 : a.keyColor == KEY_COLORS[1] ? 1 : 2;
        exportTiles(col, "Цвет фона", new String[]{"Зелёный", "Синий", "Свой"}, null, sel, k -> {
            if (k < 2) {
                Project.push();
                a.keyColor = KEY_COLORS[k];
                updateUndoUi();
                refreshOverlayLook();
                showPanel("overlay");
            } else {
                Ui.pickColor(this, 0xFF000000 | a.keyColor, c -> {
                    Project.push();
                    a.keyColor = c & 0xFFFFFF;
                    updateUndoUi();
                    refreshOverlayLook();
                    showPanel("overlay");
                });
            }
        });
        col.addView(Ui.slider(this, "Порог", 0, 100, a.keySim, "", v -> {
            if (!ovPushed) { Project.push(); ovPushed = true; updateUndoUi(); }
            a.keySim = v;
            refreshOverlayLook();
        }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        col.addView(Ui.slider(this, "Мягкость края фона", 0, 100, a.keySmooth, "", v -> {
            if (!ovPushed) { Project.push(); ovPushed = true; updateUndoUi(); }
            a.keySmooth = v;
            refreshOverlayLook();
        }), Ui.lp(this, -1, -2, 0, 2, 0, 0));
        col.addView(Ui.text(this, "Больше порог — убирается больше оттенков фона. Если пропадают края лица или одежды, уменьшите порог.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 4, 0, 0));
    }

    private View buildOverlayPanel() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        final List<AudioItem> ovs = new ArrayList<>();
        for (AudioItem x : Project.audios) if (x.video) ovs.add(x);
        if (ovs.isEmpty()) {
            col.addView(Ui.text(this, "Добавьте второе видео в маленьком окошке поверх основного: реакция, лицо в углу, вставка. Его можно двигать, менять форму и размер, обрезать, разрезать, ускорять и накладывать фильтры.", 13, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 6, 0, 10));
            col.addView(addOverlayCard(), Ui.lp(this, -1, -2, 0, 0, 0, 4));
            return col;
        }
        if (selAudio != null && !selAudio.video) selAudio = null;
        if (selAudio == null || !ovs.contains(selAudio)) {
            selAudio = ovs.get(0);
            selSticker = overlaySticker(selAudio);
            timeline.setSelection(selAudio, selSticker);
        }
        final AudioItem a = selAudio;
        final Sticker st = overlaySticker(a);
        if (ovSection == null) {   // выбор наложения — карточками, как дорожки во вкладке «Звук»
            col.addView(section("Наложения"));
            for (int i = 0; i < ovs.size(); i++) {
                final AudioItem o = ovs.get(i);
                col.addView(overlayCard(o, i + 1, o == a), Ui.lp(this, -1, -2, 0, 6, 0, 0));
            }
            col.addView(addOverlayCard(), Ui.lp(this, -1, -2, 0, 6, 0, 4));
        }
        if (st == null) return col;
        if (ovSection != null) {
            LinearLayout hd = new LinearLayout(this);
            hd.setGravity(Gravity.CENTER_VERTICAL);
            hd.addView(Ui.iconButton(this, R.drawable.ic_back, Ui.TEXT, v -> {
                ovSection = null;
                forceTop = true;
                showPanel("overlay");
                showOverlayMore(a);
            }));
            hd.addView(Ui.text(this, "filter".equals(ovSection) ? "Фильтр окошка" : "Движение окошка", 17, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
            col.addView(hd);
            if ("filter".equals(ovSection)) addOverlayFilter(col, a); else addMotionSection(col, st);
            return col;
        }
        col.addView(Ui.text(this, "На видео с " + Ui.fmtHund(a.startUs) + " до " + Ui.fmtHund(a.startUs + a.durUs) + " (длина " + Ui.fmtHund(a.durUs) + "). Края обрезаются на дорожке таймлайна, двигать целиком — удержанием.", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 2, 0, 6));
        col.addView(tiles(bigAction(R.drawable.ic_cut, "Разрезать", false, v -> splitOverlay(a)),
                bigAction(R.drawable.ic_back, "Начать здесь", false, v -> {
                    Project.push();
                    a.startUs = Math.min(posUs, Math.max(0, total() - 200000));
                    afterStickerEdit();
                    timeline.refreshLanes();
                }), bigAction(R.drawable.ic_overlay, "Копия", false, v -> duplicateOverlay(a)),
                bigAction(R.drawable.ic_delete, "Удалить", true, v -> deleteOverlay(a))));

        col.addView(section("Вид"));
        if (StickerStore.isOverlay(st.key)) {
            String[] nm = {"Прямоуг.", "Скруглённое", "Круг"};
            col.addView(Ui.segmented(this, nm, StickerStore.overlayShape(st.key), qq -> {
                if (qq == StickerStore.overlayShape(st.key)) return;   // та же форма — шаг отмены не нужен
                Project.push();
                st.key = StickerStore.overlayKey(StickerStore.overlayId(st.key), qq);
                afterStickerEdit();
            }), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        }
        col.addView(Ui.slider(this, "Размер", 4, 100, Math.round(st.scale * 100), "%", v -> {
            st.scale = v / 100f;
            if (!st.keys.isEmpty()) st.setKey(posUs - st.startUs);
            updateStageStickers();
        }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        col.addView(Ui.slider(this, "Прозрачность", 10, 100, Math.round(st.alpha * 100), "%", v -> {
            st.alpha = v / 100f;
            if (!st.keys.isEmpty()) st.setKey(posUs - st.startUs);
            updateStageStickers();
        }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        ovPushed = false;
        col.addView(Ui.slider(this, "Мягкий край", 0, 100, a.feather, "%", v -> {
            if (!ovPushed) { Project.push(); ovPushed = true; updateUndoUi(); }
            a.feather = v;
            refreshOverlayLook();
        }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        addChromaSection(col, a);

        col.addView(section("Звук окошка"));
        col.addView(Ui.slider(this, "Громкость", 0, 200, a.volPct, "%", v -> {
            a.volPct = v;
            player.refreshAudio();
        }), Ui.lp(this, -1, -2, 0, 2, 0, 0));
        col.addView(Ui.switchRow(this, "Заглушить основное видео", "Пока играет окошко", a.muteVideo, on -> {
            Project.push();
            a.muteVideo = on;
            player.refreshAudio();
            updateUndoUi();
            showPanel("overlay");
        }), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        addOverlayTools(col, a.id);
        col.addView(Ui.actionChip(this, R.drawable.ic_list, "Фильтры, скорость, кадр, движение…", false, v -> showOverlayMore(a)), Ui.lp(this, -1, -2, 0, 12, 0, 0));
        return col;
    }

    private void deleteOverlay(AudioItem a) {
        Project.push();
        Sticker st = overlaySticker(a);
        if (st != null) Project.stickers.remove(st);
        Project.audios.remove(a);
        selAudio = null;
        selSticker = null;
        player.refreshAudio();
        timeline.setSelection(null, null);
        onClipsChanged();
        updateUndoUi();
        showPanel("overlay");
        updateStageStickers();
    }

    /** Разрезает окошко на две части в месте линии: у каждой своя обрезка, фильтр, кадр и движение. */
    private void splitOverlay(AudioItem a) {
        final long off = posUs - a.startUs;
        final Sticker st = overlaySticker(a);
        if (st == null || off < 300000L || off > a.durUs - 300000L) {
            Toast.makeText(this, "Поставьте линию внутри окошка, не у самого края", Toast.LENGTH_SHORT).show();
            return;
        }
        Project.push();
        AudioItem b = a.copy();
        b.id = AudioItem.nextId();
        b.pcm = null;
        b.startUs = a.startUs + off;
        b.inUs = a.inUs + Math.round(off * (double) a.speed);
        b.durUs = a.durUs - off;
        b.thumb = null;
        b.thumbIn = -1;
        a.durUs = off;
        a.pcm = null;
        Sticker sb = st.copy();
        sb.key = StickerStore.overlayKey(b.id, StickerStore.overlayShape(st.key));
        if (!sb.keys.isEmpty()) {
            sb.applyEval(off);
            java.util.Iterator<Sticker.Key> it = sb.keys.iterator();
            while (it.hasNext()) {
                Sticker.Key k = it.next();
                k.t -= off;
                if (k.t < 0) it.remove();
            }
            sb.setKey(0);
        }
        Project.audios.add(Project.audios.indexOf(a) + 1, b);
        Project.stickers.add(Project.stickers.indexOf(st) + 1, sb);
        Project.syncOverlays();
        selAudio = b;
        selSticker = sb;
        player.refreshAudio();
        timeline.setSelection(selAudio, selSticker);
        onClipsChanged();
        updateUndoUi();
        showPanel("overlay");
        updateStageStickers();
    }

    /** Кадр для дорожки видео-окошка. */
    private void loadOverlayThumbs() {
        for (final AudioItem a : Project.audios) {
            if (!a.video || a.thumbBusy || (a.thumb != null && a.thumbIn == a.inUs)) continue;
            a.thumbBusy = true;
            final long at = a.inUs;
            pool.submit(() -> {
                try {
                    Bitmap f = FrameGrab.one(this, a.uri, at, 360);
                    if (f != null) {
                        float k = 120f / Math.max(1, f.getHeight());
                        final Bitmap t = Bitmap.createScaledBitmap(f, Math.max(2, Math.round(f.getWidth() * k)), 120, true);
                        if (t != f) f.recycle();
                        a.thumb = t;
                        a.thumbIn = at;
                    }
                } catch (Throwable ignored) {
                } finally {
                    a.thumbBusy = false;
                    ui.post(() -> timeline.invalidate());
                }
            });
        }
    }

    /** Обработка видео-окошка: обрезка, фильтр и его сила. */
    private void addOverlayTools(LinearLayout col, int audioId) {
        final AudioItem a;
        {
            AudioItem f = null;
            for (AudioItem x : Project.audios) if (x.id == audioId) f = x;
            a = f;
        }
        if (a == null || a.srcDurUs <= 0) return;
        col.addView(section("Обрезка видео в окошке"));
        final int src = (int) (a.srcDurUs / 10000L);   // в сотых долях секунды
        int inT = (int) (a.inUs / 10000L), outT = (int) ((a.inUs + a.srcSpanUs()) / 10000L);
        col.addView(Ui.sliderFmt(this, "Начало", 0, Math.max(1, src - 1), Math.min(inT, Math.max(1, src - 1)),
                v -> String.format(java.util.Locale.ROOT, "%.2f с", v / 100f).replace('.', ','), v -> trimOverlay(a, v * 10000L, -1)), Ui.lp(this, -1, -2, 0, 2, 0, 0));
        col.addView(Ui.sliderFmt(this, "Конец", 1, Math.max(2, src), Math.min(outT, Math.max(2, src)),
                v -> String.format(java.util.Locale.ROOT, "%.2f с", v / 100f).replace('.', ','), v -> trimOverlay(a, -1, v * 10000L)), Ui.lp(this, -1, -2, 0, 2, 0, 0));
    }

    private void showOverlayMore(final AudioItem a) {
        final String[] names = {"Фильтры", "Скорость", "Кадр", "Движение"};
        final String[] subs = {a.filter == 0 ? "Без фильтра" : Filters.name(a.filter), "Сейчас " + spd(a.speed), a.hasCrop() ? "Кадр изменён" : "Обрезать края окошка", "Влёт, всплытие, ключи"};
        final int[] ics = {R.drawable.ic_filter, R.drawable.ic_speed, R.drawable.ic_crop, R.drawable.ic_forward};
        Ui.sheet(this, "Окошко", ics, names, subs, null, -1, i -> {
            switch (i) {
                case 0: ovSection = "filter"; forceTop = true; showPanel("overlay"); break;
                case 1: showSpeedSheet(a.speed, k -> setOverlaySpeed(a, SPEEDS[k])); break;
                case 2: showOverlayCrop(a); break;
                default: ovSection = "motion"; forceTop = true; showPanel("overlay");
            }
        }, true);
    }

    private void addOverlayFilter(LinearLayout col, final AudioItem a) {
        final int tw = Ui.dp(this, 64);
        col.addView(Ui.text(this, "Цвет", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 4, 0, 6));
        List<View> t1 = new ArrayList<>();
        for (int i = 0; i < Filters.COLOR_NAMES.length; i++) {
            final int id = i;
            t1.add(filterCell(a.thumb, id, null, a.filter == id, tw, v -> setOverlayFilter(a, id)));
        }
        col.addView(Ui.grid(this, 4, t1));
        col.addView(Ui.text(this, "Стилизация", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 12, 0, 6));
        List<View> t2 = new ArrayList<>();
        for (final int id : Filters.STYLIZED_IDS) {
            t2.add(filterCell(null, id, Filters.STYLE_ICONS[id - Filters.STYLE_BASE], a.filter == id, tw, v -> setOverlayFilter(a, id)));
        }
        col.addView(Ui.grid(this, 4, t2));
        if (a.filter != 0) {
            col.addView(Ui.slider(this, "Сила фильтра", 0, 100, a.filterPct, "%", v -> {
                a.filterPct = v;
                updateStageStickers();
            }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        }
        if (Filters.isStyle(a.filter)) {
            col.addView(Ui.text(this, "Комикс и эскиз видны только в готовом видео, в предпросмотре окошко без них.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 4, 0, 0));
        }
    }

    private void setOverlayFilter(AudioItem a, int id) {
        Project.push();
        a.filter = id;
        if (id != 0 && a.filterPct <= 0) a.filterPct = 100;
        updateUndoUi();
        updateStageStickers();
        showPanel("overlay");
    }

    private void setOverlaySpeed(AudioItem a, float sp) {
        Project.push();
        long span = a.srcSpanUs();
        a.speed = sp;
        a.durUs = Math.max(125000L, Math.round(span / (double) sp));
        a.pcm = null;
        Project.syncOverlays();
        player.refreshAudio();
        timeline.refreshLanes();
        updateUndoUi();
        updateStageStickers();
        showPanel("overlay");
    }

    private void showOverlayCrop(final AudioItem a) {
        player.pause();
        updatePlayUi();
        final Dialog dlg = Ui.fullDialog(this);
        Ui.hookReopen(dlg);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        top.addView(Ui.iconButton(this, R.drawable.ic_close, Ui.TEXT, v -> dlg.dismiss()));
        top.addView(Ui.text(this, "Кадр окошка", 18, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        final CropView cv = new CropView(this);
        cv.setFrameAspect(16f / 9f);
        cv.setCrop(a.cropL, a.cropT, a.cropR, a.cropB);
        root.addView(cv, new LinearLayout.LayoutParams(-1, 0, 1));
        final float[] asp = {16f / 9f};
        pool.submit(() -> {
            try {
                final Bitmap bm = FrameGrab.one(this, a.uri, a.inUs, 1280);
                if (bm != null) {
                    asp[0] = bm.getWidth() / (float) bm.getHeight();
                    ui.post(() -> {
                        cv.setFrameAspect(asp[0]);
                        cv.setCrop(a.cropL, a.cropT, a.cropR, a.cropB);
                        cv.setFrame(bm);
                    });
                }
            } catch (Throwable ignored) {
            }
        });
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 14));
        bottom.addView(Ui.text(this, "Тяните углы и стороны рамки. Пропорции можно зафиксировать:", 12, Ui.TEXT2, false));
        LinearLayout pr = new LinearLayout(this);
        String[] names = {"Свободно", "9:16", "1:1", "4:5", "16:9", "Сброс"};
        final float[] vals = {0f, 9f / 16f, 1f, 4f / 5f, 16f / 9f, -1f};
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            pr.addView(Ui.chip(this, names[i], false, v -> {
                if (vals[k] < 0) cv.reset();
                else cv.setLock(vals[k]);
            }), Ui.lp(this, -2, -2, 0, 0, 6, 0));
        }
        bottom.addView(Ui.hscroll(this, pr), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        bottom.addView(Ui.primaryButton(this, "Готово", v -> {
            float[] q = cv.getCrop();
            Project.push();
            a.cropL = q[0]; a.cropT = q[1]; a.cropR = q[2]; a.cropB = q[3];
            dlg.dismiss();
            updateUndoUi();
            updateStageStickers();
            showPanel("overlay");
        }), Ui.lp(this, -1, Ui.dp(this, 46), 0, 12, 0, 0));
        root.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        dlg.setContentView(root);
        dlg.show();
    }

    /** newIn / newOut в микросекундах от начала исходного файла; -1 — не менять. */
    private void trimOverlay(AudioItem a, long newIn, long newOut) {
        long in = newIn >= 0 ? newIn : a.inUs;
        long out = newOut >= 0 ? newOut : a.inUs + a.srcSpanUs();
        final long MIN = 500000L;
        if (newIn >= 0 && in > out - MIN) out = Math.min(a.srcDurUs, in + MIN);
        if (newOut >= 0 && out < in + MIN) in = Math.max(0, out - MIN);
        a.inUs = in;
        a.durUs = Math.max(MIN / 4, Math.round((out - in) / (double) a.speed));
        timeLabel.setText(Ui.fmtHund(newIn >= 0 ? a.startUs : a.startUs + a.durUs) + " / " + Ui.fmtClock(total()));
        a.pcm = null;   // звук нарезается заново при экспорте
        Project.syncOverlays();
        player.refreshAudio();
        timeline.refreshLanes();
        updateStageStickers();
    }

    private void afterStickerEdit() {
        updateUndoUi();
        timeline.refreshLanes();
        updateStageStickers();
        if ("stickers".equals(panel) || "overlay".equals(panel) || "text".equals(panel)) showPanel(panel);
    }

    /** Видео в маленьком окошке поверх основного: дорожка со звуком + стикер-окошко, связанные по номеру. */
    private void addOverlay(Uri u, String name) {
        if (Project.clips.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте основное видео", Toast.LENGTH_SHORT).show();
            return;
        }
        long dur = 0;
        // длина и проверка декодера через MediaExtractor: системный MediaMetadataRetriever зависал на видео с iPhone
        try {
            Media.Info pi = Media.probe(this, u);
            if (dur <= 0) dur = pi.durUs;
        } catch (Throwable t) {
            if (!"file".equals(u.getScheme())) {
                final List<Uri> one = new ArrayList<>();
                one.add(u);
                showOpenError(one, String.valueOf(t.getMessage()), fileFacts(u), true);
            } else {
                Toast.makeText(this, "Не удалось открыть видео: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (dur <= 0) {
            Toast.makeText(this, "Не удалось прочитать видео", Toast.LENGTH_LONG).show();
            return;
        }
        player.pause();
        updatePlayUi();
        Project.push();
        AudioItem a = new AudioItem();
        a.uri = u;
        a.name = name;
        a.video = true;
        a.durUs = dur;
        a.srcDurUs = dur;
        a.startUs = Math.min(posUs, Math.max(0, total() - 200000));
        a.volPct = 100;
        Project.audios.add(a);
        Sticker st = new Sticker();
        st.key = StickerStore.overlayKey(a.id, 1);
        st.startUs = a.startUs;
        st.endUs = a.startUs + dur;
        st.cx = 0.74f;
        st.cy = 0.78f;
        st.scale = 0.38f;
        Project.stickers.add(st);
        Project.syncOverlays();
        selSticker = st;
        selAudio = a;
        timeline.setSelection(selAudio, selSticker);
        updateUndoUi();
        onClipsChanged();
        showPanel("overlay");
        updateStageStickers();
        hint("hintPip", "Окошко можно двигать, менять размер, форму и прозрачность. В предпросмотре оно идёт рывками, в готовом видео плавно.");
    }

    private void addSticker(String key) {
        if (Project.clips.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        player.pause();
        updatePlayUi();
        Project.push();
        Sticker st = new Sticker();
        st.key = key;
        st.startUs = Math.min(posUs, Math.max(0, total() - 300000));
        st.endUs = Math.min(total(), st.startUs + 3000000L);
        st.cx = 0.5f;
        st.cy = 0.35f;
        st.scale = key.startsWith("t:") ? 0.5f : 0.26f;
        st.anim = StickerStore.defaultAnim(key);
        Project.stickers.add(st);
        selSticker = st;
        stickerTab = 0;
        selAudio = null;
        timeline.setSelection(selAudio, selSticker);
        updateUndoUi();
        timeline.refreshLanes();
        showPanel("stickers");
        updateStageStickers();
    }

    // ------------------------------------------------------------------ Фильтры
    private void setFilter(int id) {
        Clip c = clipAt(posUs);
        if (c == null) return;
        Project.push();
        for (Clip o : Project.clips) {
            if (o == c || filterAll) {
                if (o.filter != id) o.filterPct = 100;
                o.filter = id;
            }
        }
        updateUndoUi();
        timeline.invalidate();
        lastFilterKey = -1;
        applyFilterPreview();
        showPanel("filters");
    }

    /** Отмена для ползунков коррекции: одно состояние на одно открытие вкладки. */
    private boolean adjPushed;
    private static final String[] ADJ_NAMES = {"Яркость", "Контраст", "Насыщенность", "Температура", "Оттенок"};

    private void buildAdjustSection(LinearLayout col, final Clip c) {
        if (Project.clips.size() > 1) {
            col.addView(Ui.switchRow(this, "Для всех частей", "Коррекция применяется ко всему видео", filterAll, v -> { filterAll = v; showPanel("filters"); }), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        }
        for (int i = 0; i < ADJ_NAMES.length; i++) {
            final int k = i;
            col.addView(Ui.slider(this, ADJ_NAMES[i], -100, 100, c.adj[i], "", v -> {
                if (!adjPushed) { Project.push(); adjPushed = true; }
                for (Clip o : Project.clips) if (o == c || filterAll) o.adj[k] = v;
                lastFilterKey = Integer.MIN_VALUE;
                applyFilterPreview();
                scheduleAutosave();
            }), Ui.lp(this, -1, -2, 0, i == 0 ? 8 : 2, 0, 0));
        }
        if (c.hasAdj()) {
            col.addView(Ui.actionChip(this, R.drawable.ic_undo, "Сбросить коррекцию", false, v -> {
                Project.push();
                for (Clip o : Project.clips) if (o == c || filterAll) java.util.Arrays.fill(o.adj, 0);
                lastFilterKey = Integer.MIN_VALUE;
                applyFilterPreview();
                scheduleAutosave();
                showPanel("filters");
            }), Ui.lp(this, -2, -2, 0, 8, 0, 0));
        }
        col.addView(Ui.text(this, "Применяется после фильтра — одинаково в превью и в готовом видео.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 6, 0, 0));
    }

    private View buildFiltersPanel() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        final Clip c = clipAt(posUs);
        if (c == null) {
            col.addView(Ui.text(this, "Сначала добавьте видео.", 14, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 6, 0, 8));
            return col;
        }
        col.addView(Ui.segmented(this, new String[]{"Цвет", "Стилизация", "Коррекция"}, filterTab, k -> { filterTab = k; showPanel("filters"); }));
        adjPushed = false;
        if (filterTab == 2) {
            buildAdjustSection(col, c);
            return col;
        }
        if (Project.clips.size() > 1) {
            col.addView(Ui.switchRow(this, "Для всех частей", "Фильтр применяется ко всему видео", filterAll, v -> { filterAll = v; showPanel("filters"); }), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        }
        LinearLayout row = new LinearLayout(this);
        int tw = Ui.dp(this, 62);
        if (filterTab == 0) {
            for (int i = 0; i < Filters.COLOR_NAMES.length; i++) {
                final int id = i;
                row.addView(filterCell(c, id, null, c.filter == id), Ui.lp(this, tw + Ui.dp(this, 6), -2, 0, 8, 4, 0));
            }
        } else {
            for (final int id : Filters.STYLIZED_IDS) {
                row.addView(filterCell(c, id, Filters.STYLE_ICONS[id - Filters.STYLE_BASE], c.filter == id), Ui.lp(this, tw + Ui.dp(this, 6), -2, 0, 8, 4, 0));
            }
        }
        col.addView(Ui.hscroll(this, row));
        if (c.filter != 0) {
            col.addView(Ui.slider(this, "Сила фильтра", 0, 100, c.filterPct, "%", v -> {
                for (Clip o : Project.clips) if (o == c || (filterAll && o.filter == c.filter)) o.filterPct = v;
                lastFilterKey = -1;
                applyFilterPreview();
            }), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        }
        if (filterTab == 1) {
            col.addView(Ui.text(this, "Стили рисует сам телефон (не нейросеть): без интернета, но на слабых телефонах экспорт медленнее.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 6, 0, 0));
        }
        return col;
    }

    private View filterCell(Clip c, final int id, String emoji, boolean sel) {
        return filterCell(c.thumb, id, emoji, sel, Ui.dp(this, 58), v -> setFilter(id));
    }

    /** Плитка фильтра с маленьким превью (кадр с наложенным цветовым фильтром или значок стиля). */
    private View filterCell(Bitmap thumbBmp, final int id, String emoji, boolean sel, int tw, View.OnClickListener click) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setOnClickListener(click);
        View thumb;
        if (emoji != null) {
            TextView t = new TextView(this);
            t.setText(emoji);
            t.setTextSize(26);
            t.setGravity(Gravity.CENTER);
            t.setBackground(Ui.round(this, sel ? Ui.ACCENT : Ui.SURFACE2, 14));
            thumb = t;
        } else {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (thumbBmp != null) {
                Bitmap src = thumbBmp;
                int s = Math.min(src.getWidth(), src.getHeight());
                Bitmap out = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                android.graphics.Canvas cv = new android.graphics.Canvas(out);
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
                p.setColorFilter(new android.graphics.ColorMatrixColorFilter(new android.graphics.ColorMatrix(Filters.matrix(id))));
                cv.drawBitmap(src, new android.graphics.Rect((src.getWidth() - s) / 2, (src.getHeight() - s) / 2, (src.getWidth() + s) / 2, (src.getHeight() + s) / 2),
                        new android.graphics.Rect(0, 0, 96, 96), p);
                iv.setImageBitmap(out);
            }
            iv.setBackground(Ui.round(this, sel ? Ui.ACCENT : Ui.SURFACE2, 14));
            iv.setPadding(sel ? 4 : 0, sel ? 4 : 0, sel ? 4 : 0, sel ? 4 : 0);
            iv.setClipToOutline(true);
            thumb = iv;
        }
        cell.addView(thumb, new LinearLayout.LayoutParams(tw, tw));
        TextView lab = Ui.text(this, Filters.name(id), 11, sel ? Ui.TEXT : Ui.TEXT2, sel);
        lab.setSingleLine(true);
        lab.setGravity(Gravity.CENTER);
        cell.addView(lab, Ui.lp(this, -2, -2, 0, 3, 0, 0));
        return cell;
    }

    // ---- предпросмотр фильтров
    private void applyFilterPreview() {
        stage.ph.refresh();
        Clip c = videoAt(posUs);
        if (c == null || stageST == null) return;
        boolean wantGl = Filters.isStyle(c.filter) && c.filterPct > 0 && !glFailed;
        if (glReleasing) return;   // предыдущий GL ещё отпускает окно: решим заново, когда он закончит
        if (wantGl && glPrev == null) startGl();
        else if (!wantGl && glPrev != null) stopGl();
        if (glPrev != null) {
            glPrev.setAdjust(c.adjMatrix());
            glPrev.setParams(c.filter, c.filterPct, c.dispW(), c.dispH());
            return;
        }
        int key = (c.filter == 0 || Filters.isStyle(c.filter) ? 0 : c.filter * 1000 + c.filterPct) * 31 + java.util.Arrays.hashCode(c.adj);
        boolean plain = (c.filter == 0 || Filters.isStyle(c.filter)) && !c.hasAdj();
        if (key != lastFilterKey) {
            lastFilterKey = key;
            if (plain) {
                stage.tv.setLayerPaint(null);
            } else {
                // цветовой фильтр и цветокоррекция одной матрицей — та же, что в экспорте
                android.graphics.Paint pt = new android.graphics.Paint();
                pt.setColorFilter(new android.graphics.ColorMatrixColorFilter(new android.graphics.ColorMatrix(Filters.previewMatrix(c.filter, c.filterPct, c.adjMatrix()))));
                stage.tv.setLayerPaint(pt);
            }
        }
    }

    /** Идёт освобождение GL: до его конца новый GL не создаём и плеер к окну не подключаем. */
    private boolean glReleasing;
    private final Runnable redrawFrame = () -> {
        if (!destroyed && !player.isPlaying()) player.seekGlobal(posUs);
    };
    private SurfaceTexture releaseAfterGl;

    private void startGl() {
        stage.tv.setLayerPaint(null);
        lastFilterKey = -1;
        player.setSurface(null);   // у окна может быть только один источник кадров
        final GlPreview g = new GlPreview(stageST, stageW, stageH);
        glPrev = g;
        g.start(new GlPreview.Callback() {
            @Override public void onReady(android.view.Surface in) {
                if (glPrev != g || isDestroyed()) return;   // устаревший запуск
                player.setSurface(in);
                Clip c = videoAt(posUs);
                if (c != null) g.setParams(c.filter, c.filterPct, c.dispW(), c.dispH());
            }
            @Override public void onError(Exception e) {
                if (glPrev != g || isDestroyed()) return;
                glFailed = true;
                glPrev = null;
                PerfMon.event("GL предпросмотр не запустился: " + e.getMessage());
                if (surface != null) player.setSurface(surface);
                Toast.makeText(EditorActivity.this, "Предпросмотр стиля недоступен на этом телефоне, но в готовом видео стиль будет", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void stopGl() {
        player.setSurface(null);
        final GlPreview g = glPrev;
        glPrev = null;
        lastFilterKey = -1;
        if (g == null) return;
        glReleasing = true;
        g.release(() -> {
            glReleasing = false;
            if (releaseAfterGl != null) {
                releaseAfterGl.release();
                releaseAfterGl = null;
            }
            if (isDestroyed()) return;
            if (glPrev == null && surface != null) player.setSurface(surface);
            applyFilterPreview();   // фильтр могли сменить, пока GL освобождался
        });
    }

    // -------------------------------------------------------------- Субтитры
    private View buildCaptionsPanel() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        if (cueCount() == 0) {
            col.addView(Ui.text(this, "Субтитров пока нет. Приложение распознает речь на телефоне, интернет не нужен.", 13, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 0, 0, 8));
            col.addView(Ui.primaryButton(this, "Создать субтитры по речи", v -> askRecognize()), Ui.lp(this, -1, Ui.dp(this, 46), 0, 0, 0, 10));
        }
        cueEdit = new EditText(this);
        cueEdit.setTextColor(Ui.TEXT);
        cueEdit.setHintTextColor(Ui.TEXT2);
        cueEdit.setHint("Здесь нет субтитра — нажмите «Добавить»");
        cueEdit.setTextSize(16);
        cueEdit.setBackground(Ui.round(this, Ui.SURFACE2, 10));
        cueEdit.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        cueEdit.setMinLines(1);
        cueEdit.setMaxLines(3);
        cueEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        cueEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) {
                if (suppressWatch || activeCue == null) return;
                activeCue.text = e.toString();
                timeline.invalidate();
                updateStageText();
            }
        });
        cueEdit.setOnFocusChangeListener((v, has) -> {
            if (has) {
                player.pause();
                updatePlayUi();
            }
        });
        col.addView(cueEdit, new LinearLayout.LayoutParams(-1, -2));

        // главные действия — крупные кнопки в ряд
        LinearLayout main = new LinearLayout(this);
        main.addView(bigAction(R.drawable.ic_add, "Добавить", false, v -> addCue()), new LinearLayout.LayoutParams(0, -2, 1));
        main.addView(bigAction(R.drawable.ic_cut, "Разбить", false, v -> splitCue()), Ui.lp(this, 0, -2, 8, 0, 0, 0, 1));
        main.addView(bigAction(R.drawable.ic_text, "Склеить", false, v -> mergeCue()), Ui.lp(this, 0, -2, 8, 0, 0, 0, 1));
        main.addView(bigAction(R.drawable.ic_delete, "Удалить", true, v -> deleteCue()), Ui.lp(this, 0, -2, 8, 0, 0, 0, 1));
        col.addView(main, Ui.lp(this, -1, -2, 0, 10, 0, 0));

        // время выбранного субтитра: появляется, только когда субтитр выбран
        timingCard = new LinearLayout(this);
        timingCard.setOrientation(LinearLayout.VERTICAL);
        timingCard.setBackground(Ui.round(this, Ui.SURFACE2, 16));
        timingCard.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        tvStart = Ui.text(this, "", 15, Ui.TEXT, true);
        tvEnd = Ui.text(this, "", 15, Ui.TEXT, true);
        timingCard.addView(Ui.text(this, "Время субтитра — тяните края на дорожке пальцем или подправьте кнопками", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 0, 0, 6));
        timingCard.addView(timingGroup("Начало", tvStart, true));
        timingCard.addView(timingGroup("Конец", tvEnd, false), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        col.addView(timingCard, Ui.lp(this, -1, -2, 0, 10, 0, 0));
        timingCard.setVisibility(activeCue == null ? View.GONE : View.VISIBLE);

        final String[] subNote = {"В готовом видео субтитров не будет.", "Субтитры станут частью картинки.",
                "Субтитры лягут в файл отдельно: их включают в плеере. На картинке их нет.", "И на картинке, и отдельной дорожкой."};
        exportTiles(col, "Субтитры в готовом видео", TimedText.MODE_NAMES, null, Project.subMode, k -> {
            if (TimedText.tracks(k) && !Convert.available()) Toast.makeText(this, "Отдельная дорожка субтитров работает только на 64-битных телефонах", Toast.LENGTH_LONG).show();
            else setSubtitles(k, Project.subLang);
        });
        col.addView(Ui.text(this, subNote[Project.subMode], 12, Ui.TEXT2, false), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        col.addView(Ui.actionChip(this, R.drawable.ic_list, "Список, весь текст, .srt, сдвиг слов…", false, v -> showCaptionMore()), Ui.lp(this, -1, -2, 0, 10, 0, 0));
        return col;
    }

    private LinearLayout timingCard;

    /** Ряд равных крупных плиток-действий. */
    private View tiles(View... vs) {
        LinearLayout r = new LinearLayout(this);
        // без выравнивания по базовой линии: иначе плитка с подписью в две строки «съезжает» вниз
        r.setBaselineAligned(false);
        for (int i = 0; i < vs.length; i++)
            r.addView(vs[i], Ui.lp(this, 0, -1, i == 0 ? 0 : 8, 0, 0, 0, 1f));   // одна высота у всех плиток ряда
        return r;
    }

    private View bigAction(int icon, String label, boolean danger, View.OnClickListener l) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.ripple(this, Ui.SURFACE2, 16));
        b.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        b.setMinimumHeight(Ui.dp(this, 72));
        b.addView(Ui.icon(this, icon, 24, danger ? Ui.DANGER : Ui.TEXT));
        TextView lb = Ui.text(this, label, 13, danger ? Ui.DANGER : Ui.TEXT, false);
        lb.setGravity(Gravity.CENTER);
        lb.setMaxLines(2);
        lb.setEllipsize(android.text.TextUtils.TruncateAt.END);
        lb.setLineSpacing(0, 0.95f);
        lb.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        b.addView(lb, Ui.lp(this, -1, -2, 0, 4, 0, 0));
        b.setOnClickListener(l);
        return b;
    }

    private static final float[] SPEEDS = {0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f};

    private static String spd(float v) {
        return (Math.abs(v - Math.round(v)) < 0.01f ? String.valueOf(Math.round(v)) : String.valueOf(v).replace('.', ',')) + "×";
    }

    private void showSpeedSheet(float cur, Ui.IntCb cb) {
        String[] n = new String[SPEEDS.length];
        String[] sb = new String[SPEEDS.length];
        int[] ic = new int[SPEEDS.length];
        int sel = -1;
        for (int i = 0; i < n.length; i++) {
            n[i] = spd(SPEEDS[i]);
            sb[i] = SPEEDS[i] < 1 ? "Замедление" : SPEEDS[i] > 1 ? "Ускорение" : "Обычная";
            ic[i] = R.drawable.ic_speed;
            if (Math.abs(cur - SPEEDS[i]) < 0.01f) sel = i;
        }
        Ui.sheet(this, "Скорость", ic, n, sb, null, sel, cb);
    }

    private void showTransitions(final Clip cl, final int idx) {
        int[] ti = new int[Trans.NAMES.length];
        java.util.Arrays.fill(ti, R.drawable.ic_video);
        Ui.sheet(this, idx == 0 ? "Появление" : "Переход перед частью", ti, Trans.NAMES, null, null, cl.trans, k -> {
            setTransition(k);
            if (k > 0) {
                int[] li = new int[Trans.LENGTHS.length];
                java.util.Arrays.fill(li, R.drawable.ic_speed);
                int cur = -1;
                for (int q = 0; q < Trans.LENGTHS.length; q++) if (cl.transUs == Trans.LENGTHS[q]) cur = q;
                Ui.sheet(this, "Длительность", li, Trans.LENGTH_NAMES, null, null, cur, q -> {
                    Project.push();
                    cl.transUs = Trans.LENGTHS[q];
                    updateUndoUi();
                    updateStageTrans();
                    showPanel("video");
                });
            }
        });
    }

    private void showVideoMore(final Clip cl, final int idx) {
        final String[] names = {"Обрезать кадр", idx == 0 ? "Появление" : "Переход перед частью", "Вырезать паузы", "Плавная скорость"};
        final String[] subs = {cl.hasCrop() ? "Кадр изменён" : "Показать только часть кадра", "Сейчас: " + Trans.NAMES[cl.trans], "Ищу по звуку и показываю, сколько уйдёт", "Разгон, торможение, замедление"};
        final int[] ics = {R.drawable.ic_crop, R.drawable.ic_video, R.drawable.ic_cut, R.drawable.ic_speed};
        Ui.sheet(this, "Видео", ics, names, subs, null, -1, i -> {
            switch (i) {
                case 0: showCrop(); break;
                case 1: showTransitions(cl, idx); break;
                case 2: smartPauses(); break;
                default: showRampSheet();
            }
        }, true);
    }

    private void showRampSheet() {
        int[] ic = new int[SpeedRamp.NAMES.length];
        java.util.Arrays.fill(ic, R.drawable.ic_speed);
        Ui.sheet(this, "Плавная скорость", ic, SpeedRamp.NAMES, SpeedRamp.SUBS, null, -1, this::applyRamp);
    }

    /** Кривая скорости: часть под линией делится на куски с плавно меняющейся скоростью. */
    private void applyRamp(int preset) {
        Clip c = clipAt(posUs);
        if (c == null || c.photo) return;
        if (c.durationUs < SpeedRamp.MIN_CLIP_US) {
            Toast.makeText(this, "Часть слишком короткая для плавной скорости (нужно от 1,2 с)", Toast.LENGTH_LONG).show();
            return;
        }
        player.pause();
        Project.push();
        float[] sp = SpeedRamp.plan(preset, c.speed, c.durationUs);
        int at = Project.clips.indexOf(c);
        long piece = Math.round(c.srcSpanUs() / (double) sp.length);
        List<Clip> parts = new ArrayList<>();
        Clip cur = c;
        for (int k = 0; k < sp.length - 1; k++) {
            Clip tail = cur.splitAt(Math.round(piece / (double) cur.speed));
            parts.add(cur);
            cur = tail;
        }
        parts.add(cur);
        for (int k = 1; k < parts.size(); k++) Project.clips.add(at + k, parts.get(k));
        for (int k = 0; k < parts.size(); k++) if (Math.abs(parts.get(k).speed - sp[k]) > 0.001f) parts.get(k).changeSpeed(sp[k]);
        posUs = offsetOf(parts.get(0));
        onClipsChanged();
        showPanel("video");
        Toast.makeText(this, SpeedRamp.NAMES[preset] + ": часть разделена на " + parts.size() + " кусков с плавной скоростью", Toast.LENGTH_LONG).show();
    }

    /** Кнопка «Обработка звука»: показывает текущий режим, по нажатию открывает шторку. */
    private View fxButton(String title, int cur, Ui.IntCb cb) {
        final String[] sb = {"Как есть", "Убирает гул и шум", "Ровная громкость без провалов", "Плотнее низкие частоты", "Чище верхние частоты"};
        final int[] ic = {R.drawable.ic_close, R.drawable.ic_mic, R.drawable.ic_volume, R.drawable.ic_music, R.drawable.ic_style};
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 60));
        row.setBackground(Ui.ripple(this, Ui.SURFACE2, 16));
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        row.addView(Ui.icon(this, R.drawable.ic_volume, 24, Ui.ACCENT), Ui.lp(this, Ui.dp(this, 24), Ui.dp(this, 24), 0, 0, 14, 0));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(this, title, 15, Ui.TEXT, true));
        tx.addView(Ui.text(this, AudioFx.NAMES[cur] + (cur == 0 ? "" : " · при сохранении"), 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.icon(this, R.drawable.ic_forward, 20, Ui.TEXT2));
        row.setOnClickListener(v -> Ui.sheet(this, "Обработка звука", ic, AudioFx.NAMES, sb, null, cur, cb));
        return row;
    }

    /** Карточка дорожки: выбранная подсвечена рамкой и галочкой. */
    private android.graphics.drawable.GradientDrawable cardBg(boolean sel) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(sel ? (Ui.ACCENT & 0x00FFFFFF) | 0x33000000 : Ui.SURFACE2);
        g.setCornerRadius(Ui.dp(this, 16));
        if (sel) g.setStroke(Ui.dp(this, 2), Ui.ACCENT);
        return g;
    }

    /** Карточка наложения: значок, название, место на таймлайне, галочка у выбранного. */
    private View overlayCard(final AudioItem a, int n, boolean sel) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 56));
        row.setBackground(cardBg(sel));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        row.addView(Ui.icon(this, R.drawable.ic_overlay, 22, sel ? Ui.ACCENT : Ui.TEXT2), Ui.lp(this, Ui.dp(this, 22), Ui.dp(this, 22), 0, 0, 12, 0));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView nm = Ui.text(this, "Наложение " + n + (a.name != null ? " · " + shortName(a.name) : ""), 15, Ui.TEXT, sel);
        nm.setSingleLine();
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(nm);
        tx.addView(Ui.text(this, Ui.fmtHund(a.startUs) + " – " + Ui.fmtHund(a.startUs + a.durUs) + " · " + Ui.fmtClock(a.durUs), 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        if (sel) row.addView(Ui.icon(this, R.drawable.ic_check, 22, Ui.ACCENT));
        row.setOnClickListener(v -> selectOverlay(a));
        row.setContentDescription("Наложение " + n + (sel ? ", выбрано" : ""));
        return row;
    }

    private View addOverlayCard() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 48));
        row.setBackground(cardBg(false));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        row.addView(Ui.icon(this, R.drawable.ic_add, 22, Ui.ACCENT), Ui.lp(this, Ui.dp(this, 22), Ui.dp(this, 22), 0, 0, 12, 0));
        row.addView(Ui.text(this, "Добавить наложение", 15, Ui.ACCENT, true), new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> pickOverlay());
        return row;
    }

    private View trackCard(final AudioItem a) {
        boolean sel = a == selAudio;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 56));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(sel ? (Ui.ACCENT & 0x00FFFFFF) | 0x33000000 : Ui.SURFACE2);
        g.setCornerRadius(Ui.dp(this, 16));
        if (sel) g.setStroke(Ui.dp(this, 2), Ui.ACCENT);
        row.setBackground(g);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        row.addView(Ui.icon(this, a.voice ? R.drawable.ic_mic : R.drawable.ic_music, 22, sel ? Ui.ACCENT : Ui.TEXT2), Ui.lp(this, Ui.dp(this, 22), Ui.dp(this, 22), 0, 0, 12, 0));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView nm = Ui.text(this, shortName(a.name), 15, Ui.TEXT, sel);
        nm.setSingleLine();
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(nm);
        tx.addView(Ui.text(this, "с " + Ui.fmtPrecise(a.startUs) + " · " + Ui.fmtClock(a.durUs), 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 2, 0, 0));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        if (sel) row.addView(Ui.icon(this, R.drawable.ic_check, 22, Ui.ACCENT));
        row.setOnClickListener(v -> {
            selAudio = a;
            selSticker = null;
            timeline.setSelection(selAudio, selSticker);
            showPanel("sound");
        });
        return row;
    }

    private void showCaptionMore() {
        final String[] names = {"Список всех субтитров", "Редактировать весь текст", "Сдвиг подсветки слов", "Сохранить .srt", "Загрузить .srt", "Распознать речь заново", "Очистить все субтитры"};
        final String[] subs = {"Перейти к любому месту", "Одним полотном", "Подсветка раньше или позже", "Файл субтитров", "Из файла .srt", "Заново по голосу", "Удалить все"};
        final int[] ics = {R.drawable.ic_list, R.drawable.ic_text, R.drawable.ic_forward, R.drawable.ic_save, R.drawable.ic_download, R.drawable.ic_mic, R.drawable.ic_delete};
        final boolean[] dg = {false, false, false, false, false, false, true};
        Ui.sheet(this, "Субтитры", ics, names, subs, dg, -1, i -> {
            switch (i) {
                case 0: showCueList(); break;
                case 1: editAllText(); break;
                case 2: shiftWordsDialog(); break;
                case 3: saveSrt(); break;
                case 4: startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT_SRT); break;
                case 5: askRecognize(); break;
                default: clearAllCues();
            }
        }, true);
    }

    private View timingGroup(String label, TextView value, boolean isStart) {
        LinearLayout g = new LinearLayout(this);
        g.setGravity(Gravity.CENTER_VERTICAL);
        g.addView(Ui.text(this, label, 13, Ui.TEXT2, false), Ui.lp(this, Ui.dp(this, 64), -2, 0, 0, 0, 0));
        g.addView(value, new LinearLayout.LayoutParams(0, -2, 1));
        TextView minus = Ui.chip(this, "−0,1 с", false, v -> nudge(isStart, -100000));
        TextView plus = Ui.chip(this, "+0,1 с", false, v -> nudge(isStart, 100000));
        g.addView(minus);
        g.addView(plus, Ui.lp(this, -2, -2, 8, 0, 0, 0));
        return g;
    }

    private void updateCaptionUi() {
        if (cueEdit == null) return;
        if (!cueEdit.hasFocus()) {
            suppressWatch = true;
            cueEdit.setText(activeCue == null ? "" : activeCue.text);
            suppressWatch = false;
        }
        cueEdit.setEnabled(activeCue != null);
        tvStart.setText(activeCue == null ? "—" : Ui.fmtPrecise(activeCue.startUs));
        tvEnd.setText(activeCue == null ? "—" : Ui.fmtPrecise(activeCue.endUs));
        if (timingCard != null) timingCard.setVisibility(activeCue == null ? View.GONE : View.VISIBLE);
    }

    private void nudge(boolean start, long delta) {
        Project.Ctx cx = activeCtx;
        if (activeCue == null || cx == null) return;
        Cue q = activeCue;
        if (start) q.startUs = Math.max(0, Math.min(q.startUs + delta, q.endUs - 200000));
        else q.endUs = Math.min(cx.len, Math.max(q.endUs + delta, q.startUs + 200000));
        long lo = cx.off + q.startUs + 1000, hi = cx.off + q.endUs - 1000;
        timeline.invalidate();
        setPos(Math.max(lo, Math.min(posUs, hi)), false);
        syncActive(true);
    }

    private void addCue() {
        Project.Ctx cx = Project.clips.isEmpty() ? null : Project.ctxAt(posUs);
        if (cx == null) {
            Toast.makeText(this, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        long local = posUs - cx.off;
        long end = Math.min(local + 2000000, cx.len);
        long start = Math.max(0, Math.min(local, end - 500000));
        Project.push();
        updateUndoUi();
        Cue q = new Cue(start, end, "Новый субтитр");
        cx.list.add(q);
        Collections.sort(cx.list, (x, y) -> Long.compare(x.startUs, y.startUs));
        timeline.invalidate();
        setPos(cx.off + start + 1000, false);
        syncActive(true);
        if (cueEdit != null) {
            cueEdit.requestFocus();
            cueEdit.selectAll();
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            im.showSoftInput(cueEdit, 0);
        }
    }

    private void splitCue() {
        Project.Ctx cx = activeCtx;
        Cue q = activeCue;
        if (cx == null || q == null) {
            Toast.makeText(this, "Поставьте линию внутрь субтитра", Toast.LENGTH_SHORT).show();
            return;
        }
        long local = posUs - cx.off;
        String[] w = q.text.trim().split("\\s+");
        if (local <= q.startUs + 200000 || local >= q.endUs - 200000 || w.length < 2) {
            Toast.makeText(this, "Нужна линия внутри субтитра и минимум два слова", Toast.LENGTH_LONG).show();
            return;
        }
        long[] ws = q.wordStarts();
        int k = 1;   // слов в первой части: те, что начались до линии
        for (int i = 0; i < ws.length; i++) if (ws[i] < local) k = i + 1;
        k = Math.max(1, Math.min(w.length - 1, k));
        Project.push();
        updateUndoUi();
        Cue n = q.splitAfterWord(k, local);
        cx.list.add(cx.list.indexOf(q) + 1, n);
        timeline.invalidate();
        syncActive(true);
    }

    /** Склеивает субтитр под линией со следующим. */
    private void mergeCue() {
        Project.Ctx cx = activeCtx;
        Cue q = activeCue;
        if (cx == null || q == null) {
            Toast.makeText(this, "Поставьте линию внутрь субтитра", Toast.LENGTH_SHORT).show();
            return;
        }
        Cue next = Cue.nextOf(cx.list, q);
        if (next == null) {
            Toast.makeText(this, "Дальше нет субтитра, с которым можно склеить", Toast.LENGTH_SHORT).show();
            return;
        }
        Project.push();
        updateUndoUi();
        q.mergeWith(next);
        cx.list.remove(next);
        timeline.invalidate();
        syncActive(true);
        scheduleAutosave();
    }

    private static String join(String[] w, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(w[i]);
        }
        return sb.toString();
    }

    private void deleteCue() {
        if (activeCtx == null || activeCue == null) return;
        Project.push();
        updateUndoUi();
        activeCtx.list.remove(activeCue);
        timeline.invalidate();
        syncActive(true);
    }

    private void clearAllCues() {
        Ui.dialog(this).setTitle("Удалить все субтитры?")
                .setPositiveButton("Удалить", (d, w) -> {
                    Ui.skipReopen();
                    Project.push();
                    updateUndoUi();
                    for (Clip c : Project.clips) c.cues.clear();
                    for (AudioItem au : Project.audios) au.cues.clear();
                    timeline.invalidate();
                    syncActive(true);
                }).setNegativeButton("Отмена", null).show();
    }

    /** Сдвигает подсветку слов у всех готовых субтитров: плюс — позже, минус — раньше. */
    private void shiftWordsDialog() {
        if (cueCount() == 0) {
            Toast.makeText(this, "Сначала создайте субтитры", Toast.LENGTH_SHORT).show();
            return;
        }
        final int[] val = {0};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(Ui.text(this, "Если выделенное слово бежит раньше голоса, сдвиньте вправо (плюс). Если отстаёт, влево.", 13, Ui.TEXT2, false));
        box.addView(Ui.sliderFmt(this, "Сдвиг", -500, 500, 0, v -> (v > 0 ? "+" : "") + v + " мс", v -> val[0] = v), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        Ui.dialog(this).setTitle("Сдвиг подсветки слов").setView(box)
                .setPositiveButton("Применить", (d, w) -> {
                    if (val[0] == 0) return;
                    Project.push();
                    long dl = val[0] * 1000L;
                    for (Clip c : Project.clips) for (Cue q : c.cues) shiftWords(q, dl);
                    for (AudioItem a : Project.audios) for (Cue q : a.cues) shiftWords(q, dl);
                    updateUndoUi();
                    syncActive(true);
                    Toast.makeText(this, "Подсветка сдвинута на " + val[0] + " мс", Toast.LENGTH_SHORT).show();
                }).setNegativeButton("Отмена", null).show();
    }

    private static void shiftWords(Cue q, long d) {
        if (q.wordStartUs == null) return;
        long prev = q.startUs;
        for (int i = 0; i < q.wordStartUs.length; i++) {
            long v = Math.max(prev, Math.min(q.endUs - 1, q.wordStartUs[i] + d));
            q.wordStartUs[i] = v;
            prev = v;
        }
    }

    /** Весь текст субтитров одним полем: быстро поправить опечатки. Строки нельзя добавлять и удалять, только менять. */
    private void editAllText() {
        final List<Cue> all = new ArrayList<>();
        for (Clip c : Project.clips) all.addAll(c.cues);
        if (all.isEmpty()) {
            Toast.makeText(this, "Субтитров пока нет", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Cue q : all) sb.append(q.text.replace('\n', ' ')).append('\n');
        final EditText et = new EditText(this);
        et.setText(sb.toString().trim());
        et.setTextColor(Ui.TEXT);
        et.setTextSize(15);
        et.setMinLines(8);
        et.setGravity(Gravity.TOP);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(Ui.text(this, "Одна строка текста = один субтитр. Меняйте слова, но не добавляйте и не удаляйте строки.", 12, Ui.TEXT2, false));
        box.addView(et, Ui.lp(this, -1, -2, 0, 6, 0, 0));
        Ui.dialog(this).setTitle("Весь текст (" + all.size() + ")").setView(box)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String[] lines = et.getText().toString().split("\n", -1);
                    int n = lines.length;
                    while (n > 0 && lines[n - 1].trim().isEmpty()) n--;
                    if (n != all.size()) {
                        Toast.makeText(this, "Число строк изменилось (" + n + " вместо " + all.size() + "), ничего не сохранила", Toast.LENGTH_LONG).show();
                        return;
                    }
                    Project.push();
                    for (int i = 0; i < n; i++) {
                        String t = lines[i].trim();
                        Cue q = all.get(i);
                        if (!t.equals(q.text.trim())) q.text = t;
                    }
                    updateUndoUi();
                    timeline.invalidate();
                    syncActive(true);
                }).setNegativeButton("Отмена", null).show();
    }

    /** Загружает субтитры из .srt: они заменяют текущие, времена считаются от начала всего видео. */
    private void importSrt(Uri u) {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            List<Cue> cues = Srt.parse(bo.toString("UTF-8"));
            if (cues.isEmpty()) {
                Toast.makeText(this, "В файле нет субтитров в формате .srt", Toast.LENGTH_LONG).show();
                return;
            }
            Project.push();
            for (Clip c : Project.clips) c.cues = new ArrayList<>();
            int placed = 0;
            for (Cue q : cues) {
                long mid = (q.startUs + q.endUs) / 2;
                long off = 0;
                for (Clip c : Project.clips) {
                    if (mid < off + c.durationUs) {
                        long s0 = Math.max(0, q.startUs - off), e0 = Math.min(c.durationUs, q.endUs - off);
                        if (e0 > s0) {
                            c.cues.add(new Cue(s0, e0, q.text));
                            placed++;
                        }
                        break;
                    }
                    off += c.durationUs;
                }
            }
            updateUndoUi();
            timeline.invalidate();
            syncActive(true);
            showPanel("captions");
            Toast.makeText(this, "Загружено строк: " + placed + " из " + cues.size(), Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Не открыть файл: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void saveMyStyle() {
        final EditText et = new EditText(this);
        et.setSingleLine();
        et.setHint("Название, например «Мой жёлтый»");
        et.setTextColor(Ui.TEXT);
        et.setHintTextColor(Ui.TEXT2);
        LinearLayout box = new LinearLayout(this);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(et, new LinearLayout.LayoutParams(-1, -2));
        Ui.dialog(this).setTitle("Сохранить стиль").setView(box)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String n = et.getText().toString().trim();
                    if (n.isEmpty()) return;
                    java.util.LinkedHashMap<String, StyleSettings> m = StyleSettings.mine(this);
                    m.put(n, style.copy());
                    StyleSettings.saveMine(this, m);
                    renderStyleTab();
                    Toast.makeText(this, "Сохранено. Долгое нажатие на стиль — удалить.", Toast.LENGTH_SHORT).show();
                }).setNegativeButton("Отмена", null).show();
    }

    private void showCueList() {
        final List<Long> times = new ArrayList<>();
        final List<String> lines = new ArrayList<>();
        long off = 0;
        for (Clip c : Project.clips) {
            for (Cue q : c.cues) {
                times.add(off + q.startUs);
                lines.add(Ui.fmtPrecise(off + q.startUs) + "   " + q.text.replace('\n', ' '));
            }
            off += c.durationUs;
        }
        for (AudioItem au : Project.audios) {
            for (Cue q : au.cues) {
                times.add(au.startUs + q.startUs);
                lines.add(Ui.fmtPrecise(au.startUs + q.startUs) + "  ♪ " + q.text.replace('\n', ' '));
            }
        }
        if (lines.isEmpty()) {
            Toast.makeText(this, "Субтитров пока нет", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] nm = new String[lines.size()];
        final String[] sb = new String[lines.size()];
        for (int i = 0; i < nm.length; i++) {
            String l = lines.get(i);
            int sp = l.indexOf("   ");
            if (sp < 0) sp = l.indexOf("  ♪ ");
            nm[i] = l.substring(sp < 0 ? 0 : sp).trim();
            sb[i] = sp < 0 ? null : l.substring(0, sp);
        }
        Ui.sheet(this, "Все субтитры (" + lines.size() + ")", null, nm, sb, null, -1, which -> {
            player.pause();
            updatePlayUi();
            setPos(times.get(which) + 1000, false);
        });
    }

    // ------------------------------------------------------------------ Стиль
    private View buildStylePanel() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        String[] tabs = {"Шаблоны", "Подсветка", "Шрифт", "Цвет", "Фон", "Обводка", "Позиция"};
        String[] r1 = {"Шаблоны", "Подсветка", "Шрифт", "Цвет"}, r2 = {"Фон", "Обводка", "Позиция"};
        col.addView(Ui.segmented(this, r1, styleTab < 4 ? styleTab : -1, k -> {
            styleTab = k;
            showPanel("style");
        }));
        col.addView(Ui.segmented(this, r2, styleTab >= 4 ? styleTab - 4 : -1, k -> {
            styleTab = 4 + k;
            showPanel("style");
        }), Ui.lp(this, -1, -2, 0, 6, 0, 0));
        styleContent = new LinearLayout(this);
        styleContent.setOrientation(LinearLayout.VERTICAL);
        col.addView(styleContent, Ui.lp(this, -1, -2, 0, 10, 0, 0));
        renderStyleTab();
        return col;
    }

    private void styleChanged() {
        style.save(this);
        stage.ov.styleChanged();
    }

    /** Меняет стиль одним шагом отмены. Если стиль остался прежним, шага нет. */
    private void editStyle(java.util.function.Consumer<StyleSettings> change) {
        StyleSettings n = style.copy();
        change.accept(n);
        if (n.same(style)) return;
        Project.push();
        style.set(n);
        updateUndoUi();
        styleChanged();
        if ("style".equals(panel)) renderStyleTab();
    }

    /** Ползунок стиля: одно движение — один шаг отмены. */
    private View styleSlider(String title, int min, int max, int val, String suffix, java.util.function.ObjIntConsumer<StyleSettings> set) {
        return Ui.slider(this, title, min, max, val, suffix, Project::beginGesture, this::endSettingsGesture, v -> {
            StyleSettings n = style.copy();
            set.accept(n, v);
            if (n.same(style)) return;
            Project.gestureStep();
            style.set(n);
            updateUndoUi();
            styleChanged();
        });
    }

    private void renderStyleTab() {
        if (styleContent == null) return;
        styleContent.removeAllViews();
        switch (styleTab) {
            case 0: {
                LinearLayout quick = new LinearLayout(this);
                quick.addView(Ui.chip(this, "Без фона", style.boxOpacity == 0, v -> editStyle(s -> s.boxOpacity = s.boxOpacity == 0 ? 60 : 0)));
                quick.addView(Ui.chip(this, "Обводка", style.outline, v -> editStyle(s -> s.outline = !s.outline)), Ui.lp(this, -2, -2, 8, 0, 0, 0));
                styleContent.addView(quick, Ui.lp(this, -2, -2, 0, 0, 0, 8));
                styleContent.addView(Ui.text(this, "Шаблоны: шрифт, цвета и подсветка слов сразу", 12, Ui.TEXT2, false));
                LinearLayout trow = new LinearLayout(this);
                for (int i = 0; i < Presets.TEMPLATE_NAMES.length; i++) {
                    final int ti = i;
                    LinearLayout card = new LinearLayout(this);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setGravity(Gravity.CENTER_HORIZONTAL);
                    StyleSettings tp = Presets.makeTemplate(style, i);
                    PresetView pv = new PresetView(this, tp, "Это слово", 1, false);
                    pv.setOnClickListener(v -> editStyle(s -> Presets.applyFull(s, Presets.makeTemplate(s, ti))));
                    card.addView(pv, new LinearLayout.LayoutParams(Ui.dp(this, 104), Ui.dp(this, 64)));
                    card.addView(Ui.text(this, Presets.TEMPLATE_NAMES[i], 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 3, 0, 0));
                    trow.addView(card, Ui.lp(this, -2, -2, 0, 4, 8, 0));
                }
                styleContent.addView(Ui.hscroll(this, trow), Ui.lp(this, -1, -2, 0, 0, 0, 6));
                styleContent.addView(Ui.text(this, "Мои стили", 12, Ui.TEXT2, false));
                LinearLayout mrow = new LinearLayout(this);
                mrow.addView(Ui.actionChip(this, R.drawable.ic_add, "Сохранить текущий", false, v -> saveMyStyle()), Ui.lp(this, -2, -2, 0, 4, 8, 0));
                for (final java.util.Map.Entry<String, StyleSettings> e : StyleSettings.mine(this).entrySet()) {
                    TextView ch = Ui.chip(this, e.getKey(), false, v -> editStyle(s -> Presets.applyFull(s, e.getValue())));
                    ch.setOnLongClickListener(v -> {
                        Ui.dialog(this).setTitle("Удалить стиль «" + e.getKey() + "»?")
                                .setPositiveButton("Удалить", (d, w) -> {
                                    java.util.LinkedHashMap<String, StyleSettings> m = StyleSettings.mine(this);
                                    m.remove(e.getKey());
                                    StyleSettings.saveMine(this, m);
                                    renderStyleTab();
                                }).setNegativeButton("Отмена", null).show();
                        return true;
                    });
                    mrow.addView(ch, Ui.lp(this, -2, -2, 0, 4, 6, 0));
                }
                styleContent.addView(Ui.hscroll(this, mrow), Ui.lp(this, -1, -2, 0, 0, 0, 6));
                styleContent.addView(Ui.text(this, "Готовые стили (только вид)", 12, Ui.TEXT2, false));
                LinearLayout row = new LinearLayout(this);
                for (int i = 0; i < Presets.NAMES.length; i++) {
                    final int pi = i;
                    LinearLayout card = new LinearLayout(this);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setGravity(Gravity.CENTER_HORIZONTAL);
                    PresetView pv = new PresetView(this, Presets.make(style, i));
                    pv.setOnClickListener(v -> editStyle(s -> Presets.apply(s, pi)));
                    card.addView(pv, new LinearLayout.LayoutParams(Ui.dp(this, 104), Ui.dp(this, 64)));
                    card.addView(Ui.text(this, Presets.NAMES[i], 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 3, 0, 0));
                    row.addView(card, Ui.lp(this, -2, -2, 0, 0, 8, 0));
                }
                styleContent.addView(Ui.hscroll(this, row));
                break;
            }
            case 1: {
                styleContent.addView(Ui.text(this, "Слово, которое сейчас звучит, выделяется в субтитре:", 12, Ui.TEXT2, false));
                LinearLayout row = new LinearLayout(this);
                for (int i = 0; i < HL_NAMES.length; i++) {
                    final int mode = i;
                    LinearLayout card = new LinearLayout(this);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setGravity(Gravity.CENTER_HORIZONTAL);
                    StyleSettings demo = style.copy();
                    demo.hlMode = mode;
                    PresetView pv = new PresetView(this, demo, "Это слово", 1, mode == style.hlMode);
                    pv.setOnClickListener(v -> editStyle(s -> s.hlMode = mode));
                    card.addView(pv, new LinearLayout.LayoutParams(Ui.dp(this, 104), Ui.dp(this, 64)));
                    card.addView(Ui.text(this, HL_NAMES[i], 12, mode == style.hlMode ? Ui.TEXT : Ui.TEXT2, mode == style.hlMode), Ui.lp(this, -2, -2, 0, 3, 0, 0));
                    row.addView(card, Ui.lp(this, -2, -2, 0, 0, 8, 0));
                }
                styleContent.addView(Ui.hscroll(this, row), Ui.lp(this, -1, -2, 0, 8, 0, 0));
                if (style.hlMode != 0 && style.hlMode != 5) {
                    styleContent.addView(Ui.text(this, "Цвет подсветки", 13, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 10, 0, 0));
                    styleContent.addView(Ui.swatches(this, style.hlColor, c -> editStyle(s -> s.hlColor = c)), Ui.lp(this, -1, -2, 0, 6, 0, 0));
                }
                break;
            }
            case 2: {
                List<String[]> all = new ArrayList<>();
                for (String[] f : FONTS) all.add(f);
                File[] files = new File(getFilesDir(), "fonts").listFiles();
                if (files != null) for (File f : files) all.add(new String[]{f.getName(), "file:" + f.getAbsolutePath()});
                List<View> ft = new ArrayList<>();
                for (final String[] f : all) {
                    LinearLayout t = Ui.tile(this, 0, "Аа", f[0], f[1].equals(style.family), v -> editStyle(s -> s.family = f[1]));
                    StyleSettings tmp = new StyleSettings();
                    tmp.family = f[1];
                    tmp.bold = false;
                    ((TextView) t.getChildAt(0)).setTypeface(SubtitleRenderer.typeface(tmp));
                    ft.add(t);
                }
                ft.add(Ui.tile(this, R.drawable.ic_add, null, "Свой шрифт", false, v -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                    startActivityForResult(i, REQ_FONT);
                }));
                styleContent.addView(Ui.grid(this, 3, ft));
                LinearLayout bi = new LinearLayout(this);
                LinearLayout tb = Ui.tile(this, 0, "Ж", "Жирный", style.bold, v -> editStyle(s -> s.bold = !s.bold));
                ((TextView) tb.getChildAt(0)).setTypeface(Typeface.DEFAULT_BOLD);
                LinearLayout ti = Ui.tile(this, 0, "К", "Курсив", style.italic, v -> editStyle(s -> s.italic = !s.italic));
                ((TextView) ti.getChildAt(0)).setTypeface(Typeface.defaultFromStyle(Typeface.ITALIC));
                bi.addView(tb, Ui.lp(this, 0, -2, 0, 0, 0, 0, 1f));
                bi.addView(ti, Ui.lp(this, 0, -2, 6, 0, 0, 0, 1f));
                styleContent.addView(bi, Ui.lp(this, -1, -2, 0, 8, 0, 0));
                styleContent.addView(styleSlider("Размер текста (% высоты кадра)", 2, 16, Math.round(style.sizePct), "%", (s, v) -> s.sizePct = v), Ui.lp(this, -1, -2, 0, 6, 0, 0));
                break;
            }
            case 3:
                styleContent.addView(Ui.text(this, "Цвет текста", 13, Ui.TEXT2, false));
                styleContent.addView(Ui.swatches(this, style.textColor, c -> editStyle(s -> s.textColor = c)), Ui.lp(this, -1, -2, 0, 6, 0, 0));
                break;
            case 4:
                styleContent.addView(Ui.text(this, "Цвет плашки под текстом (перечёркнутый — без фона)", 13, Ui.TEXT2, false));
                styleContent.addView(Ui.swatches(this, style.boxOpacity == 0 ? 0 : style.boxColor, true, () -> editStyle(s -> s.boxOpacity = 0), c -> editStyle(s -> {
                    s.boxColor = c;
                    if (s.boxOpacity == 0) s.boxOpacity = 60;
                })), Ui.lp(this, -1, -2, 0, 6, 0, 0));
                styleContent.addView(styleSlider("Непрозрачность плашки (0 — без фона)", 0, 100, style.boxOpacity, "%", (s, v) -> s.boxOpacity = v), Ui.lp(this, -1, -2, 0, 8, 0, 0));
                break;
            case 5: {
                styleContent.addView(Ui.text(this, "Цвет обводки (перечёркнутый — без обводки)", 13, Ui.TEXT2, false));
                styleContent.addView(Ui.swatches(this, style.outline ? style.outlineColor : 0, true, () -> editStyle(s -> s.outline = false), c -> editStyle(s -> {
                    s.outlineColor = c;
                    s.outline = true;
                })), Ui.lp(this, -1, -2, 0, 6, 0, 0));
                break;
            }
            default: {
                styleContent.addView(Ui.text(this, "Тяните субтитр пальцем по видео. Двумя пальцами — размер и поворот, как в сторис.", 12, Ui.TEXT2, false));
                String[] names = {"Сверху", "По центру", "Снизу", "Сбросить"};
                int[] icons = {R.drawable.ic_up, R.drawable.ic_record, R.drawable.ic_down, R.drawable.ic_undo};
                int[] vals = {12, 50, 80, -1};
                List<View> pt = new ArrayList<>();
                for (int i = 0; i < names.length; i++) {
                    final int val = vals[i];
                    boolean sel = val >= 0 && Math.abs(style.posPct - val) < 3 && style.posXPct == 50;
                    pt.add(Ui.tile(this, icons[i], null, names[i], sel, v -> editStyle(s -> {
                        if (val < 0) {
                            s.posPct = 80;
                            s.rotDeg = 0;
                        } else s.posPct = val;
                        s.posXPct = 50;
                    })));
                }
                styleContent.addView(Ui.grid(this, 4, pt), Ui.lp(this, -1, -2, 0, 8, 0, 0));
                styleContent.addView(styleSlider("По горизонтали", 0, 100, style.posXPct, "%", (s, v) -> s.posXPct = v), Ui.lp(this, -1, -2, 0, 6, 0, 0));
                styleContent.addView(styleSlider("По вертикали", 0, 100, style.posPct, "%", (s, v) -> s.posPct = v), Ui.lp(this, -1, -2, 0, 4, 0, 0));
                styleContent.addView(styleSlider("Поворот", -180, 180, style.rotDeg, "°", (s, v) -> s.rotDeg = v), Ui.lp(this, -1, -2, 0, 4, 0, 0));
                styleContent.addView(styleSlider("Максимальная ширина", 40, 100, style.maxWidthPct, "%", (s, v) -> s.maxWidthPct = v), Ui.lp(this, -1, -2, 0, 4, 0, 0));
            }
        }
    }

    /** Карточка шаблона: тот же рендерер, что и в видео. */
    static class PresetView extends View {
        private final StyleSettings st;
        private final String text;
        private final int active;
        private final boolean selected;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        PresetView(Context c, StyleSettings s) {
            this(c, s, "Привет", -1, false);
        }

        PresetView(Context c, StyleSettings s, String text, int active, boolean selected) {
            super(c);
            st = s;
            this.text = text;
            this.active = active;
            this.selected = selected;
            st.sizePct = active >= 0 ? 17 : 20;
            st.posPct = 50;
            st.posXPct = 50;
            st.rotDeg = 0;
            st.maxWidthPct = 96;
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float r = Ui.dp(getContext(), 16);
            p.setShader(new LinearGradient(0, 0, w, h, 0xFF5B7BA8, 0xFF2B3550, Shader.TileMode.CLAMP));
            cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            p.setShader(null);
            SubtitleRenderer.Result res = SubtitleRenderer.render(text, st, (int) w, (int) h, active);
            if (res != null) {
                cv.drawBitmap(res.bmp, res.x, res.y, null);
                res.bmp.recycle();
            }
            if (selected) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dp(getContext(), 2.5f));
                p.setColor(Ui.ACCENT);
                cv.drawRoundRect(new RectF(2, 2, w - 2, h - 2), r, r, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
    }

    // ====================================================================================
    // Файлы и импорт
    // ====================================================================================
    /** Выбор источника: галерея (фото и видео телефона) или файлы (любые форматы, в том числе MOV с iPhone, AVI, MKV). */
    private void pickSource(final boolean overlay) {
        if (!overlay) {
            Ui.sheet(this, "Добавить", new int[]{R.drawable.ic_video, R.drawable.ic_photo, R.drawable.ic_folder},
                    new String[]{"Видео", "Фото", "Файлы"},
                    new String[]{"Из галереи, в конец проекта", "Одно или несколько, после текущей части", "Любые форматы: MOV с iPhone, AVI, MKV, HEIC… Если файла нет в галерее — ищите здесь"},
                    null, -1, k -> {
                        if (k == 0) openGallery(false);
                        else if (k == 1) pickPhotos();
                        else openFiles(false);
                    });
            return;
        }
        Ui.sheet(this, "Видео для окошка",
                new int[]{R.drawable.ic_video, R.drawable.ic_folder},
                new String[]{"Галерея", "Файлы"},
                new String[]{"Видео с телефона", "Любые форматы: MOV с iPhone, AVI, MKV, WMV… Если файла нет в галерее — ищите здесь"},
                null, -1, k -> {
                    if (k == 0) openGallery(overlay);
                    else openFiles(overlay);
                });
    }

    private void openGallery(boolean overlay) {
        Intent i;
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            i = new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES);
            i.setType("video/*");
            if (!overlay) i.putExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX, android.provider.MediaStore.getPickImagesMaxLimit());
        } else {
            i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("video/*");
            if (!overlay) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            i = Intent.createChooser(i, "Выберите видео");
        }
        try {
            startActivityForResult(i, overlay ? REQ_OVERLAY : REQ_VIDEO);
        } catch (Throwable t) {
            openFiles(overlay);
        }
    }

    /** Файловый выбор без фильтра по типу: файлы с iPhone часто приходят с неизвестным типом и иначе были бы серыми. */
    private void openFiles(boolean overlay) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        if (!overlay) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(i, overlay ? REQ_OVERLAY : REQ_VIDEO);
        } catch (Throwable t) {
            Toast.makeText(this, "Не удалось открыть выбор файлов", Toast.LENGTH_LONG).show();
        }
    }

    private void pickPhotos() {
        Intent i;
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            i = new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*")
                    .putExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX, android.provider.MediaStore.getPickImagesMaxLimit());
        } else {
            i = Intent.createChooser(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), "Выберите фото");
        }
        try {
            startActivityForResult(i, REQ_PHOTO);
        } catch (Throwable t) {
            openFiles(false);
        }
    }

    /** Копирует и читает фото в фоне, затем ставит их после части под линией — одним шагом отмены. */
    private void importPhotos(final List<Uri> uris) {
        if (uris.isEmpty() || busyElsewhere()) return;
        player.pause();
        updatePlayUi();
        showProgress("Добавляю фото");
        final Cancel cn = cancel;
        pool.submit(() -> {
            final List<Clip> got = new ArrayList<>();
            String err = null;
            try {
                for (int k = 0; k < uris.size(); k++) {
                    progress("Фото " + (k + 1) + " из " + uris.size(), k / (float) uris.size());
                    String nm = nameOf(uris.get(k));
                    try {
                        got.add(PhotoStore.add(this, uris.get(k), nm, cn));
                    } catch (CancellationException e) {
                        throw e;
                    } catch (Throwable t) {
                        if (err == null) err = "«" + nm + "»: " + t.getMessage();
                    }
                }
                cn.check();
            } catch (Throwable t) {
                for (Clip c : got) PhotoStore.file(c.uri).delete();
                fail(t);
                return;
            }
            hideProgress();
            final String e = err;
            ui.post(() -> {
                if (isDestroyed()) return;   // файлы без проекта уберёт уборка при следующем запуске
                insertPhotos(got);
                if (e != null) Ui.dialog(this).setTitle("Не все фото открылись").setMessage(e).setPositiveButton("Понятно", null).show();
            });
        });
    }

    private void insertPhotos(List<Clip> photos) {
        if (photos.isEmpty()) return;
        Project.push();
        int at = clipIndexAtPos() + 1;   // пустой проект: −1 + 1
        Project.clips.addAll(at, photos);
        posUs = offsetOf(photos.get(0)) + 1000;
        onClipsChanged();
        if (!"video".equals(panel)) showPanel("video");
    }

    private void pickOverlay() { pickSource(true); }

    private void pickVideo() { pickSource(false); }

    /** Журнал открытия видео: показывается при ошибке, чтобы было видно, на каком шаге и почему. */
    private final StringBuilder openLog = new StringBuilder();
    private volatile String openStep = "";
    private long openT0;

    private void step(String s) {
        openStep = s;
        synchronized (openLog) {
            openLog.append(String.format(java.util.Locale.ROOT, "%5.1f с  ", (android.os.SystemClock.elapsedRealtime() - openT0) / 1000f)).append(s).append('\n');
        }
        PerfMon.event("Открытие: " + s);
        if (workDlg != null && "Открываю видео".equals(workTitle)) progress(s, -1f);
    }

    /** Сведения о файле от системы: имя, размер, тип — для текста ошибки. */
    private String fileFacts(Uri u) {
        StringBuilder b = new StringBuilder();
        b.append("Файл: ").append(nameOf(u)).append('\n');
        try (Cursor cur = getContentResolver().query(u, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex(OpenableColumns.SIZE);
                if (i >= 0 && !cur.isNull(i)) b.append("Размер: ").append(cur.getLong(i) >> 20).append(" МБ\n");
            }
        } catch (Throwable ignored) {
        }
        String t = null;
        try { t = getContentResolver().getType(u); } catch (Throwable ignored) { }
        b.append("Тип: ").append(t == null ? "неизвестен" : t).append('\n');
        b.append("Источник: ").append(u.getScheme()).append("://").append(u.getAuthority()).append('\n');
        try {
            android.media.MediaExtractor ex = new android.media.MediaExtractor();
            ex.setDataSource(this, u, null);
            for (int i = 0; i < ex.getTrackCount(); i++) b.append("Дорожка ").append(i + 1).append(": ").append(Media.describe(ex.getTrackFormat(i))).append('\n');
            ex.release();
        } catch (Throwable e) {
            b.append("Дорожки: система не смогла прочитать контейнер (").append(e.getClass().getSimpleName()).append(")\n");
        }
        return b.toString();
    }

    /**
     * Открывает выбранные видео с окном прогресса. Работает в отдельном потоке (не ждёт других задач),
     * каждый шаг виден на экране; если шаг идёт дольше 25 с, считаем, что телефон завис на этом файле.
     */
    private void importVideos(final List<Uri> uris) {
        if (uris.isEmpty()) {
            Ui.dialog(this).setTitle("Видео не выбрано")
                    .setMessage("Окно выбора закрылось, не вернув файл. Так бывает, если файл ещё не скачан из облака (Google Фото, Диск) или приложение-галерея не отдаёт его. Попробуйте «Добавить видео → Файлы» и выберите файл в папке «Загрузки».")
                    .setPositiveButton("Понятно", null).show();
            return;
        }
        player.pause();
        updatePlayUi();
        showProgress("Открываю видео");
        final Cancel cn = cancel;
        synchronized (openLog) { openLog.setLength(0); }
        openT0 = android.os.SystemClock.elapsedRealtime();
        final Thread th = new Thread(() -> {
            final List<Clip> loaded = new ArrayList<>();
            final List<Uri> bad = new ArrayList<>();
            final StringBuilder why = new StringBuilder();
            final StringBuilder facts = new StringBuilder();
            for (int k = 0; k < uris.size() && !cn.flag; k++) {
                Uri u = uris.get(k);
                String tag = uris.size() > 1 ? (k + 1) + "/" + uris.size() + " · " : "";
                try {
                    step(tag + "Читаю «" + nameOf(u) + "»");
                    String nm = nameOf(u);
                    Clip c = PhotoStore.isImage(this, u, nm) ? PhotoStore.add(this, u, nm, cn) : loadClip(u);
                    loaded.add(c);
                    step(tag + "Готово: " + c.rawW + "×" + c.rawH + ", " + Ui.fmtClock(c.durationUs));
                } catch (Throwable t) {
                    bad.add(u);
                    String m = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                    step(tag + "Ошибка: " + m);
                    if (why.length() == 0) {
                        why.append(m);
                        facts.append(fileFacts(u));
                    }
                }
            }
            hideProgress();
            ui.post(() -> {
                if (!loaded.isEmpty()) addLoaded(loaded);
                if (!bad.isEmpty()) showOpenError(bad, why.toString(), facts.toString(), false);
            });
        }, "open-video");
        th.start();
        // сторож: если шаг не меняется 25 с — сообщаем, на чём завис
        ui.postDelayed(new Runnable() {
            String last = "";
            int same;
            @Override public void run() {
                if (!th.isAlive()) return;
                if (openStep.equals(last)) same++;
                else { same = 0; last = openStep; }
                if (same >= 5) {
                    cn.flag = true;
                    th.interrupt();
                    hideProgress();
                    final List<Uri> all = new ArrayList<>(uris);
                    showOpenError(all, "телефон завис на шаге «" + last + "» больше 25 секунд", fileFacts(all.get(0)), false);
                    return;
                }
                ui.postDelayed(this, 5000);
            }
        }, 5000);
    }

    private void showOpenError(final List<Uri> bad, String why, String facts, final boolean overlay) {
        String names = nameOf(bad.get(0)) + (bad.size() > 1 ? " и ещё " + (bad.size() - 1) : "");
        String log;
        synchronized (openLog) { log = openLog.toString(); }
        final String details = "Причина: " + why + "\n\n" + facts + "\nШаги:\n" + log;
        boolean conv = Convert.available();
        AlertDialog.Builder b = Ui.dialog(this).setTitle("Не открылось «" + names + "»")
                .setMessage(details + (conv ? "\nМожно перевести файл в обычный MP4 встроенным FFmpeg (оригинал не меняется)." : ""))
                .setNeutralButton("Копировать", (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Mariko", details));
                    Toast.makeText(this, "Подробности скопированы — пришлите их", Toast.LENGTH_SHORT).show();
                });
        if (conv) b.setPositiveButton("Перевести в MP4", (d, w) -> convertAndImport(bad, overlay)).setNegativeButton("Отмена", null);
        else b.setPositiveButton("Понятно", null);
        b.show();
    }

    private void addLoaded(List<Clip> loaded) {
        Project.push();
        boolean wasEmpty = Project.clips.isEmpty();
        Project.clips.addAll(loaded);
        if (wasEmpty) posUs = 0;
        onClipsChanged();
        if (app.autoRecognize) recognize(false);
        else hint("hintAuto", "Нажмите «Авто» внизу — субтитры создадутся сами");
    }

    private void convertAndImport(final List<Uri> uris, final boolean overlay) {
        if (busyElsewhere()) return;
        showProgress("Создание MP4 из видео");
        final Cancel cn = cancel;
        pool.submit(() -> {
            final List<Clip> loaded = new ArrayList<>();
            String err = null;
            for (int i = 0; i < uris.size(); i++) {
                Uri u = uris.get(i);
                final String tag = uris.size() > 1 ? (i + 1) + "/" + uris.size() + ": " : "";
                try {
                    long pt = PerfMon.begin("FFmpeg: " + nameOf(u));
                    File f = Convert.convert(this, u, cn, (m, fr) -> progress(tag + m, fr));
                    PerfMon.end(pt, "FFmpeg, файл " + (f.length() >> 20) + " МБ");
                    final Uri fu = Uri.fromFile(f);
                    final String nm = nameOf(u);
                    if (overlay) {
                        ui.post(() -> addOverlay(fu, nm));
                    } else {
                        Clip c = loadClip(fu);
                        c.name = nm;
                        loaded.add(c);
                    }
                } catch (java.util.concurrent.CancellationException ce) {
                    err = null;
                    break;
                } catch (Throwable t) {
                    err = t.getMessage();
                    PerfMon.event("FFmpeg ошибка: " + t);
                }
            }
            hideProgress();
            final String e = err;
            ui.post(() -> {
                if (!loaded.isEmpty()) addLoaded(loaded);
                if (e != null) Ui.dialog(this).setTitle("Не получилось перевести видео").setMessage(e).setPositiveButton("Понятно", null).show();
            });
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_VIDEO || req == REQ_PHOTO) {
            final List<Uri> uris = new ArrayList<>();
            ClipData cd = data.getClipData();
            if (cd != null) for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            for (Uri pu : uris) {
                try {
                    getContentResolver().takePersistableUriPermission(pu, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Throwable ignored) {
                }
            }
            // из «Файлов» могут прийти и фото
            boolean photos = !uris.isEmpty();
            for (Uri pu : uris) photos &= PhotoStore.isImage(this, pu, nameOf(pu));
            if (photos) importPhotos(uris); else importVideos(uris);
        } else if (req == REQ_MUSIC && data.getData() != null) {
            try {
                getContentResolver().takePersistableUriPermission(data.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {
            }
            addAudio(data.getData(), nameOf(data.getData()), false);
        } else if (req == REQ_OVERLAY && data.getData() != null) {
            try {
                getContentResolver().takePersistableUriPermission(data.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {
            }
            addOverlay(data.getData(), nameOf(data.getData()));
        } else if (req == REQ_STICKER && data.getData() != null) {
            // копирование и проверка GIF могут занять секунды — не на главном потоке
            final Uri su = data.getData();
            final android.content.Context app = getApplicationContext();
            pool.submit(() -> {
                final String key = StickerStore.importUri(app, su);
                ui.post(() -> {
                    if (isDestroyed()) return;
                    if (key == null) Toast.makeText(this, "Не удалось открыть картинку", Toast.LENGTH_LONG).show();
                    else {
                        stickerPack = StickerStore.PACK_NAMES.length;
                        addSticker(key);
                    }
                });
            });
        } else if (req == REQ_SAVE_VIDEO && data.getData() != null) {
            doExport(data.getData(), null);
        } else if (req == REQ_SAVE_SRT && data.getData() != null) {
            try (OutputStream os = getContentResolver().openOutputStream(data.getData(), "w")) {
                os.write(CueBuilder.toSrt(globalCues()).getBytes("UTF-8"));
                Toast.makeText(this, "Субтитры сохранены", Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this, "Ошибка: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else if (req == REQ_FONT && data.getData() != null) {
            importFont(data.getData());
        } else if (req == REQ_IMPORT_SRT && data.getData() != null) {
            importSrt(data.getData());
        }
    }

    private String nameOf(Uri u) {
        try (Cursor cur = getContentResolver().query(u, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0 && cur.getString(i) != null) return cur.getString(i);
            }
        } catch (Throwable ignored) {
        }
        String p = u.getLastPathSegment();
        return p == null ? "файл" : p;
    }

    private static long num(String s, long def) {
        try { return s == null ? def : Long.parseLong(s.trim()); } catch (Throwable t) { return def; }
    }

    /**
     * Открывает видео. Сначала проверяем через MediaExtractor, что телефон сможет его декодировать
     * (MOV, MKV, WebM, Dolby Vision, HDR…), затем берём сведения и превью. Если какое-то поле
     * MediaMetadataRetriever не отдаёт (бывает у MOV), подставляем данные из MediaExtractor.
     */
    private Clip loadClip(Uri u) throws Exception {
        step("Проверяю формат и декодер");
        Media.Info pi = Media.probe(this, u);
        step("Формат подходит, беру кадр для превью");
        {
            Clip c = new Clip();
            c.uri = u;
            c.name = nameOf(u);
            c.durationUs = pi.durUs;
            if (c.durationUs <= 0) throw new Exception("не удалось узнать длину видео");
            c.srcDurUs = c.durationUs;
            c.rawW = pi.w;
            c.rawH = pi.h;
            c.rot = ((pi.rot % 360) + 360) % 360;
            c.hasAudio = pi.audio;
            // свой декодер с ограничением по времени: системный MediaMetadataRetriever зависал на видео с iPhone
            c.thumb = FrameGrab.one(this, u, Math.min(500000L, c.durationUs / 2), 200);
            if (c.thumb == null) {
                c.thumb = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888);
                c.thumb.eraseColor(0xFF333344);
            }
            PerfMon.event("Видео " + c.rawW + "×" + c.rawH + ", " + Ui.fmtClock(c.durationUs));
            return c;
        }
    }

    private void importFont(Uri uri) {
        try {
            String name = nameOf(uri).replaceAll("[^\\p{L}\\p{N} ._-]", "_");
            File dir = new File(getFilesDir(), "fonts");
            dir.mkdirs();
            File f = new File(dir, name);
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[1 << 15];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            try {
                Typeface.createFromFile(f);
            } catch (Throwable t) {
                f.delete();
                throw new Exception("это не шрифт TTF/OTF");
            }
            editStyle(s -> s.family = "file:" + f.getAbsolutePath());
            styleChanged();   // файл с тем же именем мог замениться: стиль прежний, а вид другой
            if ("style".equals(panel)) renderStyleTab();
        } catch (Throwable t) {
            Toast.makeText(this, "Не удалось добавить шрифт: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ====================================================================================
    // Прогресс, распознавание, экспорт
    // ====================================================================================
    /** Не начинать вторую долгую работу, пока первая доделывается в фоне после закрытого экрана. */
    private boolean busyElsewhere() {
        String j = runningJob;
        if (j == null || workRunning) return false;
        Toast.makeText(this, "Ещё идёт фоновая работа: «" + j + "». Дождитесь уведомления о завершении.", Toast.LENGTH_LONG).show();
        return true;
    }

    private void showProgress(String title) {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                && !getSharedPreferences("app", MODE_PRIVATE).getBoolean("notifAsked", false)) {
            getSharedPreferences("app", MODE_PRIVATE).edit().putBoolean("notifAsked", true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 9);
        }
        workRunning = true;
        runningJob = title;
        int icon = title.startsWith("Создание") ? R.drawable.ic_export : R.drawable.ic_mic;
        cancel = new Cancel();
        final Cancel cn = cancel;
        workTitle = title;
        workDlg = WorkDialog.show(this, title, icon, () -> cn.flag = true);
        workDlg.update("Подготовка…", -1f);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Work.start(this, title);
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "autosubs:work");
            wake.acquire(3 * 60 * 60 * 1000L);
        } catch (Throwable ignored) {
        }
    }

    private void progress(final String msg, final float frac) {
        ui.post(() -> {
            if (workDlg != null) {
                workDlg.update(msg, frac);
                workDlg.setBadge(workTitle.startsWith("Создание") || SpeechEngine.lastEngine.isEmpty() ? "" : (SpeechEngine.lastEngine.equals("GigaAM") ? "Точная модель GigaAM" : "Быстрая модель Vosk"));
            }
            Work.update(this, workTitle, msg, frac);
        });
    }

    private void hideProgress() {
        ui.post(this::releaseWorkResources);
    }

    /**
     * Закрывает окно прогресса, уведомление, WakeLock. Вызывается и из hideProgress, и напрямую из onDestroy:
     * раньше при закрытии экрана во время работы отложенный вызов терялся и WakeLock держался до 3 часов.
     */
    private void releaseWorkResources() {
        boolean wasRunning = workRunning;
        workRunning = false;
        runningJob = null;
        try { if (workDlg != null) workDlg.dismiss(); } catch (Throwable ignored) { }
        workDlg = null;
        if (destroyed && wasRunning) {
            // работа закончилась уже без экрана: результат (субтитры и т.п.) сохраняем в черновик
            try { Drafts.save(getApplicationContext(), posUs); } catch (Throwable ignored) { }
        }
        Work.stop(this);
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); } catch (Throwable ignored) { }
        try {
            if (wake != null && wake.isHeld()) wake.release();
        } catch (Throwable ignored) {
        }
        wake = null;
    }

    private void fail(final Throwable t) {
        hideProgress();
        t.printStackTrace();
        if (t instanceof CancellationException) {
            ui.post(() -> Toast.makeText(this, "Отменено", Toast.LENGTH_SHORT).show());
            return;
        }
        final String msg = t.getClass().getSimpleName() + ": " + t.getMessage();
        ui.post(() -> Ui.dialog(this).setTitle("Ошибка").setMessage(msg).setPositiveButton("OK", null).show());
    }

    private int cueCount() {
        int n = 0;
        for (Clip c : Project.clips) n += c.cues.size();
        for (AudioItem a : Project.audios) n += a.cues.size();
        return n;
    }

    /** «Авто»: если субтитры уже есть — спрашиваем, что делать. */
    private void askRecognize() {
        if (Project.clips.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            pickVideo();
            return;
        }
        boolean anyEmpty = false;
        for (Clip c : Project.clips) if (c.cues.isEmpty()) anyEmpty = true;
        if (cueCount() == 0) {
            recognize(true);
            return;
        }
        if (anyEmpty) {
            Ui.dialog(this).setTitle("Субтитры уже есть")
                    .setMessage("Создать только для частей без субтитров или заменить все?")
                    .setPositiveButton("Только новые", (d, w) -> { Ui.skipReopen(); recognize(false); })
                    .setNeutralButton("Заменить все", (d, w) -> { Ui.skipReopen(); recognize(true); })
                    .setNegativeButton("Отмена", null).show();
        } else {
            Ui.dialog(this).setTitle("Заменить субтитры?")
                    .setMessage("Текущие субтитры (и ваши правки) будут созданы заново. Можно отменить стрелкой вверху.")
                    .setPositiveButton("Заменить", (d, w) -> { Ui.skipReopen(); recognize(true); })
                    .setNegativeButton("Отмена", null).show();
        }
    }

    /** @param replaceAll true — пересоздать для всех частей, false — только для тех, где субтитров ещё нет */
    private void recognize(final boolean replaceAll) {
        if (Project.clips.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        if (offerModel(() -> doRecognize(replaceAll))) return;
        doRecognize(replaceAll);
    }

    /** Если выбрана точная модель, а она не скачана — предлагает скачать (один раз). Возвращает true, если показала вопрос. */
    private boolean offerModel(final Runnable proceed) {
        if (!SpeechEngine.gigaPreferred(this) || ModelStore.installed(this)) return false;
        final android.content.SharedPreferences sp = getSharedPreferences("speech", MODE_PRIVATE);
        if (sp.getBoolean("skip_offer", false)) return false;
        Ui.dialog(this).setTitle("Точная модель не скачана")
                .setMessage("Сейчас распознаёт быстрая модель: она чаще ошибается и не ставит знаки препинания. Точную GigaAM (≈225 МБ) достаточно скачать один раз, потом интернет не нужен.")
                .setPositiveButton("Скачать", (d, w) -> startActivity(new Intent(this, SettingsActivity.class)))
                .setNeutralButton("Пока быстрой", (d, w) -> proceed.run())
                .setNegativeButton("Не спрашивать", (d, w) -> {
                    sp.edit().putBoolean("skip_offer", true).apply();
                    proceed.run();
                }).show();
        return true;
    }

    private void doRecognize(final boolean replaceAll) {
        if (busyElsewhere()) return;
        if (Project.clips.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<Clip> todo = new ArrayList<>();
        for (Clip c : Project.clips) if (!c.photo && (replaceAll || c.cues.isEmpty())) todo.add(c);
        if (todo.isEmpty()) {
            if (videoAt(0) == null) Toast.makeText(this, "В проекте только фото: распознавать нечего", Toast.LENGTH_LONG).show();
            return;
        }
        player.pause();
        updatePlayUi();
        hideKeyboard();
        if (cueCount() > 0) {
            Project.push();
            updateUndoUi();
        }
        showProgress("Распознавание речи");
        final Cancel cn = cancel;
        final int maxChars = app.maxChars;
        pool.submit(() -> {
            try {
                for (int i = 0; i < todo.size(); i++) {
                    final Clip cl = todo.get(i);
                    final String tag = todo.size() > 1 ? "Часть " + (i + 1) + "/" + todo.size() + ": " : "";
                    progress(tag + "извлекаю звук…", 0f);
                    long pt0 = PerfMon.begin("Извлечение звука, часть " + (i + 1));
                    AudioDecoder.ensureClipPcm(this, cl, cn);
                    PerfMon.end(pt0, "Извлечение звука" + PerfMon.speed(cl.durationUs, pt0));
                    long pt = PerfMon.begin("Распознавание (" + SpeechEngine.modelTitle(this) + ")");
                    final List<Cue> cues = SpeechEngine.transcribe(this, cl.pcm, cn, maxChars, (msg, f) -> progress(tag + msg, f));
                    PerfMon.end(pt, "Распознавание: " + cues.size() + " субтитров" + PerfMon.speed(cl.durationUs, pt));
                    ui.post(() -> cl.cues = cues);
                }
                hideProgress();
                ui.post(() -> {
                    int n = 0;
                    long first = -1;
                    long off = 0;
                    for (Clip c : Project.clips) {
                        if (first < 0 && !c.cues.isEmpty()) first = off + c.cues.get(0).startUs;
                        n += c.cues.size();
                        off += c.durationUs;
                    }
                    timeline.invalidate();
                    if (first >= 0) setPos(first + 1000, false);
                    syncActive(true);
                    Toast.makeText(this, n == 0 ? "Речь не найдена" : "Готово: строк " + n + ". Проверьте и поправьте.", Toast.LENGTH_LONG).show();
                    if (n > 0) hint("hintDrag", "Субтитр можно двигать пальцем по видео, а двумя пальцами — менять размер и поворот.");
                });
            } catch (Throwable t) {
                fail(t);
            }
        });
    }

    private List<Cue> globalCues() {
        List<Cue> out = new ArrayList<>();
        long off = 0;
        for (Clip c : Project.clips) {
            for (Cue q : c.cues) {
                if (Project.subOverride(Project.audios, off + (q.startUs + q.endUs) / 2) != null) continue;
                out.add(new Cue(off + q.startUs, off + q.endUs, q.text));
            }
            off += c.durationUs;
        }
        for (AudioItem a : Project.audios) {
            if (!a.subs) continue;
            for (Cue q : a.cues) out.add(new Cue(a.startUs + q.startUs, a.startUs + q.endUs, q.text));
        }
        Collections.sort(out, (x, y) -> Long.compare(x.startUs, y.startUs));
        return out;
    }

    private void saveSrt() {
        if (globalCues().isEmpty()) {
            Toast.makeText(this, "Нет субтитров", Toast.LENGTH_SHORT).show();
            return;
        }
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/x-subrip").putExtra(Intent.EXTRA_TITLE, "subtitles.srt"), REQ_SAVE_SRT);
    }

    /** Компактные плитки выбора в окне сохранения. */
    private void exportTiles(LinearLayout box, String title, String[] names, String[] subs, int sel, Ui.IntCb cb) {
        box.addView(Ui.text(this, title, 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 10, 0, 6));
        List<View> ts = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            ts.add(Ui.miniTile(this, names[i], subs == null ? null : subs[i], i == sel, v -> cb.on(k)));
        }
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < ts.size(); i++) row.addView(ts.get(i), Ui.lp(this, 0, -2, i == 0 ? 0 : 6, 0, 0, 0, 1f));
        box.addView(row);
    }

    /** Допуск, в пределах которого точка громкости считается «под курсором». */
    private static final long KEY_TOL_US = 150_000;
    private boolean keyPushed;

    /** Точки громкости дорожки: ставятся и меняются в месте курсора, линия видна на таймлайне. */
    private void buildVolumeKeys(LinearLayout col, final AudioItem a) {
        buildVolumeKeys(col, a, "Точки громкости");
    }

    private void buildVolumeKeys(LinearLayout col, final AudioItem a, String title) {
        col.addView(section(title));
        final long total = Project.total();
        final long local = posUs - a.startUs;
        boolean inside = posUs >= a.startUs && posUs < a.endUs(total);
        keyPushed = false;
        if (!inside) {
            col.addView(Ui.text(this, "Поставьте курсор на дорожку, чтобы добавить точку. Точек: " + a.kfT.length + ".", 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 4, 0, 0));
        } else {
            final int near = a.keyNear(local, KEY_TOL_US);
            int cur = Math.round(AudioItem.keyGain(a.kfT, a.kfV, local) * 100);
            col.addView(Ui.slider(this, near >= 0 ? "Громкость в точке" : "Новая точка у курсора", 0, 100, cur, "%", v -> {
                long here = posUs - a.startUs;   // курсор мог сдвинуться, пока панель открыта
                if (posUs < a.startUs || posUs >= a.endUs(Project.total())) return;
                if (!keyPushed) { Project.push(); keyPushed = true; updateUndoUi(); }
                a.setKey(here, v, KEY_TOL_US);
                timeline.invalidate();
                scheduleAutosave();
            }), Ui.lp(this, -1, -2, 0, 4, 0, 0));
            LinearLayout row = new LinearLayout(this);
            if (near >= 0) {
                row.addView(Ui.actionChip(this, R.drawable.ic_delete, "Удалить точку", true, v -> {
                    Project.push();
                    a.removeKey(a.keyNear(posUs - a.startUs, KEY_TOL_US));
                    updateUndoUi(); timeline.invalidate(); scheduleAutosave();
                    showPanel("sound");
                }), Ui.lp(this, -2, -2, 0, 0, 8, 0));
            }
            if (a.hasKeys()) {
                row.addView(Ui.actionChip(this, R.drawable.ic_undo, "Убрать все (" + a.kfT.length + ")", false, v -> {
                    Project.push();
                    a.kfT = new long[0]; a.kfV = new int[0];
                    updateUndoUi(); timeline.invalidate(); scheduleAutosave();
                    showPanel("sound");
                }));
            }
            if (row.getChildCount() > 0) col.addView(row, Ui.lp(this, -2, -2, 0, 6, 0, 0));
        }
        col.addView(Ui.text(this, "Сдвиньте курсор и поставьте ещё точку — громкость между точками меняется плавно. Точку на таймлайне можно тянуть пальцем: вбок — время, вверх-вниз — громкость.", 11, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 4, 0, 0));
    }

    private static int fadeIdx(long[] vals, long v) {
        for (int i = 0; i < vals.length; i++) if (vals[i] == v) return i;
        return 0;
    }

    /** «≈ 85 МБ» / «≈ 1,2 ГБ». */
    private static String sizeText(long bytes) {
        double mb = bytes / 1e6;
        if (mb >= 1000) return String.format(Locale.ROOT, "≈ %.1f ГБ", mb / 1000).replace('.', ',');
        return "≈ " + Math.max(1, Math.round(mb)) + " МБ";
    }

    private void startExport() {
        if (Project.clips.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        player.pause();
        updatePlayUi();
        style.save(this);
        // одно окно: качество + формат кадра
        final int[] QV = {720, 1080, 1440, 2160};
        final int[] FV = {24, 30, 60};
        final int[] q = {Project.quality >= 2160 ? 3 : Project.quality >= 1440 ? 2 : Project.quality == 720 ? 0 : 1};
        final int[] fp = {Project.fps >= 60 ? 2 : Project.fps <= 24 ? 0 : 1};
        final int[] asp = {Project.aspectIdx};
        final int[] dest = {getSharedPreferences("ui", MODE_PRIVATE).getInt("exportTo", 0)};   // 0 — галерея, 1 — папка
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, pad / 2, pad, 0);
        final Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            box.removeAllViews();
            // у каждого разрешения — примерный размер файла при текущих кадрах/с, формате и сжатии
            String[] qn = {"720p", "1080p", "2K", "4K"};
            String[] qs = new String[qn.length];
            for (int i = 0; i < qn.length; i++) {
                int[] w2 = sizeFor(asp[0], QV[i]);
                qs[i] = sizeText(ExportPlan.bytes(w2[0], w2[1], FV[fp[0]], app.bitrateLevel, app.hevc, total()));
            }
            exportTiles(box, "Качество", qn, qs, q[0], k -> { q[0] = k; draw[0].run(); });
            exportTiles(box, "Кадров в секунду", new String[]{"24", "30", "60"}, null, fp[0], k -> { fp[0] = k; draw[0].run(); });
            exportTiles(box, "Формат кадра", new String[]{"Авто", "9:16", "16:9", "1:1", "4:5"}, null, asp[0], k -> { asp[0] = k; draw[0].run(); });
            if (GallerySaver.available())
                exportTiles(box, "Куда сохранить", new String[]{"Галерея", "Папка"}, new String[]{"альбом Mariko", "выбрать место"}, dest[0], k -> { dest[0] = k; draw[0].run(); });
            int[] wh = sizeFor(asp[0], QV[q[0]]);
            box.addView(Ui.text(this, "Итог: " + wh[0] + "×" + wh[1] + ", " + FV[fp[0]] + " к/с, " + Ui.fmtClock(total())
                    + ", файл " + sizeText(ExportPlan.bytes(wh[0], wh[1], FV[fp[0]], app.bitrateLevel, app.hevc, total())) + " (примерно)" + (q[0] >= 2 ? "\nЭто тяжело для телефона: дольше и больше файл. Не все телефоны умеют 4K." : ""), 12, Ui.TEXT2, false));
        };
        draw[0].run();
        ScrollView esv = new ScrollView(this);
        esv.addView(box);
        Ui.dialog(this).setTitle("Сохранить видео").setView(esv)
                .setPositiveButton("Сохранить", (d, w) -> {
                    Project.quality = QV[q[0]];
                    Project.fps = FV[fp[0]];
                    boolean changed = Project.aspectIdx != asp[0];
                    Project.aspectIdx = asp[0];
                    if (changed) onClipsChanged();
                    getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("exportTo", dest[0]).apply();
                    String name = "video_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".mp4";
                    if (GallerySaver.available() && dest[0] == 0) {
                        doExport(null, name);
                        return;
                    }
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("video/mp4").putExtra(Intent.EXTRA_TITLE, name), REQ_SAVE_VIDEO);
                }).setNegativeButton("Отмена", null).show();
    }

    /** Режим субтитров — часть проекта: одно изменение, один шаг отмены. */
    private void setSubtitles(int mode, String lang) {
        if (mode == Project.subMode && lang.equals(Project.subLang)) return;
        Project.push();
        Project.subMode = mode;
        Project.subLang = lang;
        updateUndoUi();
        updateStageText();
        if ("captions".equals(panel)) showPanel("captions");
    }

    /** «Проверка»: быстрый черновой рендер тем же кодом, что и экспорт (все эффекты, переходы, окошки, звук), и просмотр. */
    private void checkResult() {
        if (busyElsewhere()) return;
        if (Project.clips.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        player.pause();
        updatePlayUi();
        style.save(this);
        showProgress("Проверка: черновой просмотр");
        final Cancel cn = cancel;
        final List<Clip> clips = new ArrayList<>(Project.clips);
        final StyleSettings st = StyleSettings.load(this);
        final boolean burn = Project.burn();
        final List<AudioItem> auds = new ArrayList<>(Project.audios);
        final List<Sticker> stks = new ArrayList<>(Project.stickers);
        final int ov = Project.origVolPct, asp = Project.aspectIdx;
        pool.submit(() -> {
            try {
                VideoExporter ex = new VideoExporter(this, clips, st, burn, auds, stks, ov, asp, 480, cn);
                ex.setBitrateLevel(0);
                ex.setFps(24);
                long pt = PerfMon.begin("Проверка 480p");
                final File out = ex.export(this::progress);
                PerfMon.end(pt, "Проверка 480p" + PerfMon.speed(total(), pt));
                hideProgress();
                ui.post(() -> showCheckPlayer(out));
            } catch (Throwable t) {
                fail(t);
            }
        });
    }

    private void showCheckPlayer(final File f) {
        if (destroyed) {   // проверка доделалась в фоне, а редактор уже закрыт
            VideoExporter.discard(f);
            return;
        }
        final Dialog dlg = Ui.fullDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        top.addView(Ui.iconButton(this, R.drawable.ic_close, Ui.TEXT, v -> dlg.dismiss()));
        top.addView(Ui.text(this, "Проверка (черновое качество, как в готовом)", 15, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        final android.widget.VideoView vv = new android.widget.VideoView(this);
        FrameLayout fl = new FrameLayout(this);
        fl.addView(vv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        root.addView(fl, new LinearLayout.LayoutParams(-1, 0, 1));
        android.widget.MediaController mc = new android.widget.MediaController(this);
        mc.setAnchorView(fl);
        vv.setMediaController(mc);
        vv.setVideoURI(Uri.fromFile(f));
        vv.setOnPreparedListener(mp -> vv.start());
        dlg.setOnDismissListener(d -> {
            try { vv.stopPlayback(); } catch (Throwable ignored) { }
            VideoExporter.discard(f);
        });
        dlg.setContentView(root);
        dlg.show();
    }

    private int[] sizeFor(int aspectIdx, int quality) {
        Clip f = Project.clips.get(0);
        return OutputSpec.size(f.effW(), f.effH(), aspectIdx, quality);
    }

    /** target — выбранный файл или null: тогда видео сохраняется в галерею под именем name. */
    private void doExport(Uri target, String name) { doExport(target, name, app.hevc); }

    private void doExport(final Uri target, final String name, final boolean hevc) {
        if (busyElsewhere()) return;
        showProgress("Создание видео");
        final Cancel cn = cancel;
        final List<Clip> clips = new ArrayList<>(Project.clips);
        final StyleSettings st = StyleSettings.load(this);
        final boolean burn = Project.burn();
        final List<AudioItem> auds = new ArrayList<>(Project.audios);
        final List<Sticker> stks = new ArrayList<>(Project.stickers);
        final int ov = Project.origVolPct, asp = Project.aspectIdx, qual = Project.quality, fpsv = Project.fps;
        final long durUs = total();
        final int level = app.bitrateLevel;
        final String track = TimedText.tracks(Project.subMode) && Convert.available() ? Project.subLang : null;
        pool.submit(() -> {
            File tmp = null;
            try {
                VideoExporter ex = new VideoExporter(this, clips, st, burn, auds, stks, ov, asp, qual, cn);
                ex.setBitrateLevel(level);
                ex.setFps(fpsv);
                ex.setHevc(hevc);
                ex.setSubtitleTrack(track);
                long pt = PerfMon.begin("Экспорт " + qual + "p " + fpsv + " к/с");
                tmp = ex.export(this::progress);
                PerfMon.end(pt, "Экспорт " + qual + "p, файл " + (tmp.length() >> 20) + " МБ" + PerfMon.speed(total(), pt));
                progress("Сохранение файла…", 0.99f);
                final Uri saved;
                if (target == null) {
                    saved = GallerySaver.save(this, tmp, name, cn, null);
                } else {
                    try (InputStream in = new FileInputStream(tmp);
                         OutputStream out = getContentResolver().openOutputStream(target, "w")) {
                        GallerySaver.copy(in, out, tmp.length(), cn, null);
                    }
                    saved = target;
                }
                final String info = sizeText(tmp.length()) + " · " + Ui.fmtClock(durUs);
                final String where = target == null ? "Сохранено в галерею, альбом Mariko" : "Сохранено в выбранное место";
                final Bitmap thumb = clips.get(0).thumb;
                hideProgress();
                // редактор уже закрыт: его обработчик сообщений молчит, поэтому говорим через приложение
                if (destroyed) new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(getApplicationContext(), "Видео готово. " + where, Toast.LENGTH_LONG).show());
                else ui.post(() -> { if (!isFinishing()) ResultScreen.show(this, saved, where, info, thumb); });
            } catch (VideoExporter.HevcFailed t) {
                PerfMon.event(String.valueOf(t.getMessage()));
                hideProgress();
                new Handler(Looper.getMainLooper()).post(() -> hevcFailed(target, name));
            } catch (Throwable t) {
                dropTarget(target);
                fail(t);
            } finally {
                VideoExporter.discard(tmp);
            }
        });
    }

    /** HEVC не запустился: предлагаем H.264, сами ничего не меняем. */
    private void hevcFailed(final Uri target, final String name) {
        if (destroyed || isFinishing()) {
            dropTarget(target);
            Toast.makeText(getApplicationContext(), "Видео не сохранено: кодер HEVC не запустился. Выберите H.264.", Toast.LENGTH_LONG).show();
            return;
        }
        Ui.dialog(this).setTitle("HEVC не запустился")
                .setMessage("Телефон сообщил, что умеет HEVC, но кодер не начал работу. Сохранить это видео в H.264? Файл будет больше примерно на треть.")
                .setPositiveButton("Сохранить в H.264", (d, w) -> {
                    app.hevc = false;
                    app.save(this);
                    doExport(target, name, false);
                })
                .setNegativeButton("Отмена", (d, w) -> dropTarget(target)).setCancelable(false).show();
    }

    /** Пустой файл в выбранной папке после неудачи не нужен. */
    private void dropTarget(Uri target) {
        if (target != null) try { android.provider.DocumentsContract.deleteDocument(getContentResolver(), target); } catch (Throwable ignored) { }
    }
}
