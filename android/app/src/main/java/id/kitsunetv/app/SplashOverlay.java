package id.kitsunetv.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.os.Build;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

/**
 * Layar pembuka saat aplikasi pertama dibuka: logo dan bilah pemuatan menutupi layar utama
 * selama backend lokal dinyalakan dan isi awal beranda diambil. Bukan Activity terpisah, jadi
 * layar utama sudah siap di bawahnya ketika layar ini memudar.
 */
final class SplashOverlay {
    /** Supaya logo tidak hanya berkedip bila backend sangat cepat siap. */
    private static final long MIN_VISIBLE_MS = 900L;
    private static final long SLOW_AFTER_MS = 10000L;

    /** Sudah pernah selesai di proses ini: ganti tema (recreate) atau buka ulang tidak menampilkannya lagi. */
    private static boolean done = false;

    private final ViewGroup parent;
    private final View root;
    private final View brand;
    private final TextView status;
    private final long shownAt = SystemClock.uptimeMillis();
    private final Runnable slowHint;
    private final Runnable fadeOut = this::fadeOut;
    private ValueAnimator barAnimator;
    private boolean dismissing = false;

    /** null bila layar pembuka sudah selesai di proses ini. */
    static SplashOverlay showOnColdStart(Activity activity) {
        return done ? null : new SplashOverlay(activity);
    }

    private SplashOverlay(Activity activity) {
        parent = activity.findViewById(android.R.id.content);
        root = activity.getLayoutInflater().inflate(R.layout.view_splash, parent, false);
        root.setBackgroundColor(Palette.bgRoot);
        brand = root.findViewById(R.id.layout_splash_brand);
        status = root.findViewById(R.id.tv_splash_status);
        if (Palette.light) {
            // Bagian krem rubah menyatu dengan latar terang; beri ubin grafit seperti ikon aplikasi.
            View logo = root.findViewById(R.id.iv_splash_logo);
            int pad = activity.getResources().getDimensionPixelSize(R.dimen.splash_logo) / 6;
            logo.setBackgroundResource(R.drawable.bg_splash_tile);
            logo.setPadding(pad, pad, pad, pad);
        }
        slowHint = () -> status.setText(R.string.splash_slow);

        SpannableString name = new SpannableString(activity.getString(R.string.app_name));
        name.setSpan(new ForegroundColorSpan(Palette.accent), name.length() - 2, name.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ((TextView) root.findViewById(R.id.tv_splash_name)).setText(name);

        parent.addView(root);
        brand.setAlpha(0f);
        brand.setScaleX(0.88f);
        brand.setScaleY(0.88f);
        brand.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(450)
                .setInterpolator(new DecelerateInterpolator()).start();
        startBar(root.findViewById(R.id.view_splash_bar));
        root.postDelayed(slowHint, SLOW_AFTER_MS);
    }

    private void startBar(View bar) {
        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) {
            // Animasi sistem dimatikan: bilah diam di tengah.
            bar.post(() -> bar.setTranslationX((((View) bar.getParent()).getWidth() - bar.getWidth()) / 2f));
            return;
        }
        barAnimator = ValueAnimator.ofFloat(0f, 1f);
        barAnimator.setDuration(1200);
        barAnimator.setRepeatCount(ValueAnimator.INFINITE);
        barAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        barAnimator.addUpdateListener(a -> {
            int track = ((View) bar.getParent()).getWidth();
            bar.setTranslationX(-bar.getWidth() + (track + bar.getWidth()) * (float) a.getAnimatedValue());
        });
        barAnimator.start();
    }

    /** true selama layar pembuka masih menahan input. */
    boolean isBlocking() {
        return !dismissing;
    }

    /** Backend sudah menjawab; tinggal menunggu isi beranda, paling lama maxWaitMs. */
    void onBackendReady(long maxWaitMs) {
        if (dismissing) return;
        root.removeCallbacks(slowHint);
        status.setText(R.string.splash_loading_home);
        root.postDelayed(this::dismiss, maxWaitMs);
    }

    void dismiss() {
        if (dismissing) return;
        dismissing = true;
        done = true;
        root.removeCallbacks(slowHint);
        root.postDelayed(fadeOut, Math.max(0L, MIN_VISIBLE_MS - (SystemClock.uptimeMillis() - shownAt)));
    }

    private void fadeOut() {
        brand.animate().scaleX(1.12f).scaleY(1.12f).setDuration(320).start();
        root.animate().alpha(0f).setDuration(320).withLayer().withEndAction(this::release).start();
    }

    /** Lepas dari layar; aman dipanggil berulang (juga dari onDestroy). */
    void release() {
        dismissing = true;
        root.removeCallbacks(slowHint);
        root.removeCallbacks(fadeOut);
        if (barAnimator != null) barAnimator.cancel();
        parent.removeView(root);
    }
}
