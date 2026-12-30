import java.util.*;
import org.json.*;
import javax.crypto.*;
import javax.crypto.spec.*;

public class BackupLogicTest {
  static int fails = 0;
  static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) fails++; }

  public static void main(String[] a) throws Exception {
    // ---- fingerprint
    String f1 = BackupLogic.fingerprint("http://srv.example:8080/", "user1");
    String f2 = BackupLogic.fingerprint("SRV.EXAMPLE:8080", "user1");
    String f3 = BackupLogic.fingerprint("http://srv.example:8080/", "user2");
    check("fingerprint stable across case/trailing slash", f1.equals(f2));
    check("different user -> different fingerprint", !f1.equals(f3));
    check("fingerprint is 10 chars, opaque", f1.length() == 10 && !f1.contains("srv") && !f1.contains("user"));

    // ---- export carries nothing login-bearing
    String hist = "[{\"k\":\"a1_movie_77\",\"acct\":\"a1\",\"kind\":\"movie\",\"id\":\"77\",\"ext\":\"\",\"url\":\"http://srv.example:8080/live/user1/pass1/77.mkv\",\"name\":\"The Matrix\",\"sid\":\"\",\"sname\":\"\",\"img\":\"http://srv.example/img/77.jpg\",\"t\":1700000000000}]";
    String lhist = "[{\"k\":\"a1_live_5\",\"acct\":\"a1\",\"kind\":\"live\",\"id\":\"5\",\"name\":\"BBC One\",\"cat\":\"UK\",\"img\":\"http://srv.example/img/5.jpg\",\"t\":1700000000000}]";
    String favs = "[{\"k\":\"a1_movie_77\",\"acct\":\"a1\",\"kind\":\"movie\",\"id\":\"77\",\"name\":\"The Matrix\",\"img\":\"http://srv.example/img/77.jpg\"}]";
    java.util.Map<String,long[]> pd = new java.util.HashMap<>();
    pd.put("a1_movie_77", new long[]{600000, 7200000});
    java.util.Map<String,String> fp = new java.util.HashMap<>(); fp.put("a1", f1);
    java.util.Map<String,String> inv = new java.util.HashMap<>(); inv.put(f1, "a1");
    String doc = BackupLogic.buildExport(hist, lhist, favs, pd, fp, "1.1.29");
    check("export has the app tag and schema", doc.contains("\"egymayor-history\"") && doc.contains("\"schema\":1"));
    check("export has NO server host", !doc.contains("srv.example"));
    check("export has NO username", !doc.contains("user1"));
    check("export has NO password", !doc.contains("pass1"));
    check("export has NO stream or poster url", !doc.contains("http"));
    check("export carries the fingerprint", doc.contains(f1));
    check("export carries position and duration", doc.contains("600000") && doc.contains("7200000"));
    check("export carries the title", doc.contains("The Matrix"));

    // ---- validation: a bad file writes nothing
    String[] bad = {
      "not json at all",
      "{\"app\":\"other\",\"schema\":1,\"entries\":[]}",
      "{\"app\":\"egymayor-history\",\"schema\":9,\"entries\":[]}",
      "{\"app\":\"egymayor-history\",\"schema\":1}",
      "{\"app\":\"egymayor-history\",\"schema\":1,\"entries\":[{\"fp\":\"x\",\"kind\":\"weird\",\"id\":\"1\"}]}",
      "{\"app\":\"egymayor-history\",\"schema\":1,\"entries\":[{\"fp\":\"x\",\"kind\":\"movie\",\"id\":\"\"}]}",
      "{\"app\":\"egymayor-history\",\"schema\":1,\"entries\":[{\"kind\":\"movie\",\"id\":\"1\"}]}"
    };
    for (int i = 0; i < bad.length; i++) {
      BackupLogic.Result r = BackupLogic.merge(bad[i], hist, lhist, favs, inv, pd);
      check("bad file " + (i+1) + " rejected with nothing written", !r.ok && r.hist == null && r.lhist == null && r.favs == null && r.posDur.isEmpty());
    }

    // ---- merge into an empty box
    java.util.Map<String,String> empty = new java.util.HashMap<>();
    java.util.Map<String,long[]> noPos = new java.util.HashMap<>();
    BackupLogic.Result r = BackupLogic.merge(doc, "[]", "[]", "[]", inv, noPos);
    check("empty box: accepted", r.ok);
    check("empty box: 3 entries added (2 history + 1 favourite)", r.added == 3);
    check("empty box: history written", r.hist != null && r.hist.contains("a1_movie_77"));
    check("empty box: live history written", r.lhist != null && r.lhist.contains("a1_live_5"));
    check("empty box: favourites written", r.favs != null && r.favs.contains("a1_movie_77"));
    check("empty box: position queued for writing", r.posDur.containsKey("a1_movie_77") && r.posDur.get("a1_movie_77")[0] == 600000);
    check("empty box: imported row keeps no url or poster", !r.hist.contains("http") && !r.favs.contains("http"));

    // ---- second import of the same file adds nothing
    BackupLogic.Result r2 = BackupLogic.merge(doc, r.hist, r.lhist, r.favs, inv, r.posDur);
    check("second import: added 0", r2.added == 0);
    check("second import: nothing rewritten", r2.hist == null && r2.lhist == null && r2.favs == null);
    check("second import: counted as already there", r2.same == 3);

    // ---- newer wins, older loses
    String local = "[{\"k\":\"a1_movie_77\",\"acct\":\"a1\",\"kind\":\"movie\",\"id\":\"77\",\"name\":\"The Matrix\",\"t\":1000}]";
    java.util.Map<String,long[]> lp = new java.util.HashMap<>(); lp.put("a1_movie_77", new long[]{100000, 7200000});
    String newer = "{\"app\":\"egymayor-history\",\"schema\":1,\"entries\":[{\"fp\":\"" + f1 + "\",\"src\":\"hist\",\"kind\":\"movie\",\"id\":\"77\",\"name\":\"The Matrix\",\"pos\":500000,\"dur\":7200000,\"t\":2000}]}";
    BackupLogic.Result r3 = BackupLogic.merge(newer, local, "[]", "[]", inv, lp);
    check("newer position updates", r3.updated == 1 && r3.posDur.get("a1_movie_77")[0] == 500000);
    String older = "{\"app\":\"egymayor-history\",\"schema\":1,\"entries\":[{\"fp\":\"" + f1 + "\",\"src\":\"hist\",\"kind\":\"movie\",\"id\":\"77\",\"name\":\"The Matrix\",\"pos\":9000000,\"dur\":7200000,\"t\":500}]}";
    java.util.Map<String,long[]> lp2 = new java.util.HashMap<>(); lp2.put("a1_movie_77", new long[]{5000000, 7200000});
    String local2 = "[{\"k\":\"a1_movie_77\",\"acct\":\"a1\",\"kind\":\"movie\",\"id\":\"77\",\"name\":\"The Matrix\",\"t\":2000}]";
    BackupLogic.Result r4 = BackupLogic.merge(older, local2, "[]", "[]", inv, lp2);
    check("older position is ignored", r4.updated == 0 && r4.same == 1 && r4.posDur.isEmpty());

    // ---- unknown account: skipped, nothing written, reported for the picker
    java.util.Map<String,String> wrong = new java.util.HashMap<>(); wrong.put("ZZZZZZZZZZ", "a1");
    BackupLogic.Result r5 = BackupLogic.merge(doc, hist, lhist, favs, wrong, pd);
    check("unknown account: nothing written", r5.hist == null && r5.lhist == null && r5.favs == null);
    check("unknown account: skipped and reported", r5.skipped == 3 && r5.missing.contains(f1));

    // ---- same id, different title: skipped, not overwritten
    String other = "{\"app\":\"egymayor-history\",\"schema\":1,\"entries\":[{\"fp\":\"" + f1 + "\",\"src\":\"hist\",\"kind\":\"movie\",\"id\":\"77\",\"name\":\"Finding Nemo\",\"pos\":900000,\"t\":9000}]}";
    BackupLogic.Result r6 = BackupLogic.merge(other, local2, "[]", "[]", inv, lp2);
    check("different title at the same id is skipped", r6.updated == 0 && r6.skipped == 1);

    // ---- the 40 row cap
    StringBuilder many = new StringBuilder("{\"app\":\"egymayor-history\",\"schema\":1,\"entries\":[");
    for (int i = 0; i < 60; i++) {
      if (i > 0) many.append(',');
      many.append("{\"fp\":\"").append(f1).append("\",\"src\":\"hist\",\"kind\":\"movie\",\"id\":\"").append(i).append("\",\"name\":\"Film ").append(i).append("\",\"pos\":1000,\"t\":").append(1000 + i).append('}');
    }
    many.append("]}");
    BackupLogic.Result r7 = BackupLogic.merge(many.toString(), "[]", "[]", "[]", inv, noPos);
    check("60 entries capped to 40 with 20 reported as dropped", r7.added == 60 && r7.dropped == 20);
    check("capped list really holds 40 rows", new org.json.JSONArray(r7.hist).length() == 40);

    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}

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





