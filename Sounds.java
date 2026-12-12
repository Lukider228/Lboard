package dev.lukider.lboard;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Random;

/**
 * Звуки нажатий синтезируются один раз в WAV: мягкий "поп" (тон быстро съезжает вниз, как лопнувший
 * пузырёк, плюс тихий щелчок шума). Не звенит и не стучит деревом. Играются через медиа, поэтому слышны
 * в наушниках и на беззвучке.
 */
final class Sounds {
    static final int KEY = 0, SPACE = 1, DEL = 2, ENTER = 3;
    private static final int RATE = 48000;

    /**                            тон Гц, затухание тона мс, срез шума Гц, затухание шума мс */
    private static final float[][] SHAPE = {
        { 820, 7f, 4200, 2f },
        { 600, 9f, 3600, 2.5f },
        { 700, 6f, 4000, 2f },
        { 520, 11f, 3200, 3f },
    };

    static void write(File f, int type) throws Exception {
        float[] s = SHAPE[type];
        int n = RATE * 48 / 1000;
        float[] x = new float[n];
        Random rnd = new Random(31 + type);
        float a = (float) (1 - Math.exp(-2 * Math.PI * s[2] / RATE)), lp = 0, peak = 0;
        double phase = 0;
        for (int i = 0; i < n; i++) {
            float t = i / (float) RATE * 1000f;                       // мс
            float attack = Math.min(1f, t / 1.0f);
            // тон начинается на треть выше и за 12 мс съезжает к своему: "поп", а не стук
            float freq = s[0] * (1f + 0.33f * (float) Math.exp(-t / 4f));
            phase += 2 * Math.PI * freq / RATE;
            float body = (float) Math.sin(phase) * (float) Math.exp(-t / s[1]);
            lp += a * ((rnd.nextFloat() * 2 - 1) - lp);
            float noise = lp * (float) Math.exp(-t / s[3]);
            x[i] = attack * (0.85f * body + 0.35f * noise);
            peak = Math.max(peak, Math.abs(x[i]));
        }
        byte[] pcm = new byte[n * 2];
        for (int i = 0; i < n; i++) {
            int v = Math.round(x[i] / peak * 0.7f * 32767);
            pcm[2 * i] = (byte) v;
            pcm[2 * i + 1] = (byte) (v >> 8);
        }
        FileOutputStream out = new FileOutputStream(f);
        out.write(header(pcm.length));
        out.write(pcm);
        out.close();
    }

    /** 30 мс тишины: будит звук при открытии клавиатуры, чтобы первые нажатия не ждали его и не звучали пачкой. */
    static void silence(File f) throws Exception {
        byte[] pcm = new byte[RATE * 30 / 1000 * 2];
        FileOutputStream out = new FileOutputStream(f);
        out.write(header(pcm.length));
        out.write(pcm);
        out.close();
    }

    private static byte[] header(int dataLen) {
        byte[] h = new byte[44];
        put(h, 0, "RIFF"); le(h, 4, 36 + dataLen, 4); put(h, 8, "WAVE");
        put(h, 12, "fmt "); le(h, 16, 16, 4); le(h, 20, 1, 2); le(h, 22, 1, 2);
        le(h, 24, RATE, 4); le(h, 28, RATE * 2, 4); le(h, 32, 2, 2); le(h, 34, 16, 2);
        put(h, 36, "data"); le(h, 40, dataLen, 4);
        return h;
    }

    private static void put(byte[] h, int at, String s) { for (int i = 0; i < 4; i++) h[at + i] = (byte) s.charAt(i); }
    private static void le(byte[] h, int at, int v, int n) { for (int i = 0; i < n; i++) h[at + i] = (byte) (v >> (8 * i)); }
}
