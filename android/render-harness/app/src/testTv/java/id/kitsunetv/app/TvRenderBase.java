package id.kitsunetv.app;

import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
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

    /** Pilihan sumber streaming yang terbuka di dalam Menu. */
    void sumber(String t) throws Exception {
        ActivityController<MainActivity> ctl = open(t, "modern");
        MainActivity a = ctl.get();
        a.findViewById(R.id.btn_toggle_menu).performClick();
        settle(1000);
        android.app.Dialog menu = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        View row = menu.findViewById(R.id.cmd_item_source);
        row.requestFocus();
        row.performClick();
        settle(1000);
        View decor = menu.getWindow().getDecorView();
        android.view.ViewGroup opts = (android.view.ViewGroup) decor.findViewWithTag("source_options");
        System.out.println("SUMBER fokus di pilihan aktif " + (decor.findFocus() == opts.getChildAt(0)));
        System.out.println("SUMBER dialog terakhir masih Menu " + (org.robolectric.shadows.ShadowDialog.getLatestDialog() == menu));
        shot(a, t + "-20-sumber-terbuka", menu);
        opts.getChildAt(1).requestFocus();
        settle(500);
        shot(a, t + "-21-sumber-fokus-turun", menu);
        menu.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK));
        menu.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK));
        settle(500);
        System.out.println("SUMBER Kembali menutup pilihan " + (decor.findViewWithTag("source_options") == null)
                + ", Menu tetap " + menu.isShowing() + ", fokus baris " + (decor.findFocus() == row));
        row.performClick();
        settle(500);
        ((android.view.ViewGroup) decor.findViewWithTag("source_options")).getChildAt(1).performClick();
        settle(1000);
        System.out.println("SUMBER setelah memilih: tertutup " + (decor.findViewWithTag("source_options") == null));
        shot(a, t + "-22-menu-sumber-diganti", menu);
        ctl.pause().stop().destroy();
    }

    void modern(String t) throws Exception {
        ActivityController<MainActivity> ctl = open(t, "modern");
        shot(ctl.get(), t + "-08-modern");
        ctl.pause().stop().destroy();
    }
}
