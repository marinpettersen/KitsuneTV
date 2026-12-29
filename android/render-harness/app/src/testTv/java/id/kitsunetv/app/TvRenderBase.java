package id.kitsunetv.app;

import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;

/** Beranda TV: render dan uji fokus D-pad, gelap dan terang. */
public abstract class TvRenderBase extends RenderBase {

    static String dp(Activity a, View v) {
        int[] p = new int[2];
        v.getLocationInWindow(p);
        float d = a.getResources().getDisplayMetrics().density;
        android.graphics.Rect r = new android.graphics.Rect();
        boolean vis = v.getGlobalVisibleRect(r);
        return String.format(java.util.Locale.US, "x=%.0f y=%.0f w=%.0f h=%.0f terlihat=%s", p[0] / d, p[1] / d,
                v.getWidth() / d, v.getHeight() / d, vis ? Math.round(r.width() / d) + "x" + Math.round(r.height() / d) : "tidak");
    }

    static String focusName(Activity a) throws Exception {
        View f = a.getWindow().getDecorView().findFocus();
        shadowOf(a).setCurrentFocus(f); // shadow Robolectric tidak mengikuti fokus asli
        if (f == null) return "TIDAK ADA FOKUS";
        TvHomeRows h = (TvHomeRows) field(a, "tvHome");
        Object[] cards = (Object[]) field(h, "bentoCards");
        String[] n = {"besar", "kiri-atas", "kanan-atas", "kiri-bawah", "kanan-bawah"};
        for (int i = 0; i < 5; i++)
            if (cards[i] != null && ((RecyclerView.ViewHolder) cards[i]).itemView == f) return "BENTO " + n[i];
        java.lang.reflect.Method m = TvHomeRows.class.getDeclaredMethod("positionOf", View.class);
        m.setAccessible(true);
        int[] pos = (int[]) m.invoke(h, f);
        android.widget.TextView t = f.findViewById(R.id.tv_title);
        if (pos != null) {
            Object row = ((java.util.List<?>) field(h, "shown")).get(pos[0]);
            return "BARIS " + field(row, "title") + " kolom " + pos[1] + " (" + (t == null ? "?" : t.getText()) + ")";
        }
        return (f.getId() == View.NO_ID ? f.getClass().getSimpleName() : a.getResources().getResourceEntryName(f.getId()))
                + (f instanceof android.widget.TextView ? " \"" + ((android.widget.TextView) f).getText() + "\"" : "");
    }

