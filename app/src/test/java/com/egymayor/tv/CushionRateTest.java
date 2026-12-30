package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

/**
 * The cushion is sized from the measured rate: 8 s of the stream at most, a 6 s floor so a very slow stream still gets a
 * real cushion, and the profile default when nothing has been measured.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class CushionRateTest {
  @Test public void aHeavyStreamIsCappedAtEightSeconds() {
    assertEquals("30 s of a 24 Mbit/s stream is 90 MB; 8 s is what the box can keep",
        8000, EngState.rateCushion(30000, 24_000_000));
  }

  @Test public void aNormalStreamKeepsTheLevelDefaultWhenItIsSmaller() {
    assertEquals(6000, EngState.rateCushion(6000, 4_000_000));
  }

  @Test public void aVerySlowStreamStillGetsTheFloor() {
    assertEquals("the floor is 6 s, whatever the rate", 6000, EngState.rateCushion(4000, 400_000));
  }

  @Test public void anUnknownRateKeepsTheProfileDefault() {
    assertEquals("nothing measured: the level decides", 25000, EngState.rateCushion(25000, 0));
  }
}
