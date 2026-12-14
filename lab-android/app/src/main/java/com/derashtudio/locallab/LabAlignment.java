package com.derashtudio.locallab;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Strict regression gate for the six synthetic laboratory paragraphs only.
 *  These anchors are never sent to the model. They are not a generic fidelity score.
 */
final class LabAlignment {
    private static final String[][] ANCHORS={
        {"cada (noche|tarde)|todas las (noches|tardes)","(dias|jornadas)","(decision|proposito|compromiso|resolucion)"},
        {"(visita|visitante|invitado|huesped)","(al dia siguiente|a la manana siguiente|al otro dia)"},
        {"(ignorar|desatender|pasar por alto|hacer caso omiso|no atender)","(otra hora|otro momento|horario diferente|distinta hora|otro horario)"},
        {"(distingu|diferenc)","(anul|cancel|revoc|invalid|abandon|suprim)","(voluntad|antojo|deseo|quiera|gusto)"},
        {"(tranquil|seren|calm|sosieg)","(agrade|gratitud|dio las gracias|dar las gracias)","(dificultad|obstacul|problema)"},
        {"semana","\\b(20|veinte)\\b","minutos"}
    };
    static String normalize(String s){
        return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
    }
    static int count(int i,String s){
        int n=0;
        for(String p:ANCHORS[i])if(Pattern.compile(p).matcher(s).find())n++;
        return n;
    }
    static String issue(int i,String text,List<String> previous){
        if(i<0||i>=ANCHORS.length||text==null||text.trim().isEmpty())return "Bloque inválido o vacío";
        if(text.matches("(?s).*[\\u0590-\\u05ff].*"))return "Hebreo residual";
        if(text.matches("(?is).*(TARGET:|Previous Hebrew|Following Hebrew|Output only|Translate the Hebrew).*"))return "Eco de instrucciones";
        if(text.contains("\n\n"))return "Párrafos adicionales";
        String s=normalize(text);
        for(int j=0;j<ANCHORS.length;j++){
            if(j!=i&&count(j,s)==ANCHORS[j].length)return "Contenido reconocible del bloque "+(j+1)+" en el bloque "+(i+1);
        }
        if(count(i,s)<ANCHORS[i].length)return "Faltan señales de contenido del bloque "+(i+1)+"; revisar";
        for(String p:previous){
            String q=normalize(p).trim();
            if(q.length()>=45&&(s.contains(q)||q.contains(s.trim())&&s.trim().length()>=45))return "Repetición de un bloque ya traducido";
            Set<String> a=new HashSet<>(Arrays.asList(s.split("\\W+"))),b=new HashSet<>(Arrays.asList(q.split("\\W+")));
            int min=Math.min(a.size(),b.size());Set<String> overlap=new HashSet<>(a);overlap.retainAll(b);
            if(min>=12&&overlap.size()>=.85*min)return "Posible repetición de un bloque anterior";
        }
        return "";
    }
    static String warning(String text){
        return Pattern.compile("\\brabinos?\\b",Pattern.CASE_INSENSITIVE).matcher(text).find()?"Grafía editorial: usar Rab":"Sin alertas del ensayo; requiere revisión humana";
    }
    private LabAlignment(){}
}
