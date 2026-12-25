package id.kitsunetv.app;

import android.app.AlertDialog;
import android.app.Dialog;
import android.app.UiModeManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.style.ImageSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ListView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

public class TvFocusHelper {

    public static boolean isTv(Context context) {
        if (context == null) return false;
        if (context.getPackageName().endsWith(".tv")) {
            return true;
        }
        UiModeManager uiModeManager = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        if (uiModeManager != null && uiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true;
        }
        PackageManager pm = context.getPackageManager();
        if (pm.hasSystemFeature("android.software.leanback")) {
            return true;
        }
        // Fallback: perangkat tanpa layar sentuh adalah Android TV box / stick
        return !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
    }

    /** Tampilan TV non-Klasik (hero beranda + detail dengan key art). Bisa diganti di Menu. */
    public static boolean useNewTvLayout(Context context) {
        return isTv(context) && !"klasik".equals(homeLayout(context));
    }

    /**
     * Tata letak Beranda TV: "modern" (hero + baris), "grid" (hero + kisi poster) atau "klasik"
     * (baris tanpa hero). Pengaturan lama pref_tv_layout_new (Baru/Klasik) tetap dihormati.
     */
    public static String homeLayout(Context context) {
        android.content.SharedPreferences sp = context.getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
        String v = sp.getString("pref_tv_home_layout", null);
        if ("modern".equals(v) || "grid".equals(v) || "klasik".equals(v)) return v;
        return sp.getBoolean("pref_tv_layout_new", true) ? "modern" : "klasik";
    }

    public static void attachFocusScale(final View view, final float targetScale, final float elevationDp) {
        if (view == null) return;
        view.setFocusable(true);
        view.setFocusableInTouchMode(false); // Di TV, remote fokus tidak membutuhkan touch mode

        final float density = view.getResources().getDisplayMetrics().density;
        final float elevationPx = elevationDp * density;

        view.setOnFocusChangeListener((v, hasFocus) -> {
            float scale = hasFocus ? targetScale : 1.0f;
            v.animate().cancel();
            v.animate()
                    .scaleX(scale)
                    .scaleY(scale)
                    .setDuration(80)
                    // withLayer() dipertahankan: diukur di MiTV-MOSR4, tanpa layer
                    // jank navigasi grid naik (kartu digambar ulang tiap frame animasi).
                    .withLayer()
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();

            // Kartu tanpa bingkai (Jelajah TV) tidak punya latar, jadi tidak diberi bayangan.
            boolean frameless = Boolean.TRUE.equals(v.getTag(R.id.tag_frameless));
            if (elevationPx > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                v.setElevation(hasFocus && !frameless ? elevationPx : 0f);
                v.setTranslationZ(hasFocus && !frameless ? elevationPx / 2f : 0f);
            }

            // Sorot border secara dinamis tanpa mengubah strokeWidth (mencegah requestLayout & outline thrashing)
            if (v instanceof MaterialCardView) {
                MaterialCardView card = (MaterialCardView) v;
                // Kartu tanpa bingkai tidak pernah bergaris tepi: cincinnya ada di poster.
                card.setStrokeColor(frameless ? android.graphics.Color.TRANSPARENT : hasFocus ? Palette.accent : Palette.border);
                // Cincin tebal sebagai foreground: hanya invalidate, tidak memicu layout ulang.
                if (frameless) {
                    applyPosterRing(card, hasFocus);
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && isTv(card.getContext())) {
                    rememberForeground(card);
                    Object orig = card.getTag(R.id.tag_orig_foreground);
                    // Kartu lanskap (Grid bento): cincin bersudut 8dp, dan garis progres dinaikkan
                    // dengan celah dari cincin supaya tetap terbaca saat kartunya dipilih.
                    boolean wide = card.findViewById(R.id.tv_wide_kicker) != null;
                    if (wide) card.findViewById(R.id.pb_ep_progress).setTranslationY(hasFocus ? -7f * density : 0f);
                    card.setForeground(hasFocus
                            ? androidx.core.content.ContextCompat.getDrawable(card.getContext(),
                                    wide ? R.drawable.bg_wide_focus_ring : R.drawable.bg_card_focus_ring)
                            : (orig instanceof android.graphics.drawable.Drawable ? (android.graphics.drawable.Drawable) orig : null));
                }
            } else if (v instanceof MaterialButton) {
                MaterialButton btn = (MaterialButton) v;
                btn.setStrokeColor(ColorStateList.valueOf(hasFocus ? Palette.accent : Palette.glassStroke));
                btn.setBackgroundTintList(ColorStateList.valueOf(hasFocus ? Palette.accentAlpha(0x24) : Palette.alpha(Palette.surface, 0xCC)));
            } else if (v instanceof ImageButton
                    || (v != null && (v.getId() == androidx.media3.ui.R.id.exo_rew
                    || v.getId() == androidx.media3.ui.R.id.exo_rew_with_amount
                    || v.getId() == androidx.media3.ui.R.id.exo_ffwd
                    || v.getId() == androidx.media3.ui.R.id.exo_ffwd_with_amount))) {
                if (v.getId() == androidx.media3.ui.R.id.exo_play_pause
                        || v.getId() == androidx.media3.ui.R.id.exo_play
                        || v.getId() == androidx.media3.ui.R.id.exo_pause) {
                    v.setBackgroundResource(R.drawable.bg_exo_play_center);
                } else {
                    v.setBackgroundResource(R.drawable.bg_exo_icon_btn);
                }
            } else if (v.getBackground() instanceof GradientDrawable) {
                GradientDrawable gd = (GradientDrawable) v.getBackground().mutate();
                if (hasFocus) {
                    gd.setStroke((int) (2f * density), Palette.accent);
                } else {
                    gd.setStroke((int) (1f * density), Palette.border);
                }
            }
        });
    }

