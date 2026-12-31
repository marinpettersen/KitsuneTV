package id.kitsunetv.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.media3.common.Player;
import androidx.media3.ui.PlayerView;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.time.Duration;

/** Pemutar HP: ketukan pada video, dan hanya satu video yang boleh bersuara. */
public class PlayerBehaviorTest extends RenderBase {

    private static final String TEGAK = "w360dp-h800dp-port-xhdpi", MENDATAR = "w800dp-h360dp-land-xhdpi";

    @Test
    @Config(qualifiers = MENDATAR)
    public void ketukMendatarSingkat() throws Exception { ketuk(20, true); }

    @Test
    @Config(qualifiers = MENDATAR)
    public void ketukMendatarLama() throws Exception { ketuk(240, true); }

    @Test
    @Config(qualifiers = TEGAK)
    public void ketukTegakSingkat() throws Exception { ketuk(20, false); }

    @Test
    @Config(qualifiers = TEGAK)
    public void ketukTegakLama() throws Exception { ketuk(240, false); }

    /** Satu ketukan memunculkan tombol (dan bilah judul saat mendatar), ketukan berikutnya menyembunyikannya. */
    private void ketuk(long tahanMs, boolean mendatar) throws Exception {
        ActivityController<PlayerActivity> ctl = buka(1);
        ctl.setup();
        PlayerActivity a = ctl.get();
        settle(500);
        // Ada video dan sedang dijeda: Media3 membiarkan tombol tampil sampai diketuk lagi.
        streamDatang(a);
        ((Player) field(a, "player")).pause();
        settle(1500);
        PlayerView pv = a.findViewById(R.id.player_view);
        View bar = a.findViewById(R.id.layout_top_bar);
        // Awal: semua tersembunyi, seperti saat menonton.
        pv.hideController();
        idle(3000);
        bar.setVisibility(View.GONE);
        assertFalse(pv.isControllerFullyVisible());

        tap(pv, tahanMs);
        idle(1000);
        if (mendatar && tahanMs < 100) shot(a, "mendatar-setelah-ketuk");
        assertTrue("tombol harus tampil", pv.isControllerFullyVisible());
        assertEquals("bilah judul", mendatar ? View.VISIBLE : View.GONE, bar.getVisibility());
        // Video dijeda, jadi tombol bertahan; bilah judul tidak boleh pergi sendirian.
        idle(7000);
        assertTrue("tombol bertahan", pv.isControllerFullyVisible());
        assertEquals("bilah judul bertahan", mendatar ? View.VISIBLE : View.GONE, bar.getVisibility());

        tap(pv, tahanMs);
        idle(1000);
        assertFalse("tombol harus hilang", pv.isControllerFullyVisible());
        assertEquals("bilah judul harus hilang", View.GONE, bar.getVisibility());
        ctl.pause().stop().destroy();
    }

    /** Alamat video yang baru datang saat pemutar sudah ditinggal tidak boleh memutar suara di belakang. */
    @Test
    @Config(qualifiers = TEGAK)
    public void videoTidakMulaiDiLatar() throws Exception {
        ActivityController<PlayerActivity> ctl = buka(1);
        ctl.setup();
        PlayerActivity a = ctl.get();
        settle(500);
        ctl.pause().stop();
        streamDatang(a);
        assertFalse("tidak boleh berputar di latar", ((Player) field(a, "player")).getPlayWhenReady());
        ctl.restart().start().resume();
        assertTrue("berputar setelah kembali", ((Player) field(a, "player")).getPlayWhenReady());
        // Yang sudah dijeda karena ditinggal tetap dijeda, seperti sebelumnya.
        ctl.pause().resume();
        assertFalse(((Player) field(a, "player")).getPlayWhenReady());
        ctl.pause().stop().destroy();
    }

