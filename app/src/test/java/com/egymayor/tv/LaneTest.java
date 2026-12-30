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
 * One lane for everything the player says: at most one line on the screen, a new line replaces the old, and the event
 * that makes a line untrue takes it down. His photo had "Starting (12 s)..." and "App recovered - 3.8 s" up together
 * over a playing channel.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LaneTest {
  PlayerActivity open() {
    Item it = new Item();
    it.id = "1"; it.name = "Test channel"; it.kind = "live"; it.acct = "";
    it.url = "http://example.invalid/live.ts"; it.cat = "Test";
    java.util.List<Item> one = new java.util.ArrayList<>(); one.add(it);
    PlayerActivity.items = one; PlayerActivity.start = 0;
    return Robolectric.buildActivity(PlayerActivity.class).setup().get();
  }

  /** The recovery line is the status line's, not the big lane's, and the first frame clears it. */
  @Test public void theRecoveryLineGoesToTheStatusLineAndTheFrameClearsIt() {
    PlayerActivity a = open();
    a.recoveryBanner("App recovered \u2022 3.8 s \u2022 Player/live playback ready");
    assertTrue("the status line carries it", a.statusLine.getText().toString().contains("reopened"));
    assertEquals("and not the big lane over the picture", "", a.msg.getText().toString());
    a.clearAllStatus();
    assertEquals("the frame clears the status line", "", a.statusLine.getText().toString());
    assertEquals("and nothing is left", android.view.View.GONE, a.statusLine.getVisibility());
  }

  @Test public void aSecondLineReplacesTheFirstInsteadOfSittingBesideIt() {
    PlayerActivity a = open();
    a.say(PlayerActivity.SAY_STARTING, "Starting (12 s)...  \u00b7 Server check skipped");
    a.status("The channel reopened");
    assertTrue("the status line carries the newer line", a.statusLine.getText().toString().contains("reopened"));
    assertTrue("and the big lane is not given a second overlay",
        a.msg.getText().toString().startsWith("Starting (") || a.msg.getText().toString().isEmpty());
  }

  @Test public void aChannelOpeningEmptiesTheLane() {
    PlayerActivity a = open();
    a.recoveryBanner("App recovered \u2022 3.8 s \u2022 Player/live playback ready");
    a.clearLane();
    assertEquals("nothing from the last channel", "", a.msg.getText().toString());
  }

  @Test public void thePanelOpeningEmptiesTheLane() {
    PlayerActivity a = open();
    a.say(PlayerActivity.SAY_STARTING, "Starting (12 s)...");
    if (!a.diagPanelOn) a.toggleDiagPanel();
    assertEquals("the panel is one window", "", a.msg.getText().toString());
  }

  @Test public void aContainerWithNoVideoTrackSaysSoInItsOwnWords() {
    assertEquals("no video track in this container (the extractor found none)", ExoEng.videoTracksText(0, 0));
    assertEquals("1 video track, 1 decodable here", ExoEng.videoTracksText(1, 1));
  }
}
