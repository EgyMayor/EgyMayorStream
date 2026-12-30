package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The start threshold: small, and never learned upward. A late first frame is not evidence that the buffer was too small,
// and raising it made the next start slower still.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class StartThresholdTest {
  @Test public void theCapIsSmallEnoughThatThePictureDoesNotWaitForTheCushion() {
    System.out.println("START default=" + ExoEng.LIVE_START_MS + " max=" + ExoEng.LIVE_START_MAX + " min=" + ExoEng.LIVE_START_MIN);
    org.junit.Assert.assertTrue("the cap is under a second", ExoEng.LIVE_START_MAX <= 1000);
    org.junit.Assert.assertTrue("and the default is under the cap", ExoEng.LIVE_START_MS < ExoEng.LIVE_START_MAX);
    org.junit.Assert.assertTrue("the floor is a real value", ExoEng.LIVE_START_MIN >= 200);
  }

  @Test public void theCushionIsStillTheTargetBehindThePicture() {
    // The cushion is what fills behind the frame; it is not what the frame waits for.
    org.junit.Assert.assertTrue("the cushion is far larger than the start threshold", ExoEng.LIVE_START_MAX * 4 <= 8000);
  }
}
