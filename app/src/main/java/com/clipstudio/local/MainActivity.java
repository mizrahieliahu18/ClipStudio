package com.clipstudio.local;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.ContentValues;
import android.net.Uri;
import android.provider.MediaStore;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.*;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Effect;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.OverlayEffect;
import androidx.media3.effect.TextOverlay;
import androidx.media3.effect.OverlaySettings;
import android.graphics.Typeface;
import android.text.style.StyleSpan;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.BackgroundColorSpan;
import androidx.media3.transformer.*;
import java.io.*;
import java.util.*;

@UnstableApi
public class MainActivity extends Activity {
  private Uri source;
  private VideoView player;
  private EditText start,end,caption;
  private Spinner style;
  private boolean working=false;
  private EditText youtube;
  private String activeUrl;
  private ClipEngine.Search searchResult;
  private final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
  private void note(String s){runOnUiThread(()->{if(!isDestroyed())status.setText(s);});}
  private void task(Runnable r){if(working){note("Hay una tarea en curso.");return;}working=true;worker.execute(()->{try{r.run();}finally{runOnUiThread(()->working=false);}});}
  private void loadSource(Uri uri){source=uri;player.stopPlayback();player.setOnPreparedListener(m->{start.setText("0");end.setText(String.valueOf(Math.min(60,m.getDuration()/1000.0)));caption.setText("");player.seekTo(1);status.setText("Video listo · "+(m.getDuration()/1000)+" s");});player.setOnErrorListener((m,w,e)->{status.setText("No se pudo reproducir el video");return true;});player.setVideoURI(uri);}
  private void findYouTube(){final String url;try{url=ClipEngine.checkUrl(youtube.getText().toString());}catch(Exception e){note(e.getMessage());return;}task(()->{try{ClipEngine.Search result=ClipEngine.search(this,url,this::note);runOnUiThread(()->{activeUrl=url;searchResult=result;showSuggestions();});}catch(Exception e){note("YouTube: "+e.getMessage()+". Puedes importar un video local.");}});}
  private String time(double x){long s=(long)x;return String.format(java.util.Locale.ROOT,"%02d:%02d:%02d",s/3600,(s/60)%60,s%60);}
  private void showSuggestions(){if(searchResult==null)return;List<ClipEngine.Suggestion> list=searchResult.suggestions;String[] items=new String[list.size()+1];for(int i=0;i<list.size();i++){ClipEngine.Suggestion x=list.get(i);items[i]=time(x.a)+" – "+time(x.b)+"\\n"+x.text.substring(0,Math.min(110,x.text.length()));}items[list.size()]="Elegir intervalo manual";new android.app.AlertDialog.Builder(this).setTitle(list.isEmpty()?"No hay subtítulos/capítulos utilizables":"Fragmentos sugeridos por reglas de texto").setItems(items,(d,i)->{if(i==list.size())manualYouTube();else downloadClip(list.get(i).a,list.get(i).b);}).show();}
  private void manualYouTube(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);label(l,"Inicio en segundos (video completo)");EditText a=number(l,"0");label(l,"Fin en segundos");EditText b=number(l,String.valueOf(Math.min(60,searchResult.duration)));new android.app.AlertDialog.Builder(this).setTitle("Duración: "+time(searchResult.duration)).setView(l).setNegativeButton("Cancelar",null).setPositiveButton("Descargar",(d,w)->{double aa=seconds(a),bb=seconds(b);if(aa>=0&&bb>aa&&bb<=searchResult.duration)downloadClip(aa,bb);else note("Intervalo inválido.");}).show();}
  private void downloadClip(double a,double b){final String url=activeUrl;task(()->{try{File f=ClipEngine.download(this,url,a,b,this::note);runOnUiThread(()->loadSource(Uri.fromFile(f)));}catch(Exception e){note("Descarga: "+e.getMessage());}});}
  private void transcribe(){if(!valid())return;final Uri uri=source;final double a=seconds(start),b=seconds(end);player.pause();task(()->{try{String text=ClipEngine.transcribe(this,uri,a,b,this::note);runOnUiThread(()->{caption.setText(text);status.setText(text.isEmpty()?"No se detectaron palabras":"Transcripción lista. Corrige el texto si es necesario.");});}catch(Throwable e){note("Whisper: "+e.getMessage());}});}
  private List<Cue> previewCues=Collections.emptyList();
  private static class Cue { final double start,end; final String text; Cue(double a,double b,String t){start=a;end=b;text=t;} }
  private String at(List<Cue> cues,double seconds){for(Cue c:cues)if(seconds>=c.start&&seconds<c.end)return c.text;return "";}
  private List<Cue> parseCues(){List<Cue> cues=new ArrayList<>();String raw=caption.getText().toString().trim();if(raw.isEmpty())return cues;double len=seconds(end)-seconds(start);if(!raw.contains("|")){cues.add(new Cue(0,len,raw));return cues;}double previous=0;for(String line:raw.split("\\r?\\n")){if(line.trim().isEmpty())continue;String[] parts=line.split("\\|",3);if(parts.length!=3)throw new IllegalArgumentException("Usa inicio | fin | texto, una frase por línea.");double a=Double.parseDouble(parts[0].trim()),b=Double.parseDouble(parts[1].trim());if(!Double.isFinite(a)||!Double.isFinite(b)||a<previous||b<=a||b>len+0.001||parts[2].trim().isEmpty())throw new IllegalArgumentException("Revisa los tiempos de las frases: deben estar ordenados y dentro del clip.");cues.add(new Cue(a,b,parts[2].trim()));previous=b;}return cues;}
  private String wrapCaption(String text){StringBuilder out=new StringBuilder();int n=0;for(String word:text.split("\\s+")){if(n>0&&n+1+word.length()>23){out.append('\n');n=0;}if(n>0){out.append(' ');n++;}out.append(word);n+=word.length();}return out.toString();}
  private TextView status,overlay;
  private Spinner color;
  private Transformer transformer;
  private Button export;
  private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
  private final Runnable previewLoop=new Runnable(){public void run(){if(player!=null && player.isPlaying()){int stop=(int)(seconds(end)*1000); if(stop>0 && player.getCurrentPosition()>=stop){player.pause();overlay.setText("");}else{overlay.setText(at(previewCues,player.getCurrentPosition()/1000.0-seconds(start)));}}handler.postDelayed(this,150);}};
  private double seconds(EditText e){try{return Double.parseDouble(e.getText().toString());}catch(Exception x){return -1;}}
  private void label(LinearLayout l,String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(16);l.addView(t);}
  private EditText number(LinearLayout l,String s){EditText e=new EditText(this);e.setInputType(8194);e.setText(s);l.addView(e);return e;}
  private Button button(LinearLayout l,String s,Runnable r){Button b=new Button(this);b.setText(s);l.addView(b);b.setOnClickListener(v->r.run());return b;}
  @Override public void onCreate(Bundle b){super.onCreate(b);ScrollView scroll=new ScrollView(this);LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(24,32,24,32);scroll.addView(l);setContentView(scroll);
    scroll.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
    scroll.requestApplyInsets();
    label(l,"ClipStudio · Editor local");label(l,"Recorta, edita y exporta");
    l.setBackgroundColor(Color.rgb(20,24,34));
    label(l,"YouTube (videos propios o autorizados)");youtube=new EditText(this);youtube.setSingleLine(true);youtube.setHint("https://youtu.be/...");youtube.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);l.addView(youtube);button(l,"Buscar fragmentos de YouTube",()->findYouTube());button(l,"Ver sugerencias anteriores",()->showSuggestions());
    button(l,"Elegir video",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("video/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,10);});
    android.widget.FrameLayout frame=new android.widget.FrameLayout(this);l.addView(frame,new LinearLayout.LayoutParams(-1,420));player=new VideoView(this);frame.addView(player,new android.widget.FrameLayout.LayoutParams(-1,-1));overlay=new TextView(this);overlay.setTextSize(24);overlay.setGravity(17);overlay.setShadowLayer(3,1,1,Color.BLACK);android.widget.FrameLayout.LayoutParams p=new android.widget.FrameLayout.LayoutParams(-1,-2,android.view.Gravity.BOTTOM);p.bottomMargin=30;frame.addView(overlay,p);
    label(l,"Inicio (segundos)");start=number(l,"0");label(l,"Fin (segundos)");end=number(l,"60");
    button(l,"Transcribir solo este clip (Whisper)",()->transcribe());
    label(l,"Subtítulos del clip");label(l,"Texto fijo o una frase por línea: inicio | fin | texto (segundos relativos al clip)");caption=new EditText(this);caption.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);caption.setMinLines(3);caption.setHint("0 | 3 | Primera frase\n3 | 6 | Segunda frase");l.addView(caption);
    color=new Spinner(this);color.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Blanco","Amarillo","Verde"}));l.addView(color);
    style=new Spinner(this);style.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Clásico","Negrita","Bloque oscuro"}));l.addView(style);
    button(l,"Previsualizar fragmento",()->{if(!valid())return;try{previewCues=parseCues();}catch(Exception e){status.setText("Subtítulos: "+e.getMessage());return;}overlay.setText(at(previewCues,0));overlay.setTextColor(chosenColor());overlay.setTypeface(null,style.getSelectedItemPosition()==1?Typeface.BOLD:Typeface.NORMAL);overlay.setBackgroundColor(style.getSelectedItemPosition()==2?0xbb000000:Color.TRANSPARENT);player.seekTo((int)(seconds(start)*1000));player.start();});
    export=button(l,"Exportar MP4 vertical",()->render());status=new TextView(this);l.addView(status);handler.post(previewLoop);
  }
  private int chosenColor(){return color.getSelectedItemPosition()==1?Color.YELLOW:color.getSelectedItemPosition()==2?Color.GREEN:Color.WHITE;}
  private boolean valid(){if(source==null||seconds(start)<0||seconds(end)<=seconds(start)|| (player.getDuration()>0&&seconds(end)*1000>player.getDuration()+100)){status.setText("Selecciona un video y un intervalo válido.");return false;}return true;}
  @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r==10&&c==RESULT_OK&&d!=null){loadSource(d.getData());}}
  private void render(){if(working){note("Hay una tarea en curso.");return;}if(!valid())return;player.pause();export.setEnabled(false);status.setText("Exportando…");try{
    File out=new File(getCacheDir(),"clip-"+System.currentTimeMillis()+".mp4");
    MediaItem item=new MediaItem.Builder().setUri(source).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setStartPositionMs((long)(seconds(start)*1000)).setEndPositionMs((long)(seconds(end)*1000)).build()).build();
    List<Effect> effects=new ArrayList<>();effects.add(Presentation.createForAspectRatio(9f/16f,Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP));effects.add(Presentation.createForHeight(1920));
    final List<Cue> cues=parseCues();final int tint=chosenColor(), mode=style.getSelectedItemPosition();
    if(!cues.isEmpty()){TextOverlay dynamic=new TextOverlay(){
      @Override public SpannableString getText(long us){String value=wrapCaption(at(cues,us/1000000.0));boolean hidden=value.isEmpty();SpannableString t=new SpannableString(hidden?" ":value);t.setSpan(new ForegroundColorSpan(hidden?Color.TRANSPARENT:tint),0,t.length(),0);t.setSpan(new AbsoluteSizeSpan(64),0,t.length(),0);if(mode==1)t.setSpan(new StyleSpan(Typeface.BOLD),0,t.length(),0);if(mode==2&&!hidden)t.setSpan(new BackgroundColorSpan(0xbb000000),0,t.length(),0);return t;}
      @Override public OverlaySettings getOverlaySettings(long us){return new OverlaySettings.Builder().setBackgroundFrameAnchor(0f,-0.65f).build();}
    };effects.add(new OverlayEffect(Collections.singletonList(dynamic)));}
    EditedMediaItem edited=new EditedMediaItem.Builder(item).setEffects(new Effects(Collections.emptyList(),effects)).build();
    transformer=new Transformer.Builder(this).addListener(new Transformer.Listener(){
      @Override public void onCompleted(Composition composition,ExportResult result){new Thread(()->save(out)).start();}
      @Override public void onError(Composition composition,ExportResult result,ExportException error){status.setText("Error: "+error.getMessage());export.setEnabled(true);out.delete();}
    }).build();transformer.start(edited,out.getAbsolutePath());
  }catch(Exception e){status.setText("Error: "+e.getMessage());export.setEnabled(true);}}
  private void save(File f){Uri dest=null;try{ContentValues v=new ContentValues();v.put(MediaStore.Video.Media.DISPLAY_NAME,f.getName());v.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");v.put(MediaStore.Video.Media.RELATIVE_PATH,"Movies/ClipStudio");v.put(MediaStore.Video.Media.IS_PENDING,1);dest=getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);if(dest==null)throw new IOException("No se pudo crear archivo");try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(dest)){if(out==null)throw new IOException("Sin destino");byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}v.clear();v.put(MediaStore.Video.Media.IS_PENDING,0);getContentResolver().update(dest,v,null,null);f.delete();runOnUiThread(()->{status.setText("Guardado en Galería / ClipStudio");export.setEnabled(true);});}catch(Exception e){if(dest!=null)getContentResolver().delete(dest,null,null);runOnUiThread(()->{status.setText("Error al guardar: "+e.getMessage());export.setEnabled(true);});}}
  @Override protected void onDestroy(){handler.removeCallbacks(previewLoop);worker.shutdownNow();if(transformer!=null)transformer.cancel();super.onDestroy();}
}
