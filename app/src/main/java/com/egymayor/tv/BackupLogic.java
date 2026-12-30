package com.egymayor.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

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
  // A file that cannot be built is an error, never an empty "{}" document: writing that and reporting success is how
  // the app came to hand the user a file its own import then called damaged.
  static String buildExport(String histJson, String lhistJson, String favsJson,
                            Map<String, long[]> posDur, Map<String, String> fpByAcct, String appVersion) throws Exception {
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
    } catch (Throwable t) { throw new Exception("the file could not be built: " + t.getMessage()); }
    JSONObject doc = new JSONObject();
    try {
      doc.put("app", TAG);
      doc.put("schema", SCHEMA);
      doc.put("version", appVersion == null ? "" : appVersion);
      doc.put("exported", System.currentTimeMillis());
      doc.put("entries", out);
    } catch (Throwable t) { throw new Exception("the file could not be built: " + t.getMessage()); }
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
