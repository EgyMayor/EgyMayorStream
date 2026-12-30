package com.egymayor.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// The Android side of the history and favourites backup: reads the app's own lists, hands them to BackupLogic, and
// writes the result back in one batch. No file handling and no screen here - BackupActivity owns the picker.
final class Backup {
  // account id -> the fingerprint that stands in for it in the file
  static Map<String, String> fpByAcct(Context c) {
    Map<String, String> m = new HashMap<>();
    try { for (Account a : Store.accounts(c)) m.put(a.id, BackupLogic.fingerprint(a.server, a.user)); } catch (Throwable t) { }
    return m;
  }

  // fingerprint -> account id on this box
  static Map<String, String> acctByFp(Context c) {
    Map<String, String> m = new HashMap<>();
    try { for (Account a : Store.accounts(c)) { String f = BackupLogic.fingerprint(a.server, a.user); if (f.length() > 0) m.put(f, a.id); } } catch (Throwable t) { }
    return m;
  }

  // the resume position and duration this box already has, per stored key, so an older position never wins
  static Map<String, long[]> localPos(Context c) {
    Map<String, long[]> m = new HashMap<>();
    try {
      JSONArray h = new JSONArray(Store.sp(c).getString("hist", "[]"));
      for (int i = 0; i < h.length(); i++) {
        String k = h.getJSONObject(i).optString("k");
        if (k.length() > 0) m.put(k, new long[]{Store.pos(c, k), Store.dur(c, k)});
      }
    } catch (Throwable t) { }
    return m;
  }

  static String exportJson(Context c) throws Exception {
    SharedPreferences sp = Store.sp(c);
    return BackupLogic.buildExport(sp.getString("hist", "[]"), sp.getString("lhist", "[]"), sp.getString("favs", "[]"),
        localPos(c), fpByAcct(c), Updater.curName(c));
  }

  static BackupLogic.Result merge(Context c, String file, Map<String, String> acctByFp) {
    SharedPreferences sp = Store.sp(c);
    return BackupLogic.merge(file, sp.getString("hist", "[]"), sp.getString("lhist", "[]"), sp.getString("favs", "[]"),
        acctByFp, localPos(c));
  }

  // One editor, so every list and every position lands together or not at all. An import that failed before this
  // point has written nothing.
  static void apply(Context c, BackupLogic.Result r) {
    SharedPreferences.Editor e = Store.sp(c).edit();
    if (r.hist != null) e.putString("hist", r.hist);
    if (r.lhist != null) e.putString("lhist", r.lhist);
    if (r.favs != null) e.putString("favs", r.favs);
    for (Map.Entry<String, long[]> en : r.posDur.entrySet()) {
      long[] v = en.getValue();
      if (v[0] > 0) e.putLong("pos_" + en.getKey(), v[0]);
      if (v[1] > 0) e.putLong("dur_" + en.getKey(), v[1]);
    }
    e.apply();
  }

  static List<Account> accounts(Context c) {
    List<Account> l = new ArrayList<>();
    try { l.addAll(Store.accounts(c)); } catch (Throwable t) { }
    return l;
  }

  static String summary(Context c, BackupLogic.Result r) {
    StringBuilder b = new StringBuilder();
    b.append("Added ").append(r.added).append(r.added == 1 ? " entry" : " entries").append('\n');
    b.append("Updated ").append(r.updated).append(r.updated == 1 ? " position" : " positions").append('\n');
    b.append("Already there: ").append(r.same).append('\n');
    if (r.skipped > 0) b.append("Skipped: ").append(r.skipped).append(" (an account that is not on this box, or a different title at the same id)").append('\n');
    if (r.dropped > 0) b.append("Dropped: ").append(r.dropped).append(" (each list keeps its newest 40)").append('\n');
    b.append("\nNothing that was already on this box was removed.");
    return b.toString();
  }
}
