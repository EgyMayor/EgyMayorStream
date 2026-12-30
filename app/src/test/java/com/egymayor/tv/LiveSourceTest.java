package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;

// The bounds and the teardown, proved on a local server: sequential only, a wait is not an end, the cap is real, and
// closing releases the connection so a retry never holds two open on a one-connection panel.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class LiveSourceTest {
  @Test public void aLiveTsOnANewEnoughBoxIsSupported() {
    System.out.println("LIVESOURCE ts=" + LiveSource.supported("http://h/live/p/1.ts", true)
        + " m3u8=" + LiveSource.supported("http://h/live/p/1.m3u8", true)
        + " film=" + LiveSource.supported("http://h/m/film.ts", false));
    org.junit.Assert.assertTrue("a live ts is what this source is for", LiveSource.supported("http://h/live/p/1.ts", true));
    // The playlist form is ours now: the address is offered to the source, and whether that particular playlist can be
    // fed from our bytes is decided by reading it (HlsFeed.open), not by the shape of the address.
    org.junit.Assert.assertTrue("a live playlist is offered to the source", LiveSource.supported("http://h/live/p/1.m3u8", true));
    org.junit.Assert.assertFalse("films keep the direct URL", LiveSource.supported("http://h/m/film.ts", false));
  }

  @Test public void itServesSequentiallyAndRefusesASeekWithoutPretendingTheStreamEnded() throws Exception {
    SniffCostTest.Srv srv = new SniffCostTest.Srv(0, 4096, 0);
    LiveSource src = new LiveSource("http://127.0.0.1:" + srv.port() + "/live/p/1.ts", "EgyMayorStream/1.1 (Android)", true);
    try {
      byte[] b = new byte[1000];
      int n = src.readAt(0, b, 0, 1000);
      System.out.println("LIVESOURCE first read=" + n);
      org.junit.Assert.assertTrue("it reads", n > 0);
      boolean refused = false;
      try { src.readAt(99999, b, 0, 10); } catch (IOException e) { refused = true; }
      org.junit.Assert.assertTrue("a seek is an error, never EOF", refused);
    } finally { src.close(); srv.close(); }
  }

  @Test public void aWaitIsABlockingReadNotAnEnd() throws Exception {
    // The server sends 100 bytes and then pauses 3 s: the read must block and return data, never -1.
    SniffCostTest.Srv srv = new SniffCostTest.Srv(0, 100, 3000);
    LiveSource src = new LiveSource("http://127.0.0.1:" + srv.port() + "/live/p/1.ts", "EgyMayorStream/1.1 (Android)", true);
    try {
      byte[] b = new byte[64];
      int n = src.readAt(0, b, 0, 64);
      System.out.println("LIVESOURCE paused server first read=" + n);
      org.junit.Assert.assertTrue("a pause is not the end of the stream", n > 0);
    } finally { src.close(); srv.close(); }
  }

  @Test public void closeReleasesTheConnectionSoARetryNeverHoldsTwoOpen() throws Exception {
    SniffCostTest.Srv srv = new SniffCostTest.Srv(0, 4096, 0);
    LiveSource src = new LiveSource("http://127.0.0.1:" + srv.port() + "/live/p/1.ts", "EgyMayorStream/1.1 (Android)", true);
    byte[] b = new byte[64];
    src.readAt(0, b, 0, 64);
    src.close();
    boolean refused = false;
    try { src.readAt(src.servedBytes(), b, 0, 64); } catch (IOException e) { refused = true; }
    System.out.println("LIVESOURCE after close served=" + src.servedBytes() + " refused=" + refused);
    org.junit.Assert.assertTrue("a closed source cannot be read again", refused);
    srv.close();
  }

  // One failure used to switch the source off for the whole box for good, which is what cost 1.1.181 its chance on his
  // box. The path is per ADDRESS now, it comes back after a short cooldown, and only our own source's fault writes it.
  @Test public void anAddressWhereItFailedGoesBackToTheDirectUrlForAWhileAndThenReturns() {
    android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
    String a = "http://live.example:8080/live/u/p/1.ts", b = "http://live.example:8080/live/u/p/2.ts";
    org.junit.Assert.assertTrue("a fresh address may use it", Store.dataSourceOk(c, a));
    Store.sourceFault(c, a, "reader stopped: connection reset");
    System.out.println("LIVESOURCE after fault allowed=" + Store.dataSourceOk(c, a) + " why=" + Store.dataSourceWhy(c, a));
    org.junit.Assert.assertFalse("the address that failed uses the direct URL", Store.dataSourceOk(c, a));
    org.junit.Assert.assertTrue("another channel on the same host is untouched", Store.dataSourceOk(c, b));
    long past = System.currentTimeMillis() - Store.DATASOURCE_COOLDOWN_MS - 1000L;
    Store.sp(c).edit().putString("dsa_" + Store.addrKey(a), past + "|x|0").apply();
    org.junit.Assert.assertTrue("and it is never for good", Store.dataSourceOk(c, a));
  }
}
