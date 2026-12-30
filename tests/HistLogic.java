package com.egymayor.tv;
import java.util.*;
// Pure logic (no Android classes) so it can be unit-tested on a plain JVM.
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
