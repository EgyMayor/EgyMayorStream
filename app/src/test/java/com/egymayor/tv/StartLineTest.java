package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * "Starting (12 s)... \u00b7 Server check skipped" stayed up over a playing picture. A line that says the channel is not
 * playing yet is taken down by the frame that proves otherwise, never by a clock, and a line that says something else
 * is left alone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StartLineTest {
  PlayerActivity open() {
    Item it = new Item();
    it.id = "1"; it.name = "Test channel"; it.kind = "live"; it.acct = "";
    it.url = "http://example.invalid/live.ts"; it.cat = "Test";
    java.util.List<Item> one = new java.util.ArrayList<>(); one.add(it);
    PlayerActivity.items = one; PlayerActivity.start = 0;
    return Robolectric.buildActivity(PlayerActivity.class).setup().get();
  }

  @Test public void theStartingLineComesDownWithTheFrame() {
    PlayerActivity a = open();
    a.msg.setText("Starting (12 s)...  \u00b7 Server check skipped");
    a.clearStartLines();
    assertEquals("no line over a playing picture", "", a.msg.getText().toString());
  }

  @Test public void aLineThatIsStillTrueIsLeftAlone() {
    PlayerActivity a = open();
    a.msg.setText("Radio audio could not start. Use the Player menu to switch player, or press Back.");
    a.clearStartLines();
    assertTrue("a line the frame does not answer stays", a.msg.getText().toString().startsWith("Radio audio"));
  }

  @Test public void noFrameMeansNoProof() {
    PlayerActivity a = open();
    a.firstFrameMs = -1;
    a.eng = null;
    assertTrue("without a frame there is nothing to clear the line with", !a.hasFrame());
  }
}
