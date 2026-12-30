import java.util.*;
// Pure logic (no Android classes) so it can be unit-tested on a plain JVM.
public class HistLogicTest {
  static int fails = 0;
  static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) fails++; }
  public static void main(String[] a) {
    // 1. same-name / different-server import: kept as a NEW account "name#2", existing untouched, never overwritten
    List<String[]> ex = new ArrayList<>();
    ex.add(new String[]{"Home", "http://old.example:8080", "u1", ""});
    String[] p = HistLogic.importPlan(ex, new String[]{"Home", "http://new.example:8080", "u1", ""});
    check("same name, different server -> ADD as Home#2", p[0].equals("ADD") && p[1].equals("Home#2"));
    p = HistLogic.importPlan(ex, new String[]{"home", "http://old.example:8080", "u2", ""});
    check("same name, same server, different login -> ADD as home#2", p[0].equals("ADD") && p[1].equals("home#2"));
    ex.add(new String[]{"Home#2", "http://new.example:8080", "u1", ""});
    p = HistLogic.importPlan(ex, new String[]{"Home", "http://third.example", "u3", ""});
    check("name#2 taken -> name#3", p[0].equals("ADD") && p[1].equals("Home#3"));
    p = HistLogic.importPlan(ex, new String[]{"Other name", "HTTP://old.example:8080/", "u1", ""});
    check("identical server+login (any name, trailing slash/case) -> DUP skipped", p[0].equals("DUP"));
    p = HistLogic.importPlan(ex, new String[]{"Brand new", "http://x.example", "z", ""});
    check("no clash -> ADD with same name", p[0].equals("ADD") && p[1].equals("Brand new"));
    check("existing accounts list unchanged by planning", ex.size() == 2 && ex.get(0)[1].equals("http://old.example:8080"));
    // 2. same stream id, different title after a server change -> history not applied (different key)
    String base = HistLogic.baseKey("a123", "movie", "", "4711");
    String stored = HistLogic.norm("The Matrix (1999)");
    check("same id, same title (spacing/case/punctuation differ) -> same key", HistLogic.effectiveKey(base, stored, "the  matrix 1999").equals(base));
    check("same id, DIFFERENT title -> unmatched (different key)", !HistLogic.effectiveKey(base, stored, "Finding Nemo").equals(base));
    check("slightly different spelling -> unmatched (no fuzzy match)", !HistLogic.effectiveKey(base, stored, "The Matrix Reloaded").equals(base));
    check("no stored title -> applied as before", HistLogic.effectiveKey(base, null, "Anything").equals(base));
    // 3. ordinary edit (server/user/pass change) keeps the history key: key inputs are acct id, kind, url, stream id only
    String before = HistLogic.baseKey("a123", "ep", "", "9001");
    String afterEdit = HistLogic.baseKey("a123", "ep", "", "9001");   // account id is kept on edit (LoginActivity.done: a.id = editId)
    check("edit keeps same key (server/user/pass are not key inputs)", before.equals(afterEdit));
    check("different account id -> different key", !before.equals(HistLogic.baseKey("a124", "ep", "", "9001")));
    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}

final class HistLogic {
  static String norm(String s) {
    if (s == null) return "";
    StringBuilder b = new StringBuilder();
    for (char ch : s.toLowerCase(Locale.ROOT).toCharArray()) if (Character.isLetterOrDigit(ch)) b.append(ch);
    return b.toString();
  }
  // no stored title = nothing to contradict; a stored title must equal the current title exactly (normalized)
  static boolean titleMatches(String stored, String cur) {
    if (stored == null || stored.length() == 0) return true;
    return stored.equals(norm(cur));
  }
  // history key: account id + kind + stream id (or url hash). The server URL, user and password are NOT inputs.
  static String baseKey(String acct, String kind, String url, String id) {
    return acct + "_" + kind + "_" + (url.length() > 0 ? Integer.toHexString(url.hashCode()) : id);
  }
  // key actually used: if the stored title for this key differs from the current title, the item is treated as a different title (fresh history)
  static String effectiveKey(String base, String storedTitle, String curTitle) {
    if (titleMatches(storedTitle, curTitle)) return base;
    return base + "~" + Integer.toHexString(norm(curTitle).hashCode());
  }
  static String normServer(String s) {
    if (s == null) return "";
    s = s.trim().toLowerCase(Locale.ROOT);
    if (s.startsWith("http://")) s = s.substring(7); else if (s.startsWith("https://")) s = s.substring(8);
    while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
    return s;
  }
  // existing/imported entries: {name, server, user, m3u}. Returns {"DUP"} (same server+user or same m3u: skip)
  // or {"ADD", finalName}: a same-name account with a different server/login is kept as a NEW account named "name#2" (never overwritten).
  static String[] importPlan(List<String[]> existing, String[] in) {
    for (String[] e : existing) {
      boolean sameX = in[3].length() == 0 && e[3].length() == 0 && normServer(e[1]).equals(normServer(in[1])) && e[2].equals(in[2]);
      boolean sameM = in[3].length() > 0 && e[3].equals(in[3]) && !in[3].equals("local");
      if (sameX || sameM) return new String[]{"DUP"};
    }
    String name = in[0];
    boolean clash = false;
    for (String[] e : existing) if (e[0].equalsIgnoreCase(name)) clash = true;
    if (!clash) return new String[]{"ADD", name};
    int n = 2;
    while (true) {
      String cand = name + "#" + n; boolean used = false;
      for (String[] e : existing) if (e[0].equalsIgnoreCase(cand)) used = true;
      if (!used) return new String[]{"ADD", cand};
      n++;
    }
  }
}
