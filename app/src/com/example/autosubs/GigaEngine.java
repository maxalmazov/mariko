package com.example.autosubs;

import android.content.Context;

import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.SileroVadModelConfig;
import com.k2fsa.sherpa.onnx.SpeechSegment;
import com.k2fsa.sherpa.onnx.Vad;
import com.k2fsa.sherpa.onnx.VadModelConfig;

import java.io.BufferedInputStream;
import java.io.RandomAccessFile;
import java.io.BufferedOutputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Распознавание речи моделью GigaAM v3 (русский, с пунктуацией) через sherpa-onnx. Модель докачивается отдельно (ModelStore). Работает без интернета. */
public final class GigaEngine {
    private GigaEngine() {}

    private static OfflineRecognizer recognizer;
    /** Что получилось в последний раз: для экрана настроек (помогает понять, почему слова пропущены или сдвинуты). */
    public static volatile String lastDiag = "";   // дублируется в настройки, см. SpeechEngine.saveDiag

    private static final int SR = 16000;
    private static final int PAD = (int) (0.25 * SR);
    private static final int MERGE_GAP = (int) (0.45 * SR);
    private static final int MAX_CHUNK = 12 * SR;

    public static boolean available(Context c) {
        return ModelStore.installed(c);
    }

    private static synchronized OfflineRecognizer recognizer(Context c) {
        if (recognizer != null) return recognizer;
        OfflineNemoEncDecCtcModelConfig nemo = new OfflineNemoEncDecCtcModelConfig();
        nemo.setModel(ModelStore.file(c, 0).getAbsolutePath());
        OfflineModelConfig mc = new OfflineModelConfig();
        mc.setNemo(nemo);
        mc.setTokens(ModelStore.file(c, 1).getAbsolutePath());
        mc.setNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)));
        mc.setProvider("cpu");
        mc.setDebug(false);
        OfflineRecognizerConfig rc = new OfflineRecognizerConfig();
        rc.setModelConfig(mc);
        rc.setDecodingMethod("greedy_search");
        recognizer = new OfflineRecognizer(null, rc);
        return recognizer;
    }

    public static synchronized void release() {
        if (recognizer != null) {
            recognizer.release();
            recognizer = null;
        }
    }

    /** VAD чувствительнее обычного: тихая и быстрая речь не должна теряться. */
    private static Vad newVad(Context c) {
        SileroVadModelConfig s = new SileroVadModelConfig();
        s.setModel(ModelStore.file(c, 2).getAbsolutePath());
        s.setThreshold(0.38f);
        s.setMinSilenceDuration(0.45f);
        s.setMinSpeechDuration(0.12f);
        s.setWindowSize(512);
        s.setMaxSpeechDuration(20f);
        VadModelConfig v = new VadModelConfig();
        v.setSileroVadModelConfig(s);
        v.setSampleRate(SR);
        v.setNumThreads(1);
        v.setProvider("cpu");
        v.setDebug(false);
        return new Vad(null, v);
    }

    /** Слова из токенов: «▁при» «вет» «,» → «привет,», времена в секундах от начала куска. Если меток времени нет или они странные, оцениваем по длине слов. */
    static int rescaled = 0;

    static List<CueBuilder.Word> wordsFrom(String[] tokens, float[] ts, double segDur, double offset) {
        return wordsFrom(tokens, ts, segDur, offset, segDur > 1.0 ? 0.25 : 0.0, segDur > 1.0 ? segDur - 0.25 : segDur);
    }

    /** vs..ve — где в куске реально слышен голос (секунды от начала куска). */
    static List<CueBuilder.Word> wordsFrom(String[] tokens, float[] ts, double segDur, double offset, double vs, double ve) {
        List<CueBuilder.Word> out = new ArrayList<>();
        if (tokens == null || tokens.length == 0) return out;
        boolean haveTs = ts != null && ts.length == tokens.length;
        if (haveTs) {
            float prev = -1f;
            for (float t : ts) {
                if (t < -0.01f || t > segDur + 1.0 || t + 0.001f < prev) {
                    haveTs = false;
                    break;
                }
                prev = t;
            }
            if (haveTs && tokens.length > 3 && ts[ts.length - 1] - ts[0] < 0.05f) haveTs = false;
            // Масштаб меток времени бывает неверным (слова «слипаются» в начале куска или растягиваются).
            // Кусок идёт с запасом ~0.25 с по краям, значит первое слово около 0.25 с, а начало последнего — около конца минус 0.55 с.
            if (haveTs && tokens.length > 3 && ve - vs > 1.0) {
                double span = ts[ts.length - 1] - ts[0];
                double want = ve - vs - 0.55;
                double ratio = span / want;
                if (ratio < 0.8 || ratio > 1.2) {
                    float[] n = new float[ts.length];
                    double k = span > 0.05 ? want / span : 1.0;
                    for (int i = 0; i < ts.length; i++) n[i] = (float) (vs + (ts[i] - ts[0]) * k);
                    ts = n;
                    rescaled++;
                }
            }
        }
        int totalChars = 0;
        for (String t : tokens) totalChars += Math.max(1, t.replace("▁", "").length());
        List<StringBuilder> txt = new ArrayList<>();
        List<Double> st = new ArrayList<>();
        int cum = 0;
        boolean sep = true;   // следующий видимый токен начинает новое слово
        for (int i = 0; i < tokens.length; i++) {
            String t = tokens[i];
            if (t == null || t.equals("<unk>")) continue;
            boolean isSep = t.startsWith("▁") || t.startsWith(" ");
            String body = t.replace("▁", "").replace(" ", "");
            double time = haveTs ? ts[i] : vs + Math.max(0.1, ve - vs - 0.4) * cum / totalChars;
            cum += Math.max(1, body.length());
            if (isSep) sep = true;
            if (body.isEmpty()) continue;
            boolean punct = body.matches("[.,!?;:…\\-—»)]+");
            if (txt.isEmpty() || (sep && !punct)) {
                txt.add(new StringBuilder(body));
                st.add(time);
            } else {
                txt.get(txt.size() - 1).append(body);
            }
            sep = false;
        }
        for (int i = 0; i < txt.size(); i++) {
            double s = st.get(i);
            double e = i + 1 < txt.size() ? st.get(i + 1) : Math.min(segDur, s + 0.5);
            if (e <= s) e = s + 0.2;
            out.add(new CueBuilder.Word(txt.get(i).toString(), offset + s, offset + e));
        }
        return out;
    }

    private static short[] readShorts(RandomAccessFile f, int start, int len) throws IOException {
        byte[] b = new byte[len * 2];
        f.seek(2L * start);
        f.readFully(b);
        short[] r = new short[len];
        for (int i = 0; i < len; i++) r[i] = (short) ((b[2 * i] & 0xFF) | (b[2 * i + 1] << 8));
        return r;
    }

    /** Режет длинный кусок в самом тихом месте посередине, пока он не станет достаточно коротким. */
    private static void split(RandomAccessFile f, int s, int e, List<int[]> out) throws IOException {
        if (e - s <= MAX_CHUNK) {
            out.add(new int[]{s, e});
            return;
        }
        int lo = s + (int) ((e - s) * 0.35), hi = s + (int) ((e - s) * 0.65);
        short[] x = readShorts(f, lo, hi - lo);
        int win = SR / 50;   // 20 мс
        long best = Long.MAX_VALUE;
        int bestAt = (lo + hi) / 2;
        for (int i = 0; i + win <= x.length; i += win / 2) {
            long sum = 0;
            for (int k = 0; k < win; k++) sum += Math.abs(x[i + k]);
            if (sum < best) {
                best = sum;
                bestAt = lo + i + win / 2;
            }
        }
        split(f, s, bestAt, out);
        split(f, bestAt, e, out);
    }

    public static List<Cue> recognize(Context c, File pcmFile, Cancel cancel, int maxChars, SpeechEngine.ProgressCb cb) throws Exception {
        List<CueBuilder.Word> words = new ArrayList<>();
        if (pcmFile == null || !pcmFile.exists()) return new ArrayList<>();
        cb.update("Загрузка модели GigaAM…", -1f);
        OfflineRecognizer rec = recognizer(c);
        File raw = new File(c.getCacheDir(), "rec16k.raw");
        List<int[]> segs = new ArrayList<>();
        long totalSamples = 0;
        Vad vad = newVad(c);
        try {
            // Проход 1: переводим звук в 16 кГц моно, пишем во временный файл и ищем речь.
            long total = pcmFile.length();
            Downsampler ds = new Downsampler(Resampler.OUT_RATE, SR);
            byte[] buf = new byte[4 * 8192];
            short[] pcm16 = new short[8192];
            byte[] wb = new byte[2 * 8192];
            float[] win = new float[512];
            int wn = 0;
            long done = 0;
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(pcmFile), 1 << 16));
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(raw), 1 << 16)) {
                while (true) {
                    cancel.check();
                    int n = readFull(in, buf);
                    if (n <= 0) break;
                    n -= n % 4;
                    int k = ds.process(buf, n, pcm16);
                    for (int i = 0; i < k; i++) {
                        wb[2 * i] = (byte) pcm16[i];
                        wb[2 * i + 1] = (byte) (pcm16[i] >> 8);
                        win[wn++] = pcm16[i] / 32768f;
                        if (wn == win.length) {
                            vad.acceptWaveform(win);
                            wn = 0;
                        }
                    }
                    out.write(wb, 0, 2 * k);
                    totalSamples += k;
                    collect(vad, segs, cancel);
                    done += n;
                    cb.update("Ищу, где звучит речь…", total > 0 ? 0.30f * Math.min(1f, done / (float) total) : 0f);
                }
                if (wn > 0) {
                    float[] rest = new float[512];
                    System.arraycopy(win, 0, rest, 0, wn);
                    vad.acceptWaveform(rest);
                }
            }
            vad.flush();
            collect(vad, segs, cancel);
        } finally {
            vad.release();
        }
        int N = (int) Math.min(Integer.MAX_VALUE, totalSamples);

        // Расширяем куски на 0.25 с по краям и склеиваем близкие: слова на границах не теряются.
        List<int[]> merged = new ArrayList<>();
        for (int[] sg : segs) {
            int s = Math.max(0, sg[0] - PAD), e = Math.min(N, sg[0] + sg[1] + PAD);
            if (e <= s) continue;
            int[] last = merged.isEmpty() ? null : merged.get(merged.size() - 1);
            if (last != null && s - last[1] < MERGE_GAP && e - last[0] <= 18 * SR) last[1] = Math.max(last[1], e);
            else merged.add(new int[]{s, e});
        }
        rescaled = 0;
        String firstTs = "";
        int usedTs = 0, chunks = 0;
        long speechSamples = 0;
        try (RandomAccessFile f = new RandomAccessFile(raw, "r")) {
            List<int[]> parts = new ArrayList<>();
            for (int[] m : merged) split(f, m[0], m[1], parts);
            for (int[] p : parts) speechSamples += p[1] - p[0];
            long doneSamples = 0;
            for (int[] p : parts) {
                cancel.check();
                int len = p[1] - p[0];
                if (len < SR / 5) continue;
                short[] x = readShorts(f, p[0], len);
                float peak = 1f;
                for (short v : x) peak = Math.max(peak, Math.abs((int) v));
                float gain = Math.max(0.5f, Math.min(6f, 0.7f * 32768f / peak));
                double vs = 0.25, ve = len / (double) SR - 0.25;
                {
                    int w20 = SR / 50;
                    float thr = Math.max(60f, peak * 0.06f);
                    int first = -1, lastI = -1;
                    for (int i = 0; i + w20 <= len; i += w20 / 2) {
                        long sum = 0;
                        for (int q = 0; q < w20; q++) sum += Math.abs(x[i + q]);
                        if (sum / (float) w20 > thr) {
                            if (first < 0) first = i;
                            lastI = i + w20;
                        }
                    }
                    if (first >= 0 && lastI - first > SR / 4) {
                        vs = first / (double) SR;
                        ve = lastI / (double) SR;
                    }
                }
                float[] samples = new float[len];
                for (int i = 0; i < len; i++) samples[i] = Math.max(-1f, Math.min(1f, x[i] * gain / 32768f));
                OfflineStream s = rec.createStream();
                try {
                    s.acceptWaveform(samples, SR);
                    rec.decode(s);
                    OfflineRecognizerResult r = rec.getResult(s);
                    float[] ts = r.getTimestamps();
                    if (ts != null && r.getTokens() != null && ts.length == r.getTokens().length && ts.length > 0) usedTs++;
                    if (chunks == 0 && ts != null && ts.length > 0) firstTs = String.format(java.util.Locale.ROOT, "первая метка %.2f..%.2f с из %.1f", ts[0], ts[ts.length - 1], len / (double) SR);
                    words.addAll(wordsFrom(r.getTokens(), ts, len / (double) SR, p[0] / (double) SR, vs, ve));
                } finally {
                    s.release();
                }
                chunks++;
                doneSamples += len;
                cb.update("Распознаю речь…", 0.30f + 0.70f * Math.min(1f, doneSamples / (float) Math.max(1, speechSamples)));
            }
        } finally {
            raw.delete();
        }
        // Мягкий сдвиг подсветки слов (настройка), чтобы акцент не убегал вперёд.
        double shift = SpeechEngine.hlShiftMs(c) / 1000.0;
        double prev = 0;
        for (CueBuilder.Word w : words) {
            w.s = Math.max(prev, w.s + shift);
            w.e = Math.max(w.s + 0.05, w.e + shift);
            prev = w.s;
        }
        lastDiag = String.format(java.util.Locale.ROOT, "Звук %.0f с, речи найдено %.0f с, кусков %d, слов %d, метки времени модели: %s (подправлено в %d кусках; %s), сдвиг подсветки %+d мс",
                N / (double) SR, speechSamples / (double) SR, chunks, words.size(), usedTs == chunks && chunks > 0 ? "да" : (usedTs == 0 ? "нет (время оценено по длине слов)" : "частично"), rescaled, firstTs.isEmpty() ? "меток нет" : firstTs, Math.round(shift * 1000));
        SpeechEngine.saveDiag(c, lastDiag);
        return CueBuilder.build(words, maxChars, 4.5, 0.8);
    }

    private static void collect(Vad vad, List<int[]> segs, Cancel cancel) throws Exception {
        while (!vad.empty()) {
            cancel.check();
            SpeechSegment seg = vad.front();
            vad.pop();
            float[] sm = seg.getSamples();
            if (sm != null && sm.length > 0) segs.add(new int[]{seg.getStart(), sm.length});
        }
    }

    private static int readFull(DataInputStream in, byte[] b) throws IOException {
        int off = 0;
        while (off < b.length) {
            int r = in.read(b, off, b.length - off);
            if (r < 0) break;
            off += r;
        }
        return off;
    }
}
