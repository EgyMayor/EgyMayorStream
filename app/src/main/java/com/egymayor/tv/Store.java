package com.egymayor.tv;
import android.content.*;
import java.util.*;
import org.json.*;

class Store {
  static final String ALL = "ALL";
  static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences("egy", 0); }
  // A manual preference remains global. Auto prefers the section's engine unless this item
  // already needed a different one on this device.
  // Auto opens a live channel on the built-in player and everything else on ExoPlayer. His own evidence decided this:
  // many channels play at once on the built-in player and hang or go green on ExoPlayer, so a fresh live channel must
  // not pay a wrong guess. A channel or a server that has worked on ExoPlayer is remembered and starts there; the TS
  // flags and the four-second switch still cover the rest.
  // Live now defaults to Media3 as well: the built-in player has no HEVC and no AC3/DTS on his box class, so five of
  // his live channels in a row came up black on it. Media3 runs everything by default; the built-in player stays in
  // the Player menu as a manual choice, and a player that worked for a server is still remembered for that server.
  // Films, series, episodes and Quran on Media3; live channels and Quran radio on the built-in player. The content type
  // decides unless he said otherwise, and Quran radio counts as live because that is what it is.
  // His change of 29 Dec: Media3 is the default for every section - Live, Films, Series, Quran - instead of the built-in
  // player for live. What still outranks it, unchanged: his own pick for a section (and the per-section row that sets
  // every channel in it), what a channel has actually proved it plays on, and the playlist and high-rate rules.
  // Quran RADIO stays on the built-in player: it is an audio stream the platform player already handles, and it is not
  // the section default he changed.
  static int defaultEngine(Item it) {
    if (it == null) return 1;
    return "quranradio".equals(it.kind) ? 0 : 1;
  }
  static int defaultEngine(boolean live) { return 1; }
  static boolean supportedEngine(int code) {
    for (int available : U.engineCodes()) if (available == code) return true;
    return false;
  }
  static int savedEngine(Context c) {
    int code = sp(c).getInt("engine", -1);
    return supportedEngine(code) ? code : -1;
  }
  static void setEngine(Context c, int e) { sp(c).edit().putInt("engine", e).apply(); }
  static boolean engineAuto(Context c) { return savedEngine(c) < 0; }
  // ------------------------------------------------------------------ one player for everything
  // The menu's radio writes a per-type stamp (Live, Films, Series), which is why a pick in "Player · Live" already
  // covers every live channel on every server. These two are the explicit "everything" row: one global choice, and
  // the memories that could outrank it cleared, or the global choice removed again.
  static void setEngineEverywhere(Context c, int code) {
    sp(c).edit().putInt("engine", code).apply();
    clearEngineMemories(c);
  }
  static void clearEngineEverywhere(Context c) {
    sp(c).edit().remove("engine").apply();
    clearEngineMemories(c);
  }
  /** Forget every per-type stamp, every per-server player and every measured rate: what "for everything" outranks. */
  static void clearEngineMemories(Context c) {
    try {
      android.content.SharedPreferences p = sp(c);
      android.content.SharedPreferences.Editor e = p.edit();
      for (String k : new java.util.ArrayList<>(p.getAll().keySet())) {
        if (k.startsWith("engtype_") || k.startsWith("engw_") || k.startsWith("engsrv_") || k.startsWith("engsrv2_") || k.startsWith("br_")) e.remove(k);
      }
      e.apply();
    } catch (Throwable ignored) { }
  }
  static int engine(Context c, Item item) { return engine(c, item, null); }
  static int engine(Context c, Item item, String[] urls) {
    int manual = savedEngine(c);
    if (manual >= 0) return manual;                        // 1. a player he chose for everything
    if (item != null) {
      // 2. a player he chose for this kind of content, by hand in the Player menu. Only the menu writes this now;
      // the app used to write it whenever a stream played, which is how an old default came to look like his choice.
      int byType = engineType(c, item);
      if (byType >= 0) return byType;
    }
    // 3. the content type decides, and it is the last word: films, series, episodes and Quran on Media3, live and
    // Quran radio on the built-in player. What last worked is recorded for the report and is never allowed to overrule
    // this, which is how one built-in play used to pin every film and series on a server to the built-in player.
    return defaultEngine(item);
  }
  // The player that worked for this server and account, remembered after a play succeeded so the next play
  // starts with it. Keyed by account and host: switching servers never inherits the other one's player.
  // A manual choice and the per-channel memory above still win over it.
  static String serverEngKey(Item it, String[] urls) {
    if (it == null || urls == null || urls.length == 0 || urls[0] == null) return "";
    String host;
    try { host = new java.net.URL(urls[0]).getHost(); } catch (Exception e) { return ""; }
    if (host == null || host.length() == 0) return "";
    String grp = ctx == null ? "" : groupOf(ctx, it.acct);
    if (grp.length() > 0) return "engsrv2_" + (it.acct == null ? "" : it.acct) + "|" + grp;
    return "engsrv_" + (it.acct == null ? "" : it.acct) + "|" + host;
  }
  // The stream's own measured rate, remembered per channel so the next open can choose an engine from evidence instead
  // of guessing. Keyed by the channel, not the server: one channel on a panel can be 24 Mbit/s while the rest are 4.
  static String bitrateKey(Item it) {
    if (it == null) return "";
    String id = it.id == null ? "" : it.id;
    if (id.length() == 0) return "";
    return "br_" + (it.acct == null ? "" : it.acct) + "|" + (it.kind == null ? "" : it.kind) + "|" + id;
  }
  /** The last measured rate for this channel in bit/s, 0 when it has never been measured. */
  static long bitrate(Context c, Item it) {
    String k = bitrateKey(it);
    return k.length() == 0 ? 0 : sp(c).getLong(k, 0);
  }
  /** Remember what the stream actually arrived at. Written once a second while it plays; a zero never overwrites. */
  static void setBitrate(Context c, Item it, long bps) {
    String k = bitrateKey(it);
    if (k.length() == 0 || bps <= 0) return;
    sp(c).edit().putLong(k, bps).apply();
  }
  // ---------------------------------------------------------------- what a channel actually played on
  // The strongest evidence there is, per channel: the engine that produced a picture here, and the one that failed. It
  // outranks the address form next time, because the form is not evidence of what will play (his own finding: a channel
  // the playlist rule sent to Media3 played on Built-in).
  static String engineResultKey(Item it) {
    if (it == null || it.id == null || it.id.length() == 0) return "";
    return (it.acct == null ? "" : it.acct) + "|" + (it.kind == null ? "" : it.kind) + "|" + it.id;
  }
  /** A picture came up on this engine here: it is what this channel gets next time. */
  static void setEngineWorked(Context c, Item it, int code) {
    String k = engineResultKey(it);
    if (k.length() == 0 || (code != 0 && code != 1)) return;
    sp(c).edit().putInt("engok_" + k, code).remove("engbad_" + k).apply();
  }
  /** This engine failed on this channel. A success is never overwritten by a failure. */
  static void setEngineFailed(Context c, Item it, int code) {
    String k = engineResultKey(it);
    if (k.length() == 0 || (code != 0 && code != 1)) return;
    sp(c).edit().putInt("engbad_" + k, code).apply();
  }
  /** Forget a failure for this channel: a fresh open starts from the evidence it has, not from an old verdict. */
  static void clearEngineFailed(Context c, Item it) {
    String k = engineResultKey(it);
    if (k.length() == 0) return;
    sp(c).edit().remove("engbad_" + k).apply();
  }
  static int engineWorked(Context c, Item it) {
    String k = engineResultKey(it);
    if (k.length() == 0) return -1;
    int v = sp(c).getInt("engok_" + k, -1);
    return v == 0 || v == 1 ? v : -1;
  }
  static int engineFailed(Context c, Item it) {
    String k = engineResultKey(it);
    if (k.length() == 0) return -1;
    int v = sp(c).getInt("engbad_" + k, -1);
    return v == 0 || v == 1 ? v : -1;
  }
  static int serverEng(Context c, Item it, String[] urls) {
    String k = serverEngKey(it, urls);
    if (k.length() == 0) return -1;
    int v = sp(c).getInt(k, -1);
    return v == 0 || v == 1 ? v : -1;
  }
  static void rememberServerEng(Context c, Item it, String[] urls, int code) {
    String k = serverEngKey(it, urls);
    if (k.length() == 0 || (code != 0 && code != 1)) return;
    sp(c).edit().putInt(k, code).apply();
  }
  static void forgetServerEng(Context c, Item it, String[] urls) {
    String k = serverEngKey(it, urls);
    if (k.length() > 0) sp(c).edit().remove(k).apply();
  }
  // Preloading the next item opens a second connection to the same host. That is only done where the host has already
  // proved it serves two streams at once (the warm read succeeded and the stream in front of it did not stall); on a
  // panel that counts connections it is skipped, which is the safe default when nothing is known.
  /** The versionCode that is running, for the records that must not outlive it. */
  static int buildCode(Context c) {
    try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode; } catch (Throwable t) { return 0; }
  }
  /**
   * A stream address reduced to a key: scheme stripped, query dropped, hashed, so no account name or password can reach
   * a preferences file. One channel's ADDRESS, not its host: two channels on one server are two addresses, and a fault
   * on one says nothing about the other.
   */
  static String addrKey(String url) {
    if (url == null) return "";
    String u = url.trim();
    int i = u.indexOf("://"); if (i >= 0) u = u.substring(i + 3);
    int q = u.indexOf('?'); if (q >= 0) u = u.substring(0, q);
    if (u.length() == 0) return "";
    try {
      java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256");
      byte[] h = d.digest(u.getBytes("UTF-8"));
      StringBuilder b = new StringBuilder();
      for (int k = 0; k < 8; k++) b.append(String.format(java.util.Locale.US, "%02x", h[k]));
      return b.toString();
    } catch (Throwable t) { return Integer.toHexString(u.hashCode()); }
  }
  /** True while a mark written for this address is still inside its cooldown. */
  static boolean cooling(Context c, String prefix, String url, long window) {
    String k = addrKey(url);
    if (k.length() == 0) return false;
    String v = sp(c).getString(prefix + k, "");
    if (v.length() == 0) return false;
    try { return System.currentTimeMillis() - Long.parseLong(v.split("\\|")[0]) <= window; } catch (Throwable t) { return false; }
  }
  static void markAddr(Context c, String prefix, String url, String why) {
    String k = addrKey(url);
    if (k.length() == 0) return;
    String v = System.currentTimeMillis() + "|" + (why == null ? "" : why.replace('|', '/')) + "|" + buildCode(c);
    sp(c).edit().putString(prefix + k, v).apply();
  }
  /** The cooldown of our own byte supply on one address. Minutes, not half an hour: a channel he zaps back to a few
   *  minutes later must be allowed to try our source again, and the next start is where that is decided. */
  static final long DATASOURCE_COOLDOWN_MS = 2L * 60L * 1000L;
  /** The ranged request is an experiment, so its cooldown is longer than the supply's but still finite: the plain GET
   *  runs until it ends, and then the range is tried once more instead of being refused forever. */
  static final long RANGE_COOLDOWN_MS = 10L * 60L * 1000L;
  /** May our own byte supply be used for this address? Only our own source's faults write the mark that says no. */
  static boolean dataSourceOk(Context c, String url) { return !cooling(c, "dsa_", url, DATASOURCE_COOLDOWN_MS); }
  /**
   * Our own supply failed on this address, in its own words: a reader that died, a server that ended the stream, a read
   * that timed out with nothing arriving. This is evidence about the feed, and it is the only thing that may put the
   * supply off. The platform player's error is NOT evidence about the feed - it names nothing - so it never comes here.
   */
  static void sourceFault(Context c, String url, String why) { markAddr(c, "dsa_", url, why); }
  /** Why our supply is not being used on this address, in words, with when it went off. Empty when it is in use. */
  static String dataSourceWhy(Context c, String url) {
    String k = addrKey(url);
    if (k.length() == 0) return "";
    String v = sp(c).getString("dsa_" + k, "");
    if (v.length() == 0) return "";
    String[] f = v.split("\\|");
    try {
      long at = Long.parseLong(f[0]);
      long left = DATASOURCE_COOLDOWN_MS - (System.currentTimeMillis() - at);
      if (left <= 0) return "";
      String why = f.length > 1 && f[1].length() > 0 ? " (" + f[1] + ")" : "";
      String by = f.length > 2 && f[2].length() > 0 ? " recorded by " + f[2] : "";
      long secs = (left + 999L) / 1000L;
      String back = (secs / 60L) + " min " + String.format(java.util.Locale.US, "%02d", secs % 60L) + " s";
      return "off for this address after our source failed at " + when(at) + why + by + ", back in " + back;
    } catch (Throwable t) { return "off for this address after our source failed"; }
  }
  /** May the request for this address carry a Range header? Per address, with a cooldown: never for good. */
  static boolean rangeAllowed(Context c, String url) { return !cooling(c, "rng_", url, RANGE_COOLDOWN_MS); }
  /** A ranged request on this address failed. Remembered for that address for RANGE_COOLDOWN_MS, then tried again. */
  static void rangeFailed(Context c, String url, String why) { markAddr(c, "rng_", url, why); }
  /** Why the plain GET is being sent instead of the ranged request, in words. Empty when the trial may run. */
  static String rangeWhy(Context c, String url) {
    String k = addrKey(url);
    if (k.length() == 0) return "";
    String v = sp(c).getString("rng_" + k, "");
    if (v.length() == 0) return "";
    String[] f = v.split("\\|");
    try {
      long at = Long.parseLong(f[0]);
      long left = RANGE_COOLDOWN_MS - (System.currentTimeMillis() - at);
      if (left <= 0) return "";
      String why = f.length > 1 && f[1].length() > 0 ? " (" + f[1] + ")" : "";
      return "plain GET on this address after a ranged request failed at " + when(at) + why
          + ", the range is tried again in " + ((left / 60000L) + 1) + " min";
    } catch (Throwable t) { return "plain GET on this address"; }
  }
  /**
   * A stored mark is a memory of one build's failure, not a property of the account or the server. On the first launch
   * of a new versionCode every source mark is dropped, so the first channel after an install is never spent waiting out
   * a cooldown recorded by the build he just replaced.
   */
  static void sweepSourceMarks(Context c) {
    try {
      android.content.SharedPreferences p = sp(c);
      int code = buildCode(c);
      if (p.getInt("ds_code", -1) == code) return;
      android.content.SharedPreferences.Editor ed = p.edit();
      int n = 0;
      for (String k : new ArrayList<>(p.getAll().keySet()))
        if (k.startsWith("ds_") || k.startsWith("dsn_") || k.startsWith("dsa_") || k.startsWith("rng_")) { ed.remove(k); n++; }
      ed.putInt("ds_code", code).apply();
      try { ReportLog.note("source marks cleared for versionCode " + code + " (" + n + ")"); } catch (Throwable ignored) { }
    } catch (Throwable t) { }
  }
  static String when(long at) {
    java.util.Calendar k = java.util.Calendar.getInstance();
    k.setTimeInMillis(at);
    return String.format(java.util.Locale.US, "%02d:%02d", k.get(java.util.Calendar.HOUR_OF_DAY), k.get(java.util.Calendar.MINUTE));
  }
  /** Prepared players (a second player holding the next channel) are allowed on this box until one kills a channel. */
  static boolean preparedOk(Context c) { return sp(c).getInt("prepared_ok", 1) == 1; }
  static void setPreparedOk(Context c, boolean ok) { sp(c).edit().putInt("prepared_ok", ok ? 1 : 0).apply(); }
  static boolean warmAllowed(Context c, String host) { return host != null && host.length() > 0 && sp(c).getInt("warm_" + host, 0) == 1; }
  static void setWarmAllowed(Context c, String host, boolean ok) {
    if (host == null || host.length() == 0) return;
    sp(c).edit().putInt("warm_" + host, ok ? 1 : 0).apply();
  }

  static long pos(Context c, String key) { return sp(c).getLong("pos_" + key, 0); }
  static void setPos(Context c, String key, long p) { sp(c).edit().putLong("pos_" + key, p).apply(); }
  static boolean watched(Context c, String key) { return sp(c).getBoolean("wat_" + key, false); }
  static void setWatched(Context c, String key) { sp(c).edit().putBoolean("wat_" + key, true).apply(); }
  static String nextEpKey(Item it) { return "next_ep_" + key(it); }
  static void saveNextEp(Context c, Item finished, Item next) {
    SharedPreferences.Editor ed = sp(c).edit();
    if (next != null && finished.acct.equals(next.acct) && finished.sid.equals(next.sid)) {
      try { ed.putString(nextEpKey(finished), toJson(next).put("sn", next.sn).put("en", next.en).toString()); }
      catch (JSONException e) { ed.remove(nextEpKey(finished)); }
    } else ed.remove(nextEpKey(finished));
    ed.apply();
  }
  static Item resumeNext(Context c, Item finished) {
    try {
      Item it = historyItem(new JSONObject(sp(c).getString(nextEpKey(finished), "")));
      if (!"ep".equals(it.kind) || !finished.acct.equals(it.acct) || !finished.sid.equals(it.sid)
          || it.id.isEmpty() || it.id.equals(finished.id) || it.en <= 0) return null;
      it.continueNext = true;
      return it;
    } catch (JSONException e) { return null; }
  }
  static Item historyItem(JSONObject o) {
    Item it = new Item();
    it.acct = o.optString("acct"); it.kind = o.optString("kind"); it.id = o.optString("id"); it.ext = o.optString("ext");
    it.url = o.optString("url"); it.name = o.optString("name"); it.sid = o.optString("sid"); it.sname = o.optString("sname"); it.img = o.optString("img");
    it.sn = o.optInt("sn", -1); it.en = o.optInt("en", -1);
    if ("ep".equals(it.kind) && (it.sn < 0 || it.en <= 0)) {
      java.util.regex.Matcher m = java.util.regex.Pattern.compile("^S([0-9]+) E([0-9]+)(?:\\s|$)").matcher(it.name);
      if (m.find()) { it.sn = Api.num(m.group(1)); it.en = Api.num(m.group(2)); }
    }
    return it;
  }
  static long dur(Context c, String key) { return sp(c).getLong("dur_" + key, 0); }
  static void setDur(Context c, String key, long d) { sp(c).edit().putLong("dur_" + key, d).apply(); }
  static String lastEp(Context c, String acct, String sid) { return sp(c).getString("last_" + acct + "_" + sid, ""); }
  static void setLastEp(Context c, Item it) { if (it.kind.equals("ep") && it.sid.length() > 0) sp(c).edit().putString("last_" + it.acct + "_" + it.sid, it.id).apply(); }

  // Favorites (live, movies, series), newest first
  static JSONObject toJson(Item it) throws JSONException {
    JSONObject o = new JSONObject();
    o.put("k", key(it)); o.put("acct", it.acct); o.put("kind", it.kind); o.put("id", it.id); o.put("ext", it.ext);
    o.put("url", it.url); o.put("name", it.name); o.put("sid", it.sid); o.put("sname", it.sname); o.put("img", it.img);
    return o;
  }
  static boolean isFav(Context c, Item it) {
    try { JSONArray a = new JSONArray(sp(c).getString("favs", "[]")); String k = key(it); for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("k").equals(k)) return true; } catch (Exception e) { }
    return false;
  }
  static boolean toggleFav(Context c, Item it) {
    boolean was = isFav(c, it);
    try {
      JSONArray a = new JSONArray(sp(c).getString("favs", "[]")), n = new JSONArray();
      String k = key(it);
      if (!was) n.put(toJson(it));
      for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).optString("k").equals(k)) n.put(a.getJSONObject(i));
      sp(c).edit().putString("favs", n.toString()).apply();
    } catch (Exception e) { }
    return !was;
  }
  // Same cache rule as liveHist: the stored string plus the account count is the key, so a changed list is parsed
  // once and a switch reads the parsed copy.
  private static final Map<String, List<Item>> favCache = new HashMap<>();
  private static final Map<String, String> favKey = new HashMap<>();
  static synchronized List<Item> favs(Context c, String kind) {
    List<Item> l = new ArrayList<>();
    Set<String> live = new HashSet<>();
    for (Account a : accounts(c)) live.add(a.id);
    String fvRaw = sp(c).getString("favs", "[]");
    String fvK = (fvRaw == null ? "[]" : fvRaw) + "|" + live.size();
    List<Item> fvHit = favCache.get(kind);
    if (fvHit != null && fvK.equals(favKey.get(kind))) return copies(fvHit);
    try {
      JSONArray a = new JSONArray(fvRaw == null ? "[]" : fvRaw);
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        if (!o.optString("kind").equals(kind)) continue;
        Item it = new Item();
        it.acct = o.optString("acct"); it.kind = kind; it.id = o.optString("id"); it.ext = o.optString("ext");
        it.url = o.optString("url"); it.name = o.optString("name"); it.sid = o.optString("sid"); it.sname = o.optString("sname"); it.img = o.optString("img");
        if (live.contains(it.acct)) l.add(it);
      }
    } catch (Exception e) { }
    favCache.put(kind, l); favKey.put(kind, fvK);
    return copies(l);
  }

  // The account list, including passwords, is stored sealed with a keystore key ("acctsv"). A build that had not
  // encrypted it yet left a plain "accts" entry behind: it is read once, encrypted, and then removed, and the
  // removal only happens after the sealed copy is written, so no update can lose an account.
  // The sealed blob is the whole input to this method, so it is also the cache key: while the blob is unchanged the
  // list is the same, and decrypting and parsing it again only costs the screen that calls it several times per
  // filter pass. saveAccounts drops the copy, so a changed list is never served from it.
  private static String acctBlob;
  private static List<Account> acctList;

  private static List<Item> copies(List<Item> source) {
    List<Item> out=new ArrayList<>(source.size());for(Item a:source)out.add(a.copy());return out;
  }
  static List<Account> accounts(Context c) {
    List<Account> source=accountsUnordered(c);
    String raw=sp(c).getString("accountOrder", "");
    if(raw.isEmpty() || source.size()<2) return source;
    try {
      JSONArray ids=new JSONArray(raw); java.util.LinkedHashMap<String,Account> byId=new java.util.LinkedHashMap<>();
      for(Account a:source)byId.put(a.id,a);
      List<Account> ordered=new ArrayList<>(source.size());
      for(int i=0;i<ids.length();i++){Account a=byId.remove(ids.optString(i));if(a!=null)ordered.add(a);}
      ordered.addAll(byId.values()); return ordered;
    } catch(JSONException e){return source;}
  }
  static boolean moveAccount(Context c, String id, int by) {
    List<Account> all=accounts(c); int from=-1;
    for(int i=0;i<all.size();i++)if(all.get(i).id.equals(id)){from=i;break;}
    int to=from+by;if(from<0||to<0||to>=all.size())return false;
    java.util.Collections.swap(all,from,to);
    JSONArray list=new JSONArray();for(Account a:all)list.put(a.id);
    SharedPreferences prefs=sp(c);
    prefs.edit().putString("accountOrder",list.toString()).putLong("accountOrderRevision",prefs.getLong("accountOrderRevision",0)+1).apply();
    return true;
  }
  static long accountOrderRevision(Context c){return sp(c).getLong("accountOrderRevision",0);}
  static synchronized List<Account> accountsUnordered(Context c) {
    List<Account> l = new ArrayList<>();
    boolean plain = false;
    try {
      String json = null;
      String blob = sp(c).getString("acctsv", "");
      if (blob == null) blob = "";
      if (blob.length() > 0) {
        if (blob.equals(acctBlob) && acctList != null) return new ArrayList<>(acctList);
        json = Vault.open(blob);
      }
      if (json == null) {
        String p = sp(c).getString("accts", "");
        if (p != null && p.length() > 0) {
          if (p.equals(acctBlob) && acctList != null) return new ArrayList<>(acctList);
          json = p; plain = true;
        }
      }
      if (json == null || json.length() == 0) return l;
      JSONArray a = new JSONArray(json);
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        Account x = new Account();
        x.id = o.optString("id"); x.name = o.optString("name"); x.mode = o.optString("mode", "xtream");
        x.server = o.optString("server"); x.user = o.optString("user"); x.pass = o.optString("pass"); x.m3u = o.optString("m3u");
        x.pin = o.optString("pin"); x.group = o.optString("group");
        l.add(x);
      }
      if (plain && !l.isEmpty()) {
        String sealed = Vault.seal(json);
        if (sealed != null) {
          sp(c).edit().putString("acctsv", sealed).remove("accts").apply();
          acctBlob = sealed;
        } else acctBlob = json;
        acctList = l;
      } else { acctBlob = blob; acctList = l; }
    } catch (Exception e) { }
    return l;
  }
  static long accountRevision(Context c) { return sp(c).getLong("accountsRevision", 0); }
  static synchronized void saveAccounts(Context c, List<Account> l) {
    acctBlob = null; acctList = null;   // the list changed: the next read decrypts and parses again
    JSONArray a = new JSONArray();
    try {
      for (Account x : l) {
        JSONObject o = new JSONObject();
        o.put("id", x.id); o.put("name", x.name); o.put("mode", x.mode); o.put("server", x.server);
        o.put("user", x.user); o.put("pass", x.pass); o.put("m3u", x.m3u); o.put("pin", x.pin == null ? "" : x.pin);
        o.put("group", x.group == null ? "" : x.group);
        a.put(o);
      }
    } catch (Exception e) { }
    String json = a.toString();
    String sealed = Vault.seal(json);
    android.content.SharedPreferences.Editor e2 = sp(c).edit().putLong("accountsRevision", accountRevision(c) + 1);
    if (sealed != null) e2.putString("acctsv", sealed).remove("accts");
    // no keystore on this device: keep the old storage rather than lose them. The sealed blob is removed in the same
    // commit, because the read path prefers it: leaving it would hand back the list as it was before this save.
    else e2.putString("accts", json).remove("acctsv");
    e2.apply();
  }
  // Last known panel state per account, written whenever a login is checked. Nothing here is a password.
  static void setAcctInfo(Context c, String id, long exp, String status, int cons, int max) {
    if (c == null || id == null || id.length() == 0) return;
    sp(c).edit().putLong("aexp_" + id, exp).putString("astat_" + id, status == null ? "" : status)
        .putInt("acons_" + id, cons).putInt("amax_" + id, max).putLong("aexpat_" + id, System.currentTimeMillis()).apply();
  }
  static long acctExp(Context c, String id) { return sp(c).getLong("aexp_" + id, -1); }
  static String acctStatus(Context c, String id) { return sp(c).getString("astat_" + id, ""); }
  static int acctCons(Context c, String id) { return sp(c).getInt("acons_" + id, -1); }
  static int acctMax(Context c, String id) { return sp(c).getInt("amax_" + id, -1); }
  static long acctChecked(Context c, String id) { return sp(c).getLong("aexpat_" + id, 0); }
  static Account byId(Context c, String id) { for (Account a : accounts(c)) if (a.id.equals(id)) return a; return null; }
  static String activeId(Context c) { return sp(c).getString("active", ""); }
  static void setActive(Context c, String id) { sp(c).edit().putString("active", id).apply(); }
  // The name an account is shown under. The group it belongs to is its identity; the name is what the list prints, so
  // a second account on the same server becomes "U2", the third "U3", and the first keeps "U". A name already in use
  // is never handed out twice.
  static String uniqueName(Context c, String wanted) {
    String base = wanted == null ? "" : wanted.trim();
    if (base.length() == 0) return base;
    java.util.Set<String> used = new java.util.HashSet<>();
    for (Account a : accounts(c)) used.add(a.name == null ? "" : a.name.trim().toLowerCase(java.util.Locale.US));
    if (!used.contains(base.toLowerCase(java.util.Locale.US))) return base;
    for (int n = 2; n < 1000; n++) {
      String cand = base + n;
      if (!used.contains(cand.toLowerCase(java.util.Locale.US))) return cand;
    }
    return base + System.currentTimeMillis();
  }

  static void addAccount(Context c, Account a) {
    List<Account> l = accounts(c); l.add(a); saveAccounts(c, l); setActive(c, a.id);
  }
  static void removeAccount(Context c, String id) {
    List<Account> l = accounts(c);
    for (Iterator<Account> it = l.iterator(); it.hasNext();) if (it.next().id.equals(id)) it.remove();
    saveAccounts(c, l);
    Api.clearCache(c, id);
    if (activeId(c).equals(id)) setActive(c, l.isEmpty() ? "" : (l.size() > 1 ? ALL : l.get(0).id));
  }
  // accounts the current selection covers
  static List<Account> selected(Context c) {
    List<Account> all = accounts(c);
    String a = activeId(c);
    if (a.equals(ALL)) return all;
    List<Account> r = new ArrayList<>();
    for (Account x : all) if (x.id.equals(a)) r.add(x);
    if (r.isEmpty() && !all.isEmpty()) r.add(all.get(0));
    return r;
  }
  static String activeLabel(Context c) {
    if (activeId(c).equals(ALL)) return "All accounts";
    List<Account> s = selected(c);
    return s.isEmpty() ? "No account" : s.get(0).name;
  }

  static String base(Account a) {
    // The address he saved for this account, in the form a request uses. It is what the account screen shows as his
    // own address, and it is never rewritten: no probe, refresh or failover writes a different address back into a
    // saved account, so a login is not re-homed on disk. Which address a request is actually sent to is decided in
    // Servers.basesFor and Api.authBases, and there the addresses of the server its name matches can come first;
    // Api.authBases also refuses an http address for an account saved on https.
    String s = a.server.trim();
    if (s.length() == 0) return "";
    if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://" + s;
    while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
    return s;
  }
  static String enc(String s) { try { return java.net.URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }
  // The live buffer he picked, in seconds; 0 means automatic.
  static int bufSec(Context c) { return Math.max(0, Math.min(100, sp(c).getInt("bufsec", 0))); }
  static void setBufSec(Context c, int s) { sp(c).edit().putInt("bufsec", Math.max(0, Math.min(100, s))).apply(); }

  static String[] urls(Context c, Item it) {
    if (it.url.length() > 0) return new String[]{it.url};
    Account a = byId(c, it.acct);
    if (a == null) return new String[]{"http://invalid.local/"};
    String b = base(a), u = enc(a.user), p = enc(a.pass);
    if (it.kind.equals("live")) {
      String hls = b + "/live/" + u + "/" + p + "/" + it.id + ".m3u8", ts = b + "/live/" + u + "/" + p + "/" + it.id + ".ts";
      // The form that worked for THIS channel goes first. The host's habit, set in the player, is only the guess for
      // a channel he has never opened: one channel on a panel can be HLS only while the rest of it is ts only.
      // .ts first by default: that is the form the built-in player plays best, and he uses the built-in player for
      // live. A channel that proved the other way round (f == 1) keeps HLS first, so nothing that plays today stops.
      int f = sp(c).getInt("lfmt_" + baseKey(it), 2);
      return f == 1 ? new String[]{hls, ts} : new String[]{ts, hls};
    }
    String e = it.ext.length() > 0 ? it.ext : "mp4";
    String stem = b + (it.kind.equals("movie") ? "/movie/" : "/series/") + u + "/" + p + "/" + it.id + ".";
    String own = stem + e, hls = stem + "m3u8", alt = stem + (e.equalsIgnoreCase("mp4") ? "mkv" : "mp4");
    // The container the panel listed first, then the HLS transcode, then the other common container: three attempts
    // at most, and whichever one actually played is remembered for this item and goes first next time.
    java.util.List<String> c2 = new java.util.ArrayList<>();
    int vf = sp(c).getInt("vfmt_" + baseKey(it), 0);
    if (vf == 2) c2.add(hls); else if (vf == 3) c2.add(stem + "mp4"); else if (vf == 4) c2.add(stem + "mkv");
    for (String x : new String[]{own, hls, alt}) if (!c2.contains(x)) c2.add(x);
    while (c2.size() > 3) c2.remove(c2.size() - 1);
    return c2.toArray(new String[0]);
  }

  // ---------------------------------------------------------------- per-tab clear
  // History and favourites are stored as one JSON array each, with a "kind" on every entry, and the live history has
  // its own array ("lhist"). So a per-tab clear is a filter, not a split: the other tabs' entries are copied over
  // untouched and only the entries of the tab being cleared are dropped. Nothing is migrated, and a clear on one tab
  // can never touch another.
  static String kindOfTab(int tab) { return tab == 0 ? "live" : tab == 1 ? "movie" : "ep"; }
  static boolean kindInTab(String kind, int tab) {
    if (tab == 0) return "live".equals(kind);
    if (tab == 1) return "movie".equals(kind);
    return "ep".equals(kind) || "series".equals(kind);
  }
  static int histCount(Context c, int tab) {
    if (tab == 0) { try { return new JSONArray(sp(c).getString("lhist", "[]")).length(); } catch (Exception e) { return 0; } }
    int n = 0;
    try {
      JSONArray a = new JSONArray(sp(c).getString("hist", "[]"));
      for (int i = 0; i < a.length(); i++) if (kindInTab(a.getJSONObject(i).optString("kind"), tab)) n++;
    } catch (Exception e) { }
    return n;
  }
  static int favCount(Context c, int tab) {
    int n = 0;
    try {
      JSONArray a = new JSONArray(sp(c).getString("favs", "[]"));
      for (int i = 0; i < a.length(); i++) if (kindInTab(a.getJSONObject(i).optString("kind"), tab)) n++;
    } catch (Exception e) { }
    return n;
  }
  static void clearHist(Context c, int tab) {
    try {
      if (tab == 0) { sp(c).edit().putString("lhist", "[]").apply(); return; }
      JSONArray a = new JSONArray(sp(c).getString("hist", "[]")), keep = new JSONArray();
      for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); if (!kindInTab(o.optString("kind"), tab)) keep.put(o); }
      sp(c).edit().putString("hist", keep.toString()).apply();
    } catch (Exception e) { }
  }
  // A section's clear takes that section's saved playback positions with it, as he asked. Positions are keyed
  // "pos_<acct>_<kind>_<url>_<id>", so the kind is in the key and the same "_kind_" test clearHistory uses finds
  // them without needing the item list.
  static void clearPositions(Context c, int tab) {
    String kind = kindOfTab(tab);
    SharedPreferences p = sp(c);
    SharedPreferences.Editor ed = p.edit();
    for (String k : new ArrayList<>(p.getAll().keySet())) {
      if (!(k.startsWith("pos_") || k.startsWith("dur_") || k.startsWith("wat_") || k.startsWith("tit_"))) continue;
      boolean hit = tab == 0 ? k.contains("_live_") : tab == 1 ? k.contains("_movie_") : k.contains("_ep_");
      if (hit) ed.remove(k);
    }
    ed.apply();
  }
  static void clearFavs(Context c, int tab) {
    try {
      JSONArray a = new JSONArray(sp(c).getString("favs", "[]")), keep = new JSONArray();
      for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); if (!kindInTab(o.optString("kind"), tab)) keep.put(o); }
      sp(c).edit().putString("favs", keep.toString()).apply();
    } catch (Exception e) { }
  }
  // ---- playback choices he makes himself (Smarters report, items 1, 3 and 4)
  // Video decoder: 0 automatic, 1 hardware, 2 software. The stored value is the default; a channel can carry its own
  // note and that wins, so changing one channel never changes the rest.
  static int vdecDefault(Context c) { int v = sp(c).getInt("vmode", 0); return v < 0 || v > 2 ? 0 : v; }
  static void setVdecDefault(Context c, int v) { sp(c).edit().putInt("vmode", Math.max(0, Math.min(2, v))).apply(); }
  static int vdecFor(Context c, Item it) {
    if (it == null) return vdecDefault(c);
    int v = sp(c).getInt("vdec_" + key(it), -1);
    return v < 0 || v > 2 ? vdecDefault(c) : v;
  }
  static void setVdecFor(Context c, Item it, int v) { if (it == null) return; sp(c).edit().putInt("vdec_" + key(it), Math.max(0, Math.min(2, v))).apply(); }
  // Player per content type: -1 automatic, 0 built-in, 1 ExoPlayer. Beats the automatic default, loses to a choice
  // made for one channel or one server, so a section-wide choice can never override a channel that was fixed by hand.
  static String typeKey(String kind) {
    if ("live".equals(kind)) return "live";
    if ("movie".equals(kind)) return "movie";
    if ("quran".equals(kind)) return "quran";
    return "series";
  }
  static int engineType(Context c, Item it) {
    if (it == null) return -1;
    // Only a value written with a stamp counts, and only the Player menu writes one. A per-type value left by an older
    // build was written by the app itself, so it is ignored rather than deleted: his data stays, and the content-type
    // default decides until he picks a player by hand on this build.
    String k = "engtype_" + typeKey(it.kind);
    if (!sp(c).getBoolean("engw_" + typeKey(it.kind), false)) return -1;
    int v = sp(c).getInt(k, -1);
    return v == 0 || v == 1 ? v : -1;
  }
  // 1.1.149: engtype_ was written by the app itself whenever a stream played, so a value left behind by an old default
  // is indistinguishable from a choice he made by hand. Once, on the first run after the upgrade, the per-type choices
  // are cleared so the content-type default applies again. His global choice ("engine") is untouched.
  static void migrateEngineChoices(Context c) {
    // Deliberately does NOT delete anything: a per-type value from an older build is ignored by the stamp above, which
    // is enough to stop it deciding, and clearing it would throw away state he might have set himself. Only the marker
    // that records the change is written.
    try {
      android.content.SharedPreferences p = sp(c);
      if (p.getBoolean("eng_choice_v2", false)) return;
      p.edit().putBoolean("eng_choice_v2", true).apply();
    } catch (Throwable t) { }
  }
  static void setEngineType(Context c, String kind, int code) {
    // A stamped value is one he chose on this build; the stamp is what makes it his choice rather than an old default.
    sp(c).edit().putInt("engtype_" + typeKey(kind), code).putBoolean("engw_" + typeKey(kind), true).apply();
  }
  static void clearEngineType(Context c, String kind) { sp(c).edit().remove("engtype_" + typeKey(kind)).apply(); }
  // Live buffer as much as the box allows, next to the buffer size setting.
  // List type for the live list: -1 auto (the per-channel and per-host memory decides), 0 TS first, 1 M3U first.
  // Every container the List control offers, in the order it offers them, with the suffix the live list matches a URL
  // against. Auto is not in this table: it is -1, the memory the app already keeps.
  static final String[][] FORMS = {
      {"TS", ".ts"}, {"M3U8", ".m3u8"}, {"MP4", ".mp4"}, {"MKV", ".mkv"}, {"M4V", ".m4v"},
      {"MOV", ".mov"}, {"FLV", ".flv"}, {"AVI", ".avi"}, {"WEBM", ".webm"}, {"M2TS", ".m2ts"}};
  static int listForm(Context c) { int v = sp(c).getInt("listform", -1); return v < -1 || v >= FORMS.length ? -1 : v; }
  static void setListForm(Context c, int v) {
    sp(c).edit().putInt("listform", v < 0 ? -1 : Math.min(FORMS.length - 1, v)).apply();
  }
  static boolean bufInfinite(Context c) { return sp(c).getBoolean("bufinf", false); }
  // Level match across channels: on unless he turns it off. One switch for both players.
  static boolean normOn(Context c) { return sp(c).getBoolean("norm", true); }
  static void setNormOn(Context c, boolean on) { sp(c).edit().putBoolean("norm", on).apply(); }
  static void setBufInfinite(Context c, boolean on) { sp(c).edit().putBoolean("bufinf", on).apply(); }
  // Freshness: when this account and section were last really brought in.
  static long lastUpdated(Context c, String acct, String type) { return sp(c).getLong("upd_" + acct + "_" + type, 0); }
  // Order of the list: 0 the server's order, 1 A-Z, 2 Z-A, 3 channel number, 4 newest first.
  static int sortMode(Context c, int tab) { int v = sp(c).getInt("sort_" + tab, 0); return v < 0 || v > 4 ? 0 : v; }
  static void setSortMode(Context c, int tab, int v) { sp(c).edit().putInt("sort_" + tab, Math.max(0, Math.min(4, v))).apply(); }
  static final String[] SORTS = {"Default", "A to Z", "Z to A", "Channel number", "Newest first"};
  static Context ctx;   // application context, set by each activity (needed so key() can check the stored title)
  static void init(Context c) {
    ctx = c.getApplicationContext();
    // A new versionCode starts with no source marks: a disable recorded by the build he just replaced must not cost
    // the first channel he opens after installing.
    sweepSourceMarks(c);
  }
  // host:port of a URL, without the scheme, the path or a trailing slash: what an account is called when its name is left empty
  static String host(String url) {
    String s = url == null ? "" : url.trim();
    int i = s.indexOf("://"); if (i >= 0) s = s.substring(i + 3);
    int j = s.indexOf('/'); if (j >= 0) s = s.substring(0, j);
    int q = s.indexOf('?'); if (q >= 0) s = s.substring(0, q);
    while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
    return s;
  }
  // name used only when an imported file carries no name at all: the host it points at (or the playlist's file name)
  static String autoName(Account a, String localHint) {
    if (a.mode.equals("m3u")) {
      if (a.m3u.equals("local")) return localHint != null && localHint.length() > 0 ? localHint : "M3U playlist";
      String h = host(a.m3u);
      return h.length() > 0 ? h : "M3U playlist";
    }
    String h = host(a.server);
    return h.length() > 0 ? h : "Account";
  }
  // true when another account already carries this name; the comparison ignores case and surrounding spaces,
  // and the account being edited does not count against itself
  static boolean nameTaken(Context c, String name, String exceptId) {
    String n = name == null ? "" : name.trim();
    if (n.length() == 0) return false;
    for (Account a : accounts(c)) {
      if (exceptId != null && a.id.equals(exceptId)) continue;
      if (a.name.trim().equalsIgnoreCase(n)) return true;
    }
    return false;
  }
  static String titleOf(Item it) { return it.sname.length() > 0 ? it.sname + " " + it.name : it.name; }
  static String baseKey(Item it) { return HistLogic.baseKey(it.acct, it.kind, it.url, it.id); }
  // after a server change the same stream id can be a different title: then the old history is NOT applied (fresh key)
  // ---- what a channel remembers, keyed so an address change cannot erase it --------------------------------------
  /**
   * The key a channel keeps its player, its stream form and its player name under: the account, the group of his list
   * it belongs to, then the item's kind and id. Not the URL and not the host, so when fastest-address moves the
   * catalogue to another address the channel still finds what worked on it.
   */
  static String playKey(Context c, Item it) {
    if (it == null) return "";
    String grp = groupOf(c, it.acct);
    return "p|" + (it.acct == null ? "" : it.acct) + "|" + grp + "|" + it.kind + "|" + it.id;
  }
  /** The group of his list this account's name matches, or empty when it matches none. */
  static String groupOf(Context c, String acct) {
    try {
      Account a = acct == null || acct.length() == 0 ? null : byId(c, acct);
      if (a == null) return "";
      Servers.Server s = Servers.forAccount(a);
      return s == null ? "" : s.name;
    } catch (Throwable t) { return ""; }
  }
  /** The player that last drew for this channel, whatever host it was on. The old URL-keyed value is read once and
   *  carried over, so an upgrade keeps every channel he has already set. */
  static int playEngine(Context c, Item it) {
    if (it == null) return -1;
    String k = "eng2_" + playKey(c, it);
    int v = sp(c).getInt(k, -1);
    if (v == 0 || v == 1) return v;
    int old = sp(c).getInt("eng_" + key(it), -1);
    if (old == 0 || old == 1) { sp(c).edit().putInt(k, old).apply(); return old; }
    return -1;
  }
  /**
   * The volume boost he set on a quiet channel, in dB, kept for that item so it opens at his level next time. This is the
   * only per-item audio value, and it is deliberately separate from the engine, the decoder and the buffer: storing or
   * reading it touches nothing those three read. Zero means nothing is stored, which is exactly how a channel behaved
   * before this existed.
   */
  static int boostDb(Context c, Item it) {
    if (it == null) return 0;
    int v = sp(c).getInt("boost_" + playKey(c, it), 0);
    return v < 0 || v > 10 ? 0 : v;
  }
  static void setBoostDb(Context c, Item it, int db) {
    if (it == null) return;
    int v = Math.max(0, Math.min(10, db));
    String k = "boost_" + playKey(c, it);
    if (v == 0) sp(c).edit().remove(k).apply();     // back to "as it comes": no entry at all, not a stored zero
    else sp(c).edit().putInt(k, v).apply();
  }
  static void setPlayEngine(Context c, Item it, int code) {
    if (it == null || (code != 0 && code != 1)) return;
    sp(c).edit().putInt("eng2_" + playKey(c, it), code).apply();
  }
  static void forgetPlayEngine(Context c, Item it) {
    if (it == null) return;
    sp(c).edit().remove("eng2_" + playKey(c, it)).remove("eng_" + key(it)).apply();
  }
  /** The first-frame time this channel last measured on this engine, or -1 when it never has. */
  static int firstFrame(Context c, Item it, int code) {
    if (it == null) return -1;
    return sp(c).getInt("ff2_" + playKey(c, it) + "|" + code, -1);
  }
  /** The best first-frame time this channel has ever measured on this engine, or -1. */
  static int bestFirstFrame(Context c, Item it, int code) {
    if (it == null) return -1;
    return sp(c).getInt("fb2_" + playKey(c, it) + "|" + code, -1);
  }
  static void setFirstFrame(Context c, Item it, int code, int ms) {
    if (it == null || ms < 0) return;
    String k = "ff2_" + playKey(c, it) + "|" + code, b = "fb2_" + playKey(c, it) + "|" + code;
    android.content.SharedPreferences.Editor e = sp(c).edit().putInt(k, ms);
    int best = sp(c).getInt(b, -1);
    if (best < 0 || ms < best) e.putInt(b, ms);
    e.apply();
  }
  /** One line per engine: the last and the best start measured for this channel, for the player's own readout. */
  static String timingLine(Context c, Item it, int code, String name) {
    int last = firstFrame(c, it, code), best = bestFirstFrame(c, it, code);
    if (last < 0) return name + ": not measured yet";
    String b = best < 0 ? "" : String.format(java.util.Locale.US, ", best %.1f s", best / 1000f);
    return name + ": " + String.format(java.util.Locale.US, "%.1f s last", last / 1000f) + b;
  }

  static String key(Item it) {
    String b = baseKey(it);
    if (ctx == null || it.kind.equals("live") || it.name.length() == 0) return b;
    String st = sp(ctx).getString("tit_" + b, null);
    return HistLogic.effectiveKey(b, st, titleOf(it));
  }
  static void rememberTitle(Context c, Item it) {
    if (it.kind.equals("live") || it.name.length() == 0) return;
    String b = baseKey(it);
    if (sp(c).getString("tit_" + b, null) == null) sp(c).edit().putString("tit_" + b, HistLogic.norm(titleOf(it))).apply();
  }
  // clear watch history for one section: "live", "movie", "ep" (series) or "all". Never touches favorites, accounts or settings.
  static int clearHistory(Context c, String kind) {
    SharedPreferences p = sp(c);
    SharedPreferences.Editor ed = p.edit();
    int n = 0;
    for (String k : new ArrayList<>(p.getAll().keySet())) {
      boolean hit = false;
      if (k.startsWith("pos_") || k.startsWith("dur_") || k.startsWith("wat_") || k.startsWith("tit_") || k.startsWith("last_")) {
        hit = kind.equals("all") || k.contains("_" + kind + "_") || (kind.equals("ep") && k.startsWith("last_"));
      } else if (k.startsWith("dead_")) hit = kind.equals("live") || kind.equals("all");
      if (hit) { ed.remove(k); n++; }
    }
    try {
      JSONArray a = new JSONArray(p.getString("hist", "[]")), keep = new JSONArray();
      for (int i = 0; i < a.length(); i++) { String kd = a.getJSONObject(i).optString("kind"); if (!(kind.equals("all") || kd.equals(kind))) keep.put(a.getJSONObject(i)); else n++; }
      ed.putString("hist", keep.toString());
    } catch (Exception e) { }
    if (kind.equals("live") || kind.equals("all")) {   // the live history list goes with it
      try { n += new JSONArray(p.getString("lhist", "[]")).length(); } catch (Exception e) { }
      ed.remove("lhist");
    }
    ed.apply();
    deadChanged();   // clearHistory removes dead_ marks too
    return n;
  }
  // Remove items from the Continue list. A series row clears the whole series (every episode listed in history, plus its last-episode pointer).
  // Favorites, accounts and settings are not touched. Returns the number of history entries removed.
  static int removeHistory(Context c, List<Item> items) {
    Set<String> ks = new HashSet<>(), series = new HashSet<>();
    for (Item it : items) { if (it.kind.equals("ep") && it.sid.length() > 0) series.add(it.acct + "|" + it.sid); else ks.add(key(it)); }
    SharedPreferences.Editor ed = sp(c).edit();
    int n = 0;
    try {
      JSONArray a = new JSONArray(sp(c).getString("hist", "[]")), keep = new JSONArray();
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        String k = o.optString("k");
        boolean ep = o.optString("kind").equals("ep") && o.optString("sid").length() > 0;
        boolean hit = ep ? series.contains(o.optString("acct") + "|" + o.optString("sid")) : ks.contains(k);
        if (hit) { wipe(ed, k); if (ep) ed.remove("last_" + o.optString("acct") + "_" + o.optString("sid")); ks.remove(k); n++; } else keep.put(o);
      }
      ed.putString("hist", keep.toString());
      // live rows also come out of the live history list
      JSONArray lh = new JSONArray(sp(c).getString("lhist", "[]")), lk = new JSONArray();
      for (int i = 0; i < lh.length(); i++) { JSONObject o2 = lh.getJSONObject(i); if (ks.contains(o2.optString("k"))) n++; else lk.put(o2); }
      if (lh.length() > lk.length()) ed.putString("lhist", lk.toString());
    } catch (Exception e) { }
    for (String k : ks) wipe(ed, k);   // a movie that has a position but no list entry
    ed.apply();
    return n;
  }
  private static void wipe(SharedPreferences.Editor ed, String k) {
    String b = k.indexOf('~') > 0 ? k.substring(0, k.indexOf('~')) : k;
    ed.remove("pos_" + k).remove("dur_" + k).remove("wat_" + k).remove("tit_" + b);
  }
  // dead live channels (failed after all retries): zapping skips them
  // The dead-channel marks are read once and kept in a set. Every list row asked the preference store for its own
  // mark, which is a key build and a lookup per row on every bind.
  private static java.util.HashSet<String> deadKeys;
  private static synchronized java.util.HashSet<String> deadSet(Context c) {
    java.util.HashSet<String> d = deadKeys;
    if (d == null) {
      d = new java.util.HashSet<>();
      for (String k : sp(c).getAll().keySet()) if (k.startsWith("dead_")) d.add(k.substring(5));
      deadKeys = d;
    }
    return d;
  }
  static void deadChanged() { synchronized (Store.class) { deadKeys = null; } }
  // a copy of the dead marks, for the screen to compare against what it had before he went to the player
  static java.util.Set<String> deadMarks(Context c) { synchronized (Store.class) { return new java.util.HashSet<>(deadSet(c)); } }
  // ---- a live channel that has already stalled here starts with a deeper cushion ------------------------------
  // Keyed like everything else per channel - account, kind, url and id - so it follows the channel and not the
  // address alone. The value is how many clean starts it still owes before the extra cushion is dropped.
  static final int SLOW_CLEAN_STARTS = 2;
  static int slowStarts(Context c, Item it) {
    try { return it == null ? 0 : sp(c).getInt("slow_" + baseKey(it), 0); } catch (Throwable t) { return 0; }
  }
  static void markSlow(Context c, Item it) {
    try { if (it != null) sp(c).edit().putInt("slow_" + baseKey(it), SLOW_CLEAN_STARTS).apply(); } catch (Throwable t) { }
  }
  // It forgets: one clean start at a time, and when the count runs out the mark is gone and the channel starts short
  // again. Without this every channel that ever hiccuped would keep a deep cushion for good.
  static void cleanStart(Context c, Item it) {
    try {
      if (it == null) return;
      int n = slowStarts(c, it);
      if (n <= 0) return;
      if (n <= 1) sp(c).edit().remove("slow_" + baseKey(it)).apply();
      else sp(c).edit().putInt("slow_" + baseKey(it), n - 1).apply();
    } catch (Throwable t) { }
  }
  static synchronized boolean isDead(Context c, Item it) { return it.kind.equals("live") && deadSet(c).contains(baseKey(it)); }
  static synchronized void setDead(Context c, Item it, boolean d) {
    if (!it.kind.equals("live")) return;
    String k = baseKey(it);
    if (d) { if (deadSet(c).contains(k)) return; sp(c).edit().putBoolean("dead_" + k, true).apply(); deadSet(c).add(k); }
    else { if (!deadSet(c).contains(k)) return; sp(c).edit().remove("dead_" + k).apply(); deadSet(c).remove(k); }
  }
  static synchronized int clearDead(Context c) { deadChanged(); SharedPreferences.Editor ed = sp(c).edit(); int n = 0; for (String k : new ArrayList<>(sp(c).getAll().keySet())) if (k.startsWith("dead_")) { ed.remove(k); n++; } ed.apply(); return n; }
  static int deadCount(Context c) { return deadSet(c).size(); }
  // hidden categories: stored as "tab|category name" lines
  // The hidden set is a split of one stored string; the string is the key, so the split happens once per change.
  private static String hidKey; private static final Map<Integer, Set<String>> hidCache = new HashMap<>();
  static Set<String> hidden(Context c, int tab) {
    String raw = sp(c).getString("hidcats", "");
    if (raw == null) raw = "";
    if (!raw.equals(hidKey)) { hidCache.clear(); hidKey = raw; }
    Set<String> hit = hidCache.get(tab);
    if (hit != null) return new HashSet<>(hit);
    Set<String> r = new HashSet<>();
    for (String l : raw.split("\n")) if (l.startsWith(tab + "|")) r.add(l.substring(l.indexOf('|') + 1));
    hidCache.put(tab, r);
    return new HashSet<>(r);
  }
  static void toggleHidden(Context c, int tab, String name, boolean hide) {
    StringBuilder b = new StringBuilder();
    String me = tab + "|" + name;
    for (String l : sp(c).getString("hidcats", "").split("\n")) if (l.length() > 0 && !l.equals(me)) b.append(l).append('\n');
    if (hide) b.append(me).append('\n');
    sp(c).edit().putString("hidcats", b.toString()).apply();
  }
  static int hiddenCount(Context c) { int n = 0; for (String l : sp(c).getString("hidcats", "").split("\n")) if (l.length() > 0) n++; return n; }
  static void clearHidden(Context c) { sp(c).edit().remove("hidcats").apply(); }

  // Live watch history: channels he actually started, newest first, max 40, with the time he watched
  static void addLiveHist(Context c, Item it) {
    if (!it.kind.equals("live")) return;
    try {
      JSONArray a = new JSONArray(sp(c).getString("lhist", "[]"));
      JSONArray n = new JSONArray();
      String k = baseKey(it);
      JSONObject o = new JSONObject();
      o.put("k", k); o.put("acct", it.acct); o.put("id", it.id); o.put("ext", it.ext);
      o.put("url", it.url); o.put("name", it.name); o.put("img", it.img); o.put("cat", U.plainCat(it.cat));
      o.put("t", System.currentTimeMillis());
      n.put(o);
      for (int i = 0; i < a.length() && n.length() < 40; i++) if (!a.getJSONObject(i).optString("k").equals(k)) n.put(a.getJSONObject(i));
      sp(c).edit().putString("lhist", n.toString()).apply();
    } catch (Exception e) { }
  }
  // The stored string is the cache key: while it is unchanged the parsed list is the same list, and parsing the
  // whole live history again cost the screen a JSON parse on every tab switch. A write to it changes the string,
  // so a stale list can never be served.
  private static String lhKey; private static List<Item> lhList;
  static List<Item> liveHist(Context c) {
    List<Item> l = new ArrayList<>();
    Set<String> live = new HashSet<>();
    for (Account a : accounts(c)) live.add(a.id);
    String lhRaw = sp(c).getString("lhist", "[]");
    String lhK = (lhRaw == null ? "[]" : lhRaw) + "|" + live.size();
    if (lhList != null && lhK.equals(lhKey)) return new ArrayList<>(lhList);
    try {
      JSONArray a = new JSONArray(lhRaw == null ? "[]" : lhRaw);
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        Item it = new Item();
        it.acct = o.optString("acct"); it.kind = "live"; it.id = o.optString("id"); it.ext = o.optString("ext");
        it.url = o.optString("url"); it.name = o.optString("name"); it.img = o.optString("img"); it.cat = o.optString("cat");
        it.when = o.optLong("t", 0);
        if (live.contains(it.acct)) l.add(it);
      }
    } catch (Exception e) { }
    lhKey = lhK; lhList = l;
    return new ArrayList<>(l);
  }
  // Resume history (movies and episodes), newest first
  static void addHist(Context c, Item it) {
    // A radio station is a live stream: it has no position to resume and nothing to put in a history row.
    if (it.kind.equals("live") || it.kind.equals("quranradio")) return;
    try {
      JSONArray a = new JSONArray(sp(c).getString("hist", "[]"));
      JSONArray n = new JSONArray();
      JSONObject o = new JSONObject();
      o.put("k", key(it)); o.put("acct", it.acct); o.put("kind", it.kind); o.put("id", it.id); o.put("ext", it.ext);
      o.put("url", it.url); o.put("name", it.name); o.put("sid", it.sid); o.put("sname", it.sname); o.put("img", it.img);
      o.put("sn", it.sn); o.put("en", it.en);
      o.put("t", System.currentTimeMillis());   // when he watched it: what the backup writes and what import compares
      n.put(o);
      for (int i = 0; i < a.length() && n.length() < 40; i++) if (!a.getJSONObject(i).optString("k").equals(key(it))) n.put(a.getJSONObject(i));
      sp(c).edit().putString("hist", n.toString()).apply();
    } catch (Exception e) { }
  }
  // everything with any history, including a film or episode he finished (its position is back to 0 but the
  // watched mark stays), so the tick list can clear those too
  static List<Item> histAll(Context c) { return hist(c, true); }
  static List<Item> hist(Context c) { return hist(c, false); }
  static List<Item> hist(Context c, boolean includeFinished) {
    List<Item> l = new ArrayList<>();
    Set<String> seenSeries = new HashSet<>();
    // account ids read once: byId() re-parsed the whole accounts list for every history entry, on the UI thread
    Set<String> live = new HashSet<>();
    try { for (Account a : accounts(c)) live.add(a.id); } catch (Throwable ignored) { }
    try {
      JSONArray a = new JSONArray(sp(c).getString("hist", "[]"));
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        Item it = historyItem(o);
        // one entry per series: the newest watched episode only
        if (it.kind.equals("ep") && it.sid.length() > 0 && !seenSeries.add(it.acct + "|" + it.sid)) continue;
        if (!live.contains(it.acct)) continue;
        if (includeFinished) l.add(it);
        else if ("ep".equals(it.kind) && watched(c, key(it)) && pos(c, key(it)) == 0) {
          Item next = resumeNext(c, it);
          if (next != null) l.add(next);
        } else if (pos(c, key(it)) > 10000) l.add(it);
      }
    } catch (Exception e) { }
    return l;
  }
}
