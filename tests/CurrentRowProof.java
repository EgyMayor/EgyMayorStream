import java.util.*;

// Generated harness. syncCurrent, curPositions, bindRowAt, rebindReturned, posOfItem, posOfKey, syncFavMarks and
// rebindFav are copied mechanically out of MainActivity.java - not retyped - and run against stubs for the Android
// view layer, so the number of row rebinds can be counted exactly.
public class Proof2 {
  static class Item { String id="", acct="", kind="live", url="", name=""; Item(String i){id=i;} Item(String i,String k){id=i;kind=k;} public String toString(){return id;} }
  static class View { String tag; }
  static class Adapter { View getView(int pos, View child, AbsListView l) { getViews++; lastPos = pos; return child; } }
  static class AbsListView {
    int first = 0, count = 0;
    List<View> children = new ArrayList<>();
    Adapter adapter = new Adapter();
    int getFirstVisiblePosition() { return first; }
    int getChildCount() { return count; }
    View getChildAt(int i) { return i >= 0 && i < count ? children.get(i) : null; }
    Adapter getAdapter() { return adapter; }
  }
  static class HistLogic { static String baseKey(String acct, String kind, String url, String id) {
    return acct + "_" + kind + "_" + (url.length() > 0 ? Integer.toHexString(url.hashCode()) : id); } }
  static class Store { static String baseKey(Item it) { return HistLogic.baseKey(it.acct, it.kind, it.url, it.id); }
                       static String key(Item it) { return baseKey(it); } }
  static class PlayerActivity { static Item lastPlayed = null; }
  static int getViews = 0, lastPos = -1, buildCount = 0, notifyCount = 0;

  String curKey = null;
  List<Item> shown = new ArrayList<>();
  AbsListView list = new AbsListView();
  AbsListView lv() { return list; }
  Map<Item, Object> rowText = new HashMap<>();
  final List<Item> textDropped = new ArrayList<>();
  boolean textDroppedAll;
  final Set<String> favKeys = new HashSet<>();
  final Set<String> favKeysShown = new HashSet<>();
  Item seriesOf(Item it) { return it; }
  // the two calls none of this may make
  void buildCatalogue(Set<String> hid, List<Item> res, List<Item> lh, List<Item> fav) { buildCount++; }
  void notifyItemsChanged() { notifyCount++; }

  // ---- copied from MainActivity.java ----
  void syncCurrent(Item cur) {
    String now = cur == null ? null : Store.baseKey(cur);
    if (now == null ? curKey == null : now.equals(curKey)) return;
    String old = curKey;
    curKey = now;
    for (int p : curPositions(old, now, shown)) bindRowAt(p);
  }
  int[] curPositions(String oldKey, String newKey, List<Item> rows) {
    if (oldKey == null && newKey == null) return new int[0];
    int a = -1, b = -1;
    for (int i = 0; i < rows.size(); i++) {
      String k = Store.baseKey(rows.get(i));
      if (a < 0 && oldKey != null && k.equals(oldKey)) a = i;
      if (b < 0 && newKey != null && k.equals(newKey)) b = i;
      if ((oldKey == null || a >= 0) && (newKey == null || b >= 0)) break;
    }
    if (a < 0) return b < 0 ? new int[0] : new int[]{b};
    if (b < 0) return new int[]{a};
    return a == b ? new int[]{a} : new int[]{a, b};
  }
  void bindRowAt(int pos) {
    AbsListView l = lv();
    if (l == null || pos < 0) return;
    int i = pos - l.getFirstVisiblePosition();
    if (i < 0 || i >= l.getChildCount()) return;
    View child = l.getChildAt(i);
    if (child == null || l.getAdapter() == null) return;
    try { l.getAdapter().getView(pos, child, l); } catch (Throwable t) { }
  }
  void rebindReturned() {
    Item played = PlayerActivity.lastPlayed;
    PlayerActivity.lastPlayed = null;
    if (played != null) bindRowAt(posOfKey(Store.baseKey(played), shown));   // the progress bar of what he watched
    if (textDroppedAll) {
      AbsListView l = lv();
      if (l != null) for (int i = 0; i < l.getChildCount(); i++) bindRowAt(l.getFirstVisiblePosition() + i);
    } else for (Item it : textDropped) bindRowAt(posOfItem(it, shown));
    textDropped.clear(); textDroppedAll = false;
  }
  int posOfItem(Item it, List<Item> rows) {
    for (int i = 0; i < rows.size(); i++) if (rows.get(i) == it) return i;
    return -1;
  }
  int posOfKey(String k, List<Item> rows) {
    if (k == null) return -1;
    for (int i = 0; i < rows.size(); i++) if (k.equals(Store.baseKey(rows.get(i)))) return i;
    return -1;
  }
  void syncFavMarks() {
    if (favKeysShown.equals(favKeys)) return;
    for (String k : favKeys) if (!favKeysShown.contains(k)) rebindFav(k);
    for (String k : favKeysShown) if (!favKeys.contains(k)) rebindFav(k);
    favKeysShown.clear(); favKeysShown.addAll(favKeys);
  }
  void rebindFav(String key) {
    for (int i = 0; i < shown.size(); i++) {
      Item it = shown.get(i);
      Item f = it.kind.equals("ep") ? seriesOf(it) : it;
      if (f != null && key.equals(Store.key(f))) { rowText.remove(it); bindRowAt(i); return; }
    }
  }
  // ---- end copy ----

  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

