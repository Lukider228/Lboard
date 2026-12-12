package dev.lukider.lboard;

/** Тема: только цвета и признаки оформления. Рисует по ним KeyboardView. */
final class Theme {
    final String id, name;

    int bgTop, bgBottom;            // фон
    int key, keyBottom;             // клавиша с буквой: верх и низ заливки
    int fn, fnBottom;               // служебная клавиша
    int act, actBottom;             // Enter
    int text, fnText, actText, hint;
    int border;                     // обводка клавиши, 0 = нет
    int shadow;                     // тень под клавишей, 0 = нет
    int pressed;                    // нажатая клавиша поверх заливки
    int popup, popupText, popupSel, popupSelText;
    int stripText, stripBold, stripLine;
    int textGlow;                   // светлая подложка у букв (стекло Аэро), 0 = нет
    float radius = 8;               // скругление в dp
    boolean gloss;                  // стеклянный блик на верхней половине
    boolean bubbles;                // пузыри на фоне
    boolean pillAct;                // Enter круглой таблеткой
    boolean actHorizontal;          // Enter переливается слева направо, а не сверху вниз
    boolean glass;                  // настоящее стекло (Аэро): тело насквозь, свечение снизу, блик с линией горизонта
    int glowKey, glowFn, glowAct;   // у стекла: свет снизу сквозь клавишу
    int bevel;                      // светлая кромка сверху изнутри клавиши, 0 = нет
    boolean neon;                   // рамка светится (Вычислитель)
    boolean liquid;                 // жидкое стекло, как капля: фон за клавишей преломляется линзой
    int tintKey, tintFn, tintAct;   // у жидкого стекла: оттенок воды сверху
    int tintKeyB, tintFnB, tintActB; // и снизу
    int edgeKey, edgeFn, edgeAct;   // у жидкого стекла: цвет толстого края

    private Theme(String id, String name) { this.id = id; this.name = name; }

    static final Theme[] ALL = { brand(), aero(), dusk(), navy(), solver() };
    static final String DEFAULT = "lboard";

    static Theme byId(String id) {
        for (Theme t : ALL) if (t.id.equals(id)) return t;
        return ALL[0];
    }

    static final String CUSTOM = "custom";

    /** С учётом своей темы: её цвета лежат в настройках. */
    static Theme byId(String id, android.content.SharedPreferences p) {
        return CUSTOM.equals(id) && p != null ? custom(p) : byId(id);
    }

    private static Theme customCache;
    private static String customSig;

    /**
     * Своя тема: пять цветов из настроек (фон, клавиши, служебные, буквы, акцент), остальное выводится из них.
     * Пока цвета те же, отдаётся тот же объект: клавиатура по нему не перерисовывает готовые картинки.
     */
    static Theme custom(android.content.SharedPreferences p) {
        int bg = p.getInt("c_bg", 0xFF12100C), key = p.getInt("c_key", 0xFF221E17), fn = p.getInt("c_fn", 0xFF17140F),
            text = p.getInt("c_text", 0xFFF5EFE3), act = p.getInt("c_act", 0xFFE8B85C);
        String sig = bg + "," + key + "," + fn + "," + text + "," + act;
        if (sig.equals(customSig)) return customCache;
        Theme t = new Theme(CUSTOM, "Своя");
        t.bgTop = Ui.mix(bg, 0xFFFFFFFF, 0.03f); t.bgBottom = Ui.mix(bg, 0xFF000000, 0.35f);
        t.key = key; t.keyBottom = Ui.mix(key, 0xFF000000, 0.12f);
        t.fn = fn; t.fnBottom = Ui.mix(fn, 0xFF000000, 0.12f);
        t.act = Ui.mix(act, 0xFFFFFFFF, 0.18f); t.actBottom = Ui.mix(act, 0xFF000000, 0.15f); t.actHorizontal = true;
        boolean light = luma(act) > 150;
        t.actText = light ? 0xFF15110A : 0xFFFFFFFF;
        t.text = text; t.fnText = act; t.hint = (text & 0x00FFFFFF) | 0x99000000;
        t.border = (act & 0x00FFFFFF) | 0x2E000000; t.shadow = 0x99000000; t.pressed = (act & 0x00FFFFFF) | 0x40000000;
        t.popup = Ui.mix(key, 0xFFFFFFFF, luma(key) > 128 ? 0f : 0.06f); t.popupText = text;
        t.popupSel = act; t.popupSelText = t.actText;
        t.stripText = Ui.mix(text, bg, 0.18f); t.stripBold = act; t.stripLine = (act & 0x00FFFFFF) | 0x33000000;
        t.bevel = luma(key) > 128 ? 0x33FFFFFF : 0x16FFFFFF;
        t.radius = 9;
        customSig = sig;
        customCache = t;
        return t;
    }

