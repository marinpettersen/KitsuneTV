package id.kitsunetv.app;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.widget.EditText;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

/** Layar tablet (Figma Tablet): mendatar 1280x800 dan tegak 800x1280, gelap dan terang. */
public class TabletRenderTest extends RenderBase {
    // Tinggi 744dp = 800dp dikurangi bilah status 24dp dan bilah gestur 32dp pada frame Figma.
    private static final String LAND = "sw800dp-w1280dp-h744dp-land-hdpi", PORT = "sw800dp-w800dp-h1224dp-port-hdpi";

    @Test @Config(qualifiers = LAND) public void mainDark() throws Exception { mainScreens("gelap", ""); }
    @Test @Config(qualifiers = LAND) public void mainLight() throws Exception { mainScreens("terang", ""); }
    @Test @Config(qualifiers = PORT) public void mainPortrait() throws Exception { mainScreens("gelap", "-tegak"); }
    @Test @Config(qualifiers = "sw600dp-w600dp-h900dp-port-hdpi") public void mainSmall() throws Exception { mainScreens("terang", "-tegak600"); }

    private static ActivityController<MainActivity> open(String theme) {
        theme(theme);
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        settle(5000);
        return ctl;
    }

    private void mainScreens(String t, String suffix) throws Exception {
        ActivityController<MainActivity> ctl = open(t);
        MainActivity a = ctl.get();
        String p = "tablet-" + t + suffix + "-";
        Assert.assertEquals(android.view.View.VISIBLE, a.findViewById(R.id.layout_search_box).getVisibility());
        shot(a, p + "beranda");

        click(a, R.id.btn_tab_jadwal);
        settle(2500);
        // Judul kedua sedang tayang: chip hijau dan garis aksen.
        AnimeAdapter jadwal = (AnimeAdapter) field(a, "adapter");
        jadwal.getItems().get(1).put("airing_at", System.currentTimeMillis() / 1000 - 600);
        jadwal.notifyDataSetChanged();
        settle(300);
        shot(a, p + "jadwal");

        click(a, R.id.btn_tab_musim);
        settle(2500);
        shot(a, p + "jelajah");

        click(a, R.id.btn_tab_riwayat);
        settle(1000);
        ((TextView[]) field(a, "subTabChips"))[0].performClick(); // Favorit
        settle(2500);
        AnimeAdapter ad = (AnimeAdapter) field(a, "adapter");
        java.lang.reflect.Method enter = MainActivity.class.getDeclaredMethod("enterSelectionMode", JSONObject.class);
        enter.setAccessible(true);
        enter.invoke(a, ad.getItems().get(0));
        settle(300);
        RecyclerView.ViewHolder second = ((RecyclerView) a.findViewById(R.id.rv_anime_grid)).findViewHolderForAdapterPosition(2);
        if (second != null) second.itemView.performClick();
        settle(500);
        Assert.assertEquals(android.view.View.VISIBLE, a.findViewById(R.id.layout_tabs_segmented).getVisibility());
        shot(a, p + "koleksi-pilih");

        EditText q = a.findViewById(R.id.et_search);
        click(a, R.id.btn_tab_beranda);
        q.setText("frieren");
        q.requestFocus();
        q.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        settle(2500);
        shot(a, p + "cari");

        click(a, R.id.btn_toggle_menu);
        settle(800);
        Dialog menu = ShadowDialog.getLatestDialog();
        Assert.assertTrue(menu.isShowing());
        shotMenu(a, p + "menu", menu);
        click(a, R.id.btn_tab_beranda);
        settle(500);
        Assert.assertFalse("memilih tab menutup Menu", menu.isShowing());
        ctl.pause().stop().destroy();
    }

