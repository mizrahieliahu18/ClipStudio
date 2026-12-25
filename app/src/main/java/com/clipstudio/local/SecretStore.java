package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * A secret (the personal Gemini key) kept encrypted with a key that lives in the phone's Android Keystore: the file
 * alone is useless on any other device, and the secret never leaves this phone (no sync, no backups).
 */
final class SecretStore {
    private static final String ALIAS = "derashtudio_secret";

    /** @param make to write; to read it is never made again: a new one would leave everything that was saved unreadable. */
    private static SecretKey keyFor(boolean make) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        if (!make) throw new java.security.UnrecoverableKeyException("el teléfono no encontró su llave");
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return g.generateKey();
    }

    static void put(SharedPreferences p, String name, String value) {
        MEMORY.remove(name);
        if (value == null || value.isEmpty()) { p.edit().remove(name).remove(name + "Enc").apply(); return; }
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, keyFor(true));
            byte[] iv = c.getIV(), ct = c.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            p.edit().putString(name + "Enc", Base64.encodeToString(all, Base64.NO_WRAP)).remove(name).apply();
        } catch (Exception e) {
            // Keystore not working: never written in plain text. It works while the app is open; after closing it
            // the key has to be pasted again.
            MEMORY.put(name, value);
            p.edit().remove(name).remove(name + "Enc").apply();
        }
    }

    /** Said once each time the app is opened. */
    private static final java.util.Set<String> NOTED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.Map<String, String> MEMORY = new java.util.concurrent.ConcurrentHashMap<>();
    /** Empty when there is none, and also when the phone could not read it ({@link #locked}). */
    static String get(SharedPreferences p, String name) { String v = read(p, name); if (v == null) v = read(p, name); return v == null ? "" : v; }
    /** There is one saved, but the phone can't read it now: not the same as having none, and it may be read later. */
    static boolean locked(SharedPreferences p, String name) { return MEMORY.get(name) == null && p.contains(name + "Enc") && read(p, name) == null; }
    private static String read(SharedPreferences p, String name) {
        String held = MEMORY.get(name);
        if (held != null) return held;
        String enc = p.getString(name + "Enc", null);
        if (enc != null) {
            try {
                byte[] all = Base64.decode(enc, Base64.NO_WRAP);
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.DECRYPT_MODE, keyFor(false), new GCMParameterSpec(128, all, 0, 12));
                return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
            } catch (Exception e) { if (NOTED.add(name)) Diag.note("El teléfono no pudo leer una clave guardada (" + name + "): " + e.getClass().getSimpleName()); return null; }
        }
        // Saved before encryption existed: encrypted now, the plain copy goes.
        String plain = p.getString(name, "");
        if (!plain.isEmpty()) put(p, name, plain);
        return plain;
    }
}
