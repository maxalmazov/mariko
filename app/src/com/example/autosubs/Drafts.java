package com.example.autosubs;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;

/** Черновик проекта: сохраняется сам и поднимается после перезапуска приложения. Хранится только описание монтажа, видеофайлы остаются на месте. */
public final class Drafts {
    private Drafts() {}

    public interface ClipLoader {
        Clip load(Uri u) throws Exception;
        /** Файл фото из памяти приложения. */
        default Clip photo(Uri u) throws Exception { return load(u); }
    }

    // ---- несколько проектов: filesDir/projects/<id>.json, текущий запомнен в настройках
    private static String curName;   // имя текущего проекта (null — автоимя)

    private static android.content.SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("projects", Context.MODE_PRIVATE);
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "projects");
        d.mkdirs();
        return d;
    }

    private static File fileOf(Context c, String id) {
        return new File(dir(c), id + ".json");
    }

    public static File thumbOf(Context c, String id) {
        return new File(dir(c), id + ".jpg");
    }

    /** Текущий проект; старый единственный черновик переносится в список при первом обращении. */
    public static String curId(Context c) {
        File old = new File(c.getFilesDir(), "draft.json");
        if (old.isFile() && sp(c).getString("cur", null) == null) {
            String id = "p" + System.currentTimeMillis();
            old.renameTo(fileOf(c, id));
            sp(c).edit().putString("cur", id).apply();
        }
        return sp(c).getString("cur", null);
    }

    public static void setCur(Context c, String id) {
        sp(c).edit().putString("cur", id).apply();
        curName = null;
    }

    private static File file(Context c) {
        String id = curId(c);
        return fileOf(c, id == null ? "none" : id);
    }

    public static boolean exists(Context c) {
        return file(c).isFile() && file(c).length() > 10;
    }

    /** Убирает текущий проект. */
    public static void delete(Context c) {
        String id = curId(c);
        if (id != null) remove(c, id);
        setCur(c, null);
    }

    public static void remove(Context c, String id) {
        flush();
        fileOf(c, id).delete();
        thumbOf(c, id).delete();
        if (id.equals(sp(c).getString("cur", null))) setCur(c, null);
    }

    public static final class Info {
        public String id, name;
        public long saved, total;
        public int clips;
    }

    /** Все проекты, новые сверху. */
    public static java.util.List<Info> list(Context c) {
        flush();
        curId(c);
        java.util.List<Info> out = new java.util.ArrayList<>();
        File[] fs = dir(c).listFiles((d, n) -> n.endsWith(".json"));
        if (fs == null) return out;
        for (File f : fs) {
            try (FileInputStream in = new FileInputStream(f)) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                JSONObject r = new JSONObject(bo.toString("UTF-8"));
                JSONArray cl = r.getJSONArray("clips");
                Info i = new Info();
                i.id = f.getName().substring(0, f.getName().length() - 5);
                i.saved = r.optLong("saved");
                i.clips = cl.length();
                for (int k = 0; k < cl.length(); k++) i.total += cl.getJSONObject(k).optLong("dur");
                i.name = r.optString("name", "");
                if (i.name.isEmpty()) i.name = defaultName(i.saved);
                out.add(i);
            } catch (Throwable ignored) {
            }
        }
        java.util.Collections.sort(out, (a, b) -> Long.compare(b.saved, a.saved));
        return out;
    }

    static String defaultName(long ts) {
        return "Проект " + new java.text.SimpleDateFormat("d MMM, HH:mm", new java.util.Locale("ru")).format(new java.util.Date(ts));
    }

    public static void rename(Context c, String id, String name) {
        flush();
        try {
            File f = fileOf(c, id);
            JSONObject r;
            try (FileInputStream in = new FileInputStream(f)) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                r = new JSONObject(bo.toString("UTF-8"));
            }
            r.put("name", name);
            try (FileOutputStream os = new FileOutputStream(f)) {
                os.write(r.toString().getBytes("UTF-8"));
            }
            if (id.equals(sp(c).getString("cur", null))) curName = name;
        } catch (Throwable ignored) {
        }
    }

    /** Заголовок текущего проекта для верхней панели. */
    public static String title(Context c) {
        if (curName != null && !curName.isEmpty()) return curName;
        String id = curId(c);
        if (id == null || !fileOf(c, id).isFile()) return "Новый проект";
        return defaultName(fileOf(c, id).lastModified());
    }

    /** Новый пустой проект: текущий остаётся в списке. */
    public static void startNew(Context c) {
        setCur(c, null);
    }

    private static JSONArray cuesJson(java.util.List<Cue> cues) throws Exception {
        JSONArray a = new JSONArray();
        for (Cue q : cues) {
            JSONObject o = new JSONObject().put("s", q.startUs).put("e", q.endUs).put("t", q.text);
            if (q.wordStartUs != null) {
                JSONArray w = new JSONArray();
                for (long v : q.wordStartUs) w.put(v);
                o.put("w", w);
            }
            if (!q.marks().isEmpty()) o.put("k", marksJson(q.marks()));
            a.put(o);
        }
        return a;
    }

    private static JSONArray marksJson(java.util.List<WordMark> l) throws Exception {
        JSONArray a = new JSONArray();
        for (WordMark m : l) {
            JSONObject o = new JSONObject().put("w", m.word);
            if (m.emoji != null) o.put("e", m.emoji);
            if (m.auto) o.put("a", true);
            a.put(o);
        }
        return a;
    }

    private static java.util.List<WordMark> marksFrom(JSONArray a) {
        java.util.List<WordMark> l = new java.util.ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optInt("w", -1) >= 0) l.add(new WordMark(o.optInt("w"), o.has("e") ? o.optString("e") : null, o.optBoolean("a")));
        }
        return l;
    }

    private static java.util.List<Cue> cuesFrom(JSONArray a) {
        java.util.List<Cue> out = new java.util.ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Cue q = new Cue(o.optLong("s"), o.optLong("e"), o.optString("t"));
            JSONArray w = o.optJSONArray("w");
            if (w != null) {
                q.wordStartUs = new long[w.length()];
                for (int k = 0; k < w.length(); k++) q.wordStartUs[k] = w.optLong(k);
            }
            q.setMarks(marksFrom(o.optJSONArray("k")));   // до 4.9.25 ключевых слов не было
            out.add(q);
        }
        return out;
    }

    /**
     * Снимок проекта для сохранения. Создаётся на главном потоке (только копирование полей и субтитров,
     * без построения JSON), а сериализуется и пишется в фоне. Так фон видит согласованное состояние,
     * а главный поток не тратит время на JSON большого проекта.
     */
    static final class Snapshot {
        long posUs, savedAt;
        int vol, aspect, quality, fps;
        boolean keepPitch;
        int[] eq;   // эквалайзер и шумоподавление звука видео
        long[] vkT; int[] vkV;   // точки громкости звука видео
        int subMode;
        String subLang;
        String name;
        final List<Object[]> clips = new java.util.ArrayList<>();   // {Clip-поля..., cues}
        final List<AudioItem> audios = new java.util.ArrayList<>();
        final List<Sticker> stickers = new java.util.ArrayList<>();
    }

    private static JSONArray longsJson(long[] a) {
        JSONArray r = new JSONArray();
        for (long v : a) r.put(v);
        return r;
    }

    private static JSONArray adjJson(int[] a) {
        JSONArray r = new JSONArray();
        for (int v : a) r.put(v);
        return r;
    }

    /** До 4.9.21 чисел было пять, а у окошек коррекции не было: недостающие — ноль. */
    private static int[] adjFrom(JSONArray q) {
        int[] a = new int[Tone.SIZE];
        if (q != null) for (int i = 0; i < Math.min(a.length, q.length()); i++) a[i] = Math.max(-100, Math.min(100, q.optInt(i)));
        return a;
    }

    /** Нетронутая маска не пишется. */
    private static void putMask(JSONObject o, Mask m) throws Exception {
        if (m.equals(new Mask())) return;
        JSONArray r = new JSONArray();
        for (double v : m.values()) r.put(v);
        o.put("mask", r);
    }

    private static void readCurve(JSONObject q, Clip c) {
        JSONArray a = q == null ? null : q.optJSONArray("v");
        long span = q == null ? 0 : q.optLong("span");
        if (a == null || a.length() < 2 || span <= 0) return;   // до 4.9.22 кривых не было
        float[] v = new float[a.length()];
        for (int i = 0; i < v.length; i++) {
            double x = a.optDouble(i);
            v[i] = Double.isNaN(x) ? 1f : Math.max(SpeedCurve.MIN, Math.min(SpeedCurve.MAX, (float) x));
        }
        c.curve = v;
        c.curveSrcUs = q.optLong("from");
        c.curveSpanUs = span;
    }

    private static Mask maskFrom(JSONObject o) {
        JSONArray q = o.optJSONArray("mask");   // до 4.9.21 масок не было
        double[] v = new double[q == null ? 0 : q.length()];
        for (int i = 0; i < v.length; i++) v[i] = q.optDouble(i);
        return Mask.of(v);
    }

    private static int[] eq(AudioItem a) { return new int[]{a.eqLow, a.eqMid, a.eqHigh, a.noise}; }

    /** В старых черновиках эквалайзера и шумоподавления нет: звук остаётся как был. */
    private static void readEq(JSONArray q, AudioItem a) {
        a.eqLow = q == null ? 0 : q.optInt(0);
        a.eqMid = q == null ? 0 : q.optInt(1);
        a.eqHigh = q == null ? 0 : q.optInt(2);
        a.noise = q == null ? 0 : q.optInt(3);
    }

    /**
     * Приглушение под речью. До 4.9.20 оно было одно на проект (old) и держалось всю строку субтитра целиком.
     * Переносим его на каждую музыкальную дорожку с наибольшей чувствительностью: паузы между словами остаются тихими, как раньше.
     */
    private static void readDuck(JSONArray q, JSONArray old, AudioItem a) {
        if (q != null) {
            a.duckOn = q.optInt(0) == 1;
            a.duckPct = q.optInt(1, 45);
            a.duckAttackMs = q.optInt(2, 180);
            a.duckReleaseMs = q.optInt(3, 450);
            a.duckSens = q.optInt(4, 50);
        } else if (old != null && old.optInt(0, 100) < 100 && Ducking.music(a)) {
            a.duckOn = true;
            a.duckPct = old.optInt(0, 100);
            a.duckAttackMs = old.optInt(1, 180);
            a.duckReleaseMs = old.optInt(2, 450);
            a.duckSens = 100;
        }
    }

    static Snapshot snapshot(long posUs) {
        Snapshot sn = new Snapshot();
        sn.posUs = posUs;
        sn.savedAt = System.currentTimeMillis();
        sn.vol = Project.origVolPct;
        sn.keepPitch = Project.keepPitch;
        sn.vkT = Project.videoSound.kfT.clone(); sn.vkV = Project.videoSound.kfV.clone();
        sn.eq = eq(Project.videoSound);
        sn.subMode = Project.subMode;
        sn.subLang = Project.subLang;
        sn.aspect = Project.aspectIdx;
        sn.quality = Project.quality;
        sn.fps = Project.fps;
        sn.name = curName == null ? "" : curName;
        for (Clip c : Project.clips) {
            List<Cue> cues = new java.util.ArrayList<>(c.cues.size());
            for (Cue q : c.cues) cues.add(q.copy());
            sn.clips.add(new Object[]{String.valueOf(c.uri), c.name, c.durationUs, c.srcStartUs, c.speed, c.filter, c.filterPct,
                    c.trans, c.transUs, c.fx, new float[]{c.cropL, c.cropT, c.cropR, c.cropB}, cues, c.adj.clone(), c.volPct,
                    c.photo ? new long[]{c.photoFill ? 1 : 0, c.photoMotion, c.motionUs, c.motionOffUs} : null, c.mask.copy(),
                    c.curve, c.curveSrcUs, c.curveSpanUs, c.framing.copy(), c.zoomKeys});
        }
        for (AudioItem a : Project.audios) {
            AudioItem x = a.copy();
            x.id = a.id;
            sn.audios.add(x);
        }
        for (Sticker st : Project.stickers) sn.stickers.add(st.copy());
        return sn;
    }

    public static String toJson(long posUs) throws Exception {
        return toJson(snapshot(posUs));
    }

    @SuppressWarnings("unchecked")
    static String toJson(Snapshot sn) throws Exception {
        JSONObject root = new JSONObject();
        root.put("v", 1).put("pos", sn.posUs).put("vol", sn.vol).put("pitch", sn.keepPitch).put("burn", TimedText.burns(sn.subMode))
                .put("subMode", sn.subMode).put("subLang", sn.subLang)
                .put("aspect", sn.aspect).put("quality", sn.quality).put("fps", sn.fps)
                .put("saved", sn.savedAt).put("name", sn.name)
                .put("vkt", longsJson(sn.vkT)).put("vkv", adjJson(sn.vkV)).put("veq", adjJson(sn.eq));
        JSONArray cl = new JSONArray();
        FramingJson framing = new FramingJson();
        for (Object[] c : sn.clips) {
            float[] cr = (float[]) c[10];
            JSONObject o = new JSONObject().put("uri", c[0]).put("name", c[1]).put("dur", c[2])
                    .put("src", c[3]).put("speed", (double) (Float) c[4]).put("filter", c[5]).put("fpct", c[6])
                    .put("trans", c[7]).put("transUs", c[8]).put("fx", c[9])
                    .put("crop", new JSONArray().put((double) cr[0]).put((double) cr[1]).put((double) cr[2]).put((double) cr[3]))
                    .put("cues", cuesJson((List<Cue>) c[11]))
                    .put("adj", adjJson((int[]) c[12])).put("vol", c[13]);
            if (c[14] != null) o.put("photo", longsJson((long[]) c[14]));   // только у фото: видео пишется как раньше
            putMask(o, (Mask) c[15]);
            if (c[16] != null) {   // только у части с кривой
                JSONArray v = new JSONArray();
                for (float x : (float[]) c[16]) v.put((double) x);
                o.put("curve", new JSONObject().put("v", v).put("from", c[17]).put("span", c[18]));
            }
            framing.put(o, (Framing) c[19]);
            JSONArray zoom = ZoomKey.json((ZoomKey[]) c[20]);
            if (zoom != null) o.put("zoom", zoom);   // только у приближённых: остальные пишутся как раньше
            cl.put(o);
        }
        root.put("clips", cl);
        if (framing.tracks() != null) root.put("tracks", framing.tracks());
        JSONArray au = new JSONArray();
        for (AudioItem a : sn.audios) {
            JSONObject ao = new JSONObject().put("uri", String.valueOf(a.uri)).put("id", a.id).put("video", a.video).put("in", a.inUs).put("src", a.srcDurUs).put("spd", a.speed).put("cl", a.cropL).put("ct", a.cropT).put("cr", a.cropR).put("cb", a.cropB).put("flt", a.filter).put("fp", a.filterPct).put("adj", adjJson(a.adj)).put("name", a.name).put("voice", a.voice)
                    .put("start", a.startUs).put("dur", a.durUs).put("vol", a.volPct).put("mute", a.muteVideo)
                    .put("loop", a.loop).put("subs", a.subs).put("fx", a.fx).put("eq", adjJson(eq(a))).put("dk", adjJson(new int[]{a.duckOn ? 1 : 0, a.duckPct, a.duckAttackMs, a.duckReleaseMs, a.duckSens})).put("fin", a.fadeInUs).put("fout", a.fadeOutUs).put("kt", longsJson(a.kfT)).put("kv", adjJson(a.kfV)).put("key", new JSONArray().put(a.keyOn ? 1 : 0).put(a.keyColor).put(a.keySim).put(a.keySmooth)).put("spill", a.keySpill).put("feather", a.feather).put("cues", cuesJson(a.cues));
            putMask(ao, a.mask);
            au.put(ao);
        }
        root.put("audios", au);
        JSONArray st = new JSONArray();
        for (Sticker s : sn.stickers) {
            JSONObject o = new JSONObject().put("key", s.key).put("s", s.startUs).put("e", s.endUs).put("cx", s.cx).put("cy", s.cy)
                    .put("sc", s.scale).put("rot", s.rot).put("al", s.alpha).put("anim", s.anim);
            if (TextTitle.is(s.key)) o.put("app", s.appear).put("appUs", s.appearUs);
            JSONArray ks = new JSONArray();
            for (Sticker.Key k : s.keys) ks.put(new JSONObject().put("t", k.t).put("cx", k.cx).put("cy", k.cy).put("sc", k.scale).put("rot", k.rot).put("al", k.alpha));
            o.put("keys", ks);
            st.put(o);
        }
        root.put("stickers", st);
        return root.toString();
    }

    /** Запись на диск идёт в одном фоновом потоке, по порядку. */
    private static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static volatile java.util.concurrent.Future<?> pending;
    /** Номер последнего запрошенного сохранения для каждого проекта: устаревший снимок не перезапишет новый. */
    private static final java.util.Map<String, Long> LATEST = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicLong SEQ = new java.util.concurrent.atomic.AtomicLong();
    /** Последняя ошибка записи (null — всё хорошо). Показывается в диагностике. */
    public static volatile String lastError;

    /** Дождаться фоновой записи (перед чтением списка, переименованием, открытием). */
    public static void flush() {
        java.util.concurrent.Future<?> f = pending;
        if (f == null) return;
        try { f.get(5, java.util.concurrent.TimeUnit.SECONDS); } catch (Throwable ignored) { }
    }

    /**
     * Надёжная запись: во временный файл в той же папке, fsync, затем переименование поверх старого.
     * Если процесс убьют посередине, останется либо старый черновик, либо новый, но не обрезанный.
     */
    static void writeAtomically(File dst, byte[] data) throws java.io.IOException {
        File tmp = new File(dst.getParentFile(), dst.getName() + ".tmp");
        try (FileOutputStream os = new FileOutputStream(tmp)) {
            os.write(data);
            os.flush();
            os.getFD().sync();
        }
        if (!tmp.renameTo(dst)) {
            tmp.delete();
            throw new java.io.IOException("не удалось заменить " + dst.getName());
        }
    }

    /** Сохраняет черновик, если в проекте что-то есть. Пустой проект черновик не затирает. */
    public static void save(Context c, long posUs) {
        if (Project.clips.isEmpty()) return;
        try {
            String id = curId(c);
            if (id == null) {
                id = "p" + System.currentTimeMillis();
                sp(c).edit().putString("cur", id).apply();
            }
            final String pid = id;
            final Snapshot sn = snapshot(posUs);
            final long seq = SEQ.incrementAndGet();
            LATEST.put(pid, seq);
            final File dst = fileOf(c, id), th = thumbOf(c, id);
            final android.graphics.Bitmap thumb = th.exists() ? null : Project.clips.get(0).thumb;
            pending = IO.submit(() -> {
                Long latest = LATEST.get(pid);
                if (latest != null && latest > seq) return;   // уже есть более новый снимок в очереди
                try {
                    writeAtomically(dst, toJson(sn).getBytes("UTF-8"));
                    lastError = null;
                    if (thumb != null && !thumb.isRecycled() && !th.exists()) {
                        try (FileOutputStream os = new FileOutputStream(th)) {
                            thumb.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, os);
                        }
                    }
                } catch (Throwable t) {
                    lastError = String.valueOf(t.getMessage());   // старый черновик остаётся целым
                    PerfMon.event("Черновик не сохранён: " + t);
                }
            });
        } catch (Throwable t) {
            lastError = String.valueOf(t.getMessage());
        }
    }

    /** Тексты всех черновиков для поиска нужных файлов; null вместо того, который не прочитался. */
    static List<String> texts(Context c) {
        flush();
        List<String> out = new java.util.ArrayList<>();
        File[] fs = dir(c).listFiles((d, n) -> n.contains(".json"));
        if (fs == null) out.add(null);
        else for (File f : fs) {
            try (FileInputStream in = new FileInputStream(f)) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                out.add(bo.toString("UTF-8"));
            } catch (Throwable t) {
                out.add(null);
            }
        }
        return out;
    }

    /** Краткое описание для вопроса «продолжить?»; null, если черновика нет или он не читается. */
    public static String summary(Context c) {
        try {
            JSONObject r = new JSONObject(read(c));
            JSONArray cl = r.getJSONArray("clips");
            long total = 0;
            for (int i = 0; i < cl.length(); i++) total += cl.getJSONObject(i).optLong("dur");
            return "Частей: " + cl.length() + ", длина " + Ui.fmtClock(total) + ", сохранён "
                    + new java.text.SimpleDateFormat("d MMM, HH:mm", new java.util.Locale("ru")).format(new java.util.Date(r.optLong("saved")));
        } catch (Throwable t) {
            return null;
        }
    }

    private static String read(Context c) throws IOException {
        try (FileInputStream in = new FileInputStream(file(c))) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            return bo.toString("UTF-8");
        }
    }

    /** Доступен ли ещё звуковой файл дорожки. */
    interface AudioCheck { boolean readable(Uri u); }

    /**
     * Восстанавливает проект. Файлы, к которым доступ потерян, пропускаются; их список — в problems.
     * @return позиция на таймлайне
     */
    public static long restore(Context c, ClipLoader loader, StringBuilder problems) throws Exception {
        flush();
        return load(new JSONObject(read(c)), loader, u -> {
            try (java.io.InputStream in = c.getContentResolver().openInputStream(u)) {
                return in != null;
            } catch (Throwable t) {
                return false;
            }
        }, problems);
    }

    /** Разбор черновика без Android-окружения: файлы проверяют loader и audio. Проверяется тестом. */
    static long load(JSONObject r, ClipLoader loader, AudioCheck audio, StringBuilder problems) throws Exception {
        curName = r.optString("name", "");
        if (curName.isEmpty()) curName = null;
        java.util.List<Clip> clips = new java.util.ArrayList<>();
        JSONArray cl = r.getJSONArray("clips");
        java.util.List<Object> tracks = FramingJson.read(r.optJSONArray("tracks"));
        for (int i = 0; i < cl.length(); i++) {
            JSONObject o = cl.getJSONObject(i);
            String name = o.optString("name", "видео");
            try {
                Uri file = Uri.parse(o.getString("uri"));
                JSONArray ph = o.optJSONArray("photo");   // у видео и в старых черновиках нет
                Clip k = ph == null ? loader.load(file) : loader.photo(file);
                if (ph != null) {
                    k.photo = true;
                    k.name = name;
                    k.photoFill = ph.optInt(0, 1) == 1;
                    k.photoMotion = ph.optInt(1, PhotoMotion.ZOOM_IN);
                    k.motionUs = ph.optLong(2);
                    k.motionOffUs = ph.optLong(3);
                }
                k.srcStartUs = o.optLong("src", k.srcStartUs);
                k.speed = (float) o.optDouble("speed", 1.0);
                k.durationUs = o.optLong("dur", k.durationUs);
                k.filter = o.optInt("filter");
                k.filterPct = o.optInt("fpct", 100);
                k.trans = o.optInt("trans");
                k.transUs = o.optLong("transUs", 500000L);
                k.fx = o.optInt("fx");
                k.volPct = Math.max(0, Math.min(100, o.optInt("vol", 100)));   // в старых черновиках нет
                JSONArray adjA = o.optJSONArray("adj");   // в старых черновиках коррекции нет
                k.adj = adjFrom(adjA);
                k.mask = maskFrom(o);
                readCurve(o.optJSONObject("curve"), k);
                k.framing = FramingJson.of(o, tracks);
                k.zoomKeys = ZoomKey.of(o.optJSONArray("zoom"));
                JSONArray cr = o.optJSONArray("crop");
                if (cr != null && cr.length() == 4) k.setCrop((float) cr.getDouble(0), (float) cr.getDouble(1), (float) cr.getDouble(2), (float) cr.getDouble(3));
                k.cues = cuesFrom(o.optJSONArray("cues"));
                clips.add(k);
            } catch (Throwable t) {
                problems.append(problems.length() > 0 ? ", " : "").append(name);
            }
        }
        if (clips.isEmpty()) throw new IOException("Ни один файл из черновика не открылся: система закрыла доступ к файлам");
        Project.clearAll();
        Project.cleared = false;
        Project.clips.addAll(clips);
        Project.origVolPct = r.optInt("vol", 100);
        Project.keepPitch = r.optBoolean("pitch", true);   // до 4.9.22 высота голоса всегда сохранялась
        JSONArray dk = r.optJSONArray("duck");   // черновики до 4.9.20: одна настройка на проект
        Project.videoSound.kfT = new long[0]; Project.videoSound.kfV = new int[0];
        readEq(r.optJSONArray("veq"), Project.videoSound);
        JSONArray vkt = r.optJSONArray("vkt"), vkv = r.optJSONArray("vkv");   // необязательно
        if (vkt != null && vkv != null && vkt.length() == vkv.length()) {
            for (int q = 0; q < vkt.length(); q++) Project.videoSound.setKey(vkt.optLong(q), vkv.optInt(q, 100), -1);
        }
        // раньше был только переключатель «показывать на видео»
        Project.subMode = r.optInt("subMode", r.optBoolean("burn", true) ? TimedText.BURNED : TimedText.NONE) & TimedText.BOTH;
        Project.subLang = r.optString("subLang", TimedText.LANGS[0]);
        Project.aspectIdx = r.optInt("aspect", 0);
        Project.quality = r.optInt("quality", 1080);
        Project.fps = r.optInt("fps", 30);
        java.util.HashMap<Integer, Integer> idMap = new java.util.HashMap<>();
        JSONArray au = r.optJSONArray("audios");
        if (au != null) for (int i = 0; i < au.length(); i++) {
            JSONObject o = au.getJSONObject(i);
            AudioItem a = new AudioItem();
            a.uri = Uri.parse(o.getString("uri"));
            a.name = o.optString("name", "звук");
            a.voice = o.optBoolean("voice");
            a.video = o.optBoolean("video");
            a.startUs = o.optLong("start");
            a.durUs = o.optLong("dur");
            a.volPct = o.optInt("vol", 100);
            a.fadeInUs = o.optLong("fin", 0);
            a.fadeOutUs = o.optLong("fout", 0);
            JSONArray ky = o.optJSONArray("key");   // хромакей наложения, необязательно
            if (ky != null && ky.length() == 4) { a.keyOn = ky.optInt(0) == 1; a.keyColor = ky.optInt(1, 0x00B140); a.keySim = ky.optInt(2, 40); a.keySmooth = ky.optInt(3, 10); }
            a.keySpill = Math.max(0, Math.min(100, o.optInt("spill", 80)));   // до 4.9.26 всегда было 0,8
            a.feather = o.optInt("feather", 0);
            JSONArray kt = o.optJSONArray("kt"), kv = o.optJSONArray("kv");   // точки громкости, необязательно
            if (kt != null && kv != null && kt.length() == kv.length()) {
                for (int q = 0; q < kt.length(); q++) a.setKey(kt.optLong(q), kv.optInt(q, 100), -1);
            }
            a.muteVideo = o.optBoolean("mute");
            a.loop = o.optBoolean("loop");
            a.subs = o.optBoolean("subs");
            a.fx = o.optInt("fx");
            readEq(o.optJSONArray("eq"), a);
            readDuck(o.optJSONArray("dk"), dk, a);
            a.speed = (float) o.optDouble("spd", 1);
            a.cropL = (float) o.optDouble("cl", 0);
            a.cropT = (float) o.optDouble("ct", 0);
            a.cropR = (float) o.optDouble("cr", 1);
            a.cropB = (float) o.optDouble("cb", 1);
            a.inUs = o.optLong("in");
            a.srcDurUs = o.optLong("src");
            if (!a.video && a.srcDurUs <= 0) a.srcDurUs = a.durUs;   // раньше дорожки не обрезались: длина дорожки — длина файла
            a.filter = o.optInt("flt");
            a.filterPct = o.optInt("fp", 100);
            a.adj = adjFrom(o.optJSONArray("adj"));
            a.mask = maskFrom(o);
            idMap.put(o.optInt("id", -1), a.id);
            a.cues = cuesFrom(o.optJSONArray("cues"));
            if (audio.readable(a.uri)) {
                Project.audios.add(a);
            } else {
                problems.append(problems.length() > 0 ? ", " : "").append(a.name);
            }
        }
        JSONArray st = r.optJSONArray("stickers");
        if (st != null) for (int i = 0; i < st.length(); i++) {
            JSONObject o = st.getJSONObject(i);
            Sticker s = new Sticker();
            s.key = o.getString("key");
            if (StickerStore.isOverlay(s.key)) {
                Integer nid = idMap.get(StickerStore.overlayId(s.key));
                if (nid == null) continue;
                s.key = StickerStore.overlayKey(nid, StickerStore.overlayShape(s.key));
            }
            s.startUs = o.optLong("s");
            s.endUs = o.optLong("e");
            s.cx = (float) o.optDouble("cx", 0.5);
            s.cy = (float) o.optDouble("cy", 0.4);
            s.scale = (float) o.optDouble("sc", 0.25);
            s.rot = (float) o.optDouble("rot", 0);
            s.alpha = (float) o.optDouble("al", 1);
            s.anim = o.optInt("anim");
            s.appear = Math.max(0, Math.min(TitleAnimation.POP, o.optInt("app", TitleAnimation.NONE)));   // до 4.9.21 не было
            s.appearUs = Math.max(TitleAnimation.MIN_US, Math.min(TitleAnimation.MAX_US, o.optLong("appUs", TitleAnimation.DEFAULT_US)));
            JSONArray ks = o.optJSONArray("keys");
            if (ks != null) for (int k = 0; k < ks.length(); k++) {
                JSONObject ko = ks.getJSONObject(k);
                Sticker.Key key = new Sticker.Key();
                key.t = ko.optLong("t");
                key.cx = (float) ko.optDouble("cx");
                key.cy = (float) ko.optDouble("cy");
                key.scale = (float) ko.optDouble("sc");
                key.rot = (float) ko.optDouble("rot");
                key.alpha = (float) ko.optDouble("al", 1);
                s.keys.add(key);
            }
            Project.stickers.add(s);
        }
        return r.optLong("pos");
    }
}
