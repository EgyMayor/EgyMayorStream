package com.egymayor.tv;

import android.content.Context;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// The play/pause mark belongs in the middle of the PICTURE. It used to be centred on the screen and then pushed up by
// half the note's line plus a gap, so it read high on a full-screen stream and would have been wrong on any stream whose
// picture does not fill the screen. These hold it to the rectangle the video actually occupies.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class PlayMarkTest {
  static final class Fixed extends View {
    final int w, h;
    Fixed(Context c, int w, int h) { super(c); this.w = w; this.h = h; }
    @Override protected void onMeasure(int ws, int hs) { setMeasuredDimension(w, h); }
  }

  // The note and the mark, laid out together, the way the player builds them.
  static void withNote(AspectFrame f, Context c, Fixed mark, Fixed note, int gap) {
    if (mark.getParent() == null) f.addView(mark);
    f.setAnchor(mark);
    if (note.getParent() == null) f.addView(note);
    f.setNote(note, gap);
    f.measure(View.MeasureSpec.makeMeasureSpec(f.getMeasuredWidth(), View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(f.getMeasuredHeight(), View.MeasureSpec.EXACTLY));
    f.layout(0, 0, f.getMeasuredWidth(), f.getMeasuredHeight());
  }

  static void apart(Fixed mark, Fixed note, int picLeft, int picWidth) {
    boolean overlap = note.getLeft() < mark.getRight() && mark.getLeft() < note.getRight()
        && note.getTop() < mark.getBottom() && mark.getTop() < note.getBottom();
    System.out.println("PLAYMARK mark=" + mark.getLeft() + "," + mark.getTop() + " " + mark.getWidth() + "x" + mark.getHeight()
        + " note=" + note.getLeft() + "," + note.getTop() + " " + note.getWidth() + "x" + note.getHeight() + " overlap=" + overlap);
    org.junit.Assert.assertFalse("the note and the mark must not intersect", overlap);
    org.junit.Assert.assertTrue("the note is above the mark", note.getBottom() <= mark.getTop());
    org.junit.Assert.assertEquals("and centred on the picture with it", picLeft + picWidth / 2, note.getLeft() + note.getWidth() / 2, 1);
  }

  static AspectFrame frame(Context c, int screenW, int screenH, int mode, int vw, int vh) {
    AspectFrame f = new AspectFrame(c);
    f.addView(new Fixed(c, 0, 0));            // the surface, child 0: the holder sizes it, so its own size does not matter
    f.set(mode, vw, vh);
    f.measure(View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.EXACTLY));
    f.layout(0, 0, screenW, screenH);
    return f;
  }

  // A 16:9 stream on a 16:9 screen: the picture fills it, so the mark is at the centre of both.
  @Test public void aFullScreenStreamPutsTheMarkInTheMiddle() {
    Context c = RuntimeEnvironment.getApplication();
    AspectFrame f = frame(c, 960, 540, 0, 1920, 1080);
    Fixed mark = new Fixed(c, 84, 84);
    f.addView(mark);
    f.setAnchor(mark);
    f.measure(View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY));
    f.layout(0, 0, 960, 540);
    org.junit.Assert.assertEquals("centred across", 480, mark.getLeft() + mark.getWidth() / 2, 1);
    org.junit.Assert.assertEquals("and down", 270, mark.getTop() + mark.getHeight() / 2, 1);
    Fixed note = new Fixed(c, 300, 24);
    withNote(f, c, mark, note, 18);
    apart(mark, note, 0, 960);
  }

  // A 4:3 stream on a 16:9 screen: the picture is pillarboxed, and the mark follows the picture, not the screen.
  @Test public void aPillarboxedStreamTakesTheMarkWithIt() {
    Context c = RuntimeEnvironment.getApplication();
    AspectFrame f = frame(c, 960, 540, 0, 640, 480);
    Fixed mark = new Fixed(c, 84, 84);
    f.addView(mark);
    f.setAnchor(mark);
    f.measure(View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY));
    f.layout(0, 0, 960, 540);
    int picLeft = 120, picWidth = 720;    // 480 * 960/640 = 720 wide, bars of 120 either side
    org.junit.Assert.assertEquals("the picture is pillarboxed", picLeft, f.getChildAt(0).getLeft());
    org.junit.Assert.assertEquals("the mark is in the middle of the picture", picLeft + picWidth / 2, mark.getLeft() + mark.getWidth() / 2, 1);
    org.junit.Assert.assertEquals("and in the middle of its height", 270, mark.getTop() + mark.getHeight() / 2, 1);
    Fixed note = new Fixed(c, 300, 24);
    withNote(f, c, mark, note, 18);
    apart(mark, note, picLeft, picWidth);
  }

  // A letterboxed stream on a 4:3 screen: the mark follows the picture down.
  @Test public void aLetterboxedStreamTakesTheMarkWithIt() {
    Context c = RuntimeEnvironment.getApplication();
    AspectFrame f = frame(c, 960, 720, 0, 1920, 1080);
    Fixed mark = new Fixed(c, 84, 84);
    f.addView(mark);
    f.setAnchor(mark);
    f.measure(View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
    f.layout(0, 0, 960, 720);
    int picTop = 90, picHeight = 540;
    org.junit.Assert.assertEquals("the picture is letterboxed", picTop, f.getChildAt(0).getTop());
    org.junit.Assert.assertEquals("the mark is in the middle of the picture", picTop + picHeight / 2, mark.getTop() + mark.getHeight() / 2, 1);
    Fixed note = new Fixed(c, 300, 24);
    withNote(f, c, mark, note, 18);
    apart(mark, note, 0, 960);
  }
}
