package id.kitsunetv.app;

import android.content.Context;
import android.content.Intent;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** Layar HP (Figma Phone), gelap dan terang. */
public class PhoneRenderTest extends RenderBase {

    // ------------------------------------------------------------------ layar utama

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void mainDark() throws Exception { mainScreens("gelap"); }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void mainLight() throws Exception { mainScreens("terang"); }

    private void mainScreens(String t) throws Exception {
        theme(t);
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctl.get();
        settle(5000);
        shot(a, t + "-beranda");

        click(a, R.id.btn_tab_musim);
        settle(3000);
        shot(a, t + "-jelajah");

        click(a, R.id.btn_tab_jadwal);
        settle(3000);
        shot(a, t + "-jadwal");

        click(a, R.id.btn_tab_riwayat);
        settle(2000);
        android.widget.TextView[] chips = (android.widget.TextView[]) field(a, "subTabChips");
        chips[0].performClick(); // Favorit
        settle(3000);
        shot(a, t + "-koleksi");

        chips[2].performClick(); // Ditonton
        settle(3000);
        shot(a, t + "-koleksi-ditonton");
        chips[0].performClick();
        settle(3000);

        // Mode pilih: judul 1, 2 dan 4 terpilih
        AnimeAdapter ad = (AnimeAdapter) field(a, "adapter");
        JSONObject first = ad.getItems().get(0);
        java.lang.reflect.Method enter = MainActivity.class.getDeclaredMethod("enterSelectionMode", JSONObject.class);
        enter.setAccessible(true);
        enter.invoke(a, first);
        settle(800);
        RecyclerView rv = a.findViewById(R.id.rv_anime_grid);
        for (int pos : new int[]{1, 3}) {
            RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(pos);
            if (vh != null) vh.itemView.performClick();
            settle(300);
        }
        settle(800);
        shot(a, t + "-koleksi-pilih");
        ctl.pause().stop().destroy();
    }

    /** Tujuh kartu hari muat selebar layar tanpa digeser, juga dengan huruf sistem 130%. */
    @Test
    @Config(qualifiers = "w320dp-h700dp-port-xhdpi", fontScale = 1.3f)
    public void kartuHariHurufBesar() throws Exception {
        theme("terang");
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctl.get();
        settle(5000);
        click(a, R.id.btn_tab_jadwal);
        settle(3000);
        click(a, R.id.btn_day_jumat);
        settle(3000);
        shot(a, "terang-jadwal-huruf130");
        android.widget.TextView jumat = a.findViewById(R.id.btn_day_jumat);
        org.junit.Assert.assertTrue(jumat.isSelected());
        org.junit.Assert.assertEquals(2, jumat.getLineCount());
        org.junit.Assert.assertTrue(((android.view.View) jumat.getParent()).getWidth()
                <= a.findViewById(R.id.layout_schedule_days).getWidth());
        ctl.pause().stop().destroy();
    }

