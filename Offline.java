package dev.lukider.lboard;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;

/**
 * Перевод без интернета: модели Firefox Translations (Mozilla, MPL-2.0) на движке slimt (liblboard_tr.so).
 * Языковой пакет = модели "язык → английский" и "английский → язык", каждая 15-30 МБ, качаются по нажатию в
 * настройках прямо с хранилища Mozilla и лежат в files/tr/<пара>. Пары без английского идут через него (pivot).
 * Каталог моделей тоже у Mozilla (db/models.json), запоминается в files/tr/models.json.
 */
final class Offline {
    static final String BASE = "https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data";

    private static native long open(String model, String vocab, String targetVocab, String lex, int shape);
    private static native String translate(long a, long b, String text);
    private static native void close(long a);

    private static volatile Boolean loaded;
    private static File root;
    private static final HashMap<String, Long> engines = new HashMap<String, Long>();
    static volatile boolean on = true;

    static void init(File filesDir, boolean enabled) {
        root = new File(filesDir, "tr");
        on = enabled;
        refreshTargets();
    }

    /** Движок есть только для arm64: на остальных телефонах перевод остаётся сетевым. */
    static boolean engine() {
        if (loaded == null) {
            synchronized (Offline.class) {
                if (loaded == null) {
                    try { System.loadLibrary("c++_shared"); System.loadLibrary("lboard_tr"); loaded = true; }
                    catch (Throwable e) { loaded = false; }
                }
            }
        }
        return loaded;
    }

    static boolean has(String src, String tgt) { return root != null && new File(new File(root, src + tgt), "ok").exists(); }

    /** Установлен ли язык (хоть одно направление с английским). */
    static boolean installed(String lang) { return has(lang, "en") || has("en", lang); }

    /** Можно ли перевести from → to без сети: напрямую или через английский. */
    static boolean can(String from, String to) {
        if (!on || from.equals(to) || !engine()) return false;
        if (has(from, to)) return true;
        return has(from, "en") && has("en", to);
    }

    /** Перевод без сети или null (нет пакета, сбой движка). */
    static synchronized String run(String text, String from, String to) {
        if (!can(from, to)) return null;
        long a, b = 0;
        if (has(from, to)) a = engine(from + to);
        else { a = engine(from + "en"); b = engine("en" + to); if (b == 0) return null; }
        if (a == 0) return null;
        return translate(a, b, text);
    }

    private static long engine(String pair) {
        Long e = engines.get(pair);
        if (e != null) return e;
        File d = new File(root, pair);
        File src = new File(d, "srcvocab.spm"), tgt = new File(d, "trgvocab.spm");
        String vocab = src.exists() ? src.getPath() : new File(d, "vocab.spm").getPath();
        long h = open(new File(d, "model.bin").getPath(), vocab, tgt.exists() ? tgt.getPath() : "", new File(d, "lex.bin").getPath(), shape(new File(d, "model.bin")));
        if (h != 0) {
            if (engines.size() >= 4) { for (long x : engines.values()) close(x); engines.clear(); }   // больше четырёх моделей в памяти не держим
            engines.put(pair, h);
        }
        return h;
    }

    /** Строение модели из настроек в конце файла: слоёв декодера (у tiny 2, у base-memory 4) | энкодера << 8 | голов << 16. */
    static int shape(File model) {
        try {
            java.io.RandomAccessFile in = new java.io.RandomAccessFile(model, "r");      // настройки лежат в конце файла
            int n = (int) Math.min(in.length(), 1 << 16);
            byte[] b = new byte[n];
            in.seek(in.length() - n);
            in.readFully(b);
            in.close();
            String s = new String(b, 0, n, "ISO-8859-1");
            return num(s, "\ndec-depth: ", 2) | num(s, "\nenc-depth: ", 6) << 8 | num(s, "\ntransformer-heads: ", 8) << 16;
        } catch (Exception ignored) { }
        return 2 | 6 << 8 | 8 << 16;
    }

    private static int num(String s, String key, int def) {
        int i = s.indexOf(key);
        if (i < 0) return def;
        try { return Integer.parseInt(s.substring(i + key.length(), s.indexOf('\n', i + 1)).trim()); } catch (Exception e) { return def; }
    }

    /** Освободить модели (клавиатуру спрятали надолго или системе не хватает памяти). */
    static synchronized void release() {
        if (loaded != Boolean.TRUE) return;
        for (long x : engines.values()) close(x);
        engines.clear();
    }

    // ── Каталог и пакеты ───────────────────────────────────────────────────────

    /** Модель одного направления из каталога. */
    static final class Pick {
        String pair, src, tgt, arch;
        long size;
        final Map<String, String> files = new HashMap<String, String>();   // имя на телефоне -> путь у Mozilla
        String hash;
    }

    /** Язык каталога: оба направления (одного может не быть). */
    static final class Lang {
        String code;
        Pick to, from;                 // to: язык → английский, from: английский → язык
        long size() { return (to == null ? 0 : to.size) + (from == null ? 0 : from.size); }
    }

