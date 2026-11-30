package com.clipstudio.local;

import android.graphics.Bitmap;
import android.widget.ImageView;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Loads thumbnails off the main thread and fades them in. */
final class Thumbs {
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    static void into(ImageView view, Callable<Bitmap> maker) {
        view.setTag(maker);
        POOL.execute(() -> {
            Bitmap made = null;
            try { made = maker.call(); } catch (Exception ignored) { }
            final Bitmap bitmap = made;
            view.post(() -> {
                if (view.getTag() != maker || bitmap == null) return;
                view.setImageBitmap(bitmap);
                if (StudioUi.motion()) { view.setAlpha(0f); view.animate().alpha(1f).setDuration(200).start(); }
            });
        });
    }
}
