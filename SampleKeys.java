package dev.lukider.lboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.io.File;

import java.util.ArrayList;
import java.util.List;

/**
 * Образец внизу настроек нажимается по-настоящему: эффект нажатия, Shift, стирание, долгое нажатие, смена языка
 * и символов с выбранной анимацией, звук и вибрация по настройкам. Набранное видно в полосе образца; в поле
 * ничего не уходит.
 */
final class SampleKeys implements KeyboardView.Listener {
    private final SharedPreferences prefs;
    private KeyboardView v;
    private final StringBuilder typed = new StringBuilder();
    private String lang = "ru";
    private int shift;
    private long lastShift;
    private boolean letters = true;
    private Layout ru, uk, en, sym1, sym2;
    private boolean digits;

    private final Context ctx;
    private Vibrator vib;
    private SoundPool pool;
    private final int[] sounds = new int[4];
    private long lastSound;

    SampleKeys(Context ctx, SharedPreferences prefs) {
        this.ctx = ctx;
        this.prefs = prefs;
        try { vib = (Vibrator) ctx.getSystemService("vibrator"); } catch (Throwable ignored) { }
    }

    /** Отклик как у клавиатуры: те же звуки и та же вибрация, по тем же настройкам. */
    private void feedback(Layout.Key k) {
        if (prefs.getBoolean("vibro", true) && vib != null) {
            try { vib.vibrate(VibrationEffect.createPredefined(2)); }        // EFFECT_TICK
            catch (Throwable t) { try { vib.vibrate(VibrationEffect.createOneShot(12, 100)); } catch (Throwable ignored) { } }
        }
        if (!prefs.getBoolean("sound", false)) return;
        if (pool == null) {
            try {
                AudioAttributes aa = new AudioAttributes.Builder().setUsage(1).setContentType(4).build();   // медиа, звук интерфейса
                pool = new SoundPool.Builder().setMaxStreams(4).setAudioAttributes(aa).build();
                String[] names = { "key", "space", "del", "enter" };
                for (int i = 0; i < 4; i++) {
                    File f = new File(ctx.getCacheDir(), "lboard-" + names[i] + "-2.wav");
                    if (!f.exists()) Sounds.write(f, i);
                    sounds[i] = pool.load(f.getPath(), 1);
                }
            } catch (Throwable e) { pool = null; return; }
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastSound < 28) return;
        lastSound = now;
        int i = k.type == Layout.Key.DEL ? Sounds.DEL : k.type == Layout.Key.SPACE ? Sounds.SPACE : k.type == Layout.Key.ENTER ? Sounds.ENTER : Sounds.KEY;
        float vol = KeysService.VOLUME[Look.pick(prefs, "soundVol", 1, KeysService.VOLUME.length)];
        try { pool.play(sounds[i], vol, vol, 1, 0, 1f); } catch (Throwable ignored) { }
    }

    /** Настройки закрыли: звуки отпустить. */
    void release() { if (pool != null) { try { pool.release(); } catch (Throwable ignored) { } pool = null; } }

    void attach(KeyboardView v) { this.v = v; }

    /** Настройки сменились: образец на буквах текущего языка (если он ещё включён). */
    void reset() {
        boolean d = Look.digits(prefs);
        if (ru == null || d != digits) {
            digits = d;
            ru = Layout.ru(d); uk = Layout.uk(d); en = Layout.en(d);
            sym1 = Layout.sym1(); sym2 = Layout.sym2();
        }
        List<String> ls = langs();
        if (!ls.contains(lang)) lang = ls.get(0);
        letters = true;
        shift = 0;
        v.setShift(0);
        v.setLayout(letterLayout());
        v.setSpaceLabel(langName());
        v.setAbc(abcLabel());
        show();
    }

    private List<String> langs() {
        List<String> l = new ArrayList<String>();
        for (String c : Look.langOrder(prefs)) if (Look.langOn(prefs, c)) l.add(c);
        if (l.isEmpty()) l.add("ru");
        return l;
    }

    private Layout letterLayout() { return "en".equals(lang) ? en : "uk".equals(lang) ? uk : ru; }
    private String abcLabel() { return "en".equals(lang) ? "ABC" : "АБВ"; }
    private String langName() { return "en".equals(lang) ? "English" : "uk".equals(lang) ? "Українська" : "Русский"; }

    /** Набранное в полосе: хвост, сколько влезет в середину. */
    private void show() {
        if (typed.length() == 0) { v.setCells(null, null, null, false, false); return; }
        String t = typed.toString();
        if (t.length() > 14) t = "…" + t.substring(t.length() - 13);
        v.setCells(null, t, null, true, false);
    }

    private void back() {
        if (typed.length() > 0) typed.setLength(typed.length() - 1);
        show();
    }

    private void toLetters(boolean lang) {
        v.switchLayout(letterLayout(), lang, 1);
        letters = true;
    }

    public void onKeyDown(Layout.Key k) {
        feedback(k);
        if (k.type == Layout.Key.DEL) back();
        else if (k.type == Layout.Key.SHIFT) {
            long now = System.currentTimeMillis();
            boolean twice = now - lastShift < 350;
            lastShift = now;
            if (shift == 2) shift = 0;
            else if (twice) shift = 2;
            else shift = shift == 0 ? 1 : 0;
            v.setShift(shift);
        }
    }

    public void onKey(Layout.Key k) {
        switch (k.type) {
            case Layout.Key.CHAR:
                typed.append(letters && shift > 0 ? k.text.toUpperCase() : k.text);
                if (shift == 1) { shift = 0; v.setShift(0); }
                show();
                break;
            case Layout.Key.SPACE:
                typed.append(' ');
                if (!letters) toLetters(false);
                show();
                break;
            case Layout.Key.ENTER: typed.setLength(0); show(); break;
            case Layout.Key.SYM: v.switchLayout(sym1, false, 1); letters = false; break;
            case Layout.Key.MORE: {
                boolean first = v.layout() == sym1;
                v.switchLayout(first ? sym2 : sym1, true, first ? 1 : -1);
                break;
            }
            case Layout.Key.ABC: toLetters(false); break;
            case Layout.Key.LANG: {
                List<String> ls = langs();
                lang = ls.get((ls.indexOf(lang) + 1) % ls.size());
                toLetters(true);
                v.setAbc(abcLabel());
                v.setSpaceLabel(langName());
                break;
            }
            default: break;
        }
    }

    public void onText(String s) { typed.append(s); show(); }
    public void onLongPress(Layout.Key k) { }
    public void onDeleteRepeat() { back(); }
    public void onCursor(int steps) { }
    public void onStrip(int cell) { }
    public void onStripLong(int cell) { }
    public void onTool(int tool) { }
    public void onEmojiBack() { }
    public void onClip(int action, Clip c) { }
    public void onThumb(Clip c) { }
    public String aimPrefix() { return null; }
    public Aim.Prior aimPrior() { return null; }
    public void onGifThumb(Gifs.Gif g) { }
    public void onDeleteSwipe(int words) { }

    /** Отпустили свайп по стиранию: стираются целые слова, как в поле. */
    public void onDeleteSwipeEnd(int words) {
        for (int n = 0; n < words && typed.length() > 0; n++) {
            int i = typed.length();
            while (i > 0 && typed.charAt(i - 1) == ' ') i--;
            while (i > 0 && typed.charAt(i - 1) != ' ') i--;
            typed.setLength(i);
        }
        show();
    }
}
