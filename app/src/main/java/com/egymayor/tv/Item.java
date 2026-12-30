package com.egymayor.tv;
class Item implements Cloneable {
  Item copy() { try { return (Item)super.clone(); } catch(CloneNotSupportedException impossible) { throw new AssertionError(impossible); } }
  String id = "", name = "", cat = "", ext = "", url = "", kind = "", acct = "", sid = "", sname = "", img = ""; int sn, en; String lc;
  boolean continueNext;
  // The stream's own height when the panel states it, 0 when it does not. It is what sizes the live cushion before the
  // first frame exists: the decoder's height arrives after the picture, too late to gate the picture with it.
  int h;
  long when;   // live history: when the channel was watched (ms), 0 otherwise
  String lc() { if (lc == null) lc = toString().toLowerCase(); return lc; }
  // A server often sends the clean title and, as the episode title, the same title written as a file name
  // ("Agent Kim Reactivated" and "Agent.Kim.Reactivated.S01E08"). The raw one is dropped when it says nothing the
  // clean title does not; both stay when they genuinely differ, and the raw name is shown when there is no clean one.
  public String toString() {
    if (sname.length() == 0) return name;
    int sp = name.indexOf("  ");                       // the episode line is "S1 E8  <title>"
    String head = sp > 0 ? name.substring(0, sp) : "";
    String tail = sp > 0 ? name.substring(sp + 2) : name;
    if (tail.length() > 0) {
      boolean same = U.sameTitle(sname, tail)
          || U.sameTitle(sname + "S" + sn + "E" + en, tail)
          || U.sameTitle(sname + " " + head, tail);
      if (same) return head.length() > 0 ? sname + " - " + head : sname;
    }
    return sname + " - " + name;
  }
}
class Cat {
  String id, name; int count;
  // all-accounts view only: the account name the row shows after the count, and the account id it belongs to
  String tag = "", acct = "";
  Cat(String i, String n) { id = i; name = n; }
  public String toString() { return count<0?name:name + " (" + count + ")"; }
}
class Data { java.util.List<Cat> cats = new java.util.ArrayList<>(); java.util.List<Item> items = new java.util.ArrayList<>(); }
class Account {
  String id = "", name = "", mode = "xtream", server = "", user = "", pass = "", m3u = "";
  // The address he pinned for this account, empty for Automatic: the quickest address that answered for its server.
  String pin = "";
  // The server group this account belongs to, which is its identity: the same group can carry several accounts, and a
  // second one on the same server is shown as "U2" while still belonging to "U". Empty on an account that has never
  // been renamed, and then the name is the group, exactly as before.
  String group = "";
}
