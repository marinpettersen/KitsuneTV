package id.kitsunetv.app;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.media.audiofx.HapticGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import android.app.AlertDialog;
import android.app.Dialog;
import android.widget.EditText;
import android.text.TextWatcher;
import android.text.Editable;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.audio.TeeAudioProcessor;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import android.content.Intent;
import android.widget.EditText;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.app.PendingIntent;
import android.graphics.drawable.Icon;
import android.util.Rational;
import android.graphics.Rect;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.pm.PackageManager;

public class PlayerActivity extends Activity {
    private ExoPlayer player;
    private ForwardingPlayer forwardingPlayer;
    private PlayerView playerView;
    private Button btnPip;
    private Button btnPortraitPip;
    private BroadcastReceiver pipReceiver;
    private static final String ACTION_PIP_CONTROL = "id.kitsunetv.app.PIP_CONTROL";
    private static final String EXTRA_PIP_ACTION = "pip_action";
    private static final int PIP_ACTION_REWIND = 1;
    private static final int PIP_ACTION_PLAY_PAUSE = 2;
    private static final int PIP_ACTION_FORWARD = 3;

    // ---------------------------------------------------------------------------
    // Disk cache untuk segmen stream (Media3 SimpleCache).
    //
    // SEBELUMNYA tidak ada cache disk sama sekali: setiap segmen .ts/.m4s
    // diunduh ulang dari proxy Python (127.0.0.1:8767) setiap kali user
    // play / seek / pindah episode. Pada TV low-end (1-1.5GB RAM) ini berarti
    // banyak unduhan network bolak-balik untuk data yang sama.
    //
    // SEKARANG segmen disimpan di cache disk 96MB (TV) / 256MB (HP) dengan
    // eviksi LRU, sehingga seek mundur & replay episode kedua tidak perlu
    // unduh ulang dari CDN.
    // ---------------------------------------------------------------------------
    private static final long STREAM_CACHE_BYTES_TV = 96L * 1024L * 1024L;
    private static final long STREAM_CACHE_BYTES_PHONE = 256L * 1024L * 1024L;
    private static SimpleCache streamCache;
    private static final Object STREAM_CACHE_LOCK = new Object();
    private GestureDetector gestureDetector;
    private ScaleGestureDetector scaleGestureDetector;
    private AudioManager audioManager;
    private View hudOsd;
    private TextView tvOsdIcon, tvOsdVal, tvRippleLeft, tvRippleRight;
    private ProgressBar pbOsdBar;
    private View hudHoldSpeed;
    private TextView tvHoldSpeedIcon, tvHoldSpeedText;
    private boolean isHoldingSpeed = false;
    private boolean isHoldingRewind = false;
    private float holdOriginalSpeed = 1.0f;
    private int holdRewindAccumMs = 0;
    private TextView tvPlayerTitle, tvSubStatus;
    private TextView tvPlayerClock, tvPlayerEndsAt;
    private View layoutUpNext;
    private TextView tvUpNextTitle, tvUpNextCountdown, tvUpNextMeta;
    private ProgressBar pbUpNext;
    private ImageView ivUpNextThumb;
    private Button btnUpNextPlay;
    /** Detik tersisa hitung mundur kartu Berikutnya; -1 bila kartu tidak aktif. */
    private int upNextSecondsLeft = -1;
    /** Pengguna menekan Batal: jangan lanjut otomatis untuk episode ini. */
    private boolean upNextCancelled = false;
    private int upNextSel = 0;
    private int upNextSwallowUpKey = -1;
    private View layoutPauseOverlay;
    private TextView tvPauseTitle, tvPauseMeta, tvPauseSynopsis;
    private String synopsis;
    private ImageButton btnPlayerBack;
    private View layoutTopBar;
    private View layoutBuffering;
    private TextView tvBufferingText;
    private TextView tvSubtitles;
    private View layoutSubLoading;
    /** engine|lang|url subtitle yang terakhir dimuat; beda = cue lama wajib dibuang. */
    private String lastSubSelectionKey = "";
    /** Naik setiap pilihan subtitle berubah; respons dari pilihan lama diabaikan. */
    private volatile int subSelectionGen = 0;
    /** Track Inggris yang sudah dicoba sebagai bahan terjemahan di episode ini (kosong/gagal). */
    private final java.util.Set<String> triedEnSourceUrls = new java.util.HashSet<>();
    private static final String[] NON_EN_SUB_KEYWORDS = new String[]{
        "arabic", "arab", "indonesia", "bahasa", "spanish", "espanol",
        "portuguese", "french", "francais", "german", "deutsch", "italian",
        "korean", "chinese", "russian", "thai", "vietnamese", "turkish",
        "hindi", "czech", "danish", "dutch", "finnish", "greek",
        "hungarian", "norwegian", "polish", "romanian", "slovak", "swedish",
        "malay", "tagalog", "filipino", "japanese"
    };
    private TextView tvSubLoading;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private String slug;
    private int ep;
    private String title;
    private String poster;
    private String type;
    private List<Integer> episodeList = new ArrayList<>();
    private boolean isEpisodeListLoading = false;
    private View btnExoNext;
    private View btnExoPrev;
    private View btnExoPlayPause;
    /** TV: true setelah Bawah dari bar waktu menaruh fokus di putar/jeda; Bawah berikutnya ke baris pil. */
    private boolean downFromTimeBar;
    private View btnExoRew;
    private View btnExoFfwd;
    private View btnExoPip;
    private View btnExoSub;
    private View btnExoSettings;
    private View btnExoFullscreen;
    private View exoBottomBar;
    private Button btnAspect;
    private Button btnQuality;
    private Button btnSpeed;
    private Button btnSubStyle;
    private Button btnSubSelector;
    private Button btnSkipOpEd;
    private float currentPlaybackSpeed = 1.0f;
    private boolean isHapticEnabled = true;
    private boolean isGeneralHapticEnabled = true;
    private boolean isSceneHapticEnabled = false; // Haptic scene audio dimatikan
    private boolean isTimeBarListenerAttached = false;
    private volatile boolean isVideoPlaying = false;
    private boolean inForeground; // di depan, atau tampil di jendela kecil (PiP)
    private boolean playOnResume; // video siap saat pemutar ditinggal; mulai begitu kembali
    /** Pemutar yang masih hidup. Hanya satu yang boleh ada, supaya suaranya tidak dobel. */
    private static java.lang.ref.WeakReference<PlayerActivity> current = new java.lang.ref.WeakReference<>(null);
    private volatile boolean isInOpEd = false;
    private Object hapticGenerator;
    private int currentAudioSessionId = C.AUDIO_SESSION_ID_UNSET;
    private int lastHapticBrightnessStep = -1;

    // Watch Portrait View components
    private View flPlayerWrapper;
    private View layoutPortraitBottom;
    private TextView tvPortraitAnimeTitle;
    private TextView tvPortraitCurrentEp;
    private TextView tvPortraitEpCount;
    private Button btnPortraitSub;
    private Button btnPortraitQuality;
    private Button btnPortraitSpeed;
    private Button btnPortraitFullscreen;
    private Button btnPortraitSort;
    private RecyclerView rvPortraitRanges;
    private RecyclerView rvPortraitEpisodes;
    private boolean isPortraitAscending = true;
    private PortraitEpisodeAdapter portraitEpisodeAdapter;
    private PortraitRangeAdapter portraitRangeAdapter;
    private PortraitEpisodeRange activePortraitRange = null;
    private final List<PortraitEpisodeRange> portraitRanges = new ArrayList<>();
    private android.window.OnBackInvokedCallback backInvokedCallback;

    public static class PortraitEpisodeRange {
        public final int start;
        public final int end;
        public final String label;

        public PortraitEpisodeRange(int start, int end) {
            this.start = start;
            this.end = end;
            this.label = start + " - " + end;
        }
    }

    private int dpToPx(int dp) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics());
    }
    private static final float[] PLAYBACK_SPEEDS = new float[]{0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f};
    private static final String[] PLAYBACK_SPEED_LABELS = new String[]{"0.5x", "0.75x", "1.0x (Normal)", "1.25x", "1.5x", "1.75x", "2.0x"};
    private long introStartMs = 0;
    private long introEndMs = 0;
    private long outroStartMs = 0;
    private long outroEndMs = 0;
    private long currentSkipTargetMs = 0;
    private boolean autoSkipOpEd = false;
    private boolean hasAutoSkippedIntro = false;
    private boolean hasAutoSkippedOutro = false;
    private float currentBrightness = 0.5f;
    private float currentVolumeFraction = -1f;
    private int activeGestureZone = 0; // 0 = none / deadzone, 1 = brightness (left edge), 2 = volume (right edge)
    private long pendingResumePosMs = -1;
    private boolean hasPromptedResume = false;
    private int loadedEp = -1; // episode yang videonya sudah siap; sebelum itu posisi pemutar belum berarti
    private long unansweredResumeMs = 0; // posisi di dialog Lanjutkan yang belum dijawab
    private long lastProgressSaveMs = 0;
    private View btnScreenLock;
    private View btnScreenUnlock;
    private boolean isScreenLocked = false;
    private boolean isNavigatingToSubDialog = false;
    /** TV: label episode & pil nilai (Kualitas / Kecepatan / Subtitle) di bar bawah kontrol. */
    private TextView tvBarEpisode, pillQuality, pillSpeed, pillSub;
    private String opEdMarkerKey = "";
    private final Runnable hideUnlockButtonRunnable = () -> {
        if (btnScreenUnlock != null && isScreenLocked) {
            btnScreenUnlock.animate()
                    .alpha(0f)
                    .setDuration(250)
                    .withEndAction(() -> {
                        if (isScreenLocked && btnScreenUnlock != null) {
                            btnScreenUnlock.setVisibility(View.GONE);
                        }
                    })
                    .start();
        }
    };

    // Subtitle Engine State
    public static class SubtitleCue {
        public final long startMs;
        public final long endMs;
        public final String text;

        public SubtitleCue(long startMs, long endMs, String text) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.text = text;
        }
    }

    private volatile List<SubtitleCue> currentCues = new ArrayList<>();
    private int currentSubLoadId = 0;
    private long subtitleOffsetMs = 0L;

    private String rawStreamUrl = "";
    private String streamReferer = "";
    private String masterStreamUrl = "";
    private int currentResizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT;
    private final List<JSONObject> streamVariants = new ArrayList<>();
    private String activeQuality = "best";
    private List<JSONObject> subtitleTracks = new ArrayList<>();
    private String enSourceSubUrl = "";
    private String idNativeSubUrl = "";
    private String activeSubUrl = "";
    private String activeSubLang = "id"; // Default Indonesian
    private String activeEngine = "os_merge"; // "os_merge" | "ai" | "raw"
    private boolean subEnabled = true;
    private String activeStreamMode = "sub"; // "sub" | "dub"
    private String activeSource = "";
    private String requestMode = "sub";
    private String customSubtitleName = "";
    private String customSubtitleUrl = "";
    private static final int REQUEST_CODE_PICK_SUBTITLE = 8769;
    private boolean hasAiKey = false;
    private String configuredAiModel = "gemini-3.1-flash-lite";
    private boolean isHlsMode = false;
    private boolean hasFallbackAttempted = false;
    private boolean hasAutoRetriedStream = false;
    private int consecutiveRecoveryAttempts = 0;
    private static final int MAX_RECOVERY_ATTEMPTS = 2;
    private boolean anipmLaunched = false;
    private int currentResolveLoadId = 0;

    private boolean isHlsStream(String url) {
        if (url == null || url.isEmpty()) return false;
        String lower = url.toLowerCase();
        int qIdx = lower.indexOf('?');
        String path = (qIdx >= 0) ? lower.substring(0, qIdx) : lower;
        if (path.endsWith(".m3u8") || path.endsWith("/m3u8")) return true;
        if (path.endsWith(".ts") || path.endsWith(".ts.jpg") || path.endsWith(".jpg")
                || path.endsWith(".mp4") || path.endsWith(".m4s") || path.endsWith(".aac")) return false;
        return lower.contains(".m3u8")
                || lower.contains("format=m3u8")
                || lower.contains("output=m3u8")
                || lower.contains("/api/hls")
                || lower.contains("/hls/playlist");
    }

    private String lastSubtitleText = "";
    private boolean hasAppliedTrackSelectionForStream = false;
    private final Runnable subtitleSyncRunnable = new Runnable() {
        @Override
        public void run() {
            refreshSubtitleText();

            if (player != null) {
                checkSkipTimes(player.getCurrentPosition());
                checkUpNext(player.getCurrentPosition());
                recordWatchProgress(false);
            }

            if (player != null && player.isPlaying()) {
                int syncInterval = TvFocusHelper.isTv(PlayerActivity.this) ? 150 : 75;
                handler.postDelayed(this, syncInterval);
            }
        }
    };

    /** Teks contoh selama sheet Gaya subtitle terbuka (TV), dipakai bila tidak ada cue aktif. */
    private String subPreviewText;
    private TextView subPreviewChip;

    /** Tampilkan cue aktif (atau teks pratinjau), sembunyikan bila tidak ada. */
    private void refreshSubtitleText() {
        if (tvSubtitles == null) return;
        SubtitleCue active = player != null && subEnabled ? findActiveCue(player.getCurrentPosition()) : null;
        String show = active != null ? active.text : subPreviewText;
        if (show != null) {
            if (tvSubtitles.getVisibility() != View.VISIBLE || !show.equals(lastSubtitleText)) {
                lastSubtitleText = show;
                tvSubtitles.setText(show);
                tvSubtitles.setVisibility(View.VISIBLE);
                tvSubtitles.bringToFront();
            }
        } else if (tvSubtitles.getVisibility() == View.VISIBLE) {
            lastSubtitleText = "";
            tvSubtitles.setText("");
            tvSubtitles.setVisibility(View.GONE);
        }
    }

    private final Runnable upNextTick = new Runnable() {
        @Override
        public void run() {
            if (upNextSecondsLeft < 0) return;
            // Hitung mundur berhenti saat video dijeda.
            if (player != null && player.isPlaying()) upNextSecondsLeft--;
            if (upNextSecondsLeft <= 0) {
                hideUpNext();
                playNextEpisode();
                return;
            }
            renderUpNextCountdown();
            handler.postDelayed(this, 1000);
        }
    };

    /** Tampilkan kartu Berikutnya saat ending mulai, atau 25 detik sebelum episode habis. */
    private void checkUpNext(long posMs) {
        if (layoutUpNext == null || player == null || upNextCancelled || upNextSecondsLeft >= 0) return;
        if (episodeList == null || episodeList.isEmpty() || !hasNextEpisode()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode()) return;
        long dur = player.getDuration();
        if (dur == C.TIME_UNSET || dur < 120_000) return;
        boolean outroNearEnd = outroStartMs > 0 && outroEndMs > outroStartMs && dur - outroStartMs < 240_000;
        boolean inOutro = outroNearEnd && posMs >= outroStartMs && posMs < outroEndMs;
        if (!inOutro && dur - posMs > 25_000) return;
        upNextSecondsLeft = 10;
        if (tvUpNextTitle != null) tvUpNextTitle.setText("Episode " + getNextEpisodeNumber());
        if (tvUpNextMeta != null) tvUpNextMeta.setText(title != null ? title : "");
        if (ivUpNextThumb != null && poster != null && !poster.isEmpty()) ImageLoader.load(poster, ivUpNextThumb, 192, 108);
        renderUpNextCountdown();
        if (btnSkipOpEd != null) btnSkipOpEd.setVisibility(View.GONE);
        hideEpisodeStrip();
        layoutUpNext.setAlpha(0f);
        layoutUpNext.setVisibility(View.VISIBLE);
        layoutUpNext.animate().alpha(1f).setDuration(250).start();
        if (TvFocusHelper.isTv(this) && btnUpNextPlay != null) {
            // Kontrol yang sedang tampil akan merebut fokus; tutup dulu supaya fokus jatuh ke kartu.
            if (playerView != null && playerView.isControllerFullyVisible()) playerView.hideController();
            hideTopBar();
            upNextSel = 0;
            btnUpNextPlay.requestFocus();
        }
        handler.removeCallbacks(upNextTick);
        handler.postDelayed(upNextTick, 1000);
    }

    private void renderUpNextCountdown() {
        // Kartu versi TV (punya bar hitung mundur) memakai format ringkas mono; HP tetap "detik".
        if (tvUpNextCountdown != null) tvUpNextCountdown.setText("Diputar dalam " + upNextSecondsLeft + (pbUpNext != null ? " d" : " detik"));
        if (pbUpNext != null) pbUpNext.setProgress(Math.max(0, upNextSecondsLeft));
    }

    /**
     * Remote TV saat kartu Berikutnya tampil. Tanpa ini OK jatuh ke jeda/putar dan kiri/kanan
     * ke seek di dispatchKeyEvent, jadi tombol kartu tidak bisa dipilih maupun ditekan.
     * Selama kartu tampil, kartu memegang D-pad sepenuhnya (kontrol player tidak ikut):
     * kiri/kanan pindah antara Putar sekarang dan Batal, OK langsung menekan tombol terpilih
     * saat ditekan (KEY_UP-nya ditelan supaya tidak bocor ke episode berikutnya), Back = Batal.
     * Pilihan disimpan sendiri (upNextSel), jadi tetap jalan walau fokus Android direbut view lain.
     */
    private boolean handleUpNextKey(KeyEvent event) {
        int code = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean isOk = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A;
        // KEY_UP dari tombol yang sudah dipakai kartu (kartu mungkin sudah tertutup).
        if (!down && upNextSwallowUpKey == code) {
            upNextSwallowUpKey = -1;
            return true;
        }
        if (layoutUpNext == null || layoutUpNext.getVisibility() != View.VISIBLE || btnUpNextPlay == null) return false;
        View cancel = layoutUpNext.findViewById(R.id.btn_up_next_cancel);
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
                if (down) {
                    if (event.getRepeatCount() == 0) {
                        upNextSwallowUpKey = code;
                        upNextCancelled = true;
                        hideUpNext();
                    }
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) {
                    upNextSel = (code == KeyEvent.KEYCODE_DPAD_RIGHT && cancel != null) ? 1 : 0;
                    focusUpNextSel();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) focusUpNextSel();
                return true;
            default:
                if (!isOk) return false;
                if (down && event.getRepeatCount() == 0) {
                    upNextSwallowUpKey = code;
                    View f = getCurrentFocus();
                    // Hormati fokus Android bila memang ada di salah satu tombol kartu.
                    if (f == btnUpNextPlay) upNextSel = 0;
                    else if (f != null && f == cancel) upNextSel = 1;
                    android.util.Log.d("KitsuneFocus", "Kartu Berikutnya: OK pada " + (upNextSel == 1 ? "Batal" : "Putar sekarang"));
                    if (upNextSel == 1 && cancel != null) cancel.performClick();
                    else btnUpNextPlay.performClick();
                }
                return true;
        }
    }

    private void focusUpNextSel() {
        View target = upNextSel == 1 && layoutUpNext != null ? layoutUpNext.findViewById(R.id.btn_up_next_cancel) : btnUpNextPlay;
        if (target != null && target.getVisibility() == View.VISIBLE && !target.isFocused()) target.requestFocus();
    }

    private void hideUpNext() {
        handler.removeCallbacks(upNextTick);
        upNextSecondsLeft = -1;
        if (layoutUpNext != null && layoutUpNext.getVisibility() == View.VISIBLE) {
            if (layoutUpNext.hasFocus() && playerView != null) playerView.requestFocus();
            layoutUpNext.setVisibility(View.GONE);
        }
    }

    private void doSkipOpEd() {
        if (player != null && currentSkipTargetMs > 0) {
            long pos = player.getCurrentPosition();
            if (introEndMs > introStartMs && pos >= introStartMs && pos < introEndMs) {
                hasAutoSkippedIntro = true;
            }
            if (outroEndMs > outroStartMs && pos >= outroStartMs && pos < outroEndMs) {
                hasAutoSkippedOutro = true;
            }
            player.seekTo(currentSkipTargetMs);
            if (btnSkipOpEd != null) {
                if (TvFocusHelper.isTv(this) && (btnSkipOpEd.isFocused() || getCurrentFocus() == btnSkipOpEd)) {
                    if (playerView != null) {
                        playerView.requestFocus();
                    }
                }
                btnSkipOpEd.setVisibility(View.GONE);
            }
            long sec = currentSkipTargetMs / 1000;
            currentSkipTargetMs = 0;
            String timeStr = String.format("%02d:%02d", sec / 60, sec % 60);
            performHapticClick();
            Toast.makeText(this, "Melompat ke " + timeStr, Toast.LENGTH_SHORT).show();
        }
    }

    private void updateSkipButtonLabel(boolean isIntro) {
        if (btnSkipOpEd == null) return;
        boolean isTv = TvFocusHelper.isTv(this);
        String action = isIntro ? "Lewati opening" : "Lewati ending";
        btnSkipOpEd.setAllCaps(false);
        if (isTv) {
            boolean focused = btnSkipOpEd.isFocused() || getCurrentFocus() == btnSkipOpEd;
            btnSkipOpEd.setText(focused ? (action + "  ·  OK") : ("▼  " + action));
        } else {
            btnSkipOpEd.setText(action);
        }
    }

    private void checkSkipTimes(long posMs) {
        if (btnSkipOpEd == null || player == null) return;
        boolean inIntro = (introEndMs > introStartMs && introEndMs > 0 && (introEndMs - introStartMs) >= 5_000
                && posMs >= introStartMs && posMs < (introEndMs - 500));
        boolean inOutro = (outroEndMs > outroStartMs && outroEndMs > 0 && (outroEndMs - outroStartMs) >= 5_000
                && posMs >= outroStartMs && posMs < (outroEndMs - 500));
        isInOpEd = (inIntro || inOutro);

        if (autoSkipOpEd) {
            if (inIntro && !hasAutoSkippedIntro) {
                hasAutoSkippedIntro = true;
                currentSkipTargetMs = introEndMs + 500;
                doSkipOpEd();
                return;
            } else if (inOutro && !hasAutoSkippedOutro) {
                hasAutoSkippedOutro = true;
                currentSkipTargetMs = outroEndMs + 500;
                doSkipOpEd();
                return;
            }
        }

        // Kartu Berikutnya sedang tampil: tombol lewati ending tidak perlu muncul.
        if (upNextSecondsLeft >= 0) return;
        // Strip episode tampil: tombol lewati muncul lagi setelah strip ditutup.
        if (isEpisodeStripShown()) return;
        boolean isTv = TvFocusHelper.isTv(this);
        if (inIntro) {
            currentSkipTargetMs = introEndMs + 500;
            updateSkipButtonLabel(true);
            if (btnSkipOpEd.getVisibility() != View.VISIBLE) {
                btnSkipOpEd.setVisibility(View.VISIBLE);
                if (isTv) {
                    btnSkipOpEd.requestFocus();
                    updateSkipButtonLabel(true);
                }
            }
        } else if (inOutro) {
            currentSkipTargetMs = outroEndMs + 500;
            updateSkipButtonLabel(false);
            if (btnSkipOpEd.getVisibility() != View.VISIBLE) {
                btnSkipOpEd.setVisibility(View.VISIBLE);
                if (isTv) {
                    btnSkipOpEd.requestFocus();
                    updateSkipButtonLabel(false);
                }
            }
        } else {
            currentSkipTargetMs = 0;
            if (btnSkipOpEd.getVisibility() == View.VISIBLE) {
                if (isTv && (btnSkipOpEd.isFocused() || getCurrentFocus() == btnSkipOpEd)) {
                    if (playerView != null) {
                        playerView.requestFocus();
                    }
                }
                btnSkipOpEd.setVisibility(View.GONE);
            }
        }
    }

    private void fetchSkipTimesAsync(final String curSlug, final int curEp, final String curTitle, final String curMalId) {
        final int targetResolveId = currentResolveLoadId;
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                String u = "http://127.0.0.1:8767/api/episode/skip_times?slug=" + URLEncoder.encode(curSlug != null ? curSlug : "", "UTF-8")
                        + "&ep=" + curEp
                        + (curTitle != null && !curTitle.isEmpty() ? "&title=" + URLEncoder.encode(curTitle, "UTF-8") : "")
                        + (curMalId != null && !curMalId.isEmpty() ? "&mal_id=" + URLEncoder.encode(curMalId, "UTF-8") : "");
                conn = (HttpURLConnection) new URL(u).openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(10000);
                if (conn.getResponseCode() == 200) {
                    BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                    r.close();
                    JSONObject res = new JSONObject(sb.toString());
                    if (res.optBoolean("success", false)) {
                        JSONObject data = res.optJSONObject("data");
                        if (data != null) {
                            JSONObject inObj = data.optJSONObject("intro");
                            JSONObject outObj = data.optJSONObject("outro");
                            long sIn = inObj != null ? (long) (inObj.optDouble("start", 0) * 1000) : 0;
                            long eIn = inObj != null ? (long) (inObj.optDouble("end", 0) * 1000) : 0;
                            long sOut = outObj != null ? (long) (outObj.optDouble("start", 0) * 1000) : 0;
                            long eOut = outObj != null ? (long) (outObj.optDouble("end", 0) * 1000) : 0;

                            runOnUiThread(() -> {
                                if (targetResolveId != currentResolveLoadId) return;
                                boolean updated = false;
                                if (eIn > sIn && eIn > 0 && (eIn - sIn) >= 5000 && introEndMs == 0) {
                                    introStartMs = sIn;
                                    introEndMs = eIn;
                                    updated = true;
                                }
                                if (eOut > sOut && eOut > 0 && (eOut - sOut) >= 5000 && outroEndMs == 0) {
                                    outroStartMs = sOut;
                                    outroEndMs = eOut;
                                    updated = true;
                                }
                                if (updated && player != null) {
                                    checkSkipTimes(player.getCurrentPosition());
                                }
                                if (updated) updateOpEdMarkers();
                            });
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Palette.apply(this, true);
        super.onCreate(savedInstanceState);
        closePreviousPlayer();
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        boolean isTvOrLandscape = TvFocusHelper.isTv(this) || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (isTvOrLandscape) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backInvokedCallback = this::handleBackAction;
            try {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    backInvokedCallback
                );
            } catch (Throwable ignored) {}
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                if (lp != null) {
                    if (!TvFocusHelper.isTv(this) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
                    } else {
                        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                    }
                    getWindow().setAttributes(lp);
                }
            }
        } catch (Throwable ignored) {}

        if (TvFocusHelper.isTv(this)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }

        setContentView(R.layout.activity_player);

        if (!TvFocusHelper.isTv(this)) {
            View playerRoot = findViewById(R.id.player_root);
            if (playerRoot != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
                playerRoot.setOnApplyWindowInsetsListener((v, insets) -> {
                    boolean isLand = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
                    if (isLand) {
                        v.setPadding(0, 0, 0, 0);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            return android.view.WindowInsets.CONSUMED;
                        }
                        return insets.consumeSystemWindowInsets();
                    }
                    return v.onApplyWindowInsets(insets);
                });
            }
        }

        slug = getIntent().getStringExtra("slug");
        String passedMode = getIntent().getStringExtra("mode");
        requestMode = (passedMode != null && !passedMode.isEmpty() && "dub".equalsIgnoreCase(passedMode)) ? "dub" : "sub";
        ep = getIntent().getIntExtra("ep", 1);
        title = getIntent().getStringExtra("title");
        poster = getIntent().getStringExtra("poster");
        type = getIntent().getStringExtra("type");
        ArrayList<Integer> passedList = getIntent().getIntegerArrayListExtra("episode_list");
        if (passedList != null) {
            episodeList.addAll(passedList);
        }

        flPlayerWrapper = findViewById(R.id.fl_player_wrapper);
        layoutPortraitBottom = findViewById(R.id.layout_portrait_bottom);
        tvPortraitAnimeTitle = findViewById(R.id.tv_portrait_anime_title);
        tvPortraitCurrentEp = findViewById(R.id.tv_portrait_current_ep);
        tvPortraitEpCount = findViewById(R.id.tv_portrait_ep_count);
        btnPortraitSub = findViewById(R.id.btn_portrait_sub);
        btnPortraitQuality = findViewById(R.id.btn_portrait_quality);
        btnPortraitSpeed = findViewById(R.id.btn_portrait_speed);
        btnPortraitFullscreen = findViewById(R.id.btn_portrait_fullscreen);
        btnPortraitPip = findViewById(R.id.btn_portrait_pip);
        btnPortraitSort = findViewById(R.id.btn_portrait_sort);
        rvPortraitRanges = findViewById(R.id.rv_portrait_ranges);
        rvPortraitEpisodes = findViewById(R.id.rv_portrait_episodes);

        if (layoutPortraitBottom != null && !TvFocusHelper.isTv(this)) {
            if (title != null && !title.isEmpty()) {
                tvPortraitAnimeTitle.setText(title);
            } else {
                tvPortraitAnimeTitle.setText("Episode " + ep);
            }
            tvPortraitCurrentEp.setText("Memutar Episode " + ep);

            android.widget.ImageButton btnPortraitBack = findViewById(R.id.btn_portrait_back);
            if (btnPortraitBack != null) {
                btnPortraitBack.setOnClickListener(v -> handleBackAction());
            }

            if (btnPortraitPip != null) {
                if (isPipSupported()) {
                    btnPortraitPip.setVisibility(View.VISIBLE);
                    btnPortraitPip.setOnClickListener(v -> {
                        HapticHelper.performClick(v);
                        enterPipMode();
                    });
                } else {
                    btnPortraitPip.setVisibility(View.GONE);
                }
            }

            if (btnPortraitSub != null) {
                btnPortraitSub.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    showSubtitleSelectorDialog();
                });
            }
            if (btnPortraitQuality != null) {
                btnPortraitQuality.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    showQualitySelectorDialog();
                });
            }
            if (btnPortraitSpeed != null) {
                btnPortraitSpeed.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    showSpeedSelectorDialog();
                });
            }
            if (btnPortraitFullscreen != null) {
                btnPortraitFullscreen.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                });
            }
            if (btnPortraitSort != null) {
                btnPortraitSort.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    isPortraitAscending = !isPortraitAscending;
                    btnPortraitSort.setText(isPortraitAscending ? "Urutan: 1 - N" : "Urutan: N - 1");
                    updatePortraitEpisodeDisplay();
                });
            }

            if (rvPortraitEpisodes != null) {
                rvPortraitEpisodes.setLayoutManager(new GridLayoutManager(this, 4));
                portraitEpisodeAdapter = new PortraitEpisodeAdapter();
                rvPortraitEpisodes.setAdapter(portraitEpisodeAdapter);
            }

            if (rvPortraitRanges != null) {
                rvPortraitRanges.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
                portraitRangeAdapter = new PortraitRangeAdapter();
                rvPortraitRanges.setAdapter(portraitRangeAdapter);
            }
        }

        ensureEpisodeListLoaded();
        loadWatchedEpisodes();

        playerView = findViewById(R.id.player_view);
        hudOsd = findViewById(R.id.hud_osd);
        tvOsdIcon = findViewById(R.id.tv_osd_icon);
        tvOsdVal = findViewById(R.id.tv_osd_val);
        pbOsdBar = findViewById(R.id.pb_osd_bar);
        tvRippleLeft = findViewById(R.id.tv_ripple_left);
        tvRippleRight = findViewById(R.id.tv_ripple_right);
        hudHoldSpeed = findViewById(R.id.hud_hold_speed);
        tvHoldSpeedIcon = findViewById(R.id.tv_hold_speed_icon);
        tvHoldSpeedText = findViewById(R.id.tv_hold_speed_text);

        layoutTopBar = findViewById(R.id.layout_top_bar);
        boolean isLandscape = TvFocusHelper.isTv(this) || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (layoutTopBar != null) {
            layoutTopBar.setVisibility(isLandscape ? View.VISIBLE : View.GONE);
        }
        tvPlayerTitle = findViewById(R.id.tv_player_title);
        tvSubStatus = findViewById(R.id.tv_sub_status);
        btnPlayerBack = findViewById(R.id.btn_player_back);
        tvPlayerClock = findViewById(R.id.tv_player_clock);
        if (TvFocusHelper.isTv(this)) {
            // Desain TV: info status & jam memakai huruf mono.
            if (tvSubStatus != null) tvSubStatus.setTypeface(android.graphics.Typeface.MONOSPACE);
            if (tvPlayerClock != null) tvPlayerClock.setTypeface(android.graphics.Typeface.MONOSPACE);
            // Tombol Lewati OP/ED berbentuk pil di TV.
            View skip = findViewById(R.id.btn_skip_op_ed);
            if (skip instanceof com.google.android.material.button.MaterialButton) {
                ((com.google.android.material.button.MaterialButton) skip).setCornerRadius(dpToPx(19));
            }
        }
        tvPlayerEndsAt = findViewById(R.id.tv_player_ends_at);
        layoutUpNext = findViewById(R.id.layout_up_next);
        tvUpNextTitle = findViewById(R.id.tv_up_next_title);
        tvUpNextCountdown = findViewById(R.id.tv_up_next_countdown);
        tvUpNextMeta = findViewById(R.id.tv_up_next_meta);
        pbUpNext = findViewById(R.id.pb_up_next);
        ivUpNextThumb = findViewById(R.id.iv_up_next_thumb);
        btnUpNextPlay = findViewById(R.id.btn_up_next_play);
        if (btnUpNextPlay != null) btnUpNextPlay.setOnClickListener(v -> { hideUpNext(); playNextEpisode(); });
        View btnUpNextCancel = findViewById(R.id.btn_up_next_cancel);
        if (btnUpNextCancel != null) btnUpNextCancel.setOnClickListener(v -> { upNextCancelled = true; hideUpNext(); });
        layoutPauseOverlay = findViewById(R.id.layout_pause_overlay);
        tvPauseTitle = findViewById(R.id.tv_pause_title);
        tvPauseMeta = findViewById(R.id.tv_pause_meta);
        tvPauseSynopsis = findViewById(R.id.tv_pause_synopsis);
        synopsis = getIntent().getStringExtra("synopsis");
        updatePlayerClock();

        layoutBuffering = findViewById(R.id.layout_buffering);
        tvBufferingText = findViewById(R.id.tv_buffering_text);
        tvSubtitles = findViewById(R.id.tv_subtitles);
        layoutSubLoading = findViewById(R.id.layout_sub_loading);
        tvSubLoading = findViewById(R.id.tv_sub_loading);

        if (title != null && !title.isEmpty()) {
            tvPlayerTitle.setText(TabletUi.is(this) ? title : title + " - Ep " + ep);
        } else {
            tvPlayerTitle.setText("Episode " + ep);
        }

        if (btnPlayerBack != null) {
            btnPlayerBack.setOnClickListener(v -> handleBackAction());
        }

        btnPip = findViewById(R.id.btn_pip);
        if (btnPip != null) {
            if (isPipSupported()) {
                btnPip.setVisibility(View.VISIBLE);
                btnPip.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    enterPipMode();
                });
            } else {
                btnPip.setVisibility(View.GONE);
            }
        }

        btnAspect = findViewById(R.id.btn_aspect);
        if (btnAspect != null) {
            btnAspect.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                cycleAspectRatio();
            });
        }

        btnQuality = findViewById(R.id.btn_quality);
        if (btnQuality != null) {
            btnQuality.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                showQualitySelectorDialog();
            });
        }

        btnSpeed = findViewById(R.id.btn_speed);
        if (btnSpeed != null) {
            btnSpeed.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                showSpeedSelectorDialog();
            });
        }
        currentPlaybackSpeed = 1.0f;
        updateSpeedButtonLabel();

        btnSubStyle = findViewById(R.id.btn_sub_style);
        if (btnSubStyle != null) {
            btnSubStyle.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                showSubtitleStyleDialog();
            });
        }

        btnSubSelector = findViewById(R.id.btn_sub_selector);
        if (btnSubSelector != null) {
            btnSubSelector.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                showSubtitleSelectorDialog();
            });
        }

        btnSkipOpEd = findViewById(R.id.btn_skip_op_ed);
        if (btnSkipOpEd != null) {
            btnSkipOpEd.setOnClickListener(v -> doSkipOpEd());
            if (TvFocusHelper.isTv(this)) {
                TvFocusHelper.attachFocusScale(btnSkipOpEd, 1.10f, 6f);
                btnSkipOpEd.setOnFocusChangeListener((v, hasFocus) -> {
                    boolean inIntro = (introEndMs > introStartMs && player != null
                            && player.getCurrentPosition() >= introStartMs && player.getCurrentPosition() < introEndMs);
                    updateSkipButtonLabel(inIntro);
                });
            }
        }

        btnScreenLock = findViewById(R.id.btn_screen_lock);
        if (btnScreenLock != null) {
            btnScreenLock.setOnClickListener(v -> lockScreen());
            if (TvFocusHelper.isTv(this)) {
                btnScreenLock.setVisibility(View.GONE);
            }
        }

        btnScreenUnlock = findViewById(R.id.btn_screen_unlock);
        if (btnScreenUnlock != null) {
            btnScreenUnlock.setOnClickListener(v -> unlockScreen());
            btnScreenUnlock.setVisibility(View.GONE);
        }

        try {
            SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", MODE_PRIVATE);
            autoSkipOpEd = sp.getBoolean("auto_skip_op_ed", false);
            isGeneralHapticEnabled = !TvFocusHelper.isTv(this) && sp.getBoolean("pref_general_haptic", sp.getBoolean("pref_haptic", true));
            isHapticEnabled = isGeneralHapticEnabled;
            isSceneHapticEnabled = !TvFocusHelper.isTv(this) && sp.getBoolean("pref_scene_haptic", false);
            currentResizeMode = TvFocusHelper.isTv(this)
                    ? AspectRatioFrameLayout.RESIZE_MODE_FIT
                    : sp.getInt("aspect_mode", AspectRatioFrameLayout.RESIZE_MODE_FIT);
            activeEngine = sp.getString("pref_sub_engine", "os_merge");
            if ("gtx".equals(activeEngine) || "gtx+".equals(activeEngine) || "aigtx".equals(activeEngine) || "gtx+_dual".equals(activeEngine) || "os_dual".equals(activeEngine)) activeEngine = "os_merge";
            activeSubLang = sp.getString("pref_sub_lang", "id");
            subEnabled = sp.getBoolean("pref_sub_enabled", true);
            if (playerView != null) {
                playerView.setResizeMode(currentResizeMode);
                playerView.setHapticFeedbackEnabled(true);
            }
            updateAspectButtonLabel();
        } catch (Throwable ignored) {}

        setupTabletControls();
        updateLayoutForOrientation(getResources().getConfiguration().orientation);

        // Pastikan hideSystemUi / showSystemUi dieksekusi setelah decorView terpasang di window
        try {
            getWindow().getDecorView().post(this::applySystemUiVisibility);
        } catch (Throwable ignored) {}

        applySubtitleStyle();

        // Pasang respon fokus D-Pad TV pada tombol kontrol player
        TvFocusHelper.attachFocusScale(btnPlayerBack, 1.15f, 6f);
        TvFocusHelper.attachFocusScale(btnAspect, 1.08f, 6f);
        TvFocusHelper.attachFocusScale(btnQuality, 1.08f, 6f);
        TvFocusHelper.attachFocusScale(btnSpeed, 1.08f, 6f);
        TvFocusHelper.attachFocusScale(btnSubStyle, 1.08f, 6f);
        TvFocusHelper.attachFocusScale(btnSubSelector, 1.08f, 6f);

        try {
            audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        } catch (Throwable ignored) {}

        initExoPlayer();
        setupExoNativeControls();
        setupGestureControls();
        registerPipReceiver();
        checkAndPromptResume();
        resolveAndPlayStream();
    }

    /** Tag logcat untuk jejak fokus TV: {@code adb logcat -s KitsuneTVFocus}. */
    private static final String FOCUS_LOG = "KitsuneTVFocus";
    /** Tombol yang membuka sheet TV paling luar (pil, CC, gear); fokus kembali ke sini saat sheet terakhir ditutup. */
    private View sheetOpener;
    /** Jumlah sheet TV yang sedang tampil (sheet anak dibuka sebelum listener tutup sheet induk jalan). */
    private int tvSheetsShowing;
    /** Batas waktu auto-hide kontrol sebelum sheet dibuka; -1 = kontrol tidak sedang ditahan. */
    private int pinnedControllerTimeoutMs = -1;
    /** Tombol yang harus fokus lagi saat jendela player kembali aktif setelah sheet hilang. */
    private View pendingFocusRestore;
    private View focusGuardView;
    private long focusGuardUntil;
    private final Runnable focusGuardTick = new Runnable() {
        @Override public void run() {
            View v = focusGuardView;
            if (v == null || playerView == null) return;
            if (SystemClock.uptimeMillis() > focusGuardUntil || !v.isAttachedToWindow()) { focusGuardView = null; return; }
            if (!v.hasFocus()) {
                View was = getCurrentFocus();
                if (!playerView.isControllerFullyVisible()) playerView.showController();
                boolean ok = v.requestFocus();
                android.util.Log.d(FOCUS_LOG, "guard: fokus di " + focusName(was) + ", kembali ke " + focusName(v) + " ok=" + ok);
            }
            handler.postDelayed(this, 100);
        }
    };

    /**
     * TV: jaga fokus di v selama ms. Kontrol ExoPlayer menata ulang bar bawah (relayout video, teks pil,
     * tampil-ulang kontrol) sampai ~0,5 dtk setelah aksi dan bisa memindahkan fokus ke tombol lain.
     * Selama dijaga, fokus dikembalikan ke v; tombol remote apa pun menghentikan penjagaan.
     */
    private String focusName(View v) {
        if (v == null) return "null";
        if (v == pillQuality) return "pil kualitas";
        if (v == pillSpeed) return "pil kecepatan";
        if (v == pillSub) return "pil subtitle";
        if (v == btnExoSettings) return "gear";
        if (v == btnExoSub) return "CC";
        if (v == playerView) return "playerView";
        try { return v.getClass().getSimpleName() + "#" + (v.getId() != View.NO_ID ? getResources().getResourceEntryName(v.getId()) : "-"); }
        catch (Exception e) { return v.getClass().getSimpleName(); }
    }

    private void guardFocus(View v, long ms) {
        if (v == null || playerView == null || !TvFocusHelper.isTv(this)) return;
        focusGuardView = v;
        focusGuardUntil = SystemClock.uptimeMillis() + ms;
        handler.removeCallbacks(focusGuardTick);
        handler.post(focusGuardTick);
    }

    private void cycleAspectRatio() {
        try {
            if (playerView == null) return;
            boolean isTv = TvFocusHelper.isTv(this);
            // TV: relayout video dan teks pil membuat fokus lompat ke pil pertama; kembalikan ke tombol asal.
            final View keepFocus = isTv ? getCurrentFocus() : null;
            if (keepFocus != null && keepFocus != playerView) guardFocus(keepFocus, 1500);
            if (currentResizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                currentResizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM;
                applyResizeModeAndSave(isTv ? "perbesar, tepi dipangkas" : "ZOOM (Penuh Sampai Notch)");
            } else if (currentResizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
                currentResizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL;
                applyResizeModeAndSave(isTv ? "regang penuh" : "FILL (Rentang Penuh Sampai Notch)");
            } else {
                currentResizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT;
                applyResizeModeAndSave(isTv ? "pas, rasio asli" : "FIT (Skala Asli 16:9)");
            }
        } catch (Throwable ignored) {}
    }

    private void applyResizeModeAndSave(String toastLabel) {
        try {
            if (playerView == null) return;
            if (toastLabel != null && !toastLabel.isEmpty()) {
                Toast.makeText(this, (TvFocusHelper.isTv(this) ? "Rasio layar: " : "Mode Layar: ") + toastLabel, Toast.LENGTH_SHORT).show();
            }
            playerView.setResizeMode(currentResizeMode);
            View sv = playerView.getVideoSurfaceView();
            if (sv != null) {
                sv.requestLayout();
            }
            playerView.requestLayout();
            if (!TvFocusHelper.isTv(this) && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
                hideSystemUi();
            }
            getSharedPreferences("kitsunetv_player_prefs", MODE_PRIVATE)
                    .edit().putInt("aspect_mode", currentResizeMode).apply();
            updateAspectButtonLabel();
            updateSubStatusText(true);
        } catch (Throwable ignored) {}
    }

    private void updateAspectButtonLabel() {
        try {
            if (btnAspect == null) return;
            btnAspect.setText(getAspectLabel());
        } catch (Throwable ignored) {}
    }

    private void hideSystemUi() {
        if (TvFocusHelper.isTv(this)) {
            // Android TV selalu berada di mode leanback fullscreen tanpa status bar / navigation bar.
            // Jangan dispatch perubahan window insets atau system UI flags agar tidak memicu window re-layout
            // dan tidak menyebabkan Hardware Composer (HWC) pada TV TCL mem-bypass layer UI overlay.
            return;
        }
        try {
            Window window = getWindow();
            if (window != null) {
                window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    WindowManager.LayoutParams lp = window.getAttributes();
                    if (lp != null) {
                        lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                        window.setAttributes(lp);
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    window.setDecorFitsSystemWindows(false);
                    android.view.WindowInsetsController controller = window.getInsetsController();
                    if (controller != null) {
                        controller.hide(android.view.WindowInsets.Type.statusBars() | android.view.WindowInsets.Type.navigationBars());
                        controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    }
                }
                View decorView = window.getDecorView();
                if (decorView != null) {
                    decorView.setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                    );
                }
            }
        } catch (Throwable ignored) {}
    }

    private void showSystemUiForPortrait() {
        try {
            Window window = getWindow();
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    window.setDecorFitsSystemWindows(true);
                    android.view.WindowInsetsController controller = window.getInsetsController();
                    if (controller != null) {
                        controller.show(android.view.WindowInsets.Type.statusBars() | android.view.WindowInsets.Type.navigationBars());
                        controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_DEFAULT);
                    }
                } else {
                    View decorView = window.getDecorView();
                    if (decorView != null) {
                        decorView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private void applySystemUiVisibility() {
        if (TvFocusHelper.isTv(this) || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            hideSystemUi();
        } else {
            showSystemUiForPortrait();
        }
    }

    /** HP landscape (Figma Phone): tombol kembali 48dp bulat tanpa latar, judul 15sp, status 11sp, jam disembunyikan. */
    private void stylePhoneLandscapeBar() {
        if (btnPlayerBack != null) {
            android.util.TypedValue tv = new android.util.TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
            btnPlayerBack.setBackgroundResource(tv.resourceId);
            btnPlayerBack.setImageResource(R.drawable.ic_ph_back);
            btnPlayerBack.setColorFilter(0xFFFFFFFF);
            btnPlayerBack.setPadding(dpToPx(13), dpToPx(13), dpToPx(13), dpToPx(13));
            ViewGroup.LayoutParams lp = btnPlayerBack.getLayoutParams();
            lp.width = lp.height = dpToPx(48);
            btnPlayerBack.setLayoutParams(lp);
        }
        if (tvPlayerTitle != null) tvPlayerTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        if (tvSubStatus != null) tvSubStatus.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
        if (layoutTopBar != null) layoutTopBar.setPadding(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(16));
        View clock = findViewById(R.id.layout_player_clock);
        if (clock != null) clock.setVisibility(View.GONE);
    }

    /** Tablet mendatar (Figma Tablet · Player): judul 18sp, info 12sp mono, scrim atas 140dp. */
    private void styleTabletTopBar() {
        tvPlayerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        tvPlayerTitle.setTextColor(Palette.IMG_TEXT);
        if (tvSubStatus != null) {
            tvSubStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tvSubStatus.setTextColor(0xFFD6D3CD);
        }
        layoutTopBar.setPadding(dpToPx(16), dpToPx(16), dpToPx(16), dpToPx(76));
        layoutTopBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xBF000000, 0x00000000}));
    }

    private void updateLayoutForOrientation(int orientation) {
        boolean isTv = TvFocusHelper.isTv(this);
        if (isTv || orientation == Configuration.ORIENTATION_LANDSCAPE) {
            // Mode Landscape Fullscreen
            if (layoutPortraitBottom != null) {
                layoutPortraitBottom.setVisibility(View.GONE);
            }
            if (flPlayerWrapper != null) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                flPlayerWrapper.setLayoutParams(lp);
            }
            // Pulihkan tombol aksi kontrol di landscape & TV
            if (btnAspect != null) btnAspect.setVisibility(View.VISIBLE);
            if (btnQuality != null) btnQuality.setVisibility(View.VISIBLE);
            if (btnSpeed != null) btnSpeed.setVisibility(View.VISIBLE);
            if (btnSubStyle != null) btnSubStyle.setVisibility(View.VISIBLE);
            if (btnSubSelector != null) btnSubSelector.setVisibility(View.VISIBLE);
            if (tvSubStatus != null) tvSubStatus.setVisibility(View.VISIBLE);
            if (layoutTopBar != null) {
                int padStart = isTv ? getResources().getDimensionPixelSize(R.dimen.tv_overscan_horizontal) : dpToPx(16);
                layoutTopBar.setPadding(padStart, dpToPx(16), padStart, dpToPx(16));
            }
            if (!isTv) stylePhoneLandscapeBar();
            if (tabletPlayer != null) styleTabletTopBar();
            hideSystemUi();
        } else {
            // Mode Watch Portrait View
            if (layoutPortraitBottom != null) {
                layoutPortraitBottom.setVisibility(View.VISIBLE);
            }
            if (flPlayerWrapper != null) {
                int screenWidth = getResources().getDisplayMetrics().widthPixels;
                int playerHeight = (int) (screenWidth * 9f / 16f);
                if (playerHeight <= 0) playerHeight = dpToPx(215);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, playerHeight);
                flPlayerWrapper.setLayoutParams(lp);
            }
            // Sembunyikan 5 tombol berjejal di header saat portrait (fungsi sudah ada di panel bawah)
            if (btnAspect != null) btnAspect.setVisibility(View.GONE);
            if (btnQuality != null) btnQuality.setVisibility(View.GONE);
            if (btnSpeed != null) btnSpeed.setVisibility(View.GONE);
            if (btnSubStyle != null) btnSubStyle.setVisibility(View.GONE);
            if (btnSubSelector != null) btnSubSelector.setVisibility(View.GONE);
            if (tvSubStatus != null) tvSubStatus.setVisibility(View.GONE);
            if (btnScreenLock != null) btnScreenLock.setVisibility(View.GONE);
            if (layoutTopBar != null) {
                layoutTopBar.setVisibility(View.GONE);
                layoutTopBar.setPadding(dpToPx(12), dpToPx(8), dpToPx(12), dpToPx(8));
            }
            showSystemUiForPortrait();
            updatePortraitEpisodeDisplay();
        }
        layoutTabletControls();
        applySubtitleStyle();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateLayoutForOrientation(newConfig.orientation);
        // Kontrol yang sudah tampil tidak memberi kabar lagi, jadi bilah atasnya dimunculkan di sini.
        if (!TvFocusHelper.isTv(this) && playerView != null && playerView.isControllerFullyVisible()) showTopBarBriefly();
    }

    private void exitLandscapeFullscreen() {
        if (!TvFocusHelper.isTv(this)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            handler.postDelayed(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER);
                }
            }, 500);
        }
    }

    private void handleBackAction() {
        performHapticTick();
        if (tabletStyle != null) { closeTabletStyle(); return; }
        if (TabletUi.is(this) && isEpisodeStripShown()) { hideEpisodeStrip(); return; }
        if (isScreenLocked) {
            showUnlockButtonBriefly();
            Toast.makeText(this, "Layar terkunci. Buka kunci layar terlebih dahulu.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!TvFocusHelper.isTv(this) && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            exitLandscapeFullscreen();
            return;
        }

        // Android TV Fallback Guard: Jika DetailActivity hilang dari task stack karena OS low-memory pruning,
        // luncurkan eksplisit kembali ke DetailActivity agar pengguna tetap kembali ke daftar episode (bukan home).
        if (TvFocusHelper.isTv(this) && isTaskRoot() && slug != null && !slug.isEmpty()) {
            try {
                // Rekonstruksi stack lengkap Beranda -> Detail agar back dari Detail kembali ke Beranda (bukan keluar aplikasi).
                Intent home = new Intent(this, MainActivity.class);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                Intent intent = new Intent(this, DetailActivity.class);
                intent.putExtra("slug", slug);
                intent.putExtra("title", title);
                intent.putExtra("poster", poster);
                intent.putExtra("type", type);
                intent.putExtra("mode", requestMode);
                startActivities(new Intent[]{home, intent});
            } catch (Throwable ignored) {}
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        handleBackAction();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            try {
                applySystemUiVisibility();
            } catch (Throwable ignored) {}
            // Sheet TV sudah hilang dan jendela player aktif lagi: pastikan fokus di tombol pembuka.
            View target = pendingFocusRestore;
            pendingFocusRestore = null;
            if (target != null && tvSheetsShowing == 0 && target.isAttachedToWindow() && !target.hasFocus()) {
                if (playerView != null && !playerView.isControllerFullyVisible()) playerView.showController();
                boolean ok = target.requestFocus();
                android.util.Log.d(FOCUS_LOG, "jendela aktif lagi, fokus ke " + focusName(target) + " ok=" + ok);
            }
        }
    }

    private void checkAiConfig() {
        new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/settings").openConnection();
                conn.setConnectTimeout(2500);
                BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
                r.close();
                applyAiConfig(new JSONObject(sb.toString()));
            } catch (Exception ignored) {}
        }).start();
    }

    /**
     * Ambil status AI dari respons /api/settings (GET atau POST, keduanya mengembalikan setelan lengkap).
     * Backend adalah satu-satunya sumber: player tidak lagi menebak dari isi kolom dialog.
     */
    private void applyAiConfig(JSONObject res) {
        JSONObject d = res.optJSONObject("data");
        if (d == null) d = res;
        String k = d.optString("translate_apikey", "");
        String m = d.optString("translate_model", "gemini-3.1-flash-lite");
        // translate_ai_ready juga menghitung Ollama lokal (tanpa key); fallback untuk backend lama.
        hasAiKey = d.has("translate_ai_ready") ? d.optBoolean("translate_ai_ready", false) : !k.isEmpty();
        if (!m.isEmpty()) configuredAiModel = m;
        runOnUiThread(() -> updateSubStatusText(!currentCues.isEmpty()));
    }

    /**
     * Buat (atau ambil) instance SimpleCache disk untuk segmen stream.
     * Disimpan static agar tidak dibuat ulang tiap activity — SimpleCache
     * hanya boleh ada SATU instance per direktori (SimpleCache mengunci folder).
     */
    private static SimpleCache getStreamCache(Context ctx) {
        synchronized (STREAM_CACHE_LOCK) {
            if (streamCache != null) {
                return streamCache;
            }
            try {
                File cacheDir = new File(ctx.getCacheDir(), "kitsunetv-stream");
                if (!cacheDir.exists() && !cacheDir.mkdirs()) {
                    return null;
                }
                long maxBytes = TvFocusHelper.isTv(ctx)
                        ? STREAM_CACHE_BYTES_TV
                        : STREAM_CACHE_BYTES_PHONE;
                LeastRecentlyUsedCacheEvictor evictor =
                        new LeastRecentlyUsedCacheEvictor(maxBytes);
                StandaloneDatabaseProvider dbProvider = new StandaloneDatabaseProvider(ctx);
                streamCache = new SimpleCache(cacheDir, evictor, dbProvider);
                return streamCache;
            } catch (Throwable t) {
                // Cache bersifat opsional — playback tetap jalan tanpanya.
                return null;
            }
        }
    }

    /**
     * Data source factory yang memakai cache disk bila tersedia, dengan
     * fallback ke HTTP langsung bila inisialisasi cache gagal.
     */
    private DataSource.Factory buildCachedDataSourceFactory(
            DefaultHttpDataSource.Factory httpFactory) {
        SimpleCache cache = getStreamCache(this);
        if (cache == null) {
            return httpFactory;
        }
        try {
            return new CacheDataSource.Factory()
                    .setCache(cache)
                    .setUpstreamDataSourceFactory(httpFactory)
                    // Flag IGNORE_CACHE_ON_ERROR: jika upstream gagal, pakai
                    // salinan cache lama alih-alih gagal total.
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .setCacheWriteDataSinkFactory(null);
        } catch (Throwable t) {
            return httpFactory;
        }
    }

    private void initExoPlayer() {
        // TV low-RAM (mis. Xiaomi MiTV-MOSR4: MT5867, 1.5GB, backend Python ikut
        // satu proses) memakai buffer lebih pendek + batas byte eksplisit.
        // Catatan semantik Media3: prioritizeTimeOverSizeThresholds=true berarti
        // batas WAKTU menang dan batas byte diabaikan sampai minBuffer tercapai;
        // false berarti batas byte (targetBufferBytes) menghentikan loading lebih dulu.
        final boolean isTvDevice = TvFocusHelper.isTv(this);
        DefaultLoadControl.Builder loadControlBuilder = new DefaultLoadControl.Builder();
        if (isTvDevice) {
            loadControlBuilder
                    .setBufferDurationsMs(
                            15_000, // minBufferMs
                            30_000, // maxBufferMs
                            2_000,  // bufferForPlaybackMs
                            4_000   // bufferForPlaybackAfterRebufferMs
                    )
                    .setTargetBufferBytes(24 * 1024 * 1024) // ~24MB ≈ 25-40s pada 1080p HLS 5-8 Mbps
                    .setPrioritizeTimeOverSizeThresholds(false);
        } else {
            loadControlBuilder
                    .setBufferDurationsMs(
                            25_000, // minBufferMs (25s - mencegah starvation di 1080p)
                            50_000, // maxBufferMs (50s)
                            2_000,  // bufferForPlaybackMs (2s cepat mulai)
                            4_000   // bufferForPlaybackAfterRebufferMs (4s)
                    )
                    .setPrioritizeTimeOverSizeThresholds(true);
        }
        DefaultLoadControl loadControl = loadControlBuilder.build();

        // Bandwidth meter dengan estimasi awal tinggi (25 Mbps) agar ExoPlayer langsung
        // memilih track video beresolusi optimal (1080p/720p) saat pertama kali memutar,
        // mencegah hardware decoder Android TV terlanjur mengunci buffer di 360p yang menyebabkan video ter-crop/zoom.
        DefaultBandwidthMeter bandwidthMeter = new DefaultBandwidthMeter.Builder(this)
                .setInitialBitrateEstimate(25_000_000)
                .build();

        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(this) {
            @Override
            protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput, boolean enableAudioTrackPlaybackParams) {
                if (TvFocusHelper.isTv(PlayerActivity.this) || !isSceneHapticEnabled) {
                    return super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams);
                }
                return new DefaultAudioSink.Builder(context)
                        .setAudioProcessors(new AudioProcessor[] {
                            new TeeAudioProcessor(new SceneHapticAudioSink())
                        })
                        .build();
            }

            @Override
            protected void buildVideoRenderers(
                    Context context,
                    int extensionRendererMode,
                    androidx.media3.exoplayer.mediacodec.MediaCodecSelector mediaCodecSelector,
                    boolean enableDecoderFallback,
                    Handler eventHandler,
                    androidx.media3.exoplayer.video.VideoRendererEventListener eventListener,
                    long allowedVideoJoiningTimeMs,
                    ArrayList<androidx.media3.exoplayer.Renderer> out) {
                // Renderer ekstensi (VP9/AV1) tidak dipakai (EXTENSION_RENDERER_MODE_OFF),
                // jadi cukup satu renderer video.
                out.add(new ResolutionSafeVideoRenderer(
                        context,
                        getCodecAdapterFactory(),
                        mediaCodecSelector,
                        allowedVideoJoiningTimeMs,
                        enableDecoderFallback,
                        eventHandler,
                        eventListener,
                        MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY));
            }
        };
        renderersFactory.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
                .setEnableDecoderFallback(true)
                .forceEnableMediaCodecAsynchronousQueueing();

        player = new ExoPlayer.Builder(this, renderersFactory)
                .setLoadControl(loadControl)
                .setBandwidthMeter(bandwidthMeter)
                .setSeekForwardIncrementMs(5000)
                .setSeekBackIncrementMs(5000)
                .build();

        player.addAnalyticsListener(new AnalyticsListener() {
            @Override
            public void onAudioSessionIdChanged(EventTime eventTime, int audioSessionId) {
                currentAudioSessionId = audioSessionId;
                setupHapticGenerator(audioSessionId);
            }
        });

        player.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT);

        forwardingPlayer = new ForwardingPlayer(player) {
            private boolean isNextAllowed() {
                boolean isTv = TvFocusHelper.isTv(PlayerActivity.this);
                boolean isPaused = (player != null && !player.isPlaying());
                boolean isCtrlVisible = (playerView != null && playerView.isControllerFullyVisible());
                return hasNextEpisode() && (!isTv || isPaused || isCtrlVisible);
            }

            private boolean isPrevAllowed() {
                boolean isTv = TvFocusHelper.isTv(PlayerActivity.this);
                boolean isPaused = (player != null && !player.isPlaying());
                boolean isCtrlVisible = (playerView != null && playerView.isControllerFullyVisible());
                return hasPrevEpisode() && (!isTv || isPaused || isCtrlVisible);
            }

            @Override
            public boolean isCommandAvailable(int command) {
                if (command == COMMAND_SEEK_TO_NEXT || command == COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) {
                    return isNextAllowed();
                }
                if (command == COMMAND_SEEK_TO_PREVIOUS || command == COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) {
                    return isPrevAllowed();
                }
                return super.isCommandAvailable(command);
            }

            @Override
            public Commands getAvailableCommands() {
                Commands.Builder builder = super.getAvailableCommands().buildUpon();
                if (isNextAllowed()) {
                    builder.add(COMMAND_SEEK_TO_NEXT);
                    builder.add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM);
                } else {
                    builder.remove(COMMAND_SEEK_TO_NEXT);
                    builder.remove(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM);
                }
                if (isPrevAllowed()) {
                    builder.add(COMMAND_SEEK_TO_PREVIOUS);
                    builder.add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM);
                } else {
                    builder.remove(COMMAND_SEEK_TO_PREVIOUS);
                    builder.remove(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM);
                }
                return builder.build();
            }

            @Override
            public boolean hasNextMediaItem() {
                return isNextAllowed();
            }

            @Override
            public boolean hasPreviousMediaItem() {
                return isPrevAllowed();
            }

            @Override
            public void seekToNext() {
                if (hasNextEpisode()) {
                    playNextEpisode();
                }
            }

            @Override
            public void seekToNextMediaItem() {
                if (hasNextEpisode()) {
                    playNextEpisode();
                }
            }

            @Override
            public void seekToPrevious() {
                if (hasPrevEpisode()) {
                    playPrevEpisode();
                }
            }

            @Override
            public void seekToPreviousMediaItem() {
                if (hasPrevEpisode()) {
                    playPrevEpisode();
                }
            }
        };
        playerView.setPlayer(forwardingPlayer);
        playerView.setShowNextButton(true);
        playerView.setShowPreviousButton(true);
        playerView.setShowSubtitleButton(true);
        playerView.setShowVrButton(!TvFocusHelper.isTv(this) && isPipSupported());

        // Hide default ExoPlayer subtitle view since we use seamless custom overlay
        SubtitleView subView = playerView.getSubtitleView();
        if (subView != null) {
            subView.setVisibility(View.GONE);
        }

        // Reparent tvSubtitles ke playerView.getOverlayFrameLayout() agar berada di panggung overlay resmi Media3 di atas SurfaceView
        FrameLayout overlayFrame = playerView.getOverlayFrameLayout();
        if (overlayFrame != null && tvSubtitles != null) {
            ViewGroup oldParent = (ViewGroup) tvSubtitles.getParent();
            if (oldParent != null && oldParent != overlayFrame) {
                oldParent.removeView(tvSubtitles);
                FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
                );
                int marginH = dpToPx(24);
                flp.leftMargin = marginH;
                flp.rightMargin = marginH;
                int marginB = dpToPx(22);
                flp.bottomMargin = marginB;
                overlayFrame.addView(tvSubtitles, flp);
            }
            tvSubtitles.setElevation(25f);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                tvSubtitles.setZ(25f);
            }
        }

        // Tahan pemutaran selama dialog Lanjutkan menonton (TV) terbuka, juga bila pemutar baru siap belakangan.
        player.addListener(resumeHoldListener);
        resumeHoldPlayer = player;
        holdForResumePrompt();
        player.addListener(new Player.Listener() {
            @Override
            public void onEvents(Player player, Player.Events events) {
                // Pastikan tombol exo_subtitle (CC) di kedua platform & exo_vr (PiP) di Mobile
                // tidak pernah dimatikan secara paksa oleh PlayerControlView.updateTrackLists() internal Media3
                if (playerView != null) {
                    playerView.post(PlayerActivity.this::enforceExoCustomButtons);
                }
            }

            @Override
            public void onTracksChanged(androidx.media3.common.Tracks tracks) {
                enforceExoCustomButtons();
                // Saat manifest/tracks HLS baru selesai di-resolve pertama kali oleh ExoPlayer,
                // kunci track selection HANYA SEKALI agar target (1080p dsb.) terikat ke TrackGroup yang valid.
                // Proteksi boolean atomik mencegah loop rekursif pemanggilan setTrackSelectionParameters
                // yang menyebabkan decoder video terus-menerus di-flush saat pemutaran sedang berjalan.
                if (!hasAppliedTrackSelectionForStream && !tracks.isEmpty() && activeQuality != null && player != null) {
                    hasAppliedTrackSelectionForStream = true;
                    applyHlsTrackSelection(activeQuality);
                }
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_BUFFERING) {
                    if (layoutBuffering != null) {
                        layoutBuffering.setVisibility(View.VISIBLE);
                        if (tvBufferingText != null) {
                            tvBufferingText.setText("MEMUAT STREAM...");
                            tvBufferingText.setVisibility(View.VISIBLE);
                        }
                    }
                } else if (playbackState == Player.STATE_READY) {
                    consecutiveRecoveryAttempts = 0;
                    hasAutoRetriedStream = false;
                    hasFallbackAttempted = false;
                    if (layoutBuffering != null) {
                        layoutBuffering.setVisibility(View.GONE);
                    }
                    if (pendingResumePosMs > 0 && player != null) {
                        player.seekTo(pendingResumePosMs);
                        pendingResumePosMs = -1;
                    }
                    loadedEp = ep;
                    if (hapticGenerator == null && player != null) {
                        int sessionId = player.getAudioSessionId();
                        if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0) {
                            currentAudioSessionId = sessionId;
                            setupHapticGenerator(sessionId);
                        }
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    if (layoutBuffering != null) {
                        layoutBuffering.setVisibility(View.GONE);
                    }
                    recordWatchProgress(true);
                    try {
                        SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
                        sp.edit().putLong("prog_" + slug + "_" + ep, 0).apply();
                    } catch (Throwable ignored) {}
                    hideUpNext();
                    if (hasNextEpisode() && !upNextCancelled) {
                        Toast.makeText(PlayerActivity.this, "Episode selesai. Memutar Episode " + getNextEpisodeNumber() + "...", Toast.LENGTH_SHORT).show();
                        playNextEpisode();
                    }
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                isVideoPlaying = isPlaying;
                if (isPlaying) hidePauseOverlay(); else schedulePauseOverlay();
                updatePlayerClock();
                if (isPlaying) {
                    handler.removeCallbacks(subtitleSyncRunnable);
                    handler.post(subtitleSyncRunnable);
                }
                if (playerView != null) {
                    playerView.setKeepScreenOn(isPlaying);
                }
                updateHapticGeneratorState();
                updateExoButtonStates();
                if (isPipSupported()) {
                    updatePipParams();
                }
            }

            @Override
            public void onPositionDiscontinuity(Player.PositionInfo oldPosition, Player.PositionInfo newPosition, int reason) {
                handler.post(subtitleSyncRunnable);
            }

            @Override
            public void onVideoSizeChanged(androidx.media3.common.VideoSize videoSize) {
                if (playerView != null) {
                    playerView.setResizeMode(currentResizeMode);
                    View sv = playerView.getVideoSurfaceView();
                    if (sv != null) {
                        sv.requestLayout();
                    }
                    playerView.requestLayout();
                }
                if (isPipSupported()) {
                    updatePipParams();
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                if (consecutiveRecoveryAttempts < MAX_RECOVERY_ATTEMPTS) {
                    consecutiveRecoveryAttempts++;
                    runOnUiThread(() -> {
                        Toast.makeText(PlayerActivity.this, "Stream terputus upstream, memulihkan tautan (" + consecutiveRecoveryAttempts + "/" + MAX_RECOVERY_ATTEMPTS + ")...", Toast.LENGTH_SHORT).show();
                        resolveAndPlayStream(currentResolveLoadId, true);
                    });
                    return;
                }
                if (layoutBuffering != null) {
                    layoutBuffering.setVisibility(View.GONE);
                }
                String msg = error.getMessage();
                Throwable cause = error.getCause();
                if (cause != null && cause.getMessage() != null) {
                    msg += " (" + cause.getMessage() + ")";
                }
                Toast.makeText(PlayerActivity.this, "Gagal memutar stream setelah pemulihan. Silakan ganti server atau resolusi.", Toast.LENGTH_LONG).show();
            }
        });

        playerView.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener) visibility -> {
            boolean isVisible = (visibility == View.VISIBLE);
            if (!isVisible) downFromTimeBar = false;
            boolean isLandscape = TvFocusHelper.isTv(this) || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
            if (isVisible && TabletUi.is(this)) hideEpisodeStrip();
            // Naikkan subtitle saat kontrol tampil supaya tidak menimpa seek bar & tombol bawah.
            if (tvSubtitles != null && !isEpisodeStripShown()) {
                float lift = isVisible ? -(isTabletLandscape() ? TabletPlayer.SUBTITLE_LIFT_DP : 96f) * getResources().getDisplayMetrics().density : 0f;
                tvSubtitles.animate().cancel();
                tvSubtitles.animate().translationY(lift).setDuration(150).start();
            }
            // Turunkan pil "Memuat subtitle" ke bawah header saat header tampil.
            if (layoutSubLoading != null) {
                float drop = (isVisible && isLandscape) ? 84f * getResources().getDisplayMetrics().density : 0f;
                layoutSubLoading.animate().cancel();
                layoutSubLoading.animate().translationY(drop).setDuration(150).start();
            }
            if (layoutTopBar != null) {
                // Di mode portrait mobile, layoutTopBar MUTLAK GONE agar tidak menutupi panggung video
                layoutTopBar.setVisibility(isLandscape ? visibility : View.GONE);
            }
            if (btnScreenLock != null && !TvFocusHelper.isTv(this)) {
                btnScreenLock.setVisibility(isVisible && !isScreenLocked && isLandscape ? View.VISIBLE : View.GONE);
            }
            if (isVisible) {
                hidePauseOverlay();
                updatePlayerClock();
                handler.removeCallbacks(hideTopBarRunnable);
                // Tablet: mulai mengikuti tombol bawah begitu animasi munculnya (250 ms) selesai.
                handler.postDelayed(hideTopBarRunnable, isTabletLandscape() ? 600 : 5000);
                bindExoControlButtons();
                updateExoButtonStates();
                if (btnExoSub != null) {
                    btnExoSub.setVisibility(View.VISIBLE);
                }
                if (btnExoSettings != null) {
                    btnExoSettings.setVisibility(View.VISIBLE);
                }
            } else {
                schedulePauseOverlay();
                if (!TvFocusHelper.isTv(this)) {
                    applySystemUiVisibility();
                }
            }
        });
    }

    private void setupGestureControls() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            // Satu ketukan sudah ditangani PlayerView (tampil/sembunyi kontrol), dan bilah atas mengikuti kontrol
            // lewat ControllerVisibilityListener. Mengubahnya lagi di sini membatalkan ketukan yang sama.

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                float screenWidth = playerView.getWidth();
                float x = e.getX();

                if (x < screenWidth * 0.35f) {
                    seekRelative(-5000);
                    showRipple(tvRippleLeft);
                } else if (x > screenWidth * 0.65f) {
                    seekRelative(5000);
                    showRipple(tvRippleRight);
                } else {
                    if (player.isPlaying()) {
                        player.pause();
                    } else {
                        player.play();
                    }
                }
                performHapticClick();
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (TvFocusHelper.isTv(PlayerActivity.this) || isScreenLocked || player == null) return;
                if (activeGestureZone != 0) return;

                float screenWidth = playerView.getWidth();
                if (screenWidth <= 0) return;
                float x = e.getX();

                if (x >= screenWidth * 0.5f) {
                    startHoldingSpeed();
                } else {
                    startHoldingRewind();
                }
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
                if (TvFocusHelper.isTv(PlayerActivity.this)) return false;
                if (isHoldingSpeed || isHoldingRewind) return true;
                if (e1 == null || e2 == null || playerView == null) return false;

                float viewHeight = playerView.getHeight();
                float viewWidth = playerView.getWidth();
                if (viewHeight <= 0 || viewWidth <= 0) return false;

                // Exclusion zones: cegah pemicuan volume/kecerahan saat pengguna menarik bilah notifikasi/jam di atas atau bilah navigasi di bawah
                float topExclusion = Math.max(dpToPx(56), viewHeight * 0.16f);
                float bottomExclusion = viewHeight - Math.max(dpToPx(44), viewHeight * 0.12f);
                if (e1.getY() < topExclusion || e1.getY() > bottomExclusion) {
                    return false;
                }

                // Disambiguasi awal dan penguncian zona (Edge zoning: kiri 35% kecerahan, kanan 35% volume, tengah 30% deadzone)
                if (activeGestureZone == 0) {
                    float totalDeltaY = Math.abs(e1.getY() - e2.getY());
                    float totalDeltaX = Math.abs(e1.getX() - e2.getX());
                    if (totalDeltaY < dpToPx(14) || totalDeltaY <= totalDeltaX * 1.25f) {
                        return false;
                    }
                    if (e1.getX() <= viewWidth * 0.35f) {
                        activeGestureZone = 1;
                    } else if (e1.getX() >= viewWidth * 0.65f) {
                        activeGestureZone = 2;
                    } else {
                        // Deadzone di tengah layar (35% s/d 65% lebar layar)
                        return false;
                    }
                }

                // Eksekusi penyesuaian nilai sesuai zona yang terkunci
                if (activeGestureZone == 1) {
                    adjustBrightness(distanceY / viewHeight);
                    return true;
                } else if (activeGestureZone == 2) {
                    adjustVolume(distanceY / viewHeight);
                    return true;
                }
                return false;
            }
        });

        if (!TvFocusHelper.isTv(this)) {
            scaleGestureDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector detector) {
                    if (isScreenLocked || TvFocusHelper.isTv(PlayerActivity.this) || playerView == null) return false;
                    if (getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE) return false;
                    float factor = detector.getScaleFactor();
                    if (factor > 1.08f && currentResizeMode != AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
                        currentResizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM;
                        applyResizeModeAndSave("Zoom (Penuh Sampai Notch)");
                        performHapticClick();
                        return true;
                    } else if (factor < 0.92f && currentResizeMode != AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                        currentResizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT;
                        applyResizeModeAndSave("Fit (Skala Asli 16:9)");
                        performHapticClick();
                        return true;
                    }
                    return false;
                }
            });
        }

        playerView.setOnTouchListener((v, event) -> {
            if (isScreenLocked) {
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    showUnlockButtonBriefly();
                }
                return true;
            }
            if (!TvFocusHelper.isTv(PlayerActivity.this) && scaleGestureDetector != null && event.getPointerCount() > 1) {
                scaleGestureDetector.onTouchEvent(event);
                activeGestureZone = 0;
                return true;
            }
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                activeGestureZone = 0;
                if (audioManager != null) {
                    int maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    int curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                    currentVolumeFraction = maxVol > 0 ? ((float) curVol / (float) maxVol) : 0f;
                }
                lastHapticBrightnessStep = (int) (currentBrightness * 100) / 5;
            } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                currentVolumeFraction = -1f;
                activeGestureZone = 0;
                if (isHoldingSpeed) {
                    stopHoldingSpeed();
                }
                if (isHoldingRewind) {
                    stopHoldingRewind();
                }
            }
            boolean handled = gestureDetector.onTouchEvent(event);
            return handled || activeGestureZone != 0 || isHoldingSpeed || isHoldingRewind;
        });
    }

    private final Runnable holdRewindRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isHoldingRewind || player == null) return;
            long curPos = player.getCurrentPosition();
            long newPos = Math.max(0, curPos - 2000);
            player.seekTo(newPos);
            holdRewindAccumMs += 2000;

            if (tvHoldSpeedText != null) {
                int sec = holdRewindAccumMs / 1000;
                tvHoldSpeedText.setText("Rewind (-" + sec + "s) <<");
            }
            handler.postDelayed(this, 180);
        }
    };

    private void startHoldingSpeed() {
        if (player == null || isHoldingSpeed || isHoldingRewind) return;
        isHoldingSpeed = true;
        holdOriginalSpeed = currentPlaybackSpeed;
        float boostSpeed = holdOriginalSpeed >= 2.0f ? 3.0f : 2.0f;
        player.setPlaybackParameters(new PlaybackParameters(boostSpeed));

        if (hudHoldSpeed != null) {
            if (tvHoldSpeedIcon != null) tvHoldSpeedIcon.setText("⚡");
            if (tvHoldSpeedText != null) tvHoldSpeedText.setText(String.format(java.util.Locale.US, "%.0fX Cepat >>", boostSpeed));
            hudHoldSpeed.setVisibility(View.VISIBLE);
        }
        performHapticClick();
    }

    private void stopHoldingSpeed() {
        if (!isHoldingSpeed) return;
        isHoldingSpeed = false;
        if (player != null) {
            player.setPlaybackParameters(new PlaybackParameters(holdOriginalSpeed > 0 ? holdOriginalSpeed : 1.0f));
        }
        if (hudHoldSpeed != null) {
            hudHoldSpeed.setVisibility(View.GONE);
        }
        performHapticClick();
    }

    private void startHoldingRewind() {
        if (player == null || isHoldingSpeed || isHoldingRewind) return;
        isHoldingRewind = true;
        holdRewindAccumMs = 0;

        if (hudHoldSpeed != null) {
            if (tvHoldSpeedIcon != null) tvHoldSpeedIcon.setText("⏪");
            if (tvHoldSpeedText != null) tvHoldSpeedText.setText("Rewind (0s) <<");
            hudHoldSpeed.setVisibility(View.VISIBLE);
        }
        performHapticClick();
        handler.post(holdRewindRunnable);
    }

    private void stopHoldingRewind() {
        if (!isHoldingRewind) return;
        isHoldingRewind = false;
        handler.removeCallbacks(holdRewindRunnable);
        if (hudHoldSpeed != null) {
            hudHoldSpeed.setVisibility(View.GONE);
        }
        performHapticClick();
    }

    private void lockScreen() {
        if (TvFocusHelper.isTv(this)) return;
        isScreenLocked = true;
        if (playerView != null) {
            playerView.hideController();
            playerView.setUseController(false);
        }
        if (layoutTopBar != null) {
            layoutTopBar.setVisibility(View.GONE);
        }
        if (btnSkipOpEd != null) {
            btnSkipOpEd.setVisibility(View.GONE);
        }
        if (btnScreenLock != null) {
            btnScreenLock.setVisibility(View.GONE);
        }
        performHapticHeavyClick();
        Toast.makeText(this, "Layar terkunci. Ketuk layar untuk membuka kunci.", Toast.LENGTH_SHORT).show();
        showUnlockButtonBriefly();
    }

    private void unlockScreen() {
        isScreenLocked = false;
        if (btnScreenUnlock != null) {
            handler.removeCallbacks(hideUnlockButtonRunnable);
            btnScreenUnlock.setVisibility(View.GONE);
        }
        if (playerView != null) {
            playerView.setUseController(true);
            playerView.showController();
        }
        showTopBarBriefly();
        if (btnScreenLock != null && !TvFocusHelper.isTv(this)) {
            btnScreenLock.setVisibility(View.VISIBLE);
        }
        performHapticClick();
        Toast.makeText(this, "Layar terbuka", Toast.LENGTH_SHORT).show();
    }

    private void showUnlockButtonBriefly() {
        if (btnScreenUnlock == null || !isScreenLocked || TvFocusHelper.isTv(this)) return;
        btnScreenUnlock.animate().cancel();
        btnScreenUnlock.setAlpha(1.0f);
        btnScreenUnlock.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideUnlockButtonRunnable);
        handler.postDelayed(hideUnlockButtonRunnable, 3000);
    }

    private final Runnable hideTopBarRunnable = this::hideTopBarWithControls;

    /** HP dan tablet: bilah atas pergi bersama tombol bawah, dan tetap ada selama kontrol bertahan (misalnya saat dijeda). */
    private void hideTopBarWithControls() {
        if (!TvFocusHelper.isTv(this) && playerView != null && playerView.isControllerFullyVisible()) {
            // Tablet: cek lagi sampai kontrol pergi. HP: listener kontrol yang menyembunyikannya.
            if (isTabletLandscape()) handler.postDelayed(hideTopBarRunnable, 300);
            return;
        }
        hideTopBar();
    }

    private final Runnable clockRunnable = this::updatePlayerClock;
    private final Runnable pauseOverlayRunnable = this::showPauseOverlay;

    /** Jam sekarang + perkiraan selesai episode (memperhitungkan kecepatan putar). */
    private void updatePlayerClock() {
        handler.removeCallbacks(clockRunnable);
        if (tvPlayerClock == null) return;
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("HH.mm", java.util.Locale.getDefault());
        long now = System.currentTimeMillis();
        tvPlayerClock.setText(fmt.format(new java.util.Date(now)));
        long remain = remainingPlaybackMs();
        if (tvPlayerEndsAt != null) {
            if (remain > 0) {
                tvPlayerEndsAt.setText("Selesai pukul " + fmt.format(new java.util.Date(now + remain)));
                tvPlayerEndsAt.setVisibility(View.VISIBLE);
            } else {
                tvPlayerEndsAt.setVisibility(View.GONE);
            }
        }
        if (layoutTopBar != null && layoutTopBar.getVisibility() == View.VISIBLE) {
            handler.postDelayed(clockRunnable, 10_000);
        }
    }

    /** Sisa waktu tonton nyata (ms) dibagi kecepatan putar; 0 bila durasi belum diketahui. */
    private long remainingPlaybackMs() {
        if (player == null) return 0;
        long dur = player.getDuration();
        if (dur == androidx.media3.common.C.TIME_UNSET || dur <= 0 || player.isCurrentMediaItemLive()) return 0;
        long left = Math.max(0, dur - player.getCurrentPosition());
        float speed = player.getPlaybackParameters().speed;
        return (long) (left / (speed > 0 ? speed : 1f));
    }

    /** Tampilkan layar jeda 4 detik setelah video dijeda dan kontrol tersembunyi. */
    private void schedulePauseOverlay() {
        handler.removeCallbacks(pauseOverlayRunnable);
        handler.postDelayed(pauseOverlayRunnable, 4000);
    }

    private void showPauseOverlay() {
        if (layoutPauseOverlay == null || player == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode()) return;
        if (player.getPlayWhenReady() || player.getPlaybackState() != Player.STATE_READY) return;
        if (isEpisodeStripShown()) return;
        if (playerView != null && playerView.isControllerFullyVisible()) return;
        if (tvPauseTitle != null) tvPauseTitle.setText(title != null ? title : "");
        if (tvPauseMeta != null) {
            String meta = "Episode " + ep;
            long remain = remainingPlaybackMs();
            if (remain > 0) meta += " \u00B7 sisa " + Math.max(1, Math.round(remain / 60000.0)) + " menit";
            tvPauseMeta.setText(meta);
        }
        if (tvPauseSynopsis != null) {
            boolean has = synopsis != null && !synopsis.trim().isEmpty();
            tvPauseSynopsis.setText(has ? synopsis.trim() : "");
            tvPauseSynopsis.setVisibility(has ? View.VISIBLE : View.GONE);
        }
        layoutPauseOverlay.animate().cancel();
        layoutPauseOverlay.setVisibility(View.VISIBLE);
        layoutPauseOverlay.animate().alpha(1f).setDuration(350).start();
    }

    private void hidePauseOverlay() {
        handler.removeCallbacks(pauseOverlayRunnable);
        if (layoutPauseOverlay == null || layoutPauseOverlay.getVisibility() != View.VISIBLE) return;
        layoutPauseOverlay.animate().cancel();
        layoutPauseOverlay.animate().alpha(0f).setDuration(150)
                .withEndAction(() -> layoutPauseOverlay.setVisibility(View.GONE)).start();
    }

    private void showTopBarBriefly() {
        boolean isLandscape = TvFocusHelper.isTv(this) || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (!isLandscape) {
            if (layoutTopBar != null) layoutTopBar.setVisibility(View.GONE);
            return;
        }
        if (layoutTopBar != null) {
            layoutTopBar.setVisibility(View.VISIBLE);
            hidePauseOverlay();
            updatePlayerClock();
            handler.removeCallbacks(hideTopBarRunnable);
            boolean follow = isTabletLandscape() && playerView != null && playerView.isControllerFullyVisible();
            handler.postDelayed(hideTopBarRunnable, follow ? 300 : 5000);
        }
        if (btnScreenLock != null && !TvFocusHelper.isTv(this) && !isScreenLocked) {
            btnScreenLock.setVisibility(View.VISIBLE);
        }
    }

    private void hideTopBar() {
        if (layoutTopBar != null) {
            // Fokus hanya dipindah bila sedang di bilah atas yang akan hilang. Dulu selalu ke playerView,
            // sehingga ~5 dtk setelah tombol terakhir (video dijeda) fokus lompat dari pil/rasio ke pil pertama.
            View cur = getCurrentFocus();
            boolean focusInTopBar = cur != null && isChildOf(cur, layoutTopBar);
            layoutTopBar.setVisibility(View.GONE);
            if (btnScreenLock != null) {
                btnScreenLock.setVisibility(View.GONE);
            }
            if (playerView != null && (focusInTopBar || getCurrentFocus() == null)) {
                playerView.requestFocus();
            }
            applySystemUiVisibility();
        }
    }

    private boolean isViewOrChildFocused(View parent) {
        if (parent == null || parent.getVisibility() != View.VISIBLE) return false;
        if (parent.isFocused()) return true;
        if (parent instanceof ViewGroup) {
            View current = getCurrentFocus();
            if (current != null) {
                View p = current;
                while (p != null) {
                    if (p == parent) return true;
                    if (p.getParent() instanceof View) {
                        p = (View) p.getParent();
                    } else {
                        break;
                    }
                }
            }
        }
        return false;
    }

    private boolean isChildOf(View child, View parent) {
        if (child == null || parent == null) return false;
        if (child == parent) return true;
        View p = child;
        while (p != null) {
            if (p == parent) return true;
            if (p.getParent() instanceof View) {
                p = (View) p.getParent();
            } else {
                break;
            }
        }
        return false;
    }

    /** Baris tombol tengah layar (prev / mundur / play / maju / next). */
    private boolean isCenterRowFocused() {
        View c = getCurrentFocus();
        if (c == null) return false;
        int id = c.getId();
        return c == btnExoPrev || c == btnExoRew || c == btnExoPlayPause || c == btnExoFfwd || c == btnExoNext
                || id == androidx.media3.ui.R.id.exo_rew || id == androidx.media3.ui.R.id.exo_rew_with_amount
                || id == androidx.media3.ui.R.id.exo_ffwd || id == androidx.media3.ui.R.id.exo_ffwd_with_amount;
    }

    /** Item pertama baris paling bawah (pil nilai, CC, pengaturan, layar penuh). */
    private View firstBottomRowItem() {
        for (View v : new View[]{pillQuality, pillSpeed, pillSub, btnExoSub, btnExoPip, btnExoSettings, btnExoFullscreen}) {
            if (v != null && v.getVisibility() == View.VISIBLE && v.isEnabled()) return v;
        }
        return null;
    }

    private boolean isBottomBarFocused() {
        View current = getCurrentFocus();
        if (current == null || current == playerView) return false;
        int curId = current.getId();
        if (current == btnExoPrev || current == btnExoRew || current == btnExoPlayPause
                || current == btnExoFfwd || current == btnExoNext || current == btnExoSub
                || current == btnExoPip || current == btnExoSettings || current == btnExoFullscreen
                || curId == androidx.media3.ui.R.id.exo_rew
                || curId == androidx.media3.ui.R.id.exo_rew_with_amount
                || curId == androidx.media3.ui.R.id.exo_ffwd
                || curId == androidx.media3.ui.R.id.exo_ffwd_with_amount) {
            return true;
        }
        return exoBottomBar != null && isChildOf(current, exoBottomBar);
    }

    private List<View> getActiveBottomBarButtons() {
        bindExoControlButtons();
        List<View> buttons = new ArrayList<>();
        View[] candidates = new View[]{
                btnExoPrev, btnExoRew, btnExoPlayPause, btnExoFfwd,
                btnExoNext, pillQuality, pillSpeed, pillSub, btnExoSub, btnExoPip, btnExoSettings, btnExoFullscreen
        };
        for (View v : candidates) {
            if (v != null && v.getVisibility() == View.VISIBLE && v.isEnabled()) {
                buttons.add(v);
            }
        }
        return buttons;
    }

    private boolean navigateBottomBarHorizontal(boolean moveRight, boolean isSkipVisible) {
        if (playerView != null) {
            playerView.showController();
        }
        showTopBarBriefly();
        updateExoButtonStates();
        List<View> buttons = getActiveBottomBarButtons();
        if (buttons.isEmpty()) return false;

        View currentFocused = getCurrentFocus();
        if (currentFocused == btnSkipOpEd && !moveRight) {
            View last = buttons.get(buttons.size() - 1);
            last.requestFocus();
            return true;
        }
        int idx = buttons.indexOf(currentFocused);
        if (idx >= 0) {
            int nextIdx = moveRight ? (idx + 1) : (idx - 1);
            if (nextIdx >= 0 && nextIdx < buttons.size()) {
                buttons.get(nextIdx).requestFocus();
                return true;
            }
            if (moveRight && isSkipVisible && btnSkipOpEd != null) {
                btnSkipOpEd.requestFocus();
                return true;
            }
            return true; // Tahan fokus di ujung bar tanpa lompat tak terduga
        }
        // Jika belum ada tombol di bottom bar yang terfokus, arahkan ke Play/Pause atau tombol terdekat
        if (btnExoPlayPause != null && buttons.contains(btnExoPlayPause)) {
            btnExoPlayPause.requestFocus();
            return true;
        }
        buttons.get(0).requestFocus();
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        // Tombol remote mengakhiri penjagaan fokus (dipakai tombol rasio).
        if (event.getAction() == KeyEvent.ACTION_DOWN) focusGuardView = null;
        if (handleEpisodeStripKey(event)) return true;
        // OK dan Menu membuka sheet pada ACTION_DOWN. Remote TV (terutama lewat HDMI-CEC) mengirim
        // DOWN berulang selama tombol ditahan sebentar, dan jendela sheet baru menerima tombol setelah
        // beberapa ms. Tanpa penyaring ini satu tekanan membuka dua sheet identik yang bertumpuk:
        // Back pertama menutup sheet atas dan menghapus pembuka, sheet kedua lalu jatuh ke gear.
        if (TvFocusHelper.isTv(this) && event.getAction() == KeyEvent.ACTION_DOWN
                && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SETTINGS
                    || keyCode == KeyEvent.KEYCODE_INFO)
                && (event.getRepeatCount() > 0 || tvSheetsShowing > 0)) {
            android.util.Log.d(FOCUS_LOG, "OK/Menu diabaikan: ulang=" + event.getRepeatCount() + " sheet=" + tvSheetsShowing);
            return true;
        }

        if (!isScreenLocked && handleUpNextKey(event)) return true;

        // Penanganan tombol BACK khusus untuk isolasi Android TV & proteksi kebocoran event
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (isScreenLocked) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    showUnlockButtonBriefly();
                    Toast.makeText(this, "Layar terkunci. Buka kunci layar terlebih dahulu.", Toast.LENGTH_SHORT).show();
                }
                return true;
            }

            boolean isSkipVisible = (btnSkipOpEd != null && btnSkipOpEd.getVisibility() == View.VISIBLE);
            boolean isSkipFocused = isSkipVisible && (btnSkipOpEd.isFocused() || getCurrentFocus() == btnSkipOpEd);
            if (isSkipFocused) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (playerView != null) playerView.requestFocus();
                    boolean inIntro = (introEndMs > introStartMs && player != null
                            && player.getCurrentPosition() >= introStartMs && player.getCurrentPosition() < introEndMs);
                    updateSkipButtonLabel(inIntro);
                }
                return true;
            }

            boolean isTopBarActive = (layoutTopBar != null && layoutTopBar.getVisibility() == View.VISIBLE);
            boolean isControllerActive = (playerView != null && playerView.isControllerFullyVisible()) || isBottomBarFocused();

            if (isTopBarActive || isControllerActive) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (isTopBarActive) {
                        hideTopBar();
                    }
                    if (playerView != null) {
                        playerView.hideController();
                        playerView.requestFocus();
                    }
                }
                return true;
            }

            if (TvFocusHelper.isTv(this)) {
                // Di Android TV, tangani tombol back secara tuntas agar tidak tembus/bocor ke Activity di bawahnya
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    handleBackAction();
                }
                return true;
            }
        }

        if (event.getAction() == KeyEvent.ACTION_DOWN) {

            if (isScreenLocked) {
                if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) {
                    return super.dispatchKeyEvent(event);
                }
                return true;
            }

            boolean isTopBarActive = (layoutTopBar != null && layoutTopBar.getVisibility() == View.VISIBLE);
            boolean hasFocusOnTopBar = isTopBarActive && isViewOrChildFocused(layoutTopBar);
            boolean isSkipVisible = (btnSkipOpEd != null && btnSkipOpEd.getVisibility() == View.VISIBLE);
            boolean isSkipFocused = isSkipVisible && (btnSkipOpEd.isFocused() || getCurrentFocus() == btnSkipOpEd);

            switch (keyCode) {
                case KeyEvent.KEYCODE_MENU:
                case KeyEvent.KEYCODE_SETTINGS:
                case KeyEvent.KEYCODE_INFO:
                    showPlayerUnifiedSettingsDialog();
                    return true;

                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                    if (isSkipFocused) {
                        doSkipOpEd();
                        return true;
                    }
                    if (hasFocusOnTopBar) {
                        View focused = getCurrentFocus();
                        if (focused != null && isChildOf(focused, layoutTopBar)) {
                            showTopBarBriefly();
                            focused.performClick();
                            return true;
                        }
                    }
                    View focused = getCurrentFocus();
                    View timeBarCenter = playerView != null ? playerView.findViewById(androidx.media3.ui.R.id.exo_progress) : null;
                    if (focused != null && timeBarCenter != null && (focused == timeBarCenter || focused.getId() == androidx.media3.ui.R.id.exo_progress)) {
                        break;
                    }
                    if (focused != null && focused != playerView) {
                        int fId = focused.getId();
                        if (focused == btnExoRew || (btnExoRew != null && fId == btnExoRew.getId())
                                || fId == androidx.media3.ui.R.id.exo_rew
                                || fId == androidx.media3.ui.R.id.exo_rew_with_amount) {
                            seekRelative(-5000);
                            showRipple(tvRippleLeft);
                            vibrate(15);
                            return true;
                        }
                        if (focused == btnExoFfwd || (btnExoFfwd != null && fId == btnExoFfwd.getId())
                                || fId == androidx.media3.ui.R.id.exo_ffwd
                                || fId == androidx.media3.ui.R.id.exo_ffwd_with_amount) {
                            seekRelative(5000);
                            showRipple(tvRippleRight);
                            vibrate(15);
                            return true;
                        }
                        if (focused == btnExoNext || (btnExoNext != null && fId == androidx.media3.ui.R.id.exo_next)) {
                            playNextEpisode();
                            return true;
                        }
                        if (focused == btnExoPrev || (btnExoPrev != null && fId == androidx.media3.ui.R.id.exo_prev)) {
                            playPrevEpisode();
                            return true;
                        }
                        if (focused == btnExoSub || (btnExoSub != null && fId == androidx.media3.ui.R.id.exo_subtitle)) {
                            showSubtitleSelectorDialog();
                            return true;
                        }
                        if (focused == btnExoSettings || (btnExoSettings != null && fId == androidx.media3.ui.R.id.exo_settings)) {
                            showPlayerUnifiedSettingsDialog();
                            return true;
                        }
                        if (focused == btnExoFullscreen || (btnExoFullscreen != null && fId == androidx.media3.ui.R.id.exo_fullscreen)) {
                            cycleAspectRatio();
                            return true;
                        }
                        if (playerView != null && isChildOf(focused, playerView) && focused.isClickable()) {
                            focused.performClick();
                            return true;
                        }
                    }
                    boolean isHudVisible = isTopBarActive || (playerView != null && playerView.isControllerFullyVisible());
                    if (!isHudVisible && isSkipVisible) {
                        doSkipOpEd();
                        return true;
                    }
                    if (player != null) {
                        if (player.isPlaying()) {
                            player.pause();
                            showTopBarBriefly();
                            if (playerView != null) {
                                playerView.showController();
                            }
                            updateExoButtonStates();
                            if (TvFocusHelper.isTv(this)) {
                                // Fokus ke Play/Pause (bukan Next) agar OK kedua = lanjut putar,
                                // bukan tanpa sengaja pindah episode.
                                if (btnSkipOpEd != null && btnSkipOpEd.getVisibility() == View.VISIBLE) {
                                    btnSkipOpEd.requestFocus();
                                } else if (btnExoPlayPause != null && btnExoPlayPause.getVisibility() == View.VISIBLE) {
                                    btnExoPlayPause.requestFocus();
                                }
                            }
                        } else {
                            player.play();
                            hideTopBar();
                        }
                        vibrate(20);
                        return true;
                    }
                    break;

                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    if (player != null) {
                        if (player.isPlaying()) {
                            player.pause();
                            showTopBarBriefly();
                            if (playerView != null) {
                                playerView.showController();
                            }
                            updateExoButtonStates();
                            if (TvFocusHelper.isTv(this)) {
                                // Fokus ke Play/Pause (bukan Next) agar OK kedua = lanjut putar,
                                // bukan tanpa sengaja pindah episode.
                                if (btnSkipOpEd != null && btnSkipOpEd.getVisibility() == View.VISIBLE) {
                                    btnSkipOpEd.requestFocus();
                                } else if (btnExoPlayPause != null && btnExoPlayPause.getVisibility() == View.VISIBLE) {
                                    btnExoPlayPause.requestFocus();
                                }
                            }
                        } else {
                            player.play();
                            hideTopBar();
                        }
                        vibrate(20);
                        return true;
                    }
                    break;

                case KeyEvent.KEYCODE_MEDIA_PLAY:
                    if (player != null && !player.isPlaying()) {
                        player.play();
                        hideTopBar();
                        return true;
                    }
                    break;

                case KeyEvent.KEYCODE_MEDIA_PAUSE:
                    if (player != null && player.isPlaying()) {
                        player.pause();
                        showTopBarBriefly();
                        if (playerView != null) {
                            playerView.showController();
                        }
                        updateExoButtonStates();
                        return true;
                    }
                    break;

                case KeyEvent.KEYCODE_MEDIA_NEXT:
                case KeyEvent.KEYCODE_PAGE_DOWN:
                case KeyEvent.KEYCODE_N:
                    if (hasNextEpisode()) {
                        playNextEpisode();
                        return true;
                    }
                    break;

                case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                case KeyEvent.KEYCODE_PAGE_UP:
                case KeyEvent.KEYCODE_P:
                    if (hasPrevEpisode()) {
                        playPrevEpisode();
                        return true;
                    }
                    break;

                case KeyEvent.KEYCODE_DPAD_LEFT:
                    View timeBarLeft = playerView != null ? playerView.findViewById(androidx.media3.ui.R.id.exo_progress) : null;
                    View currentFocusLeft = getCurrentFocus();
                    boolean isTimeBarFocusedLeft = (currentFocusLeft != null && timeBarLeft != null
                            && (currentFocusLeft == timeBarLeft || currentFocusLeft.getId() == androidx.media3.ui.R.id.exo_progress));

                    if (isTimeBarFocusedLeft) {
                        if (playerView != null) playerView.showController();
                        break;
                    }

                    if (isSkipFocused && playerView != null) {
                        if (TvFocusHelper.isTv(this)) {
                            return navigateBottomBarHorizontal(false, isSkipVisible);
                        }
                        playerView.requestFocus();
                    }
                    boolean isTvLeft = TvFocusHelper.isTv(this);
                    boolean isPlayingLeft = (player != null && player.isPlaying());
                    boolean isCtrlLeft = (playerView != null && playerView.isControllerFullyVisible()) || isBottomBarFocused();
                    if ((isTvLeft && !isPlayingLeft) || (isTvLeft && isCtrlLeft)) {
                        // Di Android TV saat video ter-pause atau control bar bawah aktif:
                        // D-Pad Kiri melangkah mulus antar seluruh tombol ExoPlayer bottom bar
                        if (hasFocusOnTopBar) {
                            showTopBarBriefly();
                            break;
                        }
                        if (navigateBottomBarHorizontal(false, isSkipVisible)) {
                            return true;
                        }
                        break;
                    }
                    if (hasFocusOnTopBar) {
                        showTopBarBriefly();
                        break; // Jangan seek, biarkan navigasi fokus antar tombol
                    }
                    if (isTvLeft) {
                        accumulateSeek(false, event.getRepeatCount());
                        return true;
                    }
                    seekRelative(-5000);
                    showRipple(tvRippleLeft);
                    vibrate(15);
                    return true;

                case KeyEvent.KEYCODE_MEDIA_REWIND:
                    seekRelative(-5000);
                    showRipple(tvRippleLeft);
                    vibrate(15);
                    return true;

                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    View timeBarRight = playerView != null ? playerView.findViewById(androidx.media3.ui.R.id.exo_progress) : null;
                    View currentFocusRight = getCurrentFocus();
                    boolean isTimeBarFocusedRight = (currentFocusRight != null && timeBarRight != null
                            && (currentFocusRight == timeBarRight || currentFocusRight.getId() == androidx.media3.ui.R.id.exo_progress));

                    if (isTimeBarFocusedRight) {
                        if (playerView != null) playerView.showController();
                        break;
                    }

                    if (isSkipFocused && playerView != null) {
                        playerView.requestFocus();
                    }
                    boolean isTvRight = TvFocusHelper.isTv(this);
                    boolean isPlayingRight = (player != null && player.isPlaying());
                    boolean isCtrlRight = (playerView != null && playerView.isControllerFullyVisible()) || isBottomBarFocused();
                    if ((isTvRight && !isPlayingRight) || (isTvRight && isCtrlRight)) {
                        // Di Android TV saat video ter-pause atau control bar bawah aktif:
                        // D-Pad Kanan melangkah mulus antar seluruh tombol ExoPlayer bottom bar (Prev -> Rew -> Play -> Ffwd -> Next -> Sub -> Settings -> Aspect)
                        if (hasFocusOnTopBar) {
                            showTopBarBriefly();
                            break;
                        }
                        if (navigateBottomBarHorizontal(true, isSkipVisible)) {
                            return true;
                        }
                        break;
                    }
                    if (hasFocusOnTopBar) {
                        showTopBarBriefly();
                        break; // Jangan seek, biarkan navigasi fokus antar tombol
                    }
                    if (isTvRight) {
                        accumulateSeek(true, event.getRepeatCount());
                        return true;
                    }
                    seekRelative(5000);
                    showRipple(tvRippleRight);
                    vibrate(15);
                    return true;

                case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                case KeyEvent.KEYCODE_BUTTON_R1:
                    if (isSkipVisible) {
                        doSkipOpEd();
                        return true;
                    }
                    seekRelative(5000);
                    showRipple(tvRippleRight);
                    vibrate(15);
                    return true;

                case KeyEvent.KEYCODE_DPAD_UP:
                    downFromTimeBar = false;
                    if (TvFocusHelper.isTv(this)) {
                        showTopBarBriefly();
                        if (playerView != null) {
                            playerView.showController();
                        }
                        updateExoButtonStates();
                        View curFocusUp = getCurrentFocus();
                        View timeBarUp = playerView != null ? playerView.findViewById(androidx.media3.ui.R.id.exo_progress) : null;

                        if (curFocusUp != null && timeBarUp != null && (curFocusUp == timeBarUp || curFocusUp.getId() == androidx.media3.ui.R.id.exo_progress)
                                && btnExoPlayPause != null && btnExoPlayPause.getVisibility() == View.VISIBLE) {
                            btnExoPlayPause.requestFocus();
                            return true;
                        }

                        if (isCenterRowFocused()) {
                            if (isSkipVisible && btnSkipOpEd != null) {
                                btnSkipOpEd.requestFocus();
                                return true;
                            }
                            if (btnPlayerBack != null && btnPlayerBack.getVisibility() == View.VISIBLE) {
                                btnPlayerBack.requestFocus();
                                return true;
                            }
                        }

                        if (curFocusUp != null && timeBarUp != null && (curFocusUp == timeBarUp || curFocusUp.getId() == androidx.media3.ui.R.id.exo_progress)) {
                            if (isSkipVisible && btnSkipOpEd != null) {
                                btnSkipOpEd.requestFocus();
                                return true;
                            }
                            if (btnPlayerBack != null && btnPlayerBack.getVisibility() == View.VISIBLE) {
                                btnPlayerBack.requestFocus();
                                return true;
                            }
                        }

                        if (isBottomBarFocused()) {
                            if (timeBarUp != null && timeBarUp.getVisibility() == View.VISIBLE) {
                                timeBarUp.requestFocus();
                                return true;
                            }
                            if (isSkipVisible && btnSkipOpEd != null) {
                                btnSkipOpEd.requestFocus();
                                return true;
                            }
                            if (btnPlayerBack != null && btnPlayerBack.getVisibility() == View.VISIBLE) {
                                btnPlayerBack.requestFocus();
                                return true;
                            }
                        }
                        if (btnSubSelector != null && btnSubSelector.isShown()) {
                            btnSubSelector.requestFocus();
                            return true;
                        } else if (btnExoSub != null && btnExoSub.getVisibility() == View.VISIBLE) {
                            btnExoSub.requestFocus();
                            return true;
                        } else if (btnExoSettings != null && btnExoSettings.getVisibility() == View.VISIBLE) {
                            btnExoSettings.requestFocus();
                            return true;
                        } else if (btnPlayerBack != null) {
                            btnPlayerBack.requestFocus();
                            return true;
                        }
                    }
                    if (isSkipFocused) {
                        showTopBarBriefly();
                        if (btnSubSelector != null && btnSubSelector.isShown()) {
                            btnSubSelector.requestFocus();
                        } else if (btnPlayerBack != null && btnPlayerBack.getVisibility() == View.VISIBLE) {
                            btnPlayerBack.requestFocus();
                        } else if (playerView != null) {
                            playerView.requestFocus();
                        }
                        return true;
                    }
                    showTopBarBriefly();
                    if (btnSubSelector != null && btnSubSelector.isShown()) {
                        btnSubSelector.requestFocus();
                        return true;
                    }
                    if (playerView != null) {
                        playerView.showController();
                    }
                    break;

                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (TvFocusHelper.isTv(this)) {
                        // Kontrol tersembunyi (sedang menonton): Bawah memunculkan strip daftar episode.
                        View cfDown = getCurrentFocus();
                        boolean hudHidden = !isTopBarActive
                                && (playerView == null || !playerView.isControllerFullyVisible())
                                && (cfDown == null || cfDown == playerView || !cfDown.isShown());
                        if (hudHidden) {
                            if (event.getRepeatCount() == 0) showEpisodeStrip();
                            return true;
                        }
                        showTopBarBriefly();
                        if (playerView != null) {
                            playerView.showController();
                        }
                        updateExoButtonStates();
                        View curFocusDown = getCurrentFocus();
                        View timeBarDown = playerView != null ? playerView.findViewById(androidx.media3.ui.R.id.exo_progress) : null;

                        // Urutan vertikal di layar: bilah atas -> tombol tengah (putar/jeda) -> seek bar -> baris bawah.
                        boolean timeBarShown = timeBarDown != null && timeBarDown.getVisibility() == View.VISIBLE;
                        if (curFocusDown != null && (isSkipFocused || hasFocusOnTopBar || curFocusDown == btnPlayerBack)) {
                            if (btnExoPlayPause != null && btnExoPlayPause.getVisibility() == View.VISIBLE) {
                                btnExoPlayPause.requestFocus();
                                return true;
                            }
                            if (timeBarShown) {
                                timeBarDown.requestFocus();
                                return true;
                            }
                        }

                        if (isCenterRowFocused()) {
                            // Datang dari atas: turun ke bar waktu. Datang dari bar waktu: lanjut ke
                            // baris pil, supaya fokus tidak bolak-balik antara putar/jeda dan bar waktu.
                            if (timeBarShown && !downFromTimeBar) {
                                timeBarDown.requestFocus();
                                return true;
                            }
                            downFromTimeBar = false;
                            View bottom = firstBottomRowItem();
                            if (bottom != null) bottom.requestFocus();
                            return true;
                        }

                        if (curFocusDown != null && timeBarDown != null && (curFocusDown == timeBarDown || curFocusDown.getId() == androidx.media3.ui.R.id.exo_progress)) {
                            // Bawah dari bar waktu mendarat di tombol putar/jeda (sesuai nextFocusDown
                            // di setupBottomBarFocusChain), bukan di pil kualitas di ujung baris bawah.
                            // Tombolnya ada di atas bar waktu; downFromTimeBar menjaga urutan berikutnya.
                            if (btnExoPlayPause != null && btnExoPlayPause.getVisibility() == View.VISIBLE && btnExoPlayPause.isEnabled()) {
                                downFromTimeBar = true;
                                btnExoPlayPause.requestFocus();
                                return true;
                            }
                            View bottom = firstBottomRowItem();
                            if (bottom != null) {
                                bottom.requestFocus();
                                return true;
                            }
                            return true;
                        }

                        // Sudah di baris tombol paling bawah: fokus tetap di tempat (jangan ditarik
                        // balik ke Play/Pause); Bawah sekali lagi memunculkan strip daftar episode.
                        if (isBottomBarFocused()) {
                            if (event.getRepeatCount() == 0) showEpisodeStrip();
                            return true;
                        }

                        if (isSkipVisible && !isSkipFocused && !isBottomBarFocused()) {
                            btnSkipOpEd.requestFocus();
                            boolean inIntro = (introEndMs > introStartMs && player != null
                                    && player.getCurrentPosition() >= introStartMs && player.getCurrentPosition() < introEndMs);
                            updateSkipButtonLabel(inIntro);
                            return true;
                        }
                        if (btnExoPlayPause != null && btnExoPlayPause.getVisibility() == View.VISIBLE) {
                            btnExoPlayPause.requestFocus();
                            return true;
                        }
                        if (btnExoSub != null && btnExoSub.getVisibility() == View.VISIBLE) {
                            btnExoSub.requestFocus();
                            return true;
                        }
                        if (btnExoNext != null && btnExoNext.isEnabled() && btnExoNext.getVisibility() == View.VISIBLE) {
                            btnExoNext.requestFocus();
                            return true;
                        }
                        View playBtn = playerView != null ? playerView.findViewById(androidx.media3.ui.R.id.exo_play_pause) : null;
                        if (playBtn == null && playerView != null) playBtn = playerView.findViewById(androidx.media3.ui.R.id.exo_play);
                        if (playBtn != null && playBtn.getVisibility() == View.VISIBLE) {
                            playBtn.requestFocus();
                            return true;
                        }
                        return true;
                    }
                    if (isSkipFocused) {
                        if (playerView != null) playerView.requestFocus();
                        if (playerView != null) {
                            if (playerView.isControllerFullyVisible()) {
                                playerView.hideController();
                            } else {
                                playerView.showController();
                            }
                        }
                        return true;
                    }
                    if (isTopBarActive) {
                        hideTopBar();
                        return true;
                    }
                    if (playerView != null) {
                        if (playerView.isControllerFullyVisible()) {
                            playerView.hideController();
                        } else {
                            playerView.showController();
                        }
                        return true;
                    }
                    break;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void seekRelative(long deltaMs) {
        if (player != null) {
            long newPos = Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + deltaMs));
            player.seekTo(newPos);
            handler.post(subtitleSyncRunnable);
        }
    }

    // --- Seek bertumpuk untuk remote TV (gaya YouTube/Netflix) ---
    // Tiap tekanan hanya menggeser target; seekTo dipanggil SEKALI setelah tombol
    // dilepas ~450ms. Sebelumnya tiap tekanan/auto-repeat = seekTo baru = buffer
    // dibuang & HLS segmen diunduh ulang berkali-kali (terasa "nyangkut").
    private long pendingSeekTargetMs = -1;
    private final Runnable commitPendingSeekRunnable = () -> {
        if (player != null && pendingSeekTargetMs >= 0) {
            player.seekTo(pendingSeekTargetMs);
            handler.post(subtitleSyncRunnable);
        }
        pendingSeekTargetMs = -1;
    };

    private void accumulateSeek(boolean forward, int repeatCount) {
        if (player == null) return;
        long duration = player.getDuration();
        if (duration <= 0 || duration == androidx.media3.common.C.TIME_UNSET) {
            seekRelative(forward ? 10_000 : -10_000);
            return;
        }
        long step = repeatCount >= 6 ? 30_000 : 10_000; // tahan tombol = lebih cepat
        long base = pendingSeekTargetMs >= 0 ? pendingSeekTargetMs : player.getCurrentPosition();
        pendingSeekTargetMs = Math.max(0, Math.min(duration - 1_000, base + (forward ? step : -step)));
        showSeekOsd(pendingSeekTargetMs, duration, forward);
        handler.removeCallbacks(commitPendingSeekRunnable);
        handler.postDelayed(commitPendingSeekRunnable, 450);
    }

    private void showSeekOsd(long targetMs, long durationMs, boolean forward) {
        if (hudOsd == null || tvOsdIcon == null || tvOsdVal == null || pbOsdBar == null) return;
        tvOsdIcon.setText(forward ? ">>" : "<<");
        pbOsdBar.setProgress((int) (targetMs * 100 / Math.max(1, durationMs)));
        tvOsdVal.setText(formatSeekTime(targetMs) + " / " + formatSeekTime(durationMs));
        if (hudOsd.getVisibility() != View.VISIBLE) {
            hudOsd.setAlpha(1f);
            hudOsd.setVisibility(View.VISIBLE);
        } else {
            hudOsd.animate().cancel();
            hudOsd.setAlpha(1f);
        }
        handler.removeCallbacks(hideOsdRunnable);
        handler.postDelayed(hideOsdRunnable, 1200);
    }

    private static String formatSeekTime(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec)
                     : String.format(java.util.Locale.US, "%02d:%02d", m, sec);
    }

    private void adjustVolume(float percent) {
        if (audioManager == null) return;
        int maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        if (maxVol <= 0) return;

        if (currentVolumeFraction < 0) {
            int curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            currentVolumeFraction = (float) curVol / (float) maxVol;
        }

        // Akumulator float kontinu (sama seperti brightness) agar gerakan lambat tidak terpotong menjadi 0
        currentVolumeFraction = Math.max(0.0f, Math.min(1.0f, currentVolumeFraction + (percent * 0.85f)));
        int targetVol = Math.round(currentVolumeFraction * maxVol);
        int curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (targetVol != curVol) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0);
            performHapticTick();
        }

        int pct = Math.round(currentVolumeFraction * 100);
        showOsd(targetVol == 0 ? "MUTE" : "VOL", pct);
    }

    private void adjustBrightness(float percent) {
        currentBrightness = Math.max(0.05f, Math.min(1.0f, currentBrightness + (percent * 0.85f)));
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = currentBrightness;
        getWindow().setAttributes(lp);

        int pct = (int) (currentBrightness * 100);
        int step = pct / 5;
        if (step != lastHapticBrightnessStep) {
            lastHapticBrightnessStep = step;
            performHapticTick();
        }
        showOsd("BRT", pct);
    }

    private void showOsd(String icon, int pct) {
        tvOsdIcon.setText(icon);
        pbOsdBar.setProgress(pct);
        tvOsdVal.setText(pct + "%");
        if (hudOsd.getVisibility() != View.VISIBLE) {
            hudOsd.setAlpha(0f);
            hudOsd.setVisibility(View.VISIBLE);
            hudOsd.animate().alpha(1f).setDuration(120).start();
        } else {
            hudOsd.animate().cancel();
            hudOsd.setAlpha(1f);
        }
        handler.removeCallbacks(hideOsdRunnable);
        handler.postDelayed(hideOsdRunnable, 1200);
    }

    private final Runnable hideOsdRunnable = () -> {
        if (hudOsd != null && hudOsd.getVisibility() == View.VISIBLE) {
            hudOsd.animate().alpha(0f).setDuration(180).withEndAction(() -> hudOsd.setVisibility(View.GONE)).start();
        }
    };

    private void showRipple(TextView tv) {
        if (tv == null) return;
        tv.animate().cancel();
        tv.setAlpha(0f);
        tv.setVisibility(View.VISIBLE);
        tv.animate().alpha(1f).setDuration(100).withEndAction(() -> {
            tv.animate().alpha(0f).setDuration(220).setStartDelay(80).withEndAction(() -> tv.setVisibility(View.GONE)).start();
        }).start();
    }

    private Vibrator cachedVibrator = null;

    private Vibrator getVibratorService() {
        if (cachedVibrator != null) return cachedVibrator;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                android.os.VibratorManager vm = (android.os.VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                if (vm != null) {
                    Vibrator defVib = vm.getDefaultVibrator();
                    if (defVib != null && defVib.hasVibrator()) {
                        cachedVibrator = defVib;
                        return cachedVibrator;
                    }
                }
            }
            cachedVibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            return cachedVibrator;
        } catch (Throwable t) {
            try {
                cachedVibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                return cachedVibrator;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    private void vibrateDirect(long ms, int amplitude) {
        if (!isHapticEnabled || TvFocusHelper.isTv(this)) return;
        try {
            Vibrator v = getVibratorService();
            if (v == null || !v.hasVibrator()) {
                v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                if (v == null || !v.hasVibrator()) return;
            }

            boolean hasAmp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && v.hasAmplitudeControl();
            long effectiveMs = ms;
            // Adaptasi durasi untuk motor ERM (Samsung Galaxy A-series, Redmi, Poco, dll.)
            // Motor ERM koin memiliki inersia fisik ~35-50ms sebelum massa eksentrik mulai berputar.
            // Tanpa amplitudo kontrol (hasAmp == false), pulsa dinaikkan agar getaran terasa jelas di tangan.
            if (!hasAmp) {
                if (ms <= 20) {
                    effectiveMs = 45; // Tick terasa di ERM
                } else if (ms <= 30) {
                    effectiveMs = 65; // Click terasa di ERM
                } else if (ms <= 50) {
                    effectiveMs = 90; // Heavy click terasa di ERM
                } else {
                    effectiveMs = Math.max(ms, 80); // Scene hit / ledakan di ERM
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int amp = VibrationEffect.DEFAULT_AMPLITUDE;
                if (amplitude > 0 && amplitude <= 255 && hasAmp) {
                    amp = amplitude;
                }
                VibrationEffect effect = VibrationEffect.createOneShot(effectiveMs, amp);
                try {
                    // Gunakan USAGE_MEDIA agar lolos dari penyaringan sistem Samsung One UI
                    // untuk feedback sentuh dan terikat dengan kanal playback media video aktif.
                    android.media.AudioAttributes attrs = new android.media.AudioAttributes.Builder()
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .build();
                    v.vibrate(effect, attrs);
                } catch (Throwable fallbackAttr) {
                    v.vibrate(effect);
                }
            } else {
                v.vibrate(effectiveMs);
            }
        } catch (Throwable ignored) {}
    }

    private void performHapticTick() {
        if (!isHapticEnabled || TvFocusHelper.isTv(this)) return;
        try {
            if (playerView != null) {
                playerView.performHapticFeedback(
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                        ? HapticFeedbackConstants.SEGMENT_TICK
                        : (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                            ? HapticFeedbackConstants.CLOCK_TICK
                            : HapticFeedbackConstants.KEYBOARD_TAP),
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING | HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                );
            }
        } catch (Throwable ignored) {}
        vibrateDirect(15, 70);
    }

    private void performHapticClick() {
        if (!isHapticEnabled || TvFocusHelper.isTv(this)) return;
        try {
            if (playerView != null) {
                playerView.performHapticFeedback(
                    HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING | HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                );
            }
        } catch (Throwable ignored) {}
        vibrateDirect(25, 140);
    }

    private void performHapticHeavyClick() {
        if (!isHapticEnabled || TvFocusHelper.isTv(this)) return;
        try {
            if (playerView != null) {
                playerView.performHapticFeedback(
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                        ? HapticFeedbackConstants.DRAG_START
                        : HapticFeedbackConstants.LONG_PRESS,
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING | HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                );
            }
        } catch (Throwable ignored) {}
        vibrateDirect(45, 230);
    }

    private void vibrate(long ms) {
        if (!isHapticEnabled || TvFocusHelper.isTv(this)) return;
        vibrateDirect(ms > 0 ? ms : 25, -1);
    }

    private void setupHapticGenerator(int audioSessionId) {
        if (TvFocusHelper.isTv(this)) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return;

        releaseHapticGenerator();

        try {
            hapticGenerator = HapticGeneratorHelper.create(audioSessionId);
            updateHapticGeneratorState();
        } catch (Throwable t) {
            hapticGenerator = null;
        }
    }

    private void updateHapticGeneratorState() {
        if (TvFocusHelper.isTv(this)) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        if (hapticGenerator instanceof HapticGenerator) {
            // Isolasi getaran adegan: HapticGenerator bawaan Android dinonaktifkan (false)
            // agar tidak bergetar secara buta mengikuti bass background music (BGM/OST).
            // Seluruh haptic scene dikendalikan secara presisi oleh SceneHapticAudioSink.
            HapticGeneratorHelper.setEnabled((HapticGenerator) hapticGenerator, false);
        }
    }

    private void releaseHapticGenerator() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        if (hapticGenerator instanceof HapticGenerator) {
            HapticGeneratorHelper.release((HapticGenerator) hapticGenerator);
            hapticGenerator = null;
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private static class HapticGeneratorHelper {
        static HapticGenerator create(int audioSessionId) {
            try {
                if (HapticGenerator.isAvailable()) {
                    return HapticGenerator.create(audioSessionId);
                }
            } catch (Throwable ignored) {}
            return null;
        }

        static void setEnabled(HapticGenerator generator, boolean enabled) {
            if (generator != null) {
                try {
                    generator.setEnabled(enabled);
                } catch (Throwable ignored) {}
            }
        }

        static void release(HapticGenerator generator) {
            if (generator != null) {
                try {
                    generator.setEnabled(false);
                    generator.release();
                } catch (Throwable ignored) {}
            }
        }
    }

    private class SceneHapticAudioSink implements TeeAudioProcessor.AudioBufferSink {
        private long lastHapticTriggerWallMs = -1000;
        private long lastExplosionTriggerMs = -1000;
        private float runningRms = 1500f;
        private int prevRms = 1500;
        private float lpFilterState = 0f;
        private int currentSampleRateHz = 48000;
        private int currentChannelCount = 2;

        @Override
        public void flush(int sampleRateHz, int channelCount, int encoding) {
            runningRms = 1500f;
            prevRms = 1500;
            lpFilterState = 0f;
            currentSampleRateHz = sampleRateHz > 0 ? sampleRateHz : 48000;
            currentChannelCount = channelCount > 0 ? channelCount : 2;
        }

        @Override
        public void handleBuffer(ByteBuffer buffer) {
            if (!isSceneHapticEnabled || !isGeneralHapticEnabled || !isVideoPlaying || isInOpEd || TvFocusHelper.isTv(PlayerActivity.this)) return;

            ByteBuffer duplicate = buffer.asReadOnlyBuffer();
            duplicate.order(ByteOrder.LITTLE_ENDIAN);
            ShortBuffer shortBuffer = duplicate.asShortBuffer();
            int remaining = shortBuffer.remaining();
            if (remaining <= 0) return;

            int channels = Math.max(1, currentChannelCount);
            int totalFrames = remaining / channels;
            if (totalFrames <= 0) return;

            // Koefisien Bipolar 200Hz Low-Pass Filter: alpha = (2 * pi * fc) / fs
            float alpha = (float) ((2.0 * Math.PI * 200.0) / currentSampleRateHz);
            alpha = Math.max(0.005f, Math.min(0.2f, alpha));

            int peak = 0;
            long sumSquares = 0;
            double sumSquaresLp = 0;
            float lp = lpFilterState;

            for (int f = 0; f < totalFrames; f++) {
                int baseIdx = f * channels;
                short left = shortBuffer.get(baseIdx);
                short right = (channels > 1) ? shortBuffer.get(baseIdx + 1) : left;

                // Stereo channel fusion: baca kedua channel L dan R tanpa blind spot
                int sampleMax = Math.max(Math.abs(left), Math.abs(right));
                if (sampleMax > peak) peak = sampleMax;
                sumSquares += (long) sampleMax * sampleMax;

                // Low-pass filter pada kanal dominan akustik
                int rawDominant = (Math.abs(left) >= Math.abs(right)) ? left : right;
                lp += alpha * ((float) rawDominant - lp);
                sumSquaresLp += (double) lp * lp;
            }
            lpFilterState = lp;

            int rms = (int) Math.sqrt((double) sumSquares / totalFrames);
            int subRms = (int) Math.sqrt(sumSquaresLp / totalFrames);
            float crestFactor = (float) peak / Math.max(1f, (float) rms);
            float subRatio = (float) subRms / Math.max(1f, (float) rms);

            long nowMs = SystemClock.uptimeMillis();

            int deltaRms = rms - prevRms;
            prevRms = rms;

            float effectiveBaseline = Math.max(1200f, runningRms);
            float surgeRatio = (float) rms / effectiveBaseline;

            // 1. Anti-Scream Rejection:
            // Karakter anime berteriak (vokal murni) memiliki energi tinggi di mid-high frequencies,
            // subRatio rendah (< 0.35), dan Crest Factor rendah (< 3.0).
            boolean isVocalScream = (subRatio < 0.35f && crestFactor < 3.0f);
            if (isVocalScream) {
                runningRms = 0.88f * runningRms + 0.12f * rms;
                return;
            }

            // 2. Klasifikasi Adegan Akustik:
            // A. Gunfire / Rapid Kinetic Strike (tembakan pistol/senapan, benturan katana):
            // Transien tajam, Crest Factor tinggi (>= 3.2), lonjakan mendadak (deltaRms >= 800)
            boolean isGunshot = (crestFactor >= 3.2f && peak >= 16500 && deltaRms >= 800);

            // B. Physical Strike / Heavy Attack Onset (pukulan tinju, tendangan):
            boolean isAttackOnset = (deltaRms >= 1400 && peak >= 16500) ||
                                    (surgeRatio >= 1.55f && peak >= 17000 && rms >= 2600 && deltaRms >= 600);

            // C. Heavy Explosion / Super-Move / Colossal Blast:
            // Dentuman dahsyat (bom, sihir kehancuran). Wajib attack onset (deltaRms >= 1200)
            // agar tidak terpicu pada ekor gema / sub-bass rumble yang sedang meluruh.
            boolean isColossal = (peak >= 22000 && (rms - runningRms) >= 1200 && deltaRms >= 1200) ||
                                 (peak >= 24000 && subRms >= 7000 && subRatio >= 0.50f && deltaRms >= 1200);

            // Anti-reverb lockout: abaikan gema/asap pasca-ledakan dalam 400ms
            if (isColossal && (nowMs - lastExplosionTriggerMs < 400)) {
                runningRms = 0.88f * runningRms + 0.12f * rms;
                return;
            }

            // Dual-cadence cooldown:
            // Tembakan: cooldown pendek 85ms (mendukung burst-fire / semi-auto)
            // Benturan fisik / Ledakan: cooldown 200ms
            long minCooldownMs = isGunshot ? 85 : 200;
            if (nowMs - lastHapticTriggerWallMs < minCooldownMs) {
                runningRms = 0.88f * runningRms + 0.12f * rms;
                return;
            }

            boolean isSceneImpact = isGunshot || isAttackOnset || isColossal;
            if (!isSceneImpact) {
                runningRms = 0.88f * runningRms + 0.12f * rms;
                return;
            }

            // Catat waktu pemicuan
            lastHapticTriggerWallMs = nowMs;
            if (isColossal) {
                lastExplosionTriggerMs = nowMs;
            }
            runningRms = Math.max(runningRms, (float) rms * 0.75f);

            int intensity = Math.min(255, 140 + ((peak - 16500) * 115 / 16267));

            // Profil durasi haptik multi-tier:
            // - Tembakan: pulsa tajam 15ms
            // - Benturan fisik: 30ms
            // - Ledakan dahsyat: 45ms
            long vibeDurationMs;
            if (isColossal) {
                vibeDurationMs = 45;
                intensity = Math.max(intensity, 230);
            } else if (isGunshot) {
                vibeDurationMs = 15;
            } else {
                vibeDurationMs = 30;
            }

            // Zero-delay direct trigger: eksekusi seketika tanpa antrean postDelayed
            vibrateDirect(vibeDurationMs, intensity);
        }
    }

    private void resolveAndPlayStream() {
        resolveAndPlayStream(currentResolveLoadId, false);
    }

    private void resolveAndPlayStream(final int resolveId) {
        resolveAndPlayStream(resolveId, false);
    }

    private void resolveAndPlayStream(final int resolveId, final boolean forceRefresh) {
        if (!forceRefresh && isAnipmPreferred()) {
            runOnUiThread(() -> openAnipm(ANIPM_PREFERRED));
            return;
        }
        runOnUiThread(() -> {
            if (layoutBuffering != null) {
                layoutBuffering.setVisibility(View.VISIBLE);
                if (tvBufferingText != null) {
                    tvBufferingText.setText(forceRefresh ? "MEMULIHKAN STREAM..." : "MENYIAPKAN STREAM...");
                    tvBufferingText.setVisibility(View.VISIBLE);
                }
            }
        });

        new Thread(() -> {
            try {
                if (resolveId != currentResolveLoadId) return;

                SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
                activeQuality = sp.getString("pref_quality", "best");

                String effectiveMode = (requestMode != null && !requestMode.isEmpty()) ? requestMode : "sub";
                String u = "http://127.0.0.1:8767/api/episode?slug=" + URLEncoder.encode(slug != null ? slug : "", "UTF-8")
                        + "&ep=" + ep + "&mode=" + URLEncoder.encode(effectiveMode, "UTF-8") + "&q=" + URLEncoder.encode(activeQuality != null ? activeQuality : "best", "UTF-8")
                        + (title != null && !title.isEmpty() ? "&title=" + URLEncoder.encode(title, "UTF-8") : "")
                        + (forceRefresh ? "&refresh=1&force=true" : "");
                HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(45000);
                int code = conn.getResponseCode();
                InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
                if (is == null) {
                    throw new IOException("HTTP " + code + " tanpa respons");
                }
                BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                reader.close();
                conn.disconnect();

                if (resolveId != currentResolveLoadId) return;

                JSONObject res = new JSONObject(sb.toString());
                if (res.optBoolean("success")) {
                    JSONObject data = res.getJSONObject("data");
                    activeStreamMode = data.optString("mode", "sub");
                    activeSource = data.optString("source", "");
                    String streamUrl = "";
                    String masterUrl = data.optString("master", "");
                    if (!masterUrl.isEmpty()) {
                        streamUrl = masterUrl;
                    } else if (data.has("picked")) {
                        streamUrl = data.getJSONObject("picked").optString("url");
                    } else if (data.has("variants")) {
                        JSONArray vars = data.getJSONArray("variants");
                        if (vars.length() > 0) {
                            streamUrl = vars.getJSONObject(0).optString("url");
                        }
                    }
                    String referer = data.optString("referer", "");

                    // Simpan stream variants untuk selector resolusi
                    JSONArray varsArr = data.optJSONArray("variants");
                    streamVariants.clear();
                    if (varsArr != null) {
                        for (int i = 0; i < varsArr.length(); i++) {
                            streamVariants.add(varsArr.getJSONObject(i));
                        }
                    }
                    String pickedQ = "HD";
                    if (data.has("picked")) {
                        pickedQ = data.getJSONObject("picked").optString("q", "HD");
                    } else if (!streamVariants.isEmpty()) {
                        pickedQ = streamVariants.get(0).optString("q", "HD");
                    }
                    activeQuality = pickedQ;

                    isHlsMode = isHlsStream(masterUrl) || isHlsStream(streamUrl)
                            || (!streamVariants.isEmpty() && isHlsStream(streamVariants.get(0).optString("url", "")));
                    if (!forceRefresh) {
                        consecutiveRecoveryAttempts = 0;
                        hasFallbackAttempted = false;
                        hasAutoRetriedStream = false;
                    }

                    // Simpan subtitle tracks yang tersedia
                    JSONArray subArr = data.optJSONArray("subtitles");
                    String singleSub = data.optString("sub", "");
                    boolean hasValidSubs = (subArr != null && subArr.length() > 0)
                            || (!singleSub.isEmpty() && (singleSub.startsWith("http://") || singleSub.startsWith("https://") || singleSub.startsWith("/")));

                    // Jika mode adalah "sub" namun subtitle kosong dan belum di-refresh,
                    // lakukan sekali retry otomatis ke resolver dengan refresh=1 sebelum memasang MediaItem / SubtitleConfiguration
                    if ("sub".equalsIgnoreCase(effectiveMode) && !hasValidSubs && !forceRefresh) {
                        runOnUiThread(() -> {
                            if (resolveId == currentResolveLoadId) {
                                resolveAndPlayStream(resolveId, true);
                            }
                        });
                        return;
                    }

                    // Sumber pilihan gagal dan backend memakai sumber lain: beri tahu, agar tidak terlihat "tidak pindah".
                    if (data.optBoolean("is_failover", false)) {
                        final String fromLabel = sourceLabel(data.optString("failover_from", ""));
                        final String toLabel = sourceLabel(data.optString("source", ""));
                        runOnUiThread(() -> Toast.makeText(PlayerActivity.this,
                                fromLabel + " gagal dimuat, memutar dari " + toLabel, Toast.LENGTH_LONG).show());
                    }

                    subtitleTracks.clear();
                    String foundEnSub = "";
                    String foundExactEnSub = "";
                    String foundAnyEnSub = "";
                    String foundIdSub = "";
                    String foundDefSub = "";
                    String foundNonArSub = "";

                    String[] nonEnKeywords = new String[]{
                        "arabic", "arab", "indonesia", "bahasa", "spanish", "espanol",
                        "portuguese", "french", "francais", "german", "deutsch", "italian",
                        "korean", "chinese", "russian", "thai", "vietnamese", "turkish",
                        "hindi", "czech", "danish", "dutch", "finnish", "greek",
                        "hungarian", "norwegian", "polish", "romanian", "slovak", "swedish",
                        "malay", "tagalog", "filipino", "japanese"
                    };

                    if (subArr != null) {
                        for (int i = 0; i < subArr.length(); i++) {
                            JSONObject s = subArr.getJSONObject(i);
                            subtitleTracks.add(s);
                            String lang = s.optString("lang", "").toLowerCase().trim();
                            String lbl = s.optString("label", "").toLowerCase().trim();
                            String url = s.optString("url", "");
                            boolean isDef = s.optBoolean("default", false);

                            boolean isArabic = lang.equals("ar") || lang.equals("ara") || lbl.contains("arabic") || lbl.contains("arab");
                            boolean isIndo = lang.equals("id") || lang.equals("ind") || lbl.contains("indonesia") || lbl.contains("bahasa");

                            boolean hasNonEnKeyword = false;
                            for (String kw : nonEnKeywords) {
                                if (lbl.contains(kw)) {
                                    hasNonEnKeyword = true;
                                    break;
                                }
                            }

                            boolean isEnglish = !hasNonEnKeyword && (lang.equals("en") || lang.equals("eng") || lbl.contains("english") || lbl.startsWith("eng"));
                            boolean isExactEnglish = isEnglish && (lbl.equals("english") || lbl.equals("english [full]") || lbl.equals("eng"));

                            if (isExactEnglish && !url.isEmpty() && foundExactEnSub.isEmpty()) {
                                foundExactEnSub = url;
                            } else if (isEnglish && !url.isEmpty() && foundAnyEnSub.isEmpty()) {
                                foundAnyEnSub = url;
                            }
                            if (foundIdSub.isEmpty() && isIndo && !url.isEmpty()) {
                                foundIdSub = url;
                            }
                            if (foundDefSub.isEmpty() && isDef && !isArabic && !url.isEmpty()) {
                                foundDefSub = url;
                            }
                            if (foundNonArSub.isEmpty() && !isArabic && !url.isEmpty()) {
                                foundNonArSub = url;
                            }
                        }
                    }

                    if (!foundExactEnSub.isEmpty()) {
                        foundEnSub = foundExactEnSub;
                    } else if (!foundAnyEnSub.isEmpty()) {
                        foundEnSub = foundAnyEnSub;
                    }

                    // Backend juga menyediakan resolved default sub di data.optString("sub")
                    String backendSub = data.optString("sub", "");
                    String backendSubLang = data.optString("sub_lang", "").toLowerCase();
                    boolean backendIsArabic = backendSubLang.contains("arab") || backendSubLang.equals("ar");

                    if (foundEnSub.isEmpty()) {
                        if (!backendSub.isEmpty() && !backendIsArabic) {
                            foundEnSub = backendSub;
                        } else if (!foundDefSub.isEmpty()) {
                            foundEnSub = foundDefSub;
                        } else if (!foundNonArSub.isEmpty()) {
                            foundEnSub = foundNonArSub;
                        } else if (!subtitleTracks.isEmpty()) {
                            foundEnSub = subtitleTracks.get(0).optString("url", "");
                        }
                    }

                    // Pakai track Inggris yang terakhir dipilih pengguna (diingat per label) sebagai bahan
                    // AI Fansub / Smart Fansub, kalau episode ini punya track dengan label yang sama.
                    String prefEnLabel = getSharedPreferences("kitsunetv_player_prefs", MODE_PRIVATE)
                            .getString("pref_en_sub_label", "");
                    if (!prefEnLabel.isEmpty()) {
                        for (JSONObject t : subtitleTracks) {
                            if (isEnglishTrack(t) && prefEnLabel.equals(t.optString("label", "").toLowerCase().trim())
                                    && !t.optString("url", "").isEmpty()) {
                                foundEnSub = t.optString("url", "");
                                break;
                            }
                        }
                    }
                    triedEnSourceUrls.clear();
                    enSourceSubUrl = foundEnSub;
                    idNativeSubUrl = foundIdSub;

                    // Pilihan "ID Asli / Bawaan" disimpan per pengguna, bukan per episode. Kalau episode ini
                    // tidak punya track Indonesia bawaan, track Inggris yang diputar harus berlabel EN, bukan
                    // "ID · Asli / Resmi". Hanya untuk episode ini: preferensi tidak diubah, jadi episode yang
                    // punya track Indonesia kembali memakai track bawaan. Smart Fansub dipilih manual.
                    android.content.SharedPreferences subPrefs = getSharedPreferences("kitsunetv_player_prefs", MODE_PRIVATE);
                    boolean prefersNativeId = "id".equals(subPrefs.getString("pref_sub_lang", "id"))
                            && "raw".equals(subPrefs.getString("pref_sub_engine", "os_merge"));
                    boolean nativeIdMissing = false;
                    if (prefersNativeId) {
                        activeEngine = "raw";
                        if (idNativeSubUrl.isEmpty() && !enSourceSubUrl.isEmpty()) {
                            nativeIdMissing = true;
                            activeSubLang = "en";
                        } else if (!idNativeSubUrl.isEmpty()) {
                            activeSubLang = "id";
                        }
                    }
                    if (nativeIdMissing) {
                        runOnUiThread(() -> {
                            if (resolveId != currentResolveLoadId) return;
                            Toast.makeText(PlayerActivity.this,
                                    "Episode ini tidak punya subtitle Indonesia bawaan, menampilkan subtitle Inggris",
                                    Toast.LENGTH_LONG).show();
                        });
                    }

                    // Tentukan activeSubUrl berdasarkan preferensi engine saat ini
                    if ("id".equals(activeSubLang) && "raw".equals(activeEngine) && !idNativeSubUrl.isEmpty()) {
                        activeSubUrl = idNativeSubUrl;
                    } else if ("en".equals(activeSubLang) && "raw".equals(activeEngine)) {
                        activeSubUrl = enSourceSubUrl;
                    } else {
                        // Terjemahan (AIGTX, AI, GTX) menggunakan enSourceSubUrl sebagai sumber terjemahan
                        activeSubUrl = !enSourceSubUrl.isEmpty() ? enSourceSubUrl : (foundNonArSub.isEmpty() ? foundEnSub : foundNonArSub);
                    }

                    rawStreamUrl = streamUrl;
                    streamReferer = referer;
                    masterStreamUrl = (!masterUrl.isEmpty() && isHlsStream(masterUrl)) ? masterUrl : "";

                    JSONObject introObj = data.optJSONObject("intro");
                    if (introObj != null) {
                        long s = (long) (introObj.optDouble("start", 0) * 1000);
                        long e = (long) (introObj.optDouble("end", 0) * 1000);
                        if (e > s && e > 0 && (e - s) >= 5000) {
                            introStartMs = s;
                            introEndMs = e;
                        } else {
                            introStartMs = 0;
                            introEndMs = 0;
                        }
                    } else {
                        introStartMs = 0;
                        introEndMs = 0;
                    }

                    JSONObject outroObj = data.optJSONObject("outro");
                    if (outroObj != null) {
                        long s = (long) (outroObj.optDouble("start", 0) * 1000);
                        long e = (long) (outroObj.optDouble("end", 0) * 1000);
                        if (e > s && e > 0 && (e - s) >= 5000) {
                            outroStartMs = s;
                            outroEndMs = e;
                        } else {
                            outroStartMs = 0;
                            outroEndMs = 0;
                        }
                    } else {
                        outroStartMs = 0;
                        outroEndMs = 0;
                    }
                    currentSkipTargetMs = 0;

                    if (introEndMs == 0 || outroEndMs == 0) {
                        String malIdStr = data.optString("mal_id", "");
                        fetchSkipTimesAsync(slug, ep, title, malIdStr);
                    }

                    if (!rawStreamUrl.isEmpty()) {
                        runOnUiThread(() -> {
                            if (resolveId != currentResolveLoadId) return;
                            if (btnQuality != null && activeQuality != null) {
                                btnQuality.setText(activeQuality.toUpperCase());
                            }
                            if (btnPortraitQuality != null && activeQuality != null) {
                                btnPortraitQuality.setText(activeQuality.toUpperCase());
                            }
                            applyCurrentStream();
                            preResolveNeighbors();
                        });
                    } else {
                        runOnUiThread(() -> {
                            if (resolveId != currentResolveLoadId) return;
                            openAnipmFallback();
                        });
                    }
                } else {
                    runOnUiThread(() -> {
                        if (resolveId != currentResolveLoadId) return;
                        openAnipmFallback();
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (resolveId != currentResolveLoadId) return;
                    String msg = e.getMessage() != null ? e.getMessage() : "";
                    boolean isTimeout = e instanceof java.net.SocketTimeoutException
                            || msg.toLowerCase().contains("time")
                            || msg.toLowerCase().contains("504")
                            || msg.toLowerCase().contains("502");
                    if (isTimeout && consecutiveRecoveryAttempts < MAX_RECOVERY_ATTEMPTS) {
                        consecutiveRecoveryAttempts++;
                        hasAutoRetriedStream = true;
                        if (layoutBuffering != null) {
                            layoutBuffering.setVisibility(View.VISIBLE);
                            if (tvBufferingText != null) {
                                tvBufferingText.setText("MENGHUBUNGKAN ULANG (" + consecutiveRecoveryAttempts + "/" + MAX_RECOVERY_ATTEMPTS + ")...");
                                tvBufferingText.setVisibility(View.VISIBLE);
                            }
                        }
                        Toast.makeText(PlayerActivity.this, "Koneksi stream terputus, mencoba server cadangan...", Toast.LENGTH_SHORT).show();
                        resolveAndPlayStream(resolveId, true);
                        return;
                    }
                    openAnipmFallback();
                });
            }
        }).start();
    }

    // Semua sumber gagal: putar embed ani.pm (AnipmActivity) sebagai cadangan terakhir.
    // Player ini ditutup agar Kembali dari ani.pm langsung ke halaman detail.
    private void openAnipmFallback() {
        openAnipm(ANIPM_FALLBACK);
    }

    private static final int ANIPM_FALLBACK = 0, ANIPM_MANUAL = 1, ANIPM_PREFERRED = 2;

    private static String sourceLabel(String src) {
        if ("otakudesu".equals(src)) return "Otakudesu";
        if ("anichan".equals(src)) return "AniChan";
        return "HiAnime";
    }

    // Sumber di Menu = ani.pm (pilihan lokal), kecuali player ini dibuka ulang karena judulnya tidak ada di ani.pm.
    private boolean isAnipmPreferred() {
        return !getIntent().getBooleanExtra("skip_anipm", false)
                && getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE).getBoolean("pref_source_anipm", false);
    }

    // ANIPM_MANUAL = dipilih dari Pengaturan Pemutar: lanjut dari posisi yang sedang diputar.
    // ANIPM_PREFERRED = Sumber di Menu disetel ke ani.pm: episode langsung dibuka di ani.pm, dan
    // bila judulnya tidak ada di sana, AnipmActivity membuka player ini lagi dengan skip_anipm.
    private void openAnipm(int how) {
        boolean manual = how == ANIPM_MANUAL;
        if (anipmLaunched || isFinishing()) return;
        if (manual) recordWatchProgress(true);
        anipmLaunched = true;
        if (layoutBuffering != null) layoutBuffering.setVisibility(View.GONE);
        long savedMs = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE)
                .getLong("prog_" + slug + "_" + ep, 0);
        if (manual && player != null && player.getCurrentPosition() > 0) savedMs = player.getCurrentPosition();
        if (player != null) player.pause();
        Toast.makeText(this, how == ANIPM_FALLBACK ? "Semua sumber gagal · memutar cadangan ani.pm"
                : "Memutar lewat ani.pm", Toast.LENGTH_LONG).show();
        android.content.Intent it = new android.content.Intent(this, AnipmActivity.class);
        it.putExtra("slug", slug);
        it.putExtra("title", title);
        it.putExtra("ep", ep);
        it.putExtra("mode", (requestMode != null && !requestMode.isEmpty()) ? requestMode : "sub");
        if (savedMs > 0) it.putExtra("t", (int) (savedMs / 1000));
        if (how == ANIPM_PREFERRED && getIntent().getExtras() != null) {
            Bundle back = new Bundle(getIntent().getExtras());
            back.putInt("ep", ep);
            it.putExtra("player_extras", back);
        }
        startActivity(it);
        finish();
    }

    /** Alamat video bisa baru datang setelah pemutar ditinggal; suaranya tidak boleh mulai di latar. */
    private void playWhenForeground() {
        playOnResume = !inForeground;
        if (inForeground) player.play();
    }

    private void applyCurrentStream() {
        if (rawStreamUrl.isEmpty()) return;

        // Video dimuat ulang di tengah episode (misalnya tautan terputus): lanjut dari posisi tadi, bukan dari awal.
        if (loadedEp == ep && player != null && pendingResumePosMs <= 0 && unansweredResumeMs == 0) {
            long at = player.getCurrentPosition();
            if (at > 0) pendingResumePosMs = at;
        }
        loadedEp = -1;

        if (layoutBuffering != null) {
            layoutBuffering.setVisibility(View.VISIBLE);
            if (tvBufferingText != null) {
                tvBufferingText.setText("MEMUAT STREAM...");
                tvBufferingText.setVisibility(View.VISIBLE);
            }
        }

        try {
            boolean isHls = isHlsMode || isHlsStream(rawStreamUrl) || isHlsStream(streamReferer);

            String proxiedVideo = "http://127.0.0.1:8767/api/player/video?url=" + Uri.encode(rawStreamUrl)
                    + "&referer=" + Uri.encode(streamReferer);

            Map<String, String> headers = new HashMap<>();
            if (!streamReferer.isEmpty()) {
                headers.put("Referer", streamReferer);
            }

            DefaultHttpDataSource.Factory httpDataSourceFactory = new DefaultHttpDataSource.Factory()
                    .setDefaultRequestProperties(headers)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(15000)
                    .setReadTimeoutMs(30000)
                    .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/124.0.0.0");

            // Wrap dengan CacheDataSource supaya segmen .ts/.m4s disimpan ke
            // disk dan tidak diunduh ulang saat seek/pindah episode. Cache
            // bersifat opsional: jika inisialisasi gagal, fallback ke HTTP
            // langsung.
            DataSource.Factory cachedFactory = buildCachedDataSourceFactory(httpDataSourceFactory);

            String epTitle = (title != null && !title.isEmpty()) ? (title + " - Ep " + ep) : ("Episode " + ep);
            androidx.media3.common.MediaMetadata mediaMetadata = new androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(epTitle)
                    .setDisplayTitle(epTitle)
                    .setArtist(title != null ? title : "")
                    .build();

            MediaItem.Builder mib = new MediaItem.Builder()
                    .setUri(Uri.parse(proxiedVideo))
                    .setMediaMetadata(mediaMetadata);
            hasAppliedTrackSelectionForStream = false;

            if (isHls) {
                mib.setMimeType(MimeTypes.APPLICATION_M3U8);
                HlsMediaSource videoSource = new HlsMediaSource.Factory(cachedFactory)
                        .setAllowChunklessPreparation(true)
                        .createMediaSource(mib.build());
                player.setMediaSource(videoSource);
            } else {
                androidx.media3.exoplayer.source.ProgressiveMediaSource videoSource =
                        new androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(cachedFactory)
                                .createMediaSource(mib.build());
                player.setMediaSource(videoSource);
            }

            if (isHls) {
                applyHlsTrackSelection(activeQuality);
            }

            player.prepare();
            playWhenForeground();
            try {
                player.setPlaybackParameters(new PlaybackParameters(currentPlaybackSpeed));
            } catch (Throwable ignored) {}

            applySubtitleSelection();
        } catch (Throwable t) {
            if (layoutBuffering != null) layoutBuffering.setVisibility(View.GONE);
            Toast.makeText(this, "Gagal memutar video: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void applySubtitleSelection() {
        applySubtitleSelection(false);
    }

    private void applySubtitleSelection(boolean forceRefresh) {
        updateSubStatusText(false);
        updateExoButtonStates();

        if (!subEnabled || activeSubUrl == null || activeSubUrl.isEmpty()) {
            currentCues = new ArrayList<>();
            setSubLoading(false);
            runOnUiThread(() -> {
                if (tvSubtitles != null) {
                    tvSubtitles.setText("");
                    tvSubtitles.setVisibility(View.GONE);
                }
            });
            return;
        }

        try {
            // Ganti track/engine: buang cue lama dulu. Sebelumnya cue AI Fansub tetap tampil
            // setelah pindah ke track lain (dan menetap kalau muatan baru gagal), sehingga
            // terlihat terjemahan yang tidak cocok dengan dialog.
            String selKey = activeEngine + "|" + activeSubLang + "|" + activeSubUrl;
            if (forceRefresh || !selKey.equals(lastSubSelectionKey)) {
                currentCues = new ArrayList<>();
                subSelectionGen++;
                runOnUiThread(() -> {
                    if (tvSubtitles != null) {
                        tvSubtitles.setText("");
                        tvSubtitles.setVisibility(View.GONE);
                    }
                });
            }
            lastSubSelectionKey = selKey;
            String subModeParam = activeEngine.equals("raw") ? "" : activeEngine;
            String srcParam = activeEngine.equals("raw") ? activeSubLang : "en";

            String effectiveRef = streamReferer != null ? streamReferer : "";
            if (effectiveRef.isEmpty() && activeSubUrl != null) {
                String subLower = activeSubUrl.toLowerCase();
                if (subLower.contains("broforgotsave") || subLower.contains("stellarfrontier") || subLower.contains("megaplay") || subLower.contains("megacloud")) {
                    effectiveRef = "https://megaplay.buzz/";
                }
            }
            String encodedSubUrl = URLEncoder.encode(activeSubUrl, "UTF-8");
            String encodedRef = URLEncoder.encode(effectiveRef, "UTF-8");

            // Jika memilih terjemahan (AIGTX / AI / GTX) dan cues belum dimuat:
            // Unduh dulu subtitle sumber (English/Native) secara instan (0.5s) agar penonton tidak mengalami black screen / tanpa sub.
            if (!subModeParam.isEmpty() && currentCues.isEmpty() && enSourceSubUrl != null && !enSourceSubUrl.isEmpty() && !forceRefresh) {
                String rawSubUrl = "http://127.0.0.1:8767/api/player/sub?url=" + URLEncoder.encode(enSourceSubUrl, "UTF-8")
                        + "&referer=" + encodedRef
                        + "&src=" + URLEncoder.encode(srcParam, "UTF-8")
                        + "&lang=" + URLEncoder.encode(srcParam, "UTF-8");
                loadSubtitlesAsync(rawSubUrl, true);
            }

            // Bangun URL utama untuk terjemahan atau subtitle yang dipilih
            String proxiedSub;
            if (activeSubUrl != null && activeSubUrl.contains("/api/player/sub_custom")) {
                if (subModeParam.isEmpty()) {
                    proxiedSub = activeSubUrl;
                } else {
                    proxiedSub = activeSubUrl + "&lang=" + URLEncoder.encode(activeSubLang, "UTF-8")
                            + "&mode=" + URLEncoder.encode(subModeParam, "UTF-8")
                            + (forceRefresh ? "&refresh=true" : "");
                }
            } else {
                boolean isOsMode = "os_merge".equals(subModeParam) || "os_dual".equals(subModeParam);
                // Mode OpenSubtitles butuh konteks judul & episode agar backend menemukan rilis yang cocok
                String osCtx = isOsMode
                        ? "&title=" + URLEncoder.encode(title != null ? title : "", "UTF-8")
                          + "&slug=" + URLEncoder.encode(slug != null ? slug : "", "UTF-8")
                          + "&ep=" + ep
                        : "";
                proxiedSub = "http://127.0.0.1:8767/api/player/sub?url=" + encodedSubUrl
                        + "&referer=" + encodedRef
                        + "&src=" + URLEncoder.encode(srcParam, "UTF-8")
                        + "&lang=" + URLEncoder.encode(activeSubLang, "UTF-8")
                        + (subModeParam.isEmpty() ? "" : "&mode=" + URLEncoder.encode(subModeParam, "UTF-8"))
                        + osCtx
                        + (forceRefresh ? "&refresh=true" : "");
            }

            setSubLoading(!subModeParam.isEmpty());
            loadSubtitlesAsync(proxiedSub, false);
        } catch (Exception e) {
            setSubLoading(false);
            updateSubStatusText(false);
            if (tvSubStatus != null) {
                tvSubStatus.setText("Sub: Gagal (" + e.getMessage() + ")");
            }
        }
    }

    private void loadSubtitlesAsync(String subUrl, boolean isImmediateFallback) {
        final int loadId = isImmediateFallback ? currentSubLoadId : ++currentSubLoadId;
        final int gen = subSelectionGen;
        // Track Inggris yang jadi bahan muatan ini (untuk pindah ke track lain kalau kosong).
        final String baseUrl = isImmediateFallback ? enSourceSubUrl : activeSubUrl;
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(subUrl).openConnection();
                conn.setConnectTimeout(15000);
                // Terjemahan AI satu episode penuh bisa lebih dari 80 detik (model lambat / kena
                // batas laju). Dulu koneksi diputus di 80 detik sehingga AI Fansub "tidak keluar"
                // padahal backend tetap selesai menerjemahkan. Tunggu sampai 5 menit.
                conn.setReadTimeout(isImmediateFallback ? 12000 : 300000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/124.0.0.0");
                conn.setInstanceFollowRedirects(true);

                int respCode = conn.getResponseCode();
                if (respCode >= 400) {
                    throw new Exception("HTTP " + respCode);
                }

                String trTier = conn.getHeaderField("X-Translate-Tier");
                String trErr = conn.getHeaderField("X-Translate-Error");

                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
                reader.close();

                if (gen != subSelectionGen) return; // Pilihan subtitle sudah berganti
                if (loadId != currentSubLoadId && !isImmediateFallback) return; // Stale request
                if (!isImmediateFallback) setSubLoading(false);

                List<SubtitleCue> cues = parseVtt(sb.toString());
                if (cues.isEmpty()) {
                    // Contoh: track "English · sumber" ada tapi isinya kosong. Coba track Inggris lain.
                    if (retryWithNextEnglishSource(baseUrl, gen)) return;
                    if (!isImmediateFallback) {
                        runOnUiThread(() -> {
                            if (tvSubStatus != null) tvSubStatus.setText("Sub: " + activeSubLang.toUpperCase() + " [Subtitle kosong]");
                        });
                    }
                }
                if (!cues.isEmpty()) {
                    if (isImmediateFallback) {
                        // Jangan timpa cues terjemahan jika cues utama sudah terisi
                        if (currentCues.isEmpty()) {
                            currentCues = cues;
                            runOnUiThread(() -> subtitleSyncRunnable.run());
                        }
                    } else {
                        currentCues = cues;
                        runOnUiThread(() -> {
                            boolean isFallbackTier = "source".equalsIgnoreCase(trTier) || "source-fallback".equalsIgnoreCase(trTier);
                            if (isFallbackTier) {
                                if (tvSubStatus != null) {
                                    tvSubStatus.setText("Sub: " + activeSubLang.toUpperCase() + " [Terjemahan Gagal, Teks Asli]");
                                }
                            } else {
                                updateSubStatusText(true);
                            }
                            subtitleSyncRunnable.run();
                        });
                    }
                }
            } catch (Exception e) {
                // Track bahan gagal diunduh (404, referer, dsb.): coba track Inggris lain dulu.
                if (!(e instanceof java.net.SocketTimeoutException) && retryWithNextEnglishSource(baseUrl, gen)) return;
                if (!isImmediateFallback && loadId == currentSubLoadId) {
                    setSubLoading(false);
                    runOnUiThread(() -> {
                        // Jika sudah ada cues (misal dari immediate source), jangan kosongkan layar!
                        if (!currentCues.isEmpty()) {
                            tvSubStatus.setText("Sub: " + activeSubLang.toUpperCase() + " [Menggunakan teks asli]");
                        } else {
                            updateSubStatusText(false);
                            if (tvSubStatus != null) {
                                tvSubStatus.setText("Sub: Gagal (" + e.getMessage() + ")");
                            }
                        }
                    });
                }
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }).start();
    }

    private static boolean isEnglishTrack(JSONObject s) {
        if (s == null) return false;
        String lang = s.optString("lang", "").toLowerCase().trim();
        String lbl = s.optString("label", "").toLowerCase().trim();
        for (String kw : NON_EN_SUB_KEYWORDS) {
            if (lbl.contains(kw)) return false;
        }
        return lang.equals("en") || lang.equals("eng") || lbl.contains("english") || lbl.startsWith("eng");
    }

    /**
     * Pengguna memilih track Inggris tertentu: jadikan bahan AI Fansub / Smart Fansub dan ingat labelnya
     * untuk episode berikutnya.
     */
    private void useEnglishBase(JSONObject track) {
        String url = track.optString("url", "");
        if (url.isEmpty()) return;
        enSourceSubUrl = url;
        triedEnSourceUrls.remove(url);
        getSharedPreferences("kitsunetv_player_prefs", MODE_PRIVATE).edit()
                .putString("pref_en_sub_label", track.optString("label", "").toLowerCase().trim())
                .apply();
    }

    /**
     * Track Inggris bahan terjemahan kosong atau gagal diunduh: pindah ke track Inggris lain yang belum
     * dicoba. Return true kalau sudah dialihkan.
     */
    private synchronized boolean retryWithNextEnglishSource(String failedUrl, int gen) {
        if (gen != subSelectionGen || failedUrl == null || !failedUrl.equals(enSourceSubUrl)) return false;
        triedEnSourceUrls.add(failedUrl);
        for (JSONObject t : subtitleTracks) {
            String u = t.optString("url", "");
            if (u.isEmpty() || triedEnSourceUrls.contains(u) || u.equals(customSubtitleUrl) || !isEnglishTrack(t)) continue;
            enSourceSubUrl = u;
            if (failedUrl.equals(activeSubUrl)) activeSubUrl = u;
            runOnUiThread(() -> {
                Toast.makeText(this, "Subtitle Inggris ini kosong, memakai track Inggris lain", Toast.LENGTH_LONG).show();
                applySubtitleSelection();
            });
            return true;
        }
        return false;
    }

    /** Pil kecil di pojok player selama subtitle terjemahan (AI Fansub / Smart Fansub) dimuat. */
    private void setSubLoading(boolean show) {
        runOnUiThread(() -> {
            if (layoutSubLoading == null) return;
            if (show && tvSubLoading != null) {
                String label;
                if ("ai".equals(activeEngine)) label = "Memuat subtitle AI Fansub";
                else if ("os_merge".equals(activeEngine) || "os_dual".equals(activeEngine)
                        || "gtx+".equals(activeEngine) || "aigtx".equals(activeEngine)) label = "Memuat subtitle Smart Fansub";
                else label = "Memuat subtitle terjemahan";
                tvSubLoading.setText(label);
            }
            layoutSubLoading.setVisibility(show ? View.VISIBLE : View.GONE);
        });
    }

    private void updateSubStatusText(boolean isLoaded) {
        refreshTvBarExtras();
        if (btnPortraitSub != null) {
            if (!subEnabled || activeSubUrl == null || activeSubUrl.isEmpty()) {
                btnPortraitSub.setText("Sub: OFF");
                btnPortraitSub.setAlpha(0.6f);
            } else {
                String langLbl = activeSubLang != null ? activeSubLang.toUpperCase() : "ID";
                btnPortraitSub.setText("Sub: " + langLbl);
                btnPortraitSub.setAlpha(1.0f);
            }
        }
        if (tvSubStatus == null) return;
        if (tabletPlayer != null) {
            tvSubStatus.setText("Ep " + ep + " · " + activeStreamMode.toUpperCase(java.util.Locale.ROOT) + " · " + qualityLabel()
                    + (activeSource.isEmpty() ? "" : " · " + sourceLabel(activeSource)));
            return;
        }
        if (!subEnabled || activeSubUrl == null || activeSubUrl.isEmpty()) {
            if ("dub".equalsIgnoreCase(activeStreamMode) || (activeSubUrl == null || activeSubUrl.isEmpty())) {
                tvSubStatus.setText("Audio: English Dub (Tanpa Subtitle)");
            } else {
                tvSubStatus.setText("Subtitle: Nonaktif");
            }
            return;
        }
        String engineLabel = "Smart Fansub & Merge";
        if ("os_merge".equals(activeEngine) || "gtx+".equals(activeEngine) || "aigtx".equals(activeEngine)) engineLabel = "Smart Fansub & Merge";
        else if ("ai".equals(activeEngine)) engineLabel = "AI Fansub (" + configuredAiModel + ")";
        else if ("raw".equals(activeEngine)) {
            if ("en".equals(activeSubLang)) engineLabel = "Source English";
            else if ("id".equals(activeSubLang)) engineLabel = "Asli / Resmi";
            else engineLabel = "Source Asli";
        }

        String offsetSuffix = "";
        if (subtitleOffsetMs != 0L) {
            double sec = subtitleOffsetMs / 1000.0;
            offsetSuffix = String.format(java.util.Locale.US, " (%+.2fs)", sec).replaceAll("0+s\\)", "s)").replace(".s)", ".0s)");
        }
        String suffix = isLoaded ? "" : " [Memuat...]";
        String qBadge = (activeQuality != null && !activeQuality.isEmpty()) ? activeQuality.toUpperCase() : "HD";
        String spdBadge = formatSpeedLabel(currentPlaybackSpeed);
        String aspectBadge = (currentResizeMode != AspectRatioFrameLayout.RESIZE_MODE_FIT) ? (" • " + getAspectLabel()) : "";
        tvSubStatus.setText("Sub: " + activeSubLang.toUpperCase() + " • " + engineLabel + offsetSuffix + suffix + "  |  " + qBadge + " • " + spdBadge + aspectBadge);
    }

    private static String cleanSubtitleText(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String s = raw.replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ");
        s = s.replaceAll("\\{[^}]*\\}", "");
        s = s.replaceAll("<[^>]*>", "");
        return s.trim();
    }

    private static long parseTimestamp(String token) {
        if (token == null) return -1;
        token = token.trim();
        // Hapus WebVTT settings di baris waktu (misal align:start position:0%)
        int spaceIdx = -1;
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (c == ' ' || c == '\t') {
                spaceIdx = i;
                break;
            }
        }
        if (spaceIdx != -1) {
            token = token.substring(0, spaceIdx).trim();
        }
        token = token.replace(',', '.');
        String[] parts = token.split(":");
        try {
            if (parts.length == 3) {
                long h = Long.parseLong(parts[0].trim());
                long m = Long.parseLong(parts[1].trim());
                double s = Double.parseDouble(parts[2].trim());
                return (long) ((h * 3600 + m * 60 + s) * 1000);
            } else if (parts.length == 2) {
                long m = Long.parseLong(parts[0].trim());
                double s = Double.parseDouble(parts[1].trim());
                return (long) ((m * 60 + s) * 1000);
            }
        } catch (Exception ignored) {}
        return -1;
    }

    private List<SubtitleCue> parseVtt(String content) {
        List<SubtitleCue> list = new ArrayList<>();
        if (content == null || content.isEmpty()) return list;

        // Buang BOM jika ada
        if (content.startsWith("\uFEFF")) {
            content = content.substring(1);
        }

        String[] lines = content.replace("\r\n", "\n").replace("\r", "\n").split("\n");

        // Deteksi format ASS / SSA ([Events] / Dialogue:)
        boolean isAss = false;
        for (int i = 0; i < Math.min(lines.length, 80); i++) {
            String t = lines[i].trim();
            if (t.equalsIgnoreCase("[Events]") || t.regionMatches(true, 0, "Dialogue:", 0, 9)) {
                isAss = true;
                break;
            }
        }
        if (isAss) {
            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (line.regionMatches(true, 0, "Dialogue:", 0, 9)) {
                    String payload = line.substring(9).trim();
                    String[] parts = payload.split(",", 10);
                    if (parts.length >= 10) {
                        long st = parseTimestamp(parts[1].trim());
                        long et = parseTimestamp(parts[2].trim());
                        String txt = cleanSubtitleText(parts[9]);
                        if (st >= 0 && et > st && !txt.isEmpty()) {
                            list.add(new SubtitleCue(st, et, txt));
                        }
                    }
                }
            }
            java.util.Collections.sort(list, (a, b) -> Long.compare(a.startMs, b.startMs));
            return list;
        }

        long curStart = -1;
        long curEnd = -1;
        StringBuilder curText = new StringBuilder();

        for (String rawLine : lines) {
            String line = rawLine.trim();

            if (line.contains("-->")) {
                // Simpan cue sebelumnya jika belum sempat ter-flush
                if (curStart != -1 && curEnd != -1 && curText.length() > 0) {
                    String cleaned = cleanSubtitleText(curText.toString());
                    if (!cleaned.isEmpty()) {
                        list.add(new SubtitleCue(curStart, curEnd, cleaned));
                    }
                    curText.setLength(0);
                }

                String[] timeParts = line.split("-->");
                if (timeParts.length >= 2) {
                    curStart = parseTimestamp(timeParts[0]);
                    curEnd = parseTimestamp(timeParts[1]);
                }
            } else if (line.isEmpty()) {
                if (curStart != -1 && curEnd != -1 && curText.length() > 0) {
                    String cleaned = cleanSubtitleText(curText.toString());
                    if (!cleaned.isEmpty()) {
                        list.add(new SubtitleCue(curStart, curEnd, cleaned));
                    }
                }
                curStart = -1;
                curEnd = -1;
                curText.setLength(0);
            } else if (curStart != -1 && curEnd != -1) {
                // Abaikan header atau komentar WebVTT
                if (!line.startsWith("NOTE") && !line.startsWith("STYLE") && !line.startsWith("REGION")) {
                    if (curText.length() > 0) curText.append("\n");
                    curText.append(line);
                }
            }
        }

        if (curStart != -1 && curEnd != -1 && curText.length() > 0) {
            String cleaned = cleanSubtitleText(curText.toString());
            if (!cleaned.isEmpty()) {
                list.add(new SubtitleCue(curStart, curEnd, cleaned));
            }
        }
        return list;
    }

    private SubtitleCue findActiveCue(long posMs) {
        List<SubtitleCue> cues = currentCues;
        if (cues == null || cues.isEmpty()) return null;
        long adjPos = posMs - subtitleOffsetMs;
        int low = 0;
        int high = cues.size() - 1;
        int best = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            SubtitleCue cue = cues.get(mid);
            if (cue.startMs <= adjPos) {
                best = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        if (best != -1) {
            // Kumpulkan seluruh cue yang sedang aktif pada timestamp adjPos (mendukung dialog ganda / sign simultan)
            int startScan = Math.max(0, best - 8);
            StringBuilder merged = new StringBuilder();
            long minStart = Long.MAX_VALUE;
            long maxEnd = Long.MIN_VALUE;
            int activeCount = 0;
            SubtitleCue singleCue = null;
            for (int i = startScan; i <= best; i++) {
                SubtitleCue c = cues.get(i);
                if (adjPos >= c.startMs && adjPos <= c.endMs) {
                    String t = c.text != null ? c.text.trim() : "";
                    if (!t.isEmpty() && !merged.toString().contains(t)) {
                        if (merged.length() > 0) merged.append("\n");
                        merged.append(t);
                        minStart = Math.min(minStart, c.startMs);
                        maxEnd = Math.max(maxEnd, c.endMs);
                        activeCount++;
                        singleCue = c;
                    }
                }
            }
            if (activeCount == 1) return singleCue;
            if (activeCount > 1) return new SubtitleCue(minStart, maxEnd, merged.toString());
        }
        return null;
    }

    private int dialogTheme() {
        return TvFocusHelper.isTv(this) ? android.R.style.Theme_DeviceDefault_Dialog_Alert : R.style.Dialog_KitsuneTV;
    }

    private void showSpeedSelectorDialog() {
        if (TvFocusHelper.isTv(this)) { showSpeedSheetTv(); return; }
        AlertDialog.Builder builder = new AlertDialog.Builder(this, dialogTheme());
        builder.setTitle("Kecepatan Putar Video");

        int checkedItem = 2; // Default 1.0x (index 2)
        for (int i = 0; i < PLAYBACK_SPEEDS.length; i++) {
            if (Math.abs(PLAYBACK_SPEEDS[i] - currentPlaybackSpeed) < 0.05f) {
                checkedItem = i;
                break;
            }
        }

        builder.setSingleChoiceItems(PLAYBACK_SPEED_LABELS, checkedItem, (dialog, which) -> {
            if (which >= 0 && which < PLAYBACK_SPEEDS.length) {
                applyPlaybackSpeed(PLAYBACK_SPEEDS[which]);
            }
            dialog.dismiss();
        });

        builder.setNegativeButton("Batal", (dialog, which) -> dialog.dismiss());
        builder.setOnDismissListener(dialog -> {
            if (playerView != null) {
                playerView.showController();
                if (btnSpeed != null && btnSpeed.isShown()) {
                    btnSpeed.requestFocus();
                } else if (btnExoSettings != null && btnExoSettings.getVisibility() == View.VISIBLE) {
                    btnExoSettings.requestFocus();
                }
            }
        });
        TvFocusHelper.applyDialogTvFocus(builder.show());
    }

    private void applyPlaybackSpeed(float speed) {
        currentPlaybackSpeed = speed;
        if (player != null) {
            try {
                player.setPlaybackParameters(new PlaybackParameters(currentPlaybackSpeed));
            } catch (Throwable ignored) {}
        }
        updateSpeedButtonLabel();
        updateSubStatusText(true);
        Toast.makeText(this, "Kecepatan: " + formatSpeedLabel(speed), Toast.LENGTH_SHORT).show();
    }

    private void updateSpeedButtonLabel() {
        String label = formatSpeedLabel(currentPlaybackSpeed);
        if (btnSpeed != null) {
            btnSpeed.setText(label);
        }
        if (btnPortraitSpeed != null) {
            btnPortraitSpeed.setText(label);
        }
    }

    /** Label subtitle untuk UI TV, tanpa id mesin internal (os_merge/ai/raw). */
    private String subLabelTv() {
        if (!subEnabled) return "Mati";
        if ("custom".equals(activeSubLang)) return "Kustom";
        String l = activeSubLang == null ? "" : activeSubLang.toLowerCase(java.util.Locale.ROOT);
        String lang = "id".equals(l) ? "Indonesia" : "en".equals(l) ? "English" : l.toUpperCase(java.util.Locale.ROOT);
        if ("id".equals(l) && "ai".equals(activeEngine)) return lang + " · AI";
        return lang;
    }

    /** Nama mesin subtitle untuk teks yang dibaca pengguna. */
    private String engineLabelShort() {
        if ("ai".equals(activeEngine)) return "AI Fansub";
        if ("raw".equals(activeEngine)) return "asli";
        return "Smart Fansub";
    }

    private String formatSpeedLabel(float speed) {
        if (speed == 1.0f) return "1.0x";
        if (speed == 0.5f) return "0.5x";
        if (speed == 0.75f) return "0.75x";
        if (speed == 1.25f) return "1.25x";
        if (speed == 1.5f) return "1.5x";
        if (speed == 1.75f) return "1.75x";
        if (speed == 2.0f) return "2.0x";
        return String.format(java.util.Locale.US, "%.2fx", speed);
    }

    private void showQualitySelectorDialog() {
        if (streamVariants.isEmpty()) {
            Toast.makeText(this, "Hanya satu kualitas resolusi tersedia untuk video ini", Toast.LENGTH_SHORT).show();
            return;
        }
        if (TvFocusHelper.isTv(this)) { showQualitySheetTv(); return; }
        AlertDialog.Builder builder = new AlertDialog.Builder(this, dialogTheme());
        builder.setTitle("Pilih Resolusi Video");

        List<String> options = new ArrayList<>();
        int selectedIdx = 0;
        for (int i = 0; i < streamVariants.size(); i++) {
            JSONObject v = streamVariants.get(i);
            String q = v.optString("q", "auto");
            boolean isCurrent = q.equalsIgnoreCase(activeQuality)
                    || (rawStreamUrl.equals(v.optString("url", "")) && !rawStreamUrl.isEmpty());
            if (isCurrent) selectedIdx = i;
            options.add(q.toUpperCase() + (isCurrent ? " [Aktif]" : ""));
        }

        builder.setSingleChoiceItems(options.toArray(new String[0]), selectedIdx, (dialog, which) -> {
            if (which >= 0 && which < streamVariants.size()) {
                JSONObject picked = streamVariants.get(which);
                String newQ = picked.optString("q", "auto");
                String newUrl = picked.optString("url", "");
                dialog.dismiss();
                switchQuality(newQ, newUrl);
            }
        });

        builder.setNegativeButton("Batal", (dialog, which) -> dialog.dismiss());
        builder.setOnDismissListener(dialog -> {
            if (playerView != null) {
                playerView.showController();
                if (btnQuality != null && btnQuality.isShown()) {
                    btnQuality.requestFocus();
                } else if (btnExoSettings != null && btnExoSettings.getVisibility() == View.VISIBLE) {
                    btnExoSettings.requestFocus();
                }
            }
        });
        TvFocusHelper.applyDialogTvFocus(builder.show());
    }

    private void switchQuality(String newQ, String newUrl) {
        if (newQ == null || newQ.isEmpty()) return;
        activeQuality = newQ;
        if (btnQuality != null) {
            btnQuality.setText(newQ.toUpperCase());
        }
        if (btnPortraitQuality != null) {
            btnPortraitQuality.setText(newQ.toUpperCase());
        }
        getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE)
                .edit().putString("pref_quality", newQ).apply();
        updateSubStatusText(true);

        hasFallbackAttempted = false;
        Toast.makeText(this, "Kualitas diubah ke " + ("auto".equalsIgnoreCase(newQ) ? "otomatis" : newQ.toLowerCase(java.util.Locale.ROOT)), Toast.LENGTH_SHORT).show();

        boolean isHls = isHlsMode || isHlsStream(rawStreamUrl) || isHlsStream(masterStreamUrl);

        if (isHls && player != null) {
            long resumePos = player.getCurrentPosition();
            boolean wasPlaying = player.isPlaying();

            hasAppliedTrackSelectionForStream = true;
            applyHlsTrackSelection(newQ);

            // Khusus Android TV: True Seamless Quality Switching
            // Tidak memanggil player.stop() atau player.prepare() agar pemutaran tidak terputus (tanpa black screen/spinner).
            // Decoder menyesuaikan dimensi pada batas segmen/GOP berikutnya. Decoder MStar tidak bisa
            // melakukannya (gambar hitam), jadi ResolutionSafeVideoRenderer membuat decoder baru di sana.
            if (TvFocusHelper.isTv(this)) {
                if (playerView != null) {
                    playerView.setResizeMode(currentResizeMode);
                    View sv = playerView.getVideoSurfaceView();
                    if (sv != null) {
                        sv.requestLayout();
                    }
                    playerView.requestLayout();
                }
                return;
            }

            // Pada Android Mobile: Pertahankan alokasi/perilaku bawaan yang ada (100% UNTOUCHED)
            player.stop();
            if (resumePos > 0) {
                player.seekTo(resumePos);
            }
            player.prepare();
            if (wasPlaying) {
                player.play();
            }

            if (playerView != null) {
                playerView.setResizeMode(currentResizeMode);
                View sv = playerView.getVideoSurfaceView();
                if (sv != null) {
                    sv.requestLayout();
                }
                playerView.requestLayout();
            }
            return;
        }

        // Jalur non-HLS (Progressive MP4 tunggal): reload stream dengan URL baru
        if (newUrl == null || newUrl.isEmpty() || newUrl.equals(rawStreamUrl)) return;
        long resumePos = player != null ? player.getCurrentPosition() : 0;
        boolean wasPlaying = player != null && player.isPlaying();

        rawStreamUrl = newUrl;
        isHlsMode = isHlsStream(newUrl);

        applyCurrentStream();

        if (player != null) {
            androidx.media3.common.TrackSelectionParameters params = player.getTrackSelectionParameters().buildUpon()
                    .clearVideoSizeConstraints()
                    .clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_VIDEO)
                    .build();
            player.setTrackSelectionParameters(params);

            if (resumePos > 0) {
                player.seekTo(resumePos);
                if (wasPlaying) {
                    player.play();
                }
            }
        }

        if (playerView != null) {
            playerView.setResizeMode(currentResizeMode);
            View sv = playerView.getVideoSurfaceView();
            if (sv != null) {
                sv.requestLayout();
            }
            playerView.requestLayout();
        }
    }

    private void applyHlsTrackSelection(String quality) {
        if (player == null) return;
        if (quality == null || quality.isEmpty()) quality = "best";
        // Panel MiTV-MOSR4 hanya 1280x720: decode 1080p cuma membuang bandwidth,
        // memperlambat start/seek, dan di-downscale lagi. "best"/"hd" di TV = 720p.
        // Pilihan eksplisit "1080" dari menu tetap dihormati.
        if (TvFocusHelper.isTv(this) && ("best".equalsIgnoreCase(quality) || "hd".equalsIgnoreCase(quality))) {
            quality = "720";
        }

        androidx.media3.common.TrackSelectionParameters.Builder builder =
                player.getTrackSelectionParameters().buildUpon()
                        .clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_VIDEO)
                        .clearVideoSizeConstraints();

        if (!"auto".equalsIgnoreCase(quality)) {
            int targetH = 1080;
            if ("best".equalsIgnoreCase(quality) || "hd".equalsIgnoreCase(quality) || quality.contains("1080")) {
                targetH = 1080;
            } else if (quality.contains("720")) {
                targetH = 720;
            } else if (quality.contains("480")) {
                targetH = 480;
            } else if (quality.contains("360")) {
                targetH = 360;
            }

            androidx.media3.common.Tracks currentTracks = player.getCurrentTracks();
            androidx.media3.common.TrackGroup targetGroup = null;
            int targetIndex = -1;
            int bestDiff = Integer.MAX_VALUE;

            for (androidx.media3.common.Tracks.Group group : currentTracks.getGroups()) {
                if (group.getType() == androidx.media3.common.C.TRACK_TYPE_VIDEO) {
                    androidx.media3.common.TrackGroup tg = group.getMediaTrackGroup();
                    for (int i = 0; i < tg.length; i++) {
                        androidx.media3.common.Format format = tg.getFormat(i);
                        int diff = Math.abs(format.height - targetH);
                        if (diff < bestDiff) {
                            bestDiff = diff;
                            targetGroup = tg;
                            targetIndex = i;
                        }
                    }
                }
            }

            if (targetGroup != null && targetIndex != -1) {
                builder.addOverride(new androidx.media3.common.TrackSelectionOverride(targetGroup, targetIndex));
            } else {
                int maxH = Integer.MAX_VALUE;
                int maxW = Integer.MAX_VALUE;
                if ("best".equalsIgnoreCase(quality) || "hd".equalsIgnoreCase(quality) || quality.contains("1080")) {
                    maxH = 1080; maxW = 1920;
                } else if (quality.contains("720")) {
                    maxH = 720; maxW = 1280;
                } else if (quality.contains("480")) {
                    maxH = 480; maxW = 854;
                } else if (quality.contains("360")) {
                    maxH = 360; maxW = 640;
                }

                builder.setMaxVideoSize(maxW, maxH);
            }
        }

        androidx.media3.common.TrackSelectionParameters newParams = builder.build();
        if (!newParams.equals(player.getTrackSelectionParameters())) {
            player.setTrackSelectionParameters(newParams);
        }
    }

    private void showSubtitleSelectorDialog() {
        if (TvFocusHelper.isTv(this)) { showSubtitleSheetTv(); return; }
        AlertDialog.Builder builder = new AlertDialog.Builder(this, dialogTheme());
        builder.setTitle("Pengaturan Subtitle & Mesin Terjemahan");

        List<String> options = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (enSourceSubUrl.isEmpty() && subtitleTracks.isEmpty() && customSubtitleName.isEmpty()) {
            String msg = "dub".equalsIgnoreCase(activeStreamMode) ? "Audio: English Dub (Tidak ada file subtitle bawaan)" : "Tidak ada file subtitle bawaan untuk video ini";
            options.add("[Info] " + msg);
            actions.add(() -> {});
        } else {
            // 0. Subtitle Kustom yang pernah dimuat
            if (!customSubtitleName.isEmpty()) {
                boolean isCustomSelected = subEnabled && "custom".equals(activeSubLang);
                options.add("[Kustom] " + customSubtitleName + (isCustomSelected ? " [Aktif]" : ""));
                actions.add(() -> {
                    subEnabled = true;
                    activeSubLang = "custom";
                    activeEngine = "raw";
                    if (!customSubtitleUrl.isEmpty()) {
                        activeSubUrl = customSubtitleUrl;
                    }
                });
            }

            // 1. Smart Fansub & Merge (AnimeTosho ID -> OpenSubtitles ID -> Builtin + GTX+, dengan Smart Lexicon + Scene Detector)
            if (!enSourceSubUrl.isEmpty()) {
                boolean isOsMergeSelected = subEnabled && "id".equals(activeSubLang) && ("os_merge".equals(activeEngine) || "gtx+".equals(activeEngine) || "gtx".equals(activeEngine));
                options.add("[ID] Bahasa Indonesia (Smart Fansub & Merge)" + (isOsMergeSelected ? " [Aktif]" : ""));
                actions.add(() -> {
                    subEnabled = true;
                    activeSubLang = "id";
                    activeEngine = "os_merge";
                    activeSubUrl = enSourceSubUrl;
                });

                // 2. AI Fansub (LLM Translate BYOK)
                boolean isAiSelected = subEnabled && "id".equals(activeSubLang) && "ai".equals(activeEngine);
                String aiOptionText = "[AI] Bahasa Indonesia (AI Fansub / " + configuredAiModel + ")"
                        + (hasAiKey ? " [SIAP]" : " [Butuh Key]")
                        + (isAiSelected ? " [Aktif]" : "");
                options.add(aiOptionText);
                actions.add(() -> {
                    subEnabled = true;
                    activeSubLang = "id";
                    activeEngine = "ai";
                    activeSubUrl = enSourceSubUrl;
                    if (!hasAiKey) {
                        Toast.makeText(this, "Perhatian: API Key AI belum disetel (:apikey <key> di home). Menggunakan Smart Fansub & Merge sebagai fallback otomatis.", Toast.LENGTH_LONG).show();
                    }
                });
            }

            // 4. Native Indonesian (jika tersedia di track asli)
            if (!idNativeSubUrl.isEmpty()) {
                boolean isIdNativeSelected = subEnabled && "id".equals(activeSubLang) && "raw".equals(activeEngine) && idNativeSubUrl.equals(activeSubUrl);
                options.add("[ID] Bahasa Indonesia (Asli / Bawaan)" + (isIdNativeSelected ? " [Aktif]" : ""));
                actions.add(() -> {
                    subEnabled = true;
                    activeSubLang = "id";
                    activeEngine = "raw";
                    activeSubUrl = idNativeSubUrl;
                });
            }

            // 5. English (Original)
            if (!enSourceSubUrl.isEmpty() && !enSourceSubUrl.equals(customSubtitleUrl)) {
                boolean isEnSelected = subEnabled && "en".equals(activeSubLang) && "raw".equals(activeEngine);
                options.add("[EN] English (Original / Asli)" + (isEnSelected ? " [Aktif]" : ""));
                actions.add(() -> {
                    subEnabled = true;
                    activeSubLang = "en";
                    activeEngine = "raw";
                    activeSubUrl = enSourceSubUrl;
                });
            }

            // 6. Daftar track bahasa lain yang tersedia (misal Spanish, French, Japanese, dsb.)
            for (int i = 0; i < subtitleTracks.size(); i++) {
                JSONObject s = subtitleTracks.get(i);
                String url = s.optString("url", "");
                String lbl = s.optString("label", "Track " + (i + 1));
                String lang = s.optString("lang", "").toLowerCase();
                // Lewati track English & ID native karena sudah disediakan di menu utama di atas
                if (url.equals(enSourceSubUrl) || url.equals(idNativeSubUrl) || url.equals(customSubtitleUrl)) {
                    continue;
                }
                boolean isThisSelected = subEnabled && "raw".equals(activeEngine) && url.equals(activeSubUrl);
                options.add(lbl + (isThisSelected ? " [Aktif]" : ""));
                final JSONObject track = s;
                actions.add(() -> {
                    if (isEnglishTrack(track)) useEnglishBase(track);
                    subEnabled = true;
                    activeSubLang = lang.isEmpty() ? "en" : lang;
                    activeEngine = "raw";
                    activeSubUrl = url;
                });
            }
        }

        // Opsi Muat Ulang / Terjemahkan Ulang Subtitle (Hapus Cache)
        if (subEnabled && !"raw".equals(activeEngine)) {
            options.add("[Refresh] Terjemahkan Ulang Subtitle (Hapus Cache)");
            actions.add(() -> {
                Toast.makeText(this, "Menerjemahkan ulang subtitle dari awal...", Toast.LENGTH_SHORT).show();
                applySubtitleSelection(true);
            });
        }

        // Opsi pencarian subtitle Bahasa Indonesia (AnimeTosho & OpenSubtitles)
        options.add("[+] Cari Subtitle Bahasa Indonesia (AnimeTosho & OpenSubtitles)...");
        actions.add(this::showOpenSubtitlesSearchDialog);

        // Opsi Subtitle Kustom (File Lokal / URL)
        if (!TvFocusHelper.isTv(this)) {
            options.add("[+] Pilih File Subtitle Lokal (.srt / .vtt / .ass)...");
            actions.add(this::openSubtitleFilePicker);
        }

        options.add("[+] Masukkan URL Subtitle Kustom...");
        actions.add(this::showCustomSubtitleUrlDialog);

        // Sinkronisasi Waktu Subtitle (Offset)
        String curOffLbl = subtitleOffsetMs == 0L ? "0.0s (Normal)" : String.format(java.util.Locale.US, "%+.2fs", subtitleOffsetMs / 1000.0).replaceAll("0+s$", "s").replace(".s", ".0s");
        options.add("[Sync] Sinkronisasi Waktu Subtitle (Offset: " + curOffLbl + ")...");
        actions.add(this::showSubtitleOffsetPicker);

        // 7. Pengaturan Tampilan & Gaya Subtitle
        options.add("Pengaturan Tampilan (Posisi, Latar Belakang & Ukuran)...");
        actions.add(this::showSubtitleStyleDialog);

        // 8. Pengaturan AI Fansub & Custom Prompt
        options.add("[⚙️] Pengaturan AI Fansub & Custom Prompt...");
        actions.add(this::showPlayerAiSettingsDialog);

        // 9. Matikan Subtitle
        options.add("Matikan Subtitle" + (!subEnabled ? " [Aktif]" : ""));
        actions.add(() -> {
            subEnabled = false;
        });

        builder.setItems(options.toArray(new String[0]), (dialog, which) -> {
            if (which >= 0 && which < actions.size()) {
                String chosen = options.get(which);
                if (chosen.contains("[+]") || chosen.contains("[Sync]") || chosen.contains("Pengaturan Tampilan") || chosen.contains("[⚙️]")) {
                    isNavigatingToSubDialog = true;
                }
                actions.get(which).run();
                if (!chosen.contains("[Refresh]") && !chosen.contains("[+]") && !chosen.contains("[Sync]") && !chosen.contains("Pengaturan Tampilan") && !chosen.contains("[⚙️]")) {
                    getSharedPreferences("kitsunetv_player_prefs", MODE_PRIVATE).edit()
                            .putString("pref_sub_engine", activeEngine)
                            .putString("pref_sub_lang", activeSubLang)
                            .putBoolean("pref_sub_enabled", subEnabled)
                            .apply();
                    applySubtitleSelection();
                    Toast.makeText(this, "Subtitle diperbarui: " + (subEnabled ? activeSubLang.toUpperCase() + " · " + engineLabelShort() : "mati"), Toast.LENGTH_SHORT).show();
                }
            }
        });

        builder.setNegativeButton("Tutup", (dialog, which) -> dialog.dismiss());
        builder.setOnDismissListener(dialog -> {
            if (isNavigatingToSubDialog) {
                isNavigatingToSubDialog = false;
                return;
            }
            if (playerView != null) {
                playerView.showController();
                if (btnSubSelector != null && btnSubSelector.isShown()) {
                    btnSubSelector.requestFocus();
                } else if (btnExoSub != null && btnExoSub.getVisibility() == View.VISIBLE) {
                    btnExoSub.requestFocus();
                }
            }
        });
        TvFocusHelper.applyDialogTvFocus(builder.show());
    }

    private void openSubtitleFilePicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            String[] mimeTypes = {"text/plain", "text/vtt", "application/x-subrip", "application/octet-stream"};
            intent.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes);
            startActivityForResult(intent, REQUEST_CODE_PICK_SUBTITLE);
        } catch (Exception e) {
            try {
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.setType("*/*");
                startActivityForResult(intent, REQUEST_CODE_PICK_SUBTITLE);
            } catch (Exception ex) {
                restoreSubPickerTvFocus();
                Toast.makeText(this, "Gagal membuka pengelola berkas: " + ex.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CODE_PICK_SUBTITLE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            loadCustomSubtitleFromUri(uri);
        }
    }

    private void loadCustomSubtitleFromUri(Uri uri) {
        new Thread(() -> {
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                if (is == null) {
                    runOnUiThread(() -> Toast.makeText(this, "Tidak dapat membaca file subtitle", Toast.LENGTH_SHORT).show());
                    return;
                }
                BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
                reader.close();
                is.close();
                String rawSub = sb.toString();

                String displayName = "File Lokal";
                try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        if (nameIdx >= 0) {
                            String name = cursor.getString(nameIdx);
                            if (name != null && !name.isEmpty()) displayName = name;
                        }
                    }
                } catch (Exception ignored) {}

                final String finalName = displayName;
                String customUrl = registerCustomSubtitleToBackend(rawSub, finalName);
                List<SubtitleCue> cues = parseVtt(rawSub);

                runOnUiThread(() -> {
                    if (cues.isEmpty()) {
                        Toast.makeText(this, "Subtitle kosong atau format tidak dikenali (.srt/.vtt)", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    customSubtitleName = finalName;
                    customSubtitleUrl = customUrl != null ? customUrl : "";
                    currentCues = cues;
                    subEnabled = true;
                    activeSubLang = "custom";
                    activeEngine = "raw";
                    if (!customSubtitleUrl.isEmpty()) {
                        activeSubUrl = customSubtitleUrl;
                        enSourceSubUrl = customSubtitleUrl;
                    }
                    if (tvSubtitles != null) {
                        tvSubtitles.setText("");
                        tvSubtitles.setVisibility(View.GONE);
                    }
                    updateSubStatusText(true);
                    subtitleSyncRunnable.run();
                    Toast.makeText(this, "Subtitle aktif: " + cues.size() + " cue (" + finalName + ")", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Gagal memuat subtitle: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private String registerCustomSubtitleToBackend(String text, String filename) {
        HttpURLConnection conn = null;
        try {
            URL u = new URL("http://127.0.0.1:8767/api/player/sub_custom");
            conn = (HttpURLConnection) u.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setDoOutput(true);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            JSONObject json = new JSONObject();
            json.put("text", text);
            json.put("filename", filename);
            json.put("lang", "en");
            byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            if (conn.getResponseCode() == 200) {
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder resp = new StringBuilder();
                String l;
                while ((l = br.readLine()) != null) resp.append(l);
                br.close();
                JSONObject r = new JSONObject(resp.toString());
                if (r.optBoolean("success", false)) {
                    JSONObject d = r.optJSONObject("data");
                    if (d != null) {
                        String relUrl = d.optString("url", "");
                        if (!relUrl.isEmpty()) {
                            return "http://127.0.0.1:8767" + relUrl;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static String readHttpBody(HttpURLConnection conn) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String l;
        while ((l = br.readLine()) != null) sb.append(l);
        br.close();
        return sb.toString();
    }

    /**
     * Menampilkan daftar subtitle Bahasa Indonesia (AnimeTosho & OpenSubtitles) untuk episode aktif (Android Mobile & Android TV).
     * Rilis yang dipilih diunduh lalu di-merge dengan subtitle bawaan anime di backend.
     */
    private void showOpenSubtitlesSearchDialog() {
        final TvSheet loading = TvFocusHelper.isTv(this)
                ? showTvSheet("Subtitle Bahasa Indonesia", "Episode " + ep,
                        java.util.Arrays.asList(new SheetItem("Mencari di AnimeTosho dan OpenSubtitles…")
                                .icon(R.drawable.ic_sheet_refresh).tint(Palette.accentText),
                                new SheetItem("").skeleton(), new SheetItem("").skeleton(),
                                new SheetItem("").skeleton(), new SheetItem("").skeleton()),
                        this::showOpenSubtitlesSearchDialog, 440, new String[]{"Back", "Batal"})
                : null;
        if (loading == null) Toast.makeText(this, "Mencari subtitle di AnimeTosho & OpenSubtitles...", Toast.LENGTH_SHORT).show();
        final String qTitle = title != null ? title : "";
        final String qSlug = slug != null ? slug : "";
        final int qEp = ep;
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                String u = "http://127.0.0.1:8767/api/subtitles/opensubtitles?title=" + URLEncoder.encode(qTitle, "UTF-8")
                        + "&slug=" + URLEncoder.encode(qSlug, "UTF-8")
                        + "&ep=" + qEp + "&lang=id";
                conn = (HttpURLConnection) new URL(u).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(45000);
                if (conn.getResponseCode() != 200) throw new Exception("HTTP " + conn.getResponseCode());
                JSONObject r = new JSONObject(readHttpBody(conn));
                JSONObject d = r.optJSONObject("data");
                org.json.JSONArray arr = d != null ? d.optJSONArray("items") : null;
                final List<JSONObject> items = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length() && i < 25; i++) {
                        JSONObject it = arr.optJSONObject(i);
                        if (it != null) items.add(it);
                    }
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (loading != null) {
                        if (!loading.isShowing()) return;
                        loading.leaving = true;
                        loading.dismiss();
                        showSubSearchResultsTv(items, qEp);
                        return;
                    }
                    if (items.isEmpty()) {
                        Toast.makeText(this, "Belum ada subtitle Bahasa Indonesia untuk episode ini di AnimeTosho maupun OpenSubtitles", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String[] labels = new String[items.size()];
                    for (int i = 0; i < items.size(); i++) {
                        JSONObject it = items.get(i);
                        String prov = it.optString("source", it.optString("id", "").startsWith("at_") ? "AnimeTosho" : "OpenSubtitles");
                        int dl = it.optInt("downloads", 0);
                        labels[i] = "[" + prov + "] " + it.optString("filename", "Subtitle #" + it.optString("file_id"))
                                + (dl > 0 ? "  (" + dl + "×)" : "");
                    }
                    AlertDialog.Builder b = new AlertDialog.Builder(this, dialogTheme());
                    b.setTitle("Subtitle Bahasa Indonesia · Episode " + qEp);
                    b.setItems(labels, (dialog, which) -> {
                        if (which >= 0 && which < items.size()) {
                            mergeOpenSubtitleRelease(items.get(which));
                        }
                    });
                    b.setNegativeButton("Tutup", (dialog, which) -> dialog.dismiss());
                    b.setOnDismissListener(dialog -> {
                        if (playerView != null) {
                            playerView.showController();
                            if (btnExoSub != null && btnExoSub.getVisibility() == View.VISIBLE) {
                                btnExoSub.requestFocus();
                            }
                        }
                    });
                    TvFocusHelper.applyDialogTvFocus(b.show());
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (loading == null) Toast.makeText(this, "Gagal mencari subtitle: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    if (loading != null && loading.isShowing()) {
                        // TV: tampilkan keadaan kosong (Pakai AI Fansub / URL / Cari lagi), bukan menutup sheet.
                        loading.leaving = true;
                        loading.dismiss();
                        if (!isFinishing() && !isDestroyed()) showSubSearchResultsTv(new ArrayList<>(), qEp, String.valueOf(e.getMessage()));
                    }
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private void mergeOpenSubtitleRelease(JSONObject item) {
        String prov = item.optString("source", item.optString("id", "").startsWith("at_") ? "AnimeTosho" : "OpenSubtitles");
        Toast.makeText(this, "Mengunduh & merge subtitle " + prov + "...", Toast.LENGTH_SHORT).show();
        final String baseSub = enSourceSubUrl != null && !enSourceSubUrl.contains("/api/player/sub_custom") ? enSourceSubUrl : "";
        final String ref = streamReferer != null ? streamReferer : "";
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                JSONObject body = new JSONObject();
                body.put("file_id", item.optString("file_id", ""));
                body.put("os_url", item.optString("url", ""));
                body.put("backup_url", item.optString("backup_url", ""));
                body.put("filename", item.optString("filename", ""));
                body.put("source", prov);
                body.put("cand_lang", "id");
                body.put("lang", "id");
                body.put("base_sub_url", baseSub);
                body.put("referer", ref);
                body.put("merge_mode", "hybrid");

                conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/player/sub_opensubtitles_merge").openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(80000);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                if (conn.getResponseCode() != 200) throw new Exception("HTTP " + conn.getResponseCode());
                JSONObject r = new JSONObject(readHttpBody(conn));
                if (!r.optBoolean("success", false)) {
                    String err = r.optString("error", "Gagal merge");
                    runOnUiThread(() -> Toast.makeText(this, err, Toast.LENGTH_LONG).show());
                    return;
                }
                JSONObject d = r.optJSONObject("data");
                if (d == null) return;
                final String subFullUrl = "http://127.0.0.1:8767" + d.optString("url", "");
                final String label = d.optString("label", prov);
                final int cuesCount = d.optInt("cues_count", 0);
                JSONObject st = d.optJSONObject("stats");
                final double offset = st != null ? st.optDouble("offset", 0.0) : 0.0;
                final int gaps = st != null ? st.optInt("gap_filled", 0) : 0;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    customSubtitleName = label;
                    customSubtitleUrl = subFullUrl;
                    activeSubUrl = subFullUrl;
                    activeSubLang = "custom";
                    activeEngine = "raw";
                    subEnabled = true;
                    applySubtitleSelection();
                    Toast.makeText(this, "Subtitle " + prov + " dimuat: " + cuesCount + " baris (offset "
                            + String.format(java.util.Locale.US, "%.1f", offset) + "s, " + gaps + " sign/OP/ED dari bawaan)", Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Gagal merge subtitle: " + e.getMessage(), Toast.LENGTH_LONG).show());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private void showCustomSubtitleUrlDialog() {
        if (TvFocusHelper.isTv(this)) { showCustomSubtitleUrlDialogTv(); return; }
        AlertDialog.Builder b = new AlertDialog.Builder(this, dialogTheme());
        b.setTitle("Masukkan URL Subtitle");
        final EditText input = new EditText(this);
        input.setHint("https://example.com/sub.vtt atau .srt");
        input.setTextColor(0xFFFFFFFF);
        input.setHintTextColor(0xFF888888);
        input.setSingleLine(true);
        input.setPadding(40, 30, 40, 30);
        b.setView(input);

        b.setPositiveButton("Muat", (dialog, which) -> {
            String url = input.getText().toString().trim();
            if (url.isEmpty()) {
                Toast.makeText(this, "URL subtitle tidak boleh kosong", Toast.LENGTH_SHORT).show();
                return;
            }
            loadCustomSubtitleFromUrl(url);
        });
        b.setNegativeButton("Batal", (dialog, which) -> dialog.dismiss());
        AlertDialog dialog = b.create();
        dialog.setOnDismissListener(d -> restoreSubPickerTvFocus());
        TvFocusHelper.applyCustomDialogTvFocus(dialog);
        dialog.show();
    }

    private void loadCustomSubtitleFromUrl(String url) {
        Toast.makeText(this, "Mengunduh subtitle dari URL...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL u = new URL("http://127.0.0.1:8767/api/player/sub_custom");
                conn = (HttpURLConnection) u.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                JSONObject json = new JSONObject();
                json.put("url", url);
                json.put("filename", "Kustom URL");
                byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                }
                int respCode = conn.getResponseCode();
                if (respCode == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder resp = new StringBuilder();
                    String l;
                    while ((l = br.readLine()) != null) resp.append(l);
                    br.close();
                    JSONObject r = new JSONObject(resp.toString());
                    if (r.optBoolean("success", false)) {
                        JSONObject d = r.optJSONObject("data");
                        if (d != null) {
                            String relUrl = d.optString("url", "");
                            String subFullUrl = "http://127.0.0.1:8767" + relUrl;
                            runOnUiThread(() -> {
                                customSubtitleName = "URL: " + (url.length() > 30 ? url.substring(0, 27) + "..." : url);
                                customSubtitleUrl = subFullUrl;
                                activeSubUrl = subFullUrl;
                                enSourceSubUrl = subFullUrl;
                                activeSubLang = "custom";
                                activeEngine = "raw";
                                subEnabled = true;
                                applySubtitleSelection();
                                Toast.makeText(this, "Subtitle dari URL berhasil diaktifkan", Toast.LENGTH_SHORT).show();
                            });
                            return;
                        }
                    }
                    String err = r.optString("error", "Format tidak valid");
                    runOnUiThread(() -> Toast.makeText(this, "Gagal memuat subtitle: " + err, Toast.LENGTH_LONG).show());
                } else {
                    runOnUiThread(() -> Toast.makeText(this, "Server error: HTTP " + respCode, Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Koneksi gagal: " + e.getMessage(), Toast.LENGTH_LONG).show());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private void applySubtitleStyle() {
        if (tvSubtitles == null) return;
        SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
        boolean isTv = TvFocusHelper.isTv(this);
        String pos = sp.getString("sub_pos", "low");
        String bg = sp.getString("sub_bg", "subtle");
        boolean isTablet = TabletUi.is(this);
        String defaultSize = isTv || isTablet ? "large" : "medium";
        String size = sp.getString("sub_size", defaultSize);
        String wrapMode = sp.getString("sub_wrap", "compact");

        // 1. Margin Bawah (Posisi)
        int marginDp = 22; // Default 22dp: Rendah & pas di batas bawah layar
        if (isTv || isTablet) {
            // Nilai Figma TV dan tablet: Sangat bawah 10, Bawah 22, Sedang 40, Tinggi 58.
            if ("lowest".equals(pos)) marginDp = 10;
            else if ("mid".equals(pos)) marginDp = 40;
            else if ("high".equals(pos)) marginDp = 58;
        } else if ("mid".equals(pos)) marginDp = 36;
        else if ("high".equals(pos)) marginDp = 54;

        int marginPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, marginDp, getResources().getDisplayMetrics());
        ViewGroup.LayoutParams rawLp = tvSubtitles.getLayoutParams();
        if (rawLp instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) rawLp).bottomMargin = marginPx;
            tvSubtitles.setLayoutParams(rawLp);
        }

        // 2. Batasan Lebar Maksimal & Tumpukan 2-3 Baris Seimbang (Balanced Multi-Line Wrapping)
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        boolean isLandscape = isTv || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int maxSubWidthPx;
        if (!isLandscape) {
            // Mode Portrait HP: 92% lebar layar agar nyaman
            maxSubWidthPx = (int) (screenWidth * 0.92f);
        } else if (isTv) {
            // Figma TV "Lebar & tumpukan": lebar maksimal 60/75/90% layar.
            maxSubWidthPx = (int) (screenWidth * tvSubWidthFraction(subWidthKey(sp)));
        } else {
            // Mode Landscape HP / Tablet (Miring)
            if ("wide".equals(wrapMode)) {
                maxSubWidthPx = (int) (screenWidth * 0.90f);
            } else if ("medium".equals(wrapMode)) {
                maxSubWidthPx = Math.min((int) (screenWidth * 0.82f), dpToPx(720));
            } else {
                // Default compact: ~70% layar HP, maks 560dp agar tidak membentang 1 baris sangat panjang
                maxSubWidthPx = Math.min((int) (screenWidth * 0.70f), dpToPx(560));
            }
        }
        subMaxLines = isTv ? subLinesValue(sp) : 0;
        subBaseWidthPx = maxSubWidthPx;
        subWideWidthPx = (int) (screenWidth * 0.92f);
        if (tabletStyle != null) {
            // Panel gaya di tablet: contoh subtitle berada di tengah area video yang tidak tertutup.
            int sheetPx = dpToPx(TabletPlayer.StylePanel.WIDTH_DP);
            subBaseWidthPx = Math.min(subBaseWidthPx, screenWidth - sheetPx - dpToPx(48));
            tvSubtitles.setTranslationX(-sheetPx / 2f);
        } else if (isTv && subPreviewOwner != null) {
            // Pratinjau: sheet menutup sisi kanan, jadi subtitle digeser ke area kiri yang masih terlihat.
            int sheetPx = dpToPx(380 + 28);
            int free = Math.max(dpToPx(240), screenWidth - sheetPx - dpToPx(48));
            subBaseWidthPx = Math.min(subBaseWidthPx, free);
            subWideWidthPx = Math.min(subWideWidthPx, free);
            tvSubtitles.setTranslationX(-sheetPx / 2f);
        } else {
            tvSubtitles.setTranslationX(0f);
        }
        tvSubtitles.setMaxWidth(subBaseWidthPx);
        if (isTv && !subLinesListenerSet) {
            subLinesListenerSet = true;
            tvSubtitles.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fitSubtitleLines());
        }

        // Aktifkan balanced line-breaking bawaan Android (API 23+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            tvSubtitles.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
            tvSubtitles.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        }

        // 3. Ukuran Font & Spasi Baris Dinamis (Adaptif Android TV vs Mobile)
        float sizeSp;
        if (isTv) {
            // Ukuran dibaca dari jarak sofa: sengaja lebih besar daripada Figma (14–22sp terlalu kecil di TV).
            if ("small".equals(size)) sizeSp = 18f;
            else if ("medium".equals(size)) sizeSp = 22f;
            else if ("large".equals(size)) sizeSp = 26f; // Standar TV
            else if ("xlarge".equals(size)) sizeSp = 30f;
            else if ("xxlarge".equals(size)) sizeSp = 34f;
            else if ("jumbo".equals(size)) sizeSp = 38f;
            else if ("max".equals(size)) sizeSp = 42f;
            else sizeSp = 26f;
        } else if (isTablet) {
            sizeSp = TabletPlayer.StylePanel.sizeSp(size);
        } else {
            if ("small".equals(size)) sizeSp = 14f;
            else if ("medium".equals(size)) sizeSp = 17f; // Standar HP
            else if ("large".equals(size)) sizeSp = 21f;
            else if ("xlarge".equals(size)) sizeSp = 25f;
            else if ("xxlarge".equals(size)) sizeSp = 29f;
            else if ("jumbo".equals(size)) sizeSp = 33f;
            else if ("max".equals(size)) sizeSp = 36f;
            else sizeSp = 17f;
        }
        tvSubtitles.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        // Spasi baris proporsional agar kalimat multi-baris berukuran besar tidak tumpang tindih
        tvSubtitles.setLineSpacing(0f, isTv ? 1.25f : 1.15f);

        // 4. Latar Belakang & Shadow
        GradientDrawable gd = new GradientDrawable();
        int cornerPx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, isTv ? 8 : 6, getResources().getDisplayMetrics());
        gd.setCornerRadius(cornerPx);

        if ("transparent".equals(bg)) {
            // Tanpa box background sama sekali, teks tebal dengan shadow tajam (gaya fansub modern)
            tvSubtitles.setBackground(null);
            tvSubtitles.setShadowLayer(isTv ? 8f : 6f, 2f, 2f, 0xFF000000);
        } else {
            int bgColor = 0x4D000000; // 30% alpha (samar & lembut, tidak pekat)
            if (isTv || isTablet) {
                // Figma TV dan tablet: Tipis 15%, Transparan sedang 30%, Gelap 70% (Sedang 55% lama ikut Gelap).
                if ("thin".equals(bg)) bgColor = 0x26000000;
                else if ("dark".equals(bg) || "medium".equals(bg)) bgColor = 0xB3000000;
            } else if ("medium".equals(bg)) bgColor = 0x8C000000; // 55%
            else if ("dark".equals(bg)) bgColor = 0xCC000000; // 80% pekat
            gd.setColor(bgColor);
            tvSubtitles.setBackground(gd);
            tvSubtitles.setShadowLayer(isTv ? 6f : 4f, 1.5f, 1.5f, 0xFF000000);
        }
    }

    private int subMaxLines, subBaseWidthPx, subWideWidthPx;
    private boolean subLinesListenerSet;

    /** "narrow" | "medium" | "wide"; dimigrasi dari sub_wrap lama bila belum ada. */
    private static String subWidthKey(SharedPreferences sp) {
        String w = sp.getString("sub_width", null);
        if (w != null) return w;
        return "wide".equals(sp.getString("sub_wrap", "compact")) ? "wide" : "medium";
    }

    private static float tvSubWidthFraction(String key) {
        if ("narrow".equals(key)) return 0.60f;
        if ("wide".equals(key)) return 0.90f;
        return 0.75f;
    }

    private static int subLinesValue(SharedPreferences sp) {
        return sp.getInt("sub_lines", 2) >= 3 ? 3 : 2;
    }

    /**
     * Batas jumlah baris (TV): bila teks butuh lebih banyak baris dari batas pada lebar pilihan,
     * lebar dinaikkan sampai ~92% layar agar baris panjang dipecah ulang, bukan dipotong.
     */
    private void fitSubtitleLines() {
        if (tvSubtitles == null || subMaxLines <= 0 || subBaseWidthPx <= 0) return;
        CharSequence t = tvSubtitles.getText();
        int target = subBaseWidthPx;
        if (t != null && t.length() > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int inner = subBaseWidthPx - tvSubtitles.getTotalPaddingLeft() - tvSubtitles.getTotalPaddingRight();
            if (inner > 0) {
                android.text.StaticLayout lay = android.text.StaticLayout.Builder
                        .obtain(t, 0, t.length(), tvSubtitles.getPaint(), inner)
                        .setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED)
                        .build();
                if (lay.getLineCount() > subMaxLines) target = Math.max(subBaseWidthPx, subWideWidthPx);
            }
        }
        if (tvSubtitles.getMaxWidth() != target) {
            final int w = target;
            tvSubtitles.post(() -> tvSubtitles.setMaxWidth(w));
        }
    }

    private void showSubtitleStyleDialog() {
        if (TvFocusHelper.isTv(this)) { showSubtitleStyleSheetTv(); return; }
        if (TabletUi.is(this)) { showTabletStyle(); return; }
        AlertDialog.Builder builder = new AlertDialog.Builder(this, dialogTheme());
        builder.setTitle("Pengaturan Tampilan Subtitle");

        SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
        boolean isTv = TvFocusHelper.isTv(this);
        String curPos = sp.getString("sub_pos", "low");
        String curBg = sp.getString("sub_bg", "subtle");
        String defaultSize = isTv ? "large" : "medium";
        String curSize = sp.getString("sub_size", defaultSize);
        String curWrap = sp.getString("sub_wrap", "compact");

        String posLabel = "low".equals(curPos) ? "Bawah (22dp) [Pas]" : ("mid".equals(curPos) ? "Sedang (36dp)" : "Tinggi (54dp)");
        String bgLabel = "transparent".equals(curBg) ? "Transparan (Tanpa Box)" : ("subtle".equals(curBg) ? "Samar / Lembut (30%)" : ("medium".equals(curBg) ? "Sedang (55%)" : "Pekat (80%)"));
        String wrapLabel = "wide".equals(curWrap) ? "Lebar Penuh (1 Baris Panjang)" : ("medium".equals(curWrap) ? "Sedang (~80% Layar)" : "Kompak (2-3 Tumpuk Seimbang) [Rekomendasi]");

        String sizeLabel;
        if (isTv) {
            if ("small".equals(curSize)) sizeLabel = "Kecil (18sp)";
            else if ("medium".equals(curSize)) sizeLabel = "Sedang (22sp)";
            else if ("large".equals(curSize)) sizeLabel = "Besar (26sp) [Standar TV]";
            else if ("xlarge".equals(curSize)) sizeLabel = "Sangat Besar (30sp)";
            else if ("xxlarge".equals(curSize)) sizeLabel = "Ekstra Besar (34sp) [Jarak Jauh]";
            else if ("jumbo".equals(curSize)) sizeLabel = "Jumbo (38sp) [Layar Besar]";
            else if ("max".equals(curSize)) sizeLabel = "Maksimal (42sp)";
            else sizeLabel = "Besar (26sp)";
        } else {
            if ("small".equals(curSize)) sizeLabel = "Kecil (14sp)";
            else if ("medium".equals(curSize)) sizeLabel = "Sedang (17sp) [Standar HP]";
            else if ("large".equals(curSize)) sizeLabel = "Besar (21sp)";
            else if ("xlarge".equals(curSize)) sizeLabel = "Sangat Besar (25sp)";
            else if ("xxlarge".equals(curSize)) sizeLabel = "Ekstra Besar (29sp)";
            else if ("jumbo".equals(curSize)) sizeLabel = "Jumbo (33sp)";
            else if ("max".equals(curSize)) sizeLabel = "Maksimal (36sp)";
            else sizeLabel = "Sedang (17sp)";
        }

        String offsetLabel = subtitleOffsetMs == 0L ? "0.0s (Normal)" : String.format(java.util.Locale.US, "%+.2fs", subtitleOffsetMs / 1000.0).replaceAll("0+s$", "s").replace(".s", ".0s");

        String[] menu = new String[]{
                "Posisi Subtitle: " + posLabel,
                "Latar Belakang: " + bgLabel,
                "Ukuran Huruf: " + sizeLabel,
                "Lebar / Tumpukan: " + wrapLabel,
                "Sinkronisasi Waktu (Offset): " + offsetLabel,
                "Reset ke Default"
        };

        builder.setItems(menu, (dialog, which) -> {
            if (which < 5) {
                isNavigatingToSubDialog = true;
            }
            if (which == 0) {
                showPositionPicker(sp);
            } else if (which == 1) {
                showBackgroundPicker(sp);
            } else if (which == 2) {
                showSizePicker(sp);
            } else if (which == 3) {
                showWrapPicker(sp);
            } else if (which == 4) {
                showSubtitleOffsetPicker();
            } else if (which == 5) {
                subtitleOffsetMs = 0L;
                sp.edit().putString("sub_pos", "low").putString("sub_bg", "subtle").putString("sub_size", defaultSize).putString("sub_wrap", "compact").apply();
                applySubtitleStyle();
                updateSubStatusText(true);
                subtitleSyncRunnable.run();
                Toast.makeText(this, "Tampilan & offset subtitle direset ke default", Toast.LENGTH_SHORT).show();
            }
        });

        builder.setNegativeButton("Tutup", (dialog, which) -> dialog.dismiss());
        builder.setOnDismissListener(dialog -> {
            if (isNavigatingToSubDialog) {
                isNavigatingToSubDialog = false;
                return;
            }
            if (playerView != null) {
                playerView.showController();
                if (btnSubStyle != null && btnSubStyle.isShown()) {
                    btnSubStyle.requestFocus();
                } else if (btnExoSettings != null && btnExoSettings.getVisibility() == View.VISIBLE) {
                    btnExoSettings.requestFocus();
                }
            }
        });
        TvFocusHelper.applyDialogTvFocus(builder.show());
    }

    private void showPlayerAiSettingsDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_ai_settings);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int width = TvFocusHelper.isTv(this)
                    ? Math.min((int) (getResources().getDisplayMetrics().density * 700), (int) (getResources().getDisplayMetrics().widthPixels * 0.85f))
                    : TabletUi.is(this) ? TabletUi.px(this, 560) : ViewGroup.LayoutParams.MATCH_PARENT;
            dialog.getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        TextView tvKey = dialog.findViewById(R.id.tv_ai_status_key);
        TextView tvModel = dialog.findViewById(R.id.tv_ai_status_model);
        TextView tvUrl = dialog.findViewById(R.id.tv_ai_status_url);
        EditText etKey = dialog.findViewById(R.id.et_ai_apikey);
        EditText etModel = dialog.findViewById(R.id.et_ai_model);
        EditText etUrl = dialog.findViewById(R.id.et_ai_apiurl);
        EditText etPrompt = dialog.findViewById(R.id.et_ai_custom_prompt);

        Button btnClose = dialog.findViewById(R.id.btn_close_ai_dialog);
        Button btnSave = dialog.findViewById(R.id.btn_ai_save);
        Button btnReset = dialog.findViewById(R.id.btn_ai_reset_key);
        Button btnLogs = dialog.findViewById(R.id.btn_ai_view_logs);

        Button btnPresetGemini = dialog.findViewById(R.id.btn_preset_gemini);
        Button btnPresetGroq = dialog.findViewById(R.id.btn_preset_groq);
        Button btnPresetOpenRouter = dialog.findViewById(R.id.btn_preset_openrouter);
        Button btnPresetCerebras = dialog.findViewById(R.id.btn_preset_cerebras);

        Button btnPromptCasual = dialog.findViewById(R.id.btn_prompt_preset_casual);
        Button btnPromptFormal = dialog.findViewById(R.id.btn_prompt_preset_formal);
        Button btnPromptWibu = dialog.findViewById(R.id.btn_prompt_preset_wibu);
        Button btnPromptReset = dialog.findViewById(R.id.btn_prompt_preset_reset);

        btnClose.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> restoreSubPickerTvFocus());

        etKey.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String k = s.toString().trim();
                if (k.startsWith("gsk_")) {
                    etModel.setText("llama-3.3-70b-versatile");
                    etUrl.setText("https://api.groq.com/openai/v1");
                } else if (k.startsWith("AQ.") || k.startsWith("AIza") || k.startsWith("AQ")) {
                    etModel.setText("gemini-3.1-flash-lite");
                    etUrl.setText("https://generativelanguage.googleapis.com/v1beta/openai");
                } else if (k.startsWith("sk-or-")) {
                    etModel.setText("google/gemini-2.0-flash-exp:free");
                    etUrl.setText("https://openrouter.ai/api/v1");
                } else if (k.startsWith("csk-")) {
                    etModel.setText("llama3.3-70b");
                    etUrl.setText("https://api.cerebras.ai/v1");
                } else if (k.startsWith("sk-") || k.startsWith("sk_")) {
                    etModel.setText("gpt-4o-mini");
                    etUrl.setText("https://api.openai.com/v1");
                }
            }
            @Override
            public void afterTextChanged(Editable s) {}
        });

        if (btnLogs != null) {
            btnLogs.setVisibility(View.GONE);
        }

        btnPresetGemini.setOnClickListener(v -> {
            etModel.setText("gemini-3.1-flash-lite");
            etUrl.setText("https://generativelanguage.googleapis.com/v1beta/openai");
            Toast.makeText(this, "Preset Google Gemini dipilih (gemini-3.1-flash-lite)", Toast.LENGTH_SHORT).show();
        });

        btnPresetGroq.setOnClickListener(v -> {
            etModel.setText("llama-3.3-70b-versatile");
            etUrl.setText("https://api.groq.com/openai/v1");
            Toast.makeText(this, "Preset Groq Cloud dipilih (llama-3.3-70b)", Toast.LENGTH_SHORT).show();
        });

        if (btnPresetOpenRouter != null) {
            btnPresetOpenRouter.setOnClickListener(v -> {
                etModel.setText("google/gemini-2.0-flash-exp:free");
                etUrl.setText("https://openrouter.ai/api/v1");
                Toast.makeText(this, "Preset OpenRouter Free dipilih (gemini-2.0-flash-exp:free)", Toast.LENGTH_SHORT).show();
            });
            TvFocusHelper.attachFocusScale(btnPresetOpenRouter, 1.05f, 4f);
        }

        if (btnPresetCerebras != null) {
            btnPresetCerebras.setOnClickListener(v -> {
                etModel.setText("llama3.3-70b");
                etUrl.setText("https://api.cerebras.ai/v1");
                Toast.makeText(this, "Preset Cerebras Fast dipilih (llama3.3-70b)", Toast.LENGTH_SHORT).show();
            });
            TvFocusHelper.attachFocusScale(btnPresetCerebras, 1.05f, 4f);
        }

        if (btnPromptCasual != null) {
            btnPromptCasual.setOnClickListener(v -> {
                if (etPrompt != null) etPrompt.setText("Gaya bahasa santai & casual anak muda (gunakan aku-kamu / gue-lu secara luwes sesuai karakter). Pertahankan istilah anime populer.");
            });
        }
        if (btnPromptFormal != null) {
            btnPromptFormal.setOnClickListener(v -> {
                if (etPrompt != null) etPrompt.setText("Gunakan bahasa Indonesia baku, sopan, dan terstruktur baik. Hindari bahasa gaul/slang.");
            });
        }
        if (btnPromptWibu != null) {
            btnPromptWibu.setOnClickListener(v -> {
                if (etPrompt != null) etPrompt.setText("Pertahankan honorifik bahasa Jepang (-san, -kun, -chan, Senpai, Sensei, Sama), nama jurus/sihir, dan istilah anime tanpa diterjemahkan.");
            });
        }
        if (btnPromptReset != null) {
            btnPromptReset.setOnClickListener(v -> {
                if (etPrompt != null) etPrompt.setText("");
            });
        }

        if (etPrompt != null) {
            etPrompt.setOnTouchListener((v, event) -> {
                v.getParent().requestDisallowInterceptTouchEvent(true);
                if ((event.getAction() & android.view.MotionEvent.ACTION_MASK) == android.view.MotionEvent.ACTION_UP) {
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            });
            TvFocusHelper.attachFocusScale(etPrompt, 1.02f, 4f);
        }

        btnReset.setOnClickListener(v -> {
            new Thread(() -> {
                try {
                    JSONObject body = new JSONObject();
                    body.put("translate_apikey", "");
                    applyAiConfig(postAiSettings(body));
                    runOnUiThread(() -> {
                        etKey.setText("");
                        tvKey.setText("API Key : (Belum disetel)");
                        Toast.makeText(this, "API Key AI dihapus", Toast.LENGTH_SHORT).show();
                    });
                } catch (Exception ignored) {}
            }).start();
        });

        btnSave.setOnClickListener(v -> {
            String newKey = etKey.getText().toString().trim();
            String newModel = etModel.getText().toString().trim();
            String newUrl = etUrl.getText().toString().trim();
            String newPrompt = etPrompt != null ? etPrompt.getText().toString().trim() : "";

            JSONObject payload = new JSONObject();
            try {
                if (!newKey.isEmpty()) payload.put("translate_apikey", newKey);
                if (!newModel.isEmpty()) payload.put("translate_model", newModel);
                if (!newUrl.isEmpty()) payload.put("translate_apiurl", newUrl);
                payload.put("translate_custom_prompt", newPrompt);
            } catch (Exception ignored) {}

            new Thread(() -> {
                try {
                    // Kolom key di dialog sengaja kosong (key asli tidak dikirim balik), jadi status
                    // "siap" diambil dari respons backend, bukan dari isi kolom.
                    applyAiConfig(postAiSettings(payload));
                    runOnUiThread(() -> {
                        Toast.makeText(this, "Pengaturan AI Fansub disimpan!", Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                        if (subEnabled && "ai".equals(activeEngine)) {
                            applySubtitleSelection(true);
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(this, "Gagal menyimpan: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                }
            }).start();
        });

        // Fetch current settings
        new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/settings").openConnection();
                conn.setConnectTimeout(3000);
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
                r.close();

                JSONObject res = new JSONObject(sb.toString());
                JSONObject d = res.optJSONObject("data");
                if (d == null) d = res;
                String k = d.optString("translate_apikey", "");
                String m = d.optString("translate_model", "gemini-3.1-flash-lite");
                String u = d.optString("translate_apiurl", "https://generativelanguage.googleapis.com/v1beta/openai");
                String p = d.optString("translate_custom_prompt", "");

                runOnUiThread(() -> {
                    String masked = k.isEmpty() ? "(Belum disetel)" : (k.length() <= 10 ? "****" : k.substring(0, Math.min(8, k.length())) + "..." + k.substring(Math.max(0, k.length() - 4)));
                    tvKey.setText("API Key : " + masked);
                    tvModel.setText("Model   : " + m);
                    tvUrl.setText("API URL : " + u);
                    etModel.setText(m);
                    etUrl.setText(u);
                    if (etPrompt != null) etPrompt.setText(p);
                });
            } catch (Exception ignored) {}
        }).start();

        TvFocusHelper.attachFocusScale(btnClose, 1.1f, 4f);
        TvFocusHelper.attachFocusScale(btnSave, 1.05f, 4f);
        TvFocusHelper.attachFocusScale(btnReset, 1.05f, 4f);
        TvFocusHelper.attachFocusScale(btnPresetGemini, 1.05f, 4f);
        TvFocusHelper.attachFocusScale(btnPresetGroq, 1.05f, 4f);
        if (btnPresetOpenRouter != null) TvFocusHelper.attachFocusScale(btnPresetOpenRouter, 1.05f, 4f);
        if (btnPresetCerebras != null) TvFocusHelper.attachFocusScale(btnPresetCerebras, 1.05f, 4f);
        if (btnPromptCasual != null) TvFocusHelper.attachFocusScale(btnPromptCasual, 1.05f, 4f);
        if (btnPromptFormal != null) TvFocusHelper.attachFocusScale(btnPromptFormal, 1.05f, 4f);
        if (btnPromptWibu != null) TvFocusHelper.attachFocusScale(btnPromptWibu, 1.05f, 4f);
        if (btnPromptReset != null) TvFocusHelper.attachFocusScale(btnPromptReset, 1.05f, 4f);

        dialog.setOnDismissListener(d -> restoreSubPickerTvFocus());
        TvFocusHelper.applyCustomDialogTvFocus(dialog);
        dialog.show();
    }

    private JSONObject postAiSettings(JSONObject payload) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/settings").openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setDoOutput(true);
        conn.setConnectTimeout(3000);
        byte[] bytes = payload.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try (java.io.OutputStream os = conn.getOutputStream()) {
            os.write(bytes);
        }
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        return sb.length() > 0 ? new JSONObject(sb.toString()) : new JSONObject();
    }

    /**
     * Fokus kembali ke tombol yang membuka sheet; cadangan: tombol pengaturan. Diminta langsung, lalu
     * sekali lagi saat jendela player menerima fokus jendela kembali (onWindowFocusChanged).
     */
    private void restoreSheetOpenerFocus() {
        View target = sheetOpener != null && sheetOpener.isAttachedToWindow() ? sheetOpener : btnExoSettings;
        android.util.Log.d(FOCUS_LOG, "sheet ditutup, kembali ke " + focusName(target) + " (pembuka=" + focusName(sheetOpener) + ")");
        sheetOpener = null;
        if (target == null) return;
        boolean ok = target.requestFocus();
        pendingFocusRestore = hasWindowFocus() && ok ? null : target;
    }

    /**
     * TV: tahan kontrol tetap tampil selama sheet terbuka. show_timeout player hanya 3 dtk, jadi tanpa
     * ini kontrol menghilang di belakang sheet (PlayerControlView jadi GONE), pil kehilangan fokus, dan
     * saat tampil lagi ExoPlayer memindahkan fokus ke tombol putar/jeda.
     */
    private void pinControllerForSheet() {
        if (playerView == null || pinnedControllerTimeoutMs >= 0) return;
        pinnedControllerTimeoutMs = playerView.getControllerShowTimeoutMs();
        playerView.setControllerShowTimeoutMs(0);
    }

    private void unpinControllerAfterSheet() {
        if (playerView == null || pinnedControllerTimeoutMs < 0) return;
        playerView.setControllerShowTimeoutMs(pinnedControllerTimeoutMs);
        pinnedControllerTimeoutMs = -1;
    }

    private void restoreSubPickerTvFocus() {
        isNavigatingToSubDialog = false;
        if (tabletStyle != null) { tabletStyle.refresh(); return; }
        tvSheetStack.clear();
        if (playerView != null && TvFocusHelper.isTv(this) && sheetOpener != null) {
            playerView.showController();
            restoreSheetOpenerFocus();
            return;
        }
        if (playerView != null) {
            playerView.showController();
            if (btnSubStyle != null && btnSubStyle.isShown()) {
                btnSubStyle.requestFocus();
            } else if (btnExoSub != null && btnExoSub.getVisibility() == View.VISIBLE) {
                btnExoSub.requestFocus();
            } else if (btnExoSettings != null && btnExoSettings.getVisibility() == View.VISIBLE) {
                btnExoSettings.requestFocus();
            }
        }
    }

    private void showPositionPicker(SharedPreferences sp) {
        String[] options = new String[]{
                "Bawah / Rendah (22dp) [Direkomendasikan]",
                "Sedang (36dp)",
                "Tinggi (54dp)"
        };
        String cur = sp.getString("sub_pos", "low");
        int checked = "high".equals(cur) ? 2 : ("mid".equals(cur) ? 1 : 0);

        TvFocusHelper.applyDialogTvFocus(new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Pilih Posisi Subtitle")
                .setSingleChoiceItems(options, checked, (dialog, which) -> {
                    String val = which == 2 ? "high" : (which == 1 ? "mid" : "low");
                    sp.edit().putString("sub_pos", val).apply();
                    applySubtitleStyle();
                    dialog.dismiss();
                    Toast.makeText(this, "Posisi subtitle disimpan", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Batal", null)
                .setOnDismissListener(d -> restoreSubPickerTvFocus())
                .show());
    }

    private void showSubtitleOffsetPicker() {
        if (TvFocusHelper.isTv(this)) { showSubtitleSyncSheetTv(); return; }
        final long[] offsetValuesMs = new long[]{
                -2000L, -1000L, -500L, -250L, 0L, 250L, 500L, 1000L, 2000L
        };
        final String[] options = new String[]{
                "Pilih baris yang sedang diucapkan\u2026",
                "-2.0s (Lebih Cepat 2 Detik)",
                "-1.0s (Lebih Cepat 1 Detik)",
                "-0.5s (Lebih Cepat 0.5 Detik)",
                "-0.25s (Lebih Cepat 0.25 Detik)",
                "0.0s (Normal / Default)",
                "+0.25s (Lebih Lambat 0.25 Detik)",
                "+0.5s (Lebih Lambat 0.5 Detik)",
                "+1.0s (Lebih Lambat 1 Detik)",
                "+2.0s (Lebih Lambat 2 Detik)"
        };
        int checked = -1;
        for (int i = 0; i < offsetValuesMs.length; i++) {
            if (offsetValuesMs[i] == subtitleOffsetMs) {
                checked = i + 1;
                break;
            }
        }
        // Posisi diambil saat menu dibuka, sebelum pengguna mulai memilih.
        final long anchorPos = player != null ? player.getCurrentPosition() : 0L;
        TvFocusHelper.applyDialogTvFocus(new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Sinkronisasi Waktu Subtitle (Offset)")
                .setSingleChoiceItems(options, checked, (dialog, which) -> {
                    if (which == 0) {
                        isNavigatingToSubDialog = true;
                        dialog.dismiss();
                        showSubtitleLineSync(anchorPos);
                        return;
                    }
                    int k = which - 1;
                    if (k >= 0 && k < offsetValuesMs.length) {
                        setSubtitleOffset(offsetValuesMs[k]);
                    }
                    dialog.dismiss();
                })
                .setNegativeButton("Batal", null)
                .setOnDismissListener(d -> {
                    if (isNavigatingToSubDialog) { isNavigatingToSubDialog = false; return; }
                    restoreSubPickerTvFocus();
                })
                .show());
    }

    private void setSubtitleOffset(long ms) {
        subtitleOffsetMs = ms;
        updateSubStatusText(true);
        subtitleSyncRunnable.run();
        String lbl = subtitleOffsetMs == 0L ? "0.0s (Normal)" : String.format(java.util.Locale.US, "%+.2fs", subtitleOffsetMs / 1000.0).replaceAll("0+s$", "s").replace(".s", ".0s");
        Toast.makeText(this, "Offset waktu subtitle: " + lbl, Toast.LENGTH_SHORT).show();
    }

    /**
     * Sinkron tekan-dialog: tampilkan baris subtitle di sekitar posisi saat menu dibuka. Baris yang
     * dipilih dianggap mulai diucapkan pada posisi itu, jadi offset = posisi - awal baris.
     * Video dijeda selama memilih dan diputar lagi sesudahnya.
     */
    private void showSubtitleLineSync(long anchorPos) {
        List<SubtitleCue> cues = currentCues;
        if (player == null || cues == null || cues.isEmpty()) {
            Toast.makeText(this, "Subtitle belum dimuat", Toast.LENGTH_SHORT).show();
            restoreSubPickerTvFocus();
            return;
        }
        final boolean wasPlaying = player.getPlayWhenReady();
        player.setPlayWhenReady(false);
        long adj = anchorPos - subtitleOffsetMs;
        final List<SubtitleCue> picks = new ArrayList<>();
        int nearest = 0;
        long bestGap = Long.MAX_VALUE;
        for (SubtitleCue c : cues) {
            if (c.startMs < adj - 60_000 || c.startMs > adj + 60_000) continue;
            if (c.text == null || c.text.trim().isEmpty()) continue;
            long gap = Math.abs(c.startMs - adj);
            if (gap < bestGap) { bestGap = gap; nearest = picks.size(); }
            picks.add(c);
            if (picks.size() >= 80) break;
        }
        if (picks.isEmpty()) {
            Toast.makeText(this, "Tidak ada baris subtitle di sekitar posisi ini", Toast.LENGTH_SHORT).show();
            if (wasPlaying) player.setPlayWhenReady(true);
            restoreSubPickerTvFocus();
            return;
        }
        String[] labels = new String[picks.size()];
        for (int i = 0; i < picks.size(); i++) {
            SubtitleCue c = picks.get(i);
            long sec = Math.max(0, c.startMs) / 1000;
            String t = c.text.replace('\n', ' ').replaceAll("\\s+", " ").trim();
            if (t.length() > 70) t = t.substring(0, 69) + "\u2026";
            labels[i] = String.format(java.util.Locale.US, "%02d:%02d  ", sec / 60, sec % 60) + t;
        }
        if (TvFocusHelper.isTv(this)) {
            List<SheetItem> items = new ArrayList<>();
            for (int i = 0; i < picks.size(); i++) {
                SubtitleCue c = picks.get(i);
                String t = c.text.replace('\n', ' ').replaceAll("\\s+", " ").trim();
                items.add(new SheetItem(t).sub(mmss(c.startMs)).subMono().focus(i == nearest).action(() -> {
                    long off = anchorPos - c.startMs;
                    setSubtitleOffset(Math.max(-300_000L, Math.min(300_000L, off)));
                }).thenBack());
            }
            TvSheet ts = showTvSheet("Baris mana yang baru diucapkan?", "Posisi video " + mmss(anchorPos) + " · pilih satu baris",
                    items, () -> showSubtitleLineSync(anchorPos), 420, new String[]{"OK", "Ini barisnya", "Back", "Batal"});
            ts.onClose = () -> { if (wasPlaying && player != null) player.setPlayWhenReady(true); };
            return;
        }
        TvFocusHelper.applyDialogTvFocus(new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Baris mana yang baru saja diucapkan?")
                .setSingleChoiceItems(labels, nearest, (dialog, which) -> {
                    long off = anchorPos - picks.get(which).startMs;
                    setSubtitleOffset(Math.max(-300_000L, Math.min(300_000L, off)));
                    dialog.dismiss();
                })
                .setNegativeButton("Batal", null)
                .setOnDismissListener(d -> {
                    if (wasPlaying && player != null) player.setPlayWhenReady(true);
                    restoreSubPickerTvFocus();
                })
                .show());
    }

    private void showBackgroundPicker(SharedPreferences sp) {
        String[] options = new String[]{
                "Transparan (Tanpa Box / Shadow Teks Bersih)",
                "Samar / Lembut (30% Alpha) [Direkomendasikan]",
                "Sedang (55% Alpha)",
                "Pekat (80% Alpha)"
        };
        String cur = sp.getString("sub_bg", "subtle");
        int checked = "transparent".equals(cur) ? 0 : ("medium".equals(cur) ? 2 : ("dark".equals(cur) ? 3 : 1));

        TvFocusHelper.applyDialogTvFocus(new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Pilih Latar Belakang Subtitle")
                .setSingleChoiceItems(options, checked, (dialog, which) -> {
                    String val = which == 0 ? "transparent" : (which == 2 ? "medium" : (which == 3 ? "dark" : "subtle"));
                    sp.edit().putString("sub_bg", val).apply();
                    applySubtitleStyle();
                    dialog.dismiss();
                    Toast.makeText(this, "Gaya latar subtitle disimpan", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Batal", null)
                .setOnDismissListener(d -> restoreSubPickerTvFocus())
                .show());
    }

    private void showSizePicker(SharedPreferences sp) {
        boolean isTv = TvFocusHelper.isTv(this);
        String defaultSize = isTv ? "large" : "medium";
        String cur = sp.getString("sub_size", defaultSize);

        String[] options;
        String[] values;

        if (isTv) {
            options = new String[]{
                    "Kecil (18sp)",
                    "Sedang (22sp)",
                    "Besar (26sp) [Standar TV]",
                    "Sangat Besar (30sp)",
                    "Ekstra Besar (34sp) [Jarak Jauh 3.5m+]",
                    "Jumbo (38sp) [Layar Besar 55\"-75\"]",
                    "Maksimal (42sp) [Visibilitas Tinggi]"
            };
            values = new String[]{"small", "medium", "large", "xlarge", "xxlarge", "jumbo", "max"};
        } else {
            options = new String[]{
                    "Kecil (14sp)",
                    "Sedang (17sp) [Standar HP]",
                    "Besar (21sp)",
                    "Sangat Besar (25sp)",
                    "Ekstra Besar (29sp)",
                    "Jumbo (33sp)",
                    "Maksimal (36sp)"
            };
            values = new String[]{"small", "medium", "large", "xlarge", "xxlarge", "jumbo", "max"};
        }

        int checked = 2; // Default "large" di TV
        if (!isTv) checked = 1; // Default "medium" di HP
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(cur)) {
                checked = i;
                break;
            }
        }

        final String[] finalValues = values;
        TvFocusHelper.applyDialogTvFocus(new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Pilih Ukuran Huruf Subtitle")
                .setSingleChoiceItems(options, checked, (dialog, which) -> {
                    String val = (which >= 0 && which < finalValues.length) ? finalValues[which] : defaultSize;
                    sp.edit().putString("sub_size", val).apply();
                    applySubtitleStyle();
                    dialog.dismiss();
                    Toast.makeText(this, "Ukuran subtitle disimpan", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Batal", null)
                .setOnDismissListener(d -> restoreSubPickerTvFocus())
                .show());
    }

    private void showWrapPicker(SharedPreferences sp) {
        String[] options = new String[]{
                "Kompak / Sinema (2-3 Tumpuk Seimbang) [Direkomendasikan]",
                "Sedang (~80% Layar)",
                "Lebar Penuh (Tanpa Batas / 1 Baris Panjang)"
        };
        String cur = sp.getString("sub_wrap", "compact");
        int checked = "wide".equals(cur) ? 2 : ("medium".equals(cur) ? 1 : 0);

        TvFocusHelper.applyDialogTvFocus(new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Pilih Lebar / Tumpukan Subtitle")
                .setSingleChoiceItems(options, checked, (dialog, which) -> {
                    String val = which == 2 ? "wide" : (which == 1 ? "medium" : "compact");
                    sp.edit().putString("sub_wrap", val).apply();
                    applySubtitleStyle();
                    dialog.dismiss();
                    Toast.makeText(this, "Format tumpukan subtitle disimpan", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Batal", null)
                .setOnDismissListener(d -> restoreSubPickerTvFocus())
                .show());
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (isPipSupported() && player != null && player.isPlaying()) {
            enterPipMode();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        if (isInPictureInPictureMode) {
            inForeground = true;
            closeTabletStyle();
            hideEpisodeStrip();
            if (playerView != null) {
                playerView.hideController();
                playerView.setUseController(false);
            }
            if (layoutTopBar != null) layoutTopBar.setVisibility(View.GONE);
            if (layoutPortraitBottom != null) layoutPortraitBottom.setVisibility(View.GONE);
            if (btnScreenLock != null) btnScreenLock.setVisibility(View.GONE);
            if (btnScreenUnlock != null) btnScreenUnlock.setVisibility(View.GONE);
            if (btnSkipOpEd != null) btnSkipOpEd.setVisibility(View.GONE);
            if (hudOsd != null) hudOsd.setVisibility(View.GONE);
            if (hudHoldSpeed != null) hudHoldSpeed.setVisibility(View.GONE);

            if (tvSubtitles != null) {
                tvSubtitles.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tvSubtitles.getLayoutParams();
                if (lp != null) {
                    lp.bottomMargin = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 4, getResources().getDisplayMetrics());
                    tvSubtitles.setLayoutParams(lp);
                }
                int padX = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 6, getResources().getDisplayMetrics());
                int padY = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 2, getResources().getDisplayMetrics());
                tvSubtitles.setPadding(padX, padY, padX, padY);
            }
        } else {
            // Deteksi apakah pengguna memperbesar kembali ke layar penuh vs menutup/membuang jendela PiP
            boolean isRestored = !isFinishing();
            if (!isRestored) {
                // Jendela PiP ditutup oleh pengguna (tombol X atau swipe-dismiss)
                isVideoPlaying = false;
                recordWatchProgress(true);
                if (player != null) {
                    player.pause();
                }
                finish();
                return;
            }

            if (playerView != null) {
                playerView.setUseController(true);
            }
            applySubtitleStyle();

            int orientation = getResources().getConfiguration().orientation;
            if (orientation == Configuration.ORIENTATION_PORTRAIT) {
                if (layoutPortraitBottom != null) {
                    layoutPortraitBottom.setVisibility(View.VISIBLE);
                }
            }
            applySystemUiVisibility();
            updatePipParams();
        }
    }

    /** Pemutar lama masih hidup bila sedang di jendela kecil (PiP) atau baru tertutup pemutar ini. */
    private void closePreviousPlayer() {
        PlayerActivity old = current.get();
        current = new java.lang.ref.WeakReference<>(this);
        if (old == null || old.isDestroyed()) return;
        old.inForeground = false;
        old.recordWatchProgress(true);
        if (old.player != null) old.player.pause();
        old.finish();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode()) {
            return;
        }
        inForeground = false;
        if (isHoldingSpeed) stopHoldingSpeed();
        if (isHoldingRewind) stopHoldingRewind();
        isVideoPlaying = false;
        recordWatchProgress(true);
        if (player != null) player.pause();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hapticGenerator instanceof HapticGenerator) {
            HapticGeneratorHelper.setEnabled((HapticGenerator) hapticGenerator, false);
        }
        handler.removeCallbacks(subtitleSyncRunnable);
        handler.removeCallbacks(preResolveRunnable);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // onStop dipanggil saat jendela PiP ditutup atau layar dimatikan.
        // Hentikan pemutaran secara mutlak tanpa early-return isInPictureInPictureMode!
        inForeground = false;
        isVideoPlaying = false;
        recordWatchProgress(true);
        if (player != null) {
            player.pause();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode()) {
            finish();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hapticGenerator instanceof HapticGenerator) {
            HapticGeneratorHelper.setEnabled((HapticGenerator) hapticGenerator, false);
        }
        handler.removeCallbacks(subtitleSyncRunnable);
        handler.removeCallbacks(preResolveRunnable);
    }

    @Override
    protected void onResume() {
        super.onResume();
        inForeground = true;
        if (playOnResume && player != null) {
            playOnResume = false;
            player.play();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode()) {
            return;
        }
        applySystemUiVisibility();
        // Setelan AI bisa berubah di luar player (Pengaturan AI Fansub di beranda, sinkron akun).
        checkAiConfig();
        SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", MODE_PRIVATE);
        isGeneralHapticEnabled = !TvFocusHelper.isTv(this) && sp.getBoolean("pref_general_haptic", sp.getBoolean("pref_haptic", true));
        isHapticEnabled = isGeneralHapticEnabled;
        isSceneHapticEnabled = !TvFocusHelper.isTv(this) && sp.getBoolean("pref_scene_haptic", false);
        updateHapticGeneratorState();
        if (player != null && player.isPlaying()) {
            handler.removeCallbacks(subtitleSyncRunnable);
            handler.post(subtitleSyncRunnable);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(clockRunnable);
        handler.removeCallbacks(pauseOverlayRunnable);
        handler.removeCallbacks(upNextTick);
        isVideoPlaying = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backInvokedCallback != null) {
            try {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backInvokedCallback);
            } catch (Throwable ignored) {}
            backInvokedCallback = null;
        }
        if (pipReceiver != null) {
            try {
                unregisterReceiver(pipReceiver);
            } catch (Throwable ignored) {}
            pipReceiver = null;
        }
        recordWatchProgress(true);
        handler.removeCallbacks(subtitleSyncRunnable);
        handler.removeCallbacks(preResolveRunnable);
        handler.removeCallbacks(hideTopBarRunnable);
        handler.removeCallbacks(hideUnlockButtonRunnable);
        releaseHapticGenerator();
        if (player != null) {
            player.release();
            player = null;
        }
    }

    public boolean isPipSupported() {
        return !TvFocusHelper.isTv(this)
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    public void enterPipMode() {
        if (!isPipSupported() || player == null) return;

        if (playerView != null) {
            playerView.hideController();
        }
        if (layoutTopBar != null) layoutTopBar.setVisibility(View.GONE);
        if (layoutPortraitBottom != null) layoutPortraitBottom.setVisibility(View.GONE);
        if (btnScreenLock != null) btnScreenLock.setVisibility(View.GONE);
        if (btnScreenUnlock != null) btnScreenUnlock.setVisibility(View.GONE);
        if (btnSkipOpEd != null) btnSkipOpEd.setVisibility(View.GONE);
        if (hudOsd != null) hudOsd.setVisibility(View.GONE);
        if (hudHoldSpeed != null) hudHoldSpeed.setVisibility(View.GONE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                PictureInPictureParams params = buildPipParams();
                if (params != null) {
                    enterPictureInPictureMode(params);
                }
            } catch (Throwable t) {
                Toast.makeText(this, "Gagal masuk mode PiP: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private PictureInPictureParams buildPipParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null;

        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();

        // 1. Native Video Aspect Ratio
        Rational rational = new Rational(16, 9);
        if (player != null && player.getVideoSize() != null && player.getVideoSize().width > 0 && player.getVideoSize().height > 0) {
            int w = player.getVideoSize().width;
            int h = player.getVideoSize().height;
            float ratio = (float) w / (float) h;
            if (ratio >= 0.418410f && ratio <= 2.39f) {
                rational = new Rational(w, h);
            }
        }
        builder.setAspectRatio(rational);

        // 2. Source Rect Hint
        if (playerView != null) {
            Rect sourceRect = new Rect();
            playerView.getGlobalVisibleRect(sourceRect);
            if (!sourceRect.isEmpty()) {
                builder.setSourceRectHint(sourceRect);
            }
        }

        // 3. Android 12+ (API 31) Auto-Enter and Seamless Resize
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(player != null && player.isPlaying());
            builder.setSeamlessResizeEnabled(true);
        }

        // 4. Remote Actions
        ArrayList<RemoteAction> actions = new ArrayList<>();

        // Action 1: Mundur 10 detik
        Intent rewindIntent = new Intent(ACTION_PIP_CONTROL).putExtra(EXTRA_PIP_ACTION, PIP_ACTION_REWIND);
        rewindIntent.setPackage(getPackageName());
        PendingIntent rewindPendingIntent = PendingIntent.getBroadcast(this, PIP_ACTION_REWIND, rewindIntent, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0));
        Icon rewindIcon = Icon.createWithResource(this, R.drawable.ic_replay_10);
        actions.add(new RemoteAction(rewindIcon, "Mundur 10d", "Mundur 10 detik", rewindPendingIntent));

        // Action 2: Play / Pause
        boolean isPlaying = (player != null && player.isPlaying());
        Intent playPauseIntent = new Intent(ACTION_PIP_CONTROL).putExtra(EXTRA_PIP_ACTION, PIP_ACTION_PLAY_PAUSE);
        playPauseIntent.setPackage(getPackageName());
        PendingIntent playPausePendingIntent = PendingIntent.getBroadcast(this, PIP_ACTION_PLAY_PAUSE, playPauseIntent, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0));
        Icon playPauseIcon = Icon.createWithResource(this, isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        actions.add(new RemoteAction(playPauseIcon, isPlaying ? "Jeda" : "Putar", isPlaying ? "Jeda video" : "Putar video", playPausePendingIntent));

        // Action 3: Maju 10 detik
        Intent forwardIntent = new Intent(ACTION_PIP_CONTROL).putExtra(EXTRA_PIP_ACTION, PIP_ACTION_FORWARD);
        forwardIntent.setPackage(getPackageName());
        PendingIntent forwardPendingIntent = PendingIntent.getBroadcast(this, PIP_ACTION_FORWARD, forwardIntent, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0));
        Icon forwardIcon = Icon.createWithResource(this, R.drawable.ic_forward_10);
        actions.add(new RemoteAction(forwardIcon, "Maju 10d", "Maju 10 detik", forwardPendingIntent));

        builder.setActions(actions);

        return builder.build();
    }

    private void updatePipParams() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isPipSupported()) {
            try {
                PictureInPictureParams params = buildPipParams();
                if (params != null) {
                    setPictureInPictureParams(params);
                }
            } catch (Throwable ignored) {}
        }
    }

    private void registerPipReceiver() {
        if (pipReceiver == null && isPipSupported()) {
            pipReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null || !ACTION_PIP_CONTROL.equals(intent.getAction())) return;
                    int action = intent.getIntExtra(EXTRA_PIP_ACTION, 0);
                    if (player == null) return;
                    switch (action) {
                        case PIP_ACTION_REWIND:
                            long newRewindPos = Math.max(0, player.getCurrentPosition() - 10000);
                            player.seekTo(newRewindPos);
                            break;
                        case PIP_ACTION_PLAY_PAUSE:
                            if (player.isPlaying()) {
                                player.pause();
                            } else {
                                player.play();
                            }
                            updatePipParams();
                            break;
                        case PIP_ACTION_FORWARD:
                            long duration = player.getDuration();
                            long newForwardPos = (duration > 0) ? Math.min(duration, player.getCurrentPosition() + 10000) : player.getCurrentPosition() + 10000;
                            player.seekTo(newForwardPos);
                            break;
                    }
                }
            };
            IntentFilter filter = new IntentFilter(ACTION_PIP_CONTROL);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(pipReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(pipReceiver, filter);
            }
        }
    }

    /** Sama dengan aturan backend: sisa <= 30 detik atau sudah 90%. */
    static boolean isNearEnd(long posMs, long durMs) {
        if (durMs <= 0 || posMs <= 0) return false;
        return durMs - posMs <= 30_000L || posMs >= durMs * 9 / 10;
    }

    private void markEpisodeWatched(String s, int e) {
        if (s == null || s.isEmpty()) return;
        if (!s.equals(slug) || !watchedEps.add(e)) return;
        refreshWatchedViews();
    }

    /** Nomor episode judul ini yang sudah ditonton, menurut database. */
    private final java.util.Set<Integer> watchedEps = new java.util.HashSet<>();
    /** Di bawah posisi ini, membuka ulang episode selesai tidak menghapus tandanya. */
    private static final long REWATCH_KEEP_MARK_MS = 120_000L;

    private void loadWatchedEpisodes() {
        if (slug == null || slug.isEmpty()) return;
        final String s0 = slug;
        new Thread(() -> {
            WatchState state = WatchState.load(this, s0);
            if (state == null) return;
            runOnUiThread(() -> {
                if (isFinishing() || !s0.equals(slug)) return;
                watchedEps.addAll(state.watched);
                refreshWatchedViews();
            });
        }).start();
    }

    private void refreshWatchedViews() {
        updatePortraitEpisodeDisplay();
        if (epStripAdapter != null && !isEpisodeStripShown()) epStripAdapter.notifyDataSetChanged();
    }

    private void recordWatchProgress(boolean force) {
        // Setelah pindah ke ani.pm, posisi ExoPlayer (0) tidak boleh menimpa progres.
        if (anipmLaunched || player == null || slug == null || slug.isEmpty()) return;
        // Video belum siap: posisinya masih 0 dan akan menghapus posisi tersimpan.
        if (loadedEp != ep) return;
        long pos = player.getCurrentPosition();
        // Dialog Lanjutkan belum dijawab: video baru berjalan dari awal, posisi tersimpan masih yang benar.
        if (pos < unansweredResumeMs) return;
        long now = System.currentTimeMillis();
        if (!force && (now - lastProgressSaveMs < 5000)) return;
        lastProgressSaveMs = now;

        long dur = player.getDuration();
        if (pos <= 0 && !force) return;

        final boolean nearEnd = isNearEnd(pos, dur);
        final int durSec = dur > 0 ? (int) (dur / 1000) : 0;
        final String curSlug = slug;
        final int curEp = ep;

        try {
            SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
            sp.edit()
                    .putLong("prog_" + curSlug + "_" + curEp, pos)
                    .putLong("dur_" + curSlug + "_" + curEp, dur)
                    .apply();
        } catch (Throwable ignored) {}
        // Baru membuka ulang episode selesai: jangan timpa tandanya di database.
        if (!nearEnd && pos < REWATCH_KEEP_MARK_MS && watchedEps.contains(curEp)) return;
        if (nearEnd) markEpisodeWatched(curSlug, curEp);
        // Database menganggap selesai hanya di ujung (30 dtk), pemutar sejak 90%: kirim posisi = durasi.
        final int progSec = nearEnd ? durSec : (int) (pos / 1000);

        new Thread(() -> {
            try {
                JSONObject b = new JSONObject();
                b.put("slug", curSlug);
                b.put("episode", curEp);
                b.put("progress", progSec);
                b.put("duration", durSec);

                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/progress").openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.setConnectTimeout(2000);
                conn.setReadTimeout(2000);
                java.io.OutputStream os = conn.getOutputStream();
                os.write(b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                os.close();
                conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {}
        }).start();
    }

    /** Durasi episode yang diketahui sebelum player siap (prefs lokal atau /api/progress), untuk "dari mm:ss". */
    private long resumeDurationMs = 0;

    private void checkAndPromptResume() {
        // Halaman ani.pm melanjutkan posisi sendiri; jangan munculkan dialog tepat sebelum player ditutup.
        if (hasPromptedResume || slug == null || slug.isEmpty() || isAnipmPreferred()) return;
        hasPromptedResume = true;

        long localSavedMs = 0;
        long localDurMs = 0;
        try {
            SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
            localSavedMs = sp.getLong("prog_" + slug + "_" + ep, 0);
            localDurMs = sp.getLong("dur_" + slug + "_" + ep, 0);
        } catch (Throwable ignored) {}

        resumeDurationMs = localDurMs;
        if (localSavedMs >= 15_000) {
            if (localDurMs <= 30_000 || localSavedMs < (localDurMs - 30_000)) {
                showResumeDialog(localSavedMs);
                return;
            }
        }

        final String curSlug = slug;
        final int curEp = ep;
        new Thread(() -> {
            try {
                String u = "http://127.0.0.1:8767/api/progress?slug=" + URLEncoder.encode(curSlug, "UTF-8")
                        + "&ep=" + curEp;
                HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                conn.setConnectTimeout(2000);
                conn.setReadTimeout(2000);
                if (conn.getResponseCode() == 200) {
                    BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String l;
                    while ((l = r.readLine()) != null) sb.append(l);
                    r.close();
                    JSONObject res = new JSONObject(sb.toString());
                    if (res.optBoolean("success")) {
                        JSONObject d = res.optJSONObject("data");
                        if (d != null && d.optBoolean("should_resume", false)) {
                            long progMs = d.optLong("progress", 0) * 1000;
                            long durMs = d.optLong("duration", 0) * 1000;
                            if (durMs > 0) resumeDurationMs = durMs;
                            if (progMs >= 15_000) {
                                runOnUiThread(() -> showResumeDialog(progMs));
                            }
                        }
                    }
                }
                conn.disconnect();
            } catch (Exception ignored) {}
        }).start();
    }

    private void showResumeDialog(long savedMs) {
        if (isFinishing() || isDestroyed()) return;
        long sec = savedMs / 1000;
        String timeStr = String.format("%02d:%02d", sec / 60, sec % 60);

        unansweredResumeMs = savedMs;
        Runnable resume = () -> {
            unansweredResumeMs = 0;
            pendingResumePosMs = savedMs;
            if (player != null && player.getPlaybackState() == Player.STATE_READY) {
                player.seekTo(savedMs);
                player.play();
            }
        };
        Runnable restart = () -> {
            unansweredResumeMs = 0;
            pendingResumePosMs = 0;
            try {
                SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
                sp.edit().putLong("prog_" + slug + "_" + ep, 0).apply();
            } catch (Throwable ignored) {}
            new Thread(() -> {
                try {
                    String u = "http://127.0.0.1:8767/api/progress?slug=" + URLEncoder.encode(slug != null ? slug : "", "UTF-8")
                            + "&ep=" + ep;
                    HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                    conn.setRequestMethod("DELETE");
                    conn.setConnectTimeout(2000);
                    conn.getResponseCode();
                    conn.disconnect();
                } catch (Exception ignored) {}
            }).start();

            if (player != null && player.getPlaybackState() == Player.STATE_READY) {
                player.seekTo(0);
                player.play();
            }
        };
        Runnable cancel = () -> {
            if (pendingResumePosMs < 0) resume.run();
        };

        if (TvFocusHelper.isTv(this)) {
            showResumeDialogTv(savedMs, resume, restart, cancel);
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this, dialogTheme());
        builder.setTitle("Lanjutkan Menonton?");
        builder.setMessage("Anda sebelumnya menonton episode ini hingga menit " + timeStr + ".\nLanjutkan dari posisi terakhir atau mulai dari awal?");
        builder.setPositiveButton("Lanjutkan (" + timeStr + ")", (dialog, which) -> resume.run());
        builder.setNegativeButton("Mulai dari Awal", (dialog, which) -> restart.run());
        builder.setOnCancelListener(dialog -> cancel.run());

        AlertDialog dialog = builder.create();
        TvFocusHelper.applyDialogTvFocus(dialog);
        dialog.show();
    }

    private void setupExoNativeControls() {
        if (playerView == null) return;
        playerView.post(() -> {
            bindExoControlButtons();
            updateExoButtonStates();
        });
    }

    private void bindExoControlButtons() {
        if (playerView == null) return;

        View controlsBg = playerView.findViewById(androidx.media3.ui.R.id.exo_controls_background);
        if (controlsBg != null) {
            controlsBg.setBackgroundColor(Color.TRANSPARENT);
        }
        if (exoBottomBar == null) {
            exoBottomBar = playerView.findViewById(androidx.media3.ui.R.id.exo_bottom_bar);
        }
        if (exoBottomBar != null) {
            exoBottomBar.setBackgroundResource(R.drawable.bg_player_bottom_scrim);
        }
        // Baris tombol kanan setinggi tombolnya; tanpa ini bar memotong bingkai fokus yang diperbesar.
        if (exoBottomBar instanceof ViewGroup) ((ViewGroup) exoBottomBar).setClipChildren(false);
        ensureTvBarExtras();

        View posView = playerView.findViewById(androidx.media3.ui.R.id.exo_position);
        if (posView instanceof TextView) {
            TextView tvPos = (TextView) posView;
            tvPos.setTextColor(0xFFF5F5F7);
            tvPos.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        View durView = playerView.findViewById(androidx.media3.ui.R.id.exo_duration);
        if (durView instanceof TextView) {
            TextView tvDur = (TextView) durView;
            tvDur.setTextColor(0xFFA1A1A6);
            tvDur.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        if (tabletPlayer != null) tabletPlayer.styleTimes();

        androidx.media3.ui.TimeBar timeBar = playerView.findViewById(androidx.media3.ui.R.id.exo_progress);
        if (timeBar instanceof androidx.media3.ui.DefaultTimeBar) {
            androidx.media3.ui.DefaultTimeBar dtb = (androidx.media3.ui.DefaultTimeBar) timeBar;
            dtb.setPlayedColor(Palette.accent);
            dtb.setScrubberColor(Palette.accent);
            dtb.setBufferedColor(Palette.accentAlpha(0x66));
            dtb.setUnplayedColor(0x33FFFFFF);
            dtb.setKeyTimeIncrement(10000);
            dtb.setFocusable(true);
            dtb.setFocusableInTouchMode(false);
            dtb.setOnFocusChangeListener((v, hasFocus) -> {
                float scaleY = hasFocus ? 1.35f : 1.0f;
                v.animate().cancel();
                v.animate().scaleY(scaleY).setDuration(120).start();
                if (hasFocus) {
                    dtb.setScrubberColor(Palette.accent);
                    if (playerView != null) playerView.showController();
                } else {
                    dtb.setScrubberColor(Palette.accent);
                }
            });
            layoutTabletControls();
        }
        if (timeBar != null && !isTimeBarListenerAttached) {
            isTimeBarListenerAttached = true;
            timeBar.addListener(new androidx.media3.ui.TimeBar.OnScrubListener() {
                private long lastScrubStep = -1;

                @Override
                public void onScrubStart(androidx.media3.ui.TimeBar timeBar, long position) {
                    lastScrubStep = position / 5000;
                    HapticHelper.performClick(playerView);
                }

                @Override
                public void onScrubMove(androidx.media3.ui.TimeBar timeBar, long position) {
                    long step = position / 5000;
                    if (step != lastScrubStep) {
                        lastScrubStep = step;
                        HapticHelper.performTick(playerView);
                    }
                }

                @Override
                public void onScrubStop(androidx.media3.ui.TimeBar timeBar, long position, boolean canceled) {
                    lastScrubStep = -1;
                    HapticHelper.performClick(playerView);
                }
            });
        }

        if (btnExoPlayPause == null) {
            btnExoPlayPause = playerView.findViewById(androidx.media3.ui.R.id.exo_play_pause);
            if (btnExoPlayPause == null) {
                btnExoPlayPause = playerView.findViewById(androidx.media3.ui.R.id.exo_play);
            }
            if (btnExoPlayPause != null) {
                btnExoPlayPause.setBackgroundResource(R.drawable.bg_exo_play_center);
                TvFocusHelper.attachFocusScale(btnExoPlayPause, 1.15f, 6f);
            }
        }
        if (btnExoRew == null) {
            btnExoRew = playerView.findViewById(androidx.media3.ui.R.id.exo_rew);
            if (btnExoRew == null) {
                btnExoRew = playerView.findViewById(androidx.media3.ui.R.id.exo_rew_with_amount);
            }
            if (btnExoRew != null) {
                btnExoRew.setBackgroundResource(R.drawable.bg_exo_icon_btn);
                btnExoRew.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    seekRelative(-5000);
                    showRipple(tvRippleLeft);
                    vibrate(15);
                });
                TvFocusHelper.attachFocusScale(btnExoRew, 1.15f, 6f);
            }
        }
        if (btnExoFfwd == null) {
            btnExoFfwd = playerView.findViewById(androidx.media3.ui.R.id.exo_ffwd);
            if (btnExoFfwd == null) {
                btnExoFfwd = playerView.findViewById(androidx.media3.ui.R.id.exo_ffwd_with_amount);
            }
            if (btnExoFfwd != null) {
                btnExoFfwd.setBackgroundResource(R.drawable.bg_exo_icon_btn);
                btnExoFfwd.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    seekRelative(5000);
                    showRipple(tvRippleRight);
                    vibrate(15);
                });
                TvFocusHelper.attachFocusScale(btnExoFfwd, 1.15f, 6f);
            }
        }
        if (btnExoNext == null) {
            btnExoNext = playerView.findViewById(androidx.media3.ui.R.id.exo_next);
            if (btnExoNext != null) {
                btnExoNext.setBackgroundResource(R.drawable.bg_exo_icon_btn);
                btnExoNext.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    playNextEpisode();
                });
                TvFocusHelper.attachFocusScale(btnExoNext, 1.15f, 6f);
            }
        }
        if (btnExoPrev == null) {
            btnExoPrev = playerView.findViewById(androidx.media3.ui.R.id.exo_prev);
            if (btnExoPrev != null) {
                btnExoPrev.setBackgroundResource(R.drawable.bg_exo_icon_btn);
                btnExoPrev.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    playPrevEpisode();
                });
                TvFocusHelper.attachFocusScale(btnExoPrev, 1.15f, 6f);
            }
        }
        if (btnExoSub == null) {
            btnExoSub = playerView.findViewById(androidx.media3.ui.R.id.exo_subtitle);
            if (btnExoSub != null) {
                btnExoSub.setBackgroundResource(R.drawable.bg_exo_icon_btn);
                TvFocusHelper.attachFocusScale(btnExoSub, 1.15f, 6f);
            }
        }
        if (btnExoPip == null) {
            btnExoPip = playerView.findViewById(androidx.media3.ui.R.id.exo_vr);
            if (btnExoPip != null) {
                btnExoPip.setBackgroundResource(R.drawable.bg_exo_icon_btn);
                if (btnExoPip instanceof ImageView) {
                    ((ImageView) btnExoPip).setImageResource(R.drawable.ic_pip);
                }
                btnExoPip.setContentDescription("Picture-in-Picture (PiP)");
                TvFocusHelper.attachFocusScale(btnExoPip, 1.15f, 6f);
            }
        }
        if (btnExoSettings == null) {
            btnExoSettings = playerView.findViewById(androidx.media3.ui.R.id.exo_settings);
            if (btnExoSettings != null) {
                btnExoSettings.setVisibility(View.VISIBLE);
                btnExoSettings.setBackgroundResource(R.drawable.bg_exo_icon_btn);
                btnExoSettings.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    showPlayerUnifiedSettingsDialog();
                });
                TvFocusHelper.attachFocusScale(btnExoSettings, 1.15f, 6f);
            }
        }
        if (btnExoFullscreen == null) {
            btnExoFullscreen = playerView.findViewById(androidx.media3.ui.R.id.exo_fullscreen);
            if (btnExoFullscreen != null) {
                btnExoFullscreen.setVisibility(View.VISIBLE);
                btnExoFullscreen.setBackgroundResource(R.drawable.bg_exo_icon_btn);
                btnExoFullscreen.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    if (TvFocusHelper.isTv(this)) {
                        cycleAspectRatio();
                    } else {
                        int orient = getResources().getConfiguration().orientation;
                        if (orient == Configuration.ORIENTATION_LANDSCAPE) {
                            cycleAspectRatio();
                        } else {
                            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                        }
                    }
                });
                btnExoFullscreen.setOnLongClickListener(v -> {
                    HapticHelper.performClick(v);
                    if (!TvFocusHelper.isTv(this) && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
                        exitLandscapeFullscreen();
                    } else {
                        cycleAspectRatio();
                    }
                    return true;
                });
                TvFocusHelper.attachFocusScale(btnExoFullscreen, 1.15f, 6f);
            }
        }
        if (tabletPlayer != null && !tabletTransportStyled) {
            tabletTransportStyled = true;
            tabletPlayer.styleTransport(btnExoPrev, btnExoRew, btnExoPlayPause, btnExoFfwd, btnExoNext);
        }
        enforceExoCustomButtons();
        setupBottomBarFocusChain();
    }

    // ----- Tablet (Figma Tablet · Player) -----

    private TabletPlayer tabletPlayer;
    private TabletPlayer.StylePanel tabletStyle;
    private View tabletStyleDim;
    private boolean tabletTransportStyled;

    private boolean isTabletLandscape() {
        return TabletUi.is(this) && TabletUi.landscape(this);
    }

    private void setupTabletControls() {
        if (!TabletUi.is(this) || playerView == null || !(layoutTopBar instanceof LinearLayout)) return;
        tabletPlayer = new TabletPlayer(playerView, (LinearLayout) layoutTopBar);
        TabletPlayer.onClick(tabletPlayer.quality, this::showQualitySelectorDialog);
        TabletPlayer.onClick(tabletPlayer.speed, this::showSpeedSelectorDialog);
        TabletPlayer.onClick(tabletPlayer.subtitle, this::showSubtitleSelectorDialog);
        TabletPlayer.onClick(tabletPlayer.episodes, this::showEpisodeStrip);
        TabletPlayer.onClick(tabletPlayer.next, this::playNextEpisode);
        tabletPlayer.addCorner(R.drawable.ic_sheet_subtitles, "Gaya subtitle", this::showTabletStyle);
        tabletPlayer.addCorner(R.drawable.ic_player_settings, "Pengaturan pemutar", this::showPlayerUnifiedSettingsDialog);
        tabletPlayer.addCorner(R.drawable.ic_player_swap, "Ganti server", this::showServerDialog);
        if (btnScreenLock instanceof android.widget.ImageButton) tabletPlayer.styleLock((android.widget.ImageButton) btnScreenLock);
        tabletPlayer.stylePill(btnSkipOpEd, R.drawable.ic_player_next);
        tabletPlayer.stylePill((TextView) btnScreenUnlock, R.drawable.ic_player_lock);
        if (tvSubStatus != null) tvSubStatus.setTypeface(Typeface.MONOSPACE);
    }

    /** Letak kontrol tablet untuk arah layar sekarang; tegak kembali ke susunan HP. */
    private void layoutTabletControls() {
        if (tabletPlayer == null) return;
        boolean land = TabletUi.landscape(this);
        tabletPlayer.apply(land);
        refreshTabletControls();
        int bottom = dpToPx(land ? TabletPlayer.SKIP_BOTTOM_DP : 72);
        if (btnSkipOpEd == null || ((ViewGroup.MarginLayoutParams) btnSkipOpEd.getLayoutParams()).bottomMargin == bottom) return;
        TabletPlayer.bottomMargin(btnSkipOpEd, bottom);
        TabletPlayer.bottomMargin(layoutUpNext, bottom);
    }

    private String qualityLabel() {
        return activeQuality == null || activeQuality.isEmpty() || "best".equalsIgnoreCase(activeQuality)
                || "auto".equalsIgnoreCase(activeQuality) ? "Auto" : activeQuality.toLowerCase(java.util.Locale.ROOT);
    }

    private void refreshTabletControls() {
        String q = qualityLabel(), spd = formatSpeedLabel(currentPlaybackSpeed).replace('x', '\u00d7');
        String sub = !subEnabled ? "Subtitle mati" : activeSubUrl == null || activeSubUrl.isEmpty() ? "Tanpa subtitle" : subLabelTv();
        tabletPlayer.quality.setText("hd".equals(q) ? "HD" : q);
        tabletPlayer.quality.setContentDescription("Kualitas " + q);
        tabletPlayer.speed.setText(spd);
        tabletPlayer.speed.setContentDescription("Kecepatan " + spd);
        tabletPlayer.subtitle.setText(sub);
        tabletPlayer.subtitle.setContentDescription(sub.toLowerCase(java.util.Locale.ROOT).contains("subtitle") ? sub : "Subtitle " + sub);
        tabletPlayer.episodes.setVisibility(episodeList.size() == 1 ? View.GONE : View.VISIBLE);
        boolean hasNext = hasNextEpisode();
        tabletPlayer.next.setVisibility(hasNext && TabletUi.landscape(this) ? View.VISIBLE : View.GONE);
        if (hasNext) tabletPlayer.next.setText("Ep " + getNextEpisodeNumber() + " · berikutnya");
        long dur = player != null ? player.getDuration() : C.TIME_UNSET;
        boolean known = dur != C.TIME_UNSET && dur > 0;
        boolean op = known && introEndMs > introStartMs, ed = known && outroEndMs > outroStartMs;
        tabletPlayer.setSegments(op ? introStartMs / (float) dur : 0, op ? Math.min(1f, introEndMs / (float) dur) : 0,
                ed ? outroStartMs / (float) dur : 0, ed ? Math.min(1f, outroEndMs / (float) dur) : 0);
        updateOpEdMarkers();
    }

    private void showServerDialog() {
        String cur = sourceLabel(activeSource);
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle("Ganti server")
                .setSingleChoiceItems(new String[]{cur + " · sedang diputar", "ani.pm · cadangan"}, 0, (d, which) -> {
                    d.dismiss();
                    if (which == 1) openAnipm(ANIPM_MANUAL);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showTabletStyle() {
        if (tabletStyle != null || playerView == null) return;
        boolean light = "terang".equals(Palette.themeKey(getSharedPreferences(Palette.PREFS, MODE_PRIVATE)));
        SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
        if (light) Palette.restyle(this, true);
        tabletStyle = new TabletPlayer.StylePanel(this, sp, new TabletPlayer.StyleHost() {
            @Override public void changed() { applySubtitleStyle(); }
            @Override public void sync() { showSubtitleLineSync(player != null ? player.getCurrentPosition() : 0L); }
            @Override public String offset() { return formatOffsetId(subtitleOffsetMs); }
            @Override public void closed() { closeTabletStyle(); }
            @Override public void reset() {
                sp.edit().putString("sub_pos", "low").putString("sub_bg", "subtle").putString("sub_size", "large")
                        .putString("sub_wrap", "compact").apply();
                setSubtitleOffsetQuiet(0L);
                applySubtitleStyle();
                Toast.makeText(PlayerActivity.this, "Tampilan dan offset subtitle kembali ke bawaan", Toast.LENGTH_SHORT).show();
            }
        });
        if (light) Palette.restyle(this, false);
        hideTopBar();
        hidePauseOverlay();
        handler.removeCallbacks(pauseOverlayRunnable);
        playerView.hideController();
        playerView.setUseController(false);
        FrameLayout overlay = playerView.getOverlayFrameLayout();
        if (overlay != null) {
            // Di bawah teks subtitle, jadi contoh tetap seterang saat menonton.
            tabletStyleDim = new View(this);
            tabletStyleDim.setBackgroundColor(0x4D000000);
            overlay.addView(tabletStyleDim, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        ((ViewGroup) findViewById(android.R.id.content)).addView(tabletStyle);
        tabletStyle.enter();
        subPreviewText = "Kita sudah berjalan sejauh ini.\nSedikit lagi tidak akan terasa jauh.";
        if (tvSubtitles != null) {
            tvSubtitles.animate().cancel();
            tvSubtitles.setTranslationY(0f);
        }
        applySubtitleStyle();
        refreshSubtitleText();
    }

    private void closeTabletStyle() {
        if (tabletStyle == null) return;
        tabletStyle.leave();
        tabletStyle = null;
        if (tabletStyleDim != null) ((ViewGroup) tabletStyleDim.getParent()).removeView(tabletStyleDim);
        tabletStyleDim = null;
        subPreviewText = null;
        applySubtitleStyle();
        refreshSubtitleText();
        if (playerView != null) {
            playerView.setUseController(true);
            playerView.showController();
        }
    }

    private void enforceExoCustomButtons() {
        if (btnExoRew != null) {
            btnExoRew.setVisibility(View.VISIBLE);
            btnExoRew.setEnabled(true);
            btnExoRew.setClickable(true);
            btnExoRew.setFocusable(true);
        }
        if (btnExoFfwd != null) {
            btnExoFfwd.setVisibility(View.VISIBLE);
            btnExoFfwd.setEnabled(true);
            btnExoFfwd.setClickable(true);
            btnExoFfwd.setFocusable(true);
        }
        // Tombol CC (exo_subtitle) wajib selalu aktif dan dapat ditekan di kedua platform (Android Mobile & Android TV)
        if (btnExoSub != null) {
            btnExoSub.setVisibility(View.VISIBLE);
            btnExoSub.setEnabled(true);
            btnExoSub.setClickable(true);
            btnExoSub.setFocusable(true);
            btnExoSub.setAlpha(subEnabled ? 1.0f : 0.55f);
            if (btnExoSub instanceof ImageView) {
                ((ImageView) btnExoSub).setColorFilter(subEnabled ? Palette.accent : 0xFFFFFFFF);
            }
            btnExoSub.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                showSubtitleSelectorDialog();
            });
        }
        // Tombol bawaan ExoPlayer PiP (exo_vr) diisolasi hanya untuk Android Mobile
        if (btnExoPip != null) {
            boolean showPip = !TvFocusHelper.isTv(this) && isPipSupported();
            btnExoPip.setVisibility(showPip ? View.VISIBLE : View.GONE);
            btnExoPip.setEnabled(showPip);
            btnExoPip.setClickable(showPip);
            btnExoPip.setFocusable(showPip);
            if (showPip) {
                if (btnExoPip instanceof ImageView) {
                    ((ImageView) btnExoPip).setImageResource(R.drawable.ic_pip);
                }
                btnExoPip.setOnClickListener(v -> {
                    HapticHelper.performClick(v);
                    enterPipMode();
                });
            }
        }
        if (btnExoSettings != null) {
            btnExoSettings.setVisibility(View.VISIBLE);
            btnExoSettings.setEnabled(true);
            btnExoSettings.setClickable(true);
            btnExoSettings.setFocusable(true);
        }
        if (btnExoFullscreen != null) {
            btnExoFullscreen.setVisibility(View.VISIBLE);
            btnExoFullscreen.setEnabled(true);
            btnExoFullscreen.setClickable(true);
            btnExoFullscreen.setFocusable(true);
        }
    }

    /** TV saja: tambahkan "Episode N dari M" di samping waktu dan pil nilai di kiri tombol CC. */
    private void ensureTvBarExtras() {
        if (playerView == null || !TvFocusHelper.isTv(this)) return;
        if (pillSub == null) {
            View time = playerView.findViewById(androidx.media3.ui.R.id.exo_time);
            if (time instanceof LinearLayout) {
                tvBarEpisode = new TextView(this);
                tvBarEpisode.setTextColor(0xFFA1A1A6);
                tvBarEpisode.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                tvBarEpisode.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                tvBarEpisode.setPadding(dpToPx(12), 0, 0, 0);
                ((LinearLayout) time).addView(tvBarEpisode);
            }
            View basic = playerView.findViewById(androidx.media3.ui.R.id.exo_basic_controls);
            if (basic instanceof LinearLayout) {
                LinearLayout bc = (LinearLayout) basic;
                pillQuality = makeBarPill(v -> showQualitySelectorDialog());
                pillSpeed = makeBarPill(v -> showSpeedSelectorDialog());
                pillSub = makeBarPill(v -> showSubtitleSelectorDialog());
                bc.addView(pillQuality, 0);
                bc.addView(pillSpeed, 1);
                bc.addView(pillSub, 2);
            }
        }
        refreshTvBarExtras();
    }

    /** TV dan tablet: tanda awal/akhir OP dan ED di seek bar (memakai penanda ad bawaan DefaultTimeBar). */
    private void updateOpEdMarkers() {
        if (playerView == null || !TvFocusHelper.isTv(this) && tabletPlayer == null) return;
        List<Long> t = new ArrayList<>();
        if (introEndMs > introStartMs) { t.add(introStartMs); t.add(introEndMs); }
        if (outroEndMs > outroStartMs) { t.add(outroStartMs); t.add(outroEndMs); }
        String key = t.toString();
        if (key.equals(opEdMarkerKey)) return;
        opEdMarkerKey = key;
        View tb = playerView.findViewById(androidx.media3.ui.R.id.exo_progress);
        if (tb instanceof androidx.media3.ui.DefaultTimeBar) {
            ((androidx.media3.ui.DefaultTimeBar) tb).setAdMarkerColor(Palette.warning);
            ((androidx.media3.ui.DefaultTimeBar) tb).setPlayedAdMarkerColor(Palette.alpha(Palette.warning, 0x99));
            if (tabletPlayer != null) {
                // Figma tablet: celah gelap di antara bagian, bukan tanda berwarna.
                ((androidx.media3.ui.DefaultTimeBar) tb).setAdMarkerColor(0xFF101012);
                ((androidx.media3.ui.DefaultTimeBar) tb).setPlayedAdMarkerColor(0xFF101012);
            }
        }
        long[] times = new long[t.size()];
        boolean[] played = new boolean[t.size()];
        for (int i = 0; i < times.length; i++) times[i] = t.get(i);
        playerView.setExtraAdGroupMarkers(times, played);
    }

    private TextView makeBarPill(View.OnClickListener click) {
        TextView t = new TextView(this);
        t.setId(View.generateViewId());
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dpToPx(56));
        t.setPadding(dpToPx(12), 0, dpToPx(12), 0);
        float r = dpToPx(16);
        GradientDrawable on = new GradientDrawable();
        on.setCornerRadius(r);
        on.setColor(0xFFF2F0EC);
        GradientDrawable off = new GradientDrawable();
        off.setCornerRadius(r);
        off.setColor(0x14FFFFFF);
        off.setStroke(dpToPx(1), 0x33FFFFFF);
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{}, off);
        t.setBackground(bg);
        t.setTextColor(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0xFF101012, 0xFFF2F0EC}));
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(32));
        lp.gravity = Gravity.CENTER_VERTICAL;
        lp.setMarginEnd(dpToPx(8));
        t.setLayoutParams(lp);
        return t;
    }

    private void refreshTvBarExtras() {
        if (tabletPlayer != null) refreshTabletControls();
        if (tvBarEpisode != null) {
            int total = episodeList != null ? episodeList.size() : 0;
            tvBarEpisode.setText(total > 1 ? "·  Episode " + ep + " dari " + total : "·  Episode " + ep);
        }
        if (pillQuality != null) {
            pillQuality.setText(qualityLabel());
        }
        if (pillSpeed != null) pillSpeed.setText(formatSpeedLabel(currentPlaybackSpeed).replace('x', '\u00d7'));
        if (pillSub != null) {
            boolean on = subEnabled && activeSubUrl != null && !activeSubUrl.isEmpty();
            String lang = "custom".equals(activeSubLang) ? "Kustom"
                    : activeSubLang != null ? activeSubLang.toUpperCase(java.util.Locale.ROOT) : "ID";
            pillSub.setText(on ? "Sub " + lang : "Sub off");
        }
        updateOpEdMarkers();
    }

    private void setupBottomBarFocusChain() {
        View[] candidates = new View[]{
                btnExoPrev, btnExoRew, btnExoPlayPause, btnExoFfwd,
                btnExoNext, btnExoSub, btnExoPip, btnExoSettings, btnExoFullscreen
        };
        List<View> active = new ArrayList<>();
        for (View v : candidates) {
            if (v != null && v.getVisibility() == View.VISIBLE && v.isEnabled()) {
                active.add(v);
            }
        }
        View timeBarView = playerView != null ? playerView.findViewById(androidx.media3.ui.R.id.exo_progress) : null;
        int upId = (timeBarView != null && timeBarView.getVisibility() == View.VISIBLE)
                ? androidx.media3.ui.R.id.exo_progress
                : ((btnSkipOpEd != null && btnSkipOpEd.getVisibility() == View.VISIBLE)
                        ? R.id.btn_skip_op_ed
                        : R.id.btn_player_back);

        for (int i = 0; i < active.size(); i++) {
            View cur = active.get(i);
            cur.setNextFocusUpId(upId);
            if (i > 0) {
                View prev = active.get(i - 1);
                if (prev.getId() != View.NO_ID) {
                    cur.setNextFocusLeftId(prev.getId());
                }
            }
            if (i < active.size() - 1) {
                View next = active.get(i + 1);
                if (next.getId() != View.NO_ID) {
                    cur.setNextFocusRightId(next.getId());
                }
            }
        }
        if (timeBarView != null) {
            int topId = (btnSkipOpEd != null && btnSkipOpEd.getVisibility() == View.VISIBLE)
                    ? R.id.btn_skip_op_ed
                    : R.id.btn_player_back;
            timeBarView.setNextFocusUpId(topId);
            if (btnExoPlayPause != null && btnExoPlayPause.getId() != View.NO_ID) {
                timeBarView.setNextFocusDownId(btnExoPlayPause.getId());
            }
        }
        int downFromTopId = (timeBarView != null && timeBarView.getVisibility() == View.VISIBLE)
                ? androidx.media3.ui.R.id.exo_progress
                : (btnExoPlayPause != null && btnExoPlayPause.getId() != View.NO_ID ? btnExoPlayPause.getId() : View.NO_ID);

        if (btnPlayerBack != null && downFromTopId != View.NO_ID) {
            btnPlayerBack.setNextFocusDownId(downFromTopId);
        }
        if (btnSkipOpEd != null && downFromTopId != View.NO_ID) {
            btnSkipOpEd.setNextFocusDownId(downFromTopId);
        }
    }

    private void updateExoButtonStates() {
        runOnUiThread(() -> {
            bindExoControlButtons();
            enforceExoCustomButtons();
            boolean hasNext = hasNextEpisode();
            boolean hasPrev = hasPrevEpisode();
            boolean isTv = TvFocusHelper.isTv(this);
            boolean isPaused = (player != null && !player.isPlaying());
            boolean isCtrlVisible = (playerView != null && playerView.isControllerFullyVisible());

            boolean enableNext = hasNext && (!isTv || isPaused || isCtrlVisible);
            boolean enablePrev = hasPrev && (!isTv || isPaused || isCtrlVisible);

            if (btnExoNext != null) {
                btnExoNext.setEnabled(enableNext);
                btnExoNext.setFocusable(enableNext);
                btnExoNext.setAlpha(enableNext ? 1.0f : 0.25f);
            }
            if (btnExoPrev != null) {
                btnExoPrev.setEnabled(enablePrev);
                btnExoPrev.setFocusable(enablePrev);
                btnExoPrev.setAlpha(enablePrev ? 1.0f : 0.25f);
            }
            if (btnSubSelector != null) {
                btnSubSelector.setAlpha(subEnabled ? 1.0f : 0.6f);
            }
            if (btnPortraitSub != null) {
                btnPortraitSub.setAlpha(subEnabled ? 1.0f : 0.6f);
                if (!subEnabled || activeSubUrl == null || activeSubUrl.isEmpty()) {
                    btnPortraitSub.setText("Sub: OFF");
                } else {
                    String langLbl = activeSubLang != null ? activeSubLang.toUpperCase() : "ID";
                    btnPortraitSub.setText("Sub: " + langLbl);
                }
            }
            setupBottomBarFocusChain();
        });
    }

    private void showPlayerUnifiedSettingsDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this, dialogTheme());
        builder.setTitle("Pengaturan Pemutar");

        SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", MODE_PRIVATE);
        boolean autoSkip = sp.getBoolean("auto_skip_op_ed", false);
        String spdLabel = formatSpeedLabel(currentPlaybackSpeed);
        String qLabel = activeQuality != null && !activeQuality.isEmpty() ? activeQuality.toUpperCase() : "AUTO";
        String subLabel = !subEnabled ? "Mati" : (activeSubLang.toUpperCase() + " · " + engineLabelShort());
        String autoSkipLabel = autoSkip ? "Aktif" : "Mati";
        String offsetLabel = subtitleOffsetMs == 0L ? "0.0s (Normal)" : String.format(java.util.Locale.US, "%+.2fs", subtitleOffsetMs / 1000.0).replaceAll("0+s$", "s").replace(".s", ".0s");

        List<String> menuList = new ArrayList<>();
        List<Runnable> actionList = new ArrayList<>();

        if (TvFocusHelper.isTv(this)) {
            if (hasNextEpisode()) {
                menuList.add("Putar Episode Berikutnya (Ep " + getNextEpisodeNumber() + ")");
                actionList.add(this::playNextEpisode);
            }
            if (hasPrevEpisode()) {
                menuList.add("Putar Episode Sebelumnya (Ep " + getPrevEpisodeNumber() + ")");
                actionList.add(this::playPrevEpisode);
            }
        }

        menuList.add("Pilihan Kualitas Video (" + qLabel + ")");
        actionList.add(this::showQualitySelectorDialog);

        menuList.add("Kecepatan Putar Video (" + spdLabel + ")");
        actionList.add(this::showSpeedSelectorDialog);

        menuList.add("Pilihan Subtitle & Terjemahan (" + subLabel + ")");
        actionList.add(this::showSubtitleSelectorDialog);

        menuList.add("Pengaturan Tampilan & Gaya Subtitle");
        actionList.add(this::showSubtitleStyleDialog);

        menuList.add("Sinkronisasi Waktu Subtitle (Offset: " + offsetLabel + ")");
        actionList.add(this::showSubtitleOffsetPicker);

        menuList.add("Server: putar via ani.pm (cadangan)");
        actionList.add(() -> openAnipm(ANIPM_MANUAL));

        menuList.add("Skala Layar / Rasio Aspek (" + getAspectLabel() + ")");
        actionList.add(this::cycleAspectRatio);

        if (isPipSupported()) {
            menuList.add("Mode Picture-in-Picture (PiP)");
            actionList.add(this::enterPipMode);
        }

        menuList.add("Otomatis Lewati Opening & Ending (" + autoSkipLabel + ")");
        actionList.add(() -> {
            boolean newAutoSkip = !autoSkip;
            sp.edit().putBoolean("auto_skip_op_ed", newAutoSkip).apply();
            autoSkipOpEd = newAutoSkip;
            Toast.makeText(this, "Otomatis Lewati OP/ED: " + (newAutoSkip ? "Aktif" : "Mati"), Toast.LENGTH_SHORT).show();
        });

        if (TvFocusHelper.isTv(this)) {
            showPlayerSettingsSheetTv(qLabel, spdLabel, subLabel, offsetLabel, autoSkipLabel, sp, autoSkip);
            return;
        }

        String[] menuArray = menuList.toArray(new String[0]);
        builder.setItems(menuArray, (dialog, which) -> {
            if (which >= 0 && which < actionList.size()) {
                String chosen = menuList.get(which);
                if (chosen.contains("Pilihan Kualitas") || chosen.contains("Kecepatan Putar")
                        || chosen.contains("Pilihan Subtitle") || chosen.contains("Pengaturan Tampilan")
                        || chosen.contains("Sinkronisasi Waktu")) {
                    isNavigatingToSubDialog = true;
                }
                actionList.get(which).run();
            }
        });

        builder.setNegativeButton("Tutup", (dialog, which) -> dialog.dismiss());
        builder.setOnDismissListener(dialog -> {
            if (isNavigatingToSubDialog) {
                isNavigatingToSubDialog = false;
                return;
            }
            if (playerView != null) {
                playerView.showController();
                if (btnExoSettings != null && btnExoSettings.getVisibility() == View.VISIBLE) {
                    btnExoSettings.requestFocus();
                } else if (btnSpeed != null && btnSpeed.isShown()) {
                    btnSpeed.requestFocus();
                } else if (btnQuality != null && btnQuality.isShown()) {
                    btnQuality.requestFocus();
                }
            }
        });
        TvFocusHelper.applyDialogTvFocus(builder.show());
    }

    /**
     * Sheet pengaturan versi TV (desain baru): panel kanan, baris berikon dengan nilai mono, lalu
     * toggle "Putar via ani.pm" (= Menu → Sumber ani.pm, berlaku untuk pemutaran berikutnya) dan
     * aksi "Pindah ke ani.pm sekarang". HP tetap memakai daftar AlertDialog.
     */
    // ===== Sheet pemilih TV (Figma "Player · Picker", "Gaya subtitle", "Sinkron subtitle", ...) =====

    /** Satu baris sheet TV. */
    private static final class SheetItem {
        String header, label, sub, value;
        boolean checked, chevron, mono, thenBack, replace, dividerBefore, subMono, focus, empty, skeleton;
        int icon, iconTint;
        Runnable action;
        SheetItem(String label) { this.label = label; }
        SheetItem header(String h) { header = h; return this; }
        SheetItem sub(String s) { sub = s; return this; }
        SheetItem value(String v) { value = v; return this; }
        SheetItem checked(boolean c) { checked = c; return this; }
        /** Membuka sheet lain: Back di sheet itu kembali ke sheet ini. */
        SheetItem chevron() { chevron = true; return this; }
        SheetItem mono() { mono = true; return this; }
        /** Setelah memilih, kembali ke sheet induk (mis. Posisi -> Gaya subtitle). */
        SheetItem thenBack() { thenBack = true; return this; }
        /** Ganti sheet ini dengan sheet lain di level yang sama (mis. Cari lagi). */
        SheetItem replace() { replace = true; return this; }
        SheetItem action(Runnable r) { action = r; return this; }
        /** Ikon garis 18dp di kiri label (mis. cari, tambah URL). */
        SheetItem icon(int res) { icon = res; return this; }
        /** Garis pemisah 1dp di atas baris ini (memisahkan pilihan dari aksi). */
        SheetItem divider() { dividerBefore = true; return this; }
        /** Keterangan dengan huruf mono (mis. stempel waktu 12:06,1). */
        SheetItem subMono() { subMono = true; return this; }
        /** Fokus awal di baris ini tanpa tanda ✓. */
        SheetItem focus(boolean f) { focus = f; return this; }
        /** Placeholder abu (dua bar) selama daftar dimuat. */
        SheetItem skeleton() { skeleton = true; return this; }
        /** Keadaan kosong di tengah: ikon, judul tebal, keterangan (bukan baris yang bisa dipilih). */
        SheetItem empty(int iconRes) { empty = true; icon = iconRes; return this; }
        /** Warna ikon kiri selain redup (mis. aksen untuk status memuat). */
        SheetItem tint(int color) { iconTint = color; return this; }
    }

    /** Dialog TV dengan navigasi Back ke sheet induk; bila ditutup biasa, fokus kembali ke kontrol. */
    private final class TvSheet extends Dialog {
        final boolean hasParent;
        final View restore;
        boolean leaving;
        boolean restoreControls = true;
        Runnable onClose;

        TvSheet() {
            super(PlayerActivity.this);
            hasParent = !tvSheetStack.isEmpty();
            // Harus fokus milik Activity: di dalam Dialog, getCurrentFocus() polos membaca fokus jendela sheet (null).
            restore = PlayerActivity.this.getCurrentFocus();
            // Pembuka hanya dicatat untuk sheet pertama; sheet lanjutan (anak, hasil pilihan) memakai pembuka yang sama.
            if (!hasParent && tvSheetsShowing == 0) {
                sheetOpener = restore != null && restore != playerView && playerView != null && isChildOf(restore, playerView)
                        ? restore : null;
                android.util.Log.d(FOCUS_LOG, "sheet dibuka dari " + focusName(restore) + ", pembuka=" + focusName(sheetOpener));
            }
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            setOnKeyListener((dlg, code, ev) -> {
                if (code != KeyEvent.KEYCODE_BACK || tvSheetStack.isEmpty()) return false;
                if (ev.getAction() == KeyEvent.ACTION_UP) back();
                return true;
            });
            // Listener ini dikirim lewat Handler, jadi jalan SETELAH aksi baris yang mungkin sudah
            // membuka sheet berikutnya. Fokus hanya dipulihkan saat tidak ada sheet lain yang tampil.
            setOnDismissListener(x -> {
                tvSheetsShowing = Math.max(0, tvSheetsShowing - 1);
                if (onClose != null) onClose.run();
                if (leaving) return;
                tvSheetStack.clear();
                if (tvSheetsShowing > 0) {
                    android.util.Log.d(FOCUS_LOG, "sheet ditutup, " + tvSheetsShowing + " sheet lain masih tampil");
                    return;
                }
                unpinControllerAfterSheet();
                if (sheetLight) {
                    sheetLight = false;
                    Palette.restyle(PlayerActivity.this, false);
                }
                if (!restoreControls || playerView == null) { sheetOpener = null; return; }
                playerView.showController();
                restoreSheetOpenerFocus();
            });
        }

        @Override
        public void show() {
            if (!isShowing()) {
                if (tvSheetsShowing == 0) pinControllerForSheet();
                tvSheetsShowing++;
            }
            super.show();
        }

        /** Buka sheet anak; Back di sana membuka self lagi. */
        void goTo(Runnable self, Runnable next) { goTo(self, next, null); }

        /** Sama, dan saat kembali fokus jatuh lagi ke baris berlabel {@code fromLabel}. */
        void goTo(Runnable self, Runnable next, String fromLabel) {
            tvSheetStack.push(fromLabel == null ? self : () -> { pendingSheetFocusLabel = fromLabel; self.run(); });
            leaving = true;
            dismiss();
            next.run();
        }

        /** Kembali ke sheet induk, atau tutup bila tidak ada. */
        void back() {
            if (tvSheetStack.isEmpty()) { dismiss(); return; }
            leaving = true;
            dismiss();
            tvSheetStack.pop().run();
        }

        /** Jalankan aksi tanpa mengubah tumpukan (sheet pengganti di level yang sama). */
        void replaceWith(Runnable next) {
            leaving = true;
            dismiss();
            next.run();
        }
    }

    /** Sheet TV sedang memakai palet Terang (dikembalikan ke gelap saat sheet terakhir ditutup). */
    private boolean sheetLight;

    /** Label baris pembuka sub-sheet: dipakai sekali saat sheet induk dibuka lagi lewat Back. */
    private String pendingSheetFocusLabel;

    /** Baris dengan label pembuka (contentDescription) di dalam rows, lalu hapus penandanya. */
    private View takePendingSheetFocus(LinearLayout rows) {
        String want = pendingSheetFocusLabel;
        pendingSheetFocusLabel = null;
        if (want == null || rows == null) return null;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View c = rows.getChildAt(i);
            if (c.isFocusable() && want.contentEquals(c.getContentDescription() == null ? "" : c.getContentDescription())) return c;
        }
        return null;
    }

    /** Tumpukan sheet induk untuk tombol Back (kosong = tutup ke kontrol). */
    private final java.util.ArrayDeque<Runnable> tvSheetStack = new java.util.ArrayDeque<>();

    private static final String[] HINT_PICK = {"OK", "Pilih", "Back", "Kembali"};

    /** Kerangka sheet kanan: judul, subjudul, chevron ‹ bila ada induk, dan petunjuk keycap. */
    private TvSheet openTvSheet(String title, String subtitle, String[] hints, int widthDp) {
        // Mode Terang: sheet memakai palet terang (Figma "Mode terang"); video tetap di latar gelap.
        if (!sheetLight && TvFocusHelper.isTv(this)
                && "terang".equals(Palette.themeKey(getSharedPreferences(Palette.PREFS, MODE_PRIVATE)))) {
            sheetLight = true;
            Palette.restyle(this, true);
        }
        TvSheet s = new TvSheet();
        s.setContentView(R.layout.dialog_tv_sheet);
        Window w = s.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.END);
            w.setLayout(dpToPx(widthDp + 28), ViewGroup.LayoutParams.MATCH_PARENT);
            w.setDimAmount(0.55f);
        }
        ((TextView) s.findViewById(R.id.tv_sheet_title)).setText(title);
        TextView st = s.findViewById(R.id.tv_sheet_subtitle);
        st.setText(subtitle);
        st.setVisibility(subtitle == null || subtitle.isEmpty() ? View.GONE : View.VISIBLE);
        s.findViewById(R.id.tv_sheet_back).setVisibility(s.hasParent ? View.VISIBLE : View.GONE);
        addKeyHints(s.findViewById(R.id.tv_sheet_hints), hints);
        return s;
    }

    private void addKeyHints(LinearLayout box, String[] hints) {
        for (int i = 0; i + 1 < hints.length; i += 2) {
            TextView k = new TextView(this);
            k.setText(hints[i]);
            k.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            k.setTextSize(11);
            k.setTextColor(Palette.textSecondary);
            k.setBackgroundResource(R.drawable.bg_tv_keycap);
            k.setPadding(dpToPx(6), dpToPx(2), dpToPx(6), dpToPx(2));
            box.addView(k);
            TextView l = new TextView(this);
            l.setText(hints[i + 1]);
            l.setTextSize(13);
            l.setTextColor(Palette.textMuted);
            l.setPadding(dpToPx(6), 0, dpToPx(16), 0);
            box.addView(l);
        }
    }

    /** Sheet pilihan standar: daftar baris; fokus awal di pilihan aktif. */
    private TvSheet showTvSheet(String title, String subtitle, List<SheetItem> items, Runnable self) {
        return showTvSheet(title, subtitle, items, self, 380, HINT_PICK);
    }

    private TvSheet showTvSheet(String title, String subtitle, List<SheetItem> items, Runnable self, int widthDp, String[] hints) {
        TvSheet s = openTvSheet(title, subtitle, hints, widthDp);
        LinearLayout rows = s.findViewById(R.id.tv_sheet_rows);
        View first = null, checked = null;
        for (SheetItem it : items) {
            View row = addTvSheetRow(rows, it);
            if (it.action == null && !it.chevron) continue;
            final SheetItem fit = it;
            row.setOnClickListener(v -> {
                if (fit.chevron) {
                    s.goTo(self, fit.action, fit.label);
                } else if (fit.replace) {
                    s.replaceWith(fit.action);
                } else if (fit.thenBack) {
                    fit.action.run();
                    s.back();
                } else {
                    s.dismiss();
                    if (fit.action != null) fit.action.run();
                }
            });
            if (first == null) first = row;
            if ((it.checked || it.focus) && checked == null) checked = row;
        }
        s.show();
        View back = takePendingSheetFocus(rows);
        View f = back != null ? back : checked != null ? checked : first;
        if (f != null) f.requestFocus();
        return s;
    }

    /** Satu baris sheet: header grup opsional, label (+ keterangan), nilai mono, ✓ aktif atau › sub-sheet. */
    private View addTvSheetRow(LinearLayout rows, SheetItem it) {
        if (it.dividerBefore) {
            View d = new View(this);
            d.setBackgroundColor(Palette.border);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dpToPx(1)));
            dlp.topMargin = dpToPx(6);
            dlp.bottomMargin = dpToPx(8);
            rows.addView(d, dlp);
        }
        if (it.skeleton) {
            LinearLayout k = new LinearLayout(this);
            k.setOrientation(LinearLayout.VERTICAL);
            k.setPadding(dpToPx(14), dpToPx(10), dpToPx(14), dpToPx(8));
            int[] widths = {86, 46};
            for (int i = 0; i < widths.length; i++) {
                View bar = new View(this);
                GradientDrawable g = new GradientDrawable();
                g.setColor(Palette.surfaceElevated);
                g.setCornerRadius(dpToPx(3));
                bar.setBackground(g);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dpToPx(i == 0 ? 10 : 8));
                blp.width = (int) (dpToPx(300) * widths[i] / 100f);
                if (i > 0) blp.topMargin = dpToPx(8);
                k.addView(bar, blp);
            }
            rows.addView(k);
            return k;
        }
        if (it.empty) {
            LinearLayout e = new LinearLayout(this);
            e.setOrientation(LinearLayout.VERTICAL);
            e.setGravity(Gravity.CENTER_HORIZONTAL);
            e.setPadding(dpToPx(14), dpToPx(16), dpToPx(14), dpToPx(14));
            if (it.icon != 0) {
                ImageView ic = new ImageView(this);
                ic.setImageResource(it.icon);
                ic.setColorFilter(Palette.textMuted);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dpToPx(24), dpToPx(24));
                ilp.bottomMargin = dpToPx(10);
                e.addView(ic, ilp);
            }
            TextView et = tvDialogText(it.label, 15, Palette.text, true);
            et.setGravity(Gravity.CENTER);
            e.addView(et);
            if (it.sub != null && !it.sub.isEmpty()) {
                TextView es = tvDialogText(it.sub, 12, Palette.textMuted, false);
                es.setGravity(Gravity.CENTER);
                es.setPadding(0, dpToPx(6), 0, 0);
                e.addView(es);
            }
            rows.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return e;
        }
        if (it.header != null) {
            TextView h = new TextView(this);
            h.setText(it.header);
            h.setTextSize(12);
            h.setTextColor(Palette.textMuted);
            h.setPadding(dpToPx(14), dpToPx(rows.getChildCount() == 0 ? 2 : 10), dpToPx(14), dpToPx(4));
            rows.addView(h);
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpToPx(14), 0, dpToPx(14), 0);
        boolean interactive = it.action != null || it.chevron;
        if (interactive) {
            row.setContentDescription(it.label);
            row.setBackgroundResource(R.drawable.bg_tv_sheet_row);
            row.setFocusable(true);
            row.setClickable(true);
        }
        if (it.icon != 0) {
            ImageView ic = new ImageView(this);
            ic.setImageResource(it.icon);
            ic.setColorFilter(it.iconTint != 0 ? it.iconTint : Palette.textMuted);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dpToPx(18), dpToPx(18));
            ilp.rightMargin = dpToPx(12);
            row.addView(ic, ilp);
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView l = new TextView(this);
        l.setText(it.label);
        l.setTextColor(interactive ? Palette.text : Palette.textMuted);
        l.setTextSize(15);
        if (it.mono) l.setTypeface(Typeface.MONOSPACE);
        l.setSingleLine(true);
        l.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(l);
        if (it.sub != null && !it.sub.isEmpty()) {
            TextView s = new TextView(this);
            s.setText(it.sub);
            s.setTextColor(Palette.textMuted);
            s.setTextSize(12);
            if (it.subMono) s.setTypeface(Typeface.MONOSPACE);
            s.setSingleLine(true);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(s);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (it.value != null && !it.value.isEmpty()) {
            TextView v = new TextView(this);
            v.setText(it.value);
            v.setTypeface(Typeface.MONOSPACE);
            v.setTextSize(13);
            v.setTextColor(Palette.textMuted);
            v.setSingleLine(true);
            v.setMaxWidth(dpToPx(150));
            v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            v.setPadding(dpToPx(8), 0, 0, 0);
            row.addView(v);
        }
        if (it.checked || it.chevron) {
            // Ikon garis dari Figma: ✓ aksen 18dp, › redup 16dp
            ImageView m = new ImageView(this);
            m.setImageResource(it.checked ? R.drawable.ic_sheet_check : R.drawable.ic_sheet_chevron_right);
            m.setColorFilter(it.checked ? Palette.accentText : Palette.textHint);
            int sz = dpToPx(it.checked ? 18 : 16);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(sz, sz);
            mlp.leftMargin = dpToPx(12);
            row.addView(m, mlp);
        }
        if (interactive && !it.mono) {
            final boolean medium = it.checked;
            if (medium) l.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            row.setOnFocusChangeListener((v, has) -> l.setTypeface(has || medium
                    ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT));
        }
        boolean tall = it.sub != null && !it.sub.isEmpty();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(tall ? 52 : 48));
        lp.bottomMargin = dpToPx(2);
        rows.addView(row, lp);
        return row;
    }

    /** Tombol dialog TV (utama = aksen, lainnya = hantu). */
    private TextView makeTvButton(String text, boolean primary, Runnable action) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(15);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dpToPx(18), 0, dpToPx(18), 0);
        b.setFocusable(true);
        b.setClickable(true);
        // Figma "Player · Lanjutkan menonton?": tombol yang difokus = aksen solid; yang lain polos (utama: latar elevated).
        GradientDrawable on = new GradientDrawable();
        on.setCornerRadius(dpToPx(10));
        on.setColor(Palette.accent);
        GradientDrawable off = new GradientDrawable();
        off.setCornerRadius(dpToPx(10));
        off.setColor(primary ? Palette.surfaceElevated : Color.TRANSPARENT);
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{}, off);
        b.setBackground(bg);
        b.setTextColor(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}}, new int[]{Palette.onAccent, Palette.text}));
        if (primary) b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    /** Dialog TV di tengah/atas layar (Lanjutkan menonton?, Masukkan URL): kartu yang sama dengan sheet. */
    private TvSheet openTvCenterDialog(View content, int widthDp, int gravity) {
        TvSheet s = new TvSheet();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_tv_sheet);
        card.setPadding(dpToPx(24), dpToPx(22), dpToPx(24), dpToPx(20));
        card.addView(content);
        s.setContentView(card);
        Window w = s.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setGravity(gravity);
            w.setLayout(dpToPx(widthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.5f);
            if ((gravity & Gravity.TOP) != 0) {
                WindowManager.LayoutParams a = w.getAttributes();
                a.y = dpToPx(24);
                w.setAttributes(a);
            }
        }
        return s;
    }

    private TextView tvDialogText(String text, int sp, int color, boolean medium) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (medium) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    // ----- Pemilih TV: Kecepatan, Kualitas, Subtitle -----

    private void showSpeedSheetTv() {
        List<SheetItem> items = new ArrayList<>();
        for (float s : PLAYBACK_SPEEDS) {
            items.add(new SheetItem(formatSpeedLabel(s).replace('x', '\u00d7')).mono().value(s == 1.0f ? "normal" : "")
                    .checked(Math.abs(s - currentPlaybackSpeed) < 0.05f).action(() -> applyPlaybackSpeed(s)));
        }
        showTvSheet("Kecepatan putar", "Ep " + ep + " · sekarang " + formatSpeedLabel(currentPlaybackSpeed),
                items, this::showSpeedSelectorDialog);
    }

    private static String qualityTier(String q) {
        int n = 0;
        try { n = Integer.parseInt(q.replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
        return n >= 1080 ? "FHD" : n >= 720 ? "HD" : n > 0 ? "SD" : "AUTO";
    }

    private void showQualitySheetTv() {
        int sel = -1;
        for (int i = 0; i < streamVariants.size() && sel < 0; i++) {
            if (streamVariants.get(i).optString("q", "auto").equalsIgnoreCase(activeQuality)) sel = i;
        }
        for (int i = 0; i < streamVariants.size() && sel < 0; i++) {
            if (!rawStreamUrl.isEmpty() && rawStreamUrl.equals(streamVariants.get(i).optString("url", ""))) sel = i;
        }
        List<SheetItem> items = new ArrayList<>();
        for (int i = 0; i < streamVariants.size(); i++) {
            JSONObject v = streamVariants.get(i);
            String q = v.optString("q", "auto");
            String url = v.optString("url", "");
            // Kualitas yang sedang aktif cukup menutup lembar, tanpa memuat ulang video.
            final boolean cur = i == sel;
            boolean auto = "auto".equalsIgnoreCase(q) || "best".equalsIgnoreCase(q);
            items.add(new SheetItem(auto ? "Otomatis" : q.toLowerCase(java.util.Locale.ROOT))
                    .sub(auto ? "Menyesuaikan kecepatan jaringan" : null)
                    .value(qualityTier(q)).checked(i == sel).action(cur ? () -> {} : () -> switchQuality(q, url)));
        }
        showTvSheet("Kualitas video", "Ep " + ep + " · " + activeStreamMode.toUpperCase(java.util.Locale.ROOT),
                items, this::showQualitySelectorDialog);
    }

    // ----- Strip daftar episode TV (Bawah di player) -----

    /** Strip hilang sendiri bila remote tidak ditekan selama ini. */
    private static final long EP_STRIP_HIDE_MS = 6000;
    private static final int EP_CARD_W_DP = 148;
    private LinearLayout epStrip;
    private RecyclerView rvEpStrip;
    private TextView tvEpStripMeta;
    private EpStripAdapter epStripAdapter;
    /** Tombol yang DOWN-nya menutup strip: UP-nya ditelan agar tidak memunculkan kontrol. */
    private int epStripSwallowUpKey = -1;
    private int epText, epMuted, epSurface, epElevated, epBorder, epAccent, epAccentText;
    private final Runnable hideEpStripRunnable = this::hideEpisodeStrip;

    /** Indeks episode yang sedang diputar di episodeList (atau episode berikutnya yang terdekat). */
    private int currentEpisodeIndex() {
        int idx = episodeList.indexOf(ep);
        if (idx >= 0) return idx;
        for (int i = 0; i < episodeList.size(); i++) {
            if (episodeList.get(i) >= ep) return i;
        }
        return Math.max(0, episodeList.size() - 1);
    }

    private boolean isEpisodeStripShown() {
        return epStrip != null && epStrip.getVisibility() == View.VISIBLE;
    }

    /** Munculkan strip episode horizontal di bawah player; episode aktif ditandai dan difokus. */
    private void showEpisodeStrip() {
        if (episodeList.isEmpty()) {
            ensureEpisodeListLoaded();
            Toast.makeText(this, "Daftar episode masih dimuat", Toast.LENGTH_SHORT).show();
            return;
        }
        if (epStrip == null) buildEpisodeStrip();
        if (epStrip == null) return;
        loadEpStripColors();
        hideTopBar();
        if (playerView != null) playerView.hideController();
        // Overlay Dijeda dan tombol Lewati menutupi strip: sembunyikan selama strip tampil.
        hidePauseOverlay();
        if (btnSkipOpEd != null) btnSkipOpEd.setVisibility(View.GONE);
        if (tvEpStripMeta != null) tvEpStripMeta.setText("Ep " + ep + " · " + episodeList.size() + " episode");
        epStripAdapter.notifyDataSetChanged();
        epStrip.setVisibility(View.VISIBLE);
        final int idx = currentEpisodeIndex();
        int w = rvEpStrip.getWidth() > 0 ? rvEpStrip.getWidth() : getResources().getDisplayMetrics().widthPixels;
        ((LinearLayoutManager) rvEpStrip.getLayoutManager())
                .scrollToPositionWithOffset(idx, Math.max(0, w / 2 - dpToPx(EP_CARD_W_DP) / 2 - rvEpStrip.getPaddingLeft()));
        rvEpStrip.post(() -> focusEpStripPosition(idx));
        // Figma "Player · Daftar episode": subtitle naik ke atas strip agar tetap terbaca.
        epStrip.post(() -> {
            if (tvSubtitles != null && isEpisodeStripShown()) {
                tvSubtitles.animate().cancel();
                tvSubtitles.animate().translationY(-epStrip.getHeight() + dpToPx(24)).setDuration(150).start();
            }
        });
        bumpEpStripHide();
    }

    private void hideEpisodeStrip() {
        if (epStrip == null) return;
        handler.removeCallbacks(hideEpStripRunnable);
        if (epStrip.getVisibility() != View.VISIBLE) return;
        epStrip.setVisibility(View.GONE);
        if (tvSubtitles != null) {
            tvSubtitles.animate().cancel();
            tvSubtitles.animate().translationY(0f).setDuration(150).start();
        }
        if (playerView != null) playerView.requestFocus();
    }

    private void bumpEpStripHide() {
        handler.removeCallbacks(hideEpStripRunnable);
        handler.postDelayed(hideEpStripRunnable, EP_STRIP_HIDE_MS);
    }

    private void focusEpStripPosition(int pos) {
        if (rvEpStrip == null || pos < 0 || pos >= episodeList.size()) return;
        RecyclerView.ViewHolder vh = rvEpStrip.findViewHolderForAdapterPosition(pos);
        if (vh != null) {
            vh.itemView.requestFocus();
            // Figma "geser": kartu fokus tetap di tengah, daftar yang bergeser.
            int dx = (vh.itemView.getLeft() + vh.itemView.getRight()) / 2 - rvEpStrip.getWidth() / 2;
            if (dx != 0) rvEpStrip.smoothScrollBy(dx, 0);
            return;
        }
        rvEpStrip.scrollToPosition(pos);
        rvEpStrip.post(() -> {
            RecyclerView.ViewHolder v2 = rvEpStrip.findViewHolderForAdapterPosition(pos);
            if (v2 != null) v2.itemView.requestFocus();
        });
    }

    /** Tombol remote saat strip tampil: Kiri/Kanan pindah, OK putar, Atas/Back tutup. */
    private boolean handleEpisodeStripKey(KeyEvent event) {
        int k = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (!isEpisodeStripShown()) {
            if (!down && k == epStripSwallowUpKey) {
                epStripSwallowUpKey = -1;
                return true;
            }
            return false;
        }
        switch (k) {
            case KeyEvent.KEYCODE_BACK:
                // Tutup saat UP agar UP tidak sampai ke player lalu keluar dari layar putar.
                if (!down) hideEpisodeStrip();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (down) {
                    epStripSwallowUpKey = k;
                    hideEpisodeStrip();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) bumpEpStripHide();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) {
                    View f = rvEpStrip.getFocusedChild();
                    int pos = f != null ? rvEpStrip.getChildAdapterPosition(f) : RecyclerView.NO_POSITION;
                    if (pos == RecyclerView.NO_POSITION) pos = currentEpisodeIndex();
                    int next = Math.max(0, Math.min(episodeList.size() - 1, pos + (k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1)));
                    focusEpStripPosition(next);
                    bumpEpStripHide();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (down && event.getRepeatCount() == 0) {
                    View f = rvEpStrip.getFocusedChild();
                    int pos = f != null ? rvEpStrip.getChildAdapterPosition(f) : RecyclerView.NO_POSITION;
                    epStripSwallowUpKey = k;
                    if (pos == RecyclerView.NO_POSITION) {
                        hideEpisodeStrip();
                    } else {
                        // switchEpisode menutup strip; episode aktif cukup menutup strip.
                        switchEpisode(episodeList.get(pos));
                    }
                }
                return true;
            default:
                bumpEpStripHide();
                return false;
        }
    }

    /** Warna kartu: palet Terang bila tema Terang (sama dengan sheet), selain itu palet aktif. */
    private void loadEpStripColors() {
        boolean light = !sheetLight
                && "terang".equals(Palette.themeKey(getSharedPreferences(Palette.PREFS, MODE_PRIVATE)));
        if (light) Palette.restyle(this, true);
        epText = Palette.text;
        epMuted = Palette.textMuted;
        epSurface = Palette.surface;
        epElevated = Palette.surfaceElevated;
        epBorder = Palette.border;
        epAccent = Palette.accent;
        epAccentText = Palette.accentText;
        if (light) Palette.restyle(this, false);
    }

    private void buildEpisodeStrip() {
        ViewGroup wrap = findViewById(R.id.fl_player_wrapper);
        if (wrap == null) return;
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.VERTICAL);
        // Scrim gelap dari bawah agar kartu terbaca di atas video apa pun.
        strip.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xE6000000, 0x99000000, 0x00000000}));
        // Margin aman overscan TV (dimen tv_overscan_horizontal bernilai 0, jadi tidak dipakai).
        int padH = dpToPx(48);
        // Header tetap di dalam margin aman; kartu digulir sampai tepi layar (Figma: kartu terpotong di kiri dan kanan).
        strip.setPadding(0, dpToPx(56), 0, dpToPx(24));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = tvDialogText("Daftar episode", 17, 0xFFF2F0EC, true);
        header.addView(title);
        tvEpStripMeta = tvDialogText("", 12, 0xB3FFFFFF, false);
        tvEpStripMeta.setTypeface(Typeface.MONOSPACE);
        tvEpStripMeta.setPadding(dpToPx(12), 0, 0, 0);
        header.addView(tvEpStripMeta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String[] hints = TabletUi.is(this) ? new String[0] : new String[]{"OK", "Putar", "Back", "Tutup"};
        for (int i = 0; i + 1 < hints.length; i += 2) {
            TextView key = new TextView(this);
            key.setText(hints[i]);
            key.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            key.setTextSize(11);
            key.setTextColor(0xFFD6D3CD);
            GradientDrawable kb = new GradientDrawable();
            kb.setColor(0x33FFFFFF);
            kb.setCornerRadius(dpToPx(4));
            key.setBackground(kb);
            key.setPadding(dpToPx(6), dpToPx(2), dpToPx(6), dpToPx(2));
            header.addView(key);
            TextView lbl = tvDialogText(hints[i + 1], 13, 0xB3FFFFFF, false);
            lbl.setPadding(dpToPx(6), 0, i + 2 < hints.length ? dpToPx(16) : 0, 0);
            header.addView(lbl);
        }
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = dpToPx(12);
        hlp.leftMargin = padH;
        hlp.rightMargin = padH;
        strip.addView(header, hlp);

        RecyclerView rv = new RecyclerView(this);
        rv.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        rv.setItemAnimator(null);
        rv.setClipToPadding(false);
        rv.setClipChildren(false);
        rv.setPadding(padH, dpToPx(4), padH, dpToPx(4));
        epStripAdapter = new EpStripAdapter();
        rv.setAdapter(epStripAdapter);
        strip.addView(rv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(72)));
        rvEpStrip = rv;
        if (TabletUi.is(this)) rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView v, int dx, int dy) { bumpEpStripHide(); }
        });

        strip.setVisibility(View.GONE);
        wrap.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        epStrip = strip;
    }

    private static final class EpStripHolder extends RecyclerView.ViewHolder {
        final TextView label, sub;
        EpStripHolder(View v, TextView label, TextView sub) {
            super(v);
            this.label = label;
            this.sub = sub;
        }
    }

    /** Kartu episode: label, keterangan (Sedang diputar / Sudah ditonton), fokus = garis aksen. */
    private final class EpStripAdapter extends RecyclerView.Adapter<EpStripHolder> {
        @Override
        public int getItemCount() {
            return episodeList.size();
        }

        @Override
        public EpStripHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            LinearLayout card = new LinearLayout(PlayerActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dpToPx(14), 0, dpToPx(14), 0);
            card.setFocusable(true);
            card.setClickable(true);
            TextView l = new TextView(PlayerActivity.this);
            l.setTextSize(15);
            l.setSingleLine(true);
            TextView s = new TextView(PlayerActivity.this);
            s.setTextSize(12);
            s.setSingleLine(true);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(l);
            card.addView(s);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(dpToPx(EP_CARD_W_DP), ViewGroup.LayoutParams.MATCH_PARENT);
            lp.rightMargin = dpToPx(10);
            card.setLayoutParams(lp);
            return new EpStripHolder(card, l, s);
        }

        @Override
        public void onBindViewHolder(EpStripHolder h, int position) {
            final int e = episodeList.get(position);
            boolean cur = e == ep;
            boolean watched = !cur && watchedEps.contains(e);
            h.label.setText("Episode " + e);
            h.label.setTextColor(epText);
            h.label.setTypeface(cur ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
            h.sub.setText(cur ? "Sedang diputar" : watched ? "Sudah ditonton" : "");
            h.sub.setTextColor(cur ? epAccentText : epMuted);
            h.sub.setVisibility(cur || watched ? View.VISIBLE : View.GONE);
            GradientDrawable on = new GradientDrawable();
            on.setCornerRadius(dpToPx(10));
            on.setColor(epElevated);
            on.setStroke(dpToPx(2), epAccent);
            GradientDrawable off = new GradientDrawable();
            off.setCornerRadius(dpToPx(10));
            off.setColor(epSurface);
            off.setStroke(Math.max(1, dpToPx(1)), cur ? epAccent : epBorder);
            android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_focused}, on);
            bg.addState(new int[]{}, off);
            h.itemView.setBackground(bg);
            h.itemView.setContentDescription("Episode " + e + (cur ? ", sedang diputar" : watched ? ", sudah ditonton" : ""));
            h.itemView.setOnClickListener(v -> switchEpisode(e));
        }
    }

    /** Simpan pilihan subtitle lalu muat ulang (sama dengan daftar lama). */
    private void commitSubChoice() {
        getSharedPreferences("kitsunetv_player_prefs", MODE_PRIVATE).edit()
                .putString("pref_sub_engine", activeEngine)
                .putString("pref_sub_lang", activeSubLang)
                .putBoolean("pref_sub_enabled", subEnabled)
                .apply();
        applySubtitleSelection();
        Toast.makeText(this, "Subtitle diperbarui: " + (subEnabled ? activeSubLang.toUpperCase() + " · " + engineLabelShort() : "mati"), Toast.LENGTH_SHORT).show();
    }

    private Runnable subChoice(String lang, String engine, String url) {
        return () -> {
            subEnabled = true;
            activeSubLang = lang;
            activeEngine = engine;
            if (url != null && !url.isEmpty()) activeSubUrl = url;
            commitSubChoice();
        };
    }

    /** "google/gemini-2.0-flash-exp:free" -> "gemini-2.0-flash-exp". */
    private static String shortModelName(String m) {
        if (m == null) return "";
        String n = m.substring(m.lastIndexOf('/') + 1);
        int c = n.indexOf(':');
        return c > 0 ? n.substring(0, c) : n;
    }

    private void showSubtitleSheetTv() {
        List<SheetItem> items = new ArrayList<>();
        boolean none = enSourceSubUrl.isEmpty() && subtitleTracks.isEmpty() && customSubtitleName.isEmpty();
        if (none) {
            items.add(new SheetItem("Tidak ada subtitle bawaan").sub("dub".equalsIgnoreCase(activeStreamMode)
                    ? "Audio English Dub" : "Cari subtitle Indonesia atau masukkan URL di bawah"));
        }
        if (!idNativeSubUrl.isEmpty()) {
            items.add(new SheetItem("Indonesia · resmi").header("Asli / resmi").sub("Dari sumber stream")
                    .checked(subEnabled && "id".equals(activeSubLang) && "raw".equals(activeEngine) && idNativeSubUrl.equals(activeSubUrl))
                    .action(subChoice("id", "raw", idNativeSubUrl)));
        }
        if (!enSourceSubUrl.isEmpty()) {
            items.add(new SheetItem("AI Fansub").header("AI Fansub").sub("Terjemahan AI dari subtitle Inggris")
                    .value(hasAiKey ? shortModelName(configuredAiModel) : "Butuh key")
                    .checked(subEnabled && "id".equals(activeSubLang) && "ai".equals(activeEngine))
                    .action(() -> {
                        if (!hasAiKey) Toast.makeText(this, "API Key AI belum disetel. Memakai Smart Fansub & Merge sebagai cadangan.", Toast.LENGTH_LONG).show();
                        subChoice("id", "ai", enSourceSubUrl).run();
                    }));
            items.add(new SheetItem("Smart Fansub + Merge").header("Smart Fansub & Merge")
                    .sub("Rilis Indonesia digabung, sisanya diterjemahkan")
                    .checked(subEnabled && "id".equals(activeSubLang) && ("os_merge".equals(activeEngine) || "gtx+".equals(activeEngine) || "gtx".equals(activeEngine)))
                    .action(subChoice("id", "os_merge", enSourceSubUrl)));
            if (!enSourceSubUrl.equals(customSubtitleUrl)) {
                items.add(new SheetItem("English · sumber").header("Inggris asli").sub("Teks Inggris, tidak diterjemahkan · bahan AI Fansub")
                        .checked(subEnabled && "en".equals(activeSubLang) && "raw".equals(activeEngine))
                        .action(subChoice("en", "raw", enSourceSubUrl)));
            }
        }
        boolean otherHeader = false;
        for (int i = 0; i < subtitleTracks.size(); i++) {
            JSONObject s = subtitleTracks.get(i);
            String url = s.optString("url", "");
            if (url.equals(enSourceSubUrl) || url.equals(idNativeSubUrl) || url.equals(customSubtitleUrl)) continue;
            String lang = s.optString("lang", "").toLowerCase();
            final JSONObject track = s;
            Runnable pick = subChoice(lang.isEmpty() ? "en" : lang, "raw", url);
            SheetItem it = new SheetItem(s.optString("label", "Track " + (i + 1)))
                    .checked(subEnabled && "raw".equals(activeEngine) && url.equals(activeSubUrl))
                    .action(isEnglishTrack(track) ? () -> { useEnglishBase(track); pick.run(); } : pick);
            if (!otherHeader) { it.header("Bahasa lain"); otherHeader = true; }
            items.add(it);
        }
        if (!customSubtitleName.isEmpty()) {
            items.add(new SheetItem(customSubtitleName).header("Kustom").mono()
                    .checked(subEnabled && "custom".equals(activeSubLang))
                    .action(subChoice("custom", "raw", customSubtitleUrl)));
        }
        items.add(new SheetItem("Matikan subtitle").header("Nonaktif").checked(!subEnabled).action(() -> {
            subEnabled = false;
            commitSubChoice();
        }));

        if (subEnabled && !"raw".equals(activeEngine)) {
            items.add(new SheetItem("Terjemahkan ulang").divider().sub("Hapus cache terjemahan episode ini").action(() -> {
                Toast.makeText(this, "Menerjemahkan ulang subtitle dari awal...", Toast.LENGTH_SHORT).show();
                applySubtitleSelection(true);
            }));
        }
        SheetItem search = new SheetItem("Cari subtitle Indonesia").icon(R.drawable.ic_sheet_search_line).chevron()
                .action(this::showOpenSubtitlesSearchDialog);
        if (!(subEnabled && !"raw".equals(activeEngine))) search.divider();
        items.add(search);
        items.add(new SheetItem("Masukkan URL subtitle").icon(R.drawable.ic_sheet_plus).chevron().action(this::showCustomSubtitleUrlDialog));
        items.add(new SheetItem("Sinkron subtitle").value(formatOffsetId(subtitleOffsetMs)).chevron().action(this::showSubtitleOffsetPicker));
        items.add(new SheetItem("Gaya subtitle").chevron().action(this::showSubtitleStyleDialog));
        items.add(new SheetItem("Pengaturan AI Fansub").sub("Model, key, dan prompt").action(this::showPlayerAiSettingsDialog));

        String state = !subEnabled ? "nonaktif" : ("custom".equals(activeSubLang) ? "kustom" : activeSubLang.toUpperCase(java.util.Locale.ROOT) + " · " + engineLabelShort());
        showTvSheet("Subtitle & terjemahan", "Ep " + ep + " · " + state, items, this::showSubtitleSelectorDialog);
    }

    // ----- Pemilih TV: Gaya subtitle -----

    private void showSubtitleStyleSheetTv() {
        SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
        String pos = sp.getString("sub_pos", "low");
        String bg = normTvBg(sp.getString("sub_bg", "subtle"));
        String size = normTvSize(sp.getString("sub_size", "large"));
        List<SheetItem> items = new ArrayList<>();
        items.add(new SheetItem("Posisi").sub("Jarak dari tepi bawah video").value(pick(STYLE_POS_V, STYLE_POS_L, pos)).chevron()
                .action(() -> showStyleOptionSheetTv("Posisi", "Jarak dari tepi bawah video", "sub_pos", "low", STYLE_POS_V, STYLE_POS_L)));
        items.add(new SheetItem("Latar").sub("Kotak di belakang teks").value(pick(STYLE_BG_V, STYLE_BG_L, bg)).chevron()
                .action(() -> showStyleOptionSheetTv("Latar", "Kotak di belakang teks", "sub_bg", "subtle", STYLE_BG_V, STYLE_BG_L)));
        items.add(new SheetItem("Ukuran huruf").value(pick(STYLE_SIZE_V, STYLE_SIZE_L, size)).chevron()
                .action(() -> showStyleOptionSheetTv("Ukuran huruf", "Dilihat dari jarak sofa", "sub_size", "large", STYLE_SIZE_V, STYLE_SIZE_L)));
        items.add(new SheetItem("Lebar & tumpukan").sub("Lebar baris dan cara teks ditumpuk")
                .value(Math.round(tvSubWidthFraction(subWidthKey(sp)) * 100) + "% · " + subLinesValue(sp)).chevron()
                .action(this::showSubtitleWidthSheetTv));
        items.add(new SheetItem("Atur ulang ke bawaan").divider().icon(R.drawable.ic_sheet_refresh).action(() -> {
            subtitleOffsetMs = 0L;
            sp.edit().putString("sub_pos", "low").putString("sub_bg", "subtle").putString("sub_size", "large")
                    .putString("sub_wrap", "compact").putString("sub_width", "medium").putInt("sub_lines", 2).apply();
            applySubtitleStyle();
            updateSubStatusText(true);
            subtitleSyncRunnable.run();
            Toast.makeText(this, "Tampilan dan offset subtitle kembali ke bawaan", Toast.LENGTH_SHORT).show();
            showSubtitleStyleDialog();
        }).replace());
        previewSubtitleStyle(showTvSheet("Gaya subtitle", "Perubahan langsung terlihat di video", items,
                this::showSubtitleStyleDialog, 380, new String[]{"OK", "Ubah", "Back", "Kembali"}));
    }

    /** Figma "Lebar & tumpukan": grup Lebar maksimal (60/75/90%) dan Jumlah baris (2/3). */
    private void showSubtitleWidthSheetTv() {
        SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
        String w = subWidthKey(sp);
        int lines = subLinesValue(sp);
        List<SheetItem> items = new ArrayList<>();
        String[] wv = {"narrow", "medium", "wide"};
        String[] wl = {"Sempit", "Sedang", "Lebar"};
        String[] wp = {"60%", "75%", "90%"};
        for (int i = 0; i < wv.length; i++) {
            final String v = wv[i];
            SheetItem it = new SheetItem(wl[i]).value(wp[i]).checked(v.equals(w)).action(() -> {
                sp.edit().putString("sub_width", v).apply();
                applySubtitleStyle();
                pendingSheetFocusLabel = wl[java.util.Arrays.asList(wv).indexOf(v)];
                showSubtitleWidthSheetTv();
            }).replace();
            if (i == 0) it.header("Lebar maksimal");
            items.add(it);
        }
        int[] lv = {2, 3};
        for (int i = 0; i < lv.length; i++) {
            final int n = lv[i];
            SheetItem it = new SheetItem("Maks " + n + " baris").sub(n == 2 ? "Baris panjang dipecah otomatis" : null)
                    .checked(n == lines).action(() -> {
                        sp.edit().putInt("sub_lines", n).apply();
                        applySubtitleStyle();
                        pendingSheetFocusLabel = "Maks " + n + " baris";
                        showSubtitleWidthSheetTv();
                    }).replace();
            if (i == 0) it.header("Jumlah baris");
            items.add(it);
        }
        previewSubtitleStyle(showTvSheet("Lebar & tumpukan", "Atur bentuk blok subtitle", items, this::showSubtitleWidthSheetTv));
    }

    private static String normTvBg(String bg) { return "medium".equals(bg) ? "dark" : bg; }

    /** Nilai tersimpan yang tidak dikenal dibaca sebagai bawaan, sama seperti applySubtitleStyle(). */
    private static String normTvSize(String size) {
        return java.util.Arrays.asList(STYLE_SIZE_V).contains(size) ? size : "large";
    }

    /** Selama sheet gaya terbuka: teks contoh di video (bila tidak ada cue) + chip "Pratinjau langsung". */
    private void previewSubtitleStyle(TvSheet s) {
        subPreviewText = "Kita sudah berjalan sejauh ini.\nSedikit lagi tidak akan terasa jauh.";
        if (subPreviewChip == null) {
            TextView c = new TextView(this);
            c.setText("Pratinjau langsung");
            c.setTextSize(12);
            c.setTextColor(Palette.text);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Palette.alpha(Palette.bgRoot, 0xCC));
            bg.setCornerRadius(dpToPx(12));
            c.setBackground(bg);
            c.setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            lp.setMargins(dpToPx(24), dpToPx(20), 0, 0);
            ((FrameLayout) findViewById(android.R.id.content)).addView(c, lp);
            subPreviewChip = c;
        }
        subPreviewChip.setVisibility(View.VISIBLE);
        subPreviewChip.bringToFront();        refreshSubtitleText();
        subPreviewOwner = s;
        // Pratinjau harus terlihat apa adanya: sheet gaya tidak meredupkan video di belakangnya.
        Window pw = s.getWindow();
        if (pw != null) {
            pw.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            pw.setDimAmount(0f);
        }
        applySubtitleStyle();
        // OnDismiss Dialog berjalan async: bila sheet gaya berikutnya sudah terbuka, ia pemilik baru.
        s.onClose = () -> {
            if (subPreviewOwner != s) return;
            subPreviewOwner = null;
            subPreviewText = null;
            subPreviewChip.setVisibility(View.GONE);
            applySubtitleStyle();
            refreshSubtitleText();
        };
    }

    private TvSheet subPreviewOwner;

    // Pilihan gaya subtitle TV sesuai Figma KitsuneTV, kecuali ukuran huruf (lebih besar untuk jarak sofa).
    private static final String[] STYLE_POS_V = {"lowest", "low", "mid", "high"};
    private static final String[] STYLE_POS_L = {"Sangat bawah · 10dp", "Bawah · 22dp", "Sedang · 40dp", "Tinggi · 58dp"};
    private static final String[] STYLE_BG_V = {"thin", "subtle", "dark", "transparent"};
    private static final String[] STYLE_BG_L = {"Tipis · 15%", "Transparan sedang · 30%", "Gelap · 70%", "Tanpa kotak · 0%"};
    private static final String[] STYLE_SIZE_V = {"small", "medium", "large", "xlarge", "xxlarge", "jumbo", "max"};
    private static final String[] STYLE_SIZE_L = {"Kecil · 18sp", "Sedang · 22sp", "Besar · 26sp", "Sangat besar · 30sp",
            "Ekstra besar · 34sp", "Jumbo · 38sp", "Maksimal · 42sp"};

    private static String pick(String[] values, String[] labels, String cur) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(cur)) return labels[i].replaceAll("^.* · ", "");
        return "";
    }

    private void showStyleOptionSheetTv(String title, String subtitle, String key, String def, String[] values, String[] labels) {
        SharedPreferences sp = getSharedPreferences("kitsunetv_player_prefs", Context.MODE_PRIVATE);
        String cur = sp.getString(key, def);
        if ("sub_bg".equals(key)) cur = normTvBg(cur);
        if ("sub_size".equals(key)) cur = normTvSize(cur);
        List<SheetItem> items = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            String v = values[i];
            String[] parts = labels[i].split(" · ", 2);
            items.add(new SheetItem(parts[0]).value(parts.length > 1 ? parts[1] : "").checked(v.equals(cur)).action(() -> {
                sp.edit().putString(key, v).apply();
                applySubtitleStyle();
            }).thenBack());
        }
        previewSubtitleStyle(showTvSheet(title, subtitle, items, () -> showStyleOptionSheetTv(title, subtitle, key, def, values, labels)));
    }

    // ----- Pemilih TV: Sinkron subtitle -----

    /** "+0,5 dtk" gaya Indonesia. */
    private static String formatOffsetId(long ms) {
        if (ms == 0) return "0,0 dtk";
        return String.format(new java.util.Locale("in", "ID"), "%+.1f dtk", ms / 1000.0);
    }

    private void setSubtitleOffsetQuiet(long ms) {
        subtitleOffsetMs = Math.max(-300_000L, Math.min(300_000L, ms));
        updateSubStatusText(true);
        subtitleSyncRunnable.run();
    }

    private void showSubtitleSyncSheetTv() {
        final long anchorPos = player != null ? player.getCurrentPosition() : 0L;
        TvSheet s = openTvSheet("Sinkron subtitle", "Geser waktu subtitle terhadap suara",
                new String[]{"◀▶", "Geser", "OK", "Simpan", "Back", "Kembali"}, 380);
        LinearLayout rows = s.findViewById(R.id.tv_sheet_rows);
        TextView big = new TextView(this);
        big.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        big.setTextSize(30);
        big.setTextColor(Palette.text);
        big.setGravity(Gravity.CENTER);
        big.setPadding(0, dpToPx(4), 0, 0);
        rows.addView(big);
        TextView desc = new TextView(this);
        desc.setTextSize(12);
        desc.setTextColor(Palette.textMuted);
        desc.setGravity(Gravity.CENTER);
        desc.setPadding(0, dpToPx(2), 0, dpToPx(14));
        rows.addView(desc);
        Runnable refresh = () -> {
            big.setText(formatOffsetId(subtitleOffsetMs));
            String sec = String.format(new java.util.Locale("in", "ID"), "%.1f", Math.abs(subtitleOffsetMs) / 1000.0);
            desc.setText(subtitleOffsetMs == 0 ? "Sesuai waktu asli" : "Subtitle tampil " + sec + " detik lebih "
                    + (subtitleOffsetMs > 0 ? "lambat" : "cepat"));
        };
        refresh.run();

        LinearLayout steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.HORIZONTAL);
        long[] deltas = {-500, -100, 100, 500};
        String[] names = {"-0,5", "-0,1", "+0,1", "+0,5"};
        View focus = null;
        for (int i = 0; i < deltas.length; i++) {
            long dlt = deltas[i];
            TextView b = new TextView(this);
            b.setText(names[i]);
            b.setTypeface(Typeface.MONOSPACE);
            b.setTextSize(14);
            b.setTextColor(Palette.text);
            b.setGravity(Gravity.CENTER);
            b.setBackgroundResource(R.drawable.bg_tv_step);
            b.setFocusable(true);
            b.setClickable(true);
            b.setOnClickListener(v -> { setSubtitleOffsetQuiet(subtitleOffsetMs + dlt); refresh.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dpToPx(44), 1f);
            if (i > 0) lp.setMarginStart(dpToPx(8));
            steps.addView(b, lp);
            if (dlt == 100) focus = b;
        }
        rows.addView(steps);

        // ◀▶ di baris lain menggeser 0,1 detik.
        View.OnKeyListener nudge = (v, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                setSubtitleOffsetQuiet(subtitleOffsetMs + (code == KeyEvent.KEYCODE_DPAD_RIGHT ? 100 : -100));
                refresh.run();
                return true;
            }
            return false;
        };
        View spacer = new View(this);
        rows.addView(spacer, new LinearLayout.LayoutParams(1, dpToPx(10)));
        View reset = addTvSheetRow(rows, new SheetItem("Atur ulang ke 0").icon(R.drawable.ic_sheet_refresh).value("0,0").action(() -> {}));
        reset.setOnClickListener(v -> { setSubtitleOffsetQuiet(0); refresh.run(); });
        reset.setOnKeyListener(nudge);
        View div = new View(this);
        div.setBackgroundColor(Palette.border);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(1));
        dlp.setMargins(0, dpToPx(6), 0, dpToPx(6));
        rows.addView(div, dlp);
        View line = addTvSheetRow(rows, new SheetItem("Pilih baris dialog").icon(R.drawable.ic_sheet_list).sub("Tandai baris yang baru diucapkan").chevron());
        line.setOnClickListener(v -> s.goTo(this::showSubtitleSyncSheetTv, () -> showSubtitleLineSync(anchorPos)));
        line.setOnKeyListener(nudge);
        s.onClose = () -> {
            String lbl = subtitleOffsetMs == 0L ? "0.0s (Normal)" : formatOffsetId(subtitleOffsetMs);
            if (!s.leaving) Toast.makeText(this, "Offset waktu subtitle: " + lbl, Toast.LENGTH_SHORT).show();
        };
        s.show();
        if (focus != null) focus.requestFocus();
    }

    // ----- Pemilih TV: cari subtitle Indonesia -----

    private void showSubSearchResultsTv(List<JSONObject> found, int qEp) {
        showSubSearchResultsTv(found, qEp, null);
    }

    /** error != null: pencarian gagal (jaringan/timeout), bukan "tidak ditemukan". */
    private void showSubSearchResultsTv(List<JSONObject> found, int qEp, String error) {
        List<SheetItem> items = new ArrayList<>();
        if (found.isEmpty()) {
            items.add(error != null
                    ? new SheetItem("Pencarian gagal").sub(error).empty(R.drawable.ic_sheet_search_line)
                    : new SheetItem("Belum ada subtitle Indonesia").sub("AnimeTosho dan OpenSubtitles tidak punya file untuk episode ini.")
                            .empty(R.drawable.ic_sheet_search_line));
            if (!enSourceSubUrl.isEmpty()) {
                items.add(new SheetItem("Pakai AI Fansub").icon(R.drawable.ic_sheet_spark).sub("Terjemahkan dari subtitle Inggris")
                        .action(subChoice("id", "ai", enSourceSubUrl)));
            }
            items.add(new SheetItem("Masukkan URL subtitle").icon(R.drawable.ic_sheet_plus).chevron().action(this::showCustomSubtitleUrlDialog));
            items.add(new SheetItem("Cari lagi").icon(R.drawable.ic_sheet_refresh).replace().action(this::showOpenSubtitlesSearchDialog));
        }
        for (JSONObject it : found) {
            String prov = it.optString("source", it.optString("id", "").startsWith("at_") ? "AnimeTosho" : "OpenSubtitles");
            String name = it.optString("filename", "Subtitle #" + it.optString("file_id"));
            int dot = name.lastIndexOf('.');
            String ext = dot > 0 && name.length() - dot <= 5 ? name.substring(dot + 1).toUpperCase(java.util.Locale.ROOT) : "";
            int dl = it.optInt("downloads", 0);
            String sub = prov + (ext.isEmpty() ? "" : " · " + ext) + (dl > 0 ? " · " + dl + " unduhan" : "");
            items.add(new SheetItem(name).mono().sub(sub).action(() -> mergeOpenSubtitleRelease(it)));
        }
        showTvSheet("Subtitle Bahasa Indonesia", "Episode " + qEp
                        + (found.isEmpty() ? "" : " · " + found.size() + " hasil"),
                items, () -> showSubSearchResultsTv(found, qEp, error), 440, new String[]{"OK", "Pakai", "Back", "Kembali"});
    }

    // ----- Dialog TV: Masukkan URL subtitle -----

    private void showCustomSubtitleUrlDialogTv() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(tvDialogText("Masukkan URL subtitle", 18, Palette.text, true));
        TextView desc = tvDialogText("Format .srt, .ass, atau .vtt. Subtitle dimuat untuk Ep " + ep + " saja.", 13, Palette.textMuted, false);
        desc.setPadding(0, dpToPx(6), 0, dpToPx(14));
        c.addView(desc);
        EditText input = new EditText(this);
        input.setHint("https://…/subtitle.srt");
        input.setTypeface(Typeface.MONOSPACE);
        input.setTextSize(14);
        input.setTextColor(Palette.text);
        input.setHintTextColor(Palette.textHint);
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        input.setBackgroundResource(R.drawable.bg_tv_input);
        input.setPadding(dpToPx(14), dpToPx(12), dpToPx(14), dpToPx(12));
        c.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Blok "Atau kirim dari HP": QR ke server LAN sekali pakai (PhoneSetupServer), URL masuk ke kolom.
        LinearLayout phone = new LinearLayout(this);
        phone.setOrientation(LinearLayout.HORIZONTAL);
        phone.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable pbg = new GradientDrawable();
        pbg.setColor(Palette.surface);
        pbg.setCornerRadius(dpToPx(10));
        phone.setBackground(pbg);
        phone.setPadding(dpToPx(12), dpToPx(10), dpToPx(14), dpToPx(10));
        ImageView qr = new ImageView(this);
        qr.setVisibility(View.GONE);
        phone.addView(qr, new LinearLayout.LayoutParams(dpToPx(80), dpToPx(80)));
        LinearLayout pcol = new LinearLayout(this);
        pcol.setOrientation(LinearLayout.VERTICAL);
        pcol.setPadding(dpToPx(14), 0, 0, 0);
        pcol.addView(tvDialogText("Atau kirim dari HP", 14, Palette.text, true));
        TextView pinfo = tvDialogText("Menyiapkan QR…", 12, Palette.textMuted, false);
        pinfo.setPadding(0, dpToPx(2), 0, 0);
        pcol.addView(pinfo);
        phone.addView(pcol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.setMargins(0, dpToPx(12), 0, 0);
        c.addView(phone, plp);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(0, dpToPx(18), 0, 0);
        c.addView(btns);
        TvSheet s = openTvCenterDialog(c, 600, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        final View[] loadBtn = new View[1];
        PhoneSetupServer srv = new PhoneSetupServer("URL subtitle",
                "Tempel URL subtitle (.srt, .ass, atau .vtt) untuk Ep " + ep + ", lalu kirim.",
                new PhoneSetupServer.Listener() {
                    @Override
                    public String onKey(String value) {
                        if (!value.matches("(?i)https?://.+")) return "bukan URL http(s)";
                        runOnUiThread(() -> {
                            if (!s.isShowing()) return;
                            input.setText(value);
                            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                                    .hideSoftInputFromWindow(input.getWindowToken(), 0);
                            qr.setVisibility(View.GONE); // server sekali pakai sudah berhenti
                            pinfo.setText("URL diterima dari HP. Tekan Muat subtitle.");
                            if (loadBtn[0] != null) loadBtn[0].requestFocus();
                        });
                        return null;
                    }

                    @Override
                    public void onStopped() {
                        runOnUiThread(() -> {
                            if (s.isShowing() && input.getText().length() == 0) {
                                qr.setVisibility(View.GONE);
                                pinfo.setText("Waktu QR habis. Buka lagi dialog ini untuk QR baru.");
                            }
                        });
                    }
                });
        s.onClose = srv::stop;
        new Thread(() -> {
            String u;
            try { u = srv.start(); } catch (Exception e) { u = null; }
            final android.graphics.Bitmap bmp = u != null ? MainActivity.qrBitmap(u, dpToPx(80)) : null;
            runOnUiThread(() -> {
                if (!s.isShowing()) { srv.stop(); return; }
                if (bmp == null) {
                    pinfo.setText("TV belum terhubung ke Wi-Fi/LAN, jadi QR tidak tersedia.");
                    return;
                }
                qr.setImageBitmap(bmp);
                qr.setVisibility(View.VISIBLE);
                pinfo.setText("Pindai QR, tempel URL di HP, lalu tekan Kirim. URL langsung muncul di sini.");
            });
        }, "sub-url-qr").start();
        Runnable load = () -> {
            String url = input.getText().toString().trim();
            if (url.isEmpty()) {
                Toast.makeText(this, "URL subtitle tidak boleh kosong", Toast.LENGTH_SHORT).show();
                return;
            }
            s.dismiss();
            loadCustomSubtitleFromUrl(url);
        };
        loadBtn[0] = makeTvButton("Muat subtitle", true, load);
        btns.addView(loadBtn[0], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(44)));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(44));
        glp.setMarginStart(dpToPx(10));
        btns.addView(makeTvButton("Batal", false, s::back), glp);
        input.setOnEditorActionListener((v, id, ev) -> { load.run(); return true; });
        // Keyboard baru muncul saat kolom ditekan OK, agar QR dan tombol tidak tertutup.
        if (s.getWindow() != null) s.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        s.show();
        input.requestFocus();
    }

    // ----- Dialog TV: Lanjutkan menonton? -----

    private static String mmss(long ms) {
        long sec = Math.max(0, ms) / 1000;
        return String.format(java.util.Locale.US, "%02d:%02d", sec / 60, sec % 60);
    }

    /** Dialog Lanjutkan menonton (TV) sedang tampil: video tidak boleh berjalan di belakangnya. */
    private boolean resumePromptOpen;
    private Player resumeHoldPlayer;
    private final Player.Listener resumeHoldListener = new Player.Listener() {
        @Override public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) { holdForResumePrompt(); }
        @Override public void onIsPlayingChanged(boolean isPlaying) { holdForResumePrompt(); }
        @Override public void onPlaybackStateChanged(int state) { holdForResumePrompt(); }
    };

    /** Pemutar bisa mulai sendiri setelah siap (prepare/playWhenReady); tahan selama dialog terbuka. */
    private void holdForResumePrompt() {
        if (resumePromptOpen && player != null && player.getPlayWhenReady()) player.setPlayWhenReady(false);
    }

    private void endResumePrompt(boolean play) {
        resumePromptOpen = false;
        if (play && player != null) player.play();
    }

    private void showResumeDialogTv(long savedMs, Runnable resume, Runnable restart, Runnable cancel) {
        // Video dijeda selama dialog tampil (Figma: video diam di balik scrim); tiap pilihan memutar lagi.
        resumePromptOpen = true;
        if (player != null) {
            if (resumeHoldPlayer != player) {
                if (resumeHoldPlayer != null) resumeHoldPlayer.removeListener(resumeHoldListener);
                player.addListener(resumeHoldListener);
                resumeHoldPlayer = player;
            }
            player.setPlayWhenReady(false);
        }
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(tvDialogText("Lanjutkan menonton?", 20, Palette.text, true));
        long dur = player != null ? player.getDuration() : 0;
        if (dur <= 0 || dur == androidx.media3.common.C.TIME_UNSET) dur = resumeDurationMs;
        String meta = "Terakhir di " + mmss(savedMs) + (dur > 0 ? " dari " + mmss(dur) : "")
                + (title != null && !title.isEmpty() ? " · " + title + ", Episode " + ep : "");
        TextView m = tvDialogText(meta, 14, Palette.textSecondary, false);
        m.setPadding(0, dpToPx(8), 0, dpToPx(24));
        c.addView(m);
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        c.addView(btns);
        TvSheet s = openTvCenterDialog(c, 440, Gravity.CENTER);
        s.restoreControls = false;
        s.onClose = () -> resumePromptOpen = false;
        TextView go = makeTvButton("Lanjutkan (" + mmss(savedMs) + ")", true, () -> { resumePromptOpen = false; s.dismiss(); resume.run(); endResumePrompt(true); });
        btns.addView(go, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(44)));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(44));
        glp.setMarginStart(dpToPx(10));
        btns.addView(makeTvButton("Mulai dari awal", false, () -> { resumePromptOpen = false; s.dismiss(); restart.run(); endResumePrompt(true); }), glp);
        s.setOnCancelListener(x -> { resumePromptOpen = false; cancel.run(); endResumePrompt(true); });
        s.show();
        go.requestFocus();
    }

    private void showPlayerSettingsSheetTv(String qLabel, String spdLabel, String subLabel, String offsetLabel,
                                           String autoSkipLabel, SharedPreferences sp, boolean autoSkip) {
        tvSheetStack.clear();
        // Format nilai sesuai Figma: kualitas huruf kecil, kecepatan "1.0×", subtitle nama bahasa, gaya = ukuran huruf.
        qLabel = activeQuality == null || activeQuality.isEmpty() || "best".equalsIgnoreCase(activeQuality)
                || "auto".equalsIgnoreCase(activeQuality) ? "Auto" : activeQuality.toLowerCase(java.util.Locale.ROOT);
        spdLabel = formatSpeedLabel(currentPlaybackSpeed).replace('x', '\u00d7');
        subLabel = subLabelTv();
        // pick() mengambil bagian setelah " · " (mis. "26sp"); di sini yang dipakai nama ukurannya ("Besar").
        String styleLabel = "";
        String sizeKey = normTvSize(sp.getString("sub_size", "large"));
        for (int i = 0; i < STYLE_SIZE_V.length; i++) {
            if (STYLE_SIZE_V[i].equals(sizeKey)) styleLabel = STYLE_SIZE_L[i].replaceAll(" · .*$", "");
        }
        final TvSheet d = openTvSheet("Pengaturan pemutar", "Ep " + ep + " · " + activeStreamMode.toUpperCase() + " · " + qLabel,
                new String[]{"OK", "Ubah", "Back", "Tutup"}, 380);
        LinearLayout rows = d.findViewById(R.id.tv_sheet_rows);

        if (hasNextEpisode()) addSheetRow(d, rows, R.drawable.ic_skip_next, "Episode berikutnya", "Ep " + getNextEpisodeNumber(), false, this::playNextEpisode);
        if (hasPrevEpisode()) addSheetRow(d, rows, R.drawable.ic_replay_10, "Episode sebelumnya", "Ep " + getPrevEpisodeNumber(), false, this::playPrevEpisode);
        addSheetRow(d, rows, R.drawable.ic_sheet_hd, "Kualitas", qLabel, true, this::showQualitySelectorDialog);
        addSheetRow(d, rows, R.drawable.ic_sheet_gauge, "Kecepatan", spdLabel, true, this::showSpeedSelectorDialog);
        addSheetRow(d, rows, R.drawable.ic_sheet_subtitles, "Subtitle & terjemahan", subLabel, true, this::showSubtitleSelectorDialog);
        addSheetRow(d, rows, R.drawable.ic_sheet_style, "Gaya subtitle", styleLabel, true, this::showSubtitleStyleDialog);
        addSheetRow(d, rows, R.drawable.ic_sheet_clock, "Sinkronisasi subtitle", formatOffsetId(subtitleOffsetMs), true, this::showSubtitleOffsetPicker);
        addSheetRow(d, rows, R.drawable.ic_pip, "Rasio layar", getAspectLabel(), false, this::cycleAspectRatio);
        addSheetRow(d, rows, R.drawable.ic_skip_next, "Lewati OP/ED otomatis", autoSkipLabel, false, () -> {
            boolean n = !autoSkip;
            sp.edit().putBoolean("auto_skip_op_ed", n).apply();
            autoSkipOpEd = n;
            Toast.makeText(this, "Otomatis Lewati OP/ED: " + (n ? "Aktif" : "Mati"), Toast.LENGTH_SHORT).show();
        });

        View div = new View(this);
        div.setBackgroundColor(Palette.border);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(1));
        dlp.setMargins(0, dpToPx(8), 0, dpToPx(8));
        rows.addView(div, dlp);

        boolean anipmOn = sp.getBoolean("pref_source_anipm", false);
        View toggle = addSheetRow(d, rows, R.drawable.ic_server, "Putar via ani.pm", anipmOn ? "Aktif" : "Mati", false, null);
        TextView desc = new TextView(this);
        desc.setText("Sama dengan Menu → Sumber ani.pm. Berlaku mulai pemutaran berikutnya.");
        desc.setTextColor(Palette.textMuted);
        desc.setTextSize(12);
        desc.setPadding(dpToPx(42), 0, dpToPx(12), dpToPx(6));
        rows.addView(desc);
        toggle.setOnClickListener(v -> {
            boolean n = !sp.getBoolean("pref_source_anipm", false);
            sp.edit().putBoolean("pref_source_anipm", n).apply();
            TextView val = v.findViewWithTag("ps_value");
            if (val != null) {
                val.setText(n ? "Aktif" : "Mati");
                val.setTextColor(n ? Palette.accentText : Palette.textSecondary);
            }
        });
        TextView tv = toggle.findViewWithTag("ps_value");
        if (tv != null && anipmOn) tv.setTextColor(Palette.accentText);
        addSheetRow(d, rows, R.drawable.ic_play, "Pindah ke ani.pm sekarang", "", false, () -> openAnipm(ANIPM_MANUAL));

        d.show();
        View back = takePendingSheetFocus(rows);
        if (back != null) back.requestFocus();
        else if (rows.getChildCount() > 0) rows.getChildAt(0).requestFocus();
    }

    /** Satu baris sheet: ikon, label, nilai mono di kanan, chevron bila membuka sub-dialog. */
    private View addSheetRow(Dialog d, LinearLayout rows, int icon, String label, String value, boolean opensSub, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(dpToPx(12), 0, dpToPx(12), 0);
        row.setBackgroundResource(R.drawable.bg_tv_sheet_row);
        row.setFocusable(true);
        row.setClickable(true);
        row.setContentDescription(label);
        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setColorFilter(Palette.textMuted);
        row.addView(ic, new LinearLayout.LayoutParams(dpToPx(18), dpToPx(18)));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(Palette.text);
        l.setTextSize(14);
        l.setSingleLine(true);
        l.setPadding(dpToPx(12), 0, dpToPx(8), 0);
        row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = new TextView(this);
        v.setTag("ps_value");
        v.setText(value);
        v.setTextColor(Palette.textSecondary);
        v.setTextSize(12);
        v.setTypeface(android.graphics.Typeface.MONOSPACE);
        v.setSingleLine(true);
        row.addView(v);
        if (opensSub) {
            TextView ch = new TextView(this);
            ch.setText("›");
            ch.setTextColor(Palette.textMuted);
            ch.setTextSize(16);
            ch.setPadding(dpToPx(8), 0, 0, 0);
            row.addView(ch);
        }
        if (action != null) row.setOnClickListener(x -> {
            if (opensSub && d instanceof TvSheet) {
                ((TvSheet) d).goTo(this::showPlayerUnifiedSettingsDialog, action, label);
                return;
            }
            d.dismiss();
            action.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(48));
        lp.bottomMargin = dpToPx(2);
        rows.addView(row, lp);
        return row;
    }

    private String getAspectLabel() {
        if (currentResizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
            return "Perbesar";
        } else if (currentResizeMode == AspectRatioFrameLayout.RESIZE_MODE_FILL) {
            return "Regang";
        } else {
            return "Pas";
        }
    }

    private void ensureEpisodeListLoaded() {
        if ((!episodeList.isEmpty() && episodeList.size() > 1) || isEpisodeListLoading || slug == null || slug.isEmpty()) return;
        isEpisodeListLoading = true;
        new Thread(() -> {
            try {
                String u = "http://127.0.0.1:8767/api/anime/" + URLEncoder.encode(slug, "UTF-8") + "/episodes";
                HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(12000);
                int code = conn.getResponseCode();
                InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
                if (is != null) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                    reader.close();
                    JSONObject res = new JSONObject(sb.toString());
                    if (res.optBoolean("success")) {
                        JSONArray epsArr = res.getJSONObject("data").getJSONArray("episodes");
                        List<Integer> list = new ArrayList<>();
                        for (int i = 0; i < epsArr.length(); i++) {
                            list.add(epsArr.getJSONObject(i).getInt("ep"));
                        }
                        java.util.Collections.sort(list);
                        runOnUiThread(() -> {
                            if (!list.isEmpty()) {
                                episodeList.clear();
                                episodeList.addAll(list);
                                updateExoButtonStates();
                                preResolveNeighbors();
                                updatePortraitEpisodeDisplay();
                            }
                        });
                    }
                }
                conn.disconnect();
            } catch (Exception ignored) {}
            isEpisodeListLoading = false;
        }).start();
    }

    private boolean hasNextEpisode() {
        if (episodeList != null && !episodeList.isEmpty()) {
            int idx = episodeList.indexOf(ep);
            if (idx >= 0) {
                return idx < episodeList.size() - 1;
            }
            for (int e : episodeList) {
                if (e > ep) return true;
            }
            return false;
        }
        return true;
    }

    private boolean hasPrevEpisode() {
        if (episodeList != null && !episodeList.isEmpty()) {
            int idx = episodeList.indexOf(ep);
            if (idx >= 0) {
                return idx > 0;
            }
            for (int e : episodeList) {
                if (e < ep) return true;
            }
            return ep > 1;
        }
        return ep > 1;
    }

    private int getNextEpisodeNumber() {
        if (episodeList != null && !episodeList.isEmpty()) {
            int idx = episodeList.indexOf(ep);
            if (idx >= 0 && idx < episodeList.size() - 1) {
                return episodeList.get(idx + 1);
            }
            for (int e : episodeList) {
                if (e > ep) return e;
            }
        }
        return ep + 1;
    }

    private int getPrevEpisodeNumber() {
        if (episodeList != null && !episodeList.isEmpty()) {
            int idx = episodeList.indexOf(ep);
            if (idx > 0) {
                return episodeList.get(idx - 1);
            }
            int prev = -1;
            for (int e : episodeList) {
                if (e < ep) {
                    if (prev == -1 || e > prev) prev = e;
                }
            }
            if (prev != -1) return prev;
        }
        return Math.max(1, ep - 1);
    }

    private void playNextEpisode() {
        int nextEp = getNextEpisodeNumber();
        switchEpisode(nextEp);
    }

    private void playPrevEpisode() {
        int prevEp = getPrevEpisodeNumber();
        switchEpisode(prevEp);
    }

    private void switchEpisode(int targetEp) {
        hideEpisodeStrip();
        if (ep == targetEp) return;
        performHapticClick();
        recordWatchProgress(true);
        ep = targetEp;
        hasPromptedResume = false;
        unansweredResumeMs = 0;
        pendingResumePosMs = -1;
        checkAndPromptResume();

        currentResolveLoadId++;
        final int thisResolveId = currentResolveLoadId;

        currentSubLoadId++;
        currentCues = new ArrayList<>();
        if (tvSubtitles != null) {
            tvSubtitles.setText("");
            tvSubtitles.setVisibility(View.GONE);
        }
        rawStreamUrl = "";
        activeSubUrl = "";
        masterStreamUrl = "";
        subtitleTracks.clear();
        hasFallbackAttempted = false;
        hasAutoRetriedStream = false;
        consecutiveRecoveryAttempts = 0;
        introStartMs = 0;
        introEndMs = 0;
        outroStartMs = 0;
        outroEndMs = 0;
        hasAutoSkippedIntro = false;
        hasAutoSkippedOutro = false;
        currentSkipTargetMs = 0;
        if (btnSkipOpEd != null) {
            btnSkipOpEd.setVisibility(View.GONE);
        }
        upNextCancelled = false;
        hideUpNext();

        if (player != null) {
            player.stop();
            player.clearMediaItems();
        }

        if (title != null && !title.isEmpty()) {
            tvPlayerTitle.setText(TabletUi.is(this) ? title : title + " - Ep " + ep);
        } else {
            tvPlayerTitle.setText("Episode " + ep);
        }

        updatePortraitEpisodeDisplay();
        updateExoButtonStates();

        if (layoutBuffering != null) {
            layoutBuffering.setVisibility(View.VISIBLE);
            if (tvBufferingText != null) {
                tvBufferingText.setText("MEMUAT EPISODE " + ep + "...");
                tvBufferingText.setVisibility(View.VISIBLE);
            }
        }

        // Rekam episode baru ke riwayat
        new Thread(() -> {
            try {
                JSONObject b = new JSONObject();
                b.put("slug", slug != null ? slug : "");
                b.put("title", title != null ? title : "");
                b.put("episode", ep);
                b.put("mode", (requestMode != null && !requestMode.isEmpty()) ? requestMode : "sub");
                b.put("poster", poster != null ? poster : "");
                b.put("type", type != null ? type : "");
                b.put("progress", 0);

                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/history").openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.setConnectTimeout(3000);
                java.io.OutputStream os = conn.getOutputStream();
                os.write(b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                os.close();
                conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {}
        }).start();

        resolveAndPlayStream(thisResolveId);
    }

    /**
     * Pre-resolve URL episode sebelum (N-1) dan sesudah (N+1) secara background.
     * ZERO VIDEO PRE-BUFFERING:
     * Hanya meminta metadata JSON stream/subtitle ke server backend lokal (yang akan
     * di-scrape & disimpan ke SQLite episode_cache). Tidak mengunduh segmen video .ts
     * atau buffer video ExoPlayer untuk menjaga konsumsi RAM dan kuota tetap minimal.
     */
    private final Runnable preResolveRunnable = this::executePreResolveNeighbors;

    private void preResolveNeighbors() {
        if (TvFocusHelper.isTv(this)) {
            // Pada TV, tunda preResolve 20 detik setelah pemutaran stabil agar tidak berebut CPU/RAM hardware decoder
            handler.removeCallbacks(preResolveRunnable);
            handler.postDelayed(preResolveRunnable, 20_000);
            return;
        }
        executePreResolveNeighbors();
    }

    private void executePreResolveNeighbors() {
        final String currentSlug = (slug != null) ? slug : "";
        final String currentTitle = (title != null) ? title : "";
        final String currentQ = (activeQuality != null && !activeQuality.isEmpty()) ? activeQuality : "best";
        final String currentMode = (requestMode != null && !requestMode.isEmpty()) ? requestMode : "sub";

        if (currentSlug.isEmpty()) return;

        List<Integer> targets = new ArrayList<>();
        if (hasNextEpisode()) {
            targets.add(getNextEpisodeNumber());
        }
        if (hasPrevEpisode()) {
            targets.add(getPrevEpisodeNumber());
        }

        if (targets.isEmpty()) return;

        new Thread(() -> {
            for (int targetEp : targets) {
                try {
                    String u = "http://127.0.0.1:8767/api/stream/resolve?slug="
                            + URLEncoder.encode(currentSlug, "UTF-8")
                            + "&ep=" + targetEp
                            + "&mode=" + URLEncoder.encode(currentMode, "UTF-8")
                            + "&q=" + URLEncoder.encode(currentQ, "UTF-8")
                            + (currentTitle != null && !currentTitle.isEmpty() ? "&title=" + URLEncoder.encode(currentTitle, "UTF-8") : "");
                    HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(20000);
                    int respCode = conn.getResponseCode();
                    if (respCode == 200) {
                        BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                        while (r.readLine() != null) {}
                        r.close();
                    }
                    conn.disconnect();
                } catch (Exception ignored) {}
            }
        }).start();
    }

    private void updatePortraitEpisodeDisplay() {
        if (TvFocusHelper.isTv(this) || layoutPortraitBottom == null) return;

        if (title != null && !title.isEmpty()) {
            if (tvPortraitAnimeTitle != null) tvPortraitAnimeTitle.setText(title);
        }
        if (tvPortraitCurrentEp != null) {
            tvPortraitCurrentEp.setText("Memutar Episode " + ep);
        }

        if (episodeList == null || episodeList.isEmpty()) {
            if (tvPortraitEpCount != null) tvPortraitEpCount.setText("Daftar Episode");
            return;
        }

        if (tvPortraitEpCount != null) {
            tvPortraitEpCount.setText("Daftar Episode (" + episodeList.size() + ")");
        }

        // Build ranges if size > 30
        if (episodeList.size() > 30) {
            portraitRanges.clear();
            int minEp = episodeList.get(0);
            int maxEp = episodeList.get(episodeList.size() - 1);
            int rangeSize = 30;
            PortraitEpisodeRange foundActiveRange = null;
            for (int s = minEp; s <= maxEp; s += rangeSize) {
                int e = Math.min(s + rangeSize - 1, maxEp);
                PortraitEpisodeRange r = new PortraitEpisodeRange(s, e);
                portraitRanges.add(r);
                if (ep >= s && ep <= e) {
                    foundActiveRange = r;
                }
            }
            if (activePortraitRange == null || foundActiveRange != null) {
                activePortraitRange = foundActiveRange != null ? foundActiveRange : portraitRanges.get(0);
            }
            if (rvPortraitRanges != null) {
                rvPortraitRanges.setVisibility(View.VISIBLE);
                if (portraitRangeAdapter != null) {
                    portraitRangeAdapter.setRanges(portraitRanges, activePortraitRange);
                }
            }
        } else {
            activePortraitRange = null;
            if (rvPortraitRanges != null) {
                rvPortraitRanges.setVisibility(View.GONE);
            }
        }

        // Filter list based on range
        List<Integer> filtered = new ArrayList<>();
        for (int e : episodeList) {
            if (activePortraitRange == null || (e >= activePortraitRange.start && e <= activePortraitRange.end)) {
                filtered.add(e);
            }
        }

        if (!isPortraitAscending) {
            java.util.Collections.reverse(filtered);
        }

        if (portraitEpisodeAdapter != null) {
            portraitEpisodeAdapter.setEpisodes(filtered);
            int targetPos = filtered.indexOf(ep);
            if (targetPos >= 0 && rvPortraitEpisodes != null) {
                rvPortraitEpisodes.scrollToPosition(targetPos);
            }
        }
    }

    private class PortraitEpisodeAdapter extends RecyclerView.Adapter<PortraitEpisodeAdapter.EpViewHolder> {
        private final List<Integer> items = new ArrayList<>();
        private final java.util.Set<Integer> watchedSet = new java.util.HashSet<>();

        public void setEpisodes(List<Integer> list) {
            items.clear();
            watchedSet.clear();
            if (list != null) {
                items.addAll(list);
                for (int itemEp : list) {
                    if (watchedEps.contains(itemEp)) watchedSet.add(itemEp);
                }
            }
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public EpViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = getLayoutInflater().inflate(R.layout.item_episode, parent, false);
            return new EpViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull EpViewHolder holder, int position) {
            int itemEp = items.get(position);
            holder.tvTitle.setText(String.valueOf(itemEp));

            if (itemEp == ep) {
                // Active playing episode: Apple Blue highlight
                holder.card.setCardBackgroundColor(0xFF2A2620);
                holder.card.setStrokeColor(Palette.accent);
                holder.card.setStrokeWidth(dpToPx(1));
                holder.tvTitle.setTextColor(Palette.accentText);
                holder.tvBadge.setVisibility(View.VISIBLE);
                holder.tvBadge.setText("MEMUTAR");
                holder.tvBadge.setTextColor(Palette.accentText);
            } else if (watchedSet.contains(itemEp)) {
                // Watched episode
                holder.card.setCardBackgroundColor(0xFF18181C);
                holder.card.setStrokeColor(0xFF26262C);
                holder.card.setStrokeWidth(dpToPx(1));
                holder.tvTitle.setTextColor(0xFF8E8E93);
                holder.tvBadge.setVisibility(View.VISIBLE);
                holder.tvBadge.setText("DITONTON");
                holder.tvBadge.setTextColor(0xFF6FBF8A);
            } else {
                // Unwatched episode
                holder.card.setCardBackgroundColor(Palette.surfaceElevated);
                holder.card.setStrokeColor(0xFF2C2C34);
                holder.card.setStrokeWidth(dpToPx(1));
                holder.tvTitle.setTextColor(0xFFF5F5F7);
                holder.tvBadge.setVisibility(View.GONE);
            }

            holder.itemView.setOnClickListener(v -> {
                if (itemEp != ep) {
                    HapticHelper.performClick(v);
                    switchEpisode(itemEp);
                }
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class EpViewHolder extends RecyclerView.ViewHolder {
            com.google.android.material.card.MaterialCardView card;
            TextView tvTitle;
            TextView tvBadge;

            public EpViewHolder(@NonNull View itemView) {
                super(itemView);
                card = itemView.findViewById(R.id.card_episode);
                tvTitle = itemView.findViewById(R.id.tv_ep_title);
                tvBadge = itemView.findViewById(R.id.tv_ep_status_badge);
            }
        }
    }

    private class PortraitRangeAdapter extends RecyclerView.Adapter<PortraitRangeAdapter.RangeViewHolder> {
        private final List<PortraitEpisodeRange> ranges = new ArrayList<>();
        private PortraitEpisodeRange selectedRange;

        public void setRanges(List<PortraitEpisodeRange> list, PortraitEpisodeRange selected) {
            ranges.clear();
            if (list != null) ranges.addAll(list);
            this.selectedRange = selected;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public RangeViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = getLayoutInflater().inflate(R.layout.item_range_chip, parent, false);
            return new RangeViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RangeViewHolder holder, int position) {
            PortraitEpisodeRange r = ranges.get(position);
            holder.tvLabel.setText(r.label);
            boolean isSel = (selectedRange != null && selectedRange.label.equals(r.label));
            if (isSel) {
                holder.card.setCardBackgroundColor(0xFF2A2620);
                holder.card.setStrokeColor(Palette.accent);
                holder.tvLabel.setTextColor(Palette.accentText);
            } else {
                holder.card.setCardBackgroundColor(Palette.surfaceElevated);
                holder.card.setStrokeColor(0xFF2C2C34);
                holder.tvLabel.setTextColor(0xFFA1A1A6);
            }
            holder.itemView.setOnClickListener(v -> {
                HapticHelper.performTick(v);
                selectedRange = r;
                activePortraitRange = r;
                notifyDataSetChanged();
                updatePortraitEpisodeDisplay();
            });
        }

        @Override
        public int getItemCount() {
            return ranges.size();
        }

        class RangeViewHolder extends RecyclerView.ViewHolder {
            com.google.android.material.card.MaterialCardView card;
            TextView tvLabel;

            public RangeViewHolder(@NonNull View itemView) {
                super(itemView);
                card = itemView.findViewById(R.id.card_range_chip);
                tvLabel = itemView.findViewById(R.id.tv_range_label);
            }
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            ImageLoader.trimMemory();
            if (TvFocusHelper.isTv(this)) {
                new Thread(() -> {
                    try {
                        Class<?> pyClass = Class.forName("com.chaquo.python.Python");
                        if ((Boolean) pyClass.getMethod("isStarted").invoke(null)) {
                            Object pyInstance = pyClass.getMethod("getInstance").invoke(null);
                            Object launcherMod = pyClass.getMethod("getModule", String.class).invoke(pyInstance, "server_launcher");
                            launcherMod.getClass().getMethod("callAttr", String.class, Object[].class).invoke(launcherMod, "trim_memory", new Object[]{});
                        }
                    } catch (Throwable ignored) {}
                }).start();
            }
        }
    }
}
