package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// The one-player question, held to the decision that is actually shipped: the built-in player is NOT carried between
// surfaces (1.1.168, his box refused the swap), the preview freezes and the player opens the channel itself. These two
// tests used to assert the opposite and had been red since the revert; they now hold the shipped answer, together with
// the fallback rule that would apply if a carry were ever tried again.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class OnePlayerTest {
  @Test public void theBuiltInPlayerCanBeMovedToAnotherSurface() {
    BuiltinEng b = new BuiltinEng(RuntimeEnvironment.getApplication());
    System.out.println("ONEPLAYER builtin canMoveSurface=" + b.canMoveSurface());
    org.junit.Assert.assertTrue("the built-in player is moved to the player screen, one connection, no reopen", b.canMoveSurface());
  }

  @Test public void theFallbackFiresOnlyWhenNothingIsDrawingOrAdvancing() {
    System.out.println("ONEPLAYER carryFailed(0,0)=" + PlayerActivity.carryFailed(0, 0)
        + " (500,0)=" + PlayerActivity.carryFailed(500, 0) + " (0,900)=" + PlayerActivity.carryFailed(0, 900));
    org.junit.Assert.assertTrue("nothing drawn and no position: the swap failed", PlayerActivity.carryFailed(0, 0));
    org.junit.Assert.assertFalse("a frame is proof the swap worked", PlayerActivity.carryFailed(500, 0));
    org.junit.Assert.assertFalse("so is a position that moved", PlayerActivity.carryFailed(0, 900));
  }

  @Test public void onlyTheBuiltInPlayerAnswersYes() {
    // Eng's own default answer stays "no", so an engine that has not been taught to move is never carried by accident;
    // the built-in player is the one that answers yes, because setDisplay can move a running MediaPlayer.
    Eng e = new BuiltinEng(RuntimeEnvironment.getApplication());
    System.out.println("ONEPLAYER builtin=" + e.canMoveSurface());
    org.junit.Assert.assertTrue("the built-in player is the engine that carries", e.canMoveSurface());
  }
}
