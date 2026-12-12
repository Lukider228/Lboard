package dev.lukider.lboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Живая картинка у переключателя: за 3 секунды по кругу показывает, что делает функция ("уде" + пробел = "уже").
 * Включено: крутится, пока настройки на экране. Выключено: стоит на последнем кадре, бледнее.
 */
final class Demos extends View {
    private static final String[] KINDS = { "auto", "sugg", "next", "phrase", "forms", "touch", "caps", "capsDot", "dot", "pairs", "brackets", "holdWords" };

    static boolean has(String key) {
        for (String k : KINDS) if (k.equals(key)) return true;
        return false;
    }

    private static final float PERIOD = 3200f;           // мс на круг

    private final String kind;
    private final Ui.Toggle sw;
    private final long born = System.nanoTime();
    private final Paint p = new Paint(1), tp = new Paint(1);
    private final RectF r = new RectF();
    private final float dp;
    private float alpha = 1;
    private String ghost;                 // подсказка прямо в поле за курсором, бледным золотом
    private float ghostA;
    private int badge;                    // клавиша в правом краю поля: 1 пробел, 2 Shift
    private float badgeP;
    private int tail = -1;                // с какого знака текст подсвечен перед стиранием
    private float tailA;

    Demos(Context c, String kind, Ui.Toggle sw) {
        super(c);
        this.kind = kind;
        this.sw = sw;
        dp = c.getResources().getDisplayMetrics().density;
        tp.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
    }

    private static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    private static float ph(float t, float a, float b) { return clamp((t - a) / (b - a)); }
    private static float ease(float v) { v = clamp(v); return 1 - (1 - v) * (1 - v) * (1 - v); }

    private int col(int c, float a) {
        int al = Math.round(((c >>> 24) & 0xFF) * clamp(a) * alpha);
        return (c & 0x00FFFFFF) | (al << 24);
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean on = sw.on;
        alpha = on ? 1f : 0.38f;
        float t = on ? ((System.nanoTime() - born) / 1e6f % PERIOD) / PERIOD : 0.8f;
        // круг кончается мягко: последние 8% всё тает, первые 4% проявляется
        float fade = on ? Math.min(ph(t, 0, 0.04f), 1 - ph(t, 0.92f, 1f)) : 1;
        boolean caretOn = !on || ((System.nanoTime() / 500_000_000L) % 2 == 0);
        ghost = null; ghostA = 0; badge = 0; badgeP = 0; tail = -1; tailA = 0;
        switch (kind) {
            case "auto": {
                String typed = "уде".substring(0, typedCount(t, 0.06f, 0.1f, 3));
                if (t > 0.3f && t < 0.44f) { badge = 1; badgeP = 1 - ph(t, 0.32f, 0.44f); }
                if (t <= 0.42f) field(c, typed, fade, caretOn, -1, 0);
                else field(c, "уже ", fade, caretOn, -2, ease(ph(t, 0.42f, 0.85f)));   // исправленное вспыхивает золотом
                break;
            }
            case "sugg": suggest(c, t, fade, caretOn, "при".substring(0, typedCount(t, 0.06f, 0.09f, 3)), "вет", "привет "); break;
            case "next": suggest(c, t, fade, caretOn, "как ", "дела", "как дела "); break;
            case "phrase": suggest(c, t, fade, caretOn, "дела ", "у тебя", "дела у тебя "); break;
            case "forms": suggest(c, t, fade, caretOn, "она " + "пош".substring(0, typedCount(t, 0.06f, 0.09f, 3)), "ла", "она пошла "); break;
            case "touch": touch(c, t, fade); break;
            case "caps": {
                int n = typedCount(t, 0.36f, 0.08f, 5);
                if (t > 0.08f && t < 0.32f) { badge = 2; badgeP = 1 - ph(t, 0.18f, 0.32f); }
                if (t < 0.18f) field(c, "", fade, caretOn, -1, 0);
                else field(c, "П" + "ривет".substring(0, n), fade, caretOn, 0, 1 - ease(ph(t, 0.3f, 0.5f)) + 0.0001f);
                break;
            }
            case "capsDot": {
                int n = typedCount(t, 0.34f, 0.12f, 2);
                field(c, "ок. " + "Да".substring(0, n), fade, caretOn, n > 0 ? 4 : -1, 1 - ease(ph(t, 0.34f, 0.5f)) + 0.0001f);
                break;
            }
            case "dot": {
                boolean dotted = t > 0.46f;
                if (t > 0.16f && t < 0.46f) { badge = 1; badgeP = t < 0.3f ? 1 - ph(t, 0.18f, 0.3f) : 1 - ph(t, 0.32f, 0.46f); }
                field(c, dotted ? "привет. " : t > 0.3f ? "привет " : "привет", fade, caretOn, dotted ? 6 : -1, 1 - ease(ph(t, 0.46f, 0.62f)) + 0.0001f);
                break;
            }
            case "pairs": pair(c, t, fade, caretOn, "\"", "\"", "да"); break;
            case "brackets": pair(c, t, fade, caretOn, "(", ")", "1"); break;
            case "holdWords": {
                // слово, которое сейчас уйдёт, загорается золотом, потом исчезает целиком
                String[] w = { "раз два три", "раз два ", "раз ", "" };
                float[] at = { 0.36f, 0.54f, 0.72f };
                int k = t < at[0] ? 0 : t < at[1] ? 1 : t < at[2] ? 2 : 3;
                if (k < 3) {
                    float into = ph(t, at[k] - 0.12f, at[k]);
                    if (into > 0) { tail = w[k + 1].length(); tailA = into; }
                }
                field(c, w[k], fade, caretOn, -1, 0);
                break;
            }
        }
        if (on && isShown()) postInvalidateOnAnimation();
    }

