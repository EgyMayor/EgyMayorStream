package com.egymayor.tv;
import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.util.ArrayList;
import java.util.List;

// The scroll half of the release, held to its own rule: selecting a row must not move the list, and when a row really
// has to come into view the list moves the least amount that does it. ListView.setSelection means "make this row the
// first on screen", which is what pulled the highlighted row to the top in all six lists.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xhdpi")
public class ScrollKeepTest {
  static final int W = 640, H = 360;
  static final class Harness extends Activity {
    ListView list;
    @Override protected void onCreate(android.os.Bundle b) {
      super.onCreate(b);
      FrameLayout root = new FrameLayout(this);
      list = new ListView(this);
      List<String> rows = new ArrayList<>();
      for (int i = 0; i < 40; i++) rows.add("row " + i);
      list.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, rows) {
        @Override public View getView(int p, View cv, ViewGroup par) {
          TextView t = (TextView) super.getView(p, cv, par);
          t.setTextSize(14);
          t.setHeight(U.dp(Harness.this, 40));
          return t;
        }
      });
      root.addView(list, new FrameLayout.LayoutParams(-1, -1));
      setContentView(root);
    }
  }
  static Harness open() {
    Harness h = Robolectric.buildActivity(Harness.class).setup().get();
    View v = h.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
    return h;
  }
  // Robolectric does not lay a ListView out on its own after a selection change: measure and lay the screen again, which
  // is what a real frame does before the next read of the visible range.
  static void settle(Harness h) {
    View v = h.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
  }
  static int first(ListView l) { return l.getFirstVisiblePosition(); }

  @Test public void selectingARowThatIsOnScreenDoesNotMoveTheList() {
    Harness h = open();
    ListView l = h.list;
    l.setSelectionFromTop(5, 0); settle(h);            // the list is scrolled to row 5, as after a scroll
    int before = first(l);
    int visible = l.getLastVisiblePosition();
    org.junit.Assert.assertTrue("a row well inside the window: last=" + visible, visible >= 7);
    U.keepSelected(l, 7); settle(h);                   // a row already on screen
    System.out.println("SCROLLKEEP on-screen first=" + before + " -> " + first(l) + " sel=" + l.getSelectedItemPosition());
    org.junit.Assert.assertEquals("the window does not move", before, first(l));
    org.junit.Assert.assertEquals("and the mark is on the row we asked for", 7, l.getSelectedItemPosition());
  }

  @Test public void selectingARowAboveTheWindowMovesTheLeastAmount() {
    Harness h = open();
    ListView l = h.list;
    l.setSelectionFromTop(20, 0); settle(h);
    org.junit.Assert.assertEquals(20, first(l));
    U.keepSelected(l, 3); settle(h);                   // above the window: it becomes the first row, nothing more
    System.out.println("SCROLLKEEP above first=" + first(l) + " sel=" + l.getSelectedItemPosition());
    org.junit.Assert.assertEquals("it lands at the top edge, not centred or lower", 3, first(l));
    org.junit.Assert.assertEquals(3, l.getSelectedItemPosition());
  }

  @Test public void selectingARowBelowTheWindowBringsItInWithContext() {
    Harness h = open();
    ListView l = h.list;
    l.setSelectionFromTop(0, 0); settle(h);
    int last = l.getLastVisiblePosition();
    int target = Math.min(39, last + 4);
    U.keepSelected(l, target); settle(h);
    System.out.println("SCROLLKEEP below target=" + target + " first=" + first(l) + " last=" + l.getLastVisiblePosition() + " sel=" + l.getSelectedItemPosition());
    org.junit.Assert.assertEquals("the mark is on the row", target, l.getSelectedItemPosition());
    org.junit.Assert.assertTrue("it is on screen", target >= first(l) && target <= l.getLastVisiblePosition());
    org.junit.Assert.assertTrue("and the list did not jump to put it at the top", first(l) > 0);
  }

  @Test public void aRowAlreadySelectedKeepsItsPlaceExactly() {
    Harness h = open();
    ListView l = h.list;
    l.setSelectionFromTop(9, 0); settle(h);
    U.keepSelected(l, 9); settle(h);
    int firstAfter = first(l);
    U.keepSelected(l, 9); settle(h);                   // asked again: still nothing moves
    System.out.println("SCROLLKEEP repeat first=" + firstAfter + " -> " + first(l));
    org.junit.Assert.assertEquals(9, firstAfter);
    org.junit.Assert.assertEquals("asking twice moves nothing", firstAfter, first(l));
    org.junit.Assert.assertEquals(9, l.getSelectedItemPosition());
  }
}