    /** Buka pertama: semua baris katalog habis waktu, kerangka tampil, lalu baris terisi tanpa membuka ulang aplikasi. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void berandaCobaLagiGelap() throws Exception { cobaLagi("gelap"); }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void berandaCobaLagiTerang() throws Exception { cobaLagi("terang"); }

    private void cobaLagi(String t) throws Exception {
        theme(t);
        gagal(100);
        System.setProperty("kosong./api/history", "100");
        System.setProperty("kosong./api/bookmarks", "100");
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctl.get();
        try {
            settle(5000);
            shot(a, t + "-beranda-memuat");
            org.junit.Assert.assertTrue(barisTampil(a).isEmpty());
            gagal(0);
            maju(35000);
            shot(a, t + "-beranda-setelah-coba-lagi");
            org.junit.Assert.assertEquals(java.util.Arrays.asList("Tayang hari ini", "Musim ini", "Masih tayang", "Populer"), barisTampil(a));
            org.junit.Assert.assertTrue(((java.util.List<?>) field(field(a, "tvHome"), "waiting")).isEmpty());
        } finally {
            gagal(0);
            System.clearProperty("kosong./api/history");
            System.clearProperty("kosong./api/bookmarks");
            ctl.pause().stop().destroy();
        }
    }

    /** Baris yang sudah terisi tidak bergeser saat baris di atasnya baru masuk. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void barisTidakBergeser() throws Exception {
        theme("gelap");
        System.setProperty("gagal./api/schedule", "100");
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctl.get();
        try {
            settle(5000);
            org.junit.Assert.assertTrue(barisTampil(a).contains("Musim ini"));
            org.junit.Assert.assertFalse(barisTampil(a).contains("Tayang hari ini"));
            shot(a, "gelap-beranda-sebagian");
            int before = atasBaris(a, "Musim ini");
            gagal(0);
            maju(35000);
            org.junit.Assert.assertTrue(barisTampil(a).contains("Tayang hari ini"));
            shot(a, "gelap-beranda-sebagian-terisi");
            org.junit.Assert.assertEquals(before, atasBaris(a, "Musim ini"));
        } finally {
            gagal(0);
            ctl.pause().stop().destroy();
        }
    }

    /** Jadwal kosong karena sumbernya gagal dicoba lagi; memuat setelah layar ditutup tidak membuat aplikasi berhenti. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void berandaKosongDanDitutup() throws Exception {
        theme("gelap");
        System.setProperty("kosong./api/schedule", "1");
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctl.get();
        settle(3000);
        maju(4000);
        org.junit.Assert.assertTrue(barisTampil(a).contains("Tayang hari ini"));
        ctl.pause().stop().destroy();
        ((TvHomeRows) field(a, "tvHome")).load(false);
    }

    /** Kartu sorotan mengikuti jari satu banding satu, kartu sebelah sudah terisi, lalu berhenti pas satu halaman. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void heroSwipe() throws Exception {
        theme("gelap");
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctl.get();
        settle(5000);
        RecyclerView rv = a.findViewById(R.id.rv_hero_pager);
        View first = pageAt(rv, 0);
        String title = titleOf(first), next = titleOf(pageAt(rv, 1));
        org.junit.Assert.assertNotEquals(title, next);
        int start = first.getLeft(), y = rv.getHeight() / 3, x = rv.getWidth() - 40;
        long t = android.os.SystemClock.uptimeMillis();
        touch(rv, t, 0, android.view.MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= 10; i++) touch(rv, t, i * 16, android.view.MotionEvent.ACTION_MOVE, x - 30 * i, y);
        int at = first.getLeft();
        touch(rv, t, 176, android.view.MotionEvent.ACTION_MOVE, x - 400, y);
        org.junit.Assert.assertEquals("ikut jari 1:1", 100, at - first.getLeft());
        org.junit.Assert.assertTrue(start - at > 200);
        shot(a, "gelap-beranda-geser");
        touch(rv, t, 192, android.view.MotionEvent.ACTION_MOVE, x - 440, y);
        touch(rv, t, 200, android.view.MotionEvent.ACTION_UP, x - 440, y);
        settle(1500);
        org.junit.Assert.assertEquals(next, titleOf(pageAt(rv, 0)));
        org.junit.Assert.assertEquals(start, pageAt(rv, 0).getLeft());
        shot(a, "gelap-beranda-sesudah-geser");
        ctl.pause().stop().destroy();
    }

    private static void touch(View v, long down, long after, int action, float x, float y) {
        android.view.MotionEvent e = android.view.MotionEvent.obtain(down, down + after, action, x, y, 0);
        v.dispatchTouchEvent(e);
        e.recycle();
    }

    /** Halaman yang tampil (0) atau tetangganya. */
    private static View pageAt(RecyclerView rv, int offset) {
        View mid = rv.findChildViewUnder(rv.getWidth() / 2f, rv.getHeight() / 2f);
        return rv.findViewHolderForAdapterPosition(rv.getChildAdapterPosition(mid) + offset).itemView;
    }

    private static String titleOf(View page) {
        return ((android.widget.TextView) page.findViewById(R.id.tv_hero_title)).getText().toString();
    }

    // ------------------------------------------------------------------ detail

    @Test
    @Config(qualifiers = "w360dp-h1400dp-port-xhdpi")
    public void detailDark() throws Exception { detail("gelap"); }

    @Test
    @Config(qualifiers = "w360dp-h1400dp-port-xhdpi")
    public void detailLight() throws Exception { detail("terang"); }

