package id.kitsunetv.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.media3.ui.DefaultTimeBar;
import androidx.media3.ui.PlayerView;

import com.google.android.material.chip.ChipGroup;

/**
 * Kontrol pemutar di tablet (Figma Tablet · Player). Mendatar: pilihan kualitas, kecepatan, subtitle dan episode di
 * baris bawah, waktu di kiri-kanan bilah, tiga ikon di kanan atas. Tegak: susunan HP, hanya bentuk tombolnya yang ikut.
 * Tombol bawaan Media3 tetap terpasang karena PlayerControlView memperbarui isinya sendiri.
 */
@SuppressLint("ViewConstructor")
final class TabletPlayer {
    private static final int TEXT = 0xFFF2F0EC, TEXT_SOFT = 0xFFD6D3CD, DISC = 0x73000000;
    /** Tinggi pusat bilah waktu dari tepi bawah layar. */
    private static final int BAR_CENTER_DP = 98;
    static final int SKIP_BOTTOM_DP = 140, SUBTITLE_LIFT_DP = 118;

    final TextView quality, speed, subtitle, episodes, next;
    private final Context c;
    private final PlayerView playerView;
    private final FrameLayout bar;
    private final LinearLayout time, options, corner;
    private final TextView position, duration;
    private final Segments segments;
    private Boolean land;

    TabletPlayer(PlayerView playerView, LinearLayout topBar) {
        this.playerView = playerView;
        c = playerView.getContext();
        bar = playerView.findViewById(androidx.media3.ui.R.id.exo_bottom_bar);
        time = playerView.findViewById(androidx.media3.ui.R.id.exo_time);
        position = playerView.findViewById(androidx.media3.ui.R.id.exo_position);
        duration = playerView.findViewById(androidx.media3.ui.R.id.exo_duration);

        options = new LinearLayout(c);
        quality = option(R.drawable.ic_sheet_hd, true);
        speed = option(R.drawable.ic_sheet_gauge, true);
        subtitle = option(R.drawable.ic_sheet_subtitles, false);
        episodes = option(R.drawable.ic_player_grid, false);
        episodes.setText("Episode");
        bar.addView(options, at(ViewGroup.LayoutParams.WRAP_CONTENT, 48, Gravity.START, 20, 24));

        next = label(R.drawable.ic_player_next, false);
        next.setCompoundDrawablesRelative(null, null, next.getCompoundDrawablesRelative()[0], null);
        next.setPadding(px(16), 0, px(16), 0);
        next.setBackground(pressable(shape(0x24FFFFFF, 24, 0)));
        bar.addView(next, at(ViewGroup.LayoutParams.WRAP_CONTENT, 48, Gravity.END, 24, 24));

        segments = new Segments(c);
        bar.addView(segments, at(ViewGroup.LayoutParams.MATCH_PARENT, 14, Gravity.START, 0, BAR_CENTER_DP + 11));

        corner = new LinearLayout(c);
        topBar.addView(corner);
    }

