package dev.lukider.lboard;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Внешний вид из настроек: одинаково для клавиатуры и для её образца в приложении,
 * чтобы образец не врал. Тут же своё фото на фоне: выбор, поворот по EXIF, уменьшение.
 */
final class Look {
    static final int[] HEIGHTS = { 48, 54, 60, 66 };
    static final float[] TEXT = { 0.88f, 1f, 1.14f };
    static final int[] LONG = { 250, 330, 450 };
    static final int[] DIM = { 0, 30, 50, 70 };          // затемнение фото в процентах

    static int pick(SharedPreferences p, String key, int def, int n) {
        int v = p.getInt(key, def);
        return v < 0 ? 0 : v >= n ? n - 1 : v;
    }

    static boolean digits(SharedPreferences p) { return p.getBoolean("digits", false); }

    /** Порядок переключения раскладок (глобус ходит по нему среди включённых). По умолчанию укр, рус, англ. */
    static String[] langOrder(SharedPreferences p) {
        String[] o = p.getString("langOrder", "uk,ru,en").split(",");
        java.util.List<String> l = new java.util.ArrayList<String>();
        for (String x : o) if ((x.equals("ru") || x.equals("uk") || x.equals("en")) && !l.contains(x)) l.add(x);
        for (String x : new String[] { "uk", "ru", "en" }) if (!l.contains(x)) l.add(x);
        return l.toArray(new String[0]);
    }

    static boolean langOn(SharedPreferences p, String code) {
        return p.getBoolean(code.equals("ru") ? "langRu" : code.equals("uk") ? "langUk" : "langEn", !code.equals("uk"));
    }

    static boolean usePhoto(SharedPreferences p) { return "photo".equals(p.getString("bg", "theme")); }

    static void apply(KeyboardView v, SharedPreferences p, Bitmap photo) {
        v.setTheme(Theme.byId(p.getString("theme", Theme.DEFAULT), p));
        v.setKeyFx(pick(p, "keyFx", KeyboardView.FX_SPRING, 5));
        v.setSwitchFx(pick(p, "switchFx", KeyboardView.SW_SLIDE, 4));
        v.setKeyHeight(HEIGHTS[pick(p, "height", 2, HEIGHTS.length)]);
        v.setLook(pick(p, "round", 1, 3), TEXT[pick(p, "textSize", 1, TEXT.length)], p.getBoolean("popups", true), LONG[pick(p, "longDelay", 1, LONG.length)]);
        v.setHints(p.getBoolean("hints", true));
        v.setHoldWords(p.getBoolean("holdWords", false));
        v.setPhoto(usePhoto(p) ? photo : null, DIM[pick(p, "dim", 1, DIM.length)] * 255 / 100);
    }

    /** Доступ к фото (свежий скриншот в полосе): с Android 13 отдельное разрешение на картинки. */
    static final String PHOTOS = (android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE");

    /** Что спрашивать: с Android 14 вместе с "выбранными фото", как советует Google (иначе выбор работает через раз). */
    static String[] photoPerms() {
        if (android.os.Build.VERSION.SDK_INT >= 34) return new String[] { PHOTOS, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED" };
        return new String[] { PHOTOS };
    }

    /** Папка быстрых вставок: свой каталог на /sdcard (Android/media/пакет), его создаёт система. */
    static void initRules(Context c) {
        try {
            File[] d = c.getExternalMediaDirs();
            if (d != null && d.length > 0 && d[0] != null) { d[0].mkdirs(); Rules.setDir(d[0].getPath()); }
        } catch (Throwable ignored) { }
    }

    // ── фото ─────────────────────────────────────────────────────────────────

    static File photoFile(Context c) { return new File(c.getFilesDir(), "photo.jpg"); }

    static Bitmap loadPhoto(Context c) {
        File f = photoFile(c);
        try { return f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null; } catch (Throwable e) { return null; }
    }

    /**
     * Фото из галереи: поворачивает как снято, уменьшает до ширины экрана и сохраняет к себе
     * (галерея может забрать доступ к файлу, а своя копия останется). true, если получилось.
     */
    static boolean savePhoto(Context c, Uri uri, int width) {
        try {
            ContentResolver cr = c.getContentResolver();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = cr.openInputStream(uri);
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            if (o.outWidth <= 0 || o.outHeight <= 0) return false;
            int sample = 1;
            while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= width) sample *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            in = cr.openInputStream(uri);
            Bitmap b = BitmapFactory.decodeStream(in, null, d);
            in.close();
            if (b == null) return false;
            int deg = 0;
            try {
                in = cr.openInputStream(uri);
                int or = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
                in.close();
                deg = or == 6 ? 90 : or == 3 ? 180 : or == 8 ? 270 : 0;
            } catch (Throwable ignored) { }
            if (deg != 0) {
                Matrix m = new Matrix();
                m.postRotate(deg);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            }
            // короткая сторона не меньше ширины экрана: фото обрезается по клавиатуре, а не растягивается
            float k = width / (float) Math.min(b.getWidth(), b.getHeight());
            if (k < 1f) b = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
            FileOutputStream out = new FileOutputStream(photoFile(c));
            b.compress(Bitmap.CompressFormat.JPEG, 90, out);
            out.close();
            return true;
        } catch (Throwable e) {
            KeysService.log("фото не сохранилось: " + e);
            return false;
        }
    }
}
