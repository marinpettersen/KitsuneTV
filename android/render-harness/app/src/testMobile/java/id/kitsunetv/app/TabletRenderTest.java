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
}