    /** Ikon 48dp di kanan atas. */
    void addCorner(int icon, String description, Runnable action) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(icon);
        b.setColorFilter(TEXT);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setPadding(px(13), px(13), px(13), px(13));
        b.setBackground(pressable(null));
        b.setContentDescription(description);
        onClick(b, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(48), px(48));
        lp.setMarginStart(px(4));
        corner.addView(b, lp);
    }

    static void onClick(View v, Runnable action) {
        v.setOnClickListener(x -> {
            HapticHelper.performClick(x);
            action.run();
        });
    }

    /** Dipanggil tiap kali kontrol tampil: Media3 menata ulang bilahnya sendiri setelah ukuran layar berubah. */
    void apply(boolean land) {
        View basic = playerView.findViewById(androidx.media3.ui.R.id.exo_basic_controls);
        basic.setVisibility(land ? View.GONE : View.VISIBLE);
        View shade = playerView.findViewById(androidx.media3.ui.R.id.exo_controls_background);
        if (land && !(shade.getBackground() instanceof Shade)) shade.setBackground(new Shade(px(260)));
        if (land) bar.setBackground(null);

        DefaultTimeBar seek = playerView.findViewById(androidx.media3.ui.R.id.exo_progress);
        seek.setUnplayedColor(land ? 0x40FFFFFF : 0x33FFFFFF);
        seek.setBufferedColor(land ? 0x66FFFFFF : Palette.accentAlpha(0x66));
        seek.setScrubberColor(0xFFFFFFFF);
        ViewGroup.MarginLayoutParams sp = (ViewGroup.MarginLayoutParams) seek.getLayoutParams();
        // Bilah digambar 10dp dari tepi bawah View-nya dan 10dp dari tepi kiri-kanannya (setengah titik geser terbesar).
        int side = land ? px(86) : 0;
        int bottom = land ? px(BAR_CENTER_DP - 10) : c.getResources().getDimensionPixelSize(androidx.media3.ui.R.dimen.exo_styled_progress_margin_bottom);
        if (sp.leftMargin != side || sp.bottomMargin != bottom) {
            sp.leftMargin = sp.rightMargin = side;
            sp.bottomMargin = bottom;
            seek.setLayoutParams(sp);
        }
        if (this.land != null && this.land == land) return;
        this.land = land;

        int extras = land ? View.VISIBLE : View.GONE;
        options.setVisibility(extras);
        segments.setVisibility(extras);
        corner.setVisibility(extras);
        ViewGroup.LayoutParams bp = bar.getLayoutParams();
        bp.height = px(land ? 124 : 60);
        bar.setLayoutParams(bp);
        time.setVisibility(land ? View.GONE : View.VISIBLE);
        move(position, land, 0, Gravity.START);
        move(duration, land, 2, Gravity.END);
    }

    private void move(TextView t, boolean land, int index, int side) {
        ((ViewGroup) t.getParent()).removeView(t);
        if (land) {
            t.setGravity(Gravity.CENTER_VERTICAL);
            bar.addView(t, at(ViewGroup.LayoutParams.WRAP_CONTENT, 24, side, 32, BAR_CENTER_DP - 12));
        } else {
            time.addView(t, Math.min(index, time.getChildCount()), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    void styleTimes() {
        position.setTextColor(TEXT);
        duration.setTextColor(TEXT_SOFT);
        for (TextView t : new TextView[]{position, duration}) {
            t.setTypeface(Typeface.MONOSPACE);
            t.setTextSize(13);
        }
    }

    /** Bagian OP dan ED dalam pecahan durasi; pasangan kosong bila tidak ada. */
    void setSegments(float opFrom, float opTo, float edFrom, float edTo) {
        segments.set(opFrom, opTo, edFrom, edTo);
    }

    /** Tombol tengah: 48dp tanpa latar, putar/jeda 72dp di lingkaran gelap, jarak 40dp. */
    void styleTransport(View prev, View rew, View play, View ffwd, View nextEp) {
        LinearLayout center = playerView.findViewById(androidx.media3.ui.R.id.exo_center_controls);
        if (prev instanceof ImageView) ((ImageView) prev).setImageResource(R.drawable.ic_player_prev);
        if (nextEp instanceof ImageView) ((ImageView) nextEp).setImageResource(R.drawable.ic_player_next);
        glyph(rew, R.drawable.ic_player_rewind);
        glyph(ffwd, R.drawable.ic_player_forward);
        for (View v : new View[]{prev, rew, play, ffwd, nextEp}) {
            if (v == null) continue;
            boolean main = v == play;
            int size = px(main ? 72 : 48), pad = px(main ? 23 : 12);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            lp.width = lp.height = size;
            v.setLayoutParams(lp);
            v.setPadding(pad, pad, pad, pad);
            if (v instanceof ImageView) ((ImageView) v).setScaleType(ImageView.ScaleType.FIT_CENTER);
            v.setBackground(pressable(main ? shape(DISC, 36, 0) : null));
            View child = v;
            while (child.getParent() != center && child.getParent() instanceof View) child = (View) child.getParent();
            if (child.getParent() == center && center.indexOfChild(child) > 0) {
                ViewGroup.MarginLayoutParams mp = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                mp.leftMargin = px(40);
                child.setLayoutParams(mp);
            }
        }
    }

    /** Tombol mundur/maju Media3 adalah Button berteks "5": gambar panahnya saja, tanpa angka. */
    private void glyph(View v, int icon) {
        if (!(v instanceof TextView)) return;
        ((TextView) v).setTextColor(0);
        Drawable d = c.getDrawable(icon);
        v.setForeground(new InsetDrawable(d, px(12)));
    }

    void styleLock(ImageButton b) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) b.getLayoutParams();
        lp.width = lp.height = px(56);
        lp.setMarginStart(px(32));
        b.setLayoutParams(lp);
        b.setImageResource(R.drawable.ic_player_lock);
        b.setImageTintList(ColorStateList.valueOf(TEXT));
        b.setBackground(pressable(shape(DISC, 28, 0)));
    }

    /** Pil "Lewati opening" dan "Buka kunci". */
    void stylePill(TextView b, int icon) {
        if (b == null) return;
        b.getLayoutParams().height = px(40);
        b.setBackgroundTintList(null);
        b.setBackground(pressable(shape(0xFF1E1E22, 20, 0xFF2A2A2F)));
        b.setStateListAnimator(null);
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        b.setTextSize(14);
        b.setLetterSpacing(0);
        Drawable d = c.getDrawable(icon).mutate();
        d.setTint(TEXT);
        d.setBounds(0, 0, px(16), px(16));
        b.setCompoundDrawablesRelative(d, null, null, null);
        b.setCompoundDrawablePadding(px(8));
        b.setPadding(px(16), 0, px(16), 0);
    }

    static void bottomMargin(View v, int marginPx) {
        if (v == null) return;
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        lp.bottomMargin = marginPx;
        v.setLayoutParams(lp);
    }

    private TextView option(int icon, boolean mono) {
        TextView t = label(icon, mono);
        t.setPadding(px(14), 0, px(14), 0);
        t.setBackground(pressable(null));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMarginEnd(px(8));
        options.addView(t, lp);
        return t;
    }

    private TextView label(int icon, boolean mono) {
        TextView t = new TextView(c);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(14);
        t.setTypeface(mono ? Typeface.MONOSPACE : Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        Drawable d = c.getDrawable(icon).mutate();
        d.setTint(0xFFFFFFFF);
        d.setBounds(0, 0, px(18), px(18));
        t.setCompoundDrawablesRelative(d, null, null, null);
        t.setCompoundDrawablePadding(px(6));
        t.setFocusable(true);
        return t;
    }

    private FrameLayout.LayoutParams at(int width, int heightDp, int side, int sideDp, int bottomDp) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, px(heightDp), Gravity.BOTTOM | side);
        lp.setMarginStart(px(sideDp));
        lp.setMarginEnd(px(sideDp));
        lp.bottomMargin = px(bottomDp);
        return lp;
    }

    private int px(float dp) {
        return TabletUi.px(c, dp);
    }

    private GradientDrawable shape(int color, float radiusDp, int stroke) {
        return shape(c, color, radiusDp, stroke);
    }

    private static GradientDrawable shape(Context c, int color, float radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(TabletUi.px(c, radiusDp));
        if (stroke != 0) g.setStroke(TabletUi.px(c, 1), stroke);
        return g;
    }

    private Drawable pressable(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, shape(0xFFFFFFFF, 36, 0));
    }

    /** Video diredupkan 20% dan digelapkan ke bawah supaya baris tombol terbaca di atas gambar apa pun. */
    private static final class Shade extends Drawable {
        private final Paint paint = new Paint(Paint.DITHER_FLAG);
        private final int height;

        Shade(int height) {
            this.height = height;
        }

        @Override
        protected void onBoundsChange(android.graphics.Rect b) {
            paint.setShader(new LinearGradient(0, b.bottom - height, 0, b.bottom, 0x00000000, 0xD9000000, Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            canvas.drawColor(0x33000000);
            canvas.drawRect(getBounds().left, getBounds().bottom - height, getBounds().right, getBounds().bottom, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Tulisan OP dan ED di atas bagiannya pada bilah waktu. */
    private static final class Segments extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] at = new float[4];

        Segments(Context c) {
            super(c);
            paint.setColor(0xFFB5B1AA);
            paint.setTextSize(10 * c.getResources().getDisplayMetrics().scaledDensity);
            paint.setTypeface(Typeface.MONOSPACE);
            paint.setTextAlign(Paint.Align.CENTER);
        }

        void set(float... v) {
            if (java.util.Arrays.equals(at, v)) return;
            System.arraycopy(v, 0, at, 0, 4);
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float left = TabletUi.px(getContext(), 96), width = getWidth() - 2 * left;
            for (int i = 0; i < 4; i += 2) {
                if (at[i + 1] <= at[i]) continue;
                canvas.drawText(i == 0 ? "OP" : "ED", left + width * (at[i] + at[i + 1]) / 2, getHeight() - paint.descent(), paint);
            }
        }
    }

    // ----- Panel gaya subtitle -----

    /** Yang dibutuhkan panel dari pemutar. */
    interface StyleHost {
        void changed();
        void sync();
        void reset();
        String offset();
        void closed();
    }

    /**
     * Panel 400dp di kanan; video dan contoh subtitle tetap terlihat di kiri dan berubah langsung. Berupa View di dalam
     * layar pemutar, bukan Dialog, supaya bilah sistem tidak muncul lagi dan ketukan di luar panel menutupnya.
     */
    static final class StylePanel extends FrameLayout {
        static final int WIDTH_DP = 400;
        private static final String[] POS = {"lowest", "low", "mid", "high"}, BG = {"transparent", "thin", "subtle", "dark"},
                SIZE = {"small", "medium", "large", "xlarge", "xxlarge", "jumbo", "max"}, WRAP = {"compact", "medium", "wide"};
        private static final float[] SIZE_SP = {14, 16, 19, 22, 26, 30, 36};

        private final SharedPreferences sp;
        private final StyleHost host;
        private final LinearLayout card, rows;
        private final TextView offset;
        // Disalin saat dibuat: palet pemutar kembali gelap segera setelah panel jadi.
        private final int surface = Palette.surface, border = Palette.border, text = Palette.text, muted = Palette.textMuted;

        static float sizeSp(String key) {
            for (int i = 0; i < SIZE.length; i++) if (SIZE[i].equals(key)) return SIZE_SP[i];
            return 19;
        }

        StylePanel(Context c, SharedPreferences sp, StyleHost host) {
            super(c);
            this.sp = sp;
            this.host = host;
            setOnClickListener(v -> host.closed());

            TextView live = text("Pratinjau langsung", 13, TEXT, false);
            live.setGravity(Gravity.CENTER);
            live.setPadding(px(12), 0, px(12), 0);
            live.setBackground(shape(c, 0x80000000, 14, 0));
            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(28));
            lp.setMargins(px(24), px(24), 0, 0);
            addView(live, lp);

            card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setClickable(true);
            float r = px(16);
            GradientDrawable bg = shape(c, surface, 0, border);
            bg.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r});
            card.setBackground(bg);
            addView(card, new LayoutParams(px(WIDTH_DP), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));

            LinearLayout head = new LinearLayout(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(px(24), px(16), px(12), px(8));
            TextView title = text("Gaya subtitle", 20, text, true);
            head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            ImageButton close = new ImageButton(c);
            close.setImageResource(R.drawable.ic_ph_close);
            close.setColorFilter(text);
            close.setScaleType(ImageView.ScaleType.FIT_CENTER);
            close.setPadding(px(14), px(14), px(14), px(14));
            close.setBackground(ripple(null, 24));
            close.setContentDescription("Tutup");
            close.setOnClickListener(v -> host.closed());
            head.addView(close, new LinearLayout.LayoutParams(px(48), px(48)));
            card.addView(head);

            ScrollView scroll = new ScrollView(c);
            scroll.setFillViewport(true);
            rows = new LinearLayout(c);
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.setPadding(px(24), 0, px(24), px(8));
            scroll.addView(rows);
            card.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

            section("Posisi", "Jarak dari tepi bawah video", "sub_pos", "low", POS,
                    "Sangat bawah · 10dp", "Bawah · 22dp", "Sedang · 40dp", "Tinggi · 58dp");
            section("Latar", "Opasitas kotak di belakang teks", "sub_bg", "subtle", BG, "Tanpa", "15%", "30%", "70%");
            String[] sizes = new String[SIZE.length];
            for (int i = 0; i < sizes.length; i++) sizes[i] = Math.round(SIZE_SP[i]) + "sp";
            section("Ukuran", "Ukuran huruf subtitle", "sub_size", "large", SIZE, sizes);
            section("Lebar baris", "Kalimat panjang ditumpuk atau melebar", "sub_wrap", "compact", WRAP, "Kompak", "Sedang", "Penuh");

            View line = new View(c);
            line.setBackgroundColor(border);
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1));
            dp.topMargin = px(4);
            rows.addView(line, dp);

            LinearLayout sync = new LinearLayout(c);
            sync.setGravity(Gravity.CENTER_VERTICAL);
            sync.setMinimumHeight(px(64));
            LinearLayout names = new LinearLayout(c);
            names.setOrientation(LinearLayout.VERTICAL);
            names.addView(text("Sinkronisasi", 14, text, true));
            names.addView(text("Pilih baris dialog untuk menyamakan waktu", 12, muted, false));
            sync.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            offset = text(host.offset(), 13, text, false);
            offset.setTypeface(Typeface.MONOSPACE);
            offset.setSingleLine(true);
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            op.setMarginStart(px(12));
            sync.addView(offset, op);
            sync.setBackground(ripple(null, 8));
            onClick(sync, host::sync);
            rows.addView(sync);

            TextView reset = text("Atur ulang", 14, text, true);
            reset.setGravity(Gravity.CENTER);
            reset.setPadding(px(8), 0, px(8), 0);
            reset.setBackground(ripple(null, 24));
            onClick(reset, () -> {
                host.reset();
                refresh();
            });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(48));
            rp.setMargins(px(16), px(8), 0, px(16));
            card.addView(reset, rp);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) card.setAccessibilityPaneTitle("Gaya subtitle");
        }

        void enter() {
            card.setTranslationX(px(WIDTH_DP));
            card.animate().translationX(0).setDuration(220).setInterpolator(new DecelerateInterpolator(2f)).start();
        }

        /** Panel keluar lebih cepat daripada masuk; sentuhan langsung kembali ke pemutar. */
        void leave() {
            setClickable(false);
            getChildAt(0).setVisibility(GONE);
            card.animate().translationX(px(WIDTH_DP)).setDuration(160)
                    .withEndAction(() -> ((ViewGroup) getParent()).removeView(this)).start();
        }

        void refresh() {
            offset.setText(host.offset());
            for (int i = 0; i < rows.getChildCount(); i++) {
                if (rows.getChildAt(i) instanceof ChipGroup) mark((ChipGroup) rows.getChildAt(i));
            }
        }

        private void section(String title, String helper, String key, String def, String[] values, String... labels) {
            rows.addView(text(title, 14, text, true));
            rows.addView(text(helper, 12, muted, false));
            ChipGroup group = new ChipGroup(getContext());
            group.setChipSpacingHorizontal(px(8));
            group.setChipSpacingVertical(0);
            group.setTag(new String[]{key, def});
            for (int i = 0; i < values.length; i++) {
                String value = values[i];
                TextView chip = text(labels[i], 13, text, true);
                chip.setTag(value);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setPadding(px(13), 0, px(13), 0);
                chip.setContentDescription(title + " " + labels[i]);
                chip.setFocusable(true);
                onClick(chip, () -> {
                    sp.edit().putString(key, value).apply();
                    mark(group);
                    host.changed();
                });
                // Pil 32dp di dalam area sentuh 40dp.
                group.addView(chip, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(40)));
            }
            mark(group);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, px(6), 0, px(18));
            rows.addView(group, lp);
        }

        private void mark(ChipGroup group) {
            String[] tag = (String[]) group.getTag();
            String cur = sp.getString(tag[0], tag[1]);
            // "medium" pada latar adalah pilihan lama 55% yang sekarang ikut 70%.
            if ("sub_bg".equals(tag[0]) && "medium".equals(cur)) cur = "dark";
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView chip = (TextView) group.getChildAt(i);
                boolean on = TextUtils.equals(cur, (String) chip.getTag());
                chip.setSelected(on);
                chip.setTextColor(on ? surface : text);
                int pad = chip.getPaddingLeft();
                chip.setBackground(new InsetDrawable(ripple(shape(getContext(), on ? text : 0, 16, on ? text : border), 16), 0, px(4), 0, px(4)));
                chip.setPadding(pad, 0, pad, 0);
            }
        }

        private Drawable ripple(Drawable content, float radiusDp) {
            return new RippleDrawable(ColorStateList.valueOf(Palette.alpha(muted, 0x40)), content, shape(getContext(), 0xFFFFFFFF, radiusDp, 0));
        }

        private TextView text(String s, float size, int color, boolean medium) {
            TextView t = new TextView(getContext());
            t.setText(s);
            t.setTextSize(size);
            t.setTextColor(color);
            if (medium) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            return t;
        }

        private int px(float dp) {
            return TabletUi.px(getContext(), dp);
        }
    }
}
