package dev.lukider.lboard;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Приложение Lboard. Главная: знак, включение, темы и разделы настроек; раздел открывается своей
 * страницей, назад возвращает на главную. Внизу живой образец клавиатуры: любая настройка видна
 * на нём сразу (тот же Look.apply, что у настоящей). Сзади медленно переливается золотой свет.
 */
public class SettingsActivity extends Activity {

    private static final int PICK_PHOTO = 7, ASK_PHOTOS = 9;

    private SharedPreferences prefs;
    private float dp;
    private FrameLayout root;
    private ScrollView scroll;
    private LinearLayout main, page;
    private KeyboardView sample;
    private SampleKeys sampleKeys;
    private Bitmap photo;
    private final List<View> themeTiles = new ArrayList<View>();
    private LinearLayout setup, photoBox;
    private TextView setupText, setupNote, setupButton;
    private Ui.Seg bgSeg;
    private Ui.Toggle shotToggle;
    private IntroView intro;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("keys", 0);
        dp = getResources().getDisplayMetrics().density;
        Look.initRules(this);
        try { getWindow().setStatusBarColor(Brand.BG); getWindow().setNavigationBarColor(Brand.BG); } catch (Throwable ignored) { }
        photo = Look.loadPhoto(this);

        root = new FrameLayout(this);
        root.addView(new Aurora(this), new FrameLayout.LayoutParams(-1, -1));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, new FrameLayout.LayoutParams(-1, -1));
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        sampleKeys = new SampleKeys(this, prefs);
        sample = new KeyboardView(this, sampleKeys, true);           // образец нажимается: эффекты и смена раскладки на месте
        sampleKeys.attach(sample);
        sample.setStripVisible(true);
        sample.setFixAvailable(true);                                   // как на настоящей: искра "Исправить" в доке
        body.addView(sample, new LinearLayout.LayoutParams(-1, -2));

        main = buildMain();
        scroll.addView(main);
        setContentView(root);
        refresh();
        // при входе то же полное интро, что по нажатию на знак: короткое было сжато вдвое с лишним и казалось
        // скомканным. Нажатие в любом месте сразу ведёт к уходу интро.
        if (b == null) playIntro(true);
    }

    // ── главная ─────────────────────────────────────────────────────────────

    private LinearLayout buildMain() {
        LinearLayout col = column();

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Mark mark = new Mark(this);
        mark.setOnClickListener(v -> playIntro(true));                 // знак повторяет интро
        head.addView(mark, new LinearLayout.LayoutParams(px(48), px(48)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(px(14), 0, 0, 0);
        names.addView(new Wordmark(this), new LinearLayout.LayoutParams(px(200), px(40)));
        TextView by = text("by " + Brand.AUTHOR, 13, Brand.MUTED, false);
        by.setLetterSpacing(0.18f);
        names.addView(by);
        head.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));
        // обучение: маленький вопрос в углу, не мешает
        TextView ask = text("?", 17, Brand.ACCENT, true);
        ask.setGravity(Gravity.CENTER);
        ask.setBackground(box(Brand.CARD, Brand.LINE, 17));
        ask.setOnClickListener(v -> showTour());
        Ui.pressable(ask);
        head.addView(ask, new LinearLayout.LayoutParams(px(34), px(34)));
        col.addView(head, margins(0, 0, 0, 18));

        // включение: видно, только пока клавиатура не включена или не выбрана
        setup = new LinearLayout(this);
        setup.setOrientation(LinearLayout.VERTICAL);
        setup.setPadding(px(16), px(14), px(16), px(16));
        setup.setBackground(box(Brand.CARD_HI, 0x55E8B85C, 18));
        setupText = text("", 16, Brand.TEXT, true);
        setup.addView(setupText, margins(0, 0, 0, 4));
        setupNote = text("В интернет уходит только то, что ты отправил сам: текст для перевода или исправления и поиск гифок", 13, Brand.MUTED, false);
        setup.addView(setupNote);
        setupButton = goldButton("");
        setup.addView(setupButton, margins(0, 12, 0, 0));
        col.addView(setup, margins(0, 0, 0, 4));

        // темы сеткой по две: видны все сразу
        col.addView(section("Тема"));
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout line = null;
        for (int i = 0; i < Theme.ALL.length; i++) {
            final Theme t = Theme.ALL[i];
            if (i % 2 == 0) {
                line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(line, margins(0, 0, 0, 8));
            }
            final LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(px(6), px(6), px(6), px(8));
            cell.setTag(t.id);
            cell.addView(new ThemeTile(this, t), new LinearLayout.LayoutParams(-1, px(86)));
            TextView n = text(t.name, 14, Brand.TEXT, false);
            n.setGravity(Gravity.CENTER);
            cell.addView(n, margins(0, 7, 0, 0));
            cell.setOnClickListener(v -> {
                prefs.edit().putString("theme", t.id).apply();
                cell.setScaleX(0.92f); cell.setScaleY(0.92f);
                cell.animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(Ui.BACK).start();
                refresh();
            });
            themeTiles.add(cell);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMargins(i % 2 == 0 ? 0 : px(4), 0, i % 2 == 0 ? px(4) : 0, 0);
            line.addView(cell, lp);
        }
        // своя тема последней плиткой: выбор открывает её цвета
        final LinearLayout own = new LinearLayout(this);
        own.setOrientation(LinearLayout.VERTICAL);
        own.setGravity(Gravity.CENTER_HORIZONTAL);
        own.setPadding(px(6), px(6), px(6), px(8));
        own.setTag(Theme.CUSTOM);
        customTile = new ThemeTile(this, Theme.custom(prefs));
        own.addView(customTile, new LinearLayout.LayoutParams(-1, px(86)));
        TextView on = text("Своя", 14, Brand.TEXT, false);
        on.setGravity(Gravity.CENTER);
        own.addView(on, margins(0, 7, 0, 0));
        own.setOnClickListener(v -> {
            prefs.edit().putString("theme", Theme.CUSTOM).apply();
            refresh();
            openPage("Своя тема", this::customPage);
        });
        themeTiles.add(own);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, -2, 1f);
        if (Theme.ALL.length % 2 == 1 && line != null) { olp.setMargins(px(4), 0, 0, 0); line.addView(own, olp); }
        else {
            line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            grid.addView(line, margins(0, 0, 0, 8));
            olp.setMargins(0, 0, px(4), 0);
            line.addView(own, olp);
            line.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        }
        col.addView(grid);

        // разделы
        col.addView(section("Настройки"));
        col.addView(category("Клавиши и фон", this::keysPage));
        col.addView(category("Анимации", this::animPage));
        col.addView(category("Набор текста", this::inputPage));
        col.addView(category("Языки и перевод", this::langPage));
        col.addView(category("Быстрые вставки", this::rulesPage));
        col.addView(category("Буфер обмена", this::clipPage));
        col.addView(category("Номера и пароли", this::fillPage));
        col.addView(category("Звук и вибрация", this::feedbackPage));

        col.addView(section("Проба"));
        EditText field = new EditText(this);
        field.setTextColor(Brand.TEXT);
        field.setHintTextColor(Brand.MUTED);
        field.setHint("Напиши что-нибудь");
        field.setBackground(box(Brand.CARD, Brand.LINE, 14));
        field.setPadding(px(14), px(13), px(14), px(13));
        col.addView(field);

        View lic = category("Лицензии", this::licensesPage);
        col.addView(lic, margins(0, 18, 0, 0));

        TextView foot = text(Brand.NAME + " " + Brand.VERSION + "  ·  by " + Brand.AUTHOR, 12, Brand.MUTED, false);
        foot.setGravity(Gravity.CENTER);
        col.addView(foot, margins(0, 26, 0, 0));
        return col;
    }

    // ── страницы разделов ───────────────────────────────────────────────────

    interface Builder { void build(LinearLayout into); }

    /** Авторы и лицензии всего чужого в Lboard (assets/licenses.txt): заголовок раздела подчёркнут строкой из "-". */
    private void licensesPage(LinearLayout p) {
        String all;
        try {
            java.io.InputStream in = getAssets().open("licenses.txt");
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) bo.write(buf, 0, n);
            in.close();
            all = new String(bo.toByteArray(), "UTF-8");
        } catch (Exception e) { all = ""; }
        String[] ls = all.split("\n", -1);
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < ls.length; i++) {
            boolean head = i + 1 < ls.length && ls[i + 1].length() > 2 && ls[i + 1].replace("-", "").isEmpty();
            if (head) {
                licBody(p, body);
                p.addView(section(ls[i]));
                i++;
            } else body.append(ls[i]).append('\n');
        }
        licBody(p, body);
    }

    private void licBody(LinearLayout p, StringBuilder b) {
        String t = b.toString().trim();
        b.setLength(0);
        if (t.isEmpty()) return;
        TextView v = text(t, 12, Brand.TEXT, false);
        v.setLineSpacing(0, 1.15f);
        p.addView(v, margins(4, 0, 4, 4));
    }

    private View category(String title, final Builder b) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(18), px(16), px(16), px(16));
        row.setBackground(box(Brand.CARD, Brand.LINE, 16));
        row.addView(text(title, 16, Brand.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(text("›", 24, Brand.ACCENT, false));
        row.setOnClickListener(v -> openPage(title, b));
        Ui.pressable(row);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(row, margins(0, 0, 0, 8));
        return wrap;
    }

    private TourView tour;

    /** Обучение поверх всего; закрытое один раз больше само не показывается. */
    private void showTour() {
        if (tour != null) return;
        tour = new TourView(this, prefs, () -> {
            root.removeView(tour);
            tour = null;
            prefs.edit().putBoolean("tourDone", true).apply();
        });
        root.addView(tour, new FrameLayout.LayoutParams(-1, -1));
    }

    private String parentTitle;                 // открыт экран внутри раздела: "назад" ведёт в раздел, а не на главную
    private Builder parentPage;

    private void openSub(String title, Builder b, String pt, Builder pb) {
        openPage(title, b);
        parentTitle = pt;
        parentPage = pb;
    }

    private void openPage(String title, Builder b) {
        LinearLayout pg = column();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("‹", 34, Brand.ACCENT, false);
        back.setPadding(px(2), 0, px(16), px(4));
        back.setOnClickListener(v -> closePage());
        head.addView(back);
        head.addView(text(title, 24, Brand.TEXT, true));
        pg.addView(head, margins(0, 0, 0, 10));
        parentPage = null; parentTitle = null;
        b.build(pg);
        page = pg;
        scroll.removeAllViews();
        scroll.addView(pg);
        scroll.scrollTo(0, 0);
        pg.setAlpha(0f);
        pg.setTranslationX(48 * dp);
        pg.animate().alpha(1f).translationX(0).setDuration(320).setInterpolator(Ui.OUT).start();
        refresh();
    }

    private void closePage() {
        if (parentPage != null) {
            Builder pb = parentPage;
            String pt = parentTitle;
            parentPage = null; parentTitle = null;
            openPage(pt, pb);
            page.setTranslationX(-48 * dp);
            return;
        }
        page = null;
        bgSeg = null;
        photoBox = null;
        shotToggle = null;
        shotNoteView = null;
        scroll.removeAllViews();
        scroll.addView(main);
        main.setAlpha(0f);
        main.setTranslationX(-48 * dp);
        main.animate().alpha(1f).translationX(0).setDuration(320).setInterpolator(Ui.OUT).start();
        refresh();
    }

    @Override
    public void onBackPressed() {
        if (intro != null) return;
        if (tour != null) { tour.close(); return; }
        if (page != null) closePage();
        else super.onBackPressed();
    }

    private ThemeTile customTile;

    private static final String[] CUSTOM_KEYS = { "c_bg", "c_key", "c_fn", "c_text", "c_act" };
    private static final String[] CUSTOM_NAMES = { "Фон", "Клавиши", "Служебные клавиши", "Буквы", "Акцент" };
    private static final int[][] CUSTOM_COLORS = {
        { 0xFF000000, 0xFF12100C, 0xFF1C1C1C, 0xFF0B1020, 0xFF161D3D, 0xFF1A1033, 0xFF102016, 0xFF201010, 0xFF2B2B2B, 0xFFD9D4CC, 0xFFF2F2F2, 0xFFFFFFFF },
        { 0xFF1A1712, 0xFF221E17, 0xFF2E2E2E, 0xFF3A3A3A, 0xFF1E2A3A, 0xFF2A1E3A, 0xFF1E3A2A, 0xFF3A1E1E, 0xFF4A4A4A, 0xFFE8E1D4, 0xFFF5F5F5, 0xFFFFFFFF },
        { 0xFF0E0E0E, 0xFF17140F, 0xFF1F1F1F, 0xFF2A2A2A, 0xFF141C28, 0xFF1D1428, 0xFF14281D, 0xFF281414, 0xFF3A3A3A, 0xFFCFC8BC, 0xFFDADADA, 0xFFE8E8E8 },
        { 0xFFF5EFE3, 0xFFFFFFFF, 0xFFD9D9D9, 0xFFE8B85C, 0xFF8FD3FF, 0xFFA8D48A, 0xFFFF9AA2, 0xFFC3A6FF, 0xFF5A4A2A, 0xFF1A1A40, 0xFF222222, 0xFF000000 },
        { 0xFFE8B85C, 0xFFF6D58A, 0xFFFFD740, 0xFFFF8A65, 0xFFFF5252, 0xFFFF80AB, 0xFFB388FF, 0xFF8C9EFF, 0xFF4FC3F7, 0xFF64FFDA, 0xFF69F0AE, 0xFFFFFFFF } };

    /** Своя тема: пять рядов цветов, образец внизу меняется сразу. */
    private void customPage(LinearLayout p) {
        int[] def = { 0xFF12100C, 0xFF221E17, 0xFF17140F, 0xFFF5EFE3, 0xFFE8B85C };
        for (int k = 0; k < CUSTOM_KEYS.length; k++) {
            final String key = CUSTOM_KEYS[k];
            p.addView(label(CUSTOM_NAMES[k]));
            final List<Swatch> row = new ArrayList<Swatch>();
            LinearLayout grid = new LinearLayout(this);
            grid.setOrientation(LinearLayout.VERTICAL);
            int cur = prefs.getInt(key, def[k]);
            for (int r = 0; r < 2; r++) {
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                for (int i = 0; i < 6; i++) {
                    final int color = CUSTOM_COLORS[k][r * 6 + i];
                    final Swatch sw = new Swatch(this, color);
                    sw.on = color == cur;
                    row.add(sw);
                    sw.setOnClickListener(v -> {
                        prefs.edit().putInt(key, color).apply();
                        for (Swatch o : row) { o.on = o == sw; o.invalidate(); }
                        sw.setScaleX(0.85f); sw.setScaleY(0.85f);
                        sw.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(Ui.BACK).start();
                        prefs.edit().putString("theme", Theme.CUSTOM).apply();
                        if (customTile != null) customTile.set(Theme.custom(prefs));
                        refresh();
                    });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(44), 1f);
                    lp.setMargins(px(3), px(3), px(3), px(3));
                    line.addView(sw, lp);
                }
                grid.addView(line);
            }
            p.addView(grid, margins(0, 0, 0, 12));
        }
    }

    /** Цвет для своей темы: скруглённый квадрат, выбранный в золотом кольце. */
    static final class Swatch extends View {
        final int color;
        boolean on;
        private final Paint p = new Paint(1);
        private final RectF r = new RectF();
        Swatch(Context c, int color) { super(c); this.color = color; }
        @Override
        protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight();
            float in = on ? 4.5f * d : 1.5f * d;
            r.set(in, in, w - in, h - in);
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            c.drawRoundRect(r, 9 * d, 9 * d, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(on ? 2.5f * d : 1f * d);
            p.setColor(on ? Brand.ACCENT : Brand.LINE);
            r.set(1.5f * d, 1.5f * d, w - 1.5f * d, h - 1.5f * d);
            c.drawRoundRect(r, 11 * d, 11 * d, p);
        }
    }

    /** Анимации отдельным разделом: выбор сразу показывается на образце внизу. */
    private void animPage(LinearLayout p) {
        p.addView(label("Анимация нажатия"));
        p.addView(new Ui.Seg(this, new String[] { "Нет", "Пружина", "Волна", "Свет", "Искры" }, Look.pick(prefs, "keyFx", KeyboardView.FX_SPRING, 5), i -> {
            prefs.edit().putInt("keyFx", i).apply();
            refresh();
            sample.demoFx();
        }), margins(0, 0, 0, 12));
        p.addView(label("Анимация смены раскладки и языка"));
        p.addView(new Ui.Seg(this, new String[] { "Нет", "Плавно", "Сдвиг", "Пружина" }, Look.pick(prefs, "switchFx", KeyboardView.SW_SLIDE, 4), i -> {
            prefs.edit().putInt("switchFx", i).apply();
            refresh();
            sample.demoSwitch();
        }), margins(0, 0, 0, 12));
    }

    private void keysPage(LinearLayout p) {
        p.addView(label("Высота клавиатуры"));
        p.addView(seg(new String[] { "Ниже", "Обычная", "Выше", "Ещё выше" }, "height", 2, true), margins(0, 0, 0, 12));
        p.addView(label("Скругление клавиш"));
        p.addView(seg(new String[] { "Строгая", "Как в теме", "Круглая" }, "round", 1, true), margins(0, 0, 0, 12));
        p.addView(label("Размер букв"));
        p.addView(seg(new String[] { "Мельче", "Обычные", "Крупнее" }, "textSize", 1, true), margins(0, 0, 0, 12));
        p.addView(toggle("Ряд цифр над буквами", "digits", false));
        p.addView(toggle("Знаки долгого нажатия в углу клавиш", "hints", true));
        p.addView(toggle("Увеличенная буква над пальцем", "popups", true));
        p.addView(label("Скорость долгого нажатия"));
        p.addView(seg(new String[] { "Быстрое", "Обычное", "Медленное" }, "longDelay", 1, false), margins(0, 0, 0, 4));
        p.addView(section("Фон"));
        bgSeg = new Ui.Seg(this, new String[] { "Как в теме", "Своё фото" }, Look.usePhoto(prefs) && photo != null ? 1 : 0, i -> {
            if (i == 1 && photo == null) { pickPhoto(); return; }
            prefs.edit().putString("bg", i == 1 ? "photo" : "theme").apply();
            refresh();
        });
        p.addView(bgSeg, margins(0, 0, 0, 8));
        photoBox = new LinearLayout(this);
        photoBox.setOrientation(LinearLayout.VERTICAL);
        photoBox.addView(label("Затемнение"));
        photoBox.addView(seg(new String[] { "Нет", "30%", "50%", "70%" }, "dim", 1, true), margins(0, 0, 0, 8));
        photoBox.addView(button("Другое фото", v -> pickPhoto()));
        p.addView(photoBox);
    }

    private void inputPage(LinearLayout p) {
        p.addView(toggle("Автоисправление", "auto", true));
        p.addView(suggRow());
        p.addView(toggle("Подстройка границ клавиш под пальцы", "touch", true, "Запоминает, куда ты на самом деле попадаешь по каждой букве, и сдвигает границы под твои пальцы"));
        p.addView(toggle("Заглавная в начале текста", "caps", true));
        p.addView(toggle("Заглавная после . ! и ?", "capsDot", true));
        p.addView(toggle("Точка двойным пробелом", "dot", true));
        p.addView(toggle("Курсор внутрь пары \" и *", "pairs", true));
        p.addView(toggle("Курсор внутрь скобок () [] <>", "brackets", true));
        p.addView(toggle("Быстрое стирание словами", "holdWords", false));
        // красные подчёркивания в полях рисует не клавиатура, а проверка правописания Android: её экран
        p.addView(link("Проверка правописания Android", v -> openSpellCheck()), margins(0, 4, 0, 0));
    }

    /**
     * "Номера и пароли": то, что Android подставляет сам (номера, почта, пароли из Google и менеджеров паролей).
     * Показывается в полосе над клавишами; выключено (везде или в приложении): не показывается нигде.
     */
    private void fillPage(LinearLayout p) {
        p.addView(toggle("Подсказки над клавишами", "autofill", true, "Сохранённые номера, почта и пароли. Выключено: не появляются нигде"));
        if (!prefs.getBoolean("autofill", true)) return;
        java.util.List<String> pk = new java.util.ArrayList<>();
        for (String pkg : prefs.getString("afSeen", "").split(",")) if (!pkg.isEmpty()) pk.add(pkg);
        if (!pk.isEmpty()) {
            p.addView(section("Приложения"));
            for (String pkg : pk) p.addView(appToggle(pkg, appName(pkg)));
        }
        p.addView(link("Все приложения", v -> openSub("Все приложения", this::allAppsPage, "Номера и пароли", this::fillPage)), margins(0, 4, 0, 0));
    }

    /** Все приложения с ярлыком: выключить подсказки заранее, не дожидаясь, пока они там появятся. */
    private void allAppsPage(LinearLayout p) {
        java.util.List<String[]> apps = new java.util.ArrayList<>();
        try {
            Intent i = new Intent("android.intent.action.MAIN").addCategory("android.intent.category.LAUNCHER");
            java.util.Set<String> had = new java.util.HashSet<>();
            for (android.content.pm.ResolveInfo r : getPackageManager().queryIntentActivities(i, 0)) {
                String pkg = r.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !had.add(pkg)) continue;
                CharSequence l = r.loadLabel(getPackageManager());
                apps.add(new String[] { pkg, l == null ? pkg : l.toString() });
            }
        } catch (Throwable ignored) { }
        java.util.Collections.sort(apps, (a, b) -> a[1].compareToIgnoreCase(b[1]));
        for (String[] a : apps) p.addView(appToggle(a[0], a[1]));
    }

    private String appName(String pkg) {
        try {
            CharSequence l = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0));
            if (l != null) return l.toString();
        } catch (Throwable ignored) { }
        return pkg;
    }

    /** Переключатель приложения; тронутое попадает в список "Приложения" на странице раздела. */
    private View appToggle(final String pkg, String name) {
        final Ui.Toggle sw = new Ui.Toggle(this, prefs.getBoolean("af:" + pkg, true));
        return row(name, sw, x -> {
            sw.set(!sw.on);
            String seen = prefs.getString("afSeen", "");
            boolean in = false;
            for (String q : seen.split(",")) in |= q.equals(pkg);
            SharedPreferences.Editor ed = prefs.edit().putBoolean("af:" + pkg, sw.on);
            if (!in) ed.putString("afSeen", seen.isEmpty() ? pkg : seen + "," + pkg);
            ed.apply();
        });
    }

    /** Ручка перетаскивания: три полоски. */
    static final class Grip extends View {
        private final Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
        Grip(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            gp.setColor(Brand.MUTED);
            gp.setStrokeWidth(2 * d);
            gp.setStrokeCap(Paint.Cap.ROUND);
            float cx = getWidth() / 2f, cy = getHeight() / 2f, w = 7 * d;
            for (int i = -1; i <= 1; i++) c.drawLine(cx - w, cy + i * 5 * d, cx + w, cy + i * 5 * d, gp);
        }
    }

    /**
     * Перетаскивание строки раскладки за ручку: строка едет за пальцем, соседняя, через середину которой она
     * прошла, переезжает на её место с анимацией. Отпустил: строка встаёт на место, порядок сохраняется.
     * Сама перетаскиваемая строка из списка не вынимается (иначе касание оборвётся), переставляются соседи.
     */
    private View.OnTouchListener dragger(final LinearLayout box, final View item, final List<View> items, final List<String> order) {
        final float[] st = new float[2];              // где палец начал, сколько уже учтено перестановками
        return (gv, e) -> {
            switch (e.getActionMasked()) {
                case 0: {                              // палец лёг
                    st[0] = e.getRawY(); st[1] = 0;
                    scroll.requestDisallowInterceptTouchEvent(true);
                    item.animate().cancel();
                    item.setTranslationZ(8 * dp);                 // поверх соседей, пока едет (без увеличения: обрезалось бы по краям)
                    return true;
                }
                case 2: {                              // ведёт
                    float dy = e.getRawY() - st[0] - st[1];
                    int i = items.indexOf(item);
                    if (dy > 0 && i < items.size() - 1) {
                        View nb = items.get(i + 1);
                        float h = nb.getHeight();
                        if (dy > h / 2f) {
                            box.removeView(nb); box.addView(nb, i);
                            items.remove(i + 1); items.add(i, nb);
                            order.add(i, order.remove(i + 1));
                            nb.setTranslationY(item.getHeight());
                            nb.animate().translationY(0).setDuration(200).setInterpolator(Ui.OUT).start();
                            st[1] += h; dy -= h;
                            tick();
                        }
                    } else if (dy < 0 && i > 0) {
                        View nb = items.get(i - 1);
                        float h = nb.getHeight();
                        if (-dy > h / 2f) {
                            box.removeView(nb); box.addView(nb, i);
                            items.remove(i - 1); items.add(i, nb);
                            order.add(i, order.remove(i - 1));
                            nb.setTranslationY(-item.getHeight());
                            nb.animate().translationY(0).setDuration(200).setInterpolator(Ui.OUT).start();
                            st[1] -= h; dy += h;
                            tick();
                        }
                    }
                    // не дальше краёв списка: строка не уезжает под заголовок и за экран
                    int at = items.indexOf(item);
                    float above = 0, below = 0;
                    for (int k = 0; k < items.size(); k++) { if (k < at) above += items.get(k).getHeight(); else if (k > at) below += items.get(k).getHeight(); }
                    item.setTranslationY(Math.max(-above, Math.min(below, dy)));
                    return true;
                }
                case 1: case 3: {                      // отпустил
                    scroll.requestDisallowInterceptTouchEvent(false);
                    item.animate().translationY(0).setDuration(220).setInterpolator(Ui.OUT)
                            .withEndAction(() -> item.setTranslationZ(0)).start();
                    StringBuilder sb = new StringBuilder();
                    for (String c : order) sb.append(sb.length() > 0 ? "," : "").append(c);
                    prefs.edit().putString("langOrder", sb.toString()).apply();
                    refresh();
                    return true;
                }
            }
            return true;
        };
    }

    /** Лёгкий отклик пальцу при перестановке. */
    private void tick() { if (scroll != null) scroll.performHapticFeedback(1); }

    private static final String[] SUGG_KEYS = { "sugg", "next", "phrase", "forms" };

    /**
     * "Подсказки": один общий выключатель, четыре вида внутри своим экраном. Нажатие на строку открывает экран,
     * на переключатель включает или выключает все подсказки разом (выбор внутри при этом сохраняется).
     */
    private final Demos[] sugDemo = new Demos[1];

    private View suggRow() {
        // включён, если включён общий и хоть один вид внутри: иначе переключатель врал бы "включено" при пустой полосе
        boolean any = false;
        for (String k : SUGG_KEYS) any |= prefs.getBoolean(k, true);
        final Ui.Toggle sw = new Ui.Toggle(this, prefs.getBoolean("suggAll", true) && any);
        sw.own = true;                                          // нажатие ловит сам переключатель, а не строка
        sw.setOnClickListener(x -> {
            sw.set(!sw.on);
            SharedPreferences.Editor ed = prefs.edit().putBoolean("suggAll", sw.on);
            boolean anyOn = false;
            for (String k : SUGG_KEYS) anyOn |= prefs.getBoolean(k, true);
            if (sw.on && !anyOn) for (String k : SUGG_KEYS) ed.putBoolean(k, true);    // внутри всё выключено: включаем все
            ed.apply();
            refresh();
            if (sugDemo[0] != null) sugDemo[0].invalidate();
        });
        View v = row("Подсказки", sw, x -> openSub("Подсказки", this::suggPage, "Набор текста", this::inputPage));
        LinearLayout row = (LinearLayout) ((LinearLayout) v).getChildAt(0);
        // как у соседних строк: живая картинка слева (подсказка над полем встаёт в текст), переключатель в том же столбце;
        // стрелка, что строка открывает экран, стоит сразу за названием, а не перед переключателем
        Demos demo = new Demos(this, "sugg", sw);
        sugDemo[0] = demo;
        // нажатие ловит сам переключатель, и строка его не видит: проседание и отскок плитки, как у соседних, вручную
        final View tile = row;
        sw.setOnTouchListener((view, e) -> {
            int act = e.getActionMasked();
            if (act == 0) tile.animate().scaleX(0.965f).scaleY(0.965f).setDuration(90).setInterpolator(Ui.OUT).start();
            else if (act == 1 || act == 3) tile.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(Ui.BACK).start();
            return false;
        });
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(px(74), px(40));
        dl.setMargins(0, 0, px(12), 0);
        row.addView(demo, 0, dl);
        TextView t = (TextView) row.getChildAt(1);
        row.removeView(t);
        LinearLayout name = new LinearLayout(this);
        name.setOrientation(LinearLayout.HORIZONTAL);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.addView(t, new LinearLayout.LayoutParams(-2, -2));
        TextView arrow = text("›", 22, Brand.ACCENT, false);
        arrow.setPadding(px(8), 0, 0, px(3));
        name.addView(arrow, new LinearLayout.LayoutParams(-2, -2));
        row.addView(name, 1, new LinearLayout.LayoutParams(0, -2, 1f));
        return v;
    }

    private void suggPage(LinearLayout p) {
        p.addView(toggle("Во время набора слова", "sugg", true));
        p.addView(toggle("Следующее слово", "next", true));
        p.addView(toggle("Целые фразы", "phrase", true, "После слова предлагает сразу 2-4 следующих. Учится на твоих фразах"));
        p.addView(toggle("Формы слов под соседние", "forms", true, "После \"она\" подсказывает \"пошла\", после \"в\" \"школе\""));
    }

    /** Строка-ссылка: подпись и стрелка, вся строка нажимается. */
    private View link(String title, View.OnClickListener on) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(18), px(16), px(16), px(16));
        row.setBackground(box(Brand.CARD, Brand.LINE, 16));
        row.addView(text(title, 16, Brand.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(text("›", 24, Brand.ACCENT, false));
        row.setOnClickListener(on);
        Ui.pressable(row);
        return row;
    }

    /** Экран проверки правописания системы (там её выключают); нет такого: список клавиатур, иначе настройки. */
    private void openSpellCheck() {
        Intent[] tries = {
            new Intent().setClassName("com.android.settings", "com.android.settings.Settings$SpellCheckersSettingsActivity"),
            new Intent("android.settings.INPUT_METHOD_SETTINGS"),
            new Intent("android.settings.SETTINGS") };
        for (Intent i : tries) {
            try { startActivity(i); return; } catch (Throwable ignored) { }
        }
    }

    private void langPage(LinearLayout p) {
        // раскладки: глобус переключает по кругу между включёнными, выключить все нельзя
        p.addView(section("Раскладки"));
        // порядок, в котором глобус перебирает включённые раскладки: строки перетаскиваются за ручку слева
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final List<String> order = new ArrayList<String>(java.util.Arrays.asList(Look.langOrder(prefs)));
        final List<View> items = new ArrayList<View>();
        final List<Ui.Toggle> sws = new ArrayList<Ui.Toggle>();
        for (final String code : order) {
            final Ui.Toggle sw = new Ui.Toggle(this, Look.langOn(prefs, code));
            sws.add(sw);
            final String key = code.equals("ru") ? "langRu" : code.equals("uk") ? "langUk" : "langEn";
            View v = row(code.equals("ru") ? "Русская" : code.equals("uk") ? "Українська" : "English", sw, x -> {
                boolean on = !sw.on;
                int left = 0;
                for (Ui.Toggle o : sws) if (o != sw && o.on) left++;
                if (!on && left == 0) {                     // последняя включённая: только качнуть
                    sw.setTranslationX(6 * dp);
                    sw.animate().translationX(0).setDuration(380).setInterpolator(Ui.BACK).start();
                    return;
                }
                sw.set(on);
                prefs.edit().putBoolean(key, on).apply();
            });
            LinearLayout r = (LinearLayout) ((LinearLayout) v).getChildAt(0);
            Grip g = new Grip(this);
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(px(30), px(36));
            gl.setMargins(-px(6), 0, px(6), 0);
            r.addView(g, 0, gl);
            g.setOnTouchListener(dragger(box, v, items, order));
            items.add(v);
            box.addView(v);
        }
        p.addView(box);
        // переводчик: на какой язык переводить (то же меняется кнопкой в полосе клавиатуры)
        Offline.init(getFilesDir(), prefs.getBoolean("offlineTr", true));
        // перевод без интернета: языковые пакеты Mozilla, каждый качается по нажатию
        p.addView(section("Перевод без интернета"));
        final Ui.Toggle offSw = new Ui.Toggle(this, prefs.getBoolean("offlineTr", true));
        p.addView(row("Переводить без интернета скачанными языками", offSw, v -> { offSw.set(!offSw.on); prefs.edit().putBoolean("offlineTr", offSw.on).apply(); Offline.on = offSw.on; }));
        if (!Offline.engine()) { p.addView(label("На этом телефоне перевод без интернета недоступен")); return; }
        packs = new LinearLayout(this);
        packs.setOrientation(LinearLayout.VERTICAL);
        p.addView(packs);
        fillPacks();
    }

    private LinearLayout packs;
    private boolean packsAll;
    private volatile String busy;                     // язык, который сейчас качается
    private String armed;                             // язык, удаление которого ждёт второго нажатия

    private void fillPacks() {
        packs.removeAllViews();
        java.util.TreeMap<String, Offline.Lang> cat = null;
        try { cat = Offline.catalog(false); } catch (Exception ignored) { }
        if (cat == null) {
            final TextView b = button("Загрузить список языков", null);
            b.setOnClickListener(v -> {
                b.setText("Загружаю...");
                new Thread(() -> {
                    boolean ok;
                    try { ok = Offline.catalog(true) != null; } catch (Exception e) { ok = false; }
                    final boolean fine = ok;
                    runOnUiThread(() -> { if (fine) fillPacks(); else b.setText("Нет сети. Попробовать ещё раз"); });
                }).start();
            });
            packs.addView(b, margins(0, 0, 0, 8));
            return;
        }
        packs.addView(englishRow());                     // английский есть в каждом пакете: строка без кнопки
        boolean any = false;
        for (Offline.Lang l : byName(cat)) if (Offline.installed(l.code) || l.code.equals(busy)) { packs.addView(packRow(l)); any = true; }
        if (!packsAll) {
            packs.addView(button("Добавить язык", v -> { packsAll = true; fillPacks(); }), margins(0, 0, 0, 8));
            return;
        }
        packs.addView(section("Все языки"));
        for (Offline.Lang l : byName(cat)) if (!Offline.installed(l.code) && !l.code.equals(busy)) packs.addView(packRow(l));
    }

    private List<Offline.Lang> byName(java.util.TreeMap<String, Offline.Lang> cat) {
        List<Offline.Lang> ls = new ArrayList<Offline.Lang>(cat.values());
        java.util.Collections.sort(ls, (a, b) -> Offline.name(a.code).compareTo(Offline.name(b.code)));
        return ls;
    }

    private View englishRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(16), px(10), px(10), px(10));
        row.setBackground(box(Brand.CARD, Brand.LINE, 14));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text("Английский", 15, Brand.TEXT, false));
        col.addView(text("Уже есть, скачивать не нужно", 12, Brand.MUTED, false));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(row, margins(0, 0, 0, 8));
        return wrap;
    }

    private View packRow(final Offline.Lang l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(16), px(10), px(10), px(10));
        row.setBackground(box(Brand.CARD, Brand.LINE, 14));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(Offline.name(l.code), 15, Brand.TEXT, false));
        boolean inst = Offline.installed(l.code);
        long mb = ((inst ? Offline.used(l.code) : l.size()) + (1 << 19)) >> 20;
        String dirs = l.to != null && l.from != null ? "" : l.to != null ? ", только на английский" : ", только с английского";
        final TextView sub = text(mb + " МБ" + dirs, 12, Brand.MUTED, false);
        col.addView(sub);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView act = text(l.code.equals(busy) ? "..." : inst ? "Удалить" : "Скачать", 14, inst ? Brand.MUTED : Brand.ACCENT, true);
        act.setPadding(px(12), px(8), px(12), px(8));
        act.setBackground(box(Brand.CARD_HI, inst ? Brand.LINE : Brand.ACCENT, 12));
        Ui.pressable(act);
        act.setOnClickListener(v -> {
            if (busy != null) return;
            if (Offline.installed(l.code)) {
                if (!l.code.equals(armed)) {                     // удаление со второго нажатия
                    armed = l.code;
                    act.setText("Точно?");
                    act.setTextColor(0xFFE5484D);
                    act.postDelayed(() -> { if (l.code.equals(armed)) { armed = null; act.setText("Удалить"); act.setTextColor(Brand.MUTED); } }, 3000);
                    return;
                }
                armed = null;
                Offline.remove(l.code);
                if (l.code.equals(prefs.getString("trTo", "en")) && !java.util.Arrays.asList(Translator.BASE_CODES).contains(l.code)) prefs.edit().putString("trTo", "en").apply();
                fillPacks();
                return;
            }
            busy = l.code;
            act.setText("0%");
            new Thread(() -> {
                String err = null;
                try {
                    Offline.install(l, (done, total) -> {
                        if (total <= 0) return;
                        final int pc = (int) Math.min(99, done * 100 / total);
                        runOnUiThread(() -> act.setText(pc + "%"));
                    });
                } catch (Exception e) { err = e.getMessage(); }
                final String why = err;
                runOnUiThread(() -> {
                    busy = null;
                    if (why != null) { sub.setText(why); act.setText("Скачать"); return; }
                    fillPacks();
                });
            }).start();
        });
        row.addView(act);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(row, margins(0, 0, 0, 8));
        return wrap;
    }

    /** Быстрые вставки одной страницей: включить, добавить и сам список. */
    private void rulesPage(LinearLayout p) {
        p.addView(toggle("Включено", "rules", true));
        p.addView(toggle("Срабатывать и посреди слова", "rulesIn", true));
        View gap = new View(this);
        p.addView(gap, new LinearLayout.LayoutParams(1, px(4)));
        new RulesPanel(this).build(p);
    }

    private void clipPage(LinearLayout p) {
        p.addView(toggle("История скопированного", "clips", true));
        p.addView(label("Сколько записей хранить"));
        p.addView(seg(new String[] { "10", "30", "50", "100" }, "clipsMax", 1, false), margins(0, 0, 0, 12));
        shotToggle = new Ui.Toggle(this, prefs.getBoolean("shot", false) && hasPhotos());
        p.addView(row("Свежие скриншоты в истории", shotToggle, v -> {
            if (!shotToggle.on && !hasPhotos()) {              // включают: сначала спросить доступ к фото
                prefs.edit().putBoolean("shotWant", true).apply();
                if (askedOnce && !shouldShowRequestPermissionRationale(Look.PHOTOS)) openAppSettings();   // спросить уже нельзя
                else requestPermissions(Look.photoPerms(), ASK_PHOTOS);
                return;
            }
            shotToggle.set(!shotToggle.on);
            prefs.edit().putBoolean("shot", shotToggle.on).putBoolean("shotWant", shotToggle.on).apply();
            shotNote();
        }));
        // хотят скриншоты, а доступа ко всем фото нет (выбрали "только выбранные" или отказали): что не так и куда нажать
        shotNoteView = text("Нет доступа ко всем фото. Открыть разрешения", 13, Brand.ACCENT, false);
        shotNoteView.setPadding(px(18), 0, px(18), px(10));
        shotNoteView.setOnClickListener(v -> openAppSettings());
        p.addView(shotNoteView);
        shotNote();
    }

    private TextView shotNoteView;
    private boolean askedOnce;

    private void shotNote() {
        if (shotNoteView == null) return;
        shotNoteView.setVisibility(prefs.getBoolean("shotWant", prefs.getBoolean("shot", false)) && !hasPhotos() ? View.VISIBLE : View.GONE);
    }

    /** Страница Lboard в настройках Android: там "Фото и видео" -> "Разрешить все". */
    private void openAppSettings() {
        try { startActivity(new Intent("android.settings.APPLICATION_DETAILS_SETTINGS", android.net.Uri.parse("package:" + getPackageName()))); }
        catch (Throwable ignored) { }
    }

    private boolean hasPhotos() { return checkSelfPermission(Look.PHOTOS) == 0; }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != ASK_PHOTOS) return;
        askedOnce = true;
        boolean ok = hasPhotos();                             // ко всем фото: "только выбранные" скриншотов не покажут
        prefs.edit().putBoolean("shot", ok).apply();
        if (shotToggle != null) shotToggle.set(ok);
        shotNote();
    }

    private void feedbackPage(LinearLayout p) {
        p.addView(toggle("Вибрация", "vibro", true));
        p.addView(toggle("Звук нажатий", "sound", false));
        p.addView(label("Громкость звука"));
        p.addView(seg(new String[] { "Тихо", "Средне", "Громко" }, "soundVol", 1, false));
    }

    // ── интро ───────────────────────────────────────────────────────────────

    /** Интро поверх всего; когда уходит, карточки главной поднимаются каскадом. */
    private void playIntro(boolean full) {
        if (intro != null) return;
        if (page != null) closePage();
        for (int i = 0; i < main.getChildCount(); i++) main.getChildAt(i).setAlpha(0f);
        sample.setAlpha(0f);
        intro = new IntroView(this, full, () -> {
            root.removeView(intro);
            intro = null;
            for (int i = 0; i < main.getChildCount(); i++) Ui.rise(main.getChildAt(i), 40L * Math.min(i, 12), dp);
            sample.setTranslationY(60 * dp);
            sample.animate().alpha(1f).translationY(0).setStartDelay(160).setDuration(620).setInterpolator(Ui.OUT).start();
            if (!prefs.getBoolean("tourDone", false)) showTour();          // впервые: рассказать о неочевидном
        });
        root.addView(intro, new FrameLayout.LayoutParams(-1, -1));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (sampleKeys != null) sampleKeys.release();               // звуки образца
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSetup();
        // Скриншоты были включены, а доступа к фото нет: с Android 13 (и с целью 34) это отдельное разрешение,
        // старое на него не переносится. Спрашиваем один раз сами, иначе скриншоты молча пропадали.
        if (prefs.getBoolean("shot", false) && !hasPhotos() && !prefs.getBoolean("askedMediaImages", false)) {
            prefs.edit().putBoolean("askedMediaImages", true).putBoolean("shotWant", true).apply();
            requestPermissions(Look.photoPerms(), ASK_PHOTOS);
        }
        // доступ мог поменяться в настройках Android: переключатель и подсказка по факту
        if (prefs.getBoolean("shotWant", false) && hasPhotos() && !prefs.getBoolean("shot", false)) prefs.edit().putBoolean("shot", true).apply();
        if (shotToggle != null) shotToggle.set(prefs.getBoolean("shot", false) && hasPhotos());
        shotNote();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) refreshSetup();             // окно выбора клавиатуры закрылось
    }

    /** Образец и отметки после любой смены. */
    private void refresh() {
        String theme = prefs.getString("theme", Theme.DEFAULT);
        for (View t : themeTiles) {
            boolean on = theme.equals(t.getTag());
            t.setBackground(on ? box(Brand.CARD_HI, Brand.ACCENT, 16) : null);
        }
        boolean usePhoto = Look.usePhoto(prefs) && photo != null;
        if (bgSeg != null) bgSeg.select(usePhoto ? 1 : 0);
        if (photoBox != null) {
            if (usePhoto && photoBox.getVisibility() != View.VISIBLE) {     // блок фото проявляется, а не выскакивает
                photoBox.setAlpha(0f);
                photoBox.setTranslationY(-8 * dp);
                photoBox.setVisibility(View.VISIBLE);
                photoBox.animate().alpha(1f).translationY(0).setDuration(260).setInterpolator(Ui.OUT).start();
            } else if (!usePhoto) photoBox.setVisibility(View.GONE);
        }
        sample.softNext();                                          // смена настроек перетекает, нажатия нет
        sampleKeys.reset();
        Look.apply(sample, prefs, photo);
    }

    // ── фото ────────────────────────────────────────────────────────────────

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i, PICK_PHOTO); } catch (Throwable e) { KeysService.log("галерея не открылась: " + e); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK_PHOTO) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { refresh(); return; }
        final Uri uri = data.getData();
        final int width = getResources().getDisplayMetrics().widthPixels;
        new Thread(() -> {
            final boolean ok = Look.savePhoto(this, uri, width);
            final Bitmap b = ok ? Look.loadPhoto(this) : null;
            runOnUiThread(() -> {
                if (b != null) {
                    photo = b;
                    prefs.edit().putString("bg", "photo").putInt("photoV", (int) (System.currentTimeMillis() / 1000)).apply();
                }
                refresh();
            });
        }).start();
    }

    // ── включение ───────────────────────────────────────────────────────────

    /** Включена ли клавиатура в системе и выбрана ли сейчас. */
    private void refreshSetup() {
        boolean enabled = false, selected = false;
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService("input_method");
            List<InputMethodInfo> list = imm == null ? null : imm.getEnabledInputMethodList();
            if (list != null) for (InputMethodInfo i : list) if (getPackageName().equals(i.getPackageName())) enabled = true;
            String cur = Settings.Secure.getString(getContentResolver(), "default_input_method");
            selected = cur != null && cur.startsWith(getPackageName() + "/");
        } catch (Throwable ignored) { }
        if (selected) { setup.setVisibility(View.GONE); return; }
        setup.setVisibility(View.VISIBLE);
        if (!enabled) {
            setupText.setText("Lboard ещё не включена");
            setupNote.setVisibility(View.VISIBLE);
            setupButton.setText("Включить");
            setupButton.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        } else {
            setupText.setText("Lboard включена, но не выбрана");
            setupNote.setVisibility(View.GONE);
            setupButton.setText("Выбрать");
            setupButton.setOnClickListener(v -> {
                InputMethodManager imm = (InputMethodManager) getSystemService("input_method");
                if (imm != null) imm.showInputMethodPicker();
            });
        }
    }

    // ── помощники ───────────────────────────────────────────────────────────

    private int px(float v) { return Math.round(v * dp); }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(px(18), px(26), px(18), px(24));
        return c;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView section(String s) {
        TextView t = text(s.toUpperCase(), 12, Brand.ACCENT, true);
        t.setPadding(px(4), px(24), 0, px(10));
        t.setLetterSpacing(0.16f);
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, 13, Brand.MUTED, false);
        t.setPadding(px(4), 0, 0, px(6));
        return t;
    }

    private GradientDrawable box(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius * dp);
        g.setStroke(px(1), stroke);
        return g;
    }

    private TextView button(String s, View.OnClickListener on) {
        TextView t = text(s, 15, Brand.TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(10), px(13), px(10), px(13));
        t.setBackground(box(Brand.CARD, Brand.LINE, 14));
        t.setOnClickListener(on);
        Ui.pressable(t);
        return t;
    }

    private TextView goldButton(String s) {
        TextView t = text(s, 16, 0xFF1A1206, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(10), px(13), px(10), px(13));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { Brand.GOLD_HI, Brand.GOLD_LO });
        g.setCornerRadius(14 * dp);
        t.setBackground(g);
        Ui.pressable(t);
        return t;
    }

    private LinearLayout.LayoutParams margins(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(px(l), px(t), px(r), px(b));
        return p;
    }

    /** Выбор одного из нескольких, сохраняется числом в настройке key. look: меняет вид клавиатуры. */
    private Ui.Seg seg(String[] labels, final String key, int def, final boolean look) {
        return new Ui.Seg(this, labels, Look.pick(prefs, key, def, labels.length), i -> {
            prefs.edit().putInt(key, i).apply();
            if (look) refresh();
        });
    }

    private View toggle(String label, final String key, boolean def) {
        final Ui.Toggle sw = new Ui.Toggle(this, prefs.getBoolean(key, def));
        final Demos demo = Demos.has(key) ? new Demos(this, key, sw) : null;
        View v = row(label, sw, x -> { sw.set(!sw.on); prefs.edit().putBoolean(key, sw.on).apply(); refresh(); if (demo != null) demo.invalidate(); });
        if (demo != null) {                                    // живая картинка слева: что делает функция
            LinearLayout row = (LinearLayout) ((LinearLayout) v).getChildAt(0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(74), px(40));
            lp.setMargins(0, 0, px(12), 0);
            row.addView(demo, 0, lp);
        }
        return v;
    }

    /** Переключатель с короткой строкой пояснения под названием. */
    private View toggle(String label, final String key, boolean def, String sub) {
        View v = toggle(label, key, def);
        LinearLayout row = (LinearLayout) ((LinearLayout) v).getChildAt(0);
        int at = Demos.has(key) ? 1 : 0;                       // слева может стоять живая картинка
        TextView t = (TextView) row.getChildAt(at);
        row.removeView(t);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView st = text(sub, 12, Brand.MUTED, false);
        st.setPadding(0, px(3), px(8), 0);
        col.addView(st, new LinearLayout.LayoutParams(-1, -2));
        row.addView(col, at, new LinearLayout.LayoutParams(0, -2, 1f));
        return v;
    }

    /** Строка с подписью и переключателем; нажимается вся строка. */
    private View row(String label, Ui.Toggle sw, View.OnClickListener on) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(16), px(12), px(14), px(12));
        row.setBackground(box(Brand.CARD, Brand.LINE, 14));
        TextView t = text(label, 15, Brand.TEXT, false);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(sw, new LinearLayout.LayoutParams(px(54), px(32)));
        row.setOnClickListener(on);
        Ui.pressable(row);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(row, margins(0, 0, 0, 8));
        return wrap;
    }

    /** Знак Lboard в шапке. */
    static final class Mark extends View {
        private final Paint p = new Paint(1);
        Mark(Context c) { super(c); }
        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            Brand.drawMark(c, (getWidth() - s) / 2f, (getHeight() - s) / 2f, s, p, 0);
        }
    }

    /** Имя золотом: свет медленно проходит по буквам. */
    static final class Wordmark extends View {
        private final Paint p = new Paint(1);
        private final long born = System.nanoTime();
        Wordmark(Context c) {
            super(c);
            p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        }
        @Override
        protected void onDraw(Canvas c) {
            float h = getHeight();
            p.setTextSize(h * 0.78f);
            float tw = p.measureText(Brand.NAME);
            float cyc = (System.nanoTime() - born) / 1e9f % 4.5f;                // блик раз в 4,5 с, идёт 1,6 с
            float t = cyc / 1.6f;
            float x = t < 1 ? -tw + t * tw * 3f : -tw * 3f;
            p.setColor(0xFF000000);
            p.setShader(new LinearGradient(x, 0, x + tw * 0.6f, h, new int[] { 0xFFE8B85C, 0xFFFFF1C9, 0xFFE8B85C },
                    new float[] { 0.2f, 0.5f, 0.8f }, Shader.TileMode.CLAMP));
            c.drawText(Brand.NAME, 0, h * 0.78f, p);
            p.setShader(null);
            postInvalidateDelayed(t < 1 ? 33 : Math.max(33, (long) ((4.5f - cyc) * 1000)));   // между бликами не перерисовывается
        }
    }

    /** Плитка темы: её фон, два ряда клавиш и Enter её цветом. */
    static final class ThemeTile extends View {
        private Theme t;
        void set(Theme t) { this.t = t; invalidate(); }
        private final Paint p = new Paint(1);
        private final RectF r = new RectF();
        ThemeTile(Context c, Theme t) { super(c); this.t = t; }
        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
            p.setColor(0xFF000000);
            p.setShader(new LinearGradient(0, 0, 0, h, t.bgTop, t.bgBottom, Shader.TileMode.CLAMP));
            r.set(0, 0, w, h);
            c.drawRoundRect(r, 12 * d, 12 * d, p);
            p.setShader(null);
            float pad = 7 * d, gap = 3 * d, kw = (w - 2 * pad - 4 * gap) / 5f, kh = (h - 2 * pad - 2 * gap) / 3f;
            float rad = Math.min(t.radius, 6) * d * 0.6f;
            for (int row = 0; row < 3; row++) {
                for (int i = 0; i < 5; i++) {
                    float x = pad + i * (kw + gap), y = pad + row * (kh + gap);
                    boolean enter = row == 2 && i == 4, space = row == 2 && i > 0 && i < 4;
                    if (row == 2 && i > 1 && i < 4) continue;                 // пробел рисуется одним куском
                    float x2 = space ? pad + 4 * (kw + gap) - gap : x + kw;
                    r.set(x, y, x2, y + kh);
                    int top = enter ? t.act : (row == 2 && i == 0) ? t.fn : t.key;
                    int bot = enter ? t.actBottom : (row == 2 && i == 0) ? t.fnBottom : t.keyBottom;
                    p.setColor(0xFF000000);
                    p.setShader(enter && t.actHorizontal ? new LinearGradient(r.left, 0, r.right, 0, top, bot, Shader.TileMode.CLAMP)
                                                         : new LinearGradient(0, r.top, 0, r.bottom, top, bot, Shader.TileMode.CLAMP));
                    c.drawRoundRect(r, rad, rad, p);
                    p.setShader(null);
                    if (t.border != 0) {
                        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d * 0.8f); p.setColor(t.border);
                        c.drawRoundRect(r, rad, rad, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                }
            }
        }
    }
}
