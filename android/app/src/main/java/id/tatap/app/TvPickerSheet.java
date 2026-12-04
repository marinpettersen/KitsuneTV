package id.tatap.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Side sheet picker untuk player (desain KitsuneTV: "Player · Picker · Kualitas / Kecepatan /
 * Subtitle & terjemahan", mode gelap & terang). Menggantikan AlertDialog bawaan Android.
 *
 * Ukuran mengikuti frame Figma 960x540 (1 px Figma = 1 dp di TV 1080p xhdpi):
 * sheet 380dp, margin 16dp atas/bawah & 28dp kanan, radius 16, baris 48/52dp radius 8,
 * fokus D-pad = isi #1e1e22 + garis aksen 2dp #e8a25c.
 */
public final class TvPickerSheet {

    /** Satu baris di sheet: header grup, baris pilihan, aksi, pembatas, atau info. */
    public static final class Item {
        static final int GROUP = 0, ROW = 1, DIVIDER = 2, INFO = 3;
        final int kind;
        final String label;
        String sub;
        String value;
        int iconRes;
        boolean selected;
        boolean mono;
        boolean chevron;
        Runnable action;

        private Item(int kind, String label) {
            this.kind = kind;
            this.label = label;
        }

        public Item sub(String s) { this.sub = s; return this; }
        public Item value(String v) { this.value = v; return this; }
        public Item selected(boolean s) { this.selected = s; return this; }
        public Item mono() { this.mono = true; return this; }
        /** Baris aksi (ikon di kiri + chevron kanan) yang membuka dialog lain. */
        public Item opens(int icon) { this.iconRes = icon; this.chevron = true; return this; }
        public Item icon(int icon) { this.iconRes = icon; return this; }
        public Item onClick(Runnable r) { this.action = r; return this; }
    }

    public static Item group(String label) { return new Item(Item.GROUP, label); }
    public static Item row(String label) { return new Item(Item.ROW, label); }
    public static Item divider() { return new Item(Item.DIVIDER, ""); }
    public static Item info(String label) { return new Item(Item.INFO, label); }

    /** Palet token desain (gelap / terang). */
    private static final class Palette {
        int sheet, sheetStroke, text, muted, focusBg, accent, chevron, divider, keyBg, keyStroke, keyText;

        static Palette of(boolean light) {
            Palette p = new Palette();
            if (light) {
                p.sheet = 0xFFFFFFFF; p.sheetStroke = 0xFFE3E0D9; p.text = 0xFF1C1B19; p.muted = 0xFF74716B;
                p.focusBg = 0xFFEFEDE8; p.accent = 0xFFD0822F; p.chevron = 0xFFA7A39B; p.divider = 0xFFE3E0D9;
                p.keyBg = 0xFFEFEDE8; p.keyStroke = 0xFFE3E0D9; p.keyText = 0xFF45433F;
            } else {
                p.sheet = 0xFF17171A; p.sheetStroke = 0xFF2A2A2F; p.text = 0xFFF2F0EC; p.muted = 0xFF8E8B86;
                p.focusBg = 0xFF1E1E22; p.accent = 0xFFE8A25C; p.chevron = 0xFF55534F; p.divider = 0xFF2A2A2F;
                p.keyBg = 0xFF1E1E22; p.keyStroke = 0xFF2A2A2F; p.keyText = 0xFFD6D3CD;
            }
            return p;
        }
    }

    private static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface MONO = Typeface.MONOSPACE;

    private final Activity activity;
    private final String title;
    private final String subtitle;
    private final List<Item> items = new ArrayList<>();
    private Runnable onDismiss;

    private Palette pal;
    private float density;

    public TvPickerSheet(Activity activity, String title, String subtitle) {
        this.activity = activity;
        this.title = title;
        this.subtitle = subtitle;
    }

    public TvPickerSheet add(Item item) { items.add(item); return this; }
    public TvPickerSheet onDismiss(Runnable r) { this.onDismiss = r; return this; }

    /** Mode terang hanya bila sistem jelas meminta mode terang; player default gelap. */
    static boolean isLightMode(Activity a) {
        int night = a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_NO && !TvFocusHelper.isTv(a);
    }

    public Dialog show() {
        density = activity.getResources().getDisplayMetrics().density;
        pal = Palette.of(isLightMode(activity));
        boolean tv = TvFocusHelper.isTv(activity);

        final Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        // ---- Sheet ----
        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(16), dp(20), dp(16), dp(16));
        sheet.setBackground(rounded(pal.sheet, 16, pal.sheetStroke, 1));
        sheet.setClickable(true);

        // Header: chevron kiri + judul/subjudul
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), 0, dp(4), dp(12));
        ImageView back = icon(R.drawable.ic_sheet_chevron_left, 20, pal.muted);
        back.setOnClickListener(v -> dialog.dismiss());
        back.setFocusable(false);
        header.addView(back);
        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(10);
        titles.addView(text(title, 18, pal.text, MEDIUM));
        if (!TextUtils.isEmpty(subtitle)) {
            TextView st = text(subtitle, 12, pal.muted, MONO);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(6);
            titles.addView(st, slp);
        }
        header.addView(titles, tlp);
        sheet.addView(header);

        // List (scroll)
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        scroll.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        if (Build.VERSION.SDK_INT >= 29) {
            GradientDrawable thumb = new GradientDrawable();
            thumb.setColor(pal.divider);
            thumb.setCornerRadius(dp(2));
            thumb.setSize(dp(3), dp(40));
            scroll.setVerticalScrollbarThumbDrawable(thumb);
            scroll.setVerticalScrollbarTrackDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        scroll.setFillViewport(false);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View firstFocus = null, selectedFocus = null;
        for (Item it : items) {
            View v = buildItem(it, dialog);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (list.getChildCount() > 0) lp.topMargin = dp(2);
            list.addView(v, lp);
            if (it.kind == Item.ROW) {
                if (firstFocus == null) firstFocus = v;
                if (it.selected && selectedFocus == null) selectedFocus = v;
            }
        }
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Remote hints (hanya TV): [OK] Pilih   [Back] Kembali
        if (tv) {
            LinearLayout hints = new LinearLayout(activity);
            hints.setOrientation(LinearLayout.HORIZONTAL);
            hints.setGravity(Gravity.CENTER_VERTICAL);
            hints.setPadding(dp(4), dp(8), dp(4), 0);
            hints.addView(remoteHint("OK", "Pilih"));
            View h2 = remoteHint("Back", "Kembali");
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.leftMargin = dp(16);
            hints.addView(h2, hlp);
            sheet.addView(hints);
        }

        // ---- Root: sheet ditambatkan di kanan, tinggi penuh dengan margin 16/28 ----
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        root.setOnClickListener(v -> dialog.dismiss()); // sentuh area redup = tutup
        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        int sheetW = Math.min(dp(380), screenW - dp(32));
        android.widget.FrameLayout.LayoutParams flp = new android.widget.FrameLayout.LayoutParams(sheetW, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        flp.topMargin = dp(16);
        flp.bottomMargin = dp(16);
        flp.rightMargin = screenW - sheetW >= dp(56) ? dp(28) : dp(16);
        root.addView(sheet, flp);
        dialog.setContentView(root);

        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.55f);
            w.setWindowAnimations(android.R.style.Animation_Dialog);
            // Pertahankan mode imersif player (tanpa status/nav bar) selama sheet terbuka
            w.getDecorView().setSystemUiVisibility(activity.getWindow().getDecorView().getSystemUiVisibility());
        }

        dialog.setOnDismissListener(d -> { if (onDismiss != null) onDismiss.run(); });
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                // D-pad kiri di sheet kanan = kembali (sesuai chevron header)
                d.dismiss();
                return true;
            }
            return false;
        });

        final View focusTarget = selectedFocus != null ? selectedFocus : firstFocus;
        dialog.setOnShowListener(d -> {
            if (focusTarget != null) {
                focusTarget.requestFocus();
                scroll.post(() -> scroll.requestChildFocus(focusTarget, focusTarget));
            }
        });
        dialog.show();
        return dialog;
    }

    private View buildItem(Item it, Dialog dialog) {
        switch (it.kind) {
            case Item.GROUP: {
                TextView g = text(it.label, 12, pal.muted, REGULAR);
                g.setPadding(dp(14), dp(10), dp(14), dp(4));
                return g;
            }
            case Item.DIVIDER: {
                android.widget.FrameLayout wrap = new android.widget.FrameLayout(activity);
                wrap.setPadding(0, dp(6), 0, dp(6));
                View line = new View(activity);
                line.setBackgroundColor(pal.divider);
                wrap.addView(line, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
                return wrap;
            }
            case Item.INFO: {
                TextView t = text(it.label, 13, pal.muted, REGULAR);
                t.setPadding(dp(14), dp(10), dp(14), dp(10));
                return t;
            }
            default:
                return buildRow(it, dialog);
        }
    }

    private View buildRow(Item it, Dialog dialog) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        row.setMinimumHeight(dp(TextUtils.isEmpty(it.sub) ? 48 : 52));
        row.setFocusable(true);
        row.setFocusableInTouchMode(false);
        row.setClickable(true);

        StateListDrawable bg = new StateListDrawable();
        GradientDrawable focused = rounded(pal.focusBg, 8, pal.accent, 2);
        bg.addState(new int[]{android.R.attr.state_focused}, focused);
        bg.addState(new int[]{android.R.attr.state_pressed}, rounded(pal.focusBg, 8, 0, 0));
        bg.addState(new int[]{}, rounded(Color.TRANSPARENT, 8, 0, 0));
        row.setBackground(bg);

        if (it.iconRes != 0) {
            ImageView ic = icon(it.iconRes, 18, pal.muted);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(18), dp(18));
            ilp.rightMargin = dp(12);
            row.addView(ic, ilp);
        }

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(8), 0, dp(8));
        final TextView label = text(it.label, 15, pal.text, it.mono ? MONO : (it.selected ? MEDIUM : REGULAR));
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(label);
        if (!TextUtils.isEmpty(it.sub)) {
            TextView sub = text(it.sub, 12, pal.muted, REGULAR);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(3);
            col.addView(sub, slp);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!TextUtils.isEmpty(it.value)) {
            TextView val = text(it.value, 13, pal.muted, MONO);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.leftMargin = dp(12);
            row.addView(val, vlp);
        }
        if (it.selected) {
            ImageView check = icon(R.drawable.ic_sheet_check, 18, pal.accent);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(18), dp(18));
            clp.leftMargin = dp(12);
            row.addView(check, clp);
        } else if (it.chevron) {
            ImageView chev = icon(R.drawable.ic_sheet_chevron_right, 16, pal.chevron);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(16), dp(16));
            clp.leftMargin = dp(12);
            row.addView(chev, clp);
        }

        final boolean baseMedium = it.selected;
        if (!it.mono) {
            row.setOnFocusChangeListener((v, has) -> label.setTypeface(has || baseMedium ? MEDIUM : REGULAR));
        }
        row.setOnClickListener(v -> {
            dialog.dismiss();
            if (it.action != null) it.action.run();
        });
        return row;
    }

    private View remoteHint(String key, String label) {
        LinearLayout h = new LinearLayout(activity);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        TextView k = text(key, 11, pal.keyText, Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        k.setPadding(dp(6), dp(2), dp(6), dp(2));
        k.setBackground(rounded(pal.keyBg, 4, pal.keyStroke, 1));
        h.addView(k);
        TextView l = text(label, 13, pal.muted, REGULAR);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(6);
        h.addView(l, lp);
        return h;
    }

    private TextView text(String s, float sizeDp, int color, Typeface tf) {
        TextView t = new TextView(activity);
        t.setText(s);
        // dp (bukan sp) agar ukuran persis mengikuti frame 10-foot di TV
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    private ImageView icon(int res, int sizeDp, int color) {
        ImageView iv = new ImageView(activity);
        iv.setImageResource(res);
        iv.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    private GradientDrawable rounded(int fill, int radiusDp, int stroke, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    private int dp(float v) {
        return Math.round(v * density);
    }
}
