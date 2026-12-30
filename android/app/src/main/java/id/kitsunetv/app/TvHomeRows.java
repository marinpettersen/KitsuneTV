package id.kitsunetv.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Parcelable;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Beranda TV berbentuk baris (judul baris + daftar kartu horizontal), dipakai di tab "Beranda".
 * Kiri/kanan bergeser di dalam baris, atas/bawah pindah baris dengan kolom terdekat,
 * kiri di kartu pertama kembali ke sidebar.
 */
final class TvHomeRows {

    interface Host {
        boolean isSafeModeEnabled();
        boolean isAdultAnime(JSONObject anime);
        /** Tab sidebar yang aktif, tujuan fokus saat kiri ditekan di kartu pertama. */
        View sidebarTarget();
        /** true bila tab ada di menu atas: atas (bukan kiri) dari tepi beranda menuju tab aktif. */
        boolean topMenu();
        /** Baris yang terlihat saat aplikasi dibuka sudah selesai dimuat (berhasil maupun gagal). */
        void onFirstRowsLoaded();
    }

    // {judul, endpoint, "1" jika data pribadi (lokal, dimuat ulang saat kembali ke beranda)}
    private static final String[][] ROWS = {
            {"Lanjutkan menonton", "/api/history", "1"},
            {"Tayang hari ini", "/api/schedule?day=today", ""},
            {"Musim ini", "/api/seasonal?which=now&page=1", ""},
            {"Masih tayang", "/api/seasonal?which=airing&page=1", ""},
            {"Favorit", "/api/bookmarks", "1"},
            {"Populer", "/api/catalog?page=1", ""},
    };
    private static final int MAX_ITEMS_PER_ROW = 20;
    /** Jumlah baris teratas ROWS yang ditunggu layar pembuka. */
    private static final int FIRST_ROWS = 3;
    /** Jeda sebelum baris yang gagal dimuat dicoba lagi; jeda terakhir dipakai seterusnya. */
    private static final long[] RETRY_MS = {2000L, 5000L, 15000L, 30000L};
    /** Balasan kosong bisa berarti sumbernya sedang gagal, jadi dicoba lagi sebanyak ini sebelum dianggap memang kosong. */
    private static final int EMPTY_RETRIES = 2;
    private static final int SKELETON_CARDS = 8;

    private static final class Row {
        final String title, endpoint;
        final boolean personal;
        final AnimeAdapter adapter;
        List<JSONObject> items = new ArrayList<>();
        Parcelable scrollState;
        /** Permintaan yang sedang ditunggu, null bila tidak ada. Balasan dari permintaan lain diabaikan. */
        Object request;
        String requested = "";
        Runnable retry;
        int failures;
        /** Sudah pernah selesai dicoba, berhasil maupun gagal. */
        boolean tried;

        Row(String title, String endpoint, boolean personal, AnimeAdapter adapter) {
            this.title = title;
            this.endpoint = endpoint;
            this.personal = personal;
            this.adapter = adapter;
        }
    }

    private final Activity activity;
    private final RecyclerView rv;
    private final Host host;
    private final Row[] rows = new Row[ROWS.length];
    private final List<Row> shown = new ArrayList<>();
    /** Baris katalog yang belum pernah berisi: tampil sebagai kerangka di tempatnya sendiri. */
    private final List<Row> waiting = new ArrayList<>();
    private final RowsAdapter rowsAdapter = new RowsAdapter();
    private final RecyclerView.RecycledViewPool cardPool = new RecyclerView.RecycledViewPool();
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private int lastRow = 0, lastCol = 0;
    private boolean paused = false;

    // Hero: anime yang sedang disorot (gambar besar, judul, info, tombol aksi).
    private final View home;
    private final BackdropView heroImage;
    private final TextView heroKicker, heroTitle, heroSynopsis, heroPlay;
    private final ViewGroup heroChips;
    private final ImageView heroFav, heroInfo;
    private JSONObject heroItem;
    private String heroImageKey = ""; // slug + alamat gambar yang terakhir dipasang
    private boolean heroFavOn = false;
    private int heroResumeEp = 0;
    /** Episode baru (terakhir + 1) bila episode terakhir sudah selesai; 0 bila tidak ada. */
    private int heroNewEp = 0;
    private final Runnable heroFromFocus = this::showHeroFromFocus;

    /** HP (Figma Phone): kartu 108x144 dengan meta, hero kartu bergeser dengan titik, header 16dp. */
    private final boolean phone;
    /** Tablet (Figma Tablet): baris HP dengan kartu 172x229 dan tepi 24dp. */
    private final boolean tablet;
    private final PhoneHeroPager heroPager;

    TvHomeRows(Activity activity, RecyclerView rv, Host host) {
        this.activity = activity;
        this.rv = rv;
        this.host = host;
        this.phone = !TvFocusHelper.isTv(activity);
        this.tablet = TabletUi.is(activity);
        View parent = (View) rv.getParent();
        home = parent != null && parent.getId() == R.id.layout_tv_home ? parent : rv;
        // HP: tiap kartu sorotan punya view sendiri di heroPager, jadi field hero di bawah hanya untuk TV.
        View pager = phone ? home.findViewById(R.id.rv_hero_pager) : null;
        heroPager = pager == null ? null : new PhoneHeroPager(activity, (RecyclerView) pager,
                home.findViewById(R.id.layout_hero_dots), this);
        View hero = phone ? new View(activity) : home;
        heroImage = phone ? null : activity.findViewById(R.id.iv_hero_backdrop);
        if (heroImage != null) heroImage.setFloor(0.38f, 0.6f); // baris kartu mulai di sekitar separuh layar
        heroKicker = hero.findViewById(R.id.tv_hero_kicker);
        heroTitle = hero.findViewById(R.id.tv_hero_title);
        heroChips = hero.findViewById(R.id.layout_hero_chips);
        heroSynopsis = hero.findViewById(R.id.tv_hero_synopsis);
        heroPlay = hero.findViewById(R.id.btn_hero_play);
        heroFav = hero.findViewById(R.id.btn_hero_fav);
        heroInfo = hero.findViewById(R.id.btn_hero_info);
        setupHeroButtons();
        if (heroImage != null) ((View) heroTitle.getParent()).addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> heroImage.setTextRight(heroTextRight((ViewGroup) v)));
        float d = activity.getResources().getDisplayMetrics().density;
        density = d;
        int cardW = tablet ? TabletUi.cardWidthPx(activity) : Math.round((phone ? 108 : 132) * d);
        // 160dp: kartu + judul + zoom fokus harus muat di bawah hero (±230dp di layar 540dp).
        // HP: poster 108x144 sesuai Figma.
        int posterH = tablet ? cardW * 4 / 3 : Math.round((phone ? 144 : 160) * d);
        for (int i = 0; i < ROWS.length; i++) {
            AnimeAdapter a = new AnimeAdapter(activity);
            a.setCompactCard(cardW, posterH);
            rows[i] = new Row(ROWS[i][0], ROWS[i][1], "1".equals(ROWS[i][2]), a);
            if (ROWS[i][0].startsWith("Lanjutkan")) {
                a.setOnItemOptions(this::showContinueOptions);
                a.setOptionsEnabled(true);
            }
        }
        cardPool.setMaxRecycledViews(AnimeAdapter.VIEW_TYPE_ANIME, 24);