// The whole of the history and favourites backup decision, with no Android classes in it, so it can be run and
// checked on a plain JVM. The screen and the file handling are in BackupActivity; this file only decides what goes
// into the file and what comes back out of it.
//
// Privacy rules this file enforces:
//  - no username, server host, password or token ever leaves the device; an account is a keyed fingerprint only
//  - no poster URL: the picture is looked up again from the catalogue once an item is matched
//  - the file is validated completely before a single row is written; a bad file produces no output at all
//  - import only ever adds: nothing existing is removed or overwritten with an older position
final class BackupLogic {
  static final String TAG = "egymayor-history";
  static final int SCHEMA = 1;
  static final int MAX_ENTRIES = 20000;
  // The same in every copy of the app, because a fingerprint has to mean the same thing on every box. It hides the
  // account from anyone reading the file; it does not stop someone who has the app and guesses server and user pairs.
  private static final String SALT = "egymayor-history-v1-6d1f4a";
  private static final String AB = "ABCDEFGHJKMNPQRSTVWXYZ23456789";   // no I, L, O, U, 0, 1: nothing that is misread by eye

  static String fingerprint(String server, String user) {
    try {
      Mac m = Mac.getInstance("HmacSHA256");
      m.init(new SecretKeySpec(SALT.getBytes("UTF-8"), "HmacSHA256"));
      byte[] d = m.doFinal((HistLogic.normServer(server) + "|" + (user == null ? "" : user.trim())).getBytes("UTF-8"));
      StringBuilder b = new StringBuilder(10);
      for (int i = 0; i < 10; i++) b.append(AB.charAt((d[i] & 0xFF) % AB.length()));
      return b.toString();
    } catch (Throwable t) { return ""; }
  }

