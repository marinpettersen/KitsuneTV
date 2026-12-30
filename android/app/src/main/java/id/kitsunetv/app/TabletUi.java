package id.kitsunetv.app;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Ukuran dan bagian kecil yang dipakai bersama di tampilan tablet (Figma KitsuneTV, halaman Tablet). */
final class TabletUi {
    static final int RAIL_DP = 80, EDGE_DP = 24, GAP_DP = 24;
    /** Lebar kartu terkecil; di layar 1280dp hasilnya 6 kolom 172dp, di 800dp 4 kolom 150dp. */
    private static final int MIN_CARD_DP = 150;

    private TabletUi() {}

    static boolean is(Context c) {
        return !TvFocusHelper.isTv(c) && c.getResources().getConfiguration().smallestScreenWidthDp >= 600;
    }

    /** Lebar konten di kanan nav rail, tanpa tepi. */
    static int contentWidthDp(Context c) {
        return c.getResources().getConfiguration().screenWidthDp - RAIL_DP - 2 * EDGE_DP;
    }

    static int columns(Context c) {
        return Math.max(3, (contentWidthDp(c) + GAP_DP) / (MIN_CARD_DP + GAP_DP));
    }

    /** Lebar kartu poster yang sama persis dengan kolom kisi, supaya baris Beranda sejajar dengan kisi Jelajah. */
    static int cardWidthPx(Context c) {
        int n = columns(c);
        return (px(c, contentWidthDp(c)) - (n - 1) * px(c, GAP_DP)) / n;
    }

