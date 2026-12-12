package dev.lukider.lboard;

import android.graphics.Bitmap;

import java.io.File;

/**
 * Карточка буфера обмена: текст или картинка. Картинки (скопированные фото) лежат файлами в files/clips,
 * в записи истории у них пометка IMG и имя файла; размер картинки записан в имени, поэтому высоту карточки
 * видно сразу, а уменьшенная копия грузится в фоне, когда карточка показалась.
 */
final class Clip {
    static final String IMG = "\u0001img:";
    static final String SHOT = "\u0002shot";

    final String key;          // запись как есть; у свежего скриншота SHOT
    final String text;         // текст; у картинки null
    final File file;           // картинка; у текста null
    final float aspect;        // высота к ширине картинки
    final int id;              // номер для действий: недавние, потом закреплённые; скриншот -1
    final boolean pinned;
    volatile Bitmap thumb;     // уменьшенная копия под ширину карточки
    boolean asked;             // уменьшение уже заказано
    volatile boolean failed;   // картинка не открылась (файл пропал): карточка без бегущего блика

    Clip(String key, String text, File file, float aspect, int id, boolean pinned, Bitmap thumb) {
        this.key = key; this.text = text; this.file = file; this.aspect = aspect; this.id = id; this.pinned = pinned; this.thumb = thumb;
    }

    boolean image() { return file != null; }

    static boolean isImg(String entry) { return entry != null && entry.startsWith(IMG); }

    /** "img-<crc>-<ш>x<в>.<тип>": высота к ширине из имени; не вышло — квадрат. */
    static float aspectOf(String name) {
        try {
            int x = name.lastIndexOf('x'), dash = name.lastIndexOf('-', x), dot = name.lastIndexOf('.');
            float w = Integer.parseInt(name.substring(dash + 1, x)), h = Integer.parseInt(name.substring(x + 1, dot));
            return w > 0 ? h / w : 1f;
        } catch (Exception e) { return 1f; }
    }

    static String mimeOf(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".png") ? "image/png" : n.endsWith(".gif") ? "image/gif" : n.endsWith(".webp") ? "image/webp" : "image/jpeg";
    }
}
