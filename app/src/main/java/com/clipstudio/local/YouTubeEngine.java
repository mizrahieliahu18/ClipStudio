package com.clipstudio.local;
import android.content.Context;
import android.net.Uri;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.ffmpeg.FFmpeg;
import java.io.*;
import java.net.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
final class YouTubeEngine  {
    interface Status  {
        void set(String s);
    }
    static final class Suggestion  {
        final double a,b;
        final String text;
        final double score;
        Suggestion(double a,double b,String t,double s) {
            this.a=a;
            this.b=b;
            text=t;
            score=s;
        }
    }
    static final class Search  {
        final double duration;
        final List<Suggestion> suggestions;
        final boolean semantic;
        Search(double d,List<Suggestion>s) {
            this(d, s, false);
        }
        Search(double d, List<Suggestion> s, boolean semantic) {
            duration=d;
            suggestions=s;
            this.semantic=semantic;
        }
    }
    private static boolean initialized=false;
    static synchronized void init(Context c)throws Exception {
        if(!initialized) {
            YoutubeDL.getInstance().init(c);
            FFmpeg.getInstance().init(c);
            initialized=true;
        }
    }
    static synchronized void updateDaily(Context c)  {
        android.content.SharedPreferences prefs = c.getSharedPreferences("yt_dlp", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long last = prefs.getLong("last_attempt", 0);
        if (last > 0 && now >= last && now - last < 86400000L) return;
        if (!prefs.edit().putLong("last_attempt", now).commit()) return;
        try  {
            init(c);
            YoutubeDL.getInstance().updateYoutubeDL(c, YoutubeDL.UpdateChannel._STABLE);
        } catch (Exception e)  {
            android.util.Log.w("ClipStudio", "No se pudo actualizar yt-dlp; se conserva la versión instalada", e);
        }
    }
    static String checkUrl(String url) {
        Uri u=Uri.parse(url.trim());
        String h=u.getHost();
        if(!"https".equals(u.getScheme())||h==null||!(h.equals("youtu.be")||h.equals("youtube.com")||h.endsWith(".youtube.com")))throw new IllegalArgumentException("Introduce un enlace HTTPS de YouTube.");
        return url.trim();
    }
    static boolean sameVideo(String a, String b) {
        String first = videoId(a), second = videoId(b);
        return first != null && first.equals(second);
    }

    private static String videoId(String url) {
        try {
            Uri uri = Uri.parse(checkUrl(url));
            String host = uri.getHost();
            String id = null;
            if ("youtu.be".equals(host)) {
                List<String> path = uri.getPathSegments();
                if (!path.isEmpty()) id = path.get(0);
            } else if ("/watch".equals(uri.getPath())) id = uri.getQueryParameter("v");
            else {
                List<String> path = uri.getPathSegments();
                if (path.size() >= 2 && Arrays.asList("live", "shorts", "embed").contains(path.get(0))) {
                    id = path.get(1);
                }
            }
            return id != null && id.matches("[A-Za-z0-9_-]{11}") ? id : null;
        } catch (Exception e) { return null; }
    }

    static synchronized Search search(Context c,String url,boolean useSemantic,String focus,Status status)throws Exception {
        EditorialProject.Timeline saved = EditorialProject.savedTimeline(c, url);
        if (saved != null) {
            status.set("Reutilizando transcripción completa guardada…");
            // A subtitles-only source does not reliably contain the full media duration.
            // Use its available timed speech for ranking; manual range falls back to metadata.
            return rank(c, saved.duration, saved.cues, null, useSemantic, focus, status);
        }
        init(c);
        File dir=new File(c.getCacheDir(),"search-"+System.nanoTime());
        if(!dir.mkdirs())throw new IOException("Sin espacio de trabajo");
        try {
            status.set("Buscando duración y subtítulos de YouTube…");
            YoutubeDLRequest req=new YoutubeDLRequest(checkUrl(url));
            req.addOption("--no-playlist");
            req.addOption("--skip-download");
            req.addOption("--write-info-json");
            req.addOption("--write-subs");
            req.addOption("--write-auto-subs");
            req.addOption("--sub-langs","es,es-.*");
            req.addOption("--sub-format","json3");
            req.addOption("-o",new File(dir,"source.%(ext)s").getAbsolutePath());
            YoutubeDL.getInstance().execute(req);
            double duration=0;
            JSONArray chapters=null;
            File[] fs=dir.listFiles();
            List<Suggestion> cues=new ArrayList<>();
            if(fs!=null)for(File f:fs) {
                if(f.getName().endsWith(".info.json")) {
                    JSONObject info=new JSONObject(read(f));
                    duration=info.optDouble("duration",0);
                    chapters=info.optJSONArray("chapters");
                }
            }
            if(!Double.isFinite(duration)||duration<=0)throw new IOException("No se pudo determinar la duración.");
            if(fs!=null)for(File f:fs) {
                if(!f.getName().endsWith(".json3"))continue;
                JSONArray events=new JSONObject(read(f)).optJSONArray("events");
                if(events==null)continue;
                for(int i=0; i<events.length(); i++) {
                    JSONObject e=events.optJSONObject(i);
                    if(e==null)continue;
                    JSONArray seg=e.optJSONArray("segs");
                    if(seg==null)continue;
                    StringBuilder t=new StringBuilder();
                    for(int j=0; j<seg.length(); j++) {
                        JSONObject q=seg.optJSONObject(j);
                        if(q!=null)t.append(q.optString("utf8"));
                    }
                    String text=t.toString().replaceAll("\\s+"," ").trim();
                    double a=e.optDouble("tStartMs",0)/1000,b=a+e.optDouble("dDurationMs",0)/1000;
                    if(!text.isEmpty()&&b>a)cues.add(new Suggestion(a,b,text,0));
                }
                if(!cues.isEmpty())break;
            }
            return rank(c, duration, cues, chapters, useSemantic, focus, status);
        }finally {
            File[] fs=dir.listFiles();
            if(fs!=null)for(File f:fs)f.delete();
            dir.delete();
        }
    }
    static Search rank(Context c, double duration, List<Suggestion> cues, JSONArray chapters,
                       boolean useSemantic, String focus, Status status) throws Exception {
        return rank(c,duration,cues,useSemantic,focus,4,60,status);
    }

    static Search rank(Context c,double duration,List<Suggestion> cues,boolean useSemantic,
                       String focus,int count,int limit,Status status) throws Exception {
        List<Captions.Cue> speech=new ArrayList<>();
        // JSON3 rolling captions can repeat prior text. Keep timestamp order, drop exact repeats.
        List<Suggestion> ordered=new ArrayList<>(cues);
        ordered.sort(Comparator.comparingDouble(x->x.a));
        Suggestion previous=null;
        for(Suggestion s:ordered) {
            if(previous!=null && previous.text.equals(s.text) && s.a<previous.b+0.2)continue;
            speech.add(new Captions.Cue(s.a,s.b,s.text));
            previous=s;
        }
        List<Suggestion> candidates=new ArrayList<>();
        for(ClipSelector.Moment m:ClipSelector.candidates(speech,duration,limit))
            candidates.add(new Suggestion(m.start,m.end,m.text,m.score));
        boolean semantic=false;
        if(useSemantic&&!candidates.isEmpty()) {
            try {
                candidates=SemanticRanker.rank(c,candidates,focus,status);
                semantic=true;
            } catch(Exception|LinkageError e) {
                android.util.Log.w("Derashtudio","Clasificación semántica no disponible",e);
                status.set("Clasificando por límites de ideas y pausas.");
            }
        }
        List<ClipSelector.Moment> moments=new ArrayList<>();
        for(Suggestion s:candidates)moments.add(new ClipSelector.Moment(s.a,s.b,s.text,s.score));
        List<Suggestion> picked=new ArrayList<>();
        for(ClipSelector.Moment m:ClipSelector.select(moments,count))
            picked.add(new Suggestion(m.start,m.end,m.text,m.score));
        return new Search(duration,picked,semantic);
    }

    static synchronized File download(Context c,String url,double a,double b,Status status)throws Exception {
        init(c);
        if(!Double.isFinite(a)||!Double.isFinite(b)||a<0||b<=a)throw new IllegalArgumentException("Intervalo incorrecto.");
        File dir=new File(c.getFilesDir(),"clip-"+System.nanoTime());
        if(!dir.mkdirs())throw new IOException("No se pudo crear carpeta.");
        YoutubeDLRequest req=new YoutubeDLRequest(checkUrl(url));
        req.addOption("--no-playlist");
        req.addOption("--download-sections",String.format(Locale.US,"*%.3f-%.3f",a,b));
        req.addOption("-f","bv*[height<=1080][ext=mp4]+ba[ext=m4a]/b[height<=1080][ext=mp4]/b[height<=720]");
        req.addOption("--merge-output-format","mp4");
        req.addOption("--force-keyframes-at-cuts");
        req.addOption("--concurrent-fragments","4");
        req.addOption("--newline");
        req.addOption("--no-mtime");
        req.addOption("-o",new File(dir,"video.%(ext)s").getAbsolutePath());
        status.set("Descargando solo el intervalo solicitado…");
        boolean completed = false;
        try {
            YoutubeDL.getInstance().execute(req, CLIP_PROCESS, (percent, eta, line) -> {
                if (percent >= 0 && percent <= 100) status.set("Descargando video (" + Math.round(percent) + "%)");
                else if(line!=null){java.util.regex.Matcher time=java.util.regex.Pattern.compile("time=(\\d+):(\\d+):(\\d+(?:\\.\\d+)?)").matcher(line);if(time.find()){double done=3600*Double.parseDouble(time.group(1))+60*Double.parseDouble(time.group(2))+Double.parseDouble(time.group(3));status.set("Procesando intervalo ("+(int)Math.min(99,100*done/(b-a))+"%)");}}
                return kotlin.Unit.INSTANCE;
            });
            File result = mediaFile(dir, "video", true);
            completed = true;
            return result;
        } finally {
            if (!completed) {
                File[] files = dir.listFiles();
                if (files != null) for (File f : files) f.delete();
                dir.delete();
            }
        }
    }

    private static File mediaFile(File dir, String prefix, boolean video) throws IOException {
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                String name = f.getName().toLowerCase(Locale.ROOT);
                if (!f.isFile() || f.length() == 0 || !name.matches(
                        java.util.regex.Pattern.quote(prefix) + "\\.(mp4|m4a|webm|mkv|opus|ogg|aac|mp3|wav|flac)")) continue;
                try (android.media.MediaMetadataRetriever meta = new android.media.MediaMetadataRetriever()) {
                    meta.setDataSource(f.getAbsolutePath());
                    long duration = Long.parseLong(meta.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION));
                    String track = meta.extractMetadata(video ? android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO
                            : android.media.MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
                    if (duration > 0 && "yes".equalsIgnoreCase(track)) return f;
                } catch (Exception ignored) {}
            }
        }
        throw new IOException(video ? "No se recibió un video reproducible." : "No se recibió audio reproducible.");
    }

    private static final String AUDIO_PROCESS = "derashtudio-audio", CLIP_PROCESS = "derashtudio-clip";
    /** Pausing must stop yt-dlp itself; otherwise it keeps writing and the next run starts over. */
    static void stopDownloads() {
        try { YoutubeDL.getInstance().destroyProcessById(AUDIO_PROCESS); } catch (Throwable ignored) { }
        try { YoutubeDL.getInstance().destroyProcessById(CLIP_PROCESS); } catch (Throwable ignored) { }
    }

    static synchronized File editorialAudio(Context c, String url, File folder, Status status) throws Exception {
        init(c);
        File ready = new File(folder, "conference.audio");
        if (ready.isFile()) return ready;
        try {
            // The long transfer runs in our own foreground-service thread, not in the yt-dlp child
            // process: some phones freeze that child while the app is in the background.
            return directAudio(url, folder, ready, status);
        } catch (java.util.concurrent.CancellationException e) {
            throw e;
        } catch (Exception e) {
            android.util.Log.w("Derashtudio", "Descarga directa no disponible; se usa yt-dlp", e);
        }
        YoutubeDLRequest request = new YoutubeDLRequest(checkUrl(url));
        request.addOption("--no-playlist");
        request.addOption("-f", AUDIO_FORMAT);
        request.addOption("--http-chunk-size", "10M");
        request.addOption("--continue");
        request.addOption("--concurrent-fragments", "4");
        request.addOption("-o", new File(folder, "download.%(ext)s").getAbsolutePath());
        status.set("Descargando audio completo, sin video HD…");
        YoutubeDL.getInstance().execute(request, AUDIO_PROCESS, (percent, eta, line) -> {
            if (percent >= 0 && percent <= 100) status.set("Descargando audio (" + Math.round(percent) + "%)");
            return kotlin.Unit.INSTANCE;
        });
        File file = mediaFile(folder, "download", false);
        if (!file.renameTo(ready)) throw new IOException("No se pudo guardar audio de la conferencia.");
        return ready;
    }

    // Whisper only needs 16 kHz mono: the smallest audio stream is enough and is 2-3x lighter.
    private static final String AUDIO_FORMAT = "worstaudio[ext=m4a]/worstaudio[acodec^=opus]/bestaudio[ext=m4a]/bestaudio";
    private static final long CHUNK = 10L * 1024 * 1024; // YouTube does not throttle 10 MB ranges

    private static String audioUrl(String url) throws Exception {
        YoutubeDLRequest request = new YoutubeDLRequest(checkUrl(url));
        request.addOption("--no-playlist");
        request.addOption("-f", AUDIO_FORMAT);
        request.addOption("-g");
        String out = YoutubeDL.getInstance().execute(request, AUDIO_PROCESS, null).getOut();
        for (String line : out.split("\\r?\\n")) if (line.trim().startsWith("https://")) return line.trim();
        throw new IOException("yt-dlp no devolvió un enlace de audio.");
    }

    /** Resumable download in 10 MB ranges; the partial file survives pauses and app restarts. */
    private static File directAudio(String url, File folder, File ready, Status status) throws Exception {
        File part = new File(folder, "conference.audio.part");
        status.set("Preparando descarga de audio…");
        String media = audioUrl(url);
        long total = -1;
        int failures = 0;
        while (true) {
            long offset = part.length();
            if (total > 0 && offset >= total) break;
            java.net.HttpURLConnection http = (java.net.HttpURLConnection) new URL(media).openConnection();
            http.setConnectTimeout(20000);
            http.setReadTimeout(30000);
            http.setRequestProperty("Range", "bytes=" + offset + "-" + (offset + CHUNK - 1));
            try {
                int code = http.getResponseCode();
                if (code == 416 && offset > 0) break; // already complete
                if (code == 403 || code == 410) { // signed link expired: ask yt-dlp for a fresh one
                    if (++failures > 3) throw new IOException("YouTube rechazó la descarga (" + code + ").");
                    media = audioUrl(url);
                    continue;
                }
                if (code != 206 && code != 200) throw new IOException("Respuesta inesperada de YouTube: " + code);
                String range = http.getHeaderField("Content-Range");
                if (range != null && range.contains("/")) {
                    try { total = Long.parseLong(range.substring(range.lastIndexOf('/') + 1).trim()); } catch (NumberFormatException ignored) { }
                } else if (code == 200) {
                    total = http.getContentLengthLong();
                    if (offset > 0) { part.delete(); offset = 0; } // server ignored Range: restart cleanly
                }
                try (java.io.InputStream in = http.getInputStream();
                     java.io.FileOutputStream out = new java.io.FileOutputStream(part, offset > 0)) {
                    byte[] buffer = new byte[65536];
                    int n;
                    long written = offset;
                    while ((n = in.read(buffer)) != -1) {
                        out.write(buffer, 0, n);
                        written += n;
                        if (total > 0) status.set("Descargando audio (" + (100 * written / total) + "%)");
                    }
                    out.getFD().sync();
                }
                failures = 0;
                if (code == 200 || total <= 0) break;
            } catch (java.net.SocketTimeoutException timeout) {
                if (++failures > 5) throw timeout; // keep the partial file; next attempt resumes
            } finally {
                http.disconnect();
            }
        }
        if (part.length() == 0) throw new IOException("No se recibió audio.");
        if (!part.renameTo(ready)) throw new IOException("No se pudo guardar audio de la conferencia.");
        return ready;
    }

    static synchronized List<Suggestion> editorialCaptions(Context c, String url, Status status) throws Exception {
        init(c);
        File dir = new File(c.getCacheDir(), "editorial-captions-" + System.nanoTime());
        if (!dir.mkdirs()) throw new IOException("Sin espacio de trabajo.");
        try {
            YoutubeDLRequest req = new YoutubeDLRequest(checkUrl(url));
            req.addOption("--no-playlist");
            req.addOption("--skip-download");
            req.addOption("--write-subs");
            req.addOption("--write-auto-subs");
            req.addOption("--sub-langs", "es,es-.*");
            req.addOption("--sub-format", "json3");
            req.addOption("-o", new File(dir, "source.%(ext)s").getAbsolutePath());
            status.set("Descargando subtítulos originales de YouTube…");
            YoutubeDL.getInstance().execute(req);
            File[] files = dir.listFiles();
            List<Suggestion> result = new ArrayList<>();
            if (files == null) return result;
            Arrays.sort(files, Comparator.comparing(File::getName));
            for (File file : files) {
                if (!file.getName().endsWith(".json3")) continue;
                JSONArray events = new JSONObject(read(file)).optJSONArray("events");
                if (events == null) continue;
                for (int i = 0; i < events.length(); i++) {
                    JSONObject e = events.optJSONObject(i);
                    if (e == null) continue;
                    JSONArray segs = e.optJSONArray("segs");
                    if (segs == null) continue;
                    StringBuilder text = new StringBuilder();
                    for (int j = 0; j < segs.length(); j++) {
                        JSONObject seg = segs.optJSONObject(j);
                        if (seg != null) text.append(seg.optString("utf8"));
                    }
                    String value = text.toString().replaceAll("\\s+", " ").trim();
                    double a = e.optDouble("tStartMs", 0) / 1000;
                    double b = a + e.optDouble("dDurationMs", 0) / 1000;
                    if (b > a && !value.isEmpty()) result.add(new Suggestion(a, b, value, 0));
                }
                if (!result.isEmpty()) break;
            }
            result.sort(Comparator.comparingDouble(x -> x.a));
            return result;
        } finally {
            File[] files = dir.listFiles();
            if (files != null) for (File f : files) f.delete();
            dir.delete();
        }
    }

    private static String read(File f) throws IOException  {
        try (InputStream in = new FileInputStream(f))  {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
