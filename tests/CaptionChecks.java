package com.clipstudio.local;
import java.util.List;

public final class CaptionChecks {
    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        List<Captions.Cue> list = Captions.parse("0 | 3 | hola mundo | @0.1,1.7\n3 | 6 | segunda frase", 6);
        check(list.size() == 2, "parse cues");
        check(Captions.activeWord(list.get(0), 1.5) == 0, "native timing");
        check(Captions.activeWord(list.get(0), 1.8) == 1, "native timing transition");
        check(Captions.activeWord(list.get(1), 5) == 1, "fallback timing");
        check(Captions.parse(Captions.serialize(list), 6).get(0).wordStarts.length == 2, "roundtrip");
        check(Captions.at(list, 3).equals("segunda frase"), "boundary");
        check(Captions.at(list, 6).isEmpty(), "end boundary");
        String corrected = CaptionDictionary.apply(Captions.serialize(list), "mundo = Torá", 6);
        check(Captions.parse(corrected, 6).get(0).text.equals("hola Torá"), "dictionary");
        check(Captions.parse(corrected, 6).get(0).wordStarts.length == 2, "timings retained");
        boolean rejected = false;
        try { Captions.parse("0 | 3 | a\n2 | 4 | b", 6); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "reject overlap");
        Captions.Cue original = list.get(0);
        check(Captions.editedWordStarts(original, 0, 3, "hola Torá")[1] == 1.7, "same-count spelling edit preserves timings");
        check(Captions.editedWordStarts(original, 0, 3, "hola a todos") == null, "changed word count falls back");
        check(Captions.editedWordStarts(original, 0.2, 3, "hola mundo") == null, "changed interval falls back");
        check(Captions.activeWordStart(list.get(0), 1.8) == 1.7, "active word start from timings");
        check(Math.abs(Captions.activeWordStart(list.get(1), 5) - 4.5) < 1e-9, "active word start approximated");
        System.out.println("Caption and dictionary checks passed.");
    }
}
