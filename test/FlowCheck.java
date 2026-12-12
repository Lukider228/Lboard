package dev.lukider.lboard;

import android.content.SharedPreferences;
import android.content.res.Resources;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/** Проверка логики набора на поддельном поле ввода, без телефона. */
public class FlowCheck {

    /** Поле ввода: текст, курсор, составляемое слово, как у настоящего редактора. */
    static class Field2 implements InputConnection {
        StringBuilder t = new StringBuilder();
        int cur, cs = -1, ce = -1, ss = -1, se = -1;     // ss..se: выделение
        int action = -1;
        TestService svc;
        boolean late;                                    // извещения копятся и приходят пачкой позже
        java.util.List<int[]> queue = new java.util.ArrayList<int[]>();
        void sync(int old) {
            int[] u = { old, old, ss >= 0 ? ss : cur, ss >= 0 ? se : cur, cs, ce };
            if (late) queue.add(u); else svc.onUpdateSelection(u[0], u[1], u[2], u[3], u[4], u[5]);
        }
        void flush() { java.util.List<int[]> q = queue; queue = new java.util.ArrayList<int[]>(); for (int[] u : q) svc.onUpdateSelection(u[0], u[1], u[2], u[3], u[4], u[5]); }
        public CharSequence getTextBeforeCursor(int n, int f) { int c = ss >= 0 ? ss : cur; return t.substring(Math.max(0, c - n), c); }
        public CharSequence getTextAfterCursor(int n, int f) { return t.substring(cur, Math.min(t.length(), cur + n)); }
        public CharSequence getSelectedText(int f) { return ss >= 0 ? t.substring(ss, se) : null; }
        public int getCursorCapsMode(int req) {
            String b = t.substring(0, cur).replaceAll("\\s+$", "");
            boolean sp = cur == 0 || Character.isWhitespace(t.charAt(cur - 1));
            return (b.isEmpty() || (sp && (b.endsWith(".") || b.endsWith("!") || b.endsWith("?")))) ? 0x4000 : 0;
        }
        public boolean deleteSurroundingText(int b, int a) { int o = cur; int s = Math.max(0, cur - b); t.delete(cur, Math.min(t.length(), cur + a)); t.delete(s, cur); cur = s; cs = ce = -1; sync(o); return true; }
        public boolean setComposingText(CharSequence x, int p) {
            int o = cur;
            if (cs >= 0) { t.replace(cs, ce, x.toString()); cur = cs + x.length(); ce = cur; }
            else { t.insert(cur, x); cs = cur; cur += x.length(); ce = cur; }
            sync(o); return true;
        }
        public boolean setComposingRegion(int s, int e) { cs = s; ce = e; return true; }
        public boolean finishComposingText() { cs = ce = -1; return true; }
        public boolean commitText(CharSequence x, int p) {
            int o = cur;
            if (ss >= 0) { t.replace(ss, se, x.toString()); cur = ss + x.length(); ss = se = -1; cs = ce = -1; sync(o); return true; }
            if (cs >= 0) { t.replace(cs, ce, x.toString()); cur = cs + x.length(); }
            else { t.insert(cur, x); cur += x.length(); }
            cs = ce = -1; sync(o); return true;
        }
        public boolean setSelection(int s, int e) {
            int o = cur;
            if (s == e) { cur = s; ss = se = -1; } else { ss = Math.min(s, e); se = Math.max(s, e); cur = se; }
            sync(o);
            return true;
        }
        public boolean performEditorAction(int a) { action = a; return true; }
        public boolean performContextMenuAction(int id) { return false; }
        public boolean beginBatchEdit() { return true; }
        public boolean endBatchEdit() { return true; }
        public boolean sendKeyEvent(KeyEvent e) { return true; }
        public boolean commitContent(android.view.inputmethod.InputContentInfo i, int f, android.os.Bundle o) { return false; }
        void key(int code) {
            int o = cur;
            if (code == 67 && cur > 0) { t.deleteCharAt(cur - 1); cur--; }
            if (code == 21 && cur > 0) cur--;
            if (code == 22 && cur < t.length()) cur++;
            if (code == 66) { t.insert(cur, "\n"); cur++; }
            cs = ce = -1; sync(o);
        }
        public String toString() { return ss >= 0 ? t.substring(0, ss) + "[" + t.substring(ss, se) + "]" + t.substring(se) : t.substring(0, cur) + "▏" + t.substring(cur); }
    }

    static class Prefs implements SharedPreferences {
        Map<String, Object> m = new HashMap<String, Object>();
        public String getString(String k, String d) { Object v = m.get(k); return v == null ? d : (String) v; }
        public int getInt(String k, int d) { Object v = m.get(k); return v == null ? d : (Integer) v; }
        public long getLong(String k, long d) { Object v = m.get(k); return v == null ? d : (Long) v; }
        public boolean getBoolean(String k, boolean d) { Object v = m.get(k); return v == null ? d : (Boolean) v; }
        public Editor edit() {
            return new Editor() {
                public Editor putString(String k, String v) { m.put(k, v); return this; }
                public Editor putInt(String k, int v) { m.put(k, v); return this; }
                public Editor putLong(String k, long v) { m.put(k, v); return this; }
                public Editor putBoolean(String k, boolean v) { m.put(k, v); return this; }
                public void apply() { }
            };
        }
    }

