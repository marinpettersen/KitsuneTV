package id.kitsunetv.app;

import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

/** Player tegak HP: baris tombol cepat tidak terpotong, dan dialog sistem memakai gaya KitsuneTV. */
public class PlayerRenderTest extends RenderBase {

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void playerGelap() throws Exception { player("gelap"); }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void playerTerang() throws Exception { player("terang"); }

    private void player(String t) throws Exception {
        theme(t);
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
        // Teks terpanjang yang dipakai aplikasi.
        // Di HP asli tombol PiP tampil, jadi tombol lain lebih sempit.
        a.findViewById(R.id.btn_portrait_pip).setVisibility(android.view.View.VISIBLE);
        ((android.widget.Button) a.findViewById(R.id.btn_portrait_sub)).setText("Sub: OFF");
        ((android.widget.Button) a.findViewById(R.id.btn_portrait_quality)).setText("1080P");
        settle(300);
        for (int id : new int[]{R.id.btn_portrait_sub, R.id.btn_portrait_quality, R.id.btn_portrait_speed, R.id.btn_portrait_sort}) {
            android.widget.Button b = a.findViewById(id);
            android.text.Layout l = b.getLayout();
            org.junit.Assert.assertEquals(String.valueOf(b.getText()), 1, l.getLineCount());
            org.junit.Assert.assertTrue("terpotong: " + b.getText() + " lebar " + l.getLineWidth(0) + "/" + (b.getWidth() - b.getTotalPaddingLeft() - b.getTotalPaddingRight()) + " tinggi " + l.getHeight() + "/" + (b.getHeight() - b.getPaddingTop() - b.getPaddingBottom()),
                    l.getLineWidth(0) <= b.getWidth() - b.getTotalPaddingLeft() - b.getTotalPaddingRight()
                            && l.getHeight() <= b.getHeight() - b.getPaddingTop() - b.getPaddingBottom());
        }
        shot(a, t + "-player-tegak");
        dialog(a, "showResumeDialog", new Class<?>[]{long.class}, new Object[]{754000L}, t + "-dialog-lanjutkan");
        dialog(a, "showSpeedSelectorDialog", new Class<?>[0], new Object[0], t + "-dialog-kecepatan");
        ctl.pause().stop().destroy();
    }

    private void dialog(PlayerActivity a, String method, Class<?>[] types, Object[] args, String name) throws Exception {
        java.lang.reflect.Method m = PlayerActivity.class.getDeclaredMethod(method, types);
        m.setAccessible(true);
        m.invoke(a, args);
        org.junit.Assert.assertFalse("player sudah tertutup", a.isFinishing());
        settle(600);
        android.app.Dialog d = ShadowDialog.getLatestDialog();
        shot(a, name, d);
        d.dismiss();
    }
}
