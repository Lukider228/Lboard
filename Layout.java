package dev.lukider.lboard;

import android.graphics.RectF;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Раскладки: ряды клавиш с шириной в долях обычной клавиши. Геометрию на экране считает KeyboardView. */
final class Layout {

    /** Клавиша. Буквы вводят text, у остальных свой тип. */
    static final class Key {
        static final int CHAR = 0, SHIFT = 1, DEL = 2, ENTER = 3, SPACE = 4, SYM = 5, ABC = 6, MORE = 7, LANG = 8, EMOJI = 9;

        final int type;
        final String text;      // что вводит буква (в нижнем регистре)
        final String label;     // подпись служебной клавиши
        final String hint;      // мелкий знак в углу, он же первый в долгом нажатии
        final String[] alts;    // долгое нажатие
        final float w;          // ширина в клавишах
        boolean emojiOnHold;    // запятая: долгое нажатие открывает эмодзи
        boolean fnStyle;        // запятая и точка в нижнем ряду: цветом служебных, как у Gboard
        final RectF r = new RectF();
        int row;
        float ux;               // центр в клавишах от левого края ряда (для соседей)

        Key(int type, String text, String label, String hint, String[] alts, float w) {
            this.type = type; this.text = text; this.label = label; this.hint = hint; this.alts = alts; this.w = w;
        }

        boolean isLetter() {
            return type == CHAR && text.length() == 1 && Character.isLetter(text.charAt(0));
        }
    }

    final String id;
    // у каждой раскладки свой номер: по нему клавиатура хранит готовые картинки (ряд цифр включили: новая раскладка)
    private static final java.util.concurrent.atomic.AtomicInteger UIDS = new java.util.concurrent.atomic.AtomicInteger();
    final int uid = UIDS.incrementAndGet();
    final float units;          // ширина самого широкого ряда в клавишах
    final List<List<Key>> rows = new ArrayList<List<Key>>();
    final List<Float> heights = new ArrayList<Float>();     // высота ряда в долях обычной (ряд цифр ниже)

    private Layout(String id, float units) { this.id = id; this.units = units; }

    // ── сборка ────────────────────────────────────────────────────────────────

    private List<Key> row() { return row(1f); }
    private List<Key> row(float h) { List<Key> r = new ArrayList<Key>(); rows.add(r); heights.add(h); return r; }

    /** Сколько обычных рядов по высоте занимает раскладка. */
    float totalHeight() { float s = 0; for (float h : heights) s += h; return s; }

    /** Ряд цифр над буквами: всегда во всю ширину, при любой раскладке одинаковый. */
    private void digitRow() {
        List<Key> r = row(0.82f);
        for (String d : DIGITS) r.add(new Key(Key.CHAR, d, d, null, null, units / 10f));
    }

    // Во всех раскладках клавиши одного назначения одной ширины: нижний ряд размечен на 10 долей экрана,
    // Shift и стирание по 13,5% экрана, буквы нижнего ряда делят остаток. Иначе при смене языка глобус
    // уезжал из-под пальца, а пробел и Enter меняли размер.
    private static final float FN = 0.135f;

    private void lowerRow(String chars, String[] hints) {
        List<Key> r = row();
        // Буквы шириной как в рядах выше, если место есть (en: Shift и стирание по 1,5, как у Gboard);
        // раньше буквы растягивались и вставали вразнобой с верхним рядом.
        float fw = Math.max(FN * units, (units - chars.length()) / 2f), lw = (units - 2 * fw) / chars.length();
        r.add(fn(Key.SHIFT, null, fw));
        letters(r, chars, hints, lw);
        r.add(fn(Key.DEL, null, fw));
    }

    private static Key ch(String text, String hint, String... alts) {
        return new Key(Key.CHAR, text, text, hint, alts.length == 0 ? null : alts, 1f);
    }

    private static Key fn(int type, String label, float w) { return new Key(type, null, label, null, null, w); }

    /** Ряд букв "абв" с подсказками по порядку (пустая строка: без подсказки). */
    private static void letters(List<Key> row, String chars, String[] hints) { letters(row, chars, hints, 1f); }

    private static void letters(List<Key> row, String chars, String[] hints, float w) {
        for (int i = 0; i < chars.length(); i++) {
            String c = String.valueOf(chars.charAt(i));
            String h = hints != null && i < hints.length && hints[i].length() > 0 ? hints[i] : null;
            String[] alts = ALTS.get(c);
            row.add(new Key(Key.CHAR, c, c, h, alts, w));
        }
    }

