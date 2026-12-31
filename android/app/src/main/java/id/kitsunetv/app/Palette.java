package id.kitsunetv.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.TypedArray;

/**
 * Palet tema aplikasi: Tema (Gelap / Terang / AMOLED) dan warna aksen.
 * Warna di XML memakai ?attr/kit* lewat res/color/*.xml; warna yang diset dari Java memakai
 * nilai di sini. Panggil {@link #apply(Activity)} sebelum setContentView di setiap Activity, dan
 * {@link #load(Activity)} di onResume: nilai statis ini dipakai bersama, sementara Player selalu
 * gelap, jadi setelah kembali dari Player nilainya harus dibaca ulang dari tema Activity itu.
 */
final class Palette {
    static final String PREFS = "kitsunetv_player_prefs";
    /** Lama: boolean AMOLED. Tetap dibaca untuk migrasi ke {@link #KEY_THEME}. */
    static final String KEY_AMOLED = "pref_amoled";
    static final String KEY_THEME = "pref_theme";
    static final String KEY_ACCENT = "pref_accent";

    /** Urutan siklus Tema di Menu. */
    static final String[] THEME_KEYS = {"gelap", "terang", "amoled"};
    static final String[] THEME_LABELS = {"Gelap", "Terang", "AMOLED"};

    /** {kunci, label, style overlay} — urutan siklus di Menu. */
    static final String[] ACCENT_KEYS = {"amber", "putih", "sakura", "biru", "hijau", "ungu"};
    static final String[] ACCENT_LABELS = {"Amber", "Putih", "Sakura", "Biru", "Hijau", "Ungu"};
    private static final int[] ACCENT_STYLES = {R.style.Accent_Amber, R.style.Accent_Putih, R.style.Accent_Sakura,
            R.style.Accent_Biru, R.style.Accent_Hijau, R.style.Accent_Ungu};
    private static final int[] ACCENT_STYLES_LIGHT = {R.style.Accent_Amber_Light, R.style.Accent_Putih_Light,
            R.style.Accent_Sakura_Light, R.style.Accent_Biru_Light, R.style.Accent_Hijau_Light, R.style.Accent_Ungu_Light};

    static boolean light = false;
    static int accent = 0xFFE8A25C;
    /** Aksen untuk teks dan ikon: lebih gelap dari {@link #accent} di tema Terang supaya terbaca. */
    static int accentText = 0xFFE8A25C;
    static int bgRoot = 0xFF101012;
    static int surface = 0xFF17171A;
    static int surfaceElevated = 0xFF1E1E22;
    static int border = 0xFF2A2A2F;
    static int text = 0xFFF2F0EC;
    static int textSecondary = 0xFFD6D3CD;
    static int textMuted = 0xFF8E8B86;
    static int textHint = 0xFF888580;
    static int success = 0xFF6FBF8A;
    static int warning = 0xFFD9B25C;
    static int danger = 0xFFE0645C;
    static int onAccent = 0xFF101012;
    /** Kaca tipis (isi tombol tak terfokus di atas hero/latar). */
    static int glass = 0x26FFFFFF;
    static int glassStroke = 0x33FFFFFF;

    /** Teks di atas gambar/scrim gelap: tidak ikut tema. */
    static final int IMG_TEXT = 0xFFF2F0EC;
    static final int IMG_TEXT_MUTED = 0xFFB5B1AA;

    private Palette() {}

    static void apply(Activity a) {
        apply(a, false);
    }

    /** forceDark: Player tetap gelap di tema Terang (AMOLED tetap AMOLED). */
    static void apply(Activity a, boolean forceDark) {
        SharedPreferences sp = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String theme = themeKey(sp);
        boolean isLight = "terang".equals(theme) && !forceDark;
        int style = isLight ? R.style.Theme_KitsuneTV_Light
                : "amoled".equals(theme) ? R.style.Theme_KitsuneTV_Amoled : R.style.Theme_KitsuneTV;
        a.setTheme(style);
        int idx = accentIndex(sp);
        a.getTheme().applyStyle(isLight ? ACCENT_STYLES_LIGHT[idx] : ACCENT_STYLES[idx], true);
        load(a);
    }