    /** Membuka video baru menutup pemutar lama, termasuk yang masih tampil di jendela kecil (PiP). */
    @Test
    @Config(qualifiers = TEGAK)
    public void pemutarBaruMenutupYangLama() throws Exception {
        ActivityController<PlayerActivity> lama = buka(1);
        lama.setup();
        settle(300);
        streamDatang(lama.get());
        assertTrue(((Player) field(lama.get(), "player")).getPlayWhenReady());
        ActivityController<PlayerActivity> baru = buka(2);
        baru.setup();
        assertTrue("pemutar lama ditutup", lama.get().isFinishing());
        assertFalse("suara lama berhenti", ((Player) field(lama.get(), "player")).getPlayWhenReady());
        assertFalse(baru.get().isFinishing());
        lama.pause().stop().destroy();
        assertFalse(baru.get().isFinishing());
        baru.pause().stop().destroy();
    }

    /** Ketukan ganda pada episode: intent kedua jatuh ke pemutar yang sama, bukan membuka pemutar baru. */
    @Test
    @Config(qualifiers = TEGAK)
    public void ketukGandaEpisodeMemakaiPemutarYangSama() throws Exception {
        Intent i = new Intent(ApplicationProvider.getApplicationContext(), DetailActivity.class)
                .putExtra("slug", "black-clover").putExtra("title", "Black Clover");
        ActivityController<DetailActivity> ctl = Robolectric.buildActivity(DetailActivity.class, i).setup();
        settle(500);
        click(ctl.get(), R.id.btn_quick_play);
        Intent p = shadowOf(ctl.get()).getNextStartedActivity();
        assertEquals(PlayerActivity.class.getName(), p.getComponent().getClassName());
        assertNotEquals(0, p.getFlags() & Intent.FLAG_ACTIVITY_SINGLE_TOP);
        org.json.JSONObject kartu = new org.json.JSONObject();
        assertNotEquals("kartu di Beranda", 0, AnimeAdapter.detailIntent(ApplicationProvider.getApplicationContext(), kartu).getFlags() & Intent.FLAG_ACTIVITY_SINGLE_TOP);
        assertEquals("dari Detail ke judul lain harus membuka layar baru", 0, AnimeAdapter.detailIntent(ctl.get(), kartu).getFlags() & Intent.FLAG_ACTIVITY_SINGLE_TOP);
        ctl.pause().stop().destroy();
    }

    private static final long TERSIMPAN = 754_000L;

    /** Pemutar ditutup sebelum videonya siap: posisi tonton terakhir tidak boleh menjadi 0. */
    @Test
    @Config(qualifiers = TEGAK)
    public void keluarSebelumVideoSiapMenjagaPosisi() throws Exception {
        simpan(1, TERSIMPAN);
        ActivityController<PlayerActivity> ctl = buka(1);
        ctl.setup();
        settle(300);
        set(ctl.get(), "anipmLaunched", false);
        ctl.pause().stop().destroy();
        assertEquals(TERSIMPAN, posisi(1));
    }

    /** Pindah episode lalu keluar: posisi episode lama tidak boleh tercatat di episode baru yang belum dimuat. */
    @Test
    @Config(qualifiers = TEGAK)
    public void pindahEpisodeMenjagaPosisi() throws Exception {
        simpan(2, TERSIMPAN);
        ActivityController<PlayerActivity> ctl = buka(1);
        ctl.setup();
        settle(300);
        PlayerActivity a = ctl.get();
        streamDatang(a);
        siap(a);
        ((Player) field(a, "player")).seekTo(300_000L);
        set(a, "anipmLaunched", false);
        java.lang.reflect.Method m = PlayerActivity.class.getDeclaredMethod("switchEpisode", int.class);
        m.setAccessible(true);
        m.invoke(a, 2);
        assertEquals("episode lama tersimpan", 300_000L, posisi(1));
        ctl.pause();
        assertEquals("episode baru tidak tertimpa", TERSIMPAN, posisi(2));
        set(a, "anipmLaunched", true);
        ctl.stop().destroy();
    }