  public static void main(String[] a) {
    Proof2 p = new Proof2();
    for (int i = 1; i <= 5; i++) p.shown.add(new Item("c" + i));
    p.list.first = 0; p.list.count = 5;
    for (int i = 0; i < 5; i++) p.list.children.add(new View());
    for (int i = 0; i < 5; i++) p.rowText.put(p.shown.get(i), new Object());

    // a channel starts playing in the corner: one row gains the mark
    getViews = 0; p.syncCurrent(p.shown.get(2));
    check("first channel: exactly one row rebound", getViews == 1);
    check("first channel: the right row", lastPos == 2);
    check("first channel: no buildCatalogue", buildCount == 0);
    check("first channel: no adapter replace", notifyCount == 0);

    getViews = 0; p.syncCurrent(p.shown.get(2));
    check("same channel: no row rebound", getViews == 0);

    // he zaps to the next channel: exactly two rows
    getViews = 0; p.syncCurrent(p.shown.get(3));
    check("channel change: exactly two rows rebound", getViews == 2);
    check("channel change: no buildCatalogue", buildCount == 0);
    check("channel change: no adapter replace", notifyCount == 0);

    getViews = 0; p.syncCurrent(null);
    check("preview closed: one row rebound", getViews == 1);
    check("preview closed: curKey cleared", p.curKey == null);

    getViews = 0; p.syncCurrent(new Item("zzz"));
    check("channel outside the list: no row rebound", getViews == 0);

    p.curKey = null; p.list.first = 2; p.list.count = 2; getViews = 0;
    p.syncCurrent(p.shown.get(0));
    check("off-screen row: no rebind", getViews == 0);

    // a favourite toggled: exactly one row, no rebuild
    p.list.first = 0; p.list.count = 5;
    p.favKeysShown.addAll(p.favKeys);
    p.favKeys.add(Store.key(p.shown.get(1)));
    getViews = 0; p.syncFavMarks();
    check("favourite added: exactly one row rebound", getViews == 1);
    check("favourite added: the right row", lastPos == 1);
    check("favourite added: no buildCatalogue", buildCount == 0);
    check("favourite added: no adapter replace", notifyCount == 0);
    check("favourite added: its cached row text was dropped", !p.rowText.containsKey(p.shown.get(1)));

    getViews = 0; p.syncFavMarks();
    check("no favourite change: no row rebound", getViews == 0);

    p.favKeys.remove(Store.key(p.shown.get(1)));
    getViews = 0; p.syncFavMarks();
    check("favourite removed: exactly one row rebound", getViews == 1);

    // a return from the player: the row of the item he watched is rebound for its progress bar
    PlayerActivity.lastPlayed = p.shown.get(4);
    getViews = 0; p.rebindReturned();
    check("return: the watched row rebound once", getViews == 1);
    check("return: the right row", lastPos == 4);
    check("return: lastPlayed consumed", PlayerActivity.lastPlayed == null);
    check("return: no buildCatalogue", buildCount == 0);
    check("return: no adapter replace", notifyCount == 0);

    // and the rows whose text was dropped on the way in
    p.rowText.remove(p.shown.get(0)); p.textDropped.add(p.shown.get(0));
    getViews = 0; p.rebindReturned();
    check("dropped row rebound on return", getViews == 1 && lastPos == 0);

    System.out.println(fails == 0 ? "ALL PASSED" : (fails + " FAILED"));
  }
}
