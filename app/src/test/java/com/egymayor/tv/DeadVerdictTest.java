package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** A channel is not dead because one attempt on one address failed. Three opens, and every address tried. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class DeadVerdictTest {
  @Test public void oneFailedOpenIsNotDead() {
    assertFalse("one try on one address proves nothing", PlayerActivity.mayCallDead(1, true));
  }

  @Test public void twoFailedOpensAreNotDead() {
    assertFalse(PlayerActivity.mayCallDead(2, true));
  }

  @Test public void threeOpensOnOneAddressIsDead() {
    assertTrue("three tries on the channel, its only address tried", PlayerActivity.mayCallDead(3, true));
  }

  @Test public void threeOpensWithAnAddressUntriedIsNotDead() {
    assertFalse("our address choice is not the channel's fault", PlayerActivity.mayCallDead(3, false));
  }

  @Test public void moreOpensWithEveryAddressTriedIsDead() {
    assertTrue(PlayerActivity.mayCallDead(5, true));
  }

  @Test public void aChannelIsDeadOnlyWhenEveryAddressHasFailed() {
    // Two addresses, and only the playlist one was ever tried: the channel is not dead, whatever the last address did.
    org.junit.Assert.assertFalse("one address of two has failed", PlayerActivity.mayCallDead(3, 1, 2));
    org.junit.Assert.assertFalse("and four tries on it change nothing", PlayerActivity.mayCallDead(4, 1, 2));
    org.junit.Assert.assertTrue("both addresses failed, three opens", PlayerActivity.mayCallDead(3, 2, 2));
    // One address, and it failed: that is the channel failing, and three opens is his bar.
    org.junit.Assert.assertTrue("the channel's only address failed", PlayerActivity.mayCallDead(3, 1, 1));
    org.junit.Assert.assertFalse("with no address known there is nothing to judge", PlayerActivity.mayCallDead(3, 0, 0));
  }
}