    /** Каталог: из сети (и запомнить) или из запомненного. null, если нет ни того, ни другого. */
    static TreeMap<String, Lang> catalog(boolean fetch) throws Exception {
        File f = new File(root, "models.json");
        String json = null;
        if (fetch) {
            byte[] b = get(BASE + "/db/models.json");
            if (b != null) { root.mkdirs(); write(f, b); json = new String(b, "UTF-8"); }
        }
        if (json == null && f.exists()) json = new String(read(f), "UTF-8");
        if (json == null) return null;
        Object models = ((Map<?, ?>) new Translator.Json(json).value()).get("models");
        TreeMap<String, Lang> out = new TreeMap<String, Lang>();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) models).entrySet()) {
            String pair = (String) e.getKey();
            int dash = pair.indexOf('-');
            if (dash < 0) continue;
            String s = pair.substring(0, dash), t = pair.substring(dash + 1);
            if (!s.equals("en") && !t.equals("en")) continue;
            Pick p = best(s + t, (List<?>) e.getValue());
            if (p != null) { p.src = s; p.tgt = t; }
            if (p == null) continue;
            String code = s.equals("en") ? t : s;
            Lang l = out.get(code);
            if (l == null) { l = new Lang(); l.code = code; out.put(code, l); }
            if (s.equals("en")) l.from = p; else l.to = p;
        }
        return out;
    }

    /** Из вариантов направления: выпущенный для Android, потом base-memory, tiny, base; ночные в последнюю очередь. */
    private static Pick best(String pair, List<?> vs) {
        Map<?, ?> top = null;
        int topScore = -1;
        for (Object o : vs) {
            Map<?, ?> v = (Map<?, ?>) o;
            String st = String.valueOf(v.get("releaseStatus")), arch = String.valueOf(v.get("architecture"));
            int score = st.equals("Release Android") ? 40 : st.equals("Release") ? 30 : st.equals("Release Desktop") ? 10 : 0;
            score += arch.equals("base-memory") ? 3 : arch.equals("tiny") ? 2 : arch.equals("base") ? 1 : 0;
            if (score > topScore) { topScore = score; top = v; }
        }
        if (top == null) return null;
        Map<?, ?> files = (Map<?, ?>) top.get("files");
        Pick p = new Pick();
        p.pair = pair;
        p.arch = String.valueOf(top.get("architecture"));
        Map<?, ?> model = (Map<?, ?>) files.get("model");
        if (model == null) return null;
        Object sz = model.get("uncompressedSize");
        p.size = sz instanceof Double ? ((Double) sz).longValue() : 0;
        p.hash = (String) model.get("uncompressedHash");
        p.files.put("model.bin", (String) model.get("path"));
        String[][] names = { { "lexicalShortlist", "lex.bin" }, { "vocab", "vocab.spm" }, { "srcVocab", "srcvocab.spm" }, { "trgVocab", "trgvocab.spm" } };
        for (String[] n : names) {
            Map<?, ?> x = (Map<?, ?>) files.get(n[0]);
            if (x != null) p.files.put(n[1], (String) x.get("path"));
        }
        if (!p.files.containsKey("lex.bin")) return null;
        return p;
    }

    interface Progress { void at(long done, long total); }

    /** Скачать язык (оба направления). Готовое направление помечается файлом ok; бросает исключение с причиной. */
    static void install(Lang l, Progress pr) throws Exception {
        long total = l.size(), base = 0;
        for (Pick p : new Pick[] { l.to, l.from }) {
            if (p == null) continue;
            if (!has(p.src, p.tgt)) {
                File d = new File(root, p.pair), tmp = new File(root, p.pair + ".part");
                del(tmp);
                tmp.mkdirs();
                for (Map.Entry<String, String> f : p.files.entrySet()) {
                    final long b0 = base;
                    boolean model = f.getKey().equals("model.bin");
                    download(BASE + "/" + f.getValue(), new File(tmp, f.getKey()), model ? (d0, t0) -> { if (pr != null) pr.at(b0 + d0, total); } : null);
                }
                if (p.hash != null && !p.hash.equalsIgnoreCase(sha256(new File(tmp, "model.bin")))) { del(tmp); throw new Exception("файл модели повреждён, попробуй ещё раз"); }
                write(new File(tmp, "ok"), p.arch.getBytes("UTF-8"));
                del(d);
                if (!tmp.renameTo(d)) throw new Exception("не удалось сохранить");
            }
            base += p.size;
            if (pr != null) pr.at(base, total);
        }
        refreshTargets();
    }

    static synchronized void remove(String code) {
        release();
        del(new File(root, code + "en"));
        del(new File(root, "en" + code));
        refreshTargets();
    }

    /** Сколько места занимают пакеты языка. */
    static long used(String code) { return du(new File(root, code + "en")) + du(new File(root, "en" + code)); }

    // ── Языки для "Переводить на": сетевые плюс установленные ────────────────

    static void refreshTargets() {
        List<String> codes = new ArrayList<String>(), names = new ArrayList<String>();
        for (int i = 0; i < Translator.BASE_CODES.length; i++) { codes.add(Translator.BASE_CODES[i]); names.add(Translator.BASE_NAMES[i]); }
        File[] ds = root == null ? null : root.listFiles();
        if (ds != null) for (File d : ds) {
            String n = d.getName();
            if (n.length() < 4 || !n.startsWith("en") || !new File(d, "ok").exists()) continue;
            String c = n.substring(2);
            if (!codes.contains(c)) { codes.add(c); names.add(name(c)); }
        }
        Translator.CODES = codes.toArray(new String[0]);
        Translator.NAMES = names.toArray(new String[0]);
    }

    private static final String[][] NAMES = {
        { "af", "Африкаанс" }, { "ar", "Арабский" }, { "az", "Азербайджанский" }, { "be", "Белорусский" }, { "bg", "Болгарский" },
        { "bn", "Бенгальский" }, { "bs", "Боснийский" }, { "ca", "Каталанский" }, { "cs", "Чешский" }, { "da", "Датский" },
        { "de", "Немецкий" }, { "el", "Греческий" }, { "en", "Английский" }, { "es", "Испанский" }, { "et", "Эстонский" },
        { "eu", "Баскский" }, { "fa", "Персидский" }, { "fi", "Финский" }, { "fr", "Французский" }, { "gl", "Галисийский" },
        { "gu", "Гуджарати" }, { "hbs", "Сербохорватский" }, { "he", "Иврит" }, { "hi", "Хинди" }, { "hr", "Хорватский" },
        { "hu", "Венгерский" }, { "id", "Индонезийский" }, { "is", "Исландский" }, { "it", "Итальянский" }, { "ja", "Японский" },
        { "kn", "Каннада" }, { "ko", "Корейский" }, { "lt", "Литовский" }, { "lv", "Латышский" }, { "ml", "Малаялам" },
        { "mr", "Маратхи" }, { "ms", "Малайский" }, { "nb", "Норвежский (букмол)" }, { "nl", "Нидерландский" },
        { "nn", "Норвежский (нюнорск)" }, { "no", "Норвежский" }, { "pl", "Польский" }, { "pt", "Португальский" },
        { "ro", "Румынский" }, { "ru", "Русский" }, { "sk", "Словацкий" }, { "sl", "Словенский" }, { "sq", "Албанский" },
        { "sr", "Сербский" }, { "sv", "Шведский" }, { "ta", "Тамильский" }, { "te", "Телугу" }, { "th", "Тайский" },
        { "tl", "Тагальский" }, { "tr", "Турецкий" }, { "ug", "Уйгурский" }, { "uk", "Украинский" }, { "ur", "Урду" },
        { "vi", "Вьетнамский" }, { "zh", "Китайский" }, { "zh_hant", "Китайский (традиционный)" },
    };

    static String[] NAMES_CHECK() { java.util.ArrayList<String> c = new java.util.ArrayList<String>(); try { c.addAll(catalog(false).keySet()); } catch (Exception ignored) { } return c.toArray(new String[0]); }

    static String name(String code) {
        for (String[] n : NAMES) if (n[0].equals(code)) return n[1];
        return code;
    }

    // ── Файлы и сеть ───────────────────────────────────────────────────────────

    private static byte[] get(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            if (c.getResponseCode() != 200) return null;
            InputStream in = new BufferedInputStream(c.getInputStream());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return out.toByteArray();
        } catch (Exception e) { return null; }
    }

    /** Скачать .gz и сразу распаковать в файл. */
    private static void download(String url, File to, Progress pr) throws Exception {
        HttpURLConnection c;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(30000);
            if (c.getResponseCode() != 200) throw new Exception("хранилище моделей ответило " + c.getResponseCode());
        } catch (java.io.IOException e) { throw new Exception("нет сети"); }
        InputStream in = new GZIPInputStream(new BufferedInputStream(c.getInputStream(), 1 << 16), 1 << 16);
        OutputStream out = new FileOutputStream(to);
        byte[] buf = new byte[1 << 16];
        long done = 0, shown = 0;
        int n;
        try {
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (pr != null && done - shown > (512 << 10)) { shown = done; pr.at(done, 0); }
            }
        } catch (java.io.IOException e) { throw new Exception("загрузка оборвалась"); }
        finally { out.close(); in.close(); }
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(f);
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        in.close();
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static byte[] read(File f) throws Exception {
        InputStream in = new FileInputStream(f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    private static void write(File f, byte[] b) throws Exception {
        OutputStream out = new FileOutputStream(f);
        out.write(b);
        out.close();
    }

    private static void del(File f) {
        File[] fs = f.listFiles();
        if (fs != null) for (File x : fs) del(x);
        f.delete();
    }

    private static long du(File f) {
        File[] fs = f.listFiles();
        if (fs == null) return f.length();
        long n = 0;
        for (File x : fs) n += du(x);
        return n;
    }
}