    private static final Object NO_FOREGROUND = new Object();

    private static void rememberForeground(MaterialCardView card) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && card.getTag(R.id.tag_orig_foreground) == null) {
            card.setTag(R.id.tag_orig_foreground, card.getForeground() != null ? card.getForeground() : NO_FOREGROUND);
        }
    }

    /**
     * Kartu tanpa bingkai (Jelajah TV): cincin fokus hanya mengelilingi poster, judul di luarnya.
     * Sorotan bawaan di seluruh kartu dimatikan supaya tidak muncul kotak abu-abu di area judul.
     */
    public static void applyPosterRing(MaterialCardView card, boolean focused) {
        View poster = card.findViewById(R.id.card_poster_box);
        if (poster == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        rememberForeground(card);
        card.setForeground(null);
        poster.setForeground(focused
                ? androidx.core.content.ContextCompat.getDrawable(card.getContext(), R.drawable.bg_wide_focus_ring)
                : null);
    }

    /** Kebalikan applyPosterRing, untuk kartu daur ulang yang kembali berbingkai. */
    public static void clearPosterRing(MaterialCardView card) {
        View poster = card.findViewById(R.id.card_poster_box);
        if (poster == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        poster.setForeground(null);
        Object orig = card.getTag(R.id.tag_orig_foreground);
        if (orig instanceof Drawable && !card.hasFocus()) card.setForeground((Drawable) orig);
    }

    public static void attachCardFocus(final MaterialCardView card) {
        // Tanpa bayangan: baris Beranda memotongnya menjadi tepi keras, terutama di tema terang.
        attachFocusScale(card, 1.07f, 0f);
    }

    /**
     * Menerapkan fokus otomatis kursor remote D-Pad pada AlertDialog di Android TV (10-Foot UI).
     * Memastikan ListView dialog atau tombol aksi utama langsung mendapatkan fokus,
     * mencegah kursor D-Pad tersangkut di view latar belakang player.
     */
    public static AlertDialog applyDialogTvFocus(AlertDialog dialog) {
        if (dialog == null) return null;
        Context context = dialog.getContext();
        if (!isTv(context)) return dialog;

        Runnable focusAction = () -> {
            ListView lv = dialog.getListView();
            if (lv != null) {
                lv.setFocusable(true);
                lv.setFocusableInTouchMode(false);
                lv.requestFocus();
                if (lv.getAdapter() != null && lv.getAdapter().getCount() > 0) {
                    int checkedPos = lv.getCheckedItemPosition();
                    if (checkedPos >= 0 && checkedPos < lv.getAdapter().getCount()) {
                        lv.setSelection(checkedPos);
                    } else {
                        lv.setSelection(0);
                    }
                }
            } else {
                EditText et = findEditText(dialog.getWindow() != null ? dialog.getWindow().getDecorView() : null);
                if (et != null && et.getVisibility() == View.VISIBLE) {
                    et.setFocusable(true);
                    et.requestFocus();
                } else {
                    Button btn = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
                    if (btn != null && btn.getVisibility() == View.VISIBLE) {
                        btn.setFocusable(true);
                        btn.requestFocus();
                    } else {
                        Button btnNeg = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
                        if (btnNeg != null && btnNeg.getVisibility() == View.VISIBLE) {
                            btnNeg.setFocusable(true);
                            btnNeg.requestFocus();
                        }
                    }
                }
            }
        };

        if (dialog.isShowing()) {
            android.view.Window w = dialog.getWindow();
            if (w != null && w.getDecorView() != null) {
                w.getDecorView().post(focusAction);
            } else {
                focusAction.run();
            }
        } else {
            dialog.setOnShowListener(di -> focusAction.run());
        }
        return dialog;
    }

    /**
     * Menerapkan fokus otomatis kursor remote D-Pad pada Dialog kustom di Android TV.
     */
    public static Dialog applyCustomDialogTvFocus(Dialog dialog) {
        if (dialog == null) return null;
        Context context = dialog.getContext();
        if (!isTv(context)) return dialog;

        Runnable focusAction = () -> {
            View decor = dialog.getWindow() != null ? dialog.getWindow().getDecorView() : null;
            View target = dialog.findViewById(R.id.btn_close_ai_dialog);
            if (target == null || target.getVisibility() != View.VISIBLE) {
                target = findEditText(decor);
            }
            if (target != null && target.getVisibility() == View.VISIBLE) {
                target.setFocusable(true);
                target.requestFocus();
            }
        };

        if (dialog.isShowing()) {
            android.view.Window w = dialog.getWindow();
            if (w != null && w.getDecorView() != null) {
                w.getDecorView().post(focusAction);
            } else {
                focusAction.run();
            }
        } else {
            dialog.setOnShowListener(di -> focusAction.run());
        }
        return dialog;
    }

    private static EditText findEditText(View root) {
        if (root == null) return null;
        if (root instanceof EditText) {
            return (EditText) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                EditText found = findEditText(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * ImageSpan yang memusatkan posisi vertikal ikon secara matematis
     * terhadap tinggi font (ascent & descent) untuk tampilan 10-Foot UI Android TV.
     */
    public static class CenteredImageSpan extends ImageSpan {
        public CenteredImageSpan(Drawable drawable) {
            super(drawable);
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end,
                         float x, int top, int y, int bottom, Paint paint) {
            Drawable b = getDrawable();
            if (b == null) return;
            canvas.save();
            Paint.FontMetricsInt fm = paint.getFontMetricsInt();
            int transY = (y + fm.descent + y + fm.ascent) / 2 - b.getBounds().height() / 2;
            canvas.translate(x, transY);
            b.draw(canvas);
            canvas.restore();
        }
    }
}