  // ---------------------------------------------------------------- export

  // histJson/lhistJson/favsJson are the app's own stored lists. posDur maps a stored key to {position, duration}.
  static String buildExport(String histJson, String lhistJson, String favsJson,
                            Map<String, long[]> posDur, Map<String, String> fpByAcct, String appVersion) {
    JSONArray out = new JSONArray();
    try {
      JSONArray h = new JSONArray(histJson == null ? "[]" : histJson);
      for (int i = 0; i < h.length(); i++) {
        JSONObject o = h.optJSONObject(i);
        if (o == null) continue;
        JSONObject e = entry(o.optString("acct"), "hist", o, fpByAcct);
        if (e == null) continue;
        long[] pd = posDur == null ? null : posDur.get(o.optString("k"));
        put(e, "pos", pd == null ? 0 : pd[0]);
        put(e, "dur", pd == null ? 0 : pd[1]);
        put(e, "t", o.optLong("t", 0));
        out.put(e);
      }
      JSONArray l = new JSONArray(lhistJson == null ? "[]" : lhistJson);
      for (int i = 0; i < l.length(); i++) {
        JSONObject o = l.optJSONObject(i);
        if (o == null) continue;
        JSONObject e = entry(o.optString("acct"), "live", o, fpByAcct);
        if (e == null) continue;
        put(e, "t", o.optLong("t", 0));
        out.put(e);
      }
      JSONArray f = new JSONArray(favsJson == null ? "[]" : favsJson);
      for (int i = 0; i < f.length(); i++) {
        JSONObject o = f.optJSONObject(i);
        if (o == null) continue;
        JSONObject e = entry(o.optString("acct"), "fav", o, fpByAcct);
        if (e == null) continue;
        out.put(e);
      }
    } catch (Throwable t) { return "{}"; }
    JSONObject doc = new JSONObject();
    try {
      doc.put("app", TAG);
      doc.put("schema", SCHEMA);
      doc.put("version", appVersion == null ? "" : appVersion);
      doc.put("exported", System.currentTimeMillis());
      doc.put("entries", out);
    } catch (Throwable t) { return "{}"; }
    return doc.toString();
  }

