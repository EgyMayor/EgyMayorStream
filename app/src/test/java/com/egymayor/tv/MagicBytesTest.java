package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The container from its first bytes, for the formats that used to be left to the player's own sniffing.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class MagicBytesTest {
  static String m(String... hex) {
    byte[] b = new byte[hex.length];
    for (int i = 0; i < hex.length; i++) b[i] = (byte) Integer.parseInt(hex[i], 16);
    return ExoEng.magicMime(b, b.length);
  }
  static String ascii(String s) {
    byte[] b = s.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
    return ExoEng.magicMime(b, b.length);
  }

  @Test public void mp4IsNamedFromItsBox() {
    org.junit.Assert.assertEquals("video/mp4", ascii("\u0000\u0000\u0000\u0018ftypisom"));
  }
  @Test public void quicktimeIsNotCalledMp4() {
    org.junit.Assert.assertEquals("video/quicktime", ascii("\u0000\u0000\u0000\u0014ftypqt  "));
  }
  @Test public void matroskaAndWebmAreToldApart() {
    byte[] ebml = new byte[] {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0x01, 0x02};
    org.junit.Assert.assertEquals("video/x-matroska", ExoEng.magicMime(ebml, ebml.length));
    String webm = "\u001aE\u00df\u00a3\u0001\u0002webm";
    byte[] w = webm.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
    org.junit.Assert.assertEquals("video/webm", ExoEng.magicMime(w, w.length));
  }
  @Test public void flvAviAndOggAreNamed() {
    org.junit.Assert.assertEquals("video/x-flv", ascii("FLV\u0001\u0005"));
    org.junit.Assert.assertEquals("video/x-msvideo", ascii("RIFF\u0000\u0000\u0000\u0000AVI LIST"));
    org.junit.Assert.assertEquals("video/ogg", ascii("OggS\u0000\u0002"));
  }
  @Test public void tsIsLeftToTheTransportStreamPath() {
    byte[] ts = new byte[8];
    ts[0] = 0x47;
    org.junit.Assert.assertEquals("a TS packet is not claimed here", "", ExoEng.magicMime(ts, ts.length));
  }
  @Test public void nothingToGoOnSaysNothing() {
    org.junit.Assert.assertEquals("", ExoEng.magicMime(null, 0));
    org.junit.Assert.assertEquals("", ExoEng.magicMime(new byte[0], 0));
    org.junit.Assert.assertEquals("", ascii("hello"));
  }
}
