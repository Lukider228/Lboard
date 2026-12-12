package dev.lukider.lboard;

/**
 * Форма слова под соседнее (русский): после "она" "пошла", а не "пошёл"; после "для" "мамы", после "в" "школе".
 * Не грамматика целиком, а окончания: местоимение задаёт род и лицо глагола, предлог задаёт падеж. Род и лицо
 * засчитываются, только если у слова есть другие формы того же глагола в словаре (иначе "стол" сошёл бы за
 * глагол на -л). Падеж задаёт предпочтение, а не запрет: "в школу" тоже верно.
 */
final class Forms {
    interface Known { boolean has(String w); }

    private Forms() { }

    /** Что требует прошлое слово: null, если ничего. */
    static String need(String prev) {
        if (prev == null) return null;
        switch (prev.toLowerCase()) {
            case "она": return "f";
            case "он": return "m";
            case "оно": return "n";
            case "они": case "мы": case "вы": return "p";
            case "в": case "во": case "на": case "о": case "об": case "обо": case "при": return "prep";
            case "для": case "без": case "от": case "до": case "из": case "у": case "около": case "после": case "возле":
            case "кроме": case "из-за": case "среди": case "против": case "вокруг": case "мимо": case "вместо": return "gen";
            case "с": case "со": case "над": case "под": case "перед": case "между": return "ins";
            case "к": case "ко": case "по": return "dat";
            default: return null;
        }
    }

    /** Лицо для настоящего времени: свой набор окончаний. */
    private static String[] present(String need, String prev) {
        String p = prev.toLowerCase();
        switch (p) {
            case "он": case "она": case "оно": return new String[] { "ет", "ёт", "ит" };
            case "мы": return new String[] { "ем", "ём", "им" };
            case "вы": return new String[] { "ете", "ёте", "ите" };
            case "они": return new String[] { "ют", "ут", "ят", "ат" };
            default: return null;
        }
    }

    /**
     * 1: форма подходит, -1: это форма того же слова, но не та (есть подходящая), 0: не знаем.
     * k: есть ли слово в словаре (чтобы узнать глагол по соседним формам).
     */
    static int fit(String need, String prev, String w, Known k) {
        if (need == null || w.length() < 3) return 0;
        switch (need) {
            case "f": case "m": case "n": case "p": {
                int g = past(w, k);
                if (g == 0) g = shortAdj(w, k);
                if (g != 0) return g == code(need) ? 1 : -1;
                String[] pr = present(need, prev);
                if (pr != null && verbPresent(w, k)) {
                    for (String e : pr) if (w.endsWith(e)) return 1;
                    return -1;
                }
                return 0;
            }
            case "prep": if (nomFem(w, k)) return -1; return ends(w, "е", "и", "у", "ю", "ах", "ях", "ой", "ом") ? 1 : ends(w, "а", "я", "ы") && k.has(stem(w) + "е") ? -1 : 0;
            case "gen": {
                if (nomFem(w, k)) return -1;                  // "мама" при "мамы", "друзья" при "друзей": именительный
                if (ends(w, "ы", "и", "а", "я", "ов", "ев", "ей")) return nomLike(w, k) ? 0 : 1;
                return ends(w, "у", "ю", "е", "ой", "ом") && k.has(stem(w) + "ы") ? -1 : 0;
            }
            case "ins": if (nomFem(w, k)) return -1; return ends(w, "ой", "ей", "ом", "ем", "ами", "ями", "ою", "ёй") ? 1 : ends(w, "а", "я", "у", "ю") && (k.has(stem(w) + "ой") || k.has(stem(w) + "ом")) ? -1 : 0;
            case "dat": if (nomFem(w, k)) return -1; return ends(w, "е", "у", "ю", "ам", "ям", "и") ? 1 : ends(w, "а", "я", "ы") && k.has(stem(w) + "е") ? -1 : 0;
            default: return 0;
        }
    }

    private static int code(String need) { return need.equals("m") ? 1 : need.equals("f") ? 2 : need.equals("n") ? 3 : 4; }

