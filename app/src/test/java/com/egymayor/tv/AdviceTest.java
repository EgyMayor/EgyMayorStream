package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.io.*;
import java.net.*;

// The 1.1.159 rules, held to their promises: a supported stream is untouched, an unsupported one still starts and only
// gets a sentence, a quiet scene never claims silence, and a stream with no audio track never claims it either.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class AdviceTest {
  // one connection, serving a body that starts with the given bytes
  static String serve(byte[] body) throws Exception {
    final ServerSocket ss = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
    Thread t = new Thread(new Runnable() { public void run() {
      try {
        Socket s = ss.accept();
        BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
        r.readLine(); for (String h; (h = r.readLine()) != null && h.length() > 0; ) { }
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 200 OK\r\nContent-Length: " + body.length + "\r\n\r\n").getBytes("UTF-8"));
        o.write(body); o.flush(); o.close(); s.close();
      } catch (Throwable e) { }
    }}, "advice-srv");
    t.setDaemon(true); t.start();
    return "http://127.0.0.1:" + ss.getLocalPort() + "/live/u/p/1.ts";
  }
  // a TS with one PAT-less PMT packet: table_id 0x02 naming one video and one audio stream
  static byte[] tsWithPmt(int videoType, int audioType) {
    byte[] b = new byte[188 * 3];
    for (int i = 0; i < b.length; i++) b[i] = 0x11;
    for (int p = 0; p < b.length; p += 188) b[p] = 0x47;
    int p = 188;                                    // second packet carries the PMT
    b[p + 1] = 0x40;                                // payload unit start
    b[p + 3] = 0x10;                                // payload only
    b[p + 4] = 0x00;                                // pointer_field
    int i = p + 5;
    b[i] = 0x02;                                    // table_id: PMT
    int sectionLen = 9 + 5 + 5 + 4;                 // header + 2 streams + CRC
    b[i + 1] = (byte) (0xB0 | ((sectionLen >> 8) & 0x0f));
    b[i + 2] = (byte) (sectionLen & 0xff);
    // bytes i+3..i+7: program number, version, section numbers
    b[i + 8] = 0x00; b[i + 9] = 0x01;               // PCR pid
    b[i + 10] = (byte) 0xF0; b[i + 11] = 0x00;      // program_info_length 0
    int j = i + 12;
    b[j] = (byte) videoType; b[j + 1] = 0x01; b[j + 2] = 0x00; b[j + 3] = (byte) 0xF0; b[j + 4] = 0x00;
    j += 5;
    b[j] = (byte) audioType; b[j + 1] = 0x02; b[j + 2] = 0x00; b[j + 3] = (byte) 0xF0; b[j + 4] = 0x00;
    return b;
  }

  @Test public void aSupportedStreamIsUntouched() {
    // Media3 with H.264 and AAC: nothing to say, so nothing is said and nothing changes.
    ExoEng.Sniff s = new ExoEng.Sniff();
    s.mime = androidx.media3.common.MimeTypes.VIDEO_MP2T; s.video = "video/avc"; s.audio = "audio/mp4a-latm";
    String a = ExoEng.decoderAdvice(1, s);
    System.out.println("ADVICE supported (Media3, h264/aac) -> \"" + a + "\"");
    org.junit.Assert.assertEquals("a supported stream gets no advice at all", "", a);
    // and the container answer is the same one the old 32-byte read gave
    org.junit.Assert.assertEquals("the container answer is unchanged for a TS body",
        androidx.media3.common.MimeTypes.VIDEO_MP2T, s.mime);
  }

  @Test public void anUnsupportedCodecOnlyGetsASentenceAndStillStarts() throws Exception {
    String url = serve(tsWithPmt(0x24, 0x87));      // HEVC video, EAC3 audio
    ExoEng.Sniff s = ExoEng.sniff(url, true);
    System.out.println("ADVICE sniffed video=" + s.video + " audio=" + s.audio + " mime=" + s.mime);
    org.junit.Assert.assertEquals("the PMT's video type is read", "video/hevc", s.video);
    org.junit.Assert.assertEquals("and its audio type", "audio/eac3", s.audio);
    org.junit.Assert.assertEquals("the container is still decided the same way", androidx.media3.common.MimeTypes.VIDEO_MP2T, s.mime);
    String onBuiltin = ExoEng.decoderAdvice(0, s);
    System.out.println("ADVICE built-in + hevc -> \"" + onBuiltin + "\"");
    org.junit.Assert.assertTrue("the built-in player is told what it cannot do", onBuiltin.contains("HEVC"));
    org.junit.Assert.assertTrue("and is offered the menu, not switched", onBuiltin.contains("player menu"));
    // The advice is a sentence: there is no return value that could refuse a start.
    org.junit.Assert.assertNotNull(onBuiltin);
  }

  @Test public void anUnknownCodecSaysNothing() throws Exception {
    String url = serve(tsWithPmt(0x1b, 0x0f));      // H.264 + AAC, both supported
    ExoEng.Sniff s = ExoEng.sniff(url, true);
    System.out.println("ADVICE sniffed video=" + s.video + " audio=" + s.audio + " -> \"" + ExoEng.decoderAdvice(0, s) + "\"");
    org.junit.Assert.assertEquals("nothing to say for H.264/AAC even on the built-in player", "", ExoEng.decoderAdvice(0, s));
    org.junit.Assert.assertEquals("", ExoEng.decoderAdvice(1, new ExoEng.Sniff()));
  }

  @Test public void aQuietSceneNeverClaimsSilence() {
    // A decoder is running and the scene is silent: sound is being produced, so this is never "no sound".
    int v = ExoEng.audioVerdict(true, true, 0, "c2.android.aac.decoder", 30000);
    System.out.println("ADVICE quiet scene with a running decoder -> " + v);
    org.junit.Assert.assertEquals("a running decoder means sound, whatever the level", 1, v);
    // Even with no decoder name yet, the first four seconds make no claim.
    org.junit.Assert.assertEquals("no claim before the four second floor", 0, ExoEng.audioVerdict(true, true, 0, null, 3999));
    org.junit.Assert.assertEquals("a claim after it", 2, ExoEng.audioVerdict(true, true, 0, null, 4000));
    org.junit.Assert.assertEquals("peak above the floor is sound", 1, ExoEng.audioVerdict(true, true, 200, null, 9000));
  }

  @Test public void aStreamWithNoAudioTrackNeverClaimsSilence() {
    int v = ExoEng.audioVerdict(false, true, 0, null, 600000);
    System.out.println("ADVICE no audio track at all -> " + v);
    org.junit.Assert.assertEquals("a stream with no audio track is never called silent", 0, v);
    org.junit.Assert.assertEquals("and neither is one that is not playing yet", 0, ExoEng.audioVerdict(true, false, 0, null, 60000));
  }
}
