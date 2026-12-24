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
    // ---------- the line of jobs waiting their turn ----------
    private static File queueFile(Context c){return new File(c.getFilesDir(),"processing-queue.json");}
    /** Something is running or waiting to be resumed: a new job goes in line instead of being refused. */
    static boolean occupied(Context c){ProcessingJob j=read(c);return ProcessingService.running||(j!=null&&j.pending());}
    static synchronized JSONArray queue(Context c){
        try{return new JSONArray(new String(new AtomicFile(queueFile(c)).readFully(),StandardCharsets.UTF_8));}catch(Exception e){return new JSONArray();}
    }
    private static void saveQueue(Context c,JSONArray q)throws IOException{
        AtomicFile f=new AtomicFile(queueFile(c));FileOutputStream out=null;
        try{out=f.startWrite();out.write(q.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(out);}
        catch(IOException e){if(out!=null)f.failWrite(out);throw e;}
    }
    /** @return its place in line (1 = next). */
    static synchronized int enqueue(Context c,JSONObject options)throws Exception{
        JSONArray q=queue(c);options.put("queuedAt",System.currentTimeMillis());q.put(options);saveQueue(c,q);return q.length();
    }
    /** A Word that was given with sections to polish is finished alone when there is room; one job per Word. */
    static synchronized void finishLater(Context c,EditorialProject p)throws Exception{
        long at=p.later();if(at<=0)return;
        String folder=p.folder.getName();JSONArray q=queue(c),rest=new JSONArray();
        for(int i=0;i<q.length();i++){JSONObject o=q.getJSONObject(i);if(!("finish".equals(o.optString("kind"))&&folder.equals(o.optString("editorialFolder"))))rest.put(o);}
        rest.put(new JSONObject().put("kind","finish").put("editorialFolder",folder).put("title",p.state.optString("title","Conferencia")).put("notBefore",at).put("queuedAt",System.currentTimeMillis()));
        saveQueue(c,rest);WakeUp.scheduleQueue(c);
    }
    /** When the first of those that wait for their hour is due (0: none waits). */
    static long nextAt(Context c){
        long at=0;JSONArray q=queue(c);
        for(int i=0;i<q.length();i++){JSONObject o=q.optJSONObject(i);long t=o==null?0:o.optLong("notBefore");if(t>0&&(at==0||t<at))at=t;}
        return at;
    }
    /** A job waiting in line moves one place up (-1) or down (+1). */
    static synchronized void move(Context c,int index,int by)throws Exception{
        JSONArray q=queue(c);int to=index+by;
        if(index<0||index>=q.length()||to<0||to>=q.length())return;
        Object a=q.get(index);q.put(index,q.get(to));q.put(to,a);saveQueue(c,q);
    }
    static synchronized void unqueue(Context c,int index)throws Exception{
        JSONArray q=queue(c),out=new JSONArray();
        for(int i=0;i<q.length();i++)if(i!=index)out.put(q.get(i));
        saveQueue(c,out);
    }
    /** The current job is finished or discarded: the next in line becomes the current job. */
    static synchronized ProcessingJob promote(Context c)throws Exception{
        ProcessingJob current=read(c);
        if(current!=null&&current.pending())return null;
        JSONArray q=queue(c);int first=-1;
        // One that waits for its hour (a Word to finish when Gemini is back) lets the others go by.
        for(int i=0;i<q.length()&&first<0;i++)if(q.getJSONObject(i).optLong("notBefore")<=System.currentTimeMillis()+30_000)first=i;
        if(first<0)return null;
        JSONObject next=q.getJSONObject(first);
        JSONArray rest=new JSONArray();for(int i=0;i<q.length();i++)if(i!=first)rest.put(q.get(i));
        saveQueue(c,rest);
        next.put("id",Long.toString(System.currentTimeMillis()));
        next.put("state","queued");next.put("message","Preparando tarea…");
        ProcessingJob j=new ProcessingJob(c,next);j.save();return j;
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
        ProcessingJob j=read(c);if(j!=null){j.update("discarded","Tarea descartada. Los proyectos guardados se conservan.");forgetRedo(j.data);}
    }
    /** A cancelled book translation also drops the pages it had waiting to translate again (they piled up with the next request). */
    static void forgetRedo(JSONObject data){
        try{if("translate".equals(data.optString("kind"))&&!data.optString("book").isEmpty())BookTranslation.open(new java.io.File(data.optString("book"))).clearRedo();}catch(Exception ignored){}
    }
    List<String> clips(){
        List<String> names=new ArrayList<>();JSONArray a=data.optJSONArray("clips");
        if(a!=null)for(int i=0;i<a.length();i++)names.add(a.optString(i));
        return names;
    }
}