    /** Menu berupa jendela di kanan nav rail, jadi digambar di tempatnya, bukan di tengah seperti dialog. */
    private static void shotMenu(MainActivity a, String name, Dialog menu) throws Exception {
        shot(a, name);
        java.io.File f = new java.io.File(System.getProperty("shotdir", "shots"), name + ".png");
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inMutable = true;
        android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
        android.view.View v = menu.getWindow().getDecorView();
        int w = menu.getWindow().getAttributes().width;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(b.getHeight(), android.view.View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, b.getHeight());
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        c.translate(b.getWidth() - w, 0);
        v.draw(c);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
            b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** Diputar saat aplikasi terbuka: kolom, kartu dan hero ikut menyesuaikan tanpa memuat ulang layar. */
    @Test
    @Config(qualifiers = LAND)
    public void rotate() throws Exception {
        ActivityController<MainActivity> ctl = open("gelap");
        MainActivity a = ctl.get();
        RuntimeEnvironment.setQualifiers("+" + PORT);
        ctl.configurationChange(a.getResources().getConfiguration());
        settle(2000);
        Assert.assertSame(a, ctl.get());
        RecyclerView grid = a.findViewById(R.id.rv_anime_grid);
        Assert.assertEquals(4, ((androidx.recyclerview.widget.GridLayoutManager) grid.getLayoutManager()).getSpanCount());
        android.view.View v = a.getWindow().getDecorView();
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(dm.widthPixels, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(dm.heightPixels, android.view.View.MeasureSpec.EXACTLY));
        v.layout(0, 0, dm.widthPixels, dm.heightPixels);
        settle(500);
        shot(a, "tablet-gelap-diputar-beranda");
        ctl.pause().stop().destroy();
    }

    /** Ukuran huruf sistem 130%: tidak ada teks atau tombol yang terpotong di kartu setinggi tetap. */
    @Test
    @Config(qualifiers = LAND, fontScale = 1.3f)
    public void bigText() throws Exception {
        mainScreens("gelap", "-huruf130");
        detail("gelap", "-huruf130");
    }

    @Test @Config(qualifiers = LAND) public void detailDark() throws Exception { detail("gelap", ""); }
    @Test @Config(qualifiers = LAND) public void detailLight() throws Exception { detail("terang", ""); }
    @Test @Config(qualifiers = PORT) public void detailPortrait() throws Exception { detail("gelap", "-tegak"); }

    private void detail(String t, String suffix) throws Exception {
        theme(t);
        Context c = ApplicationProvider.getApplicationContext();
        c.getSharedPreferences("kitsunetv_history", Context.MODE_PRIVATE).edit().putInt("last_ep_black-clover", 58).commit();
        c.getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE).edit()
                .putLong("prog_black-clover_58", 520).putLong("dur_black-clover_58", 1440).commit();
        Intent i = new Intent(c, DetailActivity.class);
        i.putExtra("slug", "black-clover");
        i.putExtra("title", "Black Clover");
        i.putExtra("poster", System.getProperty("poster", "http://127.0.0.1:8767/img/poster_bc.png"));
        i.putExtra("banner", System.getProperty("banner", "http://127.0.0.1:8767/img/banner.png"));
        i.putExtra("type", "TV");
        i.putExtra("eps", "170");
        i.putExtra("score", 7.9);
        i.putExtra("studio", "Studio Pierrot");
        i.putExtra("season", "Fall 2017");
        i.putExtra("status", "finished");
        i.putExtra("genres", "[\"Action\",\"Fantasy\",\"Comedy\"]");
        i.putExtra("synopsis", "Asta lahir tanpa sedikit pun kekuatan sihir di dunia tempat sihir adalah segalanya. Bersama rivalnya, Yuno, ia bertekad menjadi Kaisar Penyihir dan membuktikan bahwa tekad bisa mengalahkan takdir.");
        ActivityController<DetailActivity> ctl = Robolectric.buildActivity(DetailActivity.class, i).setup();
        settle(4000);
        shot(ctl.get(), "tablet-" + t + suffix + "-detail");
        ctl.pause().stop().destroy();
    }

