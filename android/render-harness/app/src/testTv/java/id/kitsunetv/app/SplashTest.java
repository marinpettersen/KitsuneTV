package id.kitsunetv.app;

import org.junit.Test;
import org.robolectric.annotation.Config;

@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-television-xhdpi")
public class SplashTest extends SplashBase {
    @Test public void gelap() throws Exception { splash("gelap"); }
    @Test public void terang() throws Exception { splash("terang"); }
    @Test public void ditutupLebihAwal() throws Exception { destroyedEarly(); }
}
