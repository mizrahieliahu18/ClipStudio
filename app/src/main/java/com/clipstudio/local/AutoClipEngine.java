package com.clipstudio.local;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.media.MediaMetadataRetriever;
import java.io.*;
import java.util.*;

/** Source -> complete speech timeline -> ranked, distinct moments -> captioned project drafts. */
final class AutoClipEngine {
    static final class Result {
        final List<String> names=new ArrayList<>();
        final List<String> errors=new ArrayList<>();
        int requested;
        String summary(){return names.size()+" de "+requested+" clips preparados"+(errors.isEmpty()?"":" · "+String.join(" · ",errors));}
    }
    static Result generate(Context c,Uri local,String url,int count,int limit,String focus,
                           boolean semantic,boolean deep,WhisperEngine.Model model,String rules,Bundle defaults,
                           DraftStore store,YouTubeEngine.Status status)throws Exception {
        if(count<1||count>10||limit<15||limit>180)throw new IllegalArgumentException("Cantidad o duración no válidas.");
        boolean online=local==null;
        EditorialProject.Timeline timeline=null;
        if(online) {
            url=YouTubeEngine.checkUrl(url);
            timeline=EditorialProject.savedTimeline(c,url);
            if(timeline==null) {
                status.set("Obteniendo subtítulos originales de YouTube…");
                List<YouTubeEngine.Suggestion> speech=Collections.emptyList();
                try{speech=YouTubeEngine.editorialCaptions(c,url,status);}catch(Exception e){status.set("No se pudieron obtener subtítulos. Se analizará el audio.");}
                if(!speech.isEmpty()) {
                    double duration=0;
                    for(YouTubeEngine.Suggestion s:speech)duration=Math.max(duration,s.b);
                    timeline=new EditorialProject.Timeline(duration,speech);
                }
            }
        }
        if(timeline==null||timeline.cues.isEmpty()) {
            status.set("Analizando audio completo. El tiempo depende de la conferencia.");
            EditorialProject source=new EditorialProject(c,online?url:local.toString(),online,"whisper",WhisperEngine.Model.BASE,rules);
            source.transcribe(status);
            timeline=source.timeline();
        }
        if(timeline.cues.isEmpty())throw new IOException("No se detectaron palabras. Comprueba el audio de la conferencia.");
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
        if(deep&&!finalClips.isEmpty()){
            try {
                evaluation=EditorialClipRanker.evaluate(c,finalClips,count,status);
                final Map<YouTubeEngine.Suggestion,EditorialClipRanker.Evaluation> ratings=evaluation;
                finalClips.removeIf(s->!ratings.containsKey(s)||!ratings.get(s).standalone||ratings.get(s).score<55);
                finalClips.sort((a,b)->Integer.compare(ratings.get(b).score,ratings.get(a).score));
            }catch(Exception|LinkageError e){evaluationNote="Evaluación profunda no disponible: "+e.getMessage();status.set(evaluationNote);}
        }
        if(finalClips.size()>count)finalClips=new ArrayList<>(finalClips.subList(0,count));
        if(finalClips.isEmpty())throw new IOException("No se encontraron fragmentos con límites de ideas fiables en la duración solicitada. Prueba una duración mayor.");
        Result result=new Result();
        result.requested=count;
        if(!evaluationNote.isEmpty())result.errors.add(evaluationNote);
        long id=System.currentTimeMillis();
        String group=Long.toString(id);
        for(int i=0;i<finalClips.size();i++) {
            YouTubeEngine.Suggestion s=finalClips.get(i);
            final String prefix="Clip "+(i+1)+"/"+finalClips.size()+" · ";
            status.set(prefix+"Preparando fragmento");
            try {
                Uri uri=local;
                double a=s.a,b=s.b;
                if(online) {
                    File file=YouTubeEngine.download(c,url,a,b,t->status.set(prefix+t));
                    uri=Uri.fromFile(file);
                    double duration;
                    try(MediaMetadataRetriever meta=new MediaMetadataRetriever()){
                        meta.setDataSource(c,uri);
                        duration=Long.parseLong(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))/1000.0;
                    }
                    b=Math.min(duration,b-a);a=0;
                }
                if(b<=a||b-a>limit+.02)throw new IOException("Intervalo del clip inválido.");
                String raw=WhisperEngine.transcribe(c,uri,a,b,model,t->status.set(prefix+t));
                List<Captions.Cue> captions=Captions.readable(Captions.parse(CaptionDictionary.apply(raw,rules,b-a),b-a));
                if(captions.isEmpty())throw new IOException("No se detectaron subtítulos; no se guardó un clip vacío.");
                Bundle state=new Bundle(defaults);
                state.remove("suggestions");state.remove("activeUrl");state.remove("openProjectName");
                state.putString("source",uri.toString());
                state.putString("start",Double.toString(a));state.putString("end",Double.toString(b));
                state.putString("caption",Captions.serialize(captions));
                EditorialClipRanker.Evaluation rating=evaluation.get(s);
                state.putString("clipTitle",rating!=null&&!rating.title.isEmpty()?rating.title:ClipSelector.title(s.text));
                state.putString("clipReason",rating!=null?rating.reason:selected.semantic?"Límites de frases y relevancia temática":"Límites de frases y pausas");
                state.putString("clipGroup",group);
                state.putString("youtube",online?url:"");
                state.putInt("position",(int)(a*1000));state.putBoolean("interrupted",false);
                String name="clip_"+(id+i);
                store.save(name,state);result.names.add(name);
            } catch(Exception|LinkageError e) {
                result.errors.add("Clip "+(i+1)+": "+e.getMessage());
            }
            status.set("Preparados "+(i+1)+"/"+finalClips.size()+" ("+(100*(i+1)/finalClips.size())+"% de los candidatos procesados)");
        }
        if(result.names.size()<count)result.errors.add("Solo se pudieron preparar "+result.names.size()+" de los "+count+" clips solicitados.");
        return result;
    }
}
