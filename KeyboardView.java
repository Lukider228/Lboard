package dev.lukider.lboard;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Вся клавиатура одним видом: полоса подсказок сверху и клавиши. Рисуется кодом целиком,
 * поэтому тема может быть любой (стекло, градиенты, пузыри). Неподвижная часть (фон и клавиши)
 * рисуется один раз в картинку, при нажатиях сверху дорисовываются только нажатая клавиша,
 * увеличенная буква над пальцем и окно долгого нажатия.
 */
final class KeyboardView extends View {

    interface Listener {
        void onKeyDown(Layout.Key k);       // вибрация; Shift и стирание срабатывают сразу
        void onKey(Layout.Key k);           // клавишу отпустили
        void onText(String s);              // выбор из долгого нажатия, эмодзи
        void onLongPress(Layout.Key k);     // запятая: эмодзи, пробел и глобус: выбор клавиатуры
        void onDeleteRepeat();
        void onCursor(int steps);           // палец ведёт по пробелу
        void onStrip(int cell);             // подсказка 0, 1, 2 (слева направо)
        void onStripLong(int cell);         // долгое нажатие на подсказку: забыть выученное слово
        void onTool(int tool);              // кнопки полосы, когда подсказок нет
        void onEmojiBack();
        void onClip(int action, Clip c);    // карточка буфера: вставить, закрепить, удалить
        void onThumb(Clip c);               // картинке карточки нужна уменьшенная копия
        String aimPrefix();                 // начало слова перед курсором маленькими буквами ("" начало слова, null: прицел не нужен)
        Aim.Prior aimPrior();               // частоты слов по началу; null: словарь ещё грузится
        default Touch touch() { return null; }   // свои касания пользователя (клавиши под пальцы); null: выключено
        void onGifThumb(Gifs.Gif g);        // гифке в панели нужно превью
        void onDeleteSwipe(int words);      // свайп по стиранию: сколько слов выделить в поле (0: ничего)
        void onDeleteSwipeEnd(int words);   // палец отпустили: стереть выделенное (0: вернуть курсор)
    }

    static final int CLIP_PASTE = 0, CLIP_PIN = 1, CLIP_DEL = 2;

    static final int TOOL_SETTINGS = 0, TOOL_EMOJI = 1, TOOL_SWITCH = 2, TOOL_HIDE = 3, TOOL_TRANSLATE = 4, TOOL_TR_LANG = 5, TOOL_TR_CLOSE = 6,
            TOOL_CLIP = 7, TOOL_CHIP = 8, TOOL_TR_CLEAR = 9, TOOL_CLIP_CLEAR = 10, TOOL_CLIP_BACK = 11,
            TOOL_ES = 13, TOOL_ES_BACK = 14, TOOL_TICK = 15, TOOL_DOCK = 16, TOOL_FIX = 17, TOOL_FIX_UNDO = 18,
            TOOL_TR_PICK = 100, TOOL_DEL_WORDS = 300, TOOL_ES_PICK = 400, TOOL_TR_AT = 1_000_000,
            TOOL_GIF = 19, TOOL_GIF_BACK = 20, TOOL_GIF_SEARCH = 21, TOOL_GS_GO = 22, TOOL_FORGET = 23, TOOL_GIF_CAT = 700, TOOL_GIF_PICK = 800;
    static final int ENTER_NEWLINE = 0, ENTER_GO = 2, ENTER_SEARCH = 3, ENTER_SEND = 4, ENTER_NEXT = 5, ENTER_DONE = 6, ENTER_PREV = 7;

    private final Listener l;
    private final boolean preview;
    private final float dp;

    private Theme base = Theme.ALL[0];  // выбранная тема
    private Theme th = base;            // по чему рисуем: тема или стекло поверх фото
    private Bitmap photo;               // своё фото на фоне, null = фон темы
    private int photoDim;               // затемнение фото, 0..255
    private int round = 1;              // скругление: 0 почти квадратные, 1 как в теме, 2 круглые
    private float textScale = 1f;
    private boolean popups = true;      // увеличенная буква над пальцем
    private int longDelay = 330;        // мс до долгого нажатия
    private boolean strip;              // полоса сверху (у образца в настройках по желанию)
    private int navColor;
    private Runnable onNav;             // клавиатуре сообщают цвет низа, чтобы покрасить полосу навигации
    private final Paint bp = new Paint(3);
    private Layout layout;
    private int keyHdp = 54;
    static final float LAND_SHARE = 0.52f;   // лёжа клавиатура не выше этой доли экрана
    private boolean land;                    // лёжа (onMeasure)
    // Поле содержимого: где стоят клавиши. Лёжа оно по середине экрана с полями, и по нему же раскладываются
    // док, эмодзи, буфер и гифки, а сетки берут больше колонок, чтобы ячейки остались размера как стоя.
    private float boxL, boxR = -1;
    // Размер текста и элементов панелей: высота клавиши как стоя. Лёжа ряды сплющены, и всё, что считалось от них,
    // мельчало (буфер, меню, гифки): лёжа текст должен быть того же размера, что стоя, как у Gboard.
    private float uiH() { return keyHdp * dp; }
    private float boxL() { return boxR < 0 ? side : boxL; }
    private float boxW() { return boxR < 0 ? getWidth() - 2 * side : boxR - boxL; }
    private int shift;                  // 0 нет, 1 одна буква, 2 все заглавные
    private int enter = ENTER_NEWLINE;
    private boolean hints = true;
    private String[] cells;             // подсказки: слева, в центре, справа; null = кнопки
    private boolean boldCenter, dimLeft;

    // эмодзи
    private boolean emoji;
    private float emojiScroll;
    private List<String> recent = new ArrayList<String>();

    // геометрия
    private float stripH, keyH, top, gapX, gapY, side;
    private Bitmap cache;
    private boolean dirty = true;

    private final Paint p = new Paint(1);
    private final Paint tp = new Paint(1);
    private final Path path = new Path();
    private final RectF rf = new RectF();
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final HashMap<Integer, Press> presses = new HashMap<Integer, Press>();
    private final List<Object[]> fades = new ArrayList<Object[]>();      // отпущенные клавиши: подсветка гаснет
    private String abc = "АБВ";                                          // кнопка возврата к буквам
    private Bitmap fadeFrom;                                             // образец в настройках: прошлый вид тает
    // Готовые картинки видов (раскладка, Shift, Enter): смена панели и заглавной берёт готовую, а не
    // перерисовывает 40 клавиш. Нарисованную картинку больше не трогаем: её может выводить поток отрисовки.
    private final java.util.LinkedHashMap<String, Bitmap> states = new java.util.LinkedHashMap<String, Bitmap>(8, 0.75f, true);
    private float letterRows = 4;                                        // высота по буквенной раскладке
    private String spaceLabel = "";
    private long fadeT;

    private static final class Press {
        Layout.Key key;
        float x0, y0, x, y, cursorX, vy;
        long t0, tm;
        boolean panel;                       // нажатие в выборе языка или в буфере обмена
        int words;                           // свайп влево по стиранию: сколько слов сотрётся
        boolean longDone, cursor, strip, emojiGrid, bar;
        boolean stopFling;                   // палец остановил разогнанную ленту: это не нажатие
        int cell = -1;
        Runnable longTask, repeatTask;
        String[] items;
        final RectF pop = new RectF();
        int sel, selBase;
        float popX;                          // где был палец, когда открылись варианты
        long popT, selT;                     // когда открылись варианты; прошлый кадр переезда выделения
        float selX = -1;                     // где сейчас выделение (переезжает к выбранному)
        int card = -1;                       // карточка буфера под пальцем
        Fx fx;                               // анимация этого нажатия
        final long[] ht = new long[12];      // след пальца по высоте: скорость броска по последним 100 мс
        final float[] hy = new float[12];
        int hn;
        boolean swipe;                       // карточку смахивают вбок
        float vx, lastX;
    }

    /** Кнопка полосы под пальцем для подсветки: док, назад и очистка буфера. */
    private int stripHot(float x) {
        float w = sW();

        if (flashing()) return -1;
        if (clipMode) return x < stripH * 1.4f ? 6 : x > w - stripH * 1.4f && hasRecent() ? 7 : -1;
        if (gifMode) return x < stripH * 1.2f ? 6 : -1;
        if (picker != null || trOn || esOn || emoji) return -1;
        if (cells != null) return cellTools && x < cellsLeft() ? 8 : -1;
        return dockAt(x, w);
    }

    KeyboardView(Context c, Listener l, boolean preview) {
        super(c);
        this.l = l;
        this.preview = preview;
        this.strip = !preview;
        this.dp = c.getResources().getDisplayMetrics().density;
    }

    // ── настройки снаружи ────────────────────────────────────────────────────

    void setTheme(Theme t) { if (t != base) { base = t; th = photo != null ? Theme.onPhoto(t) : t; restyle(); } }

    /** Вид поменялся (тема, форма, подписи): готовые картинки больше не годятся. */
    private void restyle() { states.clear(); dropCache.clear(); bgBmp = null; clipLaidW = -1; dirty = true; invalidate(); }

    private Bitmap bgBmp;                    // только фон, без клавиш

    // ── нажатие клавиши: пружина, волна, свет, искры (на выбор в настройках) ──
    static final int FX_NONE = 0, FX_SPRING = 1, FX_WAVE = 2, FX_GLOW = 3, FX_SPARK = 4;
    private int fxMode = FX_SPRING;

    void setKeyFx(int m) { fxMode = m; fxs.clear(); sparks.clear(); }

    private boolean holdWords;               // долго держат стирание: через полторы секунды по словам (по выбору, выключено)
    void setHoldWords(boolean on) { holdWords = on; }

    /**
     * Нажатие: у каждого касания своё, а у одной клавиши пружина одна (быстрые повторы продолжают её с того
     * места, где она была, иначе прошлое отпускание рисовалось поверх нового нажатия и спам буквой выглядел
     * мёртвым). Палец съехал на соседнюю клавишу: прошлое нажатие отпускается. Нажатие без пальца (отмена,
     * смена раскладки) отпускается само при первой же отрисовке, залипнуть подсветка не может.
     */
    private static final class Fx { Layout.Key k; Layout lay; float x, y, from = 1; long down, up; boolean demo; }
    private static final class Spark { float x, y, vx, vy, size, rot, vr, life; long born; }
    private final List<Fx> fxs = new ArrayList<Fx>();
    private final List<Spark> sparks = new ArrayList<Spark>();
    private final java.util.Random rnd = new java.util.Random();

    private Fx fxDown(Layout.Key k, float x, float y) {
        if (fxMode == FX_NONE || k == null || layout == null) return null;
        long now = System.nanoTime();
        Fx f = null;
        if (fxMode == FX_SPRING) for (Fx o : fxs) if (o.k == k && o.lay == layout) { f = o; break; }
        if (f != null) { f.from = springScale(f, now); fxs.remove(f); }
        else { f = new Fx(); f.from = 1; }
        f.k = k; f.lay = layout; f.x = x; f.y = y; f.down = now; f.up = 0;
        fxs.add(f);                                         // новое рисуется последним, поверх прошлых
        if (fxs.size() > 16) fxs.remove(0);
        invalidate();
        return f;
    }

    private void fxUp(Fx f) {
        if (f == null || f.up != 0) return;
        f.up = System.nanoTime();
        if (fxMode == FX_SPARK && f.lay == layout && !panelOpen()) burst(f.k);
        invalidate();
    }

    private Layout demoAlt;

    /** Образец в настройках показывает смену раскладки: на другой язык и обратно. */
    void demoSwitch() {
        if (!preview || layout == null || switchFx == SW_NONE) return;
        final Layout from = layout;
        if (demoAlt == null || demoAlt == from) demoAlt = from.id.equals("en") ? Layout.ru() : Layout.en();
        final Layout to = demoAlt;
        demo = true;
        switchLayout(to, true, 1);
        demo = false;
        postDelayed(() -> { if (layout != to) return; demo = true; switchLayout(from, true, -1); demo = false; }, 1100);
    }

    /** Показать нажатие на образце в настройках (сам образец не нажимается). */
    void demoFx() {
        if (layout == null || layout.rows.size() < 2 || layout.rows.get(1).size() < 5) return;
        final Layout.Key k = layout.rows.get(1).get(layout.rows.get(1).size() / 2);
        final Fx f = fxDown(k, k.r.centerX(), k.r.centerY());
        if (f == null) return;
        f.demo = true;                                      // иначе оно отпустилось бы на первом кадре, и искры не вылетали
        postDelayed(() -> fxUp(f), 140);
    }

    /** Размер клавиши под пружиной: проседает под пальцем, после отпускания возвращается с отскоком. */
    private static float springScale(Fx f, long now) {
        float held = ((f.up == 0 ? now : f.up) - f.down) / 1e6f;
        float low = 0.925f, pressed = f.from + (low - f.from) * Ui.outCubic(held / 70f);
        if (f.up == 0) return pressed;
        return pressed + (1 - pressed) * Ui.outBack((now - f.up) / 1e6f / 300f, 2.2f);
    }

    /** Искры знака Lboard: веером вверх от клавиши, крутятся, падают и тают. */
    private void burst(Layout.Key k) {
        for (int i = 0; i < 7 && sparks.size() < 70; i++) {
            Spark s = new Spark();
            double a = -Math.PI / 2 + (rnd.nextDouble() - 0.5) * Math.PI * 1.3;
            float v = (70 + rnd.nextFloat() * 110) * dp;
            s.x = k.r.centerX() + (rnd.nextFloat() - 0.5f) * k.r.width() * 0.4f;
            s.y = k.r.centerY();
            s.vx = (float) Math.cos(a) * v;
            s.vy = (float) Math.sin(a) * v;
            s.size = (2.4f + rnd.nextFloat() * 2.6f) * dp;
            s.rot = rnd.nextFloat() * 90;
            s.vr = (rnd.nextFloat() - 0.5f) * 540;
            s.born = System.nanoTime();
            s.life = 0.45f + rnd.nextFloat() * 0.25f;
            sparks.add(s);
        }
    }

    private boolean held(Fx f) {
        for (Press pr : presses.values()) if (pr.fx == f) return true;
        return false;
    }

