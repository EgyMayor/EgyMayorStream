package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The false "not drawing a picture" line he photographed over a playing channel: the rule that raises it, held to what
// it must never do.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class NoPictureTest {
  @Test public void aPictureBeingDrawnNeverRaisesIt() {
    boolean v = PlayerActivity.noPicture(true, false, 60000, true);
    System.out.println("NOPIC drawing=true after 60s -> " + v);
    org.junit.Assert.assertFalse("frames are being drawn: never say there is no picture", v);
  }
  @Test public void itStillRaisesForAGenuineNoPicture() {
    System.out.println("NOPIC drawing=false after 5s -> " + PlayerActivity.noPicture(true, false, 5000, false));
    org.junit.Assert.assertTrue("built-in, nothing drawn, past four seconds: say it", PlayerActivity.noPicture(true, false, 5000, false));
    org.junit.Assert.assertFalse("not before four seconds", PlayerActivity.noPicture(true, false, 3999, false));
    org.junit.Assert.assertFalse("only once per open", PlayerActivity.noPicture(true, true, 60000, false));
    org.junit.Assert.assertFalse("never for Media3, which has its own path", PlayerActivity.noPicture(false, false, 60000, false));
  }
}
