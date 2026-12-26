package id.kitsunetv.app;

import android.content.Context;
import android.os.Handler;

import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DecoderReuseEvaluation;
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer;
import androidx.media3.exoplayer.video.VideoRendererEventListener;

import java.util.Locale;

/**
 * Renderer video yang membuat decoder baru saat resolusi berubah, khusus decoder MStar.
 *
 * Media3 biasanya memakai ulang decoder yang sama ketika kualitas berganti. Di Xiaomi
 * MiTV-MOSR4 (OMX.MS.AVC.Decoder) gambar menjadi hitam setelah turun dari 1080p ke 360p,
 * padahal suara dan waktu tetap berjalan. Memutar 360p dengan decoder baru normal.
 * Buffer dan suara tidak ikut direset, jadi tidak perlu stop() dan prepare().
 */
@UnstableApi
final class ResolutionSafeVideoRenderer extends MediaCodecVideoRenderer {

    private static final String MSTAR_DECODER_PREFIX = "omx.ms.";

    ResolutionSafeVideoRenderer(
            Context context,
            MediaCodecAdapter.Factory codecAdapterFactory,
            MediaCodecSelector mediaCodecSelector,
            long allowedJoiningTimeMs,
            boolean enableDecoderFallback,
            Handler eventHandler,
            VideoRendererEventListener eventListener,
            int maxDroppedFramesToNotify) {
        super(context, codecAdapterFactory, mediaCodecSelector, allowedJoiningTimeMs,
                enableDecoderFallback, eventHandler, eventListener, maxDroppedFramesToNotify);
    }

    @Override
    protected DecoderReuseEvaluation canReuseCodec(
            MediaCodecInfo codecInfo, Format oldFormat, Format newFormat) {
        DecoderReuseEvaluation evaluation = super.canReuseCodec(codecInfo, oldFormat, newFormat);
        if (evaluation.result == DecoderReuseEvaluation.REUSE_RESULT_NO
                || !needsNewDecoder(codecInfo.name, oldFormat, newFormat)) {
            return evaluation;
        }
        return new DecoderReuseEvaluation(
                codecInfo.name,
                oldFormat,
                newFormat,
                DecoderReuseEvaluation.REUSE_RESULT_NO,
                DecoderReuseEvaluation.DISCARD_REASON_APP_OVERRIDE);
    }

    static boolean needsNewDecoder(String decoderName, Format oldFormat, Format newFormat) {
        return decoderName != null
                && decoderName.toLowerCase(Locale.ROOT).startsWith(MSTAR_DECODER_PREFIX)
                && (oldFormat.width != newFormat.width || oldFormat.height != newFormat.height);
    }
}