  // one exported row: the fingerprint and what playback needs, and nothing else
  private static JSONObject entry(String acct, String src, JSONObject o, Map<String, String> fpByAcct) {
    String fp = fpByAcct == null ? null : fpByAcct.get(acct);
    if (fp == null || fp.length() == 0) return null;
    JSONObject e = new JSONObject();
    try {
      e.put("fp", fp);
      e.put("src", src);
      e.put("kind", o.optString("kind"));
      e.put("id", o.optString("id"));
      String sid = o.optString("sid"); if (sid.length() > 0) e.put("sid", sid);
      String name = o.optString("name"); if (name.length() > 0) e.put("name", name);
      String sname = o.optString("sname"); if (sname.length() > 0) e.put("sname", sname);
      String cat = o.optString("cat"); if (cat.length() > 0) e.put("cat", cat);
    } catch (Throwable t) { return null; }
    return e;
  }

  private static void put(JSONObject o, String k, long v) { try { if (v != 0) o.put(k, v); } catch (Throwable t) { } }

  // ---------------------------------------------------------------- import

  static final class Result {
    boolean ok; String reason;
    String hist, lhist, favs;            // the new stored JSON, null when that list does not change
    Map<String, long[]> posDur = new HashMap<>();
    int added, updated, same, skipped, dropped;
    List<String> missing = new ArrayList<>();   // accounts in the file that are not on this box, for the picker
  }

  static Result reject(String why) { Result r = new Result(); r.ok = false; r.reason = why; return r; }

