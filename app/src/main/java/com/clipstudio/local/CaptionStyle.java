package com.clipstudio.local;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.TextPaint;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.BackgroundColorSpan;
import android.text.style.CharacterStyle;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UpdateAppearance;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class CaptionStyle {
    static final int KARAOKE = 3;
    static final int POP = 4;

    private static final class Shadow extends CharacterStyle implements UpdateAppearance {
        private final float radius;
        Shadow(float radius) { this.radius = radius; }
        @Override public void updateDrawState(TextPaint paint) {
            paint.setShadowLayer(radius, 0, 2, Color.BLACK);
        }
    }

    static SpannableString render(List<Captions.Cue> cues, double seconds,
                                  int tint, int mode, int pixelSize, int font) {
        Captions.Cue cue = Captions.current(cues, seconds);
        if (cue == null) return new SpannableString("");
        String wrapped = Captions.wrap(cue.text);
        SpannableString result = new SpannableString(wrapped);
        if (result.length() == 0) return result;
        boolean karaoke = mode == KARAOKE || mode == POP;
        int primary = karaoke ? Color.WHITE : tint;
        int highlight = tint == Color.WHITE ? StudioUi.ACCENT : tint;
        result.setSpan(new ForegroundColorSpan(primary), 0, result.length(), 0);
        String family = font == 1 ? "sans-serif-condensed" : font == 2 ? "serif" : font == 3 ? "sans-serif-black" : "sans-serif";
        Typeface montserrat = font == 3 ? StudioUi.blackIfLoaded() : null;
        result.setSpan(montserrat != null ? new TypefaceSpan(montserrat) : new TypefaceSpan(family), 0, result.length(), 0);
        if (pixelSize > 0) result.setSpan(new AbsoluteSizeSpan(pixelSize), 0, result.length(), 0);
        if (mode == 1 || karaoke) result.setSpan(new StyleSpan(Typeface.BOLD), 0, result.length(), 0);
        if (mode == 2) result.setSpan(new BackgroundColorSpan(0xbb000000), 0, result.length(), 0);
        result.setSpan(new Shadow(pixelSize > 0 ? 5f : 3f), 0, result.length(), 0);
        if (karaoke) {
            int active = Captions.activeWord(cue, seconds);
            Matcher matcher = Pattern.compile("\\S+").matcher(wrapped);
            int index = 0;
            while (matcher.find()) {
                if (index++ == active) {
                    result.setSpan(new ForegroundColorSpan(highlight), matcher.start(), matcher.end(), 0);
                    // Karaoke pop: 1 → 1.08 → 1 over the first 180 ms of the word.
                    double t = (seconds - Captions.activeWordStart(cue, seconds)) / 0.18;
                    if (t >= 0 && t < 1) {
                        float scale = (float)(1 + 0.08 * Math.sin(Math.PI * t));
                        result.setSpan(new RelativeSizeSpan(scale), matcher.start(), matcher.end(), 0);
                    }
                    if (mode == POP) result.setSpan(new BackgroundColorSpan(0xcc151515),
                            matcher.start(), matcher.end(), 0);
                    break;
                }
            }
        }
        return result;
    }
}
