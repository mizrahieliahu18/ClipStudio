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

final class ClipEngine {
  interface Status {void set(String s);}
  static final class Suggestion {final double a,b;final String text;final double score; Suggestion(double a,double b,String t,double s){this.a=a;this.b=b;text=t;score=s;}}
  static final class Search {final double duration;final List<Suggestion> suggestions;Search(double d,List<Suggestion>s){duration=d;suggestions=s;}}
  private static native byte[] transcribeNative(String path,float[] pcm);
  private static boolean initialized=false;
  private static synchronized void init(Context c)throws Exception{if(!initialized){YoutubeDL.getInstance().init(c);FFmpeg.getInstance().init(c);initialized=true;}}
  static String checkUrl(String url){Uri u=Uri.parse(url.trim());String h=u.getHost();if(!"https".equals(u.getScheme())||h==null||!(h.equals("youtu.be")||h.equals("youtube.com")||h.endsWith(".youtube.com")))throw new IllegalArgumentException("Introduce un enlace HTTPS de YouTube.");return url.trim();}
  static Search search(Context c,String url,Status status)throws Exception{
    init(c);File dir=new File(c.getCacheDir(),"search-"+System.nanoTime());if(!dir.mkdirs())throw new IOException("Sin espacio de trabajo");
    try{
      status.set("Buscando duración y subtítulos de YouTube…");
      YoutubeDLRequest req=new YoutubeDLRequest(checkUrl(url));
      req.addOption("--no-playlist");req.addOption("--skip-download");req.addOption("--write-info-json");req.addOption("--write-subs");req.addOption("--write-auto-subs");req.addOption("--sub-langs","es,es-.*");req.addOption("--sub-format","json3");req.addOption("-o",new File(dir,"source.%(ext)s").getAbsolutePath());
      YoutubeDL.getInstance().execute(req);
      double duration=0;JSONArray chapters=null;File[] fs=dir.listFiles();List<Suggestion> cues=new ArrayList<>();
      if(fs!=null)for(File f:fs){if(f.getName().endsWith(".info.json")){JSONObject info=new JSONObject(read(f));duration=info.optDouble("duration",0);chapters=info.optJSONArray("chapters");}}
      if(!Double.isFinite(duration)||duration<=0)throw new IOException("No se pudo determinar la duración.");
      if(fs!=null)for(File f:fs){if(!f.getName().endsWith(".json3"))continue;JSONArray events=new JSONObject(read(f)).optJSONArray("events");if(events==null)continue;for(int i=0;i<events.length();i++){JSONObject e=events.optJSONObject(i);if(e==null)continue;JSONArray seg=e.optJSONArray("segs");if(seg==null)continue;StringBuilder t=new StringBuilder();for(int j=0;j<seg.length();j++){JSONObject q=seg.optJSONObject(j);if(q!=null)t.append(q.optString("utf8"));}String text=t.toString().replaceAll("\\s+"," ").trim();double a=e.optDouble("tStartMs",0)/1000,b=a+e.optDouble("dDurationMs",0)/1000;if(!text.isEmpty()&&b>a)cues.add(new Suggestion(a,b,text,0));}if(!cues.isEmpty())break;}
      List<Suggestion> candidates=new ArrayList<>();cues.sort(Comparator.comparingDouble(x->x.a));
      if(!cues.isEmpty()){for(int i=0;i<cues.size();i++){Suggestion first=cues.get(i);if(i>0&&first.a-cues.get(i-1).a<0.5)continue;double a=first.a,b=a;StringBuilder t=new StringBuilder();int complete=0;for(int j=i;j<cues.size();j++){Suggestion q=cues.get(j);if(q.b-a>58)break;if(t.length()<1000)t.append(q.text).append(" ");if(q.text.matches(".*[.!?¿¡]$"))complete++;b=q.b;}if(b-a<28)continue;String value=t.toString().trim();String lower=value.toLowerCase(Locale.ROOT);int hits=0;for(String term:new String[]{"por qué","imagínate","enseña","importante","historia","pregunta","respuesta","significa","aprendemos","por ejemplo","reflexión","nunca","siempre","torá","vida","personas"})if(lower.contains(term))hits++;double score=hits*3+complete*0.6+Math.min(2,value.length()/300.0);candidates.add(new Suggestion(a,Math.min(duration,b),value,score));}}
      else if(chapters!=null){for(int i=0;i<chapters.length();i++){JSONObject ch=chapters.optJSONObject(i);if(ch!=null){double a=ch.optDouble("start_time",0),b=Math.min(a+58,ch.optDouble("end_time",duration));if(b>a)candidates.add(new Suggestion(a,b,ch.optString("title","Capítulo"),1));}}}
      candidates.sort((a,b)->Double.compare(b.score,a.score));List<Suggestion> picks=new ArrayList<>();for(Suggestion x:candidates){boolean overlap=false;for(Suggestion y:picks)if(x.a<y.b+15&&x.b>y.a-15)overlap=true;if(!overlap)picks.add(x);if(picks.size()==4)break;}return new Search(duration,picks);
    }finally{File[] fs=dir.listFiles();if(fs!=null)for(File f:fs)f.delete();dir.delete();}
  }
  static File download(Context c,String url,double a,double b,Status status)throws Exception{
    init(c);if(!Double.isFinite(a)||!Double.isFinite(b)||a<0||b<=a)throw new IllegalArgumentException("Intervalo incorrecto.");
    File dir=new File(c.getCacheDir(),"clip-"+System.nanoTime());if(!dir.mkdirs())throw new IOException("No se pudo crear carpeta.");
    YoutubeDLRequest req=new YoutubeDLRequest(checkUrl(url));req.addOption("--no-playlist");req.addOption("--download-sections",String.format(Locale.US,"*%.3f-%.3f",a,b));req.addOption("-f","bv*[height<=1080][ext=mp4]+ba[ext=m4a]/b[height<=1080][ext=mp4]/b[height<=720]");req.addOption("--merge-output-format","mp4");req.addOption("--no-mtime");req.addOption("-o",new File(dir,"video.%(ext)s").getAbsolutePath());
    status.set("Descargando solo el intervalo solicitado…");
    YoutubeDL.getInstance().execute(req);
    File[] fs=dir.listFiles();if(fs!=null)for(File f:fs)if(f.isFile()&&f.getName().startsWith("video.")&&!f.getName().endsWith(".part")&&!f.getName().endsWith(".ytdl")&&f.length()>0)return f;
    throw new IOException("YouTube no devolvió el video.");
  }
  static String transcribe(Context c,Uri source,double a,double b,Status status)throws Exception{
    if(b-a>180)throw new IllegalArgumentException("Para mantener el modo rápido, selecciona hasta 3 minutos por transcripción.");
    init(c);File input=null;boolean copied=false;File pcm=File.createTempFile("audio-",".pcm",c.getCacheDir());
    try{
      if("file".equals(source.getScheme()))input=new File(source.getPath());else{input=File.createTempFile("source-",".video",c.getCacheDir());copied=true;status.set("Preparando archivo local…");try(InputStream in=c.getContentResolver().openInputStream(source);OutputStream out=new FileOutputStream(input)){if(in==null)throw new IOException("No se pudo leer video");transfer(in,out);}}
      status.set("Extrayendo audio del fragmento…");
      String bin=new File(c.getApplicationInfo().nativeLibraryDir,"libffmpeg.so").getAbsolutePath();
      ProcessBuilder pb=new ProcessBuilder(bin,"-hide_banner","-loglevel","error","-y","-ss",String.format(Locale.US,"%.3f",a),"-i",input.getAbsolutePath(),"-t",String.format(Locale.US,"%.3f",b-a),"-vn","-ac","1","-ar","16000","-f","f32le",pcm.getAbsolutePath());
      pb.environment().put("LD_LIBRARY_PATH",new File(c.getNoBackupFilesDir(),"youtubedl-android/packages/ffmpeg/usr/lib").getAbsolutePath()+":"+c.getApplicationInfo().nativeLibraryDir);pb.redirectErrorStream(true);Process p=pb.start();String output;try(InputStream in=p.getInputStream()){output=new String(in.readAllBytes(),StandardCharsets.UTF_8);}if(p.waitFor()!=0)throw new IOException("Error de audio: "+output);
      if(pcm.length()==0||pcm.length()>16000L*4*185)throw new IOException("Audio vacío o demasiado largo.");
      float[] samples=new float[(int)(pcm.length()/4)];try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(pcm)))){for(int i=0;i<samples.length;i++)samples[i]=Float.intBitsToFloat(Integer.reverseBytes(in.readInt()));}
      File model=new File(c.getFilesDir(),"ggml-tiny-q5_1.bin");if(!model.isFile()||model.length()<25000000){status.set("Descargando modelo Whisper (solo primera vez)…");File tmp=new File(c.getFilesDir(),"whisper.part");HttpURLConnection connection=(HttpURLConnection)new URL("https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q5_1.bin").openConnection();connection.setConnectTimeout(20000);connection.setReadTimeout(60000);try(InputStream in=connection.getInputStream();OutputStream out=new FileOutputStream(tmp)){transfer(in,out);}finally{connection.disconnect();}if(tmp.length()<25000000||!tmp.renameTo(model))throw new IOException("Modelo incompleto");}
      status.set("Whisper: transcribiendo solamente el fragmento…");System.loadLibrary("clipwhisper");return new String(transcribeNative(model.getAbsolutePath(),samples),StandardCharsets.UTF_8).trim();
    }finally{pcm.delete();if(copied&&input!=null)input.delete();}
  }
  private static void transfer(InputStream in,OutputStream out)throws IOException{byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}
  private static String read(File f)throws IOException{try(InputStream in=new FileInputStream(f)){return new String(in.readAllBytes(),StandardCharsets.UTF_8);}}
}
