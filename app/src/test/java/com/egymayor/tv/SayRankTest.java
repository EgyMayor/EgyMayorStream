package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// One message slot: the refusal, the stall and the not-drawing lines cannot stack on top of each other.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class SayRankTest {
  @Test public void aStrongerLineIsNotReplacedByAWeakerOne() {
    org.junit.Assert.assertFalse("buffering must not land on a refusal",
        PlayerActivity.sayWins(PlayerActivity.SAY_PROGRESS, PlayerActivity.SAY_REFUSAL));
    org.junit.Assert.assertFalse("buffering must not land on a stall",
        PlayerActivity.sayWins(PlayerActivity.SAY_PROGRESS, PlayerActivity.SAY_STALL));
    org.junit.Assert.assertFalse("a stall must not land on a refusal",
        PlayerActivity.sayWins(PlayerActivity.SAY_STALL, PlayerActivity.SAY_REFUSAL));
  }
  @Test public void aStrongerLineReplacesAWeakerOne() {
    org.junit.Assert.assertTrue(PlayerActivity.sayWins(PlayerActivity.SAY_REFUSAL, PlayerActivity.SAY_STALL));
    org.junit.Assert.assertTrue(PlayerActivity.sayWins(PlayerActivity.SAY_STALL, PlayerActivity.SAY_PROGRESS));
    org.junit.Assert.assertTrue(PlayerActivity.sayWins(PlayerActivity.SAY_PICTURE, PlayerActivity.SAY_STALL));
  }
  @Test public void theSameRankReplacesItself() {
    org.junit.Assert.assertTrue(PlayerActivity.sayWins(PlayerActivity.SAY_STALL, PlayerActivity.SAY_STALL));
    org.junit.Assert.assertTrue(PlayerActivity.sayWins(PlayerActivity.SAY_PROGRESS, PlayerActivity.SAY_PROGRESS));
  }
}
