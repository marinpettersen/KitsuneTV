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
        settle(1500);
        SplashOverlay s = (SplashOverlay) field(a, "splash");
        shot(a, "splash-" + nama + "-1-menyiapkan");
        View root = (View) field(s, "root");
        assertTrue(s.isBlocking());
        int bg = ((android.graphics.drawable.ColorDrawable) root.getBackground()).getColor();
        assertEquals("terang".equals(nama) ? 0xFFF4F3EF : 0xFF101012, bg);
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

    /** Logo di jendela awal (bg_launch) harus menempati piksel yang sama dengan logo splash, supaya tidak meloncat. */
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
        View name = root.findViewById(R.id.tv_splash_name);
        name.setVisibility(View.INVISIBLE);
        root.findViewById(R.id.layout_splash_progress).setVisibility(View.INVISIBLE);
        android.graphics.Rect b = logo(root, root::draw);
        System.clearProperty("ping.off");
        String beda = "jendela awal " + a + ", splash " + b;
        assertTrue(beda, a.width() > 50 && Math.abs(a.left - b.left) <= 1 && Math.abs(a.top - b.top) <= 1
                && Math.abs(a.right - b.right) <= 1 && Math.abs(a.bottom - b.bottom) <= 1);
        c.pause().stop().destroy();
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
        System.clearProperty("ping.off");
    }
}
