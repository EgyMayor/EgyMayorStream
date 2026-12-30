package com.egymayor.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The performance changes must not change an answer. The name search now reads the packed bytes instead of folding a
 * String per row, and the name sort now compares folded keys instead of re-folding on every comparison. Both are
 * checked here against the plain way of doing the same thing: a packed row is searched exactly as its own String
 * would be, and a sort comes out in the order the collator gives, equal names included.
 */
public class PerfEquivalenceTest {
  private static final String[] NAMES = {
    "BBC One HD", "mbc 2", "قناة العربية", "ART Aflam", "beIN SPORTS 1", "Één", "Sky News", "CNN",
    "rotana cinema", "MBC 2", "Mbc 2", "beIN SPORTS 1", "Dubai TV", "الجزيرة", "Zee Aflam", "a", ""
  };
  private static final String[] QUERIES = {
    "bbc", "one", "hd", "mbc", "قناة", "bein", "sports 1", "één", "tv", "a", "1", "zzz", "art", "ONE HD", "  "
  };

  private static Item row(int i, String name) {
    Item it = new Item();
    it.id = String.valueOf(i + 1); it.name = name; it.cat = "cat"; it.kind = "live"; it.acct = "acct";
    it.url = "http://host/live/" + (i + 1) + ".ts"; it.ext = "ts";
    return it;
  }

  private static PackedCatalogue packed(String[] names) {
    PackedCatalogue p = new PackedCatalogue("acct", "live");
    for (int i = 0; i < names.length; i++) p.add(row(i, names[i]));
    p.seal();
    return p;
  }

  private static String nameOf(List<Item> src, int at) {
    return src instanceof CatalogueRows ? ((CatalogueRows) src).name(at) : src.get(at).name;
  }

  @Test public void theSearchOnThePackedNameGivesTheSameAnswerAsTheString() {
    PackedCatalogue p = packed(NAMES);
    for (int at = 0; at < NAMES.length; at++) {
      String name = p.name(at);
      assertEquals("row " + at + " reads back", NAMES[at], name);
      for (String q : QUERIES) {
        boolean expected = name.toLowerCase(Locale.ROOT).contains(q);
        assertEquals("row " + at + " (" + name + ") for '" + q + "'", expected, p.nameContainsFolded(at, q));
      }
    }
  }

  @Test public void theSortOnFoldedKeysGivesTheSameOrderAsTheCollator() {
    Collator col = Collator.getInstance();
    for (int mode : new int[]{1, 2}) {
      List<Item> plain = new ArrayList<>();
      for (int i = 0; i < NAMES.length; i++) plain.add(row(i, NAMES[i]));
      PackedCatalogue pack = packed(NAMES);
      for (List<Item> src : Arrays.<List<Item>>asList(plain, pack)) {
        int n = src.size();
        int[] index = new int[n];
        for (int i = 0; i < n; i++) index[i] = i;
        assertTrue(MainActivity.sortLarge(src, index, n, mode, () -> true));
        final List<Item> source = src;
        final int m = mode;
        List<Integer> want = new ArrayList<>();
        for (int i = 0; i < n; i++) want.add(i);
        want.sort((a, b) -> {
          int c = m == 2 ? col.compare(nameOf(source, b), nameOf(source, a))
                         : col.compare(nameOf(source, a), nameOf(source, b));
          return c != 0 ? c : Integer.compare(a, b);
        });
        for (int k = 0; k < n; k++) {
          assertEquals("mode " + mode + " position " + k, want.get(k).intValue(), index[k]);
        }
      }
    }
  }

  @Test public void theNumberedSortsStillPutTheNumbersInOrder() {
    List<Item> src = new ArrayList<>();
    String[] ids = {"10", "9", "100", "9", "2"};
    for (int i = 0; i < ids.length; i++) {
      Item it = row(i, "n" + i);
      it.id = ids[i];
      src.add(it);
    }
    int n = src.size();
    for (int mode : new int[]{3, 4}) {
      int[] index = new int[n];
      for (int i = 0; i < n; i++) index[i] = i;
      assertTrue(MainActivity.sortLarge(src, index, n, mode, () -> true));
      for (int k = 1; k < n; k++) {
        long prev = PackedCatalogue.numericId(src.get(index[k - 1]).id);
        long here = PackedCatalogue.numericId(src.get(index[k]).id);
        assertTrue("mode " + mode + " keeps its direction at " + k,
            mode == 3 ? prev <= here : prev >= here);
      }
    }
  }
}
