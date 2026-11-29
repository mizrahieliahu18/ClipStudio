package com.clipstudio.local;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** User-defined literal replacements, applied locally after transcription. */
final class CaptionDictionary {
    static String apply(String transcript, String rules, double duration) {
        List<Captions.Cue> result = new ArrayList<>();
        for (Captions.Cue cue : Captions.parse(transcript, duration)) {
            String text = cue.text;
            for (String line : rules.split("\\r?\\n")) {
                int index = line.indexOf("=");
                if (index < 1) continue;
                String from = line.substring(0, index).trim();
                String to = line.substring(index + 1).trim();
                if (from.isEmpty() || to.isEmpty()) continue;
                Pattern pattern = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}])" +
                        Pattern.quote(from) + "(?![\\p{L}\\p{M}\\p{N}])",
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                text = pattern.matcher(text).replaceAll(Matcher.quoteReplacement(to));
            }
            double[] times = Captions.words(cue.text).length == Captions.words(text).length
                    ? cue.wordStarts : null;
            result.add(new Captions.Cue(cue.start, cue.end, text, times));
        }
        return Captions.serialize(result);
    }
}
