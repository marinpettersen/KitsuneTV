package id.kitsunetv.app;

import android.content.Intent;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** TV: bingkai fokus bar pemutar tidak terpotong, dan daftar episode dimuat ulang bila gagal. */
@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-television-xhdpi")
public class TvPlayerTest extends RenderBase {

    @Test
    public void fokusCc() throws Exception {
        theme("gelap");
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        Intent i = new Intent(ApplicationProvider.getApplicationContext(), PlayerActivity.class)
                .putExtra("slug", "black-clover").putExtra("title", "Black Clover").putExtra("ep", 1);
        ActivityController<PlayerActivity> ctl = Robolectric.buildActivity(PlayerActivity.class, i);
        PlayerActivity a = ctl.get();
        // Tanpa sumber video, player pindah ke ani.pm lalu menutup diri; tahan supaya tetap terbuka.
        java.lang.reflect.Field f = PlayerActivity.class.getDeclaredField("anipmLaunched");
        f.setAccessible(true);
        f.set(a, true);
        ctl.setup();
        settle(1500);
        androidx.media3.ui.PlayerView pv = a.findViewById(R.id.player_view);
        pv.showController();
        java.lang.reflect.Method m = PlayerActivity.class.getDeclaredMethod("bindExoControlButtons");
        m.setAccessible(true);
        m.invoke(a);
        settle(600);
        View cc = pv.findViewById(androidx.media3.ui.R.id.exo_subtitle);
        cc.requestFocus();
        settle(600);
        shot(a, "tv-player-fokus-cc");
        // Kotak tombol setelah diperbesar, dibandingkan dengan setiap induk yang memotong anaknya.
        float grow = cc.getHeight() * (cc.getScaleY() - 1f) / 2f;
        Rect r = new Rect(0, 0, cc.getWidth(), cc.getHeight());
        String cut = "";
        // p dengan clipChildren memotong gambar anak langsungnya ke batas anak itu, jadi tombol
        // yang diperbesar harus muat di setiap leluhur di antara tombol dan induk pemotong.
        View child = cc;
        while (child.getParent() instanceof ViewGroup) {
            ViewGroup p = (ViewGroup) child.getParent();
            if (child != cc && p.getClipChildren() && (r.top - grow < 0 || r.bottom + grow > child.getHeight()))
                cut += p.getResources().getResourceEntryName(child.getId()) + " ";
            r.offset(child.getLeft() - p.getScrollX(), child.getTop() - p.getScrollY());
            child = p;
        }
        System.out.println("CC focus=" + cc.isFocused() + " scale=" + cc.getScaleY() + " h=" + cc.getHeight() + " shown=" + cc.isShown());
        org.junit.Assert.assertTrue("CC tidak fokus", cc.isFocused());
        org.junit.Assert.assertEquals("bingkai fokus CC terpotong oleh", "", cut);
        ctl.pause().stop().destroy();
    }

    /** Permintaan episode pertama yang habis waktu dicoba lagi, bukan langsung "Gagal terhubung". */
    @Test
    public void episodeDicobaLagi() throws Exception {
        theme("gelap");
        System.setProperty("gagal./api/anime/black-clover/episodes", "1");
        Intent i = new Intent(ApplicationProvider.getApplicationContext(), DetailActivity.class)
                .putExtra("slug", "black-clover").putExtra("title", "Black Clover");
        DetailActivity a = Robolectric.buildActivity(DetailActivity.class, i).setup().get();
        maju(6000);
        String teks = String.valueOf(((android.widget.TextView) field(a, "tvSlug")).getText());
        org.junit.Assert.assertEquals("permintaan gagal tidak terpakai", "0",
                System.getProperty("gagal./api/anime/black-clover/episodes"));
        org.junit.Assert.assertTrue(teks, teks.contains("Episode") && !teks.contains("tidak"));
    }
}
