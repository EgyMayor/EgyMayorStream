package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.io.*;
import java.net.*;
import java.util.concurrent.atomic.AtomicInteger;

// What the container read costs on a zap, measured against a local server that counts connections and can be told to be
// slow. Harness numbers: the panel's real latency is his, the per-byte and per-connection costs here are the code's.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class SniffCostTest {
  // one connection per accepted socket; a fixed first-byte delay models a panel that is slow to answer, and a per-chunk
  // delay models the wire. Everything else is the real sniffMime code.
  static final class Srv implements Runnable {
    final ServerSocket ss; final AtomicInteger conns = new AtomicInteger(); final AtomicInteger bytesOut = new AtomicInteger();
    final int firstByteDelayMs, chunkBytes, chunkDelayMs; volatile boolean stop;
    Srv(int firstByteDelayMs, int chunkBytes, int chunkDelayMs) throws IOException {
      ss = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
      this.firstByteDelayMs = firstByteDelayMs; this.chunkBytes = chunkBytes; this.chunkDelayMs = chunkDelayMs;
      Thread t = new Thread(this, "sniff-srv"); t.setDaemon(true); t.start();
    }
    int port() { return ss.getLocalPort(); }
    public void run() {
      while (!stop) {
        try {
          Socket s = ss.accept(); conns.incrementAndGet();
          BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
          String line = r.readLine(); int want = 32;
          for (String h; (h = r.readLine()) != null && h.length() > 0; ) {
            String l = h.toLowerCase();
            if (l.startsWith("range:")) { int i = l.indexOf("bytes="); int d = l.indexOf('-', i); try { want = Integer.parseInt(l.substring(i + 6, d)) + 32; } catch (Exception e) { } }
          }
          OutputStream o = s.getOutputStream();
          try { Thread.sleep(firstByteDelayMs); } catch (InterruptedException e) { }
          byte[] head = ("HTTP/1.1 200 OK\r\nContent-Length: " + (want + 4000) + "\r\nContent-Type: video/mp2t\r\n\r\n").getBytes("UTF-8");
          o.write(head);
          int sent = 0, left = Math.min(want, 4096);
          while (sent < left) {
            int n = Math.min(chunkBytes, left - sent);
            byte[] b = new byte[n]; for (int i = 0; i < n; i++) b[i] = (byte) (i == 0 ? 0x47 : 0x11);   // TS sync byte first
            o.write(b); o.flush(); sent += n; bytesOut.addAndGet(n);
            if (chunkDelayMs > 0) try { Thread.sleep(chunkDelayMs); } catch (InterruptedException e) { }
          }
          o.close(); s.close();
        } catch (Throwable t) { if (!stop) { } }
      }
    }
    void close() { stop = true; try { ss.close(); } catch (IOException e) { } }
  }

  static long timeSniff(String url) {
    long t0 = System.nanoTime();
    String m = ExoEng.sniffMime(url, true);
    long dt = (System.nanoTime() - t0) / 1000000;
    System.out.println("SNIFF " + url.replaceAll(":[0-9]+", ":PORT") + " -> mime=" + (m.isEmpty() ? "(none)" : m) + " in " + dt + "ms");
    return dt;
  }

  @Test public void theReadIsOneExtraConnectionAndItIsRanged() throws Exception {
    Srv s = new Srv(0, 4096, 0);
    try {
      String url = "http://127.0.0.1:" + s.port() + "/live/u/p/1.ts";
      String mime = ExoEng.sniffMime(url, true);
      System.out.println("SNIFF connections=" + s.conns.get() + " bytesRead=" + s.bytesOut.get() + " mime=" + mime);
      org.junit.Assert.assertEquals("one connection for the read", 1, s.conns.get());
      org.junit.Assert.assertEquals("and it is MPEG-TS by the bytes", androidx.media3.common.MimeTypes.VIDEO_MP2T, mime);
      org.junit.Assert.assertTrue("the read is tiny: at most 32 bytes", s.bytesOut.get() <= 32);
    } finally { s.close(); }
  }

  @Test public void aFilmWithAKnownSuffixNeverMakesTheRead() throws Exception {
    Srv s = new Srv(0, 4096, 0);
    try {
      // the film path in PlayerActivity.wantMime: knownSuffix -> "" and no connection at all
      boolean known = ExoEng.knownSuffix("http://127.0.0.1:" + s.port() + "/movie/u/p/9.mkv");
      System.out.println("SNIFF film suffix known=" + known + " connections=" + s.conns.get());
      org.junit.Assert.assertTrue("the suffix is one the app trusts", known);
      org.junit.Assert.assertEquals("so no connection is made for a film with a suffix", 0, s.conns.get());
    } finally { s.close(); }
  }

  @Test public void aLiveUrlIsReadEvenWhenItsSuffixAlreadySaysWhatItIs() throws Exception {
    Srv s = new Srv(0, 4096, 0);
    try {
      String url = "http://127.0.0.1:" + s.port() + "/live/u/p/2.m3u8";
      ExoEng.sniffMime(url, true);          // what wantMime does for live, whatever the suffix says
      System.out.println("SNIFF live .m3u8 connections=" + s.conns.get());
      org.junit.Assert.assertEquals("live is read even with a known suffix: one extra connection per zap", 1, s.conns.get());
    } finally { s.close(); }
  }

  @Test public void aPanelThatSendsItsFirstBytesAndThenPausesDoesNotHoldTheZap() throws Exception {
    // 100 bytes now, then nothing for 3 s: the read must return on what has arrived, not wait for 4 KB or the timeout.
    Srv s = new Srv(0, 100, 3000);
    try {
      long t0 = System.nanoTime();
      String mime = ExoEng.sniffMime("http://127.0.0.1:" + s.port() + "/live/p/1.ts", true);
      long ms = (System.nanoTime() - t0) / 1000000;
      System.out.println("SNIFF paused panel returned in " + ms + "ms mime=" + mime);
      org.junit.Assert.assertEquals("the container is still decided from the bytes", androidx.media3.common.MimeTypes.VIDEO_MP2T, mime);
      org.junit.Assert.assertTrue("and it did not wait for the rest: " + ms + "ms", ms < 900);
    } finally { s.close(); }
  }

  @Test public void fourKilobytesCostAlmostNothingNextToThePanelsFirstByte() throws Exception {
    // A slow panel: 120 ms before the first byte, then the wire. 32 bytes vs 4 KB on the same connection.
    Srv fast = new Srv(120, 4096, 0);
    long t32;
    try { t32 = timeSniff("http://127.0.0.1:" + fast.port() + "/live/a/32.ts"); } finally { fast.close(); }
    Srv slow = new Srv(120, 512, 6);   // 4 KB in 512-byte chunks, 6 ms apart: models a thin link
    long t4k;
    try { t4k = timeSniff("http://127.0.0.1:" + slow.port() + "/live/a/4k.ts"); } finally { slow.close(); }
    System.out.println("SNIFF cost 32B=" + t32 + "ms 4KB=" + t4k + "ms delta=" + (t4k - t32) + "ms");
    org.junit.Assert.assertTrue("the extra bytes are small next to the panel's own answer time", t4k - t32 < 120);
  }
}
