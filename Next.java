package dev.lukider.lboard;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Подсказка следующего слова. Общая часть: пары слов из фраз Tatoeba (CC BY 2.0 FR, assets/<язык>-next.txt,
 * на слово до четырёх частых продолжений). Своя: что пишет сам пользователь (files/next-<язык>.txt, "слово слово
 * число"), она идёт первой: уже после двух раз своё продолжение стоит выше общего.
 */
final class Next {
    // Продолжения слова одним массивом: номер слова в vocab (старшие биты) и доля в тысячных (младшие 10 бит).
    // Раньше было до 4 продолжений без долей строками; доли нужны подбору слова (Dict), чтобы учесть фразу.
    private final HashMap<String, int[]> base = new HashMap<String, int[]>();
    private final String[] vocab;
    private final HashMap<String, HashMap<String, Integer>> mine = new HashMap<String, HashMap<String, Integer>>();
    private final File file;
    private int pairs;
    private boolean dirty;

    Next(InputStream in, File file) throws Exception {
        this.file = file;
        HashMap<String, Integer> ids = new HashMap<String, Integer>();
        ArrayList<String> words = new ArrayList<String>();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"), 1 << 16);
        String line;
        while ((line = r.readLine()) != null) {
            int t = line.indexOf('\t');
            if (t <= 0) continue;
            String[] next = line.substring(t + 1).split(" ");
            int[] packed = new int[next.length];
            for (int i = 0; i < next.length; i++) {
                String w = next[i];
                int share = 1000 / (i + 2);                    // старый вид без долей: по месту в списке
                int c = w.indexOf(':');
                if (c > 0) {
                    try { share = Math.min(1000, Integer.parseInt(w.substring(c + 1))); } catch (NumberFormatException ignored) { }
                    w = w.substring(0, c);
                }
                Integer id = ids.get(w);
                if (id == null) { id = words.size(); ids.put(w, id); words.add(w); }
                packed[i] = id << 10 | share;
            }
            base.put(line.substring(0, t), packed);
        }
        r.close();
        vocab = words.toArray(new String[0]);
        load();
    }

    /** Что обычно идёт после слова: слова и их доли (0..1). Готовится в потоке клавиатуры, читается в потоке подбора. */
    static final class Ctx {
        final String[] w; final float[] s;
        String prev;                          // само прошлое слово: по нему подбирается форма (Forms)
        Ctx(String[] w, float[] s) { this.w = w; this.s = s; }
        float share(String x) {
            for (int i = 0; i < w.length; i++) if (w[i].equals(x)) return s[i];
            return 0;
        }
        String key() { return (prev == null ? "" : prev) + "|" + (w.length == 0 ? "" : w[0] + w.length); }
    }

    /** Контекст для подбора после слова prev: общие пары и свои (свои весомее, им хватает одного раза). */
    synchronized Ctx ctx(String prev) {
        if (prev == null) return null;
        String k = prev.toLowerCase();
        ArrayList<String> w = new ArrayList<String>();
        ArrayList<Float> s = new ArrayList<Float>();
        HashMap<String, Integer> m = mine.get(k);
        if (m != null) {
            int total = 0;
            for (int n : m.values()) total += n;
            for (Map.Entry<String, Integer> e : m.entrySet()) { w.add(e.getKey()); s.add(e.getValue() / (float) (total + 2)); }
        }
        int[] b = base.get(k);
        if (b != null) for (int p : b) {
            String x = vocab[p >>> 10];
            float v = (p & 1023) / 1000f;
            int at = w.indexOf(x);
            if (at >= 0) s.set(at, Math.min(1f, s.get(at) + v)); else { w.add(x); s.add(v); }
        }
        float[] f = new float[s.size()];
        for (int i = 0; i < f.length; i++) f[i] = s.get(i);
        Ctx c = new Ctx(w.toArray(new String[0]), f);
        c.prev = k;
        return c;
    }

    private void load() {
        if (file == null || !file.exists()) return;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length == 3) try { put(p[0], p[1], Integer.parseInt(p[2])); } catch (NumberFormatException ignored) { }
            }
            r.close();
        } catch (Exception ignored) { }
    }

    private void put(String a, String b, int n) {
        HashMap<String, Integer> m = mine.get(a);
        if (m == null) { m = new HashMap<String, Integer>(); mine.put(a, m); }
        Integer old = m.put(b, n);
        if (old == null) pairs++;
    }

    /** До n продолжений после слова prev: своё (от двух раз) первым, потом общее. */
    synchronized List<String> after(String prev, int n) {
        List<String> out = new ArrayList<String>(n);
        if (prev == null) return out;
        String k = prev.toLowerCase();
        HashMap<String, Integer> m = mine.get(k);
        if (m != null) {
            List<Map.Entry<String, Integer>> l = new ArrayList<Map.Entry<String, Integer>>(m.entrySet());
            l.sort((x, y) -> y.getValue() - x.getValue());
            for (Map.Entry<String, Integer> e : l) if (e.getValue() >= 2 && out.size() < n) out.add(e.getKey());
        }
        int[] b = base.get(k);
        if (b != null) for (int p : b) { String w = vocab[p >>> 10]; if (out.size() < n && !out.contains(w)) out.add(w); }
        return out;
    }

    /** Пользователь написал b сразу после a. Не больше 20 тысяч своих пар: дальше новые не запоминаются. */
    synchronized void learn(String a, String b) {
        if (a == null || b == null || a.length() == 0 || b.length() == 0) return;
        a = a.toLowerCase();
        b = b.toLowerCase();
        HashMap<String, Integer> m = mine.get(a);
        Integer old = m == null ? null : m.get(b);
        if (old == null && pairs >= 20000) return;
        put(a, b, old == null ? 1 : old + 1);
        dirty = true;
    }

    /** Запись на диск: зовётся в фоне, не на каждое слово. */
    void save() {
        StringBuilder sb;
        synchronized (this) {
            if (!dirty || file == null) return;
            dirty = false;
            sb = new StringBuilder();
            for (Map.Entry<String, HashMap<String, Integer>> e : mine.entrySet())
                for (Map.Entry<String, Integer> f : e.getValue().entrySet())
                    sb.append(e.getKey()).append('\t').append(f.getKey()).append('\t').append(f.getValue()).append('\n');
        }
        try {
            FileOutputStream out = new FileOutputStream(file);
            out.write(sb.toString().getBytes("UTF-8"));
            out.close();
        } catch (Exception ignored) { }
    }
}