    @Test
    @Config(qualifiers = LAND)
    public void update() throws Exception {
        ActivityController<MainActivity> ctl = open("gelap");
        AppUpdateManager.getInstance().showUpdateDialog(ctl.get(), new JSONObject()
                .put("current_version", "0.1.1").put("latest_version", "0.2.0")
                .put("notes", "• Tata letak tablet: nav rail di kiri dan kisi poster 6 kolom\n• Jadwal menampilkan jam dan status tayang\n• Subtitle Indonesia muncul lebih cepat"));
        settle(800);
        shot(ctl.get(), "tablet-gelap-pembaruan", ShadowDialog.getLatestDialog());
        ctl.pause().stop().destroy();
    }

    // ------------------------------------------------------------------ pemutar

    @Test @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-hdpi") public void playerDark() throws Exception { player("gelap", ""); }
    @Test @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-hdpi") public void playerLight() throws Exception { player("terang", ""); }
    @Test @Config(qualifiers = "sw600dp-w960dp-h600dp-land-hdpi", fontScale = 1.3f) public void playerSmall() throws Exception { player("gelap", "-kecil"); }

    private void player(String t, String suffix) throws Exception {
        theme(t);
        PlayerActivity[] out = new PlayerActivity[1];
        ActivityController<PlayerActivity> ctl = openPlayer(out);
        PlayerActivity a = out[0];
        String p = "tablet-" + t + suffix + "-pemutar";
        androidx.media3.ui.PlayerView pv = a.findViewById(R.id.player_view);
        TabletPlayer tp = (TabletPlayer) field(a, "tabletPlayer");
        Assert.assertEquals("Ep 59 · berikutnya", tp.next.getText().toString());
        Assert.assertEquals("Indonesia", tp.subtitle.getText().toString());
        shot(a, p);
        inside(a, tp.quality, tp.speed, tp.subtitle, tp.episodes, tp.next);

        tp.episodes.performClick();
        settle(600);
        shot(a, p + "-episode");
        a.onBackPressed();
        settle(300);
        Assert.assertFalse("Kembali menutup daftar episode dulu", a.isFinishing());

        call(a, "showTabletStyle");
        settle(800);
        shot(a, p + "-gaya");
        TextView sub = a.findViewById(R.id.tv_subtitles);
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        float base = sub.getTextSize();
        TabletPlayer.StylePanel panel = (TabletPlayer.StylePanel) field(a, "tabletStyle");
        chip(panel, "Ukuran 22sp").performClick();
        chip(panel, "Posisi Tinggi · 58dp").performClick();
        settle(300);
        Assert.assertEquals(sp(dm, 19), base, 0.1f);
        Assert.assertEquals(sp(dm, 22), sub.getTextSize(), 0.1f);
        Assert.assertEquals(Math.round(58 * dm.density), ((android.view.ViewGroup.MarginLayoutParams) sub.getLayoutParams()).bottomMargin);
        Assert.assertTrue(chip(panel, "Ukuran 22sp").isSelected());
        a.onBackPressed();
        settle(500);
        Assert.assertNull("Kembali menutup panel", field(a, "tabletStyle"));
        Assert.assertNull(panel.getParent());
        Assert.assertEquals(0f, sub.getTranslationX(), 0f);
        ctl.pause().stop().destroy();
    }

