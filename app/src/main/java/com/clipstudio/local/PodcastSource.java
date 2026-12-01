package com.clipstudio.local;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Spotify and Apple Podcasts links for the Word. Neither page gives good text, so we find the
 * episode's original audio file (the public podcast feed) and transcribe it ourselves.
 * Spotify: read show + episode names from its page, then look them up in Apple's public podcast
 * directory. Spotify-exclusive shows have no public audio and are reported clearly.
 */
final class PodcastSource {
    static final class Episode { String title, show, audio; }

    private static final Pattern APPLE_SHOW = Pattern.compile("/id(\\d+)"), APPLE_EP = Pattern.compile("[?&]i=(\\d+)");
    private static final Pattern SPOTIFY = Pattern.compile("open\\.spotify\\.com/(?:[a-z-]+/)?episode/([A-Za-z0-9]+)");

    static boolean isPodcast(String url) {
        if (url == null) return false;
        String u = url.trim().toLowerCase(Locale.ROOT);
        return u.contains("open.spotify.com/") && u.contains("/episode/") || u.contains("podcasts.apple.com/");
    }

    /** Short human name of the service, for messages. */
    static String service(String url) { return url != null && url.contains("spotify") ? "Spotify" : "Apple Podcasts"; }

    static Episode resolve(String url) throws Exception {
        url = url.trim();
        if (url.contains("spotify.com")) return spotify(url);
        return apple(url);
    }

