package id.kitsunetv.app;

import static org.junit.Assert.assertEquals;

import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.exoplayer.DecoderReuseEvaluation;
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

/** Ganti resolusi di decoder MStar harus membuat decoder baru; decoder lain tetap dipakai ulang. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
public class ResolutionSafeVideoRendererTest {

    private static final String MSTAR = "OMX.MS.AVC.Decoder";
    private static final String LAIN = "OMX.qcom.video.decoder.avc";

    @Test public void mstarTurunResolusi() throws Exception {
        assertEquals(DecoderReuseEvaluation.REUSE_RESULT_NO, evaluate(MSTAR, 1920, 1080, 640, 360).result);
        assertEquals(DecoderReuseEvaluation.DISCARD_REASON_APP_OVERRIDE,
                evaluate(MSTAR, 1920, 1080, 640, 360).discardReasons);
    }

    @Test public void mstarNaikResolusi() throws Exception {
        assertEquals(DecoderReuseEvaluation.REUSE_RESULT_NO, evaluate(MSTAR, 640, 360, 1280, 720).result);
    }

    @Test public void mstarResolusiSama() throws Exception {
        assertEquals(DecoderReuseEvaluation.REUSE_RESULT_YES_WITHOUT_RECONFIGURATION,
                evaluate(MSTAR, 1280, 720, 1280, 720).result);
    }

    @Test public void decoderLainTidakBerubah() throws Exception {
        assertEquals(DecoderReuseEvaluation.REUSE_RESULT_YES_WITHOUT_RECONFIGURATION,
                evaluate(LAIN, 1920, 1080, 640, 360).result);
    }

    private static DecoderReuseEvaluation evaluate(String decoder, int w1, int h1, int w2, int h2) throws Exception {
        ResolutionSafeVideoRenderer renderer = new ResolutionSafeVideoRenderer(
                ApplicationProvider.getApplicationContext(), MediaCodecAdapter.Factory.DEFAULT,
                MediaCodecSelector.DEFAULT, 0, true, null, null, 50);

        // Batas ukuran biasanya diisi saat decoder dibuat; di sini cukup 1080p.
        Class<?> maxValues = Class.forName(MediaCodecVideoRenderer.class.getName() + "$CodecMaxValues");
        Constructor<?> newMaxValues = maxValues.getDeclaredConstructor(int.class, int.class, int.class);
        newMaxValues.setAccessible(true);
        Field field = MediaCodecVideoRenderer.class.getDeclaredField("codecMaxValues");
        field.setAccessible(true);
        field.set(renderer, newMaxValues.newInstance(1920, 1080, Integer.MAX_VALUE));

        return renderer.canReuseCodec(adaptiveDecoder(decoder), format(w1, h1), format(w2, h2));
    }

    private static MediaCodecInfo adaptiveDecoder(String name) throws Exception {
        for (Constructor<?> c : MediaCodecInfo.class.getDeclaredConstructors()) {
            if (c.getParameterCount() == 10) {
                c.setAccessible(true);
                return (MediaCodecInfo) c.newInstance(name, MimeTypes.VIDEO_H264, MimeTypes.VIDEO_H264,
                        null, true, false, true, /* adaptive */ true, false, false);
            }
        }
        throw new AssertionError("Konstruktor MediaCodecInfo berubah");
    }

    private static Format format(int width, int height) {
        return new Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(width).setHeight(height).build();
    }
}
