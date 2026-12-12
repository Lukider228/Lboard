package dev.lukider.lboard;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Хвост фразы (Phrases) на фразах, которых не было в тройках: в каждом месте фразы после слова спрашиваем хвост
 * и сравниваем с тем, что человек написал дальше. Показан: хвост от двух слов. Попал: два первых слова совпали.
 * Со своими: первая половина своих сообщений идёт в память клавиатуры, проверяется вторая.
 *   bash test/test.sh phrase <тройки> <пары> <фразы> [N] [свои сообщения]
 */
public class PhraseCheck {
    public static void main(String[] a) throws Exception {
        int max = a.length > 3 ? Integer.parseInt(a[3]) : 1500;
        Next nx = new Next(new FileInputStream(a[1]), null);
        List<List<String>> test = chunks(a[2], max);
        System.out.println("фраз " + test.size());
        for (float[] th : new float[][] { { 0.3f, 0.35f }, { 0.4f, 0.45f }, { 0.5f, 0.55f }, { 0.6f, 0.6f } }) {
            Phrases.FIRST = th[0]; Phrases.STEP = th[1];
            Phrases ph = new Phrases(new FileInputStream(a[0]), null);
            System.out.printf("порог %.2f/%.2f: %s%n", th[0], th[1], run(ph, nx, test));
            if (a.length > 4) {
                List<List<String>> own = chunks(a[4], 100000);
                Phrases mine = new Phrases(new FileInputStream(a[0]), null);
                for (List<String> s : own.subList(0, own.size() / 2))
                    for (int i = 2; i < s.size(); i++) mine.learn(s.get(i - 2), s.get(i - 1), s.get(i));
                List<List<String>> rest = own.subList(own.size() / 2, own.size());
                System.out.printf("   на своих сообщениях: без памяти %s%n   с памятью первой половины: %s%n", run(ph, nx, rest), run(mine, nx, rest));
            }
        }
    }

    static String run(Phrases ph, Next nx, List<List<String>> test) {
        int places = 0, shown = 0, hit = 0, words = 0;
        long ns = 0;
        for (List<String> s : test) {
            for (int i = 1; i + 1 < s.size(); i++) {
                places++;
                String b = s.get(i - 1), pa = i >= 2 ? s.get(i - 2) : null;
                long t0 = System.nanoTime();
                List<String> t = ph.tail(pa, b, nx.ctx(b), 4);
                ns += System.nanoTime() - t0;
                if (t.size() < 2) continue;
                shown++;
                int k = 0;
                while (k < t.size() && i + k < s.size() && t.get(k).equals(s.get(i + k))) k++;
                if (k >= 2) { hit++; words += k; }
            }
        }
        return String.format("показан в %.1f%% мест, верен %.0f%% показанных, в среднем %.1f слова за нажатие, %.3f мс",
                100.0 * shown / places, shown == 0 ? 0 : 100.0 * hit / shown, hit == 0 ? 0 : words / (double) hit, ns / 1e6 / places);
    }

    static List<List<String>> chunks(String file, int max) throws Exception {
        Pattern tok = Pattern.compile("[а-яёa-z]+(?:-[а-яёa-z]+)*");
        List<List<String>> out = new ArrayList<List<String>>();
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
        String line;
        int n = 0;
        while ((line = r.readLine()) != null && n++ < max) {
            for (String part : line.toLowerCase().split("[.!?…;:,()\"«»—–]+")) {
                List<String> ws = new ArrayList<String>();
                Matcher m = tok.matcher(part);
                while (m.find()) ws.add(m.group());
                if (ws.size() >= 3) out.add(ws);
            }
        }
        r.close();
        return out;
    }
}
