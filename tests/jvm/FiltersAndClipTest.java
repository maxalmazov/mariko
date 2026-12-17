package com.example.autosubs;

public class FiltersAndClipTest {
    static int ok = 0;
    static void check(boolean c, String m) { if (!c) { System.out.println("FAIL " + m); System.exit(1); } ok++; }
    public static void main(String[] a) throws Exception {
        // Filters: идентичность, Ч/Б, негатив
        float[] id = Filters.matrix(0);
        check(id[0] == 1 && id[6] == 1 && id[12] == 1 && id[18] == 1, "identity");
        float[] bw = Filters.matrix(4);
        float r = bw[0] * 0.5f + bw[1] * 0.5f + bw[2] * 0.5f;
        check(Math.abs(r - 0.5f) < 1e-3, "grey keeps grey");
        check(Math.abs(bw[0] - bw[5]) < 1e-5 && Math.abs(bw[1] - bw[6]) < 1e-5, "bw rows equal");
        float[] neg = Filters.matrix(17);
        check(neg[0] == -1 && neg[4] == 255, "negative");
        for (int i = 0; i < Filters.COLOR_NAMES.length; i++) {
            float[] m = Filters.matrix(i);
            check(m.length == 20, "len " + i);
            for (float v : m) check(!Float.isNaN(v), "nan " + i);
            check(Math.abs(m[18] - 1) < 1e-4 && m[15] == 0 && m[16] == 0 && m[17] == 0, "alpha row " + i);
        }
        check(Filters.isStyle(100) && Filters.styleIndex(100) == 1 && Filters.styleIndex(106) == 7, "style idx");
        float[] half = Filters.matrixFor(6, 0);
        check(Math.abs(half[0] - 1) < 1e-5, "strength 0 = identity");
        // Clip: скорость
        Clip c = new Clip();
        c.srcDurUs = 10_000_000; c.srcStartUs = 2_000_000; c.durationUs = 4_000_000; c.rawW = 1920; c.rawH = 1080;
        Cue q = new Cue(1_000_000, 2_000_000, "x"); c.cues.add(q);
        c.changeSpeed(2f);
        check(c.durationUs == 2_000_000, "speed2 duration " + c.durationUs);
        check(c.srcSpanUs() == 4_000_000, "span unchanged");
        check(q.startUs == 500_000 && q.endUs == 1_000_000, "cue scaled");
        Clip t = c.splitAt(1_000_000);
        check(c.durationUs == 1_000_000 && t.durationUs == 1_000_000, "split dur");
        check(t.srcStartUs == 2_000_000 + 2_000_000, "split src start " + t.srcStartUs);
        check(t.speed == 2f, "split speed");
        c.changeSpeed(0.5f);
        check(c.durationUs == 4_000_000, "slow dur " + c.durationUs);
        // TimeStretch: длина и сохранение тона (нулевые переходы)
        int L = 44100 * 2;
        short[] x = new short[L * 2];
        for (int i = 0; i < L; i++) { short v = (short) (10000 * Math.sin(2 * Math.PI * 440 * i / 44100.0)); x[i * 2] = v; x[i * 2 + 1] = v; }
        for (double sp : new double[]{0.5, 2.0, 1.5}) {
            int M = (int) (L / sp);
            short[] y = TimeStretch.stretch(x, L, M, null);
            check(y.length == M * 2, "stretch len");
            int cross = 0;
            for (int i = 2000; i < M - 2000; i++) if ((y[i * 2] >= 0) != (y[(i - 1) * 2] >= 0)) cross++;
            double hz = cross / 2.0 / ((M - 4000) / 44100.0);
            check(Math.abs(hz - 440) < 25, "pitch kept at speed " + sp + ": " + hz);
        }
        // AudioItem
        AudioItem ai = new AudioItem(); ai.startUs = 1_000_000; ai.durUs = 3_000_000;
        check(ai.endUs(10_000_000) == 4_000_000, "audio end no loop");
        ai.loop = true;
        check(ai.endUs(10_000_000) == 10_000_000, "audio end loop");
        // субтитры дорожек: перекрытие
        Project.audios.clear(); Project.clips.clear();
        Clip c1 = new Clip(); c1.durationUs = 10_000_000; c1.cues.add(new Cue(1_000_000, 3_000_000, "видео"));
        Project.clips.add(c1);
        AudioItem v = new AudioItem(); v.startUs = 2_000_000; v.durUs = 4_000_000; v.subs = true;
        v.cues.add(new Cue(500_000, 1_500_000, "голос"));
        Project.audios.add(v);
        Project.Ctx cx = Project.ctxAt(2_700_000);
        check(cx.audio == v && cx.cue != null && cx.cue.text.equals("голос"), "audio override");
        check(Project.ctxAt(1_500_000).cue.text.equals("видео"), "video cue outside");
        check(Project.ctxAt(5_000_000).cue == null && Project.ctxAt(5_000_000).audio == v, "gap hides video cue");
        v.subs = false;
        check(Project.ctxAt(2_700_000).cue != null && Project.ctxAt(2_700_000).cue.text.equals("видео"), "video source");
        // отмена: копии субтитров дорожки
        v.subs = true;
        Project.push(); v.cues.clear(); v.subs = false; Project.pop();
        check(v.cues.size() == 1 && v.subs, "undo restores audio cues");
        System.out.println("FiltersAndClipTest ok: " + ok);
    }
}
