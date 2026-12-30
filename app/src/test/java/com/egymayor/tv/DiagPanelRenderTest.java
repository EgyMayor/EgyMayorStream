package com.egymayor.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/**
 * The real information panel, built by the player's own code, at his screen and at a small one: the width is the screen
 * less a margin on both sides, the fields sit in columns and wrap inside them, and the OK button is on screen. Drawn so
 * the picture can be looked at instead of asserted.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DiagPanelRenderTest {
  static final String TEXT =
      "SOURCE our source: playlist read by us (1920x1080 9499 kbit/s, 6 s segments)  ATTEMPT 1  UA EgyMayorStream/1.1 (Android)\n"
    + "FREEZES 0  LIVE buffer auto\n"
    + "FEED reader/5s 34  player/5s 41  buffer 2718 KB of 4096 KB\n"
    + "BUFFER 5200 ms held (2 segments)  11 MB supplied  (profile 0, lowram)\n"
    + "BUFFERED 5200 ms now  learned 6000 ms  effective 6000 ms  ours to keep\n"
    + "TARGET 6000 ms  LIMIT ours\n"
    + "PEAK AHEAD 6100 ms  HELD 11 MB supplied  memory held 256 KB ring max\n"
    + "BITRATE 9499 kbit/s (stated by the playlist)  ARRIVING ~9502 kbit/s\n"
    + "SURFACE attached before the start   player video 1920x1080\n"
    + "VIDEO 1920x1080 avc  DECODER hardware OMX.allwinner.video.decoder.avc for 1920x1080, MediaPlayer does not say which it used\n"
    + "REBUFFERS 0  BUFFERING 0 s  DROPPED ?\n"
    + "FRAMES not reported by the platform player  last frame 0 s ago  audio position not reported (one clock)\n"
    + "ENGINE MediaPlayer API 29  FORM m3u8 (this server played HLS before)\n"
    + "STATE playing\n"
    + "AUDIO mp4a  mode 1\n"
    + "START not yet\n"
    + "PLAY 1:32  READS 0  CUSHION 6s\n"
    + "MIN AHEAD 5.2s  BEHIND LIVE 6.0s  RATE 1.00x\n"
    + "ZAP picture 9502 ms from the tap (all attempts)\n"
    + "HEAP 22 of 256 MB  LOWRAM yes  ATTEMPTS 1\n"
    + "HEALTH ahead n/a (the platform player reports no buffered duration)  target 6000 ms  watchdog armed  last fire -\n"
    + "TRACKS video avc  audio mp4a 2ch\n"
    + "STREAM formats HLS,TS  container ts  engine Built-in  address 1 of 2  host profh****.shop:2095\n"
    + "ERROR none\n"
    + "ALLOCATOR 3 MB held of 12 MB target  cushion 6000 ms at 9499 kbit/s  budget 12 MB\n"
    + "TRACE from the tap: rate arriving and cushion held at each step\n"
    + "+0.0 s \u00b7 press \u00b7 rate - \u00b7 cushion -\n"
    + "+0.3 s \u00b7 address asked \u00b7 rate 9.5 Mbit/s \u00b7 cushion 0.0 s\n"
    + "+0.4 s \u00b7 address back \u00b7 rate 9.5 Mbit/s \u00b7 cushion 0.0 s\n"
    + "+0.5 s \u00b7 read \u00b7 rate 9.5 Mbit/s \u00b7 cushion 0.0 s\n"
    + "+0.6 s \u00b7 engine \u00b7 rate 9.5 Mbit/s \u00b7 cushion 0.0 s\n"
    + "+0.6 s \u00b7 connect \u00b7 rate 9.5 Mbit/s \u00b7 cushion 0.0 s\n"
    + "+1.2 s \u00b7 bytes \u00b7 rate 9.5 Mbit/s \u00b7 cushion 1.2 s\n"
    + "+2.1 s \u00b7 picture \u00b7 rate 9.4 Mbit/s \u00b7 cushion 2.4 s\n"
    + "SAMPLES 1 s apart +1.0 s 9.5 Mbit/s 1.2 s held | +2.0 s 9.4 Mbit/s 2.4 s held | +3.0 s 9.5 Mbit/s 4.1 s held | +4.0 s 9.4 Mbit/s 5.2 s held\n"
    + "EVENTS 0.0s open live | 0.2s start Built-in cand 0 | 0.6s playlist read, 1 variant | 1.2s bytes | 2.1s first frame\n";

  private void render(int w, int h, String out) throws Exception {
    Item it = new Item();
    it.id = "1"; it.name = "Test channel"; it.kind = "live"; it.acct = ""; it.url = "http://example.invalid/live.ts"; it.cat = "Test";
    java.util.List<Item> one = new java.util.ArrayList<>();
    one.add(it);
    PlayerActivity.items = one;
    PlayerActivity.start = 0;
    PlayerActivity a = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    a.buildDiagPanel();
    String shown = U.scrubUrls(TEXT);
    // Opened the way the app opens it, so what is rendered is what the INFO key shows - including what steps aside.
    a.toggleDiagPanel();
    a.stopDiagSampler();   // the render draws the fixture body, not a live sample
    View frame = (View) a.diagBox.getParent();
    frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, w, h);
    a.layoutPanel();
    frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, w, h);
    // The tiles carry real values, including the long decoder name, before anything is measured: they are part of
    // what has to fit.
    // A real sample: 7.6 s buffered against an 8.0 s target. The old fixture passed 1,244,800 ms, which drew
    // "Ahead 1244.8 s" beside "target 8.0 s" - a number no session can produce, and it read as the Ahead fault
    // coming back in a render that was meant to prove it fixed.
    a.updateDiagTiles(7600, 8000);
    // the same path the device takes: curate, then fit, then the body
    a.setPanelBody(a.fitPanel(PlayerActivity.curate(shown), a.panelWidth(), a.panelSpace()));
    frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, w, h);
    float d = a.getResources().getDisplayMetrics().density;
    int margin = Math.round(20 * d);
    System.out.println("BOX " + w + "x" + h + " density=" + d + " w=" + a.diagBox.getWidth() + " h=" + a.diagBox.getHeight()
        + " left=" + a.diagBox.getLeft() + " right=" + a.diagBox.getRight()
        + " top=" + a.diagBox.getTop() + " bottom=" + a.diagBox.getBottom()
        + " rowsH=" + a.diagRows.getHeight() + " okTop=" + a.diagOk.getTop() + " okBottom=" + a.diagOk.getBottom());
    // Full width, his ask taken from the other app: edge to edge, with no side margin at all.
    org.junit.Assert.assertTrue("the panel starts at the left edge: " + a.diagBox.getLeft(), a.diagBox.getLeft() <= 1);
    org.junit.Assert.assertTrue("and reaches the right edge: " + a.diagBox.getRight(), a.diagBox.getRight() >= w - 1);
    // Centred on the screen, both axes: his photo had it in the upper right with its right edge on the screen edge,
    // which is what a centred child does when the container it is centred in is wider than the picture.
    int cx = (a.diagBox.getLeft() + a.diagBox.getRight()) / 2;
    org.junit.Assert.assertTrue("centred horizontally: box centre " + cx + " of " + w, Math.abs(cx - w / 2) <= 2);
    org.junit.Assert.assertTrue("the panel starts below the top bar", a.diagBox.getTop() >= a.top.getHeight());
    org.junit.Assert.assertTrue("and ends above the bottom bar", a.diagBox.getBottom() <= h - a.bottom.getHeight());
    // OK is a child of the root now, placed from the panel's rect, so "inside the box" is no longer a child test.
    // What has to be true is that it sits below the panel's top edge and its whole height is on the screen.
    org.junit.Assert.assertTrue("the button sits inside the panel's column", a.diagOk.getTop() >= a.diagBox.getTop());
    org.junit.Assert.assertTrue("and the button is on the screen", a.diagOk.getBottom() <= h);
    Bitmap img = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    img.eraseColor(0xFF141414);
    frame.draw(new Canvas(img));
    File f = new File(out);
    FileOutputStream o = new FileOutputStream(f);
    img.compress(Bitmap.CompressFormat.PNG, 100, o);
    o.close();
    System.out.println("RENDER -> " + f + " " + f.length() + " bytes");
  }

  @Test @Config(sdk = 29, qualifiers = "w640dp-h360dp-xxhdpi") public void atHisScreen() throws Exception {
    render(1920, 1080, "/downloads/render-diag-his.png");
  }

  /** A container wider than the screen is what his photo showed: the panel must still be centred on the screen. */
  @Test @Config(sdk = 29, qualifiers = "w640dp-h360dp-xxhdpi") public void aContainerWiderThanTheScreen() throws Exception {
    Item it = new Item();
    it.id = "1"; it.name = "Test channel"; it.kind = "live"; it.acct = ""; it.url = "http://example.invalid/live.ts"; it.cat = "Test";
    java.util.List<Item> one = new java.util.ArrayList<>(); one.add(it);
    PlayerActivity.items = one; PlayerActivity.start = 0;
    PlayerActivity a = Robolectric.buildActivity(PlayerActivity.class).setup().get();
    a.buildDiagPanel();
    a.toggleDiagPanel();
    a.stopDiagSampler();   // the render draws the fixture body, not a live sample
    View frame = (View) a.diagBox.getParent();
    frame.measure(View.MeasureSpec.makeMeasureSpec(1920 + 300, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, 1920 + 300, 1080);
    a.layoutPanel();
    // Setting the params is not a layout: the container has to lay out again before the box has a position.
    frame.measure(View.MeasureSpec.makeMeasureSpec(1920 + 300, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
    frame.layout(0, 0, 1920 + 300, 1080);
    int cx = (a.diagBox.getLeft() + a.diagBox.getRight()) / 2;
    System.out.println("WIDE root=" + frame.getWidth() + " box=" + a.diagBox.getLeft() + ".." + a.diagBox.getRight() + " centre=" + cx);
    org.junit.Assert.assertTrue("centred on the screen, not on the wider container: centre " + cx + " of 1920",
        Math.abs(cx - 1920 / 2) <= 3);
  }

  @Test @Config(sdk = 29, qualifiers = "w1280dp-h720dp-mdpi") public void onASmallerScreen() throws Exception {
    render(1280, 720, "/downloads/render-diag-small.png");
  }
}