    /** Нажатия поверх клавиш, от старых к новым. true: что-то ещё движется. */
    private boolean drawFx(Canvas c) {
        long now = System.nanoTime();
        boolean live = false;
        for (int i = 0; i < fxs.size(); i++) {
            Fx f = fxs.get(i);
            if (f.lay != layout) { fxs.remove(i--); continue; }        // другая раскладка: её клавиш на экране нет
            if (f.up == 0 && !f.demo && !held(f)) f.up = now;           // пальца уже нет: отпускаем (у образца нажатие своё)
            float down = (now - f.down) / 1e6f, up = f.up == 0 ? -1 : (now - f.up) / 1e6f;
            Layout.Key k = f.k;
            RectF r = k.r;
            boolean done;
            if (fxMode == FX_SPRING) {
                done = up >= 300;
                if (!done && bgBmp != null && cache != null) springKey(c, k, springScale(f, now), up < 0 ? 1f : Math.max(0, 1 - up / 160f));
            } else if (fxMode == FX_WAVE) {
                // круг расходится от пальца по клавише, кольцо уходит наружу, как по воде
                float t = down / 460f;
                done = t >= 1 && up >= 0;
                if (t < 1) {
                    float e = Ui.outCubic(t), rad = radius(k);
                    int col = th.act & 0x00FFFFFF, save = c.save();
                    path.reset();
                    path.addRoundRect(r, rad, rad, Path.Direction.CW);
                    c.clipPath(path);
                    p.setShader(null);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(col | ((int) (0x55 * (1 - t)) << 24));
                    c.drawCircle(f.x, f.y, (float) Math.hypot(r.width(), r.height()) * e, p);
                    c.restoreToCount(save);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2 * dp * (1 - e) + 0.5f * dp);
                    p.setColor(col | ((int) (0x70 * (1 - t)) << 24));
                    c.drawCircle(r.centerX(), r.centerY(), r.width() * 0.5f + e * r.width() * 0.9f, p);
                    p.setStyle(Paint.Style.FILL);
                }
            } else if (fxMode == FX_GLOW) {
                // клавиша загорается цветом темы и медленно гаснет после отпускания
                float hold = ((f.up == 0 ? now : f.up) - f.down) / 1e6f;
                float lv = up < 0 ? Math.min(1, down / 90f) : Math.max(0, 1 - up / 460f) * Math.min(1, hold / 90f + 0.3f);
                done = up >= 460;
                if (lv > 0) {
                    float rad = Math.max(r.width(), r.height()) * 0.95f;
                    int col = th.act & 0x00FFFFFF;
                    p.setColor(0xFF000000);
                    p.setShader(new RadialGradient(r.centerX(), r.centerY(), rad, col | ((int) (0x80 * lv) << 24), col, Shader.TileMode.CLAMP));
                    c.drawCircle(r.centerX(), r.centerY(), rad, p);
                    p.setShader(null);
                }
            } else done = up >= 0;                              // искры живут сами по себе
            if (done) fxs.remove(i--); else live = true;
        }
        for (int i = sparks.size() - 1; i >= 0; i--) {
            Spark sp = sparks.get(i);
            float t = (now - sp.born) / 1e9f;
            if (t >= sp.life) { sparks.remove(i); continue; }
            float x = sp.x + sp.vx * t, y = sp.y + sp.vy * t + 0.5f * 260 * dp * t * t;
            float k = t / sp.life, size = sp.size * (k < 0.7f ? 1 : 1 - (k - 0.7f) / 0.3f);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor((th.act & 0x00FFFFFF) | (Math.round(255 * (1 - k * k)) << 24));
            int save = c.save();
            c.rotate(sp.rot + sp.vr * t, x, y);
            path.reset();
            star(x, y, size);
            c.drawPath(path, p);
            c.restoreToCount(save);
            live = true;
        }
        return live;
    }

    /** Есть ли у клавиши живая пружина: её подсветку рисует сама пружина. */
    private boolean springing(Layout.Key k) {
        if (fxMode != FX_SPRING) return false;
        for (Fx f : fxs) if (f.k == k && f.lay == layout) return true;
        return false;
    }

    /** Пружина: та же клавиша из готовой картинки, чуть меньше; под ней фон, чтобы не было двойной. lit: подсветка нажатия. */
    private void springKey(Canvas c, Layout.Key k, float sc, float lit) {
        RectF r = k.r;
        float px = gapX * 0.95f, py = gapY * 0.95f;
        Rect src = new Rect((int) (r.left - px), (int) (r.top - py), (int) Math.ceil(r.right + px), (int) Math.ceil(r.bottom + py));
        RectF dst = new RectF(src.left, src.top, src.right, src.bottom);
        c.drawBitmap(bgBmp, src, dst, null);
        int save = c.save();
        c.scale(sc, sc, r.centerX(), r.centerY());
        c.drawBitmap(cache, src, dst, bp);
        if (lit > 0) overlay(c, k, lit);
        c.restoreToCount(save);
    }

    void setSpaceLabel(String s) { if (!s.equals(spaceLabel)) { spaceLabel = s; restyle(); } }

    void setPhoto(Bitmap b, int dim) {
        if (b == photo && dim == photoDim) return;
        photo = b; photoDim = dim;
        th = b != null ? Theme.onPhoto(base) : base;
        restyle();
    }

    void setLook(int round, float textScale, boolean popups, int longDelay) {
        if (round != this.round || textScale != this.textScale) restyle();
        this.round = round; this.textScale = textScale; this.popups = popups; this.longDelay = longDelay;
    }

    // ── выбор языка перевода, буфер обмена, фишка в полосе, короткая надпись ──

    private String[] picker;                 // языки перевода поверх клавиш; null = клавиши
    private int pickerSel;
    private boolean clipMode;                // буфер обмена поверх клавиш
    private float clipScroll;
    private String chipText;                 // фишка в полосе: последний скопированный текст или скриншот
    private String chipLine;                 // его начало одной строкой, для рисования
    private Bitmap chipThumb;

    // поиск эмодзи: запрос и найденное в полосе, клавиши обычные
    private boolean esOn;
    private String esQuery = "";
    private List<String> esFound = new ArrayList<String>();

    void setEmojiSearch(boolean on, String query, List<String> found) {
        esOn = on; esQuery = query == null ? "" : query; esFound = found == null ? new ArrayList<String>() : found;
        caretT = System.nanoTime();
        invalidate();
    }

    // Курсор в поле перевода и поиска эмодзи мигает 15 секунд после последнего нажатия, потом стоит ровно:
    // вечное мигание перерисовывало бы клавиатуру дважды в секунду, пока окно открыто.
    private long caretT;
    private boolean caretBlinks() { return System.nanoTime() - caretT < 15_000_000_000L; }
    private boolean caretOn() { return !caretBlinks() || (System.nanoTime() / 530_000_000L) % 2 == 0; }

    void showPicker(String[] items, int sel) { showPicker(items, sel, null, 0); }

    private boolean[] pickerOff;            // язык переводится без интернета: у названия точка
    private int pickerRecent;               // сколько первых в списке недавние: они отдельным рядом
    private float pickerScroll;

    /** Список языков перевода: в три колонки, недавние первым рядом, длинный листается пальцем. */
    void showPicker(String[] items, int sel, boolean[] offline, int recent) {
        pickerOff = offline;
        pickerRecent = items == null ? 0 : Math.min(recent, items.length);
        if (items == null || picker == null) pickerScroll = 0;
        showPicker0(items, sel);
    }

    private void showPicker0(String[] items, int sel) {
        if ((items == null) != (picker == null)) beginTransition(TR_SWAP);
        if (items != null && picker == null) pickerT = System.nanoTime();
        picker = items; pickerSel = sel; dirty = true; invalidate();
    }

    private long pickerT, emojiT;
    boolean pickerShown() { return picker != null; }


    /**
     * Короткая надпись в полосе (редкое: картинка ушла в буфер, гифка не скачалась). Нажатие в полосу её убирает.
     * У "Исправить" надписей нет вовсе: он отвечает самой кнопкой в доке.
     */
    void flash(String s) { flash = s; flashUntil = System.currentTimeMillis() + 2000; invalidate(); postInvalidateDelayed(1690); postInvalidateDelayed(2100); }

    private String flash;
    private long flashUntil;
    private boolean flashing() { return flash != null && System.currentTimeMillis() < flashUntil; }

    void setAbc(String label) { if (!label.equals(abc)) { abc = label; restyle(); } }

    void setStripVisible(boolean on) { if (on != strip) { strip = on; dirty = true; requestLayout(); invalidate(); } }
    void setOnNavColor(Runnable r) { onNav = r; }
    int navColor() { return navColor; }
    /**
     * Высота клавиатуры задаётся буквенной раскладкой, символы и цифры растягиваются под неё: окно клавиатуры
     * не меняет размер при смене панели (это и давало заметную заминку).
     */
    /**
     * Смена раскладки нажатием: клавиши перестраиваются на глазах. Язык: прошлые уезжают вбок, новые въезжают
     * с другой стороны волной; символы и буквы: новые поднимаются рядами снизу, от клавиши, которой переключили.
     */
    void switchLayout(Layout lay, boolean lang, float dir) {
        if (lay == layout) return;
        if (!panelOpen() && layout != null) { transDir = dir; beginTransition(lang ? TR_LANG : TR_SWAP); }
        setLayout(lay);
    }

    void setLayout(Layout lay) {
        if (lay == layout) return;
        boolean letters = lay.id.equals("ru") || lay.id.equals("uk") || lay.id.equals("en");
        layout = lay;
        emoji = false;
        dirty = true;
        if (letters && lay.totalHeight() != letterRows) { letterRows = lay.totalHeight(); states.clear(); requestLayout(); }
        invalidate();
    }
    Layout layout() { return layout; }
    void setKeyHeight(int dpH) { if (dpH != keyHdp) { keyHdp = dpH; states.clear(); dropCache.clear(); dirty = true; requestLayout(); invalidate(); } }
    void setShift(int s) { if (s != shift) { shift = s; dirty = true; invalidate(); } }
    void setEnter(int e) { if (e != enter) { enter = e; dirty = true; invalidate(); } }
    void setHints(boolean h) { if (h != hints) { hints = h; restyle(); } }
    void setRecent(List<String> r) { recent = r; if (emoji) invalidate(); }

    /** Подсказки: null или все пустые = кнопки полосы. */
    void setCells(String left, String center, String right, boolean bold, boolean dim) { setCells(left, center, right, bold, dim, false); }

    /** tools: слева кнопка, которая вместо подсказок показывает док (подсказки следующего слова). */
    void setCells(String left, String center, String right, boolean bold, boolean dim, boolean tools) {
        if (doneT == 0) forgetCell = -1;             // "Забыто" доигрывает поверх новых подсказок
        markCell = -1;
        if (left == null && center == null && right == null) cells = null;
        else cells = new String[] { left, center, right };
        boldCenter = bold;
        dimLeft = dim;
        cellTools = tools && cells != null;
        wide = false;
        invalidate();
    }

    private boolean wide;                      // средняя подсказка на две клетки: хвост фразы (Phrases)
    void setWide(boolean on) { wide = on && cells != null && cells[2] == null; invalidate(); }

    private boolean cellTools;

    // Слово под курсором: верное помечается галочкой, незнакомое подчёркивается красным. Без пометки варианты
    // для верного слова выглядели как обычные подсказки, и было не понять, есть ли что исправлять.
    private int markCell = -1;
    private boolean markOk;
    private long markT;

    void setMark(int cell, boolean ok) { markCell = cell; markOk = ok; markT = System.nanoTime(); invalidate(); }
    // Полоса лёжа целиком над клавишами: рисуется со сдвигом sX() в ширину sW(), касания переводятся в её координаты.
    private float sX() { return land && boxR > 0 ? boxL : 0; }
    // Автозаполнение Android (номера, почта, пароли) показывается своими видами поверх полосы: полоса тогда пустая
    private boolean fillShown;
    void setFillShown(boolean on) { if (fillShown != on) { fillShown = on; invalidate(); } }
    boolean fillBlocked() { return emoji || picker != null || clipMode || gifMode || trOn || esOn; }
    int stripPx() { return Math.round(stripH); }
    int fillChip() { return th.fn; }
    int fillText() { return th.stripBold; }
    int fillAccent() { return th.act; }
    int stripLeft() { return Math.round(sX()); }
    int stripWidth() { return Math.round(sW()); }
    private float sW() { return land && boxR > 0 ? boxW() : getWidth(); }
    private float cellsBase() { return 0; }
    private float cellsRight() { return sW(); }
    private float cellsLeft() { return cellsBase() + (cellTools ? stripH * 0.95f : 0); }

    void showEmoji(boolean on) {
        if (on) seen |= 1;
        if (on != emoji) beginTransition(TR_SWAP);
        if (on && !emoji) emojiT = System.nanoTime();
        if (on && gifMode) { stopGifs(); gifMode = false; }      // из гифок обратно в эмодзи: одна панель сменяет другую
        emoji = on;
        emojiScroll = 0;
        flingV = 0;
        scrollTo = -1;
        dirty = true;
        invalidate();
    }

    boolean emojiShown() { return emoji; }

    // ── размеры ──────────────────────────────────────────────────────────────

    private float rowsHeight() { return letterRows; }

    /** Ряды раскладки растягиваются, чтобы занять высоту буквенной. */
    private float rowScale() { return layout == null ? 1f : letterRows / layout.totalHeight(); }

    @Override
    protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        stripH = Math.round((strip ? 44 : 0) * dp);
        keyH = keyHdp * dp;
        top = stripH + 2 * dp;
        // Лёжа клавиши той же высоты съедали бы почти весь экран (на 22081212UG 72% высоты):
        // клавиатура с полосой не выше половины экрана, как у Gboard, но клавиша не ниже 30 dp.
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        land = m != null && m.widthPixels > m.heightPixels;
        float bottom = 6 * dp;
        if (land) {                                       // лёжа место отдаётся клавишам: полоса ниже, снизу меньше
            bottom = 3 * dp;
            float max = m.heightPixels * LAND_SHARE;
            float natural = top + rowsHeight() * keyH + bottom;
            if (natural > max) keyH = Math.max(30 * dp, (max - top - bottom) / rowsHeight());
        }
        int height = Math.round(top + rowsHeight() * keyH + bottom);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) { states.clear(); dropCache.clear(); bgBmp = null; clipLaidW = -1; dirty = true; }

    /** Клавиши на экране: ряды центрируются, узкие ряды (asdf...) с отступом по краям. */
    private float unitPx = 1;                        // ширина клавиши-единицы в точках
    private float tapX = Float.NaN, tapY = Float.NaN; // куда попал палец на последней клавише, в ширинах клавиши от её середины
    private java.util.Map<Character, float[]> centers;
    private int centersFor;

    /** Ввести клавишу, запомнив, куда именно попал палец: по этому словарь отличает промах от нажатия в середину. */
    private long touchAt, tapAt;                     // время события касания (uptime): от него служба меряет задержку ввода
    long tapAt() { return tapAt; }

    private void emit(Press pr) {
        Layout.Key k = pr.key;
        tapAt = touchAt;
        if (k.type == Layout.Key.CHAR && unitPx > 0) { tapX = (pr.x0 - k.r.centerX()) / unitPx; tapY = (pr.y0 - k.r.centerY()) / unitPx; }
        else tapX = tapY = Float.NaN;
        l.onKey(k);
    }

    float tapX() { return tapX; }
    float tapY() { return tapY; }

    /** Середины букв текущей раскладки в ширинах клавиши. */
    java.util.Map<Character, float[]> letterCenters() {
        if (layout == null || unitPx <= 0) return null;
        int key = layout.uid * 31 + getWidth() * 7 + getHeight();
        if (centers != null && centersFor == key) return centers;
        java.util.HashMap<Character, float[]> m = new java.util.HashMap<Character, float[]>();
        for (List<Layout.Key> row : layout.rows) for (Layout.Key k : row)
            if (k.isLetter()) m.put(Character.toLowerCase(k.text.charAt(0)), new float[] { k.r.centerX() / unitPx, k.r.centerY() / unitPx });
        centers = m;
        centersFor = key;
        return m;
    }

    private void place() {
        if (layout == null) return;
        side = 3 * dp;
        float padL = side, padR = side;
        if (land) {
            // Лёжа клавиши по середине экрана с полями по краям, как у Gboard: окно клавиатуры начинается
            // за вырезом камеры (слева ~86 точек), и без поправки ряд съезжал вправо до самого края.
            int[] at = new int[2];
            getLocationOnScreen(at);
            // Ширина экрана настоящая, с вырезом: widthPixels его не считает, и ряд уезжал влево (test4).
            int sw = at[0] + getWidth();
            try {
                android.graphics.Point pt = new android.graphics.Point();
                ((android.view.WindowManager) getContext().getSystemService("window")).getDefaultDisplay().getRealSize(pt);
                if (pt.x >= at[0] + getWidth()) sw = pt.x;
            } catch (Throwable ignored) { }
            float margin = sw * 0.045f;
            padL = Math.max(side, margin - at[0]);
            padR = Math.max(side, margin - (sw - at[0] - getWidth()));
        }
        boxL = padL; boxR = getWidth() - padR;
        float unit = (getWidth() - padL - padR) / layout.units;
        unitPx = unit;
        centers = null;
        gapX = unit * 0.06f;           // как у Gboard: клавиша занимает 88% ширины и 79% высоты ряда
        gapY = keyH * 0.105f;
        if (land) {                    // лёжа у Gboard щели уже: широкая щель между широкими клавишами выглядит редко
            gapX = Math.min(gapX, keyH * 0.07f);
            gapY = keyH * 0.07f;
        }
        float y = top, sc = rowScale();
        for (int ri = 0; ri < layout.rows.size(); ri++) {
            List<Layout.Key> row = layout.rows.get(ri);
            float rh = layout.heights.get(ri) * keyH * sc;
            float total = 0;
            for (Layout.Key k : row) total += k.w;
            float x = padL + (layout.units - total) / 2f * unit;
            for (Layout.Key k : row) {
                k.r.set(x + gapX, y + gapY, x + k.w * unit - gapX, y + rh - gapY);
                x += k.w * unit;
            }
            y += rh;
        }
    }

    // ── рисование ────────────────────────────────────────────────────────────

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || layout == null) return;
        if (dirty || cache == null) rebuild(w, h);
        drawScene(c);
    }

    // ── переходы между видами: клавиши разлетаются и собираются по одной, панели поднимаются и опускаются ──

    private static final int TR_SWAP = 1, TR_LANG = 2;
    private static final float TR_MS = 220;
    /**
     * "Плавно" без движения: глазу не за что зацепиться, кроме самой прозрачности, поэтому перетекание идёт
     * дольше и ровно. Раньше оно шло по кривой "сдвига" и старая раскладка исчезала за ~70 мс: смены не было видно.
     */
    private static final float FADE_MS = 260;
    private long softAt;                          // образец: когда сменили настройки (их перерисовка перетекает)

    /** Образец: смена вида сразу после этого перетекает (её вызвали настройки, а не нажатие). */
    void softNext() { softAt = System.nanoTime(); }

    /** Сколько идёт текущий переход: смена раскладки в режиме "Плавно" дольше остальных. */
    private float transMs() { return transOld != null && !panelOpen() && switchFx == SW_FADE ? FADE_MS : TR_MS; }
    private Bitmap transFrom;                  // как было: картинка вида с клавишами или снимок панели
    private Layout transOld;                   // уходящая раскладка (её клавиши разлетаются); null: уходит панель
    private int transKind = TR_SWAP;
    private float transDir = 1;                // смена языка: новые клавиши едут с этой стороны
    private long transT;
    private final Paint kp = new Paint(3);
    private Bitmap shBmpA, shBmpB;
    private BitmapShader shA, shB;

    boolean panelOpen() { return emoji || picker != null || clipMode || gifMode; }

    // ── гифки: панель поверх клавиш, как буфер; что показывать, решает служба ──

    private boolean gifMode;
    private List<Gifs.Gif> gifItems = new ArrayList<Gifs.Gif>();
    private String[] gifCats = new String[0];
    private int gifSel = -1;
    private String gifNote;                    // вместо карточек: нет связи, ничего не нашлось
    private boolean gifLoading;
    private float gifScroll, gifFling, gifContentH, gifChipScroll, gifChipW;
    private long gifFlingT, gifOpenT, gifListT, gifPopT;
    private Gifs.Gif gifPop;
    private final List<RectF> gifChips = new ArrayList<RectF>(), gifCards = new ArrayList<RectF>();
    private int gifLaidW = -1;

    void showGifs(boolean on) {
        if (on) seen |= 2;
        if (on != gifMode) beginTransition(TR_SWAP);
        if (on && !gifMode) { gifOpenT = System.nanoTime(); gifScroll = 0; gifFling = 0; }
        if (!on) stopGifs();
        gifMode = on;
        if (on) { emoji = false; clipMode = false; picker = null; }
        dirty = true;
        invalidate();
    }

    boolean gifsShown() { return gifMode; }

    /** Темы, выбранная, гифки; loading: ещё грузятся; note: что случилось вместо гифок. */
    void setGifs(String[] cats, int sel, List<Gifs.Gif> items, boolean loading, String note) {
        if (items != gifItems) { stopGifs(); gifScroll = 0; gifFling = 0; gifListT = System.nanoTime(); }
        if (sel != gifSel && sel >= 0) gifChipT = System.nanoTime();
        gifCats = cats; gifSel = sel; gifItems = items; gifLoading = loading; gifNote = note;
        gifLaidW = -1;
        invalidate();
    }

    private long gifChipT;

    /** Анимации превью стоят, пока их не видно: панель закрыта или карточка уехала. */
    private void stopGifs() {
        for (Gifs.Gif g : gifItems) if (g.pic instanceof android.graphics.drawable.Animatable) ((android.graphics.drawable.Animatable) g.pic).stop();
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        if (gifMode) for (Gifs.Gif g : gifItems) if (g.pic == who) return true;
        return super.verifyDrawable(who);
    }

    @Override
    public void invalidateDrawable(android.graphics.drawable.Drawable who) {
        if (gifMode) invalidate(); else super.invalidateDrawable(who);
    }

    private float gifChipsTop() { return top + 4 * dp; }
    private float gifChipsH() { return uiH() * 0.56f; }
    private float gifGridTop() { return gifChipsTop() + gifChipsH() + 6 * dp; }
    private float gifMax() { return Math.max(0, gifContentH - (getHeight() - gifGridTop()) + 6 * dp); }

    private void gifLayout() {
        gifChips.clear();
        gifCards.clear();
        float w = getWidth(), pad = side + 2 * dp, x = pad, ch = gifChipsH();
        textPaint(th.text, uiH() * 0.24f, medium);
        for (String s : gifCats) {
            float cw = tp.measureText(s) + 26 * dp;
            gifChips.add(new RectF(x, 0, x + cw, ch));
            x += cw + 6 * dp;
        }
        gifChipW = x - 6 * dp + pad;
        int cols = land ? 5 : 3;
        float gl = land ? boxL() : pad, g = 5 * dp, colW = ((land ? boxW() : w - 2 * pad) - (cols - 1) * g) / cols;
        float[] col = new float[cols];
        for (Gifs.Gif gf : gifItems) {
            int ci = 0;
            for (int i = 1; i < cols; i++) if (col[i] < col[ci] - 0.5f) ci = i;
            float h = colW * Math.max(0.55f, Math.min(1.5f, gf.aspect()));
            float cx = gl + ci * (colW + g);
            gifCards.add(new RectF(cx, col[ci], cx + colW, col[ci] + h));
            col[ci] += h + g;
        }
        float m = 0;
        for (float v : col) m = Math.max(m, v);
        gifContentH = m;
    }

    private void drawGifs(Canvas c) {
        if (gifLaidW != getWidth()) { gifLayout(); gifLaidW = getWidth(); }
        long now = System.nanoTime();
        boolean moving = false;
        if (gifFling != 0) {
            float dt = Math.min(48, (now - gifFlingT) / 1e6f);
            gifFlingT = now;
            gifScroll += gifFling * dt;
            gifFling *= (float) Math.pow(GLIDE, dt);
            if (gifScroll < 0 || gifScroll > gifMax() || Math.abs(gifFling) < 0.02f) gifFling = 0;
            moving = gifFling != 0;
        }
        gifScroll = Math.max(0, Math.min(gifMax(), gifScroll));
        gifChipScroll = Math.max(0, Math.min(Math.max(0, gifChipW - getWidth()), gifChipScroll));
        float w = getWidth(), h = getHeight(), open = Ui.outCubic((now - gifOpenT) / 1e6f / 220f);
        if (open < 1) moving = true;
        // темы в ряд: листаются вбок, выбранная залита цветом темы
        float ct = gifChipsTop() + (1 - open) * 10 * dp;
        int save = c.save();
        rf.set(0, gifChipsTop(), w, gifGridTop() - 2 * dp);
        c.clipRect(rf);
        for (int i = 0; i < gifChips.size() && i < gifCats.length; i++) {
            RectF r = gifChips.get(i);
            cardR.set(r.left - gifChipScroll, ct + r.top, r.right - gifChipScroll, ct + r.bottom);
            if (cardR.right < 0 || cardR.left > w) continue;
            boolean sel = i == gifSel;
            float a = Ui.clamp((now - gifOpenT) / 1e6f / 220f - i * 0.05f);
            if (a < 1) moving = true;
            p.setShader(null);
            int pc = sel ? th.act : (th.fn & 0x00FFFFFF) | 0x99000000;
            p.setColor((pc & 0x00FFFFFF) | (Math.round((pc >>> 24) * a) << 24));
            c.drawRoundRect(cardR, cardR.height() / 2f, cardR.height() / 2f, p);
            textPaint(sel ? th.actText : th.fnText, uiH() * 0.24f, medium);
            tp.clearShadowLayer();
            tp.setAlpha(Math.round(255 * a));
            center(c, gifCats[i], cardR.centerX(), cardR.centerY());
            tp.setAlpha(255);
        }
        c.restoreToCount(save);
        // гифки: три колонки разной высоты; новые появляются каскадом
        float gt = gifGridTop(), base = gt - gifScroll + (1 - open) * 18 * dp;
        save = c.save();
        rf.set(0, gt, w, h);
        c.clipRect(rf);
        if (gifItems.isEmpty()) {
            if (gifLoading) {                                     // пока грузится: карточки-заготовки с бликом
                int gc = land ? 5 : 3;
                float pad = land ? boxL() : side + 2 * dp, g = 5 * dp, colW = ((land ? boxW() : w - 2 * side - 4 * dp) - (gc - 1) * g) / gc;
                for (int i = 0; i < 2 * gc; i++) {
                    float hh = colW * (i % 2 == 0 ? 0.8f : 1.1f), x = pad + (i % gc) * (colW + g), y = gt + (i / gc) * (colW * 1.0f + g) + (i % 2 == 0 ? 0 : -colW * 0.1f) + 2 * dp;
                    cardR.set(x, y, x + colW, y + hh);
                    gifShimmer(c, cardR, now);
                }
                moving = true;
            } else if (gifNote != null) {
                textPaint(th.hint, uiH() * 0.27f, medium);
                tp.clearShadowLayer();
                center(c, gifNote, w / 2f, gt + (h - gt) * 0.42f);
            }
        }
        for (int i = 0; i < gifItems.size() && i < gifCards.size(); i++) {
            Gifs.Gif g = gifItems.get(i);
            RectF r0 = gifCards.get(i);
            cardR.set(r0.left, r0.top + base, r0.right, r0.bottom + base);
            boolean vis = cardR.bottom > gt && cardR.top < h;
            if (!vis) {
                if (g.pic instanceof android.graphics.drawable.Animatable && ((android.graphics.drawable.Animatable) g.pic).isRunning()) ((android.graphics.drawable.Animatable) g.pic).stop();
                continue;
            }
            float ap = Ui.clamp(((now - gifListT) / 1e6f - Math.min(i, 12) * 28) / 260f);
            if (ap < 1) moving = true;
            float sc = 0.9f + 0.1f * Ui.outBack(ap, 1.6f);
            if (g == gifPop) {                                    // нажатую: короткий отклик
                float k = (now - gifPopT) / 1e6f / 320f;
                if (k < 1) { sc *= 1 - 0.07f * (float) Math.sin(Math.PI * k); moving = true; } else gifPop = null;
            }
            int s2 = c.save();
            c.scale(sc, sc, cardR.centerX(), cardR.centerY());
            float rad = 10 * dp;
            path.reset();
            path.addRoundRect(cardR, rad, rad, Path.Direction.CW);
            c.clipPath(path);
            Object pic = g.pic;
            if (pic instanceof android.graphics.drawable.Drawable) {
                // Размер и прозрачность задаются, только когда меняются, а место сдвигом холста. Каждая такая
                // установка просит перерисовку, и раньше панель гифок перерисовывалась без остановки: прокрутка
                // тяжелела и застревала.
                android.graphics.drawable.Drawable d = (android.graphics.drawable.Drawable) pic;
                float cs = g.w > 0 && g.h > 0 ? Math.max(cardR.width() / g.w, cardR.height() / g.h) : 1;
                int dw = g.w > 0 ? Math.round(g.w * cs) : Math.round(cardR.width()), dh = g.h > 0 ? Math.round(g.h * cs) : Math.round(cardR.height());
                if (dw != g.bw || dh != g.bh) { d.setBounds(0, 0, dw, dh); g.bw = dw; g.bh = dh; }
                int al = Math.round(255 * Ui.outCubic(ap));
                if (al != g.alpha) { d.setAlpha(al); g.alpha = al; }
                int s3 = c.save();
                c.translate(cardR.centerX() - dw / 2f, cardR.centerY() - dh / 2f);
                d.draw(c);
                c.restoreToCount(s3);
                if (d instanceof android.graphics.drawable.Animatable && !((android.graphics.drawable.Animatable) d).isRunning()) ((android.graphics.drawable.Animatable) d).start();
            } else if (pic instanceof Bitmap) {
                Bitmap b = (Bitmap) pic;
                float s = Math.max(cardR.width() / b.getWidth(), cardR.height() / b.getHeight());
                float dw = b.getWidth() * s, dh = b.getHeight() * s;
                rf.set(cardR.centerX() - dw / 2f, cardR.centerY() - dh / 2f, cardR.centerX() + dw / 2f, cardR.centerY() + dh / 2f);
                bp.setAlpha(Math.round(255 * Ui.outCubic(ap)));
                c.drawBitmap(b, (Rect) null, rf, bp);
                bp.setAlpha(255);
            } else if (g.failed) {                                // превью не загрузилось: заготовка без блика
                p.setShader(null);
                p.setColor((th.key & 0x00FFFFFF) | 0x44000000);
                c.drawRoundRect(cardR, 10 * dp, 10 * dp, p);
            } else {
                gifShimmer(c, cardR, now);
                moving = true;
                if (!g.asked) { g.asked = true; l.onGifThumb(g); }
            }
            if (g.sending) { p.setShader(null); p.setColor(0x66000000); c.drawRect(cardR, p); gifShimmer(c, cardR, now); moving = true; }
            c.restoreToCount(s2);
        }
        c.restoreToCount(save);
        if (moving) postInvalidateOnAnimation();
    }

    /** Заготовка карточки: цвет клавиш и бегущий блик. */
    private void gifShimmer(Canvas c, RectF r, long now) {
        p.setShader(null);
        p.setColor((th.key & 0x00FFFFFF) | 0x66000000);
        c.drawRoundRect(r, 10 * dp, 10 * dp, p);
        float ph = ((now / 1_000_000L) % 1100) / 1100f, x = r.left - r.width() + ph * r.width() * 3;
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(x - r.width() * 0.5f, 0, x + r.width() * 0.5f, 0, new int[] { 0x00FFFFFF, 0x30FFFFFF, 0x00FFFFFF }, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 10 * dp, 10 * dp, p);
        p.setShader(null);
    }

    /** Нажатие в панели гифок: тема или гифка. */
    private void gifTap(float x, float y) {
        if (y < gifGridTop() - 2 * dp) {
            for (int i = 0; i < gifChips.size(); i++) {
                RectF r = gifChips.get(i);
                if (x + gifChipScroll >= r.left - 3 * dp && x + gifChipScroll <= r.right + 3 * dp) { l.onTool(TOOL_GIF_CAT + i); return; }
            }
            return;
        }
        float base = gifGridTop() - gifScroll;
        for (int i = 0; i < gifCards.size() && i < gifItems.size(); i++) {
            RectF r = gifCards.get(i);
            if (x >= r.left && x <= r.right && y >= r.top + base && y <= r.bottom + base) {
                gifPop = gifItems.get(i);
                gifPopT = System.nanoTime();
                invalidate();
                l.onTool(TOOL_GIF_PICK + i);
                return;
            }
        }
    }

    /**
     * Запомнить то, что видно сейчас: потом оно уйдёт, а новое придёт. Вид мог устареть (сменился Shift,
     * подпись пробела), тогда он сначала дорисовывается: раньше переход в этом случае просто пропускался.
     */
    private void beginTransition(int kind) {
        if ((preview && !demo && l == null) || switchFx == SW_NONE || getWidth() <= 0 || getHeight() <= 0 || layout == null) return;
        if (dirty || cache == null) rebuild(getWidth(), getHeight());
        if (!panelOpen()) {
            transFrom = cache;
            transOld = layout;
        } else {
            Bitmap b = Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888);
            Canvas cc = new Canvas(b);
            cc.drawBitmap(cache, 0, 0, null);
            drawPanel(cc);
            transFrom = b;
            transOld = null;
        }
        transKind = kind;
        transPartner = null;
        transBack = null;
        transKept = null;
        transSpace = spaceLabel;
        transAbc = abc;
        transT = System.nanoTime();
        fxs.clear();
        sparks.clear();
        invalidate();
    }

    private int seen;                          // какие панели открывали с прошлой строки памяти: 1 эмодзи, 2 гифки, 4 буфер
    String panelsSeen() {
        String r = ((seen & 1) != 0 ? " эмодзи" : "") + ((seen & 2) != 0 ? " гифки" : "") + ((seen & 4) != 0 ? " буфер" : "");
        seen = 0;
        return r.isEmpty() ? "нет" : r.trim();
    }

    private static long mb(Bitmap b) { return b == null ? 0 : (long) b.getWidth() * b.getHeight() * 4; }

    /** Сколько держат картинки вида, для строки памяти в журнале: виды клавиатуры, фон, капли, фото. */
    String memLine() {
        long st = 0;
        for (Bitmap b : states.values()) st += mb(b);
        long deco = 0;
        for (Bitmap[] d : dropCache.values()) for (Bitmap b : d) deco += mb(b);
        return "виды " + states.size() + " шт. " + (st >> 20) + " МБ, фон " + (mb(bgBmp) >> 20) + ", капли " + (deco >> 20)
                + ", фото " + (mb(photo) >> 20);
    }

    /**
     * Клавиатуру спрятали: готовые виды, кроме текущего, и снимки переходов отпускаются (11.12: нативная память
     * прыгала до 150 МБ, вся она картинки). Текущий вид остаётся, поэтому открытие не ждёт перерисовки.
     * hard: система просит память (onTrimMemory): отпускается всё, вид нарисуется заново при показе.
     */
    void trimCaches(boolean hard) {
        java.util.Iterator<Bitmap> it = states.values().iterator();
        while (it.hasNext()) { Bitmap b = it.next(); if (hard || b != cache) it.remove(); }
        transFrom = null; transOld = null; fadeFrom = null;
        shBmpA = shBmpB = null; shA = shB = null;
        if (hard) { dropCache.clear(); bgBmp = null; cache = null; dirty = true; }
    }

    private BitmapShader shaderOf(Bitmap b) {
        if (b == shBmpA) return shA;
        if (b == shBmpB) return shB;
        shBmpB = shBmpA; shB = shA;
        shBmpA = b; shA = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        return shA;
    }

    /** Одна клавиша из готовой картинки вида: со своим размером, прозрачностью и сдвигом. */
    private void keyImage(Canvas c, Bitmap src, Layout.Key k, float sc, float a, float tx, float ty) {
        if (a <= 0.01f) return;
        kp.setShader(shaderOf(src));
        kp.setAlpha(Math.round(255 * Math.min(1, a)));
        float rad = radius(k);
        int save = c.save();
        c.translate(tx, ty);
        c.scale(sc, sc, k.r.centerX(), k.r.centerY());
        rf.set(k.r.left - dp, k.r.top - dp, k.r.right + dp, k.r.bottom + 3 * dp);      // с краем тени
        c.drawRoundRect(rf, rad + dp, rad + dp, kp);
        c.restoreToCount(save);
        kp.setShader(null);
    }

    /** Клавиша на своём месте целиком, с тенью: кусок готовой картинки вида до середины щели между клавишами. */
    private void keyRest(Canvas c, Layout.Key k) {
        RectF r = k.r;
        float px = gapX * 0.95f, py = gapY * 0.95f;
        Rect src = new Rect((int) (r.left - px), (int) (r.top - py), (int) Math.ceil(r.right + px), (int) Math.ceil(r.bottom + py));
        rf.set(src.left, src.top, src.right, src.bottom);
        c.drawBitmap(cache, src, rf, null);
    }

    // ── смена раскладки ──
    // Меняется раскладка, то есть буквы и знаки, одним блоком. Служебные клавиши (Shift, стереть, нижний ряд) стоят,
    // а если у другой раскладки ряд другой ширины, переезжают; где у них сменилась надпись (язык на пробеле,
    // ?123 и АБВ), надпись плавно перетекает. Без мигания: новые клавиши лежат снизу непрозрачными, старые поверх
    // и гаснут (смесь ровно старое*(1-e) + новое*e, без провала в пустоту посередине).
    static final int SW_NONE = 0, SW_FADE = 1, SW_SLIDE = 2, SW_SPRING = 3;
    private int switchFx = SW_SLIDE;
    private boolean demo;                         // образец в настройках показывает смену раскладки

    void setSwitchFx(int m) { switchFx = m; }

    private java.util.HashMap<Layout.Key, Layout.Key> transPartner;     // новая -> прошлая (служебные и одинаковые)
    private java.util.HashMap<Layout.Key, Layout.Key> transBack;        // прошлая -> новая
    private java.util.HashSet<Layout.Key> transKept;                    // прошлые, у которых есть пара
    private String transSpace, transAbc;

    private static String sig(Layout lay, Layout.Key k, String space, String abcLab) {
        switch (k.type) {
            case Layout.Key.CHAR: return "c" + k.text + "|" + k.hint + "|" + k.fnStyle + "|" + k.emojiOnHold;
            case Layout.Key.SPACE: return "s" + (k.label != null ? k.label : lay.id.startsWith("sym") ? space : "");
            case Layout.Key.ABC: return "a" + abcLab;
            default: return "t" + k.type + "|" + k.label;
        }
    }

    /** Блок раскладки: буквы и знаки (не служебные клавиши нижнего ряда). */
    private static boolean block(Layout.Key k) { return k.type == Layout.Key.CHAR && !k.fnStyle; }

    /** Роль служебной клавиши: пара ищется по ней (пробел остаётся пробелом, даже если на нём другой язык). */
    private static String role(Layout.Key k) { return k.type == Layout.Key.CHAR ? "c" + k.text : "t" + k.type; }

    private static boolean sameRect(RectF a, RectF b) {
        return Math.abs(a.left - b.left) < 0.5f && Math.abs(a.top - b.top) < 0.5f && Math.abs(a.right - b.right) < 0.5f && Math.abs(a.bottom - b.bottom) < 0.5f;
    }

    private void planTransition() {
        transPartner = new java.util.HashMap<Layout.Key, Layout.Key>();
        transBack = new java.util.HashMap<Layout.Key, Layout.Key>();
        transKept = new java.util.HashSet<Layout.Key>();
        java.util.HashMap<String, List<Layout.Key>> old = new java.util.HashMap<String, List<Layout.Key>>();
        for (List<Layout.Key> row : transOld.rows) for (Layout.Key k : row) {
            // буквы пары не ищут: они меняются всем блоком, даже если такая же буква стоит на том же месте
            String key = k.isLetter() ? null : block(k) ? "b" + sig(transOld, k, transSpace, transAbc) : role(k);
            if (key == null) continue;
            List<Layout.Key> l2 = old.get(key);
            if (l2 == null) { l2 = new ArrayList<Layout.Key>(); old.put(key, l2); }
            l2.add(k);
        }
        for (List<Layout.Key> row : layout.rows) for (Layout.Key k : row) {
            if (k.isLetter()) continue;
            List<Layout.Key> cands = old.get(block(k) ? "b" + sig(layout, k, spaceLabel, abc) : role(k));
            if (cands == null) continue;
            Layout.Key best = null;
            float bd = Float.MAX_VALUE;
            for (Layout.Key o : cands) {
                if (transKept.contains(o) || (block(k) && !sameRect(o.r, k.r))) continue;   // цифры и знаки стоят, только если там же
                float d = Math.abs(o.r.centerX() - k.r.centerX()) + Math.abs(o.r.centerY() - k.r.centerY());
                if (d < bd) { bd = d; best = o; }
            }
            if (best != null && bd < unitPx * 2.5f) { transPartner.put(k, best); transBack.put(best, k); transKept.add(best); }
        }
    }


    /** Сдвиг или масштаб блока раскладки: входящий (in) или уходящий, e от 0 до 1. */
    private void blockXform(Canvas c, boolean in, float e) {
        // сдвиг небольшой: прошлый и новый блок почти совпадают, и смена читается как перетекание с направлением
        float d = 12 * dp;
        boolean side = transKind == TR_LANG;
        if (switchFx == SW_SLIDE) {
            if (side) c.translate(in ? transDir * d * (1 - e) : -transDir * d * 0.5f * e, 0);
            else c.translate(0, in ? d * 0.8f * (1 - e) : -d * 0.4f * e);
        } else if (switchFx == SW_SPRING) {
            float sc = in ? 0.94f + 0.06f * Ui.outBack(e, 1.5f) : 1 + 0.035f * e;
            c.scale(sc, sc, getWidth() / 2f, top + (getHeight() - top) / 2f);
        } else if (switchFx == SW_FADE && in) {
            float sc = 0.97f + 0.03f * e;                   // новые буквы чуть подплывают, без отскока
            c.scale(sc, sc, getWidth() / 2f, top + (getHeight() - top) / 2f);
        }
    }

    /** Служебная клавиша, которая переезжает: картинка src на месте между прошлым и новым. */
    private void glide(Canvas c, Bitmap src, Layout.Key img, RectF from, RectF to, float e, float a) {
        float l0 = from.left + (to.left - from.left) * e, t0 = from.top + (to.top - from.top) * e;
        float w0 = from.width() + (to.width() - from.width()) * e, h0 = from.height() + (to.height() - from.height()) * e;
        int save = c.save();
        c.translate(l0, t0);
        c.scale(w0 / img.r.width(), h0 / img.r.height());
        c.translate(-img.r.left, -img.r.top);
        keyImage(c, src, img, 1, a, 0, 0);
        c.restoreToCount(save);
    }

    /** Смена раскладки: снизу новая (буквы блоком проявляются), сверху прошлая гаснет. */
    private void drawSwitch(Canvas c, float ms) {
        // быстрый старт: глазу сразу есть за что зацепиться, новая раскладка читается к трети перехода
        float t = ms / TR_MS, e = Ui.outCubic(t), g = e, inA = Math.min(1, e * 2.5f), outA = Math.max(0, 1 - e * 1.5f);
        if (switchFx == SW_FADE) {
            // переход через затухание: прошлые буквы гаснут за первые 40%, новые проявляются следом и чуть
            // подплывают. Одновременно видны почти не бывают: у ru и en разные сетки, и смесь двух сеток
            // (как было в первой версии 1.3) выглядела двоением
            t = Math.min(1, ms / FADE_MS);
            float to = Math.min(1, t / 0.45f), ti = Math.max(0, (t - 0.2f) / 0.8f);
            outA = 1 - to * to * (3 - 2 * to);
            inA = Ui.outCubic(ti);
            e = inA;
            g = t * t * (3 - 2 * t);
        }
        // снизу: новая раскладка
        int save = c.save();
        blockXform(c, true, e);
        for (List<Layout.Key> row : layout.rows) for (Layout.Key k : row) {
            if (!block(k) || transPartner.containsKey(k)) continue;
            keyImage(c, cache, k, 1, inA, 0, 0);
        }
        c.restoreToCount(save);
        for (List<Layout.Key> row : layout.rows) for (Layout.Key k : row) {
            if (block(k) && !transPartner.containsKey(k)) continue;
            Layout.Key o = transPartner.get(k);
            if (o == null) keyImage(c, cache, k, 1, inA, 0, 0);                       // новая служебная проявляется на месте
            else if (sameRect(o.r, k.r) || g >= 1) keyRest(c, k);                     // стоит
            else glide(c, cache, k, o.r, k.r, g, 1);                                  // переезжает
        }
        // сверху: прошлая раскладка гаснет
        if (outA <= 0) return;
        save = c.save();
        blockXform(c, false, e);
        for (List<Layout.Key> row : transOld.rows) for (Layout.Key k : row) {
            if (!block(k) || transKept.contains(k)) continue;
            keyImage(c, transFrom, k, 1, outA, 0, 0);
        }
        c.restoreToCount(save);
        for (List<Layout.Key> row : transOld.rows) for (Layout.Key o : row) {
            if (block(o) && !transKept.contains(o)) continue;
            Layout.Key n = transBack.get(o);
            if (n == null) { keyImage(c, transFrom, o, 1, outA, 0, 0); continue; }      // ушедшая служебная гаснет
            if (sig(transOld, o, transSpace, transAbc).equals(sig(layout, n, spaceLabel, abc))) continue;   // та же: рисовать нечего
            if (sameRect(o.r, n.r)) keyImage(c, transFrom, o, 1, outA, 0, 0);         // надпись перетекает (язык на пробеле)
            else glide(c, transFrom, o, o.r, n.r, g, outA);
        }
    }

    /** Клавиши уходят под панель: тают всем блоком. */
    private void keysLeave(Canvas c, float ms) {
        float e = Ui.outCubic(ms / 150f), a = 1 - e;
        if (a <= 0) return;
        int save = c.save();
        transKind = TR_SWAP;
        blockXform(c, false, e);
        for (List<Layout.Key> row : transOld.rows) for (Layout.Key k : row) keyImage(c, transFrom, k, 1, a, 0, 0);
        c.restoreToCount(save);
    }

    /** Панель ушла: клавиши проявляются всем блоком, без волны по одной. */
    private void keysAppear(Canvas c, float ms) {
        float e = Ui.outCubic(ms / TR_MS), a = Math.min(1, e * 2);
        int save = c.save();
        transKind = TR_SWAP;
        blockXform(c, true, e);
        for (List<Layout.Key> row : layout.rows) for (Layout.Key k : row) keyImage(c, cache, k, 1, a, 0, 0);
        c.restoreToCount(save);
    }

    /** Ушедшая панель (снимок) опускается и тает поверх нового вида. */
    private void panelOut(Canvas c, float ms) {
        float k = ms / 170f;
        if (k >= 1) return;
        float e = Ui.outCubic(k);
        int save = c.save();
        rf.set(0, top, getWidth(), getHeight());
        c.clipRect(rf);
        c.translate(0, e * 26 * dp);
        bp.setAlpha(Math.round(255 * (1 - e)));
        c.drawBitmap(transFrom, 0, 0, bp);
        bp.setAlpha(255);
        c.restoreToCount(save);
    }

    private void drawPanel(Canvas c) {
        if (emoji) drawEmoji(c);
        else if (picker != null) drawPicker(c);
        else if (clipMode) drawClips(c);
        else if (gifMode) drawGifs(c);
    }

    private void drawScene(Canvas c) {
        float ms = transFrom == null ? -1 : (System.nanoTime() - transT) / 1e6f;
        if (ms >= transMs()) { transFrom = null; transOld = null; ms = -1; }
        boolean panel = panelOpen(), keysIn = ms >= 0 && !panel && bgBmp != null;
        c.drawBitmap(keysIn ? bgBmp : cache, 0, 0, null);
        if (fadeFrom != null) {                                   // образец: прошлый вид растворяется
            float a = 1 - (System.nanoTime() - fadeT) / 1e6f / 260f;
            if (a <= 0) fadeFrom = null;
            else { bp.setAlpha(Math.round(255 * Ui.outCubic(a))); c.drawBitmap(fadeFrom, 0, 0, bp); bp.setAlpha(255); postInvalidateOnAnimation(); }
        }
        if (ms >= 0) {
            if (keysIn && transOld != null) { if (transPartner == null) planTransition(); drawSwitch(c, ms); }
            else if (keysIn) keysAppear(c, ms);                                    // панель ушла, клавиши вернулись
            else if (transOld != null) keysLeave(c, ms);                           // клавиши уходят под панель
            postInvalidateOnAnimation();
        }
        if (strip) drawStrip(c);
        if (panel) {
            drawPanel(c);
            if (ms >= 0 && transOld == null) panelOut(c, ms);
            return;
        }
        long now = System.nanoTime();
        for (int i = fades.size() - 1; i >= 0; i--) {
            Object[] f = fades.get(i);
            float a = 1 - (now - (Long) f[1]) / 1e6f / 160f;
            if (a <= 0) { fades.remove(i); continue; }
            if (!springing((Layout.Key) f[0])) overlay(c, (Layout.Key) f[0], a);
        }
        for (Press pr : presses.values()) {
            if (pr.key == null || pr.strip || pr.bar || pr.emojiGrid || springing(pr.key)) continue;
            overlay(c, pr.key, 1f);
        }
        if (ms < 0 && drawFx(c)) postInvalidateOnAnimation();
        for (Press pr : presses.values()) {
            if (pr.key == null || pr.strip || pr.bar || pr.emojiGrid) continue;
            if (pr.key.type == Layout.Key.DEL && pr.cursor && pr.words > 0) { drawWordsBubble(c, pr); continue; }
            if (pr.items != null) drawPopup(c, pr);
            else if (popups && pr.key.type == Layout.Key.CHAR && !pr.cursor) drawPreview(c, pr);
        }
        if (ms >= 0 && transOld == null) panelOut(c, ms);
        if (!fades.isEmpty()) postInvalidateOnAnimation();
    }

    private void rebuild(int w, int h) {
        // Образец в настройках: каждая смена рисуется на новой картинке, прошлая гаснет поверх. Ту же
        // картинку перерисовывать нельзя: её мог ещё выводить поток отрисовки, и выходил то старый
        // вид, то пустота. recycle() не зовём нигде по той же причине, старые картинки забирает сборщик.
        boolean same = cache != null && cache.getWidth() == w && cache.getHeight() == h;
        boolean panel = panelOpen();
        String key = (panel ? "panel" : layout.uid + "|" + shift + "|" + enter) + "|" + w + "x" + h;
        place();
        if (!preview) {
            Bitmap ready = states.get(key);
            if (ready != null) {
                cache = ready;
                dirty = false;
                int nc = photo != null ? photoBottom(w, h) : th.bgBottom;
                if (nc != navColor) { navColor = nc; if (onNav != null) post(onNav); }
                return;
            }
        }
        // перетекает только смена настроек (тема, размер), а не нажатия: иначе при "Нет" смена языка в образце
        // всё равно плавно растворялась, а при "Плавно" это растворение накладывалось на переход и мигало
        boolean soft = System.nanoTime() - softAt < 400_000_000L;      // настройка, а не нажатие (её смена не перерисовала вид: не в счёт)
        if (preview && same && transFrom == null && soft) { fadeFrom = cache; fadeT = System.nanoTime(); }
        softAt = 0;
        cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        if (!preview) {
            states.put(key, cache);
            java.util.Iterator<String> it = states.keySet().iterator();
            while (states.size() > Math.max(2, Math.min(6, (int) ((20L << 20) / Math.max(1L, mb(cache))))) && it.hasNext()) { it.next(); it.remove(); }   // не больше ~20 МБ
        }
        Canvas cc = new Canvas(cache);
        if (bgBmp == null || bgBmp.getWidth() != w || bgBmp.getHeight() != h) {
            bgBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);     // фон отдельно: его преломляют капли, им стирает пружина
            drawBackground(new Canvas(bgBmp), w, h);
        }
        cc.drawBitmap(bgBmp, 0, 0, null);
        if (!panelOpen()) for (List<Layout.Key> row : layout.rows) for (Layout.Key k : row) drawKey(cc, k, false);
        dirty = false;
        int nc = photo != null ? photoBottom(w, h) : th.bgBottom;
        if (nc != navColor) { navColor = nc; if (onNav != null) post(onNav); }
    }

    /** Фото заполняет клавиатуру целиком (лишнее по краям обрезается), сверху затемнение. */
    private void drawPhoto(Canvas c, int w, int h) {
        float s = Math.max(w / (float) photo.getWidth(), h / (float) photo.getHeight());
        float dw = photo.getWidth() * s, dh = photo.getHeight() * s;
        rf.set((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f);
        c.drawBitmap(photo, (Rect) null, rf, bp);
        if (photoDim > 0) c.drawColor(photoDim << 24);
    }

    /** Цвет нижнего края фото с затемнением: им красится полоса навигации под клавиатурой. */
    private int photoBottom(int w, int h) {
        float s = Math.max(w / (float) photo.getWidth(), h / (float) photo.getHeight());
        int y = Math.min(photo.getHeight() - 1, Math.max(0, (int) (photo.getHeight() / 2f + h / s / 2f) - 1));
        long r = 0, g = 0, b = 0;
        int n = 12;
        for (int i = 0; i < n; i++) {
            int c = photo.getPixel((int) ((i + 0.5f) * photo.getWidth() / n), y);
            r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255;
        }
        float k = 1f - photoDim / 255f;
        return 0xFF000000 | ((int) (r / n * k) << 16) | ((int) (g / n * k) << 8) | (int) (b / n * k);
    }

    /** Заливка градиентом: кисть сначала непрозрачная, иначе её прошлая прозрачность гасит заливку. */
    private void fill(Shader s) { p.setColor(0xFF000000); p.setShader(s); }

    private void drawBackground(Canvas c, int w, int h) {
        p.setStyle(Paint.Style.FILL);
        if (photo != null) { drawPhoto(c, w, h); return; }
        fill(new LinearGradient(0, 0, 0, h, th.bgTop, th.bgBottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        if (th.bubbles) {
            // солнце в углу и мыльные пузыри: узнаваемое Аэро
            fill(new RadialGradient(w * 0.08f, 0, h * 0.9f, 0x80FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            float[][] b = { { 0.07f, 0.30f, 0.16f }, { 0.27f, 0.82f, 0.10f }, { 0.52f, 0.20f, 0.08f },
                            { 0.74f, 0.66f, 0.19f }, { 0.94f, 0.22f, 0.07f }, { 0.43f, 0.97f, 0.13f }, { 0.62f, 0.45f, 0.05f } };
            for (float[] q : b) bubble(c, q[0] * w, q[1] * h, q[2] * h);
            p.setShader(null);
        }
    }

    private void bubble(Canvas c, float x, float y, float r) {
        p.setStyle(Paint.Style.FILL);
        fill(new RadialGradient(x - r * 0.35f, y - r * 0.35f, r * 1.3f, 0x38FFFFFF, 0x08FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp);
        p.setColor(0x66FFFFFF);
        c.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xA6FFFFFF);
        rf.set(x - r * 0.62f, y - r * 0.7f, x - r * 0.1f, y - r * 0.38f);
        c.drawOval(rf, p);
    }

    private float radius(Layout.Key k) {
        if (k.type == Layout.Key.ENTER && th.pillAct) return k.r.height() / 2f;
        float r = round == 0 ? 2.5f * dp : round == 2 ? Math.min(k.r.width(), k.r.height()) * 0.46f : th.radius * dp;
        return Math.min(r, k.r.height() / 2f);
    }

    private void drawKey(Canvas c, Layout.Key k, boolean down) {
        RectF r = k.r;
        float rad = radius(k);
        int top, bottom, text;
        if (k.type == Layout.Key.ENTER) { top = th.act; bottom = th.actBottom; text = th.actText; }
        else if ((k.type == Layout.Key.CHAR && !k.fnStyle) || k.type == Layout.Key.SPACE) { top = th.key; bottom = th.keyBottom; text = th.text; }
        else { top = th.fn; bottom = th.fnBottom; text = th.fnText; }
        if (k.type == Layout.Key.SHIFT && shift > 0) {
            // включённый Shift виден по значку цвета Enter, клавиша не вспыхивает целиком на каждом предложении
            text = th.act;
            if (shift == 2) { top = Ui.mix(top, th.act, 0.22f); bottom = Ui.mix(bottom, th.actBottom, 0.22f); }
        }

        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        if (th.liquid && bgBmp != null) {
            boolean act = k.type == Layout.Key.ENTER, fn = !act && (top == th.fn || k.fnStyle);
            liquidKey(c, r, rad, act ? th.tintAct : fn ? th.tintFn : th.tintKey, act ? th.tintActB : fn ? th.tintFnB : th.tintKeyB,
                    act ? th.edgeAct : fn ? th.edgeFn : th.edgeKey);
            drawLabel(c, k, text);
            return;
        }
        if (th.glass) {
            int glow = k.type == Layout.Key.ENTER ? th.glowAct : top == th.fn || k.fnStyle ? th.glowFn : th.glowKey;
            glassKey(c, r, rad, top, bottom, glow);
            if (down) { p.setColor(th.pressed); c.drawRoundRect(r, rad, rad, p); }
            drawLabel(c, k, text);
            return;
        }
        if (th.shadow != 0) {
            p.setColor(th.shadow);
            rf.set(r.left, r.top + 1.6f * dp, r.right, r.bottom + 1.6f * dp);
            c.drawRoundRect(rf, rad, rad, p);
        }
        boolean across = th.actHorizontal && top == th.act;
        fill(across ? new LinearGradient(r.left, 0, r.right, 0, top, bottom, Shader.TileMode.CLAMP)
                    : new LinearGradient(0, r.top, 0, r.bottom, top, bottom, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, p);
        p.setShader(null);
        if (th.gloss) gloss(c, r, rad);
        if (down) { p.setColor(th.pressed); c.drawRoundRect(r, rad, rad, p); }
        if (th.bevel != 0) {                       // светлая кромка сверху изнутри: клавиша объёмнее
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp);
            fill(new LinearGradient(0, r.top, 0, r.top + r.height() * 0.45f, th.bevel, th.bevel & 0x00FFFFFF, Shader.TileMode.CLAMP));
            p.setStyle(Paint.Style.STROKE);
            rf.set(r.left + dp * 0.5f, r.top + dp * 0.5f, r.right - dp * 0.5f, r.bottom - dp * 0.5f);
            c.drawRoundRect(rf, rad, rad, p);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
        }
        if (th.border != 0) {
            p.setStyle(Paint.Style.STROKE);
            if (th.neon) {                         // неон: рамка светится мягким ореолом (клавиши рисуются в картинку, размытие там можно)
                p.setStrokeWidth(1.6f * dp);
                p.setColor((th.border & 0x00FFFFFF) | 0xB0000000);
                p.setMaskFilter(new BlurMaskFilter(3 * dp, BlurMaskFilter.Blur.NORMAL));
                c.drawRoundRect(r, rad, rad, p);
                p.setMaskFilter(null);
            }
            p.setStrokeWidth(dp);
            p.setColor(th.border);
            rf.set(r.left + dp * 0.5f, r.top + dp * 0.5f, r.right - dp * 0.5f, r.bottom - dp * 0.5f);
            c.drawRoundRect(rf, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
        }
        drawLabel(c, k, text);
    }

    private static final int LENS_N = 16;
    private final float[] mesh = new float[(LENS_N + 1) * (LENS_N + 1) * 2];
    // Линза толстого стекла: середина почти как есть (чуть крупнее), у края фон сильно изгибается: там видно то,
    // что лежит дальше от клавиши. Форма меряется нормой степени 4, она близка к скруглённому прямоугольнику.
    private static final float LENS_MID = 0.92f, LENS_FLAT = 0.45f, LENS_EDGE = 1.6f;

    /**
     * Жидкое стекло: фон за клавишей преломляется (у края сильнее всего), по верху лёгкая выпуклость, по кромке
     * блики (ярко слева сверху, слабее справа снизу), в левом верхнем углу мокрый блик, у нижнего края собранный
     * свет, толстый край темнее, мягкая тень. Рисуется в картинку вида один раз. Подобрано в Pillow (`glass/liquid.py`).
     */
    private void liquidKey(Canvas c, RectF r, float rad, int tintTop, int tintBottom, int edge) {
        float w = r.width(), h = r.height(), cx = r.centerX(), cy = r.centerY();
        int m = Math.round(8 * dp);
        Bitmap[] deco = dropDeco(Math.round(w), Math.round(h), rad, tintTop, tintBottom, edge);
        c.drawBitmap(deco[0], r.left - m, r.top - m, null);                // тень
        int save = c.save();
        path.reset();
        path.addRoundRect(r, rad, rad, Path.Direction.CW);
        c.clipPath(path);
        // фон под клавишей сквозь линзу: кусок фона больше клавиши, его точки ложатся туда, где их покажет стекло
        int px0 = Math.max(0, (int) (cx - w / 2f * LENS_EDGE)), py0 = Math.max(0, (int) (cy - h / 2f * LENS_EDGE));
        int px1 = Math.min(bgBmp.getWidth(), (int) Math.ceil(cx + w / 2f * LENS_EDGE)), py1 = Math.min(bgBmp.getHeight(), (int) Math.ceil(cy + h / 2f * LENS_EDGE));
        if (px1 - px0 > 2 && py1 - py0 > 2) {
            Bitmap patch = Bitmap.createBitmap(bgBmp, px0, py0, px1 - px0, py1 - py0);
            int k = 0;
            for (int j = 0; j <= LENS_N; j++) {
                for (int i = 0; i <= LENS_N; i++) {
                    float sx = px0 + (px1 - px0) * i / (float) LENS_N, sy = py0 + (py1 - py0) * j / (float) LENS_N;
                    float nu = (sx - cx) / (w / 2f), nv = (sy - cy) / (h / 2f);
                    float rs = lensNorm(nu, nv), f = rs < 1e-4f ? 1 / LENS_MID : lensInverse(rs) / rs;
                    mesh[k++] = cx + nu * f * w / 2f;
                    mesh[k++] = cy + nv * f * h / 2f;
                }
            }
            c.drawBitmapMesh(patch, LENS_N, LENS_N, mesh, 0, null, 0, bp);
        }
        c.restoreToCount(save);
        c.drawBitmap(deco[1], r.left - m, r.top - m, null);                // вода, кромка, блики
    }

    private static float lensNorm(float u, float v) { float a = u * u, b = v * v; return (float) Math.sqrt(Math.sqrt(a * a + b * b)); }

    /** Во сколько раз дальше от середины лежит видимая точка фона, если на клавише она на расстоянии q. */
    private static float lensGain(float q) {
        if (q <= LENS_FLAT) return LENS_MID;
        float t = Math.min(1, (q - LENS_FLAT) / (1 - LENS_FLAT));
        t = t * t * (3 - 2 * t);
        return LENS_MID + (LENS_EDGE - LENS_MID) * t;
    }

    /** Обратное к линзе: точка фона на расстоянии rs видна на клавише на расстоянии q, где q * gain(q) = rs. */
    private static float lensInverse(float rs) {
        if (rs >= LENS_EDGE) return rs / LENS_EDGE;
        float lo = 0, hi = 1;
        for (int i = 0; i < 22; i++) { float mid = (lo + hi) / 2; if (mid * lensGain(mid) < rs) lo = mid; else hi = mid; }
        return (lo + hi) / 2;
    }

    private final java.util.HashMap<String, Bitmap[]> dropCache = new java.util.HashMap<String, Bitmap[]>();

    /**
     * Всё, кроме преломлённого фона, у клавиш одного размера и вида одинаково, поэтому рисуется один раз:
     * размытия в программной отрисовке недёшевы, а клавиш на раскладке сорок. [0] тень, [1] всё поверх фона.
     */
    private Bitmap[] dropDeco(int w, int h, float rad, int tintTop, int tintBottom, int edge) {
        String key = w + "x" + h + "|" + rad + "|" + tintTop + "|" + tintBottom + "|" + edge;
        Bitmap[] d = dropCache.get(key);
        if (d != null) return d;
        int m = Math.round(8 * dp);
        Bitmap under = Bitmap.createBitmap(w + 2 * m, h + 2 * m, Bitmap.Config.ARGB_8888);
        Bitmap over = Bitmap.createBitmap(w + 2 * m, h + 2 * m, Bitmap.Config.ARGB_8888);
        Paint q = new Paint(1);
        RectF r = new RectF(m, m, m + w, m + h), o = new RectF();
        // тень: мягкая и прозрачная
        Canvas cu = new Canvas(under);
        q.setColor(0x340D3C6E);
        q.setMaskFilter(new BlurMaskFilter(3 * dp, BlurMaskFilter.Blur.NORMAL));
        o.set(r.left + 1.5f * dp, r.top + 2.5f * dp, r.right - 1.5f * dp, r.bottom + 2 * dp);
        cu.drawRoundRect(o, rad, rad, q);
        Canvas co = new Canvas(over);
        Path clip = new Path();
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        int save = co.save();
        co.clipPath(clip);
        q.setMaskFilter(null);
        // вода: оттенок сверху гуще
        q.setColor(0xFF000000);
        q.setShader(new LinearGradient(0, r.top, 0, r.bottom, tintTop, tintBottom, Shader.TileMode.CLAMP));
        co.drawRect(r, q);
        q.setShader(null);
        // толстый край темнее (внутреннее отражение)
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(2.6f * dp);
        q.setColor(0x55000000 | edge);
        q.setMaskFilter(new BlurMaskFilter(2.2f * dp, BlurMaskFilter.Blur.NORMAL));
        co.drawRoundRect(r, rad, rad, q);
        q.setStyle(Paint.Style.FILL);
        // свет снизу: тонкий полумесяц у нижнего края
        q.setColor(0x80FFFFFF);
        q.setMaskFilter(new BlurMaskFilter(2.6f * dp, BlurMaskFilter.Blur.NORMAL));
        o.set(r.left + w * 0.14f, r.top + h * 0.80f, r.left + w * 0.86f, r.top + h * 1.12f);
        co.drawOval(o, q);
        q.setMaskFilter(null);
        // выпуклость: лёгкий свет по верху, гаснет к трети высоты
        q.setColor(0xFF000000);
        q.setShader(new LinearGradient(0, r.top, 0, r.top + h * 0.42f, 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        co.drawRect(r.left, r.top, r.right, r.top + h * 0.42f, q);
        q.setShader(null);
        // блики по кромке: ярко слева сверху, слабее справа снизу
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(1.25f * dp);
        q.setMaskFilter(new BlurMaskFilter(0.4f * dp, BlurMaskFilter.Blur.NORMAL));
        o.set(r.left + dp, r.top + dp, r.right - dp, r.bottom - dp);
        float big = Math.max(w, h);
        q.setColor(0xFF000000);
        q.setShader(new RadialGradient(r.left + w * 0.12f, r.top + h * 0.06f, big * 1.05f, new int[] { 0xFFFFFFFF, 0x55FFFFFF, 0x00FFFFFF }, new float[] { 0, 0.5f, 1 }, Shader.TileMode.CLAMP));
        co.drawRoundRect(o, rad - dp, rad - dp, q);
        q.setShader(new RadialGradient(r.left + w * 0.92f, r.top + h * 0.96f, big * 0.85f, new int[] { 0xB0FFFFFF, 0x3CFFFFFF, 0x00FFFFFF }, new float[] { 0, 0.5f, 1 }, Shader.TileMode.CLAMP));
        co.drawRoundRect(o, rad - dp, rad - dp, q);
        q.setShader(null);
        // мокрый блик: короткая дуга по скруглению левого верхнего угла
        float ins = 2 * dp, dia = 2 * Math.max(dp, rad - ins) * 1.25f;
        q.setStrokeWidth(2.1f * dp);
        q.setStrokeCap(Paint.Cap.ROUND);
        q.setColor(0xFFFFFFFF);
        q.setMaskFilter(new BlurMaskFilter(0.7f * dp, BlurMaskFilter.Blur.NORMAL));
        o.set(r.left + ins, r.top + ins, r.left + ins + dia, r.top + ins + dia);
        co.drawArc(o, 192, 70, false, q);
        q.setStrokeCap(Paint.Cap.BUTT);
        co.restoreToCount(save);
        // тонкая кромка снаружи: стекло не теряется на светлом фоне
        q.setMaskFilter(null);
        q.setStrokeWidth(0.8f * dp);
        q.setColor(0x50000000 | edge);
        co.drawRoundRect(r, rad, rad, q);
        d = new Bitmap[] { under, over };
        dropCache.put(key, d);
        return d;
    }

    /**
     * Стекло (Аэро): полупрозрачное тело, сквозь которое видно небо и пузыри; снизу свет сквозь стекло;
     * на верхней половине блик с чёткой линией горизонта; светлая кромка изнутри, тонкая тёмная снаружи,
     * мягкая тень в два слоя. Вид выверен отрисовкой в Pillow.
     */
    private void glassKey(Canvas c, RectF r, float rad, int top, int bottom, int glow) {
        p.setColor(th.shadow);
        rf.set(r.left, r.top + 2.2f * dp, r.right, r.bottom + 2.2f * dp);
        c.drawRoundRect(rf, rad, rad, p);
        rf.set(r.left, r.top + dp, r.right, r.bottom + dp);
        c.drawRoundRect(rf, rad, rad, p);
        int save = c.save();
        path.reset();
        path.addRoundRect(r, rad, rad, Path.Direction.CW);
        c.clipPath(path);
        fill(new LinearGradient(0, r.top, 0, r.bottom, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(r, p);
        fill(new RadialGradient(r.centerX(), r.bottom + r.height() * 0.05f, r.width() * 0.55f, glow, glow & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(r, p);
        float in = 1.2f * dp;
        rf.set(r.left + in, r.top + in, r.right - in, r.top + r.height() * 0.47f);
        fill(new LinearGradient(0, rf.top, 0, rf.bottom, 0xF2FFFFFF, 0x33FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(rf, rad * 0.85f, rad * 0.85f, p);
        p.setShader(null);
        c.restoreToCount(save);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp);
        p.setColor(th.border);
        rf.set(r.left + dp * 0.5f, r.top + dp * 0.5f, r.right - dp * 0.5f, r.bottom - dp * 0.5f);
        c.drawRoundRect(rf, rad, rad, p);
        fill(new LinearGradient(0, r.top, 0, r.bottom, 0xFFFFFFFF, 0x55FFFFFF, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.STROKE);
        rf.set(r.left + in + dp * 0.5f, r.top + in + dp * 0.5f, r.right - in - dp * 0.5f, r.bottom - in - dp * 0.5f);
        c.drawRoundRect(rf, rad - in, rad - in, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
    }

    /** Стеклянный блик: светлая верхняя половина и мягкое свечение снизу. */
    private void gloss(Canvas c, RectF r, float rad) {
        int save = c.save();
        path.reset();
        path.addRoundRect(r, rad, rad, Path.Direction.CW);
        c.clipPath(path);
        rf.set(r.left + dp, r.top + dp, r.right - dp, r.top + r.height() * 0.52f);
        fill(new LinearGradient(0, rf.top, 0, rf.bottom, 0xCCFFFFFF, 0x1AFFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(rf, rad * 0.8f, rad * 0.8f, p);
        fill(new RadialGradient(r.centerX(), r.bottom + r.height() * 0.1f, r.width() * 0.55f, 0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(r, p);
        p.setShader(null);
        c.restoreToCount(save);
    }

    private void textPaint(int color, float size, Typeface tf) {
        tp.setColor(color);
        tp.setTextSize(size);
        tp.setTypeface(tf);
        tp.setTextAlign(Paint.Align.CENTER);
        if (th.textGlow != 0 && color == th.text) tp.setShadowLayer(1.4f * dp, 0, 0.9f * dp, th.textGlow);
        else tp.clearShadowLayer();
    }

    private void center(Canvas c, String s, float cx, float cy) {
        c.drawText(s, cx, cy - (tp.ascent() + tp.descent()) / 2f, tp);
    }

    private void drawLabel(Canvas c, Layout.Key k, int color) {
        RectF r = k.r;
        float cx = r.centerX(), cy = r.centerY();
        float h = (r.height() + 2 * gapY) * 0.867f;               // размер знаков: от высоты ряда
        if (land) h = Math.min(uiH(), (r.height() + 2 * gapY) * 1.3f) * 0.867f;   // лёжа ряд сплющен, знаки почти как стоя
        switch (k.type) {
            case Layout.Key.CHAR: {
                String s = shift > 0 && k.isLetter() ? k.text.toUpperCase() : k.text;
                textPaint(color, h * (k.isLetter() ? 0.5f : 0.46f) * textScale, regular);
                // со знаком в углу буква чуть ниже, а знак мельче и ближе к углу: иначе они наезжали (S и #)
                float dy = (k.hint != null || k.emojiOnHold) && hints ? r.height() * 0.03f : 0;
                if (k.isLetter() && s.equals(s.toLowerCase())) {
                    // строчная по середине клавиши по высоте самих строчных (как у Gboard), а не по высоте заглавных:
                    // иначе она сидела заметно ниже середины
                    c.drawText(s, cx, cy + dy + tp.getTextSize() * 0.265f, tp);
                } else center(c, s, cx, cy + dy);
                // знак в углу держится внутри скругления: у круглых клавиш он иначе вылезал за край
                float hs = h * 0.2f * textScale, rad = radius(k);
                float hx = r.right - Math.max(r.width() * 0.17f, 0.36f * rad + 0.34f * hs), hy = r.top + Math.max(r.height() * 0.19f, 0.36f * rad + 0.42f * hs);
                if (hints && k.hint != null) {
                    textPaint(th.hint, hs, regular);
                    center(c, k.hint, hx, hy);
                }
                if (k.emojiOnHold && hints) icon(c, ICON_SMILE, hx - r.width() * 0.02f, hy, h * 0.2f, th.hint);
                break;
            }
            case Layout.Key.SPACE: {
                String lab = k.label != null ? k.label : layout.id.startsWith("sym") ? spaceLabel : "";   // в цифрах без подписи
                if (lab.length() > 0) { textPaint(th.hint, h * 0.27f, regular); center(c, lab, cx, cy); }
                break;
            }
            case Layout.Key.SHIFT: icon(c, shift == 2 ? ICON_CAPS : shift == 1 ? ICON_SHIFT_ON : ICON_SHIFT, cx, cy, h * 0.42f, color); break;
            case Layout.Key.DEL: icon(c, ICON_DEL, cx, cy, h * 0.42f, color); break;
            case Layout.Key.LANG: icon(c, ICON_GLOBE, cx, cy, h * 0.4f, color); break;
            case Layout.Key.EMOJI: icon(c, ICON_SMILE, cx, cy, h * 0.4f, color); break;
            case Layout.Key.ENTER: {
                int ic = enter == ENTER_SEARCH ? ICON_SEARCH : enter == ENTER_SEND ? ICON_SEND : enter == ENTER_NEXT ? ICON_NEXT
                        : enter == ENTER_DONE ? ICON_DONE : enter == ENTER_GO ? ICON_NEXT : ICON_ENTER;
                icon(c, ic, cx, cy, h * 0.42f, color);
                break;
            }
            default:
                textPaint(color, h * 0.28f * textScale, medium);
                center(c, k.type == Layout.Key.ABC ? abc : k.label, cx, cy);
        }
    }

    // ── значки: рисуются линиями в квадрате 24x24 ──────────────────────────

    static final int ICON_SHIFT = 0, ICON_SHIFT_ON = 1, ICON_CAPS = 2, ICON_DEL = 3, ICON_ENTER = 4, ICON_SEND = 5, ICON_SEARCH = 6,
            ICON_NEXT = 7, ICON_DONE = 8, ICON_GLOBE = 9, ICON_SMILE = 10, ICON_GEAR = 11, ICON_KBD = 12, ICON_HIDE = 13, ICON_CLOCK = 14,
            ICON_TRANSLATE = 15, ICON_CLOSE = 16, ICON_CLIP = 17, ICON_BACK = 18, ICON_PIN = 19, ICON_TRASH = 20, ICON_DOTS = 21, ICON_FIX = 22,
            ICON_UNDO = 23;

    private float ix, iy, is;
    private float X(float v) { return ix + (v - 12) * is / 24f; }
    private float Y(float v) { return iy + (v - 12) * is / 24f; }

    void icon(Canvas c, int which, float cx, float cy, float size, int color) {
        ix = cx; iy = cy; is = size;
        Paint q = p;
        q.setShader(null);
        q.setColor(color);
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(size * 0.095f);
        path.setFillType(Path.FillType.WINDING);
        q.setStrokeCap(Paint.Cap.ROUND);
        q.setStrokeJoin(Paint.Join.ROUND);
        path.reset();
        switch (which) {
            case ICON_SHIFT: case ICON_SHIFT_ON: case ICON_CAPS:
                path.moveTo(X(12), Y(3)); path.lineTo(X(21), Y(12)); path.lineTo(X(16), Y(12)); path.lineTo(X(16), Y(19));
                path.lineTo(X(8), Y(19)); path.lineTo(X(8), Y(12)); path.lineTo(X(3), Y(12)); path.close();
                if (which != ICON_SHIFT) q.setStyle(Paint.Style.FILL_AND_STROKE);
                c.drawPath(path, q);
                if (which == ICON_CAPS) { q.setStyle(Paint.Style.STROKE); c.drawLine(X(7), Y(22.5f), X(17), Y(22.5f), q); }
                break;
            case ICON_DEL:
                path.moveTo(X(8), Y(5)); path.lineTo(X(21.5f), Y(5)); path.lineTo(X(21.5f), Y(19)); path.lineTo(X(8), Y(19));
                path.lineTo(X(2), Y(12)); path.close();
                c.drawPath(path, q);
                c.drawLine(X(11.5f), Y(9), X(17.5f), Y(15), q); c.drawLine(X(17.5f), Y(9), X(11.5f), Y(15), q);
                break;
            case ICON_ENTER:
                path.moveTo(X(19), Y(5)); path.lineTo(X(19), Y(13)); path.lineTo(X(5), Y(13));
                path.moveTo(X(9), Y(9)); path.lineTo(X(5), Y(13)); path.lineTo(X(9), Y(17));
                c.drawPath(path, q);
                break;
            case ICON_SEND:
                path.moveTo(X(3), Y(20)); path.lineTo(X(21.5f), Y(12)); path.lineTo(X(3), Y(4)); path.lineTo(X(5.5f), Y(12)); path.close();
                q.setStyle(Paint.Style.FILL_AND_STROKE);
                c.drawPath(path, q);
                break;
            case ICON_SEARCH:
                c.drawCircle(X(10), Y(10), is * 6.5f / 24f, q);
                c.drawLine(X(15), Y(15), X(21), Y(21), q);
                break;
            case ICON_NEXT:
                c.drawLine(X(4), Y(12), X(20), Y(12), q);
                path.moveTo(X(13), Y(5)); path.lineTo(X(20), Y(12)); path.lineTo(X(13), Y(19));
                c.drawPath(path, q);
                break;
            case ICON_DONE:
                path.moveTo(X(4), Y(12.5f)); path.lineTo(X(9.5f), Y(18)); path.lineTo(X(20.5f), Y(6.5f));
                c.drawPath(path, q);
                break;
            case ICON_GLOBE:
                c.drawCircle(X(12), Y(12), is * 9f / 24f, q);
                rf.set(X(8), Y(3), X(16), Y(21));
                c.drawOval(rf, q);
                c.drawLine(X(3), Y(12), X(21), Y(12), q);
                c.drawLine(X(4.5f), Y(7.5f), X(19.5f), Y(7.5f), q);
                c.drawLine(X(4.5f), Y(16.5f), X(19.5f), Y(16.5f), q);
                break;
            case ICON_SMILE:
                path.setFillType(Path.FillType.EVEN_ODD);
                path.addCircle(X(12), Y(12), is * 9.8f / 24f, Path.Direction.CW);
                path.addCircle(X(8.9f), Y(9.6f), is * 1.55f / 24f, Path.Direction.CW);
                path.addCircle(X(15.1f), Y(9.6f), is * 1.55f / 24f, Path.Direction.CW);
                path.moveTo(X(7.3f), Y(13.4f)); path.quadTo(X(12), Y(20.8f), X(16.7f), Y(13.4f));
                path.quadTo(X(12), Y(16.4f), X(7.3f), Y(13.4f)); path.close();
                q.setStyle(Paint.Style.FILL);
                c.drawPath(path, q);
                break;
            case ICON_GEAR: {
                // залитая шестерёнка с отверстием: зубья трапециями, дырка вычитается чётностью заливки
                path.setFillType(Path.FillType.EVEN_ODD);
                for (int i = 0; i < 8; i++) {
                    double c0 = Math.PI / 4 * i;
                    double[] ang = { c0 - 0.30, c0 - 0.17, c0 + 0.17, c0 + 0.30 };
                    float[] rad = { 7.9f, 10.6f, 10.6f, 7.9f };
                    for (int k = 0; k < 4; k++) {
                        float px = X(12 + (float) Math.cos(ang[k]) * rad[k]), py = Y(12 + (float) Math.sin(ang[k]) * rad[k]);
                        if (i == 0 && k == 0) path.moveTo(px, py); else path.lineTo(px, py);
                    }
                }
                path.close();
                path.addCircle(X(12), Y(12), is * 3.3f / 24f, Path.Direction.CW);
                q.setStyle(Paint.Style.FILL);
                c.drawPath(path, q);
                break;
            }
            case ICON_KBD:
                rf.set(X(2.5f), Y(6), X(21.5f), Y(18));
                c.drawRoundRect(rf, is * 2f / 24f, is * 2f / 24f, q);
                q.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 5; i++) { c.drawCircle(X(6 + i * 3), Y(10), is * 0.9f / 24f, q); }
                q.setStyle(Paint.Style.STROKE);
                c.drawLine(X(8), Y(14.5f), X(16), Y(14.5f), q);
                break;
            case ICON_HIDE:
                q.setStrokeWidth(is * 0.12f);
                path.moveTo(X(5.5f), Y(9)); path.lineTo(X(12), Y(15.5f)); path.lineTo(X(18.5f), Y(9));
                c.drawPath(path, q);
                break;
            case ICON_FIX: {                                  // искры, как у знака Lboard: большая и малая
                q.setStyle(Paint.Style.FILL);
                star(X(10.5f), Y(13.5f), is * 8.6f / 24f);
                star(X(18.5f), Y(5.5f), is * 4f / 24f);
                c.drawPath(path, q);
                break;
            }
            case ICON_UNDO:                                   // "вернуть": стрелка влево с хвостом, загнутым вниз
                q.setStrokeWidth(is * 0.11f);
                q.setStrokeCap(Paint.Cap.ROUND);
                q.setStrokeJoin(Paint.Join.ROUND);
                path.moveTo(X(8.5f), Y(5.5f)); path.lineTo(X(4.5f), Y(9.5f)); path.lineTo(X(8.5f), Y(13.5f));
                path.moveTo(X(4.5f), Y(9.5f)); path.lineTo(X(14), Y(9.5f));
                path.quadTo(X(19.5f), Y(9.5f), X(19.5f), Y(14.5f)); path.quadTo(X(19.5f), Y(19), X(14.5f), Y(19));
                path.lineTo(X(11), Y(19));
                c.drawPath(path, q);
                break;
            case ICON_DOTS: {                                 // открыть док: знак Lboard, буква L из пяти клавиш, как на иконке
                q.setStyle(Paint.Style.FILL);
                float cell = 18f / 3f, gap = cell * 0.16f, k = cell - gap, r = k * 0.32f * is / 24f;
                int[][] keys = { { 0, 0 }, { 0, 1 }, { 0, 2 }, { 1, 2 }, { 2, 2 } };
                for (int[] kk : keys) {
                    float a = 3f + kk[0] * cell + gap / 2f, b = 3f + kk[1] * cell + gap / 2f;
                    rf.set(X(a), Y(b), X(a + k), Y(b + k));
                    c.drawRoundRect(rf, r, r, q);
                }
                break;
            }
            case ICON_PIN:
                q.setStyle(Paint.Style.FILL);
                rf.set(X(7.5f), Y(2.5f), X(16.5f), Y(5.5f)); c.drawRoundRect(rf, is * 1f / 24f, is * 1f / 24f, q);
                path.moveTo(X(9), Y(5)); path.lineTo(X(15), Y(5)); path.lineTo(X(16), Y(12.5f)); path.lineTo(X(19), Y(15));
                path.lineTo(X(5), Y(15)); path.lineTo(X(8), Y(12.5f)); path.close();
                c.drawPath(path, q);
                q.setStyle(Paint.Style.STROKE);
                q.setStrokeWidth(is * 0.1f);
                c.drawLine(X(12), Y(15), X(12), Y(21.5f), q);
                break;
            case ICON_TRASH:
                q.setStyle(Paint.Style.FILL);
                rf.set(X(4), Y(5), X(20), Y(7.5f)); c.drawRoundRect(rf, is * 1f / 24f, is * 1f / 24f, q);
                rf.set(X(9.5f), Y(2.8f), X(14.5f), Y(5.5f)); c.drawRoundRect(rf, is * 1f / 24f, is * 1f / 24f, q);
                path.setFillType(Path.FillType.EVEN_ODD);
                path.moveTo(X(5.5f), Y(8.5f)); path.lineTo(X(18.5f), Y(8.5f)); path.lineTo(X(17.4f), Y(21.5f)); path.lineTo(X(6.6f), Y(21.5f)); path.close();
                rf.set(X(9), Y(11), X(10.6f), Y(19)); path.addRoundRect(rf, is * 0.6f / 24f, is * 0.6f / 24f, Path.Direction.CW);
                rf.set(X(13.4f), Y(11), X(15), Y(19)); path.addRoundRect(rf, is * 0.6f / 24f, is * 0.6f / 24f, Path.Direction.CW);
                c.drawPath(path, q);
                break;
            case ICON_CLOCK:
                c.drawCircle(X(12), Y(12), is * 9f / 24f, q);
                path.moveTo(X(12), Y(6.5f)); path.lineTo(X(12), Y(12)); path.lineTo(X(16), Y(14));
                c.drawPath(path, q);
                break;
            case ICON_BACK:
                path.moveTo(X(15), Y(5)); path.lineTo(X(8), Y(12)); path.lineTo(X(15), Y(19));
                c.drawPath(path, q);
                break;
            case ICON_CLIP: {
                // доска контуром с разрывом под зажимом, зажим залитый: так она не похожа на батарею
                float r = 2.6f;
                q.setStrokeWidth(is * 2.2f / 24f);
                q.setStrokeCap(Paint.Cap.BUTT);
                path.moveTo(X(4.5f + r), Y(4.5f));
                rf.set(X(4.5f), Y(4.5f), X(4.5f + 2 * r), Y(4.5f + 2 * r)); path.arcTo(rf, 270, -90);
                path.lineTo(X(4.5f), Y(22 - r));
                rf.set(X(4.5f), Y(22 - 2 * r), X(4.5f + 2 * r), Y(22)); path.arcTo(rf, 180, -90);
                path.lineTo(X(19.5f - r), Y(22));
                rf.set(X(19.5f - 2 * r), Y(22 - 2 * r), X(19.5f), Y(22)); path.arcTo(rf, 90, -90);
                path.lineTo(X(19.5f), Y(4.5f + r));
                rf.set(X(19.5f - 2 * r), Y(4.5f), X(19.5f), Y(4.5f + 2 * r)); path.arcTo(rf, 0, -90);
                c.drawPath(path, q);
                q.setStrokeCap(Paint.Cap.ROUND);
                q.setStyle(Paint.Style.FILL);
                rf.set(X(8.4f), Y(2.6f), X(15.6f), Y(7.2f)); c.drawRoundRect(rf, is * 1.4f / 24f, is * 1.4f / 24f, q);
                rf.set(X(8), Y(12), X(16), Y(13.9f)); c.drawRoundRect(rf, is * 0.9f / 24f, is * 0.9f / 24f, q);
                rf.set(X(8), Y(16.2f), X(13.6f), Y(18.1f)); c.drawRoundRect(rf, is * 0.9f / 24f, is * 0.9f / 24f, q);
                break;
            }
            case ICON_CLOSE:
                c.drawLine(X(6), Y(6), X(18), Y(18), q); c.drawLine(X(18), Y(6), X(6), Y(18), q);
                break;
            case ICON_TRANSLATE: {
                // две карточки наискосок, как у переводчиков: задняя контуром с "A", передняя залитая с "Я"
                rf.set(X(2.5f), Y(2.5f), X(13.8f), Y(13.8f));
                c.drawRoundRect(rf, is * 2.4f / 24f, is * 2.4f / 24f, q);
                Paint t = tp;
                t.clearShadowLayer();
                t.setTextAlign(Paint.Align.CENTER);
                t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setColor(color);
                t.setTextSize(is * 0.38f);
                c.drawText("A", X(8.1f), Y(8.1f) - (t.ascent() + t.descent()) / 2f, t);
                q.setStyle(Paint.Style.FILL);
                rf.set(X(10.2f), Y(10.2f), X(21.5f), Y(21.5f));
                c.drawRoundRect(rf, is * 2.4f / 24f, is * 2.4f / 24f, q);
                t.setColor(th.bgTop);
                t.setTextSize(is * 0.4f);
                c.drawText("Я", X(15.85f), Y(15.85f) - (t.ascent() + t.descent()) / 2f, t);
                break;
            }
        }
        q.setStyle(Paint.Style.FILL);
    }

    // ── полоса сверху: подсказки, кнопки или переводчик ─────────────────────

    private boolean trOn, trBusy;
    private float trClearX = -1;
    private String trLang = "EN", trText = "", trNote;

    /** Переводчик в полосе: язык (нажатие меняет), набранное и крестик. note: "нет сети" и подобное. */
    void setTranslate(boolean on, String lang, String text, boolean busy, String note) { setTranslate(on, lang, text, text.length(), busy, note); }

    private int trCaret, trStart;                    // курсор в набранном; с какого знака видно поле
    private float trTx;                              // где начинается видимый текст (для касания)
    private String trVis = "";                       // видимый кусок без многоточия

    void setTranslate(boolean on, String lang, String text, int caret, boolean busy, String note) {
        trOn = on; trLang = lang; trText = text; trBusy = busy; trNote = note;
        trCaret = Math.max(0, Math.min(caret, text.length()));
        if (!on) trStart = 0;
        caretT = System.nanoTime();
        invalidate();
    }

    private int stripMode = -1;
    private long stripModeT;
    private final Paint layerP = new Paint();

    /** Полоса: сменился её вид (кнопки, подсказки, буфер, перевод, надпись) — новое проявляется и чуть всплывает. */
    private void drawStrip(Canvas c) {
        if (fillShown && !fillBlocked()) return;
        int mode = flashing() ? 1 : clipMode ? 5 : gifMode ? 11 : trOn ? 6 : esOn ? (esGif ? 12 : 7) : cells == null ? 8 : cellTools ? 9 : 10;
        long now = System.nanoTime();
        if (mode != stripMode) { if (stripMode != -1) stripModeT = now; stripMode = mode; }
        float k = stripModeT == 0 ? 1 : (now - stripModeT) / 1e6f / 170f;
        if (k >= 1) { int sv = c.save(); c.translate(sX(), 0); drawStripBody(c); c.restoreToCount(sv); return; }
        float e = Ui.outCubic(k);
        layerP.setAlpha(Math.round(255 * e));
        int save = c.saveLayer(0, 0, getWidth(), stripH, layerP);
        c.translate(sX(), (1 - e) * 5 * dp);
        drawStripBody(c);
        c.restoreToCount(save);
        postInvalidateOnAnimation();
    }

    private void drawStripBody(Canvas c) {
        float w = sW();
        float cy = stripH / 2f;
        long nowMs = System.currentTimeMillis();
        if (flashing()) {
            // надпись проявляется и в конце тает, а не выскакивает и пропадает
            float a = Math.max(0, Math.min(Math.min(1, (nowMs - (flashUntil - 2000)) / 140f), Math.min(1, (flashUntil - nowMs) / 300f)));
            textPaint(th.stripBold, stripH * 0.36f, medium);
            tp.clearShadowLayer();
            tp.setAlpha(Math.round(255 * a));
            center(c, fit(flash, w - 24 * dp), w / 2f, cy);
            tp.setAlpha(255);
            if (a < 1) postInvalidateOnAnimation();
            return;
        }

        if (clipMode) {
            long now = System.nanoTime();
            float lv = hotLevel(now), in = Ui.outCubic((now - clipOpenT) / 1e6f / 260);
            if (hot == 6) hotCircle(c, stripH * 0.6f, cy, lv);
            if (hot == 7) hotCircle(c, w - stripH * 0.6f, cy, lv);
            icon(c, ICON_BACK, stripH * 0.6f - (1 - in) * 8 * dp, cy, stripH * 0.48f, th.stripBold);
            float[] cs = clearShape(now);
            float pillL = cs[1] > 0 ? clearPillLeft(w) : w;           // считать до кисти заголовка: textPaint её меняет
            textPaint(th.stripBold, stripH * 0.4f, medium);
            tp.clearShadowLayer();
            float under = pillL < w / 2f + tp.measureText("Буфер обмена") / 2f + 8 * dp ? cs[1] : 0;   // под капсулой бледнеет
            tp.setAlpha(Math.round(255 * in * (1 - 0.72f * under)));
            center(c, "Буфер обмена", w / 2f, cy + (1 - in) * 6 * dp);
            tp.setAlpha(255);
            if (cs[1] > 0.004f) drawClearPill(c, w, cy, cs[0], cs[1], cs[2], hasRecent());
            else if (hasRecent()) icon(c, ICON_TRASH, w - stripH * 0.6f, cy, stripH * 0.5f, th.stripText);
            if (in < 1 || clearMoving(now) || (hot >= 6 && lv > 0 && (lv < 1 || hotUp != 0))) postInvalidateOnAnimation();
            return;
        }
        if (gifMode) {
            // назад к эмодзи и поле поиска: нажатие открывает набор запроса
            long now = System.nanoTime();
            float lv = hotLevel(now), in = Ui.outCubic((now - gifOpenT) / 1e6f / 260);
            if (hot == 6) hotCircle(c, stripH * 0.6f, cy, lv);
            icon(c, ICON_BACK, stripH * 0.6f - (1 - in) * 8 * dp, cy, stripH * 0.48f, th.stripBold);
            float fl = stripH * 1.2f, fr = w - 10 * dp;
            p.setShader(null);
            p.setColor((th.stripText & 0x00FFFFFF) | 0x1F000000);
            rf.set(fl, stripH * 0.14f, fr, stripH * 0.86f);
            c.drawRoundRect(rf, rf.height() / 2f, rf.height() / 2f, p);
            icon(c, ICON_SEARCH, fl + stripH * 0.38f, cy, stripH * 0.34f, th.hint);
            boolean q = gifSel < 0 && gifQuery != null;
            textPaint(q ? th.stripBold : th.hint, stripH * 0.34f, regular);
            tp.clearShadowLayer();
            tp.setTextAlign(Paint.Align.LEFT);
            tp.setAlpha(Math.round(255 * in));
            c.drawText(fit(q ? gifQuery : "Поиск GIF", fr - fl - stripH), fl + stripH * 0.7f, cy - (tp.ascent() + tp.descent()) / 2f, tp);
            tp.setAlpha(255);
            tp.setTextAlign(Paint.Align.CENTER);
            if (in < 1 || (hot == 6 && lv > 0 && (lv < 1 || hotUp != 0))) postInvalidateOnAnimation();
            return;
        }
        if (trOn) { drawTranslate(c, w, cy); return; }
        if (esOn) { drawEmojiSearch(c, w, cy); return; }
        if (cells == null) { drawDock(c, w, cy); if (forgetCell >= 0 && doneT != 0) drawForget(c); return; }
        float x0 = cellsLeft(), cw = (cellsRight() - x0) / 3f;
        if (cellTools) {
            long now = System.nanoTime();
            if (hot == 8) hotCircle(c, (cellsBase() + x0) / 2f + dp, cy, hotLevel(now));
            icon(c, ICON_DOTS, (cellsBase() + x0) / 2f + dp, cy, stripH * 0.42f, th.stripText);
            if (hot == 8 && hotUp != 0 && hotLevel(now) > 0) postInvalidateOnAnimation();
        }
        p.setShader(null);
        p.setColor(th.stripLine);
        c.drawRect(x0 + cw - dp * 0.5f, stripH * 0.28f, x0 + cw + dp * 0.5f, stripH * 0.72f, p);
        if (!wide) c.drawRect(x0 + 2 * cw - dp * 0.5f, stripH * 0.28f, x0 + 2 * cw + dp * 0.5f, stripH * 0.72f, p);
        float fk = forgetCell < 0 ? 0 : Ui.outCubic(Math.min(1, (System.nanoTime() - forgetT) / 1e6f / 200f));
        if (doneT != 0) fk *= 1 - Math.min(1, (System.nanoTime() - doneT) / 1e6f / DONE_MS);   // забыли: полоса возвращается
        for (int i = 0; i < 3; i++) {
            String s = cells[i];
            if (s == null) continue;
            boolean bold = i == 1 && boldCenter;
            textPaint(bold ? th.stripBold : th.stripText, stripH * 0.4f, bold ? medium : regular);
            tp.clearShadowLayer();
            int al = i == 0 && dimLeft ? 150 : 255;
            if (fk > 0) al = Math.round(al * (1 - fk * (i == forgetCell ? 1f : 0.6f)));     // под кнопкой слово уходит, остальные бледнеют
            tp.setAlpha(al);
            boolean span = wide && i == 1;
            String f = fit(s, (span ? 2 * cw : cw) - (i == markCell && markOk ? 30 : 12) * dp);
            float cx = span ? x0 + cw * 2 : x0 + cw * i + cw / 2f;
            if (i == markCell) {
                float ma = Ui.outCubic(Math.min(1, (System.nanoTime() - markT) / 1e6f / 220f)) * (al / 255f);
                float tw = tp.measureText(f), fs = stripH * 0.4f;
                if (markOk) {
                    float is = fs * 0.95f, gap = 4 * dp;
                    cx += (is + gap) / 2f;
                    int st = th.stripText, lum = ((st >> 16) & 255) * 3 + ((st >> 8) & 255) * 6 + (st & 255);
                    int col = lum > 1280 ? 0xFF7FD58A : 0xFF2E9E46;        // светлые буквы: тёмная тема
                    icon(c, ICON_DONE, cx - tw / 2f - gap - is / 2f, cy, is, (col & 0x00FFFFFF) | (Math.round(ma * 255) << 24));
                } else {
                    p.setShader(null);
                    p.setColor((0xE5484D & 0x00FFFFFF) | (Math.round(ma * 230) << 24));
                    float uy = cy + fs * 0.62f, k = ma;
                    rf.set(cx - tw / 2f * k, uy, cx + tw / 2f * k, uy + 1.8f * dp);
                    c.drawRoundRect(rf, dp, dp, p);
                }
                if (ma < al / 255f - 0.01f) postInvalidateOnAnimation();
            }
            tp.setAlpha(al);
            center(c, f, cx, cy);
        }
        tp.setAlpha(255);
        if (forgetCell >= 0) drawForget(c);
    }

    private float trChip() { return stripH * 2.7f; }

    private float esBoxRight(float w) { return esGif ? w - stripH * 1.25f : stripH + w * 0.36f; }

    private boolean esGif;                   // набор запроса для гифок, а не поиск эмодзи
    private String gifQuery;                 // последний запрос гифок

    void setGifSearch(boolean on, String query) { esGif = on; if (query != null) gifQuery = query; invalidate(); }

    /** Поиск эмодзи: стрелка назад к панели, поле запроса с курсором, найденные эмодзи в ряд. */
    private void drawEmojiSearch(Canvas c, float w, float cy) {
        icon(c, ICON_BACK, stripH * 0.5f, cy, stripH * 0.42f, th.stripBold);
        float fl = stripH * 0.95f, fr = esBoxRight(w);
        p.setShader(null);
        p.setColor((th.stripText & 0x00FFFFFF) | 0x1F000000);
        rf.set(fl, stripH * 0.14f, fr, stripH * 0.86f);
        c.drawRoundRect(rf, rf.height() / 2f, rf.height() / 2f, p);
        icon(c, ICON_SEARCH, fl + stripH * 0.38f, cy, stripH * 0.34f, th.hint);
        textPaint(esQuery.isEmpty() ? th.hint : th.stripBold, stripH * 0.34f, regular);
        tp.clearShadowLayer();
        tp.setTextAlign(Paint.Align.LEFT);
        float tx = fl + stripH * 0.7f;
        String q = fit(esQuery, fr - tx - 10 * dp);
        c.drawText(q, tx, cy - (tp.ascent() + tp.descent()) / 2f, tp);
        if (caretOn()) {
            float cx = tx + tp.measureText(q) + 1.5f * dp;
            p.setColor(th.stripBold);
            c.drawRect(cx, cy - stripH * 0.2f, cx + 1.6f * dp, cy + stripH * 0.2f, p);
        }
        tp.setTextAlign(Paint.Align.CENTER);
        if (esGif) {                                     // справа "найти"
            float bx = w - stripH * 0.62f;
            p.setColor(th.act);
            c.drawCircle(bx, cy, stripH * 0.36f, p);
            icon(c, ICON_SEARCH, bx, cy, stripH * 0.36f, th.actText);
            if (caretBlinks()) postInvalidateDelayed(530);
            return;
        }
        float x = fr + 6 * dp, cell = stripH * 0.95f;
        textPaint(0xFF000000, stripH * 0.52f, regular);
        tp.clearShadowLayer();
        for (int i = 0; i < esFound.size() && x + cell <= w; i++, x += cell) center(c, esFound.get(i), x + cell / 2f, cy);
        if (caretBlinks()) postInvalidateDelayed(530);
    }

    // ── полоса без подсказок: кнопки по всей ширине, свежая вставка раскрывается из кнопки буфера ──

    // кнопки дока; буфер всегда третий (из него раскрывается вставка), "Исправить" только при живом корректоре
    private int[] dockTool = { TOOL_SETTINGS, TOOL_EMOJI, TOOL_CLIP, TOOL_TRANSLATE, TOOL_HIDE };
    private int[] dockIcon = { ICON_GEAR, ICON_SMILE, ICON_CLIP, ICON_TRANSLATE, ICON_HIDE };

    void setFixAvailable(boolean on) {
        if (on == (dockTool.length == 6)) return;
        dockTool = on ? new int[] { TOOL_SETTINGS, TOOL_EMOJI, TOOL_CLIP, TOOL_FIX, TOOL_TRANSLATE, TOOL_HIDE }
                      : new int[] { TOOL_SETTINGS, TOOL_EMOJI, TOOL_CLIP, TOOL_TRANSLATE, TOOL_HIDE };
        dockIcon = on ? new int[] { ICON_GEAR, ICON_SMILE, ICON_CLIP, ICON_FIX, ICON_TRANSLATE, ICON_HIDE }
                      : new int[] { ICON_GEAR, ICON_SMILE, ICON_CLIP, ICON_TRANSLATE, ICON_HIDE };
        hot = -1;
        invalidate();
    }

    // "Исправить": 1 идёт правка, 2 исправлено (можно вернуть)
    private int fixState;
    private long fixT;
    /**
     * "Исправить" отвечает самой кнопкой в доке, без надписей: 1 проверка идёт (искра крутится), 2 исправлено
     * (кнопка стала "Вернуть"), 0 как обычно. fixOk: ошибок нет (галочка), fixShake: исправлять нечего (вздрогнула).
     */
    void setFix(int state) {
        if (state != fixState) { fixFrom = fixState; fixT = System.nanoTime(); }
        fixState = state;
        invalidate();
    }

    void fixOk() { setFix(0); fixOkT = System.nanoTime(); invalidate(); }
    void fixShake() { setFix(0); fixShakeT = System.nanoTime(); invalidate(); }

    private int fixFrom;
    private long fixOkT, fixShakeT;
    private static final float FIX_OK_MS = 1000, FIX_SHAKE_MS = 380;

    /**
     * Проверка идёт: искры мерцают, как звёзды. Большая дышит и чуть поворачивается вокруг своей середины, малая
     * вспыхивает, когда большая сжимается, третья, крошечная, коротко проблёскивает внизу. Раньше значок крутился
     * целиком, и малая искра летала по кругу.
     */
    private void sparkleBusy(Canvas c, float x, float cy, float size, int color, long now) {
        float ph = (float) ((now / 1_000_000L) % 1000 / 1000.0 * Math.PI * 2);
        ix = x; iy = cy; is = size;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        float bx = X(10.5f), by = Y(13.5f), big = 0.84f + 0.16f * (0.5f + 0.5f * (float) Math.cos(ph));
        int save = c.save();
        c.rotate(12 * (float) Math.sin(ph), bx, by);
        path.reset();
        star(bx, by, size * 8.6f / 24f * big);
        c.drawPath(path, p);
        c.restoreToCount(save);
        float sm = (float) Math.pow(0.5 + 0.5 * Math.cos(ph + Math.PI), 1.5);
        if (sm > 0.03f) { path.reset(); star(X(18.5f), Y(5.5f), size * 4f / 24f * (0.25f + 0.75f * sm)); c.drawPath(path, p); }
        float tn = Math.max(0, (float) Math.sin(ph * 2 - 0.6f));
        if (tn > 0.05f) { path.reset(); star(X(19.5f), Y(18.5f), size * 2.4f / 24f * tn); c.drawPath(path, p); }
    }

    /** Кнопка "Исправить" в доке: искра, мерцающие искры, галочка или "Вернуть"; смена с пружинкой. */
    private boolean drawFixButton(Canvas c, float x, float cy, float sz, int color) {
        long now = System.nanoTime();
        boolean live = false;
        float okK = (now - fixOkT) / 1e6f / FIX_OK_MS, shK = (now - fixShakeT) / 1e6f / FIX_SHAKE_MS, tK = (now - fixT) / 1e6f / 240f;
        if (shK < 1) { x += (float) Math.sin(shK * Math.PI * 5) * 4 * dp * (1 - shK); live = true; }
        int save = c.save();
        if (fixState == 1) {                                   // проверка идёт: искры мерцают
            sparkleBusy(c, x, cy, sz, th.stripBold, now);
            live = true;
        } else if (fixState == 2 || (fixFrom == 2 && tK < 1)) {  // исправлено: "Вернуть" (появляется и уходит пружинкой)
            float e = fixState == 2 ? Ui.outBack(Math.min(1, tK), 1.8f) : 1 - Ui.outCubic(Math.min(1, tK));
            if (fixState != 2) { float s2 = Ui.outBack(Math.min(1, tK), 1.6f); icon(c, ICON_FIX, x, cy, sz * s2, color); }
            if (e > 0.02f) icon(c, ICON_UNDO, x, cy, sz * e, th.stripBold);
            if (tK < 1) live = true;
        } else if (okK < 1) {                                  // ошибок нет: галочка, потом снова искра
            float in = Ui.outBack(Math.min(1, okK / 0.3f), 2f), out = okK > 0.7f ? Ui.outCubic((okK - 0.7f) / 0.3f) : 0;
            if (out > 0) icon(c, ICON_FIX, x, cy, sz * out, color);
            icon(c, ICON_DONE, x, cy, sz * in * (1 - out), th.stripBold);
            live = true;
        } else icon(c, ICON_FIX, x, cy, sz, color);
        c.restoreToCount(save);
        return live;
    }
    private static final float CHIP_IN_MS = 520, CHIP_OUT_MS = 260;
    private boolean chipOn;                  // фишка показана или раскрывается; false: сворачивается или её нет
    private long chipT;                      // начало раскрытия или сворачивания
    private float chipFrom;                  // с какого раскрытия началось (сменили на ходу)
    private final float[] dockX = new float[6];
    private final RectF pill = new RectF();
    private int hot = -1;                    // кнопка под пальцем: 0-5 в доке, 10 фишка, 6 назад, 7 очистить, 8 док из подсказок, 9 вернуть
    private long hotT, hotUp;

    void setChip(String text, Bitmap thumb) {
        boolean has = text != null || thumb != null;
        boolean same = (text == null ? chipText == null : text.equals(chipText)) && thumb == chipThumb;
        if (same && has == chipOn) return;
        float k = chipK();
        if (has) {
            if (!chipOn) { chipFrom = k; chipT = System.nanoTime(); }
            chipOn = true;
            chipText = text; chipThumb = thumb;
            chipLine = text == null ? null : head(text, FIT_HEAD);       // одной строкой и только начало: считается раз
        } else if (chipOn) {
            chipFrom = k; chipT = System.nanoTime(); chipOn = false;   // содержимое видно, пока сворачивается
        }
        invalidate();
    }

    /** Насколько раскрыта фишка: 0 кнопки ровно по ширине, 1 раскрыта (при появлении с лёгким перелётом). */
    private float chipK() {
        float ms = (System.nanoTime() - chipT) / 1e6f;
        if (chipOn) return chipFrom + (1 - chipFrom) * Ui.outBack(ms / CHIP_IN_MS, 1.25f);
        return chipFrom * (1 - Ui.outCubic(ms / CHIP_OUT_MS));
    }

    private boolean chipMoving() { return (System.nanoTime() - chipT) / 1e6f < (chipOn ? CHIP_IN_MS : CHIP_OUT_MS); }

    /** Места кнопок и фишки при раскрытии k. Фишка по центру, ширина по содержимому, кнопки расходятся к краям. */
    private void dockLayout(float w, float k) {
        int n = dockTool.length, right = n - 3;
        float slot = w / n, ph = stripH * 0.76f, cy = stripH / 2f;
        float pw = Math.min(w - (n - 1) * stripH * 1.1f, 300 * dp);   // лёжа вставка не на всю полосу
        if (chipText == null && chipThumb != null) {
            float tw = (ph - 8 * dp) * chipThumb.getWidth() / (float) Math.max(1, chipThumb.getHeight());
            pw = Math.min(pw, ph + 6 * dp + Math.min(tw, ph * 2.2f) + 6 * dp);
        }
        float pl = (w - pw) / 2f, pr = (w + pw) / 2f;
        for (int i = 0; i < n; i++) {
            float end = i < 2 ? pl * (0.27f + 0.46f * i) : i == 2 ? pl + ph / 2f : pr + (w - pr) * (i - 2.5f) / right;
            dockX[i] = Ui.lerp(slot * (i + 0.5f), end, k);
        }
        float cx = dockX[2];
        pill.set(cx - ph / 2f, cy - ph / 2f, Math.max(cx + ph / 2f, Ui.lerp(cx + ph / 2f, pr, k)), cy + ph / 2f);
    }

    /** Подсветка под пальцем: загорается быстро, гаснет плавно. */
    private float hotLevel(long now) {
        if (hot < 0) return 0;
        return hotUp == 0 ? Math.min(1, (now - hotT) / 1e6f / 70) : Math.max(0, 1 - (now - hotUp) / 1e6f / 240);
    }

    private void hotCircle(Canvas c, float x, float cy, float level) {
        if (level <= 0) return;
        p.setShader(null);
        p.setColor((th.stripText & 0x00FFFFFF) | ((int) (0x30 * level) << 24));
        c.drawCircle(x, cy, stripH * 0.42f, p);
    }

    private void drawDock(Canvas c, float w, float cy) {
        long now = System.nanoTime();
        boolean moving = chipMoving();
        if (!chipOn && !moving) { chipText = null; chipThumb = null; }
        boolean shown = chipText != null || chipThumb != null;
        float k = shown ? chipK() : 0;
        dockLayout(w, k);
        float lv = hotLevel(now);
        if (hot >= 0 && hot < dockTool.length) hotCircle(c, dockX[hot], cy, lv);
        if (shown && k > 0.01f) {
            float ph = pill.height(), rr = ph / 2f, a = Math.min(1, k * 2.5f);
            int tint = th.stripText & 0x00FFFFFF;
            p.setShader(null);
            p.setColor(tint | ((int) ((0x22 + (hot == 10 ? 0x18 * lv : 0)) * a) << 24));
            c.drawRoundRect(pill, rr, rr, p);
            p.setColor(tint | ((int) (0x1E * a) << 24));            // кнопка буфера в начале фишки плотнее
            c.drawCircle(dockX[2], cy, rr, p);
            float ca = Ui.clamp((k - 0.35f) / 0.65f);
            if (ca > 0) {
                int save = c.save();
                rf.set(pill.left + ph, pill.top, pill.right, pill.bottom);
                c.clipRect(rf);
                float x = pill.left + ph + 6 * dp + (1 - ca) * 10 * dp;
                if (chipThumb != null) {
                    float th2 = ph - 8 * dp, tw = Math.min(th2 * chipThumb.getWidth() / (float) Math.max(1, chipThumb.getHeight()), ph * 2.2f);
                    RectF box = new RectF(x, cy - th2 / 2f, x + tw, cy + th2 / 2f);
                    path.reset();
                    path.addRoundRect(box, 7 * dp, 7 * dp, Path.Direction.CW);
                    c.clipPath(path);
                    float sc = Math.max(box.width() / chipThumb.getWidth(), box.height() / chipThumb.getHeight());
                    float dw = chipThumb.getWidth() * sc, dh = chipThumb.getHeight() * sc;
                    rf.set(box.centerX() - dw / 2f, box.centerY() - dh / 2f, box.centerX() + dw / 2f, box.centerY() + dh / 2f);
                    bp.setAlpha(Math.round(255 * ca));
                    c.drawBitmap(chipThumb, (Rect) null, rf, bp);
                    bp.setAlpha(255);
                } else if (chipText != null) {
                    textPaint(th.stripBold, stripH * 0.34f, regular);
                    tp.clearShadowLayer();
                    tp.setAlpha(Math.round(255 * ca));
                    tp.setTextAlign(Paint.Align.LEFT);
                    c.drawText(fit(chipLine, pill.right - x - 12 * dp), x, cy - (tp.ascent() + tp.descent()) / 2f, tp);
                    tp.setTextAlign(Paint.Align.CENTER);
                    tp.setAlpha(255);
                }
                c.restoreToCount(save);
            }
        }
        float s = stripH * 0.56f;
        for (int i = 0; i < dockTool.length; i++) {
            float sz = dockTool[i] == TOOL_HIDE ? s * 0.95f : s;
            if (i == 2 && shown) sz *= 1 - 0.16f * Ui.clamp(k);         // в фишке значок буфера чуть меньше
            if (hot == i) sz *= 1 - 0.1f * lv;                           // нажатая кнопка чуть проседает
            if (dockTool[i] == TOOL_FIX) { if (drawFixButton(c, dockX[i], cy, sz, th.stripText)) moving = true; continue; }
            icon(c, dockIcon[i], dockX[i], cy, sz, i == 2 && shown && k > 0.5f ? th.stripBold : th.stripText);   // все кнопки дока одного цвета
        }
        if (moving || (hot >= 0 && lv > 0 && (lv < 1 || hotUp != 0))) postInvalidateOnAnimation();
    }

    /** Четырёхлучевая искра с вогнутыми сторонами в общий путь значка. */
    private void star(float cx, float cy, float r) {
        float k = r * 0.22f;
        path.moveTo(cx, cy - r);
        path.quadTo(cx + k, cy - k, cx + r, cy);
        path.quadTo(cx + k, cy + k, cx, cy + r);
        path.quadTo(cx - k, cy + k, cx - r, cy);
        path.quadTo(cx - k, cy - k, cx, cy - r);
        path.close();
    }

    /** Полоса во время правки: "Исправляю" с бегущим бликом; после: "Исправлено" и кнопка "Вернуть". */
    /** Какая кнопка дока под x при раскрытии k: 0-4, 5 фишка (вставить), 2 и начало фишки (буфер). */
    private int dockAt(float x, float w) {
        boolean shown = chipOn && (chipText != null || chipThumb != null);
        dockLayout(w, shown ? 1 : 0);
        if (shown && x >= pill.left - 4 * dp && x <= pill.right + 4 * dp) return x < pill.left + pill.height() + 4 * dp ? 2 : 10;
        int best = 0;
        for (int i = 1; i < dockTool.length; i++) if (Math.abs(x - dockX[i]) < Math.abs(x - dockX[best])) best = i;
        return best;
    }

    // ── выбор языка перевода ─────────────────────────────────────────────────

    private float panelRowH() { return (getHeight() - top - 4 * dp) / 5f; }

    private static final int PICK_COLS = 3;

    private float pickRowH() { return Math.min(panelRowH(), 50 * dp); }

    /** Место языка i в списке (без прокрутки): недавние первым рядом, остальные с нового ряда после зазора. */
    private void pickerCell(int i, RectF out) {
        float cw = (getWidth() - 2 * side) / PICK_COLS, rh = pickRowH(), gap = pickerRecent > 0 ? 10 * dp : 0;
        int row, col;
        if (i < pickerRecent) { row = 0; col = i; }
        else { int j = i - pickerRecent; row = (pickerRecent > 0 ? 1 : 0) + j / PICK_COLS; col = j % PICK_COLS; }
        float y = top + 4 * dp + row * rh + (row > 0 ? gap : 0);
        out.set(side + col * cw + 3 * dp, y + 3 * dp, side + (col + 1) * cw - 3 * dp, y + rh - 3 * dp);
    }

    private float pickerMax() {
        if (picker == null || picker.length == 0) return 0;
        pickerCell(picker.length - 1, rf);
        return Math.max(0, rf.bottom + 6 * dp - getHeight());
    }

    private void drawPicker(Canvas c) {
        float rh = pickRowH();
        c.save();
        c.clipRect(0, top, getWidth(), getHeight());
        for (int i = 0; i < picker.length; i++) {
            pickerCell(i, rf);
            rf.offset(0, -pickerScroll);
            if (rf.bottom < top || rf.top > getHeight()) continue;
            float ap = Ui.outCubic((System.nanoTime() - pickerT) / 1e6f / 260f - Math.min(i, 9) * 0.04f);
            if (ap < 1) postInvalidateOnAnimation();
            rf.offset(0, (1 - ap) * 16 * dp);
            boolean on = i == pickerSel;
            p.setShader(null);
            if (on) fill(new LinearGradient(rf.left, 0, rf.right, 0, th.act, th.actBottom, Shader.TileMode.CLAMP));
            else p.setColor(th.key);
            p.setAlpha(Math.round(((on ? 255 : th.key >>> 24)) * Math.max(0, ap)));
            c.drawRoundRect(rf, th.radius * dp, th.radius * dp, p);
            p.setShader(null);
            boolean off = pickerOff != null && i < pickerOff.length && pickerOff[i];
            textPaint(on ? th.actText : th.text, rh * 0.32f, on ? medium : regular);
            tp.clearShadowLayer();
            tp.setAlpha(Math.round(255 * Math.max(0, ap)));
            String f = fit(picker[i], rf.width() - (off ? 22 : 12) * dp);
            float tx = rf.centerX() - (off ? 5 * dp : 0);
            center(c, f, tx, rf.centerY());
            if (off) {                                     // переводится без сети
                p.setShader(null);
                p.setColor(on ? th.actText : th.act);
                p.setAlpha(Math.round(220 * Math.max(0, ap)));
                c.drawCircle(tx + tp.measureText(f) / 2f + 7 * dp, rf.centerY(), 2.6f * dp, p);
            }
            tp.setAlpha(255);
        }
        c.restore();
    }

    // ── буфер обмена: карточки в две колонки, как у Gboard ──────────────────
    // Новое сверху, закреплённое внизу. Карточки живые: при открытии поднимаются каскадом, при закреплении
    // и удалении переезжают на новые места, нажатая проседает, смахнутая вбок улетает (это удаление).

    private static final float MOVE_MS = 280, APPEAR_MS = 320, GHOST_MS = 200, MENU_MS = 200, FLY_MS = 170, BACK_MS = 260;

    /** Движение одной карточки: откуда и куда едет, когда появилась, насколько сдвинута вбок. */
    private static final class CardAnim {
        final RectF from = new RectF(), to = new RectF();
        long moveT, appearT;              // nanoTime начала переезда и появления; moveT 0: стоит
        float dx, dxFrom, dxTo;           // сдвиг вбок: за пальцем, потом полёт или возврат
        long dxT;                         // начало полёта или возврата; 0: следует за пальцем
        boolean flying;                   // смахнули: улетает и сейчас удалится
    }

    /** Убранная карточка: тает на прежнем месте. */
    private static final class Ghost { Clip clip; final RectF r = new RectF(); String[] lines; long t0; }

    private List<Clip> clipItems = new ArrayList<Clip>();
    private final java.util.HashMap<String, CardAnim> cardAnims = new java.util.HashMap<String, CardAnim>();
    private final List<Ghost> ghosts = new ArrayList<Ghost>();
    private final List<RectF> clipCards = new ArrayList<RectF>();      // места карточек в ленте, без прокрутки
    private final List<String[]> clipLines = new ArrayList<String[]>();
    private float pinHeadY = -1;                                     // подпись "Закреплённое" в ленте
    private float clipContentH, clipFling;
    private long clipFlingT, clipOpenT, menuT;
    private int clipLaidW = -1, clipMenu = -1;
    private String pressKey, relKey;                                 // карточка под пальцем и только что отпущенная
    private long pressT, relT;
    private final RectF[] menuRows = { new RectF(), new RectF(), new RectF() };
    private final RectF cardR = new RectF(), curR = new RectF();

    void showClips(boolean on, List<Clip> items) {
        if (on) seen |= 4;
        long now = System.nanoTime();
        if (on != clipMode) beginTransition(TR_SWAP);    // клавиши разлетаются, панель поднимается; обратно наоборот
        if (on && !clipMode) { clipScroll = 0; cardAnims.clear(); ghosts.clear(); clipOpenT = now; }
        if (on && clipMode && items != null) {
            // убранные тают на месте; смахнутые уже улетели
            java.util.HashSet<String> keep = new java.util.HashSet<String>();
            for (Clip c : items) keep.add(c.key);
            for (int i = 0; i < clipItems.size() && i < clipCards.size(); i++) {
                Clip c = clipItems.get(i);
                if (keep.contains(c.key)) continue;
                CardAnim a = cardAnims.remove(c.key);
                if (a != null && a.flying) continue;
                Ghost g = new Ghost();
                g.clip = c; g.r.set(a != null ? cur(a, now) : clipCards.get(i)); g.lines = clipLines.get(i); g.t0 = now;
                ghosts.add(g);
            }
        }
        clipMode = on;
        clipItems = items == null ? new ArrayList<Clip>() : items;
        clipMenu = -1;
        menuOut = -1;
        clipFling = 0;
        pressKey = relKey = null;
        clipLaidW = -1;
        if (!on) { cardAnims.clear(); ghosts.clear(); }
        dirty = true;
        invalidate();
    }

    boolean clipsShown() { return clipMode; }

    private boolean hasRecent() {
        for (Clip c : clipItems) if (!c.pinned && c.id >= 0) return true;
        return false;
    }

    private static float colMax(float[] col) { float m = 0; for (float v : col) m = Math.max(m, v); return m; }

    /** Раскладка: каждая следующая карточка в ту колонку, что короче; закреплённое ниже, со своей подписью. */
    private void clipLayout() {
        clipCards.clear(); clipLines.clear(); pinHeadY = -1;
        int n = land ? 3 : 2;
        float gap = 8 * dp, colW = (boxW() - (n - 1) * gap) / n, pad = 12 * dp, lh = uiH() * 0.34f;
        textPaint(th.text, uiH() * 0.27f, regular);
        float[] col = new float[n];
        java.util.Arrays.fill(col, 4 * dp);
        boolean pins = false;
        for (Clip c : clipItems) {
            if (c.pinned && !pins) {
                pins = true;
                float y = colMax(col) + (clipCards.isEmpty() ? 0 : 6 * dp);
                pinHeadY = y;
                java.util.Arrays.fill(col, y + uiH() * 0.5f);
            }
            int ci = 0;
            for (int j = 1; j < n; j++) if (col[j] < col[ci]) ci = j;
            float x = boxL() + ci * (colW + gap), h;
            String[] lines = null;
            if (c.image()) h = Math.max(72 * dp, Math.min(170 * dp, colW * c.aspect));
            else { lines = wrap(c.text, colW - 2 * pad, 4); h = 2 * pad + lines.length * lh; }
            clipCards.add(new RectF(x, col[ci], x + colW, col[ci] + h));
            clipLines.add(lines);
            col[ci] += h + gap;
        }
        clipContentH = colMax(col);
        // карточкам, что уже были, переезд с того места, где они сейчас; новым появление (при открытии каскадом)
        long now = System.nanoTime();
        boolean opening = now - clipOpenT < 400_000_000L;
        for (int i = 0; i < clipItems.size(); i++) {
            Clip c = clipItems.get(i);
            RectF r = clipCards.get(i);
            CardAnim a = cardAnims.get(c.key);
            if (a == null) {
                a = new CardAnim();
                a.from.set(r.left, r.top, r.right, r.bottom);
                a.to.set(r.left, r.top, r.right, r.bottom);
                a.appearT = now + (opening ? Math.min(i, 9) * 30_000_000L : 0);
                cardAnims.put(c.key, a);
            } else if (Math.abs(a.to.left - r.left) > 0.5f || Math.abs(a.to.top - r.top) > 0.5f || Math.abs(a.to.bottom - r.bottom) > 0.5f) {
                RectF now0 = cur(a, now);
                a.from.set(now0.left, now0.top, now0.right, now0.bottom);
                a.to.set(r.left, r.top, r.right, r.bottom);
                a.moveT = now;
            }
        }
    }

    /** Где карточка сейчас: между прошлым и новым местом. */
    private RectF cur(CardAnim a, long now) {
        float k = a.moveT == 0 ? 1 : Math.min(1, (now - a.moveT) / 1e6f / MOVE_MS);
        if (k >= 1) { a.moveT = 0; curR.set(a.to.left, a.to.top, a.to.right, a.to.bottom); return curR; }
        float e = Ui.outCubic(k);
        curR.set(Ui.lerp(a.from.left, a.to.left, e), Ui.lerp(a.from.top, a.to.top, e),
                 Ui.lerp(a.from.right, a.to.right, e), Ui.lerp(a.from.bottom, a.to.bottom, e));
        return curR;
    }

    /** Текст в строки ширины max, не больше n: в последнюю уходит остаток с многоточием. */
    private String[] wrap(String s, float max, int n) {
        String t = head(s, n * FIT_HEAD);                  // на карточке не больше n строк: дальше не нужно
        List<String> out = new ArrayList<String>();
        while (t.length() > 0 && out.size() < n) {
            if (out.size() == n - 1) { out.add(fit(t, max)); break; }
            int k = tp.breakText(t, true, max, null);
            if (k <= 0) k = 1;
            if (k < t.length()) { int sp = t.lastIndexOf(' ', k); if (sp > k / 2) k = sp + 1; }
            out.add(t.substring(0, k).trim());
            t = t.substring(k).trim();
        }
        if (out.isEmpty()) out.add("");
        return out.toArray(new String[0]);
    }

    private float clipMax() { return Math.max(0, clipContentH - (getHeight() - top) + 8 * dp); }

    private void drawClips(Canvas c) {
        if (clipLaidW != getWidth()) { clipLayout(); clipLaidW = getWidth(); }
        long now = System.nanoTime();
        boolean moving = false;
        if (clipFling != 0) {
            float dt = Math.min(48, (now - clipFlingT) / 1e6f);
            clipFlingT = now;
            clipScroll += clipFling * dt;
            clipFling *= (float) Math.pow(GLIDE, dt);
            if (clipScroll < 0 || clipScroll > clipMax() || Math.abs(clipFling) < 0.02f) clipFling = 0;
            moving = clipFling != 0;
        }
        clipScroll = Math.max(0, Math.min(clipMax(), clipScroll));
        float w = getWidth(), base = top - clipScroll;
        int save = c.save();
        rf.set(0, top, w, getHeight());
        c.clipRect(rf);
        if (pinHeadY >= 0) {
            textPaint(th.hint, uiH() * 0.24f, medium);
            tp.clearShadowLayer();
            tp.setTextAlign(Paint.Align.LEFT);
            float hy = base + pinHeadY + uiH() * 0.34f;
            icon(c, ICON_PIN, side + 10 * dp, hy - uiH() * 0.08f, uiH() * 0.26f, th.hint);
            c.drawText("Закреплённое", side + 22 * dp, hy, tp);
            tp.setTextAlign(Paint.Align.CENTER);
        }
        for (int i = ghosts.size() - 1; i >= 0; i--) {
            Ghost g = ghosts.get(i);
            float k = (now - g.t0) / 1e6f / GHOST_MS;
            if (k >= 1) { ghosts.remove(i); continue; }
            cardR.set(g.r.left, g.r.top + base, g.r.right, g.r.bottom + base);
            drawCard(c, g.clip, cardR, g.lines, 1 - Ui.outCubic(k), 1 - 0.1f * Ui.outCubic(k), 0, false);
            moving = true;
        }
        for (int i = 0; i < clipItems.size() && i < clipCards.size(); i++) {
            Clip cl = clipItems.get(i);
            CardAnim a = cardAnims.get(cl.key);
            RectF r = a == null ? clipCards.get(i) : cur(a, now);
            float appear = 1, dx = 0;
            if (a != null) {
                if (a.moveT != 0) moving = true;
                float ak = (now - a.appearT) / 1e6f / APPEAR_MS;
                if (ak < 1) { appear = ak <= 0 ? 0 : Ui.outCubic(ak); moving = true; }
                if (a.dxT != 0) {
                    float k = Math.min(1, (now - a.dxT) / 1e6f / (a.flying ? FLY_MS : BACK_MS));
                    float e = a.flying ? k * k : Ui.outBack(k, 1.4f);
                    a.dx = Ui.lerp(a.dxFrom, a.dxTo, e);
                    if (k >= 1 && !a.flying) { a.dxT = 0; a.dx = 0; } else moving = true;
                }
                dx = a.dx;
            }
            cardR.set(r.left + dx, r.top + base + (1 - appear) * 22 * dp, r.right + dx, r.bottom + base + (1 - appear) * 22 * dp);
            if (cardR.bottom < top || cardR.top > getHeight()) continue;
            float press = 0;
            if (cl.key.equals(pressKey)) press = Math.min(1, (now - pressT) / 1e6f / 90);
            else if (cl.key.equals(relKey)) press = Math.max(0, 1 - (now - relT) / 1e6f / 200);
            if (press > 0 && press < 1 || cl.key.equals(relKey) && press > 0) moving = true;
            float alpha = appear * (1 - Math.min(1, Math.abs(dx) / (cardR.width() * 1.05f)));
            float scale = (0.92f + 0.08f * appear) * (1 - 0.035f * press);
            if (drawCard(c, cl, cardR, clipLines.get(i), alpha, scale, press, i == clipMenu)) moving = true;
        }
        c.restoreToCount(save);
        if (clipMenu >= 0 && clipMenu < clipItems.size() && drawClipMenu(c, base, now)) moving = true;
        if (menuOut >= 0 && clipMenu < 0) { if (menuOut < clipItems.size() && drawClipMenu(c, base, now, menuOut, true)) moving = true; else if (menuOut >= clipItems.size()) menuOut = -1; }
        if (moving) postInvalidateOnAnimation();
    }

    /** Одна карточка: текст до четырёх строк или картинка по центру. true: картинка ещё грузится. */
    private boolean drawCard(Canvas c, Clip cl, RectF r, String[] lines, float alpha, float scale, float press, boolean marked) {
        if (alpha <= 0.01f) return false;
        boolean loading = false;
        int save = c.save();
        if (scale != 1) c.scale(scale, scale, r.centerX(), r.centerY());
        float rad = 14 * dp, pad = 12 * dp, lh = uiH() * 0.34f;
        int fill = marked ? Ui.mix(th.key, th.act, 0.28f) : press > 0 ? Ui.mix(th.key, th.text, 0.08f * press) : th.key;
        p.setShader(null);
        p.setColor(fill);
        p.setAlpha(Math.round(((fill >>> 24) & 255) * alpha));
        c.drawRoundRect(r, rad, rad, p);
        if (cl.image()) {
            Bitmap b = cl.thumb;
            int s2 = c.save();
            path.reset();
            path.addRoundRect(r, rad, rad, Path.Direction.CW);
            c.clipPath(path);
            if (b != null) {
                float sc = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight());
                float dw = b.getWidth() * sc, dh = b.getHeight() * sc;
                rf.set(r.centerX() - dw / 2f, r.centerY() - dh / 2f, r.centerX() + dw / 2f, r.centerY() + dh / 2f);
                bp.setAlpha(Math.round(255 * alpha));
                c.drawBitmap(b, (Rect) null, rf, bp);
                bp.setAlpha(255);
            } else if (cl.failed) {
                // картинка не открылась: просто карточка, без блика (иначе панель перерисовывалась бы без конца)
                p.setShader(null);
                p.setColor((th.text & 0x00FFFFFF) | 0x10000000);
                c.drawRect(r, p);
            } else {
                // пока грузится: по карточке бежит мягкий блик
                float ph = ((System.nanoTime() / 1_000_000L) % 1100) / 1100f;
                float bx = r.left - r.width() * 0.5f + ph * r.width() * 2f;
                fill(new LinearGradient(bx - r.width() * 0.4f, 0, bx + r.width() * 0.4f, 0,
                        new int[] { 0x00FFFFFF, (th.text & 0x00FFFFFF) | 0x14000000, 0x00FFFFFF }, null, Shader.TileMode.CLAMP));
                p.setAlpha(Math.round(255 * alpha));
                c.drawRect(r, p);
                p.setShader(null);
                if (!cl.asked && l != null) { cl.asked = true; l.onThumb(cl); }
                loading = true;
            }
            c.restoreToCount(s2);
        } else if (lines != null) {
            textPaint(th.text, uiH() * 0.27f, regular);
            tp.clearShadowLayer();
            tp.setAlpha(Math.round(255 * alpha));
            tp.setTextAlign(Paint.Align.LEFT);
            for (int k = 0; k < lines.length; k++)
                c.drawText(lines[k], r.left + pad, r.top + pad + k * lh + lh * 0.5f - (tp.ascent() + tp.descent()) / 2f, tp);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setAlpha(255);
        }
        if (cl.pinned) {
            float px = r.right - 15 * dp, py = r.top + 15 * dp;
            if (cl.image()) { p.setColor(0x99000000); p.setAlpha(Math.round(0x99 * alpha)); c.drawCircle(px, py, 11 * dp, p); }
            icon(c, ICON_PIN, px, py, 13 * dp, cl.image() ? (0xFFFFFF | (Math.round(255 * alpha) << 24)) : (th.hint & 0x00FFFFFF) | (Math.round(((th.hint >>> 24) & 255) * alpha) << 24));
        }
        c.restoreToCount(save);
        return loading;
    }

    /** Меню карточки: вставить, закрепить или открепить, удалить. Раскрывается от карточки. true: ещё раскрывается. */
    private int menuOut = -1;                // закрытое мимо меню сворачивается к карточке
    private long menuOutT;

    private boolean drawClipMenu(Canvas c, float base, long now) { return drawClipMenu(c, base, now, clipMenu, false); }

    private boolean drawClipMenu(Canvas c, float base, long now, int idx, boolean closing) {
        Clip cl = clipItems.get(idx);
        CardAnim a = cardAnims.get(cl.key);
        RectF r = a != null ? cur(a, now) : clipCards.get(idx);
        float w = getWidth(), mw = Math.max(r.width(), 170 * dp), rh = uiH() * 0.82f, mh = rh * 3;
        float left = Math.max(side, Math.min(w - side - mw, r.left));
        boolean below = r.bottom + base + 6 * dp + mh <= getHeight() - 4 * dp;
        float t = below ? r.bottom + base + 6 * dp : Math.max(top + 4 * dp, r.top + base - mh - 6 * dp);
        RectF m = new RectF(left, t, left + mw, t + mh);
        float k = closing ? 1 - Math.min(1, (now - menuOutT) / 1e6f / 140f) : Math.min(1, (now - menuT) / 1e6f / MENU_MS);
        if (closing && k <= 0) { menuOut = -1; return false; }
        float sc = closing ? 0.86f + 0.14f * k : 0.86f + 0.14f * Ui.outBack(k, 1.6f);
        p.setAlpha(Math.round(255 * Ui.outCubic(k * 1.6f)));
        int save = c.saveLayer(0, top, w, getHeight(), p);
        p.setAlpha(255);
        c.scale(sc, sc, m.centerX(), below ? m.top : m.bottom);
        bubbleBox(c, m, th.popup);
        String[] names = cl.id == -1 ? new String[] { "Вставить", "Закрепить", "Убрать" }
                : new String[] { "Вставить", cl.pinned ? "Открепить" : "Закрепить", "Удалить" };
        int[] icons = { ICON_CLIP, ICON_PIN, ICON_TRASH };
        for (int i = 0; i < 3; i++) {
            menuRows[i].set(m.left, m.top + i * rh, m.right, m.top + (i + 1) * rh);
            if (i > 0) { p.setShader(null); p.setColor(th.stripLine); c.drawRect(m.left + 12 * dp, menuRows[i].top, m.right - 12 * dp, menuRows[i].top + dp, p); }
            icon(c, icons[i], m.left + 24 * dp, menuRows[i].centerY(), rh * 0.42f, i == 2 ? 0xFFE0705A : th.popupText);
            textPaint(i == 2 ? 0xFFE0705A : th.popupText, rh * 0.36f, regular);
            tp.clearShadowLayer();
            tp.setTextAlign(Paint.Align.LEFT);
            c.drawText(names[i], m.left + 48 * dp, menuRows[i].centerY() - (tp.ascent() + tp.descent()) / 2f, tp);
            tp.setTextAlign(Paint.Align.CENTER);
        }
        c.restoreToCount(save);
        return k < 1;
    }

    private int clipCardAt(float x, float y) {
        float yy = y - top + clipScroll;
        for (int i = 0; i < clipCards.size(); i++) {
            RectF r = clipCards.get(i);
            if (x >= r.left && x <= r.right && yy >= r.top && yy <= r.bottom) return i;
        }
        return -1;
    }

    /** Нажатие в буфере: открытое меню ловит выбор, иначе карточка вставляется. */
    private void clipTap(float x, float y) {
        if (clipMenu >= 0) {
            Clip cl = clipItems.get(clipMenu);
            for (int i = 0; i < 3; i++) {
                if (menuRows[i].contains(x, y)) {
                    clipMenu = -1;
                    l.onClip(i == 0 ? CLIP_PASTE : i == 1 ? CLIP_PIN : CLIP_DEL, cl);
                    invalidate();
                    return;
                }
            }
            menuOut = clipMenu;                                   // мимо меню: сворачивается и закрывается
            menuOutT = System.nanoTime();
            clipMenu = -1;
            invalidate();
            return;
        }
        int i = clipCardAt(x, y);
        if (i >= 0) l.onClip(CLIP_PASTE, clipItems.get(i));
    }

    /** Смахнули карточку: дальше трети ширины или быстро — улетает и удаляется, иначе пружиной на место. */
    private void finishSwipe(Press pr) {
        if (pr.card < 0 || pr.card >= clipItems.size()) return;
        final Clip cl = clipItems.get(pr.card);
        CardAnim a = cardAnims.get(cl.key);
        if (a == null) return;
        float cw = clipCards.get(pr.card).width();
        boolean fast = Math.abs(pr.vx) > 1.1f && Math.signum(pr.vx) == Math.signum(a.dx);
        a.dxFrom = a.dx;
        a.dxT = System.nanoTime();
        if (Math.abs(a.dx) > cw * 0.36f || fast) {
            a.flying = true;
            a.dxTo = Math.signum(a.dx == 0 ? pr.vx : a.dx) * cw * 1.3f;
            postDelayed(() -> { if (clipMode && l != null) l.onClip(CLIP_DEL, cl); }, (long) FLY_MS);
        } else a.dxTo = 0;
        invalidate();
    }

    /** Ближайшая к пальцу граница между знаками в поле перевода. */
    private int trIndexAt(float x) {
        textPaint(th.stripBold, stripH * 0.36f, regular);
        if (x <= trTx) return trStart;
        int best = trStart + trVis.length();
        float prev = trTx;
        int prevI = 0;
        for (int i = 1; i <= trVis.length(); i++) {
            if (i < trVis.length() && Character.isLowSurrogate(trVis.charAt(i))) continue;
            float xi = trTx + tp.measureText(trVis, 0, i);
            if (x < xi) { best = trStart + (x - prev < xi - x ? prevI : i); break; }
            prev = xi;
            prevI = i;
        }
        return Math.min(best, trText.length());
    }

    private void drawTranslate(Canvas c, float w, float cy) {
        long now = System.nanoTime();
        float chip = trChip();
        int soft = (th.stripText & 0x00FFFFFF) | 0x1F000000;
        // язык: значок и код; пока идёт перевод, обводка мерцает
        p.setShader(null);
        p.setColor(soft);
        // рамку запоминаем в свои переменные: значок перевода рисуется через тот же rf и портил его
        float cl = 6 * dp, ct = stripH * 0.16f, cr = chip, cb = stripH * 0.84f, ch = cb - ct;
        rf.set(cl, ct, cr, cb);
        c.drawRoundRect(rf, ch / 2f, ch / 2f, p);
        if (trBusy) {
            float a = 0.5f + 0.5f * (float) Math.sin(now / 1e9 * 9);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * dp);
            p.setColor((th.stripBold & 0x00FFFFFF) | ((int) (90 + 120 * a) << 24));
            rf.set(cl, ct, cr, cb);
            c.drawRoundRect(rf, ch / 2f, ch / 2f, p);
            p.setStyle(Paint.Style.FILL);
        }
        icon(c, ICON_TRANSLATE, cl + ch * 0.62f, cy, stripH * 0.46f, th.stripBold);
        textPaint(th.stripBold, stripH * 0.34f, medium);
        tp.clearShadowLayer();
        center(c, fit(trLang, cr - cl - ch * 1.25f), (cl + ch * 1.15f + cr) / 2f, cy);
        // поле: что набрано, курсор мигает
        float fl = chip + 8 * dp, fr = w - stripH * 1.0f;
        trClearX = trText.length() > 0 ? fr - stripH * 0.5f : -1;
        rf.set(fl, stripH * 0.14f, fr, stripH * 0.86f);
        p.setColor(soft);
        c.drawRoundRect(rf, 10 * dp, 10 * dp, p);
        boolean empty = trText.length() == 0;
        String shown = trNote != null ? trNote : empty ? "Текст для перевода" : trText;
        textPaint(trNote != null || empty ? th.hint : th.stripBold, stripH * 0.36f, regular);
        tp.clearShadowLayer();
        tp.setTextAlign(Paint.Align.LEFT);
        float max = fr - fl - 22 * dp - (trClearX > 0 ? stripH * 0.6f : 0);
        float tx = fl + 11 * dp, ty = cy - (tp.ascent() + tp.descent()) / 2f;
        float cx = tx;
        if (trNote != null || empty) {
            c.drawText(fit(shown, max), tx, ty, tp);
            trVis = ""; trStart = 0; trTx = tx;
        } else {
            // окно вокруг курсора: курсор ушёл левее видимого или правее, окно едет за ним
            int car = trCaret;
            if (car < trStart) trStart = Math.max(0, car - 4);
            float ell = tp.measureText("…");
            while (trStart < car && tp.measureText(trText, trStart, car) > max - (trStart > 0 ? ell : 0) - 4 * dp) trStart++;
            if (trStart > 0 && tp.measureText(trText, 0, car) <= max - 4 * dp) trStart = 0;
            float x0 = tx;
            if (trStart > 0) { c.drawText("…", tx, ty, tp); x0 += ell; }
            String rest = trText.substring(trStart);
            float room = max - (x0 - tx);
            int k = tp.breakText(rest, true, room, null);
            trVis = rest.substring(0, k);
            if (k < rest.length()) {                          // правее не влезло: многоточие
                int k2 = tp.breakText(rest, true, Math.max(0, room - ell), null);
                k2 = Math.max(k2, Math.min(rest.length(), car - trStart));
                trVis = rest.substring(0, k2);
                c.drawText(trVis + "…", x0, ty, tp);
            } else c.drawText(trVis, x0, ty, tp);
            trTx = x0;
            cx = x0 + tp.measureText(trText, trStart, Math.min(car, trStart + trVis.length())) + 0.5f * dp;
        }
        if (trNote == null && caretOn()) {
            p.setColor(th.stripBold);
            c.drawRect(cx, cy - stripH * 0.2f, cx + 1.6f * dp, cy + stripH * 0.2f, p);
        }
        tp.setTextAlign(Paint.Align.CENTER);
        if (trClearX > 0) icon(c, ICON_CLOSE, trClearX, cy, stripH * 0.3f, th.hint);
        icon(c, ICON_DONE, w - stripH * 0.52f, cy, stripH * 0.44f, th.stripBold);
        if (trBusy) postInvalidateOnAnimation(); else if (caretBlinks()) postInvalidateDelayed(530);
    }

    /**
     * Строка по ширине, с многоточием, если не влезла. Раньше отрезалось по одной букве с полным замером каждый раз:
     * на скопированном полотне в десятки тысяч знаков это тысячи замеров огромной строки на каждый кадр, и клавиатура
     * лагала, пока такой текст был в полосе или в буфере. Теперь меряется только начало (дальше всё равно не видно),
     * и место обрыва находит один `breakText`.
     */
    private String fit(String s, float max) {
        boolean more = s.length() > FIT_HEAD;
        if (more) s = s.substring(0, FIT_HEAD);
        if (!more && tp.measureText(s) <= max) return s;
        int k = tp.breakText(s, true, Math.max(0, max - tp.measureText("…")), null);
        if (k >= s.length() && !more) return s;
        if (k > 0 && k < s.length() && Character.isHighSurrogate(s.charAt(k - 1))) k--;   // эмодзи не режем пополам
        return s.substring(0, Math.max(1, k)) + "…";
    }

    private static final int FIT_HEAD = 300;           // знаков: шире полосы или карточки строка не бывает

    /** Начало текста одной строкой: огромный текст целиком не переписывается. */
    private static String head(String s, int n) {
        return (s.length() > n ? s.substring(0, n) : s).replace('\n', ' ').replace('\r', ' ').trim();
    }

    // ── нажатие, увеличенная буква и окно долгого нажатия ──────────────────

    /** Подсветка нажатия поверх клавиши; после отпускания она гаснет за 160 мс, а не пропадает. */
    private void overlay(Canvas c, Layout.Key k, float a) {
        if (a <= 0) return;
        float rad = radius(k);
        p.setShader(null);
        int col = th.pressed;
        p.setColor((col & 0x00FFFFFF) | ((int) ((col >>> 24) * a) << 24));
        c.drawRoundRect(k.r, rad, rad, p);
    }

    private void bubbleBox(Canvas c, RectF r, int color) {
        float rad = Math.min(th.radius * 1.3f * dp, r.width() / 2f);
        p.setShader(null);
        p.setColor(0x44000000);
        rf.set(r.left, r.top + 2 * dp, r.right, r.bottom + 2 * dp);
        c.drawRoundRect(rf, rad, rad, p);
        p.setColor(color);
        c.drawRoundRect(r, rad, rad, p);
        if (th.gloss) gloss(c, r, rad);
        if (th.border != 0) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp); p.setColor(th.border);
            c.drawRoundRect(r, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** Свайп по стиранию: над клавишей сколько слов уйдёт. */
    private void drawWordsBubble(Canvas c, Press pr) {
        Layout.Key k = pr.key;
        float bw = keyH * 1.5f, bh = keyH * 0.9f;
        float left = Math.max(2 * dp, Math.min(getWidth() - bw - 2 * dp, pr.x - bw / 2f));
        float t = Math.max(0, k.r.top - bh - 4 * dp);
        RectF b = new RectF(left, t, left + bw, t + bh);
        bubbleBox(c, b, th.popup);
        icon(c, ICON_DEL, b.left + bh * 0.55f, b.centerY(), bh * 0.42f, th.popupText);
        textPaint(th.popupText, bh * 0.42f, medium);
        tp.clearShadowLayer();
        center(c, "×" + pr.words, b.left + bw * 0.66f, b.centerY());
    }

    /** Буква над пальцем: выскакивает с лёгкой пружиной. */
    private void drawPreview(Canvas c, Press pr) {
        Layout.Key k = pr.key;
        float bw = Math.max(k.r.width() * 1.25f, keyH * 0.9f), bh = keyH * 1.25f;
        float left = Math.max(2 * dp, Math.min(getWidth() - bw - 2 * dp, k.r.centerX() - bw / 2f));
        float t = Math.max(0, k.r.top - bh - 2 * dp);
        float g = (System.nanoTime() - pr.t0) / 1e6f / 120f;
        float sc = 0.72f + 0.28f * Ui.outBack(g, 1.8f);
        int save = c.save();
        c.scale(sc, sc, left + bw / 2f, t + bh);
        RectF b = new RectF(left, t, left + bw, t + bh);
        bubbleBox(c, b, th.popup);
        String s = shift > 0 && k.isLetter() ? k.text.toUpperCase() : k.text;
        textPaint(th.popupText, bh * 0.5f, regular);
        center(c, s, b.centerX(), b.centerY());
        c.restoreToCount(save);
        if (g < 1) postInvalidateOnAnimation();
    }

    private void drawPopup(Canvas c, Press pr) {
        long now = System.nanoTime();
        float g = (now - pr.popT) / 1e6f / 170f;
        float sc = 0.78f + 0.22f * Ui.outBack(g, 1.7f);
        int save = c.save();
        c.scale(sc, sc, pr.key.r.centerX(), pr.pop.bottom);            // раскрывается от клавиши
        bubbleBox(c, pr.pop, th.popup);
        float cw = pr.pop.width() / pr.items.length;
        // выделение не прыгает, а переезжает к варианту под пальцем
        float target = pr.pop.left + pr.sel * cw;
        float dt = pr.selT == 0 ? 0 : Math.min(48, (now - pr.selT) / 1e6f);
        pr.selT = now;
        pr.selX = pr.selX < 0 ? target : pr.selX + (target - pr.selX) * (1 - (float) Math.pow(0.82, dt / 4f));
        boolean sliding = Math.abs(target - pr.selX) > 0.5f;
        p.setShader(null);
        p.setColor(th.popupSel);
        rf.set(pr.selX + 3 * dp, pr.pop.top + 4 * dp, pr.selX + cw - 3 * dp, pr.pop.bottom - 4 * dp);
        c.drawRoundRect(rf, th.radius * dp, th.radius * dp, p);
        for (int i = 0; i < pr.items.length; i++) {
            float x0 = pr.pop.left + i * cw;
            textPaint(i == pr.sel ? th.popupSelText : th.popupText, keyH * 0.42f, regular);
            tp.clearShadowLayer();
            String s = shift > 0 ? pr.items[i].toUpperCase() : pr.items[i];
            center(c, s, x0 + cw / 2f, pr.pop.centerY());
        }
        c.restoreToCount(save);
        if (g < 1 || sliding) postInvalidateOnAnimation();
    }

    /**
     * Варианты долгого нажатия. Главный встаёт над пальцем и выбран сразу: подсказка с угла клавиши, а у
     * коротких списков без неё средний ("< { [" на скобке). Остальные по очереди справа и слева, как у
     * клавиатуры Android, а у края экрана все уходят в ту сторону, где есть место.
     */
    private void openPopup(Press pr) {
        Layout.Key k = pr.key;
        List<String> it = new ArrayList<String>();
        if (k.hint != null) it.add(k.hint);
        if (k.alts != null) for (String a : k.alts) it.add(a);
        if (it.isEmpty()) return;
        int n = it.size();
        float cw = Math.max(k.r.width(), keyH * 0.75f), h = keyH * 1.05f, cx = k.r.centerX();
        String[] items = new String[n];
        int main;
        if (k.hint == null && n <= 3) {                        // как задано, по центру на среднем
            for (int i = 0; i < n; i++) items[i] = it.get(i);
            main = n / 2;
        } else {
            int roomR = Math.max(0, (int) ((getWidth() - 2 * dp - cx - cw / 2f) / cw));
            int roomL = Math.max(0, (int) ((cx - cw / 2f - 2 * dp) / cw));
            int[] col = new int[n];
            int r = 0, l = 0;
            for (int i = 1; i < n; i++) {
                boolean right = i % 2 == 1;
                if (right && r >= roomR) right = false;
                if (!right && l >= roomL) right = r < roomR || l >= r;
                col[i] = right ? ++r : -(++l);
            }
            for (int i = 0; i < n; i++) items[col[i] + l] = it.get(i);
            main = l;
        }
        pr.items = items;
        float w = cw * n;
        float left = Math.max(2 * dp, Math.min(getWidth() - w - 2 * dp, cx - cw / 2f - main * cw));
        float t = Math.max(0, k.r.top - h - 2 * dp);
        pr.pop.set(left, t, left + w, t + h);
        pr.sel = pr.selBase = main;
        pr.popX = pr.x;
        pr.popT = System.nanoTime();
        pr.selX = -1;
        pr.selT = 0;
        invalidate();
    }

    // ── эмодзи: все разделы одной лентой, вкладки снизу прыгают к разделу ───

    private static final String[] SECTIONS = { "Недавние", "Смайлы", "Люди", "Природа", "Еда", "Спорт", "Транспорт", "Предметы", "Символы" };
    private float[] secTop = new float[0];
    private float contentH;
    private float flingV;                    // точек в мс, плюс: лента едет вверх
    private long flingT;
    private float scrollTo = -1, scrollFrom;
    private long scrollT;

    private float gridTop() { return top; }
    private float barTop() { return getHeight() - keyH * 0.95f; }
    private int cols() { return land ? Math.max(8, Math.round(boxW() / (keyH * 1.2f))) : 8; }
    private float emX() { return land ? boxL() : 0; }                 // левый край сетки эмодзи
    private float cell() { return (land ? boxW() : getWidth()) / (float) cols(); }
    private float headH() { return cell() * 0.46f; }

    private String[] recentArr = new String[0];

    /** Раздел ленты; недавние держатся готовым массивом (раньше новый массив на каждом кадре прокрутки). */
    private String[] section(int i) {
        if (i > 0) return Emoji.CATS[i - 1];
        if (recent == null) return recentArr;
        if (recentArr.length != recent.size() || (recentArr.length > 0 && !recentArr[0].equals(recent.get(0)))) recentArr = recent.toArray(new String[0]);
        return recentArr;
    }

    private void measureSections() {
        int n = Emoji.CATS.length + 1;
        if (secTop.length != n) secTop = new float[n];
        float y = 0, cell = cell();
        for (int i = 0; i < n; i++) {
            secTop[i] = y;
            int cnt = section(i).length;
            if (cnt == 0) continue;                 // пустые недавние места не занимают
            y += headH() + ((cnt + cols() - 1) / cols()) * cell;
        }
        contentH = y;
    }

    private float maxScroll() { return Math.max(0, contentH - (barTop() - gridTop())); }

    private int currentSection() {
        int cur = 0;
        for (int i = 0; i < secTop.length; i++) if (section(i).length > 0 && secTop[i] <= emojiScroll + cell() * 0.5f) cur = i;
        return cur;
    }

    /** Докрутка: пружинный переход к разделу или бросок с замедлением. true, пока лента едет. */
    private boolean stepScroll() {
        long now = System.nanoTime();
        if (scrollTo >= 0) {
            float t = (now - scrollT) / 1e6f / 300f;
            emojiScroll = Ui.lerp(scrollFrom, scrollTo, Ui.outCubic(t));
            if (t >= 1) { emojiScroll = scrollTo; scrollTo = -1; return false; }
            return true;
        }
        if (flingV == 0) return false;
        float dt = Math.min(48, (now - flingT) / 1e6f);
        flingT = now;
        emojiScroll += flingV * dt;
        flingV *= (float) Math.pow(GLIDE, dt);
        float max = maxScroll();
        if (emojiScroll < 0) { emojiScroll = 0; flingV = 0; }
        if (emojiScroll > max) { emojiScroll = max; flingV = 0; }
        if (Math.abs(flingV) < 0.02f) flingV = 0;
        return flingV != 0;
    }

    private float tabX = -1;                 // где сейчас подсветка раздела
    private long tabT;
    private String popEmoji;                 // нажатое эмодзи вспыхивает и улетает вверх
    private float popEX, popEY;
    private long popET;

    private void drawEmoji(Canvas c) {
        measureSections();
        boolean moving = stepScroll();
        float w = getWidth(), cell = cell();
        float gt = gridTop(), bt = barTop();
        int save = c.save();
        rf.set(0, gt, w, bt);
        c.clipRect(rf);
        float rise = Ui.outCubic((System.nanoTime() - emojiT) / 1e6f / 200f);     // при открытии лента поднимается
        if (rise < 1) { c.translate(0, (1 - rise) * 26 * dp); moving = true; }
        for (int si = 0; si < secTop.length; si++) {
            String[] list = section(si);
            if (list.length == 0) continue;
            float y0 = gt + secTop[si] - emojiScroll;
            float y1 = y0 + headH() + ((list.length + cols() - 1) / cols()) * cell;
            if (y1 < gt || y0 > bt) continue;
            textPaint(th.hint, headH() * 0.5f, medium);
            tp.clearShadowLayer();
            tp.setTextAlign(Paint.Align.LEFT);
            c.drawText(SECTIONS[si], emX() + 12 * dp, y0 + headH() * 0.7f, tp);
            tp.setTextAlign(Paint.Align.CENTER);
            textPaint(0xFF000000, cell * 0.6f, regular);
            tp.clearShadowLayer();
            float off = -(tp.ascent() + tp.descent()) / 2f, rowsTop = y0 + headH();
            int cols = cols(), r0 = Math.max(0, (int) ((gt - cell - rowsTop) / cell)), r1 = (int) ((bt + cell - rowsTop) / cell) + 1;
            for (int i = r0 * cols; i < list.length && i < r1 * cols; i++) {        // только видимые ряды
                float y = rowsTop + (i / cols) * cell + cell / 2f;
                c.drawText(list[i], emX() + (i % cols) * cell + cell / 2f, y + off, tp);
            }
        }
        c.restoreToCount(save);
        // нажатое эмодзи вспыхивает: растёт и улетает вверх, тая
        if (popEmoji != null) {
            float k = (System.nanoTime() - popET) / 1e6f / 300f;
            if (k >= 1) popEmoji = null;
            else {
                float e = Ui.outCubic(k);
                textPaint(0xFF000000, cell * 0.62f * (1 + 0.9f * e), regular);
                tp.clearShadowLayer();
                tp.setAlpha(Math.round(255 * (1 - k)));
                center(c, popEmoji, popEX, popEY - e * 18 * dp);
                tp.setAlpha(255);
                moving = true;
            }
        }
        // нижняя полоса: буквы, разделы, стереть
        float bh = getHeight() - bt;
        int tabs = Emoji.ICONS.length + 3;          // поиск, гифки, недавние, разделы
        float bw = w / (tabs + 3);                 // буквы и стереть в полторы клетки
        p.setShader(null);
        p.setColor(th.fn);
        rf.set(0, bt, w, getHeight());
        c.drawRect(rf, p);
        textPaint(th.fnText, bh * 0.32f, medium);
        center(c, abc, bw * 0.75f, bt + bh / 2f);
        int cur = currentSection() + 2;
        // подсветка раздела переезжает за лентой, а не прыгает
        float tx = bw * 1.5f + cur * bw + bw / 2f;
        long tn = System.nanoTime();
        float tdt = tabT == 0 ? 0 : Math.min(48, (tn - tabT) / 1e6f);
        tabT = tn;
        tabX = tabX < 0 ? tx : tabX + (tx - tabX) * (1 - (float) Math.pow(0.8, tdt / 4f));
        if (Math.abs(tx - tabX) > 0.5f) moving = true;
        p.setColor(th.pressed);
        rf.set(tabX - bw / 2f + 2 * dp, bt + 4 * dp, tabX + bw / 2f - 2 * dp, getHeight() - 4 * dp);
        c.drawRoundRect(rf, 8 * dp, 8 * dp, p);
        for (int i = 0; i < tabs; i++) {
            float x = bw * 1.5f + i * bw + bw / 2f;
            if (i == 0) icon(c, ICON_SEARCH, x, bt + bh / 2f, bh * 0.4f, th.fnText);
            else if (i == 1) { textPaint(th.fnText, bh * 0.3f, medium); tp.clearShadowLayer(); tp.setFakeBoldText(true); center(c, "GIF", x, bt + bh / 2f); tp.setFakeBoldText(false); }
            else if (i == 2) icon(c, ICON_CLOCK, x, bt + bh / 2f, bh * 0.42f, th.fnText);
            else { textPaint(0xFF000000, bh * 0.42f, regular); tp.clearShadowLayer(); center(c, Emoji.ICONS[i - 3], x, bt + bh / 2f); }
        }
        icon(c, ICON_DEL, w - bw * 0.75f, bt + bh / 2f, bh * 0.42f, th.fnText);
        if (moving) postInvalidateOnAnimation();
    }

    /** -1 буквы, -2 стереть, -3 поиск, -4 гифки, иначе номер раздела (0 недавние). */
    private int barCell(float x) {
        float w = getWidth();
        int tabs = Emoji.ICONS.length + 3;
        float bw = w / (tabs + 3);
        if (x < bw * 1.5f) return -1;
        if (x > w - bw * 1.5f) return -2;
        int i = (int) ((x - bw * 1.5f) / bw);
        return i == 0 ? -3 : i == 1 ? -4 : i - 2;
    }

    private String emojiAt(float x, float y) {
        float cell = cell(), yy = y - gridTop() + emojiScroll;
        int col = (int) Math.floor((x - emX()) / cell);
        if (col < 0 || col >= cols()) return null;
        for (int si = secTop.length - 1; si >= 0; si--) {
            String[] list = section(si);
            if (list.length == 0 || yy < secTop[si]) continue;
            float local = yy - secTop[si] - headH();
            if (local < 0) return null;
            int i = (int) (local / cell) * cols() + col;
            return i < list.length ? list[i] : null;
        }
        return null;
    }

    private void jumpTo(int section) {
        measureSections();
        if (section < 0 || section >= secTop.length || section(section).length == 0) return;
        flingV = 0;
        scrollFrom = emojiScroll;
        scrollTo = Math.min(secTop[section], maxScroll());
        scrollT = System.nanoTime();
        invalidate();
    }

    private static final Layout.Key EMOJI_DEL = new Layout.Key(Layout.Key.DEL, null, null, null, null, 1f);

    // ── касания ──────────────────────────────────────────────────────────────

    private Layout.Key hit(float x, float y) {
        if (layout == null) return null;
        int ri = 0;
        float yb = top, sc = rowScale();
        for (int i = 0; i < layout.rows.size(); i++) {
            yb += layout.heights.get(i) * keyH * sc;
            ri = i;
            if (y < yb) break;
        }
        Layout.Key best = null;
        float bd = Float.MAX_VALUE;
        for (Layout.Key k : layout.rows.get(ri)) {
            float d = Math.abs(x - k.r.centerX()) - k.r.width() / 2f;
            if (d < bd) { bd = d; best = k; }
        }
        return best;
    }

    // ── обучение: касания по сценарию (TourView) и где что на экране ──

    /** Касание пальцем из сценария: 0 опустился, 2 ведёт, 1 поднялся. Идёт тем же путём, что настоящее. */
    void demoTouch(int action, float x, float y) {
        if (action == 0) down(0, x, y); else if (action == 2) move(0, x, y); else up(0, x, y);
    }

    /** Места клавиш до первой отрисовки: сценарию они нужны сразу. */
    void ensurePlaced() { if (layout != null && getWidth() > 0) place(); }

    float stripCenter() { return stripH / 2f; }

    /** Середина подсказки 0, 1, 2 по ширине (для обучения). */
    private float cellMid(int i) { float l0 = cellsLeft(); return l0 + (cellsRight() - l0) / 3f * (i + 0.5f); }
    float cellCenter(int i) { return sX() + cellMid(i); }

    /** Где в доке кнопка (середина по ширине), -1: её нет. */
    float dockCenter(int tool) {
        dockLayout(sW(), chipText != null || chipThumb != null ? chipK() : 0);
        for (int i = 0; i < dockTool.length; i++) if (dockTool[i] == tool) return sX() + dockX[i];
        return -1;
    }

    /** Где фишка свежей вставки (раскрытая), пусто: её нет. */
    RectF chipRect() {
        if (chipText == null && chipThumb == null) return new RectF();
        dockLayout(sW(), chipK());
        return new RectF(pill);
    }

    /**
     * Клавиатуру спрятали посреди нажатия (система не прислала ни отпускания, ни отмены): все нажатия
     * отпускаются, подсветка и повтор стирания не остаются висеть до следующего раза.
     */
    void resetTouches() {
        for (Press pr : presses.values()) {
            stopTasks(pr);
            fxUp(pr.fx);
            if (pr.key != null && pr.key.type == Layout.Key.DEL && pr.cursor) l.onDeleteSwipeEnd(0);
        }
        presses.clear();
        fades.clear();
        fxs.clear();
        sparks.clear();
        pressKey = null;
        hot = -1;
        invalidate();
    }

    private static void track(Press pr, long now, float y) {
        int i = pr.hn % pr.ht.length;
        pr.ht[i] = now;
        pr.hy[i] = y;
        pr.hn++;
    }

    /**
     * Скорость броска (точек в мс, в сторону прокрутки) по следу пальца за последние 100 мс, как у Android.
     * Раньше бралась по последнему рывку между двумя событиями: на отпускании палец замедляется, и бросок
     * выходил вялым. Палец остановился перед отпусканием: броска нет.
     */
    private static float flingVelocity(Press pr, long now) {
        int n = Math.min(pr.hn, pr.ht.length);
        if (n < 2) return 0;
        int last = (pr.hn - 1) % pr.ht.length;
        long tl = pr.ht[last];
        if (now - tl > 60_000_000L) return 0;
        int old = last;
        for (int k = 1; k < n; k++) {
            int i = (last - k + pr.ht.length) % pr.ht.length;
            if (tl - pr.ht[i] > 100_000_000L) break;
            old = i;
        }
        long dt = tl - pr.ht[old];
        if (dt < 8_000_000L) return 0;
        float v = (pr.hy[old] - pr.hy[last]) / (dt / 1e6f);
        return Math.max(-14f, Math.min(14f, v));
    }

    // замедление броска за миллисекунду: как обычная прокрутка iPhone; раньше 0,9965, и лента вставала вдвое раньше
    private static final double GLIDE = 0.998;

    private static float edgeDist(RectF r, float x, float y) {
        float dx = Math.max(Math.max(r.left - x, 0), x - r.right), dy = Math.max(Math.max(r.top - y, 0), y - r.bottom);
        return (float) Math.hypot(dx, dy);
    }

    /**
     * Куда метил палец: место касания, а у края буквы ещё и словарь (`Aim`): из соседних букв берётся та,
     * что вероятнее продолжает набранное. В середине клавиши и в незнакомом словарю слове только место касания.
     */
    private Layout.Key aim(float x, float y) {
        Layout.Key g = hit(x, y);
        if (g == null || !g.isLetter() || l == null || layout == null || unitPx <= 0) return g;
        if (!layout.id.equals("ru") && !layout.id.equals("uk") && !layout.id.equals("en")) return g;
        String pre = l.aimPrefix();
        Aim.Prior prior = pre == null ? null : l.aimPrior();
        Touch touch = l.touch();
        if (prior == null && touch == null) return g;
        int n = 0, gi = -1;
        for (List<Layout.Key> row : layout.rows) for (Layout.Key k : row) {
            if (!k.isLetter() || n >= aimKeys.length) continue;
            float cw = k.r.width() + 2 * gapX, ch = k.r.height() + 2 * gapY;
            if (Math.abs(x - k.r.centerX()) >= cw || Math.abs(y - k.r.centerY()) >= ch) continue;
            aimKeys[n] = k;
            aimChars[n] = Character.toLowerCase(k.text.charAt(0));
            aimDx[n] = (x - k.r.centerX()) / unitPx;
            aimDy[n] = (y - k.r.centerY()) / unitPx;
            if (k == g) gi = n;
            n++;
        }
        float gx = (x - g.r.centerX()) / (g.r.width() + 2 * gapX), gy = (y - g.r.centerY()) / (g.r.height() + 2 * gapY);
        int pick = Aim.pick(pre, aimChars, aimDx, aimDy, n, gi, gx, gy, prior, touch);
        return pick >= 0 ? aimKeys[pick] : g;
    }

    private final Layout.Key[] aimKeys = new Layout.Key[12];
    private final char[] aimChars = new char[12];
    private final float[] aimDx = new float[12], aimDy = new float[12];

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (l == null) return false;                      // образец без слушателя не нажимается
        touchAt = e.getEventTime();
        int a = e.getActionMasked();
        if (a == 0 || a == 5) {                       // DOWN, POINTER_DOWN
            int i = e.getActionIndex();
            down(e.getPointerId(i), e.getX(i), e.getY(i));
        } else if (a == 2) {                          // MOVE
            for (int i = 0; i < e.getPointerCount(); i++) move(e.getPointerId(i), e.getX(i), e.getY(i));
        } else if (a == 1 || a == 6) {                // UP, POINTER_UP
            int i = e.getActionIndex();
            up(e.getPointerId(i), e.getX(i), e.getY(i));
        } else if (a == 3) {                          // CANCEL
            for (Press pr : presses.values()) {
                stopTasks(pr);
                fxUp(pr.fx);
                if (pr.key != null && pr.key.type == Layout.Key.DEL && pr.cursor) l.onDeleteSwipeEnd(0);   // отмена: выделение снимается
            }
            presses.clear();
            long now = System.nanoTime();
            for (CardAnim c : cardAnims.values()) if (!c.flying && c.dx != 0) { c.dxFrom = c.dx; c.dxTo = 0; c.dxT = now; }
            pressKey = null;
            if (hot >= 0) hotUp = now;
            invalidate();
        }
        return true;
    }

    // ── кнопка "Забыть": выплывает из подсказки с выученным словом по долгому нажатию ──

    private int forgetCell = -1;
    private long forgetT;
    private final RectF forgetR = new RectF();

    // ── очистка буфера: первое нажатие превращает корзину в красную кнопку "Очистить", второе чистит ──

    private static final float CLEAR_HOLD = 3000f, CLEAR_GROW = 260f, CLEAR_FOLD = 230f;
    private long clearT, clearOffT;
    private boolean clearOn;
    private float clearOffE, clearOffText;
    private final float[] clearSt = new float[3];

    /** on: корзина вырастает в "Очистить"; off: сворачивается обратно (animate = false: сразу, без анимации). */
    void armClear(boolean on) { armClear(on, true); }

    void armClear(boolean on, boolean animate) {
        long now = System.nanoTime();
        if (on) {
            // нажали, пока капсула сворачивалась: раскрывается с того места, где была, а не с нуля
            float e0 = clearShape(now)[0], lo = 0, hi = 0.5f;
            for (int i = 0; i < 18 && e0 > 0; i++) { float m = (lo + hi) / 2; if (Ui.outBack(m, 1.4f) < e0) lo = m; else hi = m; }
            clearOn = true; clearT = now - (long) (lo * CLEAR_GROW * 1e6f); clearOffT = 0;
        }
        else {
            float[] cs = clearShape(now);
            clearOn = false;
            clearOffT = animate && cs[1] > 0.004f ? now : 0;
            clearOffE = cs[0]; clearOffText = cs[2];
        }
        invalidate();
    }

    private boolean clearArmedNow() { return clearOn && (System.nanoTime() - clearT) / 1e6f < CLEAR_HOLD; }

    private static float smooth(float t) { t = Ui.clamp(t); return t * t * (3 - 2 * t); }

    /**
     * Кнопка очистки сейчас: [ширина 0..1 (при раскрытии с перелётом), заливка 0..1, надпись 0..1]. Не подтвердили
     * за 3 с, подтвердили или ушли: капсула сворачивается обратно в корзину, а не пропадает разом (пользователь:
     * "без анимации возвращается резко обратно").
     */
    private float[] clearShape(long now) {
        float e = 0, bg = 0, tx = 0;
        if (clearOn) {
            float ms = (now - clearT) / 1e6f;
            if (ms < CLEAR_HOLD) {
                float k = Math.min(1, ms / CLEAR_GROW);
                e = Ui.outBack(k, 1.4f);
                bg = Ui.outCubic(Math.min(1, k * 1.6f));
                tx = Ui.clamp((e - 0.35f) / 0.65f);
            } else {
                float k = (ms - CLEAR_HOLD) / CLEAR_FOLD;
                if (k >= 1) clearOn = false;
                else { float f = 1 - smooth(k); e = f; bg = f; tx = Ui.clamp(1 - k * 2.4f); }
            }
        } else if (clearOffT != 0) {
            float k = (now - clearOffT) / 1e6f / CLEAR_FOLD;
            if (k >= 1) clearOffT = 0;
            else { float f = 1 - smooth(k); e = clearOffE * f; bg = f; tx = clearOffText * Ui.clamp(1 - k * 2.4f); }
        }
        clearSt[0] = e; clearSt[1] = bg; clearSt[2] = tx;
        return clearSt;
    }

    /** Нужен ли следующий кадр: капсула растёт или сворачивается; пока держится, будим себя к концу ожидания. */
    private boolean clearMoving(long now) {
        if (clearOffT != 0) return true;
        if (!clearOn) return false;
        float ms = (now - clearT) / 1e6f;
        if (ms < CLEAR_GROW || ms >= CLEAR_HOLD) return true;
        postInvalidateDelayed((long) (CLEAR_HOLD - ms) + 1);
        return false;
    }

    private float clearPillWidth() {
        float h = stripH * 0.66f;
        textPaint(0xFFFFFFFF, stripH * 0.36f, medium);
        return tp.measureText("Очистить") + h * 0.62f + h * 0.95f;
    }

    private float clearPillLeft(float w) { return w - 8 * dp - clearPillWidth(); }

    /**
     * Капсула растёт из корзины влево, корзина остаётся на своём месте: второй раз жмут туда же.
     * e: ширина, bg: красная заливка (корзина белеет вместе с ней), tx: надпись. trash: корзину видно и без капсулы.
     */
    private void drawClearPill(Canvas c, float w, float cy, float e, float bg, float tx, boolean trash) {
        float h = stripH * 0.66f, bw = clearPillWidth(), right = w - 8 * dp;
        float left = right - (h + (bw - h) * Math.max(0, e));
        p.setShader(null);
        p.setColor((Math.round(0xFF * Ui.clamp(bg)) << 24) | 0xD9473D);
        rf.set(left, cy - h / 2f, right, cy + h / 2f);
        c.drawRoundRect(rf, h / 2f, h / 2f, p);
        float icx = w - stripH * 0.6f;
        // корзина: из цвета полосы в белый вместе с заливкой и обратно; размер тоже перетекает
        float ic = Ui.lerp(stripH * 0.5f, h * 0.62f, Ui.clamp(bg));
        int ink = Ui.mix(th.stripText, 0xFFFFFFFF, bg);
        if (!trash) ink = (ink & 0x00FFFFFF) | (Math.round((ink >>> 24) * Ui.clamp(bg)) << 24);   // после очистки корзины нет: тает
        icon(c, ICON_TRASH, icx, cy, ic, ink);
        if (tx <= 0) return;
        textPaint(0xFFFFFFFF, stripH * 0.36f, medium);
        tp.clearShadowLayer();
        tp.setAlpha(Math.round(255 * Ui.clamp(tx)));
        c.save();
        c.clipRect(left, 0, icx - ic / 2f - 2 * dp, stripH);
        tp.setTextAlign(Paint.Align.RIGHT);
        float fm = (tp.descent() + tp.ascent()) / 2f;
        c.drawText("Очистить", icx - ic / 2f - h * 0.22f, cy - fm, tp);
        tp.setTextAlign(Paint.Align.CENTER);
        c.restore();
        tp.setAlpha(255);
    }

    void showForget(int cell) { forgetCell = cell; forgetT = System.nanoTime(); doneT = 0; invalidate(); }
    void hideForget() { if (forgetCell >= 0 && doneT == 0) { forgetCell = -1; invalidate(); } }
    boolean forgetShown() { return forgetCell >= 0 && doneT == 0; }

    private long doneT;                          // когда забыли: кнопка на миг показывает галочку и тает сама
    private static final float DONE_MS = 900f;

    /** Забыто: кнопка становится "Забыто" с галочкой и тает; полоса под ней сразу работает как обычно. */
    void forgotDone() {
        if (forgetCell < 0) return;
        doneR.set(forgetRect());                     // место замирает: подсказки под кнопкой сейчас сменятся
        doneT = System.nanoTime();
        invalidate();
    }
    private final RectF doneR = new RectF();

    /** Где кнопка встанет: по середине подсказки, но не за краем полосы. */
    private RectF forgetRect() {
        float w = sW(), h = stripH * 0.66f;
        textPaint(0xFFFFFFFF, stripH * 0.36f, medium);
        float bw = tp.measureText("Забыть") + h * 0.62f + h * 0.95f;
        float cx = cellMid(forgetCell), m = 8 * dp;
        cx = Math.max(m + bw / 2f, Math.min(w - m - bw / 2f, cx));
        forgetR.set(cx - bw / 2f, (stripH - h) / 2f, cx + bw / 2f, (stripH + h) / 2f);
        return forgetR;
    }

    /** Середина кнопки "Забыть" (для обучения), -1: её нет. */
    float forgetCenter() { return forgetCell < 0 ? -1 : sX() + forgetRect().centerX(); }

    private void drawForget(Canvas c) {
        float k = Math.min(1, (System.nanoTime() - forgetT) / 1e6f / 280f);
        float e = Ui.outBack(k, 1.6f), a = Ui.outCubic(Math.min(1, k * 1.6f));
        float dk = doneT == 0 ? 0 : (System.nanoTime() - doneT) / 1e6f / DONE_MS;
        if (dk >= 1) { forgetCell = -1; doneT = 0; return; }
        if (doneT != 0) a *= 1 - Ui.outCubic(Math.max(0, (dk - 0.55f) / 0.45f));     // постояла и растаяла
        RectF r = doneT != 0 ? doneR : forgetRect();
        float cx = doneT != 0 ? r.centerX() : cellMid(forgetCell), bx = cx + (r.centerX() - cx) * e, sc = 0.45f + 0.55f * e;
        int save = c.save();
        c.translate(bx, r.centerY());
        c.scale(sc, sc);
        float hw = r.width() / 2f, hh = r.height() / 2f;
        rf.set(-hw, -hh, hw, hh);
        p.setShader(null);
        p.setColor((Math.round(0xFF * a) << 24) | (doneT != 0 ? 0x3E8E5A : 0xD9473D));
        c.drawRoundRect(rf, hh, hh, p);
        float ic = r.height() * 0.62f;
        icon(c, doneT != 0 ? ICON_DONE : ICON_TRASH, -hw + hh * 0.55f + ic / 2f, 0, ic, (Math.round(0xFF * a) << 24) | 0xFFFFFF);
        textPaint((Math.round(0xFF * a) << 24) | 0xFFFFFF, stripH * 0.36f, medium);
        tp.clearShadowLayer();
        tp.setTextAlign(Paint.Align.LEFT);
        c.drawText(doneT != 0 ? "Забыто" : "Забыть", -hw + hh * 0.55f + ic + hh * 0.3f, -(tp.ascent() + tp.descent()) / 2f, tp);
        tp.setTextAlign(Paint.Align.CENTER);
        c.restoreToCount(save);
        if (k < 1 || doneT != 0) postInvalidateOnAnimation();
    }

    private void down(int id, float x, float y) {
        Press pr = new Press();
        pr.x0 = pr.x = x; pr.y0 = pr.y = y; pr.cursorX = x;
        pr.t0 = System.nanoTime();
        track(pr, pr.t0, y);
        if (y >= stripH) hideForget();                    // нажали клавишу: кнопка "Забыть" уходит
        if (y < stripH) {
            pr.strip = true;
            presses.put(id, pr);
            final int cell = stripCell(x - sX());
            if (cell >= 0) {
                final Press fp = pr;
                pr.longTask = () -> { fp.longDone = true; l.onStripLong(cell); };
                postDelayed(pr.longTask, longDelay + 170);
            }
            hot = stripHot(x - sX());
            hotT = System.nanoTime();
            hotUp = 0;
            if (hot >= 0) invalidate();
            return;
        }
        if (picker != null || clipMode || gifMode) {
            pr.panel = true;
            pr.cursorX = y;
            pr.lastX = x;
            if (gifMode) { pr.stopFling = Math.abs(gifFling) > 0.3f; gifFling = 0; }
            if (clipMode) pr.stopFling = Math.abs(clipFling) > 0.3f;
            presses.put(id, pr);
            if (clipMode && y >= top) {
                clipFling = 0;
                pr.card = clipCardAt(x, y);
                if (pr.card >= 0 && clipMenu < 0) { pressKey = clipItems.get(pr.card).key; pressT = System.nanoTime(); relKey = null; invalidate(); }
                final Press fp = pr;
                pr.longTask = () -> {
                    if (fp.card >= 0 && fp.card < clipItems.size() && !fp.cursor && !fp.swipe && clipMenu < 0) {
                        fp.longDone = true;
                        clipMenu = fp.card;
                        menuT = System.nanoTime();
                        relKey = pressKey; relT = menuT; pressKey = null;
                        l.onTool(TOOL_TICK);
                        invalidate();
                    }
                };
                postDelayed(pr.longTask, 420);
            }
            return;
        }
        if (emoji) {
            if (y >= barTop()) {
                pr.bar = true;
                pr.cell = barCell(x);
                if (pr.cell == -2) { l.onKeyDown(EMOJI_DEL); startRepeat(pr, EMOJI_DEL); }
            } else {
                pr.emojiGrid = true;
                pr.cursorX = y;                      // прошлое положение пальца по высоте
                pr.stopFling = Math.abs(flingV) > 0.3f || scrollTo >= 0;
                flingV = 0;                          // палец остановил ленту
                scrollTo = -1;
            }
            presses.put(id, pr);
            return;
        }
        // быстрый набор двумя пальцами: прошлая буква вводится, как только опустился следующий палец
        for (Integer other : new ArrayList<Integer>(presses.keySet())) {
            Press o = presses.get(other);
            if (o.key != null && o.key.type == Layout.Key.CHAR && o.items == null && !o.longDone) {
                stopTasks(o);
                emit(o);
                fxUp(o.fx);
                fades.add(new Object[] { o.key, System.nanoTime() });
                presses.remove(other);
            }
        }
        pr.key = aim(x, y);
        if (pr.key == null) return;
        presses.put(id, pr);
        pr.fx = fxDown(pr.key, x, y);
        l.onKeyDown(pr.key);
        final Press fp = pr;
        if (pr.key.type == Layout.Key.DEL) { startRepeat(pr, pr.key); }
        else if (pr.key.type == Layout.Key.SHIFT) { /* срабатывает при нажатии */ }
        else {
            boolean hold = pr.key.hint != null || pr.key.alts != null || pr.key.emojiOnHold
                    || pr.key.type == Layout.Key.SPACE || pr.key.type == Layout.Key.LANG;
            if (hold) {
                pr.longTask = () -> {
                    if (fp.cursor) return;
                    fp.longDone = true;
                    if (fp.key.emojiOnHold || fp.key.type == Layout.Key.SPACE || fp.key.type == Layout.Key.LANG) l.onLongPress(fp.key);
                    else openPopup(fp);
                    invalidate();
                };
                postDelayed(pr.longTask, longDelay);
            }
        }
        invalidate();
    }

    private void startRepeat(final Press pr, final Layout.Key k) {
        pr.key = pr.key == null ? k : pr.key;
        pr.repeatTask = new Runnable() {
            int n;
            public void run() {
                // держат долго: после полутора секунд по знаку стирается по слову, как на iPhone
                if (holdWords && n >= 32 && k.type == Layout.Key.DEL && !emoji) { l.onTool(TOOL_DEL_WORDS + 1); n++; postDelayed(this, 230); return; }
                l.onDeleteRepeat();
                n++;
                postDelayed(this, n < 6 ? 75 : 40);
            }
        };
        postDelayed(pr.repeatTask, 380);
    }

    private void stopTasks(Press pr) {
        if (pr.longTask != null) removeCallbacks(pr.longTask);
        if (pr.repeatTask != null) removeCallbacks(pr.repeatTask);
        pr.longTask = pr.repeatTask = null;
    }

    private void move(int id, float x, float y) {
        Press pr = presses.get(id);
        if (pr == null) return;
        long now = System.nanoTime();
        pr.x = x; pr.y = y;
        if (pr.strip) {                                  // увёл палец с кнопки полосы: подсветка гаснет
            if (hot >= 0 && hotUp == 0 && Math.abs(x - pr.x0) > 30 * dp) { hotUp = now; invalidate(); }
            return;
        }
        track(pr, now, y);
        if (pr.panel && gifMode) {
            if (pr.y0 < gifGridTop() - 2 * dp) {                 // ряд тем листается вбок
                if (!pr.cursor && Math.abs(x - pr.x0) > 6 * dp) pr.cursor = true;
                if (pr.cursor) { gifChipScroll += pr.lastX - x; invalidate(); }
                pr.lastX = x;
                return;
            }
            if (Math.abs(pr.y0 - y) > 6 * dp || pr.cursor) {
                pr.cursor = true;
                gifScroll = Math.max(0, Math.min(gifMax(), gifScroll + pr.cursorX - y));
                invalidate();
            }
            pr.cursorX = y;
            pr.tm = now;
            return;
        }
        if (pr.panel && picker != null) {                    // длинный список языков листается
            if (Math.abs(pr.y0 - y) > 6 * dp || pr.cursor) {
                pr.cursor = true;
                pickerScroll = Math.max(0, Math.min(pickerMax(), pickerScroll + pr.cursorX - y));
                invalidate();
            }
            pr.cursorX = y;
            return;
        }
        if (pr.panel) {
            if (clipMode) {
                float dx = x - pr.x0;
                // вбок по карточке: смахивание (закреплённые только через меню, чтобы не потерять случайно)
                if (!pr.cursor && !pr.swipe && pr.card >= 0 && pr.card < clipItems.size() && clipMenu < 0 && !clipItems.get(pr.card).pinned
                        && Math.abs(dx) > 12 * dp && Math.abs(dx) > Math.abs(y - pr.y0) * 1.3f) {
                    pr.swipe = true;
                    stopTasks(pr);
                    pr.lastX = x;
                    pr.tm = now;
                    if (pressKey != null) { relKey = pressKey; relT = now; pressKey = null; }
                }
                if (pr.swipe) {
                    CardAnim a = cardAnims.get(clipItems.get(pr.card).key);
                    if (a != null) { a.dxT = 0; a.dx = dx; }
                    float dt = Math.max(1, (now - pr.tm) / 1e6f);
                    pr.vx = 0.6f * ((x - pr.lastX) / dt) + 0.4f * pr.vx;
                    pr.lastX = x;
                    pr.tm = now;
                    invalidate();
                    return;
                }
                if (Math.abs(pr.y0 - y) > 6 * dp || pr.cursor) {
                    if (!pr.cursor) {                            // ведут пальцем: не долгое нажатие и не нажатие
                        stopTasks(pr);
                        if (pressKey != null) { relKey = pressKey; relT = now; pressKey = null; }
                    }
                    pr.cursor = true;
                    clipScroll = Math.max(0, Math.min(clipMax(), clipScroll + pr.cursorX - y));
                    invalidate();
                }
            }
            pr.cursorX = y;
            pr.tm = now;
            return;
        }
        if (pr.emojiGrid) {
            float dy = pr.cursorX - y;                       // палец вверх: лента вверх
            if (Math.abs(pr.y0 - y) > 6 * dp || pr.cursor) {
                pr.cursor = true;
                emojiScroll = Math.max(0, Math.min(maxScroll(), emojiScroll + dy));
                invalidate();
            }
            pr.cursorX = y;
            pr.tm = now;
            return;
        }
        if (pr.key == null || pr.strip || pr.bar) return;
        if (pr.items != null) {
            // от главного варианта на столько клеток, на сколько сдвинулся палец
            float cwp = pr.pop.width() / pr.items.length;
            int sel = pr.selBase + (int) Math.floor((x - pr.popX) / cwp + 0.5f);
            sel = Math.max(0, Math.min(pr.items.length - 1, sel));
            if (sel != pr.sel) { pr.sel = sel; invalidate(); }
            return;
        }
        if (pr.key.type == Layout.Key.DEL) {
            float dx = pr.x0 - x;                            // свайп влево: целые слова, чем дальше, тем больше
            if (!pr.cursor && dx > 22 * dp) { pr.cursor = true; stopTasks(pr); }
            if (pr.cursor) {
                int n = dx < 22 * dp ? 0 : 1 + (int) ((dx - 22 * dp) / (34 * dp));
                if (n != pr.words) { pr.words = n; l.onDeleteSwipe(n); invalidate(); }
            }
            return;
        }
        if ((pr.key.type == Layout.Key.SPACE || pr.key.type == Layout.Key.LANG) && !pr.cursor && pr.longTask != null && Math.hypot(x - pr.x0, y - pr.y0) > 6 * dp) {
            removeCallbacks(pr.longTask);                   // палец поехал: это курсор, а не долгое нажатие (выбор клавиатур)
            pr.longTask = null;
        }
        if (pr.key.type == Layout.Key.SPACE) {
            // Курсор трогается не с места: сначала палец уходит вбок на 16 dp (дрогнувший при нажатии палец
            // пробел не съедает), на этой границе сразу шаг, дальше шаг на каждые 11 dp.
            float step = 11 * dp, dx = x - pr.x0;
            if (!pr.cursor && Math.abs(dx) > 16 * dp && Math.abs(dx) > Math.abs(y - pr.y0) * 1.2f) {
                pr.cursor = true;
                stopTasks(pr);
                l.onCursor(dx > 0 ? 1 : -1);
                pr.cursorX = x;
            }
            if (pr.cursor) {
                int steps = (int) ((x - pr.cursorX) / step);
                if (steps != 0) { l.onCursor(steps); pr.cursorX += steps * step; }
            }
            return;
        }
        if (pr.key.type == Layout.Key.CHAR && !pr.longDone) {
            Layout.Key k = hit(x, y);
            // На соседнюю клавишу только явным движением: палец ушёл от своей дальше 10 dp, как у Gboard. Иначе
            // дрогнувший или скатившийся при отпускании палец печатал соседнюю букву.
            if (k != null && k != pr.key && k.type == Layout.Key.CHAR && y >= top && edgeDist(pr.key.r, x, y) > 10 * dp) {
                stopTasks(pr);
                fxUp(pr.fx);
                pr.key = k;
                pr.fx = fxDown(k, x, y);
                pr.x0 = x; pr.y0 = y;
                pr.t0 = now;
                final Press fp = pr;
                if (k.hint != null || k.alts != null || k.emojiOnHold) {
                    pr.longTask = () -> { fp.longDone = true; if (fp.key.emojiOnHold) l.onLongPress(fp.key); else openPopup(fp); invalidate(); };
                    postDelayed(pr.longTask, longDelay);
                }
                invalidate();
            }
        }
    }

    private void up(int id, float x, float y) {
        Press pr = presses.remove(id);
        if (pr == null) return;
        stopTasks(pr);
        if (pr.strip) {
            if (hot >= 0) { hotUp = System.nanoTime(); invalidate(); }
            if (!pr.longDone && Math.abs(x - pr.x0) < 30 * dp && y < stripH + 10 * dp) stripTap(pr.x0 - sX());
        } else if (pr.panel) {
            if (clipMode && pr.swipe) finishSwipe(pr);
            else {
                float fv = pr.cursor ? flingVelocity(pr, System.nanoTime()) : 0;
                if (clipMode && Math.abs(fv) > 0.1f) {
                    clipFling = fv;
                    clipFlingT = System.nanoTime();
                    invalidate();
                }
                if (gifMode && pr.y0 >= gifGridTop() - 2 * dp && Math.abs(fv) > 0.1f) {
                    gifFling = fv;
                    gifFlingT = System.nanoTime();
                    invalidate();
                }
                if (!pr.cursor && !pr.longDone && !pr.stopFling) panelTap(x, y);
            }
            if (pressKey != null) { relKey = pressKey; relT = System.nanoTime(); pressKey = null; invalidate(); }
        } else if (pr.bar) {
            if (pr.cell == -1) l.onEmojiBack();
            else if (pr.cell == -3) l.onTool(TOOL_ES);
            else if (pr.cell == -4) l.onTool(TOOL_GIF);
            else if (pr.cell >= 0 && pr.cell < Emoji.ICONS.length + 1) { l.onTool(TOOL_TICK); jumpTo(pr.cell); }
        } else if (pr.emojiGrid) {
            if (!pr.cursor && !pr.stopFling) {
                String em = emojiAt(x, y);
                if (em != null) { popEmoji = em; popEX = x; popEY = y; popET = System.nanoTime(); invalidate(); l.onText(em); }
            } else {
                float fv = flingVelocity(pr, System.nanoTime());
                if (Math.abs(fv) > 0.1f) { flingV = fv; flingT = System.nanoTime(); invalidate(); }   // отпустили на ходу: лента катится дальше
            }
        } else if (pr.key != null && pr.key.type == Layout.Key.DEL && pr.cursor) {
            l.onDeleteSwipeEnd(Math.min(40, pr.words));
            fades.add(new Object[] { pr.key, System.nanoTime() });
            fxUp(pr.fx);
        } else if (pr.key != null) {
            fxUp(pr.fx);
            if (pr.items != null) l.onText(pr.items[pr.sel]);
            else if ((!pr.longDone || (pr.key.type == Layout.Key.CHAR && !pr.key.emojiOnHold)) && !pr.cursor && pr.key.type != Layout.Key.DEL && pr.key.type != Layout.Key.SHIFT) emit(pr);   // долгое нажатие без вариантов печатает саму букву
            fades.add(new Object[] { pr.key, System.nanoTime() });
        }
        invalidate();
    }

    private void panelTap(float x, float y) {
        float w = getWidth();
        if (gifMode) { if (y >= top) gifTap(x, y); return; }
        if (picker != null) {
            for (int i = 0; i < picker.length && y >= top; i++) {
                pickerCell(i, rf);
                rf.offset(0, -pickerScroll);
                rf.inset(-3 * dp, -3 * dp);
                if (rf.contains(x, y)) { l.onTool(TOOL_TR_PICK + i); return; }
            }
            return;
        }
        if (y >= top) clipTap(x, y);
    }

    /** Подсказка под пальцем, если полоса сейчас показывает слова; иначе -1. */
    private int stripCell(float x) {
        if (cells == null || flashing() || picker != null || clipMode || gifMode || esOn || trOn) return -1;
        float w = sW();
        if (cellTools && x < cellsLeft()) return -1;
        int cell = (int) ((x - cellsLeft()) / ((cellsRight() - cellsLeft()) / 3f));
        if (wide && cell == 2) cell = 1;
        return cell >= 0 && cell < 3 && cells[cell] != null ? cell : -1;
    }

    private void stripTap(float x) {
        float w = sW();
        if (flashing()) { flashUntil = System.currentTimeMillis(); invalidate(); return; }     // нажатие убирает надпись
        if (forgetCell >= 0 && doneT != 0) { forgetCell = -1; doneT = 0; invalidate(); }   // "Забыто" не мешает: нажатие идёт как обычно
        if (forgetCell >= 0) {                                               // кнопка "Забыть": нажатие мимо её убирает
            RectF r = forgetRect();
            boolean hit = x >= r.left - 6 * dp && x <= r.right + 6 * dp;
            if (hit) l.onTool(TOOL_FORGET);              // забылось: кнопка сама станет "Забыто" (forgotDone)
            hideForget();                                // мимо или не вышло: просто уходит
            return;
        }

        if (picker != null) { l.onTool(TOOL_TR_LANG); return; }              // нажатие в полосу закрывает выбор
        if (clipMode) {
            if (x < stripH * 1.4f) l.onTool(TOOL_CLIP_BACK);
            else if (hasRecent() && (x > w - stripH * 1.4f || (clearArmedNow() && x > clearPillLeft(w) - 6 * dp))) l.onTool(TOOL_CLIP_CLEAR);
            return;
        }
        if (gifMode) {
            if (x < stripH * 1.2f) l.onTool(TOOL_GIF_BACK); else l.onTool(TOOL_GIF_SEARCH);
            return;
        }
        if (esOn && esGif) {
            if (x < stripH * 0.95f) l.onTool(TOOL_ES_BACK);
            else if (x > w - stripH * 1.25f) l.onTool(TOOL_GS_GO);
            return;
        }
        if (esOn) {
            if (x < stripH * 0.95f) { l.onTool(TOOL_ES_BACK); return; }
            float x0 = esBoxRight(w) + 6 * dp, cell = stripH * 0.95f;
            if (x >= x0) {
                int i = (int) ((x - x0) / cell);
                if (i < esFound.size() && x0 + (i + 1) * cell <= w) l.onTool(TOOL_ES_PICK + i);
            }
            return;
        }
        if (trOn) {
            if (x < trChip() + 4 * dp) l.onTool(TOOL_TR_LANG);
            else if (x > w - stripH * 1.1f) l.onTool(TOOL_TR_CLOSE);
            else if (trClearX > 0 && Math.abs(x - trClearX) < stripH * 0.5f) l.onTool(TOOL_TR_CLEAR);
            else if (trText.length() > 0) l.onTool(TOOL_TR_AT + trIndexAt(x));   // курсор туда, куда ткнули
            return;
        }
        if (cells == null) {
            int i = dockAt(x, w);
            int t = i == 10 ? TOOL_CHIP : dockTool[i];
            if (t == TOOL_FIX && fixState == 1) return;                      // проверка уже идёт
            l.onTool(t == TOOL_FIX && fixState == 2 ? TOOL_FIX_UNDO : t);
            return;
        }
        if (cellTools && x < cellsLeft()) { l.onTool(TOOL_DOCK); return; }
        int cell = (int) ((x - cellsLeft()) / ((cellsRight() - cellsLeft()) / 3f));
        if (cell >= 0 && cell < 3 && cells[cell] != null) l.onStrip(cell);
    }

}
