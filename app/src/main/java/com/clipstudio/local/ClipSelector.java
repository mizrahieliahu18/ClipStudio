package com.clipstudio.local;

import java.util.*;
import java.util.regex.Pattern;

/** Conservative candidate generation from actual speech boundaries, not arbitrary sliding windows. */
final class ClipSelector {
    static final class Moment {
        final double start,end,score;
        final String text;
        Moment(double a,double b,String t,double score){start=a;end=b;text=t;this.score=score;}
    }
    static boolean sentenceEnd(String s) {
        return s.trim().matches("(?s).*[.!?…][\\\"'”»)]*$");
    }
    static boolean weakStart(String s) {
        return s.toLowerCase(Locale.ROOT).trim().matches(
                "^(y|pero|porque|que|aunque|pues|además|también|entonces|sino|de|del|los|las|un|una|con|para|por|en|al)\\b.*")
                || (!s.isEmpty() && Character.isLowerCase(s.codePointAt(0)));
    }
    static boolean weakEnd(String s) {
        String t=s.toLowerCase(Locale.ROOT).trim().replaceAll("[^\\p{L} ]+$","");
        return t.matches("(?s).*\\b(y|o|pero|porque|que|de|del|el|la|los|las|con|para|por|en|un|una|si|cuando|como)$");
    }
    static String title(String s) {
        String clean=s.trim().replaceAll("\\s+"," ");
        if(clean.isEmpty())return "Fragmento";
        String[] words=clean.split(" ");
        StringBuilder result=new StringBuilder();
        for(String word:words) {
            if(result.length()>0 && result.length()+word.length()+1>85)break;
            if(result.length()>0)result.append(' ');
            result.append(word);
            if(result.length()>=25&&sentenceEnd(word))break;
        }
        return result.toString()+(result.length()<clean.length()?"…":"");
    }
    static List<Moment> candidates(List<Captions.Cue> raw,double duration,int limit) {
        List<Captions.Cue> cues=new ArrayList<>(raw);
        cues.sort(Comparator.comparingDouble(c->c.start));
        List<Moment> out=new ArrayList<>();
        double minimum=Math.min(limit*.55,Math.max(8,limit-5));
        for(int i=0;i<cues.size();i++) {
            Captions.Cue first=cues.get(i);
            if(first.start<0||first.end<=first.start||first.text.trim().isEmpty())continue;
            boolean startBoundary=i==0||sentenceEnd(cues.get(i-1).text)||first.start-cues.get(i-1).end>=.65;
            if(!startBoundary)continue;
            if(weakStart(first.text)&&i!=0&&first.start-cues.get(i-1).end<1.2)continue;
            StringBuilder text=new StringBuilder();
            double last=first.start;
            int sentences=0;
            Moment best=null;
            for(int j=i;j<cues.size();j++) {
                Captions.Cue c=cues.get(j);
                if(c.end-first.start>limit||c.end>duration+.05)break;
                if(c.start-last>8&&j>i)break;
                String value=c.text.trim();
                if(value.isEmpty())continue;
                if(text.length()>0)text.append(' ');
                text.append(value);
                last=Math.max(last,c.end);
                if(sentenceEnd(value))sentences++;
                double length=last-first.start;
                boolean boundary=sentenceEnd(value)||(j+1==cues.size())||
                        (j+1<cues.size()&&cues.get(j+1).start-last>=.8);
                if(length<minimum||!boundary||weakEnd(value))continue;
                String full=text.toString();
                if(full.split("\\s+").length<12)continue;
                String lower=full.toLowerCase(Locale.ROOT);
                double score=4+Math.min(4,sentences)*.45;
                if(!weakStart(first.text))score+=2;
                if(sentenceEnd(value))score+=2;
                if(lower.matches("(?s).*(¿[^?]+\\?|por qué|qué significa|cómo podemos|imagina|sabías).*"))score+=1.8;
                if(lower.matches("(?s).*(aprendemos|nos enseña|enseñanza|la lección|por eso|por lo tanto|lo importante|en conclusión|la clave|de aquí|debemos|podemos aprender).*"))score+=2.2;
                if(lower.matches("(?s).*(historia|por ejemplo|una vez|me contó|cuentan que).*"))score+=1;
                if(lower.matches("(?s).*(gracias por venir|buenas noches a todos|suscríbete|el micrófono|se escucha|la próxima semana).*"))score-=5;
                score+=1.5*length/limit;
                if(!sentenceEnd(value))score-=1;
                Moment candidate=new Moment(first.start,Math.min(duration,last),full,score);
                if(best==null||candidate.score>best.score)best=candidate;
            }
            if(best!=null)out.add(best);
        }
        out.sort((a,b)->Double.compare(b.score,a.score));
        return out;
    }
    static List<Moment> select(List<Moment> all,int count) {
        List<Moment> sorted=new ArrayList<>(all);
        sorted.sort((a,b)->Double.compare(b.score,a.score));
        List<Moment> result=new ArrayList<>();
        for(Moment a:sorted) {
            boolean overlap=false;
            for(Moment b:result)if(a.start<b.end+2&&a.end>b.start-2){overlap=true;break;}
            if(!overlap)result.add(a);
            if(result.size()>=count)break;
        }
        return result;
    }
}
