package com.egymayor.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;

/**
 * A free-form string is the hole the earlier scrub could not close: engine and library errors embed the address they
 * failed on, and an address carries the username and password in its path. Every path - the panel, a toast, an
 * on-screen line and the exported report - must show the host only, and an ordinary sentence must survive untouched.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ScrubTest {
  static final String HOST = "myhost.example";
  static final String PATH_URL = "http://" + HOST + ":2095/live/USERNAME/PASSWORD/1234.ts";
  static final String QUERY_URL = "http://" + HOST + ":2095/player_api.php?username=USERNAME&password=PASSWORD";
  static final String HOST_ONLY = "http://" + HOST + ":2095";
  static final String SENTENCE = "the player could not open this stream after 15 s";

  private static void safe(String where, String out) {
    assertTrue(where + " keeps the host: " + out, out.contains(HOST));
    for (String bad : new String[]{"USERNAME", "PASSWORD", "/live/", "1234.ts", "player_api.php", "username=", "password="}) {
      assertFalse(where + " must not contain " + bad + ": " + out, out.contains(bad));
    }
  }

  @Test public void anEngineErrorCarryingAPathUrlShowsTheHostOnly() {
    String raw = "java.io.IOException: unable to connect to " + PATH_URL;
    safe("panel", U.scrubUrls(raw));
  }

  @Test public void anErrorCarryingAQueryUrlShowsTheHostOnly() {
    String raw = "HttpDataSource$HttpDataSourceException: " + QUERY_URL;
    safe("panel", U.scrubUrls(raw));
  }

  @Test public void bothShapesInOneStringAreBothScrubbed() {
    safe("panel", U.scrubUrls("first " + PATH_URL + " then " + QUERY_URL + " done"));
  }

  @Test public void aHostOnlyAddressSurvivesAndSoDoesAnOrdinarySentence() {
    String out = U.scrubUrls(HOST_ONLY + " " + SENTENCE);
    assertTrue(out, out.contains(HOST_ONLY));
    assertTrue(out, out.contains(SENTENCE));
  }

  @Test public void anySchemeIsScrubbedNotOnlyHttp() {
    String raw = "ffmpeg: could not open rtsp://" + HOST + ":554/live/USERNAME/PASSWORD";
    safe("panel", U.scrubUrls(raw));
    String rtmp = "rtmp://" + HOST + "/live/USERNAME?password=PASSWORD";
    safe("panel", U.scrubUrls(rtmp));
  }

  @Test public void textWithNoAddressIsUntouched() {
    String plain = "attempt 2 of 3, reconnects 1 of 3 used, this try 14 s";
    org.junit.Assert.assertEquals(plain, U.scrubUrls(plain));
    // a colon pair that is not a scheme must not be eaten
    String time = "13:33:36 and 10:00";
    org.junit.Assert.assertEquals(time, U.scrubUrls(time));
  }

  @Test public void theEventListScrubsALabelThatQuotesAServer() {
    Trace.reset();
    Trace.add("engine error " + PATH_URL);
    safe("events", Trace.lines());
    assertTrue("the label itself is still there", Trace.lines().contains("engine error"));
  }

  @Test public void theExportedReportHoldsTheHostOnly() throws Exception {
    ReportLog.init(RuntimeEnvironment.getApplication());
    ReportLog.note("engine error " + PATH_URL);
    ReportLog.note("cand_next " + QUERY_URL);
    ReportLog.note("an ordinary line about the box");
    Thread.sleep(400);   // the log writes on its own thread; give it the moment it needs before the snapshot is taken
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ReportLog.snapshot(out);
    String text = out.toString("UTF-8");
    safe("export", text);
    assertTrue("an ordinary line survives", text.contains("an ordinary line about the box"));
  }
}
