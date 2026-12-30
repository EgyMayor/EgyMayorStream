package com.egymayor.tv;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.util.Collections;

// A row that is bound again must show the state as it is now. The row cache keeps what cannot change while a snapshot
// is live; these four cases are the ones that can, each driven through the real entry point and read back off the very
// same recycled view: watch progress, a favourite toggle, a text-size change, an account change.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RowCacheTest {
  static MainActivity open() {
    Context ctx = RuntimeEnvironment.getApplication();
    Store.init(ctx);
    Store.sp(ctx).edit().clear().commit();
    Servers.autoRefresh = false;
    Servers.list.clear(); Servers.results.clear();
    Account a = new Account();
    a.id = "a1"; a.name = "Home"; a.mode = "xtream"; a.server = "http://example.invalid:8080"; a.user = "u"; a.pass = "p";
    Store.addAccount(ctx, a);
    Store.setActive(ctx, "a1");
    return Robolectric.buildActivity(MainActivity.class).setup().get();
  }
  static Item movie(String acct, String id, String name) {
    Item it = new Item();
    it.acct = acct; it.kind = "movie"; it.id = id; it.name = name; it.cat = "Drama";
    it.url = "http://h.example/" + id + ".mp4";
    return it;
  }
  static LinearLayout col(View row) { return (LinearLayout) ((LinearLayout) row).getChildAt(1); }
  static TextView title(View row) { return (TextView) col(row).getChildAt(0); }
  static TextView sub(View row) { return (TextView) col(row).getChildAt(1); }
  static ProgressBar bar(View row) { return (ProgressBar) col(row).getChildAt(2); }
  // publish the row the way the activity does, so the activity's own row list knows about it: the targeted
  // favourite rebind walks that list, and a row published only into the adapter is invisible to it.
  static void publish(MainActivity m, Item it) {
    java.util.List<Item> l = new java.util.ArrayList<>(); l.add(it);
    m.setShown(l, new int[]{0});
    m.listAdapter.replace(l);
  }
  static void idle() { org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle(); }

  @Test public void watchProgressShowsOnTheSameRow() {
    MainActivity m = open();
    m.selId = MainActivity.RES;                       // the continue section is where the line is drawn
    Item mv = movie("a1", "m1", "First Film");
    publish(m, mv);
    View row = m.listAdapter.getView(0, null, m.list);
    org.junit.Assert.assertEquals("nothing watched, no bar", View.GONE, bar(row).getVisibility());
    Store.setPos(m, Store.key(mv), 25000); Store.setDur(m, Store.key(mv), 100000);
    row = m.listAdapter.getView(0, row, m.list);      // the same recycled view, no republish in between
    org.junit.Assert.assertEquals("the bar appears on the rebind", View.VISIBLE, bar(row).getVisibility());
    org.junit.Assert.assertEquals("at the new position", 250, bar(row).getProgress());
    org.junit.Assert.assertTrue("and the line says so: " + sub(row).getText(),
        sub(row).getText().toString().contains("25% watched"));
    System.out.println("ROWCACHE progress -> " + sub(row).getText() + " bar=" + bar(row).getProgress());
  }

  @Test public void favouriteToggleShowsOnTheSameRow() {
    MainActivity m = open();
    Item mv = movie("a1", "m1", "First Film");
    publish(m, mv);
    View row = m.listAdapter.getView(0, null, m.list);
    org.junit.Assert.assertFalse("no mark yet", title(row).getText().toString().contains("\u2605"));
    Store.toggleFav(m, mv);
    // what applyFilterBody does when a catalogue is loaded: it rebuilds the favourite key set, then repaints only the
    // rows whose mark changed (syncFavMarks -> rebindFav), which is the path a toggle takes on his box
    m.favKeys.add(Store.key(mv));
    m.syncFavMarks(); idle();
    row = m.listAdapter.getView(0, row, m.list);
    org.junit.Assert.assertTrue("the mark is on the rebind: " + title(row).getText(),
        title(row).getText().toString().contains("\u2605"));
    System.out.println("ROWCACHE favourite -> " + title(row).getText());
  }

  @Test public void textSizeChangeLands() {
    MainActivity m = open();
    Store.sp(m).edit().putInt("cols" + m.tab, 2).commit();     // two columns: large cards, 16 sp rows
    Item mv = movie("a1", "m1", "First Film");
    publish(m, mv);
    View row = m.listAdapter.getView(0, null, m.list);
    float big = title(row).getTextSize();
    Store.sp(m).edit().putInt("cols" + m.tab, 6).commit();     // six columns: small cards, 14 sp rows
    row = m.listAdapter.getView(0, row, m.list);
    float small = title(row).getTextSize();
    System.out.println("ROWCACHE textsize big=" + big + " small=" + small);
    org.junit.Assert.assertTrue("the smaller size is applied on the rebind", small < big);
  }

  @Test public void accountChangeRebuildsRows() {
    MainActivity m = open();
    Item mv = movie("a1", "m1", "Zebra");
    publish(m, mv);
    View row = m.listAdapter.getView(0, null, m.list);
    org.junit.Assert.assertTrue(title(row).getText().toString().contains("Zebra"));
    Account b = new Account();
    b.id = "a2"; b.name = "Work"; b.mode = "xtream"; b.server = "http://other.invalid:8080"; b.user = "u2"; b.pass = "p";
    Store.addAccount(m, b);
    Store.setActive(m, "a2");
    Item mv2 = movie("a2", "m2", "Quartz");
    publish(m, mv2);
    row = m.listAdapter.getView(0, row, m.list);
    System.out.println("ROWCACHE account -> " + title(row).getText());
    org.junit.Assert.assertTrue("the other account's row is what the view shows now: " + title(row).getText(),
        title(row).getText().toString().contains("Quartz"));
  }
}
