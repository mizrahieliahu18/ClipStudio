package com.clipstudio.local;

import java.util.*;
import java.util.regex.*;

/** Deterministic safeguards, independent of the language model. They do not certify semantic fidelity. */
final class EditorialQuality {
    private EditorialQuality() {}
    private static final Pattern STAMPS=Pattern.compile("\\[\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[–—-]\\s*\\d{1,2}:\\d{2}(?::\\d{2})?)?\\]\\s*");
    private static final Pattern REF=Pattern.compile("[\\[(]\\s*([\\p{L}][\\p{L}\\p{M} .'’]{0,40}?)\\s+(\\d{1,4})(?:\\s*[, :/]\\s*(\\d{1,4})|\\s*([aAbB]))?\\s*[\\])]");
    private static final Pattern META=Pattern.compile("(?iu)^(?:!!\\s*)?(?:\\[?revisar\\s*:|revisión necesaria\\s*:|la (?:frase|referencia|expresión|palabra) .{1,260}(?:requiere revisión|resulta incomprensible|confirmar la grafía)|el fragmento .{1,260}(?:no es comprensible|requiere revisión))");
    private static final Pattern UNIT=Pattern.compile("(?iu)\\b(palabra|día|hora|mes|capítulo|folio|versículo)\\s+(?:número\\s+)?(\\d{1,4})\\b");
    private static final Pattern DATE=Pattern.compile("(?iu)\\b(\\d{1,2})\\s+de\\s+(enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|octubre|noviembre|diciembre)\\b");
    private static final Pattern HOUR=Pattern.compile("(?iu)\\ba las\\s+(una|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|\\d{1,2})\\s+de la\\s+(mañana|tarde|noche)\\b");
    private static String number(String value){
        String[] nums={"","una","dos","tres","cuatro","cinco","seis","siete","ocho","nueve","diez","once","doce"};
        if("uno".equalsIgnoreCase(value))return "1";
        for(int i=1;i<nums.length;i++)if(nums[i].equalsIgnoreCase(value))return String.valueOf(i);
        return value;
    }
    private static Map<String,Set<String>> units(String s){
        Map<String,Set<String>> out=new HashMap<>();
        Matcher m=UNIT.matcher(s);
        while(m.find())out.computeIfAbsent(m.group(2),k->new HashSet<>()).add(m.group(1).toLowerCase(Locale.ROOT));
        m=DATE.matcher(s);
        while(m.find())out.computeIfAbsent(m.group(1),k->new HashSet<>()).add("fecha");
        m=HOUR.matcher(s);
        while(m.find())out.computeIfAbsent(number(m.group(1)),k->new HashSet<>()).add("hora");
        return out;
    }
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
    /** Never truncate a long document: group at line boundaries, split only oversized lines at whitespace. */
    static List<String> sections(String text,int maxChars){
        if(maxChars<100)throw new IllegalArgumentException("Sección demasiado corta");
        List<String> out=new ArrayList<>();
        StringBuilder group=new StringBuilder();
        for(String line:text.split("\\r?\\n",-1)){
            String remaining=line.trim();
            if(remaining.isEmpty())continue;
            if(remaining.startsWith("!! ")){
                if(group.length()>0){out.add(group.toString());group.setLength(0);}
                // Preserve already-marked source paragraphs verbatim.
                out.add(remaining);continue;
            }
            while(remaining.length()>maxChars){
                if(group.length()>0){out.add(group.toString());group.setLength(0);}
                int split=remaining.lastIndexOf(' ',maxChars);
                if(split<=0)split=maxChars;
                out.add(remaining.substring(0,split).trim());remaining=remaining.substring(split).trim();
            }
            if(remaining.isEmpty())continue;
            if(group.length()>0&&group.length()+remaining.length()+2>maxChars){out.add(group.toString());group.setLength(0);}
            if(group.length()>0)group.append("\n\n");
            group.append(remaining);
        }
        if(group.length()>0)out.add(group.toString());
        return out;
    }
    static Result inspect(String source,String draft){
        List<Finding> findings=new ArrayList<>(); List<String> lines=new ArrayList<>();
        String original=sourceText(source);
        Map<String,Set<String>> sourceUnits=units(original);
        Set<String> seen=new HashSet<>();
        boolean started=false;
        for(String line:draft.split("\\r?\\n",-1)){
            String p=line.trim();
            if(p.matches("(?:#{1,6}|[&+=]|!!|[-*_]{3,})\\s*"))continue;
            if(META.matcher(p).find()&&!EditorialProtocol.literal(original,p.replaceFirst("^!!\\s*",""))){
                findings.add(new Finding(p,"Nota editorial separada del cuerpo; cotejar con la transcripción."));
                continue;
            }
            int inline=p.indexOf("!!",3);
            if(inline>0){
                String tail=p.substring(inline).trim();
                if(META.matcher(tail).find()&&!EditorialProtocol.literal(original,tail.replaceFirst("^!!\\s*",""))){
                    findings.add(new Finding(tail,"Nota editorial separada del cuerpo; cotejar con la transcripción."));
                    p=p.substring(0,inline).trim();
                }else if(tail.equals("!!"))p="!! "+p.substring(0,inline).trim();
            }
            if(p.matches("(?iu)^(?:[#=]+\\s*)?(?:!!\\s*)?\\+\\s*[\\[(]?(?:pasuk no identificado|sin referencia de pasuk)[\\])]?.*$")){
                findings.add(new Finding(p,"No se identificó un Pasuk; no se añade como cita."));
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
            if(started&&p.matches("^(?:[#=]+\\s*)?\\+\\s+.*")){
                findings.add(new Finding(p,"Cita fuera de la posición de epígrafe; revisar su naturaleza."));
                p="!! "+p.replaceFirst("^(?:[#=]+\\s*)?\\+\\s+","");
            }
            Map<String,Set<String>> draftUnits=units(p);
            boolean mismatch=false;
            for(Map.Entry<String,Set<String>> e:draftUnits.entrySet()){
                Set<String> src=sourceUnits.get(e.getKey());
                if(src==null)continue;
                for(String unit:e.getValue()){
                    if(!src.contains(unit)){
                        // Flag only competing explicit categories; absence alone is not proof of invention.
                        findings.add(new Finding(p,"Posible cambio de unidad del número "+e.getKey()+"; revisar la fuente."));
                        mismatch=true;
                    }
                }
            }
            String normalized=EditorialProtocol.normalize(p);
            if(normalized.length()>=90&&normalized.split(" ").length>=15&&!seen.add(normalized)){
                findings.add(new Finding(p,"Párrafo repetido literalmente; verificar que no sea énfasis intencional."));
                mismatch=true;
            }
            if(mismatch&&!p.startsWith("!! "))p="!! "+p.replaceFirst("^##\\s+","");
            if(!p.isEmpty())started=true;
            lines.add(p);
        }
        return new Result(String.join("\n",lines).replaceAll("\\n{3,}","\n\n").trim(),findings);
    }
}
