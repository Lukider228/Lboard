package dev.lukider.lboard;

import java.io.FileInputStream;

/** Формы слов под соседнее: что в полосе после "она" + "пош", "в" + "шко" (с учётом фразы и без). */
public class FormCheck {
    public static void main(String[] a) throws Exception {
        String A = "/root/phone/lboard/assets/";
        Dict d = new Dict("ru", Dict.joined(new FileInputStream(A + "ru.txt"), new FileInputStream(A + "ru-extra.txt")), Layout.ru().neighbors(), null);
        d.setMore(WordSet.load(new FileInputStream(A + "ru-more.txt"))); if (!"0".equals(System.getenv("LEX"))) d.setLexicon(new Lexicon(new java.io.FileInputStream("/root/phone/lboard/assets/ru-forms.bin")));
        Next nx = new Next(new FileInputStream(A + "ru-next.txt"), null);
        if (a.length > 0 && a[0].equals("fit")) {
            for (int i = 2; i < a.length; i++) System.out.println(a[i] + " " + Forms.fit(Forms.need(a[1]), a[1], a[i], d::known));
            return;
        }
        for (int i = 0; i + 1 < a.length; i += 2) {
            Dict.Result r0 = d.suggest(a[i + 1], null);
            Dict.Result r1 = d.suggest(a[i + 1], nx.ctx(a[i]));
            System.out.printf("%-8s %-6s без: %s | %s | %s    с фразой: %s | %s | %s%n", a[i], a[i + 1], r0.best, r0.alt1, r0.alt2, r1.best, r1.alt1, r1.alt2);
        }
    }
}
