package com.clipstudio.local;

import android.content.Context;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Single durable job, independent of the Activity lifecycle. Only the service writes progress. */
final class ProcessingJob {
    final JSONObject data;
    final String id;
    private final AtomicFile file;
    private ProcessingJob(Context c,JSONObject value) {
        data=value;id=data.optString("id");
        file=new AtomicFile(new File(c.getFilesDir(),"processing-job.json"));
    }
    static synchronized ProcessingJob read(Context c) {
        try {
            AtomicFile f=new AtomicFile(new File(c.getFilesDir(),"processing-job.json"));
            return new ProcessingJob(c,new JSONObject(new String(f.readFully(),StandardCharsets.UTF_8)));
        }catch(Exception e){return null;}
    }
    static synchronized ProcessingJob create(Context c,JSONObject options)throws Exception{
        if(ProcessingService.running)throw new IllegalStateException("Ya hay una tarea en curso.");
        ProcessingJob previous=read(c);
        if(previous!=null&&previous.pending())throw new IllegalStateException("Reanuda o descarta la tarea anterior primero.");
        options.put("id",Long.toString(System.currentTimeMillis()));
        options.put("state","queued");options.put("message","Preparando tarea…");
        ProcessingJob j=new ProcessingJob(c,options);j.save();return j;
    }
    boolean pending(){String s=data.optString("state");return s.equals("queued")||s.equals("running")||s.equals("paused")||s.equals("error");}
    void save()throws IOException {
        synchronized(ProcessingJob.class){
        FileOutputStream out=null;
        try{out=file.startWrite();out.write(data.toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(out);}
        catch(IOException e){if(out!=null)file.failWrite(out);throw e;}
        }
    }
    synchronized void update(String state,String message)throws Exception{
        data.put("state",state);data.put("message",message);save();
    }
    static synchronized void discard(Context c)throws Exception{
        if(ProcessingService.running)throw new IllegalStateException("Pausa primero la tarea.");
        ProcessingJob j=read(c);if(j!=null)j.update("discarded","Tarea descartada. Los proyectos guardados se conservan.");
    }
    List<String> clips(){
        List<String> names=new ArrayList<>();JSONArray a=data.optJSONArray("clips");
        if(a!=null)for(int i=0;i<a.length();i++)names.add(a.optString(i));
        return names;
    }
}
