package com.clipstudio.local;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class Captions {
    static final class Cue {
        final double start;
        final double end;
        final String text;
        final double[] wordStarts;

        Cue(double start, double end, String text) {
            this(start, end, text, null);
        }

        Cue(double start, double end, String text, double[] wordStarts) {
            this.start = start;
            this.end = end;
            this.text = text;
            this.wordStarts = wordStarts == null ? null : wordStarts.clone();
        }
    }

    static List<Cue> parse(String raw, double duration) {
        List<Cue> cues = new ArrayList<>();
        raw = raw.trim();
        if (raw.isEmpty()) return cues;
        if (!Double.isFinite(duration) || duration <= 0) {
            throw new IllegalArgumentException("Selecciona primero un intervalo válido.");
        }
        if (!raw.contains("|")) {
            cues.add(new Cue(0, duration, raw.replaceAll("\\s+", " ")));
            return cues;
        }
        double previous = 0;
        for (String line : raw.split("\\r?\\n")) {
            if (line.trim().isEmpty()) continue;
            String[] parts = line.split("\\|", 3);
            if (parts.length != 3) throw new IllegalArgumentException("Usa inicio | fin | texto.");
            double a = Double.parseDouble(parts[0].trim());
            double b = Double.parseDouble(parts[1].trim());
            String text = parts[2].trim();
            double[] timings = null;
            int marker = text.lastIndexOf(" | @");
            if (marker >= 0) {
                String metadata = text.substring(marker + 4);
                text = text.substring(0, marker).trim();
                try {
                    String[] values = metadata.split(",");
                    if (values.length == words(text).length) {
                        timings = new double[values.length];
                        double last = a;
                        for (int i = 0; i < values.length; i++) {
                            double value = Double.parseDouble(values[i]);
                            if (!Double.isFinite(value) || value < last - 0.001 || value > b + 0.001) {
                                throw new IllegalArgumentException();
                            }
                            timings[i] = Math.max(last, Math.min(value, b));
                            last = timings[i];
                        }
                    }
                } catch (Exception ignored) {
                    timings = null;
                }
            }
            if (!Double.isFinite(a) || !Double.isFinite(b) || a < previous - 0.000001
                    || b <= a || a >= duration || b > duration + 0.011 || text.isEmpty()) {
                throw new IllegalArgumentException("Revisa los tiempos de las frases; no deben superponerse.");
            }
            cues.add(new Cue(a, Math.min(b, duration), text, timings));
            previous = b;
        }
        return cues;
    }

    static String serialize(List<Cue> cues) {
        StringBuilder out = new StringBuilder();
        for (Cue c : cues) {
            if (out.length() > 0) out.append('\n');
            out.append(Double.toString(c.start)).append(" | ")
                    .append(Double.toString(c.end)).append(" | ")
                    .append(c.text.replaceAll("[\\r\\n]+", " "));
            if (c.wordStarts != null) {
                out.append(" | @");
                for (int i = 0; i < c.wordStarts.length; i++) {
                    if (i > 0) out.append(',');
                    out.append(Double.toString(c.wordStarts[i]));
                }
            }
        }
        return out.toString();
    }

    static Cue current(List<Cue> cues, double seconds) {
        for (Cue cue : cues) {
            if (seconds >= cue.start && seconds < cue.end) return cue;
        }
        return null;
    }

    static String at(List<Cue> cues, double seconds) {
        Cue cue = current(cues, seconds);
        return cue == null ? "" : cue.text;
    }

    static String[] words(String text) {
        String cleaned = text.trim();
        return cleaned.isEmpty() ? new String[0] : cleaned.split("\\s+");
    }

    // Real token-derived timings are retained when available. Edited/manual
    // captions use an evenly spaced fallback, not a claim of speech alignment.
    static int activeWord(Cue cue, double seconds) {
        int count = words(cue.text).length;
        if (count == 0) return -1;
        if (cue.wordStarts != null && cue.wordStarts.length == count) {
            int active = -1;
            for (int i = 0; i < count; i++) {
                if (seconds + 0.001 >= cue.wordStarts[i]) active = i;
                else break;
            }
            return active;
        }
        double ratio = (seconds - cue.start) / (cue.end - cue.start);
        return Math.max(0, Math.min(count - 1, (int)(ratio * count)));
    }

    /** Start time (seconds, clip-relative) of the active word; approximated when Whisper timings are missing. */
    static double activeWordStart(Cue cue, double seconds) {
        int active = activeWord(cue, seconds);
        if (active < 0) return seconds;
        int count = words(cue.text).length;
        if (cue.wordStarts != null && cue.wordStarts.length == count) return cue.wordStarts[active];
        return cue.start + (cue.end - cue.start) * active / count;
    }

    static double[] editedWordStarts(Cue original, double start, double end, String text) {
        if (original == null || original.wordStarts == null) return null;
        if (Math.abs(start - original.start) > 0.0001 || Math.abs(end - original.end) > 0.0001) return null;
        return words(text).length == original.wordStarts.length ? original.wordStarts.clone() : null;
    }

    /** Break long ASR segments into short readable phrases; keep real word timing when available. */
    static List<Cue> readable(List<Cue> input) {
        List<Cue> out=new ArrayList<>();
        for(Cue cue:input) {
            String[] words=words(cue.text);
            int i=0;
            while(i<words.length) {
                int j=i,chars=0;
                while(j<words.length&&(j==i||(j-i<8&&chars+words[j].length()+1<=42))) {
                    chars+=words[j].length()+1;j++;
                }
                boolean exact=cue.wordStarts!=null&&cue.wordStarts.length==words.length;
                double a=i==0?cue.start:exact?cue.wordStarts[i]:cue.start+(cue.end-cue.start)*i/words.length;
                double b=j==words.length?cue.end:exact?cue.wordStarts[j]:cue.start+(cue.end-cue.start)*j/words.length;
                while(b<=a+0.02&&j<words.length){j++;b=j==words.length?cue.end:exact?cue.wordStarts[j]:cue.start+(cue.end-cue.start)*j/words.length;}
                if(b<=a&&i>0&&!out.isEmpty()){Cue previous=out.remove(out.size()-1);out.add(new Cue(previous.start,cue.end,previous.text+" "+String.join(" ",java.util.Arrays.copyOfRange(words,i,j))));break;}
                String text=String.join(" ",java.util.Arrays.copyOfRange(words,i,j));
                if(b>a)out.add(new Cue(a,b,text,exact?java.util.Arrays.copyOfRange(cue.wordStarts,i,j):null));
                i=j;
            }
        }
        return out;
    }

    static List<Cue> slice(List<Cue> input,double a,double b){
        List<Cue> out=new ArrayList<>();
        for(Cue c:input){
            double start=Math.max(c.start,a),end=Math.min(c.end,b);
            if(end<=start+.001)continue;
            String[] words=words(c.text);
            if(words.length==0)continue;
            if(start<=c.start+.001&&end>=c.end-.001){
                double[] times=c.wordStarts==null?null:c.wordStarts.clone();
                if(times!=null)for(int i=0;i<times.length;i++)times[i]-=a;
                out.add(new Cue(start-a,end-a,c.text,times));continue;
            }
            int i=0,j=words.length;
            while(i<j&&(c.wordStarts!=null?c.wordStarts[i]:c.start+(c.end-c.start)*i/words.length)<start-.02)i++;
            while(j>i&&(c.wordStarts!=null?c.wordStarts[j-1]:c.start+(c.end-c.start)*(j-1)/words.length)>=end)j--;
            if(j<=i)continue;
            String text=String.join(" ",java.util.Arrays.copyOfRange(words,i,j));
            double[] times=c.wordStarts==null?null:java.util.Arrays.copyOfRange(c.wordStarts,i,j);
            if(times!=null)for(int k=0;k<times.length;k++)times[k]=Math.max(start-a,times[k]-a);
            out.add(new Cue(start-a,end-a,text,times));
        }
        return out;
    }

    static String wrap(String text) {
        StringBuilder out = new StringBuilder();
        int n = 0;
        for (String word : words(text)) {
            if (n > 0 && n + 1 + word.length() > 23) {
                out.append('\n');
                n = 0;
            }
            if (n > 0) {
                out.append(' ');
                n++;
            }
            out.append(word);
            n += word.length();
        }
        return out.toString();
    }
}