    static class TestService extends KeysService {
        Field2 f = new Field2();
        Prefs prefs = new Prefs();
        File dir;
        EditorInfo lastInfo;
        { f.svc = this; }
        @Override public InputConnection getCurrentInputConnection() { return f; }
        @Override public Resources getResources() { return new Resources() { public DisplayMetrics getDisplayMetrics() { return new DisplayMetrics(); } }; }
        @Override public SharedPreferences getSharedPreferences(String n, int m) { return prefs; }
        @Override public File[] getExternalMediaDirs() { return new File[] { dir }; }
        @Override public File getFilesDir() { return dir; }
        @Override public Object getSystemService(String n) { return null; }
        @Override public void sendDownUpKeyEvents(int code) { f.key(code); }
        @Override public File getCacheDir() { return dir; }
    }

    static int fails;
    static WordSet MORE_RU;
    static Lexicon LEX_RU;
    static void check(String what, TestService s, String expect) {
        String got = s.f.toString();
        boolean ok = got.equals(expect);
        if (!ok) fails++;
        System.out.printf("%s %-46s %s%s%n", ok ? "ок  " : "НЕТ ", what, got.replace("\n", "\\n"), ok ? "" : "   (ждал " + expect.replace("\n", "\\n") + ")");
    }

    static void word(TestService s, String expect, String what) throws Exception {
        java.lang.reflect.Field fw = KeysService.class.getDeclaredField("word");
        fw.setAccessible(true);
        String got = fw.get(s).toString();
        boolean ok = got.equals(expect);
        if (!ok) fails++;
        System.out.printf("%s %-46s %s%s%n", ok ? "ок  " : "НЕТ ", what, got, ok ? "" : "   (ждал " + expect + ")");
    }

    static TestService fresh(File dir, int imeOptions) throws Exception {
        TestService s = new TestService();
        s.dir = dir;
        s.onCreate();
        Field fr = KeysService.class.getDeclaredField("dictRu"); fr.setAccessible(true);
        Dict ru = new Dict("ru", Dict.joined(new FileInputStream("/root/phone/lboard/assets/ru.txt"), new FileInputStream("/root/phone/lboard/assets/ru-extra.txt")), Layout.ru().neighbors(), new File(dir, "user-ru.txt"));
        if (MORE_RU == null) MORE_RU = WordSet.load(new FileInputStream("/root/phone/lboard/assets/ru-more.txt"));
        ru.setMore(MORE_RU);
        if (LEX_RU == null) LEX_RU = new Lexicon(new FileInputStream("/root/phone/lboard/assets/ru-forms.bin"));
        ru.setLexicon(LEX_RU);
        fr.set(s, ru);
        Field fe = KeysService.class.getDeclaredField("dictEn"); fe.setAccessible(true);
        fe.set(s, new Dict("en", Dict.joined(new FileInputStream("/root/phone/lboard/assets/en.txt"), new FileInputStream("/root/phone/lboard/assets/en-extra.txt")), Layout.en().neighbors(), new File(dir, "user-en.txt")));
        s.onCreateInputView();
        EditorInfo ei = new EditorInfo();
        ei.inputType = 0x1 | 0x4000 | 0x20000;    // текст, заглавные предложений, многострочный
        ei.imeOptions = imeOptions;
        s.lastInfo = ei;
        s.onStartInputView(ei, false);
        return s;
    }

    static Layout.Key key(int type) { return new Layout.Key(type, null, null, null, null, 1); }
    static void type(TestService s, String text) {
        for (int i = 0; i < text.length(); i++) {
            String c = String.valueOf(text.charAt(i));
            if (c.equals(" ")) s.onKey(key(Layout.Key.SPACE));
            else s.onKey(new Layout.Key(Layout.Key.CHAR, c.toLowerCase(), c, null, null, 1));
        }
    }

    static TestService fresh(File dir, int inputType, int imeOptions) throws Exception {
        TestService s = fresh(dir, imeOptions);
        EditorInfo ei = new EditorInfo();
        ei.inputType = inputType;
        ei.imeOptions = imeOptions;
        s.onStartInputView(ei, false);
        return s;
    }

