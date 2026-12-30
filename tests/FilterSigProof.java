import java.util.*;

// Generated harness. catalogueSig, setSpecialCounts, specialKeys and the decision block below are copied
// mechanically out of MainActivity.java - not retyped - and run against stubs for the Android pieces.
public class Proof {
  static final String RES = "\u0001resume", FAV = "\u0001fav", LREC = "\u0001lrec";
  static class Item { String id="", acct="", kind="live", name="", cat=""; Item(String i){id=i;} public String toString(){return id;} }
  static class Cat { String id; String name; int count; Cat(String i, String n){id=i;name=n;} }
  static class Account { String id; }
  static class Store { static String key(Item it){ return it.acct + "|" + it.kind + "|" + it.id; } }
  static class Rows { static Cat at(List<Cat> c, int i){ return i >= 0 && i < c.size() ? c.get(i) : null; } }
  static class Diag { static void begin(String k){ } static void end(String k, String v){ } }
  static class Ed { String t = ""; public String toString(){ return t; } }
  static class EditText { Ed e = new Ed(); Ed getText(){ return e; } }

  int tab = 0;
  long tabSeq = 1;
  List<Cat> cats = new ArrayList<>();
  int catSel = 0;
  String selId = null, catSig = "", selSig = "";
  EditText search = new EditText();
  List<Account> acctsNow = new ArrayList<>();
  List<Item> res = new ArrayList<>(), lh = new ArrayList<>(), fav = new ArrayList<>();
  Set<String> hid = new HashSet<>();
  int buildCount = 0, suffixCount = 0, catViewCount = 0;
  boolean reachedRows = false;

  void buildCatalogue(Set<String> hid, List<Item> res, List<Item> lh, List<Item> fav) {
    buildCount++;
    cats.clear();
    if (tab == 0) { Cat lc = new Cat(LREC, "Recently watched"); lc.count = lh.size(); cats.add(lc); }
    Cat fc = new Cat(FAV, "Favorites"); fc.count = fav.size(); cats.add(fc);
    Cat all = new Cat("", "All"); all.count = 3; cats.add(all);
    cats.add(new Cat("cat1", "News"));
  }
  void updateSuffix() { suffixCount++; }
  void refreshCatView() { catViewCount++; }

  // ---- copied from MainActivity.java ----
  String catalogueSig(int acctCount, Set<String> hid) {
    StringBuilder b = new StringBuilder(96);
    b.append(tab).append('|').append(tabSeq).append('|').append(acctCount);
    b.append("|H").append(hid.size()); for (String x : hid) b.append(x).append('\u0001');
    return b.toString();
  }
  void setSpecialCounts(List<Item> res, List<Item> lh, List<Item> fav) {
    for (Cat c : cats) {
      if (FAV.equals(c.id)) c.count = fav.size();
      else if (RES.equals(c.id)) c.count = res.size();
      else if (LREC.equals(c.id)) c.count = lh.size();
    }
  }
  String specialKeys(String selId, List<Item> res, List<Item> lh, List<Item> fav) {
    List<Item> src = RES.equals(selId) ? res : LREC.equals(selId) ? lh : FAV.equals(selId) ? fav : null;
    if (src == null) return "";
    StringBuilder b = new StringBuilder(64);
    for (Item it : src) b.append(Store.key(it)).append('\u0001');
    return b.toString();
  }
  void filterPass() {
    String sig = catalogueSig(acctsNow.size(), hid);
    boolean built = false;
    if (cats.isEmpty() || !sig.equals(catSig)) { buildCatalogue(hid, res, lh, fav); catSig = sig; built = true; }
    else setSpecialCounts(res, lh, fav);   // history or favourites moved: counts only, no rebuild, no row work
    // selection defaults and the category column are cheap, so they stay in step on every call
    if (selId == null) selId = (tab != 0 && !res.isEmpty()) ? RES : "";
    catSel = 0;
    for (int i = 0; i < cats.size(); i++) if (cats.get(i).id.equals(selId)) catSel = i;
    Cat selected = Rows.at(cats, catSel);
    if (selected == null) return;
    if (!selected.id.equals(selId)) selId = selected.id;
    refreshCatView();
    String q = search.getText().toString().trim().toLowerCase();
    String ssig = sig + "|" + selId + "|" + q + "|" + specialKeys(selId, res, lh, fav);
    if (ssig.equals(selSig)) { updateSuffix(); Diag.end("filter", "rows unchanged built=" + built); return; }   // nothing that shapes the rows changed: keep the rows as they are
    selSig = ssig;
    reachedRows = true;
  }
  // ---- end copy ----

  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

  public static void main(String[] a) {
    Proof p = new Proof();
    p.acctsNow.add(new Account());
    Item h1 = new Item("h1"); p.lh.add(h1);
    Item c1 = new Item("c1"); c1.cat = "cat1";

    // first pass: nothing built yet
    p.filterPass();
    check("first pass builds the catalogue", p.buildCount == 1);
    check("first pass reaches the rows", p.reachedRows);
    check("selection defaulted to All", "".equals(p.selId));

    // a return from the player: history gained one entry, same catalogue, ordinary category on screen
    p.lh.add(new Item("h2"));
    p.reachedRows = false; int before = p.buildCount; int rows = 0;
    p.filterPass();
    check("history change: no buildCatalogue", p.buildCount == before);
    check("history change: rows branch not reached, so no rowText clear and no adapter replace", !p.reachedRows);

    // and again with a favourite added while he is on an ordinary category
    p.fav.add(new Item("f1"));
    p.reachedRows = false; before = p.buildCount;
    p.filterPass();
    check("favourite change on an ordinary category: no buildCatalogue", p.buildCount == before);
    check("favourite change on an ordinary category: rows branch not reached", !p.reachedRows);

    // the built-in Favorites row must still refresh when favourites move
    p.selId = FAV; p.selSig = "";
    p.reachedRows = false;
    p.filterPass();
    check("Favorites row: rows branch reached after a favourite change", p.reachedRows);

    // and must not refresh again when nothing moved
    p.reachedRows = false;
    p.filterPass();
    check("Favorites row: rows branch not reached when nothing moved", !p.reachedRows);

    // the counts on the built-in rows follow history without a rebuild
    int favCount = -1, lrecCount = -1;
    for (Cat c : p.cats) { if (FAV.equals(c.id)) favCount = c.count; if (LREC.equals(c.id)) lrecCount = c.count; }
    check("Favorites count follows the favourite list", favCount == 1);
    check("Recently watched count follows history", lrecCount == 2);

    // an ordinary category has no special keys, so its row signature cannot move with history
    check("ordinary category has empty special keys", p.specialKeys("cat1", p.res, p.lh, p.fav).isEmpty());
    check("All has empty special keys", p.specialKeys("", p.res, p.lh, p.fav).isEmpty());
    check("Favorites has non-empty special keys", !p.specialKeys(FAV, p.res, p.lh, p.fav).isEmpty());

    System.out.println(fails == 0 ? "ALL PASSED" : (fails + " FAILED"));
  }
}
