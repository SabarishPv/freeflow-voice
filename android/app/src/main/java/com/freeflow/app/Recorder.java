package com.freeflow.app;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.io.ByteArrayOutputStream;

/**
 * Records 16 kHz mono PCM into memory only. Nothing is written to storage.
 * stop() hands the bytes over and drops the internal buffer.
 */
final class Recorder {
    interface LevelListener { void onLevel(float level); }

    static final int RATE = 16000;
    private static final int MAX_SECONDS = 300;

    private AudioRecord rec;
    private Thread thread;
    private volatile boolean running;
    private ByteArrayOutputStream pcm;

    boolean isRecording() { return running; }

    /** Returns false if the mic could not be opened (no permission / busy). */
    boolean start(LevelListener listener) {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int size = Math.max(min, RATE / 5 * 2);
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size * 2);
        } catch (SecurityException | IllegalArgumentException e) {
            return false;
        }
        if (rec.getState() != AudioRecord.STATE_INITIALIZED) { rec.release(); rec = null; return false; }

        pcm = new ByteArrayOutputStream(RATE * 2 * 20);
        running = true;
        rec.startRecording();
        final AudioRecord r = rec;
        final ByteArrayOutputStream out = pcm;
        thread = new Thread(() -> {
            byte[] buf = new byte[size];
            long max = (long) RATE * 2 * MAX_SECONDS;
            while (running) {
                int n = r.read(buf, 0, buf.length);
                if (n <= 0) continue;
                synchronized (out) { out.write(buf, 0, n); }
                if (listener != null) listener.onLevel(rms(buf, n));
                if (out.size() >= max) running = false;
            }
        }, "ff-rec");
        thread.start();
        return true;
    }

    /** Stops and returns the raw PCM; the recorder keeps no copy. */
    byte[] stop() {
        running = false;
        try { if (thread != null) thread.join(500); } catch (InterruptedException ignored) { }
        if (rec != null) {
            try { rec.stop(); } catch (IllegalStateException ignored) { }
            rec.release();
        }
        rec = null; thread = null;
        byte[] data;
        if (pcm == null) return new byte[0];
        synchronized (pcm) { data = pcm.toByteArray(); pcm.reset(); }
        pcm = null;
        return data;
    }

    private static float rms(byte[] b, int n) {
        long sum = 0; int count = n / 2;
        for (int i = 0; i + 1 < n; i += 2) {
            int s = (short) ((b[i] & 0xff) | (b[i + 1] << 8));
            sum += (long) s * s;
        }
        if (count == 0) return 0;
        double r = Math.sqrt(sum / (double) count) / 32768.0;
        return (float) Math.min(1.0, r * 12);
    }

    /** Wraps raw 16-bit PCM in a WAV header, in memory. */
    static byte[] toWav(byte[] pcm) {
        byte[] out = new byte[44 + pcm.length];
        int byteRate = RATE * 2;
        putStr(out, 0, "RIFF"); putInt(out, 4, 36 + pcm.length); putStr(out, 8, "WAVE");
        putStr(out, 12, "fmt "); putInt(out, 16, 16); putShort(out, 20, 1); putShort(out, 22, 1);
        putInt(out, 24, RATE); putInt(out, 28, byteRate); putShort(out, 32, 2); putShort(out, 34, 16);
        putStr(out, 36, "data"); putInt(out, 40, pcm.length);
        System.arraycopy(pcm, 0, out, 44, pcm.length);
        return out;
    }

    private static void putStr(byte[] b, int o, String s) { for (int i = 0; i < 4; i++) b[o + i] = (byte) s.charAt(i); }
    private static void putInt(byte[] b, int o, int v) { for (int i = 0; i < 4; i++) b[o + i] = (byte) (v >> (8 * i)); }
    private static void putShort(byte[] b, int o, int v) { b[o] = (byte) v; b[o + 1] = (byte) (v >> 8); }
}
