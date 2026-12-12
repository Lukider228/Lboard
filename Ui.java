package dev.lukider.lboard;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Общее для экранов приложения: плавности, отклик на нажатие, анимированный переключатель и выбор из нескольких. */
final class Ui {

    // ── плавности ────────────────────────────────────────────────────────────

    static float clamp(float t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
    static float outCubic(float t) { t = clamp(t); float u = 1 - t; return 1 - u * u * u; }
    static float inOutCubic(float t) { t = clamp(t); return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }
    /** С перелётом и возвратом, как пружина. */
    static float outBack(float t, float s) { t = clamp(t) - 1; return t * t * ((s + 1) * t + s) + 1; }
    static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    static int mix(int a, int b, float t) {
        t = clamp(t);
        int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    static final TimeInterpolator OUT = Ui::outCubic;
    static final TimeInterpolator BACK = t -> outBack(t, 1.7f);
    static final TimeInterpolator SOFT_BACK = t -> outBack(t, 0.9f);

    /** Нажатие: элемент чуть проседает и пружинит обратно. Само нажатие обрабатывает он же. */
    static void pressable(final View v) {
        v.setOnTouchListener((view, e) -> {
            int a = e.getActionMasked();
            if (a == 0) view.animate().scaleX(0.965f).scaleY(0.965f).setDuration(90).setInterpolator(OUT).start();
            else if (a == 1 || a == 3) view.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(BACK).start();
            return false;
        });
    }

    /** Появление снизу с затуханием: для каскада карточек после интро. */
    static void rise(View v, long delay, float dp) {
        v.setAlpha(0f);
        v.setTranslationY(26 * dp);
        v.animate().alpha(1f).translationY(0).setStartDelay(delay).setDuration(520).setInterpolator(OUT).start();
    }

    // ── переключатель ────────────────────────────────────────────────────────

    /**
     * Переключатель: дорожка переливается золотом, ползунок едет с перелётом
     * и в пути чуть растягивается. Нажатие ловит строка целиком (own = false) или он сам.
     */
    static final class Toggle extends View {
        boolean on, own;
        private float pos;                     // 0 выключен, 1 включён, в движении между
        private float from;
        private long start = -1;
        private final Paint p = new Paint(1);
        private final RectF r = new RectF();
        private final float dp;

        Toggle(Context c, boolean on) {
            super(c);
            this.on = on;
            pos = on ? 1 : 0;
            dp = c.getResources().getDisplayMetrics().density;
        }

        void set(boolean v) {
            if (v == on) return;
            on = v;
            from = pos;
            start = System.nanoTime();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float t = 1;
            if (start >= 0) {
                t = clamp((System.nanoTime() - start) / 1e6f / 380f);
                if (t >= 1) start = -1;
            }
            float target = on ? 1 : 0;
            float k = outBack(t, 1.25f);
            pos = from + (target - from) * k;
            float color = clamp(from + (target - from) * outCubic(t));
            float w = getWidth(), h = getHeight();
            float th = h * 0.78f, ty = (h - th) / 2f;
            r.set(0, ty, w, ty + th);
            // дорожка: выключенная тёмная с кромкой, включённая переливается
            p.setShader(null);
            p.setColor(Ui.mix(0xFF1F1B14, 0x00000000, color));
            c.drawRoundRect(r, th / 2, th / 2, p);
            if (color > 0) {
                p.setColor(0xFF000000);
                p.setAlpha((int) (255 * color));
                p.setShader(new LinearGradient(0, 0, w, 0, Brand.GOLD_HI, Brand.GOLD_LO, Shader.TileMode.CLAMP));
                c.drawRoundRect(r, th / 2, th / 2, p);
                p.setShader(null);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp);
            p.setColor(Ui.mix(0xFF332C20, 0x33FFFFFF, color));
            c.drawRoundRect(r, th / 2, th / 2, p);
            p.setStyle(Paint.Style.FILL);
            // ползунок: в пути растягивается, на месте круглый
            float kr = th * 0.39f;
            float stretch = start >= 0 ? (float) Math.sin(Math.PI * clamp(t * 1.4f)) * kr * 0.45f : 0;
            float left = ty + th / 2f, right = w - (ty + th / 2f);
            float cx = left + (right - left) * pos;
            float cy = h / 2f;
            // ползунок не выходит из дорожки: на перелёте упирается в край и сплющивается
            float inset = th / 2f - kr;
            float kl = Math.max(inset, cx - kr - stretch / 2), kR = Math.min(w - inset, cx + kr + stretch / 2);
            p.setColor(0x50000000);
            r.set(kl, cy - kr + dp * 1.2f, kR, cy + kr + dp * 1.2f);
            c.drawRoundRect(r, kr, kr, p);
            p.setColor(Ui.mix(0xFF8A8270, 0xFFFFF8E8, color));
            r.set(kl, cy - kr, kR, cy + kr);
            c.drawRoundRect(r, kr, kr, p);
            if (start >= 0) postInvalidateOnAnimation();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) { return own && super.onTouchEvent(e); }
    }

    // ── выбор одного из нескольких ───────────────────────────────────────────

    interface OnPick { void pick(int i); }

    /** Ряд вариантов в общей рамке, выбранный подсвечен капсулой, которая переезжает к новому. */
    static final class Seg extends View {
        private final String[] items;
        private final OnPick on;
        private int sel;
        private float pos, from;
        private long start = -1;
        private final Paint p = new Paint(1), tp = new Paint(1);
        private final RectF r = new RectF();
        private final float dp;

        Seg(Context c, String[] items, int sel, OnPick on) {
            super(c);
            this.items = items;
            this.on = on;
            this.sel = sel;
            pos = sel;
            dp = c.getResources().getDisplayMetrics().density;
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }

        void select(int i) {
            if (i == sel) return;
            from = pos;
            sel = i;
            start = System.nanoTime();
            invalidate();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), Math.round(44 * dp));
        }

        @Override
        protected void onDraw(Canvas c) {
            float t = 1;
            if (start >= 0) {
                t = clamp((System.nanoTime() - start) / 1e6f / 340f);
                if (t >= 1) start = -1;
            }
            pos = from + (sel - from) * outBack(t, 1.1f);
            float w = getWidth(), h = getHeight(), n = items.length, cw = w / n;
            r.set(0, 0, w, h);
            p.setShader(null);
            p.setColor(Brand.CARD);
            c.drawRoundRect(r, 13 * dp, 13 * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp);
            p.setColor(Brand.LINE);
            c.drawRoundRect(r, 13 * dp, 13 * dp, p);
            p.setStyle(Paint.Style.FILL);
            // капсула выбранного. С перелётом она бы вылетала за рамку у крайних вариантов (пользователь: "вылетит
            // ненадолго за область"): у края она упирается и чуть сжимается, перелёт уходит в сжатие
            float x0 = Math.max(3 * dp, pos * cw + 3 * dp), x1 = Math.min(w - 3 * dp, pos * cw + cw - 3 * dp);
            r.set(x0, 3 * dp, x1, h - 3 * dp);
            p.setColor(0xFF000000);
            p.setShader(new LinearGradient(r.left, 0, r.right, 0, 0xFF3A3020, 0xFF2A2318, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, 10 * dp, 10 * dp, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0x66E8B85C);
            c.drawRoundRect(r, 10 * dp, 10 * dp, p);
            p.setStyle(Paint.Style.FILL);
            tp.setTextSize(13.5f * dp * Math.min(1f, 4f / Math.max(4, n) * 1.1f + 0.1f));
            for (int i = 0; i < n; i++) {
                float near = clamp(1 - Math.abs(pos - i));
                tp.setColor(Ui.mix(Brand.MUTED, Brand.TEXT, near));
                String s = fit(items[i], cw - 8 * dp);
                c.drawText(s, i * cw + cw / 2f, h / 2f - (tp.ascent() + tp.descent()) / 2f, tp);
            }
            if (start >= 0) postInvalidateOnAnimation();
        }

        private String fit(String s, float max) {
            if (tp.measureText(s) <= max) return s;
            while (s.length() > 1 && tp.measureText(s + "…") > max) s = s.substring(0, s.length() - 1);
            return s + "…";
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == 1) {
                int i = (int) (e.getX() / (getWidth() / (float) items.length));
                i = Math.max(0, Math.min(items.length - 1, i));
                if (i != sel) { select(i); on.pick(i); }
            }
            return true;
        }
    }
}
