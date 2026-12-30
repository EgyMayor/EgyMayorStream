package com.egymayor.tv;
import org.junit.Test;

// What counts as a stall. This is the test that would have caught the wait for the first frame being printed as a
// 53 second rebuffer at +0:01, and a rebuffer left over from an earlier attempt being charged to the new one.
public class StallCountingTest {
  @Test public void theWaitForTheFirstFrameIsNotARebuffer() {
    org.junit.Assert.assertFalse("no picture yet: the channel is still starting",
        PlayerActivity.rebufferCounts(false, 1000, 2000));
  }
  @Test public void aRebufferThatBeganBeforeThisStartIsDiscarded() {
    org.junit.Assert.assertFalse("it began 3 s before this attempt started",
        PlayerActivity.rebufferCounts(true, 1000, 4000));
  }
  @Test public void aRebufferInsideThisStartIsCounted() {
    org.junit.Assert.assertTrue(PlayerActivity.rebufferCounts(true, 4000, 4000));
    org.junit.Assert.assertTrue(PlayerActivity.rebufferCounts(true, 5000, 4000));
  }
  @Test public void aStallNeedsAPictureNoPauseAndSixSeconds() {
    org.junit.Assert.assertFalse("no picture", PlayerActivity.stallCounts(false, false, 1000, 1000, 9000));
    org.junit.Assert.assertFalse("he paused it", PlayerActivity.stallCounts(true, true, 1000, 1000, 9000));
    org.junit.Assert.assertFalse("only five seconds", PlayerActivity.stallCounts(true, false, 1000, 1000, 5000));
    org.junit.Assert.assertTrue("six seconds on a frozen position", PlayerActivity.stallCounts(true, false, 1000, 1000, 6000));
    org.junit.Assert.assertFalse("the position is still moving", PlayerActivity.stallCounts(true, false, 2000, 1000, 6000));
  }
}
