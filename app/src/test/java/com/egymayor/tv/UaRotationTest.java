package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * His trace: VLC timed out twice on an HLS channel, the browser agent opened the same stream first time, and the app
 * spent ten seconds and a pointless TS attempt getting there. A connection that produced nothing rotates the player
 * name, on the same address and the same form, before the form is changed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class UaRotationTest {
  @Test public void aTimeoutRotatesTheName() {
    assertTrue(PlayerActivity.shouldRotateUa(true, 0, "Source error: timed out waiting for the stream"));
  }

  @Test public void theFormIsNotChangedUntilEveryNameIsTried() {
    assertTrue(PlayerActivity.shouldRotateUa(true, 1, "timed out"));
    assertFalse("two names tried, the last one is in use", PlayerActivity.shouldRotateUa(true, 2, "timed out"));
  }

  @Test public void aRefusalThatAnsweredIsNotARotation() {
    assertFalse("HTTP 403 is an answer, not an empty connection",
        PlayerActivity.shouldRotateUa(true, 0, "Source error: InvalidResponseCodeException: 403"));
  }

  @Test public void aFilmDoesNotRotateHere() {
    assertFalse(PlayerActivity.shouldRotateUa(false, 0, "timed out"));
  }
}
