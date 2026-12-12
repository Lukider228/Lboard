package dev.lukider.lboard;

import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Настоящие опечатки пользователя (test/real/typos.txt) и его нарочные слова (keep.txt).
 * Каждая опечатка трижды: без касаний, с касанием у края (палец лёг у границы в сторону нужной буквы),
 * с касанием посередине ошибочной клавиши (худший случай). Плюс с прошлым словом, если оно дано.
 *   RealCheck [-v]
 */
public class RealCheck {
    public static void main(String[] a) throws Exception {
        boolean v = a.length > 0 && a[0].equals("-v");
        String A = "/root/phone/lboard/assets/", T = "/root/phone/lboard/test/real/";
        Dict d = new Dict("ru", Dict.joined(new FileInputStream(A + "ru.txt"), new FileInputStream(A + "ru-extra.txt")), Layout.ru().neighbors(), null);
        d.setMore(WordSet.load(new FileInputStream(A + "ru-more.txt")));
        if (!"0".equals(System.getenv("LEX"))) d.setLexicon(new Lexicon(new FileInputStream(A + "ru-forms.bin")));
        Next nx = new Next(new FileInputStream(A + "ru-next.txt"), null);
        Map<Character, float[]> cs = TapCheck.centers(Layout.ru());
        Random rnd = new Random(11);
        int n = 0, ok0 = 0, okEdge = 0, okMid = 0;
        StringBuilder miss = new StringBuilder();
        for (String line : Files.readAllLines(Paths.get(T + "typos.txt"))) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] p = line.split(" ");
            String t = p[0], want = p[1];
            if (p.length > 2 && !p[2].isEmpty() && !Character.isLetter(p[2].charAt(0))) continue;
            // "хотя бы": нужное из двух слов, прошлое тогда третьим не бывает
            if (p.length == 3 && t.replace("-", "").length() == (p[1] + p[2]).length() && t.equals(p[1] + p[2])) { want = p[1] + " " + p[2]; }
            else if (p.length == 3 && (p[1].equals("не") || t.startsWith(p[1]))) { want = p[1] + " " + p[2]; }
            String prev = p.length > 2 && want.indexOf(' ') < 0 ? p[2] : null;
            Next.Ctx ctx = prev == null ? null : nx.ctx(prev);
            n++;
            String r0 = res(d.suggest(t, null, null, null, ctx), t);
            float[][] edge = taps(t, want, cs, rnd, true), mid = taps(t, want, cs, rnd, false);
            String re = res(d.suggest(t, edge[0], edge[1], cs, ctx), t);
            String rm = res(d.suggest(t, mid[0], mid[1], cs, ctx), t);
            if (want.equals(r0)) ok0++;
            if (want.equals(re)) okEdge++;
            if (want.equals(rm)) okMid++;
            if (!want.equals(re) || v) miss.append(String.format("  %-16s нужно %-16s без касаний: %-16s у края: %-16s посередине: %s%n", t, want, r0, re, rm));
        }
        System.out.printf("его опечаток %d: исправлено без касаний %d, с касанием у края %d, посередине чужой клавиши %d%n", n, ok0, okEdge, okMid);
        System.out.print(miss);
        int keepBad = 0;
        StringBuilder kb = new StringBuilder();
        for (String w : Files.readAllLines(Paths.get(T + "keep.txt"))) {
            if (w.isEmpty() || w.startsWith("#")) continue;
            float[][] c = taps(w, w, cs, rnd, true);
            Dict.Result r = d.suggest(w, c[0], c[1], cs, null);
            if (r.autoFix) { keepBad++; kb.append(" ").append(w).append(" -> ").append(r.best); }
        }
        System.out.println("его нарочные слова: тронуто " + keepBad + kb);
    }

    static String res(Dict.Result r, String t) { return r.autoFix && r.best != null ? r.best : t; }

    /** Касания: где буква совпадает, около середины; где заменена, у края в сторону нужной (edge) или посередине. */
    static float[][] taps(String t, String want, Map<Character, float[]> cs, Random rnd, boolean edge) {
        float[] tx = new float[t.length()], ty = new float[t.length()];
        for (int i = 0; i < t.length(); i++) { tx[i] = (float) rnd.nextGaussian() * 0.12f; ty[i] = (float) rnd.nextGaussian() * 0.15f; }
        if (t.length() == want.length()) for (int i = 0; i < t.length(); i++) {
            char b = t.charAt(i), o = want.charAt(i);
            if (b == o || !cs.containsKey(b) || !cs.containsKey(o)) continue;
            if (!edge) { tx[i] = 0; ty[i] = 0; continue; }
            float[] cb = cs.get(b), co = cs.get(o);
            float dx = co[0] - cb[0], dy = co[1] - cb[1], len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len > 1.6f) continue;                      // не соседняя: палец лёг как попало
            tx[i] = dx / len * 0.36f; ty[i] = dy / len * 0.36f;
        }
        if (!cs.keySet().containsAll(TapCheck.chars(t.replace("-", "")))) return new float[][] { null, null };
        return new float[][] { tx, ty };
    }
}
