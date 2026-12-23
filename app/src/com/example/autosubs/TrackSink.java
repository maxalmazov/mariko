package com.example.autosubs;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTimestamp;
import android.media.AudioTrack;

/** Вывод звука через AudioTrack с точным учётом, сколько уже прозвучало. */
final class TrackSink implements LanePlayer.Sink {
    private final AudioTrack t;
    private final int cap;
    private final AudioTimestamp ts = new AudioTimestamp();
    private long written;

    TrackSink() {
        int min = AudioTrack.getMinBufferSize(SoundMix.RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        int bytes = Math.max(min * 2, SoundMix.RATE / 10 * 4);
        t = new AudioTrack(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build(),
                new AudioFormat.Builder().setSampleRate(SoundMix.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                bytes, AudioTrack.MODE_STREAM, android.media.AudioManager.AUDIO_SESSION_ID_GENERATE);
        if (t.getState() != AudioTrack.STATE_INITIALIZED) {
            t.release();
            throw new IllegalStateException("AudioTrack");
        }
        cap = t.getBufferSizeInFrames();
    }

    private long head() { return t.getPlaybackHeadPosition() & 0xFFFFFFFFL; }

    @Override public void play() { t.play(); }

    @Override public void stop() {
        if (written == 0) return;
        t.pause();
        t.flush();
        written = 0;
    }

    @Override public int free() { return (int) Math.max(0, cap - (written - head())); }

    @Override public void write(short[] pcm, int frames) {
        int n = t.write(pcm, 0, frames * 2, AudioTrack.WRITE_NON_BLOCKING);
        written += frames;   // место проверено заранее; если телефон взял меньше, уход поправит follow()
        if (n < 0) throw new IllegalStateException("AudioTrack " + n);
    }

    @Override public long played() {
        long h = Math.min(head(), written);
        // отметка времени учитывает и задержку динамика, но сразу после пуска бывает старой
        if (t.getTimestamp(ts)) {
            long p = ts.framePosition + (System.nanoTime() - ts.nanoTime) * SoundMix.RATE / 1_000_000_000L;
            if (ts.framePosition <= written && p <= h + SoundMix.RATE / 50 && h - p < SoundMix.RATE / 2) return Math.max(0, Math.min(p, written));
        }
        return h;
    }

    @Override public void close() {
        try { t.release(); } catch (Throwable ignored) { }
    }
}
