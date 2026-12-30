package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// One row in the bottom strip. The strip carries the transport row (Live, Prev, Pause, Next, Fill, Audio, Subtitles).
// 1.1.154 anchored the speed picker to the bottom of the screen, so its row of speeds was drawn on top of the transport
// row and neither could be read. These hold the rule that came out of it: no dialog on this screen anchors itself into
// that strip, every dialog here goes through picker(), and picker() takes the strip off the screen while it is up.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class PlayerStripTest {
  static String source() throws Exception {
    java.io.File f = new java.io.File(System.getProperty("user.dir"), "src/main/java/com/egymayor/tv/PlayerActivity.java");
    if (!f.exists()) f = new java.io.File("app/src/main/java/com/egymayor/tv/PlayerActivity.java");
    return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
  }

  static String method(String src, String signature) {
    int at = src.indexOf(signature);
    org.junit.Assert.assertTrue("the method is in the file: " + signature, at >= 0);
    int open = src.indexOf('{', at);
    int depth = 0;
    for (int i = open; i < src.length(); i++) {
      char c = src.charAt(i);
      if (c == '{') depth++;
      else if (c == '}') { depth--; if (depth == 0) return src.substring(at, i + 1); }
    }
    return src.substring(at);
  }

  // The fault itself: a window anchored to the bottom edge, which is where the transport row lives.
  @Test public void noWindowIsAnchoredIntoTheBottomStrip() throws Exception {
    String src = source();
    boolean bottomAnchored = src.contains("setGravity(android.view.Gravity.BOTTOM")
        || src.contains("Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL")
        || src.contains("Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL");
    System.out.println("PLAYERSTRIP bottom-anchored window=" + bottomAnchored);
    org.junit.Assert.assertFalse("nothing may anchor a window into the transport row's strip", bottomAnchored);
  }

  // And the guard: every dialog this screen opens takes the strip away while it is up.
  @Test public void everyPickerTakesTheStripAndGivesItBack() throws Exception {
    String src = source();
    String body = method(src, "AlertDialog picker(AlertDialog.Builder b)");
    System.out.println("PLAYERSTRIP picker: " + body.replace('\n', ' '));
    org.junit.Assert.assertTrue("the strip is taken off the screen", body.contains("bottom.setVisibility(View.GONE)"));
    org.junit.Assert.assertTrue("and its scrim with it", body.contains("bottomScrim.setVisibility(View.GONE)"));
    org.junit.Assert.assertTrue("the overlay timer is stopped while the dialog is up", body.contains("h.removeCallbacks(hide)"));
    org.junit.Assert.assertTrue("the strip is given back on close", body.contains("bottom.setVisibility(View.VISIBLE)"));
    // Every dialog on this screen is wrapped, so a new one cannot skip the guard. The one exception is the INFO
    // diagnostic panel, which is created with .create() and shown later by its own key, so it cannot be wrapped here.
    int builders = 0, skipped = 0;
    for (int at = src.indexOf("new AlertDialog.Builder(this)"); at >= 0; at = src.indexOf("new AlertDialog.Builder(this)", at + 1)) {
      builders++;
      boolean wrapped = at >= 8 && src.startsWith("picker(", at - 8);
      boolean deferred = src.indexOf(".create()", at) >= 0 && src.indexOf(".create()", at) - at < 900;
      if (!wrapped && deferred) skipped++;
      if (!wrapped && !deferred) System.out.println("PLAYERSTRIP unwrapped dialog near: " + src.substring(Math.max(0, at - 60), at + 60).replace('\n', ' '));
    }
    System.out.println("PLAYERSTRIP builders=" + builders + " deferred=" + skipped);
    org.junit.Assert.assertEquals("only the INFO panel is created and shown later", 1, skipped);
  }

  // The speed picker is the single-choice list it was before 1.1.154, not a row of chips drawn at the bottom.
  @Test public void theSpeedPickerIsTheListItWasBefore() throws Exception {
    String body = method(source(), "void pickSpeed()");
    System.out.println("PLAYERSTRIP pickSpeed: " + body.replace('\n', ' '));
    org.junit.Assert.assertTrue("it is a single-choice list", body.contains("setSingleChoiceItems"));
    org.junit.Assert.assertTrue("wrapped in the strip guard", body.contains("picker(new AlertDialog.Builder(this)"));
    org.junit.Assert.assertFalse("no chip row", body.contains("setOrientation(android.widget.LinearLayout.HORIZONTAL)"));
    org.junit.Assert.assertFalse("and no bottom gravity", body.contains("Gravity.BOTTOM"));
  }
}
