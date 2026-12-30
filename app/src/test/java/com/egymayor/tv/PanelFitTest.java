package com.egymayor.tv;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The panel must fit the space between the bars by construction, and the OK button must stay inside it. The bug this
// guards: panelFits measured the box with AT_MOST, so every measurement came back capped at the available height and the
// answer was always "it fits" - the panel was never trimmed, and on his box the last lines and the OK fell off screen.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class PanelFitTest {
  static PlayerActivity open() {
    Item it = new Item();
    it.id = "1"; it.name = "Test channel"; it.kind = "live"; it.acct = ""; it.url = "http://example.invalid/live.ts"; it.cat = "Test";
    java.util.List<Item> one = new java.util.ArrayList<>();
    one.add(it);
    PlayerActivity.items = one;
    PlayerActivity.start = 0;
    return Robolectric.buildActivity(PlayerActivity.class).setup().get();
  }
  static String longText(int lines) {
    StringBuilder b = new StringBuilder("SOURCE direct URL   ATTEMPT 1");
    for (int i = 0; i < lines; i++) b.append("\nLINE ").append(i).append(" of a panel that is far too tall for the space it has");
    return b.append("\nEVENTS a | b | c | d | e | f | g | h | i | j").toString();
  }
  @Test public void aTextTallerThanTheSpaceIsNotAFit() {
    PlayerActivity p = open();
    p.buildDiagPanel();
    p.diagBox.getLayoutParams().width = 720;
    String tall = longText(60);
    org.junit.Assert.assertFalse("sixty lines cannot fit in 300 px", p.panelFits(tall, 720, 300));
    org.junit.Assert.assertTrue("one line does", p.panelFits("SOURCE direct URL", 720, 300));
  }
  @Test public void fitPanelTrimsAndSaysHowManyWereDropped() {
    PlayerActivity p = open();
    p.buildDiagPanel();
    p.diagBox.getLayoutParams().width = 720;
    // Ten long events wrap onto more rows than two do, so there is a height where dropping events is exactly what makes
    // the panel fit. The height is found with the panel's own measurement rather than a guessed number: three columns
    // hold more than two did, so a fixed height no longer lands on that boundary.
    String t = "SOURCE direct URL\nEVENTS alpha-channel-one | bravo-channel-two | charlie-channel-three | delta-channel-four"
        + " | echo-channel-five | foxtrot-channel-six | golf-channel-seven | hotel-channel-eight | india-channel-nine | juliet-channel-ten";
    int avail = -1;
    for (int h = 30; h <= 400; h += 2) {
      String cand = p.fitPanelAt(t, 720, h, 11);
      if (cand != null && (cand.contains("dropped to fit") || cand.contains("not shown")) && p.panelFits(cand, 720, h, 11)) { avail = h; break; }
    }
    org.junit.Assert.assertTrue("a space where the trim is what makes it fit", avail > 0);
    String fitted = p.fitPanel(t, 720, avail);
    System.out.println("FIT at " + avail + " -> " + fitted.replace('\n', '|'));
    org.junit.Assert.assertTrue("what was dropped is said in its place",
        fitted.contains("dropped to fit") || fitted.contains("not shown"));
    org.junit.Assert.assertFalse("and the whole thing is no longer carried", fitted.equals(t));
  }
  @Test public void theLiveHintIsTakenFromTheItem() {
    org.junit.Assert.assertTrue("a live channel says so", PlayerActivity.liveHintFor("live"));
    org.junit.Assert.assertFalse("a film does not", PlayerActivity.liveHintFor("movie"));
    org.junit.Assert.assertFalse("and neither does nothing", PlayerActivity.liveHintFor(null));
  }
}
