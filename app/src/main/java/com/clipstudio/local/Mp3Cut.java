package com.clipstudio.local;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Takes a stretch out of an MP3, frame by frame and without touching the sound. Podcasts come as MP3, and Android can't
 * write an MP3 into its own containers: before this the whole class was sent to Gemini with every request, and one busy
 * answer threw away everything heard. The time of each frame is counted from the start, so the cut is exact also in files
 * of variable quality or with adverts sewn in. Plain Java.
 */
final class Mp3Cut {
    /** What a frame header says: bytes, samples and samples per second; null when it is not one. */
    private static int[] header(int h) {
        if ((h >>> 21) != 0x7FF) return null;
        int version = h >> 19 & 3, layer = h >> 17 & 3, rate = h >> 10 & 3, bits = h >> 12 & 15;
        if (version == 1 || (layer != 1 && layer != 2) || rate == 3 || bits == 0 || bits == 15) return null;
        boolean one = version == 3, three = layer == 1;
        int hz = new int[]{44100, 48000, 32000}[rate] >> (one ? 0 : version == 2 ? 1 : 2);
        int kbps = (one ? three ? V1L3 : V1L2 : V2)[bits];
        int samples = three && !one ? 576 : 1152;
        return new int[]{samples / 8 * kbps * 1000 / hz + (h >> 9 & 1), samples, hz};
    }
    private static final int[] V1L3 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320};
    private static final int[] V1L2 = {0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384};
    private static final int[] V2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160};

    /** Same version, layer and rate: the next frame of the same sound. */
    private static boolean follows(int h, int next) { return header(next) != null && (h & 0xFFFE0C00) == (next & 0xFFFE0C00); }

    /** @return how many frames were written: those that start inside [a, b) seconds. */
    static int cut(InputStream in, OutputStream out, double a, double b) throws IOException { return (int) walk(in, out, a, b)[0]; }
    /** Seconds of sound, counted (the figure Android gives is a guess in files of variable quality); 0 when it isn't an MP3. */
    static double duration(InputStream in) throws IOException { return walk(in, null, 0, Double.MAX_VALUE)[1]; }

    private static double[] walk(InputStream raw, OutputStream out, double a, double b) throws IOException {
        BufferedInputStream in = new BufferedInputStream(raw, 1 << 16);
        byte[] data = new byte[8192];
        double t = 0;
        int written = 0;
        boolean sure = false, first = true;
        long h = int4(in);
        while (h >= 0 && t < b) {
            int head = (int) h;
            // A tag with the cover picture, at the start or where two files were joined.
            if (head >>> 8 == 0x494433) {
                in.mark(16);
                int skip = in.read() < 0 || in.read() < 0 ? -1 : (int) int4(in);
                if (skip >= 0 && (skip & 0x80808080) == 0) {
                    skip(in, (skip & 0x7F) | (skip >> 8 & 0x7F) << 7 | (skip >> 16 & 0x7F) << 14 | (skip >> 24 & 0x7F) << 21);
                    h = int4(in); sure = false; continue;
                }
                in.reset();
            }
            int[] f = header(head);
            if (f != null && !sure) {
                // Out of step: four bytes that look like a frame count only if another one comes right after.
                in.mark(f[0] + 8);
                skip(in, f[0] - 4);
                long next = int4(in);
                in.reset();
                if (next >= 0 && !follows(head, (int) next)) f = null;
            }
            if (f == null) {
                int x = in.read();
                if (x < 0) break;
                h = (h << 8 | x) & 0xFFFFFFFFL; sure = false; continue;
            }
            int rest = f[0] - 4;
            boolean info = false, wanted = out != null && t >= a;
            if (first || wanted) {
                int n = 0, r;
                while (n < rest && (r = in.read(data, n, rest - n)) > 0) n += r;
                if (n < rest) break; // the last frame came cut
                // The first frame may hold only the index of the file, without sound.
                if (first) { String s = new String(data, 0, Math.min(n, 48), java.nio.charset.StandardCharsets.ISO_8859_1); info = s.contains("Xing") || s.contains("Info") || s.contains("VBRI"); }
                if (wanted && !info) {
                    out.write(head >>> 24); out.write(head >>> 16); out.write(head >>> 8); out.write(head);
                    out.write(data, 0, rest);
                    written++;
                }
            } else if (skip(in, rest) < rest) break;
            first = false; sure = true;
            if (!info) t += (double) f[1] / f[2];
            h = int4(in);
            if (h >= 0 && !follows(head, (int) h)) sure = false;
        }
        return new double[]{written, t};
    }
    /** Four bytes as a number, or -1 at the end of the file. */
    private static long int4(InputStream in) throws IOException {
        long v = 0;
        for (int i = 0; i < 4; i++) { int x = in.read(); if (x < 0) return -1; v = v << 8 | x; }
        return v;
    }
    private static long skip(InputStream in, long n) throws IOException {
        long done = 0;
        while (done < n) { long k = in.skip(n - done); if (k <= 0) { if (in.read() < 0) break; k = 1; } done += k; }
        return done;
    }
}
