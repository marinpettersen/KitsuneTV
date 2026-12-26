package id.kitsunetv.app;

import org.junit.Test;
import org.robolectric.annotation.Config;

@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-television-xhdpi")
public class TvTerangTest extends TvRenderBase {
    @Test public void gridHome() throws Exception { grid("terang"); }
    @Test public void modernHome() throws Exception { modern("terang"); }
    @Test public void detail() throws Exception { detail("terang"); }
    @Test public void bingkaiFokus() throws Exception { bingkai("terang"); }
    @Test public void pilihSumber() throws Exception { sumber("terang"); }
}
