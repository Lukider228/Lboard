package dev.lukider.lboard;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * Редкие, но настоящие слова ("слово число" по алфавиту): все буквы одной строкой и начала слов,
 * без отдельного объекта на слово. 200 тысяч слов занимают около 5 МБ, поиск двоичный.
 */
final class WordSet {
    final char[] chars;
    final int[] start;             // начало слова i; start[size] = конец последнего
    private final int[] counts;
    private final long[] cum;      // частоты нарастающим итогом: сумма у слов с данным началом без перебора
    final int size;
    private final java.util.HashMap<Integer, int[]> buckets = new java.util.HashMap<Integer, int[]>();   // длина и первая буква

    private WordSet(char[] chars, int[] start, int[] counts, int size) {
        this.chars = chars; this.start = start; this.counts = counts; this.size = size;
        cum = new long[size + 1];
        for (int i = 0; i < size; i++) cum[i + 1] = cum[i] + counts[i];
        // корзины по длине и первой букве: подбор исправлений смотрит только подходящие
        java.util.HashMap<Integer, int[]> fill = new java.util.HashMap<Integer, int[]>();
        for (int i = 0; i < size; i++) {
            Integer k = key(len(i), chars[start[i]]);
            int[] a = fill.get(k);
            if (a == null) { a = new int[] { 0, 0, 0, 0, 0 }; fill.put(k, a); }
            if (a[0] + 1 >= a.length) { a = java.util.Arrays.copyOf(a, a.length * 2); fill.put(k, a); }
            a[++a[0]] = i;
        }
        for (java.util.Map.Entry<Integer, int[]> e : fill.entrySet()) buckets.put(e.getKey(), java.util.Arrays.copyOfRange(e.getValue(), 1, e.getValue()[0] + 1));
    }

    private static Integer key(int len, char first) { return (len << 16) | first; }
    int len(int i) { return start[i + 1] - start[i]; }
    int countAt(int i) { return counts[i]; }
    String word(int i) { return new String(chars, start[i], len(i)); }
    int[] bucket(int len, char first) { return buckets.get(key(len, first)); }

    static WordSet load(InputStream in) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"), 1 << 16);
        StringBuilder all = new StringBuilder(1 << 21);
        int[] st = new int[1 << 16], cn = new int[1 << 16];
        int n = 0;
        String line;
        while ((line = r.readLine()) != null) {
            int sp = line.lastIndexOf(' ');
            if (sp <= 0) continue;
            if (n + 1 >= st.length) { st = java.util.Arrays.copyOf(st, st.length * 2); cn = java.util.Arrays.copyOf(cn, cn.length * 2); }
            st[n] = all.length();
            all.append(line, 0, sp);
            try { cn[n] = Integer.parseInt(line.substring(sp + 1)); } catch (NumberFormatException e) { cn[n] = 1; }
            n++;
        }
        r.close();
        st[n] = all.length();
        char[] ch = new char[all.length()];
        all.getChars(0, all.length(), ch, 0);
        return new WordSet(ch, st, cn, n);
    }

    private int cmp(String w, int i) {
        int s = start[i], len = start[i + 1] - s, m = Math.min(len, w.length());
        for (int k = 0; k < m; k++) {
            int d = w.charAt(k) - chars[s + k];
            if (d != 0) return d;
        }
        return w.length() - len;
    }

    /** Первое слово не меньше w (по тому же порядку, что у файла). */
    private int lower(String w) {
        int lo = 0, hi = size;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (cmp(w, mid) > 0) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    /** Сколько раз встречались слова с этим началом. */
    long prefixCount(String p) { return cum[lower(p + '\uffff')] - cum[lower(p)]; }

    /** Сколько раз слово встретилось в субтитрах; 0, если его тут нет. */
    int count(String w) {
        int lo = 0, hi = size - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1, c = cmp(w, mid);
            if (c == 0) return counts[mid];
            if (c < 0) hi = mid - 1; else lo = mid + 1;
        }
        return 0;
    }
}
