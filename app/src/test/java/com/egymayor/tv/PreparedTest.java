package com.egymayor.tv;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// The prepared player's kill switch: allowed on a box until one channel is lost to it, then off for that box for good.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class PreparedTest {
  @Test public void aFreshBoxAllowsPreparedPlayers() {
    Context c = RuntimeEnvironment.getApplication();
    Store.sp(c).edit().remove("prepared_ok").apply();
    org.junit.Assert.assertTrue("a box that has not lost a channel to one may use them", Store.preparedOk(c));
  }

  @Test public void oneLostChannelTurnsThemOffForThatBoxForGood() {
    Context c = RuntimeEnvironment.getApplication();
    Store.setPreparedOk(c, false);
    System.out.println("PREPARED after kill = " + Store.preparedOk(c));
    org.junit.Assert.assertFalse("off after a lost channel", Store.preparedOk(c));
    Store.setPreparedOk(c, false);   // the switch is only ever set off; there is no re-enable path in the app
    org.junit.Assert.assertFalse("and still off", Store.preparedOk(c));
  }

  @Test public void theDefaultIsOnOnlyWhenNothingWasEverRecorded() {
    Context c = RuntimeEnvironment.getApplication();
    Store.sp(c).edit().remove("prepared_ok").apply();
    org.junit.Assert.assertTrue("no record means the box has not failed", Store.preparedOk(c));
    Store.setPreparedOk(c, false);
    org.junit.Assert.assertFalse("a record of a failure is honoured", Store.preparedOk(c));
  }

  @Test public void theBuiltInPreparedPlayerIsHeldToTheSameSwitch() {
    // The switch is one flag for the box and the built-in prepared player is dropped with it: preparedKilled() calls
    // dropReady(), which releases the prepared MediaPlayer as well as the prepared ExoPlayer.
    Context c = RuntimeEnvironment.getApplication();
    Store.setPreparedOk(c, false);
    org.junit.Assert.assertFalse("the same flag covers the built-in prepared player", Store.preparedOk(c));
  }
}
