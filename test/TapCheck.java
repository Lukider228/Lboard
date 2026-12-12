package dev.lukider.lboard;

import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Автоисправление с касаниями, как на телефоне: середины букв из раскладки (ряд выше клавиши в 1,49 раза,
 * как на этом экране), касания вокруг середины.
 *   TapCheck words <файл>   слова пользователя, набранные точно: что исправилось бы (должны остаться только опечатки)
 *   TapCheck typos          опечатки соседней клавишей у частых слов: сколько исправляется с касанием у края и без касаний
 */
public class TapCheck {
    static final float ROW = 1.49f;

    static Map<Character, float[]> centers(Layout l) {
        Map<Character, float[]> m = new HashMap<Character, float[]>();
        for (List<Layout.Key> r : l.rows) for (Layout.Key k : r) if (k.isLetter()) m.put(k.text.charAt(0), new float[] { k.ux, k.row * ROW });
        return m;
    }

    public static void main(String[] a) throws Exception {
        Dict ru = new Dict("ru", Dict.joined(new FileInputStream("/root/phone/lboard/assets/ru.txt"), new FileInputStream("/root/phone/lboard/assets/ru-extra.txt")), Layout.ru().neighbors(), null);
        ru.setMore(WordSet.load(new FileInputStream("/root/phone/lboard/assets/ru-more.txt"))); if (!"0".equals(System.getenv("LEX"))) ru.setLexicon(new Lexicon(new java.io.FileInputStream("/root/phone/lboard/assets/ru-forms.bin")));
        Map<Character, float[]> cs = centers(Layout.ru());
        Random rnd = new Random(7);
        if (a[0].equals("words")) {
            List<String> words = Files.readAllLines(Paths.get(a[1]));
            int fixed = 0;
            StringBuilder sb = new StringBuilder();
            for (String w : words) {
                if (w.isEmpty() || !cs.keySet().containsAll(chars(w))) continue;
                float[] tx = new float[w.length()], ty = new float[w.length()];
                for (int i = 0; i < w.length(); i++) { tx[i] = (float) rnd.nextGaussian() * 0.17f; ty[i] = (float) rnd.nextGaussian() * 0.2f; }
                Dict.Result r = ru.suggest(w, tx, ty, cs);
                if (r.autoFix) { fixed++; sb.append(w).append(" -> ").append(r.best).append("; "); }
            }
            System.out.println("исправлено " + fixed + " из " + words.size() + ": " + sb);
            return;
        }
        // опечатки: частые слова от 4 букв, одна буква заменена соседней; палец лёг у края в сторону нужной
        List<String> top = Files.readAllLines(Paths.get("/root/phone/lboard/assets/ru.txt"));
        Map<Character, String> near = Layout.ru().neighbors();
        int n = 0, withTap = 0, noTap = 0;
        for (int k = 0; k < 8000 && n < 1500; k++) {
            String w = top.get(k).split(" ")[0];
            if (w.length() < 4 || !cs.keySet().containsAll(chars(w))) continue;
            int i = rnd.nextInt(w.length());
            String nb = near.get(w.charAt(i));
            if (nb == null || nb.isEmpty()) continue;
            char b = nb.charAt(rnd.nextInt(nb.length()));
            String t = w.substring(0, i) + b + w.substring(i + 1);
            if (ru.known(t)) continue;
            n++;
            float[] tx = new float[t.length()], ty = new float[t.length()];
            for (int j = 0; j < t.length(); j++) { tx[j] = (float) rnd.nextGaussian() * 0.17f; ty[j] = (float) rnd.nextGaussian() * 0.2f; }
            float[] cb = cs.get(b), co = cs.get(w.charAt(i));
            float dx = co[0] - cb[0], dy = co[1] - cb[1], len = (float) Math.sqrt(dx * dx + dy * dy);
            float reach = 0.30f + rnd.nextFloat() * 0.18f;          // до края клавиши половина ширины
            tx[i] = dx / len * reach; ty[i] = dy / len * reach * (Math.abs(dy) > 0.1f ? 1.4f : 1f);
            Dict.Result r = ru.suggest(t, tx, ty, cs);
            if (r.autoFix && w.equals(r.best)) withTap++;
            Dict.Result r0 = ru.suggest(t);
            if (r0.autoFix && w.equals(r0.best)) noTap++;
        }
        System.out.printf("опечаток %d: исправлено верно с касанием у края %d (%.0f%%), без касаний %d (%.0f%%)%n",
                n, withTap, 100.0 * withTap / n, noTap, 100.0 * noTap / n);
    }

    static List<Character> chars(String w) { List<Character> l = new ArrayList<Character>(); for (char c : w.toCharArray()) l.add(c); return l; }
}
