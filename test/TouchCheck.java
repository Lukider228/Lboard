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
 * Клавиши под пальцы (Touch) на имитации человека со своей манерой: у каждой клавиши свой постоянный сдвиг
 * (большие пальцы тянутся к середине, всё чуть ниже), плюс обычный разброс. Сначала он набирает learn слов
 * (клавиатура учится на тех, что остались верными), потом сравнивается набор ещё 3000 слов: как попал палец,
 * прицел со словарём, прицел со словарём и его касаниями. И человек без манеры: ему обучение не должно мешать.
 *   bash test/test.sh touch <слова по частоте> [learn]
 */
public class TouchCheck {
    static final float ROW = 1.49f;
    static Layout L;
    static List<Layout.Key> keys = new ArrayList<Layout.Key>();
    static Map<Character, Layout.Key> byChar = new HashMap<Character, Layout.Key>();

    public static void main(String[] a) throws Exception {
        Dict ru = new Dict("ru", Dict.joined(new FileInputStream("/root/phone/lboard/assets/ru.txt"), new FileInputStream("/root/phone/lboard/assets/ru-extra.txt")), Layout.ru().neighbors(), null);
        ru.setMore(WordSet.load(new FileInputStream("/root/phone/lboard/assets/ru-more.txt")));
        L = Layout.ru();
        for (int r = 0; r < 3; r++) for (Layout.Key k : L.rows.get(r)) { keys.add(k); if (k.isLetter()) byChar.put(k.text.charAt(0), k); }
        Map<Character, float[]> cs = new HashMap<Character, float[]>();
        for (Layout.Key k : keys) if (k.isLetter()) cs.put(k.text.charAt(0), new float[] { k.ux, k.row * ROW });
        List<String> words = new ArrayList<String>();
        for (String w : Files.readAllLines(Paths.get(a[0]))) {
            w = w.trim().toLowerCase();
            boolean ok = w.length() >= 2;
            for (int i = 0; i < w.length() && ok; i++) ok = byChar.containsKey(w.charAt(i));
            if (ok) words.add(w);
        }
        int learn = a.length > 1 ? Integer.parseInt(a[1]) : 1500;
        if (a.length > 2) Aim.CLEAR = Float.parseFloat(a[2]);
        System.out.println("порог " + Aim.CLEAR);
        Aim.Prior prior = ru::prefixWeight;
        for (float manner : new float[] { 1f, 0f }) for (float sig : new float[] { 0.22f, 0.3f }) {
            Random who = new Random(3);
            Map<Character, float[]> bias = new HashMap<Character, float[]>();
            float mid = L.units / 2f;
            for (Layout.Key k : keys) if (k.isLetter()) {
                // большие пальцы тянутся к середине и чуть вниз, у каждой клавиши ещё своё
                float bx = (k.ux < mid ? 0.15f : -0.15f) + (float) who.nextGaussian() * 0.12f;
                float by = 0.2f + (float) who.nextGaussian() * 0.1f;
                bias.put(k.text.charAt(0), new float[] { bx * manner, by * manner });
            }
            Touch t = new Touch(null);
            Random rnd = new Random(9);
            for (int i = 0; i < learn; i++) {
                String w = pickWord(words, rnd);
                String[] r = type(w, sig, bias, rnd, prior, null, ru, cs);
                if (r[1].equals(w)) t.learnWord(r[0], w, last[0], last[1], cs);
            }
            int[] g = new int[2], m = new int[2], p = new int[2];
            int n = 3000;
            for (int i = 0; i < n; i++) {
                String w = pickWord(words, rnd);
                long seed = rnd.nextLong();
                count(g, w, type(w, sig, bias, new Random(seed), null, null, ru, cs));
                count(m, w, type(w, sig, bias, new Random(seed), prior, null, ru, cs));
                count(p, w, type(w, sig, bias, new Random(seed), prior, t, ru, cs));
            }
            System.out.printf("%s, разброс %.2f (выучено букв %d): без единой ошибки %.1f%% как попал, %.1f%% с прицелом, %.1f%% под пальцы; после исправления %.1f%%, %.1f%%, %.1f%%%n",
                    manner > 0 ? "со своей манерой" : "без манеры", sig, t.letters(),
                    100.0 * g[0] / n, 100.0 * m[0] / n, 100.0 * p[0] / n, 100.0 * g[1] / n, 100.0 * m[1] / n, 100.0 * p[1] / n);
        }
    }

    static String pickWord(List<String> words, Random rnd) {
        int i = (int) Math.min(words.size() - 1, Math.floor(Math.exp(rnd.nextDouble() * Math.log(words.size() + 1)) - 1));
        return words.get(i);
    }

    static void count(int[] c, String w, String[] r) { if (r[0].equals(w)) c[0]++; if (r[1].equals(w)) c[1]++; }

    static float[][] last;

    /** Набрать слово: [0] как набралось, [1] после автоисправления. В last касания от середин нажатых букв. */
    static String[] type(String w, float sig, Map<Character, float[]> bias, Random rnd, Aim.Prior prior, Touch touch, Dict d, Map<Character, float[]> cs) {
        StringBuilder out = new StringBuilder();
        float[] tx = new float[w.length()], ty = new float[w.length()];
        for (int i = 0; i < w.length(); i++) {
            Layout.Key t = byChar.get(w.charAt(i));
            float[] b = bias.get(w.charAt(i));
            float x = t.ux + b[0] + (float) rnd.nextGaussian() * sig, y = t.row * ROW + b[1] + (float) rnd.nextGaussian() * sig * 1.2f;
            int row = Math.round(y / ROW);
            Layout.Key g = null;
            if (row >= 0 && row <= 2) {
                float bd = Float.MAX_VALUE;
                for (Layout.Key k : L.rows.get(row)) { float dd = Math.abs(x - k.ux) - k.w / 2f; if (dd < bd) { bd = dd; g = k; } }
            }
            if (g == null || !g.isLetter()) { out.append('?'); tx[i] = ty[i] = Float.NaN; continue; }
            Layout.Key pick = g;
            if (prior != null || touch != null) {
                List<Layout.Key> cand = new ArrayList<Layout.Key>();
                for (Layout.Key k : keys) if (k.isLetter() && Math.abs(x - k.ux) < 1.0f && Math.abs(y - k.row * ROW) < ROW) cand.add(k);
                char[] ls = new char[cand.size()];
                float[] dx = new float[cand.size()], dy = new float[cand.size()];
                int gi = -1;
                for (int j = 0; j < cand.size(); j++) {
                    Layout.Key k = cand.get(j);
                    ls[j] = k.text.charAt(0); dx[j] = x - k.ux; dy[j] = y - k.row * ROW;
                    if (k == g) gi = j;
                }
                int p = Aim.pick(out.toString(), ls, dx, dy, cand.size(), gi, (x - g.ux) / g.w, (y - g.row * ROW) / ROW, prior, touch);
                if (p >= 0) pick = cand.get(p);
            }
            out.append(pick.text.charAt(0));
            tx[i] = x - pick.ux; ty[i] = y - pick.row * ROW;
        }
        last = new float[][] { tx, ty };
        String typed = out.toString();
        String fin = typed;
        if (d != null && typed.indexOf('?') < 0) { Dict.Result r = d.suggest(typed, tx, ty, cs); if (r.autoFix && r.best != null) fin = r.best; }
        return new String[] { typed, fin };
    }
}
