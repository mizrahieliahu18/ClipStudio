package com.clipstudio.local;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import java.io.File;
import java.nio.ByteBuffer;

/**
 * Copies a stretch of a class's audio into its own small file, without re-encoding (fast). Gemini then hears only that
 * stretch: sending the whole hour with every request used up the free allowance and fell back to the slow phone.
 */
final class AudioCut {
    /** Seconds of an MP3, counted frame by frame; 0 when it is another kind of audio. */
    static double mp3Seconds(Context c, Uri uri) {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(c, uri, null);
            for (int i = 0; i < ex.getTrackCount(); i++) if (mp3(ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)))
                try (java.io.InputStream in = c.getContentResolver().openInputStream(uri)) { return in == null ? 0 : Mp3Cut.duration(in); }
        } catch (Exception ignored) { } finally { ex.release(); }
        return 0;
    }
    private static boolean mp3(String mime) { return "audio/mpeg".equals(mime) || "audio/mpeg-L2".equals(mime); }

    /** @return the file's mime type ("audio/mp4", "audio/webm" or "audio/mpeg"), or null when this audio can't be cut this way. */
    static String cut(Context c, Uri uri, double a, double b, File out) {
        MediaExtractor ex = new MediaExtractor();
        MediaMuxer mux = null;
        try {
            ex.setDataSource(c, uri, null);
            int track = -1;
            MediaFormat format = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) { track = i; format = f; break; }
            }
            if (track < 0) return null;
            String mime = format.getString(MediaFormat.KEY_MIME);
            // Podcasts: an MP3 is cut by its own frames (Android has no container to write it in).
            if (mp3(mime)) {
                int frames;
                try (java.io.InputStream in = c.getContentResolver().openInputStream(uri); java.io.OutputStream o = new java.io.BufferedOutputStream(new java.io.FileOutputStream(out))) {
                    frames = in == null ? 0 : Mp3Cut.cut(in, o, a, b);
                }
                return frames > 0 && out.length() > 1000 ? "audio/mpeg" : null;
            }
            int container; String type;
            if ("audio/mp4a-latm".equals(mime)) { container = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4; type = "audio/mp4"; }
            else if ("audio/opus".equals(mime) || "audio/vorbis".equals(mime)) { container = MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM; type = "audio/webm"; }
            else return null;
            mux = new MediaMuxer(out.getAbsolutePath(), container);
            int dst = mux.addTrack(format);
            mux.start();
            ex.selectTrack(track);
            long from = Math.round(a * 1e6), to = Math.round(b * 1e6);
            ex.seekTo(from, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            int size = format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE) ? Math.max(65536, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)) : 1 << 20;
            ByteBuffer buf = ByteBuffer.allocate(size);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int samples = 0;
            while (true) {
                long t = ex.getSampleTime();
                if (t < 0 || t > to) break;
                int n = ex.readSampleData(buf, 0);
                if (n < 0) break;
                if (t >= from - 50_000) {
                    info.set(0, n, Math.max(0, t - from), (ex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                    mux.writeSampleData(dst, buf, info);
                    samples++;
                }
                ex.advance();
            }
            mux.stop();
            return samples > 0 && out.length() > 1000 ? type : null;
        } catch (Exception e) {
            return null;
        } finally {
            try { if (mux != null) mux.release(); } catch (Exception ignored) { }
            ex.release();
        }
    }
}
