package id.kitsunetv.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.animation.DecelerateInterpolator;
import androidx.appcompat.widget.AppCompatImageView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Latar selebar layar untuk Detail dan Beranda TV, dan pita gambar di HP (asStrip). Gambar memudar ke versi buramnya sendiri, bukan ke warna polos,
 * sehingga tidak ada batas kotak antara gambar dan latar hitam/putih.
 *
 * Banner AniList sangat lebar (1900x400): ditampilkan selebar layar, tinggi minimal separuh layar.
 * Gambar HD 16:9 memenuhi 80% tinggi layar.
 * Poster tegak (cadangan) ditampilkan utuh di kanan, setinggi layar.
 */
public class BackdropView extends AppCompatImageView {
    private static final int BLUR_W = 48, BLUR_H = 27;
    /** Alpha pudar yang melengkung halus; gradien lurus dua titik meninggalkan garis yang terlihat. */
    private static final int[] FADE = {0xFF000000, 0xE6000000, 0x80000000, 0x1A000000, 0x00000000};

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService COMPOSER = Executors.newSingleThreadExecutor();
    /** Alamat gambar HD per slug selama aplikasi hidup; "" berarti tidak punya. */
    private static final Map<String, String> HD_URLS = new ConcurrentHashMap<>();

    private final Paint newPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect full = new Rect();
    private Bitmap image, shown, old;
    private ValueAnimator fadeIn;
    private volatile int generation;
    private volatile boolean strip, floorAlways;
    private boolean stale;
    private volatile int textRight;
    private volatile float floorStart = 0.5f, floorEnd = 0.74f;

    public BackdropView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /** Mode pita (HP): gambar memenuhi view tanpa pudar; gradasi milik layout di atasnya. */
    void asStrip() {
        strip = true;
    }

    /** Untuk layar dengan menu atas dan baris kartu: redam tepi atas, dan bagian bawah dari start ke end (bagian tinggi view). */
    void setFloor(float start, float end) {
        floorStart = start;
        floorEnd = end;
        floorAlways = true;
        compose(false);
    }

    /**
     * Tepi kanan teks di atas gambar (piksel). Mode terang: selubung hanya selebar teks, supaya gambar di kanannya
     * tidak tampak berkabut. Saat judul berganti nilainya baru dipakai bersama gambar barunya.
     */
    void setTextRight(int right) {
        if (Math.abs(right - textRight) < getWidth() * 0.02f) return;
        textRight = right;
        if (Palette.light && !stale) compose(true);
    }

    /** Judul berganti: gambar yang tampil milik judul lama dan dilepas bila gambar barunya gagal dimuat. */
    void markStale() {
        stale = true;
    }

    void onLoadFailed() {
        if (stale) setImageBitmap(null);
    }

    /** Cari gambar latar HD 16:9 lewat backend; done dipanggil di UI thread hanya bila judul ini punya. */
    static void findHd(String slug, String title, java.util.function.Consumer<String> done) {
        findHd(slug, title, done, 0);
    }

    /** Saat aplikasi baru dibuka backend masih sibuk dan AniList bisa menolak: coba lagi setelah 4 dan 12 detik. */
    private static void findHd(String slug, String title, java.util.function.Consumer<String> done, int attempt) {
        if (slug == null || slug.isEmpty()) return;
        String known = HD_URLS.get(slug);
        if (known != null) {
            if (!known.isEmpty()) done.accept(known);
            return;
        }
        new Thread(() -> {
            String url = fetchHdUrl(slug, title);
            if (url != null) HD_URLS.put(slug, url);
            if (url == null && attempt < 2) {
                MAIN.postDelayed(() -> findHd(slug, title, done, attempt + 1), attempt == 0 ? 4000 : 12000);
            } else if (url != null && !url.isEmpty()) {
                MAIN.post(() -> done.accept(url));
            }
        }).start();
    }

