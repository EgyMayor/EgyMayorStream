package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The read must never sit in front of a live start: it was 3.5 s of his 4.5 s zap. It still runs, but after the picture.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class LiveStartTest {
  @Test public void liveNeverWaitsForTheRead() {
    System.out.println("LIVESTART live=" + PlayerActivity.readBeforeStart(true, true) + "/" + PlayerActivity.readBeforeStart(true, false));
    org.junit.Assert.assertFalse("a live start does not wait for the read, suffix or not", PlayerActivity.readBeforeStart(true, false));
    org.junit.Assert.assertFalse("nor when the suffix is known", PlayerActivity.readBeforeStart(true, true));
  }

  @Test public void aFilmWithNoSuffixStillReadsFirst() {
    org.junit.Assert.assertTrue("a film whose URL says nothing still needs the bytes", PlayerActivity.readBeforeStart(false, false));
    org.junit.Assert.assertFalse("a film with a suffix does not", PlayerActivity.readBeforeStart(false, true));
  }
}