  // acctByFp maps a fingerprint to the account id on this box that the user mapped it onto. localPos maps a stored
  // key to the {position, duration} this box already has, so an older position can never overwrite a newer one.
  static Result merge(String exportJson, String histJson, String lhistJson, String favsJson,
                      Map<String, String> acctByFp, Map<String, long[]> localPos) {
    // ---- validate everything first. Nothing below this block runs for a file that is not ours.
    JSONArray entries;
    try {
      JSONObject doc = new JSONObject(exportJson == null ? "" : exportJson);
      if (!TAG.equals(doc.optString("app"))) return reject("This is not a history file from this app.");
      if (doc.optInt("schema", -1) != SCHEMA) return reject("This file was written by a different version of the app.");
      entries = doc.optJSONArray("entries");
      if (entries == null) return reject("The file has no entries in it.");
      if (entries.length() > MAX_ENTRIES) return reject("The file has too many entries to be a history file.");
      for (int i = 0; i < entries.length(); i++) {
        JSONObject e = entries.optJSONObject(i);
        if (e == null) return reject("The file is damaged: one of its entries is not readable.");
        if (e.optString("fp").length() == 0) return reject("The file is damaged: an entry has no account.");
        String kind = e.optString("kind"), id = e.optString("id");
        if (!(kind.equals("live") || kind.equals("movie") || kind.equals("ep") || kind.equals("series"))) return reject("The file is damaged: an entry has an unknown type.");
        if (id.length() == 0 || id.length() > 200) return reject("The file is damaged: an entry has no item id.");
      }
    } catch (Throwable t) {
      return reject("The file could not be read as a history file.");
    }

    Result r = new Result();
    r.ok = true;
    try {
      List<JSONObject> hist = rows(histJson), lhist = rows(lhistJson), favs = rows(favsJson);
      int histBefore = hist.size(), lhistBefore = lhist.size(), favBefore = favs.size();
      boolean histChanged = false, lhistChanged = false, favChanged = false;
      Set<String> favIdx = new HashSet<>();
      for (JSONObject o : favs) favIdx.add(idOf(o));

      for (int i = 0; i < entries.length(); i++) {
        JSONObject e = entries.getJSONObject(i);
        String fp = e.optString("fp");
        String acct = acctByFp == null ? null : acctByFp.get(fp);
        if (acct == null) { r.skipped++; if (!r.missing.contains(fp)) r.missing.add(fp); continue; }
        String kind = e.optString("kind"), id = e.optString("id");
        String key = acct + "_" + kind + "_" + id;     // the app's own key, with no stream url in it
        String src = e.optString("src");
        if (src.equals("fav") || kind.equals("series")) {
          if (favIdx.contains(acct + "|" + kind + "|" + id)) { r.same++; continue; }
          JSONObject o = new JSONObject();
          o.put("k", key); o.put("acct", acct); o.put("kind", kind); o.put("id", id);
          o.put("ext", ""); o.put("url", ""); o.put("name", e.optString("name"));
          o.put("sid", e.optString("sid")); o.put("sname", e.optString("sname")); o.put("img", "");
          favs.add(0, o);
          favIdx.add(acct + "|" + kind + "|" + id);
          favChanged = true;
          r.added++;
          continue;
        }
        List<JSONObject> list = kind.equals("live") ? lhist : hist;
        JSONObject have = find(list, acct, kind, id);
        long inT = e.optLong("t", 0), inPos = e.optLong("pos", 0), inDur = e.optLong("dur", 0);
        if (have == null) {
          JSONObject o = new JSONObject();
          o.put("k", key); o.put("acct", acct); o.put("kind", kind); o.put("id", id);
          o.put("ext", ""); o.put("url", ""); o.put("name", e.optString("name"));
          o.put("sid", e.optString("sid")); o.put("sname", e.optString("sname")); o.put("img", "");
          String cat = e.optString("cat"); if (cat.length() > 0) o.put("cat", cat);
          if (inT > 0) o.put("t", inT);
          list.add(o);                       // appended: the stored list is newest first, so new rows go last
          if (kind.equals("live")) lhistChanged = true; else histChanged = true;
          if (!kind.equals("live")) r.posDur.put(key, new long[]{inPos, inDur});
          r.added++;
          continue;
        }
        // the same item on both boxes: never overwrite with an older position
        String haveName = HistLogic.norm(have.optString("name")), inName = HistLogic.norm(e.optString("name"));
        if (haveName.length() > 0 && inName.length() > 0 && !haveName.equals(inName)) { r.skipped++; continue; }
        long haveT = have.optLong("t", 0);
        String hk = have.optString("k");
        long havePos = localPos != null && localPos.containsKey(hk) ? localPos.get(hk)[0] : 0;
        boolean newer = inT > haveT || (inT == haveT && inPos > havePos + 60000);
        if (!newer) { r.same++; continue; }
        if (inT > 0) have.put("t", inT);
        if (kind.equals("live")) lhistChanged = true; else { histChanged = true; r.posDur.put(hk, new long[]{inPos, inDur}); }
        r.updated++;
      }
      // the app keeps 40 of each list: what does not fit is dropped, and the count is reported
      r.dropped = cap(hist, 40) + cap(lhist, 40);
      if (hist.size() != histBefore) histChanged = true;
      if (lhist.size() != lhistBefore) lhistChanged = true;
      if (favs.size() != favBefore) favChanged = true;
      if (histChanged) r.hist = toJson(hist);
      if (lhistChanged) r.lhist = toJson(lhist);
      if (favChanged) r.favs = toJson(favs);
    } catch (Throwable t) {
      return reject("The file could not be applied.");
    }
    return r;
  }

  private static List<JSONObject> rows(String json) throws Exception {
    List<JSONObject> l = new ArrayList<>();
    JSONArray a = new JSONArray(json == null || json.length() == 0 ? "[]" : json);
    for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) l.add(o); }
    return l;
  }

  private static String toJson(List<JSONObject> l) {
    JSONArray a = new JSONArray();
    for (JSONObject o : l) a.put(o);
    return a.toString();
  }

  private static String idOf(JSONObject o) { return o.optString("acct") + "|" + o.optString("kind") + "|" + o.optString("id"); }

  private static JSONObject find(List<JSONObject> list, String acct, String kind, String id) {
    for (JSONObject o : list) if (o.optString("acct").equals(acct) && o.optString("kind").equals(kind) && o.optString("id").equals(id)) return o;
    return null;
  }

  private static int cap(List<JSONObject> l, int max) {
    int dropped = 0;
    while (l.size() > max) { l.remove(l.size() - 1); dropped++; }
    return dropped;
  }
}
