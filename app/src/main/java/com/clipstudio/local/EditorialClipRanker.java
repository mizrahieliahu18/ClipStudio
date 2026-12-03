package com.clipstudio.local;
import android.content.Context;
import java.util.*;
import org.json.*;

final class EditorialClipRanker {
    static final class Evaluation {
        final int score;
        final boolean standalone;
        final String title,reason;
        Evaluation(int s,boolean complete,String t,String r){score=s;standalone=complete;title=t;reason=r;}
    }
    static Evaluation parse(String response)throws Exception {
        String clean=response.trim();
        int open=clean.indexOf('{'),close=clean.lastIndexOf('}');
        if(open>0&&close>open&&!clean.startsWith("```"))clean=clean.substring(open,close+1);
        if(clean.startsWith("```"))clean=clean.replaceFirst("^\\x60\\x60\\x60(?:json)?\\s*","").replaceFirst("\\s*\\x60\\x60\\x60$","");
        JSONObject value=new JSONObject(clean);
        int score=value.getInt("score");
        if(score<0||score>100)throw new IllegalArgumentException("Puntuación inválida");
        return new Evaluation(score,value.getBoolean("standalone"),value.getString("title").trim(),value.getString("reason").trim());
    }
    static Map<YouTubeEngine.Suggestion,Evaluation> evaluate(Context c,List<YouTubeEngine.Suggestion> candidates,
            int count,YouTubeEngine.Status status)throws Exception {
        Map<YouTubeEngine.Suggestion,Evaluation> out=new LinkedHashMap<>();
        int n=Math.min(candidates.size(),Math.min(24,Math.max(8,count*3)));
        List<YouTubeEngine.Suggestion> sorted=new ArrayList<>(candidates);
        sorted.sort((a,b)->Double.compare(b.score,a.score));
        List<YouTubeEngine.Suggestion> pool=new ArrayList<>();
        for(YouTubeEngine.Suggestion s:sorted) {
            boolean overlap=false;
            for(YouTubeEngine.Suggestion q:pool)if(s.a<q.b&&s.b>q.a){overlap=true;break;}
            if(!overlap)pool.add(s);
            if(pool.size()>=n)break;
        }
        // Gemma 4 when the phone can run it: better judgment of which moment works as a clip.
        try(EditorialModel editor=EditorialModel.forWriting(c,status,true)){
            for(int i=0;i<pool.size();i++){
                YouTubeEngine.Suggestion s=pool.get(i);
                status.set("Evaluación editorial "+(i+1)+"/"+pool.size()+" ("+(100*i/pool.size())+"%)");
                try{
                    String response=editor.evaluate("Evalúa este fragmento como editor de shorts de enseñanzas de Torá. "
                        +"Es un fragmento de una clase, así que es normal que dependa un poco del contexto. "
                        +"Evalúa de 0 a 100 qué tan bien funciona como clip: una enseñanza clara, interés y un cierre aceptable. "
                        +"Resta puntos (no descartes) si empieza o termina a mitad de frase. No inventes nada ni corrijas el contenido. "
                        +"standalone=true si alguien que no vio la clase entiende la idea principal. "
                        +"Devuelve exclusivamente JSON válido con campos score (entero), standalone (booleano), title (título breve basado en el fragmento, en el idioma del fragmento), reason (una frase concreta).",s.text,220);
                    out.put(s,parse(response));
                }catch(Exception e){android.util.Log.w("Derashtudio","Evaluación no válida",e);}
            }
        }
        if(out.isEmpty()&&!pool.isEmpty())throw new IllegalStateException("El modelo editorial no devolvió evaluaciones utilizables.");
        return out;
    }
}
