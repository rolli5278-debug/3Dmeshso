package uz.model3d.market.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Rasmlarni fon oqimida kichraytirib yuklaydi va xotirada keshlaydi. */
public final class ImageLoader {
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(
            (int) (Runtime.getRuntime().maxMemory() / 8)) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };
    private static final ExecutorService pool = Executors.newFixedThreadPool(3);
    private static final Handler main = new Handler(Looper.getMainLooper());

    private ImageLoader() {}

    public static void load(final ImageView iv, final String path, final int reqWidthPx) {
        iv.setTag(path);
        if (path == null) { iv.setImageDrawable(null); return; }
        final String key = path + "@" + reqWidthPx;
        Bitmap b = cache.get(key);
        if (b != null) { iv.setImageBitmap(b); return; }
        iv.setImageDrawable(null);
        pool.execute(new Runnable() {
            @Override public void run() {
                final Bitmap bmp = decode(path, reqWidthPx);
                if (bmp != null) cache.put(key, bmp);
                main.post(new Runnable() {
                    @Override public void run() {
                        if (path.equals(iv.getTag()) && bmp != null) iv.setImageBitmap(bmp);
                    }
                });
            }
        });
    }

    public static Bitmap decode(String path, int reqWidth) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= reqWidth && reqWidth > 0) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, o2);
        } catch (Throwable t) {
            return null;
        }
    }

    public static void evict(String path) {
        cache.evictAll();
    }
}
