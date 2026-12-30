package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The remote's INFO window used to be a photograph of the moment it opened. It is rebuilt from live state now, from its
// own tick, so it keeps moving while the channel is stalled, dead or paused.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class InfoWindowTest {
  @Test public void theTextIsBuiltFromLiveStateEveryTime() {
    PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    p.firstFrameMs = 1200;
    String first = p.infoText();
    p.firstFrameMs = 4300;
    String second = p.infoText();
    System.out.println("INFOWINDOW first=" + first.replace('\n', '|') + " second=" + second.replace('\n', '|'));
    org.junit.Assert.assertTrue("the first read says 1.2 s", first.contains("1.2 s"));
    org.junit.Assert.assertTrue("the second read says 4.3 s", second.contains("4.3 s"));
  }

  @Test public void theWindowRewritesItselfWhileItIsOpen() {
    PlayerActivity p = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    p.showInfoDialog();
    org.junit.Assert.assertNotNull("the window is up with its own view", p.infoView);
    p.firstFrameMs = 2600;
    p.infoTick.run();                 // the window's own tick, the one it posts to itself every second
    String shown = p.infoView.getText().toString();
    String expected = p.fitInfo(p.infoText());
    System.out.println("INFOWINDOW shown=" + shown.replace('\n', '|') + " expected=" + expected.replace('\n', '|'));
    org.junit.Assert.assertEquals("the window shows what the state says now, not what it opened with", expected, shown);
  }
}