    private void detail(String t) throws Exception {
        theme(t);
        Context c = ApplicationProvider.getApplicationContext();
        c.getSharedPreferences("kitsunetv_history", Context.MODE_PRIVATE).edit().putInt("last_ep_black-clover", 58).commit();
        c.getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE).edit()
                .putLong("prog_black-clover_58", 520).putLong("dur_black-clover_58", 1440).commit();
        Intent i = new Intent(c, DetailActivity.class);
        i.putExtra("slug", "black-clover");
        i.putExtra("title", "Black Clover");
        i.putExtra("poster", "http://127.0.0.1:8767/img/poster_bc.png");
        i.putExtra("banner", "http://127.0.0.1:8767/img/banner.png");
        i.putExtra("type", "TV");
        i.putExtra("eps", "170");
        i.putExtra("score", 7.9);
        i.putExtra("studio", "Studio Pierrot");
        i.putExtra("season", "Fall 2017");
        i.putExtra("status", "finished");
        i.putExtra("genres", "[\"Action\",\"Fantasy\",\"Comedy\"]");
        i.putExtra("synopsis", "Asta lahir tanpa sedikit pun kekuatan sihir di dunia tempat sihir adalah segalanya. Bersama rivalnya, Yuno, ia bertekad menjadi Kaisar Penyihir dan membuktikan bahwa tekad bisa mengalahkan takdir.");
        ActivityController<DetailActivity> ctl = Robolectric.buildActivity(DetailActivity.class, i).setup();
        settle(5000);
        shot(ctl.get(), t + "-detail");
        ctl.pause().stop().destroy();
    }

    // ------------------------------------------------------------------ dialog pembaruan

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void updateDark() throws Exception { update("gelap"); }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void updateLight() throws Exception { update("terang"); }

    private void update(String t) throws Exception {
        theme(t);
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        settle(5000);
        JSONObject d = new JSONObject()
                .put("current_version", "3.1.0")
                .put("latest_version", "4.0.0")
                .put("notes", "• Tampilan HP baru mengikuti desain KitsuneTV\n"
                        + "• Koleksi punya segmen Ditonton\n"
                        + "• Player landscape lebih ringkas\n"
                        + "• AI Fansub memakai track Inggris pilihan\n"
                        + "• Perbaikan sumber video dan subtitle");
        AppUpdateManager.getInstance().showUpdateDialog(ctl.get(), d);
        settle(800);
        shot(ctl.get(), t + "-dialog-pembaruan", org.robolectric.shadows.ShadowDialog.getLatestDialog());
        ctl.pause().stop().destroy();
    }

    // ------------------------------------------------------------------ dialog Menu

    @Test
    @Config(qualifiers = "w360dp-h1400dp-port-xhdpi")
    public void dialogsDark() throws Exception { dialogs("gelap"); }

    @Test
    @Config(qualifiers = "w360dp-h1400dp-port-xhdpi")
    public void dialogsLight() throws Exception { dialogs("terang"); }

    private void dialogs(String t) throws Exception {
        theme(t);
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        settle(3000);
        String[][] all = {{"showCatalogFilterDialog", "filter-katalog"}, {"showAiSettingsDialog", "pengaturan-ai"},
                {"showTranslateLogsDialog", "log-translasi"}};
        for (String[] d : all) {
            java.lang.reflect.Method m = MainActivity.class.getDeclaredMethod(d[0]);
            m.setAccessible(true);
            m.invoke(ctl.get());
            settle(1000);
            android.app.Dialog dlg = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            shot(ctl.get(), t + "-dialog-" + d[1], dlg);
            dlg.dismiss();
        }
        java.lang.reflect.Method menuMethod = MainActivity.class.getDeclaredMethod("showCommandHelpDialog");
        menuMethod.setAccessible(true);
        menuMethod.invoke(ctl.get());
        settle(1000);
        android.app.Dialog menu = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        android.view.View chips = menu.getWindow().getDecorView().findViewWithTag("source_chips");
        ((android.widget.ScrollView) chips.getParent().getParent()).scrollTo(0, chips.getTop());
        settle(300);
        shot(ctl.get(), t + "-dialog-menu-sumber", menu);
        menu.dismiss();
        ctl.pause().stop().destroy();
    }

    // ------------------------------------------------------------------ player landscape

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    public void playerDark() throws Exception { player("gelap"); }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    public void playerLight() throws Exception { player("terang"); }

    private void player(String t) throws Exception {
        theme(t);
        Context c = ApplicationProvider.getApplicationContext();
        Intent i = new Intent(c, PlayerActivity.class);
        i.putExtra("slug", "black-clover");
        i.putExtra("title", "Black Clover");
        i.putExtra("poster", "http://127.0.0.1:8767/img/poster_bc.png");
        i.putExtra("type", "TV");
        i.putExtra("ep", 58);
        ActivityController<PlayerActivity> ctl = Robolectric.buildActivity(PlayerActivity.class, i).setup();
        settle(1500);
        PlayerActivity a = ctl.get();
        ((androidx.media3.ui.PlayerView) a.findViewById(R.id.player_view)).showController();
        settle(500);
        for (int id : new int[]{R.id.layout_top_bar, R.id.layout_buffering, R.id.layout_player_clock})
            System.out.println("VIS " + a.getResources().getResourceEntryName(id) + " " + a.findViewById(id).getVisibility());
        shot(a, t + "-player-landscape");
        ctl.pause().stop().destroy();
    }
}
