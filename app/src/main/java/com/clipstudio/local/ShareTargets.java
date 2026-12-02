package com.clipstudio.local;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** One tap to WhatsApp, Instagram, TikTok or YouTube Shorts; only the apps that are installed. */
final class ShareTargets {
    private static final String[][] APPS = {
            {"WhatsApp", "com.whatsapp"}, {"WhatsApp Business", "com.whatsapp.w4b"},
            {"Instagram", "com.instagram.android"}, {"TikTok", "com.zhiliaoapp.musically"},
            {"TikTok", "com.ss.android.ugc.trill"}, {"YouTube Shorts", "com.google.android.youtube"}};

    static void video(Activity a, Uri uri) {
        LinearLayout grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        PackageManager pm = a.getPackageManager();
        Sheet sheet = new Sheet(a);
        LinearLayout row = null; int inRow = 0;
        for (String[] app : APPS) {
            Drawable icon;
            try { icon = pm.getApplicationIcon(app[1]); } catch (PackageManager.NameNotFoundException e) { continue; }
            if (row == null || inRow == 4) {
                row = new LinearLayout(a); grid.addView(row, new LinearLayout.LayoutParams(-1, -2)); inRow = 0;
            }
            row.addView(tile(a, app[0], icon, () -> { sheet.dismiss(); send(a, uri, app[1]); }), new LinearLayout.LayoutParams(0, -2, 1));
            inRow++;
        }
        if (row == null || inRow == 4) { row = new LinearLayout(a); grid.addView(row, new LinearLayout.LayoutParams(-1, -2)); inRow = 0; }
        Drawable more = a.getDrawable(R.drawable.ic_share);
        row.addView(tile(a, "Más…", more, () -> { sheet.dismiss(); send(a, uri, null); }), new LinearLayout.LayoutParams(0, -2, 1));
        inRow++;
        while (inRow++ < 4) row.addView(new android.view.View(a), new LinearLayout.LayoutParams(0, 1, 1));
        sheet.setTitle("Compartir clip").setView(grid).setNegativeButton("Cerrar", null).show();
    }

    private static LinearLayout tile(Activity a, String name, Drawable icon, Runnable go) {
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL); t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(0, StudioUi.dp(a, 10), 0, StudioUi.dp(a, 10));
        ImageView i = new ImageView(a); i.setImageDrawable(icon);
        if (name.equals("Más…")) { i.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.TEXT)); i.setPadding(StudioUi.dp(a, 12), StudioUi.dp(a, 12), StudioUi.dp(a, 12), StudioUi.dp(a, 12)); i.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 26)); }
        t.addView(i, new LinearLayout.LayoutParams(StudioUi.dp(a, 52), StudioUi.dp(a, 52)));
        TextView l = new TextView(a); l.setText(name); l.setTextSize(12); l.setTextColor(StudioUi.TEXT); l.setGravity(Gravity.CENTER);
        l.setMaxLines(2); l.setPadding(StudioUi.dp(a, 2), StudioUi.dp(a, 6), StudioUi.dp(a, 2), 0);
        t.addView(l, new LinearLayout.LayoutParams(-1, -2));
        t.setClickable(true); t.setOnClickListener(v -> go.run()); StudioUi.pressable(t);
        return t;
    }

    private static void send(Activity a, Uri uri, String pkg) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("Video", uri));
        if (pkg == null) { a.startActivity(Intent.createChooser(i, "Compartir clip")); return; }
        i.setPackage(pkg);
        try { a.startActivity(i); }
        catch (Exception e) { i.setPackage(null); a.startActivity(Intent.createChooser(i, "Compartir clip")); }
    }
}
