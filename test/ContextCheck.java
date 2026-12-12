package dev.lukider.lboard;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Учёт фразы в подсказках: на фразах, которых не было в парах слов (отложенная десятая часть Tatoeba или свои
 * сообщения), сравнивается подбор без предыдущего слова и с ним.
 *   опечатка: в слове одна буква заменена соседней по клавиатуре; верно, если клавиатура сама исправила на него;
 *   дописывание: набраны две первые буквы; верно, если слово есть среди трёх в полосе;
 *   порча: набрано правильное слово целиком, а клавиатура его заменила (так быть не должно).
 *   bash test/test.sh ctx <пары слов> <фразы> [N] [sweep]
 */
public class ContextCheck {
    static final String A = "/root/phone/lboard/assets/";

    public static void main(String[] a) throws Exception {
        String nextFile = a[0], phrases = a[1];
        int max = a.length > 2 ? Integer.parseInt(a[2]) : 4000;
        boolean sweep = a.length > 3 && a[3].equals("sweep");
        Dict d = new Dict("ru", Dict.joined(new FileInputStream(A + "ru.txt"), new FileInputStream(A + "ru-extra.txt")), Layout.ru().neighbors(), null);
        d.setMore(WordSet.load(new FileInputStream(A + "ru-more.txt"))); if (!"0".equals(System.getenv("LEX"))) d.setLexicon(new Lexicon(new java.io.FileInputStream("/root/phone/lboard/assets/ru-forms.bin")));
        Runtime rt = Runtime.getRuntime();
        System.gc(); long m0 = rt.totalMemory() - rt.freeMemory();
        Next nx = new Next(new FileInputStream(nextFile), null);
        System.gc(); long m1 = rt.totalMemory() - rt.freeMemory();
        System.out.println("пары слов в памяти: ~" + ((m1 - m0) >> 20) + " МБ");

        Map<Character, String> near = Layout.ru().neighbors();
        Pattern tok = Pattern.compile("[а-яё]+(?:-[а-яё]+)*");
        List<String[]> cases = new ArrayList<String[]>();
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(phrases), "UTF-8"));
        String line;
        while ((line = r.readLine()) != null && cases.size() < max) {
            for (String part : line.toLowerCase().split("[.!?…;:,()\"«»—–]+")) {
                Matcher m = tok.matcher(part);
                String prev = null;
                while (m.find()) {
                    String w = m.group();
                    if (prev != null && w.length() >= 3 && d.known(w)) cases.add(new String[] { prev, w });
                    prev = w;
                }
            }
        }
        r.close();
        Random rnd = new Random(7);
        List<String[]> typos = new ArrayList<String[]>();
        for (String[] c : cases) {
            String w = c[1];
            for (int tries = 0; tries < 10; tries++) {
                int i = rnd.nextInt(w.length());
                String nb = near.get(w.charAt(i));
                if (nb == null || nb.isEmpty()) continue;
                String t = w.substring(0, i) + nb.charAt(rnd.nextInt(nb.length())) + w.substring(i + 1);
                if (d.known(t)) continue;                 // опечатка дала настоящее слово: тут не поможет ничто
                typos.add(new String[] { c[0], w, t });
                break;
            }
        }
        System.out.println("случаев: " + cases.size() + ", опечаток: " + typos.size());
        if (sweep) {
            for (float k : new float[] { 0.1f, 0.25f, 0.5f, 1f, 2f })
                for (float mx : new float[] { 0.3f, 0.45f, 0.6f, 0.8f }) {
                    Dict.CTX_K = k; Dict.CTX_MAX = mx;
                    System.out.printf("K %.2f, предел %.2f: %s%n", k, mx, run(d, nx, cases, typos, true, false));
                }
            return;
        }
        System.out.println("без фразы: " + run(d, nx, cases, typos, false, true));
        System.out.println("с фразой:  " + run(d, nx, cases, typos, true, true));
    }

    static String run(Dict d, Next nx, List<String[]> cases, List<String[]> typos, boolean ctx, boolean time) {
        int fixed = 0, done = 0, doneN = 0, spoiled = 0;
        long ns = 0, calls = 0;
        for (String[] c : typos) {
            Next.Ctx x = ctx ? nx.ctx(c[0]) : null;
            long t0 = System.nanoTime();
            Dict.Result res = d.suggest(c[2], x);
            ns += System.nanoTime() - t0; calls++;
            if (res.autoFix && c[1].equals(res.best)) fixed++;
        }
        for (String[] c : cases) {
            Next.Ctx x = ctx ? nx.ctx(c[0]) : null;
            String w = c[1];
            if (w.length() >= 4) {
                doneN++;
                long t0 = System.nanoTime();
                Dict.Result res = d.suggest(w.substring(0, 2), x);
                ns += System.nanoTime() - t0; calls++;
                if (w.equals(res.best) || w.equals(res.alt1) || w.equals(res.alt2)) done++;
            }
            Dict.Result res = d.suggest(w, x);
            if (res.autoFix && !w.equals(res.best)) spoiled++;
        }
        return String.format("исправлено опечаток %.1f%%, дописано с двух букв %.1f%%, испорчено верных %d%s",
                100.0 * fixed / typos.size(), 100.0 * done / doneN, spoiled,
                time ? String.format(", подбор в среднем %.2f мс", ns / 1e6 / calls) : "");
    }
}
