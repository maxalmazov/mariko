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
    static final int REQ_VIDEO = 1, REQ_MUSIC = 2, REQ_SAVE_VIDEO = 3, REQ_SAVE_SRT = 4, REQ_FONT = 5, REQ_MODEL = 6, REQ_STICKER = 7, REQ_PERM = 8, REQ_IMPORT_SRT = 10, REQ_OVERLAY = 13, REQ_PHOTO = 14;
    static final String[][] FONTS = {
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
    final Handler ui = new Handler(Looper.getMainLooper()) {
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
    final ExecutorService pool = Executors.newSingleThreadExecutor();

    StageView stage;
    TimelineView timeline;
    private FrameLayout bottomHost;
    private View emptyState;
    private ImageView playBtn;
    TextView timeLabel, aspectChip;
    PlayerController player;
    /** Обработанный звук для просмотра. */
    SoundPrep soundPrep;
    private final SoundPanel soundPanel = new SoundPanel(this);
    final LookPanel lookPanel = new LookPanel(this);
    final MaskPanel maskPanel = new MaskPanel(this);
    final VideoPanel videoPanel = new VideoPanel(this);
    final SpeedPanel speedPanel = new SpeedPanel(this);
    final OverlayPanel overlayPanel = new OverlayPanel(this);
    final StickerPanel stickerPanel = new StickerPanel(this);
    final TitlePanel titlePanel = new TitlePanel(this);
    final SpeechTools speech = new SpeechTools(this);
    private TextView soundNote;
    private StyleSettings style;
    private AppPrefs app;
    private ImageView undoBtn;
    private android.view.Surface surface;
    private SurfaceTexture stageST;
    private int stageW = 1, stageH = 1;
    private GlPreview glPrev;
    private boolean glFailed;
    private int lastFilterKey = -1;
    AudioItem selAudio;
    Sticker selSticker;
    boolean forceTop;
    // запись голоса
    android.media.MediaRecorder recorder;
    private File recFile;
    boolean recPaused;
    private long recStartPos, recAccumMs, recSegStart;
    private int recCounter = 0;
    TextView recTimeView;

    long posUs;
    private Cue activeCue;
    String panel;          // null — главная панель инструментов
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
    Cancel cancel;
    private PowerManager.WakeLock wake;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            boolean on = player.isPlaying();
            if (on) setPos(player.positionUs(), true);
            followGuide();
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
        BeatStore.init(this);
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
        soundPrep = new SoundPrep(this, player, t -> {
            if (soundNote == null) return;
            soundNote.setText(t == null ? "" : t);
            soundNote.setVisibility(t == null ? View.GONE : View.VISIBLE);
        });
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
        soundNote = Ui.text(this, "", 12, 0xFFFFFFFF, true);
        soundNote.setBackground(Ui.round(this, 0x99000000, 12));
        soundNote.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        soundNote.setVisibility(View.GONE);
        soundNote.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        np.topMargin = Ui.dp(this, 10);
        stageFrame.addView(soundNote, np);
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
                if (!"video".equals(panel) && !"trim".equals(panel) && !"speed".equals(panel)) showPanel("video");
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
                forceTop = true;
                showPanel("sound");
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
            @Override public void onUnfold(int mask) { setFolded(mask); }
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
                soundPrep.refresh();
                setPos(offsetOf(c) + (left ? 1000 : Math.max(1000, c.durationUs - 150000)), false);
                syncActive(true);
                if ("video".equals(panel) || "speed".equals(panel)) showPanel(panel);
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
        timeline.setFolded(sp.getInt("tlFold", 0));
    }

    /** Свёрнутые дорожки — настройка приложения, а не проекта. */
    private void setFolded(int mask) {
        getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("tlFold", mask).apply();
        timeline.setFolded(mask);
    }

    private void showFoldOptions() {
        final int mask = getSharedPreferences("ui", MODE_PRIVATE).getInt("tlFold", 0);
        int n = LaneLayout.COUNT;
        String[] subs = new String[n];
        for (int g = 0; g < n; g++) subs[g] = (mask >> g & 1) != 0 ? "Свёрнуто в тонкую строку" : "Развёрнуто";
        int[] icons = {R.drawable.ic_overlay, R.drawable.ic_sticker, R.drawable.ic_title, R.drawable.ic_music};
        Ui.sheet(this, "Свернуть дорожки", icons, LaneLayout.NAMES, subs, null, -1, g -> {
            setFolded(LaneLayout.toggle(mask, g));
            showFoldOptions();
        });
    }

    /** Переключатели видимости: волна звука, разметка речи, прилипание. */
    private void showTimelineOptions() {
        final String[] keys = {"tlWave", "tlSpeech", "tlSnap", "tlBeats"};
        final boolean[] on = {timeline.showWave, timeline.showSpeech, timeline.snapOn, timeline.showBeats};
        String[] names = {"Волна звука", "Паузы и слова-паразиты", "Прилипание к краям", "Доли музыки", "Свернуть дорожки"};
        String[] subs = new String[5];
        subs[4] = LaneLayout.describe(getSharedPreferences("ui", MODE_PRIVATE).getInt("tlFold", 0));
        String[] hints = {"на частях видео и дорожках", "красным — паузы от 0,7 с, оранжевым — «э-э», «типа»…", "к стыкам частей, линии и другим элементам", "жёлтые точки на музыке, к ним тоже прилипает"};
        for (int i = 0; i < 4; i++) subs[i] = (on[i] ? "Включено · " : "Выключено · ") + hints[i];
        int[] icons = {R.drawable.ic_music, R.drawable.ic_text, R.drawable.ic_cut, R.drawable.ic_speed, R.drawable.ic_list};
        Ui.sheet(this, "Таймлайн", icons, names, subs, null, -1, k -> {
            if (k == 4) {
                showFoldOptions();
                return;
            }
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
        st.add(new TourOverlay.Step("Инструменты", "Внизу семь вкладок: Видео, Субтитры, Звук, Наложение, Текст, Стикеры, Фильтры. Сейчас пройдёмся по каждой.", () -> bottomHost, () -> showToolbar()));
        st.add(new TourOverlay.Step("Видео", "Плитки действуют на часть под линией: разрезать, скорость, громкость, кадр, фильтры, копия, удалить. Три точки открывают остальное: коррекцию и маску, вырезание пауз, слова-паразиты, «Монтаж по тексту», стоп-кадр и переходы.", () -> bottomHost, () -> showPanel("video")));
        st.add(new TourOverlay.Step("Субтитры", "Субтитры создаются по голосу без интернета. Добавить, разбить и удалить субтитр можно крупными кнопками. Выберите субтитр на таймлайне: появятся точные время и кнопки сдвига, а края можно тянуть пальцем. Кнопка со значком списка: список всех субтитров, правка всего текста, .srt, сдвиг подсветки слов. Вторая вкладка «Оформление» задаёт шаблоны, подсветку слов, шрифт, цвет, фон, обводку и позицию.", () -> bottomHost, () -> showPanel("captions")));
        st.add(new TourOverlay.Step("Звук", "Добавьте музыку из файла или запишите голос с микрофоном (с паузой). Дорожки идут списком, выбранная подсвечена. Вверху её плитки, а под тремя точками — обработка звука, появление и затухание, «Тише под речью» и повтор. Дорожку можно двигать по таймлайну.", () -> bottomHost, () -> showPanel("sound")));
        st.add(new TourOverlay.Step("Наложение", "Второе видео маленьким окошком поверх основного: реакция, лицо в углу, вставка. Двигайте его по кадру, меняйте форму и размер, обрезайте и разрезайте на таймлайне. Под тремя точками: фильтры, коррекция, маска, хромакей, скорость и движение.", () -> bottomHost, () -> showPanel("overlay")));
        st.add(new TourOverlay.Step("Текст", "Надписи отдельно от субтитров: «Добавить текст», напишите что угодно, выберите шрифт, цвет, обводку, фон и то, как надпись появляется. В кадре текст двигается пальцем, двумя пальцами — размер и поворот.", () -> bottomHost, () -> showPanel("text")));
        st.add(new TourOverlay.Step("Стикеры", "Библиотека: наборы по темам и анимированные стикеры, они двигаются сами. Свои картинки и GIF добавляются во вкладке «Мои / GIF». После выбора открывается «Настройка»: время показа, анимация, размер, прозрачность, а под тремя точками — движение по ключевым точкам.", () -> bottomHost, () -> showPanel("stickers")));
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

    void scheduleAutosave() {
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
        soundPrep.close();
        player.release();
        if (glPrev != null) {
            glPrev.release(null);
            glPrev = null;
        }
    }

    long total() {
        long t = 0;
        for (Clip c : Project.clips) t += c.durationUs;
        return t;
    }

    Clip clipAt(long us) {
        long o = 0;
        for (Clip c : Project.clips) {
            o += c.durationUs;
            if (us < o) return c;
        }
        return Project.clips.isEmpty() ? null : Project.clips.get(Project.clips.size() - 1);
    }

    long offsetOf(Clip target) {
        long o = 0;
        for (Clip c : Project.clips) {
            if (c == target) return o;
            o += c.durationUs;
        }
        return 0;
    }

    void setPos(long us, boolean fromPlayer) {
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
        if (!fromPlayer && c != null && c != shownClip && ("video".equals(panel) || "filters".equals(panel) || "speed".equals(panel) || ("mask".equals(panel) && !maskPanel.forWindow()))) showPanel(panel);
        if ("speed".equals(panel)) speedPanel.tick();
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

    void updateStageTrans() {
        Clip c = clipAt(posUs);
        if (c == null) {
            stage.ov.setTransition(0f, 0f);
            return;
        }
        float[] t = Trans.at(Project.clips, Project.clips.indexOf(c), posUs - offsetOf(c));
        stage.ov.setTransition(t[0], Trans.ease(t[1]));
    }

    void syncActive(boolean force) {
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

    void togglePlay() {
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

    void updatePlayUi() {
        boolean p = player.isPlaying();
        playBtn.setImageResource(p ? R.drawable.ic_pause : R.drawable.ic_play);
        playBtn.setContentDescription(p ? "Пауза" : "Воспроизвести");
        stage.setPlayBadge(!p && !Project.clips.isEmpty());
        stage.ov.still = !p;
        stage.ov.invalidate();
    }

    private int themeAtCreate;

    void onClipsChanged() {
        // раскадровки старых файлов (другой проект, удалённые части) больше не нужны
        java.util.HashSet<String> live = new java.util.HashSet<>();
        for (Clip c : Project.clips) if (c.uri != null && !c.photo) live.add(c.uri.toString());
        for (AudioItem a : Project.audios) if (a.video && a.uri != null) live.add(a.uri.toString());
        FilmStrip.retain(live);
        for (AudioItem a : Project.audios) if (a.uri != null) live.add(a.uri.toString());
        Waveform.retain(live);
        BeatStore.retain(live);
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
        soundPrep.refresh();
        lastFilterKey = -1;
        applyFilterPreview();
        updateStageStickers();
        setPos(posUs, false);
        syncActive(true);
        updatePlayUi();
        updateUndoUi();
        if ("video".equals(panel) || "filters".equals(panel) || "speed".equals(panel)) showPanel(panel);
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
        stage.mask.show(null);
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
        if ("trim".equals(panel) || "speed".equals(panel)) {
            showPanel("video");
            return;
        }
        if ("mask".equals(panel)) {
            showPanel(maskPanel.parent());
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

    TextView section(String t) {
        TextView v = Ui.text(this, t.toUpperCase(Locale.ROOT), 11, Ui.TEXT2, true);
        v.setLetterSpacing(0.08f);
        v.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        return v;
    }

    private CappedScroll curScroll;
    private String curScrollPanel;

    void showPanel(String name) {
        // Панель перестраивается при каждом нажатии: запоминаем прокрутку, чтобы страница не прыгала вверх
        final int keepY = (!forceTop && curScroll != null && name.equals(curScrollPanel) && bottomHost.getChildCount() > 0) ? curScroll.getScrollY() : 0;
        forceTop = false;
        panel = name;
        shownClip = clipAt(posUs);
        stage.mask.show("mask".equals(name) ? maskPanel : null);
        cueEdit = null;
        bottomHost.removeAllViews();
        String title;
        View content;
        switch (name) {
            case "video": title = "Видео"; content = videoPanel.build(); break;
            case "captions": title = "Субтитры"; content = withSubTabs(buildCaptionsPanel(), 0); break;
            case "style": title = "Субтитры"; content = withSubTabs(buildStylePanel(), 1); break;
            case "stickers": title = "Стикеры"; content = stickerPanel.build(); break;
            case "text": title = "Текст"; content = titlePanel.build(); break;
            case "overlay": title = "Наложение"; content = overlayPanel.build(); break;
            case "speed": title = "Скорость"; content = speedPanel.build(); break;
            case "mask": title = "Маска"; content = maskPanel.build(); break;
            case "filters": title = "Фильтры"; content = lookPanel.build(); break;
            default: title = "Звук"; content = soundPanel.build(); break;
        }
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 12));
        // Шапка панели — вкладки всех инструментов: видно, какой открыт, и можно сразу перейти к другому
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        String act = "style".equals(name) ? "captions" : "trim".equals(name) || "speed".equals(name) ? "video" : "mask".equals(name) ? maskPanel.parent() : name;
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
    int clipIndexAtPos() {
        Clip c = clipAt(posUs);
        return c == null ? -1 : Project.clips.indexOf(c);
    }

    private Clip shownClip;   // часть, чьи параметры сейчас в открытой панели

    // ------------------------------------------------------------------ Умный монтаж
    /** Вырезает выбранное одним шагом отмены. */
    void applyCuts(CutPlan plan) {
        player.pause();
        Project.push();
        long saved = plan.savedUs();
        int n = plan.apply(Project.clips, Project.audios, Project.stickers, Project.videoSound);
        posUs = Math.min(posUs, Math.max(0, total() - 1));
        onClipsChanged();
        scheduleAutosave();
        Toast.makeText(this, "Вырезано кусков: " + n + ", короче на " + CutReview.sec(saved), Toast.LENGTH_LONG).show();
    }

    // ---- проигрывание по кускам: прослушать вырез или выделенные слова
    private Guide guide;
    private Runnable guideDone;

    void playGuide(Guide g, Runnable done) {
        stopGuide();
        if (g.isEmpty()) return;
        player.pause();
        setPos(g.startUs(), false);
        guide = g;
        guideDone = done;
        player.play();
        ui.removeCallbacks(tick);
        ui.post(tick);
        updatePlayUi();
    }

    void stopGuide() {
        if (guide == null) return;
        guide = null;
        guideDone = null;
        player.pause();
        updatePlayUi();
    }

    private void followGuide() {
        if (guide == null) return;
        long to = player.isPlaying() ? guide.step(posUs) : Guide.STOP;
        if (to == Guide.GO) return;
        if (to != Guide.STOP) {
            player.seekGlobal(to);
            return;
        }
        Runnable r = guideDone;
        stopGuide();
        if (r != null) r.run();
    }

    /** Подсказка показывается один раз. */
    void hint(String key, String text) {
        if (!app.hints) return;
        android.content.SharedPreferences sp = getSharedPreferences("hints", MODE_PRIVATE);
        if (sp.getBoolean(key, false)) return;
        sp.edit().putBoolean(key, true).apply();
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private ImageView redoBtn;

    void updateUndoUi() {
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
        if ("text".equals(panel) || "overlay".equals(panel) || "sound".equals(panel) || "mask".equals(panel) || "stickers".equals(panel)) showPanel(panel);
        else if ("style".equals(panel)) renderStyleTab();
    }

    void endSettingsGesture() {
        Project.endGesture();
        updateUndoUi();
    }

    /** Ползунок настройки проекта: одно движение — один шаг отмены, без изменения шага нет. */
    View projectSlider(String title, int min, int max, String suffix, java.util.function.IntSupplier get, Ui.IntCb set) {
        return Ui.slider(this, title, min, max, get.getAsInt(), suffix, Project::beginGesture, this::endSettingsGesture, v -> {
            if (v == get.getAsInt()) return;
            Project.gestureStep();
            set.on(v);
            updateUndoUi();
            scheduleAutosave();
        });
    }

    /** Режет дорожку под линией на две. У повторяемой режется только первый проход, повтор выключается. */
    void splitTrack(AudioItem a) {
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

    void duplicateTrack(AudioItem a) {
        player.pause();
        Project.push();
        AudioItem n = Duplicates.track(a, total());
        Project.audios.add(n);
        selAudio = n;
        onClipsChanged();
        showPanel("sound");
    }

    // ----------------------------------------------------------------- Кадр

    // ------------------------------------------------------------------ Звук
    void recognizeAudio(final AudioItem a) {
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

    String shortName(String n) {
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
    final Runnable recTick = new Runnable() {
        @Override public void run() {
            if (recorder == null || !"sound".equals(panel)) return;
            if (recTimeView != null) recTimeView.setText(Ui.fmtPrecise(recElapsedMs() * 1000L));
            ui.postDelayed(this, 100);
        }
    };

    long recElapsedMs() {
        return recAccumMs + (recorder != null && !recPaused ? android.os.SystemClock.elapsedRealtime() - recSegStart : 0);
    }

    void startRecordingFlow() {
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

    void pauseRecording() {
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

    void resumeRecording() {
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

    void stopRecording() {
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

    void abortRecording() {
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
    void selectSticker(Sticker st) {
        if (st != null && TextTitle.is(st.key)) {   // текст в кадре — своя вкладка
            selSticker = st;
            selAudio = null;
            forceTop = true;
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
        if (st != null) stickerPanel.reset();
        forceTop = true;
        timeline.setSelection(selAudio, selSticker);
        showPanel("stickers");
        updateStageStickers();
    }

    void updateStageStickers() {
        Project.syncOverlays();
        List<Sticker> act = new ArrayList<>();
        for (Sticker st : Project.stickers) if (posUs >= st.startUs && posUs < st.endUs) act.add(st);
        stage.ov.setStickers(act, "stickers".equals(panel) || "overlay".equals(panel) || "text".equals(panel) ? selSticker : null);
        stage.ov.setTime(posUs);
        stage.ov.invalidate();
        stage.mask.invalidate();
    }

    // ------------------------------------------------------------------ Текст в кадре

    Sticker overlaySticker(AudioItem a) {
        for (Sticker st : Project.stickers) if (StickerStore.isOverlay(st.key) && StickerStore.overlayId(st.key) == a.id) return st;
        return null;
    }

    void selectOverlay(AudioItem a) {
        selAudio = a;
        selSticker = overlaySticker(a);
        forceTop = true;
        timeline.setSelection(selAudio, selSticker);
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

    void afterStickerEdit() {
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

    void addSticker(String key) {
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
        stickerPanel.reset();
        selAudio = null;
        timeline.setSelection(selAudio, selSticker);
        updateUndoUi();
        timeline.refreshLanes();
        showPanel("stickers");
        updateStageStickers();
    }

    /** Фильтр, коррекция или маска изменились: обновить кадр. */
    void lookChanged() {
        lastFilterKey = Integer.MIN_VALUE;
        applyFilterPreview();
        updateStageStickers();
        timeline.invalidate();
        scheduleAutosave();
    }

    // ---- предпросмотр фильтров
    private void applyFilterPreview() {
        stage.ph.refresh();
        Clip c = videoAt(posUs);
        if (c == null || stageST == null) return;
        boolean wantGl = false;
        // если шейдер нужен хоть одной части, через него идёт всё видео: на стыке частей окно не переключается
        if (!glFailed) for (Clip o : Project.clips) if (!o.photo && PhotoStage.needsGl(o)) wantGl = true;
        if (glReleasing) return;   // предыдущий GL ещё отпускает окно: решим заново, когда он закончит
        if (wantGl && glPrev == null) startGl();
        else if (!wantGl && glPrev != null) stopGl();
        if (glPrev != null) {
            glPrev.setLook(c, c.dispW(), c.dispH());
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
                if (c != null) g.setLook(c, c.dispW(), c.dispH());
                ui.removeCallbacks(redrawFrame);
                ui.postDelayed(redrawFrame, 60);   // на паузе плеер сам кадр не пришлёт
            }
            @Override public void onError(Exception e) {
                if (glPrev != g || isDestroyed()) return;
                glFailed = true;
                glPrev = null;
                PerfMon.event("GL предпросмотр не запустился: " + e.getMessage());
                if (surface != null) player.setSurface(surface);
                Toast.makeText(EditorActivity.this, "Предпросмотр этого эффекта недоступен на этом телефоне, но в готовом видео он будет", Toast.LENGTH_LONG).show();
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
    View tiles(View... vs) {
        LinearLayout r = new LinearLayout(this);
        // без выравнивания по базовой линии: иначе плитка с подписью в две строки «съезжает» вниз
        r.setBaselineAligned(false);
        for (int i = 0; i < vs.length; i++)
            r.addView(vs[i], Ui.lp(this, 0, -1, i == 0 ? 0 : 8, 0, 0, 0, 1f));   // одна высота у всех плиток ряда
        return r;
    }

    View bigAction(int icon, String label, boolean danger, View.OnClickListener l) {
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

    /** Карточка дорожки: выбранная подсвечена рамкой и галочкой. */
    android.graphics.drawable.GradientDrawable cardBg(boolean sel) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(sel ? (Ui.ACCENT & 0x00FFFFFF) | 0x33000000 : Ui.SURFACE2);
        g.setCornerRadius(Ui.dp(this, 16));
        if (sel) g.setStroke(Ui.dp(this, 2), Ui.ACCENT);
        return g;
    }

    View trackCard(final AudioItem a) {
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
        if (!Project.clips.isEmpty()) for (Clip c : photos) c.fx = Project.clips.get(0).fx;
        int at = clipIndexAtPos() + 1;   // пустой проект: −1 + 1
        Project.clips.addAll(at, photos);
        posUs = offsetOf(photos.get(0)) + 1000;
        onClipsChanged();
        if (!"video".equals(panel)) showPanel("video");
    }

    void pickOverlay() { pickSource(true); }

    void pickVideo() { pickSource(false); }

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
        if (!wasEmpty) for (Clip c : loaded) c.fx = Project.clips.get(0).fx;   // обработка звука видео — одна на всё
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
                        stickerPanel.openMine();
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
    boolean busyElsewhere() {
        String j = runningJob;
        if (j == null || workRunning) return false;
        Toast.makeText(this, "Ещё идёт фоновая работа: «" + j + "». Дождитесь уведомления о завершении.", Toast.LENGTH_LONG).show();
        return true;
    }

    void showProgress(String title) {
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

    void progress(final String msg, final float frac) {
        ui.post(() -> {
            if (workDlg != null) {
                workDlg.update(msg, frac);
                workDlg.setBadge(workTitle.startsWith("Создание") || SpeechEngine.lastEngine.isEmpty() ? "" : (SpeechEngine.lastEngine.equals("GigaAM") ? "Точная модель GigaAM" : "Быстрая модель Vosk"));
            }
            Work.update(this, workTitle, msg, frac);
        });
    }

    void hideProgress() {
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

    void fail(final Throwable t) {
        hideProgress();
        t.printStackTrace();
        if (t instanceof CancellationException) {
            ui.post(() -> Toast.makeText(this, "Отменено", Toast.LENGTH_SHORT).show());
            return;
        }
        final String msg = t.getClass().getSimpleName() + ": " + t.getMessage();
        ui.post(() -> Ui.dialog(this).setTitle("Ошибка").setMessage(msg).setPositiveButton("OK", null).show());
    }

    int cueCount() {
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
                    final List<Cue> cues = cl.fromSource(SpeechEngine.transcribe(this, cl.pcm, cn, maxChars, (msg, f) -> progress(tag + msg, f)));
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

    List<Cue> globalCues() {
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
    void exportTiles(LinearLayout box, String title, String[] names, String[] subs, int sel, Ui.IntCb cb) {
        if (title != null) box.addView(Ui.text(this, title, 12, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 10, 0, 6));
        List<View> ts = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            ts.add(Ui.miniTile(this, names[i], subs == null ? null : subs[i], i == sel, v -> cb.on(k)));
        }
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < ts.size(); i++) row.addView(ts.get(i), Ui.lp(this, 0, -2, i == 0 ? 0 : 6, 0, 0, 0, 1f));
        box.addView(row, Ui.lp(this, -1, -2, 0, title == null ? 6 : 0, 0, 0));
    }

    private void startExport() {
        if (Project.clips.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте видео", Toast.LENGTH_SHORT).show();
            return;
        }
        player.pause();
        updatePlayUi();
        style.save(this);
        final ExportSheet.Choice c = new ExportSheet.Choice();
        c.plan = new ExportPlan(ExportPlan.QUALITY[ExportSheet.index(ExportPlan.QUALITY, Project.quality)],
                ExportPlan.FPS[ExportSheet.index(ExportPlan.FPS, Project.fps)], app.bitrateLevel, app.hevc);
        c.aspect = Project.aspectIdx;
        c.dest = getSharedPreferences("ui", MODE_PRIVATE).getInt("exportTo", 0);   // 0 — галерея, 1 — папка
        c.subMode = Project.subMode;
        c.subLang = Project.subLang;
        if (!Convert.available()) c.subMode &= ~TimedText.TRACK;   // проект с 64-битного телефона
        ExportSheet.show(this, c, this::sizeFor, total(), cueCount() > 0, this::saveChosen);
    }

    private void saveChosen(ExportSheet.Choice c) {
        Project.quality = c.plan.quality;
        Project.fps = c.plan.fps;
        app.bitrateLevel = c.plan.level;
        app.hevc = c.plan.hevc;
        app.save(this);
        setSubtitles(c.subMode, c.subLang);
        boolean changed = Project.aspectIdx != c.aspect;
        Project.aspectIdx = c.aspect;
        if (changed) onClipsChanged();
        scheduleAutosave();
        getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("exportTo", c.dest).apply();
        String name = "video_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".mp4";
        if (GallerySaver.available() && c.dest == 0) {
            doExport(null, name);
            return;
        }
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("video/mp4").putExtra(Intent.EXTRA_TITLE, name), REQ_SAVE_VIDEO);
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
                final String info = ExportSheet.sizeText(tmp.length()) + " · " + Ui.fmtClock(durUs);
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
