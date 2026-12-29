package id.kitsunetv.app;

import org.junit.Test;
import org.robolectric.annotation.Config;

@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-television-xhdpi")
public class TvGelapTest extends TvRenderBase {
    @Test public void gridHome() throws Exception { grid("gelap"); }
    @Test public void modernHome() throws Exception { modern("gelap"); }
    @Test public void detail() throws Exception { detail("gelap"); }
    @Test public void detailFocus() throws Exception { super.detailFocus(); }
    @Test public void bingkaiFokus() throws Exception { bingkai("gelap"); }
    @Test public void cobaLagi() throws Exception { cobaLagi("gelap"); }
    @Test public void pasangBaru() throws Exception { pasangBaru("gelap"); }
    @Test public void sebagian() throws Exception { sebagian("gelap"); }
    @Test public void pilihSumber() throws Exception { sumber("gelap"); }
}
