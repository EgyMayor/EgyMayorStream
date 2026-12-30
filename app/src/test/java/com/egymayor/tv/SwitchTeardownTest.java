package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The switch between channels. The player prepared for the NEXT channel belongs to the channel he is going to, so the
// teardown of the one he is leaving must not touch it: this panel gives one connection per account and dropping it here
// can take the incoming stream's connection with it. Only leaving the screen lets it go.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class SwitchTeardownTest {
  @Test public void aSwitchDoesNotDropThePreparedNextPlayer() {
    PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    int before = PlayerActivity.parkedDrops;
    p.releaseEng();                       // the departing channel's teardown
    System.out.println("TEARDOWN switch drops=" + (PlayerActivity.parkedDrops - before));
    org.junit.Assert.assertEquals("a switch leaves the prepared player alone", before, PlayerActivity.parkedDrops);
  }
  @Test public void leavingTheScreenDoesDropIt() {
    PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    int before = PlayerActivity.parkedDrops;
    p.releaseEngAndParked();
    System.out.println("TEARDOWN leaving drops=" + (PlayerActivity.parkedDrops - before));
    org.junit.Assert.assertEquals("leaving the screen lets the prepared player go", before + 1, PlayerActivity.parkedDrops);
  }
  @Test public void theRuleSaysWhichTeardownIsWhich() {
    org.junit.Assert.assertFalse("a switch never drops the next player", PlayerActivity.teardownDropsParked(false));
    org.junit.Assert.assertTrue("leaving the screen does", PlayerActivity.teardownDropsParked(true));
  }
}
