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
import androidx.media3.transformer.*;
import java.io.*;
import java.util.*;

@UnstableApi
public class MainActivity extends Activity {
  private Uri source;
  private VideoView player;
  private EditText start,end,caption;
  private TextView status,overlay;
  private Spinner color;
  private Transformer transformer;
  private Button export;
  private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
  private final Runnable previewLoop=new Runnable(){public void run(){if(player!=null && player.isPlaying()){int stop=(int)(seconds(end)*1000); if(stop>0 && player.getCurrentPosition()>=stop)player.pause();}handler.postDelayed(this,150);}};
  private double seconds(EditText e){try{return Double.parseDouble(e.getText().toString());}catch(Exception x){return -1;}}
  private void label(LinearLayout l,String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(16);l.addView(t);}
  private EditText number(LinearLayout l,String s){EditText e=new EditText(this);e.setInputType(8194);e.setText(s);l.addView(e);return e;}
  private Button button(LinearLayout l,String s,Runnable r){Button b=new Button(this);b.setText(s);l.addView(b);b.setOnClickListener(v->r.run());return b;}
  @Override public void onCreate(Bundle b){super.onCreate(b);ScrollView scroll=new ScrollView(this);LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(24,32,24,32);scroll.addView(l);setContentView(scroll);
    label(l,"ClipStudio · Editor local");label(l,"Versión inicial: recorte manual y texto fijo");
    button(l,"Elegir video",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("video/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,10);});
    android.widget.FrameLayout frame=new android.widget.FrameLayout(this);l.addView(frame,new LinearLayout.LayoutParams(-1,420));player=new VideoView(this);frame.addView(player,new android.widget.FrameLayout.LayoutParams(-1,-1));overlay=new TextView(this);overlay.setTextSize(24);overlay.setGravity(17);overlay.setShadowLayer(3,1,1,Color.BLACK);android.widget.FrameLayout.LayoutParams p=new android.widget.FrameLayout.LayoutParams(-1,-2,android.view.Gravity.BOTTOM);p.bottomMargin=30;frame.addView(overlay,p);
    label(l,"Inicio (segundos)");start=number(l,"0");label(l,"Fin (segundos)");end=number(l,"60");
    label(l,"Texto de subtítulo fijo");caption=new EditText(this);caption.setHint("Escribe o corrige el texto");l.addView(caption);
    color=new Spinner(this);color.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Blanco","Amarillo","Verde"}));l.addView(color);
    button(l,"Previsualizar fragmento",()->{if(!valid())return;overlay.setText(caption.getText());overlay.setTextColor(chosenColor());player.seekTo((int)(seconds(start)*1000));player.start();});
    export=button(l,"Exportar MP4 vertical",()->render());status=new TextView(this);l.addView(status);handler.post(previewLoop);
  }
  private int chosenColor(){return color.getSelectedItemPosition()==1?Color.YELLOW:color.getSelectedItemPosition()==2?Color.GREEN:Color.WHITE;}
  private boolean valid(){if(source==null||seconds(start)<0||seconds(end)<=seconds(start)|| (player.getDuration()>0&&seconds(end)*1000>player.getDuration()+100)){status.setText("Selecciona un video y un intervalo válido.");return false;}return true;}
  @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r==10&&c==RESULT_OK&&d!=null){source=d.getData();player.setVideoURI(source);player.setOnPreparedListener(m->{end.setText(String.valueOf(Math.min(60,m.getDuration()/1000.0)));player.seekTo(1);status.setText("Video listo");});}}
  private void render(){if(!valid())return;player.pause();export.setEnabled(false);status.setText("Exportando…");try{
    File out=new File(getCacheDir(),"clip-"+System.currentTimeMillis()+".mp4");
    MediaItem item=new MediaItem.Builder().setUri(source).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setStartPositionMs((long)(seconds(start)*1000)).setEndPositionMs((long)(seconds(end)*1000)).build()).build();
    List<Effect> effects=new ArrayList<>();effects.add(Presentation.createForAspectRatio(9f/16f,Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP));effects.add(Presentation.createForHeight(1920));
    if(caption.length()>0){SpannableString text=new SpannableString(caption.getText().toString());text.setSpan(new ForegroundColorSpan(chosenColor()),0,text.length(),0);effects.add(new OverlayEffect(Collections.singletonList(TextOverlay.createStaticTextOverlay(text))));}
    EditedMediaItem edited=new EditedMediaItem.Builder(item).setEffects(new Effects(Collections.emptyList(),effects)).build();
    transformer=new Transformer.Builder(this).addListener(new Transformer.Listener(){
      @Override public void onCompleted(Composition composition,ExportResult result){new Thread(()->save(out)).start();}
      @Override public void onError(Composition composition,ExportResult result,ExportException error){status.setText("Error: "+error.getMessage());export.setEnabled(true);out.delete();}
    }).build();transformer.start(edited,out.getAbsolutePath());
  }catch(Exception e){status.setText("Error: "+e.getMessage());export.setEnabled(true);}}
  private void save(File f){Uri dest=null;try{ContentValues v=new ContentValues();v.put(MediaStore.Video.Media.DISPLAY_NAME,f.getName());v.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");v.put(MediaStore.Video.Media.RELATIVE_PATH,"Movies/ClipStudio");v.put(MediaStore.Video.Media.IS_PENDING,1);dest=getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);if(dest==null)throw new IOException("No se pudo crear archivo");try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(dest)){if(out==null)throw new IOException("Sin destino");byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}v.clear();v.put(MediaStore.Video.Media.IS_PENDING,0);getContentResolver().update(dest,v,null,null);f.delete();runOnUiThread(()->{status.setText("Guardado en Galería / ClipStudio");export.setEnabled(true);});}catch(Exception e){if(dest!=null)getContentResolver().delete(dest,null,null);runOnUiThread(()->{status.setText("Error al guardar: "+e.getMessage());export.setEnabled(true);});}}
  @Override protected void onDestroy(){handler.removeCallbacks(previewLoop);if(transformer!=null)transformer.cancel();super.onDestroy();}
}
