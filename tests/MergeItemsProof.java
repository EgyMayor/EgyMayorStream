// The merge rule from Api.mergeItems, copied mechanically, run over the cases a refresh produces: a stream list that
// comes back with the same entries in a different order, with new ones, with removed ones and with duplicates.
import java.util.*;

public class MergeItemsProof {
  static int fails = 0;
  static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) fails++; }

  static class Item { String id, kind; Item(String k, String i) { kind = k; id = i; } public String toString() { return kind + id; } }

  static List<Item> mergeItems(List<Item> old, List<Item> fresh) {
    LinkedHashMap<String, Item> by = new LinkedHashMap<>();
    for (Item i : fresh) { String k = i.kind + "|" + i.id; if (!by.containsKey(k)) by.put(k, i); }
    List<Item> out = new ArrayList<>(by.size());
    HashSet<String> used = new HashSet<>();
    if (old != null) for (Item o : old) { String k = o.kind + "|" + o.id; if (by.containsKey(k) && used.add(k)) out.add(by.get(k)); }
    for (Map.Entry<String, Item> e : by.entrySet()) if (used.add(e.getKey())) out.add(e.getValue());
    return out;
  }
  static String s(List<Item> l) { StringBuilder b = new StringBuilder(); for (Item i : l) { if (b.length() > 0) b.append(","); b.append(i); } return b.toString(); }
  static List<Item> l(String... ids) { List<Item> r = new ArrayList<>(); for (String x : ids) r.add(new Item(x.substring(0, 1), x.substring(1))); return r; }

  public static void main(String[] a) {
    // the everyday case: the server sends the same channels in another order plus one new one
    check("keeps the old order, appends the new", s(mergeItems(l("v1","v2","v3"), l("v3","v1","v2","v9"))).equals("v1,v2,v3,v9"));
    // a removed entry is gone, not carried over
    check("removed entry dropped", s(mergeItems(l("v1","v2","v3"), l("v1","v3"))).equals("v1,v3"));
    // no previous list: the server's own order, untouched
    check("first import keeps server order", s(mergeItems(null, l("v7","v3","v5"))).equals("v7,v3,v5"));
    // a server that lists the same id twice must not double it on screen
    check("duplicate in the reply collapses", s(mergeItems(l("v1"), l("v1","v1","v2","v2"))).equals("v1,v2"));
    // an old list that already held a duplicate must not keep it
    check("duplicate in the old list collapses", s(mergeItems(l("v1","v1","v2"), l("v2","v1"))).equals("v1,v2"));
    // every entry new: nothing is lost
    check("all new: the old one is gone, both new ones stay", s(mergeItems(l("v1"), l("v8","v9"))).equals("v8,v9"));
    // a reply that lost everything would leave the old list intact only through the caller's guard; the merge itself
    // returns what came back, and the caller keeps the old list when the reply is empty
    check("empty reply merges to empty", mergeItems(l("v1","v2"), new ArrayList<Item>()).isEmpty());
    // kinds are part of the identity: a movie and a live channel may share an id
    check("kind is part of the key", s(mergeItems(l("v5"), l("m5"))).equals("m5"));
    System.out.println(fails == 0 ? "ALL PASS" : (fails + " FAILED"));
    if (fails != 0) System.exit(1);
  }
}
