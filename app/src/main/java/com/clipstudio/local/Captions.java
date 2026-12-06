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
        // First the whole clip: Whisper's phrases are matched to the pauses heard in the audio (it often drifts a
        // second or two ahead in a silence and stays ahead for several phrases).
        input = alignToPauses(input, rms, threshold, step);
        List<Cue> out = new ArrayList<>();
        double previousEnd = 0;
        for (Cue original : input) {
            Cue c = original;
            double span = c.end - c.start;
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
    /**
     * Whole-clip alignment. Each pause in the voice (a quarter second or more) is matched to the gap between two
     * words, preferring gaps after punctuation, keeping Whisper's drift steady from one match to the next and the
     * speaking speed even between them. The words between two matched pauses are then laid over the voice heard
     * there, in their own proportions. A clip whose pauses don't match anything keeps Whisper's times.
     */
    static List<Cue> alignToPauses(List<Cue> input, float[] rms, float threshold, double step) {
        int frames = rms.length;
        boolean[] v = new boolean[frames];
        for (int f = 0; f < frames; f++) v[f] = rms[f] > threshold;
        // Tiny holes inside a word are voice; tiny blips inside a silence are not.
        for (int pass = 0; pass < 2; pass++) {
            int f = 0;
            while (f < frames) {
                int g = f;
                while (g < frames && v[g] == v[f]) g++;
                if (pass == 0 && !v[f] && f > 0 && g < frames && g - f < 6) for (int k = f; k < g; k++) v[k] = true;
                if (pass == 1 && v[f] && g - f < 5) for (int k = f; k < g; k++) v[k] = false;
                f = g;
            }
        }
        double[] cv = new double[frames + 1];
        for (int f = 0; f < frames; f++) cv[f + 1] = cv[f] + (v[f] ? step : 0);
        List<double[]> pauses = new ArrayList<>();
        double firstVoice = -1, lastVoice = -1;
        int f0 = 0;
        while (f0 < frames) {
            int g = f0;
            while (g < frames && v[g] == v[f0]) g++;
            if (v[f0]) { if (firstVoice < 0) firstVoice = f0 * step; lastVoice = g * step; }
            else if (f0 > 0 && g < frames && (g - f0) * step >= 0.25) pauses.add(new double[]{f0 * step, g * step});
            f0 = g;
        }
        if (firstVoice < 0 || pauses.isEmpty()) return input;
        // Every word with its time (cues without word times share their span by letters).
        List<String> word = new ArrayList<>();
        List<Double> time = new ArrayList<>();
        List<Integer> cueOf = new ArrayList<>();
        for (int ci = 0; ci < input.size(); ci++) {
            Cue c = input.get(ci);
            String[] w = words(c.text);
            boolean exact = c.wordStarts != null && c.wordStarts.length == w.length;
            int letters = 0;
            for (String x : w) letters += x.length() + 1;
            int seen = 0;
            for (int i = 0; i < w.length; i++) {
                word.add(w[i]);
                time.add(exact ? c.wordStarts[i] : c.start + (c.end - c.start) * seen / Math.max(1.0, letters));
                cueOf.add(ci);
                seen += w[i].length() + 1;
            }
        }
        int n = word.size(), J = pauses.size();
        if (n < 3 || n > 700 || J > 200) return input;
        for (int i = 1; i < n; i++) if (time.get(i) < time.get(i - 1)) time.set(i, time.get(i - 1));
        double[] chars = new double[n + 1];
        for (int i = 0; i < n; i++) chars[i + 1] = chars[i] + word.get(i).length() + 1;
        double lastEnd = Math.max(input.get(input.size() - 1).end, time.get(n - 1) + 0.3);
        double voicedAll = voiced(cv, step, firstVoice, lastVoice);
        if (voicedAll < 0.5) return input;
        double rate = chars[n] / voicedAll;
        int B = n - 1; // gap b sits between word b and word b + 1
        // cost[j][b]: pause j matched to gap b. Start node: before the first word, at the first voice.
        double[][] cost = new double[J][B];
        int[][] fromJ = new int[J][B], fromB = new int[J][B];
        for (double[] row : cost) java.util.Arrays.fill(row, Double.MAX_VALUE);
        double[] skipPrefix = new double[J + 1];
        for (int j = 0; j < J; j++) skipPrefix[j + 1] = skipPrefix[j] + 0.3 + 1.2 * Math.max(0, pauses.get(j)[1] - pauses.get(j)[0] - 0.3);
        double drift0 = firstVoice - time.get(0);
        for (int j = 0; j < J; j++) {
            double p0 = pauses.get(j)[0], p1 = pauses.get(j)[1];
            for (int b = 0; b < B; b++) {
                double bt = time.get(b + 1);
                String last = word.get(b);
                double punct = ".,;:?!".indexOf(last.charAt(last.length() - 1)) >= 0 ? 0 : 0.45;
                double best = Double.MAX_VALUE;
                int bj = -2, bb = -2;
                // From the start.
                if (Math.abs(bt + drift0 - p1) <= 4) {
                    double c = skipPrefix[j] + Math.abs(bt + drift0 - p1) * 0.5 + punct + speed(chars, cv, step, rate, 0, b + 1, firstVoice, p0);
                    if (c < best) { best = c; bj = -1; bb = -1; }
                }
                for (int jj = Math.max(0, j - 8); jj < j; jj++) for (int ii = 0; ii < b; ii++) {
                    if (cost[jj][ii] == Double.MAX_VALUE) continue;
                    double drift = pauses.get(jj)[1] - time.get(ii + 1);
                    double miss = Math.abs(bt + drift - p1);
                    if (miss > 4) continue;
                    double c = cost[jj][ii] + skipPrefix[j] - skipPrefix[jj + 1] + miss * 0.5 + punct
                            + speed(chars, cv, step, rate, ii + 1, b + 1, pauses.get(jj)[1], p0);
                    if (c < best) { best = c; bj = jj; bb = ii; }
                }
                cost[j][b] = best; fromJ[j][b] = bj; fromB[j][b] = bb;
            }
        }
        // The end: the last matched pause up to the last voice.
        double best = skipPrefix[J] + speed(chars, cv, step, rate, 0, n, firstVoice, lastVoice);
        int ej = -1, eb = -1;
        for (int j = 0; j < J; j++) for (int b = 0; b < B; b++) {
            if (cost[j][b] == Double.MAX_VALUE) continue;
            double c = cost[j][b] + skipPrefix[J] - skipPrefix[j + 1] + speed(chars, cv, step, rate, b + 1, n, pauses.get(j)[1], lastVoice);
            if (c < best) { best = c; ej = j; eb = b; }
        }
        if (ej < 0) return input;
        // Anchors: word index → when it starts, plus where the stretch before it ends.
        List<int[]> path = new ArrayList<>();
        for (int j = ej, b = eb; j >= 0; ) { path.add(0, new int[]{j, b}); int pj = fromJ[j][b], pb = fromB[j][b]; j = pj; b = pb; }
        double[] fresh = new double[n];
        int w0 = 0;
        double t0 = Math.min(firstVoice, time.get(0) + 1.5);
        if (firstVoice > time.get(0) + 1.5 || firstVoice < time.get(0) - 1.5) t0 = time.get(0);
        for (int k = 0; k <= path.size(); k++) {
            int w1 = k < path.size() ? path.get(k)[1] + 1 : n;
            double t1 = k < path.size() ? pauses.get(path.get(k)[0])[0] : Math.max(lastVoice, Math.min(lastEnd, time.get(n - 1) + 0.3));
            double from = time.get(w0), to = w1 < n ? time.get(w1) : Math.max(from + 0.01, lastEnd);
            double total = voiced(cv, step, t0, t1);
            for (int i = w0; i < w1; i++) {
                double q = to > from ? (time.get(i) - from) / (to - from) : 0;
                fresh[i] = total > 0.05 ? at(cv, step, t0, total * Math.max(0, Math.min(0.98, q))) : t0 + (t1 - t0) * q;
            }
            if (k < path.size()) { w0 = w1; t0 = pauses.get(path.get(k)[0])[1] - 0.04; }
        }
        for (int i = 1; i < n; i++) fresh[i] = Math.max(fresh[i], fresh[i - 1]);
        List<Cue> out = new ArrayList<>();
        for (int ci = 0, i = 0; ci < input.size(); ci++) {
            Cue c = input.get(ci);
            int first = i;
            while (i < n && cueOf.get(i) == ci) i++;
            if (i == first) { out.add(c); continue; }
            double[] starts = java.util.Arrays.copyOfRange(fresh, first, i);
            double start = starts[0];
            double end = i < n ? Math.max(start + 0.3, fresh[i]) : Math.max(start + 0.3, Math.min(lastEnd, Math.max(lastVoice, starts[starts.length - 1] + 0.3)));
            // A last phrase heard nowhere (Whisper inventing words in the closing silence) is dropped.
            if (i == n && ci == input.size() - 1 && ci > 0 && start > lastVoice + 0.3) continue;
            boolean exact = c.wordStarts != null && c.wordStarts.length == starts.length;
            out.add(new Cue(start, end, c.text, exact ? starts : null));
        }
        return out;
    }
    private static double voiced(double[] cv, double step, double a, double b) {
        int fa = (int) Math.max(0, Math.min(cv.length - 1, Math.floor(a / step))), fb = (int) Math.max(0, Math.min(cv.length - 1, Math.ceil(b / step)));
        return fb > fa ? cv[fb] - cv[fa] : 0;
    }
    /** The moment where `amount` seconds of voice have passed since `a`. */
    private static double at(double[] cv, double step, double a, double amount) {
        int f = (int) Math.max(0, Math.min(cv.length - 1, Math.floor(a / step)));
        double goal = cv[f] + amount;
        while (f < cv.length - 1 && cv[f + 1] < goal) f++;
        return Math.max(a, (f + 1) * step - step / 2);
    }
    /** How far the speaking speed of words [i0, i1) said in [a, b] is from the clip's own speed. */
    private static double speed(double[] chars, double[] cv, double step, double rate, int i0, int i1, double a, double b) {
        if (i1 <= i0) return b - a > 0.6 ? 1.0 : 0;
        double heard = voiced(cv, step, a, b);
        if (heard < 0.15) return 5.0;
        return Math.abs(Math.log((chars[i1] - chars[i0]) / heard / rate)) * 1.2;
    }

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
