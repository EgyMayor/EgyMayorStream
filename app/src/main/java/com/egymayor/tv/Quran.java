package com.egymayor.tv;

import android.content.Context;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import org.json.*;

// The Quran tab's data: reciters, their recitations, the 114 surahs and the radio stations, all from mp3quran.net.
// Nothing is bundled: the catalogue is three small JSON documents, cached in the app's private files directory for
// 24 hours and revalidated with the ETag the API sends, so an unchanged catalogue costs a 304 and no bytes.
// The cached file is always our own normalised shape, never the server's, so the v3 fallback and the v4 API are read
// by one parser and the rest of the app never has to know which one answered.
class QReciter { String code = "", ar = "", lat = ""; int n; }
class QRec { String code = "", rec = "", riwayah = "", style = "", base = "", tpl = "{surah:03d}.mp3"; List<Integer> surahs = new ArrayList<>();
  boolean complete; boolean timings; long durMs; String updated = ""; }
class QSurah { int num; String ar = "", code = ""; int ayahs; }
class QRadio { String id = "", name = "", url = "", cat = "", catAr = ""; }

class Quran {
  static final String V4 = "https://api.mp3quran.net/v4/";
  static final String V3 = "https://mp3quran.net/api/v3/reciters?language=ar";
  static final long TTL = 24L * 3600 * 1000;
  // Bumped whenever a cached document gains a field the reader needs. A stored number below this means the files on
  // the box were written by an older build and one of them may be incomplete, so they are re-fetched once instead of
  // being trusted. 2: the radio list gained the station id and its stream address.
  static final int SCHEMA = 2;

  static List<QReciter> reciters = new ArrayList<>();
  static List<QRec> recs = new ArrayList<>();
  static List<QSurah> surahs = new ArrayList<>();
  static List<QRadio> radios = new ArrayList<>();
  static volatile boolean loading;
  static String error = "";
  static boolean fromFallback;

  static File cache(Context c, String n) { return new File(c.getFilesDir(), "quran_" + n + ".json"); }
  static File etagFile(Context c, String n) { return new File(c.getFilesDir(), "quran_" + n + ".etag"); }

  static boolean loaded() { return !reciters.isEmpty() && !surahs.isEmpty(); }
  static int schema(Context c) { return Store.sp(c).getInt("quranSchema", 0); }
  static boolean needsMigration(Context c) { return schema(c) < SCHEMA; }
  static void markSchema(Context c) { Store.sp(c).edit().putInt("quranSchema", SCHEMA).apply(); }
  // At least one station that can actually be played. An empty or address-less radio list is not a usable document.
  static boolean radiosUsable() { for (QRadio r : radios) if (usable(r)) return true; return false; }
  static boolean usable(QRadio r) { return r != null && r.url != null && (r.url.startsWith("http://") || r.url.startsWith("https://")); }
  // recitation code -> the v3 moshaf name ("حفص عن عاصم - تسجيل عام 1387 هـ - 1967م"). The join is on the tail of the
  // moshaf's server path, which ends with the same <reciter>/<rN> that v4 uses as the recitation code.
  static final java.util.Map<String, String> v3Names = new java.util.HashMap<>();
  static File v3File(Context c) { return new File(c.getFilesDir(), "quran_v3names.json"); }
  static String normV3Names(String body) throws Exception {
    JSONArray recs3 = new JSONObject(body).optJSONArray("reciters");
    JSONObject out = new JSONObject();
    if (recs3 != null) for (int i = 0; i < recs3.length(); i++) {
      JSONObject rc = recs3.getJSONObject(i);
      JSONArray moshaf = rc.optJSONArray("moshaf");
      if (moshaf == null) continue;
      for (int j = 0; j < moshaf.length(); j++) {
        JSONObject m = moshaf.getJSONObject(j);
        String server = m.optString("server", "");
        String name = m.optString("name", "");
        if (server.length() == 0 || name.length() == 0) continue;
        String t = server.endsWith("/") ? server.substring(0, server.length() - 1) : server;
        int cut = t.lastIndexOf("/");
        if (cut <= 0) continue;
        String last = t.substring(cut + 1);
        int cut2 = t.lastIndexOf("/", cut - 1);
        if (cut2 <= 0) continue;
        String key = t.substring(cut2 + 1);
        if (key.indexOf('/') <= 0) continue;
        out.put(key, name);
      }
    }
    return out.toString();
  }

