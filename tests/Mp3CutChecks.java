package com.clipstudio.local;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/** Podcasts come as MP3: a stretch taken out of one starts and ends where it was asked, with nothing lost or moved. */
public final class Mp3CutChecks {
    private static final int[] KBPS = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320};
    private static void ok(boolean v, String what) { if (!v) throw new AssertionError(what); }

    /** One silent frame at 44,100: its number is written inside, so the test knows which ones came out. */
    private static void frame(ByteArrayOutputStream out, int kbpsIndex, int number, String mark) {
        int size = 144 * KBPS[kbpsIndex] * 1000 / 44100;
        byte[] f = new byte[size];
        f[0] = (byte) 0xFF; f[1] = (byte) 0xFB; f[2] = (byte) (kbpsIndex << 4); f[3] = 0;
        for (int i = 0; i < mark.length(); i++) f[36 + i] = (byte) mark.charAt(i);
        if (mark.isEmpty()) { f[50] = (byte) (number >> 16); f[51] = (byte) (number >> 8); f[52] = (byte) number; }
        out.write(f, 0, size);
    }
    /** A tag with a "picture" full of bytes that look like the start of a frame. */
    private static void tag(ByteArrayOutputStream out, int size) {
        out.write('I'); out.write('D'); out.write('3'); out.write(3); out.write(0); out.write(0);
        for (int s = 21; s >= 0; s -= 7) out.write(size >> s & 0x7F);
        for (int i = 0; i < size; i++) out.write(i % 4 == 0 ? 0xFF : i % 4 == 1 ? 0xFB : i % 4 == 2 ? 0x90 : 0);
    }
    /** Numbers of the frames in a cut. */
    private static java.util.List<Integer> numbers(byte[] mp3) {
        java.util.List<Integer> n = new java.util.ArrayList<>();
        for (int i = 0; i + 52 < mp3.length; ) {
            int size = 144 * KBPS[mp3[i + 2] >> 4 & 15] * 1000 / 44100;
            n.add((mp3[i + 50] & 255) << 16 | (mp3[i + 51] & 255) << 8 | mp3[i + 52] & 255);
            i += size;
        }
        return n;
    }

    public static void main(String[] args) throws Exception {
        final double one = 1152 / 44100.0;
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        tag(file, 30000);
        frame(file, 9, 0, "Xing");
        int total = 24000; // over ten minutes, of variable quality
        for (int i = 0; i < total; i++) {
            if (i == 9000) tag(file, 5000); // an advert sewn in, with its own tag
            frame(file, 1 + i * 7 % 14, i, "");
        }
        byte[] mp3 = file.toByteArray();
        ok(Math.abs(Mp3Cut.duration(new ByteArrayInputStream(mp3)) - total * one) < .001, "duración contada");

        for (double[] r : new double[][]{{0, 5}, {290, 610}, {590, 620}, {600, 5000}}) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int n = Mp3Cut.cut(new ByteArrayInputStream(mp3), out, r[0], r[1]);
            java.util.List<Integer> got = numbers(out.toByteArray());
            int from = (int) Math.ceil(r[0] / one - 1e-6), to = Math.min(total, (int) Math.ceil(r[1] / one - 1e-6));
            ok(n == got.size() && n == to - from, "cuadros de " + r[0] + " a " + r[1] + ": " + n + " y debían ser " + (to - from));
            for (int i = 0; i < n; i++) ok(got.get(i) == from + i, "cuadro fuera de lugar en " + r[0]);
        }
        // Beyond the end there is nothing; something that isn't an MP3 gives nothing.
        ok(Mp3Cut.cut(new ByteArrayInputStream(mp3), new ByteArrayOutputStream(), 700, 900) == 0, "después del final");
        byte[] other = new byte[400000];
        new java.util.Random(5).nextBytes(other);
        System.arraycopy("....ftypM4A ".getBytes(), 0, other, 0, 12);
        ok(Mp3Cut.duration(new ByteArrayInputStream(other)) < 1, "un archivo que no es MP3");
        ok(Mp3Cut.duration(new ByteArrayInputStream(new byte[0])) == 0, "vacío");
        // The download was cut in the middle of a frame.
        ok(Mp3Cut.cut(new ByteArrayInputStream(java.util.Arrays.copyOf(mp3, mp3.length - 60)), new ByteArrayOutputStream(), 600, 5000) > 0, "archivo cortado");
        System.out.println("Mp3CutChecks: bien");
    }
}