        LinearLayoutManager lm = new LinearLayoutManager(activity) {
            @Override
            protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extra) {
                // Siapkan baris di atas & bawah layar agar atas/bawah selalu punya target fokus.
                extra[0] = getHeight();
                extra[1] = getHeight();
            }

            @Override
            public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child,
                                                         @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
                // Baris yang difokus selalu ditaruh di atas (seperti Netflix/YouTube TV).
                int dy = child.getTop() - parent.getPaddingTop();
                if (dy == 0) return false;
                // Langsung lompat, tanpa animasi: GPU MiTV-MOSR4 tidak sanggup menggambar ulang
                // satu layar poster per frame, animasi gulir justru membuat remote terasa berat.
                parent.scrollBy(0, dy);
                return true;
            }
        };
        rv.setLayoutManager(lm);
        rv.setItemAnimator(null);
        rv.setAdapter(rowsAdapter);
        rv.setFocusable(false); // tanpa kartu, daftar kosong ikut menerima fokus dan remote tampak mati

        rv.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            int[] pos = positionOf(newFocus);
            if (isHeroButton(newFocus) || bentoIndex(newFocus) >= 0) setHeroCollapsed(false);
            if (pos != null) {
                // Hero ikut tergulir: menyingkir saat fokus turun melewati baris pertama.
                setHeroCollapsed(pos[0] > 0);
                lastRow = pos[0];
                lastCol = pos[1];
                // Tunggu remote berhenti sebentar supaya gambar hero tidak dimuat tiap tekan tombol.
                rv.removeCallbacks(heroFromFocus);
                rv.postDelayed(heroFromFocus, 260);
            }
        });
    }

    /** Tablet diputar: ukuran kartu mengikuti jumlah kolom yang baru. */
    void resize() {
        int cardW = TabletUi.cardWidthPx(activity);
        for (Row r : rows) {
            r.adapter.setCompactCard(cardW, cardW * 4 / 3);
            r.adapter.notifyDataSetChanged();
        }
        rowsAdapter.notifyDataSetChanged();
        if (heroPager != null) heroPager.resize();
    }

    void setVisible(boolean visible) {
        home.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (home != rv) rv.setVisibility(View.VISIBLE);
        showBackdrop();
        // HP: beranda dibungkus NestedScrollView agar hero ikut tergulir bersama baris.
        View outer = (View) home.getParent();
        if (outer != null && outer.getId() == R.id.sv_phone_home) outer.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ hero

    private boolean heroEnabled = true;
    private int rowsTopMargin = -1;
    private final float density;
    /** Tampilan Grid: bento di atas (sorotan + 4 tayangan hari ini), baris kartu lanskap di bawah. */
    private boolean grid = false;
    private FrameLayout bento;
    /** 0 = sorotan besar, 1-4 = kartu kecil (kiri atas, kanan atas, kiri bawah, kanan bawah). */
    private final AnimeAdapter.AnimeViewHolder[] bentoCards = new AnimeAdapter.AnimeViewHolder[5];
    private final View[] bentoSkeletons = new View[5];
    private android.widget.LinearLayout heroSkeleton;
    private AnimeAdapter bentoBig, bentoSmall;
    private int lastBento = 0;
    private int wideW, wideH;

    /** "modern" (hero + baris), "grid" (bento + baris lanskap) atau "klasik" (baris tanpa hero). */
    void setLayoutMode(String mode) {
        boolean g = !phone && "grid".equals(mode);
        boolean klasik = "klasik".equals(mode);
        for (Row r : rows) {
            if (r.adapter.setKlasikStyle(klasik)) r.adapter.notifyDataSetChanged();
        }
        boolean changed = g != grid;
        if (changed) {
            // Lepas adapter dulu: daur ulang baris menyimpan posisi gulir, jadi baru dikosongkan sesudahnya
            // (sebelum hero diisi, supaya hero menyorot judul pertama).
            rv.setAdapter(null);
            cardPool.clear();
            for (Row r : rows) r.scrollState = null;
            lastRow = 0;
            lastCol = 0;
        }
        grid = g;
        if (grid && bento == null) buildBento();
        setHeroEnabled(!klasik && !grid);
        if (!changed) return;
        setClipForWide();
        for (Row r : rows) {
            r.adapter.setWideCard(grid ? wideW : 0, grid ? wideH : 0);
        }
        rv.setAdapter(rowsAdapter);
        if (grid) bindBento();
        showHeroPlaceholder();
    }

    private int px(float dp) {
        return Math.round(dp * density);
    }

    /**
     * Grid memakai 4 kolom kartu 16:9 dengan jarak 16dp (Figma: 214x120 di 960dp). Beranda dilebarkan
     * 8dp ke tiap sisi supaya margin kartu memberi ruang zoom fokus tanpa menggeser kolom.
     */
    private void buildBento() {
        int content = activity.getResources().getDisplayMetrics().widthPixels - px(host.topMenu() ? 56 : 88);
        wideW = (content - px(48)) / 4;
        wideH = wideW * 9 / 16;
        bento = new FrameLayout(activity);
        bento.setClipChildren(false);
        bentoBig = new AnimeAdapter(activity);
        bentoBig.setWideCard(wideW * 2 + px(16), wideH * 2 + px(12));
        bentoSmall = new AnimeAdapter(activity);
        bentoSmall.setWideCard(wideW, wideH);
        for (int i = 0; i < bentoCards.length; i++) {
            AnimeAdapter a = i == 0 ? bentoBig : bentoSmall;
            AnimeAdapter.AnimeViewHolder h =
                    (AnimeAdapter.AnimeViewHolder) a.createViewHolder(bento, AnimeAdapter.VIEW_TYPE_WIDE);
            bentoCards[i] = h;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) h.itemView.getLayoutParams();
            if (i > 0) {
                lp.leftMargin = (2 + (i - 1) % 2) * (wideW + px(16)) + px(8);
                lp.topMargin = (i - 1) / 2 * (wideH + px(12)) + px(6);
            }
            h.itemView.setVisibility(View.INVISIBLE);
            bentoSkeletons[i] = skeletonBlock(8);
            bento.addView(bentoSkeletons[i], new FrameLayout.LayoutParams(lp));
            bento.addView(h.itemView, lp);
        }
        // Kartu besar: zoom lebih kecil agar tidak terpotong tepi.
        TvFocusHelper.attachFocusScale(bentoCards[0].itemView, 1.03f, 0f);
        bentoCards[0].tvTitle.setTextSize(22);
        bentoCards[0].tvMeta.setTextSize(13);
        ((ViewGroup) home).addView(bento, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 2 * (wideH + px(12))));
    }

    private void setClipForWide() {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) home.getLayoutParams();
        lp.leftMargin = lp.rightMargin = grid ? -px(8) : 0;
        home.setLayoutParams(lp);
        ViewGroup parent = (ViewGroup) home.getParent();
        parent.setClipChildren(!grid);
        ((ViewGroup) parent.getParent()).setClipChildren(!grid);
        ((ViewGroup) parent.getParent()).setClipToPadding(!grid);
    }

    /** Isi bento dari baris "Musim ini" (sorotan) dan "Tayang hari ini" (4 judul di sekitar jam sekarang). */
    private void bindBento() {
        if (!grid || bento == null) return;
        List<JSONObject> season = rowItems("Musim ini"), today = rowItems("Tayang hari ini");
        // 2 judul terakhir yang sudah tayang + 2 berikutnya; jadwal sudah terurut jam.
        int aired = 0;
        for (JSONObject o : today) if (o.optLong("airing_at") * 1000L <= System.currentTimeMillis()) aired++;
        int from = Math.max(0, Math.min(aired - 2, today.size() - 4));
        bindBentoCard(0, bentoBig, season.isEmpty() ? new ArrayList<>() : season.subList(0, 1), 0);
        bentoSmall.setData(today.subList(from, Math.min(today.size(), from + 4)));
        for (int i = 1; i < bentoCards.length; i++) {
            bindBentoCard(i, bentoSmall, null, i - 1);
        }
        if (!season.isEmpty()) {
            JSONObject o = season.get(0);
            List<String> parts = new ArrayList<>();
            String cnt = o.optString("eps_counter", "");
            if (!cnt.isEmpty() && !cnt.startsWith("?")) parts.add("Ep " + cnt);
            String dur = o.optString("duration", "").replace("m", "").trim();
            if (!dur.isEmpty()) parts.add(dur + " mnt");
            if (!o.optString("sub", "").isEmpty()) parts.add("SUB");
            if (!parts.isEmpty()) bentoCards[0].tvMeta.setText(android.text.TextUtils.join(" · ", parts));
            bentoCards[0].itemView.findViewById(R.id.tv_wide_kicker).setVisibility(View.VISIBLE);
            loadBentoHd(o, bentoCards[0].ivPoster);
        }
    }

    /** Kartu besar: gambar HD dimuat di luar layar dulu, baru menggantikan banner tanpa kedip abu-abu. */
    private void loadBentoHd(JSONObject item, ImageView card) {
        String banner = AnimeAdapter.wideImage(item);
        BackdropView.findHd(slugOf(item), item.optString("title", ""), url -> ImageLoader.load(url, new ImageView(activity) {
            @Override
            public void setImageBitmap(android.graphics.Bitmap bm) {
                if (!banner.equals(card.getTag())) return; // kartu sudah berganti judul
                card.setTag(url);
                card.setImageBitmap(bm);
            }
        }, 2 * wideW, 2 * wideH));
    }

    private void bindBentoCard(int slot, AnimeAdapter a, List<JSONObject> data, int position) {
        if (data != null) a.setData(data);
        boolean has = position < a.getItemCount();
        if (has) a.bindViewHolder(bentoCards[slot], position);
        bentoCards[slot].itemView.setVisibility(has ? View.VISIBLE : View.INVISIBLE);
    }

    private List<JSONObject> rowItems(String title) {
        for (Row r : rows) if (r.title.equals(title)) return r.items;
        return new ArrayList<>();
    }

    private int bentoIndex(View v) {
        if (v == null) return -1;
        for (int i = 0; i < bentoCards.length; i++) {
            if (bentoCards[i] != null && bentoCards[i].itemView == v) return i;
        }
        return -1;
    }

    private boolean bentoShown(int i) {
        return grid && bentoCards[i] != null && bentoCards[i].itemView.getVisibility() == View.VISIBLE;
    }

    /** Fokus ke bento (kartu terakhir bila masih ada). @return false bila bento kosong. */
    private boolean focusBento() {
        if (!grid) return false;
        for (int k = 0; k <= bentoCards.length; k++) {
            int i = k == 0 ? lastBento : k - 1;
            if (bentoShown(i)) {
                setHeroCollapsed(false);
                bentoCards[i].itemView.requestFocus();
                return true;
            }
        }
        return false;
    }

    /** Kiri/kanan/atas/bawah di dalam bento; bawah dari baris terbawah ke "Lanjutkan menonton". */
    private boolean handleBentoKey(int kc, int i) {
        int to = -1;
        switch (kc) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (i == 0) {
                    if (!host.topMenu()) focusTop();
                } else {
                    to = i == 1 || i == 3 ? 0 : i - 1;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (i == 0) to = 1;
                else if (i == 1 || i == 3) to = i + 1;
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (i >= 3) to = i - 2;
                else focusTop();
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if ((i == 1 || i == 2) && bentoShown(i + 2)) {
                    to = i + 2;
                } else {
                    lastBento = i;
                    // Kolom di bawah kartu asal: besar/kiri -> 0, kartu kecil -> kolom 3 atau 4.
                    int col = i == 0 ? 0 : 2 + (i - 1) % 2;
                    focusRowAtX(0, col * (wideW + px(16)));
                }
                break;
            default:
                return false;
        }
        if (to >= 0 && bentoShown(to)) {
            lastBento = to;
            bentoCards[to].itemView.requestFocus();
        }
        return true;
    }

    private boolean hasHero() {
        return heroEnabled && heroTitle != null && heroPlay != null;
    }

    /** Tampilan Klasik: sembunyikan hero, baris kembali mulai dari atas. */
    void setHeroEnabled(boolean on) {
        if (home == rv) return;
        heroEnabled = on;
        heroCollapsed = false;
        layoutHeader();
        heroItem = null;
        if (on) showHeroFromFocus();
    }

    private boolean heroCollapsed = false;

    /** Tampilkan hero atau bento sesuai mode dan status ciut, lalu atur posisi awal baris. */
    private void layoutHeader() {
        ViewGroup g = (ViewGroup) home;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c == rv) continue;
            boolean on = c == bento ? grid : heroEnabled;
            c.setVisibility(!on ? View.GONE : heroCollapsed ? View.INVISIBLE : View.VISIBLE);
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rv.getLayoutParams();
        if (rowsTopMargin < 0) rowsTopMargin = lp.topMargin;
        lp.topMargin = heroCollapsed ? 0 : grid ? 2 * (wideH + px(12)) : heroEnabled ? rowsTopMargin : 0;
        rv.setLayoutParams(lp);
        showBackdrop();
        showHeroPlaceholder();
    }

    /** TV: gambar hero berada di belakang seluruh layar, jadi hanya tampil bersama hero di Beranda. */
    private void showBackdrop() {
        if (heroImage == null) return;
        heroImage.setVisibility(home.getVisibility() == View.VISIBLE && heroEnabled && !heroCollapsed
                ? View.VISIBLE : View.GONE);
    }

    /** Sembunyikan hero/bento dan naikkan baris ke atas (true), atau kembalikan (false). */
    private void setHeroCollapsed(boolean collapsed) {
        if (home == rv || !(heroEnabled || grid) || collapsed == heroCollapsed) return;
        heroCollapsed = collapsed;
        layoutHeader();
    }

    private boolean isHeroButton(View v) {
        return v != null && (v == heroPlay || v == heroFav || v == heroInfo);
    }

    private void showHeroFromFocus() {
        if (shown.isEmpty() || lastRow >= shown.size()) return;
        Row r = shown.get(lastRow);
        if (lastCol < r.items.size()) setHero(r.items.get(lastCol), r);
    }

    private void setHero(JSONObject item, Row row) {
        if (!hasHero() || item == null) return;
        String slug = slugOf(item);
        if (heroItem != null && slug.equals(slugOf(heroItem))) return;
        heroItem = item;
        showHeroPlaceholder();

        heroTitle.setText(item.optString("title", ""));
        renderChips(item);
        String syn = item.optString("synopsis", "").replaceAll("<[^>]*>", "").trim();
        heroSynopsis.setText(syn);
        heroSynopsis.setVisibility(syn.isEmpty() ? View.GONE : View.VISIBLE);
        // Sinopsis 1 baris; judul 2 baris tanpa sinopsis, supaya tombol tidak menimpa baris kartu.
        heroTitle.post(() -> heroSynopsis.setVisibility(
                syn.isEmpty() || heroTitle.getLineCount() > 1 ? View.GONE : View.VISIBLE));

        // "episode" di baris riwayat = progres; di baris lain = episode terbaru yang tayang.
        int ep = row.title.startsWith("Lanjutkan") ? item.optInt("episode", 0) : 0;
        heroNewEp = ep > 0 && item.optBoolean("new_episode", false) ? ep + 1 : 0;
        heroPlay.setText(heroNewEp > 0 ? "Tonton · Ep " + heroNewEp + " (baru)"
                : ep > 0 ? "Lanjutkan · Ep " + ep : "Tonton");
        heroResumeEp = ep;
        // Kicker = nama baris; episode baru diberi penanda hijau "● Ep N baru".
        if (heroNewEp > 0) {
            String badge = "Ep " + heroNewEp + " baru";
            android.text.SpannableString k = new android.text.SpannableString(row.title + "   ● " + badge);
            int at = row.title.length() + 3;
            k.setSpan(new android.text.style.ForegroundColorSpan(Palette.success), at, k.length(), 0);
            heroKicker.setText(k);
        } else {
            heroKicker.setText(row.title);
        }

        // Banner landscape AniList bila ada; poster resolusi tinggi sebagai cadangan.
        String banner = item.optString("banner", "");
        String img = !banner.isEmpty() ? banner : item.optString("poster_hd", "");
        if (img.isEmpty()) {
            // Riwayat hanya menyimpan cover AniList ukuran sedang; folder /cover/large/ berisi
            // berkas yang sama dalam resolusi tertinggi (= coverImage.extraLarge di API AniList).
            img = item.optString("poster", "").replace("/cover/medium/", "/cover/large/")
                    .replace("/cover/small/", "/cover/large/");
        }
        if (heroImage != null && !(slug + img).equals(heroImageKey)) {
            heroImageKey = slug + img;
            loadHeroImage(img, item, 640, 360);
        }
        heroFavOn = "Favorit".equals(row.title);
        renderHeroFav();
        if (!heroFavOn) checkHeroFav(slug);
    }

    /** Tepi kanan isi hero yang benar-benar terpakai: teks per baris, chip, dan tombol. */
    private static int heroTextRight(ViewGroup info) {
        int right = 0;
        for (int i = 0; i < info.getChildCount(); i++) {
            View c = info.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE) continue;
            if (c instanceof TextView) {
                android.text.Layout text = ((TextView) c).getLayout();
                for (int k = 0; text != null && k < text.getLineCount(); k++) {
                    right = Math.max(right, c.getLeft() + Math.round(text.getLineRight(k)));
                }
            } else if (c instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) c;
                for (int k = 0; k < g.getChildCount(); k++) {
                    if (g.getChildAt(k).getVisibility() == View.VISIBLE) right = Math.max(right, c.getLeft() + g.getChildAt(k).getRight());
                }
            }
        }
        int[] at = new int[2];
        info.getLocationInWindow(at);
        return at[0] + right;
    }

    /** Banner dulu, lalu gambar HD 16:9 bila judul yang disorot masih sama. */
    private void loadHeroImage(String img, JSONObject item, int w, int h) {
        heroImage.markStale();
        ImageLoader.load(img, heroImage, w, h);
        int sw = activity.getResources().getDisplayMetrics().widthPixels;
        String slug = slugOf(item);
        BackdropView.findHd(slug, item.optString("title", ""), url -> {
            // Bandingkan slug: data beranda bisa dimuat ulang sehingga objeknya berganti untuk judul yang sama.
            if (heroItem != null && slug.equals(slugOf(heroItem)) && !activity.isFinishing()) ImageLoader.load(url, heroImage, sw, sw * 9 / 16);
        });
    }

    static String slugOf(JSONObject o) {
        String s = o.optString("id", "");
        return s.isEmpty() ? o.optString("slug", "") : s;
    }

    private static List<String> chipsOf(JSONObject o) {
        List<String> parts = new ArrayList<>();
        double score = o.optDouble("score", 0);
        if (score > 0) parts.add("★ " + String.format(java.util.Locale.US, "%.1f", score));
        String season = o.optString("season", "");
        if (!season.isEmpty()) parts.add(season);
        int ep = o.optInt("episode", 0);
        String cnt = o.optString("eps_counter", "");
        String eps = o.optString("eps", "");
        if (ep > 0) parts.add("Terakhir Ep " + ep);
        else if (!cnt.isEmpty() && !cnt.startsWith("?")) parts.add(cnt + " Episode");
        else if (!eps.isEmpty() && !"?".equals(eps) && !"0".equals(eps)) parts.add(eps + " Episode");
        String time = o.optString("time", "");
        if (!time.isEmpty()) parts.add("Tayang " + time);
        String type = o.optString("type", "");
        if (!type.isEmpty()) parts.add(type);
        JSONArray genres = o.optJSONArray("genres");
        for (int i = 0; genres != null && i < genres.length() && i < 3; i++) {
            String g = genres.optString(i, "");
            if (!g.isEmpty()) parts.add(g);
        }
        return parts;
    }

    /** Chip info di hero; chip yang tidak muat di lebar kolom hero disembunyikan. */
    private void renderChips(JSONObject item) {
        if (heroChips == null) return;
        heroChips.removeAllViews();
        int padH = Math.round(10 * density), padV = Math.round(3 * density), gap = Math.round(6 * density);
        for (String text : chipsOf(item)) {
            TextView c = new TextView(activity);
            if (text.startsWith("★")) {
                android.text.SpannableString sp = new android.text.SpannableString(text);
                sp.setSpan(new android.text.style.ForegroundColorSpan(Palette.warning), 0, 1, 0);
                c.setText(sp);
            } else {
                c.setText(text);
            }
            c.setTextColor(Palette.text);
            c.setTextSize(12);
            c.setSingleLine(true);
            c.setBackgroundResource(R.drawable.bg_hero_chip);
            c.setPadding(padH, padV, padH, padV);
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (heroChips.getChildCount() > 0) lp.setMarginStart(gap);
            heroChips.addView(c, lp);
        }
        heroChips.setVisibility(heroChips.getChildCount() > 0 ? View.VISIBLE : View.GONE);
        heroChips.post(() -> {
            // Chip terakhir dihimpitkan LinearLayout ke sisa lebar, jadi yang dibandingkan lebar aslinya.
            int left = heroChips.getWidth();
            for (int i = 0; i < heroChips.getChildCount(); i++) {
                TextView c = (TextView) heroChips.getChildAt(i);
                left -= (i > 0 ? gap : 0) + 2 * padH + (int) Math.ceil(c.getPaint().measureText(c.getText().toString()));
                if (left < 0) c.setVisibility(View.GONE);
            }
        });
    }

    private void renderHeroFav() {
        if (heroFav == null) return;
        heroFav.setImageResource(heroFavOn ? R.drawable.ic_check : R.drawable.ic_add);
        heroFav.setContentDescription(heroFavOn ? "Hapus dari favorit" : "Tambah ke favorit");
    }

    private void checkHeroFav(final String slug) {
        fetchFav(slug, on -> {
            if (heroItem != null && slug.equals(slugOf(heroItem))) {
                heroFavOn = on;
                renderHeroFav();
            }
        });
    }

    /** Tanya backend apakah judul ini favorit; done dipanggil di UI thread. */
    void fetchFav(final String slug, java.util.function.Consumer<Boolean> done) {
        io.execute(() -> {
            boolean on = false;
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/bookmarks/check?slug="
                        + java.net.URLEncoder.encode(slug, "UTF-8")).openConnection();
                c.setConnectTimeout(3000);
                c.setReadTimeout(3000);
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject d = new JSONObject(sb.toString()).optJSONObject("data");
                on = d != null && d.optBoolean("bookmarked", false);
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            final boolean result = on;
            activity.runOnUiThread(() -> done.accept(result));
        });
    }

    /** Tahan OK pada kartu Lanjutkan menonton: Detail / Mulai dari awal / Hapus dari riwayat. */
    private void showContinueOptions(JSONObject item) {
        final int ep = item.optInt("episode", 0);
        final int next = ep > 0 && item.optBoolean("new_episode", false) ? ep + 1 : 0;
        final List<String> labels = new ArrayList<>();
        if (next > 0) labels.add("Tonton Ep " + next + " (baru)");
        labels.add("Buka detail");
        if (ep > 0) labels.add("Putar Ep " + ep + " dari awal");
        labels.add("Hapus dari Lanjutkan menonton");
        new android.app.AlertDialog.Builder(activity)
                .setTitle(item.optString("title", ""))
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    String pick = labels.get(which);
                    if (pick.startsWith("Tonton")) {
                        Intent i = AnimeAdapter.detailIntent(activity, item);
                        i.putExtra("autoplay", true);
                        i.putExtra("play_ep", next);
                        activity.startActivity(i);
                    } else if (pick.startsWith("Buka")) {
                        activity.startActivity(AnimeAdapter.detailIntent(activity, item));
                    } else if (pick.startsWith("Putar")) {
                        restartEpisode(item, ep);
                    } else {
                        removeFromContinue(item);
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Buang posisi tersimpan episode ini (lokal + backend), lalu putar dari menit 0. */
    private void restartEpisode(JSONObject item, int ep) {
        final String slug = slugOf(item);
        activity.getSharedPreferences("kitsunetv_player_prefs", Activity.MODE_PRIVATE).edit()
                .remove("prog_" + slug + "_" + ep).remove("dur_" + slug + "_" + ep).apply();
        io.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/progress?slug="
                        + java.net.URLEncoder.encode(slug, "UTF-8") + "&ep=" + ep).openConnection();
                c.setRequestMethod("DELETE");
                c.setConnectTimeout(3000);
                c.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            activity.runOnUiThread(() -> {
                Intent i = AnimeAdapter.detailIntent(activity, item);
                i.putExtra("autoplay", true);
                i.putExtra("play_ep", ep);
                activity.startActivity(i);
            });
        });
    }

    private void removeFromContinue(JSONObject item) {
        final String slug = slugOf(item);
        Toast.makeText(activity, "Dihapus dari Lanjutkan menonton", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/history/"
                        + java.net.URLEncoder.encode(slug, "UTF-8").replace("+", "%20")).openConnection();
                c.setRequestMethod("DELETE");
                c.setConnectTimeout(3000);
                c.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            activity.runOnUiThread(() -> load(true));
        });
    }

    private void setupHeroButtons() {
        if (!hasHero()) return;
        TvFocusHelper.attachFocusScale(heroPlay, 1.06f, 0f);
        if (heroFav != null) TvFocusHelper.attachFocusScale(heroFav, 1.1f, 0f);
        if (heroInfo != null) TvFocusHelper.attachFocusScale(heroInfo, 1.1f, 0f);
        heroPlay.setOnClickListener(v -> {
            if (heroItem == null) return;
            Intent i = AnimeAdapter.detailIntent(activity, heroItem);
            i.putExtra("autoplay", true);
            // Riwayat bisa datang dari perangkat lain lewat sinkron: kirim episodenya.
            if (heroResumeEp > 0) i.putExtra("resume_ep", heroResumeEp);
            if (heroNewEp > 0) i.putExtra("play_ep", heroNewEp);
            activity.startActivity(i);
        });
        if (heroInfo != null) heroInfo.setOnClickListener(v -> {
            if (heroItem != null) activity.startActivity(AnimeAdapter.detailIntent(activity, heroItem));
        });
        if (heroFav != null) heroFav.setOnClickListener(v -> toggleHeroFav());
    }

    private void toggleHeroFav() {
        if (heroItem == null) return;
        heroFavOn = !heroFavOn;
        renderHeroFav();
        saveFav(heroItem, heroFavOn);
    }

    void saveFav(final JSONObject item, final boolean next) {
        Toast.makeText(activity, next ? "Tersimpan ke Favorit" : "Dihapus dari Favorit", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            HttpURLConnection c = null;
            try {
                String slug = slugOf(item);
                if (next) {
                    c = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/bookmarks").openConnection();
                    c.setRequestMethod("POST");
                    c.setRequestProperty("Content-Type", "application/json");
                    c.setDoOutput(true);
                    JSONObject b = new JSONObject();
                    b.put("slug", slug);
                    b.put("title", item.optString("title", ""));
                    b.put("poster", item.optString("poster", ""));
                    b.put("type", item.optString("type", ""));
                    b.put("sub", item.optString("sub", ""));
                    b.put("eps", item.optString("eps", ""));
                    b.put("score", item.optDouble("score", 0));
                    try (java.io.OutputStream os = c.getOutputStream()) {
                        os.write(b.toString().getBytes("UTF-8"));
                    }
                } else {
                    c = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/bookmarks/"
                            + java.net.URLEncoder.encode(slug, "UTF-8").replace("+", "%20")).openConnection();
                    c.setRequestMethod("DELETE");
                }
                c.setConnectTimeout(3000);
                c.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            activity.runOnUiThread(() -> load(true));
        });
    }

    boolean hasRows() {
        return !shown.isEmpty();
    }

    /**
     * Muat baris. personalOnly=true hanya menyegarkan riwayat & favorit (murah, data lokal) dan baris yang
     * sebelumnya gagal.
     */
    void load(boolean personalOnly) {
        if (io.isShutdown()) return; // layar sudah ditutup, misalnya diganti saat tema berubah
        paused = false;
        for (Row row : rows) {
            if (personalOnly && !row.personal && row.failures == 0) continue;
            if (!row.personal && row.items.isEmpty() && !shown.contains(row) && !waiting.contains(row)) {
                waiting.add(row);
                rowsAdapter.notifyItemInserted(adapterPosition(row));
            }
            row.failures = 0;
            request(row);
        }
        showHeroPlaceholder();
    }

    /** Hentikan percobaan ulang selama layar tidak terlihat; load() melanjutkannya. */
    void pause() {
        paused = true;
        for (Row row : rows) rv.removeCallbacks(row.retry);
    }

    private void request(Row row) {
        final boolean safe = host.isSafeModeEnabled();
        final String endpoint = row.endpoint + (row.endpoint.contains("?") ? "&" : "?") + "safe_mode=" + (safe ? "1" : "0");
        // Katalog yang sama masih ditunggu: jangan minta dua kali. Data pribadi selalu diminta ulang karena bisa baru berubah.
        if (row.request != null && !row.personal && endpoint.equals(row.requested)) return;
        rv.removeCallbacks(row.retry);
        final Object request = new Object();
        row.request = request;
        row.requested = endpoint;
        io.execute(() -> {
            List<JSONObject> list = fetch(endpoint, safe);
            activity.runOnUiThread(() -> {
                if (row.request != request || io.isShutdown() || activity.isFinishing()) return;
                row.request = null;
                onLoaded(row, list);
            });
        });
    }

    private void onLoaded(Row row, List<JSONObject> list) {
        boolean empty = list != null && list.isEmpty() && !row.personal;
        boolean again = list == null || (empty && row.failures < EMPTY_RETRIES);
        if (again) {
            // Gagal: isi lama tetap tampil. Percobaan ulang antre di belakang baris lain, dan backend
            // biasanya sudah selesai menyiapkan data dari permintaan sebelumnya.
            long delay = RETRY_MS[Math.min(row.failures, RETRY_MS.length - 1)];
            row.failures++;
            if (row.retry == null) row.retry = () -> request(row);
            if (!paused && home.getVisibility() == View.VISIBLE) rv.postDelayed(row.retry, delay);
            if (waiting.contains(row)) rowsAdapter.notifyItemChanged(adapterPosition(row));
        } else {
            row.failures = 0;
            boolean skeleton = waiting.remove(row);
            if (skeleton && list.isEmpty()) rowsAdapter.notifyItemRemoved(adapterPosition(row));
            applyRow(row, list, skeleton);
        }
        showHeroPlaceholder();
        row.tried = true;
        for (int i = 0; i < FIRST_ROWS; i++) if (!rows[i].tried) return;
        host.onFirstRowsLoaded();
    }

    /** Posisi baris di daftar: baris jadi dan kerangka berbaur menurut urutan ROWS, jadi baris tidak bergeser saat terisi. */
    private int adapterPosition(Row row) {
        int at = 0;
        for (Row r : rows) {
            if (r == row) break;
            if (shown.contains(r) || waiting.contains(r)) at++;
        }
        return at;
    }

    /** Kerangka di tempat banner HP, hero TV, dan bento sampai ada judul untuk ditampilkan. */
    private void showHeroPlaceholder() {
        if (heroPager != null) heroPager.setLoading(!waiting.isEmpty(), skeletonBlock(12).getBackground());
        View info = phone ? null : home.findViewById(R.id.layout_hero_info);
        if (info != null && heroEnabled && !heroCollapsed) {
            // Tombol hero tanpa judul tidak berguna dan bisa mencuri fokus, jadi ikut disembunyikan.
            info.setVisibility(heroItem != null ? View.VISIBLE : View.INVISIBLE);
        }
        if (info != null && heroSkeleton == null && heroItem == null && !waiting.isEmpty()) {
            heroSkeleton = new android.widget.LinearLayout(activity);
            heroSkeleton.setOrientation(android.widget.LinearLayout.VERTICAL);
            int[][] blocks = {{96, 10, 24}, {320, 26, 12}, {240, 18, 14}, {140, 44, 26}}; // lebar, tinggi, jarak atas (dp)
            for (int[] b : blocks) {
                android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(px(b[0]), px(b[1]));
                lp.topMargin = px(b[2]);
                heroSkeleton.addView(skeletonBlock(b[1] == 44 ? 22 : 4), lp);
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = px(12);
            ((ViewGroup) home).addView(heroSkeleton, lp);
        }
        if (heroSkeleton != null) {
            heroSkeleton.setVisibility(heroEnabled && !heroCollapsed && heroItem == null && !waiting.isEmpty()
                    ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; bento != null && i < bentoCards.length; i++) {
            boolean loading = bentoCards[i].itemView.getVisibility() != View.VISIBLE
                    && waiting.contains(rowNamed(i == 0 ? "Musim ini" : "Tayang hari ini"));
            bentoSkeletons[i].setVisibility(loading ? View.VISIBLE : View.GONE);
        }
    }

    private Row rowNamed(String title) {
        for (Row r : rows) if (r.title.equals(title)) return r;
        return null;
    }

    void release() {
        pause();
        io.shutdownNow();
    }

    private List<JSONObject> fetch(String endpoint, boolean safe) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL("http://127.0.0.1:8767" + endpoint).openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(20000);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            JSONObject res = new JSONObject(sb.toString());
            if (!res.optBoolean("success")) return null;
            JSONArray arr = res.optJSONArray("data");
            JSONObject dataObj = res.optJSONObject("data");
            if (arr == null && dataObj != null) {
                arr = dataObj.optJSONArray("results");
                if (arr == null) arr = dataObj.optJSONArray("items");
            }
            List<JSONObject> out = new ArrayList<>();
            if (arr == null) return out;
            // Baris "Masih tayang" tanpa judul yang baru tamat; halaman Jelajah memuatnya dengan judul bagian sendiri.
            boolean airingOnly = endpoint.contains("which=airing");
            for (int i = 0; i < arr.length() && out.size() < MAX_ITEMS_PER_ROW; i++) {
                JSONObject it = arr.optJSONObject(i);
                if (it == null || it.optBoolean("is_header", false)) continue;
                if (airingOnly && it.optBoolean("is_finished", false)) continue;
                if (safe && host.isAdultAnime(it)) continue;
                out.add(it);
            }
            return out;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** @param skeleton baris ini tadinya tampil sebagai kerangka, jadi isinya menggantikan kerangka itu di tempat. */
    private void applyRow(Row row, List<JSONObject> list, boolean skeleton) {
        row.items = list;
        if (grid && (row.title.equals("Musim ini") || row.title.equals("Tayang hari ini"))) bindBento();
        int idx = shown.indexOf(row);
        if (list.isEmpty()) {
            if (idx >= 0) {
                int at = adapterPosition(row);
                shown.remove(idx);
                rowsAdapter.notifyItemRemoved(at);
            }
            return;
        }
        row.adapter.setData(list);
        if (idx >= 0) {
            // Baris sudah tampil: perbarui jumlah judul tanpa rebind (fokus tidak terganggu).
            RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(adapterPosition(row));
            if (vh instanceof RowHolder) bindCount((RowHolder) vh, row);
            return;
        }
        // Sisipkan sesuai urutan ROWS.
        int insertAt = 0;
        for (Row r : rows) {
            if (r == row) break;
            if (shown.contains(r)) insertAt++;
        }
        shown.add(insertAt, row);
        if (skeleton) rowsAdapter.notifyItemChanged(adapterPosition(row));
        else rowsAdapter.notifyItemInserted(adapterPosition(row));
        if (phone) {
            // HP: hero = sorotan dari baris "Musim ini" (5 judul pertama, digeser dengan jari).
            if (heroPager != null) {
                if (row.title.equals("Musim ini")) heroPager.show(list.subList(0, Math.min(5, list.size())), row.title, true);
                else if (heroPager.isEmpty()) heroPager.show(list.subList(0, 1), row.title, false);
            }
            return;
        }
        if (insertAt == 0 && !list.isEmpty() && !isHeroButton(activity.getCurrentFocus())
                && positionOf(activity.getCurrentFocus()) == null) {
            heroItem = null;
            setHero(list.get(0), row);
        }
        if (insertAt == 0 && !rv.canScrollVertically(-1)) rv.scrollToPosition(0);
    }

    // ------------------------------------------------------------------ remote

    /** Kembalikan true bila tombol ditangani di sini. */
    boolean handleKey(KeyEvent event, View focused, boolean focusInSidebar) {
        if (event.getAction() != KeyEvent.ACTION_DOWN || focused == null || shown.isEmpty()) return false;
        int kc = event.getKeyCode();
        boolean dpad = kc == KeyEvent.KEYCODE_DPAD_UP || kc == KeyEvent.KEYCODE_DPAD_DOWN
                || kc == KeyEvent.KEYCODE_DPAD_LEFT || kc == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (!dpad) return false;

        boolean top = host.topMenu();
        if (focusInSidebar && top) {
            if (kc != KeyEvent.KEYCODE_DPAD_DOWN) return false;
            if (hasHero() && heroPlay.getVisibility() == View.VISIBLE) heroPlay.requestFocus();
            else if (!focusBento()) focusRowCol(Math.min(lastRow, shown.size() - 1), lastCol);
            return true;
        }
        if (focusInSidebar) {
            if (kc == KeyEvent.KEYCODE_DPAD_RIGHT) {
                focusRowCol(Math.min(lastRow, shown.size() - 1), lastCol);
                return true;
            }
            return false;
        }

        if (isHeroButton(focused)) {
            switch (kc) {
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    focusRowCol(Math.min(lastRow, shown.size() - 1), lastCol);
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (top) focusTop();
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (focused == heroPlay) {
                        if (top) return true;
                        View target = host.sidebarTarget();
                        if (target != null) target.requestFocus();
                    } else {
                        (focused == heroInfo ? heroFav : heroPlay).requestFocus();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (focused == heroPlay && heroFav != null) heroFav.requestFocus();
                    else if (focused == heroFav && heroInfo != null) heroInfo.requestFocus();
                    return true;
            }
            return false;
        }

        int slot = bentoIndex(focused);
        if (slot >= 0) return handleBentoKey(kc, slot);

        int[] pos = positionOf(focused);
        if (pos == null) return false;
        int row = pos[0], col = pos[1];
        RecyclerView inner = innerAt(row);

        // Tahan tombol: buang repeat selama masih bergulir, supaya fokus tidak meloncat.
        if (event.getRepeatCount() > 0 && (rv.getScrollState() != RecyclerView.SCROLL_STATE_IDLE
                || (inner != null && inner.getScrollState() != RecyclerView.SCROLL_STATE_IDLE))) {
            return true;
        }

        switch (kc) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (col == 0) {
                    if (!top) focusTop();
                    return true;
                }
                return false;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return col >= shown.get(row).items.size() - 1; // ujung baris: diam
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int target = row + (kc == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1);
                if (target < 0 && hasHero() && heroPlay.getVisibility() == View.VISIBLE) {
                    // Atas dari baris pertama: ke tombol hero untuk anime yang sedang disorot.
                    rv.removeCallbacks(heroFromFocus);
                    showHeroFromFocus();
                    heroPlay.requestFocus();
                    return true;
                }
                if (target < 0 && focusBento()) return true;
                if (target < 0 && top) {
                    focusTop();
                    return true;
                }
                if (target < 0 || target >= shown.size()) return true;
                View card = inner != null ? inner.findContainingItemView(focused) : null;
                int x = card != null ? card.getLeft() : 0;
                focusRowAtX(target, x);
                return true;
            }
        }
        return false;
    }

    /** Fokus ke tab aktif (sidebar kiri atau menu atas). */
    private void focusTop() {
        View target = host.sidebarTarget();
        if (target != null) target.requestFocus();
    }

    /** [baris, kolom] dari view yang difokus, atau null jika bukan kartu beranda. */
    private int[] positionOf(View v) {
        if (v == null || rv.getVisibility() != View.VISIBLE) return null;
        View rowView = rv.findContainingItemView(v);
        if (rowView == null) return null;
        int at = rv.getChildAdapterPosition(rowView);
        RecyclerView inner = rowView.findViewById(R.id.rv_home_row_items);
        if (at == RecyclerView.NO_POSITION || inner == null) return null;
        int row = shown.indexOf(rowsAdapter.rowAt(at));
        if (row < 0) return null;
        View card = inner.findContainingItemView(v);
        if (card == null) return null;
        int col = inner.getChildAdapterPosition(card);
        return col == RecyclerView.NO_POSITION ? null : new int[]{row, col};
    }

    private RecyclerView innerAt(int row) {
        RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(adapterPosition(shown.get(row)));
        return vh == null ? null : vh.itemView.findViewById(R.id.rv_home_row_items);
    }

    private void focusRowAtX(int row, int x) {
        if (row < 0 || row >= shown.size()) return;
        RecyclerView inner = innerAt(row);
        if (inner == null) {
            rv.scrollToPosition(adapterPosition(shown.get(row)));
            rv.post(() -> focusRowAtX(row, x));
            return;
        }
        View best = null;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < inner.getChildCount(); i++) {
            View c = inner.getChildAt(i);
            if (c.getRight() <= 0 || c.getLeft() >= inner.getWidth()) continue;
            int dist = Math.abs(c.getLeft() - x);
            if (dist < bestDist) {
                bestDist = dist;
                best = c;
            }
        }
        if (best != null) best.requestFocus();
    }

    private void focusRowCol(int row, int col) {
        if (row < 0 || row >= shown.size()) return;
        RecyclerView inner = innerAt(row);
        if (inner == null) {
            rv.scrollToPosition(adapterPosition(shown.get(row)));
            rv.post(() -> focusRowCol(row, col));
            return;
        }
        RecyclerView.ViewHolder card = inner.findViewHolderForAdapterPosition(col);
        if (card != null) {
            card.itemView.requestFocus();
        } else {
            focusRowAtX(row, 0);
        }
    }

    // ------------------------------------------------------------------ adapter

    private final class RowsAdapter extends RecyclerView.Adapter<RowHolder> {
        RowsAdapter() {
            setHasStableIds(true);
        }

        @Override
        public long getItemId(int position) {
            Row r = rowAt(position);
            for (int i = 0; i < rows.length; i++) if (rows[i] == r) return i;
            return position;
        }

        private Row rowAt(int position) {
            for (Row r : rows) {
                if ((shown.contains(r) || waiting.contains(r)) && position-- == 0) return r;
            }
            return null;
        }

        @Override
        public int getItemViewType(int position) {
            return shown.contains(rowAt(position)) ? 0 : 1;
        }

        @NonNull
        @Override
        public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_home_row, parent, false);
            RowHolder h = new RowHolder(v);
            if (viewType == 1) {
                h.items.setRecycledViewPool(null);
                h.items.setAdapter(new SkeletonAdapter());
                h.items.setFocusable(false); // remote melewati kerangka
            }
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull RowHolder h, int position) {
            Row r = rowAt(position);
            h.title.setText(r.title);
            if (!shown.contains(r)) {
                if (h.count != null) h.count.setText(r.failures > 0 ? "Mencoba lagi" : "Memuat");
                return;
            }
            h.row = r;
            bindCount(h, r);
            if (h.items.getAdapter() != r.adapter) h.items.swapAdapter(r.adapter, false);
            if (r.scrollState != null) {
                h.items.getLayoutManager().onRestoreInstanceState(r.scrollState);
            } else {
                h.items.scrollToPosition(0);
            }
        }

        @Override
        public void onViewRecycled(@NonNull RowHolder h) {
            if (h.row != null) h.row.scrollState = h.items.getLayoutManager().onSaveInstanceState();
            h.row = null;
        }

        @Override
        public int getItemCount() {
            return shown.size() + waiting.size();
        }
    }

    /** Kartu kosong seukuran kartu asli, tanpa animasi dan tidak bisa difokus. */
    private final class SkeletonAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new RecyclerView.ViewHolder(skeletonCard()) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) { }

        @Override
        public int getItemCount() {
            return SKELETON_CARDS;
        }
    }

    private View skeletonCard() {
        android.widget.LinearLayout card = new android.widget.LinearLayout(activity);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        int w = tablet ? TabletUi.cardWidthPx(activity) : grid ? wideW : px(phone ? 108 : 132);
        int side = px(tablet ? TabletUi.GAP_DP / 2 : grid ? 8 : phone ? 6 : 5);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(w, grid ? ViewGroup.LayoutParams.WRAP_CONTENT : cardHeight(w));
        lp.setMargins(side, grid ? px(6) : phone ? 0 : px(5), side, px(grid ? 6 : phone ? 12 : 5));
        card.setLayoutParams(lp);
        card.addView(skeletonBlock(phone || grid ? 8 : 10), w, tablet ? w * 4 / 3 : grid ? wideH : px(phone ? 144 : 160));
        if (grid) return card;
        // Dua garis pengganti judul.
        for (int i = 0; i < 2; i++) {
            android.widget.LinearLayout.LayoutParams line =
                    new android.widget.LinearLayout.LayoutParams(w * (i == 0 ? 86 : 52) / 100, px(10));
            line.topMargin = px(i == 0 ? 10 : 8);
            card.addView(skeletonBlock(3), line);
        }
        return card;
    }

    /** Tinggi kartu asli dengan judul dua baris, supaya baris di bawah kerangka tidak bergeser saat isinya masuk. */
    private int cardHeight(int width) {
        View card = rows[0].adapter.createViewHolder(rv, AnimeAdapter.VIEW_TYPE_ANIME).itemView;
        ((TextView) card.findViewById(R.id.tv_title)).setText("A\nA");
        ((TextView) card.findViewById(R.id.tv_meta)).setText("A");
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        return card.getMeasuredHeight();
    }

    private View skeletonBlock(float radiusDp) {
        View v = new View(activity);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Palette.light ? Palette.border : Palette.surfaceElevated); // di mode terang permukaan terlalu dekat dengan latar
        g.setCornerRadius(radiusDp * density);
        v.setBackground(g);
        return v;
    }

    private static void bindCount(RowHolder h, Row r) {
        if (h.count == null) return;
        int n = r.items.size();
        h.count.setText(n >= MAX_ITEMS_PER_ROW ? n + "+ judul" : n + " judul");
    }

    private final class RowHolder extends RecyclerView.ViewHolder {
        final TextView title, count;
        final RecyclerView items;
        Row row;

        RowHolder(@NonNull View v) {
            super(v);
            title = v.findViewById(R.id.tv_home_row_title);
            count = v.findViewById(R.id.tv_home_row_count);
            items = v.findViewById(R.id.rv_home_row_items);
            LinearLayoutManager lm = new LinearLayoutManager(v.getContext(), LinearLayoutManager.HORIZONTAL, false) {
                @Override
                public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child,
                                                             @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
                    // Sisakan setengah kartu terlihat di kiri/kanan kartu fokus sebagai petunjuk masih ada isi.
                    int peek = child.getWidth() / 2;
                    int dx = 0;
                    if (child.getRight() + peek > parent.getWidth() - parent.getPaddingRight()) {
                        dx = child.getRight() + peek - (parent.getWidth() - parent.getPaddingRight());
                    } else if (child.getLeft() - peek < parent.getPaddingLeft()) {
                        dx = child.getLeft() - peek - parent.getPaddingLeft();
                    }
                    if (dx == 0) return false;
                    parent.scrollBy(dx, 0); // tanpa animasi, alasan sama dengan gulir vertikal
                    return true;
                }
            };
            lm.setInitialPrefetchItemCount(8);
            items.setLayoutManager(lm);
            if (grid) {
                // Judul baris sejajar dengan tepi kartu (margin 8dp).
                View header = (View) title.getParent();
                ViewGroup.MarginLayoutParams hlp = (ViewGroup.MarginLayoutParams) header.getLayoutParams();
                hlp.leftMargin = hlp.rightMargin = px(8);
                header.setLayoutParams(hlp);
                items.setPadding(0, 0, 0, 0);
            }
            if (!phone) {
                // Ruang di atas dan bawah untuk kartu yang membesar saat dipilih; tanpa ini baris
                // memotong cincin fokusnya. Jarak antarbaris tetap: dipindah dari atas baris.
                items.setPadding(items.getPaddingLeft(), px(6), items.getPaddingRight(), px(6));
                v.setPadding(0, px(2), 0, 0);
                View header = (View) title.getParent();
                ViewGroup.MarginLayoutParams hlp = (ViewGroup.MarginLayoutParams) header.getLayoutParams();
                hlp.bottomMargin = 0;
                header.setLayoutParams(hlp);
            }
            if (phone) {
                // Figma Phone: header 16sp medium + jumlah mono 12sp, tepi 16dp, jarak kartu 12dp.
                View header = (View) title.getParent();
                ViewGroup.MarginLayoutParams hlp = (ViewGroup.MarginLayoutParams) header.getLayoutParams();
                hlp.leftMargin = hlp.rightMargin = Math.round((tablet ? TabletUi.EDGE_DP : 16) * density);
                hlp.bottomMargin = Math.round(10 * density);
                header.setLayoutParams(hlp);
                title.setTextSize(tablet ? 18 : 16);
                int edge = Math.round((tablet ? TabletUi.EDGE_DP - TabletUi.GAP_DP / 2 : 10) * density);
                items.setPadding(edge, 0, edge, 0);
                v.setPadding(0, Math.round(16 * density), 0, 0);
            }
            items.setRecycledViewPool(cardPool);
            items.setItemAnimator(null);
        }

    }
}
