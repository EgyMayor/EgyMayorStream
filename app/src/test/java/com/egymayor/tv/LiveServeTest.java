package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

// The proof he asked for, on the harness and not by reading: a source that serves for megabytes across a roll, a fresh
// source that takes over a position ahead of its own and keeps serving, a small rewind served instead of killing the
// stream, and the player surface that must never be hidden.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class LiveServeTest {

  // A panel that keeps sending until it is closed: a live channel, not a file. One thread per connection.
  static final class Endless implements Runnable {
    final ServerSocket ss; volatile boolean stop; final AtomicInteger conns = new AtomicInteger();
    Endless() throws IOException {
      ss = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
      Thread t = new Thread(this, "endless"); t.setDaemon(true); t.start();
    }
    int port() { return ss.getLocalPort(); }
    public void run() {
      while (!stop) {
        try {
          Socket s = ss.accept(); conns.incrementAndGet();
          BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
          for (String h; (h = r.readLine()) != null && h.length() > 0; ) { }
          final OutputStream o = s.getOutputStream();
          o.write("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\n\r\n".getBytes(StandardCharsets.UTF_8));
          byte[] b = new byte[8192]; for (int i = 0; i < b.length; i++) b[i] = (byte) (i == 0 ? 0x47 : 0x11);
          while (!stop) { o.write(b); o.flush(); }
        } catch (Throwable t) { }
      }
    }
    void close() { stop = true; try { ss.close(); } catch (IOException e) { } }
  }

  @Test public void itServesForMegabytesAcrossARoll() throws Exception {
    Endless srv = new Endless();
    long oldCap = LiveSource.CAP_BYTES;
    LiveSource.CAP_BYTES = 32 * 1024;                 // a cap a test can cross in a second
    LiveSource src = new LiveSource("http://127.0.0.1:" + srv.port() + "/live/p/1.ts", "EgyMayorStream/1.1 (Android)", true);
    try {
      byte[] b = new byte[8192];
      long total = 0;
      for (int i = 0; i < 64; i++) {                  // 512 KB, i.e. sixteen caps
        int n = src.readAt(total, b, 0, b.length);
        org.junit.Assert.assertTrue("every read serves bytes, never zero and never EOF", n > 0);
        total += n;
      }
      System.out.println("LIVESERVE across rolls served=" + total + " rolls=" + src.rolls() + " connections=" + srv.conns.get());
      org.junit.Assert.assertTrue("it serves past one cap: " + total, total >= 500 * 1024);
      org.junit.Assert.assertTrue("the cap rolls the connection: " + src.rolls(), src.rolls() >= 1);
      org.junit.Assert.assertTrue("and a roll really opened a new connection", srv.conns.get() >= 2);
    } finally { src.close(); srv.close(); LiveSource.CAP_BYTES = oldCap; }
  }

  @Test public void aSmallRewindIsServedFromWhatWeKept() throws Exception {
    Endless srv = new Endless();
    LiveSource src = new LiveSource("http://127.0.0.1:" + srv.port() + "/live/p/1.ts", "EgyMayorStream/1.1 (Android)", true);
    try {
      byte[] b = new byte[8192];
      long total = 0;
      for (int i = 0; i < 16; i++) total += src.readAt(total, b, 0, b.length);
      long back = total - 3000;                       // the parser re-reading a few kilobytes it has already seen
      int n = src.readAt(back, b, 0, 3000);
      System.out.println("LIVESERVE rewind served=" + n + " at " + back + " of " + total);
      org.junit.Assert.assertTrue("a rewind inside the kept window is served, not refused", n > 0);
    } finally { src.close(); srv.close(); }
  }

  @Test public void aFreshSourceTakesOverAPositionAheadOfIt() throws Exception {
    Endless srv = new Endless();
    String url = "http://127.0.0.1:" + srv.port() + "/live/p/1.ts";
    LiveSource first = new LiveSource(url, "EgyMayorStream/1.1 (Android)", true);
    byte[] b = new byte[8192];
    long total = 0;
    for (int i = 0; i < 8; i++) total += first.readAt(total, b, 0, b.length);
    first.close();                                    // the source died, as it did on his box
    LiveSource second = new LiveSource(url, "EgyMayorStream/1.1 (Android)", true);
    try {
      long ahead = total + 8L * 1024 * 1024;          // the player keeps the position it had, well past a skip
      int n = second.readAt(ahead, b, 0, b.length);
      System.out.println("LIVESERVE takeover ahead=" + ahead + " served=" + n);
      org.junit.Assert.assertTrue("the new source takes the position over and serves", n > 0);
      int n2 = second.readAt(ahead + n, b, 0, b.length);
      org.junit.Assert.assertTrue("and it keeps serving after that", n2 > 0);
    } finally { second.close(); srv.close(); }
  }

  // What the supply holds is bounded by what the player asks for, never by what the server is willing to send: no read
  // may return more than the size it was asked for, and nothing is read ahead of the request.
  @Test public void everyReadIsBoundedByTheRequestAndNothingIsHeldBeyondTheRing() throws Exception {
    Endless srv = new Endless();
    LiveSource src = new LiveSource("http://127.0.0.1:" + srv.port() + "/live/p/1.ts", "EgyMayorStream/1.1 (Android)", true);
    try {
      byte[] b = new byte[4096];
      long total = 0;
      for (int i = 0; i < 40; i++) {
        int n = src.readAt(total, b, 0, 1000);          // ask for 1000 bytes
        org.junit.Assert.assertTrue("a read never returns more than it was asked for: " + n, n <= 1000);
        total += n;
      }
      System.out.println("LIVESERVE bounded total=" + total + " ringMax=" + (LiveSource.RING / 1024) + "KB");
      org.junit.Assert.assertTrue("and it served what was asked for", total == 40000);
      org.junit.Assert.assertTrue("the ring is a fixed, small hold", LiveSource.RING <= 512 * 1024);
    } finally { src.close(); srv.close(); }
  }

  // The third time this surface cost him a build: it must not be possible to hide it again.
  @Test public void thePlayerSurfaceIsNeverHidden() throws Exception {
    File f = null;
    for (String p : new String[]{ "src/main/java/com/egymayor/tv/PlayerActivity.java",
                                  "app/src/main/java/com/egymayor/tv/PlayerActivity.java" }) {
      File c = new File(p); if (c.isFile()) { f = c; break; }
    }
    org.junit.Assert.assertNotNull("the player source is where the test can read it", f);
    String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    System.out.println("LIVESERVE surface hide calls=" + (s.contains("screen.setVisibility(View.INVISIBLE)") ? 1 : 0));
    org.junit.Assert.assertFalse("hiding the SurfaceView clears the engine's display and no picture can ever be drawn",
        s.contains("screen.setVisibility(View.INVISIBLE)"));
  }
}
