package com.clipstudio.local;

import java.util.*;
import java.util.regex.*;

/** Deterministic safeguards, independent of the language model. They do not certify semantic fidelity. */
final class EditorialQuality {
    private EditorialQuality() {}
    private static final Pattern STAMPS=Pattern.compile("\\[\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[–—-]\\s*\\d{1,2}:\\d{2}(?::\\d{2})?)?\\]\\s*");
    private static final Pattern REF=Pattern.compile("[\\[(]\\s*([\\p{L}][\\p{L}\\p{M} .'’]{0,40}?)\\s+(\\d{1,4})(?:\\s*[, :/]\\s*(\\d{1,4})|\\s*([aAbB]))?\\s*[\\])]");
    private static final Pattern META=Pattern.compile("(?iu)^(?:!!\\s*)?(?:\\[?revisar\\s*:|revisión necesaria\\s*:|la (?:frase|referencia|expresión|palabra) .{1,260}(?:requiere revisión|resulta incomprensible|confirmar la grafía)|el fragmento .{1,260}(?:no es comprensible|requiere revisión))");
    static final class Finding {
        final String paragraph, reason;
        Finding(String paragraph,String reason){this.paragraph=paragraph;this.reason=reason;}
    }
    static final class Result {
        final String text; final List<Finding> findings;
        Result(String text,List<Finding> findings){this.text=text;this.findings=findings;}
    }
    static String sourceText(String source){return STAMPS.matcher(source==null?"":source).replaceAll(" ");}
    private static boolean refSupported(String source,Matcher r){
        String book=EditorialProtocol.normalize(r.group(1)), first=r.group(2);
        String second=r.group(3), folio=r.group(4);
        String s=" "+EditorialProtocol.normalize(sourceText(source))+" ";
        if(second!=null){
            return s.contains(" "+book+" "+first+" "+second+" ")
                ||s.contains(" "+book+" "+first+" pasuk "+second+" ")
                ||s.contains(" "+book+" capítulo "+first+" pasuk "+second+" ");
        }
        if(folio!=null){
            String page=first+folio.toLowerCase(Locale.ROOT);
            return s.contains(" "+book+" "+page+" ")||s.contains(" "+book+" "+first+" "+folio.toLowerCase(Locale.ROOT)+" ")
                ||s.contains(" "+book+" hoja "+first+" "+folio.toLowerCase(Locale.ROOT)+" ");
        }
        return s.contains(" "+book+" "+first+" ")||s.contains(" "+book+" hoja "+first+" ");
    }
    static Result inspect(String source,String draft){
        List<Finding> findings=new ArrayList<>(); List<String> lines=new ArrayList<>();
        String original=sourceText(source);
        for(String line:draft.split("\\r?\\n",-1)){
            String p=line.trim();
            if(p.matches("(?:#{1,6}|[&+=]|!!|[-*_]{3,})\\s*"))continue;
            if(META.matcher(p).find()&&!EditorialProtocol.literal(original,p.replaceFirst("^!!\\s*",""))){
                findings.add(new Finding(p,"Nota editorial separada del cuerpo; cotejar con la transcripción."));
                continue;
            }
            Matcher m=REF.matcher(p);
            boolean unsupported=false; int start=-1,end=-1;
            while(m.find())if(!refSupported(original,m)){
                unsupported=true; start=m.start();end=m.end();
                findings.add(new Finding(p,"Referencia sin respaldo explícito en esta fuente: "+m.group()));
            }
            if(unsupported){
                // A reference-only heading is metadata, not a teaching. Preserve it in findings, not in the chapter.
                String rest=p.substring(0,start)+p.substring(end);
                if(rest.replaceAll("[#&+=!\\s]","").isEmpty())continue;
                if(p.startsWith("## "))p=p.substring(3).trim();
                if(p.startsWith("+ "))p=p.substring(2).trim();
                if(!p.startsWith("!! "))p="!! "+p;
            }
            if(p.matches("(?iu)^(?:!!\\s*)?\\+\\s*\\[?(?:pasuk no identificado|sin referencia de pasuk)\\]?.*$")){
                findings.add(new Finding(p,"No se identificó un Pasuk; no se añade como cita."));
                continue;
            }
            lines.add(p);
        }
        return new Result(String.join("\n",lines).replaceAll("\\n{3,}","\n\n").trim(),findings);
    }
}
