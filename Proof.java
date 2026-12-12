package dev.lukider.lboard;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * "Исправить": открытая проверка LanguageTool (api.languagetool.org, без ключа, ru/uk/en), а без сети свой словарь
 * (`local`). Без ИИ: быстро и предсказуемо. Текст уходит только по нажатию. Берётся не всё подряд, а то, что правит
 * ошибки и не трогает манеру письма:
 *  - опечатки (категория TYPOS), но не слова, которые знает клавиатура ("хз", "термукс", свои слова; у них только
 *    забытый пробел, дефис, апостроф или ь: "потомучто", "didnt"), и только
 *    близкие: из вариантов LanguageTool и своего словаря выбирается самый близкий к набранному ("дила" -> "дела",
 *    а не первое предложенное "дело"), дальше одной правки ничего не меняется;
 *  - запятые и пробелы у знаков (PUNCTUATION, пробелы TYPOGRAPHY), если буквы при этом те же.
 * Заглавные, "щас" -> "сейчас", "gonna" -> "going to" и прочая стилистика отбрасываются.
 * Бесплатно до 20 проверок в минуту с адреса: по их правилам это для ручных проверок, нажатие человеком подходит.
 */
final class Proof {
    /** Одна правка: с какого места, сколько знаков и на что. */
    static final class Edit {
        final int at, len;
        final String to;
        Edit(int at, int len, String to) { this.at = at; this.len = len; this.to = to; }
    }

    /** Исправленный текст и правки (по ним курсор остаётся на своём месте). */
    static final class Fix {
        final String text;
        final List<Edit> edits;
        Fix(String text, List<Edit> edits) { this.text = text; this.edits = edits; }

        /** Где окажется курсор: сдвигается на разницу длин правок до него; попал внутрь правки: встаёт за ней. */
        int cursor(int cur) {
            int shift = 0;
            for (Edit e : edits) {
                if (e.at + e.len <= cur) shift += e.to.length() - e.len;
                else if (e.at < cur) return e.at + shift + e.to.length();
            }
            return Math.max(0, Math.min(text.length(), cur + shift));
        }
    }

