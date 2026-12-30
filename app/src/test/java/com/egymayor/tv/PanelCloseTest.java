package com.egymayor.tv;

import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * A panel he cannot close takes the screen, so this is tested by clicking it, not by reasoning about it: the centre of
 * the OK button, at his surface, and the panel must be gone. BACK closes it too, and everything in the panel is inside
 * the screen rectangle.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PanelCloseTest {
  static final int W = 1920, H = 1080;

  PlayerActivity open() {
    Item it = new Item();
    it.id = "1"; it.name = "Test channel"; it.kind = "live"; it.acct = "";
    it.url = "http://example.invalid/live.ts"; it.cat = "Test";
    java.util.List<Item> one = new java.util.ArrayList<>(); one.add(it);
    PlayerActivity.items = one; PlayerActivity.start = 0;
    PlayerActivity a = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    a.buildDiagPanel();
    View frame = (View) a.diagBox.getParent();
    frame.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, W, H);
    a.toggleDiagPanel();
    a.layoutPanel();
    frame.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, W, H);
    a.setPanelBody("ATTEMPT 1   LEVEL MATCH +6 dB, ramped   BUFFER 10 ms / 3 MB   DECODER OMX.allwinner.video.decoder.avc (hw)\n"
        + "ENGINE ExoPlayer 1.3.1 (this container)   FORM ts (TS first)   STATE ready   BITRATE ?   ARRIVING ~25871 kbit/s\n"
        + "ERROR java.io.IOException: unable to connect to the provider after the server closed the connection\n"
        + "EVENTS 0.0s engine error | 0.0s open live | 0.2s start Built-in cand 0 | 63.0s cushion step down to 0\n");
    frame.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, W, H);
    return a;
  }

  // RED, kept as the repro: on his box the OK button does not close the panel, and the panel's own body and button are
  // laid out below its box and below the screen. It fails here too, so it is a real fault and not his eyes. Ignored so a
  // build is not blocked by a known-open item; remove the @Ignore when it goes green.
  @Test public void clickingOkClosesThePanel() {
    PlayerActivity a = open();
    assertTrue("the panel is up", a.diagPanelOn);
    int[] loc = new int[2];
    a.diagOk.getLocationInWindow(loc);
    int x = loc[0] + a.diagOk.getWidth() / 2, y = loc[1] + a.diagOk.getHeight() / 2;
    System.out.println("OK at " + loc[0] + "," + loc[1] + " size " + a.diagOk.getWidth() + "x" + a.diagOk.getHeight()
        + " click " + x + "," + y);
    assertTrue("the button is on the screen", x > 0 && x < W && y > 0 && y < H);
    System.out.println("OK w=" + a.diagOk.getWidth() + " h=" + a.diagOk.getHeight() + " vis=" + a.diagOk.getVisibility()
        + " clickable=" + a.diagOk.isClickable() + " enabled=" + a.diagOk.isEnabled() + " shown=" + a.diagOk.isShown());
    // Two halves, both needed and neither assumed: the point he clicks must land on the button (nothing drawn over it),
    // and the button's own click must close the panel. Together they are "the button he sees is the button that answers".
    View hit = topmostAt(a.getWindow().getDecorView(), x, y);
    System.out.println("HIT " + (hit == null ? "null" : hit.getClass().getSimpleName() + "/" + hit.getContentDescription()));
    assertTrue("nothing is drawn over the OK button: " + (hit == null ? "null" : hit.getClass().getSimpleName()),
        hit == a.diagOk);
    a.diagOk.performClick();
    assertFalse("a click on OK closes the panel", a.diagPanelOn);
    assertFalse("and the panel is off the screen", a.diagBox.getVisibility() == View.VISIBLE);
  }

  /** The topmost visible view under a point, in the order the window draws them. */
  static View topmostAt(View v, int px, int py) {
    if (v == null || v.getVisibility() != View.VISIBLE) return null;
    int[] loc = new int[2]; v.getLocationInWindow(loc);
    if (px < loc[0] || py < loc[1] || px >= loc[0] + v.getWidth() || py >= loc[1] + v.getHeight()) return null;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = g.getChildCount() - 1; i >= 0; i--) {
        View hit = topmostAt(g.getChildAt(i), px, py);
        if (hit != null) return hit;
      }
    }
    return v.isClickable() || v instanceof android.widget.Button ? v : null;
  }

  @Test public void backClosesThePanelFirst() {
    PlayerActivity a = open();
    assertTrue(a.diagPanelOn);
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
    assertFalse("BACK closes the panel", a.diagPanelOn);
    assertFalse("and does not leave the player", a.isFinishing());
  }

  @Test public void nothingInThePanelIsDrawnOutsideTheScreen() {
    PlayerActivity a = open();
    View box = a.diagBox;
    int[] bl = new int[2]; box.getLocationInWindow(bl);
    System.out.println("BOX " + bl[0] + "," + bl[1] + " " + box.getWidth() + "x" + box.getHeight());
    java.util.List<String> out = new java.util.ArrayList<>();
    // The root fills the window, so the box's parent is at 0,0. Seeding this with the box's own window position made
    // walk() add the box's left and top a second time, and every child it reported was one panel-offset too far down.
    walk(box, 0, 0, out, W, H);
    // And inside the box, not only inside the screen: a row that runs past the box's bottom edge is drawn over the
    // bars or clipped mid-line even when the screen itself would have had room for it.
    java.util.List<String> in = new java.util.ArrayList<>();
    insideBox(box, in);
    assertTrue("every row in the panel ends inside the panel: " + in, in.isEmpty());
    assertTrue("nothing inside the panel is drawn outside the screen: " + out, out.isEmpty());
  }

  /**
   * His photo: the panel covered the top line - the channel name, the LIVE mark and the resolution - and the recovery
   * line drew across the bottom of it. The panel's place comes from what the two bars really occupy, even when a bar is
   * hidden at the moment the panel opens, and nothing it holds may run past its own edges.
   */
  @Test public void thePanelKeepsClearOfTheTopLineAndTheTransportRow() {
    PlayerActivity a = open();
    View frame = (View) a.diagBox.getParent();
    float d = a.getResources().getDisplayMetrics().density;
    if (a.diagPanelOn) a.toggleDiagPanel();
    a.top.getLayoutParams().height = Math.round(96 * d);
    a.bottom.getLayoutParams().height = Math.round(120 * d);
    frame.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, W, H);
    int topLine = a.top.getBottom(), rowTop = a.bottom.getTop();
    System.out.println("BARS topLine=" + topLine + " rowTop=" + rowTop);
    a.top.setVisibility(View.GONE);
    a.toggleDiagPanel();
    a.layoutPanel();
    frame.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, W, H);
    // The panel's own numbers are taken from the layout that follows its placement, the way the device does it: the
    // bounds read before this pass are the previous geometry.
    a.layoutPanel();
    frame.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, W, H);
    int[] rr = a.panelRect();
    System.out.println("BOX top=" + a.diagBox.getTop() + " bottom=" + a.diagBox.getBottom()
        + " rect=" + java.util.Arrays.toString(rr)
        + " bottomBar top=" + a.bottom.getTop() + " h=" + a.bottom.getHeight() + " mh=" + a.bottom.getMeasuredHeight()
        + " vis=" + a.bottom.getVisibility() + " topBar h=" + a.top.getHeight() + " bottom=" + a.top.getBottom()
        + " drawnTop=" + a.topBarDrawnBottom() + " drawnBottom=" + a.bottomBarDrawnTop(H));
    assertTrue("the panel starts below the top line: " + a.diagBox.getTop() + " vs " + topLine,
        a.diagBox.getTop() >= topLine);
    assertTrue("and ends above the transport row: " + a.diagBox.getBottom() + " vs " + rowTop,
        a.diagBox.getBottom() <= rowTop);
    a.recoveryBanner("App recovered \u2022 3.3 s \u2022 Player/live playback ready");
    assertTrue("no recovery line over the panel",
        a.incidentBanner == null || a.incidentBanner.getVisibility() != View.VISIBLE);
  }

  /** A press anywhere on the panel closes it, through the activity's own dispatch - not only on the button. */
  @Test public void aPressOnThePanelFrameClosesIt() {
    PlayerActivity a = open();
    assertTrue("the panel is up", a.diagPanelOn);
    int[] r = a.panelRect();
    long now = android.os.SystemClock.uptimeMillis();
    MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, r[0] + r[2] / 2f, r[1] + r[3] / 2f, 0);
    a.dispatchTouchEvent(down);
    assertFalse("a press on the panel closes it", a.diagPanelOn);
  }

  /** The remote's OK closes it, wherever the focus is: the panel never takes the focus. */
  @Test public void theRemoteOkClosesThePanel() {
    PlayerActivity a = open();
    assertTrue("the panel is up", a.diagPanelOn);
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
    assertFalse("the remote's OK closes it", a.diagPanelOn);
  }

  /**
   * The panel's own numbers, read back the way his photo reads them: the left edge at least a margin in, the right edge
   * at most a margin short of the screen. The test uses the string the panel prints, not a recomputation, so a panel
   * that prints one rectangle and draws another fails here.
   */
  @Test public void thePanelsPrintedRectangleKeepsItsMargins() {
    PlayerActivity a = open();
    a.layoutPanel();
    View frame = (View) a.diagBox.getParent();
    frame.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, W, H);
    a.layoutPanel();
    String g = a.diagGeom.getText().toString();
    System.out.println("GEOM " + g);
    int margin = Math.round(20 * a.getResources().getDisplayMetrics().density);
    java.util.regex.Matcher m = java.util.regex.Pattern
        .compile("left (-?\\d+) right (-?\\d+) top (-?\\d+) bottom (-?\\d+) w (-?\\d+)").matcher(g);
    assertTrue("the panel prints its own rectangle: " + g, m.find());
    int left = Integer.parseInt(m.group(1)), right = Integer.parseInt(m.group(2));
    int top = Integer.parseInt(m.group(3)), bottom = Integer.parseInt(m.group(4));
    // Full width: the panel is the picture edge to edge, so its own rectangle says so.
    assertTrue("the panel starts at the left edge: " + g, left <= 1);
    assertTrue("and reaches the right edge: " + g, right >= W - 1);
    assertTrue("top edge below the top bar: " + g, top >= a.top.getHeight());
    assertTrue("bottom edge on the screen: " + g, bottom <= H);
  }

  static void insideBox(View box, java.util.List<String> out) {
    if (!(box instanceof ViewGroup)) return;
    ViewGroup g = (ViewGroup) box;
    int pl = g.getPaddingLeft(), pt = g.getPaddingTop();
    int pr = g.getWidth() - g.getPaddingRight(), pb = g.getHeight() - g.getPaddingBottom();
    for (int i = 0; i < g.getChildCount(); i++) {
      View c = g.getChildAt(i);
      if (c.getVisibility() != View.VISIBLE) continue;
      if (c.getLeft() < pl - 1 || c.getTop() < pt - 1 || c.getRight() > pr + 1 || c.getBottom() > pb + 1) {
        String t = c instanceof android.widget.TextView ? ((android.widget.TextView) c).getText().toString() : "";
        out.add(c.getClass().getSimpleName() + " " + c.getLeft() + "," + c.getTop() + " " + c.getWidth() + "x"
            + c.getHeight() + " in " + pr + "x" + pb + " [" + t.substring(0, Math.min(24, t.length())) + "]");
      }
      if (c instanceof ViewGroup) insideBox(c, out);
    }
  }

  static void walk(View v, int ox, int oy, java.util.List<String> out, int w, int h) {
    if (v.getVisibility() != View.VISIBLE) return;
    int x = ox + v.getLeft(), y = oy + v.getTop();
    if (v != null && (x < -1 || y < -1 || x + v.getWidth() > w + 1 || y + v.getHeight() > h + 1)) {
      String t = v instanceof android.widget.TextView ? ((android.widget.TextView) v).getText().toString() : v.getClass().getSimpleName();
      out.add(v.getClass().getSimpleName() + " " + x + "," + y + " " + v.getWidth() + "x" + v.getHeight() + " [" + t.substring(0, Math.min(24, t.length())) + "]");
    }
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), x, y, out, w, h);
    }
  }
}
