package id.tatap.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Parcelable;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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

    private static final class Row {
        final String title, endpoint;
        final boolean personal;
        final AnimeAdapter adapter;
        List<JSONObject> items = new ArrayList<>();
        Parcelable scrollState;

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
    private final RowsAdapter rowsAdapter = new RowsAdapter();
    private final RecyclerView.RecycledViewPool cardPool = new RecyclerView.RecycledViewPool();
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private int lastRow = 0, lastCol = 0;

    // Hero: anime yang sedang disorot (gambar besar, judul, info, tombol aksi).
    private final View home;
    private final ImageView heroImage;
    private final TextView heroKicker, heroTitle, heroMeta, heroSynopsis, heroPlay;
    private final ImageView heroFav, heroInfo;
    private JSONObject heroItem;
    private String heroImageUrl = "";
    private boolean heroFavOn = false;
    private int heroResumeEp = 0;
    /** Episode baru (terakhir + 1) bila episode terakhir sudah selesai; 0 bila tidak ada. */
    private int heroNewEp = 0;
    private final Runnable heroFromFocus = this::showHeroFromFocus;

    TvHomeRows(Activity activity, RecyclerView rv, Host host) {
        this.activity = activity;
        this.rv = rv;
        this.host = host;
        View parent = (View) rv.getParent();
        home = parent != null && parent.getId() == R.id.layout_tv_home ? parent : rv;
        heroImage = home.findViewById(R.id.iv_hero_backdrop);
        heroKicker = home.findViewById(R.id.tv_hero_kicker);
        heroTitle = home.findViewById(R.id.tv_hero_title);
        heroMeta = home.findViewById(R.id.tv_hero_meta);
        heroSynopsis = home.findViewById(R.id.tv_hero_synopsis);
        heroPlay = home.findViewById(R.id.btn_hero_play);
        heroFav = home.findViewById(R.id.btn_hero_fav);
        heroInfo = home.findViewById(R.id.btn_hero_info);
        setupHeroButtons();
        float d = activity.getResources().getDisplayMetrics().density;
        int cardW = Math.round(132 * d);
        int posterH = Math.round(176 * d);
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

        rv.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            int[] pos = positionOf(newFocus);
            if (pos != null) {
                lastRow = pos[0];
                lastCol = pos[1];
                // Tunggu remote berhenti sebentar supaya gambar hero tidak dimuat tiap tekan tombol.
                rv.removeCallbacks(heroFromFocus);
                rv.postDelayed(heroFromFocus, 260);
            }
        });
    }

    void setVisible(boolean visible) {
        home.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (home != rv) rv.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------ hero

    private boolean heroEnabled = true;
    private int rowsTopMargin = -1;

    private boolean hasHero() {
        return heroEnabled && heroTitle != null && heroPlay != null;
    }

    /** Tampilan Klasik: sembunyikan hero, baris kembali mulai dari atas. */
    void setHeroEnabled(boolean on) {
        if (home == rv) return;
        heroEnabled = on;
        ViewGroup g = (ViewGroup) home;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c != rv) c.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rv.getLayoutParams();
        if (rowsTopMargin < 0) rowsTopMargin = lp.topMargin;
        lp.topMargin = on ? rowsTopMargin : 0;
        rv.setLayoutParams(lp);
        heroItem = null;
        if (on) showHeroFromFocus();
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

        heroKicker.setText(row.title);
        heroTitle.setText(item.optString("title", ""));
        heroMeta.setText(metaOf(item));
        String syn = item.optString("synopsis", "").replaceAll("<[^>]*>", "").trim();
        heroSynopsis.setText(syn);
        heroSynopsis.setVisibility(syn.isEmpty() ? View.GONE : View.VISIBLE);

        // "episode" di baris riwayat = progres; di baris lain = episode terbaru yang tayang.
        int ep = row.title.startsWith("Lanjutkan") ? item.optInt("episode", 0) : 0;
        heroNewEp = ep > 0 && item.optBoolean("new_episode", false) ? ep + 1 : 0;
        heroPlay.setText(heroNewEp > 0 ? "Tonton · Ep " + heroNewEp + " (baru)"
                : ep > 0 ? "Lanjutkan · Ep " + ep : "Tonton");
        heroResumeEp = ep;

        // Banner landscape AniList bila ada; poster resolusi tinggi sebagai cadangan.
        String banner = item.optString("banner", "");
        String img = !banner.isEmpty() ? banner : item.optString("poster_hd", "");
        if (img.isEmpty()) img = item.optString("poster", "");
        if (heroImage != null && !img.equals(heroImageUrl)) {
            heroImageUrl = img;
            heroImage.setAlpha(banner.isEmpty() ? 0.55f : 0.9f);
            ImageLoader.load(img, heroImage, 640, 360);
        }
        heroFavOn = "Favorit".equals(row.title);
        renderHeroFav();
        if (!heroFavOn) checkHeroFav(slug);
    }

    private static String slugOf(JSONObject o) {
        String s = o.optString("id", "");
        return s.isEmpty() ? o.optString("slug", "") : s;
    }

    private static String metaOf(JSONObject o) {
        List<String> parts = new ArrayList<>();
        double score = o.optDouble("score", 0);
        if (score > 0) parts.add("★ " + String.format(java.util.Locale.US, "%.1f", score));
        String season = o.optString("season", "");
        if (!season.isEmpty()) parts.add(season);
        String type = o.optString("type", "");
        if (!type.isEmpty()) parts.add(type);
        int ep = o.optInt("episode", 0);
        String cnt = o.optString("eps_counter", "");
        if (ep > 0) parts.add("Terakhir Ep " + ep);
        else if (!cnt.isEmpty() && !cnt.startsWith("?")) parts.add("Ep " + cnt);
        String time = o.optString("time", "");
        if (!time.isEmpty()) parts.add("Tayang " + time);
        String dur = o.optString("duration", "");
        if (!dur.isEmpty()) parts.add(dur);
        return android.text.TextUtils.join("  ·  ", parts);
    }

    private void renderHeroFav() {
        if (heroFav == null) return;
        heroFav.setImageResource(heroFavOn ? R.drawable.ic_check : R.drawable.ic_add);
        heroFav.setContentDescription(heroFavOn ? "Hapus dari favorit" : "Tambah ke favorit");
    }

    private void checkHeroFav(final String slug) {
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
            activity.runOnUiThread(() -> {
                if (heroItem != null && slug.equals(slugOf(heroItem))) {
                    heroFavOn = result;
                    renderHeroFav();
                }
            });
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
        activity.getSharedPreferences("tatap_player_prefs", Activity.MODE_PRIVATE).edit()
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
        final JSONObject item = heroItem;
        final boolean next = !heroFavOn;
        heroFavOn = next;
        renderHeroFav();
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

    /** Muat baris. personalOnly=true hanya menyegarkan riwayat & favorit (murah, data lokal). */
    void load(boolean personalOnly) {
        final boolean safe = host.isSafeModeEnabled();
        for (final Row row : rows) {
            if (personalOnly && !row.personal) continue;
            final String endpoint = row.endpoint + (row.endpoint.contains("?") ? "&" : "?") + "safe_mode=" + (safe ? "1" : "0");
            io.execute(() -> {
                List<JSONObject> list = fetch(endpoint, safe);
                if (list == null) return; // gagal: pertahankan isi lama
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()) return;
                    applyRow(row, list);
                });
            });
        }
    }

    void release() {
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
            for (int i = 0; i < arr.length() && out.size() < MAX_ITEMS_PER_ROW; i++) {
                JSONObject it = arr.optJSONObject(i);
                if (it == null || it.optBoolean("is_header", false)) continue;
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

    private void applyRow(Row row, List<JSONObject> list) {
        row.items = list;
        int idx = shown.indexOf(row);
        if (list.isEmpty()) {
            if (idx >= 0) {
                shown.remove(idx);
                rowsAdapter.notifyItemRemoved(idx);
            }
            return;
        }
        row.adapter.setData(list);
        if (idx >= 0) return;
        // Sisipkan sesuai urutan ROWS.
        int insertAt = 0;
        for (Row r : rows) {
            if (r == row) break;
            if (shown.contains(r)) insertAt++;
        }
        shown.add(insertAt, row);
        rowsAdapter.notifyItemInserted(insertAt);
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
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (focused == heroPlay) {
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
                    View target = host.sidebarTarget();
                    if (target != null) target.requestFocus();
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
                if (target < 0 || target >= shown.size()) return true;
                View card = inner != null ? inner.findContainingItemView(focused) : null;
                int x = card != null ? card.getLeft() : 0;
                focusRowAtX(target, x);
                return true;
            }
        }
        return false;
    }

    /** [baris, kolom] dari view yang difokus, atau null jika bukan kartu beranda. */
    private int[] positionOf(View v) {
        if (v == null || rv.getVisibility() != View.VISIBLE) return null;
        View rowView = rv.findContainingItemView(v);
        if (rowView == null) return null;
        int row = rv.getChildAdapterPosition(rowView);
        RecyclerView inner = rowView.findViewById(R.id.rv_home_row_items);
        if (row == RecyclerView.NO_POSITION || inner == null) return null;
        View card = inner.findContainingItemView(v);
        if (card == null) return null;
        int col = inner.getChildAdapterPosition(card);
        return col == RecyclerView.NO_POSITION ? null : new int[]{row, col};
    }

    private RecyclerView innerAt(int row) {
        RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(row);
        return vh == null ? null : vh.itemView.findViewById(R.id.rv_home_row_items);
    }

    private void focusRowAtX(int row, int x) {
        if (row < 0 || row >= shown.size()) return;
        RecyclerView inner = innerAt(row);
        if (inner == null) {
            rv.scrollToPosition(row);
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
            rv.scrollToPosition(row);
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
            Row r = shown.get(position);
            for (int i = 0; i < rows.length; i++) if (rows[i] == r) return i;
            return position;
        }

        @NonNull
        @Override
        public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_home_row, parent, false);
            return new RowHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RowHolder h, int position) {
            Row r = shown.get(position);
            h.row = r;
            h.title.setText(r.title);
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
            return shown.size();
        }
    }

    private final class RowHolder extends RecyclerView.ViewHolder {
        final TextView title;
        final RecyclerView items;
        Row row;

        RowHolder(@NonNull View v) {
            super(v);
            title = v.findViewById(R.id.tv_home_row_title);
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
            items.setRecycledViewPool(cardPool);
            items.setItemAnimator(null);
        }
    }
}
