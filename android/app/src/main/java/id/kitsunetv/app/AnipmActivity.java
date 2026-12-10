package id.kitsunetv.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;

/**
 * Cadangan terakhir: memutar embed ani.pm di WebView bila semua sumber gagal di PlayerActivity.
 * Halamannya (/api/anipm/player) disajikan backend lokal dan sudah mengurus progres tontonan
 * serta overlay subtitle Indonesia; activity ini hanya wadah layar penuh + jembatan kecil.
 */
public class AnipmActivity extends Activity {
    private WebView web;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        web.setBackgroundColor(0xFF000000);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "KitsuneBridge");
        setContentView(web);
        hideSystemUi();

        String slug = getIntent().getStringExtra("slug");
        String title = getIntent().getStringExtra("title");
        String mode = getIntent().getStringExtra("mode");
        int ep = getIntent().getIntExtra("ep", 1);
        int t = getIntent().getIntExtra("t", 0);
        Uri.Builder u = Uri.parse("http://127.0.0.1:8767/api/anipm/player").buildUpon()
                .appendQueryParameter("slug", slug != null ? slug : "")
                .appendQueryParameter("title", title != null ? title : "")
                .appendQueryParameter("ep", String.valueOf(ep))
                .appendQueryParameter("mode", "dub".equals(mode) ? "dub" : "sub");
        if (t > 0) u.appendQueryParameter("t", String.valueOf(t));
        web.loadUrl(u.build().toString());
        web.requestFocus();
    }

    private void hideSystemUi() {
        web.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && web != null) hideSystemUi();
    }

    @Override
    public void onBackPressed() {
        // Embed yang dimuat ulang (sub=off) menambah riwayat iframe; Kembali selalu keluar.
        finish();
    }

    @Override
    protected void onPause() {
        // Simpan posisi terakhir sebelum keluar (halaman juga menyimpan tiap 5 detik).
        if (web != null) web.evaluateJavascript("window.kitSave&&kitSave(false)", null);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.stopLoading();
            web.loadUrl("about:blank");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    private class Bridge {
        @JavascriptInterface
        public void onSubs(int count) {
            runOnUiThread(() -> Toast.makeText(AnipmActivity.this,
                    "Subtitle Indonesia dipasang di atas player ani.pm", Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface
        public void onFail(String msg) {
            runOnUiThread(() -> {
                Bundle back = getIntent().getBundleExtra("player_extras");
                if (back != null) {
                    // Sumber = ani.pm tapi judul tidak ada di sana: kembali ke player biasa.
                    Toast.makeText(AnipmActivity.this, "ani.pm tidak tersedia, memakai sumber biasa", Toast.LENGTH_LONG).show();
                    Intent p = new Intent(AnipmActivity.this, PlayerActivity.class);
                    p.putExtras(back);
                    p.putExtra("skip_anipm", true);
                    startActivity(p);
                    finish();
                    return;
                }
                Toast.makeText(AnipmActivity.this, "ani.pm juga gagal: " + msg, Toast.LENGTH_LONG).show();
            });
        }

        @JavascriptInterface
        public void onComplete() {
            runOnUiThread(AnipmActivity.this::finish);
        }
    }
}