    /** Сколько букв уже набрано: первая в момент a, дальше каждые step. */
    private static int typedCount(float t, float a, float step, int max) {
        if (t < a) return 0;
        return Math.min(max, 1 + (int) ((t - a) / step));
    }

    private float fieldTop() { return getHeight() * 0.14f; }
    private float fieldBot() { return getHeight() * 0.86f; }

    /**
     * Поле с текстом внизу картинки. hi: номер буквы, подсвеченной золотом (-1 нет, -2 всё слово перед курсором),
     * glow: сила подсветки 0..1. Длинное прижимается вправо: видно конец, где курсор.
     */
    private void field(Canvas c, String s, float a, boolean caret, int hi, float glow) {
        float w = getWidth(), h = fieldBot(), top = fieldTop();
        p.setStyle(Paint.Style.FILL);
        p.setColor(col(Brand.CARD_HI, a));
        r.set(0.5f * dp, top, w - 0.5f * dp, h);
        c.drawRoundRect(r, 6 * dp, 6 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * dp);
        p.setColor(col(Brand.LINE, a));
        c.drawRoundRect(r, 6 * dp, 6 * dp, p);
        p.setStyle(Paint.Style.FILL);
        tp.setTextSize(9.5f * dp);
        float bw = badge > 0 ? 18 * dp : 0;
        float pad = 5 * dp, room = w - 2 * pad - 3 * dp - bw;
        float gw = ghost != null ? tp.measureText(ghost) : 0;
        float tw = tp.measureText(s);
        float x = pad + Math.min(0, room - tw - gw);
        float y = (top + h) / 2f - (tp.ascent() + tp.descent()) / 2f;
        c.save();
        c.clipRect(pad - 1 * dp, top, w - pad + 2 * dp, h);
        if (hi == -2) {                                       // вставленное слово целиком золотом, гаснет
            String body = s.trim();
            int sp = body.lastIndexOf(' ');
            String head = sp >= 0 ? s.substring(0, sp + 1) : "";
            tp.setColor(col(Brand.TEXT, a));
            c.drawText(head, x, y, tp);
            tp.setColor(mix(Brand.ACCENT, Brand.TEXT, glow, a));
            c.drawText(s.substring(head.length()), x + tp.measureText(head), y, tp);
        } else {
            for (int i = 0; i < s.length(); i++) {
                String ch = s.substring(i, i + 1);
                int base = tail >= 0 && i >= tail ? mix(Brand.TEXT, Brand.ACCENT, tailA, a) : col(Brand.TEXT, a);
                tp.setColor(i == hi ? mix(Brand.ACCENT, Brand.TEXT, 1 - glow, a) : base);
                c.drawText(ch, x, y, tp);
                x += tp.measureText(ch);
            }
            x = pad + Math.min(0, room - tw - gw);
        }
        if (ghost != null && ghostA > 0) {                    // подсказка за курсором
            tp.setColor(col(Brand.ACCENT, a * ghostA));
            c.drawText(ghost, x + tw + 2.5f * dp, y, tp);
        }
        if (caret) {
            float cx = x + tw + 1 * dp;
            p.setColor(col(Brand.ACCENT, a));
            c.drawRect(cx, top + (h - top) * 0.25f, cx + 1.2f * dp, h - (h - top) * 0.25f, p);
        }
        c.restore();
        if (badge > 0) drawBadge(c, w - pad - bw + 2 * dp, top, w - 3 * dp, h, a);
    }

