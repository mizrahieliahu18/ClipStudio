package com.clipstudio.local;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/** "Abrir en Google Docs": uploads the Word to the user's Drive as a Google Doc and opens it. */
final class GoogleDocs {
    static final int REQUEST = 4411;
    static final String SCOPE = "https://www.googleapis.com/auth/drive.file";
    private static byte[] pendingDocx;
    private static String pendingTitle;

    interface Done { void done(String error); }
    private static Done pendingDone;

    static void open(Activity a, String title, byte[] docx, Done done) {
        pendingDocx = docx; pendingTitle = title; pendingDone = done;
        com.google.android.gms.auth.api.identity.AuthorizationRequest request =
                com.google.android.gms.auth.api.identity.AuthorizationRequest.builder()
                        .setRequestedScopes(Collections.singletonList(new com.google.android.gms.common.api.Scope(SCOPE))).build();
        com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(a).authorize(request)
                .addOnSuccessListener(r -> {
                    if (r.hasResolution()) {
                        try { a.startIntentSenderForResult(r.getPendingIntent().getIntentSender(), REQUEST, null, 0, 0, 0); }
                        catch (Exception e) { finish(a, "No se pudo abrir la cuenta de Google."); }
                        return;
                    }
                    upload(a, r.getAccessToken());
                })
                .addOnFailureListener(e -> finish(a, DriveSync.explain(e)));
    }

    static void onResult(Activity a, int result, Intent data) {
        if (result != Activity.RESULT_OK) { finish(a, "No se dio el permiso de Google."); return; }
        try {
            upload(a, com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(a)
                    .getAuthorizationResultFromIntent(data).getAccessToken());
        } catch (Exception e) { finish(a, DriveSync.explain(e)); }
    }

    private static void upload(Activity a, String token) {
        final byte[] docx = pendingDocx; final String title = pendingTitle;
        if (docx == null) { finish(a, "Vuelve a tocar «Abrir en Google Docs»."); return; }
        new Thread(() -> {
            try {
                String boundary = "derash" + System.nanoTime();
                JSONObject meta = new JSONObject();
                meta.put("name", title == null || title.trim().isEmpty() ? "Clase" : title.trim());
                meta.put("mimeType", "application/vnd.google-apps.document");
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                body.write(("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" + meta + "\r\n--" + boundary
                        + "\r\nContent-Type: application/vnd.openxmlformats-officedocument.wordprocessingml.document\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                body.write(docx);
                body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
                HttpURLConnection h = (HttpURLConnection) new URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,webViewLink").openConnection();
                h.setRequestMethod("POST"); h.setDoOutput(true);
                h.setConnectTimeout(20000); h.setReadTimeout(120000);
                h.setRequestProperty("Authorization", "Bearer " + token);
                h.setRequestProperty("Content-Type", "multipart/related; boundary=" + boundary);
                h.setFixedLengthStreamingMode(body.size());
                try (OutputStream o = h.getOutputStream()) { body.writeTo(o); }
                int code = h.getResponseCode();
                ByteArrayOutputStream got = new ByteArrayOutputStream();
                try (InputStream in = code < 400 ? h.getInputStream() : h.getErrorStream()) {
                    byte[] buf = new byte[8192]; int n; while (in != null && (n = in.read(buf)) > 0) got.write(buf, 0, n);
                }
                String text = got.toString("UTF-8");
                if (code >= 400) {
                    String why = code == 403 ? "Google no dio permiso para Drive. En Google Cloud › Acceso a datos agrega el permiso «drive.file»."
                            : "Google respondió " + code + ".";
                    a.runOnUiThread(() -> finish(a, why));
                    return;
                }
                JSONObject r = new JSONObject(text);
                String link = r.optString("webViewLink", "https://docs.google.com/document/d/" + r.optString("id") + "/edit");
                a.runOnUiThread(() -> {
                    pendingDocx = null;
                    try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link))); } catch (Exception ignored) { }
                    finish(a, null);
                });
            } catch (Exception e) {
                a.runOnUiThread(() -> finish(a, "Sin conexión con Google Drive. Inténtalo de nuevo."));
            }
        }, "docs-upload").start();
    }

    private static void finish(Activity a, String error) {
        Done d = pendingDone; pendingDone = null;
        if (d != null) d.done(error);
    }
}
