package com.egymayor.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * The live cushion's two directions. It steps down after a minute of clean playback, and back up after five - never
 * above the profile the engine started on, so a channel that wobbles is not left on the smallest cushion for the rest
 * of the session, and a channel that is fine does not oscillate.
 */
public class CushionStepTest {
  @Test public void oneCleanMinuteStepsDown() {
    assertTrue(ExoEng.shouldStepDown(60000, 1));
    assertFalse(ExoEng.shouldStepDown(59999, 1));
    assertFalse("already at the floor", ExoEng.shouldStepDown(600000, 0));
  }

  @Test public void fiveCleanMinutesStepUpOneLevel() {
    assertTrue(ExoEng.shouldStepUp(300000, 0, 1));
    assertFalse("not yet", ExoEng.shouldStepUp(299999, 0, 1));
  }

  @Test public void aStepUpNeverPassesTheStartingProfile() {
    assertFalse("already where it started", ExoEng.shouldStepUp(600000, 1, 1));
    assertFalse("started at the floor", ExoEng.shouldStepUp(600000, 0, 0));
    assertTrue("one below the start", ExoEng.shouldStepUp(600000, 1, 2));
  }

  @Test public void winningALevelBackCostsMoreThanLosingIt() {
    // the guard against oscillation: down after 60 s, up only after 300 s
    assertTrue(ExoEng.shouldStepDown(60000, 1));
    assertFalse(ExoEng.shouldStepUp(60000, 0, 1));
  }
}