    /** Diputar ke tegak lalu kembali: susunan HP saat tegak, baris tablet utuh lagi saat mendatar. */
    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-hdpi")
    public void playerRotate() throws Exception {
        theme("gelap");
        PlayerActivity[] out = new PlayerActivity[1];
        ActivityController<PlayerActivity> ctl = openPlayer(out);
        PlayerActivity a = out[0];
        TabletPlayer tp = (TabletPlayer) field(a, "tabletPlayer");
        android.view.View pos = a.findViewById(androidx.media3.ui.R.id.exo_position), gear = a.findViewById(androidx.media3.ui.R.id.exo_settings);
        Assert.assertFalse(gear.isShown());
        turn(ctl, PORT);
        ((androidx.media3.ui.PlayerView) a.findViewById(R.id.player_view)).showController();
        settle(500);
        playing(a);
        measure(a);
        shot(a, "tablet-gelap-tegak-pemutar");
        Assert.assertFalse(tp.next.isShown());
        Assert.assertTrue(gear.isShown());
        Assert.assertFalse(tp.quality.isShown());
        Assert.assertEquals(androidx.media3.ui.R.id.exo_time, ((android.view.View) pos.getParent()).getId());
        call(a, "showTabletStyle");
        settle(800);
        measure(a);
        shot(a, "tablet-gelap-tegak-pemutar-gaya");
        call(a, "closeTabletStyle");
        turn(ctl, "sw800dp-w1280dp-h800dp-land-hdpi");
        ((androidx.media3.ui.PlayerView) a.findViewById(R.id.player_view)).showController();
        settle(500);
        playing(a);
        measure(a);
        shot(a, "tablet-gelap-pemutar-diputar-balik");
        Assert.assertTrue("bilah atas kembali", a.findViewById(R.id.layout_top_bar).isShown());
        Assert.assertTrue(tp.quality.isShown());
        Assert.assertFalse(gear.isShown());
        inside(a, tp.quality, tp.speed, tp.subtitle, tp.episodes, tp.next);
        ctl.pause().stop().destroy();
    }

    /** Ketukan di video memunculkan dan menyembunyikan bilah atas bersama kontrol bawah, dan keduanya bertahan saat dijeda. */
    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-hdpi")
    public void playerTap() throws Exception {
        theme("gelap");
        PlayerActivity[] out = new PlayerActivity[1];
        ActivityController<PlayerActivity> ctl = openPlayer(out);
        PlayerActivity a = out[0];
        androidx.media3.ui.PlayerView pv = a.findViewById(R.id.player_view);
        android.view.View top = a.findViewById(R.id.layout_top_bar);
        pv.hideController();
        settle(3000);
        Assert.assertFalse(top.isShown());
        tap(pv);
        settle(1000);
        Assert.assertTrue("kontrol tampil", pv.isControllerFullyVisible());
        Assert.assertTrue("bilah atas ikut tampil", top.isShown());
        settle(6000);
        Assert.assertEquals("bilah atas sama dengan kontrol", pv.isControllerFullyVisible(), top.isShown());
        if (!pv.isControllerFullyVisible()) { tap(pv); settle(1000); }
        tap(pv);
        settle(3000);
        Assert.assertFalse(pv.isControllerFullyVisible());
        Assert.assertFalse(top.isShown());
        ctl.pause().stop().destroy();
    }

