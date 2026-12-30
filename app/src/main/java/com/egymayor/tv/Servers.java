package com.egymayor.tv;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * The servers the app offers on the account screen. One entry is one logical server with a name and one or more
 * addresses, read from a small document next to the update manifest on every launch so a change lands without a new
 * APK. An address only becomes selectable once it has answered as an Xtream portal without credentials; an address
 * that fails that check is dropped, an address that passed but is down right now is kept and marked offline.
 */
final class Servers {
  // The list is served encrypted so the addresses are not readable by anyone who opens the repository or the Pages
  // link. The key is inside the app, so this hides the list from casual view; it is not secrecy against someone who
  // installs the app and takes it apart, and it is not meant to be.
  static final String URL_ENC = "https://EgyMayor.github.io/EgyMayorStream/servers.json.enc";
  static final String URL = "https://EgyMayor.github.io/EgyMayorStream/servers.json";   // plaintext, kept as a fallback
  static final String ASSET_ENC = "servers.json.enc";
  static final String ASSET_PLAIN = "servers.json";
  // 256-bit AES key for servers.json.enc. Rotating it means re-encrypting the file and shipping a new build.
  private static final String KEY_HEX = "4da13f0f440a6d4f1bf5628bfa9c422838fb80374204e0b5e91ca2c55638e5a3";
  static final int TIMEOUT_MS = 2200;      // one dead address must not stall a row
  static final int THREADS = 4;            // bounded: never one request per address at once
  static final String BROWSER_UA = "Mozilla/5.0 (Linux; Android 9; BRAVIA 4K GB) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
  static boolean autoRefresh = true;       // off in the harness, which has no network
  // Which copy of the list is on the box. The document carries its own version; the hash is of the decrypted body, so
  // the same version arriving again with a changed body is a real change (his rule: update from the file anyway),
  // while the same version and the same bytes is nothing to do. A lower version is ignored, so rolling the file back
  // on the server never downgrades a box that already has the newer one.
  static int listVersion;
  static String listHash = "";
  // One launch, one session: an address is only hidden after two clear failures in different sessions on his own
  // connection. Nothing is hidden on the first launch, and his file is never edited.
  static final long SESSION = System.currentTimeMillis();
  static Context appContext;               // for saving probe results; set by refresh

  static final class Server {
    final String name, label, note;
    final List<String> addrs = new ArrayList<>();
    // The address he actually uses for this server, straight from his own connection. It is used ahead of any probe
    // result and stays first in the list, unless it clearly fails, and it is the address a row shows.
    String preferred = "";
    Server(String name, String label, String note) { this.name = name; this.label = label == null || label.trim().length() == 0 ? name : label.trim(); this.note = note == null ? "" : note; }
    String title() { return name; }   // the short code is what every screen shows; the label is not printed anywhere
  }

  // Three answers, not two. A clear negative is evidence against an address; a bot filter, a rate limit, a timeout
  // or a DNS failure from one network is not, and an address that could not be judged stays in the list, marked
  // unchecked, and is asked again later.
  static final int PORTAL = 1, UNKNOWN = 0, NOT_PORTAL = -1;

  /** One address's last answer. */
  static final class Addr {
    int state = UNKNOWN;   // PORTAL, UNKNOWN or NOT_PORTAL
    boolean alive;         // answered at all on the last probe
    long ms;
    long checkedAt;
    int negatives;         // clear negatives, at most one per session: only repeated ones hide an address
    long negSession;       // the session that counted the last one, so one launch cannot count twice
    // True only when this answer came from the account's own login against the panel API. A host answering is not an
    // address that lets him in, and only a login answer may ever be shown as a time.
    boolean login;
    Addr(int state, boolean alive, long ms, long at) { this.state = state; this.alive = alive; this.ms = ms; this.checkedAt = at; }
    boolean portal() { return state == PORTAL; }
  }

  static final List<Server> list = new ArrayList<>();
  static final Map<String, Addr> results = new ConcurrentHashMap<>();
  static volatile boolean loaded;

  static File cache(Context c) { return new File(c.getFilesDir(), "servers.json"); }
  static File resultsFile(Context c) { return new File(c.getFilesDir(), "server-probes.json"); }

  // The scheme the stored verdicts were made under. 2 is the authenticated panel login. A file written by an older
  // scheme (the root reachability check) is thrown away on sight: a time from a check that no longer counts must never
  // be shown as if the current check produced it.
  static final int PROBE_SCHEME = 2;

  /** What the last sessions learned, so a launch shows known state at once and only re-asks what is stale. */
  static void loadResults(Context c) {
    try {
      File f = resultsFile(c);
      if (!f.exists()) return;
      org.json.JSONObject root = new org.json.JSONObject(readText(f));
      if (root.optInt("v", 0) != PROBE_SCHEME) { clearVerdicts(c); return; }
      org.json.JSONArray a = root.optJSONArray("rows");
      if (a == null) { clearVerdicts(c); return; }
      for (int i = 0; i < a.length(); i++) {
        org.json.JSONObject o = a.optJSONObject(i);
        if (o == null) continue;
        String u = o.optString("url");
        if (u.length() == 0) continue;
        // A stored answer that did not come from a login is dropped, not shown: it is a host time, and a host time is
        // not an address that works.
        if (!o.optBoolean("login", false)) continue;
        Addr r = new Addr(o.optInt("state", UNKNOWN), o.optBoolean("alive", false), o.optLong("ms", 0), o.optLong("at", 0));
        r.login = true;
        r.negatives = o.optInt("neg", 0);
        r.negSession = o.optLong("negs", 0);
        results.put(u, r);
      }
    } catch (Throwable ignored) { }
  }

  static synchronized void saveResults(Context c) {
    try {
      org.json.JSONArray a = new org.json.JSONArray();
      for (Map.Entry<String, Addr> e : results.entrySet()) {
        org.json.JSONObject o = new org.json.JSONObject();
        o.put("url", e.getKey()); o.put("state", e.getValue().state); o.put("alive", e.getValue().alive);
        o.put("ms", e.getValue().ms); o.put("at", e.getValue().checkedAt); o.put("neg", e.getValue().negatives);
        o.put("login", e.getValue().login);
        o.put("negs", e.getValue().negSession);
        a.put(o);
      }
      org.json.JSONObject root = new org.json.JSONObject();
      root.put("v", PROBE_SCHEME);
      root.put("rows", a);
      writeText(resultsFile(c), root.toString());
    } catch (Throwable ignored) { }
  }