    public static void main(String[] a) throws Exception {
        File dir = new File(a[0]);
        dir.mkdirs();
        for (File x : dir.listFiles()) x.delete();
        // проверки вставок идут на правилах пользователя, а не на стартовых (там только ",,")
        java.nio.file.Files.write(new File(dir, "rules.txt").toPath(), ",, = *|*\nбля = бл:ahegao:|\nБЛЯ = БЛ:ahegao:|\n".getBytes("UTF-8"));
        final int NL = 0x40000000 | 4;

        TestService s = fresh(dir, NL);
        type(s, "уде ");
        check("опечатка и пробел: исправилась, заглавная", s, "Уже ▏");
        s.onKeyDown(key(Layout.Key.DEL));
        check("стереть сразу после: вернулось набранное", s, "Уде ▏");
        type(s, "уде ");
        check("второй раз то же слово уже не трогает", s, "Уде уде ▏");

        s = fresh(dir, NL);
        type(s, "кот ");
        s.onKeyDown(key(Layout.Key.DEL));
        check("стёрли пробел за словом", s, "Кот▏");
        word(s, "Кот", "и слово снова составляется (варианты в полосе)");
        type(s, "ы ");
        check("набор продолжает это слово", s, "Коты ▏");
        type(s, "дома, ");
        s.onKeyDown(key(Layout.Key.DEL));
        s.onKeyDown(key(Layout.Key.DEL));
        check("стёрли знак за словом", s, "Коты дома▏");
        word(s, "дома", "и это слово снова составляется");

        {   // перевод: курсор в его поле ставится касанием и ходит пробелом, буквы встают у курсора
            s = fresh(dir, NL);
            s.onTool(KeyboardView.TOOL_TRANSLATE);
            type(s, "кот дома");
            s.onCursor(-5);
            type(s, "ы");
            s.onTool(KeyboardView.TOOL_TR_AT + 0);
            type(s, "мой ");
            s.onKeyDown(key(Layout.Key.DEL));
            Field fb = KeysService.class.getDeclaredField("trBuf"); fb.setAccessible(true);
            String got = fb.get(s).toString();
            boolean ok = got.equals("МойКоты дома") && s.f.toString().equals("▏");
            if (!ok) fails++;
            System.out.printf("%s %-46s %s%n", ok ? "ок  " : "НЕТ ", "курсор в поле перевода, поле приложения не тронуто", got + " | " + s.f);
        }

        s = fresh(dir, NL);
        type(s, "действительн");
        { Field cw = KeysService.class.getDeclaredField("cellWords"); cw.setAccessible(true); cw.set(s, new String[] { "действительн", "действительно", "действительный" }); }
        s.onStrip(1);
        type(s, ".");
        check("подсказка и точка: пробел за точкой", s, "действительно. ▏");
        type(s, "..");
        check("ещё точки встают к ней: троеточие", s, "действительно... ▏");
        type(s, "да");
        check("и дальше набор как обычно", s, "действительно... Да▏");

        s = fresh(dir, NL);
        type(s, "раз два три");
        s.onDeleteSwipe(1);
        check("свайп по стиранию: слово выделено в поле", s, "Раз два [три]");
        s.onDeleteSwipe(2);
        check("дальше: выделено два слова", s, "Раз [два три]");
        s.onDeleteSwipe(0);
        check("палец вернулся: выделения нет", s, "Раз два три▏");
        s.onDeleteSwipe(2);
        s.onDeleteSwipeEnd(2);
        check("отпустил: выделенное стёрто", s, "Раз ▏");

        s = fresh(dir, NL);
        type(s, "привет,");
        check("знак сразу после слова", s, "Привет,▏");
        type(s, " как дела? ");
        check("после ? заглавная", s, "Привет, как дела? ▏");
        type(s, "норм");
        s.onKeyDown(key(Layout.Key.DEL));
        check("стереть букву в слове", s, "Привет, как дела? Нор▏");
        type(s, "м  ");
        check("двойной пробел ставит точку", s, "Привет, как дела? Норм. ▏");

        s = fresh(dir, NL);
        s.f.late = true;                                  // телефон тормозит: извещения опаздывают
        type(s, "чвои к");
        s.f.flush();
        type(s, "ниги ");
        s.f.flush();
        check("быстрый набор, извещения опоздали", s, "Свои книги ▏");

        s = fresh(dir, NL);
        type(s, "бля ");
        check("быстрая вставка в начале (с заглавной)", s, "Бл:ahegao: ▏");
        type(s, "у корабля ");
        check("внутри слова тоже (так по умолчанию)", s, "Бл:ahegao: у корабл:ahegao: ▏");
        type(s, "блять ");
        check("срабатывает сразу, слово продолжается", s, "Бл:ahegao: у корабл:ahegao: бл:ahegao:ть ▏");
        type(s, "ну бля");
        s.onKey(new Layout.Key(Layout.Key.CHAR, "!", "!", null, null, 1));
        check("вставка перед знаком", s, "Бл:ahegao: у корабл:ahegao: бл:ahegao:ть ну бл:ahegao:!▏");

        s = fresh(dir, NL);
        s.prefs.edit().putBoolean("rulesIn", false).apply();
        EditorInfo ri = new EditorInfo();
        ri.inputType = 0x1 | 0x4000 | 0x20000;
        ri.imeOptions = NL;
        s.onStartInputView(ri, false);
        type(s, "у корабля бля ");
        check("\"Внутри слов\" выключено: только с начала слова", s, "У корабля бл:ahegao: ▏");

        s = fresh(dir, NL);
        type(s, "бля");
        s.onKeyDown(key(Layout.Key.DEL));
        check("стёр сразу после вставки: вернулось набранное", s, "Бля▏");
        type(s, "ха ");
        check("и до конца слова вставка не срабатывает", s, "Бляха ▏");
        s.onKeyDown(key(Layout.Key.SHIFT));
        s.onKeyDown(key(Layout.Key.SHIFT));                   // дважды быстро: Caps Lock
        type(s, "блять ");
        check("Caps Lock остаётся после вставки", s, "Бляха БЛ:ahegao:ТЬ ▏");

        s = fresh(dir, NL);
        type(s, "текст ");
        s.onKey(new Layout.Key(Layout.Key.CHAR, ",", ",", null, null, 1));
        s.onKey(new Layout.Key(Layout.Key.CHAR, ",", ",", null, null, 1));
        check("сокращение ,, ставит курсор внутрь", s, "Текст *▏*");

        s = fresh(dir, NL);
        s.onKeyDown(key(Layout.Key.SHIFT));              // заглавная в начале снята
        s.onKeyDown(key(Layout.Key.SHIFT));              // быстро второй раз: все заглавные
        type(s, "ок");
        check("двойной Shift: все заглавные", s, "ОК▏");

        s = fresh(dir, 4);                                // Enter = отправить
        type(s, "го");
        s.onKey(key(Layout.Key.ENTER));
        check("Enter в поле с отправкой", s, "Го▏");
        System.out.println("     действие Enter: " + (s.f.action == 4 ? "отправить" : "НЕТ, " + s.f.action));
        if (s.f.action != 4) fails++;

        s = fresh(dir, NL);
        type(s, "изза ");
        check("дефис: изза", s, "Из-за ▏");

        s = fresh(dir, 0x1 | 0x4000, 3);                  // однострочный поиск без просьбы исправлять
        type(s, "уде ");
        check("поиск: подсказывает, но не исправляет", s, "Уде ▏");

        s = fresh(dir, 0x81, 6);                          // пароль
        type(s, "бля ");
        check("пароль: ни вставок, ни заглавных", s, "бля ▏");

        s = fresh(dir, NL);
        type(s, "при вводе ");
        check("редкое настоящее слово не трогает", s, "При вводе ▏");
        type(s, "помошь ");
        check("частая ошибка исправляется", s, "При вводе помощь ▏");

        s = fresh(dir, NL);
        type(s, "он сказал \"\"");
        check("два \" подряд: курсор между", s, "Он сказал \"▏\"");
        type(s, "привет\" ");
        check("закрывающая перешагивается", s, "Он сказал \"привет\" ▏");
        type(s, "**");
        check("** тоже", s, "Он сказал \"привет\" *▏*");

        s = fresh(dir, NL);
        s.prefs.m.put("capsDot", false);
        s.onStartInputView(s.lastInfo, false);
        type(s, "ок. ага");
        check("после точки без заглавной (выключено)", s, "Ок. ага▏");
        s = fresh(dir, NL);
        s.prefs.m.put("caps", false);
        s.onStartInputView(s.lastInfo, false);
        type(s, "ага. Ну");
        check("в начале без заглавной (выключено)", s, "ага. Ну▏");

        // пробел возвращает из символов к буквам; глобус ходит по кругу между включёнными раскладками
        s = fresh(dir, NL);
        Field fv = KeysService.class.getDeclaredField("view"); fv.setAccessible(true);
        KeyboardView kv = (KeyboardView) fv.get(s);
        s.onKey(key(Layout.Key.SYM));
        s.onKey(new Layout.Key(Layout.Key.CHAR, "1", "1", null, null, 1));
        s.onKey(key(Layout.Key.SPACE));
        boolean back = "ru".equals(kv.layout().id);
        if (!back) fails++;
        System.out.println((back ? "ок   " : "НЕТ  ") + "пробел в символах возвращает к буквам        " + kv.layout().id);
        s.prefs.m.put("langUk", true);
        Field fu = KeysService.class.getDeclaredField("dictUk"); fu.setAccessible(true);
        Dict ukd = new Dict("uk", Dict.joined(new FileInputStream("/root/phone/lboard/assets/uk.txt"), new FileInputStream("/root/phone/lboard/assets/uk-extra.txt")), Layout.uk().neighbors(), new File(dir, "user-uk.txt"));
        ukd.setMore(WordSet.load(new FileInputStream("/root/phone/lboard/assets/uk-more.txt")));
        fu.set(s, ukd);
        s.onStartInputView(s.lastInfo, false);
        StringBuilder cyc = new StringBuilder(kv.layout().id);
        for (int i = 0; i < 3; i++) { s.onKey(key(Layout.Key.LANG)); cyc.append(" -> ").append(kv.layout().id); }
        boolean cycOk = cyc.toString().equals("ru -> en -> uk -> ru");      // по умолчанию укр, рус, англ
        if (!cycOk) fails++;
        System.out.println((cycOk ? "ок   " : "НЕТ  ") + "глобус по кругу                              " + cyc);
        {   // свой порядок: рус, укр, англ
            s.prefs.m.put("langOrder", "ru,uk,en");
            s.onStartInputView(s.lastInfo, false);
            StringBuilder c2 = new StringBuilder(kv.layout().id);
            for (int i = 0; i < 3; i++) { s.onKey(key(Layout.Key.LANG)); c2.append(" -> ").append(kv.layout().id); }
            boolean ok2 = c2.toString().equals("ru -> uk -> en -> ru");
            if (!ok2) fails++;
            System.out.println((ok2 ? "ок   " : "НЕТ  ") + "свой порядок раскладок                       " + c2);
            s.prefs.m.remove("langOrder");
            s.onStartInputView(s.lastInfo, false);
        }
        s.onKey(key(Layout.Key.LANG));
        s.onKey(key(Layout.Key.LANG));
        type(s, "дякуб, привіт ");
        check("украинский: опечатка исправлена", s, "1 дякую, привіт ▏");

        String json = "[[[\"Hi, how are you? \",\"привет, как дела? \",null,null,10],[\"I'm home.\",\"я дома.\",null,null,3,null,null,[[]],[[[\"e3\",\"ru_en.md\"]]]]],null,\"ru\",null,null,null,1,[],[[\"ru\"],null,[1],[\"ru\"]]]";
        String tr = Translator.parse(json);
        boolean ok = "Hi, how are you? I'm home.".equals(tr);
        if (!ok) fails++;
        System.out.println((ok ? "ок   " : "НЕТ  ") + "разбор ответа переводчика                     " + tr);

        // свайп влево по стиранию: два слова
        s = fresh(dir, NL);
        type(s, "раз два три");
        s.onTool(KeyboardView.TOOL_DEL_WORDS + 2);
        check("свайп по стиранию: два слова", s, "Раз ▏");

        // клавиатура помнит текст перед курсором сама; курсор увели — спрашивает поле заново
        s = fresh(dir, NL);
        type(s, "один два");
        { int o = s.f.cur; s.f.cur = 0; s.f.sync(o); }
        type(s, "  ");
        check("курсор увели: двойной пробел по новому месту", s, "  ▏Один два");
        s = fresh(dir, NL);
        type(s, "привет ");
        { int o = s.f.cur; s.f.t.setLength(0); s.f.cur = 0; s.f.cs = s.f.ce = -1; s.f.sync(o); }
        s.capTask.run();                                    // в клавиатуре это делает отложенная задача
        type(s, "как");
        check("поле очистило приложение: снова с заглавной", s, "Как▏");
        s = fresh(dir, NL);
        s.f.late = true;
        type(s, "ну бля");
        s.onKey(new Layout.Key(Layout.Key.CHAR, ",", ",", null, null, 1));
        s.onKey(new Layout.Key(Layout.Key.CHAR, ",", ",", null, null, 1));
        s.f.flush();
        check("вставки при опоздавших извещениях", s, "Ну бл:ahegao:*▏*");

        // опечатка, оставленная как есть, не запоминается; выученное слово забывается долгим нажатием на подсказку
        {
            String[] bad = { "буквррй", "ааа", "ьто", "ыть", "праьвда" }, good = { "будет", "район", "подъезд", "мій", "йогурт", "нью", "гореть", "кринж" };
            StringBuilder b = new StringBuilder();
            for (String w : bad) if (Dict.plausible(w)) b.append(w).append(' ');
            for (String w : good) if (!Dict.plausible(w)) b.append(w).append(' ');
            boolean okP = b.length() == 0;
            if (!okP) fails++;
            System.out.printf("%s %-46s %s%n", okP ? "ок  " : "НЕТ ", "похоже ли на слово", okP ? "" : "ошибся на: " + b);
        }
        s = fresh(dir, NL);
        type(s, "буквррй буквррй кринжатина кринжатина ");
        Field fdr = KeysService.class.getDeclaredField("dictRu"); fdr.setAccessible(true);
        Dict dr = (Dict) fdr.get(s);
        boolean learnOk = !dr.known("буквррй") && dr.known("кринжатина");
        if (!learnOk) fails++;
        System.out.printf("%s %-46s %s%n", learnOk ? "ок  " : "НЕТ ", "опечатка не запомнилась, слово запомнилось", "буквррй " + dr.known("буквррй") + ", кринжатина " + dr.known("кринжатина"));
        Field fcw = KeysService.class.getDeclaredField("cellWords"); fcw.setAccessible(true);
        type(s, "кр");
        fcw.set(s, new String[] { "край", "кр", "кринжатина" });
        s.onStripLong(2);
        s.onTool(KeyboardView.TOOL_FORGET);
        boolean gone = !dr.known("кринжатина") && !dr.learned("кринжатина");
        s.onStripLong(0);                                   // слово из словаря не трогается
        gone &= dr.known("край");
        if (!gone) fails++;
        System.out.printf("%s %-46s %s%n", gone ? "ок  " : "НЕТ ", "выученное слово забыто кнопкой Забыть", "кринжатина " + dr.known("кринжатина"));
        {   // касание по забытому в полосе (оно же набрано) его не возвращает
            type(s, "кринжатина");
            Field ftc = KeysService.class.getDeclaredField("typedCell"); ftc.setAccessible(true);
            fcw.set(s, new String[] { "кринж", "кринжатина", "кринжатину" });
            ftc.setInt(s, 1);
            s.onStrip(1);
            boolean relearned = dr.learned("кринжатина");
            if (relearned) fails++;
            System.out.printf("%s %-46s %s%n", !relearned ? "ок  " : "НЕТ ", "касание по забытому его не возвращает", "кринжатина " + relearned);
        }
        for (File x : dir.listFiles()) if (x.getName().startsWith("user-")) x.delete();

        // курсор на правильном слове: полоса показывает его и варианты, выбор заменяет слово целиком
        s = fresh(dir, NL);
        { int o = s.f.cur; s.f.t.append("Мы идем домой"); s.f.cur = 5; s.f.sync(o); }
        s.aroundTask.run();
        {
            Field fcw2 = KeysService.class.getDeclaredField("cellWords"); fcw2.setAccessible(true);
            String[] cw2 = (String[]) fcw2.get(s);
            boolean shown = cw2 != null && "идем".equals(cw2[1]);
            if (!shown) fails++;
            System.out.printf("%s %-46s %s%n", shown ? "ок  " : "НЕТ ", "правильное слово под курсором в полосе", java.util.Arrays.toString(cw2));
            int alt = cw2 == null ? -1 : cw2[0] != null ? 0 : cw2[2] != null ? 2 : -1;
            if (alt >= 0) { String w2 = cw2[alt]; s.onStrip(alt); check("выбор варианта заменил слово целиком", s, "Мы " + w2 + "▏ домой"); }
        }

        // забытый пробел: слитные слова разделяются на пробеле, стирание возвращает набранное
        s = fresh(dir, NL);
        type(s, "самолетлетит ");
        check("слитные слова разделились", s, "Самолет летит ▏");
        s.onKeyDown(key(Layout.Key.DEL));
        check("стереть сразу после: вернулось слитное", s, "Самолетлетит ▏");

        // скобки парой: "()" подряд ставит курсор внутрь, закрывающая потом перешагивается
        s = fresh(dir, NL);
        type(s, "x ()");
        check("скобки: курсор внутри", s, "X (▏)");
        type(s, "да)");
        check("закрывающая перешагнута", s, "X (да)▏");
        s = fresh(dir, NL);
        type(s, "[]");
        check("квадратные тоже", s, "[▏]");

        // поле перезапустилось посреди слова (Discord, браузер), а составляемое в нём осталось
        s = fresh(dir, NL);
        { int o = s.f.cur; s.f.t.append("Нас "); s.f.cur = 4; s.f.sync(o); }
        s.aroundTask.run();
        type(s, "дв");
        { EditorInfo ei = new EditorInfo(); ei.inputType = 0x1 | 0x4000 | 0x20000; ei.imeOptions = NL; ei.initialSelStart = ei.initialSelEnd = s.f.cur; s.lastInfo = ei; s.onStartInputView(ei, true); }
        type(s, "ое");
        check("поле перезапустилось посреди слова", s, "Нас Двое▏");
        word(s, "Двое", "слово продолжается, буквы не стёрлись");

        // поиск Discord: после первой буквы поле пересоздаётся целиком (onFinishInput, потом новый старт),
        // а составляемое в нём остаётся. Раньше следующая буква заменяла прошлую: "ц", потом "в" вместо "цв".
        s = fresh(dir, 0x1, 3);
        { Field fe = KeysService.class.getDeclaredField("ei"); fe.setAccessible(true); ((EditorInfo) fe.get(s)).packageName = "com.discord"; }
        type(s, "ц");
        s.onFinishInput();
        { EditorInfo ei = new EditorInfo(); ei.inputType = 0x1; ei.imeOptions = 3; ei.packageName = "com.discord"; ei.initialSelStart = ei.initialSelEnd = s.f.cur; s.lastInfo = ei; s.onStartInputView(ei, false); }
        type(s, "веток");
        check("поле пересоздано после первой буквы", s, "цветок▏");
        word(s, "цветок", "слово подхвачено целиком");
        // очистили историю буфера: свежий скриншот уходит и из полосы (23.11: оставался, а вставлялось пустое)
        {
            s = fresh(dir, NL);
            Field fo = KeysService.class.getDeclaredField("optShot"); fo.setAccessible(true); fo.setBoolean(s, true);
            Field fc = KeysService.class.getDeclaredField("clips"); fc.setAccessible(true);
            @SuppressWarnings("unchecked") java.util.List<String> cl = (java.util.List<String>) fc.get(s);
            Method img = KeysService.class.getDeclaredMethod("imgFile", String.class); img.setAccessible(true);
            String entry = Clip.IMG + "img-1-10x10.png";
            File copy = (File) img.invoke(s, entry);
            copy.getParentFile().mkdirs(); new FileOutputStream(copy).close();
            cl.add(0, entry);
            Field ff = KeysService.class.getDeclaredField("shotFile"); ff.setAccessible(true); ff.set(s, copy);
            Field fm = KeysService.class.getDeclaredField("shotMod"); fm.setAccessible(true); fm.setLong(s, System.currentTimeMillis());
            Field fi = KeysService.class.getDeclaredField("shotId"); fi.setAccessible(true); fi.setLong(s, 77L);
            java.lang.reflect.Constructor<android.graphics.Bitmap> bc = android.graphics.Bitmap.class.getDeclaredConstructor(); bc.setAccessible(true);
            Field ft = KeysService.class.getDeclaredField("shotThumb"); ft.setAccessible(true); ft.set(s, bc.newInstance());
            Method fresh = KeysService.class.getDeclaredMethod("shotFresh"); fresh.setAccessible(true);
            boolean before = (Boolean) fresh.invoke(s);
            s.onTool(KeyboardView.TOOL_CLIP_CLEAR);
            s.onTool(KeyboardView.TOOL_CLIP_CLEAR);
            boolean after = (Boolean) fresh.invoke(s);
            System.out.println((before && !after && !copy.exists() && cl.isEmpty() && s.prefs.getLong("shotGone", -1) == 77L ? "ок   " : "НЕТ  ")
                + "очистка буфера убирает и свежий скриншот из полосы");
        }

        // заметка Discord (26.11): поле без подсказок, после буквы смотрим слово под курсором. Раньше следующая буква
        // брала его снова составляемым и затирала: "Л" + "е" = "е", "ен" + "д" = "д"
        s = fresh(dir, 0x1 | 0x80000 | 0x20000, NL);
        type(s, "Л");
        s.aroundTask.run();
        type(s, "е");
        s.aroundTask.run();
        type(s, "г");
        s.aroundTask.run();
        type(s, "е");
        check("поле без подсказок: буквы не затирают слово", s, "леге▏");

        // Глобально (1.6): что бы приложение ни делало с полем между буквами, набранное не теряется. Перед каждой
        // буквой случайное: часть текста становится чужим составляемым (с извещением и без), поле перезапускается
        // или пересоздаётся, клавиатура смотрит слово под курсором, извещения опаздывают. Слова знакомые, чтобы
        // автоисправление их не трогало; поле с подсказками и без.
        {
            String phrase = "привет как дела у тебя сегодня";
            int bad = 0; String badText = null;
            for (int typ : new int[] { 0x1 | 0x20000, 0x1 | 0x80000 }) {
                for (int seed = 1; seed <= 40; seed++) {
                    java.util.Random rnd = new java.util.Random(seed);
                    TestService t = fresh(dir, typ, NL);
                    t.f.late = seed % 3 == 0;
                    for (int i = 0; i < phrase.length(); i++) {
                        switch (rnd.nextInt(7)) {
                            case 1: { int c0 = t.f.cur; t.f.cs = rnd.nextInt(c0 + 1); t.f.ce = c0; break; }
                            case 2: { int c0 = t.f.cur; t.f.cs = rnd.nextInt(c0 + 1); t.f.ce = c0; t.f.sync(c0); break; }
                            case 3: { EditorInfo e = new EditorInfo(); e.inputType = typ; e.imeOptions = NL; e.initialSelStart = e.initialSelEnd = t.f.cur; t.lastInfo = e; t.onStartInputView(e, true); break; }
                            case 4: { t.onFinishInput(); EditorInfo e = new EditorInfo(); e.inputType = typ; e.imeOptions = NL; e.initialSelStart = e.initialSelEnd = t.f.cur; t.lastInfo = e; t.onStartInputView(e, false); break; }
                            case 5: t.aroundTask.run(); break;
                            default: break;
                        }
                        if (t.f.late && rnd.nextBoolean()) t.f.flush();
                        type(t, phrase.substring(i, i + 1));
                    }
                    t.f.flush();
                    String got = t.f.t.toString().trim();
                    if (!got.equals(phrase)) { bad++; if (badText == null) badText = typ + "/" + seed + ": " + got; }
                }
            }
            System.out.println((bad == 0 ? "ок   " : "НЕТ  ") + "поле вытворяет что угодно между буквами: набранное цело" + (bad == 0 ? "" : "   (" + bad + " из 80, напр. " + badText + ")"));
        }

        // поиск Discord (23.11): после запроса приложение само держит "от" составляемым, а у нас слова нет.
        // Раньше буква заменяла его целиком: "от" + "о" = "о", через букву
        for (int typ : new int[] { 0x1 | 0x80000, 0x1 }) {
            s = fresh(dir, typ, 3);
            { int o = s.f.cur; s.f.t.append("от"); s.f.cur = 2; s.f.cs = 0; s.f.ce = 2; }
            type(s, "о");
            check("чужое составляемое не затирается (" + (typ == 1 ? "обычное поле" : "без подсказок") + ")", s, "ото▏");
        }
        // другое приложение: слово не подхватывается, но и не затирается
        s = fresh(dir, 0x1, 3);
        { Field fe = KeysService.class.getDeclaredField("ei"); fe.setAccessible(true); ((EditorInfo) fe.get(s)).packageName = "com.discord"; }
        type(s, "ц");
        s.onFinishInput();
        { EditorInfo ei = new EditorInfo(); ei.inputType = 0x1; ei.imeOptions = 3; ei.packageName = "org.telegram"; ei.initialSelStart = ei.initialSelEnd = s.f.cur; s.lastInfo = ei; s.onStartInputView(ei, false); }
        type(s, "в");
        check("составляемое закрыто при уходе из поля", s, "цв▏");

        // второй пробел сразу за исправленным словом не ставится; после обычного слова ставится
        s = fresh(dir, NL);
        type(s, "уде ");
        { Field fl = KeysService.class.getDeclaredField("lastSpace"); fl.setAccessible(true); fl.setLong(s, 0L); }
        type(s, " ");
        check("лишний пробел после исправления проглочен", s, "Уже ▏");
        type(s, "кот ");
        { Field fl = KeysService.class.getDeclaredField("lastSpace"); fl.setAccessible(true); fl.setLong(s, 0L); }
        type(s, " ");
        check("после обычного слова второй пробел ставится", s, "Уже кот  ▏");

        // курсор в конце слова перед знаком: стёр букву, дописал, без удвоения и без лишнего пробела
        s = fresh(dir, NL);
        { int o = s.f.cur; s.f.t.append("*сиденя* Ладно."); s.f.cur = 7; s.f.sync(o); }
        s.aroundTask.run();
        s.onKeyDown(key(Layout.Key.DEL));
        type(s, "ье");
        check("правка слова перед звёздочкой", s, "*сиденье▏* Ладно.");
        word(s, "сиденье", "слово составляется заново, без удвоения");

        // курсор поставили руками на слово с ошибкой: в полосе варианты, выбор заменяет слово целиком
        s = fresh(dir, NL);
        { int o = s.f.cur; s.f.t.append("првиет как дела "); s.f.cur = 3; s.f.sync(o); }
        s.aroundTask.run();
        s.onStrip(1);
        check("слово под курсором: исправление из полосы", s, "привет▏ как дела ");
        // курсор в конце слова: набор продолжает его, пробел исправляет
        s = fresh(dir, NL);
        type(s, "ну и чв ");
        { int o = s.f.cur; s.f.cur = 7; s.f.sync(o); }
        s.aroundTask.run();
        type(s, "ои");
        s.onKey(key(Layout.Key.SPACE));
        check("курсор в конце слова: слово продолжается", s, "Ну и свои ▏ ");
        // курсор внутри слова: буква встаёт как есть, слово не составляется заново
        s = fresh(dir, NL);
        type(s, "приет ");
        { int o = s.f.cur; s.f.cur = 3; s.f.sync(o); }
        s.aroundTask.run();
        type(s, "в");
        check("курсор внутри слова: буква на месте", s, "Прив▏ет ");

        // "Исправить" без Claude: правки LanguageTool по сохранённым ответам (опечатки и запятые да, стиль нет)
        Dict ruD = new Dict("ru", Dict.joined(new FileInputStream("/root/phone/lboard/assets/ru.txt"), new FileInputStream("/root/phone/lboard/assets/ru-extra.txt")), Layout.ru().neighbors(), null);
        ruD.setMore(MORE_RU);
        ruD.setLexicon(LEX_RU);
        Dict enD = new Dict("en", Dict.joined(new FileInputStream("/root/phone/lboard/assets/en.txt"), new FileInputStream("/root/phone/lboard/assets/en-extra.txt")), Layout.en().neighbors(), null);
        Dict ukD = new Dict("uk", Dict.joined(new FileInputStream("/root/phone/lboard/assets/uk.txt"), new FileInputStream("/root/phone/lboard/assets/uk-extra.txt")), Layout.uk().neighbors(), null);
        String[][] lt = {
            { "1", "привет как дела, я щас приеду минут через десять, ты дома? кароче я думаю что это не работает потому что сервер упал" },
            { "2", "Ну я хз чё делать, может завтра скинешь скрин? Тогда и посмотрим что там с термуксом" },
            { "3", "привіт як справи, я буду через п'ять хвилин, бо автобус запізнився" },
            { "4", "hey I'm gonna be late cuz the bus didn't come, wait for me pls" } };
        for (String[] c : lt) {
            String dirLt = "/root/phone/lboard/test/lt/";
            String text = new String(java.nio.file.Files.readAllBytes(new File(dirLt + "t" + c[0] + ".txt").toPath()), "UTF-8");
            String lang = new String(java.nio.file.Files.readAllBytes(new File(dirLt + "l" + c[0] + ".txt").toPath()), "UTF-8");
            String ltJson = new String(java.nio.file.Files.readAllBytes(new File(dirLt + "r" + c[0] + ".json").toPath()), "UTF-8");
            String got = Proof.apply(text, ltJson, lang.startsWith("en") ? enD : lang.startsWith("uk") ? ukD : ruD).text;
            boolean okLt = got.equals(c[1]);
            if (!okLt) fails++;
            System.out.println((okLt ? "ок   " : "НЕТ  ") + "LanguageTool " + lang + ": " + got + (okLt ? "" : "   (ждал " + c[1] + ")"));
        }
        // "Исправить" без сети: свой словарь и пробелы у знаков; ссылки, числа и сокращения как есть
        String[][] loc = {
            { "привет ,как дила? сеголня приеду минут через десять,ты дома.Короче пожалуйсто напиши Лукидеру", "привет, как дила? сегодня приеду минут через десять, ты дома. Короче пожалуйста напиши Лукидеру" },
            { "смотри https://example.com/a,b т.е. 3,5 часа ок ?", "смотри https://example.com/a,b т.е. 3,5 часа ок?" } };
        for (String[] c : loc) {
            Proof.Fix f = Proof.local(c[0], ruD);
            boolean okL = f.text.equals(c[1]);
            if (!okL) fails++;
            System.out.println((okL ? "ок   " : "НЕТ  ") + "без сети: " + f.text + (okL ? "" : "   (ждал " + c[1] + ")"));
        }
        Proof.Fix fc = Proof.local("ну дила как", ruD);
        boolean okC = fc.cursor(11) == 11 && fc.cursor(2) == 2 && fc.cursor(7) == 7;
        if (!okC) fails++;
        System.out.println((okC ? "ок   " : "НЕТ  ") + "курсор после правки на своём месте: " + fc.cursor(2) + " " + fc.cursor(7) + " " + fc.cursor(11));

        // гифки: список со страницы поиска и с главной (тренды) Tenor
        for (String gf : new String[] { "search", "home" }) {
            if (!new File("/root/phone/lboard/test/gif/" + gf + ".html").exists()) continue;   // сохранённые страницы Tenor в репозиторий не входят
            String html = new String(java.nio.file.Files.readAllBytes(new File("/root/phone/lboard/test/gif/" + gf + ".html").toPath()), "UTF-8");
            java.util.List<Gifs.Gif> gl = Gifs.parse(html);
            boolean okG = gl.size() >= 40 && gl.get(0).preview.startsWith("https://media") && gl.get(0).send.endsWith(".gif") && gl.get(0).page.startsWith("https://tenor.com/view/") && gl.get(0).w > 0;
            if (!okG) fails++;
            System.out.println((okG ? "ок   " : "НЕТ  ") + "гифки Tenor (" + gf + "): " + gl.size() + (gl.isEmpty() ? "" : ", " + gl.get(0).w + "x" + gl.get(0).h + " " + gl.get(0).preview));
        }
        // поиск эмодзи словом
        EmojiSearch es = new EmojiSearch(new FileInputStream("/root/phone/lboard/assets/emoji-kw.txt"));
        java.util.List<String> fire = es.find("огонь", new java.util.ArrayList<String>(), 5), heart = es.find("серце", new java.util.ArrayList<String>(), 5);
        boolean esOk = !fire.isEmpty() && fire.get(0).equals("🔥") && !heart.isEmpty();
        if (!esOk) fails++;
        System.out.println((esOk ? "ок   " : "НЕТ  ") + "поиск эмодзи: огонь, серце                   " + fire + " " + heart);

        String mm = "{\"responseData\":{\"translatedText\":\"hello, how are you ?\",\"match\":0.99},\"quotaFinished\":false,\"responseStatus\":200}";
        String mmT = Translator.parseMyMemory(mm);
        boolean mmOk = "hello, how are you?".equals(mmT);
        if (!mmOk) fails++;
        System.out.println((mmOk ? "ок   " : "НЕТ  ") + "разбор ответа MyMemory                        " + mmT);
        String q = "{\"responseData\":{\"translatedText\":\"MYMEMORY WARNING\"},\"quotaFinished\":true,\"responseStatus\":429}";
        boolean qOk = Translator.parseMyMemory(q) == null;
        if (!qOk) fails++;
        System.out.println((qOk ? "ок   " : "НЕТ  ") + "лимит MyMemory распознан                      ");
        String det = Translator.detect("привіт", "ru") + " " + Translator.detect("привет", "ru") + " " + Translator.detect("hello", "ru") + " " + Translator.detect("привет", "uk");
        boolean dOk = det.equals("uk ru en uk");
        if (!dOk) fails++;
        System.out.println((dOk ? "ок   " : "НЕТ  ") + "язык набранного                              " + det);

        System.out.println(fails == 0 ? "\nвсё сходится" : "\nрасхождений: " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
