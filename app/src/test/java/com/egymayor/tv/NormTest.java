package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// Level match: on by default, one switch, a ramp that walks to the target instead of jumping, and audio untouched
// whenever the effect cannot be created.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class NormTest {
  @Test public void theSettingIsOnByDefaultAndOneSwitchTurnsItOff() {
    android.content.Context c = RuntimeEnvironment.getApplication();
    org.junit.Assert.assertTrue("level match is on out of the box", Store.normOn(c));
    Store.setNormOn(c, false);
    org.junit.Assert.assertFalse("and one switch turns it off", Store.normOn(c));
    Store.setNormOn(c, true);
    org.junit.Assert.assertTrue("and back on", Store.normOn(c));
  }
  @Test public void theGainWalksToTheTargetInsteadOfJumping() {
    int cur = 0;
    int steps = 0;
    while (cur != Norm.TARGET_MB && steps < 1000) { int next = Norm.step(cur, Norm.TARGET_MB); org.junit.Assert.assertTrue("never overshoots", next <= Norm.TARGET_MB); cur = next; steps++; }
    org.junit.Assert.assertEquals("it arrives", Norm.TARGET_MB, cur);
    org.junit.Assert.assertTrue("and it takes more than one step, so it is a ramp and not a jump: " + steps, steps >= 5);
    org.junit.Assert.assertEquals("no move when it is already there", Norm.TARGET_MB, Norm.step(Norm.TARGET_MB, Norm.TARGET_MB));
  }
  @Test public void withTheSwitchOffNothingIsAttached() {
    android.content.Context c = RuntimeEnvironment.getApplication();
    Store.setNormOn(c, false);
    Norm n = new Norm();
    n.attach(c, 12345);
    org.junit.Assert.assertFalse("audio untouched when he turns it off", n.active());
    org.junit.Assert.assertEquals("and the panel says off", "off", n.state());
    Store.setNormOn(c, true);
  }
  @Test public void aBoxThatRefusesTheEffectKeepsItsAudioAndSaysSo() {
    android.content.Context c = RuntimeEnvironment.getApplication();
    Store.setNormOn(c, true);
    Norm n = new Norm();
    n.attach(c, -1);                       // no session: nothing to attach to, and nothing changed
    org.junit.Assert.assertFalse(n.active());
    org.junit.Assert.assertTrue("the panel names the reason", n.state().startsWith("off ("));
  }
}