  // Whether this open has to go to the network. A box upgraded from an older build has files that look fresh but
  // were written before the radio list carried addresses, so the schema stamp forces one refresh regardless of age.
  static boolean shouldFetch(Context c, boolean force) {
    if (force || needsMigration(c)) return true;
    return !loaded() || !fresh(c, "reciters") || radios.isEmpty();
  }
  static void load(Context c, boolean force) throws Exception {
    loading = true; error = "";
    try {
      readCached(c);
      boolean migrate = needsMigration(c);
      if (!shouldFetch(c, force)) return;
      if (migrate) {
        // A failed upgrade fetch must not take the tab down: the old lists stay on screen and the stamp stays unset,
        // so the next open tries again. Nothing here tells him to refresh anything himself.
        try { fetchAll(c, true); } catch (Throwable ignored) { }
      } else fetchAll(c, force);
      readCached(c);
      if (radiosUsable()) markSchema(c);
    } finally { loading = false; }
  }

  static boolean fresh(Context c, String n) {
    File f = cache(c, n);
    return f.exists() && f.length() > 0 && System.currentTimeMillis() - f.lastModified() < TTL;
  }

  // ---- network ---------------------------------------------------------------------------------------------------
  static String get(String url, String etag) throws Exception {
    HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
    h.setConnectTimeout(20000); h.setReadTimeout(25000);
    h.setRequestProperty("User-Agent", "EgyMayorStream/1.0 (Android)");
    h.setRequestProperty("Accept", "application/json");
    if (etag != null && etag.length() > 0) h.setRequestProperty("If-None-Match", etag);
    int code = ReportLog.response("quran", h);
    if (code == 304) { h.disconnect(); return null; }          // unchanged: the cache stays, only its stamp moves
    if (code != 200) { h.disconnect(); throw new IOException("HTTP " + code + " from " + url); }
    InputStream in = h.getInputStream();
    ByteArrayOutputStream bo = new ByteArrayOutputStream();
    byte[] b = new byte[8192];
    int r;
    while ((r = in.read(b)) > 0) { bo.write(b, 0, r); if (bo.size() > 8 << 20) break; }
    in.close();
    String body = new String(bo.toByteArray(), "UTF-8");
    String et = h.getHeaderField("ETag");
    h.disconnect();
    lastEtag = et == null ? "" : et;
    return body;
  }
  static String lastEtag = "";

  // One document: fetch, normalise, write. A 304 keeps what is there and only refreshes the stamp.
  interface Norm { String normalise(String body) throws Exception; }
  static void stage(Context c, String name, String url, Norm norm) throws Exception {
    File f = cache(c, name), e = etagFile(c, name);
    String have = f.exists() ? readText(f) : "";
    String etag = e.exists() ? readText(e).trim() : "";
    if (fresh(c, name)) return;                                   // within 24 h: no request at all
    String body;
    try { body = get(url, etag); }
    catch (Throwable t) {
      if (have.length() > 0) { f.setLastModified(System.currentTimeMillis()); return; }   // keep the old copy, retry later
      throw t instanceof Exception ? (Exception) t : new IOException(t);
    }
    if (body == null) { f.setLastModified(System.currentTimeMillis()); return; }           // 304
    String normalised = norm.normalise(body);
    writeText(f, normalised);
    if (lastEtag.length() > 0) writeText(e, lastEtag); else if (e.exists()) e.delete();
  }

  static void fetchAll(Context c, boolean force) throws Exception {
    fromFallback = false;
    if (force) { cache(c, "reciters").delete(); cache(c, "recitations").delete(); cache(c, "surahs").delete();
      cache(c, "radios-v2").delete(); cache(c, "radios").delete(); }
    stage(c, "surahs", V4 + "surahs?all=true&locale=ar", new Norm() { public String normalise(String b) throws Exception { return normSurahs(b); } });
    try {
      stage(c, "reciters", V4 + "reciters?all=true&locale=ar", new Norm() { public String normalise(String b) throws Exception { return normReciters(b); } });
      stage(c, "recitations", V4 + "recitations?all=true", new Norm() { public String normalise(String b) throws Exception { return normRecs(b, c); } });
      try { stage(c, "v3names", "https://www.mp3quran.net/api/v3/reciters?language=ar", new Norm() { public String normalise(String b) throws Exception { return normV3Names(b); } }); } catch (Throwable t) { }
    } catch (Throwable t) {
      // The v3 document is a different shape entirely, so it is normalised into the same two files. If v4 is down,
      // the tab still opens on what v3 knows.
      fromFallback = true;
      stage(c, "reciters", V3, new Norm() { public String normalise(String b) throws Exception { return normV3Reciters(b); } });
      stage(c, "recitations", V3, new Norm() { public String normalise(String b) throws Exception { return normV3Recs(b); } });
    }
    try { stage(c, "radios-v2", V4 + "radios?all=true&locale=ar", new Norm() { public String normalise(String b) throws Exception { return normRadios(b); } }); }
    catch (Throwable ignored) { }                                  // radios are a bonus; their absence is not an error
  }

