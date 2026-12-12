package dev.lukider.lboard;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Словарь одного языка: подсказки и автоисправление.
 *
 * Слова идут по частоте (частотный список из субтитров, MIT, hermitdave/FrequencyWords), поэтому
 * разговорные слова и мат там есть. Опечатка считается дешевле, если промахнулись по соседней
 * клавише: "уде" -> "уже" (д и ж рядом), "чвои" -> "свои" (ч и с рядом).
 * Выученные слова (свои ники, сленг) живут в files/user-<язык>.txt, их автоисправление не трогает.
 */
final class Dict {
    final String lang;
    private final String[] words;                 // по частоте
    private final int[] counts;                   // сколько раз слово встретилось в субтитрах
    private final HashMap<String, Integer> rank = new HashMap<String, Integer>();
    private volatile WordSet more;                // редкие настоящие слова: грузятся позже, отдельно
    private volatile Lexicon lex;                 // все формы слов (только русский): настоящее ли слово, цели для редких форм
    static boolean LEX_ON = true;                 // для проверок: сравнить с полным словарём форм и без него
    private final String[] alpha;                 // по алфавиту, для дописывания
    private final int[] alphaRank;
    private final long[] alphaCum;                // частоты по алфавиту нарастающим итогом: сколько у слов с данным началом
    private final HashMap<Integer, int[]> byLenFirst = new HashMap<Integer, int[]>();  // длина и первая буква -> номера слов
    private final Map<Character, String> near;
    // выученные слова: читаются и из потока подсказок, и из потока клавиатуры без ожидания друг друга
    private final java.util.concurrent.ConcurrentHashMap<String, Integer> user = new java.util.concurrent.ConcurrentHashMap<String, Integer>();
    private static final java.util.concurrent.ExecutorService SAVE = java.util.concurrent.Executors.newSingleThreadExecutor();
    private String memoTyped;                      // последний подбор: поток клавиатуры берёт готовый, а не считает заново
    private Result memo;
    // Куда попал палец на каждой букве набранного (в ширинах клавиши от её середины, NaN: неизвестно) и
    // где середины букв. Заданы только на время подбора.
    private float[] tx, ty;
    private Map<Character, float[]> centers;
    private float simCost = SIMILAR;               // похожие буквы (о/а, и/ы): в коротких словах дороже, там это чаще другое слово
    private final File userFile;

    // Пропущенная или лишняя буква дорогая: в словаре на 45 тысяч слов нет всех форм русских слов,
    // и "опечатки" иначе становились "отпечатками", а "колдуны" "колдуном". Само заменяется только
    // дешёвое: соседняя клавиша, похожая буква, перестановка, лишняя повторная буква, дефис.
    private static final float INS = 0.9f, DEL = 0.9f, DOUBLE = 0.45f, SWAP = 0.6f, NEAR = 0.4f, SIMILAR = 0.5f, HYPHEN = 0.3f;
    private static final String[] SIMILAR_PAIRS = { "её", "иы", "ий", "ьъ", "шщ", "еэ", "ао" };

    Dict(String lang, InputStream in, Map<Character, String> near, File userFile) throws Exception {
        this.lang = lang;
        this.near = near;
        this.userFile = userFile;
        List<String> list = new ArrayList<String>(48000);
        List<Integer> cnt = new ArrayList<Integer>(48000);
        java.util.HashSet<String> seen = new java.util.HashSet<String>(65536);
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"), 65536);
        String line;
        while ((line = r.readLine()) != null) {
            if (line.length() == 0) continue;
            int sp = line.indexOf(' ');                       // "слово число"; старый вид без числа тоже читается
            String w0 = sp < 0 ? line : line.substring(0, sp);
            if (!seen.add(w0)) continue;                       // дополнение не перебивает место слова в основном списке
            list.add(w0);
            int c = 1;
            if (sp > 0) try { c = Integer.parseInt(line.substring(sp + 1).trim()); } catch (NumberFormatException ignored) { }
            cnt.add(c);
        }
        r.close();
        words = list.toArray(new String[0]);
        counts = new int[words.length];
        for (int i = 0; i < counts.length; i++) counts[i] = cnt.get(i);
        int maxLen = 0;
        for (int i = 0; i < words.length; i++) {
            rank.put(words[i], i);
            if (words[i].length() > maxLen) maxLen = words[i].length();
        }
        alpha = words.clone();
        Arrays.sort(alpha);
        alphaRank = new int[alpha.length];
        for (int i = 0; i < alpha.length; i++) alphaRank[i] = rank.get(alpha[i]);
        alphaCum = new long[alpha.length + 1];
        for (int i = 0; i < alpha.length; i++) alphaCum[i + 1] = alphaCum[i] + counts[alphaRank[i]];
        // слова по длине и первой букве: подбор смотрит только подходящие корзины
        HashMap<Integer, ArrayList<Integer>> tmp = new HashMap<Integer, ArrayList<Integer>>();
        for (int i = 0; i < words.length; i++) {
            Integer key = bucket(words[i].length(), words[i].charAt(0));
            ArrayList<Integer> l = tmp.get(key);
            if (l == null) { l = new ArrayList<Integer>(); tmp.put(key, l); }
            l.add(i);
        }
        for (Map.Entry<Integer, ArrayList<Integer>> e : tmp.entrySet()) {
            int[] arr = new int[e.getValue().size()];
            for (int i = 0; i < arr.length; i++) arr[i] = e.getValue().get(i);
            byLenFirst.put(e.getKey(), arr);
        }
        loadUser();
    }

    synchronized void setMore(WordSet m) { more = m; memo = null; }
    synchronized void setLexicon(Lexicon l) { lex = l; memo = null; }

    /** Есть такая форма в полном словаре (без частот). */
    boolean valid(String w) { Lexicon l = lex; return LEX_ON && l != null && l.contains(w); }

