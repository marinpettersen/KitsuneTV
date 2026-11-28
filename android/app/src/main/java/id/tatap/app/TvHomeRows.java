package id.tatap.app;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Parcelable;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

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

    TvHomeRows(Activity activity, RecyclerView rv, Host host) {
        this.activity = activity;
        this.rv = rv;
        this.host = host;
        float d = activity.getResources().getDisplayMetrics().density;
        int cardW = Math.round(132 * d);
        int posterH = Math.round(176 * d);
        for (int i = 0; i < ROWS.length; i++) {
            AnimeAdapter a = new AnimeAdapter(activity);
            a.setCompactCard(cardW, posterH);
            rows[i] = new Row(ROWS[i][0], ROWS[i][1], "1".equals(ROWS[i][2]), a);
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
            }
        });
    }

    void setVisible(boolean visible) {
        rv.setVisibility(visible ? View.VISIBLE : View.GONE);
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
