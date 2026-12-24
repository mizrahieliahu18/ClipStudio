package com.clipstudio.local;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import androidx.media3.common.util.UnstableApi;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Runs in Android, with actual platform codecs and native Whisper, on a synthetic test fixture. */
@RunWith(AndroidJUnit4.class)
@UnstableApi
public class MediaRuntimeChecks {
    private Context target(){Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();c.getSharedPreferences("network",Context.MODE_PRIVATE).edit().putBoolean("mobileData",true).commit();return c;}
    private File asset(String name,File dest)throws Exception{
        try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name);
            OutputStream out=new FileOutputStream(dest)){
            byte[] b=new byte[131072];int n;
            while((n=in.read(b))!=-1)out.write(b,0,n);
        }
        return dest;
    }
    private File source()throws Exception{return asset("sample.mp4",new File(target().getCacheDir(),"runtime-sample.mp4"));}
    private double duration(File file)throws Exception{
        try(MediaMetadataRetriever r=new MediaMetadataRetriever()){
            r.setDataSource(file.getAbsolutePath());
            return Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))/1000.0;
        }
    }
    @Test public void decodeAndTranscribeActualSpeech()throws Exception{
        Context context=target();File file=source();
        double d=duration(file);assertTrue(d>3);
        List<String> progress=new ArrayList<>();
        float[] samples=AudioDecoder.read(context,Uri.fromFile(file),0,d,progress::add);
        assertTrue(samples.length>48000);
        double energy=0;
        for(float s:samples){assertTrue(Float.isFinite(s));energy+=s*s;}
        assertTrue("Decoder returned silence",energy/samples.length>0.00001);
        assertTrue(progress.stream().anyMatch(s->s.contains("100%")));
        float[] middle=AudioDecoder.read(context,Uri.fromFile(file),1,2,ignored->{});
        assertEquals(16000,middle.length);
        asset("ggml-tiny-q5_1.bin",new File(context.getFilesDir(),"ggml-tiny-q5_1.bin"));
        String text=WhisperEngine.transcribe(context,Uri.fromFile(file),0,d,WhisperEngine.Model.TINY,progress::add);
        List<Captions.Cue> cues=Captions.parse(text,d);
        assertFalse("Native inference returned no subtitle",cues.isEmpty());
        int words=0;for(Captions.Cue cue:cues)words+=Captions.words(cue.text).length;
        assertTrue("Transcript too short",words>=3);
        assertFalse(Captions.readable(cues).isEmpty());
        WhisperEngine.release();
    }
    @Test public void renderActuallyBurnsCaptionsIntoMp4()throws Exception{
        Context context=target();File file=source();double end=Math.min(4,duration(file));
        List<Captions.Cue> cues=Collections.singletonList(new Captions.Cue(0,end,"PRUEBA DE SUBTÍTULOS"));
        CountDownLatch done=new CountDownLatch(1);
        AtomicReference<File> output=new AtomicReference<>();
        AtomicReference<String> failure=new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            try{
                ExportEngine engine=new ExportEngine(context);
                engine.start(Uri.fromFile(file),0,end,cues,android.graphics.Color.WHITE,1,3,null,true,new ExportEngine.Listener(){
                    public void progress(String text,int percent){}
                    public void previewReady(File f){output.set(f);}
                    public void finished(String text){if(output.get()==null)failure.set(text);done.countDown();}
                });
            }catch(Throwable e){failure.set(e.toString());done.countDown();}
        });
        assertTrue("Render did not finish",done.await(180,TimeUnit.SECONDS));
        assertNull(failure.get());assertNotNull(output.get());
        File rendered=output.get();
        try(MediaMetadataRetriever r=new MediaMetadataRetriever()){
            r.setDataSource(rendered.getAbsolutePath());
            Bitmap frame=r.getFrameAtTime(1500000L,MediaMetadataRetriever.OPTION_CLOSEST);
            assertNotNull(frame);
            assertEquals(1080,frame.getWidth());assertEquals(1920,frame.getHeight());
            int visible=0;
            for(int y=frame.getHeight()/2;y<frame.getHeight();y+=4)
                for(int x=0;x<frame.getWidth();x+=4){
                    int pixel=frame.getPixel(x,y);
                    if(android.graphics.Color.red(pixel)>180&&android.graphics.Color.green(pixel)>180&&android.graphics.Color.blue(pixel)>180)visible++;
                }
            frame.recycle();
            assertTrue("No visible subtitle in a black source video",visible>30);
        }finally{rendered.delete();}
    }
}