    /** Основной список и дополнение современных слов (assets/<язык>-extra.txt) одним потоком: дополнение в конце. */
    static java.io.InputStream joined(java.io.InputStream main, java.io.InputStream extra) {
        if (extra == null) return main;
        return new java.io.SequenceInputStream(new java.io.SequenceInputStream(main, new java.io.ByteArrayInputStream(new byte[] { '\n' })), extra);
    }

    /**
     * Сколько раз встречались слова с этим началом: основной список, редкие и свои (своё слово весит как
     * слово средней частоты). По этому прицел решает спорные касания у края клавиши (`Aim`).
     */
    double prefixWeight(String p) {
        int lo = lower(alpha, p), hi = lower(alpha, p + '\uffff');
        double w = alphaCum[hi] - alphaCum[lo];
        WordSet m = more;
        if (m != null) w += m.prefixCount(p);
        for (Map.Entry<String, Integer> e : user.entrySet()) if (e.getKey().startsWith(p)) w += 400.0 * e.getValue();
        return w;
    }

    private static int lower(String[] a, String key) {
        int lo = 0, hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (a[mid].compareTo(key) < 0) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    /** Сколько раз встречалось слово: из основного списка или из редких; 0, если нигде нет. */
    private long countOf(String w) {
        Integer r = rank.get(w);
        if (r != null) return counts[r];
        WordSet m = more;
        return m == null ? 0 : m.count(w);
    }

    // ── выученные слова ───────────────────────────────────────────────────────

    private void loadUser() {
        if (userFile == null || !userFile.exists()) return;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(userFile), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t > 0) user.put(line.substring(0, t), Integer.parseInt(line.substring(t + 1)));
            }
            r.close();
        } catch (Exception ignored) { }
    }

    /** Запись в фоне: набор не ждёт диска. */
    private void saveUser() {
        if (userFile == null) return;
        final StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : user.entrySet()) sb.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        final File f = userFile;
        SAVE.execute(() -> {
            try {
                FileOutputStream out = new FileOutputStream(f);
                out.write(sb.toString().getBytes("UTF-8"));
                out.close();
            } catch (Exception ignored) { }
        });
    }

    /** Слово оставлено как есть: два раза подряд или после отмены исправления (strong) оно своё. */
    synchronized void learn(String w, boolean strong) {
        String k = w.toLowerCase();
        if (k.length() < 2 || rank.containsKey(k)) return;
        Integer n = user.get(k);
        user.put(k, strong ? Math.max(2, (n == null ? 0 : n) + 2) : (n == null ? 1 : n + 1));
        memo = null;
        saveUser();
    }

    /** Выученное клавиатурой (а не из словаря): его можно забыть. */
    synchronized boolean learned(String w) {
        String k = w.toLowerCase();
        return !rank.containsKey(k) && user.containsKey(k);
    }

    synchronized void dropMemo() { memo = null; }

    synchronized boolean forget(String w) {
        if (user.remove(w.toLowerCase()) == null) return false;
        memo = null;
        saveUser();
        return true;
    }

    /**
     * Похоже ли на слово, а не на опечатку: для тихого запоминания (слово просто оставили как есть).
     * "буквррй": й после согласной в русском и украинском не бывает. Ещё три одинаковые буквы подряд,
     * ь и ъ после гласной или в начале, ы в начале.
     */
    static boolean plausible(String w) {
        String k = w.toLowerCase();
        for (int i = 0; i < k.length(); i++) {
            char c = k.charAt(i), p = i > 0 ? k.charAt(i - 1) : 0;
            if (i >= 2 && c == p && c == k.charAt(i - 2)) return false;
            if (c == 'й' && p != 0 && Character.isLetter(p) && "аеёиоуыэюяіїєь".indexOf(p) < 0) return false;
            if ((c == 'ь' || c == 'ъ') && (p == 0 || !Character.isLetter(p) || "аеёиоуыэюяіїєьъй".indexOf(p) >= 0)) return false;
            if (c == 'ы' && (p == 0 || !Character.isLetter(p))) return false;
        }
        return true;
    }

    /** Настоящее слово: известное, выученное или из списка редких. */
    boolean real(String w) {
        String k = w.toLowerCase();
        if (known(k)) return true;
        WordSet m = more;
        return m != null && m.count(k) > 0;
    }

    boolean known(String w) {
        String k = w.toLowerCase();
        if (rank.containsKey(k)) return true;
        Integer n = user.get(k);
        return n != null && n >= 2;
    }

    private int rankOf(String w) {
        Integer r = rank.get(w);
        if (r != null) return r;
        Integer n = user.get(w);
        return n != null && n >= 2 ? 500 : -1;
    }

    // ── подбор ───────────────────────────────────────────────────────────────

    /** Чем частее слово, тем меньше штраф: ранг 0 -> 0.25, 100 -> 0.5, 10 тыс. -> 1.0. */
    private static float rankPenalty(int r) { return (float) Math.log10(r + 10) * 0.25f; }

    private static Integer bucket(int len, char first) { return (len << 16) | first; }

    private static final class Cand {
        final String w; final float cost; final boolean fix; float score;
        Cand(String w, float score, float cost, boolean fix) { this.w = w; this.score = score; this.cost = cost; this.fix = fix; }
    }

    /** Результат: лучшее слово, ещё два и можно ли заменять набранное само (автоисправление). */
    static final class Result {
        String typed, best, alt1, alt2;
        boolean typedKnown, autoFix;
        boolean invalid, sure;           // слова нет в полном словаре форм; исправление уверенное (одна правка, второго варианта нет)
    }

    Result suggest(String typedRaw) { return suggest(typedRaw, null, null, null, null); }
    Result suggest(String typedRaw, Next.Ctx ctx) { return suggest(typedRaw, null, null, null, ctx); }
    Result suggest(String typedRaw, float[] tx, float[] ty, Map<Character, float[]> centers) { return suggest(typedRaw, tx, ty, centers, null); }

    /**
     * Подбор с местами касаний: промах у края соседней клавиши дешёвый, нажатие в середину почти не опечатка.
     * ctx: что обычно идёт после предыдущего слова фразы (Next.ctx), null без него.
     */
    synchronized Result suggest(String typedRaw, float[] tx, float[] ty, Map<Character, float[]> centers, Next.Ctx ctx) {
        String key = typedRaw + "|" + java.util.Arrays.hashCode(tx) + "|" + java.util.Arrays.hashCode(ty) + "|" + (ctx == null ? "" : ctx.key());
        if (key.equals(memoTyped) && memo != null) return memo;
        this.tx = tx; this.ty = ty; this.centers = centers;
        try {
            Result res = compute(typedRaw, ctx);
            // Касания говорят "палец лёг точно", но такого слова нет вовсе: это ошибка написания, а не промах пальцем
            // ("вдяь", набранное уверенно). Тогда подбор без касаний, и только уверенное исправление (sure).
            if (!res.autoFix && tx != null && res.invalid) {
                this.tx = null; this.ty = null;
                Result r2 = compute(typedRaw, ctx);
                if (r2.autoFix && r2.sure) res = r2;
            }
            memoTyped = key;
            memo = res;
            return res;
        } finally { this.tx = null; this.ty = null; this.centers = null; }
    }

    /**
     * Исправление трогает только последние буквы, а набранное и само кончается окончанием ("максимальна",
     * "майнкрафта", "одноразово", "завершенно"): это скорее форма слова, которой нет в словаре, чем опечатка.
     * Явный промах пальцем у самого края (дешевле 0,36) всё равно исправляется.
     */
    private boolean endingEdit(String t, Cand fix) {
        if (fix.cost < 0.36f) return false;
        String f = fix.w;
        int p = 0, n = Math.min(t.length(), f.length());
        while (p < n && t.charAt(p) == f.charAt(p)) p++;
        if (p < 4 || p < Math.max(t.length(), f.length()) - 3) return false;
        String[][] g = "ru".equals(lang) ? RU : "uk".equals(lang) ? UK : null;
        if (g == null) return false;
        // правка целиком в окончании набранного: "максимальн|а", а не "помо|шь" (там опечатка в основе)
        for (String[] grp : g) for (String e : grp) if (t.endsWith(e) && t.length() - e.length() >= 3 && p >= t.length() - e.length()) return true;
        return false;
    }

    /** Дефис дёшево вставляется только там, где его забывают: -то, -либо, -нибудь, -ка, -таки, кое-, по-, из-за. */
    private static boolean cheapHyphen(String b) {
        int h = b.indexOf('-');
        if (h < 0) return false;
        String head = b.substring(0, h), tail = b.substring(h + 1);
        return tail.equals("то") || tail.equals("либо") || tail.equals("нибудь") || tail.equals("ка") || tail.equals("таки")
                || tail.equals("небудь") || head.equals("кое") || head.equals("по") || head.equals("будь")
                || b.equals("из-за") || b.equals("из-под");
    }

    // Окончания, по которым узнаётся форма знакомого слова. Только имена: у глаголов окончания из частых
    // букв (т, л), и под защиту попадало бы слишком много настоящих опечаток. У существительных и
    // прилагательных окончания свои, общие только ой, ей, ом, ем: "персональне" не форма ни того, ни другого.
    private static final String[][] RU = {
            { "а", "я", "о", "е", "у", "ю", "ы", "и", "ь", "й", "ам", "ям", "ах", "ях", "ами", "ями", "ов", "ев", "ью", "ек", "ок" },
            { "ый", "ий", "ая", "яя", "ое", "ее", "ые", "ие", "ую", "юю", "ого", "его", "ому", "ему", "ых", "их", "ым", "им", "ыми", "ими" },
            { "ой", "ей", "ом", "ем" } };
    // в украинском у прилагательных те же однобуквенные окончания (гарна, гарне, гарні), поэтому одним списком
    private static final String[][] UK = { { "а", "я", "о", "е", "є", "у", "ю", "и", "і", "ї", "ь", "й", "ою", "ею", "єю", "ій", "ий",
            "ої", "ом", "ем", "ам", "ям", "ах", "ях", "ами", "ями", "ів", "їв", "ого", "ому", "их", "іх", "им", "ім", "ими", "іми",
            "ок", "ек", "ові", "еві" } };

    private boolean isWord(String w) {
        if (rank.containsKey(w)) return true;
        Integer n = user.get(w);
        if (n != null && n >= 2) return true;
        WordSet m = more;
        return m != null && m.count(w) > 0;
    }

    /**
     * Форма слова, которой нет в списках целиком: основа от 4 букв, и у неё знакомы хотя бы две формы
     * ("клаве": есть "клав" и "клава"; "шифта": "шифт"; "панелек": "панель", "панели"). Такое не
     * исправляется на похожее другое слово ("лифта", "капелек"). Замер на опечатках частых слов (соседняя
     * клавиша): под защиту попадает 2% из них, а из настоящих редких форм 40%.
     */
    private boolean inflected(String t) {
        if (LEX_ON && lex != null) return lex.contains(t);        // полный словарь форм знает точно, догадки не нужны
        String[][] g = "ru".equals(lang) ? RU : "uk".equals(lang) ? UK : null;
        if (g == null) return false;
        for (int c = 0; c < g.length; c++) {
            for (String e : g[c]) {
                if (!t.endsWith(e) || t.length() - e.length() < 4) continue;
                String stem = t.substring(0, t.length() - e.length());
                boolean both = c == g.length - 1;             // общее окончание (или язык без деления): сверяем со всеми
                int fam = c != 1 || g.length == 1 ? (isWord(stem) ? 1 : 0) : 0;   // голая основа: "шифт", "клав"
                for (int k = 0; k < g.length && fam < 2; k++) {
                    if (!both && k != c) continue;
                    for (String e2 : g[k]) if (fam < 2 && !e2.equals(e) && isWord(stem + e2)) fam++;   // само набранное не в счёт
                }
                if (fam >= 2) return true;
            }
        }
        return false;
    }

    // Учёт фразы (11.12). Оценка варианта: цена опечатки + 0,25 за каждый порядок редкости слова. Слово, которое
    // часто идёт после предыдущего, дешевле на 0,25 * lg(1 + K * доля * (место + 10)): это вероятность по паре
    // слов, смешанная с общей частотой (место слова ~ обратная частота). Не больше CTX_MAX, чтобы пара не
    // перебивала явную опечатку. K и предел подобраны проверкой ContextCheck на отложенных фразах.
    static float CTX_K = 1f, CTX_MAX = 0.6f;

    private float ctxBonus(Next.Ctx ctx, String w) {
        float sh = ctx.share(w);
        if (sh <= 0) return 0;
        int r = rankOf(w);
        if (r < 0) r = 45000;
        return Math.min(CTX_MAX, 0.25f * (float) Math.log10(1 + CTX_K * sh * (r + 10)));
    }

    /** Форма под прошлое слово: подходящие формы с тем же началом дописываются и поднимаются, неподходящие чуть ниже. */
    static float FORM_BONUS = 0.45f, FORM_MISS = 0.15f;
    volatile boolean formsOn = true;                      // настройка "Формы слов под соседние"

    private void forms(String t, String prev, List<Cand> out) {
        String need = formsOn && "ru".equals(lang) ? Forms.need(prev) : null;
        if (need == null || t.length() < 2) return;
        Forms.Known k = this::known;
        // лучшие по частоте подходящие формы, которых в списке ещё нет (по общей частоте они могли не попасть в тройку)
        int lo = lower(t), seen = 0;
        int[] best = { -1, -1 };
        for (int i = lo; i < alpha.length && alpha[i].startsWith(t) && seen < 4000; i++, seen++) {
            if (alpha[i].length() == t.length() || Forms.fit(need, prev, alpha[i], k) <= 0) continue;
            int r = alphaRank[i];
            if (best[0] < 0 || r < alphaRank[best[0]]) { best[1] = best[0]; best[0] = i; }
            else if (best[1] < 0 || r < alphaRank[best[1]]) best[1] = i;
        }
        for (int b : best) {
            if (b < 0) continue;
            boolean have = false;
            for (int j = out.size() - 1; j >= 0; j--) {
                Cand c = out.get(j);
                if (!c.w.equals(alpha[b])) continue;
                if (c.fix) out.remove(j); else have = true;          // было исправлением (дорогим): это дописывание формы
            }
            if (!have) out.add(new Cand(alpha[b], 0.55f + rankPenalty(alphaRank[b]) + 0.04f * (alpha[b].length() - t.length()), 0, false));
        }
        boolean any = false;
        for (Cand c : out) {
            if (c.fix && c.cost > 0.3f) continue;          // явные исправления опечаток не трогаем
            int f = Forms.fit(need, prev, c.w, k);
            if (f > 0) { c.score -= FORM_BONUS; if (!c.fix) any = true; }
            else if (f < 0) c.score += FORM_MISS;
        }
        // есть подходящая форма набранного: похожее слово с другим началом ("сам" к "мам") уступает ей
        if (any) for (Cand c : out) if (c.fix && !c.w.startsWith(t) && Forms.fit(need, prev, c.w, k) == 0) c.score += FORM_MISS;
    }

    private Result compute(String typedRaw, Next.Ctx ctx) {
        Result res = new Result();
        res.typed = typedRaw;
        String t = typedRaw.toLowerCase();
        simCost = t.length() <= 5 ? 0.7f : SIMILAR;          // "фоны" не "фаны": в коротком слове гласная меняет само слово
        res.typedKnown = known(t);
        List<Cand> out = new ArrayList<Cand>();
        completions(t, out);
        corrections(t, out);
        if (ctx != null) {
            // то, что обычно идёт после прошлого слова, дописывается, даже если по общей частоте не в первой тройке
            for (String w : ctx.w) {
                if (w.length() <= t.length() || !w.startsWith(t)) continue;
                boolean have = false;
                for (Cand c : out) if (c.w.equals(w)) { have = true; break; }
                if (have) continue;
                int r = rankOf(w);
                if (r < 0) continue;
                out.add(new Cand(w, 0.55f + rankPenalty(r) + 0.04f * (w.length() - t.length()), 0, false));
            }
            for (Cand c : out) c.score -= ctxBonus(ctx, c.w);
            forms(t, ctx.prev, out);
        }
        out.sort((a, b) -> Float.compare(a.score, b.score));
        List<String> picked = new ArrayList<String>();
        Cand fix = null, done = null;
        for (Cand c : out) {
            if (c.w.equals(t) || picked.contains(c.w)) continue;
            if (fix == null && c.fix) fix = c;
            if (done == null && !c.fix) done = c;
            picked.add(c.w);
            if (picked.size() >= 4) break;
        }
        // недописанное слово ("прив" -> "привет") не исправляем на короткое ("при")
        boolean beatsCompletion = done == null || fix == null || fix.score < done.score;
        // Настоящее редкое слово ("вводе") не исправляем на похожее частое ("воде"), если это не явная
        // опечатка. Опечатка: та же длина (соседняя клавиша, похожая буква, перестановка) или дефис, и
        // правильное слово хотя бы в 50 раз частее ("помошь", "recieve"). Пропуск или лишняя буква: в 2000 раз.
        boolean realWord = false;
        WordSet m = more;
        if (!res.typedKnown && fix != null && m != null) {
            int typedCount = m.count(t);
            if (typedCount > 0) {
                boolean typo = fix.w.length() == t.length() || fix.cost <= HYPHEN;
                realWord = countOf(fix.w) < (long) typedCount * (typo ? 50 : 2000);
            }
        }
        if (realWord) res.typedKnown = true;
        if (!res.typedKnown && fix != null && inflected(t)) res.typedKnown = true;
        // полный словарь форм говорит, что такого слова нет: догадки "это форма незнакомого слова" не нужны
        boolean invalid = LEX_ON && lex != null && Lexicon.encode(t) != null && !lex.contains(t);
        // (только для замены той же длины: "толькь"; отрезанное или дописанное окончание бывает у новых слов: "предпросмотре")
        res.invalid = invalid;
        if (!res.typedKnown && fix != null && !(invalid && fix.w.length() == t.length()) && endingEdit(t, fix)) res.typedKnown = true;
        // Забытый пробел ("самолетлетит", "приветкак"): слова такого нет, а режется на два известных частых.
        // Дешёвая опечатка одного слова важнее (её исправление вероятнее), иначе пара и есть исправление.
        String split = !res.typedKnown ? split(t) : null;
        String ne = notApart(t);                                   // "незнаю", "немогу": "не" с глаголом пишется отдельно
        if (ne != null) { split = ne; fix = null; }
        // разрез побеждает опечатку, только если пара намного частее ("вдом" -> "в дом", а не "ядом";
        // "искходит" -> "исходит", а не "иск ходит")
        if (split != null && fix != null && fix.cost <= limit(t.length()) && rankOf(fix.w) <= splitRank * 10L) split = null;
        // Невозможное сочетание букв ("вдяь": ь после гласной) словом быть не может: тут допустима и вторая промашка
        float lim = limit(t.length()) * (plausible(t) ? 1f : 1.7f);
        // Двухбуквенное незнакомое ("жа"): только явный промах по соседней клавише, видно по касанию, на частое слово
        // у двухбуквенного решает касание: берётся самый дешёвый по цене правки, а не самый частый ("жа": "за", не "да")
        Cand cheap2 = null;
        if (t.length() == 2 && tx != null) for (Cand c : out) if (c.fix && c.w.length() == 2 && !c.w.equals(t) && (cheap2 == null || c.cost < cheap2.cost)) cheap2 = c;
        boolean two = t.length() == 2 && !res.typedKnown && cheap2 != null && cheap2.cost <= (invalid ? 0.45f : 0.35f) && rankOf(cheap2.w) >= 0 && rankOf(cheap2.w) < 300
                && clearlyBest(out, cheap2, t);
        if (two) fix = cheap2;
        // Слова нет и в полном словаре форм: это точно опечатка. Единственный вариант в одну правку (любая буква,
        // лишняя, пропущенная, перестановка) исправляется, даже если промах не по соседней клавише ("бульшой",
        // "сломався", "какждого"). Второй вариант в одну правку должен быть заметно хуже, иначе не угадываем.
        boolean sure = false;
        // лишняя или пропущенная буква только в длинном слове (от 7): в коротком так легко съесть сленг ("гборда" -> "горда")
        if (!two && split == null && !res.typedKnown && fix != null && fix.cost > lim && invalid && edits(t, fix.w) == 1 && beatsCompletion
                && (fix.w.length() == t.length() ? t.length() >= 4 : t.length() >= 7)) {
            sure = true;
            for (Cand c : out) if (c != fix && c.fix && !c.w.equals(fix.w) && edits(t, c.w) == 1 && c.score < fix.score + SURE_MARGIN) { sure = false; break; }
        }
        // Два промаха по соседним клавишам в слове, которого нет ("яжвка" -> "языка"): если других вариантов в две
        // правки нет, а слово частое, это оно.
        if (!sure && !two && split == null && !res.typedKnown && fix != null && fix.cost > lim && invalid && beatsCompletion
                && t.length() >= 5 && fix.w.length() == t.length() && fix.cost <= 0.85f && rankOf(fix.w) >= 0 && rankOf(fix.w) < 20000
                && edits(t, fix.w) == 2) {
            sure = true;
            for (Cand c : out) if (c != fix && c.fix && !c.w.equals(fix.w) && edits(t, c.w) <= 2 && c.score < fix.score + SURE_MARGIN) { sure = false; break; }
        }
        res.sure = sure || (fix != null && invalid && !plausible(t) && fix.cost <= lim);
        if (split != null) {
            res.autoFix = true;
            res.best = split;
        } else if (two) {
            res.autoFix = true;
            res.best = fix.w;
            picked.remove(fix.w);
        } else if (sure || !res.typedKnown && fix != null && t.length() >= 3 && (rankOf(fix.w) < 30000 || fix.cost <= 0.45f || invalid) && fix.cost <= lim && beatsCompletion) {
            res.autoFix = true;
            res.best = fix.w;
            picked.remove(fix.w);
        } else if (res.typedKnown) {
            res.best = t;
        } else if (!picked.isEmpty()) {
            res.best = null;              // показываем набранное как есть, варианты рядом
        }
        if (picked.size() > 0) res.alt1 = picked.get(0);
        if (picked.size() > 1) res.alt2 = picked.get(1);
        res.best = res.best == null ? null : caseLike(typedRaw, res.best);
        res.alt1 = res.alt1 == null ? null : caseLike(typedRaw, res.alt1);
        res.alt2 = res.alt2 == null ? null : caseLike(typedRaw, res.alt2);
        return res;
    }

    static float SURE_MARGIN = 0.5f;

    /** Сколько правок (замена, лишняя, пропущенная, перестановка соседних) между словами, до 3. */
    static int edits(String a, String b) {
        int n = a.length(), m = b.length();
        if (Math.abs(n - m) > 2) return 3;
        int[][] d = new int[n + 1][m + 1];
        for (int i = 0; i <= n; i++) d[i][0] = i;
        for (int j = 0; j <= m; j++) d[0][j] = j;
        for (int i = 1; i <= n; i++) for (int j = 1; j <= m; j++) {
            int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
            int v = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + c);
            if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) v = Math.min(v, d[i - 2][j - 2] + 1);
            d[i][j] = v;
        }
        return Math.min(3, d[n][m]);
    }

    /** Второй по цене вариант исправления заметно дороже: "жа" ровно между "за" и "да" не трогаем. */
    private static boolean clearlyBest(List<Cand> out, Cand fix, String t) {
        for (Cand c : out) if (c != fix && c.fix && !c.w.equals(t) && c.w.length() == t.length() && c.cost < fix.cost + 0.15f) return false;
        return true;
    }

    /**
     * "не" с глаголом слитно: "незнаю", "немогу", "нехочу" -> "не знаю". Глагол частый (первые 3000) и выглядит
     * глаголом по окончанию; слитное слово незнакомо или редкое (в субтитрах "незнаю" встречается, но после 15 тыс.).
     * "немного", "неделю", "нельзя" частые сами и не трогаются. Отказался дважды: слово выучено, не трогаем.
     */
    String notApart(String t) {
        if (!t.startsWith("не") || t.length() < 5 || !"ru".equals(lang)) return null;
        Integer u = user.get(t);
        if (u != null && u >= 2) return null;
        int rt = rankOf(t);
        if (rt >= 0 && rt < 15000) return null;
        String v = t.substring(2);
        int rv = rankOf(v);
        if (rv < 0 || rv >= 3000 || !verbLike(v)) return null;
        return "не " + v;
    }

    private static final String[] VERB_ENDS = { "ю", "у", "ешь", "ет", "ем", "ете", "ют", "ут", "ишь", "ит", "им", "ите", "ят", "ат",
            "л", "ла", "ло", "ли", "ть", "ться", "лся", "лась", "лись", "ешься", "ется", "ются", "утся" };

    private static boolean verbLike(String v) {
        for (String e : VERB_ENDS) if (v.endsWith(e)) return true;
        return false;
    }

    // Короткие слова, которые часто прилипают к соседу. Не берутся двухбуквенные приставки (на, по, за, до, от,
    // из, не): "накинь" это не "на кинь", а "непривычки" не "не привычки". Проверено на всех словах пользователя.
    private static final java.util.Set<String> SHORT_LEFT = new java.util.HashSet<String>(java.util.Arrays.asList(
            "в", "с", "к", "у", "о", "и", "а", "я", "ж", "ты", "мы", "вы", "он", "да", "ну", "уж", "же", "то",
            "і", "й", "з", "ми", "ви", "ти", "та", "ну", "a", "i"));
    private static final java.util.Set<String> SHORT_RIGHT = new java.util.HashSet<String>(java.util.Arrays.asList(
            "бы", "же", "ли", "ну", "ты", "мы", "вы", "он", "да", "уж", "то", "б", "ж", "ти", "ми", "ви"));

    /**
     * Слитное набранное ("самолетлетит", "хотябы") режется на два известных частых слова. Не режется настоящее
     * слово, даже редкое, и форма знакомого ("пробелом" не "про белом", "внезапность" не "внезапно сть"). Части
     * от трёх букв, короче только из списков выше; обе в первых 15 тыс. по частоте.
     */
    private int splitRank;

    String split(String t) {
        int n = t.length();
        if (n < 4 || inflected(t)) return null;
        // известное слово не режется; из редкого списка (там и опечатки субтитров: "хотябы") только на очень частые
        Integer u = user.get(t);
        if (rank.containsKey(t) || (u != null && u >= 2)) return null;
        WordSet m = more;
        int cap = m != null && m.count(t) > 0 ? 1000 : 15000;
        String best = null;
        int bestRank = Integer.MAX_VALUE;
        for (int i = 1; i < n; i++) {
            String a = t.substring(0, i), b = t.substring(i);
            if ((a.length() < 3 && !SHORT_LEFT.contains(a)) || (b.length() < 3 && !SHORT_RIGHT.contains(b))) continue;
            int ra = rankOf(a), rb = rankOf(b);
            if (ra < 0 || rb < 0) continue;
            int worst = Math.max(ra, rb);
            int shortest = Math.min(a.length(), b.length());
            if (shortest == 3 && worst >= 3000) continue;            // трёхбуквенная часть только из частых ("кин ого" нет)
            if (worst < cap && worst < bestRank) { bestRank = worst; best = a + " " + b; }
        }
        splitRank = bestRank;
        return best;
    }

    /** Сколько может стоить опечатка, чтобы её исправить самому: до 8 букв одна дешёвая или две соседние. */
    private static float limit(int len) {
        if (len <= 3) return 0.45f;                            // трёхбуквенных сокращений много ("ибп", "впс"): только явный промах
        if (len <= 5) return 0.6f;
        if (len <= 8) return 0.85f;
        return 1.0f;
    }

    /** Дописывание: слова, которые начинаются с набранного, лучшие по частоте. */
    private void completions(String t, List<Cand> out) {
        int lo = lower(t);
        int seen = 0;
        int[] best = { -1, -1, -1 };
        for (int i = lo; i < alpha.length && alpha[i].startsWith(t) && seen < 4000; i++, seen++) {
            if (alpha[i].length() == t.length()) continue;
            int r = alphaRank[i];
            for (int j = 0; j < 3; j++) {
                if (best[j] < 0 || r < alphaRank[best[j]]) {
                    for (int k = 2; k > j; k--) best[k] = best[k - 1];
                    best[j] = i;
                    break;
                }
            }
        }
        for (int b : best) if (b >= 0) out.add(new Cand(alpha[b], 0.55f + rankPenalty(alphaRank[b]) + 0.04f * (alpha[b].length() - t.length()), 0, false));
        for (Map.Entry<String, Integer> e : user.entrySet()) {
            if (e.getValue() >= 2 && e.getKey().startsWith(t) && e.getKey().length() > t.length()) out.add(new Cand(e.getKey(), 0.7f, 0, false));
        }
    }

    private int lower(String t) {
        int lo = 0, hi = alpha.length;
        while (lo < hi) { int m = (lo + hi) >>> 1; if (alpha[m].compareTo(t) < 0) lo = m + 1; else hi = m; }
        return lo;
    }

    /** Исправления: слова той же длины плюс-минус одна буква, с ценой опечатки. */
    private void corrections(String t, List<Cand> out) {
        int n = t.length();
        if (n < 2) return;
        float max = n <= 3 ? 0.9f : n <= 5 ? 1.0f : n <= 8 ? 1.3f : 1.6f;
        // первая буква та же, соседняя, похожая или переставлена со второй
        char f = t.charAt(0);
        StringBuilder firsts = new StringBuilder().append(f);
        String fNear = near.get(f);
        if (fNear != null) firsts.append(fNear);
        for (String pair : SIMILAR_PAIRS) if (pair.indexOf(f) >= 0) firsts.append(pair);
        firsts.append(t.charAt(1));
        for (int len = Math.max(1, n - 1); len <= n + 1; len++) {
            for (int fi = 0; fi < firsts.length(); fi++) {
                char g = firsts.charAt(fi);
                if (firsts.indexOf(String.valueOf(g)) != fi) continue;     // повтор буквы в списке
                int[] arr = byLenFirst.get(bucket(len, g));
                if (arr == null) continue;
                for (int idx : arr) {
                    float d = dist(t, words[idx], max);
                    if (d <= max) out.add(new Cand(words[idx], d + rankPenalty(idx), d, true));
                }
            }
        }
        // Редкие настоящие слова тоже годятся в исправления ("печатпю" -> "печатаю"), но только за одну
        // опечатку: соседняя клавиша, похожая буква, перестановка, лишняя повторная, а в длинных и пропуск.
        WordSet m = more;
        if (m == null || n < 4) return;
        float cheap = Math.min(max, n >= 7 ? 0.9f : 0.6f);    // в длинном слове годится и пропущенная буква ("персональне")
        int lastCount = counts.length > 0 ? Math.max(1, counts[counts.length - 1]) : 1;
        for (int len = n - 1; len <= n + 1; len++) {
            for (int fi = 0; fi < firsts.length(); fi++) {
                char g = firsts.charAt(fi);
                if (firsts.indexOf(String.valueOf(g)) != fi) continue;
                int[] arr = m.bucket(len, g);
                if (arr == null) continue;
                for (int idx : arr) {
                    if (!oneEdit(t, m.chars, m.start[idx], len)) continue;      // быстрый отсев до точного подсчёта
                    float d = distAt(t, m.chars, m.start[idx], len, cheap);
                    if (d > cheap) continue;
                    // место по частоте, как если бы слово стояло в основном списке дальше его конца
                    int r = (int) Math.min(5_000_000L, (long) words.length * lastCount / Math.max(1, m.countAt(idx)));
                    out.add(new Cand(m.word(idx), d + rankPenalty(r) + 0.15f, d, true));
                }
            }
        }
        lexCandidates(t, out, cheap);
    }

    /**
     * Формы из полного словаря, которых нет в частотных списках ("доптсывает" -> "дописывает"): только одна правка
     * (замена, лишняя, пропущенная, перестановка), цена как у редкого слова. Перебор всех вариантов в одну правку
     * и проверка каждого по словарю: ~70 проверок на букву, каждая в пределах микросекунд.
     */
    private void lexCandidates(String t, List<Cand> out, float cheap) {
        Lexicon l = lex;
        int n = t.length();
        if (!LEX_ON || l == null || n < 4) return;
        byte[] e = Lexicon.encode(t);
        if (e == null) return;
        java.util.HashSet<String> have = new java.util.HashSet<String>();
        for (Cand c : out) have.add(c.w);
        byte[] w = new byte[n + 1];
        int letters = Lexicon.ABC.length() - 1;                 // без дефиса
        StringBuilder sb = new StringBuilder();
        for (int kind = 0; kind < 4; kind++) {
            int positions = kind == 1 ? n + 1 : kind == 3 ? n - 1 : n;
            for (int i = 0; i < positions; i++) {
                int tries = kind == 0 || kind == 1 ? letters : 1;
                for (int k = 1; k <= tries; k++) {
                    int len;
                    if (kind == 0) {                                   // замена
                        if (e[i] == k) continue;
                        System.arraycopy(e, 0, w, 0, n); w[i] = (byte) k; len = n;
                    } else if (kind == 1) {                            // пропущенная буква
                        System.arraycopy(e, 0, w, 0, i); w[i] = (byte) k; System.arraycopy(e, i, w, i + 1, n - i); len = n + 1;
                    } else if (kind == 2) {                            // лишняя буква
                        System.arraycopy(e, 0, w, 0, i); System.arraycopy(e, i + 1, w, i, n - i - 1); len = n - 1;
                    } else {                                           // перестановка соседних
                        if (e[i] == e[i + 1]) continue;
                        System.arraycopy(e, 0, w, 0, n); w[i] = e[i + 1]; w[i + 1] = e[i]; len = n;
                    }
                    if (!l.contains(w, len)) continue;
                    sb.setLength(0);
                    for (int j = 0; j < len; j++) sb.append(Lexicon.ABC.charAt(w[j] - 1));
                    String cand = sb.toString();
                    if (!have.add(cand)) continue;
                    float d = dist(t, cand, cheap);
                    if (d > cheap) continue;
                    out.add(new Cand(cand, d + rankPenalty(LEX_RANK) + 0.2f, d, true));
                }
            }
        }
    }

    /** Место по частоте для формы, которой нет в частотных списках: дальше их конца. */
    static final int LEX_RANK = 400_000;

    private static boolean similar(char a, char b) {
        for (String p : SIMILAR_PAIRS) if (p.indexOf(a) >= 0 && p.indexOf(b) >= 0) return true;
        return false;
    }

    private float sub(char a, char b, int at) {
        if (a == b) return 0;
        String n = near.get(a);
        if (n != null && n.indexOf(b) >= 0) {
            float c = touchCost(a, b, at);
            if (!Float.isNaN(c)) return similar(a, b) ? Math.min(c, simCost) : c;
            return NEAR;
        }
        if (similar(a, b)) return simCost;
        return 1f;
    }

    private static final float SX = 0.4f, SY = 0.7f;    // разброс касаний вокруг середины клавиши, в ширинах клавиши

    /**
     * Цена "хотел b, попал в a" по месту касания. Касания ложатся вокруг середины нужной клавиши (по высоте
     * шире, чем по ширине), поэтому сравнивается, насколько касание правдоподобнее для b, чем для a:
     * у самой границы поровну (0,2), из середины a почти невозможно (0,8 и дороже). NaN: касания не знаем.
     */
    private float touchCost(char a, char b, int at) {
        float[] x = tx, y = ty;
        Map<Character, float[]> cs = centers;
        if (x == null || y == null || cs == null || at < 0 || at >= x.length || at >= y.length || Float.isNaN(x[at])) return Float.NaN;
        float[] ca = cs.get(a), cb = cs.get(b);
        if (ca == null || cb == null) return Float.NaN;
        float dax = x[at], day = y[at], dbx = ca[0] + x[at] - cb[0], dby = ca[1] + y[at] - cb[1];
        float delta = ((dbx * dbx - dax * dax) / (SX * SX) + (dby * dby - day * day) / (SY * SY)) / 2f;
        return Math.max(0.2f, Math.min(1f, 0.2f + 0.2f * delta));
    }

    private final float[][] d = new float[40][40];
    private final char[] tmp = new char[40];

    /**
     * Похоже ли слово из массива на набранное с точностью до одной правки: та же длина и не больше
     * двух несовпадений (замена или перестановка) или длина на одну больше/меньше и всё остальное совпадает.
     */
    private static boolean oneEdit(String t, char[] arr, int off, int m) {
        int n = t.length();
        if (m == n) {
            int diff = 0;
            for (int i = 0; i < n; i++) if (t.charAt(i) != arr[off + i] && ++diff > 2) return false;
            return true;
        }
        int p = 0, mn = Math.min(n, m);
        while (p < mn && t.charAt(p) == arr[off + p]) p++;
        int q = 0;
        while (q < mn - p && t.charAt(n - 1 - q) == arr[off + m - 1 - q]) q++;
        return p + q >= mn;
    }

    /** То же, что dist, для слова внутри общего массива букв (редкие слова). */
    private float distAt(String a, char[] arr, int off, int len, float max) {
        if (len >= 39) return 99;
        System.arraycopy(arr, off, tmp, 0, len);
        return dist(a, new String(tmp, 0, len), max);
    }

    /** Цена опечатки: Дамерау-Левенштейн с весами, соседняя клавиша дешевле, обрыв по пределу. */
    private float dist(String a, String b, float max) {
        int n = a.length(), m = b.length();
        if (n >= 39 || m >= 39) return 99;
        d[0][0] = 0;
        float hy = cheapHyphen(b) ? HYPHEN : INS;              // забытый дефис дёшев только в "что-то", "из-за" и подобных
        for (int j = 1; j <= m; j++) d[0][j] = d[0][j - 1] + (b.charAt(j - 1) == '\'' ? HYPHEN : b.charAt(j - 1) == '-' ? hy : INS);
        for (int i = 1; i <= n; i++) {
            d[i][0] = i * DEL;
            float rowMin = d[i][0];
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                char cb = b.charAt(j - 1);
                float del = (i > 1 && a.charAt(i - 2) == ca) ? DOUBLE : DEL;   // лишняя повторная буква
                float ins = cb == '\'' ? HYPHEN : cb == '-' ? hy : INS;            // "изза" -> "из-за"
                float v = Math.min(d[i - 1][j] + del, d[i][j - 1] + ins);
                v = Math.min(v, d[i - 1][j - 1] + sub(ca, cb, i - 1));
                if (i > 1 && j > 1 && ca == b.charAt(j - 2) && a.charAt(i - 2) == cb) v = Math.min(v, d[i - 2][j - 2] + SWAP);
                d[i][j] = v;
                if (v < rowMin) rowMin = v;
            }
            if (rowMin > max) return 99;
        }
        return d[n][m];
    }

    /** Регистр как у набранного: "Уде" -> "Уже", "УДЕ" -> "УЖЕ". */
    static String caseLike(String typed, String w) {
        if (typed.length() == 0) return w;
        boolean allUp = typed.length() > 1;
        for (int i = 0; i < typed.length(); i++) if (Character.isLetter(typed.charAt(i)) && !Character.isUpperCase(typed.charAt(i))) { allUp = false; break; }
        if (allUp) return w.toUpperCase();
        if (Character.isUpperCase(typed.charAt(0))) return Character.toUpperCase(w.charAt(0)) + w.substring(1);
        return w;
    }
}
