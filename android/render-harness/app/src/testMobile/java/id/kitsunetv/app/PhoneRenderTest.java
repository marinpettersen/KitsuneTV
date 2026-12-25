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
