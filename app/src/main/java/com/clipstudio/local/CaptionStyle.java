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

    /** Preview text at exactly the export proportion (64 px on 1080), so lines break the same. */
    static int previewPx(android.view.View v) {
        return v.getWidth() > 0 ? Math.round(v.getWidth() * 64f / 1080f) : 0;
    }

    static SpannableString render(List<Captions.Cue> cues, double seconds,
                                  int tint, int mode, int pixelSize, int font) {
        return render(cues, seconds, tint, mode, pixelSize, font, 0, -1);
    }
    static SpannableString render(List<Captions.Cue> cues, double seconds,
                                  int tint, int mode, int pixelSize, int font, int background) {
        return render(cues, seconds, tint, mode, pixelSize, font, background, -1);
    }

    /** Block color for Clásico (2) and Pop: the user's color or the style's own, with the chosen opacity; 0 = no block. */
    static int block(int mode, int background, int alpha) {
        if (mode != 2 && mode != POP) return 0;
        if (background == ClipLook.NO_BACKGROUND) return 0;
        int base = background != 0 ? background : mode == 2 ? 0xbb000000 : 0xcc151515;
        return alpha >= 0 ? (base & 0xffffff) | (Math.max(0, Math.min(255, alpha)) << 24) : (background != 0 ? (base & 0xffffff) | 0xcc000000 : base);
    }

    /** @param background subtitle block color chosen by the user (ARGB), 0 = style's own, 1 = none. */
    static SpannableString render(List<Captions.Cue> cues, double seconds,
                                  int tint, int mode, int pixelSize, int font, int background, int alpha) {
        int blockColor = block(mode, background, alpha);
        Captions.Cue cue = Captions.current(cues, seconds);
        if (cue == null) return new SpannableString("");
        // Old clips too: no word shouts in capitals on screen.
        String wrapped = Captions.wrap("he".equals(CaptionDictionary.classLanguage) ? cue.text : CaptionDictionary.capitalizeTerms(cue.text, ""));
        SpannableString result = new SpannableString(wrapped);
        if (result.length() == 0) return result;
        boolean karaoke = mode == KARAOKE || mode == POP;
        // The color the user picks is the color they get: white stays white (no hidden turquoise).
        int primary = karaoke ? Color.WHITE : tint;
        int highlight = tint;
        result.setSpan(new ForegroundColorSpan(primary), 0, result.length(), 0);
        String family = font == 1 ? "sans-serif-condensed" : font == 2 ? "serif" : font == 3 ? "sans-serif-black" : "sans-serif";
        Typeface montserrat = font == 3 ? StudioUi.blackIfLoaded() : null;
        result.setSpan(montserrat != null ? new TypefaceSpan(montserrat) : new TypefaceSpan(family), 0, result.length(), 0);
        if (pixelSize > 0) result.setSpan(new AbsoluteSizeSpan(pixelSize), 0, result.length(), 0);
        if (mode == 1 || karaoke) result.setSpan(new StyleSpan(Typeface.BOLD), 0, result.length(), 0);
        if (mode == 2 && blockColor != 0) result.setSpan(new BackgroundColorSpan(blockColor), 0, result.length(), 0);
        result.setSpan(new Shadow(pixelSize > 0 ? 5f : 3f), 0, result.length(), 0);
        if (karaoke) {
            int active = Captions.activeWord(cue, seconds);
            Matcher matcher = Pattern.compile("\\S+").matcher(wrapped);
            int index = 0;
            while (matcher.find()) {
                if (index++ == active) {
                    // Color only: changing the word's size moved the line breaks (tested on device).
                    result.setSpan(new ForegroundColorSpan(highlight), matcher.start(), matcher.end(), 0);
                    if (mode == POP && blockColor != 0) result.setSpan(new BackgroundColorSpan(blockColor),
                            matcher.start(), matcher.end(), 0);
                    break;
                }
            }
        }
        return result;
    }
}
