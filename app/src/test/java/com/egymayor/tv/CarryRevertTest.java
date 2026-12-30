package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// The built-in player is back on the old path: the preview freezes and stops, the player opens the channel itself. A
// channel that plays after a reload beats a channel that does not play at all.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class CarryRevertTest {
  // It WAS reverted on 2026-12-19 because a carried MediaPlayer reached the player screen, never prepared and ended in
  // four stacked failure messages. Both causes are now fixed: attach() sets the display the moment a surface that
  // already exists is handed over (a callback added afterwards never gets surfaceCreated), and play() no longer asks
  // for a fresh start after a successful adopt, which had replaced the carried player with a second connection. The
  // 1.5 s fallback in adopt() still reopens if the moved player does not paint.
  @Test public void theBuiltInPlayerIsCarriedAndTheFallbackBoundsIt() {
    BuiltinEng b = new BuiltinEng(RuntimeEnvironment.getApplication());
    System.out.println("CARRY builtin canMoveSurface=" + b.canMoveSurface()
        + " fallbackOnNothing=" + PlayerActivity.carryFailed(0, 0));
    org.junit.Assert.assertTrue("the running player moves to the player screen instead of a second connection", b.canMoveSurface());
    org.junit.Assert.assertTrue("and a move that never paints is still caught by the fallback", PlayerActivity.carryFailed(0, 0));
  }
}