    /** Текст после правок: правки идут по порядку и не пересекаются. */
    private static Fix build(String text, List<Edit> edits) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        int pos = 0;
        for (Edit e : edits) { out.append(text, pos, e.at).append(e.to); pos = e.at + e.len; }
        out.append(text, pos, text.length());
        return new Fix(out.toString(), edits);
    }

    static Fix check(String text, String lang, Dict dict, String[] err) {
        String code = "en".equals(lang) ? "en-US" : "uk".equals(lang) ? "uk-UA" : "ru-RU";
        String body;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://api.languagetool.org/v2/check").openConnection();
            c.setConnectTimeout(3000);                    // долго ждать незачем: без сети исправит свой словарь
            c.setReadTimeout(7000);
            c.setDoOutput(true);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8");
            OutputStream out = c.getOutputStream();
            out.write(("text=" + URLEncoder.encode(text, "UTF-8") + "&language=" + code).getBytes("UTF-8"));
            out.close();
            int rc = c.getResponseCode();
            if (rc == 429) { err[0] = "Проверка занята, попробуй через минуту"; return null; }
            if (rc != 200) { err[0] = "Проверка ответила " + rc; return null; }
            body = read(c.getInputStream());
        } catch (Throwable e) {
            err[0] = "Нет связи с проверкой";
            KeysService.log("исправить, LanguageTool: " + e);
            return null;
        } finally { if (c != null) c.disconnect(); }
        return apply(text, body, dict);
    }

    /** Правки из ответа LanguageTool, с конца текста к началу, без пересечений. Отдельно от сети ради проверок. */
    static Fix apply(String text, String body, Dict dict) {
        Object o = new Translator.Json(body).value();
        List<Edit> edits = new ArrayList<Edit>();
        if (!(o instanceof Map) || !(((Map<?, ?>) o).get("matches") instanceof List)) return new Fix(text, edits);
        List<?> ms = (List<?>) ((Map<?, ?>) o).get("matches");
        int limit = text.length();
        for (int k = ms.size() - 1; k >= 0; k--) {
            if (!(ms.get(k) instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) ms.get(k);
            int off = num(m.get("offset")), len = num(m.get("length"));
            if (off < 0 || len <= 0 || off + len > limit) continue;
            Map<?, ?> rule = m.get("rule") instanceof Map ? (Map<?, ?>) m.get("rule") : null;
            if (rule == null) continue;
            String id = String.valueOf(rule.get("id")), issue = String.valueOf(rule.get("issueType"));
            String cat = rule.get("category") instanceof Map ? String.valueOf(((Map<?, ?>) rule.get("category")).get("id")) : "";
            List<String> reps = new ArrayList<String>();
            if (m.get("replacements") instanceof List) for (Object r : (List<?>) m.get("replacements"))
                if (r instanceof Map && ((Map<?, ?>) r).get("value") instanceof String && reps.size() < 6) reps.add((String) ((Map<?, ?>) r).get("value"));
            String orig = text.substring(off, off + len), rep = null;
            if (cat.equals("TYPOS") && !id.contains("SIMPLE_REPLACE")) rep = spelling(orig, reps, dict);
            else if (cat.equals("PUNCTUATION") || (cat.equals("TYPOGRAPHY") && issue.equals("whitespace"))) {
                if (!reps.isEmpty() && letters(reps.get(0)).equals(letters(orig))) rep = reps.get(0);   // только знаки и пробелы
            }
            if (rep == null || rep.equals(orig)) continue;
            edits.add(0, new Edit(off, len, rep));
            limit = off;
        }
        return build(text, edits);
    }

    // ── без сети: свой словарь и пробелы у знаков ──

    private static final java.util.regex.Pattern LINK = java.util.regex.Pattern.compile("\\S+://\\S+|www\\.\\S+|\\S+@\\S+\\.\\S+");

    /**
     * Исправление своим словарём, мгновенно и без сети: незнакомые слова, которые клавиатура исправила бы сама
     * (те же правила, что у автоисправления), и пробелы у знаков: "привет ,как" -> "привет, как",
     * "десять,ты" -> "десять, ты", "дела.Как" -> "дела. Как". Ссылки, почта, числа и сокращения ("т.е.") не трогаются.
     */
    static Fix local(String text, Dict dict) {
        boolean[] skip = new boolean[text.length() + 1];
        java.util.regex.Matcher lm = LINK.matcher(text);
        while (lm.find()) for (int i = lm.start(); i < lm.end(); i++) skip[i] = true;
        List<Edit> edits = new ArrayList<Edit>();
        int n = text.length(), i = 0;
        while (i < n) {
            char ch = text.charAt(i);
            if (skip[i]) { i++; continue; }
            if (Character.isLetter(ch)) {                                   // слово
                int j = i;
                while (j < n && (Character.isLetter(text.charAt(j)) || ((text.charAt(j) == '-' || text.charAt(j) == '\'') && j + 1 < n && Character.isLetter(text.charAt(j + 1))))) j++;
                boolean glued = (i > 0 && Character.isLetterOrDigit(text.charAt(i - 1))) || (j < n && Character.isDigit(text.charAt(j)));
                String w = text.substring(i, j);
                // только явные опечатки: настоящее слово (в том числе редкое: "дила") и имя посреди фразы не трогаются
                boolean name = Character.isUpperCase(w.charAt(0)) && !sentenceStart(text, i);
                if (!glued && !name && dict != null && w.length() >= 3 && !dict.real(w)) {
                    Dict.Result r = dict.suggest(w.toLowerCase());
                    String fix = r.autoFix ? r.best : r.alt1 != null && dist(w.toLowerCase(), r.alt1) <= 1f && dict.known(r.alt1) ? r.alt1 : null;
                    if (fix != null && !fix.equalsIgnoreCase(w)) edits.add(new Edit(i, j - i, caseLike(w, fix)));
                }
                i = j;
                continue;
            }
            // пробел перед знаком: "привет ,как", "что ?"
            if (ch == ' ' && i + 1 < n && ",.!?;".indexOf(text.charAt(i + 1)) >= 0 && i > 0 && Character.isLetter(text.charAt(i - 1))
                    && (i + 2 >= n || !Character.isLetterOrDigit(text.charAt(i + 2)) || text.charAt(i + 1) == ',')) {
                int j = i;
                while (j > 0 && text.charAt(j - 1) == ' ') j--;
                char pc = text.charAt(i + 1);
                if (pc != '.' || i + 2 >= n || text.charAt(i + 2) != '.') {
                    edits.add(new Edit(j, i + 1 - j, ""));
                    // и сразу за знаком буква: пробел переезжает за знак ("привет ,как" -> "привет, как")
                    if (i + 2 < n && Character.isLetter(text.charAt(i + 2)) && (pc == ',' || pc == ';' || Character.isUpperCase(text.charAt(i + 2)))) edits.add(new Edit(i + 2, 0, " "));
                }
                i += 2;
                continue;
            }
            // нет пробела после знака: запятая перед буквой, точка или ! ? перед заглавной
            if (i > 0 && i + 1 < n && Character.isLetter(text.charAt(i - 1)) && Character.isLetter(text.charAt(i + 1))) {
                char nx = text.charAt(i + 1);
                boolean add = ch == ',' || ch == ';' || ((ch == '.' || ch == '!' || ch == '?') && Character.isUpperCase(nx));
                if (ch == '.' && (i < 2 || !Character.isLetter(text.charAt(i - 2)))) add = false;     // "т.е.": сокращение
                if (add) edits.add(new Edit(i + 1, 0, " "));
            }
            i++;
        }
        return build(text, edits);
    }

    /** Слово в начале текста или предложения (перед ним . ! ? или перевод строки). */
    private static boolean sentenceStart(String t, int i) {
        int k = i - 1;
        while (k >= 0 && (t.charAt(k) == ' ' || t.charAt(k) == '"' || t.charAt(k) == '«' || t.charAt(k) == '(')) k--;
        return k < 0 || ".!?\n".indexOf(t.charAt(k)) >= 0;
    }

    /** Регистр как у набранного: Слово, СЛОВО или слово. */
    private static String caseLike(String typed, String fix) {
        if (typed.length() > 1 && typed.equals(typed.toUpperCase())) return fix.toUpperCase();
        if (Character.isUpperCase(typed.charAt(0))) return Character.toUpperCase(fix.charAt(0)) + fix.substring(1);
        return fix;
    }

    /** Опечатка: самый близкий вариант из LanguageTool и своего словаря, не дальше одной правки. */
    private static String spelling(String orig, List<String> reps, Dict dict) {
        String low = orig.toLowerCase();
        if (low.length() < 2 || !low.matches("[\\p{L}'’-]+")) return null;
        boolean known = dict != null && dict.known(low);
        List<String> cands = new ArrayList<String>(reps);
        if (dict != null) {
            Dict.Result r = dict.suggest(low);
            if (r.best != null) cands.add(r.best);
            if (r.alt1 != null) cands.add(r.alt1);
            if (r.alt2 != null) cands.add(r.alt2);
        }
        String best = null;
        float bestCost = 1.01f;
        for (String cand : cands) {
            if (cand.toLowerCase().equals(low)) continue;
            float d = dist(low, cand.toLowerCase());
            if (d < bestCost) { bestCost = d; best = cand; }
        }
        if (best == null) return null;
        // знакомое клавиатуре слово ("хз", "термукс", свои) трогаем только ради забытого пробела, дефиса,
        // апострофа или ь: "потомучто", "didnt" в словаре есть, но это всё же ошибки
        if ((known || low.length() < 3) && bestCost > 0.5f) return null;      // короткие тоже: "im" -> "I'm" да, "хз" -> "из" нет
        // регистр как у набранного; английское "I" всегда заглавное
        String bl = best.toLowerCase();
        if (bl.equals("i") || bl.startsWith("i'")) return "I" + best.substring(1);
        if (orig.equals(low)) return bl;
        if (Character.isUpperCase(orig.charAt(0))) return Character.toUpperCase(bl.charAt(0)) + bl.substring(1);
        return best;
    }

    /** Цена правки: замена, вставка, удаление, перестановка по 1; забытые пробел, дефис, апостроф, ь и ъ по 0,5. */
    static float dist(String a, String b) {
        int n = a.length(), m = b.length();
        if (Math.abs(n - m) > 3) return 99;
        float[][] d = new float[n + 1][m + 1];
        for (int i = 0; i <= n; i++) d[i][0] = i;
        for (int j = 1; j <= m; j++) d[0][j] = d[0][j - 1] + ins(b.charAt(j - 1));
        for (int i = 1; i <= n; i++) {
            for (int j = 1; j <= m; j++) {
                char ca = a.charAt(i - 1), cb = b.charAt(j - 1);
                float v = Math.min(d[i - 1][j] + 1, d[i][j - 1] + ins(cb));
                v = Math.min(v, d[i - 1][j - 1] + (ca == cb ? 0 : 1));
                if (i > 1 && j > 1 && ca == b.charAt(j - 2) && a.charAt(i - 2) == cb) v = Math.min(v, d[i - 2][j - 2] + 1);
                d[i][j] = v;
            }
        }
        return d[n][m];
    }

    private static float ins(char c) { return c == ' ' || c == '-' || c == '\'' || c == '’' || c == 'ь' || c == 'ъ' ? 0.5f : 1f; }

    private static String letters(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) b.append(s.charAt(i));
        return b.toString();
    }

    private static int num(Object o) { return o instanceof Number ? ((Number) o).intValue() : -1; }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }
}
