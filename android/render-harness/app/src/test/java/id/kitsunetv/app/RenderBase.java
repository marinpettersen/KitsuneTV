package id.kitsunetv.app;

import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.BeforeClass;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;

/**
 * Dasar render layar ke PNG tanpa perangkat. Backend 127.0.0.1:8767 dipalsukan
 * lewat URLStreamHandler (tanpa membuka port), jadi tidak bentrok dengan backend yang sedang jalan.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public abstract class RenderBase {

    @BeforeClass
    public static void fakeBackend() {
        try {
            URL.setURLStreamHandlerFactory(proto -> "http".equals(proto) ? new URLStreamHandler() {
                @Override
                protected URLConnection openConnection(URL u) {
                    return new FakeConn(u);
                }
            } : null);
        } catch (Throwable alreadySet) {
            // Factory JVM-global; sandbox berikutnya memakai yang pertama.
        }
    }

    /** Gambar contoh buatan sendiri: nama berawalan b = banner lebar (bl = rasio banner AniList 1900x400), selain itu poster tegak. */
    static byte[] image(String name) {
        File art = new File(System.getProperty("art", "/tidak-ada"), name);
        if (art.isFile()) {
            try { return java.nio.file.Files.readAllBytes(art.toPath()); } catch (IOException e) { throw new RuntimeException(e); }
        }
        boolean wide = name.startsWith("b");
        int w = wide ? 1280 : 460, h = wide ? 540 : 650;
        if (name.startsWith("bl")) { w = 1900; h = 400; }
        float hue = (name.hashCode() & 0xff) * 360f / 256f;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                android.graphics.Color.HSVToColor(new float[]{hue, .7f, .3f}),
                android.graphics.Color.HSVToColor(new float[]{(hue + 40) % 360, .5f, .85f}),
                android.graphics.Shader.TileMode.CLAMP));
        Canvas cv = new Canvas(b);
        cv.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        paint.setColor(0xFFFAF0D7);
        cv.drawCircle(w * .7f, h * .35f, Math.min(w, h) * .2f, paint);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    /**
     * -Part=folder: ganti data contoh per judul dengan isi meta.json di folder itu (judul -> poster, banner, sinopsis),
     * supaya tangkapan layar untuk ditinjau memakai gambar yang cocok dengan judulnya.
     */
    static String gambarAsli(String json) {
        try {
            JSONObject o = new JSONObject(json);
            gambarAsli(o, new JSONObject(new String(java.nio.file.Files.readAllBytes(
                    new File(System.getProperty("art"), "meta.json").toPath()), "UTF-8")));
            return o.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static void gambarAsli(Object node, JSONObject meta) throws Exception {
        if (node instanceof org.json.JSONArray) {
            for (int i = 0; i < ((org.json.JSONArray) node).length(); i++) gambarAsli(((org.json.JSONArray) node).get(i), meta);
        } else if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node, m = meta.optJSONObject(o.optString("title"));
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) gambarAsli(o.get(it.next()), meta);
            if (m != null) for (java.util.Iterator<String> it = m.keys(); it.hasNext(); ) {
                String k = it.next();
                o.put(k, m.get(k));
            }
        }
    }

    static final class FakeConn extends HttpURLConnection {
        private byte[] body;
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        FakeConn(URL u) { super(u); }

        @Override public void connect() {}
        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public OutputStream getOutputStream() { return out; }

        private void load() throws IOException {
            if (body != null || responseCode > 0) return;
            if (!"127.0.0.1".equals(url.getHost()) || url.getPort() != 8767) {
                responseCode = 404;
                throw new IOException("offline: " + url);
            }
            String p = url.getPath(), q = url.getQuery() == null ? "" : url.getQuery();
            String m = getRequestMethod();
            // -> gagal(path, n): n permintaan pertama ke path ini habis waktu, seperti saat pertama dibuka.
            synchronized (System.getProperties()) {
                int left = Integer.getInteger("gagal." + p, 0);
                if (left > 0) {
                    System.setProperty("gagal." + p, String.valueOf(left - 1));
                    throw new java.net.SocketTimeoutException("habis waktu: " + url);
                }
            }
            if (Integer.getInteger("kosong." + p, 0) > 0) {
                System.setProperty("kosong." + p, String.valueOf(Integer.getInteger("kosong." + p) - 1));
                body = "{\"success\":true,\"data\":{\"items\":[]}}".getBytes("UTF-8");
                responseCode = 200;
                return;
            }
            String f = null, raw = null;
            if (!"GET".equals(m)) raw = "{\"success\":true,\"data\":{}}";
            else if (p.startsWith("/img/")) { body = image(p.substring(5)); responseCode = 200; return; }
            else if (p.equals("/api/ping") && Boolean.getBoolean("ping.off")) throw new IOException("backend belum siap");
            else if (p.equals("/api/ping")) raw = "{\"success\":true}";
            else if (p.equals("/api/history")) f = "/fixtures/history.json";
            else if (p.equals("/api/schedule")) raw = schedule();
            else if (p.equals("/api/seasonal")) f = q.contains("which=airing") ? "/fixtures/airing.json" : "/fixtures/seasonal_now.json";
            else if (p.equals("/api/bookmarks/check")) raw = "{\"success\":true,\"data\":{\"bookmarked\":false}}";
            else if (p.equals("/api/bookmarks")) f = "/fixtures/bookmarks.json";
            else if (p.equals("/api/catalog") || p.equals("/api/browse") || p.equals("/api/search")) f = "/fixtures/catalog.json";
            else if (p.startsWith("/api/anime/") && p.endsWith("/episodes")) f = "/fixtures/episodes.json";
            else if (p.startsWith("/api/anime/") && p.endsWith("/relations")) f = "/fixtures/relations.json";
            else if (p.startsWith("/api/anime/") && p.endsWith("/similar")) f = "/fixtures/similar.json";
            else if (p.endsWith("/backdrop")) raw = "{\"success\":true,\"data\":{\"backdrop\":\"" + System.getProperty("backdrop.kini", "") + "\"}}";
            else if (p.equals("/api/watched")) f = "/fixtures/watched_titles.json";
            else if (p.equals("/api/progress/watched")) f = "/fixtures/watched.json";
            else raw = "{\"success\":false}";
            if (f != null) {
                try (InputStream in = RenderBase.class.getResourceAsStream(f)) {
                    if (in == null) {
                        responseCode = 404;
                        throw new IOException("no fixture " + f);
                    }
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    body = bo.toByteArray();
                }
            } else {
                body = raw.getBytes("UTF-8");
            }
            if (System.getProperty("art") != null) body = gambarAsli(new String(body, "UTF-8")).getBytes("UTF-8");
            responseCode = 200;
        }

        @Override public int getResponseCode() throws IOException { load(); return responseCode; }
        @Override public InputStream getInputStream() throws IOException { load(); return new ByteArrayInputStream(body); }
        @Override public int getContentLength() { try { load(); } catch (IOException e) { return -1; } return body.length; }
        @Override public long getContentLengthLong() { return getContentLength(); }
        @Override public String getContentType() { return url.getPath().endsWith(".png") ? "image/png" : "application/json"; }
    }

    // ------------------------------------------------------------------ util

    static void theme(String key) {
        Context c = ApplicationProvider.getApplicationContext();
        c.getSharedPreferences(Palette.PREFS, Context.MODE_PRIVATE).edit().putString(Palette.KEY_THEME, key).commit();
    }

    static void settle(long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            // idleFor memajukan jam looper supaya frame Choreographer (layout RecyclerView) ikut jalan.
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20));
            try { Thread.sleep(40); } catch (InterruptedException ignored) {}
        }
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** Majukan jam looper dengan cepat, untuk jeda panjang seperti percobaan ulang. */
    static void maju(long ms) {
        for (long t = 0; t < ms; t += 500) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500));
            try { Thread.sleep(40); } catch (InterruptedException ignored) {}
        }
        settle(1500);
    }

    static void hideBanner(Activity a) {
        View b = a.findViewById(R.id.layout_command_banner);
        if (b != null) b.setVisibility(View.GONE);
        shadowOf(Looper.getMainLooper()).idle();
    }

    static void shot(Activity a, String name) throws Exception { shot(a, name, null); }

    static void shot(Activity a, String name, android.app.Dialog dlg) throws Exception {
        hideBanner(a);
        // Layout animation grid (scheduleLayoutAnimation) akan tergambar di frame 0 (alpha 0) pada bitmap.
        View g = a.findViewById(R.id.rv_anime_grid);
        if (g instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) g;
            vg.setLayoutAnimation(null);
            for (int i = 0; i < vg.getChildCount(); i++) vg.getChildAt(i).clearAnimation();
        }
        View v = a.getWindow().getDecorView();
        v.measure(View.MeasureSpec.makeMeasureSpec(v.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(v.getHeight(), View.MeasureSpec.EXACTLY));
        v.layout(0, 0, v.getWidth(), v.getHeight());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50));
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        String how = "hw";
        try {
            int[] res = {-1};
            android.view.PixelCopy.request(a.getWindow(), b, r -> res[0] = r, new android.os.Handler(Looper.getMainLooper()));
            shadowOf(Looper.getMainLooper()).idle();
            if (res[0] != 0) throw new IllegalStateException("PixelCopy " + res[0]);
        } catch (Throwable e) {
            how = "sw (" + e + ")";
            v.draw(new Canvas(b));
        }
        if (dlg != null) {
            // Jendela dialog terpisah dari aktivitas: gambar scrim (dimAmount) lalu dialog di tengah.
            float dim = dlg.getWindow().getAttributes().dimAmount;
            Canvas cv = new Canvas(b);
            cv.drawColor(android.graphics.Color.argb(Math.round(255 * dim), 0, 0, 0));
            View dv = dlg.getWindow().getDecorView();
            int dw = dlg.getWindow().getAttributes().width;
            if (dw <= 0) dw = v.getWidth();
            dv.measure(View.MeasureSpec.makeMeasureSpec(dw, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(v.getHeight(), View.MeasureSpec.AT_MOST));
            dv.layout(0, 0, dv.getMeasuredWidth(), dv.getMeasuredHeight());
            cv.save();
            cv.translate((v.getWidth() - dv.getWidth()) / 2f, (v.getHeight() - dv.getHeight()) / 2f);
            dv.draw(cv);
            cv.restore();
        }
        File dir = new File(System.getProperty("shotdir", "shots"));
        dir.mkdirs();
        try (FileOutputStream fo = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, fo);
        }
        System.out.println("SHOT " + how + " " + name + " " + v.getWidth() + "x" + v.getHeight());
    }

    static Object field(Object o, String name) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    static final String[] KATALOG = {"/api/schedule", "/api/seasonal", "/api/catalog"};

    /** Buat n permintaan pertama tiap baris katalog habis waktu. */
    static void gagal(int n) {
        for (String p : KATALOG) System.setProperty("gagal." + p, String.valueOf(n));
    }

    /** Judul baris Beranda yang sudah berisi. */
    static java.util.List<String> barisTampil(Activity a) throws Exception {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (Object r : (java.util.List<?>) field(field(a, "tvHome"), "shown")) out.add((String) field(r, "title"));
        return out;
    }

    /** Letak atas baris Beranda di layar, termasuk yang masih berupa kerangka. */
    static int atasBaris(Activity a, String title) {
        androidx.recyclerview.widget.RecyclerView rv = a.findViewById(R.id.rv_home_rows);
        for (int i = 0; i < rv.getChildCount(); i++) {
            View c = rv.getChildAt(i);
            if (!title.contentEquals(((android.widget.TextView) c.findViewById(R.id.tv_home_row_title)).getText())) continue;
            int[] at = new int[2];
            c.getLocationOnScreen(at);
            return at[1];
        }
        throw new AssertionError("baris tidak ada: " + title);
    }

    static void click(Activity a, int id) {
        a.findViewById(id).performClick();
    }


    /** Jadwal contoh: 2 sudah tayang, sisanya nanti, relatif terhadap jam sekarang. */
    static String schedule() {
        try (InputStream in = RenderBase.class.getResourceAsStream("/fixtures/schedule.json")) {
            JSONObject o = new JSONObject(new String(in.readAllBytes(), "UTF-8"));
            org.json.JSONArray r = o.getJSONObject("data").getJSONArray("results");
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm");
            f.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Jakarta"));
            for (int i = 0; i < r.length(); i++) {
                long t = System.currentTimeMillis() + (i * 60L - 170) * 60000L;
                r.getJSONObject(i).put("airing_at", t / 1000).put("episode", 7 + i).put("time", f.format(t));
            }
            return o.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }
}
