package dev.lukider.lboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/**
 * Интро Lboard. Полное (при первом запуске версии и по нажатию на знак): ночь светлеет, пять клавиш
 * по одной падают на место с пружиной и вспыхивают, по знаку проходит косой блик, имя проявляется
 * по буквам, следом "by Lukider", и всё уходит вперёд, открывая настройки. Короткое (остальные
 * запуски) то же самое быстрее и без блика. Нажатие пропускает интро.
 */
final class IntroView extends View {

    interface Done { void done(); }

    private final boolean full;
    private final Done done;
    private final float dp;
    private final Paint p = new Paint(1), tp = new Paint(1);
    private final RectF rf = new RectF();
    private final float[][] dots = new float[42][5];      // x, y, радиус, скорость, фаза
    private long start = -1;
    private float skipAt = -1;
    private boolean finished;
    private final float total;

    IntroView(Context c, boolean full, Done done) {
        super(c);
        this.full = full;
        this.done = done;
        this.dp = c.getResources().getDisplayMetrics().density;
        this.total = full ? 3.0f : 1.25f;
        Random r = new Random(228);
        for (float[] d : dots) { d[0] = r.nextFloat(); d[1] = r.nextFloat(); d[2] = 0.6f + r.nextFloat() * 1.8f; d[3] = 0.008f + r.nextFloat() * 0.02f; d[4] = r.nextFloat() * 6.28f; }
        tp.setTextAlign(Paint.Align.LEFT);
    }

    private float exitAt() { return skipAt >= 0 ? skipAt : total - 0.6f; }

    @Override
    protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        if (start < 0) start = now;
        float T = (now - start) / 1e9f;
        float exit = exitAt();
        float end = exit + 0.6f;
        if (T >= end) {
            if (!finished) { finished = true; post(done::done); }
            return;
        }
        float w = getWidth(), h = getHeight();
        float out = Ui.outCubic((T - exit) / 0.6f);          // уход: 0 -> 1
        float all = 1 - out;
        float sp = full ? 1f : 0.42f;                        // короткое интро быстрее

