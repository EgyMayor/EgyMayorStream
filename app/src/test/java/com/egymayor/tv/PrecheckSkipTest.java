package com.egymayor.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The pre-check is skipped only where it has nothing left to find: a host that answered before, with the player name
 * that worked kept for it. A host with no memory keeps the check, and so does one that has never answered.
 */
public class PrecheckSkipTest {
  @Test public void aHostThatAnsweredWithAPlayerNameKeptNeedsNoCheck() {
    assertTrue(PlayerActivity.hostRemembered(1L, true));
    assertTrue(PlayerActivity.hostRemembered(System.currentTimeMillis(), true));
  }

  @Test public void aHostWithNoMemoryKeepsTheCheck() {
    assertFalse(PlayerActivity.hostRemembered(0L, false));
    assertFalse(PlayerActivity.hostRemembered(0L, true));      // a name but no proof the host answers
    assertFalse(PlayerActivity.hostRemembered(1L, false));     // an answer but no player name to use
  }
}
