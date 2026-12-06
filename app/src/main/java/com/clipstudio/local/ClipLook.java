package com.clipstudio.local;

import android.os.Bundle;

/**
 * Where things sit on a clip and how the title shows. Positions are Media3 frame anchors:
 * +1 = top edge, 0 = middle, −1 = bottom edge; always kept inside a safe margin so TikTok,
 * Instagram and Shorts buttons never cover the text.
 */
final class ClipLook {
    static final int TITLE_OFF = 0, TITLE_START = 1, TITLE_END = 2, TITLE_ALWAYS = 3;
    static final float TOP = 0.6f, MIDDLE = 0f, BOTTOM = -0.62f;
    static final float SAFE_TOP = 0.7f, SAFE_BOTTOM = -0.66f;
    static final double TITLE_SECONDS = 2.0;

    int titleMode = TITLE_OFF;
    String title = "";
    float titlePos = MIDDLE, captionPos = BOTTOM;
    /** Darken the video behind the title when it shows at the start or the end. */
    boolean dim = true;
    /** Subtitle background (ARGB); 0 = the style's own color; {@link #NO_BACKGROUND} = none. */
    int captionBackground = 0;
    static final int NO_BACKGROUND = 1;
    /** Background opacity 0–255; −1 = the style's own. */
    int captionAlpha = -1;
    /** Playback speed of the exported clip, 1× to 2× in steps of 0.05 (1.2× sounds natural). The voice keeps its tone. */
    float speed = 1f;
    /** Subtitle letter size, relative to the normal size. */
    float captionScale = 1f;
    static final float[] SIZES = {0.85f, 1f, 1.2f, 1.4f};
    static final String[] SIZE_NAMES = {"Chico", "Normal", "Grande", "Muy grande"};
    static final float[] SPEEDS = {1f, 1.25f, 1.5f, 1.75f, 2f};
    /** 1 → "1×", 1.2 → "1.2×", 1.25 → "1.25×". */
    static String speedLabel(float s) {
        String t = String.format(java.util.Locale.US, "%.2f", s).replaceAll("0+$", "");
        if (t.endsWith(".")) t = t.substring(0, t.length() - 1);
        return t + "×";
    }

    static float safe(float pos) { return Math.max(SAFE_BOTTOM, Math.min(SAFE_TOP, pos)); }

    static ClipLook read(Bundle b) {
        ClipLook l = new ClipLook();
        if (b == null) return l;
        l.title = b.getString("hookTitle", "");
        l.titleMode = b.containsKey("hookMode") ? b.getInt("hookMode") : b.getBoolean("hookOn", false) ? TITLE_START : TITLE_OFF;
        l.titlePos = safe(b.getFloat("hookPos", MIDDLE));
        l.captionPos = safe(b.getFloat("capPos", BOTTOM));
        l.dim = b.getBoolean("hookDim", true);
        l.captionBackground = b.getInt("capBg", 0);
        l.captionAlpha = b.getInt("capAlpha", -1);
        l.speed = Math.max(0.5f, Math.min(2f, b.getFloat("speed", 1f)));
        l.captionScale = Math.max(0.6f, Math.min(1.8f, b.getFloat("capScale", 1f)));
        l.frameX = b.getFloat("frameX", -1f);
        l.frameY = b.getFloat("frameY", -1f);
        l.zoom = b.getFloat("zoom", -1f);
        return l;
    }

    void write(Bundle b) {
        b.putString("hookTitle", title);
        b.putInt("hookMode", titleMode);
        b.putBoolean("hookOn", titleMode != TITLE_OFF);
        b.putFloat("hookPos", titlePos);
        b.putFloat("capPos", captionPos);
        b.putBoolean("hookDim", dim);
        b.putInt("capBg", captionBackground);
        b.putInt("capAlpha", captionAlpha);
        b.putFloat("speed", speed);
        b.putFloat("capScale", captionScale);
        b.putFloat("frameX", frameX);
        b.putFloat("frameY", frameY);
        b.putFloat("zoom", zoom);
    }

    /** Where the speaker is, left to right (0..1): the vertical crop is centered there. -1 not looked yet, -2 no face. */
    float frameX = -1f;
    /** How high the speaker's face is (0..1, -1 unknown): a low face brings the vertical clip a little closer. */
    float frameY = -1f;
    /** How close the vertical clip is, chosen with the box (1 = full height); -1 = automatic from {@link #frameY}. */
    float zoom = -1f;

    String key() { return frameX + "|" + frameY + "|" + zoom + "|" + titleMode + "|" + title + "|" + titlePos + "|" + captionPos + "|" + dim + "|" + captionBackground + "|" + speed + "|" + captionScale + "|" + captionAlpha; }

    /** Is the title on screen at this second of a clip that lasts {@code duration}? */
    boolean titleVisible(double t, double duration) {
        if (titleMode == TITLE_OFF || title.trim().isEmpty()) return false;
        if (titleMode == TITLE_ALWAYS) return true;
        if (titleMode == TITLE_START) return t < TITLE_SECONDS;
        return t >= Math.max(0, duration - TITLE_SECONDS);
    }
    /** Start/end titles take the screen alone (subtitles wait); an always-on title shares it. */
    boolean titleAlone(double t, double duration) { return titleMode != TITLE_ALWAYS && titleVisible(t, duration); }
}
