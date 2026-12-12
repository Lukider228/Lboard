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
 * Прицел по клавишам на имитации набора: касания вокруг середин букв с разбросом, как у пальца.
 * Сравнивается "куда попал палец" и прицел со словарём: сколько слов набрано без единой ошибки
 * (до автоисправления и после него), и не мешает ли прицел словам, которых нет в словаре.
 *   AimCheck <слова пользователя по частоте> <его незнакомые словарю слова>
 */
public class AimCheck {
    static final float ROW = 1.49f;
    static Layout L;
    static List<Layout.Key> keys = new ArrayList<Layout.Key>();
    static Map<Character, Layout.Key> byChar = new HashMap<Character, Layout.Key>();

    public static void main(String[] a) throws Exception {
        final Dict ru = new Dict("ru", Dict.joined(new FileInputStream("/root/phone/lboard/assets/ru.txt"), new FileInputStream("/root/phone/lboard/assets/ru-extra.txt")), Layout.ru().neighbors(), null);
        ru.setMore(WordSet.load(new FileInputStream("/root/phone/lboard/assets/ru-more.txt"))); if (!"0".equals(System.getenv("LEX"))) ru.setLexicon(new Lexicon(new java.io.FileInputStream("/root/phone/lboard/assets/ru-forms.bin")));
        L = Layout.ru();
        for (int r = 0; r < 3; r++) for (Layout.Key k : L.rows.get(r)) { keys.add(k); if (k.isLetter()) byChar.put(k.text.charAt(0), k); }
        Map<Character, float[]> cs = new HashMap<Character, float[]>();
        for (Layout.Key k : keys) if (k.isLetter()) cs.put(k.text.charAt(0), new float[] { k.ux, k.row * ROW });
        List<String> owner = clean(Files.readAllLines(Paths.get(a[0])));
        List<String> unk = clean(Files.readAllLines(Paths.get(a[1])));
        Aim.Prior prior = ru::prefixWeight;
        if (a.length > 3 && a[3].equals("sweep")) { sweep(owner, unk, prior, cs); return; }
        float[][] cfg = { { 0.22f, 0f }, { 0.3f, 0f }, { 0.3f, 0.25f } };
        int words = a.length > 2 ? Integer.parseInt(a[2]) : 2500;
        for (float[] cf : cfg) { float sig = cf[0], bias = cf[1];
            Random rnd = new Random(11);
            int[] geo = new int[3], aim = new int[3];
            int n = 0;
            for (int t = 0; t < words; t++) {
                // слова пользователя с частотой как у него: по Ципфу от места в списке
                int i = (int) Math.min(owner.size() - 1, Math.floor(Math.exp(rnd.nextDouble() * Math.log(owner.size() + 1)) - 1));
                String w = owner.get(i);
                long seed = rnd.nextLong();
                count(geo, w, type(w, false, sig, bias, new Random(seed), null, ru, cs));
                count(aim, w, type(w, true, sig, bias, new Random(seed), prior, ru, cs));
                n++;
            }
            int ug = 0, ua = 0, un = 0;
            for (int rep = 0; rep < 3; rep++) for (String w : unk) {
                long seed = rnd.nextLong();
                if (type(w, false, sig, bias, new Random(seed), null, null, cs)[0].equals(w)) ug++;
                if (type(w, true, sig, bias, new Random(seed), prior, null, cs)[0].equals(w)) ua++;
                un++;
            }
            System.out.printf("разброс %.2f, ниже на %.1f: без ошибки как попал %.1f%% -> с прицелом %.1f%%; после исправления %.1f%% -> %.1f%%; незнакомые словарю %.1f%% -> %.1f%%%n",
                sig, bias, 100.0 * geo[0] / n, 100.0 * aim[0] / n, 100.0 * geo[1] / n, 100.0 * aim[1] / n, 100.0 * ug / un, 100.0 * ua / un);
        }
    }

