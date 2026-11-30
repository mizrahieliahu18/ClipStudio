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
        List<Suggestion> candidates=new ArrayList<>();
        cues.sort(Comparator.comparingDouble(x->x.a));
        if(!cues.isEmpty()) {
            for(int i=0; i<cues.size(); i++) {
                Suggestion first=cues.get(i);
                if(i>0&&first.a-cues.get(i-1).a<0.5)continue;
                double a=first.a,b=a;
                StringBuilder t=new StringBuilder();
                int complete=0;
                for(int j=i; j<cues.size(); j++) {
                    Suggestion q=cues.get(j);
                    if(q.b-a>58)break;
                    if(t.length()<1000)t.append(q.text).append(" ");
                    if(q.text.matches(".*[.!?¿¡]$"))complete++;
                    b=q.b;
                }
                if(b-a<28)continue;
                String value=t.toString().trim();
                String lower=value.toLowerCase(Locale.ROOT);
                int hits=0;
                for(String term:new String[] {
                    "por qué","imagínate","enseña","importante","historia","pregunta","respuesta","significa","aprendemos","por ejemplo","reflexión","nunca","siempre","torá","vida","personas"
                })if(lower.contains(term))hits++;
                double score=hits*3+complete*0.6+Math.min(2,value.length()/300.0);
                candidates.add(new Suggestion(a,Math.min(duration,b),value,score));
            }
        }
        else if(chapters!=null) {
            for(int i=0; i<chapters.length(); i++) {
                JSONObject ch=chapters.optJSONObject(i);
                if(ch!=null) {
                    double a=ch.optDouble("start_time",0),b=Math.min(a+58,ch.optDouble("end_time",duration));
                    if(b>a)candidates.add(new Suggestion(a,b,ch.optString("title","Capítulo"),1));
                }
            }
        }
        boolean semantic = false;
        if (useSemantic && !candidates.isEmpty() && !cues.isEmpty()) {
            try {
                candidates = SemanticRanker.rank(c, candidates, focus, status);
                semantic = true;
            } catch (Exception | LinkageError e) {
                android.util.Log.w("ClipStudio", "Modelo semántico no disponible", e);
                status.set("IA no disponible; se conservan las sugerencias por reglas.");
            }
        }
        candidates.sort((a,b)->Double.compare(b.score,a.score));
        List<Suggestion> picks=new ArrayList<>();
        for(Suggestion x:candidates) {
            boolean overlap=false;
            for(Suggestion y:picks)if(x.a<y.b+15&&x.b>y.a-15)overlap=true;
            if(!overlap)picks.add(x);
            if(picks.size()==4)break;
        }
        return new Search(duration,picks,semantic);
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
        req.addOption("--newline");
        req.addOption("--no-mtime");
        req.addOption("-o",new File(dir,"video.%(ext)s").getAbsolutePath());
        status.set("Descargando solo el intervalo solicitado…");
        boolean completed = false;
        try {
            YoutubeDL.getInstance().execute(req, null, (percent, eta, line) -> {
                if (percent >= 0 && percent <= 100) status.set("Descargando video (" + Math.round(percent) + "%)");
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

    static synchronized File editorialAudio(Context c, String url, File folder, Status status) throws Exception {
        init(c);
        File ready = new File(folder, "conference.audio");
        if (ready.isFile()) return ready;
        YoutubeDLRequest request = new YoutubeDLRequest(checkUrl(url));
        request.addOption("--no-playlist");
        request.addOption("-f", "bestaudio[ext=m4a]/bestaudio/best");
        request.addOption("-o", new File(folder, "download.%(ext)s").getAbsolutePath());
        status.set("Descargando audio completo, sin video HD…");
        YoutubeDL.getInstance().execute(request, null, (percent, eta, line) -> {
            if (percent >= 0 && percent <= 100) status.set("Descargando audio (" + Math.round(percent) + "%)");
            return kotlin.Unit.INSTANCE;
        });
        File file = mediaFile(folder, "download", false);
        if (!file.renameTo(ready)) throw new IOException("No se pudo guardar audio de la conferencia.");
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
