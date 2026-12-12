package dev.lukider.lboard;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

/**
 * Поиск эмодзи словом ("огонь" -> 🔥, "серце" -> ❤️): слова из CLDR на русском, украинском и английском
 * (assets/emoji-kw.txt). Сначала точное совпадение, потом начало слова; среди равных выше недавние,
 * потом те, что раньше стоят в разделах клавиатуры (они частые), потом остальные.
 */
final class EmojiSearch {
    private final List<String> emoji = new ArrayList<String>();
    private final List<String[]> words = new ArrayList<String[]>();
    private final HashMap<String, Integer> common = new HashMap<String, Integer>();

    EmojiSearch(InputStream in) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) {
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            emoji.add(line.substring(0, tab));
            words.add(line.substring(tab + 1).split("\\|"));
        }
        r.close();
        int n = 0;
        for (String[] cat : Emoji.CATS) for (String e : cat) if (!common.containsKey(strip(e))) common.put(strip(e), n++);
    }

    /** Без вариационного селектора: "❤️" и "❤" одно и то же. */
    private static String strip(String e) { return e.replace("️", ""); }

    List<String> find(String query, List<String> recent, int max) {
        final String q = query.trim().toLowerCase();
        List<long[]> hits = new ArrayList<long[]>();               // счёт, место, номер
        if (q.isEmpty()) return new ArrayList<String>();
        for (int i = 0; i < emoji.size(); i++) {
            int best = 9;
            for (String w : words.get(i)) {
                if (w.equals(q)) { best = 0; break; }
                if (w.startsWith(q)) best = Math.min(best, 1);
                else if (w.contains(" " + q)) best = Math.min(best, 2);
            }
            if (best == 9) continue;
            String key = strip(emoji.get(i));
            int place = 100000 + i;
            for (int k = 0; k < recent.size(); k++) if (strip(recent.get(k)).equals(key)) { place = k; break; }
            if (place >= 100000 && common.containsKey(key)) place = 1000 + common.get(key);
            hits.add(new long[] { best, place, i });
        }
        Collections.sort(hits, (a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]));
        List<String> out = new ArrayList<String>();
        for (long[] h : hits) {
            out.add(emoji.get((int) h[2]));
            if (out.size() >= max) break;
        }
        return out;
    }
}
