package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The two-second window is for a start with another attempt behind it. A stream that has already played reconnects on a
 * connection that works, and a two-second cut there would turn a slow reconnect into a loop of reopens.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class QuickGiveUpTest {
  @Test public void aStartWithAnotherNameBehindItGivesUpQuickly() {
    assertTrue(PlayerActivity.quickGiveUp(0, 0, 1, false));
  }

  @Test public void aStartWithAnotherAddressBehindItGivesUpQuickly() {
    assertTrue(PlayerActivity.quickGiveUp(2, 0, 2, false));
  }

  @Test public void theLastAttemptKeepsTheLongWindow() {
    assertFalse("nothing behind it: the slow server gets its chance",
        PlayerActivity.quickGiveUp(2, 0, 1, false));
  }

  @Test public void aStreamThatHasPlayedNeverGetsTheShortWindow() {
    assertFalse("a reconnect is not a start", PlayerActivity.quickGiveUp(0, 0, 3, true));
  }
}
