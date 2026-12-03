package com.clipstudio.local;

import java.io.BufferedReader;
import java.io.FileReader;

/** Loads the faster ARMv8.2 build of a native library when the processor supports it, else the baseline one. */
final class NativeLibs {
    private static Boolean fast;

    static synchronized boolean armFast() {
        if (fast != null) return fast;
        boolean ok = false;
        if ("arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS.length > 0 ? android.os.Build.SUPPORTED_ABIS[0] : "")) {
            try (BufferedReader r = new BufferedReader(new FileReader("/proc/cpuinfo"))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (!line.startsWith("Features")) continue;
                    String f = " " + line + " ";
                    ok = f.contains(" asimddp ") && f.contains(" fphp ") && f.contains(" asimdhp ");
                    break;
                }
            } catch (Exception ignored) { }
        }
        fast = ok;
        return ok;
    }

    static void load(String name) {
        if (armFast()) {
            try { System.loadLibrary(name + "_fast"); return; } catch (UnsatisfiedLinkError ignored) { }
        }
        System.loadLibrary(name);
    }
}
