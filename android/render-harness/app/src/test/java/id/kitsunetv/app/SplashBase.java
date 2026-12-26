package id.kitsunetv.app;

import static org.junit.Assert.*;
import android.view.KeyEvent;
import android.view.View;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;

/** Layar pembuka: tampil sebelum backend siap, menahan remote, lalu hilang setelah beranda terisi. */
public abstract class SplashBase extends RenderBase {
    private static String text(SplashOverlay s) throws Exception {
        return ((android.widget.TextView) field(s, "status")).getText().toString();
    }

    void splash(String t) throws Exception { splash(t, t); }

    void splash(String t, String nama) throws Exception {
        java.lang.reflect.Field done = SplashOverlay.class.getDeclaredField("done");
        done.setAccessible(true);
        done.set(null, false);
        System.setProperty("ping.off", "true");
        theme(t);
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = c.get();
        SplashOverlay s = (SplashOverlay) field(a, "splash");
        android.graphics.drawable.Drawable brand = (android.graphics.drawable.Drawable) field(s, "brand");
        assertFalse("animasi menunggu jendela awal selesai memudar", ((android.graphics.drawable.Animatable) brand).isRunning());
        settle(300);
        assertFalse(((android.graphics.drawable.Animatable) brand).isRunning());
        s.stopAnimations();
        settle(1500);
        geser(brand, 1400);
        ((View) field(s, "root")).findViewById(R.id.layout_splash_progress).setAlpha(1f);
        shot(a, "splash-" + nama + "-1-menyiapkan");
        View root = (View) field(s, "root");
        assertTrue(s.isBlocking());
        int bg = ((android.graphics.drawable.ColorDrawable) root.getBackground()).getColor();
        assertEquals("splash selalu gelap", 0xFF101012, bg);
        assertNotNull(root.getParent());
        View f = a.getWindow().getDecorView().findFocus();
        assertTrue(a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)));
        assertSame(f, a.getWindow().getDecorView().findFocus());
        assertEquals(a.getString(R.string.splash_starting), text(s));
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(11));
        assertEquals(a.getString(R.string.splash_slow), text(s));
        System.clearProperty("ping.off");
        settle(5000);
        assertFalse(s.isBlocking());
        assertNull(root.getParent());
        assertFalse(((java.util.List<?>) field(field(a, "tvHome"), "shown")).isEmpty());
        shot(a, "splash-" + nama + "-2-beranda");
        assertNull(SplashOverlay.showOnColdStart(a));
        c.pause().stop().destroy();
    }

    /** Rubah di jendela awal (bg_launch) harus menempati piksel yang sama dengan awal animasi, supaya tidak meloncat. */
    void cekLogoSejajar() throws Exception {
        java.lang.reflect.Field done = SplashOverlay.class.getDeclaredField("done");
        done.setAccessible(true);
        done.set(null, false);
        System.setProperty("ping.off", "true");
        theme("gelap");
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        settle(1500);
        View root = (View) field(field(c.get(), "splash"), "root");
        android.graphics.drawable.Drawable awal = c.get().getDrawable(R.drawable.bg_launch);
        awal.setBounds(0, 0, root.getWidth(), root.getHeight());
        android.graphics.Rect a = logo(root, awal::draw);
        root.findViewById(R.id.layout_splash_progress).setVisibility(View.INVISIBLE);
        ((android.widget.ImageView) root.findViewById(R.id.iv_splash_brand))
                .setImageDrawable(root.getContext().getDrawable(R.drawable.avd_splash_brand)); // belum dijalankan
        android.graphics.Rect b = logo(root, root::draw);
        // Splash bawaan Android 12+: sistem menggambar splash_icon 288dp di tengah jendela.
        android.graphics.drawable.Drawable ikon = c.get().getDrawable(R.drawable.splash_icon);
        int sisi = Math.round(288 * c.get().getResources().getDisplayMetrics().density);
        int kiri = (root.getWidth() - sisi) / 2, atas = (root.getHeight() - sisi) / 2;
        ikon.setBounds(kiri, atas, kiri + sisi, atas + sisi);
        android.graphics.Rect i = logo(root, cv -> { cv.drawColor(0xFF101012); ikon.draw(cv); });
        assertTrue("splash_icon " + i + ", splash " + b, Math.abs(i.left - b.left) <= 2 && Math.abs(i.top - b.top) <= 2
                && Math.abs(i.right - b.right) <= 2 && Math.abs(i.bottom - b.bottom) <= 2);
        System.clearProperty("ping.off");
        String beda = "jendela awal " + a + ", splash " + b;
        assertTrue(beda, a.width() > 50 && Math.abs(a.left - b.left) <= 1 && Math.abs(a.top - b.top) <= 1
                && Math.abs(a.right - b.right) <= 1 && Math.abs(a.bottom - b.bottom) <= 1);
        c.pause().stop().destroy();
    }

    /** Gambar layar pembuka tiap 20 ms selama 2 detik (splash-anim-NNN), lalu pastikan akhirnya sama dengan splash_brand. */
    void rekamAnimasi() throws Exception {
        java.lang.reflect.Field done = SplashOverlay.class.getDeclaredField("done");
        done.setAccessible(true);
        done.set(null, false);
        System.setProperty("ping.off", "true");
        theme("gelap");
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        SplashOverlay s = (SplashOverlay) field(c.get(), "splash");
        s.stopAnimations();
        settle(1500);
        View root = (View) field(s, "root");
        android.widget.ImageView brand = root.findViewById(R.id.iv_splash_brand);
        View progress = root.findViewById(R.id.layout_splash_progress);
        android.graphics.Bitmap akhir = null;
        for (int ms = 0; ms < 2000; ms += 20) {
            geser(brand.getDrawable(), ms);
            geser(((android.widget.ImageView) root.findViewById(R.id.iv_splash_bar)).getDrawable(), ms);
            progress.setAlpha(Math.max(0f, Math.min(1f, (ms - 800) / 400f)));
            png(gambar(root), String.format(java.util.Locale.ROOT, "splash-anim-%03d", ms / 20));
            if (ms == 1400) akhir = gambar(brand);
        }
        brand.setImageResource(R.drawable.splash_brand);
        android.graphics.Bitmap diam = gambar(brand);
        int beda = 0;
        for (int y = 0; y < diam.getHeight(); y++) for (int x = 0; x < diam.getWidth(); x++) {
            if (Math.abs((diam.getPixel(x, y) >> 8 & 255) - (akhir.getPixel(x, y) >> 8 & 255)) > 60) beda++;
        }
        System.clearProperty("ping.off");
        c.pause().stop().destroy();
        assertTrue("akhir animasi berbeda dari splash_brand: " + beda + " piksel", beda < diam.getWidth());
    }

    /** Robolectric tidak punya RenderThread dan memotong animasi berulang, jadi tiap animator digeser ke waktu ms. */
    private static void geser(android.graphics.drawable.Drawable avd, long ms) throws Exception {
        android.graphics.drawable.AnimatedVectorDrawable.class.getMethod("forceAnimationOnUI").invoke(avd);
        if (field(field(avd, "mAnimatorSet"), "mSet") == null) { // animatornya baru dibuat saat pertama dijalankan
            ((android.graphics.drawable.Animatable) avd).start();
            ((android.graphics.drawable.Animatable) avd).stop();
        }
        geser((android.animation.Animator) field(field(avd, "mAnimatorSet"), "mSet"), ms);
    }

    private static void geser(android.animation.Animator a, long ms) {
        if (a instanceof android.animation.AnimatorSet) {
            for (android.animation.Animator anak : ((android.animation.AnimatorSet) a).getChildAnimations()) geser(anak, ms);
        } else {
            ((android.animation.ValueAnimator) a).setCurrentPlayTime(Math.max(0, ms - a.getStartDelay()));
        }
    }

    private static void png(android.graphics.Bitmap b, String name) throws Exception {
        java.io.File dir = new java.io.File(System.getProperty("shotdir", "shots"));
        dir.mkdirs();
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(dir, name + ".png"))) {
            b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** Setengah ukuran supaya ratusan gambar tetap cepat. */
    private static android.graphics.Bitmap gambar(View v) {
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(v.getWidth() / 2, v.getHeight() / 2, android.graphics.Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF101012);
        android.graphics.Canvas cv = new android.graphics.Canvas(b);
        cv.scale(.5f, .5f);
        v.draw(cv);
        return b;
    }

    /** Kotak terkecil yang memuat semua piksel selain warna latar. */
    private static android.graphics.Rect logo(View v, java.util.function.Consumer<android.graphics.Canvas> draw) {
        int w = v.getWidth(), h = v.getHeight();
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        draw.accept(new android.graphics.Canvas(bmp));
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        android.graphics.Rect r = new android.graphics.Rect(w, h, 0, 0);
        for (int i = 0; i < px.length; i++) {
            if (px[i] == px[0]) continue;
            r.left = Math.min(r.left, i % w);
            r.right = Math.max(r.right, i % w + 1);
            r.top = Math.min(r.top, i / w);
            r.bottom = Math.max(r.bottom, i / w + 1);
        }
        return r;
    }

    /** Activity ditutup saat layar pembuka masih tampil: tidak crash, dan dibuka lagi tetap tampil. */
    void destroyedEarly() throws Exception {
        java.lang.reflect.Field done = SplashOverlay.class.getDeclaredField("done");
        done.setAccessible(true);
        done.set(null, false);
        System.setProperty("ping.off", "true");
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        settle(300);
        c.pause().stop().destroy();
        settle(500);
        assertFalse("ditutup sebelum selesai: buka lagi harus tampil", done.getBoolean(null));
        // Backend baru siap setelah Activity hancur: tidak boleh memuat beranda (dulu RejectedExecutionException).
        System.clearProperty("ping.off");
        settle(2000);
    }
}
