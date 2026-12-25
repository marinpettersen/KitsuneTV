package id.kitsunetv.app;

import org.junit.Test;
import org.robolectric.annotation.Config;

@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-television-xhdpi")
public class SplashTest extends SplashBase {
    @Test public void gelap() throws Exception { splash("gelap"); }
    @Test public void terang() throws Exception { splash("terang"); }
    /** Android 11: jendela awal dari tema manifest, bukan splash bawaan sistem. */
    @Config(sdk = 30, qualifiers = "w960dp-h540dp-land-television-xhdpi")
    @Test public void terangAndroid11() throws Exception { splash("terang", "terang-android11"); }
    @Test public void animasi() throws Exception { rekamAnimasi(); }
    @Test public void logoSejajar() throws Exception { cekLogoSejajar(); }
    @Test public void ditutupLebihAwal() throws Exception { destroyedEarly(); }
}