    private static final String[] DIGITS = { "1", "2", "3", "4", "5", "6", "7", "8", "9", "0" };
    private static final Map<String, String[]> ALTS = new HashMap<String, String[]>();
    static {
        ALTS.put("е", new String[] { "ё" });
        ALTS.put("ь", new String[] { "ъ" });
        ALTS.put("х", new String[] { "ъ" });
        ALTS.put("г", new String[] { "ґ" });
        ALTS.put("і", new String[] { "ї" });
        ALTS.put("a", new String[] { "á", "à", "â", "ä", "ã", "å", "æ" });
        ALTS.put("e", new String[] { "é", "è", "ê", "ë", "ē" });
        ALTS.put("i", new String[] { "í", "ì", "î", "ï" });
        ALTS.put("o", new String[] { "ó", "ò", "ô", "ö", "õ", "ø", "œ" });
        ALTS.put("u", new String[] { "ú", "ù", "û", "ü" });
        ALTS.put("c", new String[] { "ç" });
        ALTS.put("n", new String[] { "ñ" });
        ALTS.put("s", new String[] { "ß" });
        ALTS.put("y", new String[] { "ÿ" });
    }

    private static final String[] PUNCT = { ",", "?", "!", ":", ";", "-", "'", "\"", "…", "(", ")" };

    /**
     * Нижний ряд одинаковый во всех раскладках и в символах: буквы/символы, запятая, глобус, пробел с
     * языком, точка, Enter на одних местах (раньше в символах пробел расширялся, а глобус пропадал).
     */
    private void bottomRow(String label) { bottomRow(Key.SYM, "?123", label, ",", "."); }

    private void bottomRow(int switchType, String switchLabel, String space, String left, String right) {
        float u = units / 10f;                     // одна десятая экрана при любой раскладке
        List<Key> r = row();
        r.add(fn(switchType, switchLabel, 1.5f * u));
        Key l = new Key(Key.CHAR, left, left, null, null, u);
        l.emojiOnHold = left.equals(",");
        l.fnStyle = true;
        r.add(l);
        r.add(fn(Key.LANG, null, u));
        r.add(fn(Key.SPACE, space, 4 * u));        // null: подпись языка ставит KeyboardView
        Key rr = new Key(Key.CHAR, right, right, null, right.equals(".") ? PUNCT : null, u);
        rr.fnStyle = true;
        r.add(rr);
        r.add(fn(Key.ENTER, null, 1.5f * u));
    }

    static Layout ru() { return ru(false); }

    static Layout ru(boolean digits) {
        Layout l = new Layout("ru", 11);
        if (digits) l.digitRow();
        letters(l.row(), "йцукенгшщзх", digits ? null : DIGITS);
        letters(l.row(), "фывапролджэ", new String[] { "@", "#", "₽", "_", "&", "-", "+", "(", ")", "/", "%" });
        l.lowerRow("ячсмитьбю", new String[] { "*", "\"", "'", ":", ";", "!", "?", "", "" });
        l.bottomRow("Русский");
        return l.done();
    }

    static Layout uk() { return uk(false); }

    /** Українська: 12 клавиш в ряду, ї та є на своїх місцях, апостроф окремою клавішею, ґ на довгому г. */
    static Layout uk(boolean digits) {
        Layout l = new Layout("uk", 12);
        if (digits) l.digitRow();
        letters(l.row(), "йцукенгшщзхї", digits ? null : DIGITS);
        List<Key> r2 = l.row();
        letters(r2, "фівапролджє", new String[] { "@", "#", "₴", "_", "&", "-", "+", "(", ")", "/", "%" });
        r2.add(new Key(Key.CHAR, "'", "'", null, new String[] { "’", "ʼ" }, 1f));
        l.lowerRow("ячсмитьбю", new String[] { "*", "\"", "'", ":", ";", "!", "?", "", "" });
        l.bottomRow("Українська");
        return l.done();
    }

    static Layout en() { return en(false); }

    static Layout en(boolean digits) {
        Layout l = new Layout("en", 10);
        if (digits) l.digitRow();
        letters(l.row(), "qwertyuiop", digits ? null : DIGITS);
        letters(l.row(), "asdfghjkl", new String[] { "@", "#", "$", "_", "&", "-", "+", "(", ")" });
        l.lowerRow("zxcvbnm", new String[] { "*", "\"", "'", ":", ";", "!", "?" });
        l.bottomRow("English");
        return l.done();
    }

