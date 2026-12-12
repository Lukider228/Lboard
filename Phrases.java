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
 * Хвост фразы без интернета: что обычно идёт после двух слов (тройки слов из фраз Tatoeba, assets/<язык>-tri.txt)
 * и свои фразы пользователя, которые клавиатура запоминает сама (files/phrases-<язык>.txt). Свои весомее: им хватает
 * двух раз. Хвост растёт по слову, пока модель уверена в продолжении; показывается, если набралось от двух слов.
 *
 * Общие тройки хранятся без строк на каждую: ключ пары слов это 64-битный отпечаток в отсортированном массиве,
 * продолжения номерами в общем словаре слов. Так 60 тысяч пар занимают несколько мегабайт, а не десятки.
 */
final class Phrases {
    private final long[] keys;
    private final int[][] vals;                  // номер слова << 10 | доля в тысячных
    private final String[] vocab;
    private final HashMap<String, HashMap<String, Integer>> mine = new HashMap<String, HashMap<String, Integer>>();
    private final File file;
    private int count;
    private boolean dirty;

    static float STEP = 0.55f;                    // доля продолжения, ниже которой хвост не растёт
    static float FIRST = 0.50f;                   // для первого слова хвоста (ему помогает и пара слов из Next)

    Phrases(InputStream in, File file) throws Exception {
        this.file = file;
        HashMap<String, Integer> ids = new HashMap<String, Integer>();
        ArrayList<String> words = new ArrayList<String>();
        ArrayList<long[]> rows = new ArrayList<long[]>();
        ArrayList<int[]> vs = new ArrayList<int[]>();
        if (in != null) {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"), 1 << 16);
            String line;
            while ((line = r.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                String[] next = line.substring(t + 1).split(" ");
                int[] packed = new int[next.length];
                for (int i = 0; i < next.length; i++) {
                    int c = next[i].indexOf(':');
                    if (c <= 0) continue;
                    String w = next[i].substring(0, c);
                    int share = 0;
                    try { share = Math.min(1000, Integer.parseInt(next[i].substring(c + 1))); } catch (NumberFormatException ignored) { }
                    Integer id = ids.get(w);
                    if (id == null) { id = words.size(); ids.put(w, id); words.add(w); }
                    packed[i] = id << 10 | share;
                }
                rows.add(new long[] { key(line.substring(0, t)), vs.size() });
                vs.add(packed);
            }
            r.close();
        }
        rows.sort((x, y) -> Long.compare(x[0], y[0]));
        keys = new long[rows.size()];
        vals = new int[rows.size()][];
        for (int i = 0; i < keys.length; i++) { keys[i] = rows.get(i)[0]; vals[i] = vs.get((int) rows.get(i)[1]); }
        vocab = words.toArray(new String[0]);
        load();
    }

    /** Отпечаток пары "слово слово": два разных хеша в одном числе, совпадения при 60 тысячах пар не бывает. */
    static long key(String s) {
        long h1 = s.hashCode(), h2 = 1125899906842597L;
        for (int i = 0; i < s.length(); i++) h2 = 31 * h2 + s.charAt(i) * 131;
        return (h1 << 32) ^ (h2 & 0xFFFFFFFFL);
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

    private void put(String ab, String c, int n) {
        HashMap<String, Integer> m = mine.get(ab);
        if (m == null) { m = new HashMap<String, Integer>(); mine.put(ab, m); }
        if (m.put(c, n) == null) count++;
    }

    /** Пользователь написал c после a и b. Не больше 30 тысяч своих троек: дальше новые не запоминаются. */
    synchronized void learn(String a, String b, String c) {
        if (a == null || b == null || c == null) return;
        String ab = a.toLowerCase() + " " + b.toLowerCase();
        c = c.toLowerCase();
        HashMap<String, Integer> m = mine.get(ab);
        Integer old = m == null ? null : m.get(c);
        if (old == null && count >= 30000) return;
        put(ab, c, old == null ? 1 : old + 1);
        dirty = true;
    }

    /** Лучшее продолжение после a b: { слово, доля } или null. Своё (от двух раз) важнее общего. */
    private Object[] best(String a, String b) {
        String ab = a + " " + b;
        HashMap<String, Integer> m = mine.get(ab);
        if (m != null) {
            int total = 0, top = 0;
            String w = null;
            for (Map.Entry<String, Integer> e : m.entrySet()) { total += e.getValue(); if (e.getValue() > top) { top = e.getValue(); w = e.getKey(); } }
            if (top >= 2) return new Object[] { w, top / (float) (total + 1) };
        }
        int i = java.util.Arrays.binarySearch(keys, key(ab));
        if (i < 0 || vals[i].length == 0) return null;
        int p = vals[i][0];
        return new Object[] { vocab[p >>> 10], (p & 1023) / 1000f };
    }

    /**
     * Хвост после слов a b (a может быть null: начало фразы, тогда первое слово берётся из пар Next), до max слов.
     * Пусто, если модель ни в чём не уверена.
     */
    synchronized List<String> tail(String a, String b, Next.Ctx pair, int max) {
        List<String> out = new ArrayList<String>();
        if (b == null) return out;
        a = a == null ? null : a.toLowerCase();
        b = b.toLowerCase();
        for (int step = 0; step < max; step++) {
            Object[] bw = a == null ? null : best(a, b);
            if (bw == null && step == 0 && pair != null && pair.w.length > 0) {
                int top = 0;
                for (int i = 1; i < pair.w.length; i++) if (pair.s[i] > pair.s[top]) top = i;
                bw = new Object[] { pair.w[top], pair.s[top] };
            }
            if (bw == null || (Float) bw[1] < (step == 0 ? FIRST : STEP)) break;
            String c = (String) bw[0];
            if (out.contains(c)) break;                        // "очень очень очень"
            out.add(c);
            a = b; b = c;
        }
        return out;
    }

    synchronized int learned() { return count; }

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
