package id.kitsunetv.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.Set;

/** Status tonton per judul. Sumbernya database backend lokal, yang ikut tersinkron antarperangkat. */
final class WatchState {
    private static final String API = "http://127.0.0.1:8767/api/progress/watched";

    final Set<Integer> watched = new HashSet<>();
    /** Episode terakhir menurut riwayat; 0 bila judul tidak ada di riwayat. */
    int lastEpisode;

    /** Blocking, panggil dari thread latar. Null bila backend tidak bisa dibaca. */
    static WatchState load(Context context, String slug) {
        try {
            uploadOldMarks(context, slug);
        } catch (Exception ignored) {
            // Tanda lama tetap tersimpan dan dicoba lagi saat judul dibuka berikutnya.
        }
        try {
            HttpURLConnection conn = open(API + "?slug=" + URLEncoder.encode(slug, "UTF-8"));
            try (InputStream in = conn.getInputStream()) {
                JSONObject data = new JSONObject(read(in)).getJSONObject("data");
                WatchState state = new WatchState();
                JSONArray arr = data.optJSONArray("episodes");
                if (arr != null) for (int i = 0; i < arr.length(); i++) state.watched.add(arr.optInt(i));
                state.lastEpisode = data.optInt("history_episode", 0);
                return state;
            } finally {
                conn.disconnect();
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** Blocking. Tandai episode sudah atau belum ditonton di database. */
    static void mark(String slug, List<Integer> episodes, boolean watched) throws Exception {
        JSONObject body = new JSONObject();
        body.put("slug", slug);
        body.put("episodes", new JSONArray(episodes));
        body.put("watched", watched);
        HttpURLConnection conn = open(API);
        try {
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (conn.getResponseCode() != 200) throw new IOException("HTTP " + conn.getResponseCode());
        } finally {
            conn.disconnect();
        }
    }

    /**
     * Versi lama menyimpan tanda ditonton hanya di preferensi perangkat. Kirim sekali ke database,
     * lalu hapus dari preferensi setelah berhasil.
     */
    private static void uploadOldMarks(Context context, String slug) throws Exception {
        SharedPreferences prefs = context.getSharedPreferences("kitsunetv_history", Context.MODE_PRIVATE);
        String prefix = "watched_" + slug + "_";
        List<Integer> episodes = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (!key.startsWith(prefix) || !Boolean.TRUE.equals(entry.getValue())) continue;
            try {
                episodes.add(Integer.parseInt(key.substring(prefix.length())));
                keys.add(key);
            } catch (NumberFormatException ignored) {
                // Kunci milik judul lain yang slug-nya berawalan sama.
            }
        }
        if (episodes.isEmpty()) return;
        mark(slug, episodes, true);
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : keys) editor.remove(key);
        editor.apply();
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(2000);
        conn.setReadTimeout(5000);
        return conn;
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
