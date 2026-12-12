package dev.lukider.lboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/**
 * Фон приложения: на чёрном медленно плывут три пятна тёплого золотого света и мерцают искры,
 * как подсветка в дорогом салоне. Всё считается из времени, кадр раз в 40 мс, пока окно на экране.
 */
final class Aurora extends View {
    private final Paint p = new Paint(1);
    private final float dp;
    private final long born = System.nanoTime();
    private final float[][] sparks = new float[34][4];          // x, y, размер, фаза

    Aurora(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        Random r = new Random(1488228L);
        for (float[] s : sparks) { s[0] = r.nextFloat(); s[1] = r.nextFloat(); s[2] = 0.5f + r.nextFloat() * 1.3f; s[3] = r.nextFloat() * 6.28f; }
    }

    @Override
    protected void onDraw(Canvas c) {
        float t = (System.nanoTime() - born) / 1e9f;
        float w = getWidth(), h = getHeight();
        c.drawColor(Brand.BG);
        blob(c, w * (0.25f + 0.12f * (float) Math.sin(t * 0.11f)), h * (0.18f + 0.06f * (float) Math.cos(t * 0.09f)), w * 0.75f, 0x30E8B85C);
        blob(c, w * (0.85f + 0.10f * (float) Math.cos(t * 0.07f)), h * (0.55f + 0.10f * (float) Math.sin(t * 0.08f)), w * 0.8f, 0x22C48A35);
        blob(c, w * (0.30f + 0.15f * (float) Math.sin(t * 0.05f + 2)), h * (0.92f + 0.05f * (float) Math.cos(t * 0.06f)), w * 0.7f, 0x1EF6D58A);
        p.setShader(null);
        for (float[] s : sparks) {
            float y = ((s[1] - t * 0.006f * s[2]) % 1f + 1f) % 1f;
            float a = 0.25f + 0.75f * (0.5f + 0.5f * (float) Math.sin(t * 1.3f + s[3]));
            a *= Math.min(1f, Math.min(y, 1 - y) / 0.06f);         // у краёв тает: ушла вверх, вернётся снизу незаметно
            p.setColor(0xFFFFE6A8);
            p.setAlpha((int) (110 * a));
            c.drawCircle(s[0] * w, y * h, s[2] * dp, p);
        }
        postInvalidateDelayed(40);
    }

    private void blob(Canvas c, float x, float y, float r, int color) {
        p.setColor(0xFF000000);
        p.setShader(new RadialGradient(x, y, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
    }
}
