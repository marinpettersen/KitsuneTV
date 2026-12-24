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

    private final Paint blurPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    /** Alamat gambar HD per slug selama aplikasi hidup; "" berarti tidak punya. */
    private static final Map<String, String> HD_URLS = new ConcurrentHashMap<>();

    private final Paint artPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint oldArtPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint oldBlurPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint scrimPaint = new Paint(Paint.DITHER_FLAG);
    private final RectF art = new RectF(), oldArt = new RectF();
    private final Rect full = new Rect();
    private final Paint floorPaint = new Paint(Paint.DITHER_FLAG);
    private final Paint topPaint = new Paint(Paint.DITHER_FLAG);
    private Bitmap image, blurred, oldBlurred;
    private ValueAnimator fadeIn;
    private boolean strip, stale;
    private float floorStart = 0.5f, floorEnd = 0.74f;
    private boolean floorAlways;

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
        rebuild();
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
        if (slug == null || slug.isEmpty()) return;
        String known = HD_URLS.get(slug);
        if (known != null) {
            if (!known.isEmpty()) done.accept(known);
            return;
        }
        new Thread(() -> {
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
                if (data == null) return;
                String url = data.optString("backdrop", "");
                HD_URLS.put(slug, url);
                if (!url.isEmpty()) new Handler(Looper.getMainLooper()).post(() -> done.accept(url));
            } catch (Exception ignored) {}
        }).start();
    }

    @Override
    public void setImageBitmap(Bitmap bm) {
        stale = false;
        oldBlurred = blurred;
        oldArt.set(art);
        oldArtPaint.setShader(artPaint.getShader());
        image = bm;
        rebuild();
        if (blurred != null) startFade();
        else oldBlurred = null;
    }

    /** Gambar baru menyilang 200 ms di atas yang lama supaya tidak melompat. */
    private void startFade() {
        if (fadeIn != null) fadeIn.cancel();
        fadeIn = ValueAnimator.ofInt(0, 255).setDuration(200);
        fadeIn.setInterpolator(new DecelerateInterpolator());
        fadeIn.addUpdateListener(a -> {
            int alpha = (int) a.getAnimatedValue();
            artPaint.setAlpha(alpha);
            blurPaint.setAlpha(alpha);
            if (alpha == 255) oldBlurred = null;
            invalidate();
        });
        fadeIn.start();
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
        rebuild();
    }

    private void rebuild() {
        int w = getWidth(), h = getHeight();
        blurred = null;
        if (image != null && w > 0 && h > 0) {
            float iw = image.getWidth(), ih = image.getHeight();
            boolean portrait = iw < ih;
            LinearGradient fade;
            float scale;
            if (strip) {
                art.set(0, 0, w, h);
                scale = Math.max(w / iw, h / ih);
                fade = null;
            } else if (portrait) {
                scale = h / ih;
                art.set(w - iw * scale, 0, w, h);
                fade = new LinearGradient(art.left + art.width() * 0.7f, 0, art.left, 0, FADE, null, Shader.TileMode.CLAMP);
            } else {
                art.set(0, 0, w, Math.max(h * 0.5f, Math.min(h * 0.8f, w * ih / iw)));
                scale = Math.max(w / iw, art.height() / ih);
                fade = new LinearGradient(0, art.height() * 0.35f, 0, art.height(), FADE, null, Shader.TileMode.CLAMP);
            }
            // Bagian yang tidak muat dipotong rata kiri-kanan; ke bawah lebih banyak agar wajah tetap terlihat.
            float dx = art.left + (art.width() - iw * scale) / 2f, dy = (art.height() - ih * scale) * 0.2f;
            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate(dx, dy);
            BitmapShader pixels = new BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            pixels.setLocalMatrix(m);
            artPaint.setShader(strip ? pixels : new ComposeShader(pixels, fade, PorterDuff.Mode.DST_IN));

            int veil = Palette.light ? 0xD8 : 0xC4;
            scrimPaint.setShader(new LinearGradient(0, 0, w * 0.8f, 0,
                    new int[]{Palette.alpha(Palette.bgRoot, veil), Palette.alpha(Palette.bgRoot, veil - 0x10),
                            Palette.alpha(Palette.bgRoot, 0x70), Palette.alpha(Palette.bgRoot, 0)},
                    new float[]{0f, 0.45f, 0.72f, 1f}, Shader.TileMode.CLAMP));

            // Poster setinggi layar melewati baris episode; bagian bawahnya diredam agar teks di sana terbaca.
            floorPaint.setShader(!portrait && !floorAlways ? null : new LinearGradient(0, h * floorStart, 0, h * floorEnd,
                    Palette.alpha(Palette.bgRoot, 0), Palette.alpha(Palette.bgRoot, 0xE0), Shader.TileMode.CLAMP));

            topPaint.setShader(!floorAlways ? null : new LinearGradient(0, h * 0.05f, 0, h * 0.16f,
                    Palette.alpha(Palette.bgRoot, 0xB8), Palette.alpha(Palette.bgRoot, 0), Shader.TileMode.CLAMP));

            Rect src = new Rect(Math.round((art.left - dx) / scale), Math.round(-dy / scale),
                    Math.round((art.right - dx) / scale), Math.round((art.bottom - dy) / scale));
            blurred = blur(image, src);
            full.set(0, 0, w, h);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (blurred == null) return;
        if (oldBlurred != null) {
            canvas.drawBitmap(oldBlurred, null, full, oldBlurPaint);
            canvas.drawRect(oldArt, oldArtPaint);
        }
        canvas.drawBitmap(blurred, null, full, blurPaint);
        canvas.drawRect(art, artPaint);
        if (strip) return;
        canvas.drawRect(full, scrimPaint);
        if (floorPaint.getShader() != null) canvas.drawRect(full, floorPaint);
        if (topPaint.getShader() != null) canvas.drawRect(full, topPaint);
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
                hsv[1] *= 0.22f;
                hsv[2] = 0.90f + 0.07f * hsv[2];
            } else {
                hsv[1] *= 0.8f;
                hsv[2] = root[2] + 0.13f * hsv[2];
            }
            a[i] = Color.HSVToColor(hsv);
        }
        out.setPixels(a, 0, BLUR_W, 0, 0, BLUR_W, BLUR_H);
        return out;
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
