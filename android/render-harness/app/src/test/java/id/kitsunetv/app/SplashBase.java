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

    void splash(String t) throws Exception {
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
        // Robolectric memotong animasi tanpa akhir; tempatkan bilah di tengah siklus untuk gambar.
        android.animation.ValueAnimator bar = (android.animation.ValueAnimator) field(s, "barAnimator");
        bar.cancel();
        bar.setCurrentFraction(0.5f);
        shot(a, "splash-" + t + "-1-menyiapkan");
        View root = (View) field(s, "root");
        assertTrue(s.isBlocking());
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
        shot(a, "splash-" + t + "-2-beranda");
        assertNull(SplashOverlay.showOnColdStart(a));
        c.pause().stop().destroy();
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