    /** Нажатая клавиша в правом краю поля: пробел скобкой, Shift стрелкой; нажатие заливает золотом. */
    private void drawBadge(Canvas c, float l, float top, float rr, float bot, float a) {
        float inset = (bot - top) * 0.2f;
        r.set(l, top + inset, rr, bot - inset);
        p.setStyle(Paint.Style.FILL);
        p.setColor(col(Brand.LINE, a));
        c.drawRoundRect(r, 3 * dp, 3 * dp, p);
        p.setColor(col(Brand.ACCENT, a * 0.55f * badgeP));
        c.drawRoundRect(r, 3 * dp, 3 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(col(Brand.TEXT, a));
        float cx = r.centerX(), cy = r.centerY(), u = r.height() * 0.22f;
        if (badge == 1) {                                     // знак пробела
            c.drawLine(cx - 2.2f * u, cy - 0.6f * u, cx - 2.2f * u, cy + 0.8f * u, p);
            c.drawLine(cx - 2.2f * u, cy + 0.8f * u, cx + 2.2f * u, cy + 0.8f * u, p);
            c.drawLine(cx + 2.2f * u, cy + 0.8f * u, cx + 2.2f * u, cy - 0.6f * u, p);
        } else {                                              // стрелка Shift
            c.drawLine(cx, cy - 1.4f * u, cx, cy + 1.4f * u, p);
            c.drawLine(cx, cy - 1.4f * u, cx - 1.1f * u, cy - 0.3f * u, p);
            c.drawLine(cx, cy - 1.4f * u, cx + 1.1f * u, cy - 0.3f * u, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Подсказка проявляется прямо за курсором, выбирается (ярче) и встаёт в текст, вспыхнув золотом. */
    private void suggest(Canvas c, float t, float a, boolean caret, String typed, String sugg, String done) {
        if (t > 0.7f) { field(c, done, a, caret, -2, ease(ph(t, 0.7f, 0.85f))); return; }
        ghost = sugg;
        ghostA = 0.45f * ease(ph(t, 0.3f, 0.42f)) + 0.55f * ph(t, 0.6f, 0.7f);
        field(c, typed, a, caret, -1, 0);
    }

    /** От a к b по k (0 = a), с прозрачностью al. */
    private int mix(int a, int b, float k, float al) {
        k = clamp(k);
        int ra = (a >> 16) & 0xFF, ga = (a >> 8) & 0xFF, ba = a & 0xFF;
        int rb = (b >> 16) & 0xFF, gb = (b >> 8) & 0xFF, bb = b & 0xFF;
        int rr = Math.round(ra + (rb - ra) * k), gg = Math.round(ga + (gb - ga) * k), bl = Math.round(ba + (bb - ba) * k);
        return col(0xFF000000 | (rr << 16) | (gg << 8) | bl, al);
    }

    /** Пара знаков: открывающий, закрывающий, курсор встаёт между ними, внутри набирается текст. */
    private void pair(Canvas c, float t, float a, boolean caret, String open, String close, String inner) {
        if (t < 0.2f) { field(c, "", a, caret, -1, 0); return; }
        if (t < 0.4f) { field(c, open, a, caret, 0, 1 - ease(ph(t, 0.2f, 0.32f))); return; }
        // курсор между: рисуем поле без своего курсора и ставим его руками
        int n = typedCount(t, 0.56f, 0.1f, inner.length());
        String in = inner.substring(0, n);
        field(c, open + in + close, a, false, open.length() + in.length(), 1 - ease(ph(t, 0.4f, 0.52f)) + 0.0001f);
        if (caret) {
            tp.setTextSize(9.5f * dp);
            float h = fieldBot(), top = fieldTop();
            float cx = 5 * dp + tp.measureText(open + in) + 0.5f * dp;
            p.setColor(col(Brand.ACCENT, a));
            c.drawRect(cx, top + (h - top) * 0.25f, cx + 1.2f * dp, h - (h - top) * 0.25f, p);
        }
    }

    /**
     * Три клавиши; касания по "а" ложатся правее и ниже её середины, и её невидимая граница растягивается к ним:
     * левый край на месте (по "а" попадёшь как прежде), а справа и снизу она забирает краешек соседней "п".
     */
    private void touch(Canvas c, float t, float a) {
        float w = getWidth(), h = getHeight();
        float kw = w / 3f, top = h * 0.14f, bot = h * 0.86f, kh = bot - top;
        float g = ease(ph(t, 0.56f, 0.76f));
        float growR = g * kw * 0.3f, growB = g * kh * 0.12f;
        String[] letters = { "в", "а", "п" };
        for (int i = 0; i < 3; i++) {
            float l = i * kw + 1.5f * dp, rr = (i + 1) * kw - 1.5f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(col(Brand.CARD_HI, a));
            r.set(l, top, rr, bot);
            c.drawRoundRect(r, 4 * dp, 4 * dp, p);
            tp.setTextSize(10.5f * dp);
            tp.setColor(col(Brand.TEXT, a));
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(letters[i], (l + rr) / 2f, (top + bot) / 2f - (tp.ascent() + tp.descent()) / 2f, tp);
            tp.setTextAlign(Paint.Align.LEFT);
        }
        // граница "а": заливка чуть золотая, растёт вправо и вниз к касаниям
        r.set(kw + 0.5f * dp, top - 0.5f * dp, 2 * kw - 0.5f * dp + growR, bot + growB);
        p.setStyle(Paint.Style.FILL);
        p.setColor(col(Brand.ACCENT, a * 0.12f * (0.4f + 0.6f * g)));
        c.drawRoundRect(r, 5 * dp, 5 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.4f * dp);
        p.setColor(col(Brand.ACCENT, a * (0.45f + 0.55f * g)));
        c.drawRoundRect(r, 5 * dp, 5 * dp, p);
        p.setStyle(Paint.Style.FILL);
        // касания: правее и ниже середины "а", часть у самого края
        float[][] taps = { { 0.28f, 0.18f }, { 0.42f, 0.08f }, { 0.34f, 0.26f }, { 0.46f, 0.2f }, { 0.22f, 0.06f } };
        for (int i = 0; i < taps.length; i++) {
            float at = 0.1f + i * 0.08f;
            if (t < at) break;
            float k = ease(ph(t, at, at + 0.06f));
            float x = 1.5f * kw + taps[i][0] * kw, y = (top + bot) / 2f + taps[i][1] * kh;
            p.setColor(col(Brand.ACCENT, a * 0.9f));
            c.drawCircle(x, y, (1.8f + 1.3f * (1 - k)) * dp, p);
        }
    }
}