    /** Подбор параметров прицела: только как набралось, без автоисправления (быстро). */
    static void sweep(List<String> owner, List<String> unk, Aim.Prior prior, Map<Character, float[]> cs) {
        float[][] set = { { 0.5f, 0.25f, 0.30f, 0.36f }, { 0.7f, 0.25f, 0.30f, 0.36f }, { 0.5f, 0.15f, 0.30f, 0.36f }, { 0.7f, 0.15f, 0.30f, 0.36f },
                          { 0.5f, 0.0f, 0.30f, 0.36f }, { 0.35f, 0.15f, 0.30f, 0.36f }, { 0.5f, 0.15f, 0.25f, 0.30f }, { 1.0f, 0.15f, 0.30f, 0.36f } };
        for (float[] p : set) {
            Aim.BETA = p[0]; Aim.CORE = p[1]; Aim.SX = p[2]; Aim.SY = p[3];
            StringBuilder line = new StringBuilder(String.format("вес %.2f, середина %.2f, разброс %.2f/%.2f:", p[0], p[1], p[2], p[3]));
            for (float sig : new float[] { 0.22f, 0.3f }) {
                Random rnd = new Random(5);
                int g = 0, m = 0, n = 0, ug = 0, um = 0, un = 0;
                for (int t = 0; t < 4000; t++) {
                    int i = (int) Math.min(owner.size() - 1, Math.floor(Math.exp(rnd.nextDouble() * Math.log(owner.size() + 1)) - 1));
                    String w = owner.get(i);
                    long seed = rnd.nextLong();
                    if (type(w, false, sig, 0, new Random(seed), null, null, cs)[0].equals(w)) g++;
                    if (type(w, true, sig, 0, new Random(seed), prior, null, cs)[0].equals(w)) m++;
                    n++;
                }
                for (String w : unk) {
                    long seed = rnd.nextLong();
                    if (type(w, false, sig, 0, new Random(seed), null, null, cs)[0].equals(w)) ug++;
                    if (type(w, true, sig, 0, new Random(seed), prior, null, cs)[0].equals(w)) um++;
                    un++;
                }
                line.append(String.format("  [%.2f] %.1f -> %.1f, незнакомые %.1f -> %.1f", sig, 100.0 * g / n, 100.0 * m / n, 100.0 * ug / un, 100.0 * um / un));
            }
            System.out.println(line);
        }
    }

    static List<String> clean(List<String> in) {
        List<String> out = new ArrayList<String>();
        for (String w : in) {
            w = w.trim().toLowerCase();
            boolean ok = w.length() >= 2;
            for (int i = 0; i < w.length() && ok; i++) ok = byChar.containsKey(w.charAt(i));
            if (ok) out.add(w);
        }
        return out;
    }

    static void count(int[] c, String w, String[] r) { if (r[0].equals(w)) c[0]++; if (r[1].equals(w)) c[1]++; }

    /** Набрать слово: [0] как набралось, [1] после автоисправления по пробелу. */
    static String[] type(String w, boolean useAim, float sig, float bias, Random rnd, Aim.Prior prior, Dict d, Map<Character, float[]> cs) {
        StringBuilder out = new StringBuilder();
        float[] tx = new float[w.length()], ty = new float[w.length()];
        for (int i = 0; i < w.length(); i++) {
            Layout.Key t = byChar.get(w.charAt(i));
            float x = t.ux + (float) rnd.nextGaussian() * sig, y = t.row * ROW + (float) rnd.nextGaussian() * sig * 1.2f + bias;
            int row = Math.round(y / ROW);
            Layout.Key g = null;
            if (row >= 0 && row <= 2) {
                float bd = Float.MAX_VALUE;
                for (Layout.Key k : L.rows.get(row)) { float dd = Math.abs(x - k.ux) - k.w / 2f; if (dd < bd) { bd = dd; g = k; } }
            }
            if (g == null || !g.isLetter()) { out.append('?'); tx[i] = ty[i] = Float.NaN; continue; }
            Layout.Key pick = g;
            if (useAim) {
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
                int p = Aim.pick(out.toString(), ls, dx, dy, cand.size(), gi, (x - g.ux) / g.w, (y - g.row * ROW) / ROW, prior);
                if (p >= 0) pick = cand.get(p);
            }
            out.append(pick.text.charAt(0));
            tx[i] = x - pick.ux; ty[i] = y - pick.row * ROW;
        }
        String typed = out.toString();
        String fin = typed;
        if (d != null && typed.indexOf('?') < 0) { Dict.Result r = d.suggest(typed, tx, ty, cs); if (r.autoFix && r.best != null) fin = r.best; }
        return new String[] { typed, fin };
    }
}
