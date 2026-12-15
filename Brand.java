package dev.lukider.lboard;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

/** Имя, автор и фирменные цвета Lboard: чёрный с золотом, как на иконке. */
final class Brand {
    static final String NAME = "Lboard";
    static final String AUTHOR = "Lukider";
    static final String VERSION = "1.7.1";

    // чёрный с золотом: тьма чуть тёплая, золото от светлого шампанского до тёмного
    static final int BG = 0xFF0A0907, CARD = 0xFF15130F, CARD_HI = 0xFF1D1A14, LINE = 0xFF2B261C;
    static final int TEXT = 0xFFF5EFE3, MUTED = 0xFF9C937F;
    static final int GOLD_HI = 0xFFF6D58A, GOLD_LO = 0xFFC48A35, ACCENT = 0xFFE8B85C;
    static final int[] KEYS = { 0xFFFFD87A, 0xFFF7C65E, 0xFFEAB248, 0xFFD89A36, 0xFFC0822A };
    private static final int[][] CELLS = { { 0, 0 }, { 0, 1 }, { 0, 2 }, { 1, 2 }, { 2, 2 } };

    /** Знак: буква L из пяти клавиш. size: сторона квадрата, в котором он рисуется. */
    static void drawMark(Canvas c, float x, float y, float size, Paint p, float glow) {
        float cell = size / 3f, gap = cell * 0.16f;
        for (int i = 0; i < CELLS.length; i++)
            drawKey(c, i, x + CELLS[i][0] * cell + gap / 2, y + CELLS[i][1] * cell + gap / 2, cell - gap, p, 1f, 0f, glow);
    }

    /** Где стоит клавиша знака i (в клетках 3x3): для интро, которое роняет их по одной. */
    static int col(int i) { return CELLS[i][0]; }
    static int row(int i) { return CELLS[i][1]; }

    /** Одна клавиша знака: стекло с бликом. alpha 0..1, flash: вспышка при приземлении 0..1. */
    static void drawKey(Canvas c, int i, float kx, float ky, float w, Paint p, float alpha, float flash, float glow) {
        float r = w * 0.32f;
        RectF k = new RectF(kx, ky, kx + w, ky + w);
        int col = KEYS[i];
        int a = Math.round(255 * Math.max(0, Math.min(1, alpha)));
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        p.setAlpha(a);
        p.setShader(new LinearGradient(0, ky, 0, ky + w, lighter(col, 0.12f + 0.5f * flash), darker(col, 0.6f + 0.4f * flash), Shader.TileMode.CLAMP));
        if (glow > 0) p.setShadowLayer(glow, 0, glow * 0.25f, (col & 0x00FFFFFF) | ((int) (0x88 * alpha) << 24));
        c.drawRoundRect(k, r, r, p);
        p.clearShadowLayer();
        p.setShader(null);
        p.setColor(0x5AFFFFFF);                                   // блик на верхней половине
        p.setAlpha((int) (0x5A * Math.max(0, Math.min(1, alpha))));
        k.set(kx + w * 0.07f, ky + w * 0.06f, kx + w * 0.93f, ky + w * 0.48f);
        c.drawRoundRect(k, r * 0.8f, r * 0.8f, p);
    }

    static int lighter(int c, float t) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return 0xFF000000 | ((int) (r + (255 - r) * t) << 16) | ((int) (g + (255 - g) * t) << 8) | (int) (b + (255 - b) * t);
    }

    static int darker(int c, float t) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return 0xFF000000 | ((int) (r * t) << 16) | ((int) (g * t) << 8) | (int) (b * t);
    }
}