    /**
     * Ganti tema Activity yang sudah berjalan tanpa setTheme (dipakai Player: sheet TV ikut mode
     * Terang selama terbuka, lalu kembali gelap). Hanya View/Dialog yang dibuat setelahnya yang ikut.
     */
    static void restyle(Activity a, boolean light) {
        SharedPreferences sp = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int idx = accentIndex(sp);
        a.getTheme().applyStyle(light ? R.style.Theme_KitsuneTV_Light
                : "amoled".equals(themeKey(sp)) ? R.style.Theme_KitsuneTV_Amoled : R.style.Theme_KitsuneTV, true);
        a.getTheme().applyStyle(light ? ACCENT_STYLES_LIGHT[idx] : ACCENT_STYLES[idx], true);
        load(a);
    }

    /** Konteks bertema gelap dengan aksen pengguna, untuk tampilan yang tetap gelap di tema Terang. */
    static Context darkContext(Activity a) {
        Context c = new android.view.ContextThemeWrapper(a, R.style.Theme_KitsuneTV);
        c.getTheme().applyStyle(ACCENT_STYLES[accentIndex(a.getSharedPreferences(PREFS, Context.MODE_PRIVATE))], true);
        return c;
    }

    /** Baca ulang nilai Java dari tema Activity ini (tanpa setTheme). */
    static void load(Activity a) {
        TypedArray t = a.getTheme().obtainStyledAttributes(new int[]{
                R.attr.kitAccent, R.attr.kitBgRoot, R.attr.kitSurface, R.attr.kitSurfaceElevated, R.attr.kitBorder,
                R.attr.kitText, R.attr.kitTextSecondary, R.attr.kitTextMuted, R.attr.kitTextHint,
                R.attr.kitSuccess, R.attr.kitDanger, R.attr.kitOnAccent,
                R.attr.kitWarning, R.attr.kitGlass, R.attr.kitGlassStroke, R.attr.kitAccentText});
        accent = t.getColor(0, accent);
        bgRoot = t.getColor(1, bgRoot);
        surface = t.getColor(2, surface);
        surfaceElevated = t.getColor(3, surfaceElevated);
        border = t.getColor(4, border);
        text = t.getColor(5, text);
        textSecondary = t.getColor(6, textSecondary);
        textMuted = t.getColor(7, textMuted);
        textHint = t.getColor(8, textHint);
        success = t.getColor(9, success);
        danger = t.getColor(10, danger);
        onAccent = t.getColor(11, onAccent);
        warning = t.getColor(12, warning);
        glass = t.getColor(13, glass);
        glassStroke = t.getColor(14, glassStroke);
        accentText = t.getColor(15, accent);
        t.recycle();
        // Latar terang = luminans tinggi.
        light = ((bgRoot >> 16 & 0xFF) + (bgRoot >> 8 & 0xFF) + (bgRoot & 0xFF)) > 384;
    }

    static String themeKey(SharedPreferences sp) {
        String k = sp.getString(KEY_THEME, null);
        if (k != null) {
            for (String t : THEME_KEYS) if (t.equals(k)) return k;
        }
        return sp.getBoolean(KEY_AMOLED, false) ? "amoled" : "gelap";
    }

    static int themeIndex(SharedPreferences sp) {
        String k = themeKey(sp);
        for (int i = 0; i < THEME_KEYS.length; i++) if (THEME_KEYS[i].equals(k)) return i;
        return 0;
    }

    static int accentIndex(SharedPreferences sp) {
        String k = sp.getString(KEY_ACCENT, "amber");
        for (int i = 0; i < ACCENT_KEYS.length; i++) if (ACCENT_KEYS[i].equals(k)) return i;
        return 0;
    }

    /** Warna aksen ke-i pada tema yang sedang dipakai. */
    static int accentColor(Context c, int i) {
        TypedArray t = c.obtainStyledAttributes((light ? ACCENT_STYLES_LIGHT : ACCENT_STYLES)[i], new int[]{R.attr.kitAccent});
        int color = t.getColor(0, accent);
        t.recycle();
        return color;
    }

    static int accentAlpha(int alpha) {
        return (accent & 0x00FFFFFF) | (alpha << 24);
    }

    /** Warna dengan alpha baru (0–255). */
    static int alpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
