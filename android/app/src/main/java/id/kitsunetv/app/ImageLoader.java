package id.kitsunetv.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

public class ImageLoader {
    // Batasi 2 thread background dengan THREAD_PRIORITY_BACKGROUND agar tidak merebut CPU dari UI thread dan ExoPlayer
    private static final ExecutorService executor = Executors.newFixedThreadPool(2, new ThreadFactory() {
        private final AtomicInteger count = new AtomicInteger(1);
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(() -> {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                r.run();
            }, "KitsuneTVImageLoader-" + count.getAndIncrement());
            return t;
        }
    });
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> memoryCache;

    static {
        // Alokasikan maksimal 1/12 dari memori heap (sangat ramah STB/TV RAM 1GB-2GB)
        final int maxMemory = (int) (Runtime.getRuntime().maxMemory() / 1024);
        final int cacheSize = Math.max(4096, maxMemory / 12);
        memoryCache = new LruCache<String, Bitmap>(cacheSize) {
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                return bitmap.getByteCount() / 1024;
            }
        };
    }

    public static void trimMemory() {
        if (memoryCache != null) {
            memoryCache.evictAll();
        }
    }

    public static void load(final String urlString, final ImageView imageView) {
        load(urlString, imageView, 0, 0);
    }

    /** reqW/reqH = 0: ukuran kartu poster bawaan. Gambar besar (hero) memakai kunci cache tersendiri. */
    public static void load(final String urlString, final ImageView imageView, final int wantW, final int wantH) {
        if (urlString == null || urlString.isEmpty()) {
            imageView.setImageDrawable(null);
            return;
        }

        final String cacheKey = wantW > 0 ? urlString + "@" + wantW : urlString;
        Bitmap cached = memoryCache.get(cacheKey);
        if (cached != null) {
            imageView.setTag(urlString);
            imageView.setAlpha(1.0f);
            imageView.setImageBitmap(cached);
            return;
        }

        imageView.setTag(urlString);
        imageView.setAlpha(1.0f);
        imageView.setImageDrawable(new android.graphics.drawable.ColorDrawable(0xFF18181B));
        final boolean isTv = TvFocusHelper.isTv(imageView.getContext());
        executor.execute(() -> {
            try {
                if (!urlString.equals(imageView.getTag())) {
                    return;
                }
                byte[] data = fetchBytes(imageView.getContext(), urlString);

                if (!urlString.equals(imageView.getTag())) {
                    return;
                }

                if (data != null && data.length > 0) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, opts);

                    // Target ukuran: TV = lebar piksel ImageView sebenarnya (kartu ±240 px di MiTV),
                    // Mobile 300x420 seperti sebelumnya.
                    int viewW = imageView.getWidth();
                    int reqW = wantW > 0 ? wantW : (isTv ? (viewW > 0 ? viewW : 260) : 300);
                    int reqH = wantH > 0 ? wantH : (isTv ? reqW * 3 / 2 : 420);
                    opts.inSampleSize = calculateInSampleSize(opts, reqW, reqH);
                    opts.inJustDecodeBounds = false;
                    // TV: ARGB_8888 agar gradasi & warna kulit tidak berpita (RGB_565 terlihat "tidak HD"
                    // di layar besar). Mobile tetap RGB_565 (hemat RAM).
                    opts.inPreferredConfig = isTv ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;

                    Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                    if (bitmap != null && isTv && wantW <= 0 && bitmap.getWidth() > reqW * 5 / 4) {
                        // Perkecil halus ke ukuran tampil (inSampleSize hanya kelipatan 2).
                        int h = Math.max(1, Math.round(bitmap.getHeight() * (reqW / (float) bitmap.getWidth())));
                        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, reqW, h, true);
                        if (scaled != bitmap) bitmap.recycle();
                        bitmap = scaled;
                    }
                    if (bitmap != null) {
                        final Bitmap shown = bitmap;
                        // Gambar latar 1920x1080 (±8 MB) bisa mengusir semua poster; cukup dari disk.
                        if (shown.getByteCount() / 1024 <= memoryCache.maxSize() / 4) memoryCache.put(cacheKey, shown);
                        mainHandler.post(() -> {
                            if (urlString.equals(imageView.getTag())) {
                                if (imageView instanceof BackdropView) {
                                    imageView.setImageBitmap(shown); // menyilang sendiri
                                } else if (isTv) {
                                    // Di Android TV: direct bitmap assignment (zero property animation overhead di UI thread)
                                    imageView.setAlpha(1.0f);
                                    imageView.setImageBitmap(shown);
                                } else {
                                    imageView.animate().cancel();
                                    imageView.setAlpha(0f);
                                    imageView.setImageBitmap(shown);
                                    imageView.animate().alpha(1.0f).setDuration(160).start();
                                }
                            }
                        });
                        return;
                    }
                }
            } catch (Exception ignored) {}
            if (imageView instanceof BackdropView) mainHandler.post(() -> {
                if (urlString.equals(imageView.getTag())) ((BackdropView) imageView).onLoadFailed();
            });
        });
    }

    // ---------------------------------------------------------------------
    // Cache poster di penyimpanan (cacheDir/posters). Sebelumnya hanya LRU RAM,
    // jadi poster yang tergusur diunduh ulang dari internet setiap kali kartu
    // muncul lagi (scroll balik / ganti tab / buka ulang app) -> kartu kosong.
    // ---------------------------------------------------------------------
    private static final long DISK_CACHE_MAX_BYTES = 40L * 1024 * 1024;
    private static final long DISK_CACHE_TRIM_TO_BYTES = 30L * 1024 * 1024;
    private static final AtomicInteger diskWrites = new AtomicInteger(0);
    private static volatile File diskDir;

    private static File diskDir(android.content.Context ctx) {
        File d = diskDir;
        if (d == null && ctx != null) {
            d = new File(ctx.getApplicationContext().getCacheDir(), "posters");
            if (!d.exists()) d.mkdirs();
            diskDir = d;
        }
        return d;
    }

    private static File diskFile(android.content.Context ctx, String url) {
        File dir = diskDir(ctx);
        if (dir == null) return null;
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
            byte[] h = md.digest(url.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(h.length * 2);
            for (byte b : h) sb.append(String.format(java.util.Locale.US, "%02x", b));
            return new File(dir, sb.toString());
        } catch (Exception e) {
            return null;
        }
    }

    /** Ambil byte poster: disk dulu, lalu jaringan (dan simpan ke disk). Dipanggil di thread latar. */
    private static byte[] fetchBytes(android.content.Context ctx, String urlString) throws java.io.IOException {
        File f = diskFile(ctx, urlString);
        if (f != null && f.isFile() && f.length() > 0) {
            try (InputStream in = new java.io.FileInputStream(f)) {
                byte[] cached = readFully(in);
                if (cached != null && cached.length > 0) {
                    f.setLastModified(System.currentTimeMillis()); // LRU sederhana
                    return cached;
                }
            }
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(urlString).openConnection();
        conn.setConnectTimeout(7000);
        conn.setReadTimeout(7000);
        conn.setRequestProperty("User-Agent", "Mozilla/5.0");
        byte[] data;
        try {
            conn.connect();
            if (conn.getResponseCode() != 200) {
                // Cover "large" AniList tidak ada untuk sebagian judul baru (404): pakai "medium".
                return urlString.contains("/cover/large/")
                        ? fetchBytes(ctx, urlString.replace("/cover/large/", "/cover/medium/")) : null;
            }
            try (InputStream input = conn.getInputStream()) {
                data = readFully(input);
            }
        } finally {
            conn.disconnect();
        }
        if (data != null && data.length > 0 && f != null) {
            File tmp = new File(f.getPath() + ".tmp");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                out.write(data);
            }
            if (!tmp.renameTo(f)) tmp.delete();
            if (diskWrites.incrementAndGet() % 40 == 0) trimDiskCache();
        }
        return data;
    }

    private static void trimDiskCache() {
        File dir = diskDir;
        if (dir == null) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= DISK_CACHE_MAX_BYTES) return;
        java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : files) {
            if (total <= DISK_CACHE_TRIM_TO_BYTES) break;
            long len = f.length();
            if (f.delete()) total -= len;
        }
    }

    /** Hangatkan cache disk untuk poster yang AKAN tampil (mis. halaman berikutnya). Tanpa decode. */
    public static void prefetch(final android.content.Context ctx, final String urlString) {
        if (ctx == null || urlString == null || urlString.isEmpty()) return;
        if (memoryCache.get(urlString) != null) return;
        final android.content.Context app = ctx.getApplicationContext();
        executor.execute(() -> {
            try {
                File f = diskFile(app, urlString);
                if (f != null && f.isFile() && f.length() > 0) return;
                fetchBytes(app, urlString);
            } catch (Exception ignored) {}
        });
    }

    private static int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        final int height = options.outHeight;
        final int width = options.outWidth;
        int inSampleSize = 1;

        if (height > reqHeight || width > reqWidth) {
            final int halfHeight = height / 2;
            final int halfWidth = width / 2;

            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return Math.max(1, inSampleSize);
    }

    private static byte[] readFully(InputStream is) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            return baos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }
}