        // фон: ночь светлеет, в середине разгорается свечение
        p.setShader(null);
        p.setColor(0xFF000000);
        p.setAlpha(Math.round(255 * all));
        p.setShader(new LinearGradient(0, 0, w * 0.4f, h, 0xFF1C1710, 0xFF050403, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float glowIn = Ui.outCubic(T / (0.9f * sp));
        float cx = w / 2f, cy = h * 0.43f;
        p.setColor(0xFF000000);
        p.setAlpha(Math.round(255 * all * glowIn));
        p.setShader(new RadialGradient(cx, cy, Math.max(w, h) * 0.55f, 0x55E8B85C, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(cx + w * 0.12f, cy + h * 0.08f, w * 0.5f, 0x33C48A35, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // искры: медленно поднимаются и мерцают
        for (float[] d : dots) {
            float y = ((d[1] - T * d[3] * 3f) % 1f + 1f) % 1f;
            float tw = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(T * 2.2f + d[4]));
            tw *= Math.min(1f, Math.min(y, 1 - y) / 0.06f);        // у краёв тает, а не перескакивает снизу вверх
            p.setColor(0xFFFFE6A8);
            p.setAlpha(Math.round(150 * tw * all * glowIn));
            c.drawCircle(d[0] * w, y * h, d[2] * dp, p);
        }

        // знак: клавиши падают по одной
        float size = Math.min(w, h) * 0.30f;
        float scaleOut = 1f + 0.08f * out;
        float mx = cx - size / 2f, my = cy - size / 2f - size * 0.05f;
        float cell = size / 3f, gap = cell * 0.16f, kw = cell - gap;
        int save = c.save();
        c.scale(scaleOut, scaleOut, cx, cy);
        for (int i = 0; i < 5; i++) {
            float t0 = (0.18f + i * 0.1f) * sp, dur = 0.62f * sp;
            float k = (T - t0) / dur;
            if (k <= 0) continue;
            float pos = Ui.outBack(k, 1.9f);
            float alpha = Ui.clamp(k * 3f) * all;
            float fall = (1 - pos) * -size * 0.55f;
            float sc = 0.55f + 0.45f * Ui.outBack(k, 1.4f);
            float land = (T - (t0 + dur * 0.45f)) / (0.35f * sp);
            // вспышка приземления: за 40 мс разгорается и гаснет (раньше включалась сразу на полную, скачком)
            float flash = land <= 0 || land >= 1 ? 0 : land < 0.12f ? land / 0.12f : 1 - Ui.outCubic((land - 0.12f) / 0.88f);
            float kx = mx + Brand.col(i) * cell + gap / 2, ky = my + Brand.row(i) * cell + gap / 2 + fall;
            int s2 = c.save();
            c.scale(sc, sc, kx + kw / 2, ky + kw / 2);
            Brand.drawKey(c, i, kx, ky, kw, p, alpha, flash, 10 * dp * flash);
            c.restoreToCount(s2);
        }
        // Блик по знаку: узкая косая полоса слева направо, когда все клавиши уже на местах (последняя встаёт к 1,2 с).
        // Раньше градиент смотрел почти вниз: широкая белая волна заливала клавиши целиком, сползала и обрывалась
        // на нижнем ряду (пользователь: "в конце мигает какой-то блик"). Полоса начинает и кончает свой путь за краями
        // знака и сама проявляется и гаснет. Рисуется по клавишам, а не через обрезку: края сглажены.
        float sweep = full ? (T - 1.24f) / 0.72f : -1;
        if (sweep > 0 && sweep < 1) {
            float gx = 0.912f, gy = 0.410f, hw = size * 0.17f;               // поперёк полосы и её полуширина
            float glide = 0.5f - 0.5f * (float) Math.cos(Math.PI * sweep);    // ровный ход, без рывка в середине
            float bcx = mx + size * (-0.55f + 2.1f * glide), bcy = my + size * 0.5f;
            float env = Math.min(1f, (float) Math.sin(Math.PI * sweep) * 1.6f);
            p.setColor(0xFF000000);
            p.setAlpha(Math.round(255 * all * env));
            p.setShader(new LinearGradient(bcx - gx * hw, bcy - gy * hw, bcx + gx * hw, bcy + gy * hw,
                    new int[] { 0x00FFFFFF, 0x8CFFF6E0, 0x00FFFFFF }, null, Shader.TileMode.CLAMP));
            for (int i = 0; i < 5; i++) {
                float kx = mx + Brand.col(i) * cell + gap / 2, ky = my + Brand.row(i) * cell + gap / 2;
                rf.set(kx, ky, kx + kw, ky + kw);
                c.drawRoundRect(rf, kw * 0.32f, kw * 0.32f, p);
            }
            p.setShader(null);
        }

        // имя по буквам и подпись
        String name = Brand.NAME;
        tp.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        tp.setTextSize(size * 0.36f);
        tp.setLetterSpacing(-0.01f);
        float nw = tp.measureText(name);
        float nx = cx - nw / 2f, ny = my + size + size * 0.42f;
        float lx = nx;
        for (int j = 0; j < name.length(); j++) {
            String ch = name.substring(j, j + 1);
            float t0 = (full ? 1.1f : 0.36f) + j * (full ? 0.055f : 0.03f);
            float k = (T - t0) / (0.45f * sp + 0.1f);
            float cw = tp.measureText(ch) + tp.getLetterSpacing() * tp.getTextSize();
            if (k > 0) {
                float e = Ui.outCubic(k);
                tp.setColor(Ui.mix(0xFFFFFFFF, 0xFFF8E7C0, Ui.clamp(k * 1.4f)));
                tp.setAlpha(Math.round(255 * Ui.clamp(k * 2f) * all));
                c.drawText(ch, lx, ny + (1 - e) * 14 * dp, tp);
            }
            lx += cw;
        }
        float bk = (T - (full ? 1.65f : 0.55f)) / (0.5f * sp + 0.1f);
        if (bk > 0) {
            tp.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            tp.setTextSize(size * 0.115f);
            tp.setLetterSpacing(0.32f);
            String by = "by " + Brand.AUTHOR;
            float bw = tp.measureText(by);
            tp.setColor(Brand.MUTED);
            tp.setAlpha(Math.round(255 * Ui.clamp(bk) * all));
            c.drawText(by, cx - bw / 2f, ny + size * 0.3f + (1 - Ui.outCubic(bk)) * 8 * dp, tp);
            tp.setLetterSpacing(0f);
        }
        c.restoreToCount(save);
        postInvalidateOnAnimation();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == 1 && start >= 0 && skipAt < 0) {
            float T = (System.nanoTime() - start) / 1e9f;
            if (T < total - 0.6f) skipAt = T;            // нажали: сразу к уходу
        }
        return true;
    }
}
