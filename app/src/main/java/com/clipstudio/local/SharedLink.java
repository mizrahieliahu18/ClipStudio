package com.clipstudio.local;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pulls the first web link out of text another app shared (often "Mira esto: https://…"). */
final class SharedLink {
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);

    static String from(String text) {
        if (text == null || text.length() > 10_000) return null;
        Matcher m = URL.matcher(text);
        if (!m.find()) return null;
        String url = m.group().replaceAll("[).,;!?»”]+$", "");
        if (url.length() > 2048) return null;
        try {
            java.net.URI u = new java.net.URI(url);
            if (u.getHost() == null || u.getHost().isEmpty()) return null;
        } catch (Exception e) { return null; }
        return url;
    }
}
