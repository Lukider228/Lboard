package dev.lukider.lboard;

import java.io.IOException;
import java.io.InputStream;

/**
 * Все формы русских слов (Hunspell ru_RU, Александр Лебедев, BSD), только "есть такое слово или нет".
 * Частот нет: это не подсказки, а проверка, что набранное настоящее слово, и цели для исправления редких форм
 * ("доптсывает" -> "дописывает"), которых нет в частотных списках. Формат собирает tools/lexicon.py:
 * блоки по 32 слова, внутри блока общее начало с прошлым словом не повторяется, буква = байт.
 */
final class Lexicon {
    static final String ABC = "абвгдежзийклмнопрстуфхцчшщъыьэюяё-";

    private final byte[] data;
    private final int[] offs;
    private final int base, count;

    Lexicon(InputStream in) throws IOException {
        // читаем сразу в один массив (без второй копии): 6 МБ лишними на пике загрузки быть не должны
        byte[] b = new byte[Math.max(in.available(), 1 << 20)];
        int len = 0, r;
        while ((r = in.read(b, len, b.length - len)) > 0) {
            len += r;
            if (len == b.length) { byte[] g = new byte[b.length + (b.length >> 1)]; System.arraycopy(b, 0, g, 0, len); b = g; }
        }
        in.close();
        if (len != b.length) { byte[] g = new byte[len]; System.arraycopy(b, 0, g, 0, len); b = g; }
        if (b.length < 16 || b[0] != 'L' || b[1] != 'X' || b[2] != 'F' || b[3] != '1') throw new IOException("не тот файл");
        count = i32(b, 4);
        int nb = i32(b, 12);
        offs = new int[nb];
        for (int i = 0; i < nb; i++) offs[i] = i32(b, 16 + 4 * i);
        base = 16 + 4 * nb;
        data = b;
    }

    int size() { return count; }

    private static int i32(byte[] b, int at) {
        return ((b[at] & 0xFF) << 24) | ((b[at + 1] & 0xFF) << 16) | ((b[at + 2] & 0xFF) << 8) | (b[at + 3] & 0xFF);
    }

    /** Слово в байтах словаря, null: есть буквы не из словаря. */
    static byte[] encode(CharSequence w) {
        byte[] e = new byte[w.length()];
        for (int i = 0; i < e.length; i++) {
            char c = Character.toLowerCase(w.charAt(i));
            int k = ABC.indexOf(c);
            if (k < 0) return null;
            e[i] = (byte) (k + 1);
        }
        return e;
    }

    boolean contains(CharSequence w) {
        byte[] e = encode(w);
        return e != null && contains(e, e.length);
    }

    /** Первые n байт e: есть ли такое слово. */
    boolean contains(byte[] e, int n) {
        // блок: последний, чьё первое слово не больше искомого
        int lo = 0, hi = offs.length - 1, blk = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int c = cmpFirst(mid, e, n);
            if (c <= 0) { blk = mid; lo = mid + 1; } else hi = mid - 1;
        }
        if (blk < 0) return false;
        int p = base + offs[blk], end = blk + 1 < offs.length ? base + offs[blk + 1] : data.length;
        byte[] cur = new byte[48];
        int len = 0;
        while (p < end) {
            int keep = data[p] & 0xFF, add = data[p + 1] & 0xFF;
            p += 2;
            if (keep + add > cur.length) { byte[] g = new byte[keep + add + 16]; System.arraycopy(cur, 0, g, 0, keep); cur = g; }
            System.arraycopy(data, p, cur, keep, add);
            p += add;
            len = keep + add;
            int c = cmp(cur, len, e, n);
            if (c == 0) return true;
            if (c > 0) return false;                 // слова идут по порядку: дальше только больше
        }
        return false;
    }

    private int cmpFirst(int blk, byte[] e, int n) {
        int p = base + offs[blk];
        int add = data[p + 1] & 0xFF;
        p += 2;
        int m = Math.min(add, n);
        for (int i = 0; i < m; i++) {
            int d = (data[p + i] & 0xFF) - (e[i] & 0xFF);
            if (d != 0) return d;
        }
        return add - n;
    }

    private static int cmp(byte[] a, int an, byte[] b, int bn) {
        int m = Math.min(an, bn);
        for (int i = 0; i < m; i++) {
            int d = (a[i] & 0xFF) - (b[i] & 0xFF);
            if (d != 0) return d;
        }
        return an - bn;
    }
}