    static boolean landscape(Context c) {
        return c.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    static int px(Context c, float dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }

    static void round(View v, float radiusDp) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), px(view.getContext(), radiusDp));
            }
        });
    }

    /** Chip info 24dp bergaris; teks yang diawali bintang diberi bintang aksen. */
    static TextView chip(Context c, String text) {
        TextView t = new TextView(c);
        SpannableString s = new SpannableString(text);
        if (text.startsWith("★")) s.setSpan(new ForegroundColorSpan(Palette.accentText), 0, 1, 0);
        t.setText(s);
        t.setTextColor(Palette.textSecondary);
        t.setTextSize(12);
        t.setTypeface(Typeface.MONOSPACE);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setBackgroundResource(R.drawable.bg_ph_genre_chip);
        t.setPadding(px(c, 10), 0, px(c, 10), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(c, 24));
        lp.setMarginEnd(px(c, 6));
        t.setLayoutParams(lp);
        return t;
    }

    /** Isi deret chip dari data judul; chip yang tidak muat di lebar maxPx tidak dipasang. */
    static void chips(LinearLayout row, JSONObject o, int maxPx) {
        row.removeAllViews();
        int used = 0;
        for (String text : infoOf(o)) {
            TextView t = chip(row.getContext(), text);
            t.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            if (used + t.getMeasuredWidth() > maxPx) break;
            used += t.getMeasuredWidth() + px(row.getContext(), 6);
            row.addView(t);
        }
        row.setVisibility(row.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    private static List<String> infoOf(JSONObject o) {
        List<String> out = new ArrayList<>();
        double score = o.optDouble("score", 0);
        if (score > 0) out.add("★ " + String.format(Locale.US, "%.1f", score));
        String season = o.optString("season", ""), year = o.optString("year", "");
        if (!year.isEmpty() && !season.contains(year)) season = (season + " " + year).trim();
        if (!season.isEmpty()) out.add(season);
        String type = o.optString("type", "");
        if (!type.isEmpty()) out.add(type.toUpperCase(Locale.ROOT));
        String eps = o.optString("eps", ""), count = o.optString("eps_counter", "");
        if (!eps.isEmpty() && !"?".equals(eps) && !"0".equals(eps)) out.add(eps + " eps");
        else if (!count.isEmpty() && !count.startsWith("?")) out.add(count + " eps");
        JSONArray genres = o.optJSONArray("genres");
        for (int i = 0; genres != null && i < genres.length() && i < 3; i++) {
            if (!genres.optString(i, "").isEmpty()) out.add(genres.optString(i));
        }
        return out;
    }

    /**
     * Selubung di antara gambar dan teks: warna dasar pekat di belakang teks, lalu menipis ke kanan sampai gambarnya
     * bersih. Lebarnya mengikuti tepi kanan teks, jadi teks tetap terbaca di layar tegak yang sempit.
     */
    static final class Shade extends View {
        private final Paint side = new Paint(Paint.DITHER_FLAG), floor = new Paint(Paint.DITHER_FLAG);
        private int textRight;
        private boolean page;

        public Shade(Context context, AttributeSet attrs) {
            super(context, attrs);
        }

        /** page = halaman Detail: larut ke latar layar di bawah; selain itu kartu hero di atas permukaan. */
        void setText(int right, boolean page) {
            if (right == textRight && page == this.page) return;
            textRight = right;
            this.page = page;
            update();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            update();
        }

        private void update() {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            int base = page ? Palette.bgRoot : Palette.surface;
            float text = Math.max(0.3f, Math.min(0.92f, textRight / (float) w)), end = Math.min(1f, text + 0.34f);
            int[] colors = new int[13];
            float[] at = new float[13];
            // Melandai di kedua ujung supaya tidak ada garis tempat selubung mulai menipis.
            for (int i = 0; i < 13; i++) {
                float t = i / 12f, from = text - 0.08f;
                at[i] = from + (end - from) * t;
                colors[i] = Palette.alpha(base, Math.round(255 * (1 - t * t * (3 - 2 * t))));
            }
            side.setShader(new LinearGradient(0, 0, w, 0, colors, at, Shader.TileMode.CLAMP));
            floor.setShader(page
                    ? new LinearGradient(0, h * 0.5f, 0, h, new int[]{Palette.alpha(base, 0), Palette.alpha(base, 0x90), base},
                            new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP)
                    : new LinearGradient(0, h * 0.62f, 0, h, 0x00000000, 0x59000000, Shader.TileMode.CLAMP));
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (page) {
                // Gambar diredupkan di mode gelap: teks dan tombol berada di atasnya.
                if (!Palette.light) canvas.drawColor(0x8C000000);
                canvas.drawRect(0, 0, w, h, side);
                canvas.drawRect(0, h * 0.5f, w, h, floor);
            } else {
                // Gelap di bawah dulu, lalu selubung: di mode terang sisi teks tidak ikut mengeruh.
                canvas.drawRect(0, h * 0.62f, w, h, floor);
                canvas.drawRect(0, 0, w, h, side);
            }
        }
    }

    /** Status tayang di Jadwal; kosong untuk hari lain. */
    static void bindAiring(TextView chip, long airingAtSec, long nowSec) {
        long left = airingAtSec - nowSec;
        String text;
        int color;
        if (airingAtSec <= 0 || Math.abs(left) >= 24 * 3600) {
            chip.setVisibility(View.GONE);
            return;
        } else if (isAiring(airingAtSec, nowSec)) {
            text = "Tayang sekarang";
            color = Palette.success;
        } else if (left <= 0) {
            text = "Sudah tayang";
            color = Palette.textMuted;
        } else {
            long min = (left + 59) / 60;
            text = (min >= 60 ? min / 60 + " jam" + (min % 60 > 0 ? " " + min % 60 + " mnt" : "") : min + " mnt") + " lagi";
            color = Palette.warning;
        }
        // Mode terang: kuning dan hijau di atas latar pucat terlalu samar untuk teks kecil.
        int fg = left <= 0 && color == Palette.textMuted ? Palette.textSecondary
                : Palette.light ? ColorUtils.blendARGB(color, Palette.text, 0.45f) : color;
        SpannableString s = new SpannableString("●  " + text);
        s.setSpan(new ForegroundColorSpan(color), 0, 1, 0);
        s.setSpan(new android.text.style.RelativeSizeSpan(0.7f), 0, 1, 0);
        chip.setText(s);
        chip.setTextColor(fg);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Palette.alpha(color, 0x26));
        bg.setCornerRadius(px(chip.getContext(), 14));
        chip.setBackground(bg);
        chip.setVisibility(View.VISIBLE);
    }

    /** Dianggap sedang tayang selama 30 menit sejak jam tayang. */
    static boolean isAiring(long airingAtSec, long nowSec) {
        return airingAtSec > 0 && airingAtSec <= nowSec && nowSec - airingAtSec < 1800;
    }
}
