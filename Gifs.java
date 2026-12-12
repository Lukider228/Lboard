package dev.lukider.lboard;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Гифки с Tenor без ключа: страница поиска tenor.com/search/<запрос>-gifs несёт готовый список (store-cache) с
 * адресами маленького превью (tinywebp, ~20 КБ, анимированное) и самой гифки (mediumgif), главная страница несёт
 * тренды. Всё только по действию в панели гифок: никаких запросов заранее и по таймеру.
 */
final class Gifs {
    static final class Gif {
        final String id, preview, send, page;
        final int w, h;
        volatile Object pic;                 // Drawable (анимированное превью) или Bitmap (первый кадр на старых Android)
        volatile boolean asked, sending, failed;   // failed: превью не загрузилось, блик по нему не бежит
        int bw, bh, alpha = -1;              // что уже задано превью (меняется только при смене, в потоке клавиатуры)

        Gif(String id, String preview, String send, String page, int w, int h) {
            this.id = id; this.preview = preview; this.send = send; this.page = page; this.w = w; this.h = h;
        }

        float aspect() { return w > 0 && h > 0 ? h / (float) w : 1f; }
    }

    static final String TRENDS = "Тренды", RECENT = "Недавние";
    static final String[] TOPICS = { "Привет", "Спасибо", "Да", "Нет", "Ок", "Лол", "Ура", "Грусть", "Злость", "Шок",
            "Facepalm", "Обнимаю", "Танец", "Кот", "Доброе утро", "Спокойной ночи" };

    /** Поиск; null, если не вышло (причина в err[0]). */
    static List<Gif> search(String query, String[] err) {
        String slug = query.trim().toLowerCase().replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("^-+|-+$", "");
        if (slug.isEmpty()) return new ArrayList<Gif>();
        try {
            String html = text("https://tenor.com/search/" + URLEncoder.encode(slug, "UTF-8").replace("+", "%20") + "-gifs", err);
            return html == null ? null : parse(html);
        } catch (Exception e) { err[0] = "Поиск гифок не удался"; return null; }
    }

    static List<Gif> trending(String[] err) {
        String html = text("https://tenor.com/", err);
        return html == null ? null : parse(html);
    }

    /** Список из store-cache страницы: все results, у которых есть media_formats. */
    static List<Gif> parse(String html) {
        List<Gif> out = new ArrayList<Gif>();
        int i = html.indexOf("id=\"store-cache\"");
        if (i < 0) return out;
        int s = html.indexOf('>', i), e = html.indexOf("</script>", s);
        if (s < 0 || e < 0) return out;
        Object root;
        try { root = new Translator.Json(html.substring(s + 1, e)).value(); } catch (Throwable t) { return out; }
        java.util.HashSet<String> seen = new java.util.HashSet<String>();
        collect(root, out, seen, 0);
        return out;
    }

    private static void collect(Object o, List<Gif> out, java.util.Set<String> seen, int depth) {
        if (depth > 12 || out.size() >= 60) return;
        if (o instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) o;
            Object res = m.get("results");
            if (res instanceof List) for (Object r : (List<?>) res) { Gif g = gif(r); if (g != null && seen.add(g.id)) out.add(g); }
            for (Map.Entry<?, ?> en : m.entrySet()) if (!"results".equals(en.getKey())) collect(en.getValue(), out, seen, depth + 1);
        } else if (o instanceof List) for (Object x : (List<?>) o) collect(x, out, seen, depth + 1);
    }

    private static Gif gif(Object r) {
        if (!(r instanceof Map)) return null;
        Map<?, ?> m = (Map<?, ?>) r;
        if (!(m.get("media_formats") instanceof Map)) return null;
        Map<?, ?> f = (Map<?, ?>) m.get("media_formats");
        Map<?, ?> pv = first(f, "tinywebp", "nanowebp", "tinygif"), sd = first(f, "mediumgif", "gif", "tinygif");
        if (pv == null || sd == null || !(pv.get("url") instanceof String) || !(sd.get("url") instanceof String)) return null;
        int w = 0, h = 0;
        if (pv.get("dims") instanceof List && ((List<?>) pv.get("dims")).size() == 2) {
            List<?> d = (List<?>) pv.get("dims");
            if (d.get(0) instanceof Number) w = ((Number) d.get(0)).intValue();
            if (d.get(1) instanceof Number) h = ((Number) d.get(1)).intValue();
        }
        String id = String.valueOf(m.get("id")), page = m.get("itemurl") instanceof String ? (String) m.get("itemurl") : (String) sd.get("url");
        return new Gif(id, (String) pv.get("url"), (String) sd.get("url"), page, w, h);
    }

    private static Map<?, ?> first(Map<?, ?> f, String... keys) {
        for (String k : keys) if (f.get(k) instanceof Map) return (Map<?, ?>) f.get(k);
        return null;
    }

    private static String text(String url, String[] err) {
        byte[] b = fetch(url, 3_000_000, err);
        try { return b == null ? null : new String(b, "UTF-8"); } catch (Exception e) { return null; }
    }

    /** Скачать до max байт; null при ошибке (причина в err[0]). */
    static byte[] fetch(String url, int max, String[] err) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(12000);
            int rc = c.getResponseCode();
            if (rc != 200) { err[0] = rc == 429 ? "Tenor просит подождать минуту" : "Tenor ответил " + rc; return null; }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream(65536);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > max) { in.close(); err[0] = "Слишком большая гифка"; return null; }
            }
            in.close();
            return out.toByteArray();
        } catch (Throwable e) {
            err[0] = "Нет связи с Tenor";
            return null;
        } finally { if (c != null) c.disconnect(); }
    }

    // ── недавние: files/gif-recent.txt, по строке на гифку ──

    static List<Gif> loadRecent(File f) {
        List<Gif> out = new ArrayList<Gif>();
        try {
            if (!f.exists()) return out;
            for (String line : new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8").split("\n")) {
                String[] p = line.split("\t");
                if (p.length < 6) continue;
                try { out.add(new Gif(p[0], p[1], p[4], p[5], Integer.parseInt(p[2]), Integer.parseInt(p[3]))); } catch (NumberFormatException ignored) { }
            }
        } catch (Exception ignored) { }
        return out;
    }

    static void saveRecent(File f, List<Gif> list) {
        StringBuilder sb = new StringBuilder();
        for (Gif g : list) sb.append(g.id).append('\t').append(g.preview).append('\t').append(g.w).append('\t').append(g.h).append('\t').append(g.send).append('\t').append(g.page).append('\n');
        try { FileOutputStream o = new FileOutputStream(f); o.write(sb.toString().getBytes("UTF-8")); o.close(); } catch (Exception ignored) { }
    }
}