    /** Dialog Lanjutkan belum dijawab: video yang sempat berjalan dari awal tidak menghapus posisi tersimpan. */
    @Test
    @Config(qualifiers = TEGAK)
    public void dialogLanjutkanBelumDijawabMenjagaPosisi() throws Exception {
        simpan(1, TERSIMPAN);
        ActivityController<PlayerActivity> ctl = buka(1);
        ctl.setup();
        settle(300);
        PlayerActivity a = ctl.get();
        streamDatang(a);
        siap(a);
        ((Player) field(a, "player")).seekTo(5_000L);
        set(a, "anipmLaunched", false);
        ctl.pause();
        assertEquals("belum dijawab", TERSIMPAN, posisi(1));
        set(a, "anipmLaunched", true);
        android.app.AlertDialog d = (android.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
        idle(100);
        ctl.resume();
        siap(a); // video contoh tidak ada, jadi pemutar sempat memuat ulang
        set(a, "anipmLaunched", false);
        ((Player) field(a, "player")).seekTo(5_000L);
        ctl.pause();
        assertEquals("mulai dari awal dipilih", 5_000L, posisi(1));
        set(a, "anipmLaunched", true);
        ctl.stop().destroy();
    }

    /** Tautan video terputus di tengah episode dan dimuat ulang: lanjut dari posisi tadi. */
    @Test
    @Config(qualifiers = TEGAK)
    public void muatUlangMenjagaPosisi() throws Exception {
        ActivityController<PlayerActivity> ctl = buka(1);
        ctl.setup();
        settle(300);
        PlayerActivity a = ctl.get();
        streamDatang(a);
        siap(a);
        ((Player) field(a, "player")).seekTo(300_000L);
        streamDatang(a);
        siap(a);
        assertEquals(300_000L, ((Player) field(a, "player")).getCurrentPosition());
        ctl.pause().stop().destroy();
    }

    @SuppressWarnings("unchecked")
    /** Kabari listener pemutar bahwa video siap; harness tidak punya video asli. */
    private static void siap(PlayerActivity a) throws Exception {
        Object exo = field(a, "player");
        java.lang.reflect.Field f = exo.getClass().getDeclaredField("listeners");
        f.setAccessible(true);
        ((androidx.media3.common.util.ListenerSet<Player.Listener>) f.get(exo))
                .sendEvent(Player.EVENT_PLAYBACK_STATE_CHANGED, l -> l.onPlaybackStateChanged(Player.STATE_READY));
    }

    private static android.content.SharedPreferences prefs() {
        return ApplicationProvider.getApplicationContext().getSharedPreferences("kitsunetv_player_prefs", android.content.Context.MODE_PRIVATE);
    }

    private static void simpan(int ep, long pos) {
        prefs().edit().putLong("prog_black-clover_" + ep, pos).putLong("dur_black-clover_" + ep, 1_440_000L).commit();
    }

    private static long posisi(int ep) { return prefs().getLong("prog_black-clover_" + ep, -1); }

    private static ActivityController<PlayerActivity> buka(int ep) throws Exception {
        Intent i = new Intent(ApplicationProvider.getApplicationContext(), PlayerActivity.class)
                .putExtra("slug", "black-clover").putExtra("title", "Black Clover").putExtra("ep", ep);
        ActivityController<PlayerActivity> ctl = Robolectric.buildActivity(PlayerActivity.class, i);
        // Tanpa sumber video, player pindah ke ani.pm lalu menutup diri; tahan supaya tetap terbuka.
        set(ctl.get(), "anipmLaunched", true);
        return ctl;
    }

    private static void streamDatang(PlayerActivity a) throws Exception {
        set(a, "rawStreamUrl", "https://contoh.invalid/video.mp4");
        java.lang.reflect.Method m = PlayerActivity.class.getDeclaredMethod("applyCurrentStream");
        m.setAccessible(true);
        m.invoke(a);
    }

    private static void set(Object o, String name, Object v) throws Exception {
        java.lang.reflect.Field f = PlayerActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, v);
    }

    private static void idle(long ms) {
        for (long t = 0; t < ms; t += 16) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
    }

    private static void tap(View v, long tahanMs) {
        long t = SystemClock.uptimeMillis();
        float x = v.getWidth() / 2f, y = v.getHeight() * .3f;
        kirim(v, MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        idle(tahanMs);
        kirim(v, MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0));
    }

    private static void kirim(View v, MotionEvent e) {
        v.dispatchTouchEvent(e);
        e.recycle();
    }
}
