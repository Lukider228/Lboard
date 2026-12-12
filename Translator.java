package dev.lukider.lboard;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Перевод. Сначала Google (та же открытая точка, что у Gboard, без ключа). Если Google отказал
 * (429 или страница "Sorry" с проверкой на робота), полчаса его не трогаем и переводим через
 * MyMemory: это открытый бесплатный переводчик без ключа. Уходит только текст из окна перевода.
 */
final class Translator {

    static final String[] BASE_CODES = { "en", "ru", "uk", "bg", "de", "pl", "es", "fr", "it", "tr" };
    static final String[] BASE_NAMES = { "Английский", "Русский", "Українська", "Български", "Deutsch", "Polski", "Español", "Français", "Italiano", "Türkçe" };
    // к сетевым добавляются языки, скачанные для перевода без интернета (Offline.refreshTargets)
    static volatile String[] CODES = BASE_CODES, NAMES = BASE_NAMES;

    static String label(String code) { return code.toUpperCase(); }

    static int index(String code) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return i;
        return 0;
    }

    /** Ответ: перевод и язык исходника либо причина отказа (её показываем в полосе). */
    static final class Result {
        String text, from, error;
        static Result fail(String why) { Result r = new Result(); r.error = why; return r; }
    }

    static final String NO_NET = "Нет сети";
    static final String BUSY = "Переводчики заняты, попробуй позже";
    static final String QUOTA = "Лимит переводов на сегодня исчерпан";

    private static volatile long googleOffUntil;

    /** Язык набранного по буквам: і ї є ґ значат украинский, кириллица русский (или раскладка), латиница английский. */
    static String detect(String text, String layout) {
        boolean cyr = false, lat = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ("іїєґІЇЄҐ".indexOf(c) >= 0) return "uk";
            if (c >= 'а' && c <= 'я' || c >= 'А' && c <= 'Я' || c == 'ё' || c == 'Ё') cyr = true;
            else if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z') lat = true;
        }
        if (cyr) return "uk".equals(layout) ? "uk" : "ru";
        if (lat) return "en";
        return layout;
    }

    static Result run(String text, String layout, String to) {
        String from = layout;                                  // с языка раскладки: её выбрал человек
        if (from.equals(to)) { Result r = new Result(); r.text = text; r.from = from; return r; }
        String off = Offline.run(text, from, to);             // пакет скачан: без сети и без лимитов
        if (off != null) { Result r = new Result(); r.text = off; r.from = from; return r; }
        Result g = null;
        if (System.currentTimeMillis() > googleOffUntil) {
            g = google(text, to);
            if (g.error == null) return g;
            if (g.error == BUSY) googleOffUntil = System.currentTimeMillis() + 30 * 60_000L;   // отказал: не стучимся
            if (g.error == NO_NET) return g;
        }
        Result m = myMemory(text, from, to);
        return m.error == null || g == null ? m : (m.error == NO_NET ? g : m);
    }

    // ── Google ───────────────────────────────────────────────────────────────

    private static Result google(String text, String to) {
        Http h = get("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=" + to + "&dt=t&q=" + enc(text));
        if (h.body == null) return Result.fail(NO_NET);
        if (h.code != 200 || !h.body.startsWith("[")) return Result.fail(BUSY);
        String t = parse(h.body);
        if (t == null) return Result.fail(BUSY);
        Result r = new Result();
        r.text = t;
        Object root = new Json(h.body).value();
        if (root instanceof List && ((List<?>) root).size() > 2 && ((List<?>) root).get(2) instanceof String) r.from = (String) ((List<?>) root).get(2);
        return r;
    }

    /** Ответ Google: [[["перевод","исходное",...],...],null,"ru",...]: склеиваем первые строки кусков. */
    static String parse(String json) {
        Object root = new Json(json).value();
        if (!(root instanceof List) || ((List<?>) root).isEmpty() || !(((List<?>) root).get(0) instanceof List)) return null;
        StringBuilder sb = new StringBuilder();
        for (Object seg : (List<?>) ((List<?>) root).get(0)) {
            if (seg instanceof List && !((List<?>) seg).isEmpty() && ((List<?>) seg).get(0) instanceof String) sb.append((String) ((List<?>) seg).get(0));
        }
        return sb.toString();
    }

    // ── MyMemory ─────────────────────────────────────────────────────────────

    /** MyMemory берёт до 500 знаков за раз: длинное режем по предложениям. */
    private static Result myMemory(String text, String from, String to) {
        List<String> parts = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        for (String s : text.split("(?<=[.!?…\\n])\\s+")) {
            if (cur.length() > 0 && cur.length() + s.length() > 450) { parts.add(cur.toString()); cur.setLength(0); }
            if (cur.length() > 0) cur.append(' ');
            cur.append(s);
        }
        if (cur.length() > 0) parts.add(cur.toString());
        StringBuilder out = new StringBuilder();
        for (String p : parts) {
            Http h = get("https://api.mymemory.translated.net/get?q=" + enc(p) + "&langpair=" + from + "%7C" + to);
            if (h.body == null) return Result.fail(NO_NET);
            String t = parseMyMemory(h.body);
            if (t == null) return Result.fail(h.body.contains("\"quotaFinished\":true") || h.code == 429 ? QUOTA : BUSY);
            if (out.length() > 0) out.append(' ');
            out.append(t);
        }
        Result r = new Result();
        r.text = out.toString();
        r.from = from;
        return r;
    }

    /** {"responseData":{"translatedText":"..."},"quotaFinished":false,"responseStatus":200,...} */
    static String parseMyMemory(String json) {
        Object root = new Json(json).value();
        if (!(root instanceof Map)) return null;
        Map<?, ?> m = (Map<?, ?>) root;
        Object st = m.get("responseStatus");
        if (Boolean.TRUE.equals(m.get("quotaFinished"))) return null;
        if (st instanceof Double && ((Double) st).intValue() != 200) return null;
        if (st instanceof String && !"200".equals(st)) return null;
        Object d = m.get("responseData");
        if (!(d instanceof Map)) return null;
        Object t = ((Map<?, ?>) d).get("translatedText");
        if (!(t instanceof String)) return null;
        // MyMemory ставит пробел перед знаками и отдаёт кавычки сущностями
        return ((String) t).replace("&#39;", "'").replace("&quot;", "\"").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replaceAll("\\s+([?!.,:;])", "$1").trim();
    }

    // ── сеть ─────────────────────────────────────────────────────────────────

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private static final class Http { int code; String body; }

    private static Http get(String url) {
        Http h = new Http();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(7000);
            h.code = c.getResponseCode();
            InputStream in = h.code >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
            }
            h.body = out.toString("UTF-8");
        } catch (Throwable e) {
            KeysService.log("перевод: " + e.getClass().getSimpleName() + " " + e.getMessage());
            h.body = null;
        } finally {
            if (c != null) c.disconnect();
        }
        if (h.body != null && h.code != 200) KeysService.log("перевод: ответ " + h.code + " от " + url.substring(8, url.indexOf('/', 8)));
        return h;
    }

    /** Самый маленький разбор JSON: массивы, объекты, строки, числа, true/false/null. */
    static final class Json {
        private final String s;
        private int i;
        Json(String s) { this.s = s; }

        Object value() {
            skip();
            if (i >= s.length()) return null;
            char c = s.charAt(i);
            if (c == '[') {
                i++;
                List<Object> list = new ArrayList<Object>();
                skip();
                if (i < s.length() && s.charAt(i) == ']') { i++; return list; }
                while (i < s.length()) {
                    list.add(value());
                    skip();
                    if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                    if (i < s.length() && s.charAt(i) == ']') { i++; break; }
                    break;
                }
                return list;
            }
            if (c == '{') {
                i++;
                Map<String, Object> map = new LinkedHashMap<String, Object>();
                skip();
                if (i < s.length() && s.charAt(i) == '}') { i++; return map; }
                while (i < s.length()) {
                    skip();
                    Object k = value();
                    skip();
                    if (i < s.length() && s.charAt(i) == ':') i++;
                    Object v = value();
                    if (k instanceof String) map.put((String) k, v);
                    skip();
                    if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                    if (i < s.length() && s.charAt(i) == '}') { i++; break; }
                    break;
                }
                return map;
            }
            if (c == '"') {
                i++;
                StringBuilder sb = new StringBuilder();
                while (i < s.length()) {
                    char d = s.charAt(i++);
                    if (d == '"') break;
                    if (d != '\\' || i >= s.length()) { sb.append(d); continue; }
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': sb.append('\n'); break;
                        case 't': sb.append('\t'); break;
                        case 'r': sb.append('\r'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'u':
                            if (i + 4 <= s.length()) { sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                            break;
                        default: sb.append(e);
                    }
                }
                return sb.toString();
            }
            int st = i;
            while (i < s.length() && ",]}:".indexOf(s.charAt(i)) < 0 && !Character.isWhitespace(s.charAt(i))) i++;
            String w = s.substring(st, i);
            if (w.equals("null")) return null;
            if (w.equals("true")) return Boolean.TRUE;
            if (w.equals("false")) return Boolean.FALSE;
            try { return Double.valueOf(w); } catch (NumberFormatException e) { return null; }
        }

        private void skip() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
    }
}
