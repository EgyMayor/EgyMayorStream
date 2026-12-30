package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The not-drawing warning and the ZAP picture mark share one proof. A channel that is visibly playing must never carry
// the warning, whatever the size callback did or did not report.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class NoPictureProofTest {
  @Test public void aProvenFrameNeverRaisesTheLine() {
    // noPicture() itself only knows elapsed time and "drawing"; the caller now also requires no proof of a frame, so a
    // proven frame keeps the line down even when the size callback never came.
    org.junit.Assert.assertTrue("the rule itself still fires on a genuinely dead open", PlayerActivity.noPicture(true, false, 5000, false));
    org.junit.Assert.assertFalse("but never for a picture that is proven", PlayerActivity.noPicture(true, false, 5000, true));
  }
  @Test public void theFrameMarkIsTheSameProof() throws Exception {
    Zap.tapNew();
    Zap.begin();
    Zap.mark(Zap.FRAME);
    org.junit.Assert.assertTrue("the zap carries the proof the warning checks", Zap.at[Zap.FRAME] != 0);
  }
}
