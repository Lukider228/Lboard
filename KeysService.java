package dev.lukider.lboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.inputmethodservice.InputMethodService;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.net.Uri;
import android.view.inputmethod.InputContentInfo;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Клавиатура: служба ввода. Набираемое слово держится "составляемым" (подчёркнутым, как у Gboard),
 * поэтому подсказку можно подставить вместо него, а автоисправление срабатывает на пробеле и знаках.
 * Стереть сразу после исправления возвращает набранное и запоминает это слово как своё.
 */
public class KeysService extends InputMethodService implements KeyboardView.Listener {

    // значения констант Android (вшиваются компилятором, поэтому свои)
    private static final int KEYCODE_DEL = 67, KEYCODE_ENTER = 66, DPAD_LEFT = 21, DPAD_RIGHT = 22;
    private static final int CLASS_MASK = 0xf, CLASS_TEXT = 1, CLASS_NUMBER = 2, CLASS_PHONE = 3, CLASS_DATETIME = 4;
    private static final int VAR_MASK = 0xff0, VAR_URI = 0x10, VAR_EMAIL = 0x20, VAR_PASSWORD = 0x80, VAR_VISIBLE_PASSWORD = 0x90,
            VAR_WEB_EDIT = 0xa0, VAR_WEB_EMAIL = 0xd0, VAR_WEB_PASSWORD = 0xe0, VAR_NUMBER_PASSWORD = 0x10;
    private static final int FLAG_AUTO_CORRECT = 0x8000, FLAG_MULTI_LINE = 0x20000, FLAG_NO_SUGGESTIONS = 0x80000;
    private static final int IME_NO_ENTER_ACTION = 0x40000000, IME_NO_LEARNING = 0x1000000;
    private static final int EFFECT_TICK = 2;
    private static final int RULE_NONE = 0, RULE_END = 1, RULE_INSIDE = 2;
    private static final int USAGE_MEDIA = 1, CONTENT_SONIFICATION = 4;
    private static final int CAP_CHARACTERS = 0x1000, CAP_WORDS = 0x2000, CAP_SENTENCES = 0x4000;
    static final float[] VOLUME = { 0.35f, 0.6f, 0.9f };
    private static final int FLAG_NEW_TASK = 0x10000000, FLAG_CLEAR_TOP = 0x04000000, FLAG_SINGLE_TOP = 0x20000000;
    private static final int RECENT_MAX = 48;

    private KeyboardView view;
    private SharedPreferences prefs;
    private Layout ru, uk, en, sym1, sym2, num, phone;
    private volatile Dict dictRu, dictUk, dictEn;
    private volatile Next nextRu, nextUk, nextEn;
    private volatile Phrases phRu, phUk, phEn;                   // хвост фразы (своя модель), грузится при включённом
    private boolean optPhrase, phLoading, optForms = true;
    private int phLearned;                    // подсказка следующего слова
    private boolean nextShown, dockForced, optNext;
    private int nextLearned;
    private long typedAt;                                           // когда набрана последняя буква (фишка буфера важнее подсказок, пока не печатали)
    // слово, на которое поставили курсор руками: варианты исправления в полосе, набор внутри слова без составления
    private String around;
    private int aroundBefore, aroundAfter;
    private boolean aroundFix;
    private int foreignLogged;                       // журнал: чужое составляемое замечено (один раз за запуск)
    private String lostWord, lostPkg;               // слово, оборванное в onFinishInput (см. onStartInputView)
    private long lostAt;
    final Runnable aroundTask = this::lookAround;
    private long cursorTick;
    // "Исправить": идёт ли правка, что вернуть
    private boolean fixBusy;
    private int fixSeq;
    private String[] fixUndo;                                        // было, стало
    private final Runnable fixClear = () -> { fixUndo = null; if (view != null) view.setFix(0); };
    private volatile boolean ukLoading;
    private final List<String> langs = new ArrayList<String>();       // включённые раскладки по порядку
    private String lang = "ru";
    private int shift;
    private long lastShift, lastSpace;
    private final StringBuilder word = new StringBuilder();
    private EditorInfo ei;
    private boolean pass, noSugg, noAuto, noLearn, letters = true, autoSpace, keepSpace, shiftManual;
    /** Пробел только что закончил исправленное слово: второй пробел следом не нужен (как у Gboard). */
    private boolean fixSpace;
    private String undoFrom, undoTo, undoSep, ruleUndone;
    private String[] cellWords;
    private int typedCell = -1, ruleCell = -1;
    private boolean optBrackets;
    private boolean optAuto, optSugg, optVibro, optDot, optCaps, optCapsDot, optRules, optSound, optPairs;
    private boolean optRulesIn;                 // сокращения срабатывают и внутри слов ("корабля" -> "корабл:ahegao:")
    private float soundVol = 0.6f;
    private String pairOpen;                    // пара " или *, которую поставили мы: закрывающий знак перешагивается
    private SoundPool pool;
    private final int[] sounds = new int[4];
    private boolean digitsRow;
    private Bitmap photo;
    private int photoV = -1;

    private List<Rules.Item> rules = new ArrayList<Rules.Item>();
    private long rulesMod = -1, rulesCheck;
    private Vibrator vib;
    private final List<String> recent = new ArrayList<String>();
    // Подбор слов на длинных словах занимает до 25 мс: считаем в фоне, клавиши не ждут.
    // Последний результат помнится, и пробел берёт его, а не считает заново.
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile String lastWord;
    private volatile Dict.Result lastResult;

    // переводчик: набранное копится здесь, а в поле стоит перевод (составляемым текстом, чтобы менять его целиком)
    private boolean tr, trBusy, trEnter;
    private final StringBuilder trBuf = new StringBuilder();
    private int trCur;                                 // курсор в набранном для перевода

