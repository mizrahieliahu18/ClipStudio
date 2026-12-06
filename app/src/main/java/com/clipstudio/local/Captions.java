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
            if (!Double.isFinite(a) || !Double.isFinite(b) || b <= a || text.isEmpty()) {
                throw new IllegalArgumentException("Revisa los tiempos de las frases; no deben superponerse.");
            }
            // Forgiving with clips that were shortened: phrases past the end are dropped or cut,
            // and a phrase that starts a hair before the previous one ends is nudged. Subtitles are never all lost.
            if (a >= duration) continue;
            if (a < previous - 0.05) throw new IllegalArgumentException("Revisa los tiempos de las frases; no deben superponerse.");
            if (a < previous) a = previous;
            if (b <= a + 0.01) continue;
            if (b > duration) b = duration;
            if (timings != null) for (int i = 0; i < timings.length; i++) timings[i] = Math.max(a, Math.min(b, timings[i]));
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
                // Up to two short lines per screen; it ends at a comma or period when one comes after a few words,
                // and does not leave one or two words alone for the next screen.
                while(j<words.length&&(j==i||(j-i<7&&chars+words[j].length()+1<=36))) {
                    chars+=words[j].length()+1;j++;
                    if(chars>=14&&words[j-1].matches(".*[.,;:?!…]$"))break;
                }
                if(words.length-j<=2&&words.length-j>0&&chars+String.join(" ",java.util.Arrays.copyOfRange(words,j,words.length)).length()<=44)j=words.length;
                boolean exact=cue.wordStarts!=null&&cue.wordStarts.length==words.length;
                double a=i==0?cue.start:exact?cue.wordStarts[i]:cue.start+(cue.end-cue.start)*i/words.length;
                double b=j==words.length?cue.end:exact?cue.wordStarts[j]:cue.start+(cue.end-cue.start)*j/words.length;
                while(b<=a+0.02&&j<words.length){j++;b=j==words.length?cue.end:exact?cue.wordStarts[j]:cue.start+(cue.end-cue.start)*j/words.length;}
                // A pause inside the phrase: this piece ends with its last word, not when the next one starts.
                if(exact&&j<words.length){double spoken=cue.wordStarts[j-1]+Math.min(1.2,0.09*words[j-1].length()+0.3);if(spoken<b-0.25&&spoken>a+0.3)b=spoken;}
                if(b<=a&&i>0&&!out.isEmpty()){Cue previous=out.remove(out.size()-1);out.add(new Cue(previous.start,cue.end,previous.text+" "+String.join(" ",java.util.Arrays.copyOfRange(words,i,j))));break;}
                String text=String.join(" ",java.util.Arrays.copyOfRange(words,i,j));
                if(b>a)out.add(new Cue(a,b,text,exact?java.util.Arrays.copyOfRange(cue.wordStarts,i,j):null));
                i=j;
            }
        }
        return out;
    }

    /**
     * Subtitles follow the voice: each phrase starts when its first word is heard and ends shortly
     * after its last word, using the loudness of the audio (20 ms frames) to correct Whisper's times.
     * In pauses nothing is on screen, so the next phrase never shows before it is said.
     */
    static List<Cue> tighten(List<Cue> input, float[] pcm, int rate) {
        if (pcm == null || pcm.length < rate / 2 || input.isEmpty()) return input;
        int frame = Math.max(1, rate / 50), frames = pcm.length / frame;
        float[] rms = new float[frames];
        for (int f = 0; f < frames; f++) {
            double sum = 0;
            for (int i = f * frame, e = i + frame; i < e; i++) sum += pcm[i] * pcm[i];
            rms[f] = (float) Math.sqrt(sum / frame);
        }
        float[] sorted = rms.clone();
        java.util.Arrays.sort(sorted);
        float floor = sorted[Math.min(sorted.length - 1, sorted.length / 5)], loud = sorted[Math.min(sorted.length - 1, sorted.length * 9 / 10)];
        float threshold = Math.max(0.006f, Math.max(floor * 2.5f, floor + (loud - floor) * 0.12f));
        double step = 1.0 / 50;
        List<Cue> out = new ArrayList<>();
        double previousEnd = 0;
        for (Cue original : input) {
            Cue c = original;
            // Whisper sometimes places a whole phrase in a silence a second or two before it is said (and the
            // phrases after it follow late). A phrase that is mostly silent moves to where the voice starts, its
            // words with it; one that would begin before the previous ends moves after it.
            double span = c.end - c.start;
            int a0 = (int) Math.floor(c.start / step), a1 = Math.min(frames - 1, (int) Math.ceil(c.end / step)), voiced = 0;
            for (int f = Math.max(0, a0); f <= a1; f++) if (rms[f] > threshold) voiced++;
            double fraction = a1 > a0 ? voiced / (double) (a1 - a0 + 1) : 1;
            double base = Math.max(previousEnd, c.start);
            // Only a phrase that is almost all silence, with the silence at its start, is moved (soft voices
            // counted as silence used to push phrases late).
            int headVoiced = 0, head = Math.max(1, (int) ((a1 - a0) * 0.6));
            for (int f = Math.max(0, a0); f < Math.min(frames, a0 + head); f++) if (rms[f] > threshold) headVoiced++;
            if (fraction < 0.15 && headVoiced <= head / 10) {
                for (int f = (int) Math.floor(base / step); f < frames - 1 && f * step <= c.start + 2.5; f++)
                    if (rms[f] > threshold && rms[f + 1] > threshold) { base = Math.max(base, f * step - 0.04); break; }
            }
            // Moved later, it is squeezed rather than pushed whole: the phrases after it stay where they are said.
            if (base > c.start + 0.01) c = retime(c, base, Math.max(c.end, base + Math.min(span, 1.2)));
            String[] w = words(c.text);
            boolean exact = c.wordStarts != null && c.wordStarts.length == w.length && w.length > 0;
            double first = exact ? c.wordStarts[0] : c.start, last = exact ? c.wordStarts[w.length - 1] : c.start;
            // Start: the first voiced moment near the first word (Whisper is often a little early or late).
            double from = Math.max(previousEnd, Math.max(c.start - 0.15, first - 0.35)), to = Math.min(c.end - 0.2, first + 1.0);
            double start = Math.max(previousEnd, c.start);
            for (int f = (int) Math.floor(from / step); f < frames - 1 && f * step <= to; f++)
                if (rms[f] > threshold && rms[f + 1] > threshold) { start = Math.max(previousEnd, f * step - 0.04); break; }
            // End: the last voiced moment after the last word, before a pause of a quarter second.
            double wordGuess = exact ? last + Math.min(1.2, 0.09 * w[w.length - 1].length() + 0.25) : c.end;
            double end = Math.min(c.end, wordGuess + 0.25);
            int quiet = 0;
            double lastVoice = -1;
            for (int f = (int) Math.floor(Math.max(start, last) / step); f < frames && f * step <= c.end; f++) {
                if (rms[f] > threshold) { lastVoice = f * step; quiet = 0; }
                else if (lastVoice >= 0 && ++quiet >= 12) break;
            }
            if (lastVoice >= 0) end = Math.min(c.end, Math.max(lastVoice + 0.15, exact ? last + 0.15 : start + 0.3));
            if (end > (pcm.length / (double) rate)) end = pcm.length / (double) rate;
            if (end < start + 0.3) end = Math.min(c.end, start + 0.3);
            // A phrase moved later keeps enough time to be read.
            if (end < start + Math.min(span, 1.2)) end = start + Math.min(span, 1.2);
            if (end <= start) { out.add(c); previousEnd = c.end; continue; }
            double[] times = null;
            if (exact) {
                times = c.wordStarts.clone();
                for (int i = 0; i < times.length; i++) times[i] = Math.max(start, Math.min(end, times[i]));
                for (int i = 1; i < times.length; i++) times[i] = Math.max(times[i], times[i - 1]);
            }
            out.add(new Cue(start, end, c.text, times));
            previousEnd = end;
        }
        return out;
    }

    /** Same phrase between new times; word timings stretch with it. */
    static Cue retime(Cue c,double a,double b){
        double[] times=null;
        if(c.wordStarts!=null&&c.end>c.start){
            times=new double[c.wordStarts.length];
            double k=(b-a)/(c.end-c.start);
            for(int i=0;i<times.length;i++)times[i]=Math.max(a,Math.min(b,a+(c.wordStarts[i]-c.start)*k));
        }
        return new Cue(a,b,c.text,times);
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

    /**
     * Two even lines at most: the break goes where both halves are most alike (after a comma or period when one is
     * close), never leaving one word alone on a line.
     */
    static String wrap(String text) {
        String[] w = words(text);
        int total = text.trim().length();
        if (w.length < 2 || total <= 22) return String.join(" ", w);
        int best = -1; double score = Double.MAX_VALUE;
        for (int k = 1; k < w.length; k++) {
            int left = String.join(" ", java.util.Arrays.copyOfRange(w, 0, k)).length();
            int right = String.join(" ", java.util.Arrays.copyOfRange(w, k, w.length)).length();
            double sc = Math.max(left, right) + (w[k - 1].matches(".*[.,;:?!…]$") ? -3 : 0) + ((k == 1 || k == w.length - 1) ? 6 : 0);
            if (sc < score) { score = sc; best = k; }
        }
        String a = String.join(" ", java.util.Arrays.copyOfRange(w, 0, best)), b = String.join(" ", java.util.Arrays.copyOfRange(w, best, w.length));
        if (Math.max(a.length(), b.length()) <= 28) return a + "\n" + b;
        // Very long (rare): three even lines.
        StringBuilder out = new StringBuilder(); int n = 0, per = (int) Math.ceil(total / 3.0) + 2;
        for (String word : w) {
            if (n > 0 && n + 1 + word.length() > per) { out.append('\n'); n = 0; }
            if (n > 0) { out.append(' '); n++; }
            out.append(word); n += word.length();
        }
        return out.toString();
    }
}
