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
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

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

public class EditorActivity extends Activity implements Message.Host {
    static final int REQ_VIDEO = 1, REQ_MUSIC = 2, REQ_SAVE_VIDEO = 3, REQ_SAVE_SRT = 4, REQ_FONT = 5, REQ_MODEL = 6, REQ_STICKER = 7, REQ_PERM = 8, REQ_IMPORT_SRT = 10, REQ_OVERLAY = 13, REQ_PHOTO = 14;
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
    private View emptyState;
    ControlsBar controls;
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
    private final MotionPanel motionPanel = new MotionPanel(this);
    final ZoomPanel zoomPanel = new ZoomPanel(this);
    final TitlePanel titlePanel = new TitlePanel(this);
    final SpeechTools speech = new SpeechTools(this);
    private TextView soundNote;
    StyleSettings style;
    AppPrefs app;
    private final StylePanel stylePanel = new StylePanel(this);
    final StageLook stageLook = new StageLook(this);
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
    Cue activeCue;
    String panel;          // null — главная панель инструментов
    Project.Ctx activeCtx;
    private final int[] noop = new int[0];

    final CaptionPanel captionPanel = new CaptionPanel(this, new KeywordPanel(this));

    // прогресс
    private WorkDialog workDlg;
    private String workTitle = "";
    Cancel cancel;
    private PowerManager.WakeLock wake;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            boolean on = player.isPlaying();
            if (on) setPos(player.positionUs(), true);
            else player.wakeFrame();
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
            @Override public void onError(String m) { ui.post(() -> Message.tell(EditorActivity.this, "Просмотр остановился", m)); }
            @Override public void onVideoReady() { ui.post(hidePhoto); }
            @Override public void onTooFast() {
                ui.post(() -> {
                    soundPrep.refresh();
                    if ("speed".equals(panel)) showPanel(panel);   // панель объяснит, почему просмотр идёт рывками
                });
            }
            @Override public void onInterrupted() { ui.post(() -> { updatePlayUi(); PerfMon.event("Пауза: звук забрало другое приложение"); }); }
        });

        TypingMode.Screen root = new TypingMode.Screen(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);

        topBar = new TopBar(this);
        root.addView(topBar, new LinearLayout.LayoutParams(-1, Ui.dp(this, TopBar.HEIGHT)));
        updateProjectTitle();

        // --- предпросмотр
        FrameLayout stageFrame = new FrameLayout(this);
        stageFrameV = stageFrame;
        Kit.video(stageFrame);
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
                if ("style".equals(panel)) stylePanel.render();
            }
        });
        stage.tv.setSurfaceTextureListener(stageLook);
        stageFrame.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        soundNote = Kit.overVideo(this);
        soundNote.setVisibility(View.GONE);
        soundNote.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        np.topMargin = Ui.dp(this, 10);
        stageFrame.addView(soundNote, np);
        emptyState = buildEmptyState();
        stageFrame.addView(emptyState, new FrameLayout.LayoutParams(-1, -1));
        root.addView(stageFrame, Ui.lp(this, -1, 0, 10, 0, 10, 6));
        ((LinearLayout.LayoutParams) stageFrame.getLayoutParams()).weight = 1;

        controls = new ControlsBar(this);
        root.addView(controls, new LinearLayout.LayoutParams(-1, Ui.dp(this, ControlsBar.HEIGHT)));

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
                if (!"video".equals(panel) && !partTool(panel)) showPanel("video");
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
                stage.setCanvasAspect(Project.aspect());
                controls.at(offsetOf(c) + (left ? 0 : nd), total());
                player.seekGlobal(offsetOf(c) + (left ? 1000 : Math.max(1000, nd - 100000)));
            }
            @Override public void onReorder(int from, int to) {
                Clip c = Project.clips.remove(from);
                Project.clips.add(to, c);
                posUs = offsetOf(c) + 1000;
                onClipsChanged();
                Message.show(EditorActivity.this, "Часть перемещена");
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
                captionPanel.refresh();
                updateStageText();
            }
            @Override public void onOverlayTrim(AudioItem a, long newIn, long newStart, long newDur) {
                boolean left = newStart != a.startUs;
                controls.at(left ? newStart : newStart + newDur, total());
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
                controls.at(left ? a.startUs : a.startUs + a.durUs, total());
                syncActive(true);
            }
            @Override public void onAudioTrimEnd(AudioItem a) {
                Project.endGesture();
                onClipsChanged();
                scheduleAutosave();
                if ("sound".equals(panel)) showPanel("sound");
            }
            @Override public void onUnfold(int group) { timelineView.unfold(group); }
            @Override public void onEmptySoundTap() { switchTo("sound"); }
            @Override public void onStickerSelect(Sticker st) { selectSticker(st); }
            @Override public void onStickerMoved(Sticker st) { updateStageStickers(); }
            @Override public boolean videoKeysEditable() { return "sound".equals(panel); }
            @Override public Clip zoomClip() { return zoomPanel.opened() ? zoomPanel.clip() : null; }
            @Override public void onZoomMoved() { zoomPanel.moved(); }
            @Override public void onItemDragEnd() {
                Project.endGesture();
                updateUndoUi();
                scheduleAutosave();
                if ("sound".equals(panel) || "stickers".equals(panel) || "overlay".equals(panel) || "text".equals(panel) || zoomPanel.opened()) showPanel(panel);
            }
            @Override public void onTrimEnd(Clip c, boolean left) {
                Project.endGesture();
                updateUndoUi();
                soundPrep.refresh();
                setPos(offsetOf(c) + (left ? 1000 : Math.max(1000, c.durationUs - 150000)), false);
                syncActive(true);
                if ("video".equals(panel) || partTool(panel)) showPanel(panel);
            }
        });
        View grip = timelineView.grip();
        root.addView(grip, new LinearLayout.LayoutParams(-1, Ui.dp(this, 20)));
        FrameLayout lanes = new FrameLayout(this);
        lanes.addView(timeline, new FrameLayout.LayoutParams(-1, -2));
        root.addView(lanes, new LinearLayout.LayoutParams(-1, -2));
        timelineView.apply(getSharedPreferences("ui", MODE_PRIVATE).getInt("tlSize", 1), false);
        timelineView.load();

        // --- нижняя область: панель и вкладки
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackground(Kit.sheet(this));
        tabs = new ToolTabs(this, this::pickTab);
        host = new PanelHost(this, topBar, controls, grip, timeline, tabs);
        bottom.addView(host, new LinearLayout.LayoutParams(-1, -2));
        bottom.addView(tabs, new LinearLayout.LayoutParams(-1, Ui.dp(this, ToolTabs.HEIGHT)));
        root.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        typing = new TypingMode(this, root, controls, grip, lanes, tabs);
        // дорожек стало больше или меньше: панель под ними меряется заново
        timeline.addOnLayoutChangeListener((v, l, t, r, bot, ol, ot, or, ob) -> {
            if (bot - t != ob - ot) ui.post(host::relayout);
        });

        showToolbar();
        onClipsChanged();
        player.setVolumes(Project.origVolPct);
        player.refreshAudio();
        Project.onChange = this::scheduleAutosave;
        ui.post(this::offerRestore);
    }

    private View buildEmptyState() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(Ui.BG);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean small = dm.heightPixels / dm.density < PanelRoom.SHORT;   // место нужно кнопкам, а знак есть и в верхней панели
        if (!small || getResources().getConfiguration().fontScale < 1.15f) l.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, small ? 40 : 96), Ui.dp(this, small ? 40 : 96)));
        TextView brand = Ui.text(this, "Mariko", Kit.LOGO, Ui.TEXT, true);
        brand.setTypeface(Ui.brandFont());
        l.addView(brand, Ui.lp(this, -2, -2, 0, 10, 0, 0));
        TextView sub = Ui.text(this, "Субтитры по голосу, монтаж и музыка.\nВсё на телефоне, без интернета.", Kit.BODY, Ui.TEXT2, false);
        sub.setGravity(Gravity.CENTER);
        l.addView(sub, Ui.lp(this, -2, -2, 24, 8, 24, 0));
        l.addView(Kit.primary(this, "Выбрать видео из галереи", v -> pickVideo()), Ui.lp(this, -2, -2, 0, small ? 8 : 22, 0, 0));
        l.addView(Kit.secondary(this, R.drawable.ic_photo, "Собрать из фото", v -> pickPhotos()), Ui.lp(this, -2, -2, 0, small ? 2 : 10, 0, 0));
        return l;
    }

    // ====================================================================================
    // Время, позиция, воспроизведение
    // ====================================================================================
    private TopBar topBar;
    private View stageFrameV;
    private ToolTabs tabs;
    private PanelHost host;
    final TimelineOptions timelineView = new TimelineOptions(this);
    private TourOverlay tour;

    @Override public View messageAnchor() { return stageFrameV; }

    /** Интерактивный тур по редактору. */
    private void startTour() {
        if (tour != null && tour.getParent() != null) return;
        player.pause();
        updatePlayUi();
        tour = EditorTour.make(this, new View[]{stageFrameV, controls, timeline, (View) host.getParent(), topBar});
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
            if ("style".equals(panel)) stylePanel.render();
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


    private void updateProjectTitle() {
        topBar.title(Drafts.title(this));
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
        stageLook.retry();
        onClipsChanged();
        setPos(0, false);
        showToolbar();
        updateProjectTitle();
        updateUndoUi();
        Message.show(this, "Новый проект. Прошлый сохранён в списке");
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

    void showProjects() {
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
        top.addView(Kit.icon(this, R.drawable.ic_close, Ui.TEXT, "Закрыть", v -> dlg.dismiss()));
        top.addView(Ui.text(this, "Проекты", Kit.TITLE, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        LinearLayout btns = new LinearLayout(this);
        btns.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8));
        btns.addView(Kit.primary(this, "Новый проект", v -> {
            dlg.dismiss();
            newProject();
        }), new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(Kit.secondary(this, R.drawable.ic_save, "Сохранить", v -> {
            Drafts.save(this, posUs);
            updateProjectTitle();
            Message.show(this, Project.clips.isEmpty() ? "Нечего сохранять: проект пуст" : "Проект сохранён");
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
                list.addView(Ui.text(this, "Сохранённых проектов пока нет. Проект сохраняется сам, как только вы добавите видео.", Kit.SMALL, Ui.TEXT2, false), Ui.lp(this, -2, -2, 0, 12, 0, 0));
            }
            java.text.DateFormat df = new java.text.SimpleDateFormat("d MMM, HH:mm", new java.util.Locale("ru"));
            for (final Drafts.Info i : all) {
                boolean isCur = i.id.equals(cur);
                ImageView th = new ImageView(this);
                th.setScaleType(ImageView.ScaleType.CENTER_CROP);
                th.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 56)));
                Kit.thumb(th, false);
                File tf = Drafts.thumbOf(this, i.id);
                if (tf.isFile()) th.setImageBitmap(android.graphics.BitmapFactory.decodeFile(tf.getPath()));
                Kit.Row card = Kit.row(this, th, i.name, (isCur ? "Открыт · " : "") + i.clips + " " + (i.clips == 1 ? "часть" : "части") + " · " + Ui.fmtClock(i.total) + " · " + df.format(new java.util.Date(i.saved)), isCur).single();
                card.end(Kit.icon(this, R.drawable.ic_text, Ui.TEXT2, "Переименовать", v -> {
                    final EditText et = Kit.field(this, "Название");
                    et.setSingleLine();
                    et.setText(i.name);
                    et.setSelectAllOnFocus(true);
                    TypingMode.lift(Ui.dialog(this).setTitle("Название проекта").setView(Kit.inWindow(this, et))
                            .setPositiveButton("Сохранить", (d, w) -> {
                                String nn = et.getText().toString().trim();
                                if (!nn.isEmpty()) Drafts.rename(this, i.id, nn);
                                updateProjectTitle();
                                refresh[0].run();   // обновляем список на месте, без закрытия окна
                            }).setNegativeButton("Отмена", null).show());
                }));
                card.end(Kit.icon(this, R.drawable.ic_delete, Ui.DANGER, "Удалить", v ->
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
                card.tap(v -> {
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
                        Message.problem(this, "Не все файлы открылись", "Система закрыла к ним доступ: " + problems + ". Добавьте их заново из галереи.");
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
        stageLook.close();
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
        controls.at(posUs, total());
        if (!player.isPlaying() && timeline != null)   // во время воспроизведения не перегружаем TalkBack
            timeline.setContentDescription("Таймлайн. Позиция " + Ui.fmtClock(posUs) + " из " + Ui.fmtClock(total())
                    + ". Части, субтитры, звук и стикеры редактируются кнопками на вкладках внизу.");
        Clip c = clipAt(posUs);
        if (c != null) {
            showPhotoLayer(c);
            Clip v = videoAt(posUs);
            if (v != null) stageLook.place(v);
            stageLook.apply();
        }
        updateStageStickers();
        updateStageTrans();
        if (!fromPlayer) player.seekGlobal(posUs);
        syncActive(false);
        // линия перешла на другую часть — панель показывает её скорость и громкость
        if (!fromPlayer && c != null && c != shownClip && ("video".equals(panel) || "filters".equals(panel) || partTool(panel) || ("mask".equals(panel) && !maskPanel.forWindow()))) showPanel(panel);
        if ("speed".equals(panel)) speedPanel.tick();
        else if (zoomPanel.opened()) zoomPanel.tick();
    }

    /** Видео под линией; если там фото — следующее видео: оно уже готовится под слоем с фото. */
    Clip videoAt(long us) {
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
            captionPanel.refresh();
        }
        updateStageText();
    }

    void updateStageText() {
        String t = (Project.burn() && activeCue != null) ? activeCue.text : "";
        int word = -1;
        List<WordMark> marks = t.trim().isEmpty() ? Collections.emptyList() : activeCue.marks();
        if (!t.trim().isEmpty() && activeCue != null && activeCtx != null) word = activeCue.activeWord(posUs - activeCtx.off);
        if (t.trim().isEmpty() && "style".equals(panel) && !Project.clips.isEmpty()) {
            t = "Пример субтитров";
            word = 1;
        }
        stage.ov.setContent(t, false, word, marks);   // рамка рисуется только пока субтитр трогают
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
        controls.playing(p);
        // большая кнопка — только когда ничего не правят: она закрывала бы выбранное
        stage.setPlayBadge(!p && !Project.clips.isEmpty() && panel == null && selAudio == null && selSticker == null);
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
        timelineView.fold();
        if (empty) stage.ph.hide();
        if (!empty) stage.setCanvasAspect(Project.aspect());
        controls.format(Project.aspectIdx);
        player.reset();
        if (selAudio != null && !Project.audios.contains(selAudio)) selAudio = null;
        if (selSticker != null && !Project.stickers.contains(selSticker)) selSticker = null;
        timeline.setSelection(selAudio, selSticker);
        timeline.refreshLanes();
        player.setVolumes(Project.origVolPct);
        player.refreshAudio();
        soundPrep.refresh();
        stageLook.reset();
        stageLook.apply();
        updateStageStickers();
        setPos(posUs, false);
        syncActive(true);
        updatePlayUi();
        updateUndoUi();
        if ("video".equals(panel) || "filters".equals(panel) || partTool(panel)) showPanel(panel);
    }

    void chooseAspect() {
        int[] ic = new int[ASPECT_DESC.length];
        java.util.Arrays.fill(ic, R.drawable.ic_crop);
        Ui.sheet(this, "Формат кадра", ic, ASPECT_DESC, null, null, Project.aspectIdx, which -> {
            if (which == Project.aspectIdx) return;
            Project.push();
            Project.aspectIdx = which;
            onClipsChanged();
        });
    }

    TypingMode typing;

    private void hideKeyboard() { typing.close(); }

    @Override
    public void onBackPressed() {
        if (typing.on()) hideKeyboard();
        else if (panel != null) closePanel();
        else super.onBackPressed();
    }

    // ====================================================================================
    // Нижняя область: инструменты и панели
    // ====================================================================================
    void showToolbar() {
        panel = null;
        stage.mask.show(null);
        zoomPanel.show(false);
        overlayPanel.stopPick();
        captionPanel.close();
        typing.gone();
        host.clear();
        tabs.select(null);
        timelineView.fold();
        updatePlayUi();
        updateStageText();
    }

    /** Вкладка под пальцем: открывает свою панель, а открытая — закрывает. */
    private void pickTab(String key) {
        if (key.equals(tabOf(panel))) {
            if ("captions".equals(panel)) closePanelCleanup();
            if (recorder != null) stopRecording();
            hideKeyboard();
            home();
        } else switchTo(key);
    }

    private void switchTo(String key) {
        if (recorder != null) stopRecording();
        if ("captions".equals(panel)) closePanelCleanup();
        forceTop = true;
        showPanel(key);
    }

    private void home() {
        showToolbar();
        syncActive(true);
        updateStageStickers();
    }

    /** Страница, из которой открыта эта, или null: к ней ведёт стрелка назад. */
    private String parentOf(String p) {
        if (partTool(p)) return "video";
        if ("mask".equals(p)) return maskPanel.parent();
        return "overlay".equals(p) || "text".equals(p) || "stickers".equals(p) ? "layers" : null;
    }

    private String tabOf(String p) {
        for (String q = p == null ? null : parentOf(p); q != null; q = parentOf(p)) p = q;
        return "style".equals(p) ? "captions" : p;
    }

    /** Стрелка назад в заголовке панели. */
    void leaveTo(String parent) {
        hideKeyboard();
        forceTop = true;
        showPanel(parent);
    }

    /** Вид слоя из вкладки «Слои». */
    void openLayer(String kind) {
        forceTop = true;
        showPanel(kind);
    }

    /** Убирает пустые субтитры при уходе с вкладки субтитров. */
    private void closePanelCleanup() {
        for (Clip c : Project.clips) {
            for (int i = c.cues.size() - 1; i >= 0; i--) if (c.cues.get(i).text.trim().isEmpty()) c.cues.remove(i);
        }
        timeline.invalidate();
    }

    /** Инструменты части видео, которые открываются из вкладки «Видео» и возвращаются в неё. */
    private static boolean partTool(String p) { return "trim".equals(p) || "speed".equals(p) || "steady".equals(p) || "faces".equals(p) || "zoom".equals(p); }

    void closePanel() {
        if (partTool(panel)) {
            showPanel("video");
            return;
        }
        if ("mask".equals(panel)) {
            showPanel(maskPanel.parent());
            return;
        }
        if ("captions".equals(panel)) closePanelCleanup();
        if (recorder != null) stopRecording();
        hideKeyboard();
        home();
    }

    void showPanel(String name) {
        boolean fromTop = forceTop;
        forceTop = false;
        panel = name;
        shownClip = clipAt(posUs);
        stage.mask.show("mask".equals(name) ? maskPanel : null);
        zoomPanel.show(zoomPanel.opened());
        if (!"overlay".equals(name)) overlayPanel.stopPick();
        captionPanel.close();
        typing.rebuilding();
        String title;
        View content;
        switch (name) {
            case "video": title = "Видео"; content = videoPanel.build(); break;
            case "captions": title = "Субтитры"; content = withSubTabs(captionPanel.build(), 0); break;
            case "style": title = "Субтитры"; content = withSubTabs(stylePanel.build(), 1); break;
            case "stickers": title = "Стикеры"; content = stickerPanel.build(); break;
            case "text": title = "Текст"; content = titlePanel.build(); break;
            case "layers": title = "Слои"; content = LayersPanel.build(this); break;
            case "overlay": title = "Видео поверх"; content = overlayPanel.build(); break;
            case "speed": title = "Скорость"; content = speedPanel.build(); break;
            case "steady": title = "Стабилизация"; content = motionPanel.steady(); break;
            case "faces": title = "Следить за лицом"; content = motionPanel.faces(); break;
            case "zoom": title = "Приближение"; content = zoomPanel.build(); break;
            case "mask": title = "Маска"; content = maskPanel.build(); break;
            case "filters": title = "Фильтры"; content = lookPanel.build(); break;
            default: title = "Звук"; content = soundPanel.build(); break;
        }
        tabs.select(tabOf(name));
        timelineView.fold();
        host.show(name, title, parentOf(name), content, fromTop);
        updatePlayUi();
    }

    /** Субтитры: два раздела — «Текст» (что и когда сказано) и «Оформление» (как выглядит). */
    private View withSubTabs(View content, int tab) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        View seg = Kit.choice(this, null, new String[]{"Текст и время", "Оформление"}, tab, k -> showPanel(k == 0 ? "captions" : "style"));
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
        Message.show(this, "Вырезано кусков: " + n + ", короче на " + CutReview.sec(saved));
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
        Message.show(this, text);
    }

    void updateUndoUi() {
        if (topBar != null) topBar.history(Project.canUndo(), Project.canRedo());
    }

    void undo() {
        player.pause();
        if (!Project.pop()) return;
        afterHistory();
        Message.show(this, "Отменено");
    }

    void redo() {
        player.pause();
        if (!Project.redo()) return;
        afterHistory();
        Message.show(this, "Повторено");
    }

    private void afterHistory() {
        onClipsChanged();   // здесь же player.setVolumes
        player.refreshDucking();
        styleChanged();   // стиль мог вернуться: сохраняем его и перерисовываем субтитр
        syncActive(true);
        updateUndoUi();
        // открытая панель показывает значения из проекта — собираем её заново (вкладку «Видео» обновил onClipsChanged)
        if ("text".equals(panel) || "overlay".equals(panel) || "sound".equals(panel) || "mask".equals(panel) || "stickers".equals(panel)) showPanel(panel);
        else if ("style".equals(panel)) stylePanel.render();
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
            Message.show(this, "Поставьте линию внутри дорожки, не у самого края");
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
                    a.cues = WordMatching.keepMarks(a.cues, cues);
                    a.subs = !cues.isEmpty();
                    updateUndoUi();
                    timeline.invalidate();
                    if (!cues.isEmpty()) setPos(a.startUs + cues.get(0).startUs + 1000, false);
                    syncActive(true);
                    Message.show(this, cues.isEmpty() ? "Речь не найдена" : "Готово: строк " + cues.size() + ". Они видны, пока звучит дорожка");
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
            Message.show(this, "Не удалось прочитать звук");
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
        if (voice) hint("hintVoiceSubs", "К записи можно сделать субтитры: три точки → «Субтитры дорожки»");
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
            Message.show(this, "Сначала добавьте видео");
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
            else Message.show(this, "Без доступа к микрофону голос записать нельзя");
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
            Message.problem(this, "Не удалось начать запись", t.getMessage());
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
            Message.show(this, "Не удалось продолжить запись");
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
            Message.show(this, "Запись слишком короткая");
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
            Message.show(this, "Сначала добавьте основное видео");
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
                Message.problem(this, "Не удалось открыть видео", t.getMessage());
            }
            return;
        }
        if (dur <= 0) {
            Message.show(this, "Не удалось прочитать видео");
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
        hint("hintPip", "Окошко двигается пальцем. В готовом видео оно плавнее, чем здесь");
    }

    void addSticker(String key) {
        if (Project.clips.isEmpty()) {
            Message.show(this, "Сначала добавьте видео");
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
        stageLook.reset();
        stageLook.apply();
        updateStageStickers();
        timeline.invalidate();
        scheduleAutosave();
    }

    // -------------------------------------------------------------- Субтитры
    // ------------------------------------------------------------------ Стиль
    void styleChanged() {
        style.save(this);
        stage.ov.styleChanged();
    }

    /** Меняет стиль одним шагом отмены. Если стиль остался прежним, шага нет. */
    void editStyle(java.util.function.Consumer<StyleSettings> change) {
        StyleSettings n = style.copy();
        change.accept(n);
        if (n.same(style)) return;
        Project.push();
        style.set(n);
        updateUndoUi();
        styleChanged();
        if ("style".equals(panel)) stylePanel.render();
    }

    /** Одно из изменений стиля внутри движения ползунка. */
    void dragStyle(java.util.function.Consumer<StyleSettings> change) {
        StyleSettings n = style.copy();
        change.accept(n);
        if (n.same(style)) return;
        Project.gestureStep();
        style.set(n);
        updateUndoUi();
        styleChanged();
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
            Message.show(this, "Не удалось открыть выбор файлов");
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
                    Message.show(this, "Подробности скопированы — пришлите их");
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
        else hint("hintAuto", "«Субтитры» внизу: они создадутся сами по речи");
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
                    if (key == null) Message.show(this, "Не удалось открыть картинку");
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
                Message.show(this, "Субтитры сохранены");
            } catch (Throwable t) {
                Message.problem(this, "Не удалось сохранить субтитры", t.getMessage());
            }
        } else if (req == REQ_FONT && data.getData() != null) {
            importFont(data.getData());
        } else if (req == REQ_IMPORT_SRT && data.getData() != null) {
            captionPanel.importSrt(data.getData());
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
            if ("style".equals(panel)) stylePanel.render();
        } catch (Throwable t) {
            Message.problem(this, "Не удалось добавить шрифт", t.getMessage());
        }
    }

    // ====================================================================================
    // Прогресс, распознавание, экспорт
    // ====================================================================================
    /** Не начинать вторую долгую работу, пока первая доделывается в фоне после закрытого экрана. */
    boolean busyElsewhere() {
        String j = runningJob;
        if (j == null || workRunning) return false;
        Message.show(this, "Дождитесь окончания работы «" + j + "»");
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
        int icon = title.startsWith("Создание") ? R.drawable.ic_export : title.equals("Стабилизация") ? R.drawable.ic_steady : title.equals("Следить за лицом") ? R.drawable.ic_face : title.equals("Автозум") ? R.drawable.ic_zoom : R.drawable.ic_mic;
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
                workDlg.setBadge(!(workTitle.startsWith("Распознавание") || workTitle.startsWith("Субтитры")) || SpeechEngine.lastEngine.isEmpty() ? "" : (SpeechEngine.lastEngine.equals("GigaAM") ? "Точная модель GigaAM" : "Быстрая модель Vosk"));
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
            ui.post(() -> Message.show(this, "Отменено"));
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
    void askRecognize() {
        if (Project.clips.isEmpty()) {
            Message.show(this, "Сначала добавьте видео");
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
            Message.show(this, "Сначала добавьте видео");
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
            Message.show(this, "Сначала добавьте видео");
            return;
        }
        final List<Clip> todo = new ArrayList<>();
        for (Clip c : Project.clips) if (!c.photo && (replaceAll || c.cues.isEmpty())) todo.add(c);
        if (todo.isEmpty()) {
            if (videoAt(0) == null) Message.show(this, "В проекте только фото: распознавать нечего");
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
                    ui.post(() -> cl.cues = WordMatching.keepMarks(cl.cues, cues));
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
                    Message.show(this, n == 0 ? "Речь не найдена" : "Готово: строк " + n + ". Проверьте и поправьте.");
                    if (n > 0) hint("hintDrag", "Субтитр двигается пальцем, двумя — размер и поворот");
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

    void saveSrt() {
        if (globalCues().isEmpty()) {
            Message.show(this, "Нет субтитров");
            return;
        }
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/x-subrip").putExtra(Intent.EXTRA_TITLE, "subtitles.srt"), REQ_SAVE_SRT);
    }

    /** Компактные плитки выбора в окне сохранения. */
    void startExport() {
        if (Project.clips.isEmpty()) {
            Message.show(this, "Сначала добавьте видео");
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
        ExportSheet.show(this, c, this::sizeFor, total(), cueCount() > 0, this::checkResult, this::saveChosen);
    }

    private void saveChosen(ExportSheet.Choice c) {
        Project.quality = c.plan.quality;
        Project.fps = c.plan.fps;
        app.bitrateLevel = c.plan.level;
        app.hevc = c.plan.hevc;
        app.save(this);
        setSubtitles(c.subMode, c.subLang);
        boolean changed = Project.aspectIdx != c.aspect;
        if (changed) {
            Project.push();
            Project.aspectIdx = c.aspect;
            onClipsChanged();
        }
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
    void setSubtitles(int mode, String lang) {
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
            Message.show(this, "Сначала добавьте видео");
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
        top.addView(Kit.icon(this, R.drawable.ic_close, Ui.TEXT, "Закрыть", v -> dlg.dismiss()));
        top.addView(Ui.text(this, "Проверка (черновое качество, как в готовом)", Kit.BODY, Ui.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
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
                if (destroyed) new Handler(Looper.getMainLooper()).post(() -> Message.background(this, "Видео готово. " + where));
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
            Message.background(this, "Видео не сохранено: кодер HEVC не запустился. Выберите H.264.");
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
