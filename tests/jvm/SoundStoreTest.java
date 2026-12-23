package com.example.autosubs;

import android.net.Uri;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Processed sound: the presets keep their sound, one source is processed once and joins are seamless. */
public class SoundStoreTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }

    static final int RATE = 44100;
    static int decoded;

    /** Speech-like bursts over noise; the same moment of a file always gives the same samples. */
    static int sample(long f) {
        double t = f / (double) RATE, a = ((long) (t * 2)) % 2 == 0 ? 0.12 : 0.004;
        return (int) Math.round(32767 * (a * Math.sin(2 * Math.PI * 220 * t) + 0.3 * a * Math.sin(2 * Math.PI * 3000 * t) + 0.002 * Math.sin(f * 12.9898 % 6.28)));
    }

    static long decode(Uri u, File out, long startUs, long frames, Cancel c, SoundStore.Part part) throws IOException {
        if (u.toString().contains("silent")) return -1;
        decoded++;
        long from = startUs * RATE / 1_000_000, end = Math.min(from + frames, 90L * RATE);   // the file is 90 s long
        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(out), 1 << 16)) {
            for (long f = from; f < end; f++) {
                if ((f & 65535) == 0) { c.check(); part.on((f - from) / (float) frames); }
                int s = sample(f);
                for (int k = 0; k < 2; k++) { o.write(s); o.write(s >> 8); }
            }
        }
        return end - from;
    }

    static File dir() throws IOException { return Files.createTempDirectory("sound").toFile(); }

    static Clip part(String u, long src, long dur) {
        Clip c = new Clip();
        c.uri = Uri.parse(u);
        c.srcStartUs = src; c.durationUs = dur; c.srcDurUs = 90_000_000; c.hasAudio = true;
        return c;
    }

    static final AudioItem PLAIN = new AudioItem();

    static short[] mix(SoundStore st, List<Clip> clips, List<AudioItem> audios, SoundStore.Need need) throws Exception {
        SoundStore.Ready r = st.prepare(clips, audios, need, new Cancel(), null);
        SoundMix.Files fs = new SoundMix.Files();
        SoundMix m = new SoundMix(clips, audios, PLAIN, 100, r, fs);
        short[] out = new short[(int) m.total * 2], b = new short[1000 * 2];
        for (long p = 0; p < m.total; p += 1000) {
            int n = (int) Math.min(1000, m.total - p);
            m.render(p, n, true, true, b);
            System.arraycopy(b, 0, out, (int) p * 2, n * 2);
        }
        fs.close();
        return out;
    }

    public static void main(String[] a) throws Exception {
        presets();
        parts();
        cache();
        System.out.println("SoundStoreTest ok: " + ok);
    }

    /** SHA-1 of every preset's output, taken from 4.9.19 before processing moved to whole sources. */
    static void presets() throws Exception {
        String[] was = {"b6609576dc0d1057f8e322066d742254776a0f62", "ad877def99233b5958057aa2e0b0ce585670a967",
                "9f2848ae3c37aa369766f46b1f1273ea86685d20", "c3ebb4d5cfe4e3d0e69a18426ec5f31353487986"};
        File in = File.createTempFile("gold", ".pcm"), out = File.createTempFile("gold", ".out");
        Random r = new Random(7);
        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(in))) {
            for (int i = 0; i < RATE * 4; i++) {
                double t = i / 44100.0, k = ((int) (t * 2) % 2 == 0) ? 0.12 : 0;
                double s = k * Math.sin(2 * Math.PI * 220 * t) + 0.05 * k * Math.sin(2 * Math.PI * 5000 * t) + 0.002 * r.nextGaussian();
                int l = (int) Math.round(s * 32767), q = (int) Math.round(s * 0.8 * 32767);
                o.write(l); o.write(l >> 8); o.write(q); o.write(q >> 8);
            }
        }
        for (int k = 1; k < 5; k++) {
            AudioFx.apply(in, out, new SoundFx(k, 0, 0, 0, 0), new Cancel(), null);
            StringBuilder b = new StringBuilder();
            for (byte x : java.security.MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(out.toPath()))) b.append(String.format("%02x", x));
            check(b.toString().equals(was[k - 1]), "preset " + k + " sounds as before");
        }
        in.delete();
        out.delete();
    }

    static void parts() throws Exception {
        SoundStore st = new SoundStore(dir(), 1L << 30, SoundStoreTest::decode);
        for (int fx = 0; fx < 5; fx++) {
            Clip whole = part("content://a", 1_234_567, 20_000_000);
            whole.fx = fx;
            decoded = 0;
            short[] one = mix(st, Collections.singletonList(whole), Collections.emptyList(), SoundStore.Need.ALL);
            check(decoded == (fx == 0 ? 1 : 0), "the source is decoded once for all settings");
            // the same recording as 40 parts
            List<Clip> many = new ArrayList<>();
            Clip cur = whole.duplicate();
            for (int i = 0; i < 39; i++) { Clip t = cur.splitAt(333_333 + i * 7919); many.add(cur); cur = t; }
            many.add(cur);
            decoded = 0;
            check(Arrays.equals(one, mix(st, many, Collections.emptyList(), SoundStore.Need.ALL)) && decoded == 0, "40 parts give the same samples, preset " + fx);
            // with pieces cut out: every remaining sample is the one from the whole recording (away from the 3 ms edges)
            List<Clip> cut = new ArrayList<>();
            for (int i = 0; i < 40; i += 2) cut.add(many.get(i));
            short[] x = mix(st, cut, Collections.emptyList(), SoundStore.Need.ALL);
            long at = 0;
            for (Clip c : cut) {
                long s = SoundStore.frame(at), e = SoundStore.frame(at + c.durationUs), src = SoundStore.frame(c.srcStartUs) - SoundStore.frame(1_234_567);
                boolean same = true;
                for (long f = s + SoundMix.EDGE; f < e - SoundMix.EDGE; f++) same &= x[(int) f * 2] == one[(int) (src + f - s) * 2];
                check(same, "a piece keeps the level of the whole");
                at += c.durationUs;
            }
            check(decoded == 0, "nothing decoded again after cutting");
        }
        // speed: processed first, stretched after; length exact
        Clip c = part("content://a", 0, 3_000_000);
        c.fx = 2;
        c.speed = 2f;
        short[] f = mix(st, Collections.singletonList(c), Collections.emptyList(), SoundStore.Need.PROCESSED);
        long loud = 0;
        for (short v : f) loud = Math.max(loud, Math.abs(v));
        check(f.length == 3 * RATE * 2 && loud > 3000, "a fast part sounds");
        // a file without sound is asked once and stays silent
        Clip no = part("content://silent", 0, 1_000_000);
        no.fx = 1;
        SoundStore.Ready r = st.prepare(Collections.singletonList(no), Collections.emptyList(), SoundStore.Need.ALL, new Cancel(), null);
        check(r.isEmpty() && r.complete, "no sound is not an endless job");

        // tracks: range, loop on the real length, fades
        AudioItem t = new AudioItem();
        t.uri = Uri.parse("content://m");
        t.srcDurUs = 90_000_000; t.inUs = 10_000_000; t.durUs = 2_000_000; t.loop = true;
        Clip v = part("content://silent", 0, 7_000_000);
        short[] m = mix(st, Collections.singletonList(v), Collections.singletonList(t), SoundStore.Need.ALL);
        boolean loops = true;
        for (int i = 0; i < 2 * RATE; i += 7) loops &= m[i * 2] == m[(i + 2 * RATE) * 2] && m[i * 2] == sample(10L * RATE + i);
        check(loops, "a trimmed track loops its own range");
        // a curve: exact length, its own file, needed for preview even without processing; the pitch switch asks for another file
        Clip cu = PreviewPlaybackTest.video("c", 0, 6_000_000, 1);
        check(!SoundStore.ownSpeed(cu), "normal speed needs no file");
        cu.changeCurve(SpeedCurve.PRESETS[1]);
        java.util.List<Clip> one = java.util.Collections.singletonList(cu);
        java.util.List<AudioItem> none = java.util.Collections.emptyList();
        SoundStore cs = new SoundStore(java.nio.file.Files.createTempDirectory("cv").toFile(), 1L << 30, SoundStoreTest::decode);
        SoundStore.Ready cr = cs.prepare(one, none, SoundStore.Need.PROCESSED, new Cancel(), null);
        check(cr.complete && cr.of(cu).frames == SoundStore.frame(cu.durationUs), "curve: exact length");
        check(cs.ready(one, none, SoundStore.Need.ALL).of(cu).file.equals(cr.of(cu).file), "preview and export use the same file");
        String key = cs.key(one, none);
        Project.keepPitch = false;
        check(cs.ready(one, none, SoundStore.Need.PROCESSED).of(cu) == null && !cs.key(one, none).equals(key), "another pitch, another sound");
        Project.keepPitch = true;
        check(cs.ready(one, none, SoundStore.Need.RAW).of(cu).frames == SoundStore.frame(6_000_000), "raw sound has no curve");

        // raw sound for pause search ignores processing and speed
        SoundMix.Pcm p = st.prepare(Collections.singletonList(c), Collections.emptyList(), SoundStore.Need.RAW, new Cancel(), null).of(c);
        check(p.off == 0 && p.frames == 6 * RATE, "raw range in source time");
    }

    static void cache() throws Exception {
        File d = dir();
        PcmCache pc = new PcmCache(d, 1000);
        long now = System.currentTimeMillis();
        File[] f = new File[4];
        for (int i = 0; i < 4; i++) {
            f[i] = pc.done(Files.write(pc.temp().toPath(), new byte[400]).toFile(), pc.file("k" + i, 0, 1000 * (i + 1)));
            f[i].setLastModified(now - 100_000 + i * 10_000);
        }
        pc.trim(Collections.singletonList(f[0]), 0);
        check(f[0].exists() && !f[1].exists() && !f[2].exists() && f[3].exists(), "oldest unused files go first, used ones stay");
        check(pc.find("k3", 500, 4000).equals(f[3]) && pc.find("k3", 0, 4001) == null, "only a file with the whole range fits");
        File part = pc.temp();
        Files.write(part.toPath(), new byte[10]);
        part.setLastModified(now - 7_200_000);
        pc.trim(Collections.emptyList(), 0);
        check(!part.exists(), "leftovers of a killed job are removed");

        // an export keeps reading a file that the cache has removed
        SoundStore st = new SoundStore(dir(), 1L << 30, SoundStoreTest::decode);
        Clip c = part("content://a", 0, 2_000_000);
        SoundStore.Ready r = st.prepare(Collections.singletonList(c), Collections.emptyList(), SoundStore.Need.ALL, new Cancel(), null);
        SoundMix.Files fs = new SoundMix.Files();
        SoundMix m = new SoundMix(Collections.singletonList(c), Collections.emptyList(), PLAIN, 100, r, fs);
        for (File x : r.files) check(x.delete(), "deleted");
        short[] b = new short[2000];
        m.render(RATE / 4, 1000, true, true, b);
        check(b[200] == sample(RATE / 4 + 100), "still plays");
        fs.close();

        // «clear cache» in the settings removes the folder
        d = dir();
        SoundStore s3 = new SoundStore(d, 1L << 30, SoundStoreTest::decode);
        check(d.delete() && s3.prepare(Collections.singletonList(c), Collections.emptyList(), SoundStore.Need.ALL, new Cancel(), null).complete, "works after clearing");

        // cancelling leaves nothing half-made
        d = dir();
        final Cancel stop = new Cancel();
        SoundStore s2 = new SoundStore(d, 1L << 30, (u, out, start, frames, cn, part2) -> {
            long n = decode(u, out, start, frames, cn, x -> { });
            stop.flag = true;
            return n;
        });
        c.fx = 1;
        try {
            s2.prepare(Collections.singletonList(c), Collections.emptyList(), SoundStore.Need.PROCESSED, stop, null);
            throw new AssertionError("must stop");
        } catch (java.util.concurrent.CancellationException e) { ok++; }
        int parts = 0;
        for (File x : d.listFiles()) if (x.getName().endsWith(".part")) parts++;
        check(parts == 0 && !s2.ready(Collections.singletonList(c), Collections.emptyList(), SoundStore.Need.PROCESSED).complete, "not ready, no leftovers");
        c.fx = 0;
        check(s2.ready(Collections.singletonList(c), Collections.emptyList(), SoundStore.Need.PROCESSED).isEmpty(), "no processing: nothing to play, the old path stays");
    }
}
