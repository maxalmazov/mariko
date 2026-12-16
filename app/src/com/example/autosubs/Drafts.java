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

/** Черновик проекта: сохраняется сам и поднимается после перезапуска приложения. Хранится только описание монтажа, видеофайлы остаются на месте. */
public final class Drafts {
    private Drafts() {}

    public interface ClipLoader {
        Clip load(Uri u) throws Exception;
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
            a.put(o);
        }
        return a;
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
            out.add(q);
        }
        return out;
    }

    public static String toJson(long posUs) throws Exception {
        JSONObject root = new JSONObject();
        root.put("v", 1).put("pos", posUs).put("vol", Project.origVolPct).put("burn", Project.burn)
                .put("aspect", Project.aspectIdx).put("quality", Project.quality).put("fps", Project.fps)
                .put("saved", System.currentTimeMillis()).put("name", curName == null ? "" : curName);
        JSONArray cl = new JSONArray();
        for (Clip c : Project.clips) {
            cl.put(new JSONObject().put("uri", String.valueOf(c.uri)).put("name", c.name).put("dur", c.durationUs)
                    .put("src", c.srcStartUs).put("speed", c.speed).put("filter", c.filter).put("fpct", c.filterPct)
                    .put("trans", c.trans).put("transUs", c.transUs).put("fx", c.fx)
                    .put("crop", new JSONArray().put(c.cropL).put(c.cropT).put(c.cropR).put(c.cropB))
                    .put("cues", cuesJson(c.cues)));
        }
        root.put("clips", cl);
        JSONArray au = new JSONArray();
        for (AudioItem a : Project.audios) {
            au.put(new JSONObject().put("uri", String.valueOf(a.uri)).put("id", a.id).put("video", a.video).put("in", a.inUs).put("src", a.srcDurUs).put("spd", a.speed).put("cl", a.cropL).put("ct", a.cropT).put("cr", a.cropR).put("cb", a.cropB).put("flt", a.filter).put("fp", a.filterPct).put("name", a.name).put("voice", a.voice)
                    .put("start", a.startUs).put("dur", a.durUs).put("vol", a.volPct).put("mute", a.muteVideo)
                    .put("loop", a.loop).put("subs", a.subs).put("fx", a.fx).put("cues", cuesJson(a.cues)));
        }
        root.put("audios", au);
        JSONArray st = new JSONArray();
        for (Sticker s : Project.stickers) {
            JSONObject o = new JSONObject().put("key", s.key).put("s", s.startUs).put("e", s.endUs).put("cx", s.cx).put("cy", s.cy)
                    .put("sc", s.scale).put("rot", s.rot).put("al", s.alpha).put("anim", s.anim);
            JSONArray ks = new JSONArray();
            for (Sticker.Key k : s.keys) ks.put(new JSONObject().put("t", k.t).put("cx", k.cx).put("cy", k.cy).put("sc", k.scale).put("rot", k.rot).put("al", k.alpha));
            o.put("keys", ks);
            st.put(o);
        }
        root.put("stickers", st);
        return root.toString();
    }

    /** Сохраняет черновик, если в проекте что-то есть. Пустой проект черновик не затирает. */
    /** Запись на диск идёт в фоне: в длинном проекте JSON большой, и запись на главном потоке давала бы подтормаживания. */
    private static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static volatile java.util.concurrent.Future<?> pending;

    /** Дождаться фоновой записи (перед чтением списка, переименованием, открытием). */
    public static void flush() {
        java.util.concurrent.Future<?> f = pending;
        if (f == null) return;
        try { f.get(3, java.util.concurrent.TimeUnit.SECONDS); } catch (Throwable ignored) { }
    }

    public static void save(Context c, long posUs) {
        if (Project.clips.isEmpty()) return;
        try {
            String id = curId(c);
            if (id == null) {
                id = "p" + System.currentTimeMillis();
                sp(c).edit().putString("cur", id).apply();
            }
            final byte[] b = toJson(posUs).getBytes("UTF-8");   // снимок состояния — сразу, на текущем потоке
            final File dst = fileOf(c, id), th = thumbOf(c, id);
            final File tmp = new File(c.getFilesDir(), "draft.tmp");
            final android.graphics.Bitmap thumb = th.exists() ? null : Project.clips.get(0).thumb;
            pending = IO.submit(() -> {
                try {
                    try (FileOutputStream os = new FileOutputStream(tmp)) {
                        os.write(b);
                    }
                    tmp.renameTo(dst);
                    if (thumb != null && !thumb.isRecycled() && !th.exists()) {
                        try (FileOutputStream os = new FileOutputStream(th)) {
                            thumb.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, os);
                        }
                    }
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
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

    /**
     * Восстанавливает проект. Файлы, к которым доступ потерян, пропускаются; их список — в problems.
     * @return позиция на таймлайне
     */
    public static long restore(Context c, ClipLoader loader, StringBuilder problems) throws Exception {
        flush();
        JSONObject r = new JSONObject(read(c));
        curName = r.optString("name", "");
        if (curName.isEmpty()) curName = null;
        java.util.List<Clip> clips = new java.util.ArrayList<>();
        JSONArray cl = r.getJSONArray("clips");
        for (int i = 0; i < cl.length(); i++) {
            JSONObject o = cl.getJSONObject(i);
            String name = o.optString("name", "видео");
            try {
                Clip k = loader.load(Uri.parse(o.getString("uri")));
                k.srcStartUs = o.optLong("src", k.srcStartUs);
                k.speed = (float) o.optDouble("speed", 1.0);
                k.durationUs = o.optLong("dur", k.durationUs);
                k.filter = o.optInt("filter");
                k.filterPct = o.optInt("fpct", 100);
                k.trans = o.optInt("trans");
                k.transUs = o.optLong("transUs", 500000L);
                k.fx = o.optInt("fx");
                JSONArray cr = o.optJSONArray("crop");
                if (cr != null && cr.length() == 4) k.setCrop((float) cr.getDouble(0), (float) cr.getDouble(1), (float) cr.getDouble(2), (float) cr.getDouble(3));
                k.cues = cuesFrom(o.optJSONArray("cues"));
                clips.add(k);
            } catch (Throwable t) {
                problems.append(problems.length() > 0 ? ", " : "").append(name);
            }
        }
        if (clips.isEmpty()) throw new IOException("Ни одно видео из черновика не открылось: система закрыла доступ к файлам");
        Project.clearAll();
        Project.cleared = false;
        Project.clips.addAll(clips);
        Project.origVolPct = r.optInt("vol", 100);
        Project.burn = r.optBoolean("burn", true);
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
            a.startUs = o.optLong("start");
            a.durUs = o.optLong("dur");
            a.volPct = o.optInt("vol", 100);
            a.muteVideo = o.optBoolean("mute");
            a.loop = o.optBoolean("loop");
            a.subs = o.optBoolean("subs");
            a.fx = o.optInt("fx");
            a.video = o.optBoolean("video");
            a.speed = (float) o.optDouble("spd", 1);
            a.cropL = (float) o.optDouble("cl", 0);
            a.cropT = (float) o.optDouble("ct", 0);
            a.cropR = (float) o.optDouble("cr", 1);
            a.cropB = (float) o.optDouble("cb", 1);
            a.inUs = o.optLong("in");
            a.srcDurUs = o.optLong("src");
            a.filter = o.optInt("flt");
            a.filterPct = o.optInt("fp", 100);
            idMap.put(o.optInt("id", -1), a.id);
            a.cues = cuesFrom(o.optJSONArray("cues"));
            try (java.io.InputStream in = c.getContentResolver().openInputStream(a.uri)) {
                if (in == null) throw new IOException();
                Project.audios.add(a);
            } catch (Throwable t) {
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