    private static void tap(android.view.View v) {
        long t = android.os.SystemClock.uptimeMillis();
        float x = v.getWidth() * 0.5f, y = v.getHeight() * 0.3f;
        v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0));
        v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 30, android.view.MotionEvent.ACTION_UP, x, y, 0));
    }

    private static void turn(ActivityController<PlayerActivity> ctl, String qualifiers) {
        RuntimeEnvironment.setQualifiers("+" + qualifiers);
        ctl.configurationChange(ctl.get().getResources().getConfiguration());
        settle(500);
        measure(ctl.get());
    }

    private static void measure(PlayerActivity a) {
        android.view.View v = a.getWindow().getDecorView();
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(dm.widthPixels, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(dm.heightPixels, android.view.View.MeasureSpec.EXACTLY));
        v.layout(0, 0, dm.widthPixels, dm.heightPixels);
        settle(500);
    }

    /** Pemutar dengan keadaan seperti sedang menonton; tanpa sumber video, jadi gambar latar dipasang sendiri. */
    private static ActivityController<PlayerActivity> openPlayer(PlayerActivity[] out) throws Exception {
        java.util.ArrayList<Integer> eps = new java.util.ArrayList<>();
        for (int e = 1; e <= 170; e++) eps.add(e);
        Intent i = new Intent(ApplicationProvider.getApplicationContext(), PlayerActivity.class)
                .putExtra("slug", "black-clover").putExtra("title", "Black Clover").putExtra("type", "TV").putExtra("ep", 58)
                .putIntegerArrayListExtra("episode_list", eps);
        ActivityController<PlayerActivity> ctl = Robolectric.buildActivity(PlayerActivity.class, i);
        PlayerActivity a = out[0] = ctl.get();
        set(a, "anipmLaunched", true);
        ctl.setup();
        settle(1500);
        set(a, "activeQuality", "1080p");
        set(a, "activeSubUrl", "x");
        set(a, "activeSource", "hianime");
        a.findViewById(R.id.layout_buffering).setAlpha(0);
        String art = System.getProperty("pemutar");
        if (art != null) {
            android.widget.ImageView iv = new android.widget.ImageView(a);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(android.graphics.BitmapFactory.decodeFile(art));
            ((android.view.ViewGroup) a.findViewById(androidx.media3.ui.R.id.exo_content_frame)).addView(iv);
        }
        call(a, "updateExoButtonStates");
        java.lang.reflect.Method st = PlayerActivity.class.getDeclaredMethod("updateSubStatusText", boolean.class);
        st.setAccessible(true);
        st.invoke(a, true);
        ((androidx.media3.ui.PlayerView) a.findViewById(R.id.player_view)).showController();
        settle(600);
        playing(a);
        return ctl;
    }

    /** Isi kontrol seperti video 23:40 yang diputar sampai 01:12; tanpa ini tombolnya redup karena belum ada video. */
    private static void playing(PlayerActivity a) throws Exception {
        androidx.media3.ui.DefaultTimeBar seek = a.findViewById(androidx.media3.ui.R.id.exo_progress);
        seek.setEnabled(true);
        seek.setDuration(1420000);
        seek.setPosition(72000);
        seek.setBufferedPosition(520000);
        seek.setAdGroupTimesMs(new long[]{42000, 132000, 1330000}, new boolean[3], 3);
        ((TextView) a.findViewById(androidx.media3.ui.R.id.exo_position)).setText("01:12");
        ((TextView) a.findViewById(androidx.media3.ui.R.id.exo_duration)).setText("23:40");
        ((TabletPlayer) field(a, "tabletPlayer")).setSegments(42 / 1420f, 132 / 1420f, 1330 / 1420f, 1);
        for (String b : new String[]{"btnExoPlayPause", "btnExoRew", "btnExoFfwd"}) ((android.view.View) field(a, b)).setAlpha(1);
        ((android.widget.ImageView) field(a, "btnExoPlayPause")).setImageResource(R.drawable.ic_pause);
        android.widget.Button skip = a.findViewById(R.id.btn_skip_op_ed);
        skip.setText("Lewati opening");
        skip.setVisibility(android.view.View.VISIBLE);
        settle(100);
    }

    private static void inside(PlayerActivity a, android.view.View... views) {
        int right = -1, w = a.getWindow().getDecorView().getWidth();
        for (android.view.View v : views) {
            int[] at = new int[2];
            v.getLocationInWindow(at);
            Assert.assertTrue(v.getContentDescription() + " tumpang tindih atau keluar layar", at[0] > right && at[0] + v.getWidth() <= w && v.getWidth() > 0);
            right = at[0] + v.getWidth();
        }
    }

    private static float sp(android.util.DisplayMetrics dm, float v) {
        return android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, v, dm);
    }

    private static android.view.View chip(TabletPlayer.StylePanel p, String name) {
        java.util.ArrayList<android.view.View> found = new java.util.ArrayList<>();
        p.findViewsWithText(found, name, android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        return found.get(0);
    }

    private static void call(Object o, String method) throws Exception {
        java.lang.reflect.Method m = o.getClass().getDeclaredMethod(method);
        m.setAccessible(true);
        m.invoke(o);
    }

    private static void set(Object o, String name, Object value) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, value);
    }
}
