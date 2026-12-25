package id.kitsunetv.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Layar pembuka saat aplikasi pertama dibuka: rubah melompat, nama tersusun, lalu bilah pemuatan menutupi layar utama
 * selama backend lokal dinyalakan dan isi awal beranda diambil. Bukan Activity terpisah, jadi
 * layar utama sudah siap di bawahnya ketika layar ini memudar. Sebelum layar ini ada, sistem
 * menampilkan bg_launch dengan logo di posisi yang sama.
 */
final class SplashOverlay {
    /** Animasi pembuka (1,3 detik) selalu selesai walau backend sangat cepat siap. */
    private static final long MIN_VISIBLE_MS = 1500L;
    /**
     * Sampai Android 11 jendela awal sistem masih memudar di atas gambar pertama; bergerak lebih cepat membuat rubah
     * terlihat dua. Di Android 12+ hanya cadangan: animasi mulai begitu splash bawaan sistem dilepas.
     */
    private static final long INTRO_DELAY_MS = Build.VERSION.SDK_INT >= 31 ? 1000L : 500L;
    private static final long SLOW_AFTER_MS = 10000L;
    private static final long PROGRESS_DELAY_MS = 800L;
    private static final long FADE_IN_MS = 400L;
    private static final long FADE_OUT_MS = 280L;
    /** Ease-out tegas untuk masuk dan keluar. */
    private static final Interpolator EASE_OUT = new PathInterpolator(0.23f, 1f, 0.32f, 1f);

    /** Sudah pernah selesai di proses ini: ganti tema (recreate) atau buka ulang tidak menampilkannya lagi. */
    private static boolean done = false;

    private final Activity activity;
    private final ViewGroup parent;
    private final View root;
    private final TextView status;
    private final Drawable brand;
    private final Animatable bar;
    /** Saat animasi pembuka mulai (atau gambar pertama tampil bila animasi dimatikan). */
    private long shownAt = SystemClock.uptimeMillis();
    private final Runnable slowHint;
    private final Runnable startIntro;
    private final Runnable fadeWhenIdle = this::fadeWhenIdle;
    private boolean dismissing = false;
    private boolean released = false;
    private boolean introStarted;

    /** null bila layar pembuka sudah selesai di proses ini. */
    static SplashOverlay showOnColdStart(Activity activity) {
        return done ? null : new SplashOverlay(activity);
    }

    private SplashOverlay(Activity activity) {
        // Selalu gelap seperti jendela awal sistem; beranda terang muncul lewat pudaran.
        this.activity = activity;
        Context ctx = Palette.darkContext(activity);
        parent = activity.findViewById(android.R.id.content);
        root = LayoutInflater.from(ctx).inflate(R.layout.view_splash, parent, false);
        status = root.findViewById(R.id.tv_splash_status);
        slowHint = () -> status.setText(R.string.splash_slow);

        // Gambar pertama animasi sama dengan bg_launch dan splash_icon, jadi rubah melanjutkan gerak dari jendela awal.
        boolean animate = Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
        ImageView brandView = root.findViewById(R.id.iv_splash_brand);
        brandView.setImageResource(animate ? R.drawable.avd_splash_brand : R.drawable.splash_brand);
        brand = brandView.getDrawable();
        bar = (Animatable) ((ImageView) root.findViewById(R.id.iv_splash_bar)).getDrawable();

        View progress = root.findViewById(R.id.layout_splash_progress);
        if (animate) progress.setAlpha(0f);
        startIntro = () -> {
            // Dipanggil dari dua arah: splash sistem dilepas atau jeda cadangan habis. Hanya yang pertama berlaku.
            if (introStarted || released) return;
            introStarted = true;
            shownAt = SystemClock.uptimeMillis();
            ((Animatable) brand).start();
            bar.start();
            progress.animate().alpha(1f).setStartDelay(PROGRESS_DELAY_MS).setDuration(FADE_IN_MS)
                    .setInterpolator(EASE_OUT).start();
        };

        parent.addView(root);
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                root.getViewTreeObserver().removeOnPreDrawListener(this);
                centerInWindow(brandView);
                shownAt = SystemClock.uptimeMillis();
                if (animate) {
                    shownAt += INTRO_DELAY_MS;
                    root.postDelayed(startIntro, INTRO_DELAY_MS);
                }
                return true;
            }
        });
        if (Build.VERSION.SDK_INT >= 31) {
            // Lepas splash bawaan sistem tanpa pudaran: rubahnya sudah digantikan gambar pertama animasi.
            activity.getSplashScreen().setOnExitAnimationListener(view -> {
                view.remove();
                if (animate) startIntro.run();
            });
        }
        root.postDelayed(slowHint, SLOW_AFTER_MS);
    }

    /** Jendela awal sistem menaruh rubah di tengah seluruh jendela, sedangkan isi Activity dipotong bilah sistem. */
    private void centerInWindow(View brandView) {
        View decor = activity.getWindow().getDecorView();
        int[] at = new int[2];
        brandView.getLocationInWindow(at);
        brandView.setTranslationX((decor.getWidth() - brandView.getWidth()) / 2f - at[0]);
        brandView.setTranslationY((decor.getHeight() - brandView.getHeight()) / 2f - at[1]);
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
        root.postDelayed(fadeWhenIdle, Math.max(0L, MIN_VISIBLE_MS - (SystemClock.uptimeMillis() - shownAt)));
    }

    /** Tunggu thread utama selesai menata baris beranda supaya pudarannya tidak patah. */
    private void fadeWhenIdle() {
        Looper.myQueue().addIdleHandler(() -> {
            if (!released) {
                root.animate().alpha(0f).setDuration(FADE_OUT_MS).setInterpolator(EASE_OUT).withLayer()
                        .withEndAction(this::release).start();
            }
            return false;
        });
    }

    /** Lepas dari layar; aman dipanggil berulang (juga dari onDestroy). */
    void release() {
        released = true;
        dismissing = true;
        if (Build.VERSION.SDK_INT >= 31) activity.getSplashScreen().clearOnExitAnimationListener();
        root.removeCallbacks(slowHint);
        root.removeCallbacks(fadeWhenIdle);
        stopAnimations();
        parent.removeView(root);
    }

    void stopAnimations() {
        root.removeCallbacks(startIntro);
        bar.stop();
        if (brand instanceof Animatable) ((Animatable) brand).stop();
    }
}
