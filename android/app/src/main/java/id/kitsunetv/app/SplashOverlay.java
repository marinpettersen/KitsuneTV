package id.kitsunetv.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.Animatable;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

/**
 * Layar pembuka saat aplikasi pertama dibuka: logo dan bilah pemuatan menutupi layar utama
 * selama backend lokal dinyalakan dan isi awal beranda diambil. Bukan Activity terpisah, jadi
 * layar utama sudah siap di bawahnya ketika layar ini memudar. Sebelum layar ini ada, sistem
 * menampilkan bg_launch dengan logo di posisi yang sama.
 */
final class SplashOverlay {
    /** Supaya layar pembuka tidak hanya berkedip bila backend sangat cepat siap. */
    private static final long MIN_VISIBLE_MS = 900L;
    private static final long SLOW_AFTER_MS = 10000L;
    private static final long FADE_IN_MS = 400L;
    private static final long FADE_OUT_MS = 280L;
    /** Ease-out tegas untuk masuk dan keluar. */
    private static final Interpolator EASE_OUT = new PathInterpolator(0.23f, 1f, 0.32f, 1f);

    /** Sudah pernah selesai di proses ini: ganti tema (recreate) atau buka ulang tidak menampilkannya lagi. */
    private static boolean done = false;

    private final ViewGroup parent;
    private final View root;
    private final TextView status;
    private final Animatable bar;
    private final long shownAt = SystemClock.uptimeMillis();
    private final Runnable slowHint;
    private final Runnable fadeWhenIdle = this::fadeWhenIdle;
    private boolean dismissing = false;
    private boolean released = false;

    /** null bila layar pembuka sudah selesai di proses ini. */
    static SplashOverlay showOnColdStart(Activity activity) {
        return done ? null : new SplashOverlay(activity);
    }

    private SplashOverlay(Activity activity) {
        // Android 11 ke bawah selalu membuka jendela awal bertema gelap. Di TV layar pembuka ikut gelap
        // agar tidak berganti terang mendadak di tengah pemuatan; beranda terang muncul lewat pudaran.
        boolean light = Palette.light && (Build.VERSION.SDK_INT >= 31 || !TvFocusHelper.isTv(activity));
        Context ctx = light || !Palette.light ? activity : Palette.darkContext(activity);

        parent = activity.findViewById(android.R.id.content);
        root = LayoutInflater.from(ctx).inflate(R.layout.view_splash, parent, false);
        root.setBackgroundColor(ContextCompat.getColor(ctx, R.color.bg_root));
        status = root.findViewById(R.id.tv_splash_status);
        if (light) {
            // Bagian krem rubah menyatu dengan latar terang; beri ubin grafit seperti ikon aplikasi.
            View logo = root.findViewById(R.id.iv_splash_logo);
            int pad = activity.getResources().getDimensionPixelSize(R.dimen.splash_logo) / 6;
            logo.setBackgroundResource(R.drawable.bg_splash_tile);
            logo.setPadding(pad, pad, pad, pad);
        }
        slowHint = () -> status.setText(R.string.splash_slow);

        SpannableString name = new SpannableString(activity.getString(R.string.app_name));
        name.setSpan(new ForegroundColorSpan(ContextCompat.getColor(ctx, R.color.text_accent)),
                name.length() - 2, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView nameView = root.findViewById(R.id.tv_splash_name);
        nameView.setText(name);

        parent.addView(root);
        // Logo tidak dianimasikan karena sudah terlihat di jendela awal.
        fadeIn(nameView);
        fadeIn(root.findViewById(R.id.layout_splash_progress));
        bar = (Animatable) ((ImageView) root.findViewById(R.id.iv_splash_bar)).getDrawable();
        if (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()) bar.start();
        root.postDelayed(slowHint, SLOW_AFTER_MS);
    }

    private static void fadeIn(View v) {
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(FADE_IN_MS).setInterpolator(EASE_OUT).start();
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
        root.removeCallbacks(slowHint);
        root.removeCallbacks(fadeWhenIdle);
        bar.stop();
        parent.removeView(root);
    }
}