    // ---------- Apple Podcasts ----------
    private static Episode apple(String url) throws Exception {
        Matcher s = APPLE_SHOW.matcher(url), e = APPLE_EP.matcher(url);
        if (!s.find()) throw new IOException("Ese enlace de Apple Podcasts no tiene el número del programa.");
        String show = s.group(1), ep = e.find() ? e.group(1) : null;
        if (ep == null) throw new IOException("Pega el enlace de un episodio (no del programa completo).");
        // 1) The episode directly. 2) The show's recent episodes.
        for (String q : new String[]{"id=" + ep + "&entity=podcastEpisode", "id=" + show + "&entity=podcastEpisode&limit=200"}) {
            JSONArray r = itunes("https://itunes.apple.com/lookup?" + q);
            for (int i = 0; i < r.length(); i++) {
                JSONObject o = r.getJSONObject(i);
                if (ep.equals(String.valueOf(o.optLong("trackId"))) && !o.optString("episodeUrl").isEmpty()) return episode(o);
            }
        }
        // 3) Older episodes: the show's own feed, matched by the episode's title on the page.
        String page = "";
        try { page = get(url); } catch (Exception ignored) { }
        String title = meta(page, "og:title");
        // The link itself carries the episode name: /podcast/who-is-israels-twin-haftarat-vayishlah-2026/id…
        Matcher slug = Pattern.compile("/podcast/([^/]+)/id\\d+").matcher(url);
        String fromSlug = slug.find() ? slug.group(1).replace('-', ' ') : null;
        log("apple title=" + title + " slug=" + fromSlug);
        // The episode page usually carries the audio address itself.
        Matcher asset = Pattern.compile("\\\\?\"(?:assetUrl|streamUrl)\\\\?\"\\s*:\\s*\\\\?\"(https?:[^\"\\\\]+)").matcher(page);
        if (asset.find()) {
            Episode ae = new Episode(); ae.audio = asset.group(1).replace("\\u0026", "&").replace("\\/", "/");
            ae.title = title != null ? title.replaceAll("\\s[-–|]\\s*Apple Podcasts.*$", "").trim() : fromSlug;
            log("apple asset=" + ae.audio);
            return ae;
        }
        if (title == null) { Matcher t = Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL).matcher(page); if (t.find()) title = android.text.Html.fromHtml(t.group(1), 0).toString(); }
        JSONArray r = itunes("https://itunes.apple.com/lookup?id=" + show);
        log("apple show lookup=" + r.length() + (r.length() > 0 ? " feed=" + r.getJSONObject(0).optString("feedUrl") : ""));
        if (r.length() > 0 && fromSlug != null) {
            Episode found = fromFeed(r.getJSONObject(0).optString("feedUrl"), fromSlug);
            if (found != null) { found.show = r.getJSONObject(0).optString("collectionName"); return found; }
        }
        if (r.length() > 0 && title != null) {
            // Page titles look like "Episode – Show – Apple Podcasts": try the whole title and its first part.
            String first = title.split("\\s[-–|]\\s")[0].trim();
            for (String candidate : new String[]{title.replaceAll("\\s[-–|]\\s*Apple Podcasts.*$", "").trim(), first}) {
                Episode found = fromFeed(r.getJSONObject(0).optString("feedUrl"), candidate);
                if (found != null) { found.show = r.getJSONObject(0).optString("collectionName"); return found; }
            }
        }
        // Last: the public episode search, like for Spotify.
        String name = title != null ? title.split("\\s[|–]\\s")[0].trim() : fromSlug;
        Episode found = search(name, r.length() > 0 ? r.getJSONObject(0).optString("collectionName") : null);
        if (found != null) return found;
        throw new IOException("No encontré el audio de ese episodio en Apple Podcasts.");
    }

    // ---------- Spotify ----------
    private static Episode spotify(String url) throws Exception {
        if (!SPOTIFY.matcher(url).find()) throw new IOException("Pega el enlace de un episodio de Spotify.");
        String page = get(url.replaceAll("\\?.*$", ""));
        String title = meta(page, "og:title");
        String desc = meta(page, "og:description");
        String show = null;
        if (desc != null) {
            Matcher m = Pattern.compile("(?:episode from|episodio de)\\s+(.+?)\\s+(?:on|en) Spotify", Pattern.CASE_INSENSITIVE).matcher(desc);
            if (m.find()) show = m.group(1).trim();
        }
        if (title == null) throw new IOException("Spotify no mostró el nombre del episodio. Revisa el enlace.");
        Episode direct = search(title, show);
        if (direct != null) return direct;
        // The show's feed, matched by title.
        if (show != null) {
            JSONArray shows = itunes("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=10&term=" + enc(show));
            for (int i = 0; i < shows.length(); i++) {
                JSONObject o = shows.getJSONObject(i);
                if (similar(o.optString("collectionName"), show) < 2) continue;
                Episode found = fromFeed(o.optString("feedUrl"), title);
                if (found != null) { found.show = o.optString("collectionName"); return found; }
            }
        }
        throw new IOException("Este episodio parece exclusivo de Spotify: no tiene audio público. Prueba con el enlace de YouTube o de Apple Podcasts, o con el archivo.");
    }

    /** Episode search in Apple's public directory by title (and show, when known). */
    private static Episode search(String title, String show) throws Exception {
        if (title == null || title.isEmpty()) return null;
        JSONArray r = itunes("https://itunes.apple.com/search?media=podcast&entity=podcastEpisode&limit=50&term=" + enc(title));
        JSONObject best = null; int bestScore = 0;
        for (int i = 0; i < r.length(); i++) {
            JSONObject o = r.getJSONObject(i);
            int score = similar(o.optString("trackName"), title) * 2 + (show == null ? 0 : similar(o.optString("collectionName"), show));
            if (score > bestScore && !o.optString("episodeUrl").isEmpty()) { best = o; bestScore = score; }
        }
        log("search '" + title + "': " + r.length() + " results, best=" + (best == null ? "none" : best.optString("trackName")));
        return best != null && similar(best.optString("trackName"), title) >= 2 ? episode(best) : null;
    }

    private static void log(String m) { android.util.Log.i("DerashtudioDiag", m); }

    private static Episode episode(JSONObject o) {
        Episode e = new Episode();
        e.title = o.optString("trackName"); e.show = o.optString("collectionName"); e.audio = o.optString("episodeUrl");
        return e;
    }

    /** Finds the episode in an RSS feed by title and returns its audio enclosure. */
    private static Episode fromFeed(String feed, String title) {
        if (feed == null || feed.isEmpty()) return null;
        try {
            String xml = get(feed);
            Matcher item = Pattern.compile("<item[\\s>](.*?)</item>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(xml);
            Episode best = null; int bestScore = 1;
            while (item.find()) {
                String body = item.group(1);
                Matcher t = Pattern.compile("<title[^>]*>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</title>", Pattern.DOTALL).matcher(body);
                Matcher a = Pattern.compile("<enclosure[^>]*url=\"([^\"]+)\"", Pattern.CASE_INSENSITIVE).matcher(body);
                if (!t.find() || !a.find()) continue;
                String name = android.text.Html.fromHtml(t.group(1).trim(), 0).toString();
                int score = similar(name, title);
                if (score > bestScore) { best = new Episode(); best.title = name; best.audio = a.group(1).replace("&amp;", "&"); bestScore = score; }
            }
            log("feed match for '" + title + "': " + (best == null ? "none" : best.title));
            return best;
        } catch (Exception e) { log("feed failed: " + e); return null; }
    }

    /** Where the episode's audio is kept: fixed per link, so the project and its folder always match. */
    static File folderFor(android.content.Context c, String url) {
        String id;
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(url.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder(); for (int i = 0; i < 10; i++) b.append(String.format("%02x", h[i])); id = b.toString();
        } catch (Exception e) { id = String.valueOf(url.trim().hashCode()); }
        return new File(new File(c.getFilesDir(), "podcasts"), id);
    }
    static String localUri(android.content.Context c, String url) {
        return android.net.Uri.fromFile(new File(folderFor(c, url), "episode.audio")).toString();
    }

    // ---------- download ----------
    interface Progress { void set(String text); }

    /** Resumable download, following http→https redirects (podcast hosts chain several). */
    static File download(Episode e, File folder, Progress progress) throws Exception {
        folder.mkdirs();
        File ready = new File(folder, "episode.audio"), part = new File(folder, "episode.audio.part");
        if (ready.isFile() && ready.length() > 0) return ready;
        String target = follow(e.audio);
        long total = -1; int failures = 0;
        while (true) {
            long offset = part.length();
            if (total > 0 && offset >= total) break;
            HttpURLConnection h = open(target);
            if (offset > 0) h.setRequestProperty("Range", "bytes=" + offset + "-");
            try {
                int code = h.getResponseCode();
                if (code == 416 && offset > 0) break;
                if (code != 200 && code != 206) throw new IOException("El servidor del podcast respondió " + code + ".");
                if (code == 200 && offset > 0) { part.delete(); offset = 0; }
                long len = h.getContentLengthLong();
                if (len > 0) total = offset + len;
                try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(part, offset > 0)) {
                    byte[] b = new byte[65536]; int n; long written = offset; long shown = -1;
                    while ((n = in.read(b)) != -1) {
                        out.write(b, 0, n); written += n;
                        if (total > 0 && written * 100 / total != shown) { shown = written * 100 / total; progress.set("Descargando audio (" + shown + "%)"); }
                    }
                    out.getFD().sync();
                }
                break;
            } catch (java.net.SocketTimeoutException | java.net.SocketException t) {
                if (++failures > 6) throw new IOException("Se cortó la descarga del podcast. Vuelve a intentarlo: sigue donde se quedó.");
            } finally { h.disconnect(); }
        }
        if (!part.renameTo(ready)) throw new IOException("No se pudo guardar el audio del podcast.");
        return ready;
    }

    private static String follow(String url) throws Exception {
        for (int i = 0; i < 8; i++) {
            HttpURLConnection h = open(url);
            h.setInstanceFollowRedirects(false);
            h.setRequestMethod("HEAD");
            int code = h.getResponseCode();
            String next = h.getHeaderField("Location");
            h.disconnect();
            if (code / 100 != 3 || next == null) return url;
            url = new URL(new URL(url), next).toString();
        }
        return url;
    }

    // ---------- helpers ----------
    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(20000); h.setReadTimeout(30000);
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Derashtudio");
        h.setRequestProperty("Accept-Language", "en,es;q=0.8");
        return h;
    }
    private static String get(String url) throws Exception {
        String target = follow(url);
        HttpURLConnection h = open(target);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0 && b.size() < 8_000_000) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } finally { h.disconnect(); }
    }
    private static JSONArray itunes(String url) {
        try { JSONArray a = new JSONObject(get(url)).optJSONArray("results"); return a == null ? new JSONArray() : a; }
        catch (Exception e) { return new JSONArray(); }
    }
    private static String meta(String html, String property) {
        Matcher m = Pattern.compile("<meta[^>]+property=\"" + Pattern.quote(property) + "\"[^>]+content=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE).matcher(html);
        if (!m.find()) m = Pattern.compile("<meta[^>]+content=\"([^\"]*)\"[^>]+property=\"" + Pattern.quote(property) + "\"", Pattern.CASE_INSENSITIVE).matcher(html);
        return m.find(0) ? android.text.Html.fromHtml(m.group(1), 0).toString().trim() : null;
    }
    private static String enc(String s) throws Exception { return URLEncoder.encode(s.length() > 90 ? s.substring(0, 90) : s, "UTF-8"); }
    static String fold(String s) {
        return Normalizer.normalize(s == null ? "" : s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{Mn}+", "")
                .replaceAll("[^a-z0-9 ]+", " ").replaceAll("\\s+", " ").trim();
    }
    /** 0 = unrelated … 3 = same text. */
    static int similar(String a, String b) {
        String x = fold(a), y = fold(b);
        if (x.isEmpty() || y.isEmpty()) return 0;
        if (x.equals(y)) return 3;
        if (x.contains(y) || y.contains(x)) return 2;
        String[] w = y.split(" "); int hit = 0;
        for (String t : w) if (t.length() > 2 && (" " + x + " ").contains(" " + t + " ")) hit++;
        return hit * 3 >= w.length * 2 ? 1 : 0;
    }
}
