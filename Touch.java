package dev.lukider.lboard;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/**
 * Клавиши под пальцы пользователя. У каждой буквы запоминается, куда он на самом деле попадает, когда метит в неё:
 * средний сдвиг касания от её середины и разброс (в ширинах клавиши). Спорное касание между двумя буквами
 * уходит к той, в чью "его" середину оно ближе. Сами клавиши на экране не двигаются.
 *
 * Учится на словах, которые остались в тексте: набрано и не исправлено, или исправлено той же длины (тогда
 * видно, куда палец метил на самом деле). Текста не хранит, только по пять чисел на букву.
 */
final class Touch {
    static final int READY = 12;              // столько касаний буквы, прежде чем её сдвиг идёт в дело
    static final float MAX_SHIFT = 0.45f;     // сдвиг середины не дальше полуклавиши: иначе это не промах, а другая буква

    private static final class Stat { float n, mx, my, vx, vy; }

    private final HashMap<Character, Stat> keys = new HashMap<Character, Stat>();
    private final File file;
    private boolean dirty;

    Touch(File file) {
        this.file = file;
        if (file == null || !file.exists()) return;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split(" ");
                if (p.length != 6 || p[0].length() != 1) continue;
                Stat s = new Stat();
                s.n = Float.parseFloat(p[1]); s.mx = Float.parseFloat(p[2]); s.my = Float.parseFloat(p[3]);
                s.vx = Float.parseFloat(p[4]); s.vy = Float.parseFloat(p[5]);
                keys.put(p[0].charAt(0), s);
            }
            r.close();
        } catch (Exception ignored) { keys.clear(); }
    }

    /** Одно касание: метил в букву c, попал на dx, dy от её середины. Последние ~200 касаний весят больше старых. */
    synchronized void learn(char c, float dx, float dy) {
        if (Float.isNaN(dx) || Float.isNaN(dy) || Math.abs(dx) > 1.2f || Math.abs(dy) > 1.2f) return;
        Stat s = keys.get(c);
        if (s == null) { s = new Stat(); s.vx = Aim.SX * Aim.SX; s.vy = Aim.SY * Aim.SY; keys.put(c, s); }
        s.n = Math.min(s.n + 1, 100000);
        float a = Math.max(1f / s.n, 1f / 200);
        float ox = dx - s.mx, oy = dy - s.my;
        s.mx += a * ox; s.my += a * oy;
        s.vx = (1 - a) * (s.vx + a * ox * ox);
        s.vy = (1 - a) * (s.vy + a * oy * oy);
        dirty = true;
    }

    /**
     * Слово ушло в текст: typed набрано пальцем (taps от середин нажатых букв), final осталось. Той же длины:
     * каждое касание относится к букве, которая осталась; centers: середины букв раскладки в ширинах клавиши.
     */
    void learnWord(String typed, String fin, float[] tx, float[] ty, Map<Character, float[]> centers) {
        if (tx == null || ty == null || centers == null || typed.length() != fin.length() || typed.length() < 2) return;
        String a = typed.toLowerCase(), b = fin.toLowerCase();
        int diff = 0;
        for (int i = 0; i < a.length(); i++) if (a.charAt(i) != b.charAt(i)) diff++;
        if (diff > 1) return;                       // больше одной заменённой буквы: не уверены, куда метил
        for (int i = 0; i < a.length() && i < tx.length; i++) {
            float[] p = centers.get(a.charAt(i)), q = centers.get(b.charAt(i));
            if (p == null || q == null) continue;
            learn(b.charAt(i), tx[i] + p[0] - q[0], ty[i] + p[1] - q[1]);
        }
    }

    /** Свой сдвиг и разброс буквы: { mx, my, sx, sy }; null, пока касаний мало. */
    synchronized float[] of(char c) {
        Stat s = keys.get(c);
        if (s == null || s.n < READY) return null;
        float mx = Math.max(-MAX_SHIFT, Math.min(MAX_SHIFT, s.mx)), my = Math.max(-MAX_SHIFT, Math.min(MAX_SHIFT, s.my));
        float sx = (float) Math.sqrt(s.vx), sy = (float) Math.sqrt(s.vy);
        return new float[] { mx, my, Math.max(Aim.SX, Math.min(0.5f, sx)), Math.max(Aim.SY, Math.min(0.55f, sy)) };   // не уже обычного: словарь подобран под обычный разброс
    }

    synchronized int letters() { int k = 0; for (Stat s : keys.values()) if (s.n >= READY) k++; return k; }

    synchronized void clear() { keys.clear(); dirty = true; }

    /** Запись на диск: зовётся в фоне. */
    void save() {
        StringBuilder sb = new StringBuilder();
        synchronized (this) {
            if (!dirty || file == null) return;
            dirty = false;
            for (Map.Entry<Character, Stat> e : keys.entrySet()) {
                Stat s = e.getValue();
                sb.append(e.getKey()).append(' ').append(s.n).append(' ').append(s.mx).append(' ').append(s.my)
                  .append(' ').append(s.vx).append(' ').append(s.vy).append('\n');
            }
        }
        try {
            FileOutputStream out = new FileOutputStream(file);
            out.write(sb.toString().getBytes("UTF-8"));
            out.close();
        } catch (Exception ignored) { }
    }
}
