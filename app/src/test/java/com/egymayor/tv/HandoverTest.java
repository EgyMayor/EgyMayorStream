package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

/**
 * One connection per account: when the player changes, the new one must not ask while the old one's socket is still
 * closing, and a channel that keeps the same player must not pay for a handover it does not make.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class HandoverTest {
  @Test public void aHandoverWaitsOutTheOldConnection() {
    assertEquals("nothing was open", 0, PlayerActivity.handoverWait(0));
    assertEquals("just let go: all of it but the millisecond that passed", 899, PlayerActivity.handoverWait(1));
    assertEquals("400 ms ago: what is left of it", 500, PlayerActivity.handoverWait(400));
    assertEquals("the gap has passed", 0, PlayerActivity.handoverWait(900));
    assertEquals("long ago", 0, PlayerActivity.handoverWait(9000));
  }
}