    static int luma(int c) { return (int) (0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255)); }

    /** Lboard: чёрный с золотом. Клавиши чуть светлее фона с золотой кромкой, служебные значки и Enter золотые. */
    private static Theme brand() {
        Theme t = new Theme("lboard", "Lboard");
        t.bgTop = 0xFF12100C; t.bgBottom = 0xFF070604;
        t.key = 0xFF221E17; t.keyBottom = 0xFF1A1712;
        t.fn = 0xFF17140F; t.fnBottom = 0xFF13110D;
        t.act = 0xFFF6D58A; t.actBottom = 0xFFC48A35; t.actHorizontal = true;
        t.text = 0xFFF5EFE3; t.fnText = 0xFFE8B85C; t.actText = 0xFF1A1206; t.hint = 0xFFA08A5E;
        t.border = 0x2EE8B85C; t.shadow = 0x99000000; t.pressed = 0x40E8B85C;
        t.popup = 0xFF2A251C; t.popupText = 0xFFF5EFE3; t.popupSel = 0xFFE8B85C; t.popupSelText = 0xFF1A1206;
        t.stripText = 0xFFD9CDB2; t.stripBold = 0xFFF2CB78; t.stripLine = 0x33E8B85C;
        t.bevel = 0x16FFF1C9;
        t.radius = 9;
        return t;
    }

    /** Вычислитель: чёрный экран и неоново-жёлтые знаки со свечением, как по экрану пошёл чужой код. */
    private static Theme solver() {
        Theme t = new Theme("solver", "Вычислитель");
        t.bgTop = 0xFF0B0B08; t.bgBottom = 0xFF000000;
        t.key = 0xFF15150F; t.keyBottom = 0xFF0E0E0A;
        t.fn = 0xFF10100C; t.fnBottom = 0xFF0B0B08;
        t.act = 0xFFFFE14D; t.actBottom = 0xFFF2B800;
        t.text = 0xFFFFE14D; t.fnText = 0xFFFFD000; t.actText = 0xFF0A0A08; t.hint = 0xFF8C7A1E;
        t.border = 0x66FFD000; t.pressed = 0x55FFD000;
        t.popup = 0xFF1A1A12; t.popupText = 0xFFFFE14D; t.popupSel = 0xFFFFD000; t.popupSelText = 0xFF0A0A08;
        t.stripText = 0xFFE6C93A; t.stripBold = 0xFFFFE14D; t.stripLine = 0x44FFD000;
        t.textGlow = 0xAAFFC800;                     // свечение букв
        t.neon = true;
        t.radius = 4;
        return t;
    }

    /** Синева: ночной синий, Enter переливается от бирюзы к фиолету. */
    private static Theme navy() {
        Theme t = new Theme("navy", "Синева");
        t.bgTop = 0xFF161D3D; t.bgBottom = 0xFF0B1020;
        t.key = 0xFF232C55; t.keyBottom = 0xFF1C2447;
        t.fn = 0xFF182042; t.fnBottom = 0xFF141B38;
        t.act = 0xFF46AFFF; t.actBottom = 0xFF9A5CFF; t.actHorizontal = true;
        t.text = 0xFFEEF2FF; t.fnText = 0xFFB4BDE6; t.actText = 0xFFFFFFFF; t.hint = 0xFF7F8AB8;
        t.border = 0x1FFFFFFF; t.shadow = 0x66000008; t.pressed = 0x337C8CFF;
        t.popup = 0xFF2A346A; t.popupText = 0xFFEEF2FF; t.popupSel = 0xFF6C7CFF; t.popupSelText = 0xFFFFFFFF;
        t.stripText = 0xFFB4BDE6; t.stripBold = 0xFFFFFFFF; t.stripLine = 0x33B4BDE6;
        t.bevel = 0x1FFFFFFF;
        t.radius = 9;
        return t;
    }

    /** Своё фото на фоне: клавиши становятся стеклом поверх него, буквы белые с тенью, Enter из темы. */
    static Theme onPhoto(Theme b) {
        Theme t = new Theme(b.id, b.name);
        t.bgTop = 0xFF000000; t.bgBottom = 0xFF000000;
        t.key = 0x3DFFFFFF; t.keyBottom = 0x2EFFFFFF;
        t.fn = 0x26FFFFFF; t.fnBottom = 0x1FFFFFFF;
        t.act = b.act; t.actBottom = b.actBottom; t.actText = b.actText; t.actHorizontal = b.actHorizontal;
        t.text = 0xFFFFFFFF; t.fnText = 0xFFFFFFFF; t.hint = 0xBFFFFFFF;
        t.border = 0x40FFFFFF; t.shadow = 0; t.pressed = 0x4DFFFFFF;
        t.popup = 0xF2262A36; t.popupText = 0xFFFFFFFF; t.popupSel = b.act; t.popupSelText = b.actText;
        t.stripText = 0xFFFFFFFF; t.stripBold = 0xFFFFFFFF; t.stripLine = 0x4DFFFFFF;
        t.textGlow = 0x99000000;
        t.radius = b.radius; t.pillAct = b.pillAct;
        return t;
    }

    /** Фрутигер Аэро: небо, стеклянные клавиши с бликом, мыльные пузыри, зелёный шар Enter. */
    private static Theme aero() {
        Theme t = new Theme("aero", "Аэро");
        t.bgTop = 0xFF4FB3EE; t.bgBottom = 0xFFC9EEFF;
        // жидкое стекло: каждая клавиша как капля, фон за ней преломляется (key/fn/act здесь только для плитки темы)
        t.key = 0x99FFFFFF; t.keyBottom = 0x33D8F2FF;
        t.fn = 0xB85EC0F2; t.fnBottom = 0xCC1F7CC4;
        t.act = 0xE6B4F07A; t.actBottom = 0xE631A03A;
        t.liquid = true;
        t.tintKey = 0x22FFFFFF; t.tintKeyB = 0x0CFFFFFF;
        t.tintFn = 0x80288CE6; t.tintFnB = 0x66288CE6;
        t.tintAct = 0x9032B955; t.tintActB = 0x7832B955;
        t.edgeKey = 0x104678; t.edgeFn = 0x08326E; t.edgeAct = 0x0A501E;
        t.text = 0xFF0C3A63; t.fnText = 0xFFFFFFFF; t.actText = 0xFFFFFFFF; t.hint = 0xFF2F6A9E;
        t.border = 0x2A104A7A; t.shadow = 0x300D4A80; t.pressed = 0x664FC3FF;
        t.popup = 0xFFF4FBFF; t.popupText = 0xFF0C3A63; t.popupSel = 0xFF2E9BE0; t.popupSelText = 0xFFFFFFFF;
        t.stripText = 0xFF0C3A63; t.stripBold = 0xFF06294A; t.stripLine = 0x550C3A63;
        t.textGlow = 0xCCFFFFFF;
        t.radius = 13; t.gloss = true; t.bubbles = true;
        return t;
    }

    /** Сумерки: как фиолетовая тема Gboard, к которой пользователь привык. */
    private static Theme dusk() {
        Theme t = new Theme("dusk", "Сумерки");
        t.bgTop = 0xFF3A2A7E; t.bgBottom = 0xFFB04B9C;
        t.key = 0x33FFFFFF; t.keyBottom = 0x2BFFFFFF;
        t.fn = 0x1FFFFFFF; t.fnBottom = 0x1AFFFFFF;
        t.act = 0xFFFF59AC; t.actBottom = 0xFFE83E8E;
        t.text = 0xFFFFFFFF; t.fnText = 0xFFFFFFFF; t.actText = 0xFFFFFFFF; t.hint = 0xB3FFFFFF;
        t.pressed = 0x55FFFFFF;
        t.popup = 0xFF6A45B0; t.popupText = 0xFFFFFFFF; t.popupSel = 0xFFFF59AC; t.popupSelText = 0xFFFFFFFF;
        t.stripText = 0xFFFFFFFF; t.stripBold = 0xFFFFFFFF; t.stripLine = 0x40FFFFFF;
        t.bevel = 0x40FFFFFF;
        t.radius = 11; t.pillAct = true;
        return t;
    }
}
