package dev.lukider.lboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Обучение для тех, кто открыл Lboard впервые: неочевидное на живой клавиатуре. Палец по сценарию нажимает
 * настоящие клавиши тем же путём, что настоящий (`KeyboardView.demoTouch`), поэтому видно ровно то, что будет:
 * курсор пробелом, стирание целых слов, долгое нажатие, "Исправить", вставку из буфера, анимации, смену языка.
 * Сценарий страницы повторяется, пока её не пролистали. Ничего не уходит в сеть и никуда не пишется.
 */
final class TourView extends FrameLayout {
    interface Done { void done(); }

    private final float dp;
    private final Done done;
    private final KeyboardView kb;
    private final Finger finger;
    private final Field field;
    private final TextView title, sub, next, skip, caption;
    private final LinearLayout dots;
    private final View body;
    private final Layout ru = Layout.ru(), sym = Layout.sym1();
    private int page = -1;
    private long pageT;
    private int lastT = -1;
    private boolean wasDown, closing, ticking;
    private float lx, ly;
    private Page cur;
    private final List<Page> pages = new ArrayList<Page>();

    TourView(Context c, SharedPreferences prefs, Done done) {
        super(c);
        this.done = done;
        dp = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(Brand.BG);
        setClickable(true);

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        addView(col, new LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(px(22), px(40), px(10), 0);
        dots = new LinearLayout(c);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(dots, new LinearLayout.LayoutParams(0, -2, 1f));
        skip = text("Пропустить", 15, Brand.MUTED, false);
        skip.setPadding(px(12), px(10), px(12), px(10));
        skip.setOnClickListener(v -> close());
        top.addView(skip);
        col.addView(top);

        LinearLayout bodyCol = new LinearLayout(c);
        bodyCol.setOrientation(LinearLayout.VERTICAL);
        bodyCol.setPadding(px(22), px(18), px(22), 0);
        title = text("", 27, Brand.TEXT, true);
        bodyCol.addView(title);
        sub = text("", 16, Brand.MUTED, false);
        sub.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.setMargins(0, px(8), 0, px(18));
        bodyCol.addView(sub, sp);
        field = new Field(c);
        bodyCol.addView(field, new LinearLayout.LayoutParams(-1, px(118)));
        caption = text("", 14, Brand.ACCENT, true);
        caption.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.setMargins(0, px(12), 0, 0);
        bodyCol.addView(caption, cp);
        body = bodyCol;
        col.addView(bodyCol);

        col.addView(new View(c), new LinearLayout.LayoutParams(-1, 0, 1f));

        next = text("Дальше", 17, Brand.BG, true);
        next.setGravity(Gravity.CENTER);
        next.setPadding(px(10), px(14), px(10), px(14));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { Brand.GOLD_HI, Brand.GOLD_LO });
        g.setCornerRadius(16 * dp);
        next.setBackground(g);
        next.setOnClickListener(v -> go(page + 1));
        Ui.pressable(next);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
        np.setMargins(px(22), 0, px(22), px(14));
        col.addView(next, np);

        FrameLayout kbox = new FrameLayout(c);
        kb = new KeyboardView(c, new Demo(), false);
        Look.apply(kb, prefs, null);
        kb.setLayout(ru);
        kb.setSpaceLabel("Русский");
        kb.setAbc("АБВ");
        kb.setFixAvailable(true);
        kb.setKeyFx(KeyboardView.FX_WAVE);                 // в обучении нажатия волной (страница анимаций меняет на время)
        kbox.addView(kb, new FrameLayout.LayoutParams(-1, -2));
        finger = new Finger(c);
        kbox.addView(finger, new FrameLayout.LayoutParams(-1, -1));
        col.addView(kbox, new LinearLayout.LayoutParams(-1, -2));

        pages.add(new Cursor());
        pages.add(new Words());
        pages.add(new Hold());
        pages.add(new Fix());
        pages.add(new Learn());
        pages.add(new Paste());
        pages.add(new Taps());
        pages.add(new Pairs());
        pages.add(new Ready());
        for (int i = 0; i < pages.size(); i++) {
            View d = new View(c);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(px(7), px(7));
            dl.setMargins(0, 0, px(7), 0);
            dots.addView(d, dl);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        setAlpha(0f);
        animate().alpha(1f).setDuration(320).setInterpolator(Ui.OUT).start();
        post(() -> go(0));
        if (getWindowVisibility() == VISIBLE) startTick();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopTick();
    }

    /**
     * Свернули приложение или погас экран: обучение замирает. Клавиатура держит процесс живым, поэтому без этого
     * цикл кадров крутился бы в фоне сколько угодно (12.11 так и было после просмотра обучения). Вернулись:
     * страница начинается заново, а не с середины сценария.
     */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            if (!ticking && !closing) { restartPage(); startTick(); }
        } else if (ticking) {
            if (wasDown) { kb.demoTouch(1, lx, ly); wasDown = false; }
            finger.show(lx, ly, 0, false);
            stopTick();
        }
    }

    private void startTick() { if (!ticking) { ticking = true; postOnAnimation(tick); } }

    private void stopTick() { ticking = false; removeCallbacks(tick); }

    /** Сценарий текущей страницы с начала (как в go(), но без смены текста). */
    private void restartPage() {
        if (cur == null || pageT == Long.MAX_VALUE) return;          // страница ещё меняется: её запустит go()
        kb.setCells(null, null, null, false, false);
        kb.setFix(0);
        kb.setKeyFx(KeyboardView.FX_WAVE);
        cur.reset();
        cur.plan();
        pageT = System.nanoTime();
        lastT = -1;
    }

    void close() {
        if (closing) return;
        closing = true;
        if (wasDown) kb.demoTouch(1, lx, ly);
        animate().alpha(0f).setDuration(260).setInterpolator(Ui.OUT).withEndAction(done::done).start();
    }

    private void go(int i) {
        if (i >= pages.size()) { close(); return; }
        if (wasDown) { kb.demoTouch(1, lx, ly); wasDown = false; }
        page = i;
        cur = pages.get(i);
        for (int k = 0; k < dots.getChildCount(); k++) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(k == i ? Brand.ACCENT : Brand.LINE);
            dots.getChildAt(k).setBackground(d);
        }
        next.setText(i == pages.size() - 1 ? "Начать" : "Дальше");
        skip.setVisibility(i == pages.size() - 1 ? View.INVISIBLE : View.VISIBLE);
        // текст страницы меняется плавно: уходит вверх и тает, новый поднимается
        body.animate().cancel();
        body.animate().alpha(0f).translationY(-10 * dp).setDuration(140).setInterpolator(Ui.OUT).withEndAction(() -> {
            title.setText(cur.title);
            sub.setText(cur.sub);
            caption.setText("");
            body.setTranslationY(14 * dp);
            body.animate().alpha(1f).translationY(0).setDuration(300).setInterpolator(Ui.OUT).start();
            kb.ensurePlaced();
            kb.setCells(null, null, null, false, false);
            kb.setFix(0);                                  // ушли со страницы "Исправить" посреди проверки: искра не мерцает дальше
            kb.setKeyFx(KeyboardView.FX_WAVE);
            cur.reset();
            cur.plan();
            pageT = System.nanoTime();
            lastT = -1;
        }).start();
        pageT = Long.MAX_VALUE;                            // пока текст меняется, сценарий стоит
    }

    // ── сценарий: опорные точки пальца, между ними плавно ──

    private static final class KF {
        final int t;
        final float x, y;
        final boolean down;
        KF(int t, float x, float y, boolean down) { this.t = t; this.x = x; this.y = y; this.down = down; }
    }

    private abstract class Page {
        String title, sub;
        int loop = 4000;
        KF[] kf = new KF[0];
        void reset() { }
        void plan() { }
        void at(int t, int prev) { }                  // события по времени (prev: прошлый кадр)
        void onFix() { }
        void onChip() { }
        void onLayout(int type) { }
        void onStrip(int cell) { }
        void onStripLong(int cell) { }
        void onForget() { }
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            if (!ticking) return;
            if (!closing) step();
            postOnAnimation(this);
        }
    };

    private void step() {
        if (cur == null || pageT == Long.MAX_VALUE) { finger.show(lx, ly, 0, false); return; }
        long now = System.nanoTime();
        if (now < pageT) return;
        int t = (int) (((now - pageT) / 1_000_000L) % cur.loop);
        if (t < lastT) {                                    // круг сценария: всё сначала
            if (wasDown) { kb.demoTouch(1, lx, ly); wasDown = false; }
            cur.reset();
            cur.plan();
        }
        cur.at(t, lastT);
        lastT = t;
        KF[] k = cur.kf;
        if (k.length == 0) { finger.show(lx, ly, 0, false); return; }
        if (t < k[0].t || t > k[k.length - 1].t) {
            if (wasDown) { kb.demoTouch(1, lx, ly); wasDown = false; }
            finger.show(lx, ly, 0, false);
            return;
        }
        int i = 0;
        while (i < k.length - 1 && k[i + 1].t <= t) i++;
        KF a = k[i], b = i + 1 < k.length ? k[i + 1] : a;
        float u = b.t == a.t ? 1 : (t - a.t) / (float) (b.t - a.t);
        u = u < 0.5f ? 2 * u * u : 1 - (float) Math.pow(-2 * u + 2, 2) / 2;
        float x = a.x + (b.x - a.x) * u, y = a.y + (b.y - a.y) * u;
        boolean down = a.down && i < k.length - 1;
        if (down && !wasDown) kb.demoTouch(0, x, y);
        else if (down && (x != lx || y != ly)) kb.demoTouch(2, x, y);
        else if (!down && wasDown) kb.demoTouch(1, lx, ly);
        wasDown = down;
        lx = x;
        ly = y;
        float alpha = Math.min(1, Math.min((t - k[0].t) / 220f, (k[k.length - 1].t - t) / 220f));
        finger.show(x, y, alpha, down);
    }

    private Layout.Key key(String text) {
        for (List<Layout.Key> row : kb.layout().rows) for (Layout.Key k : row) if (text.equals(k.text)) return k;
        return null;
    }

    private Layout.Key key(int type) {
        for (List<Layout.Key> row : kb.layout().rows) for (Layout.Key k : row) if (k.type == type) return k;
        return null;
    }

    private Layout.Key keyIn(Layout lay, int type, String text) {
        if (lay != kb.layout() && lay.rows.get(0).get(0).r.width() <= 0) placeLike(lay);   // раскладка ещё не была на экране
        for (List<Layout.Key> row : lay.rows) for (Layout.Key k : row)
            if ((type >= 0 && k.type == type) || (text != null && text.equals(k.text))) return k;
        return null;
    }

    /** Места клавиш раскладки, которая ещё не на экране: на время ставим её текущей и возвращаем прошлую. */
    private void placeLike(Layout lay) {
        Layout was = kb.layout();
        kb.setLayout(lay);
        kb.ensurePlaced();
        kb.setLayout(was);
        kb.ensurePlaced();
    }

    private void tapKey(List<KF> l, int[] t, int type, String text, Layout lay) {
        Layout.Key k = keyIn(lay, type, text);
        if (k == null) return;
        tapAt(l, t[0], k.r.centerX(), k.r.centerY());
        t[0] += 430;
    }

    /** Нажать клавишу: подвести палец, опустить, поднять. Начиная с t, занимает 330 мс. */
    private void tapAt(List<KF> l, int t, float x, float y) {
        l.add(new KF(t, x, y + 26 * dp, false));
        l.add(new KF(t + 160, x, y, false));
        l.add(new KF(t + 200, x, y, true));
        l.add(new KF(t + 290, x, y, false));
    }

    // ── страницы ──

    private final class Cursor extends Page {
        Cursor() { title = "Курсор пробелом"; sub = "Веди палец по пробелу, и курсор поедет следом. Так проще поправить слово в середине текста"; loop = 5200; }
        void reset() { kb.setLayout(ru); field.set("Привет! Давно не виделись, как дела?", -1); }
        void plan() {
            Layout.Key s = key(Layout.Key.SPACE);
            float x = s.r.centerX(), y = s.r.centerY();
            kf = new KF[] { new KF(300, x, y + 30 * dp, false), new KF(650, x, y, false), new KF(800, x, y, true),
                    new KF(2300, x - 120 * dp, y, true), new KF(2700, x - 120 * dp, y, true), new KF(3700, x - 50 * dp, y, true),
                    new KF(3900, x - 50 * dp, y, false), new KF(4400, x - 50 * dp, y + 30 * dp, false) };
        }
    }

    private final class Words extends Page {
        Words() { title = "Стереть слова целиком"; sub = "Потяни стирание влево: слова выделятся в тексте. Отпусти, и они сотрутся"; loop = 5000; }
        void reset() { kb.setLayout(ru); field.set("Встретимся завтра у кино в семь", -1); }
        void plan() {
            Layout.Key d = key(Layout.Key.DEL);
            float x = d.r.centerX(), y = d.r.centerY();
            kf = new KF[] { new KF(300, x, y + 30 * dp, false), new KF(650, x, y, false), new KF(800, x, y, true),
                    new KF(1500, x - 64 * dp, y, true), new KF(2300, x - 64 * dp, y, true), new KF(2900, x - 100 * dp, y, true),
                    new KF(3500, x - 100 * dp, y, true), new KF(3650, x - 100 * dp, y, false), new KF(4200, x - 100 * dp, y + 30 * dp, false) };
        }
    }

    private final class Hold extends Page {
        Hold() { title = "Долгое нажатие"; sub = "Подержи букву: появятся ё, ъ, цифры и знаки. Веди палец к нужному и отпусти"; loop = 4600; }
        void reset() { kb.setLayout(ru); field.set("Ещ", -1); }
        void plan() {
            Layout.Key e = key("е");
            // клетка вариантов как у клавиатуры: не уже клавиши и не меньше трёх четвертей высоты ряда
            float x = e.r.centerX(), y = e.r.centerY(), cw = Math.max(e.r.width(), e.r.height() / 0.79f * 0.75f);
            kf = new KF[] { new KF(300, x, y + 30 * dp, false), new KF(650, x, y, false), new KF(800, x, y, true),
                    new KF(1700, x, y, true), new KF(2300, x + cw, y, true), new KF(2900, x + cw, y, true),
                    new KF(3000, x + cw, y, false), new KF(3500, x + cw, y + 30 * dp, false) };
        }
    }

    private final class Fix extends Page {
        int fixedAt = -1;
        Fix() { title = "Исправить одним нажатием"; sub = "Искра вверху исправит опечатки и запятые во всём тексте. Передумал: нажми ещё раз, и вернётся как было"; loop = 6200; }
        void reset() { kb.setLayout(ru); kb.setFix(0); field.set("привет как дила ты дома", -1); fixedAt = -1; }
        void plan() {
            float x = kb.dockCenter(KeyboardView.TOOL_FIX), y = kb.stripCenter();
            List<KF> l = new ArrayList<KF>();
            tapAt(l, 500, x, y);
            l.add(new KF(1400, x, y + 34 * dp, false));
            kf = l.toArray(new KF[0]);
        }
        void onFix() { kb.setFix(1); fixedAt = lastT < 0 ? 0 : lastT; }
        void at(int t, int prev) {
            if (fixedAt >= 0 && t >= fixedAt + 1100 && prev < fixedAt + 1100) { field.swap("Привет, как дела? Ты дома?"); kb.setFix(2); }
            if (fixedAt >= 0 && t >= fixedAt + 4200 && prev < fixedAt + 4200) kb.setFix(0);
        }
    }

    /** Выученные слова: опечатка попала в подсказки, долгое нажатие выдвигает "Забыть", потом обычный выбор подсказки. */
    private final class Learn extends Page {
        Learn() { title = "Свои слова"; sub = "Слово, которое ты дважды оставил как есть, клавиатура запомнит и начнёт подсказывать. Запомнилась опечатка: подержи подсказку и нажми \"Забыть\""; loop = 8600; }
        void reset() { kb.setLayout(ru); kb.setCells(null, null, null, false, false); field.set("Когда ", -1); }
        void plan() {
            List<KF> l = new ArrayList<KF>();
            int[] tt = { 300 };
            tapKey(l, tt, -1, "б", ru);
            tapKey(l, tt, -1, "у", ru);
            float y = kb.stripCenter(), x0 = kb.cellCenter(0), x2 = kb.cellCenter(2);
            // держит подсказку с опечаткой дольше, чем ждёт долгое нажатие
            l.add(new KF(1500, x0, y + 30 * dp, false));
            l.add(new KF(1750, x0, y, false));
            l.add(new KF(1800, x0, y, true));
            l.add(new KF(2900, x0, y, true));
            l.add(new KF(3000, x0, y + 24 * dp, false));
            // нажимает выплывшую кнопку (место уточняется, когда она появится)
            tapAt(l, 3400, x0, y);
            // кнопка на миг показывает "Забыто" и тает, потом обычный выбор подсказки
            tapAt(l, 4800, x2, y);
            l.add(new KF(5600, x2, y + 34 * dp, false));
            kf = l.toArray(new KF[0]);
        }
        void at(int t, int prev) {
            if (t >= 1250 && prev < 1250) kb.setCells("буквррй", "бу", "будет", true, false);
        }
        @Override void onStripLong(int cell) {
            if (cell != 0) return;
            kb.showForget(0);
            float fx = kb.forgetCenter();
            if (fx >= 0) for (int i = 0; i < kf.length; i++)       // палец пойдёт ровно на кнопку
                if (kf[i].t >= 3400 && kf[i].t <= 3690) kf[i] = new KF(kf[i].t, fx, kf[i].y, kf[i].down);
        }
        @Override void onForget() {
            kb.forgotDone();
            kb.setCells("букву", "бу", "будет", true, false);
        }
        @Override void onStrip(int cell) {
            if (cell != 2) return;
            field.word("будет ");
            kb.setCells(null, null, null, false, false);
        }
    }

    private final class Paste extends Page {
        Paste() { title = "Скопированное под рукой"; sub = "Только что скопированное появляется вверху: нажми, и оно вставится. Вся история в буфере обмена"; loop = 5200; }
        void reset() { kb.setLayout(ru); kb.setChip(null, null); field.set("Встречаемся ", -1); }
        void at(int t, int prev) {
            if (t >= 600 && prev < 600) kb.setChip("у фонтана в семь", null);
            if (t >= 1300 && prev < 1300) {                // фишка раскрылась: палец идёт к ней
                RectF r = kb.chipRect();
                if (!r.isEmpty()) {
                    List<KF> l = new ArrayList<KF>();
                    tapAt(l, 1400, r.centerX() + r.width() * 0.1f, r.centerY());
                    l.add(new KF(2300, r.centerX(), r.centerY() + 34 * dp, false));
                    kf = l.toArray(new KF[0]);
                }
            }
        }
        void onChip() { field.insert("у фонтана в семь"); kb.setChip(null, null); }
        void plan() { kf = new KF[0]; }
    }

    /** Каждая анимация на своих клавишах: слово из трёх букв по всей клавиатуре и пробел (у широкой клавиши видно лучше). */
    private final class Taps extends Page {
        final String[] names = { "Пружина", "Волна", "Свет", "Искры" };
        final int[] modes = { KeyboardView.FX_SPRING, KeyboardView.FX_WAVE, KeyboardView.FX_GLOW, KeyboardView.FX_SPARK };
        final String[][] words = { { "к", "о", "т" }, { "ш", "а", "р" }, { "д", "ы", "м" }, { "ж", "у", "й" } };
        static final int GAP = 380, BLOCK = 4 * GAP + 820;
        Taps() { title = "Анимации нажатия"; sub = "Пружина, волна, свет или искры: выбери в настройках, в разделе \"Анимации\""; loop = 300 + 4 * BLOCK + 300; }
        void reset() { kb.setLayout(ru); field.set("", 0); kb.setKeyFx(modes[0]); caption.setText(names[0]); }
        void plan() {
            List<KF> l = new ArrayList<KF>();
            for (int m = 0; m < 4; m++) {
                int t = 300 + m * BLOCK;
                for (String c : words[m]) {
                    Layout.Key k = key(c);
                    if (k != null) tapAt(l, t, k.r.centerX(), k.r.centerY());
                    t += GAP;
                }
                Layout.Key sp = key(Layout.Key.SPACE);
                // по пробелу не в середину: так видно, что эффект идёт от пальца
                tapAt(l, t, sp.r.left + sp.r.width() * (0.3f + 0.13f * m), sp.r.centerY());
            }
            kf = l.toArray(new KF[0]);
        }
        void at(int t, int prev) {
            for (int m = 1; m < 4; m++) {
                int sw = 300 + m * BLOCK - 450;
                if (t >= sw && prev < sw) { kb.setKeyFx(modes[m]); caption.setText(names[m]); }
            }
        }
    }

    /** Два * или " подряд: курсор между ними; тот же знак потом перешагивает закрывающий (как в KeysService.pair). */
    private final class Pairs extends Page {
        Pairs() { title = "Звёздочки и кавычки парами"; sub = "Два * или \" подряд, и курсор встанет между ними. Дописал, нажми знак ещё раз, и он перешагнёт закрывающий"; loop = 8200; }
        void reset() { kb.setLayout(ru); field.set("Это ", -1); }
        void plan() {
            // клавиши ищутся в своей раскладке: символы и буквы стоят на разных местах
            List<KF> l = new ArrayList<KF>();
            int[] tt = { 300 };
            tapKey(l, tt, Layout.Key.SYM, null, ru);
            tapKey(l, tt, -1, "*", sym);
            tapKey(l, tt, -1, "*", sym);
            tt[0] += 300;
            tapKey(l, tt, Layout.Key.ABC, null, sym);
            for (String c : new String[] { "в", "а", "ж", "н", "о" }) tapKey(l, tt, -1, c, ru);
            tapKey(l, tt, Layout.Key.SYM, null, ru);
            tapKey(l, tt, -1, "*", sym);
            Layout.Key last = keyIn(sym, -1, "*");
            if (last != null) l.add(new KF(tt[0] + 400, last.r.centerX(), last.r.centerY() + 34 * dp, false));
            kf = l.toArray(new KF[0]);
        }
        @Override void onLayout(int type) {
            if (type == Layout.Key.SYM) kb.switchLayout(sym, false, 1);
            else if (type == Layout.Key.ABC) kb.switchLayout(ru, false, 1);
        }
    }

    private final class Ready extends Page {
        Ready() { title = "Готово"; sub = "Остальное в настройках: темы, своё фото на фоне, быстрые вставки, перевод и гифки"; loop = 3000; }
        void reset() { kb.setLayout(ru); field.set("Lboard by Lukider", -1); }
    }

    // ── клавиатура обучения: печатает в поле сверху, в настоящее поле ничего не уходит ──

    private final class Demo implements KeyboardView.Listener {
        public void onKeyDown(Layout.Key k) { }
        public void onKey(Layout.Key k) {
            if (k.type == Layout.Key.CHAR) field.type(k.text);
            else if (k.type == Layout.Key.SPACE) field.insert(" ");
            else if ((k.type == Layout.Key.SYM || k.type == Layout.Key.ABC) && cur != null) cur.onLayout(k.type);
        }
        public void onText(String s) { field.type(s); }
        public void onLongPress(Layout.Key k) { }
        public void onDeleteRepeat() { }
        public void onCursor(int steps) { field.move(steps); }
        public void onStripLong(int cell) { if (cur != null) cur.onStripLong(cell); }
        @Override public void onStrip(int cell) { if (cur != null) cur.onStrip(cell); }
        public void onTool(int tool) {
            if (cur == null) return;
            if (tool == KeyboardView.TOOL_FIX) cur.onFix();
            else if (tool == KeyboardView.TOOL_CHIP) cur.onChip();
            else if (tool == KeyboardView.TOOL_FORGET) cur.onForget();
        }
        public void onEmojiBack() { }
        public void onClip(int action, Clip c) { }
        public void onThumb(Clip c) { }
        public String aimPrefix() { return null; }
        public Aim.Prior aimPrior() { return null; }
        public void onGifThumb(Gifs.Gif g) { }
        public void onDeleteSwipe(int words) { field.selectBack(words); }
        public void onDeleteSwipeEnd(int words) { if (words > 0) field.deleteSelection(); else field.selectBack(0); }
    }

    // ── палец: полупрозрачный круг, нажатый меньше и плотнее; касания под ним не проходят ──

    private final class Finger extends View {
        private final Paint p = new Paint(1);
        private float x, y, a;
        private boolean down;
        Finger(Context c) { super(c); }
        void show(float x, float y, float a, boolean down) {
            if (x == this.x && y == this.y && a == this.a && down == this.down) return;
            this.x = x; this.y = y; this.a = a; this.down = down;
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            if (a <= 0.01f) return;
            float r = (down ? 15 : 19) * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            p.setShader(new RadialGradient(x, y + 3 * dp, r * 1.7f, new int[] { Math.round(0x55 * a) << 24, 0 }, null, Shader.TileMode.CLAMP));
            c.drawCircle(x, y + 3 * dp, r * 1.7f, p);
            p.setShader(null);
            p.setColor(((int) ((down ? 0x88 : 0x60) * a) << 24) | 0xFFFFFF);
            c.drawCircle(x, y, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.6f * dp);
            p.setColor(((int) (0xCC * a) << 24) | 0xFFFFFF);
            c.drawCircle(x, y, r, p);
        }
        @Override public boolean onTouchEvent(MotionEvent e) { return true; }   // клавиатура обучения пальцем не нажимается
    }

    // ── поле с текстом: курсор, выделение, плавная смена текста ──

    private final class Field extends View {
        private final Paint p = new Paint(1), tp = new Paint(1);
        private String text = "", old;
        private int caret, selA = -1, selB = -1;
        private long swapT;
        private final RectF r = new RectF();
        Field(Context c) {
            super(c);
            tp.setTextSize(19 * dp);
            tp.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        }
        void set(String t, int car) { text = t; caret = car < 0 ? t.length() : car; selA = selB = -1; old = null; pairOpen = null; invalidate(); }
        void insert(String s) {
            if (selA >= 0) deleteSelection();
            text = text.substring(0, caret) + s + text.substring(caret);
            caret += s.length();
            invalidate();
        }
        /** Слово перед курсором заменяется выбранной подсказкой. */
        void word(String w) {
            int i = caret;
            while (i > 0 && Character.isLetter(text.charAt(i - 1))) i--;
            text = text.substring(0, i) + w + text.substring(caret);
            caret = i + w.length();
            invalidate();
        }
        void move(int steps) { caret = Math.max(0, Math.min(text.length(), caret + steps)); invalidate(); }

        private String pairOpen;

        /** Набор с парами, как в KeysService.pair: два * или " подряд ставят курсор между ними, третий перешагивает. */
        void type(String c) {
            boolean mark = c.equals("*") || c.equals("\"");
            if (mark && c.equals(pairOpen) && caret < text.length() && text.charAt(caret) == c.charAt(0)) {
                caret++;
                pairOpen = null;
                invalidate();
                return;
            }
            insert(c);
            if (!mark) return;
            boolean two = caret >= 2 && text.charAt(caret - 1) == c.charAt(0) && text.charAt(caret - 2) == c.charAt(0);
            boolean three = caret >= 3 && text.charAt(caret - 3) == c.charAt(0);
            if (two && !three && (caret >= text.length() || text.charAt(caret) != c.charAt(0))) { caret--; pairOpen = c; invalidate(); }
        }
        void selectBack(int n) {
            if (n <= 0) { selA = selB = -1; invalidate(); return; }
            int i = caret;
            for (int k = 0; k < n && i > 0; k++) {
                while (i > 0 && Character.isWhitespace(text.charAt(i - 1))) i--;
                while (i > 0 && !Character.isWhitespace(text.charAt(i - 1))) i--;
            }
            selA = i; selB = caret;
            invalidate();
        }
        void deleteSelection() {
            if (selA < 0) return;
            text = text.substring(0, selA) + text.substring(selB);
            caret = selA;
            selA = selB = -1;
            invalidate();
        }
        void swap(String t) { old = text; swapT = System.nanoTime(); text = t; caret = t.length(); selA = selB = -1; invalidate(); }

        /** Строки по словам в ширину поля: начала строк в тексте. */
        private List<Integer> lines(String s, float w) {
            List<Integer> st = new ArrayList<Integer>();
            st.add(0);
            int start = 0, lastSpace = -1;
            for (int i = 0; i < s.length(); i++) {
                if (s.charAt(i) == ' ') lastSpace = i;
                if (tp.measureText(s, start, i + 1) > w && i > start) {
                    int br = lastSpace > start ? lastSpace + 1 : i;
                    st.add(br);
                    start = br;
                    lastSpace = -1;
                }
            }
            return st;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), pad = 16 * dp;
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, 0, h, Brand.CARD_HI, Brand.CARD, Shader.TileMode.CLAMP));
            p.setColor(0xFF000000);
            c.drawRoundRect(r, 16 * dp, 16 * dp, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp);
            p.setColor(Brand.LINE);
            c.drawRoundRect(r, 16 * dp, 16 * dp, p);
            p.setStyle(Paint.Style.FILL);
            float k = old == null ? 1 : Math.min(1, (System.nanoTime() - swapT) / 1e6f / 380f);
            if (old != null && k < 1) { draw(c, old, -1, -1, -1, 1 - k, pad, w); postInvalidateOnAnimation(); }
            else old = null;
            draw(c, text, caret, selA, selB, k, pad, w);
        }

        private void draw(Canvas c, String s, int car, int a, int b, float alpha, float pad, float w) {
            List<Integer> st = lines(s, w - 2 * pad);
            float lh = tp.getTextSize() * 1.35f, y0 = pad + tp.getTextSize();
            for (int li = 0; li < st.size(); li++) {
                int from = st.get(li), to = li + 1 < st.size() ? st.get(li + 1) : s.length();
                float y = y0 + li * lh;
                if (a >= 0 && b > from && a < to) {                // выделение на этой строке
                    float x1 = pad + tp.measureText(s, from, Math.max(from, a)), x2 = pad + tp.measureText(s, from, Math.min(to, b));
                    p.setColor((Brand.ACCENT & 0x00FFFFFF) | 0x55000000);
                    c.drawRect(x1, y - tp.getTextSize() * 0.95f, x2, y + tp.getTextSize() * 0.3f, p);
                }
                tp.setColor((Brand.TEXT & 0x00FFFFFF) | (Math.round(255 * alpha) << 24));
                c.drawText(s, from, to, pad, y, tp);
                if (car >= from && (car < to || (li == st.size() - 1 && car == to))) {
                    float cx = pad + tp.measureText(s, from, car);
                    p.setColor(Brand.ACCENT);
                    c.drawRect(cx, y - tp.getTextSize() * 0.95f, cx + 2 * dp, y + tp.getTextSize() * 0.25f, p);
                }
            }
        }
    }

    // ── помощники ──

    private int px(float v) { return Math.round(v * dp); }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
}
