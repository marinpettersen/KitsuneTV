package id.kitsunetv.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sorotan musim ini di Beranda HP. Kartu mengikuti jari satu banding satu dan kartu sebelahnya sudah siap
 * (teks dan gambar) sebelum digeser, jadi tidak ada isi yang berganti mendadak di tengah gerakan.
 */
final class PhoneHeroPager {
    /** Halaman diulang supaya bisa digeser terus ke dua arah; awalnya di tengah. */
    private static final int LOOPS = 1000;

    private final Activity activity;
    private final RecyclerView rv;
    private final Dots dots;
    private final TvHomeRows home;
    private final LinearLayoutManager lm;
    private final List<JSONObject> items = new ArrayList<>();
    private final Map<String, Boolean> favs = new HashMap<>();
    private String rowTitle = "";
    private boolean fromPool;
    private final boolean tablet;

    PhoneHeroPager(Activity activity, RecyclerView rv, Dots dots, TvHomeRows home) {
        this.activity = activity;
        this.rv = rv;
        this.dots = dots;
        this.home = home;
        tablet = TabletUi.is(activity);
        dots.setInsideCard(tablet);
        lm = new LinearLayoutManager(activity, RecyclerView.HORIZONTAL, false) {
            @Override
            protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extra) {
                // Satu halaman di kiri dan kanan selalu terpasang, gambarnya dimuat sebelum terlihat.
                extra[0] = extra[1] = getWidth();
            }
        };
        rv.setLayoutManager(lm);
        rv.setItemAnimator(null);
        rv.setHasFixedSize(true);
        adapter.setHasStableIds(true);
        rv.setAdapter(adapter);
        new PagerSnapHelper().attachToRecyclerView(rv);
        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
                dots.setPosition(position());
            }
        });
    }

    boolean isEmpty() {
        return items.isEmpty();
    }

    /** Kartu kosong seukuran banner selama belum ada judul. */
    void setLoading(boolean loading, android.graphics.drawable.Drawable card) {
        if (!loading || !items.isEmpty()) {
            rv.setBackground(null);
        } else if (rv.getBackground() == null) {
            float d = activity.getResources().getDisplayMetrics().density;
            int side = Math.round((tablet ? TabletUi.EDGE_DP : 16) * d);
            rv.setBackground(new android.graphics.drawable.InsetDrawable(card, side, tablet ? 0 : Math.round(4 * d), side, 0));
            rv.setPadding(0, 0, 0, 0); // InsetDrawable ikut mengatur padding dan akan mempersempit kartu
        }
    }

    /** Ganti isi; judul yang sedang tampil dipertahankan bila masih ada di daftar baru. */
    void show(List<JSONObject> list, String title, boolean pool) {
        String keep = items.isEmpty() || !fromPool ? "" : TvHomeRows.slugOf(items.get(current()));
        int before = items.size(), at = items.isEmpty() ? 0 : current(), index = 0;
        items.clear();
        items.addAll(list);
        rowTitle = title;
        fromPool = pool;
        favs.clear();
        for (int i = 0; i < items.size(); i++) {
            if (keep.equals(TvHomeRows.slugOf(items.get(i)))) index = i;
        }
        adapter.notifyDataSetChanged();
        if (before != items.size() || index != at) {
            lm.scrollToPosition(items.size() > 1 ? items.size() * (LOOPS / 2) + index : 0);
        }
        dots.setCount(items.size(), index);
    }

    /** Tablet diputar: ukur ulang kartu dan tetap di judul yang sama. */
    void resize() {
        if (items.isEmpty()) return;
        int first = lm.findFirstVisibleItemPosition();
        adapter.notifyDataSetChanged();
        if (first >= 0) lm.scrollToPosition(first);
    }

    /** Posisi gulir dalam satuan halaman, misalnya 2,5 = tepat di antara halaman 2 dan 3. */
    private float position() {
        int first = lm.findFirstVisibleItemPosition();
        View v = first < 0 ? null : lm.findViewByPosition(first);
        if (v == null || rv.getWidth() == 0) return 0;
        int left = v.getLeft() - ((ViewGroup.MarginLayoutParams) v.getLayoutParams()).leftMargin;
        return first - left / (float) rv.getWidth();
    }

    private int current() {
        return Math.round(position()) % items.size();
    }

    private final RecyclerView.Adapter<Page> adapter = new RecyclerView.Adapter<Page>() {
        @NonNull
        @Override
        public Page onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Page(activity.getLayoutInflater().inflate(tablet ? R.layout.item_tablet_hero : R.layout.item_phone_hero, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Page page, int position) {
            page.bind(items.get(position % items.size()));
        }

        @Override
        public int getItemCount() {
            return items.size() > 1 ? items.size() * LOOPS : items.size();
        }

        @Override
        public long getItemId(int position) {
            return position;
        }
    };

    private final class Page extends RecyclerView.ViewHolder {
        private final BackdropView image = itemView.findViewById(R.id.iv_hero_backdrop);
        private final TextView kicker = itemView.findViewById(R.id.tv_hero_kicker);
        private final TextView title = itemView.findViewById(R.id.tv_hero_title);
        private final TextView play = itemView.findViewById(R.id.btn_hero_play);
        private final View fav = itemView.findViewById(R.id.btn_hero_fav);
        private final TextView info;
        private JSONObject item;
        private String imageKey = "";
        private int resumeEp, newEp;

        Page(View v) {
            super(v);
            // Gambar ikut sudut membulat kartu (tanpa ini sudut atas gambar tampak terpotong lurus).
            v.setClipToOutline(true);
            image.asStrip();
            View text = v.findViewById(R.id.layout_hero_info);
            if (tablet) {
                TabletUi.Shade shade = v.findViewById(R.id.view_hero_shade);
                text.addOnLayoutChangeListener((x, l, t, r, b, ol, ot, or, ob) -> shade.setText(r, false));
            } else {
                Shade shade = v.findViewById(R.id.view_hero_shade);
                text.addOnLayoutChangeListener((x, l, t, r, b, ol, ot, or, ob) -> shade.setTextTop(t + kicker.getTop()));
            }
            info = new TextView(activity);
            // Teks di atas gambar, jadi tetap terang di tema Terang.
            info.setTextColor(0xFFD6D3CD);
            info.setTextSize(12);
            info.setTypeface(android.graphics.Typeface.MONOSPACE);
            info.setSingleLine(true);
            info.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if (!tablet) ((ViewGroup) v.findViewById(R.id.layout_hero_chips)).addView(info, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            v.setOnClickListener(x -> activity.startActivity(AnimeAdapter.detailIntent(activity, item)));
            v.findViewById(R.id.btn_hero_info).setOnClickListener(x -> v.performClick());
            play.setOnClickListener(x -> {
                Intent i = AnimeAdapter.detailIntent(activity, item);
                i.putExtra("autoplay", true);
                // Riwayat bisa datang dari perangkat lain lewat sinkron: kirim episodenya.
                if (resumeEp > 0) i.putExtra("resume_ep", resumeEp);
                if (newEp > 0) i.putExtra("play_ep", newEp);
                activity.startActivity(i);
            });
            fav.setOnClickListener(x -> {
                boolean on = !Boolean.TRUE.equals(favs.get(TvHomeRows.slugOf(item)));
                favs.put(TvHomeRows.slugOf(item), on);
                renderFav(on);
                home.saveFav(item, on);
            });
        }

        void bind(JSONObject o) {
            item = o;
            String slug = TvHomeRows.slugOf(o);
            title.setText(o.optString("title", ""));
            int ep = rowTitle.startsWith("Lanjutkan") ? o.optInt("episode", 0) : 0;
            newEp = ep > 0 && o.optBoolean("new_episode", false) ? ep + 1 : 0;
            resumeEp = ep;
            play.setText(newEp > 0 ? "Tonton · Ep " + newEp : ep > 0 ? "Lanjutkan · Ep " + ep : "Tonton · Ep 1");
            kicker.setText(fromPool ? "Sorotan musim ini" : rowTitle);
            info.setText(infoOf(o));
            info.setVisibility(info.length() == 0 ? View.GONE : View.VISIBLE);
            if (tablet) bindTablet(o);
            bindImage(o, slug);

            Boolean known = "Favorit".equals(rowTitle) ? Boolean.TRUE : favs.get(slug);
            renderFav(Boolean.TRUE.equals(known));
            if (known == null) home.fetchFav(slug, on -> {
                if (!favs.containsKey(slug)) favs.put(slug, on);
                if (slug.equals(TvHomeRows.slugOf(item))) renderFav(Boolean.TRUE.equals(favs.get(slug)));
            });
        }

        /** Tablet: gambar mengisi tiga perempat kanan kartu, teks paling lebar 520dp atau sedikit di atas separuh kartu. */
        private void bindTablet(JSONObject o) {
            int card = TabletUi.px(activity, TabletUi.contentWidthDp(activity));
            ((ViewGroup.MarginLayoutParams) image.getLayoutParams()).leftMargin = card / 4;
            View text = itemView.findViewById(R.id.layout_hero_info);
            // Tidak lebih sempit dari deret tombolnya (sekitar 390dp termasuk tepi kiri).
            int w = Math.min(card, Math.max(TabletUi.px(activity, 400), Math.min(TabletUi.px(activity, 552), Math.round(card * 0.56f))));
            text.getLayoutParams().width = w;
            TabletUi.chips(itemView.findViewById(R.id.layout_hero_chips), o, w - text.getPaddingStart());
            TextView synopsis = itemView.findViewById(R.id.tv_hero_synopsis);
            synopsis.setText(o.optString("synopsis", ""));
            synopsis.setVisibility(synopsis.length() == 0 ? View.GONE : View.VISIBLE);
            itemView.requestLayout();
        }

        /** Banner dulu, lalu gambar HD 16:9 bila halaman ini masih menampilkan judul yang sama. */
        private void bindImage(JSONObject o, String slug) {
            String img = o.optString("banner", "");
            if (img.isEmpty()) img = o.optString("poster_hd", "");
            if (img.isEmpty()) {
                img = o.optString("poster", "").replace("/cover/medium/", "/cover/large/")
                        .replace("/cover/small/", "/cover/large/");
            }
            String key = slug + img;
            if (key.equals(imageKey)) return;
            imageKey = key;
            image.setImageBitmap(null); // halaman daur ulang: jangan tampilkan gambar judul lain
            ImageLoader.load(img, image, 720, 400);
            int w = activity.getResources().getDisplayMetrics().widthPixels;
            BackdropView.findHd(slug, o.optString("title", ""), url -> {
                if (key.equals(imageKey) && !activity.isFinishing()) ImageLoader.load(url, image, w, w * 9 / 16);
            });
        }

        private void renderFav(boolean on) {
            int icon = on ? R.drawable.ic_ph_heart_filled : R.drawable.ic_ph_heart;
            ColorStateList tint = ColorStateList.valueOf(on ? Palette.accentText : Palette.text);
            if (fav instanceof ImageView) {
                ((ImageView) fav).setImageResource(icon);
                ((ImageView) fav).setImageTintList(tint);
            } else {
                ((TextView) fav).setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
                ((TextView) fav).setCompoundDrawableTintList(tint);
            }
            fav.setContentDescription(on ? "Hapus dari favorit" : "Tambah ke favorit");
        }
    }

    private static CharSequence infoOf(JSONObject o) {
        List<String> parts = new ArrayList<>();
        double score = o.optDouble("score", 0);
        if (score > 0) parts.add("★ " + String.format(Locale.US, "%.1f", score));
        String type = o.optString("type", "");
        if (!type.isEmpty()) parts.add(type.toUpperCase(Locale.ROOT));
        String eps = o.optString("eps", ""), count = o.optString("eps_counter", "");
        if (!eps.isEmpty() && !"?".equals(eps) && !"0".equals(eps)) parts.add(eps + " eps");
        else if (!count.isEmpty() && !count.startsWith("?")) parts.add(count + " eps");
        JSONArray genres = o.optJSONArray("genres");
        for (int i = 0; genres != null && i < genres.length() && i < 2; i++) {
            if (!genres.optString(i, "").isEmpty()) parts.add(genres.optString(i));
        }
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (String part : parts) {
            if (sb.length() > 0) sb.append(" · ", new ForegroundColorSpan(0x99FFFFFF), 0);
            int start = sb.length();
            sb.append(part);
            if (part.startsWith("★")) sb.setSpan(new ForegroundColorSpan(Palette.accent), start, start + 1, 0);
        }
        return sb;
    }

    /**
     * Bayangan di antara gambar dan teks. Mulai gelap tepat di atas baris teks pertama, jadi judul dua baris tetap
     * terbaca di gambar terang dan bagian atas gambar tetap bersih.
     */
    static final class Shade extends View {
        /** Tinggi baris teks pertama (bagian tinggi kartu) untuk judul satu baris; POSITIONS dibuat untuk nilai ini. */
        private static final float BASE = 0.41f;
        private static final float[] POSITIONS = {0, 0.125f, 0.25f, 0.375f, 0.5f, 0.625f, 1};
        private static final int[] COLORS = {0, 0x14000000, 0x4D000000, 0x8C000000, 0xAD000000, 0xBF000000, 0xE0000000};
        private final Paint paint = new Paint(Paint.DITHER_FLAG);
        private int textTop;

        public Shade(Context context, AttributeSet attrs) {
            super(context, attrs);
        }

        void setTextTop(int top) {
            if (top == textTop) return;
            textTop = top;
            update();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            update();
        }

        private void update() {
            if (getHeight() == 0) return;
            float top = Math.max(0.2f, Math.min(0.6f, textTop / (float) getHeight()));
            float[] at = new float[POSITIONS.length];
            for (int i = 0; i < at.length; i++) {
                at[i] = POSITIONS[i] < BASE ? POSITIONS[i] * top / BASE
                        : top + (POSITIONS[i] - BASE) * (1 - top) / (1 - BASE);
            }
            paint.setShader(new LinearGradient(0, 0, 0, getHeight(), COLORS, at, Shader.TileMode.CLAMP));
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        }
    }

    /** Titik penanda: aktif 16x4dp, lainnya 4x4dp. Digambar sendiri supaya ikut bergerak tanpa layout ulang. */
    static final class Dots extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int count;
        private float position;
        private boolean insideCard;

        public Dots(Context context, AttributeSet attrs) {
            super(context, attrs);
        }

        /** Tablet: rata kanan di atas gambar, warnanya tidak ikut tema. */
        void setInsideCard(boolean on) {
            insideCard = on;
        }

        void setCount(int n, int index) {
            count = n;
            setPosition(index);
        }

        void setPosition(float p) {
            position = p;
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (count < 2) return;
            float dp = getResources().getDisplayMetrics().density, top = getHeight() / 2f - 2 * dp;
            float x = (getWidth() - (count * 8 + 8) * dp) / (insideCard ? 1f : 2f), at = position % count;
            for (int i = 0; i < count; i++) {
                float far = Math.abs(i - at);
                float on = Math.max(0, 1 - Math.min(far, count - far));
                float w = (4 + 12 * on) * dp;
                paint.setColor(ColorUtils.blendARGB(insideCard ? 0x99FFFFFF : Palette.textHint,
                        insideCard ? Palette.IMG_TEXT : Palette.text, on));
                canvas.drawRoundRect(x, top, x + w, top + 4 * dp, 2 * dp, 2 * dp, paint);
                x += w + 4 * dp;
            }
        }
    }
}