  // ---- normalising -----------------------------------------------------------------------------------------------
  static String normReciters(String body) throws Exception {
    JSONArray d = new JSONObject(body).optJSONArray("data");
    JSONArray out = new JSONArray();
    if (d != null) for (int i = 0; i < d.length(); i++) {
      JSONObject o = d.getJSONObject(i);
      JSONObject n = new JSONObject();
      n.put("code", o.optString("code"));
      n.put("ar", o.optString("name"));
      n.put("lat", o.optString("name_latin"));
      n.put("n", o.optInt("recitation_count", 0));
      if (n.optString("code").length() > 0) out.put(n);
    }
    return out.toString();
  }

  static String normRecs(String body, Context c) throws Exception {
    JSONArray d = new JSONObject(body).optJSONArray("data");
    JSONArray out = new JSONArray();
    Set<String> seen = new HashSet<>();
    if (d != null) for (int i = 0; i < d.length(); i++) {
      JSONObject o = d.getJSONObject(i);
      JSONObject n = new JSONObject();
      String code = o.optString("code");
      if (code.length() == 0 || !seen.add(code)) continue;
      n.put("code", code);
      JSONObject r = o.optJSONObject("reciter");
      n.put("rec", r == null ? "" : r.optString("code"));
      JSONArray rw = o.optJSONArray("riwayahs");
      n.put("riwayah", rw != null && rw.length() > 0 ? rw.getJSONObject(0).optString("name") : "");
      n.put("style", o.optString("style"));
      JSONObject au = o.optJSONObject("audio");
      n.put("base", au == null ? "" : au.optString("base"));
      JSONObject fl = au == null ? null : au.optJSONObject("files");
      n.put("tpl", fl == null ? "{surah:03d}.mp3" : fl.optString("original", "{surah:03d}.mp3"));
      JSONArray su = null;
      JSONObject cov = o.optJSONObject("coverage");
      if (cov != null) su = cov.optJSONArray("surahs");
      // the details the site shows under a recitation, carried through the cache so the row never has to guess
      n.put("complete", cov != null && cov.optBoolean("complete"));
      n.put("timings", o.optBoolean("has_ayah_timings"));
      n.put("dur", o.optLong("total_duration_ms", 0));
      n.put("updated", o.optString("updated_at"));
      JSONArray nums = new JSONArray();
      if (su != null) for (int k = 0; k < su.length(); k++) nums.put(su.optInt(k));
      n.put("surahs", nums);
      out.put(n);
    }
    // The API pages this document. Ask for the following pages until one brings nothing new, so a page cap can never
    // leave the tab with a third of the catalogue.
    // The document pages by cursor, not by page number: the API rejects a page parameter, so following it is the only
    // way past the first fifty recitations.
    String next = "";
    for (int page = 0; page < 20; page++) {
      String more;
      try { more = get(next.length() > 0 ? "https://api.mp3quran.net" + next : V4 + "recitations", ""); } catch (Throwable t) { break; }
      if (more == null) break;
      JSONObject doc = new JSONObject(more);
      JSONArray md = doc.optJSONArray("data");
      if (md == null || md.length() == 0) break;
      int added = 0;
      for (int i = 0; i < md.length(); i++) {
        JSONObject o = md.getJSONObject(i);
        String code = o.optString("code");
        if (code.length() == 0 || !seen.add(code)) continue;
        added++;
        JSONObject n = new JSONObject();
        n.put("code", code);
        JSONObject r = o.optJSONObject("reciter");
        n.put("rec", r == null ? "" : r.optString("code"));
        JSONArray rw = o.optJSONArray("riwayahs");
        n.put("riwayah", rw != null && rw.length() > 0 ? rw.getJSONObject(0).optString("name") : "");
        n.put("style", o.optString("style"));
        JSONObject au = o.optJSONObject("audio");
        n.put("base", au == null ? "" : au.optString("base"));
        JSONObject fl = au == null ? null : au.optJSONObject("files");
        n.put("tpl", fl == null ? "{surah:03d}.mp3" : fl.optString("original", "{surah:03d}.mp3"));
        JSONArray su = null;
        JSONObject cov = o.optJSONObject("coverage");
        if (cov != null) su = cov.optJSONArray("surahs");
        JSONArray nums = new JSONArray();
        if (su != null) for (int k = 0; k < su.length(); k++) nums.put(su.optInt(k));
        n.put("surahs", nums);
        out.put(n);
      }
      JSONObject links = doc.optJSONObject("links");
      String nx = links == null ? "" : links.optString("next", "");
      if (added == 0 || nx.length() == 0 || nx.equals(next)) break;
      next = nx;
    }
    return out.toString();
  }

