package dev.lukider.lboard;

import java.io.File;
import java.util.TreeMap;

/** Каталог моделей Mozilla: какие модели выберет клавиатура для языков. bash test/test.sh offline <папка с tr/models.json> */
public class OfflineCheck {
    public static void main(String[] a) throws Exception {
        Offline.init(new File(a[0]), true);
        TreeMap<String, Offline.Lang> cat = Offline.catalog(false);
        long big = 0;
        for (Offline.Lang l : cat.values()) {
            for (Offline.Pick p : new Offline.Pick[] { l.to, l.from }) if (p != null) big = Math.max(big, p.size);
            if ("ru uk de zh ja pl".contains(l.code))
                System.out.printf("%s %s: на англ. %s %d МБ, с англ. %s %d МБ, файлы %s%n", l.code, Offline.name(l.code),
                    l.to == null ? "-" : l.to.arch, l.to == null ? 0 : l.to.size >> 20, l.from == null ? "-" : l.from.arch, l.from == null ? 0 : l.from.size >> 20,
                    l.from == null ? "" : l.from.files.keySet());
        }
        System.out.println("языков " + cat.size() + ", самая большая модель " + (big >> 20) + " МБ");
        for (String n : Offline.NAMES_CHECK()) if (Offline.name(n).equals(n)) System.out.println("нет названия: " + n);
        System.out.println("строение tiny/base-memory: " + Integer.toHexString(Offline.shape(new File(a[1]))) + " / " + Integer.toHexString(Offline.shape(new File(a[2]))));
    }
}