    /** Род прошедшего времени (1 м, 2 ж, 3 ср, 4 мн) или 0, если это не глагол в прошедшем. */
    private static int past(String w, Known k) {
        // пошёл / пошла / пошло / пошли
        if (w.endsWith("шёл") || w.endsWith("шел")) return k.has(w.substring(0, w.length() - 2) + "ла") ? 1 : 0;
        String s;
        int g;
        if (w.endsWith("ла")) { s = w.substring(0, w.length() - 2); g = 2; }
        else if (w.endsWith("ло")) { s = w.substring(0, w.length() - 2); g = 3; }
        else if (w.endsWith("ли")) { s = w.substring(0, w.length() - 2); g = 4; }
        else if (w.endsWith("л")) { s = w.substring(0, w.length() - 1); g = 1; }
        else if (w.endsWith("лся")) { s = w.substring(0, w.length() - 3); return k.has(s + "лась") ? 1 : 0; }
        else if (w.endsWith("лась")) { s = w.substring(0, w.length() - 4); return k.has(s + "лся") ? 2 : 0; }
        else if (w.endsWith("лись")) { s = w.substring(0, w.length() - 4); return k.has(s + "лся") || k.has(s + "лась") ? 4 : 0; }
        else return 0;
        if (s.length() < 2 || "аеиоуыяэ".indexOf(s.charAt(s.length() - 1)) < 0) {
            // "шла" (пошла): мужская форма "шёл"
            if (s.endsWith("ш") && (k.has(s + "ёл") || k.has(s + "ел"))) return g;
            return 0;
        }
        // глагол: есть хотя бы две другие формы прошедшего
        int n = 0;
        for (String e : new String[] { "л", "ла", "ло", "ли" }) if (k.has(s + e)) n++;
        return n >= 3 ? g : 0;
    }

    /** Краткое прилагательное: должен/должна/должно/должны, готов/готова/готовы. */
    private static int shortAdj(String w, Known k) {
        if (w.endsWith("ен") && k.has(w.substring(0, w.length() - 2) + "на")) return 1;
        String s = w.substring(0, w.length() - 1);
        boolean nForm = s.endsWith("н") && k.has(s.substring(0, s.length() - 1) + "ен");
        if (!nForm && !(k.has(s) && k.has(s + "а") && k.has(s + "ы"))) {
            return k.has(w + "а") && k.has(w + "ы") && k.has(w + "о") ? 1 : 0;
        }
        char e = w.charAt(w.length() - 1);
        return e == 'а' ? 2 : e == 'о' ? 3 : e == 'ы' ? 4 : 0;
    }

    private static boolean verbPresent(String w, Known k) {
        for (String[] p : new String[][] { { "ет", "ют" }, { "ёт", "ют" }, { "ит", "ят" }, { "ем", "ете" }, { "им", "ите" },
                { "ют", "ет" }, { "ут", "ет" }, { "ят", "ит" }, { "ат", "ит" }, { "ете", "ет" }, { "ите", "ит" }, { "ёт", "ут" }, { "ём", "ёт" } }) {
            if (w.endsWith(p[0])) {
                String s = w.substring(0, w.length() - p[0].length());
                if (s.length() >= 2 && k.has(s + p[1]) && (k.has(s + "ть") || k.has(s.substring(0, s.length() - 1) + "ать") || k.has(s + "ешь") || k.has(s + "ишь") || k.has(s + "ёшь"))) return true;
            }
        }
        return false;
    }

    /** Именительный падеж, когда рядом есть другая форма: "мама" (есть "мамы"), "друзья" (есть "друзей"). */
    private static boolean nomFem(String w, Known k) {
        if (w.endsWith("ья") && k.has(w.substring(0, w.length() - 2) + "ей")) return true;
        if (w.endsWith("а") && w.length() >= 4) { String s = stem(w); return k.has(s + "ы") && k.has(s + "е") && !k.has(s + "ен"); }
        if (w.endsWith("я") && w.length() >= 4) { String s = stem(w); return k.has(s + "и") && k.has(s + "е"); }
        return false;
    }

    /** "должна" после "для": похоже на краткое прилагательное, не на родительный падеж. */
    private static boolean nomLike(String w, Known k) {
        return w.endsWith("на") && k.has(w.substring(0, w.length() - 2) + "ен");
    }

    private static boolean ends(String w, String... e) {
        for (String x : e) if (w.endsWith(x) && w.length() > x.length() + 1) return true;
        return false;
    }

    private static String stem(String w) { return w.substring(0, w.length() - 1); }
}
