package com.clipstudio.local;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.media.MediaMetadataRetriever;
import java.io.*;
import java.util.*;

/** Source -> complete speech timeline -> ranked, distinct moments -> captioned project drafts. */
final class AutoClipEngine {
    /** Receives the clip list each time one more clip is ready, so the UI can show it right away. */
    static volatile java.util.function.Consumer<List<String>> partial;
    static final class Result {
        final List<String> names=new ArrayList<>();
        final List<String> errors=new ArrayList<>();
        int requested;
        String summary(){return names.size()+" de "+requested+" clips preparados"+(errors.isEmpty()?"":" · "+String.join(" · ",errors));}
    }
    static boolean network(Throwable e){
        String m=String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);
        return e instanceof java.net.SocketException||e instanceof java.net.UnknownHostException||e instanceof java.net.SocketTimeoutException
            ||m.contains("timed out")||m.contains("connection")
            ||m.contains("tcp")||m.contains("resolve")||m.contains("network")||m.contains("socket")||m.contains("http error 5");
    }
    /** A short sentence a person understands; never raw technical output. */
    static String friendly(Throwable e){
        String m=String.valueOf(e.getMessage());
        if(network(e))return "se cortó la conexión con YouTube";
        if(m.contains("No se detectaron"))return "no se escuchó voz en ese momento";
        if(m.length()>80||m.contains("@")||m.contains("http")||m.contains("0x"))return "no se pudo preparar";
        return m;
    }
    static Result generate(Context c,Uri local,String url,int count,int limit,String focus,
                           boolean semantic,boolean deep,WhisperEngine.Model model,String rules,Bundle defaults,
                           DraftStore store,YouTubeEngine.Status status)throws Exception {
        return generate(c,local,url,count,limit,focus,semantic,deep,model,rules,defaults,store,status,Long.toString(System.currentTimeMillis()));
    }
    static Result generate(Context c,Uri local,String url,int count,int limit,String focus,
                           boolean semantic,boolean deep,WhisperEngine.Model model,String rules,Bundle defaults,
                           DraftStore store,YouTubeEngine.Status status,String jobId)throws Exception {
        if(count<1||count>10||limit<15||limit>180)throw new IllegalArgumentException("Cantidad o duración no válidas.");
        boolean online=local==null;
        File planFile=new File(c.getFilesDir(),"clip-plan-"+jobId+".json");
        if(planFile.isFile())return preparePlan(c,local,url,count,limit,model,rules,defaults,store,status,jobId,new org.json.JSONArray(new String(new android.util.AtomicFile(planFile).readFully(),java.nio.charset.StandardCharsets.UTF_8)));
        EditorialProject.Timeline timeline=null;
        if(online) {
            url=YouTubeEngine.checkUrl(url);
            timeline=EditorialProject.savedTimeline(c,url);
            if(timeline==null) {
                status.set("Obteniendo subtítulos originales de YouTube…");
                List<YouTubeEngine.Suggestion> speech=Collections.emptyList();
                try{speech=YouTubeEngine.editorialCaptions(c,url,status);}catch(java.util.concurrent.CancellationException e){throw e;}catch(Exception e){status.set("No se pudieron obtener subtítulos. Se analizará el audio.");}
                if(!speech.isEmpty()) {
                    double duration=0;
                    for(YouTubeEngine.Suggestion s:speech)duration=Math.max(duration,s.b);
                    timeline=new EditorialProject.Timeline(duration,speech);
                }
            }
        }
        if(timeline==null||timeline.cues.isEmpty()) {
            status.set("Analizando audio completo. El tiempo depende de la conferencia.");
            EditorialProject source=new EditorialProject(c,online?url:local.toString(),online,"whisper",model,rules); // same model as the Word, so it is transcribed only once
            source.transcribe(status);
            timeline=source.timeline();
        }
        if(timeline.cues.isEmpty())throw new IOException("No se detectaron palabras. Comprueba el audio de la conferencia.");
        // "Gemini" chosen in Crear: one pass over the whole class with timestamps; falls back to the phone if it fails.
        if("gemini".equals(picker)&&!GeminiWriter.key(c).isEmpty()&&GeminiWriter.online(c)){
            try{
                status.set("Gemini está eligiendo los mejores momentos…");
                StringBuilder timed=new StringBuilder();
                for(YouTubeEngine.Suggestion s:timeline.cues)timed.append('[').append(Math.round(s.a*10)/10.0).append("] ").append(s.text).append('\n');
                org.json.JSONArray picks=GeminiWriter.pickClips(GeminiWriter.key(c),timed.toString(),count,limit,focus,ClipFeedback.hints(c)+wordTopics(c,online?url:String.valueOf(local)));
                org.json.JSONArray plan=snap(picks,timeline,count,limit);
                // Gemini gave fewer than asked: the phone's own search completes the count with other moments
                // (never overlapping one already chosen, so no teaching is repeated).
                if(plan.length()>0&&plan.length()<count){
                    try{
                        status.set("Completando los "+count+" clips pedidos…");
                        YouTubeEngine.Search more=YouTubeEngine.rank(c,timeline.duration,timeline.cues,semantic,focus,Math.min(24,count*3),limit,status);
                        topUp(plan,more.suggestions,count);
                    }catch(java.util.concurrent.CancellationException e){throw e;}catch(Exception|LinkageError ignored){}
                }
                if(plan.length()>0){
                    android.util.AtomicFile atomic=new android.util.AtomicFile(planFile);
                    FileOutputStream out=atomic.startWrite();
                    try{out.write(plan.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));atomic.finishWrite(out);}catch(Exception e){atomic.failWrite(out);throw e;}
                    return preparePlan(c,local,url,count,limit,model,rules,defaults,store,status,jobId,plan);
                }
            }catch(java.util.concurrent.CancellationException e){throw e;}
            catch(Exception e){status.set("Gemini no disponible ("+e.getMessage()+"). Se eligen en el teléfono…");}
        }
        status.set("Buscando enseñanzas con inicio y conclusión…");
        YouTubeEngine.Search selected=YouTubeEngine.rank(c,timeline.duration,timeline.cues,semantic,focus,deep?Math.min(24,Math.max(8,count*3)):count,limit,status);
        if(online&&selected.suggestions.size()<count&&EditorialProject.savedTimeline(c,url)==null) {
            status.set("Los subtítulos no delimitan suficientes ideas. Analizando audio completo…");
            EditorialProject source=new EditorialProject(c,url,true,"whisper",WhisperEngine.Model.BASE,rules);
            source.transcribe(status);timeline=source.timeline();
            selected=YouTubeEngine.rank(c,timeline.duration,timeline.cues,semantic,focus,deep?Math.min(24,Math.max(8,count*3)):count,limit,status);
        }
        Map<YouTubeEngine.Suggestion,EditorialClipRanker.Evaluation> evaluation=new HashMap<>();
        List<YouTubeEngine.Suggestion> finalClips=new ArrayList<>(selected.suggestions);
        String evaluationNote="";
        Set<YouTubeEngine.Suggestion> lowConfidence=new HashSet<>();
        if(deep&&!finalClips.isEmpty()){
            try {
                evaluation=EditorialClipRanker.evaluate(c,finalClips,count,status);
                final Map<YouTubeEngine.Suggestion,EditorialClipRanker.Evaluation> ratings=evaluation;
                List<YouTubeEngine.Suggestion> rated=new ArrayList<>(finalClips);
                rated.removeIf(s->!ratings.containsKey(s));
                rated.sort((a,b)->Integer.compare(ratings.get(b).score,ratings.get(a).score));
                List<YouTubeEngine.Suggestion> approved=new ArrayList<>(rated);
                approved.removeIf(s->!ratings.get(s).standalone||ratings.get(s).score<45);
                if(approved.isEmpty()&&!rated.isEmpty()){
                    // A small local model is strict with lecture excerpts; never discard every candidate.
                    approved=new ArrayList<>(rated.subList(0,Math.min(count,rated.size())));
                    for(YouTubeEngine.Suggestion s:approved)lowConfidence.add(s);
                    evaluationNote="La IA no aprobó ningún fragmento ("+rated.size()+" evaluados); se entregan los mejores con baja confianza";
                }else if(rated.isEmpty()){
                    approved=finalClips;
                }else if(approved.size()<count){
                    // Fewer approved than asked: complete with the next best candidates (already whole phrases),
                    // marked low confidence, but never one the AI scored as poor.
                    int before=approved.size();
                    for(YouTubeEngine.Suggestion s:rated){
                        if(approved.size()>=count)break;
                        if(approved.contains(s)||ratings.get(s).score<25)continue;
                        approved.add(s);lowConfidence.add(s);
                    }
                    int added=approved.size()-before;
                    evaluationNote=before+" aprobados por la IA"+(added>0?"; "+added+" más con baja confianza para llegar a "+approved.size():"")
                        +(approved.size()<count?". No hay más fragmentos con calidad suficiente para los "+count+" pedidos":"");
                }
                finalClips=approved;
            }catch(java.util.concurrent.CancellationException e){throw e;}catch(Exception|LinkageError e){evaluationNote="Evaluación profunda no disponible: "+e.getMessage();status.set(evaluationNote);}
        }
        if(finalClips.size()>count)finalClips=new ArrayList<>(finalClips.subList(0,count));
        if(finalClips.isEmpty())throw new IOException("No se encontraron frases completas que quepan en "+limit+" s. Prueba una duración mayor.");
        org.json.JSONArray plan=new org.json.JSONArray();
        for(YouTubeEngine.Suggestion s:finalClips){
            EditorialClipRanker.Evaluation rating=evaluation.get(s);
            org.json.JSONObject entry=new org.json.JSONObject();
            entry.put("a",s.a);entry.put("b",s.b);
            entry.put("title",rating!=null&&!rating.title.isEmpty()?rating.title:ClipSelector.title(s.text));
            entry.put("reason",rating!=null?(lowConfidence.contains(s)?"Baja confianza · ":"")+rating.reason:selected.semantic?"Límites de frases y relevancia temática":"Límites de frases y pausas");
            plan.put(entry);
        }
        android.util.AtomicFile atomic=new android.util.AtomicFile(planFile);
        FileOutputStream out=null;
        try{out=atomic.startWrite();out.write(plan.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));atomic.finishWrite(out);}
        catch(Exception e){if(out!=null)atomic.failWrite(out);throw e;}
        Result prepared=preparePlan(c,local,url,count,limit,model,rules,defaults,store,status,jobId,plan);
        if(!evaluationNote.isEmpty())prepared.errors.add(evaluationNote);
        return prepared;
    }

    /** Who picks the moments: "gemini", "ia" (phone + AI review) or "rapido". Set by the service per job. */
    /** If the class already has its Word, its headings tell the picker the main ideas. Nothing if there is no Word. */
    static String wordTopics(Context c, String source) {
        try {
            String k = ProjectFolders.key(source);
            for (EditorialProject p : EditorialProject.library(c)) {
                if (!ProjectFolders.key(p.key).equals(k)) continue;
                String text = p.state.has("fullEdited") ? p.text("fullEdited") : p.text("full");
                if (text.trim().isEmpty()) continue;
                StringBuilder t = new StringBuilder();
                for (String line : text.split("\\r?\\n")) {
                    String l = line.trim();
                    if (!l.startsWith("#")) continue;
                    if (t.length() > 0) t.append("; ");
                    t.append(l.replaceFirst("^#+\\s*", ""));
                }
                if (t.length() == 0) continue;
                return "Temas principales de la clase, según su documento escrito: " + t + ". Prefiere momentos que expliquen bien estos temas.\n";
            }
        } catch (Exception ignored) { }
        return "";
    }

    static volatile String picker="rapido";

    /** Adds moments to the plan until it has {@code count}, skipping any that overlaps a clip already in it. */
    static void topUp(org.json.JSONArray plan,List<YouTubeEngine.Suggestion> more,int count)throws Exception{
        for(YouTubeEngine.Suggestion m:more){
            if(plan.length()>=count)break;
            boolean overlap=false;
            for(int i=0;i<plan.length();i++){org.json.JSONObject p=plan.getJSONObject(i);if(m.a<p.getDouble("b")&&m.b>p.getDouble("a")){overlap=true;break;}}
            if(overlap)continue;
            org.json.JSONObject entry=new org.json.JSONObject();
            entry.put("a",m.a);entry.put("b",m.b);entry.put("title",ClipSelector.title(m.text));
            entry.put("reason","Elegido en el teléfono para completar lo pedido");
            plan.put(entry);
        }
    }

    /** Gemini's times snapped to real phrase boundaries, within the length limit, without overlaps. */
    static org.json.JSONArray snap(org.json.JSONArray picks,EditorialProject.Timeline t,int count,int limit)throws Exception{
        org.json.JSONArray plan=new org.json.JSONArray();
        List<double[]> used=new ArrayList<>();
        for(int i=0;i<picks.length()&&plan.length()<count;i++){
            org.json.JSONObject p=picks.optJSONObject(i);if(p==null)continue;
            double s=p.optDouble("start",-1),e=p.optDouble("end",-1);
            if(s<0||e<=s)continue;
            double a=-1,b=-1;
            for(YouTubeEngine.Suggestion cue:t.cues){if(cue.a<=s+0.6)a=cue.a;}
            if(a<0&&!t.cues.isEmpty())a=t.cues.get(0).a;
            for(YouTubeEngine.Suggestion cue:t.cues){if(cue.a>=a&&cue.b<=a+limit+0.01&&cue.b<=e+2.5)b=cue.b;}
            if(b<=a||b-a<8)continue;
            boolean overlap=false;for(double[] u:used)if(a<u[1]&&b>u[0])overlap=true;
            if(overlap)continue;
            used.add(new double[]{a,b});
            org.json.JSONObject entry=new org.json.JSONObject();
            entry.put("a",a);entry.put("b",b);
            // The clip keeps a plain name (its first words); Gemini's catchy title becomes the optional 2-second hook.
            String first="";for(YouTubeEngine.Suggestion cue:t.cues)if(cue.a>=a-0.01&&cue.a<b){first+=cue.text+" ";if(first.length()>80)break;}
            entry.put("title",first.trim().isEmpty()?"Clip "+(plan.length()+1):ClipSelector.title(first.trim()));
            entry.put("hook",p.optString("title").trim());
            entry.put("reason","Gemini · "+p.optString("reason").trim());
            plan.put(entry);
        }
        return plan;
    }

    private static Result preparePlan(Context c,Uri local,String url,int count,int limit,WhisperEngine.Model model,
           String rules,Bundle defaults,DraftStore store,YouTubeEngine.Status status,String jobId,org.json.JSONArray plan)throws Exception{
        Result result=new Result();result.requested=count;
        boolean online=local==null;
        long id=Long.parseLong(jobId);
        for(int i=0;i<plan.length();i++){
            org.json.JSONObject s=plan.getJSONObject(i);
            String name="clip_"+(id+i);
            Bundle existing=store.load(name);
            if(existing!=null&&jobId.equals(existing.getString("clipGroup"))){result.names.add(name);continue;}
            String prefix="Clip "+(i+1)+"/"+plan.length()+" · ";
            status.set(prefix+"Preparando fragmento");
            try{
                Uri uri=local;double a=s.getDouble("a"),b=s.getDouble("b");double segA=-1,segB=-1;
                if(online){
                    // YouTube connections sometimes drop: try up to three times before giving up on this clip.
                    File file=null;Exception last=null;
                    for(int attempt=0;attempt<3&&file==null;attempt++){
                        try{file=YouTubeEngine.download(c,url,a,b,t->status.set(prefix+t));}
                        catch(java.util.concurrent.CancellationException e){throw e;}
                        catch(Exception e){last=e;if(!network(e))break;status.set(prefix+"Se cortó la conexión, reintentando…");Thread.sleep(3000L*(attempt+1));}
                    }
                    if(file==null)throw last!=null?last:new java.io.IOException("No se pudo bajar el fragmento.");
                    uri=Uri.fromFile(file);double duration;
                    try(MediaMetadataRetriever meta=new MediaMetadataRetriever()){
                        meta.setDataSource(c,uri);
                        duration=Long.parseLong(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))/1000.0;
                    }
                    segA=a;segB=b; // where the fragment is in the class: another device downloads it again from here
                    b=Math.min(duration,b-a);a=0;
                }
                if(b<=a||b-a>limit+.02)throw new IOException("Intervalo inválido.");
                String raw=WhisperEngine.transcribe(c,uri,a,b,model,t->status.set(prefix+t));
                ClassLanguage.current(c);List<Captions.Cue> captions=Captions.readable(Captions.parse(CaptionDictionary.apply(raw,rules,b-a),b-a));
                if(captions.isEmpty())throw new IOException("No se detectaron subtítulos.");
                Bundle state=new Bundle(defaults);
                state.remove("suggestions");state.remove("activeUrl");state.remove("openProjectName");
                state.putString("source",uri.toString());
                state.putString("start",Double.toString(a));state.putString("end",Double.toString(b));
                state.putString("caption",Captions.serialize(captions));
                state.putString("clipTitle",s.getString("title"));state.putString("clipReason",s.getString("reason"));if(!s.optString("hook").isEmpty()){state.putString("hookTitle",s.optString("hook"));}
                // The suggested title waits in "Título" until you turn it on: it never appears in the video by itself.
                state.putInt("hookMode",ClipLook.TITLE_OFF);state.putBoolean("hookOn",false);
                float[] face=PersonPicker.frameFor(c,jobId,uri,a,b);
                state.putFloat("frameX",face[0]);state.putFloat("frameY",face[1]);state.putFloat("zoom",PersonPicker.zoomFor(c,jobId));
                // The box finds the person and follows them if they move.
                state.putInt("faceTracking",1);
                state.putString("clipGroup",jobId);state.putString("youtube",online?url:"");
                if(segA>=0){state.putString("segA",Double.toString(segA));state.putString("segB",Double.toString(segB));}
                state.putInt("position",(int)(a*1000));state.putBoolean("interrupted",false);
                store.save(name,state);result.names.add(name);
                java.util.function.Consumer<List<String>> listener=partial;if(listener!=null)listener.accept(new ArrayList<>(result.names));
            }catch(java.util.concurrent.CancellationException e){throw e;}
            catch(Exception|LinkageError e){result.errors.add("Clip "+(i+1)+": "+friendly(e));}
            status.set("Preparados "+(i+1)+"/"+plan.length()+" ("+(100*(i+1)/plan.length())+"% de candidatos procesados)");
        }
        if(result.names.size()<count)result.errors.add("Solo se pudieron preparar "+result.names.size()+" de "+count+" clips solicitados.");
        return result;
    }
}
