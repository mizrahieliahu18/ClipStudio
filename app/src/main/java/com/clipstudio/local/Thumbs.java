package com.clipstudio.local;

import android.graphics.Bitmap;
import android.util.LruCache;
import android.widget.ImageView;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Loads thumbnails off the main thread and fades them in (a picture already seen shows at once, without the fade). */
final class Thumbs {
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final LruCache<String, Bitmap> SEEN = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    static void into(ImageView view, Callable<Bitmap> maker) { into(view, null, maker); }
    /** @param key the same picture shown again (back from a clip) appears instantly from memory. */
    static void into(ImageView view, String key, Callable<Bitmap> maker) {
        view.setTag(maker);
        Bitmap known = key == null ? null : SEEN.get(key);
        if (known != null && !known.isRecycled()) view.setImageBitmap(known);
        POOL.execute(() -> {
            Bitmap made = null;
            try { made = maker.call(); } catch (Exception ignored) { }
            final Bitmap bitmap = made;
            if (bitmap != null && key != null) SEEN.put(key, bitmap);
            view.post(() -> {
                if (view.getTag() != maker || bitmap == null) return;
                if (bitmap == known) return;
                view.setImageBitmap(bitmap);
                if (known == null && StudioUi.motion()) { view.setAlpha(0f); view.animate().alpha(1f).setDuration(200).start(); }
            });
        });
    }
    static void forget(String key) { if (key != null) SEEN.remove(key); }
}