    /** Вставка в окно перевода у курсора. */
    private void trIns(String s) {
        trCur = Math.max(0, Math.min(trCur, trBuf.length()));
        trBuf.insert(trCur, s);
        trCur += s.length();
    }
    private String trTo = "en", trFor, trNote;
    // готовые переводы предложений: последние 80
    private final java.util.LinkedHashMap<String, String> trCache = new java.util.LinkedHashMap<String, String>(96, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, String> e) { return size() > 80; }
    };
    private int trSeq;
    private final ExecutorService net = Executors.newSingleThreadExecutor();

    // Текст перед курсором клавиатура помнит сама: каждый запрос к полю ждёт приложение (в Discord это
    // десятки миллисекунд), а на пробеле их было три. Своё знание сбрасывается, когда курсор увели
    // (извещение не сходится с нашими правками), и тогда текст спрашивается у поля один раз.
    private final StringBuilder tail = new StringBuilder();     // зафиксированное перед курсором, без составляемого
    private boolean tailOk, hasSel;
    private int expCursor = -1, composeLen;                    // где курсор по нашим правкам; длина составляемого в поле

    // поиск эмодзи: запрос копится здесь, клавиши обычные, найденное в полосе
    private boolean es;
    private final StringBuilder esBuf = new StringBuilder();
    private EmojiSearch emojiSearch;
    private List<String> esFound = new ArrayList<String>();

    // буфер обмена: история скопированного и свежий скриншот
    private ClipboardManager cm;
    private final List<String> clips = new ArrayList<String>();      // свежее первым
    private final List<String> pins = new ArrayList<String>();       // закреплённое: не вытесняется и не чистится
    private String lastClip;                                         // скопированное последним (для фишки)
    private long clipAt;                                             // когда скопировано последнее
    private long clearArmed;                                         // очистка недавнего: со второго нажатия
    // файлы (скриншоты, история буфера) читаются и пишутся здесь, не в потоке клавиатуры
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile boolean shotBusy;
    private long shotId = -1;                                        // какой снимок галереи уже показан
    private volatile String want;                                    // слово, для которого нужны подсказки
    // куда попал палец на каждой букве набранного слова (в ширинах клавиши), NaN: буква не с клавиши
    private final float[] wtx = new float[48], wty = new float[48];
    private boolean tapped;
    private String chipUsed;                                         // что уже вставили из фишки
    private File shotFile;
    private long shotMod, shotLook;
    private String shotDone;                                         // скриншот, который уже вставили
    private Bitmap shotThumb;
    private boolean optClips, optShot, shotWarned;
    private volatile boolean shotLogged;
    private static final int GRANT_READ = 1;
    static final int[] CLIPS_KEEP = { 10, 30, 50, 100 };            // "Сколько хранить" в настройках буфера
    private int clipsMax() { return CLIPS_KEEP[Look.pick(prefs, "clipsMax", 1, CLIPS_KEEP.length)]; }
    private final Runnable trTask = this::translateNow;

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("keys", 0);
        lang = prefs.getString("lang", "ru");
        ru = Layout.ru(); uk = Layout.uk(); en = Layout.en(); sym1 = Layout.sym1(); sym2 = Layout.sym2(); num = Layout.num(false); phone = Layout.num(true);
        try { vib = (Vibrator) getSystemService("vibrator"); } catch (Throwable ignored) { }
        Look.initRules(this);
        String r = prefs.getString("recent", "");
        for (String s : r.split("\n")) if (s.length() > 0) recent.add(s);
        importEmoji();
        loadClips();
        try {
            cm = (ClipboardManager) getSystemService("clipboard");
            if (cm != null) cm.addPrimaryClipChangedListener(this::captureClip);
        } catch (Throwable e) { log("буфер обмена недоступен: " + e); }
        new Thread(() -> {
            long t0 = System.currentTimeMillis();
            try { dictRu = new Dict("ru", Dict.joined(getAssets().open("ru.txt"), extra("ru")), ru.neighbors(), new File(getFilesDir(), "user-ru.txt")); }
            catch (Throwable e) { log("словарь ru не загрузился: " + e); }
            try { dictEn = new Dict("en", Dict.joined(getAssets().open("en.txt"), extra("en")), en.neighbors(), new File(getFilesDir(), "user-en.txt")); }
            catch (Throwable e) { log("словарь en не загрузился: " + e); }
            log("словари за " + (System.currentTimeMillis() - t0) + " мс");
            // редкие настоящие слова ("вводе"): их не исправляем на похожие частые. Грузятся следом.
            try { WordSet m = WordSet.load(getAssets().open("ru-more.txt")); if (dictRu != null) dictRu.setMore(m); }
            catch (Throwable e) { log("редкие ru не загрузились: " + e); }
            try { WordSet m = WordSet.load(getAssets().open("en-more.txt")); if (dictEn != null) dictEn.setMore(m); }
            catch (Throwable e) { log("редкие en не загрузились: " + e); }
            // все формы русских слов (1,5 млн, ~6 МБ): точно знаем, есть ли набранное слово, и чем исправлять редкие формы
            try { Lexicon lx = new Lexicon(getAssets().open("ru-forms.bin")); if (dictRu != null) dictRu.setLexicon(lx); }
            catch (Throwable e) { log("формы ru не загрузились: " + e); }
            log("со всеми словами за " + (System.currentTimeMillis() - t0) + " мс");
            try { nextRu = new Next(getAssets().open("ru-next.txt"), new File(getFilesDir(), "next-ru.txt")); }
            catch (Throwable e) { log("подсказки ru не загрузились: " + e); }
            try { nextEn = new Next(getAssets().open("en-next.txt"), new File(getFilesDir(), "next-en.txt")); }
            catch (Throwable e) { log("подсказки en не загрузились: " + e); }
            importWords();
        }).start();
    }

    /**
     * Свои слова и пары слов пользователя, положенные файлами в папку Lboard (words-import.txt: по слову
     * в строке; next-import.txt: "слово<таб>слово<таб>сколько"). Забираются один раз и переименовываются в .done.
     */
    private void importWords() {
        File wf = new File(Rules.DIR, "words-import.txt"), nf = new File(Rules.DIR, "next-import.txt");
        try {
            if (wf.exists()) {
                int n = 0;
                for (String line : readLines(wf)) {
                    String w = line.trim();
                    if (w.isEmpty()) continue;
                    Dict d = w.matches(".*[a-zA-Z].*") ? dictEn : w.matches(".*[іїєґІЇЄҐ].*") ? null : dictRu;
                    if (d != null) { d.learn(w, true); n++; }
                }
                wf.renameTo(new File(Rules.DIR, "words-import.txt.done"));
                log("свои слова: " + n);
            }
            if (nf.exists()) {
                int n = 0;
                for (String line : readLines(nf)) {
                    String[] p = line.split("\t");
                    if (p.length < 3) continue;
                    Next x = p[0].matches(".*[a-zA-Z].*") ? nextEn : nextRu;
                    int k = 1;
                    try { k = Math.min(20, Integer.parseInt(p[2].trim())); } catch (NumberFormatException ignored) { }
                    if (x != null) { for (int i = 0; i < k; i++) x.learn(p[0], p[1]); n++; }
                }
                nf.renameTo(new File(Rules.DIR, "next-import.txt.done"));
                if (nextRu != null) nextRu.save();
                if (nextEn != null) nextEn.save();
                log("свои пары слов: " + n);
            }
        } catch (Throwable e) { log("свои слова не забрались: " + e); }
    }

    private static List<String> readLines(File f) throws java.io.IOException {
        List<String> out = new ArrayList<String>();
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) out.add(line);
        r.close();
        return out;
    }

    /** Хвост фразы текущего языка; при первом обращении грузится в фоне (null, пока грузится или выключен). */
    private Phrases phrases() {
        if (!optPhrase) return null;
        Phrases ph = "en".equals(lang) ? phEn : "uk".equals(lang) ? phUk : phRu;
        if (ph == null && !phLoading) {
            phLoading = true;
            final String lg = "en".equals(lang) ? "en" : "uk".equals(lang) ? "uk" : "ru";
            new Thread(() -> {
                long t0 = System.currentTimeMillis();
                try {
                    Phrases x = new Phrases(getAssets().open(lg + "-tri.txt"), new File(getFilesDir(), "phrases-" + lg + ".txt"));
                    if (lg.equals("en")) phEn = x; else if (lg.equals("uk")) phUk = x; else phRu = x;
                    log("фразы " + lg + " за " + (System.currentTimeMillis() - t0) + " мс, своих " + x.learned());
                } catch (Throwable e) { log("фразы " + lg + ": " + e); }
                phLoading = false;
            }).start();
        }
        return ph;
    }

    /** Два слова перед курсором (ровно пробел после последнего): { прошлое, последнее }; прошлое может быть null. */
    private String[] lastTwo(String b) {
        String w = lastWordOf(b);
        if (w == null) return null;
        int cut = b.length() - 1 - w.length();
        String w0 = cut > 0 ? lastWordOf(b.substring(0, cut)) : null;
        return new String[] { w0, w };
    }

    /** Хвост фразы для полосы (от двух слов) или null. */
    private String phraseNow() {
        if (!optPhrase || pass || noLearn) return null;
        Phrases ph = phrases();
        Next nx = next();
        String[] two = lastTwo(before(80));
        if (ph == null || two == null) return null;
        List<String> t = ph.tail(two[0], two[1], nx == null ? null : nx.ctx(two[1]), 4);
        if (t.size() < 2) return null;
        String s = android.text.TextUtils.join(" ", t);
        return shift > 0 ? Character.toUpperCase(s.charAt(0)) + s.substring(1) : s;
    }

    private Next next() { return "en".equals(lang) ? nextEn : "uk".equals(lang) ? nextUk : nextRu; }

    @Override
    public View onCreateInputView() {
        view = new KeyboardView(this, this, false);
        // Корень: клавиатура и поверх её полосы ряд подсказок автозаполнения Android (виды рисует система)
        root = new android.widget.FrameLayout(this);
        root.addView(view, new android.widget.FrameLayout.LayoutParams(-1, -2));
        fillScroll = new android.widget.HorizontalScrollView(this);
        fillScroll.setHorizontalScrollBarEnabled(false);
        fillRow = new android.widget.LinearLayout(this);
        fillRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        fillRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        fillScroll.addView(fillRow, new android.view.ViewGroup.LayoutParams(-2, -1));
        fillScroll.setVisibility(View.GONE);
        root.addView(fillScroll, new android.widget.FrameLayout.LayoutParams(-1, 0));
        view.setOnNavColor(this::paintNav);
        applyPrefs();
        view.setRecent(recent);
        view.setLayout(letterLayout());
        if (tr) showTr();                          // вид пересоздан (поворот): окно перевода остаётся
        return root;
    }

    // ---- Автозаполнение Android (11+) в полосе ----
    // Без этого система рисует свой список сохранённого (номера, почта) поверх поля. Клавиатура, принявшая запрос,
    // показывает предложения сама: в полосе, или нигде, если в этом приложении автозаполнение выключено.
    private android.widget.FrameLayout root;
    private android.widget.HorizontalScrollView fillScroll;
    private android.widget.LinearLayout fillRow;
    private int fillGen;

    private String fillPkg() {
        EditorInfo ei = getCurrentInputEditorInfo();
        return ei == null || ei.packageName == null ? "" : ei.packageName;
    }

    public android.view.inputmethod.InlineSuggestionsRequest onCreateInlineSuggestionsRequest(android.os.Bundle ui) {
        if (view == null) return null;
        // запрос принимаем всегда: иначе Android рисует свой список поверх поля. Выключено: просто ничего не показываем
        int h = Math.max(1, view.stripPx() - (int) (8 * getResources().getDisplayMetrics().density));
        int w = Math.max(h * 2, view.stripWidth() > 0 ? view.stripWidth() : getResources().getDisplayMetrics().widthPixels);
        // стиль в том виде, что ждёт отрисовщик системы (androidx.autofill.inline, версия v1): без него чипы не рисуются
        float d = getResources().getDisplayMetrics().density;
        android.os.Bundle v1 = new android.os.Bundle();
        v1.putBoolean("style_v1", true);
        // плашка цветом служебных клавиш темы, текст цветом полосы: иначе система берёт свой вид
        android.os.Bundle chip = new android.os.Bundle();
        chip.putBoolean("view_style", true);
        chip.putInt("background_color", 0);                  // фон рисуем сами: скруглённая плашка под чипом
        chip.putIntArray("padding", new int[] { (int) (12 * d), 0, (int) (12 * d), 0 });
        v1.putBundle("chip_style", chip);
        android.os.Bundle title = new android.os.Bundle();
        title.putBoolean("text_view_style", true);
        title.putInt("text_color", 0xFF000000 | view.fillText());
        title.putFloat("text_size", 15f);
        v1.putBundle("title_style", title);
        android.os.Bundle icon = new android.os.Bundle();                // значок (человек, ключ) цветом акцента темы
        icon.putBoolean("image_view_style", true);
        icon.putParcelable("image_tint_list", android.content.res.ColorStateList.valueOf(0xFF000000 | view.fillAccent()));
        v1.putBundle("start_icon_style", icon);
        android.os.Bundle subt = new android.os.Bundle();
        subt.putBoolean("text_view_style", true);
        subt.putInt("text_color", 0xB0000000 | (view.fillText() & 0xFFFFFF));
        subt.putFloat("text_size", 12f);
        v1.putBundle("subtitle_style", subt);
        android.os.Bundle st = new android.os.Bundle();
        java.util.ArrayList<String> vs = new java.util.ArrayList<>();
        vs.add("androidx.autofill.inline.ui.version:v1");
        st.putStringArrayList("androidx.autofill.inline.ui.version:key", vs);
        st.putBundle("androidx.autofill.inline.ui.version:v1", v1);
        android.widget.inline.InlinePresentationSpec spec = new android.widget.inline.InlinePresentationSpec.Builder(
                new android.util.Size(h, h), new android.util.Size(w, h)).setStyle(st).build();
        return new android.view.inputmethod.InlineSuggestionsRequest.Builder(java.util.Collections.singletonList(spec))
                .setMaxSuggestionCount(6).build();
    }

    public boolean onInlineSuggestionsResponse(android.view.inputmethod.InlineSuggestionsResponse r) {
        final int gen = ++fillGen;
        final java.util.List<android.view.inputmethod.InlineSuggestion> list = r.getInlineSuggestions();
        String pkg = fillPkg();
        log("автозаполнение: " + (list == null ? 0 : list.size()) + " в " + pkg);
        if (list == null || list.isEmpty() || view == null) { hideFill(); return true; }
        rememberFillApp(pkg);
        if (!prefs.getBoolean("autofill", true) || !prefs.getBoolean("af:" + pkg, true)) { hideFill(); return true; }   // выключено: ничего
        final int h = Math.max(1, view.stripPx() - (int) (8 * getResources().getDisplayMetrics().density));
        // ширина задаётся числом: с WRAP_CONTENT система отдаёт чип шириной 0 (замер 20.12: 0x108), и его не видно.
        // Один-два чипа делят полосу, больше: по 45% ширины, ряд листается
        float dd = getResources().getDisplayMetrics().density;
        int sw = view.stripWidth(), gap = (int) (6 * dd);
        final int cw = list.size() <= 2 ? (sw - gap * (list.size() + 1)) / list.size() : (int) (sw * 0.45f);
        final View[] got = new View[list.size()];
        final int[] left = { list.size() };
        for (int i = 0; i < list.size(); i++) {
            final int at = i;
            try {
                list.get(i).inflate(this, new android.util.Size(cw, h), getMainExecutor(), v -> {
                    if (v != null) v.setZOrderedOnTop(true);       // поверхность чипа поверх окна, а не под ним
                    else log("автозаполнение: чип " + at + " не нарисовался");
                    got[at] = v;
                    if (--left[0] == 0 && gen == fillGen) showFill(got, cw, h);
                });
            } catch (Throwable e) {
                if (--left[0] == 0 && gen == fillGen) showFill(got, cw, h);
            }
        }
        return true;
    }

    private void showFill(View[] views, int w, int h) {
        if (fillRow == null || view == null || view.fillBlocked()) return;
        fillRow.removeAllViews();
        int gap = (int) (6 * getResources().getDisplayMetrics().density), n = 0;
        for (View v : views) {
            if (v == null) continue;
            // плашка как клавиша темы: скруглённая, цветом служебных; чип поверх неё прозрачный
            android.widget.FrameLayout pill = new android.widget.FrameLayout(this);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(0xFF000000 | view.fillChip());
            bg.setCornerRadius(h / 2f);
            pill.setBackground(bg);
            pill.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1));
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(w, h);
            lp.setMargins(gap, 0, 0, 0);
            fillRow.addView(pill, lp);
            n++;
        }
        if (n == 0) { hideFill(); return; }
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(view.stripWidth(), view.stripPx());
        lp.leftMargin = view.stripLeft();
        fillScroll.setLayoutParams(lp);
        fillScroll.scrollTo(0, 0);
        fillScroll.setVisibility(View.VISIBLE);
        view.setFillShown(true);
        final int cnt = n;
        fillRow.postDelayed(() -> {
            StringBuilder sb = new StringBuilder("автозаполнение: показано " + cnt + ", размеры");
            for (int i = 0; i < fillRow.getChildCount(); i++) { View c = fillRow.getChildAt(i); sb.append(' ').append(c.getWidth()).append('x').append(c.getHeight()); }
            sb.append(", ряд ").append(fillScroll.getWidth()).append('x').append(fillScroll.getHeight());
            log(sb.toString());
        }, 600);
    }

    private void hideFill() {
        if (fillScroll == null || fillScroll.getVisibility() != View.VISIBLE) return;
        fillScroll.setVisibility(View.GONE);
        fillRow.removeAllViews();
        if (view != null) view.setFillShown(false);
    }

    /** Приложения, где автозаполнение уже приходило: их список в настройках, у каждого свой выключатель. */
    private void rememberFillApp(String pkg) {
        if (pkg.isEmpty()) return;
        String seen = prefs.getString("afSeen", "");
        for (String p : seen.split(",")) if (p.equals(pkg)) return;
        prefs.edit().putString("afSeen", seen.isEmpty() ? pkg : seen + "," + pkg).apply();
    }

    @Override
    public boolean onEvaluateFullscreenMode() { return false; }

    private Layout letterLayout() {
        Layout l = "en".equals(lang) ? en : "uk".equals(lang) ? uk : ru;
        if (fieldComma == null) return l;
        Layout m = commaCache.get(l);                      // почта: "@" на месте запятой, адрес: "/"
        if (m == null || !fieldComma.equals(commaOf.get(l))) { m = l.withComma(fieldComma); commaCache.put(l, m); commaOf.put(l, fieldComma); }
        return m;
    }

    private String fieldComma;                              // знак вместо запятой в этом поле; null: запятая
    private final java.util.HashMap<Layout, Layout> commaCache = new java.util.HashMap<Layout, Layout>();
    private final java.util.HashMap<Layout, String> commaOf = new java.util.HashMap<Layout, String>();
    /** Современные слова языка (тикток, стрим, спс): нет файла — нет и дополнения. */
    private java.io.InputStream extra(String lang) {
        try { return getAssets().open(lang + "-extra.txt"); } catch (Throwable e) { return null; }
    }

    private Dict dict() {
        Dict d = "en".equals(lang) ? dictEn : "uk".equals(lang) ? dictUk : dictRu;
        if (d != null && d.formsOn != optForms) { d.formsOn = optForms; d.dropMemo(); }
        return d;
    }

    // Клавиши под пальцы (Touch): у каждой раскладки свои касания, файлы files/touch-<язык>.txt
    private final java.util.HashMap<String, Touch> touches = new java.util.HashMap<String, Touch>();
    private boolean optTouch;
    private int touchLearned;

    private Touch touchFor(String id) {
        Touch t = touches.get(id);
        if (t == null) { t = new Touch(new File(getFilesDir(), "touch-" + id + ".txt")); touches.put(id, t); }
        return t;
    }

    @Override
    public Touch touch() {
        if (!optTouch || pass || !letters || view == null || view.layout() == null) return null;
        String id = view.layout().id;
        return id.equals("ru") || id.equals("uk") || id.equals("en") ? touchFor(id) : null;
    }

    /** Слово осталось в тексте: касания его букв учат клавиши под пальцы (пароли и инкогнито не учат). */
    private void learnTouch(String typed, String fin, float[][] taps) {
        if (!optTouch || noLearn || view == null || view.layout() == null || taps[0] == null) return;
        Touch t = touch();
        if (t == null) return;
        t.learnWord(typed, fin, taps[0], taps[1], view.letterCenters());
        if (++touchLearned % 20 == 0) io.execute(t::save);
    }
    private String abcLabel() { return "en".equals(lang) ? "ABC" : "АБВ"; }
    private String langName() { return "en".equals(lang) ? "English" : "uk".equals(lang) ? "Українська" : "Русский"; }

    /** Украинский словарь грузится, только когда раскладку включили. */
    private void loadUk() {
        if (dictUk != null || ukLoading) return;
        ukLoading = true;
        new Thread(() -> {
            try {
                Dict d = new Dict("uk", Dict.joined(getAssets().open("uk.txt"), extra("uk")), Layout.uk().neighbors(), new File(getFilesDir(), "user-uk.txt"));
                d.setMore(WordSet.load(getAssets().open("uk-more.txt")));
                dictUk = d;
                nextUk = new Next(getAssets().open("uk-next.txt"), new File(getFilesDir(), "next-uk.txt"));
            } catch (Throwable e) { log("словарь uk не загрузился: " + e); }
            ukLoading = false;
        }).start();
    }
    private InputConnection ic() { return getCurrentInputConnection(); }

    private void applyPrefs() {
        optAuto = prefs.getBoolean("auto", true);
        boolean all = prefs.getBoolean("suggAll", true);     // общий выключатель "Подсказки" над четырьмя видами
        optSugg = all && prefs.getBoolean("sugg", true);
        optNext = all && prefs.getBoolean("next", true);
        optTouch = prefs.getBoolean("touch", true);
        Offline.init(getFilesDir(), prefs.getBoolean("offlineTr", true));
        optPhrase = all && prefs.getBoolean("phrase", true);
        optForms = all && prefs.getBoolean("forms", true);
        optVibro = prefs.getBoolean("vibro", true);
        optDot = prefs.getBoolean("dot", true);
        optCaps = prefs.getBoolean("caps", true);
        optCapsDot = prefs.getBoolean("capsDot", true);
        optPairs = prefs.getBoolean("pairs", true);
        optBrackets = prefs.getBoolean("brackets", true);
        soundVol = VOLUME[Look.pick(prefs, "soundVol", 1, VOLUME.length)];
        optClips = prefs.getBoolean("clips", true);
        optShot = prefs.getBoolean("shot", false);
        optRules = prefs.getBoolean("rules", true);
        optRulesIn = prefs.getBoolean("rulesIn", true);
        optSound = prefs.getBoolean("sound", false);
        if (optSound) initSounds();
        boolean d = Look.digits(prefs);
        if (d != digitsRow) { digitsRow = d; ru = Layout.ru(d); uk = Layout.uk(d); en = Layout.en(d); }
        langs.clear();
        for (String c : Look.langOrder(prefs)) if (Look.langOn(prefs, c)) { langs.add(c); if (c.equals("uk")) loadUk(); }
        if (langs.isEmpty()) langs.add("ru");
        if (!langs.contains(lang)) lang = langs.get(0);
        if (Look.usePhoto(prefs)) {
            int v = prefs.getInt("photoV", 0);
            if (v != photoV) { photo = Look.loadPhoto(this); photoV = v; }
        } else { photo = null; photoV = -1; }
        if (view != null) { Look.apply(view, prefs, photo); view.setAbc(abcLabel()); view.setSpaceLabel(langName()); }
        paintNav();
    }

    /** Полоса навигации под клавиатурой в цвет её низа (у фото: цвет нижнего края). */
    private void paintNav() {
        try { if (view != null && view.navColor() != 0) getWindow().getWindow().setNavigationBarColor(view.navColor()); } catch (Throwable ignored) { }
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        roomAt = 0;
        super.onStartInputView(info, restarting);
        ei = info;
        if (view == null) return;
        applyPrefs();
        warmSound();
        // Discord и браузер перезапускают поле посреди набора. Поле при этом держит слово составляемым, а наша
        // память о нём сбрасывалась: следующая буква начинала новое слово и заменяла им старые буквы
        // ("двое" -> "ое"). Поэтому составляемое в поле закрываем, а потом, если слово на месте, берём его снова.
        String was = word.toString();
        // Поле сменилось целиком (Discord пересоздаёт поиск после первой буквы): Android сначала зовёт
        // onFinishInput, и слово, оборванное там, подхватываем здесь, если это то же приложение и прошло мгновение.
        boolean lost = false;
        if (was.isEmpty() && lostWord != null && android.os.SystemClock.uptimeMillis() - lostAt < 1500
                && info.packageName != null && info.packageName.equals(lostPkg)) { was = lostWord; lost = true; }
        lostWord = null;
        InputConnection ic0 = ic();
        if (ic0 != null && (restarting || was.length() > 0) && !tr) ic0.finishComposingText();
        word.setLength(0);
        fixSpace = false;
        undoFrom = null; ruleUndone = null; autoSpace = false; shiftManual = false; pairOpen = null;
        around = null; aroundFix = false; nextShown = false; dockForced = false;
        checkFix();
        tailOk = false; setShown(""); hasSel = info.initialSelStart != info.initialSelEnd;
        expCursor = info.initialSelStart >= 0 && !hasSel ? info.initialSelStart : -1;
        // поле перезапустилось само (приложение поменяло текст): окно перевода не закрываем
        if (tr && !restarting) { tr = false; trSeq++; trBuf.setLength(0); trCur = 0; view.removeCallbacks(trTask); view.setTranslate(false, "", "", false, null); }
        int cls = info.inputType & CLASS_MASK, var = info.inputType & VAR_MASK;
        boolean text = cls == CLASS_TEXT;
        pass = (text && (var == VAR_PASSWORD || var == VAR_VISIBLE_PASSWORD || var == VAR_WEB_PASSWORD)) || (cls == CLASS_NUMBER && var == VAR_NUMBER_PASSWORD);
        noSugg = pass || !text || var == VAR_URI || var == VAR_EMAIL || var == VAR_WEB_EMAIL || (info.inputType & FLAG_NO_SUGGESTIONS) != 0;
        // Как у LatinIME: однострочные поля без просьбы об исправлении (поиск, имя) только подсказывают
        boolean flagAuto = (info.inputType & FLAG_AUTO_CORRECT) != 0, multi = (info.inputType & FLAG_MULTI_LINE) != 0;
        noAuto = noSugg || (var == VAR_WEB_EDIT && !flagAuto) || (!flagAuto && !multi);
        noLearn = pass || (info.imeOptions & IME_NO_LEARNING) != 0;      // инкогнито в браузере
        fieldComma = text && (var == VAR_EMAIL || var == VAR_WEB_EMAIL) ? "@" : text && var == VAR_URI ? "/" : null;
        if (cls == CLASS_NUMBER || cls == CLASS_DATETIME) { view.setLayout(num); letters = false; }
        else if (cls == CLASS_PHONE) { view.setLayout(phone); letters = false; }
        else { view.setLayout(letterLayout()); letters = true; }
        int action = info.imeOptions & 0xff;
        boolean noAction = (info.imeOptions & IME_NO_ENTER_ACTION) != 0;
        view.setEnter(!noAction && action >= 2 && action <= 7 ? action : KeyboardView.ENTER_NEWLINE);
        shift = 0;
        if ((restarting || lost) && was.length() > 0 && ic0 != null && letters && !tr && !pass && retake(ic0, was)) {
            word.append(was);
        }
        autoCap();
        refreshStrip();
        // поле открыли или приложение его перезапустило (Discord делает это и от нажатия в текст): извещения о
        // курсоре может не быть вовсе, поэтому слово под курсором смотрим сами
        if (word.length() == 0 && !hasSel) { view.removeCallbacks(aroundTask); view.postDelayed(aroundTask, 90); }
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        fillGen++;
        hideFill();
        lagReport();
        for (final Touch t : touches.values()) io.execute(t::save);
        for (final Phrases ph : new Phrases[] { phRu, phUk, phEn }) if (ph != null) io.execute(ph::save);
        if (view != null) {
            view.resetTouches();
            if (view.gifsShown()) { view.showGifs(false); releaseGifs(); }     // спрятанные гифки не держат кадры в памяти
            view.trimCaches(false);                                             // лишние готовые виды и снимки переходов
            io.execute(Offline::release);                                      // модели перевода (десятки МБ) спрятанными не держим
        }
        if (view == null || !view.clipsShown()) thumbs.clear();                // картинки буфера: при открытии с диска заново
    }

    @Override
    public void onFinishInput() {
        // Составляемое слово закрывается в самом поле, пока связь с ним ещё есть (так делает и LatinIME).
        // Иначе поле, которое приложение тут же открыло заново, держит его составляемым, а мы о нём забыли:
        // следующая буква заменяла собой прошлые ("ц", потом "в" вместо "цв").
        if (word.length() > 0 && !tr) {
            InputConnection icf = ic();
            if (icf != null) icf.finishComposingText();
            lostWord = word.toString();
            lostAt = android.os.SystemClock.uptimeMillis();
            lostPkg = ei != null ? ei.packageName : null;
        }
        super.onFinishInput();
        dropWord();
        if (view != null) { view.showClips(false, null); view.showPicker(null, 0); if (view.gifsShown()) { view.showGifs(false); releaseGifs(); } }
        if (es && view != null) closeEmojiSearch();
        if (view != null && view.emojiShown()) view.showEmoji(false);
    }

    @Override
    public void onUpdateSelection(int oldS, int oldE, int newS, int newE, int candS, int candE) {
        super.onUpdateSelection(oldS, oldE, newS, newE, candS, candE);
        hasSel = newS != newE;
        boolean ours = expCursor >= 0 && !hasSel && (newS == expCursor || (long) (newS - oldS) * (expCursor - newS) >= 0);
        if (!ours) {                                        // курсор увели или поле поменяли: своё знание сбрасываем
            tailOk = false;
            expCursor = hasSel ? -1 : newS;
            if (tr) composeLen = candS >= 0 && candE >= candS ? candE - candS : 0;
            else if (word.length() == 0) setShown("");
        }
        if (!ours) fixSpace = false;
        if (word.length() == 0) {
            if (hasSel) autoSpace = false;
            // поле держит составляемое, которого у нас нет (приложение поменяло текст само): закрыть его,
            // иначе первая же буква заменит его собой
            if (!ours && !tr && candS >= 0 && candE > candS) {
                InputConnection icc = ic();
                if (icc != null) icc.finishComposingText();
                setShown("");
                if (foreignLogged++ == 0) log("чужое составляемое в поле: " + (candE - candS) + " зн., " + (ei != null ? ei.packageName : "?"));
            }
            // курсор увели или поле очистили после отправки: заглавная по новому месту. Не сразу, а после
            // серии извещений и один раз: каждый запрос к полю ждёт приложение.
            if (!ours && view != null) {
                view.removeCallbacks(capTask); view.postDelayed(capTask, 40);
                // курсор поставили руками: посмотреть слово под ним (варианты исправления, набор внутри слова)
                around = null; aroundFix = false;
                view.removeCallbacks(aroundTask); view.postDelayed(aroundTask, 90);
            }
            return;
        }
        if (newS == newE && candE != -1 && newS == candE) return;          // наше слово, всё сходится
        if (!tr && ours && newS == newE) return;                            // наша правка: курсор там, где ждали
        // Извещения опаздывают: после пробела и первой буквы следующего слова поле ещё сообщает
        // о пробеле, без составляемого слова. Поэтому сверяемся с самим полем, а не с извещением.
        InputConnection ic = ic();
        if (ic == null) return;
        if (newS == newE) {
            CharSequence sel = ic.getSelectedText(0);
            CharSequence b = ic.getTextBeforeCursor(word.length(), 0);
            if ((sel == null || sel.length() == 0) && b != null && b.toString().contentEquals(word)) return;
        }
        // курсор увели в другое место: слово закончено как есть
        ic.finishComposingText();
        dropWord();
        unknown();
        undoFrom = null;
        autoSpace = false;
        shiftManual = false;
        after();
        if (view != null && !hasSel) { view.removeCallbacks(aroundTask); view.postDelayed(aroundTask, 90); }
    }

    private static boolean inWord(char c) { return Character.isLetter(c) || c == '-' || c == '\'' || c == '’'; }

    /**
     * Курсор поставили руками: какое слово вокруг него. Если оно с ошибкой, в полосе варианты исправления,
     * как у Gboard; заодно клавиатура запоминает текст перед курсором (один запрос к полю вместо нескольких).
     */
    private void lookAround() {
        around = null;
        aroundFix = false;
        if (view == null || word.length() > 0 || tr || es || pass || hasSel || !letters || view.emojiShown() || view.clipsShown()) return;
        InputConnection ic = ic();
        if (ic == null) return;
        CharSequence cb = ic.getTextBeforeCursor(120, 0), ca = ic.getTextAfterCursor(40, 0);
        String b = cb == null ? "" : cb.toString(), a = ca == null ? "" : ca.toString();
        tail.setLength(0);
        tail.append(b);
        tailOk = true;
        setShown("");
        int i = b.length(), j = 0;
        while (i > 0 && inWord(b.charAt(i - 1))) i--;
        while (j < a.length() && inWord(a.charAt(j))) j++;
        while (i < b.length() && !Character.isLetter(b.charAt(i))) i++;               // дефис по краям не часть слова
        while (j > 0 && !Character.isLetter(a.charAt(j - 1))) j--;
        String w = (i < b.length() ? b.substring(i) : "") + a.substring(0, j);
        if (w.isEmpty() || !Character.isLetter(w.charAt(0))) { refreshStrip(); return; }
        around = w;
        aroundBefore = b.length() - i;
        aroundAfter = j;
        final Dict d = dict();
        if (w.length() < 2 || noSugg || !optSugg || d == null) { refreshStrip(); return; }
        // считается сразу: курсор ставят руками, это не набор, а подбор одного слова занимает миллисекунды
        Dict.Result r = d.suggest(w);
        // Правильное слово тоже показывается с вариантами (как у Gboard): раньше полоса молчала, и казалось,
        // что клавиатура не заметила, на какое слово поставили курсор. Выбор заменяет слово целиком.
        if (r.typedKnown) {
            aroundFix = true;
            nextShown = false;
            ruleCell = -1;
            String a1 = r.alt1 != null && !r.alt1.equalsIgnoreCase(w) ? r.alt1 : null, a2 = r.alt2 != null && !r.alt2.equalsIgnoreCase(w) ? r.alt2 : null;
            cellWords = new String[] { a1, w, a2 }; typedCell = 1;
            view.setCells(a1, w, a2, true, false);
            view.setMark(1, true);
            return;
        }
        if (!r.typedKnown && (r.best != null || r.alt1 != null)) {
            aroundFix = true;
            nextShown = false;
            ruleCell = -1;
            if (r.autoFix && r.best != null) { cellWords = new String[] { w, r.best, r.alt1 }; typedCell = 0; view.setCells(w, r.best, r.alt1, true, true); view.setMark(0, false); }
            else { cellWords = new String[] { r.alt1, w, r.alt2 }; typedCell = 1; view.setCells(r.alt1, w, r.alt2, false, false); view.setMark(1, false); }
        } else refreshStrip();
    }

    /** Последнее слово текста, если после него ровно пробел; иначе null (начало, знак, цифра). */
    private static String lastWordOf(String b) {
        int i = b.length();
        if (i < 2 || b.charAt(i - 1) != ' ') return null;
        int e = --i;
        while (i > 0 && inWord(b.charAt(i - 1))) i--;
        while (i < e && !Character.isLetter(b.charAt(i))) i++;
        if (i >= e) return null;
        return b.substring(i, e);
    }

    /** Подсказки следующего слова: по последнему слову перед курсором; фишка буфера, пока не печатали, важнее. */
    private List<String> predictions() {
        List<String> none = new ArrayList<String>();
        if (!optNext || !optSugg || noSugg || pass || tr || es || !letters || dockForced || word.length() > 0) return none;
        long fresh = freshChipAt();
        if (fresh > 0 && fresh >= typedAt) return none;
        Next nx = next();
        String prev = lastWordOf(before(60));
        if (nx == null || prev == null) return none;
        List<String> p = nx.after(prev, 3);
        if (shift > 0) for (int i = 0; i < p.size(); i++) p.set(i, Character.toUpperCase(p.get(i).charAt(0)) + p.get(i).substring(1));
        return p;
    }

    // ── ввод ─────────────────────────────────────────────────────────────────

    private static boolean letter(String s) { return s.length() == 1 && Character.isLetter(s.charAt(0)); }
    private static boolean connector(String s) { return s.equals("-") || s.equals("'") || s.equals("’"); }

    private void after() { autoCap(); refreshStrip(); }

    /** Слово перед курсором снова становится составляемым: набор и стирание продолжают его, а не новое слово. */
    /**
     * Слово прямо перед курсором снова становится составляемым. Раньше через setComposingRegion по своему счёту
     * курсора: поле (Discord) успевало сдвинуть текст, счёт отставал, и область ложилась со сдвигом, отсюда
     * удвоенная первая буква ("PPointman"). Теперь сверка с самим полем и правка относительно курсора.
     */
    private boolean retake(InputConnection ic, String w) {
        int n = w.length();
        CharSequence cb = ic.getTextBeforeCursor(n + 1, 0);
        if (cb == null || cb.length() < n || !cb.toString().endsWith(w)) return false;
        if (cb.length() > n && inWord(cb.charAt(cb.length() - n - 1))) return false;     // перед ним ещё буквы: это не начало слова
        ic.finishComposingText();                             // слово уже стоит в поле обычным текстом: только запомнить
        setShown(w);
        return true;
    }

    private void resume(InputConnection ic) {
        int n = aroundBefore;
        String w = around.substring(0, n);
        if (!retake(ic, w)) return;
        word.setLength(0);
        word.append(w);
        for (int i = 0; i < Math.min(n, wtx.length); i++) wtx[i] = wty[i] = Float.NaN;
        if (tailOk && tail.length() >= n) tail.setLength(tail.length() - n); else tailOk = false;
    }

    /** Кнопка "Исправить" есть везде, кроме паролей и инкогнито; куда уйдёт текст, решается при нажатии. */
    private void checkFix() {
        if (view != null) view.setFixAvailable(!pass && !noLearn);
    }

    /** Весь текст поля (до 3000 знаков с каждой стороны курсора) уходит корректору, ответ встаёт на его место. */
    private void fixNow() {
        InputConnection ic = ic();
        if (ic == null || fixBusy || pass || noLearn) return;
        finishWord(false);
        CharSequence cb = ic.getTextBeforeCursor(3000, 0), ca = ic.getTextAfterCursor(3000, 0);
        final String before = cb == null ? "" : cb.toString(), after = ca == null ? "" : ca.toString();
        if ((before + after).trim().isEmpty()) { view.fixShake(); return; }       // исправлять нечего: кнопка вздрагивает
        dockForced = true;                                                        // ответ виден на кнопке: док не прячется за подсказками
        refreshStrip();
        fixBusy = true;
        view.removeCallbacks(fixClear);
        view.setFix(1);
        final int seq = ++fixSeq;
        net.execute(() -> {
            final String[] err = new String[1];
            Proof.Fix r;
            try { r = Fixer.fix(before + after, lang, dict(), err); }
            catch (Throwable e) { r = null; err[0] = String.valueOf(e); }        // искра не должна крутиться вечно
            final Proof.Fix res = r;
            if (view != null) view.post(() -> fixDone(seq, before, after, res, err[0]));
        });
    }

    private void fixDone(int seq, String before, String after, Proof.Fix res, String err) {
        if (seq != fixSeq) return;
        fixBusy = false;
        if (res == null) { log("исправить: " + err); view.fixShake(); return; }
        if (res.edits.isEmpty() || res.text.equals(before + after)) { view.fixOk(); return; }    // ошибок нет: галочка на кнопке
        InputConnection ic = ic();
        if (ic == null) return;
        // пока шла проверка, текст могли поменять: тогда не трогаем
        CharSequence cb = ic.getTextBeforeCursor(3000, 0), ca = ic.getTextAfterCursor(3000, 0);
        if (!before.equals(cb == null ? "" : cb.toString()) || !after.equals(ca == null ? "" : ca.toString())) {
            view.fixShake();                                                      // пока проверяли, текст поменяли: не трогаем
            return;
        }
        // курсор остаётся там, где был: исправленное до него, потом после
        int cur = res.cursor(before.length());
        String nb = res.text.substring(0, cur), na = res.text.substring(cur);
        ic.beginBatchEdit();
        ic.deleteSurroundingText(before.length(), after.length());
        ic.commitText(nb, 1);
        if (!na.isEmpty()) ic.commitText(na, 0);
        ic.endBatchEdit();
        unknown();
        fixUndo = new String[] { before, after, nb, na };
        view.setFix(2);
        view.postDelayed(fixClear, 6000);
    }

    /** "Вернуть": исправленное снова становится набранным. */
    private void fixUndoNow() {
        String[] u = fixUndo;                                  // было до курсора, после; стало до курсора, после
        view.removeCallbacks(fixClear);
        fixClear.run();
        InputConnection ic = ic();
        if (u == null || ic == null) return;
        CharSequence cb = ic.getTextBeforeCursor(u[2].length(), 0), ca = ic.getTextAfterCursor(u[3].length(), 0);
        if (cb == null || !cb.toString().equals(u[2]) || (!u[3].isEmpty() && (ca == null || !ca.toString().equals(u[3])))) { view.fixShake(); return; }
        ic.beginBatchEdit();
        ic.deleteSurroundingText(u[2].length(), u[3].length());
        ic.commitText(u[0], 1);
        if (!u[1].isEmpty()) ic.commitText(u[1], 0);
        ic.endBatchEdit();
        unknown();
    }

    /** Свои пары слов на диск: в фоне и не на каждое слово. */
    private void savedNext() {
        if (++nextLearned % 15 != 0) return;
        final Next nx = next();
        if (nx != null) io.execute(nx::save);
    }

    /** Когда появилось самое свежее для фишки (скопированное или скриншот); 0: ничего свежего. */
    private long freshChipAt() {
        long now = System.currentTimeMillis(), t = 0;
        if (optClips && lastClip != null && !lastClip.equals(chipUsed) && now - clipAt < (Clip.isImg(lastClip) ? 5 * 60_000L : 90_000L)) t = clipAt;
        if (shotFresh()) t = Math.max(t, shotMod);
        return t;
    }

    /** Касания букв слова длины n (копия для потока подсказок); длиннее запаса: без касаний. */
    private float[][] taps(int n) {
        if (n > wtx.length) return new float[][] { null, null };
        return new float[][] { java.util.Arrays.copyOf(wtx, n), java.util.Arrays.copyOf(wty, n) };
    }

    private Dict.Result suggestNow(Dict d, String typed) {
        float[][] t = taps(typed.length());
        return d.suggest(typed, t[0], t[1], view == null ? null : view.letterCenters(), ctxNow());
    }

    /** Слово перед набираемым, если между ними ровно пробел (учёт фразы); иначе null. */
    private String prevWord() {
        String b = before(60 + word.length());
        if (b.length() < word.length()) return null;
        return lastWordOf(b.substring(0, b.length() - word.length()));
    }

    private String ctxFor;                     // для какого слова собран ctxLast: на каждую букву не собирается заново
    private Next.Ctx ctxLast;

    /** Что обычно идёт после предыдущего слова (Next.ctx): подбор с ним выбирает вариант по фразе. */
    private Next.Ctx ctxNow() {
        Next nx = next();
        String p = nx == null ? null : prevWord();
        if (p == null) return null;
        String k = lang + "|" + p;
        if (!k.equals(ctxFor)) { ctxLast = nx.ctx(p); ctxFor = k; }
        return ctxLast;
    }

    /** Ключ готового подбора: то же слово после другого слова подбирается заново. */
    private String wordKey(String typed) { return prevWord() + "|" + typed; }

    final Runnable capTask = () -> { if (word.length() == 0 && view != null) autoCap(); };

    /** Текст перед курсором (с составляемым словом): из своей памяти, а у поля только когда она сброшена. */
    private String before(int n) {
        if (!tailOk) {
            InputConnection ic = ic();
            CharSequence cs = ic == null ? null : ic.getTextBeforeCursor(120, 0);
            if (cs == null) return word.toString();
            String b = cs.toString();
            if (composeLen > 0 && b.length() >= composeLen) b = b.substring(0, b.length() - composeLen);
            tail.setLength(0);
            tail.append(b);
            tailOk = true;
        }
        int need = Math.max(0, n - word.length());
        String t = tail.length() > need ? tail.substring(tail.length() - need) : tail.toString();
        String all = t + word;
        return all.length() > n ? all.substring(all.length() - n) : all;
    }

    /*
     * Слово набирается без составления (1.6). Раньше набираемое слово держалось в поле составляемым (setComposingText),
     * и любое приложение, которое в это время пересоздавало, перезапускало или переписывало поле (Discord, браузер,
     * R34, AyuGram), оставляло в нём составляемое, о котором клавиатура не знала или знала неверно: следующая буква
     * ложилась поверх и затирала слово ("двое" -> "ое", "ен" + "д" = "д"). Источники чинились по одному (1.2.2,
     * 1.4.1, 1.4.2, 1.5.2), а находились новые. Теперь каждая буква сразу встаёт обычным текстом, а замена слова
     * (исправление, подсказка, стирание) делается разницей: стирается только отличающийся хвост, дописывается новый.
     * Перед каждой правкой чужое составляемое в поле закрывается. Затирать стало нечем, откуда бы сбой ни шёл.
     * Составление осталось только у переводчика: там в поле стоит перевод, который меняется целиком.
     * shown: что из текущего слова уже стоит в поле (его длина и есть composeLen).
     */
    private String shown = "";

    private void setShown(String s) { shown = s; composeLen = s.length(); }

    private static int common(String a, String b) {
        int n = Math.min(a.length(), b.length()), i = 0;
        while (i < n && a.charAt(i) == b.charAt(i)) i++;
        if (i > 0 && i < a.length() && Character.isHighSurrogate(a.charAt(i - 1))) i--;     // эмодзи не режем пополам
        return i;
    }

    /**
     * Заменить уже стоящее в поле слово (shown) на t: стирается отличающийся хвост, дописывается новое.
     * Стирать больше одного знака (исправление, подсказка) можно, только если в поле перед курсором правда наше
     * слово: приложение могло поменять текст само, и тогда слово остаётся как набрано.
     */
    private void replaceShown(InputConnection ic, String t, boolean keep) {
        int p = common(shown, t), del = shown.length() - p;
        if (del > 1) {
            CharSequence cb = ic.getTextBeforeCursor(shown.length(), 0);
            if (cb == null || !cb.toString().equals(shown)) { p = shown.length(); del = 0; t = shown + (t.length() > shown.length() && t.startsWith(shown) ? t.substring(shown.length()) : ""); }
        }
        if (expCursor >= 0) expCursor += (t.length() - p) - del;     // до вызова: поле может известить сразу
        ic.beginBatchEdit();
        ic.finishComposingText();
        if (del > 0) ic.deleteSurroundingText(del, 0);
        if (p < t.length()) ic.commitText(t.substring(p), 1);
        ic.endBatchEdit();
        if (keep) setShown(t); else setShown("");
    }

    /** Набираемое слово (или перевод) в поле. */
    // Ожидаемое место курсора считается до вызова: поле может известить о правке сразу, внутри самого вызова.
    private void compose(InputConnection ic, CharSequence t) {
        if (tr) {                                         // перевод: настоящее составление, он меняется целиком
            if (expCursor >= 0) expCursor += t.length() - composeLen;
            composeLen = t.length();
            ic.setComposingText(t, 1);
            return;
        }
        replaceShown(ic, t.toString(), true);
    }

    /** Текст в поле насовсем (заменяет набираемое слово, если оно есть). */
    private void put(InputConnection ic, String t) {
        if (tailOk) { tail.append(t); if (tail.length() > 240) tail.delete(0, tail.length() - 120); }
        if (tr) {
            if (expCursor >= 0) expCursor += t.length() - composeLen;
            composeLen = 0;
            ic.commitText(t, 1);
            return;
        }
        replaceShown(ic, t, false);
    }

    /** Стереть n знаков перед курсором (составляемого в этот момент нет). */
    private void cut(InputConnection ic, int n) {
        if (expCursor >= 0) expCursor -= n;
        if (tailOk) { if (tail.length() >= n) tail.setLength(tail.length() - n); else tailOk = false; }
        ic.deleteSurroundingText(n, 0);
    }

    /** Правка, итог которой не считаем (стрелки, действие поля, сокращение, картинка): спросим у поля потом. */
    private void unknown() { tailOk = false; expCursor = -1; setShown(""); }

    /** Слово остаётся в поле как набрано, без исправления: дальше это просто текст. */
    private void dropWord() { word.setLength(0); if (!tr) setShown(""); }

    private static char charAfter(InputConnection ic) {
        CharSequence a = ic.getTextAfterCursor(1, 0);
        return a == null || a.length() == 0 ? 0 : a.charAt(0);
    }

    /** Два " или * подряд: курсор встаёт между ними, а набранный потом такой же знак перешагивает второй. */
    private static final String OPENS = "([<", CLOSES = ")]>";

    private void pair(InputConnection ic, String c) {
        // скобки: набрали "()" подряд, курсор встаёт внутрь, а закрывающую потом перешагиваем, как у кавычек
        int bi = c.length() == 1 ? CLOSES.indexOf(c.charAt(0)) : -1;
        if (bi >= 0) {
            if (!optBrackets) return;
            String b = before(2);
            if (b.length() == 2 && b.charAt(0) == OPENS.charAt(bi) && b.charAt(1) == c.charAt(0) && charAfter(ic) != c.charAt(0)) {
                sendDownUpKeyEvents(DPAD_LEFT);
                unknown();
                pairOpen = c;
            }
            return;
        }
        if (!optPairs || !(c.equals("\"") || c.equals("*"))) return;
        String b = before(3);
        if (!b.endsWith(c + c)) return;
        if (b.length() >= 3 && b.charAt(b.length() - 3) == c.charAt(0)) return;     // три подряд: это не пара
        if (charAfter(ic) == c.charAt(0)) return;                                     // уже внутри пары
        sendDownUpKeyEvents(DPAD_LEFT);
        unknown();
        pairOpen = c;
    }

    private boolean spaceBefore(InputConnection ic) {
        String b = before(1);
        return b.length() == 1 && b.charAt(0) == ' ';
    }

    private void typeChar(String s) {
        InputConnection ic = ic();
        if (ic == null || s.length() == 0) return;
        if (es) { esBuf.append(s.toLowerCase()); showEs(); return; }
        if (tr) { trType(s); return; }
        // Своего слова нет, а поле может держать чужое составляемое: приложение пересоздало или переписало
        // поле (поиск Discord после каждого запроса). Тогда буква заменяла его целиком: "от" + "о" = "о".
        // Вызов односторонний, приложение не ждём.
        if (word.length() == 0) ic.finishComposingText();
        undoFrom = null;
        ruleUndo = null;
        boolean isLetter = letter(s);
        String c = isLetter && shift > 0 ? s.toUpperCase() : s;
        dockForced = false;
        if (isLetter) typedAt = System.currentTimeMillis();
        if (around != null && word.length() == 0) {
            aroundFix = false;
            if (isLetter && (aroundAfter > 0 || aroundBefore == 0)) {
                // курсор внутри слова или в его начале: буква встаёт как есть, без составления и исправления
                String was = around;
                int at = aroundBefore;
                put(ic, c);
                around = was.substring(0, at) + c + was.substring(at);   // курсор по-прежнему в этом слове
                aroundBefore = at + 1;
                if (shift == 1) shift = 0;
                shiftManual = false;
                refreshStrip();
                return;
            }
            // в конце слова: слово продолжается. Только там, где слово составляется: в поле без подсказок буква идёт
            // commitText, и взятое снова слово она заменяла собой целиком (заметка Discord: "ен" + "д" = "д")
            if (isLetter && aroundBefore > 0 && expCursor >= aroundBefore && !pass && !noSugg) resume(ic);
            around = null;
        }
        if (isLetter || (word.length() > 0 && connector(s))) {
            if (pass || noSugg) {
                if (word.length() > 0) { ic.finishComposingText(); dropWord(); }   // своё слово тут не нужно
                put(ic, c);
            }
            else {
                int at = word.length();
                if (at < wtx.length) { wtx[at] = tapped ? view.tapX() : Float.NaN; wty[at] = tapped ? view.tapY() : Float.NaN; }
                word.append(c);
                compose(ic, word);
            }
            ruleUndone = null;
            if (shift == 1) shift = 0;
            shiftManual = false;
            // Сокращение из букв срабатывает сразу, как только набранное кончается им, как ",,": "бля" ->
            // "бл:ahegao:", дальше набор продолжается ("блять" -> "бл:ahegao:ть"). Внутри слов ("корабля") по
            // переключателю "Внутри слов" (включён). Caps Lock после вставки остаётся включённым.
            if (isLetter && !pass && !noSugg) {
                int caps = shift;
                if (expandRules(true, false) != RULE_NONE) {
                    if (caps == 2) shift = 2;
                    autoSpace = false;
                    after();
                    return;
                }
            }
        } else if (Character.isDigit(c.charAt(0))) {
            finishWord(false);
            put(ic, c);
        } else if (pairOpen != null && c.equals(pairOpen) && charAfter(ic) == c.charAt(0)) {
            finishWord(false);                                       // закрывающий знак пары уже стоит: перешагиваем
            sendDownUpKeyEvents(DPAD_RIGHT);
            unknown();
            pairOpen = null;
        } else {
            // знак: слово кончилось. Сначала сокращения, потом исправление.
            boolean punct = c.length() == 1 && ".,!?;:".indexOf(c.charAt(0)) >= 0;
            int r = expandRules(true, true);
            if (r == RULE_NONE) finishWord(punct);
            if (r != RULE_INSIDE) {
                if (autoSpace && punct && spaceBefore(ic)) {       // "слово |" + "," = "слово, |"; "слово. |" + "." = "слово.. |"
                    cut(ic, 1);
                    put(ic, c + " ");
                    keepSpace = true;
                } else {
                    put(ic, c);
                }
                if (undoFrom != null) undoSep = c;
                if (expandRules(false, false) == RULE_NONE) pair(ic, c);    // сокращения из знаков (",,") сразу
            }
        }
        autoSpace = keepSpace;                                   // пробел за знаком тоже наш: следующий знак встанет перед ним
        keepSpace = false;
        after();
    }

    /** Слово уходит в текст; на пробеле и знаках препинания с автоисправлением. */
    private void finishWord(boolean correct) {
        if (word.length() == 0) return;
        InputConnection ic = ic();
        String ctx = before(60 + word.length());
        String prev = lastWordOf(ctx.substring(0, Math.max(0, ctx.length() - word.length())));
        String typed = word.toString(), out = typed;
        float[][] wordTaps = taps(typed.length());
        word.setLength(0);
        if (ic == null) return;
        Dict d = dict();
        if (correct && optAuto && !noAuto && d != null) {
            // известное слово не исправляется: подбор не нужен, пробел не ждёт поток подсказок
            Dict.Result r = wordKey(typed).equals(lastWord) && lastResult != null ? lastResult : d.known(typed) ? null : suggestNow(d, typed);
            if (r != null && r.autoFix && r.best != null) out = r.best;
        }
        put(ic, out);
        if (d != null && (d.known(out) || !out.equals(typed))) learnTouch(typed, out, wordTaps);
        if (!noLearn && prev != null) { Next nx = next(); if (nx != null) { nx.learn(prev, out); savedNext(); ctxFor = null; } }
        if (!noLearn && !pass && prev != null && optPhrase) {          // своя фраза: два прошлых слова и это
            int cut = ctx.length() - typed.length() - 1 - prev.length();
            String p2 = cut > 0 ? lastWordOf(ctx.substring(0, cut)) : null;
            Phrases ph = phrases();
            if (p2 != null && ph != null) { ph.learn(p2, prev, out); if (++phLearned % 15 == 0) io.execute(ph::save); }
        }
        if (!out.equals(typed)) { undoFrom = typed; undoTo = out; undoSep = ""; }
        else if (d != null && !noLearn && !d.known(typed) && Dict.plausible(typed) && !forgotten.contains(typed.toLowerCase())) d.learn(typed, false);
    }

    private void space() {
        InputConnection ic = ic();
        if (ic == null) return;
        if (es) { esBuf.append(' '); showEs(); return; }
        if (tr) { trSpace(); return; }
        ruleUndo = null;
        long now = System.currentTimeMillis();
        boolean had = word.length() > 0;
        undoFrom = null;
        if (autoSpace && !had && spaceBefore(ic)) {          // пробел после подсказки уже стоит
            autoSpace = false;
            lastSpace = now;
            return;
        }
        autoSpace = false;
        // второй пробел сразу за исправленным словом глотается; быстрый двойной остаётся точкой
        if (fixSpace && !had && spaceBefore(ic) && !(optDot && !pass && now - lastSpace < 450)) {
            fixSpace = false;
            lastSpace = now;
            return;
        }
        fixSpace = false;
        int r = expandRules(true, true);
        if (r == RULE_INSIDE) { lastSpace = 0; after(); return; }
        if (r == RULE_NONE) finishWord(true);
        if (r == RULE_NONE && !had && optDot && !pass && now - lastSpace < 450) {
            String b = before(2);
            if (b.length() == 2 && b.charAt(1) == ' ' && Character.isLetterOrDigit(b.charAt(0))) {
                cut(ic, 1);
                put(ic, ". ");
                lastSpace = 0;
                after();
                return;
            }
        }
        put(ic, " ");
        if (undoFrom != null) undoSep = " ";
        lastSpace = now;
        after();
        fixSpace = had && r == RULE_NONE && undoFrom != null;      // слово исправилось на этом пробеле
    }

    private void enter() {
        InputConnection ic = ic();
        if (ic == null) return;
        pairOpen = null;
        ruleUndo = null;
        if (es && esGif) { runGifSearch(); return; }
        if (es) { if (!esFound.isEmpty()) putEmoji(esFound.get(0)); return; }
        if (tr) { trEnterKey(); return; }
        undoFrom = null;
        autoSpace = false;
        int r = expandRules(true, true);
        if (r == RULE_INSIDE) { after(); return; }
        if (r == RULE_NONE) finishWord(true);
        undoFrom = null;
        performEnter();
        after();
    }

    /** Enter для поля: отправить, найти, дальше или новая строка, как просит поле. */
    private void performEnter() {
        InputConnection ic = ic();
        if (ic == null) return;
        int action = ei == null ? 0 : ei.imeOptions & 0xff;
        boolean noAction = ei == null || (ei.imeOptions & IME_NO_ENTER_ACTION) != 0;
        if (!noAction && action >= 2 && action <= 7) ic.performEditorAction(action);
        else sendDownUpKeyEvents(KEYCODE_ENTER);
        unknown();
    }

    private void delete() {
        InputConnection ic = ic();
        if (ic == null) return;
        if (es) { if (esBuf.length() > 0) { esBuf.setLength(esBuf.length() - 1); showEs(); } return; }
        if (tr) { trDelete(); return; }
        autoSpace = false;
        dockForced = false;
        if (around != null && word.length() == 0) {
            aroundFix = false;
            // стирают с конца слова: слово снова составляется, и подсказки идут по нему
            if (aroundAfter == 0 && aroundBefore > 1 && expCursor >= aroundBefore && !pass && !noSugg) resume(ic);
            around = null;
        }
        // стереть сразу после вставки из букв: вернуть набранное, оно снова слово, и до его конца вставка не сработает
        if (ruleUndo != null && word.length() == 0) {
            String[] u = ruleUndo;
            ruleUndo = null;
            if (before(u[1].length()).equals(u[1])) {
                cut(ic, u[1].length());
                word.setLength(0);
                word.append(u[0]);
                for (int k = 0; k < Math.min(word.length(), wtx.length); k++) wtx[k] = wty[k] = Float.NaN;
                compose(ic, word);
                ruleUndone = u[0];
                after();
                return;
            }
        }
        // стереть сразу после исправления: вернуть набранное (пробел или знак остаются)
        if (undoFrom != null && undoSep != null && undoSep.length() > 0) {
            String tail = undoTo + undoSep;
            if (before(tail.length()).equals(tail)) {
                ic.beginBatchEdit();
                cut(ic, tail.length());
                put(ic, undoFrom + undoSep);
                ic.endBatchEdit();
                Dict d = dict();
                if (d != null && !noLearn) d.learn(undoFrom, true);
                undoFrom = null;
                after();
                return;
            }
        }
        undoFrom = null;
        if (word.length() > 0) {
            word.setLength(word.length() - 1);
            if (word.length() == 0) put(ic, "");
            else compose(ic, word);
        } else if (hasSel) {                                   // выделенное стирается целиком
            CharSequence sel = ic.getSelectedText(0);
            if (sel != null && sel.length() > 0) ic.commitText("", 1);
            else sendDownUpKeyEvents(KEYCODE_DEL);
            unknown();
        } else {
            if (!tailOk) before(1);                                  // что именно стираем: один запрос, дальше память
            char last = tailOk && tail.length() > 0 ? tail.charAt(tail.length() - 1) : 0;
            boolean plain = !(last == 0 || Character.isSurrogate(last) || last == '\uFE0F' || last == '\u200D' || last == '\n');
            if (plain) { tail.setLength(tail.length() - 1); if (expCursor > 0) expCursor--; }    // до вызова: поле может известить сразу
            sendDownUpKeyEvents(KEYCODE_DEL);
            if (!plain) unknown();
            else if (!Character.isLetterOrDigit(last)) reopen(ic);           // стёрли пробел или знак за словом
        }
        after();
    }

    /**
     * Стёрли пробел или знак сразу за словом: слово снова составляется, как у Gboard. В полосе его варианты
     * и исправления, набор его продолжает, следующий пробел снова его проверит.
     */
    private void reopen(InputConnection ic) {
        if (pass || noSugg || !optSugg || !letters || tr || es || hasSel || !tailOk || expCursor < 0 || word.length() > 0) return;
        int i = tail.length();
        while (i > 0 && inWord(tail.charAt(i - 1))) i--;
        while (i < tail.length() && !Character.isLetter(tail.charAt(i))) i++;
        int n = tail.length() - i;
        if (n < 1 || n > 40 || expCursor < n) return;
        CharSequence ca = ic.getTextAfterCursor(1, 0);
        if (ca != null && ca.length() > 0 && inWord(ca.charAt(0))) return;       // курсор внутри слова: это не конец
        String w = tail.substring(i);
        if (!retake(ic, w)) return;
        word.setLength(0);
        word.append(w);
        for (int k = 0; k < Math.min(n, wtx.length); k++) wtx[k] = wty[k] = Float.NaN;
        tail.setLength(i);
        around = null;
        aroundFix = false;
        lastWord = null;
    }

    /** Один раз: заглавная; дважды быстро: все заглавные (и из заглавной в начале предложения тоже). */
    private void shiftTap() {
        long now = System.currentTimeMillis();
        boolean twice = now - lastShift < 350;
        lastShift = now;
        if (shift == 2) shift = 0;
        else if (twice) shift = 2;
        else shift = shift == 0 ? 1 : 0;
        shiftManual = true;
        view.setShift(shift);
    }

    /** Заглавная в начале предложения: спрашиваем у поля, как сделал бы Gboard. Нажатый руками Shift не трогаем. */
    private void autoCap() {
        if (view == null) return;
        if (tr) {                                      // в окне перевода заглавная по его тексту
            if (letters && shift != 2 && !shiftManual) {
                String b = trBuf.substring(0, Math.min(trCur, trBuf.length()));
                String t = b.replaceAll("\\s+$", "");
                shift = optCaps && (t.isEmpty() || (b.length() > t.length() && ".!?".indexOf(t.charAt(t.length() - 1)) >= 0)) ? 1 : 0;
            }
            view.setShift(shift);
            return;
        }
        if (letters && shift != 2 && !shiftManual && word.length() == 0) {
            boolean caps = false;
            InputConnection ic = ic();
            if (!pass && ei != null && ic != null) {
                if ((ei.inputType & CAP_SENTENCES) != 0) caps = sentenceStart(ic);
                else if ((ei.inputType & CAP_CHARACTERS) != 0) caps = optCaps;
                else if ((ei.inputType & CAP_WORDS) != 0) { String b = before(1); caps = optCaps && (b.isEmpty() || Character.isWhitespace(b.charAt(0))); }
            }
            shift = caps ? 1 : 0;
        } else if (letters && shift == 1 && !shiftManual && word.length() > 0) shift = 0;   // внутри слова сама заглавная не держится
        view.setShift(shift);
    }

    /** Заглавная: в начале текста или строки (настройка "в начале") и после . ! ? … (настройка "после точки"). */
    private boolean sentenceStart(InputConnection ic) {
        String b = before(48);
        int i = b.length();
        while (i > 0 && b.charAt(i - 1) == ' ') i--;
        if (i == 0 || b.charAt(i - 1) == '\n') return optCaps;
        if (i == b.length()) return false;                      // сразу после знака, без пробела
        int j = i;
        while (j > 0 && "\"')»".indexOf(b.charAt(j - 1)) >= 0) j--;
        return j > 0 && ".!?…".indexOf(b.charAt(j - 1)) >= 0 && optCapsDot;
    }

    // ── подсказки ────────────────────────────────────────────────────────────

    private void refreshStrip() {
        if (view == null || view.emojiShown()) return;
        Dict d = dict();
        if (word.length() == 0 && aroundFix && cellWords != null) return;    // варианты для слова под курсором уже в полосе
        nextShown = false;
        if (word.length() == 0 || noSugg || !optSugg || d == null || !letters) {
            cellWords = null;
            typedCell = ruleCell = -1;
            List<String> p = word.length() == 0 ? predictions() : new ArrayList<String>();
            if (!p.isEmpty()) {
                // середина первая, как у подсказок; слева кнопка, которая открывает док
                String l = p.size() > 1 ? p.get(1) : null, c = p.get(0), r = p.size() > 2 ? p.get(2) : null;
                String ph = phraseNow();
                if (ph != null) {                        // хвост фразы посередине на две клетки, слева другое слово
                    String first = ph.substring(0, ph.indexOf(' '));
                    l = null;
                    for (String w : p) if (!w.equalsIgnoreCase(first)) { l = w; break; }
                    c = ph; r = null;
                }
                cellWords = new String[] { l, c, r };
                nextShown = true;
                view.setCells(l, c, r, true, false, true);
                if (ph != null) view.setWide(true);
                if (word.length() == 0) findShot();
                return;
            }
            view.setCells(null, null, null, false, false);
            if (word.length() == 0) updateChip();
            return;
        }
        final String typed = word.toString();
        final String wkey = wordKey(typed);
        if (wkey.equals(lastWord) && lastResult != null) { show(typed, lastResult); return; }
        final Dict dd = d;
        want = typed;
        final float[][] taps = taps(typed.length());
        final java.util.Map<Character, float[]> cs = view.letterCenters();
        final Next.Ctx cx = ctxNow();
        worker.execute(() -> {
            if (!typed.equals(want)) return;            // уже набрали дальше: это слово не нужно
            final Dict.Result r = dd.suggest(typed, taps[0], taps[1], cs, cx);
            lastWord = wkey;
            lastResult = r;
            if (view != null) view.post(() -> { if (typed.equals(word.toString())) show(typed, r); });
        });
    }

    private void show(String typed, Dict.Result r) {
        ruleCell = -1;
        Rules.Item rule = ruleFor(typed);
        if (rule != null) {                       // слово из быстрых вставок: посередине то, во что оно превратится
            String exp = rule.text();
            if (!rule.trigger.equals(typed)) exp = titleCase(exp);
            cellWords = new String[] { typed, exp, r.alt1 }; typedCell = 0; ruleCell = 1;
            view.setCells(typed, exp, r.alt1, true, true);
        } else if (r.autoFix && optAuto && !noAuto) {
            cellWords = new String[] { typed, r.best, r.alt1 }; typedCell = 0;
            view.setCells(typed, r.best, r.alt1, true, true);
        } else {
            cellWords = new String[] { r.alt1, typed, r.alt2 }; typedCell = 1;
            view.setCells(r.alt1, typed, r.alt2, r.typedKnown, false);
        }
    }

    private void pick(int cell) {
        if (cellWords == null || cell < 0 || cell >= 3 || cellWords[cell] == null) return;
        InputConnection ic = ic();
        if (ic == null) return;
        undoFrom = null;
        if (aroundFix && word.length() == 0) {                // слово под курсором заменяется целиком
            String w = cellWords[cell];
            ic.beginBatchEdit();
            ic.deleteSurroundingText(aroundBefore, aroundAfter);
            ic.commitText(w, 1);
            ic.endBatchEdit();
            unknown();
            Dict d = dict();
            if (d != null && !noLearn && cell == typedCell && !forgotten.contains(w.toLowerCase())) d.learn(w, Dict.plausible(w));
            around = null;
            aroundFix = false;
            cellWords = null;
            after();
            return;
        }
        if (nextShown && word.length() == 0) {                // подсказка следующего слова
            String w = cellWords[cell], prev = lastWordOf(before(60));
            put(ic, w + " ");
            Next nx = next();
            if (nx != null && !noLearn) { nx.learn(prev, w.split(" ")[0]); savedNext(); ctxFor = null; }
            Phrases ph = w.indexOf(' ') > 0 && !noLearn ? phrases() : null;
            if (ph != null) {                              // взял хвост фразы: он и есть его фраза
                String[] two = lastTwo(before(80 + w.length() + 1).replaceAll(java.util.regex.Pattern.quote(w + " ") + "$", ""));
                java.util.ArrayList<String> ws = new java.util.ArrayList<String>();
                if (two != null) { if (two[0] != null) ws.add(two[0]); ws.add(two[1]); }
                for (String x : w.toLowerCase().split(" ")) ws.add(x);
                for (int i = 2; i < ws.size(); i++) ph.learn(ws.get(i - 2), ws.get(i - 1), ws.get(i));
            }
            autoSpace = true;
            lastSpace = 0;
            if (shift == 1) shift = 0;
            shiftManual = false;
            after();
            return;
        }
        if (cell == ruleCell) {
            int r = expandRules(true, true);
            if (r == RULE_END) put(ic, " ");
            autoSpace = r == RULE_END;
        } else {
            String w = cellWords[cell];
            if (word.length() > 0) learnTouch(word.toString(), w, taps(word.length()));   // выбрал вариант той же длины: видно, куда метил
            // пробел только в конце текста или строки: дальше уже знак или пробел ("сиденье*"), лишний не нужен
            char nx = charAfter(ic);
            boolean sp = nx == 0 || nx == '\n';
            put(ic, sp ? w + " " : w);
            if (ruleCell >= 0 && cell == typedCell) ruleUndone = w;     // сокращение нарочно оставили словом
            Dict d = dict();
            // нажал набранное как есть: сразу своё, если похоже на слово; опечатку вроде "буквррй" только со второго раза
            if (d != null && !noLearn && !forgotten.contains(w.toLowerCase())) d.learn(w, cell == typedCell && Dict.plausible(w));
            autoSpace = sp;
        }
        word.setLength(0);
        lastSpace = 0;
        if (shift == 1) shift = 0;
        shiftManual = false;
        after();
    }

    // ── быстрые вставки из rules.txt ─────────────────────────────────────────
    // Сокращение, которое кончается буквой, срабатывает в конце слова (иначе "бля" ломало бы "бляха"),
    // из знаков (",,") сразу. Если оно начинается с буквы, перед ним не должно быть буквы ("корабля").
    // Набранное с заглавной ("Бля") даёт замену с заглавной.

    private void loadRulesIfChanged() {
        long now = System.currentTimeMillis();
        if (now - rulesCheck < 2500 && rulesMod >= 0) return;
        rulesCheck = now;
        File f = new File(Rules.FILE);
        long m = f.exists() ? f.lastModified() : 0;
        if (m == rulesMod) return;
        rulesMod = m;
        rules = Rules.load();
    }

    static String titleCase(String s) {
        if (s.length() == 0 || !Character.isLowerCase(s.charAt(0))) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static boolean wordRule(Rules.Item it) {
        String t = it.trigger;
        return it.isRule && it.on && t.length() > 0 && Character.isLetterOrDigit(t.charAt(t.length() - 1));
    }

    private Rules.Item ruleFor(String typed) {
        if (pass || !optRules) return null;
        loadRulesIfChanged();
        for (Rules.Item it : rules) {
            if (!wordRule(it) || it.trigger.indexOf(' ') >= 0) continue;
            if (ruleUndone != null && ruleUndone.equalsIgnoreCase(it.trigger)) continue;
            if (it.trigger.equals(typed)) return it;
        }
        for (Rules.Item it : rules) {
            if (!wordRule(it) || it.trigger.indexOf(' ') >= 0) continue;
            if (ruleUndone != null && ruleUndone.equalsIgnoreCase(it.trigger)) continue;
            String cap = titleCase(it.trigger);
            if (!cap.equals(it.trigger) && cap.equals(typed)) return it;
        }
        return null;
    }

    /**
     * Сокращения: wordLike — из букв и цифр (иначе из знаков, вроде ",,"); wordEnd — слово кончилось (пробел, знак).
     * Отказ от сокращения ("стёр сразу после") держится до конца слова.
     */
    private int expandRules(boolean wordLike, boolean wordEnd) {
        if (pass || !optRules) return RULE_NONE;
        loadRulesIfChanged();
        if (rules.isEmpty()) return RULE_NONE;
        InputConnection ic = ic();
        if (ic == null) return RULE_NONE;
        String b = before(64);
        String skip = ruleUndone;
        if (wordEnd) ruleUndone = null;
        if (b.length() == 0) return RULE_NONE;
        Rules.Item best = null;
        boolean bestTitle = false;
        for (Rules.Item it : rules) {
            String t = it.trigger;
            if (!it.isRule || !it.on || t.length() == 0) continue;
            if (Character.isLetterOrDigit(t.charAt(t.length() - 1)) != wordLike) continue;
            if (wordLike && skip != null && skip.equalsIgnoreCase(t)) continue;
            boolean title = false;
            if (!b.endsWith(t)) {
                String cap = titleCase(t);
                if (cap.equals(t) || !b.endsWith(cap)) continue;
                title = true;
            }
            int start = b.length() - t.length();
            // только с начала слова, если так выбрано в настройках ("Внутри слов" выключено)
            if (!optRulesIn && Character.isLetterOrDigit(t.charAt(0)) && start > 0 && Character.isLetterOrDigit(b.charAt(start - 1))) continue;
            if (best == null || t.length() > best.trigger.length()) { best = it; bestTitle = title; }
        }
        if (best == null) return RULE_NONE;
        String text = best.text();
        if (bestTitle) text = titleCase(text);
        int back = text.length() - best.caret();
        String typed = b.substring(b.length() - best.trigger.length());
        ic.beginBatchEdit();
        ic.finishComposingText();
        word.setLength(0);
        ic.deleteSurroundingText(best.trigger.length(), 0);
        ic.commitText(text, 1);
        ic.endBatchEdit();
        for (int i = 0; i < back; i++) sendDownUpKeyEvents(DPAD_LEFT);   // курсор на метку |
        unknown();
        // стереть сразу после: вернуть набранное (курсор в конце вставки, иначе стирание и так понятно)
        ruleUndo = wordLike && back == 0 ? new String[] { typed, text } : null;
        return back > 0 ? RULE_INSIDE : RULE_END;
    }

    private String[] ruleUndo;                                     // набранное сокращение и вставка на его месте

    // ── события вида ─────────────────────────────────────────────────────────

    @Override
    public void onKeyDown(Layout.Key k) {
        if (k.type != Layout.Key.SPACE) fixSpace = false;
        vibrate();
        click(k);
        if (fixUndo != null) { view.removeCallbacks(fixClear); fixClear.run(); }   // начали печатать: "Вернуть" больше не к месту
        if (k.type == Layout.Key.DEL) delete();
        else if (k.type == Layout.Key.SHIFT) shiftTap();
    }

    @Override
    public void onKey(Layout.Key k) {
        hideFill();
        roomAt = 0;                                           // текст меняется: края спросить заново
        switch (k.type) {
            case Layout.Key.CHAR: tapped = true; typeChar(k.text); tapped = false; lag(lagChar, k); break;
            case Layout.Key.SPACE:
                space();
                lag(lagSpace, k);
                if (!letters && (view.layout() == sym1 || view.layout() == sym2)) {   // пробел возвращает к буквам
                    view.switchLayout(letterLayout(), false, 1);
                    letters = true;
                    after();
                }
                break;
            case Layout.Key.ENTER: enter(); break;
            case Layout.Key.SYM: finishWord(false); view.switchLayout(sym1, false, 1); letters = false; refreshStrip(); break;
            case Layout.Key.MORE: view.switchLayout(view.layout() == sym1 ? sym2 : sym1, true, view.layout() == sym1 ? 1 : -1); break;
            case Layout.Key.ABC: view.switchLayout(letterLayout(), false, 1); letters = true; autoCap(); refreshStrip(); break;
            case Layout.Key.LANG:
                finishWord(false);
                undoFrom = null;
                lastWord = null;
                lang = langs.get((langs.indexOf(lang) + 1) % langs.size());     // по кругу среди включённых
                prefs.edit().putString("lang", lang).apply();
                view.switchLayout(letterLayout(), true, 1);    // и с символов: глобус ведёт к буквам нового языка
                letters = true;
                view.setAbc(abcLabel());
                view.setSpaceLabel(langName());
                autoCap();
                refreshStrip();
                if (tr) trRetarget();                         // переводим с языка раскладки: сменилась раскладка, сменился и он
                break;
            case Layout.Key.EMOJI: openEmoji(); break;
        }
    }

    @Override
    public void onText(String s) {
        hideFill();
        roomAt = 0;                                           // текст меняется: края спросить заново
        fixSpace = false;
        InputConnection ic = ic();
        if (ic == null) return;
        if (es) { esBuf.append(s.toLowerCase()); showEs(); return; }     // буква с долгого нажатия: в запрос
        if (tr) {                                      // в окне перевода и эмодзи идут в набранное
            if (view.emojiShown()) { vibrate(); play(Sounds.KEY); rememberEmoji(s); }
            trIns(s);
            trChanged();
            return;
        }
        if (view.emojiShown()) {
            vibrate();                                 // эмодзи вводится отпусканием: отклик здесь, как у клавиш
            play(Sounds.KEY);
            finishWord(false);
            undoFrom = null;
            put(ic, s);
            rememberEmoji(s);
            return;
        }
        typeChar(s);
    }

    private void rememberEmoji(String s) {
        recent.remove(s);
        recent.add(0, s);
        while (recent.size() > RECENT_MAX) recent.remove(recent.size() - 1);
        saveRecent();
    }

    private void saveRecent() {
        StringBuilder sb = new StringBuilder();
        for (String e : recent) sb.append(e).append('\n');
        prefs.edit().putString("recent", sb.toString()).apply();
    }

    /**
     * Перенос недавних эмодзи: файл emoji-import.txt в папке Lboard (эмодзи через пробел, первый самый
     * свежий) встаёт в начало недавних, а сам файл переименовывается в .done. Gboard свои недавние
     * не отдаёт: они в его закрытой папке, поэтому их переносят так, один раз.
     */
    private void importEmoji() {
        File f = new File(Rules.DIR, "emoji-import.txt");
        if (!f.exists()) return;
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            List<String> add = new ArrayList<String>();
            for (String e : out.toString("UTF-8").trim().split("\\s+")) if (e.length() > 0 && !add.contains(e)) add.add(e);
            for (int i = add.size() - 1; i >= 0; i--) { recent.remove(add.get(i)); recent.add(0, add.get(i)); }
            while (recent.size() > RECENT_MAX) recent.remove(recent.size() - 1);
            saveRecent();
            f.renameTo(new File(Rules.DIR, "emoji-import.done"));
            log("перенесено эмодзи: " + add.size());
        } catch (Throwable e) { log("эмодзи не перенеслись: " + e); }
    }

    // ── переводчик ───────────────────────────────────────────────────────────

    /** Полоса переводчика: направление ("RU → EN"), набранное, занят ли, причина отказа. */
    private void showTr() {
        if (view == null) return;
        view.setTranslate(tr, Translator.label(lang) + " → " + Translator.label(trTarget()), trBuf.toString(), trCur, trBusy, trNote);
    }

    /**
     * Переводим всегда с языка раскладки, на выбранный. Совпали (выбран русский, а раскладка русская):
     * на последний другой из недавних, иначе на английский (с английского на русский).
     */
    private String trTarget() {
        if (!trTo.equals(lang)) return trTo;
        for (String r : trRecent()) if (!r.equals(lang)) return r;
        return "en".equals(lang) ? "ru" : "en";
    }

    /** Недавние языки перевода, свежий первый (до трёх). */
    private List<String> trRecent() {
        List<String> out = new ArrayList<String>();
        for (String r : prefs.getString("trRecent", "").split(",")) if (r.length() > 0 && !out.contains(r)) out.add(r);
        return out;
    }

    /** Языки в списке: недавние сверху, дальше по алфавиту; языка раскладки нет (с него и переводим). */
    private List<String> trChoices() {
        List<String> out = new ArrayList<String>();
        for (String r : trRecent()) if (!r.equals(lang) && java.util.Arrays.asList(Translator.CODES).contains(r)) out.add(r);
        List<String> rest = new ArrayList<String>();
        for (String c : Translator.CODES) if (!c.equals(lang) && !out.contains(c)) rest.add(c);
        java.util.Collections.sort(rest, (a, b) -> Offline.name(a).compareTo(Offline.name(b)));
        out.addAll(rest);
        return out;
    }

    private List<String> trShown;                      // что сейчас в списке выбора, по порядку

    private void trRetarget() {
        trNote = null;
        showTr();
        if (view.pickerShown()) openTrPicker();
        if (trBuf.toString().trim().length() > 0) { view.removeCallbacks(trTask); translateNow(); }
    }

    private void openTrPicker() {
        trShown = trChoices();
        String[] names = new String[trShown.size()];
        boolean[] off = new boolean[names.length];
        for (int i = 0; i < names.length; i++) { names[i] = Offline.name(trShown.get(i)); off[i] = Offline.can(lang, trShown.get(i)); }
        int rec = 0;                                   // недавние стоят первыми: сколько их попало в список
        for (String r : trRecent()) if (rec < trShown.size() && trShown.get(rec).equals(r)) rec++;
        view.showPicker(names, trShown.indexOf(trTarget()), off, rec);
    }

    private void openTranslate() {
        if (pass) return;
        finishWord(false);
        undoFrom = null;
        if (view.emojiShown()) view.showEmoji(false);
        tr = true;
        trBuf.setLength(0); trCur = 0;
        trFor = null; trNote = null; trBusy = false; trEnter = false;
        trTo = prefs.getString("trTo", "en".equals(lang) ? "ru" : "en");
        Offline.init(getFilesDir(), prefs.getBoolean("offlineTr", true));
        shiftManual = false;
        autoCap();
        showTr();
    }

    private void closeTranslate() {
        view.removeCallbacks(trTask);
        trSeq++;                                       // ответ в пути уже не нужен
        InputConnection ic = ic();
        if (ic != null) ic.finishComposingText();      // перевод остаётся в поле
        unknown();
        tr = false;
        trBuf.setLength(0); trCur = 0;
        trBusy = false; trNote = null; trEnter = false;
        view.setTranslate(false, "", "", false, null);
        shiftManual = false;
        after();
    }

    private void trType(String s) {
        boolean isLetter = letter(s);
        trIns(isLetter && shift > 0 ? s.toUpperCase() : s);
        if (isLetter && shift == 1) shift = 0;
        shiftManual = false;
        trChanged();
    }

    /** Пробел в окне перевода: последнее слово исправляется так же, как в обычном наборе. */
    private void trSpace() {
        int st = trCur;
        while (st > 0 && Character.isLetter(trBuf.charAt(st - 1))) st--;
        String w = trBuf.substring(st, trCur);
        Dict d = dict();
        boolean inWord = trCur < trBuf.length() && Character.isLetter(trBuf.charAt(trCur));   // посреди слова не исправляем
        if (w.length() >= 2 && d != null && optAuto && !inWord) {
            Dict.Result r = d.suggest(w);
            if (r.autoFix && r.best != null) { trBuf.replace(st, trCur, r.best); trCur = st + r.best.length(); }
        }
        trIns(" ");
        trChanged();
    }

    private void trDelete() {
        int n = Math.min(trCur, trBuf.length());
        if (n == 0) return;
        int cut = n >= 2 && Character.isLowSurrogate(trBuf.charAt(n - 1)) ? 2 : 1;
        trBuf.delete(n - cut, n);
        trCur = n - cut;
        trChanged();
    }

    /** Курсор в поле перевода на steps знаков (эмодзи целиком). */
    private void trMove(int steps) {
        int c = Math.max(0, Math.min(trCur, trBuf.length()));
        for (int i = 0; i < Math.abs(steps); i++) {
            if (steps < 0 && c > 0) { c--; if (c > 0 && Character.isLowSurrogate(trBuf.charAt(c))) c--; }
            if (steps > 0 && c < trBuf.length()) { c++; if (c < trBuf.length() && Character.isLowSurrogate(trBuf.charAt(c))) c++; }
        }
        if (c == trCur) return;
        trCur = c;
        shiftManual = false;
        autoCap();
        showTr();
    }

    private void trChanged() {
        trNote = null;
        view.removeCallbacks(trTask);
        view.postDelayed(trTask, 600);              // переводим, когда пальцы на миг остановились
        autoCap();
        showTr();
    }

    /**
     * Переводим по предложениям и помним готовые: пока печатаешь, в сеть уходит только последнее,
     * недописанное предложение, а не весь текст заново (у бесплатных переводчиков лимит в день).
     */
    private void translateNow() {
        final String text = trBuf.toString().trim();
        final int seq = ++trSeq;
        final String to = trTarget(), layout = lang;
        if (text.isEmpty()) {
            InputConnection ic = ic();
            if (ic != null) compose(ic, "");
            trFor = "";
            trBusy = false;
            showTr();
            if (trEnter) { trEnter = false; trSend(); }
            return;
        }
        trBusy = true;
        showTr();
        net.execute(() -> {
            String[] parts = text.split("(?<=[.!?…])\\s+");
            StringBuilder out = new StringBuilder();
            String error = null, from = null;
            for (String part : parts) {
                String key = layout + ">" + to + "|" + part, done;
                synchronized (trCache) { done = trCache.get(key); }
                if (done == null) {
                    Translator.Result r = Translator.run(part, layout, to);
                    if (r.error != null) { error = r.error; break; }
                    done = r.text.replaceAll("\\s+$", "");
                    if (from == null) from = r.from;
                    synchronized (trCache) { trCache.put(key, done); }
                }
                if (out.length() > 0) out.append(' ');
                out.append(done);
            }
            final String res = out.toString(), err = error, src = from;
            view.post(() -> {
                if (!tr || seq != trSeq) return;
                trBusy = false;
                if (err != null) { trNote = err; trEnter = false; showTr(); return; }
                InputConnection ic = ic();
                if (ic != null) compose(ic, res);
                trFor = text;
                showTr();
                if (trEnter) { trEnter = false; trSend(); }
            });
        });
    }

    /** Enter в окне перевода: перевод уходит в поле насовсем и отправляется, окно перевода остаётся. */
    private void trEnterKey() {
        String text = trBuf.toString().trim();
        if (text.isEmpty()) { performEnter(); return; }
        if (text.equals(trFor) && !trBusy) { trSend(); return; }
        trEnter = true;                                // перевод ещё не готов: отправим, как придёт
        view.removeCallbacks(trTask);
        translateNow();
    }

    private void trSend() {
        InputConnection ic = ic();
        if (ic != null) ic.finishComposingText();
        unknown();
        trBuf.setLength(0); trCur = 0;
        trFor = null;
        performEnter();
        shiftManual = false;
        autoCap();
        showTr();
    }

    @Override
    public void onLongPress(Layout.Key k) {
        vibrate();
        if (k.emojiOnHold) openEmoji();
        else picker();
    }

    @Override
    public void onDeleteRepeat() { play(Sounds.DEL); delete(); }     // звук на каждый стёртый знак

    /** Начало слова перед курсором для прицела по клавишам. Пароли, поиск эмодзи: прицела нет. */
    @Override
    public String aimPrefix() {
        if (pass || noSugg || es || !letters) return null;
        CharSequence t;
        if (tr) t = trBuf.subSequence(0, Math.min(trCur, trBuf.length()));
        else if (word.length() > 0) return word.toString().toLowerCase();
        else if (!tailOk) return null;
        else t = tail;
        int i = t.length();
        while (i > 0 && Character.isLetter(t.charAt(i - 1))) i--;
        return t.subSequence(i, t.length()).toString().toLowerCase();
    }

    @Override
    public Aim.Prior aimPrior() {
        final Dict d = dict();
        return d == null ? null : d::prefixWeight;
    }

    /** Шагов стрелкой до края поля, по видимым знакам (эмодзи с модификаторами это один шаг). */
    private static int room(InputConnection ic, boolean left) {
        CharSequence t = left ? ic.getTextBeforeCursor(ROOM_MAX, 0) : ic.getTextAfterCursor(ROOM_MAX, 0);
        if (t == null) return Integer.MAX_VALUE;          // поле не ответило: как раньше, без предела
        if (t.length() >= ROOM_MAX) return Integer.MAX_VALUE;   // до края далеко: досчитаем, когда подойдём
        java.text.BreakIterator it = java.text.BreakIterator.getCharacterInstance();
        it.setText(t.toString());
        int k = 0;
        it.first();
        while (it.next() != java.text.BreakIterator.DONE) k++;
        return k;
    }

    private static final int ROOM_MAX = 512;    // дальше края в одном свайпе не уйти: 512 шагов по 11 dp это метры
    // Сколько шагов до краёв, считая и уже отправленные стрелки. Поле обрабатывает стрелки не сразу, и при быстром
    // свайпе туда-сюда его ответ о тексте до курсора отстаёт: по нему клавиатура перелетала край. Поэтому края
    // спрашиваются у поля один раз, когда курсор долго стоял, а дальше счёт свой.
    private int roomL, roomR;
    private long roomAt;

    @Override
    public void onCursor(int steps) {
        if (tr) { trMove(steps); return; }                     // открыт перевод: курсор ходит в его поле
        InputConnection ic = ic();
        if (ic == null) return;
        if (word.length() > 0) { ic.finishComposingText(); dropWord(); refreshStrip(); }
        // Не дальше края текста: стрелка в самом начале (или конце) поля уводит фокус на соседний элемент,
        // и Discord закрывает клавиатуру (свайп по пробелу до упора при правке сообщения).
        long t0 = System.currentTimeMillis();
        if (t0 - roomAt > 600) { roomL = room(ic, true); roomR = room(ic, false); }
        roomAt = t0;
        int n = Math.min(Math.abs(steps), steps < 0 ? roomL : roomR);
        if (n > 0 && n != Integer.MAX_VALUE) {
            if (steps < 0) { roomL -= n; if (roomR != Integer.MAX_VALUE) roomR += n; }
            else { roomR -= n; if (roomL != Integer.MAX_VALUE) roomL += n; }
        }
        for (int i = 0; i < n; i++) sendDownUpKeyEvents(steps < 0 ? DPAD_LEFT : DPAD_RIGHT);
        unknown();
        around = null;
        aroundFix = false;
        long now = System.currentTimeMillis();
        if (now - cursorTick > 35) { cursorTick = now; vibrate(); }       // тик на шаг, не чаще 35 мс
    }

    @Override
    public void onStrip(int cell) { roomAt = 0; fixSpace = false; vibrate(); pick(cell); }

    private String forgetWord;

    /** Долгое нажатие на подсказку: у выученного слова выплывает кнопка "Забыть" (так убирается запомненная опечатка). */
    @Override
    public void onStripLong(int cell) {
        if (view == null || cellWords == null || cell < 0 || cell >= cellWords.length || cellWords[cell] == null) return;
        String w = cellWords[cell];
        Dict d = dict();
        vibrate();
        if (d != null && d.learned(w)) { forgetWord = w; view.showForget(cell); }
        else if (d != null && !w.equals(word.toString()) && d.real(w)) view.flash("Это слово из словаря");
    }

    /** Забытые кнопкой "Забыть": касание по ним в полосе и набор их не возвращают. */
    private final java.util.Set<String> forgotten = new java.util.HashSet<String>();

    private void forgetNow() {
        Dict d = dict();
        String w = forgetWord;
        forgetWord = null;
        if (view == null || w == null || d == null || !d.forget(w)) return;
        forgotten.add(w.toLowerCase());                     // до конца сеанса само не выучится: ни касанием по нему, ни пробелом
        view.forgotDone();
        lastWord = null;                                    // подбор для набранного считается заново
        refreshStrip();
    }

    @Override
    public void onTool(int tool) {
        hideFill();
        roomAt = 0;                                           // текст меняется: края спросить заново
        if (tool >= KeyboardView.TOOL_TR_AT) {                   // касание в поле перевода: курсор туда
            if (tr) { trCur = Math.min(tool - KeyboardView.TOOL_TR_AT, trBuf.length()); shiftManual = false; autoCap(); showTr(); }
            return;
        }
        vibrate();
        if (tool == KeyboardView.TOOL_SETTINGS) {
            // уже открытое окно настроек поднимается, а не открывается второе поверх
            Intent i = new Intent();
            i.setClassName(getPackageName(), "dev.lukider.lboard.SettingsActivity");
            i.addFlags(FLAG_NEW_TASK | FLAG_CLEAR_TOP | FLAG_SINGLE_TOP);
            startActivity(i);
            requestHideSelf(0);
        } else if (tool == KeyboardView.TOOL_FORGET) forgetNow();
        else if (tool == KeyboardView.TOOL_EMOJI) openEmoji();
        else if (tool == KeyboardView.TOOL_TRANSLATE) openTranslate();
        else if (tool == KeyboardView.TOOL_CLIP) openClips();
        else if (tool == KeyboardView.TOOL_ES) openEmojiSearch();
        else if (tool == KeyboardView.TOOL_ES_BACK) { boolean g = esGif; closeEmojiSearch(); if (g) openGifs(); else openEmoji(); }
        else if (tool == KeyboardView.TOOL_GIF) openGifs();
        else if (tool == KeyboardView.TOOL_GIF_BACK) { releaseGifs(); openEmoji(); }
        else if (tool == KeyboardView.TOOL_GIF_SEARCH) openGifSearch();
        else if (tool == KeyboardView.TOOL_GS_GO) runGifSearch();
        else if (tool >= KeyboardView.TOOL_GIF_PICK) sendGif(tool - KeyboardView.TOOL_GIF_PICK);
        else if (tool >= KeyboardView.TOOL_GIF_CAT) gifTopic(tool - KeyboardView.TOOL_GIF_CAT);
        else if (tool == KeyboardView.TOOL_TICK) { }                      // только отклик: меню карточки, вкладки эмодзи
        else if (tool == KeyboardView.TOOL_DOCK) { dockForced = true; refreshStrip(); }
        else if (tool == KeyboardView.TOOL_FIX) fixNow();
        else if (tool == KeyboardView.TOOL_FIX_UNDO) fixUndoNow();
        else if (tool >= KeyboardView.TOOL_ES_PICK) { int i = tool - KeyboardView.TOOL_ES_PICK; if (i < esFound.size()) putEmoji(esFound.get(i)); }
        else if (tool >= KeyboardView.TOOL_DEL_WORDS && tool < KeyboardView.TOOL_ES_PICK) { play(Sounds.DEL); deleteWords(tool - KeyboardView.TOOL_DEL_WORDS); }
        else if (tool == KeyboardView.TOOL_CLIP_BACK) { view.showClips(false, null); after(); }
        else if (tool == KeyboardView.TOOL_CLIP_CLEAR) {              // недавнее целиком, закреплённое остаётся
            long now = System.currentTimeMillis();
            if (now - clearArmed > 3000) { clearArmed = now; view.armClear(true); }
            else {
                clearArmed = 0;
                view.armClear(false);
                List<String> gone = new ArrayList<String>(clips);
                clips.clear();
                for (String e : gone) forget(e);
                lastClip = null;
                dropShot();
                saveClips();
                showClipsNow();
                showChip();
            }
        } else if (tool == KeyboardView.TOOL_CHIP) {
            if (chipWhat == 2) { if (shotFile == null || !shotFile.exists()) dropShot(); else insertShot(); }
            else if (chipWhat == 1 && lastClip != null) { chipUsed = lastClip; pasteEntry(lastClip); }
            after();
        }
        else if (tool == KeyboardView.TOOL_TR_LANG) {                     // та же кнопка и закрывает выбор
            if (view.pickerShown()) view.showPicker(null, 0);
            else openTrPicker();
        }
        else if (tool >= KeyboardView.TOOL_TR_PICK && trShown != null && tool < KeyboardView.TOOL_TR_PICK + trShown.size()) {
            trTo = trShown.get(tool - KeyboardView.TOOL_TR_PICK);
            List<String> rec = trRecent();
            rec.remove(trTo);
            rec.add(0, trTo);
            prefs.edit().putString("trTo", trTo).putString("trRecent", android.text.TextUtils.join(",", rec.subList(0, Math.min(3, rec.size())))).apply();
            view.showPicker(null, 0);
            trNote = null;
            showTr();
            if (trBuf.toString().trim().length() > 0) { view.removeCallbacks(trTask); translateNow(); }
        } else if (tool == KeyboardView.TOOL_TR_CLEAR) {
            trBuf.setLength(0); trCur = 0;
            trChanged();
        } else if (tool == KeyboardView.TOOL_TR_CLOSE) closeTranslate();
        else if (tool == KeyboardView.TOOL_SWITCH) picker();
        else if (tool == KeyboardView.TOOL_HIDE) requestHideSelf(0);
    }

    @Override
    public void onEmojiBack() {
        vibrate();
        view.showEmoji(false);
        autoCap();
        refreshStrip();
    }

    private void openEmoji() {
        importEmoji();
        finishWord(false);
        view.setCells(null, null, null, false, false);
        view.setRecent(recent);
        view.showEmoji(true);
    }

    // ── буфер обмена ─────────────────────────────────────────────────────────
    // История: текст и картинки (скопированные фото лежат файлами в files/clips). Недавнее сверху,
    // закреплённое внизу. Фишка в полосе: самое свежее из трёх, скопированный текст (1,5 мин),
    // скопированная картинка и новый скриншот (по 5 мин).

    private static final int PINS_MAX = 40;
    private final java.util.LinkedHashMap<String, Bitmap> thumbs = new java.util.LinkedHashMap<String, Bitmap>(16, 0.75f, true);
    private final java.util.HashMap<String, Bitmap> chipThumbs = new java.util.HashMap<String, Bitmap>();   // маленькие, для фишки
    private int chipWhat;                                            // что в фишке: 0 ничего, 1 из буфера, 2 скриншот

    private File clipDir() { File d = new File(getFilesDir(), "clips"); d.mkdirs(); return d; }

    private File imgFile(String entry) { return new File(clipDir(), entry.substring(Clip.IMG.length())); }

    /** Скопировали что-то: текст запоминаем сразу, картинку копируем к себе в фоне. Пароли не храним. */
    private void captureClip() {
        if (!optClips || cm == null) return;
        try {
            ClipData d = cm.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return;
            ClipDescription desc = d.getDescription();
            if (desc != null && desc.getExtras() != null && desc.getExtras().getBoolean("android.content.extra.IS_SENSITIVE")) return;
            ClipData.Item item = d.getItemAt(0);
            Uri u = item.getUri();
            if (u != null) {
                if (Files.AUTHORITY.equals(u.getAuthority())) return;      // наша же картинка: скриншот, положенный в буфер
                String mime = null;
                if (desc != null) for (int i = 0; i < desc.getMimeTypeCount(); i++) {
                    String m = desc.getMimeType(i);
                    if (m != null && m.startsWith("image/")) mime = m;
                }
                captureImage(u, mime);
                return;
            }
            CharSequence t = item.getText();
            if (t == null) t = item.coerceToText(this);
            if (t == null) return;
            String text = t.toString();
            if (text.trim().isEmpty() || text.startsWith("content://")) return;
            if (text.length() > 4000) text = text.substring(0, 4000);
            addClip(text);
        } catch (Throwable e) { log("буфер: " + e); }
    }

    /** Картинка из буфера: доступ к ней даётся, пока она в буфере, поэтому файл сразу копируется к себе. */
    private void captureImage(final Uri u, final String hint) {
        io.execute(() -> {
            try {
                String mime = hint != null ? hint : getContentResolver().getType(u);
                if (mime == null || !mime.startsWith("image/")) return;
                java.io.InputStream in = getContentResolver().openInputStream(u);
                if (in == null) return;
                final String entry = storeImage(in, mime);
                if (entry == null) return;
                final Bitmap small = decodeSmall(imgFile(entry), 1, 160);
                if (view != null) view.post(() -> { if (small != null) chipThumbs.put(entry, small); addClip(entry); });
            } catch (Throwable e) { log("картинка из буфера: " + e); }
        });
    }

    /**
     * Картинка в историю: "img-<crc>-<ш>x<в>.<тип>". Одинаковая картинка не плодит копий, а размер карточки
     * виден по имени без чтения файла. Больше 25 МБ и не картинки не храним. null: не вышло.
     */
    private String storeImage(java.io.InputStream in, String mime) throws java.io.IOException {
        File tmp = new File(clipDir(), "tmp-" + System.nanoTime());
        try {
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            FileOutputStream out = new FileOutputStream(tmp);
            byte[] buf = new byte[65536];
            long total = 0;
            int n;
            try {
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    crc.update(buf, 0, n);
                    if ((total += n) > 25L << 20) return null;
                }
            } finally { in.close(); out.close(); }
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            java.io.FileInputStream fi = new java.io.FileInputStream(tmp);
            android.graphics.BitmapFactory.decodeStream(fi, null, o);
            fi.close();
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            String m = mime.toLowerCase();
            String ext = m.contains("png") ? "png" : m.contains("gif") ? "gif" : m.contains("webp") ? "webp" : "jpg";
            String name = "img-" + Long.toHexString(crc.getValue()) + "-" + o.outWidth + "x" + o.outHeight + "." + ext;
            File f = new File(clipDir(), name);
            if (!f.exists() && !tmp.renameTo(f)) return null;
            return Clip.IMG + name;
        } finally { tmp.delete(); }
    }

    /** Уменьшенная копия: шаг вдвое, пока обе стороны не меньше нужных. */
    private static Bitmap decodeSmall(File f, int wantW, int wantH) {
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            android.graphics.BitmapFactory.decodeStream(in, null, o);
            in.close();
            int s = 1;
            while (o.outWidth / (s * 2) >= wantW && o.outHeight / (s * 2) >= wantH) s *= 2;
            android.graphics.BitmapFactory.Options d = new android.graphics.BitmapFactory.Options();
            d.inSampleSize = s;
            in = new java.io.FileInputStream(f);
            Bitmap b = android.graphics.BitmapFactory.decodeStream(in, null, d);
            in.close();
            return b;
        } catch (Throwable e) { return null; }
    }

    /** Картинка для карточки: по её ширине и не выше, чем карточка покажет (лишнее по краям всё равно срезается). */
    private static Bitmap cardThumb(File f, int want) {
        Bitmap b = decodeSmall(f, want, 1);
        if (b == null) return null;
        if (b.getWidth() > want * 1.25f) b = Bitmap.createScaledBitmap(b, want, Math.max(1, Math.round(b.getHeight() * want / (float) b.getWidth())), true);
        int maxH = (int) (b.getWidth() * 0.9f);
        if (b.getHeight() > maxH) b = Bitmap.createBitmap(b, 0, (b.getHeight() - maxH) / 2, b.getWidth(), maxH);
        return b;
    }

    /** Вид просит картинку карточки: из памяти или в фоне с диска. Памяти на них не больше 24 МБ. */
    @Override
    public void onThumb(final Clip c) {
        if (c.file == null || view == null) return;
        Bitmap b = thumbs.get(c.key);
        if (b != null) { c.thumb = b; view.invalidate(); return; }
        final int want = Math.max(200, view.getWidth() / 2);
        io.execute(() -> {
            final Bitmap s = cardThumb(c.file, want);
            if (view == null) return;
            if (s == null) { view.post(() -> { c.failed = true; view.invalidate(); }); return; }
            view.post(() -> {
                c.thumb = s;
                thumbs.put(c.key, s);
                long total = 0;
                for (Bitmap x : thumbs.values()) total += (long) x.getWidth() * x.getHeight() * 4;
                java.util.Iterator<Bitmap> it = thumbs.values().iterator();
                while (total > (24L << 20) && thumbs.size() > 1 && it.hasNext()) { Bitmap x = it.next(); total -= (long) x.getWidth() * x.getHeight() * 4; it.remove(); }
                if (view != null) view.invalidate();
            });
        });
    }

    /** Новое в истории: наверх. Закреплённое не дублируется, лишнее старое уходит вместе с файлом картинки. */
    private void addClip(String entry) {
        if (!pins.contains(entry)) {
            clips.remove(entry);
            clips.add(0, entry);
            while (clips.size() > clipsMax()) forget(clips.remove(clips.size() - 1));
            saveClips();
        }
        lastClip = entry;
        clipAt = System.currentTimeMillis();
        if (view != null && view.clipsShown()) showClipsNow();
        else if (view != null && word.length() == 0 && !tr) updateChip();
    }

    /** Запись ушла из истории: файл картинки и её копии в памяти больше не нужны. */
    private void forget(String entry) {
        if (entry == null || clips.contains(entry) || pins.contains(entry)) return;
        thumbs.remove(entry);
        chipThumbs.remove(entry);
        if (Clip.isImg(entry)) {
            File f = imgFile(entry);
            // свежий скриншот в полосе держится на этой копии: убрали из истории, убирается и из полосы
            if (shotFile != null && shotFile.getAbsolutePath().equals(f.getAbsolutePath())) dropShot();
            f.delete();
        }
        if (entry.equals(lastClip)) chipUsed = entry;
    }

    /** Скриншот в полосе больше не предлагается (убрали из истории, копии нет). */
    private void dropShot() {
        if (shotFile != null) shotDone = shotFile.getPath() + "@" + shotMod;
        if (shotId >= 0) prefs.edit().putLong("shotGone", shotId).apply();   // и после перезапуска клавиатуры не вернётся
        if (chipWhat == 2 && view != null) showChip();
    }

    private File clipsFile() { return new File(getFilesDir(), "clips.txt"); }
    private File pinsFile() { return new File(getFilesDir(), "clips-pinned.txt"); }

    private void loadClips() {
        readClips(clipsFile(), clips);
        readClips(pinsFile(), pins);
        clips.removeAll(pins);
    }

    /** Старые записи "content://..." были картинками, сохранёнными как текст: их не берём. Пропавшие файлы тоже. */
    private void readClips(File f, List<String> to) {
        try {
            if (!f.exists()) return;
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            for (String c : out.toString("UTF-8").split("\u0000")) {
                if (c.length() == 0 || c.startsWith("content://")) continue;
                if (Clip.isImg(c) && !imgFile(c).exists()) continue;
                if (!to.contains(c)) to.add(c);
            }
        } catch (Throwable e) { log("история буфера не прочиталась: " + e); }
    }

    private void saveClips() { writeClips(clipsFile(), clips); writeClips(pinsFile(), pins); }

    /** Запись в фоне: список копируется, файл пишется не в потоке клавиатуры. */
    private void writeClips(final File f, List<String> list) {
        final StringBuilder sb = new StringBuilder();
        for (String c : list) sb.append(c).append('\u0000');
        io.execute(() -> {
            try {
                FileOutputStream out = new FileOutputStream(f);
                out.write(sb.toString().getBytes("UTF-8"));
                out.close();
            } catch (Throwable e) { log("история буфера не сохранилась: " + e); }
        });
    }

    /** Карточки для вида: свежий скриншот (за последний час), недавнее, закреплённое. */
    private List<Clip> clipList() {
        List<Clip> out = new ArrayList<Clip>();
        int id = 0;
        for (String e : clips) out.add(clipOf(e, id++, false));
        for (String e : pins) out.add(clipOf(e, id++, true));
        return out;
    }

    private Clip clipOf(String e, int id, boolean pinned) {
        if (!Clip.isImg(e)) return new Clip(e, e, null, 0, id, pinned, null);
        return new Clip(e, null, imgFile(e), Clip.aspectOf(e), id, pinned, thumbs.get(e));
    }

    private void showClipsNow() { if (view != null) view.showClips(true, clipList()); }

    /** Карточка: вставить, закрепить или открепить, удалить. У свежего скриншота: вставить, закрепить, убрать. */
    @Override
    public void onClip(int action, Clip c) {
        vibrate();
        if (action == KeyboardView.CLIP_PASTE) {
            // буфер остаётся открытым: можно вставлять сколько угодно раз подряд, назад стрелкой в полосе
            if (c.id == -1) insertShot();
            else pasteEntry(c.key);
            after();
            return;
        }
        if (c.id == -1) {
            if (action == KeyboardView.CLIP_PIN) pinShot();
            else shotDone = shotFile == null ? null : shotFile.getPath() + "@" + shotMod;
            showClipsNow();
            return;
        }
        if (action == KeyboardView.CLIP_PIN) {
            if (pins.remove(c.key)) {                                // открепили: первым в недавнее
                clips.remove(c.key);
                clips.add(0, c.key);
                while (clips.size() > clipsMax()) forget(clips.remove(clips.size() - 1));
            } else if (pins.size() >= PINS_MAX) {
                view.flash("Закреплено уже " + PINS_MAX + ": открепи лишнее");
                return;
            } else if (clips.remove(c.key)) pins.add(0, c.key);
        } else if (action == KeyboardView.CLIP_DEL) {
            pins.remove(c.key);
            clips.remove(c.key);
            forget(c.key);
            if (c.key.equals(lastClip)) lastClip = null;
        }
        saveClips();
        showClipsNow();
    }

    /** Закрепить свежий скриншот: он копируется в историю картинкой и встаёт в закреплённое. */
    private void pinShot() {
        final File src = shotFile;
        if (src == null) return;
        shotDone = src.getPath() + "@" + shotMod;
        final String mime = src.getName().toLowerCase().endsWith(".png") ? "image/png" : "image/jpeg";
        io.execute(() -> {
            try {
                final String entry = storeImage(new java.io.FileInputStream(src), mime);
                if (entry == null || view == null) return;
                view.post(() -> {
                    clips.remove(entry);
                    if (!pins.contains(entry)) pins.add(0, entry);
                    saveClips();
                    if (view.clipsShown()) showClipsNow();
                });
            } catch (Throwable e) { log("скриншот не закрепился: " + e); }
        });
    }

    private void pasteEntry(String e) {
        if (Clip.isImg(e)) insertImage(imgFile(e), Clip.mimeOf(e));
        else pasteText(e);
    }

    private void pasteText(String t) {
        InputConnection ic = ic();
        if (ic == null) return;
        if (tr) { trIns(t); trChanged(); return; }                  // в окне перевода вставка идёт в набранное
        finishWord(false);
        undoFrom = null;
        put(ic, t);
    }

    private void openClips() {
        finishWord(false);
        if (view.emojiShown()) view.showEmoji(false);
        shotLook = 0;
        findShot();                                    // свежий скриншот появится, когда папка прочитается
        if (optShot && !shotWarned && checkSelfPermission(Look.PHOTOS) != 0) {
            shotWarned = true;                         // с Android 13 нужен свой доступ к фото: открыть настройки Lboard
            view.flash("Скриншотам нужен доступ ко всем фото");
        }
        view.setCells(null, null, null, false, false);
        clearArmed = 0;
        view.armClear(false, false);                   // буфер открыли заново: корзина сразу на месте
        showClipsNow();
    }

    /** Фишка в полосе: самое свежее из скопированного (текст 1,5 мин, картинка 5 мин) и нового скриншота (5 мин). */
    private void updateChip() {
        if (view == null) return;
        findShot();
        showChip();
    }

    private void showChip() {
        long now = System.currentTimeMillis();
        boolean clip = optClips && lastClip != null && !lastClip.equals(chipUsed)
                && now - clipAt < (Clip.isImg(lastClip) ? 5 * 60_000L : 90_000L)
                && (!Clip.isImg(lastClip) || chipThumbs.get(lastClip) != null);
        boolean shot = shotFresh();
        if (shot && (!clip || shotMod > clipAt)) { chipWhat = 2; view.setChip(null, shotThumb); return; }
        if (clip) {
            chipWhat = 1;
            if (Clip.isImg(lastClip)) view.setChip(null, chipThumbs.get(lastClip));
            else view.setChip(lastClip, null);
            return;
        }
        chipWhat = 0;
        view.setChip(null, null);
    }

    private boolean shotFresh() {
        return optShot && shotFile != null && shotThumb != null && System.currentTimeMillis() - shotMod < 5 * 60_000L
                && !(shotFile.getPath() + "@" + shotMod).equals(shotDone);
    }

    /**
     * Последний скриншот: не чаще раза в 3 секунды и в фоне. Папка со скриншотами бывает на тысячи
     * файлов, и её чтение в потоке клавиатуры давало заметные заминки при наборе. Если папки с прошлого
     * раза не менялись, файлы не перебираются вовсе.
     */
    private void findShot() {
        if (!optShot || shotBusy || view == null) return;
        long now = System.currentTimeMillis();
        if (now - shotLook < 3000) return;
        shotLook = now;
        shotBusy = true;
        final long hadId = shotId;
        final boolean hasThumb = shotThumb != null;
        io.execute(() -> {
            try {
                if (checkSelfPermission(Look.PHOTOS) != 0) {
                    if (!shotLogged) { shotLogged = true; log("скриншоты: нет доступа ко всем фото"); }
                    return;
                }
                // Последний снимок альбома "Screenshots" спрашивается у галереи (MediaStore). Списком файлов папку
                // DCIM/Screenshots при цели Android 13+ прочитать нельзя даже с доступом к фото: listFiles() даёт null.
                Uri images = Uri.parse("content://media/external/images/media");
                long id = -1, added = 0;
                String mime = "image/jpeg";
                android.database.Cursor cur = getContentResolver().query(images, new String[] { "_id", "date_added", "mime_type" },
                        "bucket_display_name = ?", new String[] { "Screenshots" }, "date_added DESC");
                if (cur != null) {
                    try {
                        if (cur.moveToFirst()) {
                            id = cur.getLong(0);
                            added = cur.getLong(1) * 1000;
                            String m = cur.getString(2);
                            if (m != null) mime = m;
                        }
                    } finally { cur.close(); }
                }
                if (id < 0) return;
                if (id == hadId && hasThumb) return;                                  // тот же, что уже показан
                if (id == prefs.getLong("shotGone", -1)) return;                      // его убрали из истории
                if (System.currentTimeMillis() - added > 60 * 60_000L) return;         // старше часа: не свежий
                // копия у себя (files/clips, одинаковые не повторяются): из неё и карточка, и фишка, и вставка
                String entry = storeImage(getContentResolver().openInputStream(Uri.parse("content://media/external/images/media/" + id)), mime);
                if (entry == null) return;
                File copy = new File(clipDir(), entry.substring(Clip.IMG.length()));
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                java.io.FileInputStream in = new java.io.FileInputStream(copy);
                android.graphics.BitmapFactory.decodeStream(in, null, o);
                in.close();
                int sample = 1;
                while (o.outHeight / (sample * 2) >= 320) sample *= 2;          // карточка в буфере крупнее фишки
                android.graphics.BitmapFactory.Options d2 = new android.graphics.BitmapFactory.Options();
                d2.inSampleSize = sample;
                in = new java.io.FileInputStream(copy);
                final Bitmap b = android.graphics.BitmapFactory.decodeStream(in, null, d2);
                in.close();
                if (b == null) return;
                final String shotEntry = entry;
                final long shot = id, mod = added;
                view.post(() -> {
                    if (optClips) addClip(shotEntry);                 // свежий скриншот остаётся в истории буфера
                    shotThumb = b;
                    shotFile = copy;
                    shotMod = mod;
                    shotId = shot;
                    if (view.clipsShown()) showClipsNow();
                    else if (word.length() == 0 && !tr && !es && !view.emojiShown()) showChip();
                });
            } catch (Throwable e) { log("скриншот не прочитался: " + e); }
            finally { shotBusy = false; }
        });
    }

    /** Свежий скриншот в поле: отмечается сразу, чтобы фишка и карточка ушли. */
    private void insertShot() {
        if (shotFile == null) return;
        shotDone = shotFile.getPath() + "@" + shotMod;
        insertImage(shotFile, shotFile.getName().toLowerCase().endsWith(".png") ? "image/png" : "image/jpeg");
    }

    /**
     * Вставка картинки. Поле, которое принимает картинки (contentMimeTypes), получает её сразу; иначе она
     * кладётся в буфер обмена, и её вставляют долгим нажатием в поле. Копия для отдачи готовится в фоне:
     * большое фото в потоке клавиатуры копировалось бы заметно.
     */
    private void insertImage(final File src, final String mime) {
        if (src == null || !src.exists() || view == null) return;
        io.execute(() -> {
            try {
                File dir = Files.dir(this);
                dir.mkdirs();
                long now = System.currentTimeMillis();
                File[] old = dir.listFiles();
                if (old != null) for (File o : old) if (now - o.lastModified() > 60 * 60_000L) o.delete();   // отданное давно уже забрали
                String n = src.getName();
                File out = new File(dir, "lboard-" + now + n.substring(n.lastIndexOf('.')));
                java.io.FileInputStream in = new java.io.FileInputStream(src);
                FileOutputStream os = new FileOutputStream(out);
                byte[] buf = new byte[65536];
                int k;
                while ((k = in.read(buf)) > 0) os.write(buf, 0, k);
                in.close();
                os.close();
                final Uri uri = Uri.parse("content://" + Files.AUTHORITY + "/" + out.getName());
                if (view != null) view.post(() -> commitImage(uri, mime));
            } catch (Throwable e) {
                log("картинка не вставилась: " + e);
                if (view != null) view.post(() -> view.flash("Картинка не вставилась"));
            }
        });
    }

    private void commitImage(Uri uri, String mime) {
        try {
            InputConnection ic = ic();
            boolean ok = false;
            if (ic != null && accepts(mime)) {
                finishWord(false);
                ok = ic.commitContent(new InputContentInfo(uri, new ClipDescription("Картинка", new String[] { mime }), null), GRANT_READ, null);
                unknown();
            }
            if (!ok && cm != null) {
                cm.setPrimaryClip(ClipData.newUri(getContentResolver(), "Картинка", uri));
                view.flash("Картинка в буфере: вставь долгим нажатием в поле");
            }
        } catch (Throwable e) {
            log("картинка не вставилась: " + e);
            view.flash("Картинка не вставилась");
        }
    }

    private boolean accepts(String mime) {
        String[] types;
        try { types = ei == null ? null : ei.contentMimeTypes; } catch (Throwable e) { return false; }   // Android 7.0: поля ещё нет
        if (types == null) return false;
        for (String t : types) if (t.equals(mime) || t.equals("image/*") || t.equals("*/*")) return true;
        return false;
    }

    // ── поиск эмодзи ─────────────────────────────────────────────────────────

    private void openEmojiSearch() {
        if (emojiSearch == null) {
            try { emojiSearch = new EmojiSearch(getAssets().open("emoji-kw.txt")); }
            catch (Throwable e) { log("поиск эмодзи не загрузился: " + e); return; }
        }
        view.showEmoji(false);
        if (!letters) { view.setLayout(letterLayout()); letters = true; }
        es = true;
        esBuf.setLength(0);
        shift = 0; shiftManual = true;                 // запрос строчными
        view.setShift(0);
        showEs();
    }

    private void closeEmojiSearch() {
        es = false;
        esBuf.setLength(0);
        shiftManual = false;
        if (esGif) { esGif = false; view.setGifSearch(false, null); }
        view.setEmojiSearch(false, null, null);
    }

    /** Пустой запрос: недавние; иначе найденное, первыми точные совпадения. */
    private void showEs() {
        String q = esBuf.toString();
        if (esGif) { view.setEmojiSearch(true, q, new ArrayList<String>()); return; }
        esFound = q.trim().isEmpty() ? new ArrayList<String>(recent) : emojiSearch.find(q, recent, 40);
        view.setEmojiSearch(true, q, esFound);
    }

    private void putEmoji(String e) {
        InputConnection ic = ic();
        if (ic == null) return;
        if (tr) { trIns(e); trChanged(); rememberEmoji(e); return; }
        put(ic, e);
        rememberEmoji(e);
    }

    // ── гифки: Tenor без ключа (`Gifs`), только по действию в панели ──────────

    private boolean esGif;                                       // набирают запрос для гифок
    private int gifSel = 1, gifSeq;                              // выбранная тема (сначала тренды); номер загрузки
    private String gifQ;                                         // свой запрос (тогда тема не выбрана)
    private List<Gifs.Gif> gifShown = new ArrayList<Gifs.Gif>(), gifRecent;
    private final java.util.HashMap<String, Object[]> gifLists = new java.util.HashMap<String, Object[]>();   // запрос -> {время, список}
    private final java.util.LinkedHashMap<String, byte[]> gifBytes = new java.util.LinkedHashMap<String, byte[]>(32, 0.75f, true);
    private int gifBytesSize;
    private final ExecutorService gifIo = Executors.newFixedThreadPool(3);

    private File gifRecentFile() { return new File(getFilesDir(), "gif-recent.txt"); }

    private List<Gifs.Gif> gifRecent() {
        if (gifRecent == null) gifRecent = Gifs.loadRecent(gifRecentFile());
        return gifRecent;
    }

    /** Темы: недавние (если есть), тренды, частые. */
    private String[] gifCats() {
        List<String> c = new ArrayList<String>();
        c.add(Gifs.RECENT);
        c.add(Gifs.TRENDS);
        for (String t : Gifs.TOPICS) c.add(t);
        if (gifRecent().isEmpty()) c.remove(0);
        return c.toArray(new String[0]);
    }

    private void openGifs() {
        if (view == null) return;
        finishWord(false);
        view.setCells(null, null, null, false, false);
        view.showGifs(true);                                     // эмодзи сменяются гифками сразу, без клавиш между ними
        if (gifQ != null) { loadGifs(gifQ); return; }
        String[] cats = gifCats();
        int i = Math.max(0, Math.min(cats.length - 1, gifSel));
        if (gifSel > 0 && cats[0] != Gifs.RECENT) i = Math.max(0, gifSel - 1);
        gifTopic(i);
    }

    private void gifTopic(int i) {
        String[] cats = gifCats();
        if (i < 0 || i >= cats.length) return;
        gifQ = null;
        gifSel = i + (cats[0] == Gifs.RECENT ? 0 : 1);           // номер в полном списке, чтобы не съезжал, когда появятся недавние
        view.setGifSearch(false, null);
        if (cats[i] == Gifs.RECENT) {
            releaseGifs();
            gifShown = new ArrayList<Gifs.Gif>(gifRecent());
            view.setGifs(cats, i, gifShown, false, null);
            return;
        }
        loadGifs(cats[i] == Gifs.TRENDS ? null : cats[i].toLowerCase());
    }

    /** null: тренды. Готовый список за последние полчаса берётся сразу, без сети. */
    private void loadGifs(final String query) {
        final String[] cats = gifCats();
        int sel = -1;
        if (gifQ == null) for (int i = 0; i < cats.length; i++) if (query == null ? cats[i] == Gifs.TRENDS : cats[i].toLowerCase().equals(query)) sel = i;
        final int fsel = sel, seq = ++gifSeq;
        final String key = query == null ? "" : query;
        Object[] cached = gifLists.get(key);
        releaseGifs();
        if (cached != null && System.currentTimeMillis() - (Long) cached[0] < 30 * 60_000L) {
            @SuppressWarnings("unchecked") List<Gifs.Gif> l = (List<Gifs.Gif>) cached[1];
            gifShown = l;
            view.setGifs(cats, fsel, l, false, null);
            return;
        }
        gifShown = new ArrayList<Gifs.Gif>();
        view.setGifs(cats, fsel, gifShown, true, null);
        net.execute(() -> {
            final String[] err = new String[1];
            final List<Gifs.Gif> r = query == null ? Gifs.trending(err) : Gifs.search(query, err);
            if (view != null) view.post(() -> {
                if (seq != gifSeq || !view.gifsShown()) return;
                if (r == null) { view.setGifs(cats, fsel, gifShown, false, err[0] != null ? err[0] : "Нет связи с Tenor"); return; }
                if (r.isEmpty()) { view.setGifs(cats, fsel, gifShown, false, "Ничего не нашлось"); return; }
                gifLists.put(key, new Object[] { System.currentTimeMillis(), r });
                gifShown = r;
                view.setGifs(cats, fsel, r, false, null);
            });
        });
    }

    /** Превью прошлого списка отпускаются: анимированные держат память под кадры. Сами байты остаются в памяти. */
    private void releaseGifs() {
        for (Gifs.Gif g : gifShown) {
            if (g.pic instanceof android.graphics.drawable.Animatable) ((android.graphics.drawable.Animatable) g.pic).stop();
            g.pic = null;
            g.asked = false;
            g.failed = false;                                    // при следующем открытии попробуем снова
        }
    }

    private void openGifSearch() {
        releaseGifs();
        view.showGifs(false);
        if (!letters) { view.setLayout(letterLayout()); letters = true; }
        es = true;
        esGif = true;
        esBuf.setLength(0);
        shift = 0; shiftManual = true;
        view.setShift(0);
        view.setGifSearch(true, null);
        showEs();
    }

    private void runGifSearch() {
        String q = esBuf.toString().trim();
        if (q.isEmpty()) return;
        closeEmojiSearch();
        gifQ = q;
        view.setGifSearch(false, q);
        openGifs();
    }

    /** Превью гифки: качается в фоне (копии в памяти до 6 МБ), анимированное на Android 9+, иначе первый кадр. */
    @Override
    public void onGifThumb(final Gifs.Gif g) {
        gifIo.execute(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);   // не отнимать время у прокрутки
            byte[] b;
            synchronized (gifBytes) { b = gifBytes.get(g.preview); }
            if (b == null) {
                String[] err = new String[1];
                b = Gifs.fetch(g.preview, 1_500_000, err);
                if (b == null) { if (view != null) view.post(() -> { g.failed = true; view.invalidate(); }); return; }
                synchronized (gifBytes) {
                    gifBytes.put(g.preview, b);
                    gifBytesSize += b.length;
                    java.util.Iterator<java.util.Map.Entry<String, byte[]>> it = gifBytes.entrySet().iterator();
                    while (gifBytesSize > 6_000_000 && it.hasNext()) { gifBytesSize -= it.next().getValue().length; it.remove(); }
                }
            }
            Object pic = null;
            try {
                if (android.os.Build.VERSION.SDK_INT >= 28) pic = android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(b)));
                else pic = android.graphics.BitmapFactory.decodeByteArray(b, 0, b.length);
            } catch (Throwable e) { log("гифка: превью не открылось: " + e); }
            final Object fp = pic;
            if (fp == null && view != null) { view.post(() -> { g.failed = true; view.invalidate(); }); return; }
            if (fp != null && view != null) view.post(() -> {
                if (!view.gifsShown() || !gifShown.contains(g)) { g.asked = false; return; }   // список уже другой: превью не держим
                if (fp instanceof android.graphics.drawable.Drawable) ((android.graphics.drawable.Drawable) fp).setCallback(view);
                g.bw = g.bh = 0;
                g.alpha = -1;
                g.pic = fp;
                view.invalidate();
            });
        });
    }

    /**
     * Отправить гифку. Поле принимает гифки (Discord, Telegram): сама гифка через commitContent. Не принимает:
     * ссылка на неё, Discord и Telegram сами показывают её гифкой.
     */
    private void sendGif(int i) {
        if (i < 0 || i >= gifShown.size()) return;
        final Gifs.Gif g = gifShown.get(i);
        InputConnection ic = ic();
        if (ic == null || g.sending) return;
        rememberGif(g);
        if (!accepts("image/gif")) { finishWord(false); put(ic, g.page + " "); after(); return; }
        g.sending = true;
        view.invalidate();
        net.execute(() -> {
            String[] err = new String[1];
            byte[] b = Gifs.fetch(g.send, 15_000_000, err);
            File f = null;
            if (b != null) try {
                File dir = Files.dir(this);
                dir.mkdirs();
                long now = System.currentTimeMillis();
                File[] old = dir.listFiles();
                if (old != null) for (File o : old) if (now - o.lastModified() > 60 * 60_000L) o.delete();
                f = new File(dir, "gif-" + g.id.replaceAll("[^0-9A-Za-z]", "") + ".gif");
                FileOutputStream os = new FileOutputStream(f);
                os.write(b);
                os.close();
            } catch (Exception e) { f = null; err[0] = "Гифка не сохранилась"; }
            final File out = f;
            if (view != null) view.post(() -> {
                g.sending = false;
                view.invalidate();
                if (out == null) { view.flash(err[0] != null ? err[0] : "Гифка не скачалась"); return; }
                InputConnection ic2 = ic();
                if (ic2 == null) return;
                boolean ok = false;
                try {
                    Uri uri = Uri.parse("content://" + Files.AUTHORITY + "/" + out.getName());
                    finishWord(false);
                    ok = ic2.commitContent(new InputContentInfo(uri, new ClipDescription("GIF", new String[] { "image/gif" }), Uri.parse(g.page)), GRANT_READ, null);
                    unknown();
                } catch (Throwable e) { log("гифка не вставилась: " + e); }
                if (!ok) { put(ic2, g.page + " "); after(); }
            });
        });
    }

    private void rememberGif(Gifs.Gif g) {
        List<Gifs.Gif> r = gifRecent();
        for (int i = r.size() - 1; i >= 0; i--) if (r.get(i).id.equals(g.id)) r.remove(i);
        r.add(0, g);
        while (r.size() > 40) r.remove(r.size() - 1);
        final List<Gifs.Gif> copy = new ArrayList<Gifs.Gif>(r);
        io.execute(() -> Gifs.saveRecent(gifRecentFile(), copy));
    }

    // ── свайп по стиранию ────────────────────────────────────────────────────

    // Свайп по стиранию: слова, которые сотрутся, выделяются прямо в поле, как у Gboard; отпустил: стёрлись,
    // вернул палец: выделение снимается. Где был курсор и текст перед ним запоминаются в начале свайпа: пока есть
    // выделение, поле отдаёт текст до его начала, а не до курсора.
    private int swipeAt = -1;
    private String swipeText;

    @Override
    public void onDeleteSwipe(int n) {
        InputConnection ic = ic();
        if (ic == null || tr || es) return;                     // в переводчике и поиске эмодзи только счёт над клавишей
        if (swipeAt < 0) {
            if (word.length() > 0) { ic.finishComposingText(); dropWord(); }   // слово как набрано, без исправления
            if (hasSel || expCursor < 0) return;
            CharSequence cs = ic.getTextBeforeCursor(400, 0);
            if (cs == null) return;
            swipeText = cs.toString();
            swipeAt = expCursor;
        }
        ic.setSelection(swipeAt - wordsBack(swipeText, n), swipeAt);
    }

    @Override
    public void onDeleteSwipeEnd(int n) {
        InputConnection ic = ic();
        int at = swipeAt;
        swipeAt = -1;
        if (ic == null) return;
        if (at < 0) { if (n > 0) { play(Sounds.DEL); deleteWords(n); } return; }   // выделить не вышло: стираем по-старому
        if (n <= 0) { ic.setSelection(at, at); unknown(); after(); return; }
        play(Sounds.DEL);
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) {
            ic.commitText("", 1);
            undoFrom = null;
            autoSpace = false;
            unknown();
            after();
        } else {                                                 // поле выделение не показало: стираем от курсора
            ic.setSelection(at, at);
            unknown();
            deleteWords(n);
        }
    }

    /** Сколько знаков занимают n слов перед концом текста (с пробелами за ними). */
    private static int wordsBack(String b, int n) {
        int i = b.length();
        for (int k = 0; k < n && i > 0; k++) {
            while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
            while (i > 0 && !Character.isWhitespace(b.charAt(i - 1))) i--;
        }
        return b.length() - i;
    }

    /** Стереть n слов перед курсором (составляемое слово считается первым). */
    private void deleteWords(int n) {
        InputConnection ic = ic();
        if (ic == null || n <= 0) return;
        undoFrom = null;
        autoSpace = false;
        if (tr || es) {
            StringBuilder b = tr ? trBuf : esBuf;
            int end = tr ? Math.min(trCur, b.length()) : b.length(), i = end;
            for (int k = 0; k < n && i > 0; k++) {
                while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
                while (i > 0 && !Character.isWhitespace(b.charAt(i - 1))) i--;
            }
            b.delete(i, end);
            if (tr) trCur = i;
            if (tr) trChanged(); else showEs();
            return;
        }
        if (word.length() > 0) { word.setLength(0); put(ic, ""); n--; }
        if (n > 0) {
            CharSequence cs = ic.getTextBeforeCursor(400, 0);
            if (cs != null) {
                String b = cs.toString();
                int i = b.length();
                for (int k = 0; k < n && i > 0; k++) {
                    while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
                    while (i > 0 && !Character.isWhitespace(b.charAt(i - 1))) i--;
                }
                if (i < b.length()) cut(ic, b.length() - i);
            }
        }
        after();
    }

    private void picker() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService("input_method");
            if (imm != null) imm.showInputMethodPicker();
        } catch (Throwable ignored) { }
    }

    /** Свои мягкие звуки через медиа: слышны в наушниках и когда телефон на беззвучке. */
    private void initSounds() {
        if (pool != null) return;
        try {
            AudioAttributes aa = new AudioAttributes.Builder().setUsage(USAGE_MEDIA).setContentType(CONTENT_SONIFICATION).build();
            pool = new SoundPool.Builder().setMaxStreams(4).setAudioAttributes(aa).build();
            String[] names = { "key", "space", "del", "enter" };
            for (int i = 0; i < 4; i++) {
                File f = new File(getCacheDir(), "lboard-" + names[i] + "-2.wav");      // новый звук: новое имя файла
                if (!f.exists()) Sounds.write(f, i);
                sounds[i] = pool.load(f.getPath(), 1);
            }
            File q = new File(getCacheDir(), "lboard-silence.wav");
            if (!q.exists()) Sounds.silence(q);
            silentId = pool.load(q.getPath(), 1);
        } catch (Throwable e) { log("звук нажатий не завёлся: " + e); }
    }

    private int silentId;
    private long lastSound;

    /**
     * Клавиатуру открыли: звук будится тишиной заранее. Иначе после паузы (другое приложение, Bluetooth-наушники)
     * система поднимала звук с задержкой, и первые нажатия ждали его, а потом звучали пачкой.
     */
    private void warmSound() {
        if (!optSound) return;
        initSounds();
        long now = android.os.SystemClock.uptimeMillis();
        if (pool == null || silentId == 0 || now - lastSound < 2500) return;
        lastSound = now;
        try { pool.play(silentId, 1f, 1f, 0, 0, 1f); } catch (Throwable ignored) { }
    }

    private void click(Layout.Key k) {
        play(k.type == Layout.Key.DEL ? Sounds.DEL : k.type == Layout.Key.SPACE ? Sounds.SPACE : k.type == Layout.Key.ENTER ? Sounds.ENTER : Sounds.KEY);
    }

    private void play(int i) {
        if (!optSound) return;
        initSounds();
        if (pool == null) return;
        // нажатия, которые клавиатура разобрала разом после заминки, не звучат залпом: ближе 28 мс второй звук лишний
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastSound < 28) return;
        lastSound = now;
        try { pool.play(sounds[i], soundVol, soundVol, 1, 0, 1f); } catch (Throwable ignored) { }
    }

    private void vibrate() {
        if (!optVibro || vib == null) return;
        try { vib.vibrate(VibrationEffect.createPredefined(EFFECT_TICK)); }
        catch (Throwable t) {
            try { vib.vibrate(VibrationEffect.createOneShot(12, 100)); } catch (Throwable ignored) { }
        }
    }

    private static final ExecutorService LOG = Executors.newSingleThreadExecutor();

    /**
     * Система просит памяти (ComponentCallbacks2). Спрятанная клавиатура (TRIM_MEMORY_UI_HIDDEN = 20 и выше)
     * или нехватка во время работы (RUNNING_LOW = 10, RUNNING_CRITICAL = 15) отпускает все картинки: вид
     * нарисуется заново при показе, это дешевле, чем выгрузка всего процесса и новая загрузка словарей.
     */
    public void onTrimMemory(int level) {
        if (level < 10 || view == null) return;
        if (level < 20 && view.isShown()) { view.trimCaches(false); return; }   // на экране: текущий вид нужен
        view.trimCaches(true);
        if (!view.clipsShown()) thumbs.clear();
        io.execute(Offline::release);
        if (view.gifsShown() && !view.isShown()) { view.showGifs(false); releaseGifs(); }
    }

    /*
     * Замеры для журнала: задержка от касания (время события у системы) до того, как буква или пробел ушли в поле,
     * то есть очередь событий плюс вся наша обработка. Отрисовку в чужом приложении отсюда не видно. Сводка и
     * память пишутся, когда клавиатура прячется и набралось не меньше 30 букв: ни таймеров, ни записи на каждое нажатие.
     */
    private final int[] lagChar = new int[513], lagSpace = new int[513];   // [0] = сколько замеров

    private void lag(int[] a, Layout.Key k) {
        if (view == null || a[0] >= a.length - 1) return;
        long t = view.tapAt();
        if (t <= 0) return;
        long ms = android.os.SystemClock.uptimeMillis() - t;
        if (ms < 0 || ms > 3000) return;                // не от этого касания (долгое нажатие, повтор)
        a[++a[0]] = (int) ms;
    }

    private static String lagLine(String what, int[] a) {
        int n = a[0];
        if (n == 0) return what + ": нет";
        int[] v = java.util.Arrays.copyOfRange(a, 1, n + 1);
        java.util.Arrays.sort(v);
        return what + ": " + n + ", обычно " + v[n / 2] + " мс, 95% до " + v[Math.min(n - 1, n * 95 / 100)] + " мс, худшая " + v[n - 1] + " мс";
    }

    private void lagReport() {
        if (lagChar[0] < 30) return;
        final String l = "задержка ввода: " + lagLine("буквы", lagChar) + "; " + lagLine("пробел", lagSpace);
        lagChar[0] = 0; lagSpace[0] = 0;
        long th = 0;
        for (Bitmap b : thumbs.values()) th += (long) b.getWidth() * b.getHeight() * 4;
        int gifs = 0;
        for (Gifs.Gif g : gifShown) if (g.pic != null) gifs++;
        final String what = view == null ? "" : "; картинки: " + view.memLine() + ", буфер " + (th >> 20) + " МБ, гифок " + gifs
                + "; панели: " + view.panelsSeen();
        io.execute(() -> {
            Runtime rt = Runtime.getRuntime();
            long java = (rt.totalMemory() - rt.freeMemory()) >> 20;
            long nat = android.os.Debug.getNativeHeapAllocatedSize() >> 20;
            long pss = android.os.Debug.getPss() >> 10;    // в КБ
            log(l);
            log("память: всего " + pss + " МБ (Java " + java + ", родная " + nat + ")" + what);
        });
    }

    /**
     * Журнал службы (только техническое: что не загрузилось и почему, текста набора в нём нет). Пишется в фоне:
     * запись на /sdcard в потоке клавиатуры заметно тормозит. Больше ~200 КБ: прошлое уходит в log-old.txt.
     */
    static void log(String s) {
        final String line = new SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(new Date()) + "  " + s + "\n";
        LOG.execute(() -> {
            try {
                File f = new File(Rules.LOG);
                if (f.length() > 200_000) {
                    File old = new File(f.getParentFile(), "log-old.txt");
                    old.delete();
                    f.renameTo(old);
                }
                FileOutputStream out = new FileOutputStream(f, true);
                out.write(line.getBytes("UTF-8"));
                out.close();
            } catch (Throwable ignored) { }
        });
    }
}