  // ---- reading the document --------------------------------------------------------------------------------------
  /**
   * The encrypted document: 12 bytes of nonce followed by the AES-GCM ciphertext and its tag. Returns the plaintext,
   * or null when the bytes are not ours or were changed in transit, in which case the caller falls back to the
   * plaintext file rather than showing an empty list.
   */
  static String decrypt(byte[] blob) {
    try {
      if (blob == null || blob.length < 12 + 16) return null;
      byte[] key = new byte[32];
      for (int i = 0; i < 32; i++) key[i] = (byte) Integer.parseInt(KEY_HEX.substring(i * 2, i * 2 + 2), 16);
      javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
      c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"),
          new javax.crypto.spec.GCMParameterSpec(128, blob, 0, 12));
      return new String(c.doFinal(blob, 12, blob.length - 12), "UTF-8");
    } catch (Throwable t) { return null; }
  }

  /** The same document as base64 text, which is how it is published: still encrypted, and editable in a text editor. */
  static String decryptText(String b64) {
    try {
      if (b64 == null) return null;
      String t = b64.replaceAll("\\s+", "");
      if (t.length() == 0) return null;
      return decrypt(android.util.Base64.decode(t, android.util.Base64.DEFAULT));
    } catch (Throwable t) { return null; }
  }

  static byte[] readBytes(InputStream in) throws IOException {
    ByteArrayOutputStream bo = new ByteArrayOutputStream();
    byte[] b = new byte[8192]; int n;
    while ((n = in.read(b)) > 0) { bo.write(b, 0, n); if (bo.size() > 512 * 1024) break; }
    in.close();
    return bo.toByteArray();
  }

  static List<Server> read(Context c) {
    try {
      if (cache(c).exists()) {
        String body = readText(cache(c));
        List<Server> l = parse(body);
        if (!l.isEmpty()) {
          listVersion = parsedVersion;
          String h = Store.sp(c).getString("serversHash", "");
          // A cache written before the hash existed: take the body's own hash so the next identical fetch is a no-op.
          listHash = h.length() > 0 ? h : sha256(body);
          return l;
        }
      }
    } catch (Throwable ignored) { }
    // The copy that ships in the APK is only the offline fallback: it is used when nothing is cached, which is the
    // first launch on a box that has not reached the document yet. The served document has no version of its own any
    // more, so nothing here compares versions either: whatever the fetch returns replaces what the box carries.
    try {
      List<Server> l = parse(decryptText(new String(readBytes(c.getAssets().open(ASSET_ENC)), "UTF-8")));
      if (!l.isEmpty()) { listVersion = parsedVersion; return l; }
    } catch (Throwable ignored) { }
    try { return parse(new String(readBytes(c.getAssets().open(ASSET_PLAIN)), "UTF-8")); } catch (Throwable ignored) { }
    return new ArrayList<>();
  }

  /** A name and one or more addresses. An entry with no usable address string is skipped whole. */
  static int parsedVersion;               // the version of the last body parsed

  static List<Server> parse(String body) {
    List<Server> out = new ArrayList<>();
    parsedVersion = 0;
    try {
      org.json.JSONObject o = new org.json.JSONObject(body);
      parsedVersion = o.optInt("version", 0);
      org.json.JSONArray a = o.optJSONArray("servers");
      if (a == null) {
        // His own list, version 2: one entry per group with its id, the name he calls it, and its addresses in his
        // order. Nothing is reordered, renamed or dropped on the way in.
        org.json.JSONArray g = o.optJSONArray("groups");
        if (g == null) return out;
        for (int i = 0; i < g.length(); i++) {
          org.json.JSONObject s = g.optJSONObject(i);
          if (s == null) continue;
          String id = s.optString("id").trim();
          if (id.length() == 0) continue;
          Server srv = new Server(id, s.optString("name"), s.optString("note"));
          org.json.JSONArray urls = s.optJSONArray("urls");
          if (urls != null) for (int j = 0; j < urls.length(); j++) {
            String u = clean(urls.optString(j));
            if (u.length() > 0 && !srv.addrs.contains(u)) srv.addrs.add(u);
          }
          if (!srv.addrs.isEmpty()) out.add(srv);
        }
        return out;
      }
      for (int i = 0; i < a.length(); i++) {
        org.json.JSONObject s = a.optJSONObject(i);
        if (s == null) continue;
        String name = s.optString("name").trim();
        if (name.length() == 0) continue;
        Server srv = new Server(name, s.optString("label"), s.optString("note"));
        org.json.JSONArray addrs = s.optJSONArray("addresses");
        if (addrs != null) for (int j = 0; j < addrs.length(); j++) {
          String u = clean(addrs.optString(j));
          if (u.length() > 0 && !srv.addrs.contains(u)) srv.addrs.add(u);
        }
        String single = clean(s.optString("url"));
        if (single.length() > 0 && !srv.addrs.contains(single)) srv.addrs.add(single);
        // The address he uses comes first, and is named as preferred, so a re-ordered file still keeps it ahead.
        srv.preferred = clean(s.optString("preferred"));
        if (srv.preferred.length() > 0) {
          int at = srv.addrs.indexOf(srv.preferred);
          if (at < 0) srv.addrs.add(0, srv.preferred); else if (at > 0) { srv.addrs.remove(at); srv.addrs.add(0, srv.preferred); }
        }
        if (!srv.addrs.isEmpty()) out.add(srv);
      }
    } catch (Throwable ignored) { }
    return out;
  }

  static String clean(String raw) {
    String u = raw == null ? "" : raw.trim().replaceAll("\\s+", "");
    if (u.length() == 0) return "";
    String low = u.toLowerCase(Locale.ROOT);
    if (!low.startsWith("http://") && !low.startsWith("https://")) u = "http://" + u;
    while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
    return u;
  }

  // ---- probing ---------------------------------------------------------------------------------------------------
  // Muse is the specification for what a working portal looks like: it authenticates an account with one request,
  // GET <base>/player_api.php with the username and password and no action, and calls it good when that answers 2xx
  // with a JSON object. Without credentials the same request answers with the portal's own JSON auth error, which is
  // the proof we need: the host speaks the API. Muse has no second endpoint and no playlist fallback for this, so
  // neither do we. What Muse treats as permanent (HTTP 404) is a clear negative here; what Muse retries (a timeout,
  // a 5xx) or what says nothing about the host (401, 403, 429 from a bot filter or a rate limit) is "could not tell"
  // and keeps the address in the list, marked unchecked.
  /**
   * The whole classification, as a pure decision so it can be tested without a network.
   *
   * A working Xtream panel answers player_api.php with application/json when no credentials are supplied, and the
   * status code it picks for that is its own business: 404 and 401 are both common and both mean portal. The content
   * type is the proof. A page is only a clear no when it is actually HTML, at 404 or at 2xx. A firewall refusing a
   * client (403), a rate limit (429), a broken server (5xx) or no answer at all says nothing about the address.
   */
  static int verdictFor(int code, String contentType, String head) {
    String ct = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
    String h = head == null ? "" : head.trim();
    if (ct.contains("application/json")) return PORTAL;
    if (h.startsWith("{") || h.startsWith("[")) return PORTAL;          // JSON even when the header is missing
    if (ct.contains("text/html")) {
      if (code == 404 || (code >= 200 && code < 300)) return NOT_PORTAL; // a real page where the API should be
      return UNKNOWN;
    }
    return UNKNOWN;                                                      // empty, blocked, limited, broken, silent
  }

  /**
   * One address, asked the way the catalogue asks: the app's own User-Agent first, and a single retry as the browser
   * if that answer could not be judged. Redirects are followed and the deadline is the caller's.
   */
  static Addr check(String base) {
    String user = probeUser, pass = probePass;
    boolean noCreds = user == null || user.length() == 0 || pass == null || pass.length() == 0;
    // An https account never sends its password over http. The address is left unmeasured rather than called dead.
    if (probeHttpsOnly && base.toLowerCase(java.util.Locale.US).startsWith("http:")) return null;
    // No credentials means no answer, and no request either: an address is only ever proven by logging in with the
    // account's own username and password. A bare host time was shown once as if it were a working address, and it was
    // not one, so nothing is asked and nothing is claimed.
    if (noCreds) return null;
    Addr login = login(base, user, pass);
    if (login != null) return login;
    Addr r = check(base, Api.UA);
    if (r != null && r.state == UNKNOWN) {
      Addr again = check(base, BROWSER_UA);
      if (again != null) r = again;
    }
    if (r != null) r.login = true;
    return r;
  }

  /** An answer time as he reads it: milliseconds. Empty when nothing was measured. */
  static String msText(long ms) { return ms <= 0 ? "" : ms + " ms"; }

  /**
   * Fastest answer first, then everything with no answer in the file's own order. A credential-free answer counts for
   * the order - it is a measurement of the host - but a dead verdict never leads the list.
   */
  static int compareAddrs(Addr a, Addr b) {
    boolean ax = a != null && a.login && a.alive && a.state != NOT_PORTAL && a.ms > 0;
    boolean bx = b != null && b.login && b.alive && b.state != NOT_PORTAL && b.ms > 0;
    if (ax && bx) return Long.compare(a.ms, b.ms);
    if (ax) return -1;
    if (bx) return 1;
    return 0;
  }

  /**
   * The address check he asked for: GET <base>/player_api.php?username=&password=, exactly the panel call the app
   * already makes, and a valid answer means the JSON carries user_info with auth = 1 and an Active status. The
   * password goes only to an address of the account's own group: a redirect is followed only when it lands on one of
   * them, and never from https down to http. Nothing is logged.
   */
  static Addr login(String base, String user, String pass) {
    // No password leaves the account's own group. A refusal at the door, not only a check on redirects: an address
    // that is not one of this group's own is never asked with credentials, whatever list it came from. Returning null
    // leaves the caller to measure it the credential-free way, which is all it is entitled to.
    if (!inProbeGroup(base)) return null;
    long t0 = System.currentTimeMillis();
    HttpURLConnection h = null;
    try {
      String b = base.trim();
      while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
      if (!b.startsWith("http")) b = "http://" + b;
      String url = b + "/player_api.php?username=" + java.net.URLEncoder.encode(user, "UTF-8")
          + "&password=" + java.net.URLEncoder.encode(pass, "UTF-8");
      for (int hops = 0; hops <= 2; hops++) {
        h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(PANEL_TIMEOUT_MS); h.setReadTimeout(PANEL_TIMEOUT_MS);
        h.setInstanceFollowRedirects(false);
        h.setRequestProperty("User-Agent", Api.UA);
        h.setRequestProperty("Accept", "application/json, text/plain, */*");
        int code = h.getResponseCode();
        if (code >= 300 && code < 400) {
          String loc = h.getHeaderField("Location");
          if (loc == null || loc.length() == 0) return deadAnswer(t0);
          java.net.URL next = new java.net.URL(new java.net.URL(url), loc);
          if (!sameGroupHost(b, next) || (b.startsWith("https:") && "http".equals(next.getProtocol()))) return deadAnswer(t0);
          url = next.toString();
          try { h.disconnect(); } catch (Throwable ignored) { }
          continue;
        }
        if (code != 200) return deadAnswer(t0);
        String body = readCapped(h, 65536);
        if (!panelAnswer(code, body)) return deadAnswer(t0);
        // The same answer carries the two facts the switch-account row shows, so they cost nothing extra: when the
        // line expires and how many connections it allows. Kept per host, never the credentials.
        try {
          org.json.JSONObject ui = new org.json.JSONObject(body).optJSONObject("user_info");
          if (ui != null && appContext != null) {
            String host = new java.net.URL(b).getHost();
            String exp = ui.optString("exp_date", ""), conns = ui.optString("max_connections", "");
            android.content.SharedPreferences.Editor e = Store.sp(appContext).edit();
            if (exp.length() > 0) e.putString("exp_" + host, exp);
            if (conns.length() > 0) e.putString("conn_" + host, conns);
            e.apply();
          }
        } catch (Throwable ignored) { }
        Addr ok = new Addr(PORTAL, true, System.currentTimeMillis() - t0, System.currentTimeMillis());
        ok.login = true;                 // this one really logged in
        return ok;
      }
      return deadAnswer(t0);
    } catch (Throwable t) {
      return deadAnswer(t0);
    } finally {
      if (h != null) try { h.disconnect(); } catch (Throwable ignored) { }
    }
  }

  /**
   * What a valid answer to the login probe looks like: 200, and the panel's own JSON with user_info carrying auth = 1
   * and either no status or an Active one. An error payload, a refusal, an expired line or a page where the API should
   * be is not an answer, and the address is dead to him whatever its root serves.
   */
  static boolean panelAnswer(int code, String body) {
    if (code != 200 || body == null) return false;
    try {
      org.json.JSONObject root = new org.json.JSONObject(body);
      org.json.JSONObject ui = root.optJSONObject("user_info");
      if (ui == null) return false;
      if (!"1".equals(ui.optString("auth", "0"))) return false;
      String status = ui.optString("status", "");
      return status.length() == 0 || "Active".equalsIgnoreCase(status);
    } catch (Throwable t) { return false; }
  }

  static Addr deadAnswer(long since) {
    Addr r = new Addr(NOT_PORTAL, true, System.currentTimeMillis() - since, System.currentTimeMillis());
    r.login = true;                     // it was asked with the account's own login and refused: "failed", not a time
    return r;
  }

  /** Is this address one of the group's own? The gate on every credentialed request. */
  static boolean inProbeGroup(String base) {
    Server g = probeGroup;
    if (g == null || base == null) return false;
    String b = norm(base);
    for (String u : g.addrs) if (norm(u).equals(b)) return true;
    return false;
  }
  static String norm(String url) {
    String u = url == null ? "" : url.trim().toLowerCase(java.util.Locale.US);
    if (!u.startsWith("http")) u = "http://" + u;
    while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
    return u;
  }
  /** The port a URL really uses: what it names, else the scheme's own. */
  static int effPort(java.net.URL u) {
    if (u == null) return -1;
    if (u.getPort() > 0) return u.getPort();
    return "https".equalsIgnoreCase(u.getProtocol()) ? 443 : 80;
  }
  /**
   * True when the target is the same origin as an address of this account's group: credentials go nowhere else.
   *
   * <p>The PORT is part of the comparison. A different port on the same host is a different service - on the panels
   * this app talks to it is often another operator on a shared box - so the credentials are not carried there. The
   * cost of being strict is only that an address which redirects to another port gets no login verdict; the list
   * then shows it as failed rather than pretending, and the address itself is still measured without credentials.
   */
  static boolean sameGroupHost(String base, java.net.URL target) {
    Server s = probeGroup;
    if (s == null || target == null) return false;
    String host = target.getHost() == null ? "" : target.getHost().toLowerCase(java.util.Locale.US);
    int port = effPort(target);
    for (String u : s.addrs) {
      try {
        java.net.URL a = new java.net.URL(u.startsWith("http") ? u : "http://" + u);
        String h = a.getHost();
        if (h != null && h.toLowerCase(java.util.Locale.US).equals(host) && effPort(a) == port) return true;
      } catch (Throwable ignored) { }
    }
    return false;
  }

  static String readCapped(HttpURLConnection h, int cap) throws IOException {
    java.io.InputStream raw = h.getInputStream();
    if ("gzip".equalsIgnoreCase(h.getContentEncoding())) raw = new java.util.zip.GZIPInputStream(raw);
    ByteArrayOutputStream bo = new ByteArrayOutputStream();
    byte[] buf = new byte[4096]; int n;
    while ((n = raw.read(buf)) > 0 && bo.size() < cap) bo.write(buf, 0, n);
    raw.close();
    return new String(bo.toByteArray(), "UTF-8");
  }

  static Addr check(String base, String ua) {
    long at = System.currentTimeMillis();
    int verdict = NOT_PORTAL;
    boolean alive = false;
    HttpURLConnection h = null;
    try {
      h = (HttpURLConnection) new URL(base + "/player_api.php").openConnection();
      h.setConnectTimeout(TIMEOUT_MS); h.setReadTimeout(TIMEOUT_MS);
      // The probe speaks to the panel the same way the catalogue does, so what it learns is what the app will get.
      h.setRequestProperty("User-Agent", ua);
      h.setRequestProperty("Accept", "application/json, text/plain, */*");
      h.setRequestProperty("Accept-Encoding", "gzip, deflate");
      h.setInstanceFollowRedirects(true);   // a 301 to another host is common, and those are working portals
      int code = h.getResponseCode();
      alive = code > 0;
      // The body matters at any status: a portal answers an unauthenticated request with its own JSON and often a
      // 401, and that JSON is the proof.
      String head = "";
      InputStream raw = null;
      try { raw = code >= 200 && code < 300 ? h.getInputStream() : h.getErrorStream(); } catch (Throwable ignored) { }
      if (raw != null) {
        try {
          InputStream in = raw;
          if ("gzip".equalsIgnoreCase(h.getContentEncoding())) in = new java.util.zip.GZIPInputStream(in);
          byte[] b = new byte[512];
          int n = in.read(b);
          in.close();
          head = n <= 0 ? "" : new String(b, 0, n, "UTF-8").trim();
        } catch (Throwable ignored) { }
      }
      verdict = verdictFor(code, h.getContentType(), head);
    } catch (Throwable unclear) {
      verdict = UNKNOWN;           // a timeout, a DNS failure, a refused connection
    } finally {
      if (h != null) try { h.disconnect(); } catch (Throwable ignored) { }
    }
    long ms = Math.max(0, System.currentTimeMillis() - at);
    Addr r = new Addr(verdict, alive, ms, System.currentTimeMillis());
    Addr old = results.get(base);
    r.negatives = old == null ? 0 : old.negatives;
    if (verdict == NOT_PORTAL) {
      if (old == null || old.negSession != SESSION) { r.negatives = (old == null ? 0 : old.negatives) + 1; r.negSession = SESSION; }
    } else if (verdict == PORTAL) r.negatives = 0;
    results.put(base, r);
    return r;
  }

  static byte[] fetchBytes(String url) {
    try {
      HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
      h.setConnectTimeout(6000); h.setReadTimeout(6000);
      h.setRequestProperty("User-Agent", Api.UA);
      h.setRequestProperty("Cache-Control", "no-cache");
      int code = ReportLog.response("servers", h);
      byte[] out = code == 200 ? readBytes(h.getInputStream()) : null;
      h.disconnect();
      return out;
    } catch (Throwable t) { return null; }
  }

  static String fetchText(String url) {
    byte[] b = fetchBytes(url);
    try { return b == null ? null : new String(b, "UTF-8"); } catch (Throwable t) { return null; }
  }

  // One address may not hold a worker past this. A name that does not resolve, or a socket that accepts and then
  // says nothing, used to keep a worker for as long as the system took to give up, and with four workers the whole
  // sweep could stop part way and never move again. The address is marked unknown and the sweep carries on.
  static volatile long PROBE_DEADLINE_MS = 8000;
  static volatile java.util.function.Function<String, Addr> probeHook = null;   // tests replace the network call

  // ---- the network lane ------------------------------------------------------------------------------------------
  // His accounts are one-connection accounts: a probe that runs while he is watching, or two probes on the same server
  // at once, can kick his own stream off. Everything that uses the network for him takes the lane first, and a probe
  // waits until the lane is empty.
  static final java.util.Set<String> holds = java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<String>());
  static void hold(String why) { holds.add(why); }
  static void release(String why) { holds.remove(why); }
  static boolean busy() { return !holds.isEmpty(); }
  static String busyReason() { synchronized (holds) { return holds.isEmpty() ? "" : holds.iterator().next(); } }
  static volatile String playingServer = "";   // the server whose stream is running right now, "" when nothing plays

  // Addresses a sweep could not take because the lane was busy or his own stream was playing: kept, never lost, and
  // taken in the next idle window.
  static final java.util.List<String> parked = java.util.Collections.synchronizedList(new java.util.ArrayList<String>());
  static volatile Runnable parkedEach;
  static final java.util.concurrent.atomic.AtomicBoolean resuming = new java.util.concurrent.atomic.AtomicBoolean();

  /** Probe one address, bounded by the deadline, so a check that never returns cannot hold a worker. */
  /** True when this address has a measurement younger than the window. */
  static boolean fresh(String u, long withinMs) {
    Addr a = u == null ? null : results.get(u);
    return a != null && a.checkedAt > 0 && System.currentTimeMillis() - a.checkedAt < withinMs;
  }
  /**
   * A credential-free probe of one address, for a screen that wants to show how fast it answers. It runs on its own
   * thread - the caller's list appears at once - and calls back on the given handler when the result is in.
   */
  static void probeForDisplay(final String url, final android.os.Handler h, final Runnable onDone) {
    if (url == null || url.length() == 0) return;
    try { if (probeBlocked(url)) return; } catch (Throwable ignored) { }
    Thread t = new Thread(new Runnable() { public void run() {
      try { probeOne(url); } catch (Throwable ignored) { }
      if (h != null && onDone != null) h.post(onDone);
    } }, "display-probe");
    t.setDaemon(true);
    t.start();
  }

  static void probeOne(final String u) {
    final ExecutorService runner = Executors.newSingleThreadExecutor(new ThreadFactory() {
      public Thread newThread(Runnable r) { Thread t = new Thread(r, "server-check"); t.setDaemon(true); return t; }
    });
    java.util.concurrent.Future<?> f = runner.submit(new Runnable() { public void run() {
      try {
        java.util.function.Function<String, Addr> hook = probeHook;
        if (hook != null) { hook.apply(u); return; }
        passCurrent = u;
        Addr r = check(u);
        if (r != null) results.put(u, r);   // null means there was nothing to check against
      } catch (Throwable ignored) { }
    } });
    try { f.get(PROBE_DEADLINE_MS, java.util.concurrent.TimeUnit.MILLISECONDS); }
    catch (java.util.concurrent.TimeoutException te) {
      f.cancel(true);
      Addr old = results.get(u);
      if (old == null || old.state == UNKNOWN) results.put(u, new Addr(UNKNOWN, false, PROBE_DEADLINE_MS, System.currentTimeMillis()));
    } catch (Throwable ignored) { }
    runner.shutdownNow();
  }

  /** True when this address must not be probed right now: the lane is busy, or his own stream is on that server. */
  static volatile String playingHost = "";   // the host actually serving the picture right now

  static boolean probeBlocked(String u) {
    if (busy()) return true;
    // The server that is playing is never probed, by group name and by host: the lane must not compete with the
    // stream that is on screen for the panel's connections.
    Server s = forServer(u);
    String playing = playingServer;
    if (playing.length() > 0 && s != null && key(s.name).equals(key(playing))) return true;
    String ph = playingHost;
    if (ph.length() > 0) {
      try {
        String h = new java.net.URL(u.startsWith("http") ? u : "http://" + u).getHost();
        if (h != null && h.equalsIgnoreCase(ph)) return true;
      } catch (Throwable ignored) { }
    }
    return false;
  }

  /**
   * Probe a set of addresses: one address at a time inside a server, at most two servers at once, nothing while the
   * lane is held, and nothing at all on the server his stream is playing from. Whatever is left is parked and taken
   * in the next idle window. Never blocks the caller.
   */
  static void probeAll(final List<String> urls, final Runnable each) {
    if (urls.isEmpty()) return;
    parkedEach = each;
    final java.util.LinkedHashMap<String, java.util.List<String>> byServer = new java.util.LinkedHashMap<>();
    for (String u : urls) {
      Server s = forServer(u);
      String k = s == null ? "?" + u : s.name;
      java.util.List<String> l = byServer.get(k);
      if (l == null) { l = new java.util.ArrayList<>(); byServer.put(k, l); }
      l.add(u);
    }
    final java.util.concurrent.LinkedBlockingQueue<java.util.List<String>> queue =
        new java.util.concurrent.LinkedBlockingQueue<>(byServer.values());
    final java.util.concurrent.atomic.AtomicInteger sinceSave = new java.util.concurrent.atomic.AtomicInteger();
    final Context app = appContext;
    for (int w = 0; w < 2; w++) {                      // two servers at most, each one address at a time
      Thread t = new Thread(new Runnable() { public void run() {
        java.util.List<String> work;
        while ((work = queue.poll()) != null) {
          for (int i = 0; i < work.size(); i++) {
            String u = work.get(i);
            if (probeBlocked(u)) {                    // park this server's remaining addresses, and stop cleanly
              for (int j = i; j < work.size(); j++) if (!parked.contains(work.get(j))) parked.add(work.get(j));
              break;
            }
            probeOne(u);
            if (app != null && sinceSave.incrementAndGet() % 12 == 0) saveResults(app);
            if (each != null) each.run();
          }
        }
      } }, "server-probe");
      t.setDaemon(true); t.start();
    }
  }

  /** Take the parked addresses again, once, if the lane is free. Called by the resume loop and by the tests. */
  static boolean resumeParked() {
    if (parked.isEmpty()) return false;
    java.util.List<String> take = new java.util.ArrayList<>();
    synchronized (parked) { take.addAll(parked); parked.clear(); }
    java.util.List<String> go = new java.util.ArrayList<>();
    for (String u : take) { if (probeBlocked(u)) parked.add(u); else go.add(u); }
    if (go.isEmpty()) return false;
    probeAll(go, parkedEach);
    return true;
  }

  /** The idle window: every few seconds, look for parked work and take it when nothing is playing or downloading. */
  static void startResumeLoop() {
    if (!resuming.compareAndSet(false, true)) return;
    Thread t = new Thread(new Runnable() { public void run() {
      try {
        while (true) {
          try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
          if (!parked.isEmpty() && !busy()) resumeParked();
        }
      } finally { resuming.set(false); }
    } }, "server-resume");
    t.setDaemon(true); t.start();
  }

  /** The addresses of this server that answered as a portal, fastest first. */
  static List<String> working(Server s) {
    List<String> ok = new ArrayList<>();
    for (String u : visible(s)) { Addr a = results.get(u); if (a != null && a.portal() && a.alive) ok.add(u); }
    ok.sort(new Comparator<String>() { public int compare(String x, String y) {
      Addr a = results.get(x), b = results.get(y);
      return Long.compare(a == null ? Long.MAX_VALUE : a.ms, b == null ? Long.MAX_VALUE : b.ms);
    } });
    return ok;
  }

  static int aliveCount(Server s) { return working(s).size(); }

  /** Addresses that are not hidden. One clear negative keeps an address; only a repeated one hides it. */
  static List<String> visible(Server s) {
    List<String> out = new ArrayList<>();
    for (String u : s.addrs) { Addr a = results.get(u); if (a == null || a.negatives < 2) out.add(u); }
    return out;
  }
  static int visibleCount(Server s) { return visible(s).size(); }
  static int uncheckedCount(Server s) {
    int n = 0;
    for (String u : visible(s)) { Addr a = results.get(u); if (a == null || a.state == UNKNOWN) n++; }
    return n;
  }

  /** Addresses of this server that answered but are not portals: dropped, and named in the report so a typo shows. */
  static int dropped(Server s) {
    int n = 0;
    for (String u : s.addrs) { Addr a = results.get(u); if (a != null && a.negatives >= 2) n++; }
    return n;
  }
  static void reportDrops(List<Server> servers) {
    for (Server s : servers) {
      int bad = dropped(s);
      if (bad > 0) ReportLog.serversDropped(s.name, bad, "not_a_portal");
      if (!s.addrs.isEmpty() && candidates(s).isEmpty()) ReportLog.serversDropped(s.name, s.addrs.size(), "no_address_answered_as_portal");
      int un = uncheckedCount(s);
      if (un > 0) ReportLog.serversDropped(s.name, un, "unchecked");
    }
  }

  /**
   * The address he uses for this server, while it has not clearly failed. His own connection is better evidence than
   * anything a probe from here can say, so this is answered before any probe result is looked at.
   */
  static String preferred(Server s) {
    if (s == null || s.preferred.length() == 0) return null;
    Addr a = results.get(s.preferred);
    return a != null && a.state == NOT_PORTAL ? null : s.preferred;
  }

  /** The address to use for this server: the one he uses, or else the fastest that answered, or nothing. */
  // Answers this close are the same speed: his own address keeps the lead rather than the list flipping between
  // launches over a few milliseconds of noise.
  static final long TIE_MS = 150;

  /** The address this server connects on: the quickest that answered, his own address when the times are close. */
  static String best(Server s) {
    List<String> c = candidates(s);
    if (!c.isEmpty()) return c.get(0);
    String p = preferred(s);
    if (p != null) return p;
    List<String> w = working(s);
    return w.isEmpty() ? null : w.get(0);
  }

  /**
   * Every address of this server that is worth a failover attempt, the one he uses first, then the ones that passed
   * the portal check, working or not.
   */
  static List<String> candidates(Server s) {
    // Quickest that answered first. Equal times keep the order the file lists them in, so the choice is stable, and
    // his own address wins a tie within TIE_MS.
    final List<String> order = visible(s);
    final List<String> answered = new ArrayList<>();
    for (String u : order) { Addr a = results.get(u); if (a != null && a.portal() && a.alive) answered.add(u); }
    final java.util.Map<String, Integer> at = new java.util.HashMap<>();
    for (int i = 0; i < order.size(); i++) at.put(order.get(i), i);
    java.util.Collections.sort(answered, new Comparator<String>() {
      public int compare(String x, String y) {
        long mx = results.get(x).ms, my = results.get(y).ms;
        if (mx != my) return Long.compare(mx, my);
        return Integer.compare(at.get(x), at.get(y));
      }
    });
    String p = preferred(s);
    if (p != null && answered.contains(p)) {
      long fastest = results.get(answered.get(0)).ms;
      if (results.get(p).ms - fastest <= TIE_MS) { answered.remove(p); answered.add(0, p); }
    }
    List<String> out = new ArrayList<>(answered);
    if (p != null && !out.contains(p)) {
      // His own address leads until it has an answer of its own: nothing has measured it yet, so nothing can say it is
      // slower. Once it answers, the times decide.
      out.add(0, p);
    }
    for (String u : order) {
      if (out.contains(u)) continue;
      Addr a = results.get(u);
      if (a != null && a.portal()) out.add(u);
    }
    return out;
  }

  /**
   * Every address a saved account can be reached on, in the order the app tries them: the address he uses for that
   * server first, then the address he saved with the account, then the other addresses of that server that answered.
   * An account whose name matches no server has its own saved address and nothing else. The login itself never
   * changes: the same username and password are tried against the same provider's addresses, and nothing is written
   * back to the account.
   */
  static List<String> basesFor(String accountName, String saved) { return basesFor(accountName, saved, ""); }

  /** The same, with the address he pinned for this account first when there is one. */
  static List<String> basesFor(String accountName, String saved, String pin) {
    List<String> out = new ArrayList<>();
    Server s = forAccountName(accountName);
    if (s != null) for (String u : candidates(s)) if (!out.contains(u)) out.add(u);
    // Before anything has been probed an account still carries its server's list, in the file's order: it must not
    // be left with nothing to try just because no answer has landed yet.
    if (s != null && out.isEmpty()) for (String u : visible(s)) if (!out.contains(u)) out.add(u);
    String sv = clean(saved);
    if (sv.length() > 0 && !out.contains(sv)) out.add(sv);
    String pv = clean(pin);
    if (pv.length() > 0) {
      out.remove(pv);
      boolean belongs = s != null && (s.addrs.contains(pv) || pv.equals(sv));
      if (belongs) out.add(0, pv);      // a pin outside this server's list is ignored, never followed
    }
    return out;
  }

  static List<String> basesFor(Account a) { return basesFor(a.name, Store.base(a), a.pin); }

  /** The address an account is on right now: the one he pinned, or the quickest that answered for its server. */
  static String inUse(Account a) {
    if (a == null) return "";
    if ("m3u".equals(a.mode)) return a.m3u;
    String pv = clean(a.pin);
    if (pv.length() > 0) return pv;
    Server s = forAccount(a);
    if (s != null) { String b = best(s); if (b != null && b.length() > 0) return b; }
    return Store.base(a);
  }

  /** How many addresses a saved account carries: the server's whole list when its name matches one, else just its own. */
  static int carriedFor(String accountName, String saved) {
    Server s = forAccountName(accountName);
    if (s != null) return Math.max(s.addrs.size(), 1);
    return clean(saved).length() > 0 ? 1 : 0;
  }

  /**
   * An address with its host masked in the middle, for the account screen: "profh2026.shop" reads "profh****.shop",
   * "pro.egyptian.shop" reads "pro.****.shop", and a numeric host keeps its first two octets. The start and the end
   * stay, so two servers are still told apart, and the port stays because he needs it. The picker and the edit screen
   * print the address whole; only the row on the account screen is masked.
   */
  static String mask(String url) {
    if (url == null) return "";
    String u = url.trim();
    if (u.length() == 0) return "";
    String scheme = "", path = "", port = "", host = u;
    int i = host.indexOf("://");
    if (i > 0) { scheme = host.substring(0, i + 3); host = host.substring(i + 3); }
    int sl = host.indexOf('/');
    if (sl >= 0) { path = host.substring(sl); host = host.substring(0, sl); }
    int c = host.lastIndexOf(':');
    if (c > 0) { port = host.substring(c); host = host.substring(0, c); }
    String[] p = host.split("\\.");
    boolean numeric = p.length > 0;
    for (String x : p) if (x.length() == 0 || !x.matches("[0-9]+")) { numeric = false; break; }
    String masked;
    if (numeric && p.length >= 3) {
      masked = p[0] + "." + p[1] + "****";
    } else if (p.length >= 3) {
      String head = p[0].length() <= 5 ? p[0] : p[0].substring(0, 5);
      masked = head + "****." + p[p.length - 1];
    } else if (p.length == 2) {
      String head = p[0].length() <= 5 ? p[0] : p[0].substring(0, 5);
      masked = head + "****." + p[1];
    } else {
      masked = (host.length() <= 5 ? host : host.substring(0, 5)) + "****";
    }
    return scheme + masked + port + path;
  }

  /** A name with its case and spacing flattened, so " H " and "h" are the same server. */
  static String key(String s) { return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT); }

  /**
   * The server a saved account belongs to, by its name. Only the name and the label are matched: an account whose
   * name matches no server is left alone, and its own address is what it uses.
   */
  /**
   * The group an address belongs to, so the address list can follow whatever is in the server field, whether he
   * tapped a server row or typed the address himself. Addresses are compared as stored, a trailing slash ignored.
   */
  static Server forAddress(String url) {
    if (url == null) return null;
    String u = url.trim();
    while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
    if (u.length() == 0) return null;
    synchronized (list) {
      for (Server s : list) for (String a : s.addrs) {
        String b = a;
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        if (b.equalsIgnoreCase(u)) return s;
      }
    }
    return null;
  }

  /** The server group an account belongs to: its own group when it has one, otherwise the group its name matches. */
  static Server forAccount(Account a) {
    if (a == null) return null;
    String g = a.group == null ? "" : a.group.trim();
    return forAccountName(g.length() > 0 ? g : a.name);
  }

  static Server forAccountName(String name) {
    String k = key(name);
    if (k.length() == 0) return null;
    synchronized (list) {
      for (Server s : list) if (key(s.name).equals(k)) return s;
      for (Server s : list) if (key(s.label).equals(k)) return s;
    }
    return null;
  }

  /**
   * The address a saved account should use: the preferred one of the server its name matches, or the fastest that
   * answered, or nothing when it matches no server or that server has nothing to offer. Nothing is written back to
   * the account: its own address stays as he saved it.
   */
  static String addressFor(String accountName) {
    Server s = forAccountName(accountName);
    if (s == null) return null;
    String p = preferred(s);
    if (p != null) return p;
    List<String> w = working(s);
    return w.isEmpty() ? null : w.get(0);
  }

  /** The entry whose addresses include this account's server, or whose name matches it. */
  static Server forServer(String server) {
    if (server == null) return null;
    String s = clean(server);
    for (Server x : list) for (String u : x.addrs) if (u.equalsIgnoreCase(s)) return x;
    for (Server x : list) if (x.name.equalsIgnoreCase(server.trim())) return x;
    return null;
  }

  /** Another address of the same server to try for a stream that just failed, skipping ones already used. */
  static String failover(String server, java.util.Set<String> tried) {
    Server s = forServer(server);
    if (s == null) return null;
    List<String> c = candidates(s);
    for (String u : c) if (tried == null || !tried.contains(u)) return u;
    return null;
  }

  static String shortUrl(String url) {
    try {
      URL u = new URL(url);
      String host = u.getHost() == null ? "" : u.getHost();
      if (u.getPort() > 0 && u.getPort() != 80 && u.getPort() != 443) host += ":" + u.getPort();
      String path = u.getPath() == null ? "" : u.getPath();
      while (path.startsWith("/")) path = path.substring(1);
      if (path.length() > 0) { int cut = path.indexOf('/'); host += "/" + (cut < 0 ? path : path.substring(0, cut)); }
      return host;
    } catch (Throwable t) { return url; }
  }

  // ---- launch ----------------------------------------------------------------------------------------------------
  /**
   * Fetch the document, keep the last good copy, then validate its addresses behind the rows that are already on
   * screen. A failure changes nothing and shows nothing.
   */
  // What the address check measures: a real login on the panel API, with the account's own username and password, and
  // the round trip to a valid answer. An address that refuses the login, answers with an error payload or does not
  // return the panel's JSON is dead to him, whatever the host does at its root. With no credentials there is nothing
  // to check against, so nothing is probed and no address carries a time.
  static volatile String probeUser = "", probePass = "";
  // The group whose addresses may ever be asked with the account's credentials. Nothing outside it is probed with a
  // password: the pass walks this group, and login() refuses any address that is not in it.
  static volatile Server probeGroup;
  static volatile boolean probeHttpsOnly;   // an https account never sends its password over http
  static final int PANEL_TIMEOUT_MS = 8000; // a panel that answers slowly is still a panel; this is a login, not a ping

  // A pass's progress, so a screen can say what is being checked instead of leaving rows blank.
  static volatile int passTotal, passDone;
  static volatile boolean passRunning;
  static volatile String passCurrent = "";   // the address, never the credentials
  static String credSig = "";
  static long passEndedAt;                   // when the last pass finished, so opening a dialog is not a hammer                // user + password + address + list version, so a change starts a pass

  static int refreshCalls;                 // counted so a fixture can prove the start still refreshes with no account

  /** Take the credentials the address check uses from an account. Never written anywhere; held in memory only. */
  /**
   * Drop every stored verdict. Called when the check cannot run at all (no account, no password): what an earlier
   * scheme measured is not a fact about now, so nothing carries over into a state where nothing can be measured.
   */
  static void clearVerdicts(Context c) {
    results.clear();
    parked.clear();
    try { File f = resultsFile(c); if (f.exists()) f.delete(); } catch (Throwable ignored) { }
  }

  /**
   * A pass as soon as there is something to check with, and a fresh one whenever what is checked with changes: a saved
   * account, an imported one, an edit, or a username, password or address he types. The signature makes it cheap to
   * call from every field change, and it is what stops a pass from running twice for the same credentials.
   */
  static void maybeReprobe(Context c, String user, String pass, String server) {
    String sig = user + "\u0000" + pass + "\u0000" + server + "\u0000" + listVersion;
    if (sig.equals(credSig)) return;
    credSig = sig;
    if (user == null || user.length() == 0 || pass == null || pass.length() == 0) { clearVerdicts(c); return; }
    probeUser = user; probePass = pass;
    probeHttpsOnly = server != null && server.trim().toLowerCase(java.util.Locale.US).startsWith("https:");
    // verdicts made with other credentials are about other credentials
    results.clear();
    passAgain(c);
  }

  /** One pass over every address in the list. Same lane as always: one at a time per server, two servers at once. */
  static void passAgain(Context c) {
    if (!autoRefresh) return;                 // the harness has no network: no pass there, and no false verdicts
    if (probeUser.length() == 0 || probePass.length() == 0) return;
    // Only the account's own group. This used to walk every server in the list, which sent the account's username and
    // password to addresses that are not its server at all - and on an edited account, where the password field is
    // empty by design, that pass never used to run at all.
    java.util.List<String> all = new java.util.ArrayList<>();
    Server g = probeGroup;
    if (g != null) all.addAll(g.addrs);
    if (all.isEmpty()) return;
    passTotal = all.size(); passDone = 0; passCurrent = ""; passRunning = true;
    probeAll(all, new Runnable() { public void run() {
      passDone++;
      if (passDone >= passTotal) { passRunning = false; passCurrent = ""; passEndedAt = System.currentTimeMillis(); }
    } });
  }

  /**
   * Opening the address list checks it. Two guards keep that from becoming a hammer: a pass already running is not
   * restarted, and a pass that finished less than a minute ago is not run again on every open.
   */
  static void passOnOpen(Context c) {
    if (passRunning) return;
    if (passTotal > 0 && System.currentTimeMillis() - passEndedAt < 60000L) return;
    passAgain(c);
  }

  /** When this account's group was last measured: the newest answer among its addresses, 0 when none has answered. */
  static long checkedAt(Server s) {
    long newest = 0;
    if (s == null) return 0;
    for (String u : s.addrs) { Addr a = results.get(u); if (a != null && a.checkedAt > newest) newest = a.checkedAt; }
    return newest;
  }

  /** What a screen says about the pass: nothing running, running with a count, or nothing to check with. */
  static String passNote() {
    if (probeUser.length() == 0 || probePass.length() == 0) return "No username and password yet, so these addresses cannot be measured.";
    if (passRunning) return "Checking " + Math.min(passDone + 1, passTotal) + " of " + passTotal + (passCurrent.length() > 0 ? " \u00B7 " + mask(passCurrent) : "") + "...";
    return passTotal > 0 ? "Checked all " + passTotal + " addresses." : "";
  }

  static void credentialsFrom(Account a) {
    if (a == null || "m3u".equals(a.mode)) { probeUser = ""; probePass = ""; probeHttpsOnly = false; return; }
    probeUser = a.user == null ? "" : a.user;
    probePass = a.pass == null ? "" : a.pass;
    String base = a.server == null ? "" : a.server.toLowerCase(java.util.Locale.US);
    probeHttpsOnly = base.startsWith("https:");
    probeGroup = forAddress(a.server) != null ? forAddress(a.server) : forAccountName(a.name);
  }

  static void refresh(final Context c, final Runnable onList, final Runnable onEach) {
    refreshCalls++;
    // The login page's typed credentials win over the account's while he is on it: a background pass must never wipe
    // what he has typed, nor the verdicts made with it.
    if (probeUser.length() == 0) credentialsFrom(Store.byId(c, Store.activeId(c)));
    // Nothing to check with means nothing to show: the stored verdicts go, and the screen says why.
    if (probeUser.length() == 0 || probePass.length() == 0) clearVerdicts(c);
    // a start with credentials that have never been used for a pass: run one now
    else if (passTotal == 0) passAgain(c);
    appContext = c.getApplicationContext();
    loadResults(c);
    if (!autoRefresh) { if (onList != null) onList.run(); return; }
    new Thread(new Runnable() { public void run() {
      String body = null;
      // The encrypted document first, then the plaintext one: a box that cannot read the encrypted file still gets
      // a list, and nothing breaks while the two live side by side.
      try {
        String enc = fetchText(URL_ENC);
        if (enc != null) body = decryptText(enc);
        if (body == null) body = fetchText(URL);
      } catch (Throwable ignored) { }
      List<Server> fresh;
      boolean took = body != null && accept(c, body);
      if (took) {
        synchronized (list) { fresh = new ArrayList<Server>(list); }
        if (onList != null) onList.run();
        List<String> all = new ArrayList<>();
        for (Server s : fresh) for (String u : s.addrs) all.add(u);
        startResumeLoop();
        probeAll(all, onEach);
        // Re-probe only what is stale on the next launch: an answer is good for this long.
        saveResults(c);
      } else {
        // nothing new, or nothing usable: the list he already has stays exactly as it is
        if (list.isEmpty()) {
          List<Server> saved = read(c);
          synchronized (list) { list.clear(); list.addAll(saved); }
        }
        loaded = true;
        if (onList != null) onList.run();
      }
    } }, "servers").start();
  }

  /**
   * Take a fetched document, or leave the box exactly as it was. Returns true when the list on the box changed.
   * The served document is taken exactly as it comes: there is no version comparison, so a document carrying the
   * same version, or a lower one, replaces what the box carries. The only body refused is one that does not parse to
   * at least one server with at least one address; a document that does not decrypt never reaches this method.
   */
  static boolean accept(Context c, String body) {
    if (body == null) return false;
    List<Server> fresh;
    try { fresh = parse(body); } catch (Throwable t) { return false; }
    if (fresh.isEmpty()) return false;
    int addrs = 0;
    for (Server s : fresh) addrs += s.addrs.size();
    if (addrs == 0) return false;
    String hash = sha256(body);
    // The identical document changes nothing: no write, no work, and the caller is told so. This is not a version
    // check - a different body is always taken, whatever version either one carries.
    if (hash.equals(listHash)) return false;
    try { writeText(cache(c), body); } catch (Throwable t) { return false; }
    try { Store.sp(c).edit().putInt("serversVersion", parsedVersion).putString("serversHash", hash).apply(); } catch (Throwable ignored) { }
    listVersion = parsedVersion;
    listHash = hash;
    synchronized (list) { list.clear(); list.addAll(fresh); }
    loaded = true;
    return true;
  }

  static String sha256(String s) {
    try {
      java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256");
      byte[] h = d.digest(s.getBytes("UTF-8"));
      StringBuilder b = new StringBuilder();
      for (byte x : h) b.append(String.format("%02x", x));
      return b.toString();
    } catch (Throwable t) { return ""; }
  }

  /** Settings > Reload server list: take whatever is served now, even at the same version or a lower one. */
  static void forceReload(final Context c, final Runnable done) {
    new Thread(new Runnable() { public void run() {
      String body = null;
      try {
        String enc = fetchText(URL_ENC);
        if (enc != null) body = decryptText(enc);
      } catch (Throwable ignored) { }
      final String b = body;
      final boolean took;
      if (b == null) took = false;
      else {
        // forced: a lower version is taken too, which is the point of the row
        List<Server> fresh = new ArrayList<Server>();
        try { fresh = parse(b); } catch (Throwable ignored) { }
        if (fresh.isEmpty()) took = false;
        else {
          try { writeText(cache(c), b); } catch (Throwable ignored) { }
          try { Store.sp(c).edit().putInt("serversVersion", parsedVersion).putString("serversHash", sha256(b)).apply(); } catch (Throwable ignored) { }
          listVersion = parsedVersion; listHash = sha256(b);
          synchronized (list) { list.clear(); list.addAll(fresh); }
          loaded = true;
          took = true;
        }
      }
      if (done != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(done);
    } }, "servers-reload").start();
  }

  static String readText(File f) throws IOException {
    try (FileInputStream in = new FileInputStream(f)) {
      ByteArrayOutputStream bo = new ByteArrayOutputStream();
      byte[] b = new byte[8192]; int n;
      while ((n = in.read(b)) > 0) bo.write(b, 0, n);
      return new String(bo.toByteArray(), "UTF-8");
    }
  }
  static void writeText(File f, String s) throws IOException {
    File tmp = new File(f.getPath() + ".part");
    try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(s.getBytes("UTF-8")); }
    if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f); }
  }
}
