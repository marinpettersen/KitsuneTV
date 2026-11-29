package id.tatap.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.TypedArray;

/**
 * Palet tema aplikasi: mode AMOLED (latar hitam pekat) dan warna aksen.
 * Warna di XML memakai ?attr/kit* lewat res/color/*.xml; warna yang diset dari Java memakai
 * nilai di sini. Panggil {@link #apply(Activity)} sebelum setContentView di setiap Activity.
 */
final class Palette {
    static final String PREFS = "tatap_player_prefs";
    static final String KEY_AMOLED = "pref_amoled";
    static final String KEY_ACCENT = "pref_accent";

    /** {kunci, label, style overlay} — urutan siklus di Menu. */
    static final String[] ACCENT_KEYS = {"amber", "putih", "sakura", "biru", "hijau", "ungu"};
    static final String[] ACCENT_LABELS = {"Amber", "Putih", "Sakura", "Biru", "Hijau", "Ungu"};
    private static final int[] ACCENT_STYLES = {R.style.Accent_Amber, R.style.Accent_Putih, R.style.Accent_Sakura,
            R.style.Accent_Biru, R.style.Accent_Hijau, R.style.Accent_Ungu};

    static int accent = 0xFFE8A25C;
    static int bgRoot = 0xFF101012;
    static int surface = 0xFF17171A;
    static int surfaceElevated = 0xFF1E1E22;
    static int border = 0xFF2A2A2F;

    private Palette() {}

    static void apply(Activity a) {
        SharedPreferences sp = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        a.setTheme(sp.getBoolean(KEY_AMOLED, false) ? R.style.Theme_Tatap_Amoled : R.style.Theme_Tatap);
        a.getTheme().applyStyle(ACCENT_STYLES[accentIndex(sp)], true);
        TypedArray t = a.getTheme().obtainStyledAttributes(new int[]{
                R.attr.kitAccent, R.attr.kitBgRoot, R.attr.kitSurface, R.attr.kitSurfaceElevated, R.attr.kitBorder});
        accent = t.getColor(0, accent);
        bgRoot = t.getColor(1, bgRoot);
        surface = t.getColor(2, surface);
        surfaceElevated = t.getColor(3, surfaceElevated);
        border = t.getColor(4, border);
        t.recycle();
    }

    static int accentIndex(SharedPreferences sp) {
        String k = sp.getString(KEY_ACCENT, "amber");
        for (int i = 0; i < ACCENT_KEYS.length; i++) if (ACCENT_KEYS[i].equals(k)) return i;
        return 0;
    }

    static int accentAlpha(int alpha) {
        return (accent & 0x00FFFFFF) | (alpha << 24);
    }
}
