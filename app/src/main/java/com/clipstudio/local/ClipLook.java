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
    /** Subtitle background (ARGB); 0 = the style's own. */
    int captionBackground = 0;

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
    }

    String key() { return titleMode + "|" + title + "|" + titlePos + "|" + captionPos + "|" + dim + "|" + captionBackground; }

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
