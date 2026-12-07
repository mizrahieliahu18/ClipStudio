package com.clipstudio.local;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.graphics.Color;
import androidx.media3.common.util.UnstableApi;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.json.*;

/** Durable, idempotent publishing of each completed output. No Activity is required. */
@UnstableApi
final class BatchPublisher {
    private static final String DOCX="application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    static String videoName(String jobId,int index){
        return "Derashtudio_"+jobId+"_clip_"+String.format(Locale.US,"%02d",index+1)+".mp4";
    }
    static String wordName(String jobId,String kind){
        return "Derashtudio_"+jobId+"_"+(kind.equals("brief")?"folleto":"conferencia")+".docx";
    }
    static Uri find(Context c,Uri collection,String name,String directory)throws IOException{
        String[] columns={MediaStore.MediaColumns._ID,MediaStore.MediaColumns.SIZE,MediaStore.MediaColumns.IS_PENDING};
        String where=MediaStore.MediaColumns.DISPLAY_NAME+"=? AND "+MediaStore.MediaColumns.RELATIVE_PATH+"=?";
        try(Cursor cur=c.getContentResolver().query(collection,columns,where,new String[]{name,directory},null)){
            if(cur==null)return null;
            while(cur.moveToNext()){
                Uri uri=ContentUris.withAppendedId(collection,cur.getLong(0));
                if(cur.getInt(2)==0&&cur.getLong(1)>0)return uri;
                if(cur.getInt(2)!=0)c.getContentResolver().delete(uri,null,null);
            }
        }
        return null;
    }
    static Uri word(Context c,EditorialProject project,String jobId,String kind)throws Exception{
        String text=project.text(kind);
        if(text.trim().isEmpty())throw new IOException("No hay documento "+kind+" para exportar.");
        Uri collection=MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        String name=wordName(jobId,kind),folder="Download/Derashtudio/";
        Uri existing=find(c,collection,name,folder);if(existing!=null)return existing;
        ContentValues values=new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);values.put(MediaStore.MediaColumns.RELATIVE_PATH,folder);
        values.put(MediaStore.MediaColumns.MIME_TYPE,DOCX);values.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri uri=c.getContentResolver().insert(collection,values);
        if(uri==null)throw new IOException("No se pudo crear el archivo Word.");
        try{
            try(OutputStream out=c.getContentResolver().openOutputStream(uri)){
                if(out==null)throw new IOException("No se pudo abrir Word.");
                String title=project.text("title");if(title.trim().isEmpty())title="Conferencia";
                EditorialDocx.write(out,title,project.text("author"),project.text("date"),text,kind.equals("brief"),kind.equals("brief")?BookletDesign.load(c,project.state.optString("design")):null,kind.equals("full") && project.state.optInt("editorialProtocol")==1);
            }
            ContentValues ready=new ContentValues();ready.put(MediaStore.MediaColumns.IS_PENDING,0);
            if(c.getContentResolver().update(uri,ready,null,null)<=0)throw new IOException("No se pudo publicar Word.");
            return uri;
        }catch(Exception e){c.getContentResolver().delete(uri,null,null);throw e;}
    }
    static Uri video(Context c,Bundle state,String jobId,int index,YouTubeEngine.Status status,Runnable check)throws Exception{
        check.run();
        String name=videoName(jobId,index);
        Uri existing=find(c,MediaStore.Video.Media.EXTERNAL_CONTENT_URI,name,"Movies/Derashtudio/");
        if(existing!=null)return existing;
        double a=Double.parseDouble(state.getString("start")),b=Double.parseDouble(state.getString("end"));
        List<Captions.Cue> captions=Captions.parse(state.getString("caption",""),b-a);
        if(captions.isEmpty())throw new IOException("El proyecto no tiene subtítulos.");
        Uri source=Uri.parse(state.getString("source"));
        int tint=CaptionColors.resolve(state);
        // "Seguir a la persona": the face is followed in the batch export too (it used to stay still here).
        FaceCrop follow=null;
        if(state.getInt("faceTracking",0)!=0){
            // Already followed in the background (the clip list does it): the same path, no second look.
            FaceCrop kept=Tracks.stored(c,state.getString("openProjectName"),Tracks.key(source.toString(),a,b,state.getFloat("frameX",-1f)));
            if(kept!=null)follow=kept.copyWithZoom(state.getFloat("zoom",-1f));
            else try{follow=FaceCrop.scan(c,source,a,b,state.getFloat("frameX",-1f),t->{}).zoom(state.getFloat("zoom",-1f));}catch(Exception ignored){}
        }
        final FaceCrop crop=follow;
        CountDownLatch complete=new CountDownLatch(1);
        AtomicReference<Uri> saved=new AtomicReference<>();
        AtomicReference<Throwable> failure=new AtomicReference<>();
        AtomicReference<String> progress=new AtomicReference<>("Preparando exportación…");
        AtomicReference<ExportEngine> active=new AtomicReference<>();
        Handler main=new Handler(Looper.getMainLooper());
        main.post(()->{
            try{
                ExportEngine engine=new ExportEngine(c).look(ClipLook.read(state));active.set(engine);
                engine.startNamed(source,a,b,captions,tint,state.getInt("style",3),state.getInt("font",3),crop,false,name,new ExportEngine.Listener(){
                    public void progress(String text,int p){progress.set(text);}
                    public void saved(Uri uri){saved.set(uri);}
                    public void finished(String text){if(saved.get()==null)failure.set(new IOException(text));complete.countDown();}
                });
            }catch(Throwable e){failure.set(e);complete.countDown();}
        });
        try{
            while(!complete.await(400,TimeUnit.MILLISECONDS)){
                check.run();status.set(progress.get());
            }
        }catch(Exception e){
            main.post(()->{ExportEngine engine=active.get();if(engine!=null)engine.cancel();});
            throw e;
        }
        if(failure.get()!=null)throw new IOException("Exportación: "+failure.get().getMessage(),failure.get());
        if(saved.get()==null)throw new IOException("No se guardó el MP4.");
        return saved.get();
    }
}