  static String normSurahs(String body) throws Exception {
    JSONArray d = new JSONObject(body).optJSONArray("data");
    JSONArray out = new JSONArray();
    if (d != null) for (int i = 0; i < d.length(); i++) {
      JSONObject o = d.getJSONObject(i);
      JSONObject n = new JSONObject();
      n.put("num", o.optInt("number"));
      n.put("ar", o.optString("name"));
      n.put("code", o.optString("code"));
      n.put("ayahs", o.optInt("ayah_count"));
      out.put(n);
    }
    return out.toString();
  }

  static String normRadios(String body) throws Exception {
    JSONArray d = new JSONObject(body).optJSONArray("data");
    JSONArray out = new JSONArray();
    if (d != null) for (int i = 0; i < d.length(); i++) {
      JSONObject o = d.getJSONObject(i);
      JSONObject n = new JSONObject();
      n.put("name", o.optString("name"));
      n.put("id",o.optString("id"));
      String u = o.optString("stream_url");
      if(u.length()==0)u=o.optString("url");
      if (u.length() == 0) { JSONObject au = o.optJSONObject("audio"); u = au == null ? "" : au.optString("url"); }
      n.put("url", u);
      JSONObject ct = o.optJSONObject("category");
      n.put("cat", ct == null ? "" : ct.optString("code",ct.optString("name")));
      n.put("catAr", ct == null ? "" : ct.optString("name"));
      if (n.optString("name").length() > 0) out.put(n);
    }
    return out.toString();
  }

  // v3: reciters[].moshaf[] each with a name, a server URL and a surah list.
  static String normV3Reciters(String body) throws Exception {
    JSONArray d = new JSONObject(body).optJSONArray("reciters");
    JSONArray out = new JSONArray();
    if (d != null) for (int i = 0; i < d.length(); i++) {
      JSONObject o = d.getJSONObject(i);
      JSONObject n = new JSONObject();
      n.put("code", o.optString("name"));
      n.put("ar", o.optString("name"));
      n.put("lat", o.optString("name_latin", ""));
      JSONArray m = o.optJSONArray("moshaf");
      n.put("n", m == null ? 1 : m.length());
      if (n.optString("code").length() > 0) out.put(n);
    }
    return out.toString();
  }
  static String normV3Recs(String body) throws Exception {
    JSONArray d = new JSONObject(body).optJSONArray("reciters");
    JSONArray out = new JSONArray();
    if (d != null) for (int i = 0; i < d.length(); i++) {
      JSONObject o = d.getJSONObject(i);
      String nm = o.optString("name");
      JSONArray m = o.optJSONArray("moshaf");
      if (m == null) continue;
      for (int k = 0; k < m.length(); k++) {
        JSONObject s = m.getJSONObject(k);
        JSONObject n = new JSONObject();
        String server = s.optString("server");
        if (server.length() == 0) continue;
        n.put("code", nm + "/" + s.optString("id", String.valueOf(k)));
        n.put("rec", nm);
        n.put("riwayah", s.optString("name"));
        n.put("style", "");
        n.put("base", server);
        n.put("tpl", "{surah:03d}.mp3");
        JSONArray nums = new JSONArray();
        String list = s.optString("surah_list");
        if (list.length() > 0) for (String p : list.split(",")) { try { nums.put(Integer.parseInt(p.trim())); } catch (Throwable ignored) { } }
        n.put("surahs", nums);
        // the v3 moshaf states its own total, so a fallback load still knows whether the recitation is whole
        n.put("complete", s.optInt("surah_total", 0) >= 114);
        out.put(n);
      }
    }
    return out.toString();
  }

