package dev.lukider.lboard;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Работа с файлом правил. Общая для службы и для окна приложения.
 *
 * Файл нарочно остаётся обычным текстом: его можно править чем угодно.
 * Строка правила:      сокращение = замена
 * Выключенное правило: [off] сокращение = замена
 * Строка с # — комментарий, он сохраняется при правке из приложения.
 * Знак | в замене помечает, где окажется курсор.
 */
public class Rules {

    // Свой каталог приложения на /sdcard (Android/media/dev.lukider.lboard): его задаёт служба через
    // getExternalMediaDirs, разрешения на память для него не нужны. Файл читается снаружи и правится руками.
    public static String DIR = "/sdcard/Android/media/dev.lukider.lboard";
    public static String FILE = DIR + "/rules.txt";
    public static String LOG = DIR + "/log.txt";

    static void setDir(String dir) {
        DIR = dir; FILE = dir + "/rules.txt"; LOG = dir + "/log.txt";
    }
    static final String OFF = "[off]";

    /** Строка файла: либо правило, либо всё остальное как есть. */
    public static class Item {
        public boolean isRule;
        public boolean on = true;
        public String trigger = "";
        public String body = "";   // с меткой | , как написано в файле
        public String raw = "";    // для не-правил

        /** Замена без метки курсора. */
        public String text() {
            int i = body.indexOf('|');
            return i < 0 ? body : body.substring(0, i) + body.substring(i + 1);
        }

        /** Куда встанет курсор внутри замены. */
        public int caret() {
            int i = body.indexOf('|');
            return i < 0 ? text().length() : i;
        }
    }

    public static List<Item> load() {
        List<Item> items = new ArrayList<Item>();
        File f = new File(FILE);
        if (!f.exists()) {
            writeDefaults(f);
        }
        BufferedReader in = null;
        try {
            // Кодировку задаём явно: сокращения и замены русские, и полагаться
            // на умолчание среды здесь нельзя.
            in = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = in.readLine()) != null) items.add(parse(line));
        } catch (Exception ignored) {
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) { }
        }
        return items;
    }

    public static Item parse(String line) {
        Item it = new Item();
        it.raw = line == null ? "" : line;
        String s = it.raw.trim();
        boolean off = false;
        if (s.startsWith(OFF)) { off = true; s = s.substring(OFF.length()).trim(); }
        if (s.length() == 0 || s.startsWith("#")) return it;
        int eq = s.indexOf('=');
        if (eq <= 0) return it;
        String trigger = s.substring(0, eq).trim();
        if (trigger.length() == 0) return it;
        it.isRule = true;
        it.on = !off;
        it.trigger = trigger;
        it.body = s.substring(eq + 1).trim();
        return it;
    }

    public static String format(Item it) {
        if (!it.isRule) return it.raw;
        return (it.on ? "" : OFF + " ") + it.trigger + " = " + it.body;
    }

    public static boolean save(List<Item> items) {
        FileOutputStream out = null;
        try {
            File f = new File(FILE);
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            StringBuilder sb = new StringBuilder();
            for (Item it : items) sb.append(format(it)).append("\n");
            out = new FileOutputStream(f);
            out.write(sb.toString().getBytes("UTF-8"));
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            try { if (out != null) out.close(); } catch (Exception ignored) { }
        }
    }

    /**
     * Что может помешать правилам работать.
     *
     * Полный повтор сокращения — настоящий конфликт: сработает только одно.
     * Перекрытие — когда одно сокращение является концом другого: более
     * длинное всегда выигрывает, потому что проверяется первым.
     * Замена, содержащая само сокращение, может сработать повторно.
     */
    public static List<String> conflicts(List<Item> items) {
        List<String> out = new ArrayList<String>();
        List<Item> on = new ArrayList<Item>();
        for (Item it : items) if (it.isRule && it.on) on.add(it);

        for (int i = 0; i < on.size(); i++) {
            for (int j = i + 1; j < on.size(); j++) {
                String a = on.get(i).trigger, b = on.get(j).trigger;
                if (a.equals(b)) {
                    out.add("Повтор: сокращение \"" + a + "\" задано дважды, сработает одно правило.");
                } else if (b.endsWith(a)) {
                    out.add("Перекрытие: \"" + a + "\" не сработает внутри \"" + b + "\", длинное правило проверяется первым.");
                } else if (a.endsWith(b)) {
                    out.add("Перекрытие: \"" + b + "\" не сработает внутри \"" + a + "\", длинное правило проверяется первым.");
                }
            }
        }
        for (Item it : on) {
            if (it.trigger.length() > 0 && it.text().contains(it.trigger)) {
                out.add("Зацикливание: замена в \"" + it.trigger + "\" содержит само сокращение.");
            }
        }
        return out;
    }

    /** Последняя строка журнала службы — по ней видно, жива ли она. */
    public static String lastLog() {
        BufferedReader in = null;
        String last = "";
        try {
            File f = new File(LOG);
            if (!f.exists()) return "";
            in = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = in.readLine()) != null) {
                if (line.trim().length() > 0) last = line.trim();
            }
        } catch (Exception ignored) {
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) { }
        }
        return last;
    }

    /** Сколько правил включено. */
    public static int countOn(List<Item> items) {
        int n = 0;
        for (Item it : items) if (it.isRule && it.on) n++;
        return n;
    }

    static void writeDefaults(File f) {
        String text =
            "# Правила замены. Формат:  сокращение = замена\n"
          + "#\n"
          + "# Знак |  помечает, где окажется курсор после замены.\n"
          + "# [off] в начале строки: правило выключено.\n"
          + "# Строки с # не читаются.\n"
          + "#\n"
          + "# Файл перечитывается сам, как только ты его сохранишь.\n"
          + "\n"
          + ",, = *|*\n";
        FileOutputStream out = null;
        try {
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            out = new FileOutputStream(f);
            out.write(text.getBytes("UTF-8"));
        } catch (Exception ignored) {
        } finally {
            try { if (out != null) out.close(); } catch (Exception ignored) { }
        }
    }
}
