package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The mode the app asks the box for: highest resolution first, then the rate nearest the stream - and never a mode
// below the one the box is already in (that guard lives in applyFps and is stated here as the rule it protects).
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ModePickTest {
  @Test public void anExactMultipleBeatsAMerelyCloseRate() {
    org.junit.Assert.assertTrue("24 fps takes 24 Hz over 25 Hz", PlayerActivity.betterRate(24f, 25f, 24f));
    org.junit.Assert.assertTrue("and 60 over 24", PlayerActivity.betterRate(60f, 24f, 30f));
  }
  @Test public void amongExactMultiplesTheLowerOneWins() {
    org.junit.Assert.assertTrue("a 24 fps film takes 24 Hz, not 48", PlayerActivity.betterRate(24f, 48f, 24f));
    org.junit.Assert.assertFalse("and not the other way round", PlayerActivity.betterRate(48f, 24f, 24f));
  }
  @Test public void withNoMultipleTheClosestRateWins() {
    org.junit.Assert.assertTrue(PlayerActivity.betterRate(50f, 60f, 50f));
    org.junit.Assert.assertFalse(PlayerActivity.betterRate(30f, 50f, 50f));
  }
  @Test public void whatCountsAsAMultiple() {
    org.junit.Assert.assertTrue(PlayerActivity.isMultiple(50f, 25f));
    org.junit.Assert.assertTrue(PlayerActivity.isMultiple(60f, 30f));
    org.junit.Assert.assertFalse(PlayerActivity.isMultiple(60f, 25f));
    org.junit.Assert.assertFalse("no rate is a multiple of zero", PlayerActivity.isMultiple(60f, 0f));
  }
}
