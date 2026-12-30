package com.egymayor.tv;
import android.content.Context;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.util.ArrayList;
import java.util.List;

// The wrong-row half of the release: after a rebuild that shifts the rows, the mark must be on the same ITEM, not on the
// same index. This is what a favourite removed from a filtered list does, and it is why the mark landed on the row that
// used to be selected.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HighlightTest {
  static final int W = 1280, H = 720;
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
    // list mode on every section, so the test drives the ListView that lv() returns
    for (String k : MainActivity.VIEW_KEYS) Store.sp(ctx).edit().putBoolean(k, false).commit();
    return Robolectric.buildActivity(MainActivity.class).setup().get();
  }
  static Item movie(String id, String name) {
    Item it = new Item(); it.acct = "a1"; it.kind = "movie"; it.id = id; it.name = name; it.cat = "Drama";
    it.url = "http://h.example/" + id + ".mp4";
    return it;
  }
  static void publish(MainActivity m, List<Item> rows) {
    int[] idx = new int[rows.size()];
    for (int i = 0; i < idx.length; i++) idx[i] = i;
    m.setShown(rows, idx);
    m.listAdapter.replace(rows);
  }
  static void settle(MainActivity m) {
    View v = m.getWindow().getDecorView();
    v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, W, H);
  }

  // The identity half: after a rebuild that shifts the rows, the item is found by what it is, so the mark can be put
  // back on it. The scroll half of that restore (setSelectionFromTop with the row's own offset) is proved in
  // ScrollKeepTest; the activity's own list cannot be given a selection in this harness, which has no real catalogue.
  @Test public void afterAFilteredRebuildTheItemIsFoundByWhatItIs() {
    MainActivity m = open();
    List<Item> rows = new ArrayList<>();
    for (int i = 0; i < 6; i++) rows.add(movie("m" + i, "Film " + i));
    publish(m, rows);
    String key = Store.key(rows.get(4));
    System.out.println("HIGHLIGHT selected before=" + key + " at row 4");
    org.junit.Assert.assertEquals("the item is at row 4", 4, m.indexOfKey(key));
    // two rows disappear above it, exactly as a filtered list loses them
    List<Item> keep = new ArrayList<>(rows.subList(2, 6));
    publish(m, keep);
    System.out.println("HIGHLIGHT after rebuild the same item is at row " + m.indexOfKey(key));
    org.junit.Assert.assertEquals("the same item is now at row 2, and it is the one found", 2, m.indexOfKey(key));
    org.junit.Assert.assertEquals("an item that is gone is not found", -1, m.indexOfKey(Store.key(rows.get(0))));
  }
}