    static void key(Activity a, String label, int kc, String want) throws Exception {
        String from = focusName(a);
        boolean used = a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, kc));
        if (!used) {
            // Di perangkat, ViewRootImpl mencari fokus berikutnya bila aplikasi tidak memakai tombolnya.
            int dir = kc == U ? View.FOCUS_UP : kc == D ? View.FOCUS_DOWN : kc == L ? View.FOCUS_LEFT : View.FOCUS_RIGHT;
            View f = a.getWindow().getDecorView().findFocus(), n = f == null ? null : f.focusSearch(dir);
            if (n != null) n.requestFocus(dir);
            label += " (bawaan)";
        }
        a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, kc));
        settle(400);
        String to = focusName(a);
        System.out.println((to.startsWith(want) ? "OK    " : "BEDA  ") + from + " --" + label + "--> " + to
                + (to.startsWith(want) ? "" : "   [harap " + want + "]"));
    }

    static void bounds(Activity a, String when) throws Exception {
        TvHomeRows h = (TvHomeRows) field(a, "tvHome");
        System.out.println("UKURAN " + when);
        View bar = (View) field(a, "layoutTvSidebar");
        System.out.println("  bar atas: " + dp(a, bar));
        Object[] cards = (Object[]) field(h, "bentoCards");
        for (int i = 0; i < 5; i++) if (cards[i] != null) System.out.println("  bento " + i + ": " + dp(a, ((RecyclerView.ViewHolder) cards[i]).itemView));
        RecyclerView rv = (RecyclerView) field(h, "rv");
        System.out.println("  rv: " + dp(a, rv));
        for (int i = 0; i < rv.getChildCount(); i++) {
            Object vh = rv.getChildViewHolder(rv.getChildAt(i));
            System.out.println("  judul \"" + ((android.widget.TextView) field(vh, "title")).getText() + "\": " + dp(a, (View) field(vh, "title")));
            RecyclerView items = (RecyclerView) field(vh, "items");
            for (int k = 0; k < Math.min(5, items.getChildCount()); k++) System.out.println("    kartu " + k + ": " + dp(a, items.getChildAt(k)));
        }
    }

    static final int U = android.view.KeyEvent.KEYCODE_DPAD_UP, D = android.view.KeyEvent.KEYCODE_DPAD_DOWN,
            L = android.view.KeyEvent.KEYCODE_DPAD_LEFT, R_ = android.view.KeyEvent.KEYCODE_DPAD_RIGHT;

    static ActivityController<MainActivity> open(String t, String layout) {
        theme(t);
        ApplicationProvider.getApplicationContext().getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE)
                .edit().putString("pref_tv_home_layout", layout).commit();
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        View dv = c.get().getWindow().getDecorView();
        dv.getViewTreeObserver().addOnGlobalFocusChangeListener((o, n) -> shadowOf(c.get()).setCurrentFocus(n));
        shadowOf(c.get()).setCurrentFocus(dv.findFocus());
        settle(5000);
        return c;
    }

    void grid(String t) throws Exception {
        ActivityController<MainActivity> ctl = open(t, "grid");
        MainActivity a = ctl.get();
        System.out.println("FOKUS AWAL " + focusName(a) + " isTv=" + TvFocusHelper.isTv(a) + " touch=" + a.getWindow().getDecorView().isInTouchMode());
        shot(a, t + "-01-grid-awal");
        java.lang.reflect.Method m = MainActivity.class.getDeclaredMethod("getActiveTabButton");
        m.setAccessible(true);
        ((View) m.invoke(a)).requestFocus();
        settle(300);
        key(a, "Bawah", D, "BENTO besar");
        shot(a, t + "-02-kartu-besar");
        bounds(a, "kartu besar difokus");
        key(a, "Kanan", R_, "BENTO kiri-atas");
        shot(a, t + "-03-kartu-kecil");
        key(a, "Kanan", R_, "BENTO kanan-atas");
        key(a, "Kanan", R_, "BENTO kanan-atas");
        key(a, "Bawah", D, "BENTO kanan-bawah");
        key(a, "Kiri", L, "BENTO kiri-bawah");
        key(a, "Atas", U, "BENTO kiri-atas");
        key(a, "Kiri", L, "BENTO besar");
        key(a, "Kanan", R_, "BENTO kiri-atas");
        key(a, "Bawah", D, "BENTO kiri-bawah");
        key(a, "Bawah", D, "BARIS Lanjutkan menonton kolom 2");
        key(a, "Atas", U, "BENTO kiri-bawah");
        key(a, "Kiri", L, "BENTO besar");
        key(a, "Bawah", D, "BARIS Lanjutkan menonton kolom 0");
        shot(a, t + "-04-lanjutkan-menonton");
        bounds(a, "Lanjutkan menonton difokus");
        key(a, "Bawah", D, "BARIS");
        key(a, "Bawah", D, "BARIS");
        shot(a, t + "-05-dua-baris-ke-bawah");
        bounds(a, "dua baris ke bawah");
        for (int i = 0; i < 4; i++) key(a, "Kanan", R_, "BARIS");
        shot(a, t + "-06-baris-digeser");
        key(a, "Atas", U, "BARIS");
        key(a, "Atas", U, "BARIS Lanjutkan menonton");
        key(a, "Atas", U, "BENTO");
        shot(a, t + "-07-kembali-ke-bento");
        key(a, "Atas", U, "btn_tab_beranda");
        ((TvHomeRows) field(a, "tvHome")).setLayoutMode("modern");
        settle(1500);
        shot(a, t + "-09-modern-setelah-grid");
        ctl.pause().stop().destroy();
    }

    /** Buka pertama dengan katalog habis waktu: kerangka tidak bisa difokus, fokus tidak pindah saat baris masuk. */
    void cobaLagi(String t) throws Exception {
        for (String layout : new String[]{"modern", "grid", "klasik"}) {
            gagal(100);
            ActivityController<MainActivity> ctl = open(t, layout);
            MainActivity a = ctl.get();
            shot(a, t + "-13-memuat-" + layout);
            System.out.println("FOKUS MEMUAT " + focusName(a));
            key(a, "Bawah", D, "");
            key(a, "Bawah", D, "");
            key(a, "Bawah", D, "");
            String before = focusName(a);
            org.junit.Assert.assertFalse("fokus di kerangka: " + before, before.startsWith("RecyclerView") || before.startsWith("rv_"));
            gagal(0);
            maju(35000);
            String after = focusName(a);
            System.out.println("FOKUS SETELAH " + after);
            org.junit.Assert.assertEquals(6, barisTampil(a).size());
            org.junit.Assert.assertEquals(before.replaceAll(" kolom.*", ""), after.replaceAll(" kolom.*", ""));
            shot(a, t + "-14-setelah-coba-lagi-" + layout);
            ctl.pause().stop().destroy();
        }
    }

    /** Jadwal terlambat: remote melewati kerangkanya, dan kartu yang difokus tidak berpindah saat jadwal masuk. */
    void sebagian(String t) throws Exception {
        for (String layout : new String[]{"modern", "grid", "klasik"}) {
            System.setProperty("gagal./api/schedule", "100");
            ActivityController<MainActivity> ctl = open(t, layout);
            MainActivity a = ctl.get();
            try {
                for (int i = 0; i < 8 && !focusName(a).startsWith("BARIS Musim ini"); i++) key(a, "Bawah", D, "");
                shot(a, t + "-17-sebagian-" + layout);
                org.junit.Assert.assertTrue(focusName(a), focusName(a).startsWith("BARIS Musim ini"));
                String before = focusName(a);
                int top = atasBaris(a, "Musim ini");
                gagal(0);
                maju(35000);
                org.junit.Assert.assertTrue(barisTampil(a).contains("Tayang hari ini"));
                org.junit.Assert.assertEquals(before, focusName(a));
                org.junit.Assert.assertEquals(top, atasBaris(a, "Musim ini"));
                key(a, "Atas", U, "BARIS Tayang hari ini");
                org.junit.Assert.assertTrue(focusName(a), focusName(a).startsWith("BARIS Tayang hari ini"));
                shot(a, t + "-18-sebagian-terisi-" + layout);
            } finally {
                gagal(0);
                ctl.pause().stop().destroy();
            }
        }
    }

    /** Pemasangan baru: belum ada riwayat atau favorit, jadi awalnya hanya ada kerangka. Remote tetap bisa dipakai. */
    void pasangBaru(String t) throws Exception {
        for (String layout : new String[]{"modern", "grid"}) {
            gagal(100);
            System.setProperty("kosong./api/history", "100");
            System.setProperty("kosong./api/bookmarks", "100");
            try {
                ActivityController<MainActivity> ctl = open(t, layout);
                MainActivity a = ctl.get();
                shot(a, t + "-15-pasang-baru-" + layout);
                for (int k : new int[]{D, D, R_, L, U}) {
                    key(a, "tombol " + k, k, "");
                    String f = focusName(a);
                    org.junit.Assert.assertFalse("fokus di kerangka: " + f, f.startsWith("RecyclerView") || f.startsWith("rv_") || f.startsWith("TIDAK"));
                }
                gagal(0);
                maju(35000);
                org.junit.Assert.assertEquals(4, barisTampil(a).size());
                a.findViewById(R.id.btn_tab_beranda).requestFocus();
                key(a, "Bawah", D, layout.equals("grid") ? "BENTO besar" : "btn_hero_play");
                key(a, "Bawah", D, "BARIS");
                shot(a, t + "-16-pasang-baru-terisi-" + layout);
                ctl.pause().stop().destroy();
            } finally {
                gagal(0);
                System.clearProperty("kosong./api/history");
                System.clearProperty("kosong./api/bookmarks");
            }
        }
    }

    /** Bingkai fokus di menu atas dan di kartu Jelajah. */
    void bingkai(String t) throws Exception {
        ActivityController<MainActivity> ctl = open(t, "modern");
        MainActivity a = ctl.get();
        a.findViewById(R.id.btn_tab_beranda).requestFocus();
        settle(500);
        shot(a, t + "-10-fokus-tab-beranda");
        a.findViewById(R.id.btn_toggle_menu).requestFocus();
        settle(500);
        shot(a, t + "-11-fokus-menu");
        a.findViewById(R.id.btn_tab_katalog).requestFocus();
        a.findViewById(R.id.btn_tab_katalog).performClick();
        settle(3000);
        RecyclerView grid = a.findViewById(R.id.rv_anime_grid);
        grid.getChildAt(1).requestFocus();
        settle(500);
        System.out.println("JELAJAH fokus " + focusName(a));
        shot(a, t + "-12-jelajah-kartu-dipilih");
        for (int i = 0; i < 3; i++) key(a, "Bawah", D, "");
        for (int i = 0; i < 3; i++) key(a, "Atas", U, "");
        System.out.println("JELAJAH naik lagi " + focusName(a));
        shot(a, t + "-15-jelajah-naik-lagi");
        a.findViewById(R.id.btn_toggle_menu).performClick();
        settle(1000);
        android.app.Dialog menu = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        menu.findViewById(R.id.cmd_item_source).requestFocus();
        settle(500);
        shot(a, t + "-16-menu-baris-dipilih", menu);
        ctl.pause().stop().destroy();
    }

    /** Pilihan sumber streaming: tombol sejajar di dalam Menu. */
    void sumber(String t) throws Exception {
        ActivityController<MainActivity> ctl = open(t, "modern");
        MainActivity a = ctl.get();
        a.findViewById(R.id.btn_toggle_menu).performClick();
        settle(1000);
        android.app.Dialog menu = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        View decor = menu.getWindow().getDecorView();
        menu.findViewById(R.id.cmd_item_tvmenu).requestFocus();
        settle(300);
        View n = decor.findFocus().focusSearch(View.FOCUS_DOWN);
        n.requestFocus(View.FOCUS_DOWN);
        settle(500);
        System.out.println("SUMBER turun mendarat di yang dipakai " + "hianime".equals(decor.findFocus().getTag()));
        shot(a, t + "-20-sumber-dipakai-fokus", menu);
        decor.findViewWithTag("otakudesu").requestFocus();
        settle(500);
        shot(a, t + "-21-sumber-fokus-geser", menu);
        decor.findViewWithTag("otakudesu").performClick();
        settle(1000);
        System.out.println("SUMBER dipilih " + decor.findViewWithTag("otakudesu").isSelected()
                + ", fokus tetap " + (decor.findFocus() == decor.findViewWithTag("otakudesu")));
        shot(a, t + "-22-sumber-diganti", menu);
        View down = decor.findFocus().focusSearch(View.FOCUS_DOWN);
        System.out.println("SUMBER turun ke " + (down != null && down.getId() == R.id.cmd_item_ai));
        down.requestFocus(View.FOCUS_DOWN);
        View up = down.focusSearch(View.FOCUS_UP);
        System.out.println("SUMBER naik kembali ke yang dipakai " + (up != null && "otakudesu".equals(up.getTag())));
        View last = decor.findViewWithTag("anipm");
        last.requestFocus();
        View right = last.focusSearch(View.FOCUS_RIGHT);
        System.out.println("SUMBER kanan berhenti di ujung " + (right == null || right == last));
        ctl.pause().stop().destroy();
    }

    void modern(String t) throws Exception {
        ActivityController<MainActivity> ctl = open(t, "modern");
        shot(ctl.get(), t + "-08-modern");
        ctl.pause().stop().destroy();
    }

    /** Detail TV: Bawah/Atas berpindah satu baris, tidak melompati musim dan episode. */
    void detailFocus() throws Exception {
        theme("gelap");
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        Intent i = new Intent(ApplicationProvider.getApplicationContext(), DetailActivity.class)
                .putExtra("slug", "black-clover").putExtra("title", "Black Clover").putExtra("eps", "170");
        ActivityController<DetailActivity> ctl = Robolectric.buildActivity(DetailActivity.class, i).setup();
        settle(5000);
        DetailActivity a = ctl.get();
        org.junit.Assert.assertTrue(a.findViewById(R.id.rv_detail_similar).isShown());
        String[] rows = {"btn_quick_play", "rv_detail_seasons", "btn_sort_order", "rv_episodes", "rv_detail_similar"};
        a.findViewById(R.id.btn_quick_play).requestFocus();
        java.util.List<String> got = new java.util.ArrayList<>(), want = new java.util.ArrayList<>();
        for (String r : rows) if (a.findViewById(a.getResources().getIdentifier(r, "id", a.getPackageName())).isShown()) want.add(r);
        for (int n = want.size() - 2; n >= 0; n--) want.add(want.get(n));
        got.add(rowOf(a, rows));
        for (int n = 1; n < want.size(); n++) {
            int kc = n <= want.size() / 2 ? D : U;
            shadowOf(a).setCurrentFocus(a.getWindow().getDecorView().findFocus());
            if (!a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, kc))) {
                int dir = kc == U ? View.FOCUS_UP : View.FOCUS_DOWN;
                View f = a.getWindow().getDecorView().findFocus(), next = f == null ? null : f.focusSearch(dir);
                if (next != null) next.requestFocus(dir);
            }
            settle(400);
            got.add(rowOf(a, rows));
        }
        ctl.pause().stop().destroy();
        System.out.println("    SHOT fokus " + got);
        org.junit.Assert.assertEquals(want, got);
    }

    private static String rowOf(Activity a, String[] rows) {
        for (View v = a.getWindow().getDecorView().findFocus(); v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null)
            for (String r : rows) if (v.getId() == a.getResources().getIdentifier(r, "id", a.getPackageName())) return r;
        return "lain";
    }

    /** Detail TV dengan tiga sumber gambar: latar HD 16:9, banner lebar AniList, dan poster saja. */
    void detail(String t) throws Exception {
        theme(t);
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        String img = "http://127.0.0.1:8767/img/";
        for (String art : new String[]{"hd", "banner", "poster"}) {
            System.setProperty("backdrop.kini", art.equals("hd") ? System.getProperty("backdrop", img + "bd_detail.png") : "");
            Intent i = new Intent(ApplicationProvider.getApplicationContext(), DetailActivity.class)
                    .putExtra("slug", "black-clover").putExtra("title", "Black Clover")
                    .putExtra("poster", System.getProperty("poster", img + "poster_bc.png"))
                    .putExtra("type", "TV").putExtra("eps", "170").putExtra("score", 7.9)
                    .putExtra("studio", "Studio Pierrot").putExtra("season", "Fall 2017").putExtra("status", "finished")
                    .putExtra("genres", "[\"Action\",\"Fantasy\",\"Comedy\"]")
                    .putExtra("synopsis", "Asta lahir tanpa sedikit pun kekuatan sihir di dunia tempat sihir adalah segalanya. "
                            + "Bersama rivalnya, Yuno, ia bertekad menjadi Kaisar Penyihir dan membuktikan bahwa tekad bisa mengalahkan takdir.");
            if (!art.equals("poster")) i.putExtra("banner", System.getProperty("banner", img + "bl_detail.png"));
            ActivityController<DetailActivity> ctl = Robolectric.buildActivity(DetailActivity.class, i).setup();
            settle(5000);
            shot(ctl.get(), t + "-10-detail-" + art);
            RecyclerView similar = ctl.get().findViewById(R.id.rv_detail_similar);
            if (art.equals("hd") && similar.getChildCount() > 0) {
                similar.getChildAt(0).requestFocus();
                settle(800);
                shot(ctl.get(), t + "-11-detail-mirip");
            }
            ctl.pause().stop().destroy();
        }
    }
}