    /** "" berarti judul ini tidak punya gambar HD; null berarti belum terjawab. */
    private static String fetchHdUrl(String slug, String title) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/anime/"
                    + URLEncoder.encode(slug, "UTF-8") + "/backdrop?title="
                    + URLEncoder.encode(title != null ? title : "", "UTF-8")).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(30000);
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[4096];
                for (int n; (n = in.read(buf)) > 0; ) body.write(buf, 0, n);
            }
            conn.disconnect();
            JSONObject data = new JSONObject(body.toString("UTF-8")).optJSONObject("data");
            return data == null ? null : data.optString("backdrop", "");
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void setImageBitmap(Bitmap bm) {
        stale = false;
        image = bm;
        compose(true);
    }

    /** Gambar baru menyilang 200 ms di atas yang lama supaya tidak melompat. */
    private void show(Bitmap next, boolean animate) {
        if (fadeIn != null) fadeIn.cancel();
        old = animate && next != null ? shown : null;
        shown = next;
        newPaint.setAlpha(255);
        if (animate && next != null) {
            newPaint.setAlpha(0);
            fadeIn = ValueAnimator.ofInt(0, 255).setDuration(200);
            fadeIn.setInterpolator(new DecelerateInterpolator());
            fadeIn.addUpdateListener(a -> {
                int alpha = (int) a.getAnimatedValue();
                newPaint.setAlpha(alpha);
                if (alpha == 255) old = null;
                invalidate();
            });
            fadeIn.start();
        }
        invalidate();
    }

    /** ImageLoader memasang kotak abu-abu selama memuat; di sini gambar lama (atau latar tema) dibiarkan. */
    @Override
    public void setImageDrawable(Drawable d) {
        if (d == null) setImageBitmap(null);
        else if (!(d instanceof ColorDrawable)) super.setImageDrawable(d);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        compose(shown == null);
    }

    /**
     * Semua lapisan (buram, gambar, gradasi) digabung sekali menjadi satu bitmap seukuran view, di thread latar.
     * Menggambar tiap lapisan di setiap frame membuat perpindahan fokus tersendat di TV.
     */
    private void compose(boolean animate) {
        int w = getWidth(), h = getHeight(), turn = ++generation;
        Bitmap src = image;
        if (src == null) {
            show(null, false);
            return;
        }
        if (w <= 0 || h <= 0) return;
        COMPOSER.execute(() -> {
            if (turn != generation) return;
            Bitmap out = render(src, w, h);
            MAIN.post(() -> {
                if (turn == generation) show(out, animate);
            });
        });
    }

    private Bitmap render(Bitmap image, int w, int h) {
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        RectF art = new RectF();
        Rect full = new Rect(0, 0, w, h);
        float iw = image.getWidth(), ih = image.getHeight();
        boolean portrait = iw < ih;
        LinearGradient fade = null, side = null;
        float scale;
        if (strip) {
            art.set(0, 0, w, h);
            scale = Math.max(w / iw, h / ih);
        } else if (portrait) {
            scale = h / ih;
            art.set(w - iw * scale, 0, w, h);
            fade = new LinearGradient(art.left + art.width() * 0.7f, 0, art.left, 0, FADE, null, Shader.TileMode.CLAMP);
        } else {
            // Beranda terang: gambar mulai di kanan judul, supaya tokohnya tidak tertutup selubung putih.
            // Bagian bawahnya sudah ditutup selubung sendiri; pudar kedua yang panjang membuat gambar pucat.
            boolean beside = Palette.light && floorAlways;
            art.set(beside ? w * 0.23f : 0, 0, w, 0);
            art.bottom = Math.max(h * 0.5f, Math.min(h * 0.8f, art.width() * ih / iw));
            scale = Math.max(art.width() / iw, art.height() / ih);
            if (beside) side = new LinearGradient(art.left + w * 0.24f, 0, art.left, 0, FADE, null, Shader.TileMode.CLAMP);
            fade = new LinearGradient(0, art.height() * (beside ? 0.65f : 0.35f), 0, art.height(), FADE, null, Shader.TileMode.CLAMP);
        }
        // Bagian yang tidak muat dipotong rata kiri-kanan; ke bawah lebih banyak agar wajah tetap terlihat.
        float dx = art.left + (art.width() - iw * scale) / 2f, dy = (art.height() - ih * scale) * 0.2f;
        Bitmap haze = null;
        if (!strip) {
            Rect src = new Rect(Math.round((art.left - dx) / scale), Math.round(-dy / scale),
                    Math.round((art.right - dx) / scale), Math.round((art.bottom - dy) / scale));
            haze = blur(image, src);
            canvas.drawBitmap(haze, null, full, paint);
        }
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(dx, dy);
        BitmapShader pixels = new BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        pixels.setLocalMatrix(m);
        paint.setShader(strip ? pixels : new ComposeShader(pixels, side == null ? fade : new ComposeShader(fade, side, PorterDuff.Mode.DST_IN), PorterDuff.Mode.DST_IN));
        canvas.drawRect(art, paint);

        if (!strip) {
            int root = Palette.bgRoot;
            boolean light = Palette.light;
            // Selubung kiri: penuh di belakang judul dan sinopsis, lalu menipis perlahan sampai tepi kanan.
            if (light) {
                // Mode terang: kabut berwarna dari gambar itu sendiri. Selubung polos membuat gambar tampak pucat memutih.
                // Gambar gelap di ujung sinopsis butuh kabut lebih panjang supaya teks gelapnya terbaca.
                float dark = 1 - brightness(image, w * 0.36f, h * 0.34f, w * 0.56f, h * 0.45f, scale, dx, dy);
                float from = w * (0.12f + 0.16f * dark), until = w * (0.76f + 0.24f * dark);
                int text = textRight;
                if (floorAlways && text > 0) {
                    from = text * 0.72f;
                    until = text + w * (0.2f + 0.08f * dark);
                }
                BitmapShader tint = new BitmapShader(haze, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                Matrix grow = new Matrix();
                grow.setScale(w / (float) BLUR_W, h / (float) BLUR_H);
                tint.setLocalMatrix(grow);
                paint.setShader(new ComposeShader(tint, ease(from, 0, until, 0, root, 0xF2, 0), PorterDuff.Mode.DST_IN));
            } else {
                paint.setShader(ease(w * 0.3f, 0, w * 0.95f, 0, root, 0xC4, 0));
            }
            canvas.drawRect(full, paint);
            // Poster setinggi layar melewati baris episode; bagian bawahnya diredam agar teks di sana terbaca.
            if (portrait || floorAlways) {
                // Mode terang: gambar gelap ke latar terang lebih mencolok, jadi jarak pudarnya lebih panjang
                // dan selesai lebih tinggi supaya hitungan judul di kanan tetap terbaca.
                float rise = light && floorAlways ? 0.08f : 0f, run = light && floorAlways ? 0.04f : 0f;
                paint.setShader(ease(0, h * (floorStart - rise - run), 0, h * (floorEnd - rise), root, 0, light ? 0xF4 : 0xE0));
                canvas.drawRect(full, paint);
            }
            if (floorAlways) {
                // Teks abu-abu di menu atas butuh selubung lebih tebal di mode terang.
                paint.setShader(ease(0, h * (light ? 0.065f : 0.03f), 0, h * (light ? 0.17f : 0.2f), root, light ? 0xEC : 0xB8, 0));
                canvas.drawRect(full, paint);
            }
        }
        out.setHasAlpha(false); // GPU tidak perlu mencampur dengan latar di belakangnya
        out.prepareToDraw();
        return out;
    }

    /** Gradien alpha dengan awal dan akhir melandai; gradien lurus meninggalkan pita yang terlihat di kedua ujungnya. */
    private static LinearGradient ease(float x0, float y0, float x1, float y1, int color, int from, int to) {
        int[] colors = new int[13];
        for (int i = 0; i < colors.length; i++) {
            float t = i / (colors.length - 1f);
            colors[i] = Palette.alpha(color, Math.round(from + (to - from) * t * t * (3 - 2 * t)));
        }
        return new LinearGradient(x0, y0, x1, y1, colors, null, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (shown == null) return;
        full.set(0, 0, getWidth(), getHeight());
        if (old != null) canvas.drawBitmap(old, null, full, null);
        canvas.drawBitmap(shown, null, full, newPaint);
    }

    /** Satu bitmap saja: meredupkan view tidak perlu lapisan tambahan. */
    @Override
    public boolean hasOverlappingRendering() {
        return old != null;
    }

    /** Versi kecil yang diburamkan; terangnya dibatasi per tema supaya teks di atasnya selalu terbaca. */
    private static Bitmap blur(Bitmap source, Rect src) {
        Bitmap out = Bitmap.createBitmap(BLUR_W, BLUR_H, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawBitmap(source, src, new Rect(0, 0, BLUR_W, BLUR_H), new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] a = new int[BLUR_W * BLUR_H], b = new int[a.length];
        out.getPixels(a, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);
        for (int pass = 0; pass < 3; pass++) {
            boxBlur(a, b, BLUR_W, BLUR_H, 1, BLUR_W);
            boxBlur(b, a, BLUR_H, BLUR_W, BLUR_W, 1);
        }
        float[] root = new float[3], hsv = new float[3];
        Color.colorToHSV(Palette.bgRoot, root);
        for (int i = 0; i < a.length; i++) {
            Color.colorToHSV(a[i], hsv);
            if (Palette.light) {
                // Berwarna di belakang judul, lalu memucat ke latar tema di baris episode.
                float t = Math.max(0, Math.min(1, (i / BLUR_W / (BLUR_H - 1f) - 0.35f) / 0.4f)), top = 1 - t * t * (3 - 2 * t);
                hsv[1] *= Math.min(1f, hsv[2] * 1.6f) * (0.22f + 0.2f * top); // rona piksel gelap cuma derau
                hsv[2] = 0.90f - 0.01f * top + 0.07f * hsv[2];
            } else {
                hsv[1] *= 0.8f;
                hsv[2] = root[2] + 0.13f * hsv[2];
            }
            a[i] = Color.HSVToColor(hsv);
            if (Palette.light) a[i] = androidx.core.graphics.ColorUtils.blendARGB(a[i], Palette.bgRoot, 0.25f);
        }
        out.setPixels(a, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);
        return out;
    }

    /** Rata-rata terang (0 sampai 1) bagian gambar yang tampil di area view ini. */
    private static float brightness(Bitmap image, float l, float t, float r, float b, float scale, float dx, float dy) {
        float sum = 0;
        for (int i = 0; i < 64; i++) {
            int x = Math.round((l + (r - l) * (i % 8) / 7f - dx) / scale), y = Math.round((t + (b - t) * (i / 8) / 7f - dy) / scale);
            int c = image.getPixel(Math.max(0, Math.min(image.getWidth() - 1, x)), Math.max(0, Math.min(image.getHeight() - 1, y)));
            sum += (0.3f * Color.red(c) + 0.59f * Color.green(c) + 0.11f * Color.blue(c)) / 255f;
        }
        return sum / 64f;
    }

    /** Rata-rata bergeser radius 4 sepanjang satu sumbu (step), untuk setiap baris (stride). */
    private static void boxBlur(int[] in, int[] out, int len, int lines, int step, int stride) {
        final int r = 4, n = 2 * r + 1;
        for (int line = 0; line < lines; line++) {
            for (int x = 0; x < len; x++) {
                int red = 0, green = 0, blue = 0;
                for (int k = -r; k <= r; k++) {
                    int c = in[line * stride + Math.max(0, Math.min(len - 1, x + k)) * step];
                    red += Color.red(c);
                    green += Color.green(c);
                    blue += Color.blue(c);
                }
                out[line * stride + x * step] = Color.rgb(red / n, green / n, blue / n);
            }
        }
    }
}
