package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The playlist form, decided by rules instead of by watching a channel.
 *
 * <p>His channel is served as an .m3u8, and every decision in Hls is one he would notice if it were wrong: which variant
 * plays, where the stream joins, whether a segment that has rolled out of the window ends the stream, and whether a
 * playlist we cannot unwrap is left to the platform player instead of being fed to a decoder as ciphertext.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class HlsTest {

  private static final String BASE = "http://panel.example:8080/live/user/pass/1234.m3u8";

  // ---------------------------------------------------------------- the master playlist

  @Test public void theVariantIsTheBestOneThisBoxCanDecode() {
    String master = "#EXTM3U\n"
        + "#EXT-X-STREAM-INF:BANDWIDTH=16000000,RESOLUTION=3840x2160,CODECS=\"hvc1.1.6.L153\"\n"
        + "4k/index.m3u8\n"
        + "#EXT-X-STREAM-INF:BANDWIDTH=9499000,RESOLUTION=1920x1080,CODECS=\"avc1.640028,mp4a.40.2\"\n"
        + "1080/index.m3u8\n"
        + "#EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,CODECS=\"avc1.4d401f,mp4a.40.2\"\n"
        + "720/index.m3u8\n";
    List<Hls.Variant> v = Hls.variants(master, BASE);
    assertEquals(3, v.size());
    int pick = Hls.pickVariant(v);
    // The 4K variant is above the ceiling this box's decoder lists: 1080p at 9.5 Mbit/s is the one.
    assertEquals("http://panel.example:8080/live/user/pass/1080/index.m3u8", v.get(pick).uri);
    assertEquals(1080, v.get(pick).h);
    assertEquals(9499, v.get(pick).bw / 1000);
  }

  @Test public void withoutStatedSizesBandwidthDecides() {
    String master = "#EXTM3U\n"
        + "#EXT-X-STREAM-INF:BANDWIDTH=800000\nlow.m3u8\n"
        + "#EXT-X-STREAM-INF:BANDWIDTH=4000000\nhigh.m3u8\n";
    List<Hls.Variant> v = Hls.variants(master, BASE);
    assertEquals("http://panel.example:8080/live/user/pass/high.m3u8", v.get(Hls.pickVariant(v)).uri);
  }

  @Test public void aVariantWithItsOwnAudioGroupIsLeftToThePlatformPlayer() {
    String master = "#EXTM3U\n"
        + "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"English\",URI=\"audio/en.m3u8\"\n"
        + "#EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080,AUDIO=\"aud\"\nvideo.m3u8\n";
    List<Hls.Variant> v = Hls.variants(master, BASE);
    String why = Hls.whyNotVariant(v.get(Hls.pickVariant(v)));
    // A video-only stream is his sound-with-no-picture fault made permanent: the address keeps the direct URL.
    assertTrue(why.contains("separate stream"));
    assertTrue(why.contains("aud"));
  }

  // ---------------------------------------------------------------- the media playlist

  private static final String MEDIA = "#EXTM3U\n"
      + "#EXT-X-VERSION:3\n"
      + "#EXT-X-TARGETDURATION:6\n"
      + "#EXT-X-MEDIA-SEQUENCE:41\n"
      + "#EXTINF:6.000,\n"
      + "seg41.ts\n"
      + "#EXTINF:6.000,\n"
      + "http://other.example/seg42.ts\n"
      + "#EXT-X-DISCONTINUITY\n"
      + "#EXTINF:5.500,\n"
      + "seg43.ts\n";

  @Test public void everySegmentIsReadInOrderWithItsOwnNumberAndAddress() {
    Hls.Media m = Hls.media(MEDIA, BASE);
    assertEquals(3, m.segs.size());
    assertEquals(41, m.segs.get(0).seq);
    assertEquals(43, m.segs.get(2).seq);
    assertEquals("http://panel.example:8080/live/user/pass/seg41.ts", m.segs.get(0).uri);
    assertEquals("http://other.example/seg42.ts", m.segs.get(1).uri);   // an absolute address is kept
    assertEquals(6000, Math.round(m.segs.get(0).dur * 1000));
    assertEquals(5500, Math.round(m.segs.get(2).dur * 1000));
    assertFalse(m.endList);
  }

  @Test public void aDiscontinuityBelongsToTheSegmentThatFollowsIt() {
    Hls.Media m = Hls.media(MEDIA, BASE);
    assertFalse(m.segs.get(1).disco);
    assertTrue(m.segs.get(2).disco);
  }

  @Test public void theStreamJoinsTheCushionBehindTheLiveEdgeNotAtTheOldestSegment() {
    StringBuilder b = new StringBuilder("#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:100\n");
    for (int i = 0; i < 10; i++) b.append("#EXTINF:2.000,\nseg").append(100 + i).append(".ts\n");
    Hls.Media m = Hls.media(b.toString(), BASE);
    // His cushion is 6000 ms: three 2 s segments, so the join is the fourth from the end, not segment 100.
    assertEquals(7, Hls.startIndex(m, 6000));
    assertEquals(107, m.segs.get(Hls.startIndex(m, 6000)).seq);
    // One segment is always the minimum, even with no cushion asked for.
    assertEquals(9, Hls.startIndex(m, 0));
  }

  // ---------------------------------------------------------------- what we can serve

  @Test public void anAes128PlaylistIsOursAndSampleAesIsNot() {
    Hls.Media plain = Hls.media(MEDIA, BASE);
    assertTrue(Hls.canServe(plain));
    assertEquals("", Hls.whyNot(plain));

    String aes = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\",IV=0x0000000000000000000000000000002a\n"
        + "#EXTINF:6.000,\nseg.ts\n";
    Hls.Media m = Hls.media(aes, BASE);
    assertTrue(Hls.canServe(m));
    assertEquals("http://panel.example:8080/live/user/pass/key.bin", m.segs.get(0).keyUri);
    assertEquals("0x0000000000000000000000000000002a", m.segs.get(0).iv);

    String sample = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://x\"\n"
        + "#EXTINF:6.000,\nseg.ts\n";
    Hls.Media s = Hls.media(sample, BASE);
    assertFalse(Hls.canServe(s));
    assertTrue(Hls.whyNot(s).contains("SAMPLE-AES"));
  }

  @Test public void aByteRangedPlaylistKeepsThePlatformPlayer() {
    String t = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-BYTERANGE:120000@0\n#EXTINF:6.000,\nall.ts\n";
    Hls.Media m = Hls.media(t, BASE);
    assertFalse(Hls.canServe(m));
    assertTrue(Hls.whyNot(m).contains("byte range"));
  }

  @Test public void aPlaylistThatNamesNoSegmentsSaysSo() {
    Hls.Media m = Hls.media("#EXTM3U\n#EXT-X-TARGETDURATION:6\n", BASE);
    assertFalse(Hls.canServe(m));
    assertEquals("the playlist names no segments", Hls.whyNot(m));
  }

  // ---------------------------------------------------------------- the arithmetic

  @Test public void theIvOfASegmentWithoutOneIsItsNumber() {
    byte[] iv = Hls.ivFor(42);
    assertEquals(16, iv.length);
    assertEquals(42, iv[15]);
    for (int i = 0; i < 15; i++) assertEquals(0, iv[i]);
    byte[] big = Hls.ivFor(0x0102L);
    assertEquals(1, big[14]);
    assertEquals(2, big[15]);
  }

  @Test public void anAesSegmentDecryptsToTheBytesThatWereEncrypted() throws Exception {
    byte[] key = new byte[16];
    for (int i = 0; i < 16; i++) key[i] = (byte) (i * 7 + 3);
    byte[] iv = Hls.ivFor(41);
    byte[] plain = new byte[188 * 7 + 13];   // a segment is not a multiple of the block size
    for (int i = 0; i < plain.length; i++) plain[i] = (byte) (i * 31);

    javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");
    c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"),
        new javax.crypto.spec.IvParameterSpec(iv));
    byte[] encrypted = c.doFinal(plain);

    byte[] back = Hls.decrypt(encrypted, key, iv);
    assertEquals(plain.length, back.length);
    for (int i = 0; i < plain.length; i++) assertEquals(plain[i], back[i]);
  }

  @Test public void anIvWrittenInThePlaylistIsReadAsItsBytes() {
    byte[] iv = Hls.parseIv("0x0000000000000000000000000000002a");
    assertEquals(16, iv.length);
    assertEquals(42, iv[15]);
    assertEquals(null, Hls.parseIv("0xzz"));
  }

  @Test public void anAttributeIsFoundInsideAQuotedListOfCodecs() {
    String a = "BANDWIDTH=9499000,RESOLUTION=1920x1080,CODECS=\"avc1.640028,mp4a.40.2\",AUDIO=\"aud\"";
    assertEquals("9499000", Hls.attr(a, "BANDWIDTH"));
    assertEquals("1920x1080", Hls.attr(a, "RESOLUTION"));
    assertEquals("avc1.640028,mp4a.40.2", Hls.attr(a, "CODECS"));
    assertEquals("aud", Hls.attr(a, "AUDIO"));
  }
}