  // ---- cache -----------------------------------------------------------------------------------------------------
  static void readCached(Context c) {
    try {
      reciters.clear(); recs.clear(); surahs.clear(); radios.clear();
      JSONArray a = new JSONArray(readText(cache(c, "reciters")));
      for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); QReciter r = new QReciter(); r.code = o.optString("code"); r.ar = o.optString("ar"); r.lat = o.optString("lat"); r.n = o.optInt("n", 0); reciters.add(r); }
      JSONArray b = new JSONArray(readText(cache(c, "recitations")));
      for (int i = 0; i < b.length(); i++) {
        JSONObject o = b.getJSONObject(i); QRec r = new QRec();
        r.code = o.optString("code"); r.rec = o.optString("rec"); r.riwayah = o.optString("riwayah");
        r.style = o.optString("style"); r.base = o.optString("base"); r.tpl = o.optString("tpl", "{surah:03d}.mp3");
        r.complete = o.optBoolean("complete"); r.timings = o.optBoolean("timings");
        r.durMs = o.optLong("dur", 0); r.updated = o.optString("updated");
        JSONArray s = o.optJSONArray("surahs");
        if (s != null) for (int k = 0; k < s.length(); k++) r.surahs.add(s.optInt(k));
        recs.add(r);
      }
      JSONArray e = new JSONArray(readText(cache(c, "surahs")));
      for (int i = 0; i < e.length(); i++) { JSONObject o = e.getJSONObject(i); QSurah s = new QSurah(); s.num = o.optInt("num"); s.ar = o.optString("ar"); s.code = o.optString("code"); s.ayahs = o.optInt("ayahs"); surahs.add(s); }
      v3Names.clear();
      try {
        File v3f = cache(c, "v3names");
        if (v3f.exists()) {
          JSONObject m3 = new JSONObject(readText(v3f));
          java.util.Iterator<String> it3 = m3.keys();
          while (it3.hasNext()) { String k = it3.next(); v3Names.put(k, m3.optString(k, "")); }
        }
      } catch (Throwable t) { }
      JSONArray f = new JSONArray(readText(cache(c, cache(c,"radios-v2").isFile()?"radios-v2":"radios")));
      for (int i = 0; i < f.length(); i++) {
        JSONObject o = f.getJSONObject(i); QRadio r = new QRadio();
        r.id=o.optString("id"); r.name = o.optString("name"); r.url = o.optString("url"); r.cat = o.optString("cat"); r.catAr=o.optString("catAr");
        // The file an older build wrote carries the name and the category but no address. That is incomplete data,
        // not a station: it is never listed as something to click.
        if (r.name.length() == 0 || !usable(r)) continue;
        radios.add(r);
      }
    } catch (Throwable ignored) { }
  }

  // A station the list could not give an address for is fetched on demand, in the same click. This asks for the
  // radio document itself rather than telling him to refresh anything.
  static QRadio resolveRadio(Context c, String id, String name) {
    try {
      String body = get(V4 + "radios?all=true&locale=ar", "");
      if (body == null || body.length() == 0) return null;
      String normalised = normRadios(body);
      QRadio hit = pickStation(normalised, id, name);
      if (hit == null) return null;
      writeText(cache(c, "radios-v2"), normalised);
      readCached(c);
      if (radiosUsable()) markSchema(c);
      return hit;
    } catch (Throwable t) { return null; }
  }
  // Match on the id the API gave, then on the name: the old cache has no id, so the name is the only key it can offer.
  static QRadio pickStation(String normalised, String id, String name) {
    try {
      JSONArray a = new JSONArray(normalised);
      QRadio byName = null;
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        QRadio r = new QRadio(); r.id = o.optString("id"); r.name = o.optString("name"); r.url = o.optString("url");
        r.cat = o.optString("cat"); r.catAr = o.optString("catAr");
        if (!usable(r)) continue;
        if (id != null && id.length() > 0 && id.equals(r.id)) return r;
        if (byName == null && name != null && name.length() > 0 && name.equals(r.name)) byName = r;
      }
      return byName;
    } catch (Throwable t) { return null; }
  }

  // Plain streams, not java.nio.file: the app runs down to Android 4.4 (minSdk 19) and that class only exists from
  // Android 8. A cache that throws on his box would look exactly like a catalogue that never loads.
  // Per surah length for one recitation: /v4/recitations/<reciter>/<rN>/surahs carries duration_ms per surah, which is
  // the only real length there is. Cached per recitation, and a missing or failed document simply leaves the rows
  // without a length rather than inventing one.
  static File timesFile(Context c, QRec r) { return new File(c.getFilesDir(), "st_" + r.code.replace('/', '_') + ".json"); }
  static java.util.Map<Integer, Long> surahTimes(Context c, QRec r) {
    java.util.Map<Integer, Long> m = new java.util.HashMap<>();
    try {
      File f = timesFile(c, r);
      if (!f.exists()) return m;
      JSONArray a = new JSONArray(readText(f));
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.getJSONObject(i);
        int n = o.optInt("surah", o.optInt("number", 0));
        long d = o.optLong("duration_ms", 0);
        if (n > 0 && d > 0) m.put(n, d);
      }
    } catch (Throwable t) { }
    return m;
  }
  static void fetchSurahTimes(final Context c, final QRec r, final Runnable done) {
    if (r == null || r.code.length() == 0) return;
    new Thread(new Runnable() { public void run() {
      try {
        // the document is an object with data[], meta and links, and it pages by cursor: fifty surahs a page, and the
        // next link is the only way to the rest
        JSONArray out = new JSONArray();
        String path = V4 + "recitations/" + r.code + "/surahs";
        for (int page = 0; page < 6 && path != null && path.length() > 0; page++) {
          String body = get(path, "");
          if (body == null || body.trim().length() == 0) break;
          JSONObject root = new JSONObject(body);
          JSONArray a = root.optJSONArray("data");
          if (a == null) break;
          for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            int n = o.optInt("surah", o.optInt("number", 0));
            if (n <= 0) continue;
            JSONObject n2 = new JSONObject(); n2.put("surah", n); n2.put("duration_ms", o.optLong("duration_ms", 0));
            out.put(n2);
          }
          JSONObject links = root.optJSONObject("links");
          String next = links == null ? "" : links.optString("next", "");
          if (next.length() == 0) break;
          path = next.startsWith("http") ? next : "https://api.mp3quran.net" + next;
        }
        if (out.length() > 0) writeText(timesFile(c, r), out.toString());
      } catch (Throwable t) { }
      if (done != null) done.run();
    } }).start();
  }
  static String readText(File f) {
    if (!f.exists() || f.length() == 0) return "[]";
    FileInputStream in = null;
    try {
      in = new FileInputStream(f);
      ByteArrayOutputStream bo = new ByteArrayOutputStream();
      byte[] b = new byte[8192];
      int r;
      while ((r = in.read(b)) > 0) bo.write(b, 0, r);
      return new String(bo.toByteArray(), "UTF-8");
    } catch (Throwable t) { return "[]"; }
    finally { if (in != null) try { in.close(); } catch (Throwable ignored) { } }
  }
  static void writeText(File f, String s) {
    FileOutputStream o = null;
    try { o = new FileOutputStream(f); o.write(s.getBytes("UTF-8")); }
    catch (Throwable ignored) { }
    finally { if (o != null) try { o.close(); } catch (Throwable ignored) { } }
  }

  // ---- lookups used by the screen --------------------------------------------------------------------------------
  static QReciter reciter(String code) { for (QReciter r : reciters) if (r.code.equals(code)) return r; return null; }
  static List<QRec> recsFor(String reciterCode) { List<QRec> l = new ArrayList<>(); for (QRec r : recs) if (r.rec.equals(reciterCode)) l.add(r); return l; }
  static QSurah surah(int num) { for (QSurah s : surahs) if (s.num == num) return s; return null; }
  static String nameOf(QReciter r) { return r == null ? "" : (r.ar.length() > 0 ? r.ar : r.lat); }
  static String latinOf(QReciter r) { return r == null ? "" : (r.lat.length() > 0 ? r.lat : r.ar); }
  // audio.base plus the surah number padded to three digits, per the template the API itself sends
  static String url(QRec r, int surah) {
    if (r == null || r.base.length() == 0) return "";
    String n = surah < 10 ? "00" + surah : surah < 100 ? "0" + surah : String.valueOf(surah);
    return r.base + r.tpl.replace("{surah:03d}", n);
  }
}
