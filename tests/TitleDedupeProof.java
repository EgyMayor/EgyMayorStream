// Generated harness: Item.toString(), U.squash and U.sameTitle are copied mechanically out of Item.java and U.java.
public class TitleDedupe {
  static class U {   static String squash(String x) {
    if (x == null) return "";
    StringBuilder b = new StringBuilder(x.length());
    int i = 0;
    while (i < x.length()) {
      char c = x.charAt(i);
      if (Character.isDigit(c)) {
        int j = i;
        while (j < x.length() && Character.isDigit(x.charAt(j))) j++;
        String run = x.substring(i, j);
        int k = 0;
        while (k < run.length() - 1 && run.charAt(k) == '0') k++;
        b.append(run.substring(k));
        i = j;
        continue;
      }
      if (Character.isLetter(c)) b.append(Character.toLowerCase(c));
      i++;
    }
    return b.toString();
  }   static boolean sameTitle(String a, String b) {
    String x = squash(a), y = squash(b);
    return x.length() > 0 && x.equals(y);
  } }
  static class Item {
    String sname = "", name = ""; int sn, en;
    Item(String s, String n, int sn, int en) { this.sname = s; this.name = n; this.sn = sn; this.en = en; }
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
  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }
  public static void main(String[] a) {
    // his photo, exactly
    Item ep = new Item("Agent Kim Reactivated", "S1 E8  Agent.Kim.Reactivated.S01E08", 1, 8);
    check("his episode: the raw file name is dropped", ep.toString().equals("Agent Kim Reactivated - S1 E8"));

    // the same title with underscores, odd case and zero padded numbers
    Item ep2 = new Item("Agent Kim Reactivated", "S01 E08  agent_kim_reactivated_s01e08", 1, 8);
    check("underscores, lower case, zero padded: still the same title", ep2.toString().equals("Agent Kim Reactivated - S01 E08"));

    // a genuinely different episode title stays
    Item ep3 = new Item("Agent Kim Reactivated", "S1 E8  The Mole", 1, 8);
    check("a different episode title is kept", ep3.toString().equals("Agent Kim Reactivated - S1 E8  The Mole"));

    // the raw name disagrees about the episode number: both stay
    Item ep4 = new Item("Agent Kim Reactivated", "S1 E8  Agent.Kim.Reactivated.S01E09", 1, 8);
    check("raw name naming another episode is kept", ep4.toString().equals("Agent Kim Reactivated - S1 E8  Agent.Kim.Reactivated.S01E09"));

    // no clean title at all: the raw name is what he sees
    Item raw = new Item("", "Agent.Kim.Reactivated.S01E08", 1, 8);
    check("no clean title: the raw name is shown", raw.toString().equals("Agent.Kim.Reactivated.S01E08"));

    // a movie has no series name and is untouched
    Item movie = new Item("", "Some.Movie.2019.1080p", 0, 0);
    check("a movie name is untouched", movie.toString().equals("Some.Movie.2019.1080p"));

    // series name and episode title identical, no S/E head
    Item same = new Item("Agent Kim Reactivated", "Agent.Kim.Reactivated", 0, 0);
    check("identical titles: one is enough", same.toString().equals("Agent Kim Reactivated"));

    // the head is kept even when the tail goes
    Item ep5 = new Item("Show", "S2 E10  Show.S02E10", 2, 10);
    check("the S/E head survives the drop", ep5.toString().equals("Show - S2 E10"));

    // and a clean episode title that only repeats the series with a number difference is not dropped by accident
    Item ep6 = new Item("Show", "S1 E1  Show 2", 1, 1);
    check("a title that merely starts like the series is kept", ep6.toString().equals("Show - S1 E1  Show 2"));
    System.out.println(fails == 0 ? "ALL PASSED" : (fails + " FAILED"));
  }
}