    static Layout sym1() {
        Layout l = new Layout("sym1", 10);
        List<Key> r1 = l.row();
        for (String d : DIGITS) r1.add(ch(d, null));
        List<Key> r2 = l.row();
        r2.add(ch("@", null)); r2.add(ch("#", null)); r2.add(ch("₽", null, "$", "€", "£", "₴", "¥", "¢"));
        r2.add(ch("_", null)); r2.add(ch("&", null)); r2.add(ch("-", null, "–", "—", "·"));
        r2.add(ch("+", null, "±")); r2.add(ch("(", null, "<", "{", "[")); r2.add(ch(")", null, ">", "}", "]"));
        r2.add(ch("/", null, "\\"));
        List<Key> r3 = l.row();
        r3.add(fn(Key.MORE, "=\\<", 1.5f));
        r3.add(ch("*", null, "★", "†")); r3.add(ch("\"", null, "“", "”", "„")); r3.add(ch("'", null, "‘", "’"));
        r3.add(ch(":", null)); r3.add(ch(";", null)); r3.add(ch("!", null, "¡")); r3.add(ch("?", null, "¿"));
        r3.add(fn(Key.DEL, null, 1.5f));
        l.symBottom(",", ".");
        return l.done();
    }

    static Layout sym2() {
        Layout l = new Layout("sym2", 10);
        List<Key> r1 = l.row();
        for (String s : new String[] { "~", "`", "|", "•", "√", "π", "÷", "×", "§", "∆" }) r1.add(ch(s, null));
        List<Key> r2 = l.row();
        for (String s : new String[] { "£", "€", "$", "¢", "^", "°", "=", "{", "}", "\\" }) r2.add(ch(s, null));
        List<Key> r3 = l.row();
        r3.add(fn(Key.MORE, "?123", 1.5f));
        for (String s : new String[] { "%", "©", "®", "™", "✓", "[", "]" }) r3.add(ch(s, null));
        r3.add(fn(Key.DEL, null, 1.5f));
        l.symBottom("<", ">");
        return l.done();
    }

    private void symBottom(String left, String right) { bottomRow(Key.ABC, "ABC", null, left, right); }

    /** Цифры для числовых полей (и телефона: там вместо точки плюс). */
    static Layout num(boolean phone) {
        Layout l = new Layout(phone ? "phone" : "num", 4);
        // Без пробела: в сумме и в номере он не нужен, а без подписи выглядел пустой клавишей (пользователь: "не нравится
        // пустая кнопка" в банковском приложении). Его место отдано Enter, справа во втором ряду запятая для дробей.
        List<Key> r1 = l.row(); r1.add(ch("1", null)); r1.add(ch("2", null)); r1.add(ch("3", null)); r1.add(ch(phone ? "+" : "-", null));
        List<Key> r2 = l.row(); r2.add(ch("4", null)); r2.add(ch("5", null)); r2.add(ch("6", null)); r2.add(ch(phone ? "*" : ",", null));
        List<Key> r3 = l.row(); r3.add(ch("7", null)); r3.add(ch("8", null)); r3.add(ch("9", null)); r3.add(fn(Key.DEL, null, 1f));
        List<Key> r4 = l.row(); r4.add(ch(phone ? "#" : ".", null)); r4.add(ch("0", null)); r4.add(fn(Key.ENTER, null, 2f));
        return l.done();
    }

    /** Центры клавиш в клавишах: по ним считаются соседи для автоисправления. */
    /**
     * Та же раскладка, но вместо запятой другой знак: "@" в полях почты, "/" в адресах, как у Gboard.
     * Остальные клавиши общие с исходной (одна раскладка на экране за раз, места клавиш считаются заново).
     */
    Layout withComma(String ch) {
        Layout l = new Layout(id, units);
        for (int i = 0; i < rows.size(); i++) {
            List<Key> dst = l.row(heights.get(i));
            for (Key k : rows.get(i)) {
                if (k.fnStyle && ",".equals(k.text)) {
                    Key n = new Key(Key.CHAR, ch, ch, null, null, k.w);
                    n.fnStyle = true;
                    dst.add(n);
                } else dst.add(k);
            }
        }
        return l.done();
    }

    private Layout done() {
        for (int ri = 0; ri < rows.size(); ri++) {
            List<Key> r = rows.get(ri);
            float total = 0;
            for (Key k : r) total += k.w;
            float x = (units - total) / 2f;
            for (Key k : r) { k.row = ri; k.ux = x + k.w / 2f; x += k.w; }
        }
        return this;
    }

    /** Соседние буквы: в том же ряду рядом или в соседнем ряду под углом. */
    Map<Character, String> neighbors() {
        Map<Character, String> out = new HashMap<Character, String>();
        List<Key> all = new ArrayList<Key>();
        for (List<Key> r : rows) for (Key k : r) if (k.isLetter()) all.add(k);
        for (Key a : all) {
            StringBuilder sb = new StringBuilder();
            for (Key b : all) {
                if (a == b) continue;
                float dx = Math.abs(a.ux - b.ux);
                int dr = Math.abs(a.row - b.row);
                if ((dr == 0 && dx <= 1.05f) || (dr == 1 && dx <= 1.0f)) sb.append(b.text);
            }
            out.put(a.text.charAt(0), sb.toString());
        }
        return out;
    }
}
