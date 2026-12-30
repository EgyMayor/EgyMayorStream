package com.egymayor.tv;
import android.content.Context;
import android.util.JsonReader;
import android.util.JsonToken;
import java.io.*;
import java.net.*;
import java.util.*;

class Api {
  static final String UA = "EgyMayorTV/3.1 (Android)";

  // Our own name, the way Muse sends its own: a panel can treat a library name differently from an app name, and this is
  // the string the app is. The two alternatives stay in the menu for a panel that prefers a name it knows.
  static final String APP_UA = "EgyMayorStream/1.1 (Android)";
  static final String[] UAS = {APP_UA, "VLC/3.0.20 LibVLC/3.0.20", "TiviMate/4.7.0 (Linux; Android 10)"};
  static final String[] UA_NAMES = {"Media3", "VLC", "TiviMate"};
  // Pre-check: ask for the first byte. Returns {httpCode (0 = network error), text}
  static String[] probe(String url, String ua) { return probe(url, ua, 8000, 8000); }
  // the player's own check uses shorter timeouts: one round of three names has to finish in about half a minute
  // The request currently on the wire, so Cancel can close it instead of leaving it to time out. A panel that counts
  // connections sees a closed socket the moment he presses Cancel, not one that lives on for another few seconds.
  static volatile java.net.HttpURLConnection inFlight;
  static void track(java.net.HttpURLConnection c) { inFlight = c; }
  static void untrack(java.net.HttpURLConnection c) { if (inFlight == c) inFlight = null; }
  static void abortInFlight() {
    java.net.HttpURLConnection c = inFlight; inFlight = null;
    if (c != null) { try { c.disconnect(); } catch (Throwable ignored) { } }
  }

  static String[] probe(String url, String ua, int connectMs, int readMs) {
    HttpURLConnection c = null;
    try {
      String u = url;
      for (int i = 0; i < 5; i++) {
        c = (HttpURLConnection) new URL(u).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(connectMs); c.setReadTimeout(readMs);
        c.setRequestProperty("User-Agent", ua);
        c.setRequestProperty("Range", "bytes=0-0");
        track(c);
        int code = ReportLog.response("catalogue", c);
        if (code >= 300 && code < 400) {
          String loc = c.getHeaderField("Location"); c.disconnect();
          if (loc == null) return new String[]{String.valueOf(code), "redirect without location"};
          u = new URL(new URL(u), loc).toString(); continue;
        }
        String cr = c.getHeaderField("Content-Range"), cl = c.getHeaderField("Content-Length");
        untrack(c); c.disconnect();
        return new String[]{String.valueOf(code), "len=" + (cr != null ? cr : cl)};
      }
      return new String[]{"0", "too many redirects"};
    } catch (Throwable t) {
      return new String[]{"0", t.getClass().getSimpleName() + (t.getMessage() != null ? ": " + t.getMessage() : "")};
    } finally {
      // the connection is dropped on every path, the exception one included, rather than on the paths that remember
      try { if (c != null) { untrack(c); c.disconnect(); } } catch (Throwable x) { }
    }
  }

  static InputStream open(String url) throws IOException {return open(url,null);}
  static InputStream open(String url,CatalogueProgress progress) throws IOException {
    String u = url;
    for (int i = 0; i < 6; i++) {
      HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
      boolean handed = false;
      try {
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", UA);
        if(progress!=null)progress.request();
        int code = ReportLog.response("catalogue", c);
        if (code >= 300 && code < 400) {
          String loc = c.getHeaderField("Location");
          if (loc == null) throw new IOException("Redirect without location");
          u = nextUrl(u, loc);
          continue;
        }
        if (code != 200) throw new IOException("HTTP " + code);   // a refused fetch used to leave its socket open
        InputStream in = c.getInputStream();
        handed = true;                                            // the caller closes this stream, and with it the connection
        return in;
      } finally {
        if (!handed) try { c.disconnect(); } catch (Throwable x) { }
      }
    }
    throw new IOException("Too many redirects");
  }

  /**
   * Where a redirect leads. A hop that stays on the same host and port keeps the whole address, query included. A hop
   * to another host drops the account's username and password from the query, because that is where its login travels:
   * a redirect must never hand them to a host that is not the one being fetched. Everything else in the query is kept,
   * so a signed or ticketed redirect still lands where it was sent and an unauthenticated fetch is unaffected.
   */
  static String nextUrl(String current, String location) {
    try {
      URL from = new URL(current);
      URL to = new URL(from, location);
      String h1 = from.getHost() == null ? "" : from.getHost().toLowerCase(Locale.ROOT);
      String h2 = to.getHost() == null ? "" : to.getHost().toLowerCase(Locale.ROOT);
      int p1 = from.getPort() < 0 ? from.getDefaultPort() : from.getPort();
      int p2 = to.getPort() < 0 ? to.getDefaultPort() : to.getPort();
      if (h1.equals(h2) && p1 == p2) return to.toString();
      String q = to.getQuery();
      if (q == null || q.length() == 0) return to.toString();
      StringBuilder keep = new StringBuilder();
      for (String pair : q.split("&")) {
        if (pair.length() == 0) continue;
        int eq = pair.indexOf('=');
        String k = (eq < 0 ? pair : pair.substring(0, eq)).toLowerCase(Locale.ROOT);
        if (k.equals("username") || k.equals("password")) continue;
        if (keep.length() > 0) keep.append('&');
        keep.append(pair);
      }
      String f = to.getFile() == null ? "" : to.getFile();
      int qi = f.indexOf('?');
      String path = qi < 0 ? f : f.substring(0, qi);
      String tail = keep.length() == 0 ? path : path + "?" + keep;
      return new URL(to.getProtocol(), to.getHost(), to.getPort(), tail).toString();
    } catch (Throwable t) { return location; }
  }

  static String api(Account a, String action, String extra) { return apiAt(Store.base(a), a, action, extra); }
  static String apiAt(String base, Account a, String action, String extra) {
    return base + "/player_api.php?username=" + Store.enc(a.user) + "&password=" + Store.enc(a.pass)
        + (action == null ? "" : "&action=" + action) + (extra == null ? "" : extra);
  }

  /**
   * The account's own address first, then the other addresses of the server its name matches, all with the same
   * username and password. A server that refuses the login is not retried elsewhere: only an address that could not
   * be reached at all passes the request on to the next one. A file playlist has one address.
   */
  static InputStream openApi(Account a, String action, String extra, CatalogueProgress p) throws IOException {
    java.util.List<String> bases = loginBases(a);
    if (bases.isEmpty()) throw new IOException("No address for this account");
    IOException last = null;
    for (String b : bases) {
      try { return open(apiAt(b, a, action, extra), p); }
      catch (IOException e) { last = e; }
    }
    throw last != null ? last : new IOException("No address for this account");
  }

  /**
   * The addresses this account's login is sent to, in the order they are tried: his own saved address and every
   * address of the server its name matches, exactly as they come from Servers.basesFor. A redirect to another host
   * still drops the login (nextUrl), but the address list itself is not filtered: he chose the fastest address, and
   * an account whose group answers on both http and https is reached on whichever of them is quickest.
   */
  static java.util.List<String> loginBases(Account a) {
    return "m3u".equals(a.mode)
        ? java.util.Collections.singletonList(Store.base(a))
        : Servers.basesFor(a);
  }

  static String str(JsonReader r) throws IOException {
    JsonToken t = r.peek();
    if (t == JsonToken.NULL) { r.nextNull(); return ""; }
    if (t == JsonToken.BOOLEAN) return String.valueOf(r.nextBoolean());
    if (t == JsonToken.BEGIN_ARRAY || t == JsonToken.BEGIN_OBJECT) { r.skipValue(); return ""; }
    return r.nextString();
  }
  static String friendly(Throwable e) {
    String m = String.valueOf(e.getMessage());
    if (e instanceof java.net.UnknownHostException) return "Cannot find the server. Check the address and your internet.";
    if (e instanceof java.net.SocketTimeoutException) return "The server took too long to answer. Try Refresh.";
    if (e instanceof java.net.ConnectException) return "Cannot connect to the server.";
    if (e instanceof OutOfMemoryError) return "Not enough memory for this list on this device. Try one account at a time.";
    if (m.startsWith("HTTP 4")) return "Server refused the request (" + m + "). Check your login.";
    if (m.startsWith("HTTP 5")) return "Server error (" + m + "). Try again later.";
    return m;
  }
  static String clean(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim(); }

  // Returns null on success, or error text
  static String auth(Account a) {
    Servers.hold("logging in");
    try (InputStream in = openApi(a, null, null, null); JsonReader r = new JsonReader(new InputStreamReader(in, "UTF-8"))) {
      String auth = "", status = "", exp = "", cons = "", max = "";
      r.beginObject();
      while (r.hasNext()) {
        String n = r.nextName();
        if (n.equals("user_info") && r.peek() == JsonToken.BEGIN_OBJECT) {
          r.beginObject();
          while (r.hasNext()) {
            String k = r.nextName();
            if (k.equals("auth")) auth = str(r);
            else if (k.equals("status")) status = str(r);
            else if (k.equals("exp_date")) exp = str(r);
            else if (k.equals("active_cons")) cons = str(r);
            else if (k.equals("max_connections")) max = str(r);
            else r.skipValue();
          }
          r.endObject();
        } else r.skipValue();
      }
      r.close();
      // the panel data he already paid a request for: kept per account, so the account screen can show the expiry and
      // the connection count without asking the server again
      try {
        long e = exp.length() == 0 || exp.equals("null") ? -1 : Long.parseLong(exp.trim());
        int cs = cons.length() == 0 || cons.equals("null") ? -1 : Integer.parseInt(cons.trim());
        int mx = max.length() == 0 || max.equals("null") ? -1 : Integer.parseInt(max.trim());
        Store.setAcctInfo(Store.ctx, a.id, e, status, cs, mx);
      } catch (Throwable t) { }
      if (auth.equals("0") || auth.equals("false")) return "Login rejected by server";
      if (status.length() > 0 && !status.equalsIgnoreCase("Active")) return "Account status: " + status;
      if (auth.length() == 0) return "Unexpected server reply (not an Xtream server?)";
      return null;
    } catch (Exception e) { return "Connection failed: " + friendly(e); }
    finally { Servers.release("logging in"); }
  }

  // Previous TSV format retained as a fallback for existing installations.
  static File cacheFile(Context c, String acct, String type) { return new File(c.getCacheDir(), "c_" + acct + "_" + type + ".v2.tsv"); }
  static File compactFile(Context c,String acct,String type) {return new File(c.getCacheDir(),"c_"+acct+"_"+type+".egc");}
  static boolean catalogueFile(File f) {
    String n=f.getName();return f.isFile()&&n.startsWith("c_")&&(n.endsWith(".v2.tsv")||n.endsWith(".egc")||n.endsWith(".part"));
  }
  static final long CATALOGUE_CAP=192L*1024*1024;
  static final Object diskLock=new Object();
  private static File touchFile(File dir,File cache){return new File(dir,cache.getName()+".use");}
  static void markUsed(File dir,File cache){
    File marker=touchFile(dir,cache);long now=System.currentTimeMillis();if(now-marker.lastModified()<60000)return;
    try{if(!marker.exists())marker.createNewFile();marker.setLastModified(now);}catch(IOException ignored){}
  }
  private static boolean redundantLegacy(File dir,File file){String n=file.getName();return n.endsWith(".v2.tsv")&&new File(dir,n.replace(".v2.tsv",".egc")).isFile();}
  static long trimCatalogues(File dir,File protectedFile,long cap){
    File[] files=dir.listFiles(f->catalogueFile(f)&&!f.getName().endsWith(".part"));if(files==null)return 0;
    long total=0;for(File f:files)total+=f.length();if(total<=cap)return total;
    Arrays.sort(files,(a,b)->{
      int preferred=Boolean.compare(redundantLegacy(dir,b),redundantLegacy(dir,a));
      return preferred!=0?preferred:Long.compare(Math.max(a.lastModified(),touchFile(dir,a).lastModified()),Math.max(b.lastModified(),touchFile(dir,b).lastModified()));
    });
    for(File f:files){if(total<=cap)break;if(f.equals(protectedFile))continue;long bytes=f.length();if(f.delete()){total-=bytes;touchFile(dir,f).delete();}}
    return total;
  }
  static void saveCatalogue(Context c,Account a,String type,Data d) {
    synchronized(diskLock){
    File file=compactFile(c,a.id,type);
    try { PackedCatalogue.writeDisk(file,d,a.id,type);markUsed(c.getCacheDir(),file);trimCatalogues(c.getCacheDir(),file,CATALOGUE_CAP); }
    catch(IOException ignored) { /* The older last-good cache stays intact. */ }
    }
  }
  static void migrateCatalogue(Context c,Account a,String type,Data d) {
    File old=cacheFile(c,a.id,type), bin=compactFile(c,a.id,type);
    long at=old.lastModified();if(at<=0||(d.items instanceof PackedCatalogue&&((PackedCatalogue)d.items).mapped()))return;
    synchronized(diskLock){if(bin.exists())try{PackedCatalogue.readDisk(bin,a.id,type);return;}catch(IOException bad){}
    try {PackedCatalogue.writeDisk(bin,d,a.id,type);bin.setLastModified(at);markUsed(c.getCacheDir(),bin);trimCatalogues(c.getCacheDir(),bin,CATALOGUE_CAP);} catch(IOException ignored) { }}
  }
  static void clearCache(Context c, String acct) {
    if (catDb(c)) CatDb.clear(c, acct);
    try { File[] ef = c.getCacheDir().listFiles(); if (ef != null) for (File x : ef) if (x.getName().startsWith("e_" + acct + "_") || x.getName().startsWith("k_" + acct + "_")) x.delete(); } catch (Throwable t) { }
    for (String t : new String[]{"live", "movie", "series"}) { File cf = cacheFile(c, acct, t); if (cf.exists()) cf.delete(); compactFile(c,acct,t).delete(); }
  }

  // Fifteen minutes: a section he has already opened is shown from disk at once and refreshed behind, so this only
  // decides how often that background refresh runs. His catalogue changes when he edits his panel, which is rare.
  static final long CACHE_MS = 15L * 60 * 1000;
  // One compact file per account and section. Previous TSV and optional SQLite remain fallback formats.
  static boolean catDb(Context c) { return Store.sp(c).getBoolean("catdb", false); }
  static boolean cacheFresh(Context c, Account a, String type) {
    File cf = cacheFile(c, a.id, type);
    long at = Math.max(cf.lastModified(),compactFile(c,a.id,type).lastModified());
    if (at <= 0 && catDb(c)) at = CatDb.writtenAt(c, a.id, type);
    return at > 0 && System.currentTimeMillis() - at < CACHE_MS;
  }
  // A section from the cache, never from the network.
  static Data loadCache(Context c, Account a, String type) {
    File bin=compactFile(c,a.id,type);
    if(bin.exists())try{
      Data saved=PackedCatalogue.readDisk(bin,a.id,type);markUsed(c.getCacheDir(),bin);
      // Category-only refreshes update the sidecar, without replacing the stream payload inode.
      File sidecar=catsFile(c,a.id,type);
      if(sidecar.lastModified()>=bin.lastModified() && !a.mode.equals("m3u")){
        List<Cat> current=loadCatsCache(c,a,type);if(!current.isEmpty())saved.cats=current;
      }
      return saved;
    }catch(IOException bad){ /* Fall back without deleting a pathname a writer may have just replaced. */ }
    File cf = cacheFile(c, a.id, type);
    if (cf.exists()) {
      try {
        Data old = readCache(cf, a.id, type);
        if (old != null && !old.items.isEmpty()) return old;
      } catch (Exception e) { }
    }
    // The database is a usable last-known copy even when the file cache is missing, so it is painted before the
    // network is asked: one query, and it returns null when it holds nothing for this account.
    Data r = CatDb.load(c, a.id, type);
    if (r != null && !r.items.isEmpty()) return r;
    return null;
  }
  // Progress belongs to the requesting tab generation, not to a shared global phase.

  interface CatalogueProgress {
    void phase(String text);
    void categories(List<Cat> cats);
    void window(List<Item> rows);
    boolean current();
    default void request(){}
    default int previewLimit(){return 256;}
  }
  static void tell(CatalogueProgress p,String phase) {if(p!=null)p.phase(phase);}
  static void tell(CatalogueProgress p,List<Cat> cats) {if(p!=null&&!cats.isEmpty())p.categories(new ArrayList<>(cats));}
  static Data load(Context c, Account a, String type, boolean force) throws Exception {return load(c,a,type,force,null);}
  static Data load(Context c, Account a, String type, boolean force,CatalogueProgress progress) throws Exception {
    tell(progress,"Connecting to provider"); return load0(c, a, type, force,progress);
  }
  static String sectionName(String type) { return type.equals("live") ? "channels" : type.equals("movie") ? "movies" : "series"; }
  static String catAction(String type) { return type.equals("live") ? "get_live_categories" : type.equals("movie") ? "get_vod_categories" : "get_series_categories"; }
  static String streamAction(String type) { return type.equals("live") ? "get_live_streams" : type.equals("movie") ? "get_vod_streams" : "get_series"; }
  static String idKey(String type) { return type.equals("series") ? "series_id" : "stream_id"; }

  // The categories stage, cached and stamped on its own: a small file next to the catalogue, and a stamp that says
  // when it was really fetched. Kept apart from the stream list so one can be refreshed without the other.
  static File catsFile(Context c, String acct, String type) { return new File(c.getCacheDir(), "k_" + acct + "_" + type + ".tsv"); }
  static boolean catsFresh(Context c, Account a, String type) {
    File f = catsFile(c, a.id, type);
    if (!f.exists() || f.length() == 0) return false;
    long at = Store.sp(c).getLong("updk_" + a.id + "_" + type, 0);
    return at > 0 && System.currentTimeMillis() - at < CACHE_MS;
  }
  static void stampCats(Context c, Account a, String type) {
    try { Store.sp(c).edit().putLong("updk_" + a.id + "_" + type, System.currentTimeMillis()).apply(); } catch (Throwable t) { }
  }
  static void writeCats(File f, List<Cat> cats) {
    File tmp = new File(f.getPath() + ".tmp");
    BufferedWriter w = null;
    try {
      w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8"));
      for (Cat x : cats) w.write(clean(x.id) + "\t" + clean(x.name) + "\n");
      w.close(); w = null;
      if (!tmp.renameTo(f)) tmp.delete();
    } catch (Exception e) { tmp.delete(); }
    finally { if (w != null) try { w.close(); } catch (Exception ignored) { } }
  }
  static List<Cat> loadCatsCache(Context c, Account a, String type) {
    List<Cat> out = new ArrayList<>();
    File f = catsFile(c, a.id, type);
    if (!f.exists()) return out;
    BufferedReader br = null;
    try {
      br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
      String l;
      while ((l = br.readLine()) != null) {
        String[] p = l.split("\t", 2);
        if (p.length >= 2 && p[0].length() > 0 && p[1].length() > 0) out.add(new Cat(p[0], p[1]));
      }
    } catch (Exception ignored) { }
    finally { if (br != null) try { br.close(); } catch (Exception ignored) { } }
    return out;
  }

  // A refresh of the stream list must not shuffle what is already on screen and must not double anything: the entries
  // that came back keep the place they had, new ones are added after them in the server's order, and entries the
  // server no longer lists are gone. Channel numbers are the stream ids, so they survive the refresh untouched.
  static List<Item> mergeItems(List<Item> old, List<Item> fresh) {
    java.util.LinkedHashMap<String, Item> by = new java.util.LinkedHashMap<>();
    for (Item i : fresh) { String k = i.kind + "|" + i.id; if (!by.containsKey(k)) by.put(k, i); }
    List<Item> out = new ArrayList<>(by.size());
    java.util.HashSet<String> used = new java.util.HashSet<>();
    if (old != null) for (Item o : old) { String k = o.kind + "|" + o.id; if (by.containsKey(k) && used.add(k)) out.add(by.get(k)); }
    for (java.util.Map.Entry<String, Item> e : by.entrySet()) if (used.add(e.getKey())) out.add(e.getValue());
    return out;
  }

  static Data load0(Context c, Account a, String type, boolean force,CatalogueProgress progress) throws Exception {
    // a playlist has no series section: nothing to download for that tab
    if (a.mode.equals("m3u") && type.equals("series")) return new Data();
    // A playlist carries its categories inside the file, so it has one stage. An Xtream account has two: the category
    // list and the stream list, each cached and stamped on its own, so a refresh re-imports only the stale one.
    if (a.mode.equals("m3u")) return loadPlaylist(c, a, type, force,progress);

    Data cached = null;
    boolean itemsFresh = !force && cacheFresh(c, a, type);
    if (itemsFresh) {
      cached = loadCache(c, a, type);
      // A cache that holds nothing is not a cache: that stage falls back to the network instead of importing nothing.
      if (cached == null || cached.items.isEmpty()) itemsFresh = false;
    }
    boolean catsFresh = catsFresh(c, a, type);
    if (itemsFresh && catsFresh) return cached;

    if (itemsFresh) {
      // Only the categories are stale: one small request, and the list he already has stays exactly as it is. If the
      // request fails the categories he has stay too, rather than the section losing its category names.
      tell(progress,"Downloading categories");
      List<Cat> cats = new ArrayList<>();
      try { readCats(a, catAction(type), cats,progress); } catch (Throwable t) { cats.clear(); }
      if (!cats.isEmpty()) {
        cached.cats = cats;
        stampCats(c, a, type);
        try { writeCats(catsFile(c, a.id, type), cats); } catch (Throwable t) { }

      }
      return cached;
    }

    Data d;
    boolean catsFetched = false;
    if (catsFresh) {
      // Only the streams are stale: categories come from the cache, no request for them at all.
      d = new Data(); d.items = new PackedCatalogue(a.id, type);
      d.cats = loadCatsCache(c, a, type);
      if (d.cats.isEmpty() && cached != null) d.cats = cached.cats;
      tell(progress,d.cats);
      readStreams(a, streamAction(type), idKey(type), type, d,progress);
    } else {
      // Both are stale: one pass with both requests at the same time, exactly as before.
      d = loadXtream(a, type,progress);
      catsFetched = true;
    }
    if(progress!=null&&!progress.current())throw new InterruptedIOException("Catalogue request superseded");
    tell(progress,"Preparing " + sectionName(type));
    if (!d.items.isEmpty()) {
      if (d.items.size() <= 12000 && (cached == null || cached.items.size() <= 12000)) {
        List<Item> ordered = mergeItems(cached == null ? null : cached.items, d.items);
        PackedCatalogue pack = new PackedCatalogue(a.id, type); pack.addAll(ordered); pack.seal(); d.items = pack;
      } else PackedCatalogue.addDeduped(d);
      // the last time this account and this section were really brought in, for the freshness line on screen
      try { Store.sp(c).edit().putLong("upd_" + a.id + "_" + type, System.currentTimeMillis()).apply(); } catch (Throwable t) { }
      // Only a stage that was really fetched gets a new stamp: reusing the cached categories must not make them look
      // freshly downloaded, or they would never go stale and never be refreshed at all.
      if (catsFetched && !d.cats.isEmpty()) { stampCats(c, a, type); try { writeCats(catsFile(c, a.id, type), d.cats); } catch (Throwable t) { } }
      // Persist the completed compact catalogue. The optional database is written only when enabled.
      saveCatalogue(c,a,type,d);
      if (catDb(c)) CatDb.save(c, a.id, type, d);
    } else if (cached != null && !cached.items.isEmpty()) {
      // The server answered with nothing at all. Keep the list he has: an empty refresh is worse than an old list.
      d = cached;
    }
    return d;
  }

  // A playlist: one stage, the file carries its own categories.
  static Data loadPlaylist(Context c, Account a, String type, boolean force,CatalogueProgress progress) throws Exception {
    if (!force && cacheFresh(c, a, type)) {
      Data r = loadCache(c, a, type);
      if (r != null && !r.items.isEmpty()) return r;
    }
    Data d = loadM3u(c, a, type,progress);
    if (!d.items.isEmpty()) {
      try { Store.sp(c).edit().putLong("upd_" + a.id + "_" + type, System.currentTimeMillis()).apply(); } catch (Throwable t) { }
      saveCatalogue(c,a,type,d);
      if (catDb(c)) CatDb.save(c, a.id, type, d);
    }
    return d;
  }

  static Data loadXtream(final Account c, String type,CatalogueProgress progress) throws Exception {
    String ca = catAction(type), sa = streamAction(type), idKey = idKey(type);
    final Data d = new Data(); d.items = new PackedCatalogue(c.id, type);
    final String fca = ca, fsa = sa, fidKey = idKey, ftype = type;
    // Categories and the stream list are two round trips that do not depend on each other, so they run at the
    // same time and the tab opens one round trip sooner instead of waiting for them one after the other.
    Thread ct = new Thread(new Runnable() { public void run() {
      try { readCats(c, fca, d.cats,progress); tell(progress,d.cats); } catch (Exception ignored) { }
    } }, "cats");
    ct.start();
    Throwable serr = null;
    try { readStreams(c, fsa, fidKey, ftype, d,progress); }
    catch (Exception e) { serr = e; }
    try { ct.join(); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    if (serr != null) {
      if(serr instanceof InterruptedIOException && progress!=null&&!progress.current()) throw (InterruptedIOException)serr;
      // Some servers allow one connection per account, and then the category request running alongside is what
      // got refused. Ask for the list again on its own before reporting a failure.
      d.items.clear();
      if (d.cats.isEmpty()) { try { readCats(c, fca, d.cats,progress); tell(progress,d.cats); } catch (Exception ignored) { } }
      readStreams(c, fsa, fidKey, ftype, d,progress);
    }
    return d;
  }
  // Category metadata is optional: a missing or malformed category response must not hide a valid catalogue.
  static void readCats(Account c, String ca, List<Cat> out,CatalogueProgress progress) throws IOException {
    try (JsonReader r = new JsonReader(new InputStreamReader(openApi(c, ca, null, progress), "UTF-8"))) {
      if (r.peek() == JsonToken.BEGIN_ARRAY) {
        r.beginArray();
        while (r.hasNext()) {
          String id = "", nm = "";
          if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); continue; }
          r.beginObject();
          while (r.hasNext()) {
            String k = r.nextName();
            if (k.equals("category_id")) id = str(r); else if (k.equals("category_name")) nm = str(r); else r.skipValue();
          }
          r.endObject();
          if (!id.isEmpty() && !clean(nm).isEmpty()) out.add(new Cat(id, clean(nm)));
        }
        r.endArray();
      }
    } catch (IOException | IllegalStateException badCategories) { out.clear(); }
  }
  static void readStreams(Account c, String sa, String idKey, String type, Data d,CatalogueProgress progress) throws IOException {
    try (JsonReader r = new JsonReader(new InputStreamReader(openApi(c, sa, null, progress), "UTF-8"))) {
      tell(progress,"Receiving " + sectionName(type));
      if (r.peek() != JsonToken.BEGIN_ARRAY) { throw new IOException("Server returned no list (account may not include this section)"); }
      r.beginArray();
      int limit=progress==null?0:progress.previewLimit();
      List<Item> firstWindow=limit>0&&!"live".equals(type)?new ArrayList<>(limit):null;
      while (r.hasNext()) {
        if(progress!=null&&!progress.current())throw new InterruptedIOException("Catalogue request superseded");
        if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); continue; }
        Item it = new Item();
        it.kind = type;
        String icon = "", cover = "", coverBig = "";
        r.beginObject();
        while (r.hasNext()) {
          String k = r.nextName();
          if (k.equals("name")) it.name = clean(str(r));
          else if (k.equals(idKey)) it.id = str(r);
          else if (k.equals("category_id")) it.cat = str(r);
          else if (k.equals("container_extension")) it.ext = str(r);
          else if (k.equals("height")) it.h = num(str(r));
          else if (!type.equals("live") && k.equals("stream_icon")) icon = str(r);
          else if (!type.equals("live") && k.equals("cover")) cover = str(r);
          else if (!type.equals("live") && k.equals("cover_big")) coverBig = str(r);
          else r.skipValue();
        }
        r.endObject();
        it.img = posterUrl(coverBig, type.equals("series") ? cover : icon, type.equals("series") ? icon : cover);
        if (it.id.length() > 0) {
          d.items.add(it);
          if(firstWindow!=null){firstWindow.add(it);if(firstWindow.size()==limit){progress.window(firstWindow);firstWindow=null;}}
          if((d.items.size()&16383)==0)tell(progress,"Reading " + sectionName(type) + " (" + d.items.size() + ")");
        }
      }
      r.endArray();
      if (d.items instanceof PackedCatalogue) ((PackedCatalogue)d.items).seal();
    }
  }

  static String posterUrl(String... options) {
    for (String url : options) if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) return url;
    return "";
  }

  static Data loadM3u(Context c, Account a, String type,CatalogueProgress progress) throws Exception {
    String src = a.m3u;
    InputStream in = src.equals("local") ? new FileInputStream(new File(c.getFilesDir(), "local_" + a.id + ".m3u")) : open(src,progress);
    Data d = new Data(); d.items = new PackedCatalogue(a.id, type);
    LinkedHashMap<String, Boolean> groups = new LinkedHashMap<>();
    String line, name = "", grp = "", logo = "";
    int n = 0;
    try (BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
    while ((line = br.readLine()) != null) {
      line = line.trim();
      if (line.startsWith("#EXTINF")) {
        int comma = line.lastIndexOf(',');
        name = comma >= 0 ? line.substring(comma + 1).trim() : "";
        int g = line.indexOf("group-title=\"");
        grp = ""; logo = "";
        int lg = line.indexOf("tvg-logo=\""); if (lg >= 0) { int e = line.indexOf('"', lg + 10); if (e > lg) logo = line.substring(lg + 10, e); }
        if (g >= 0) { int e = line.indexOf('"', g + 13); if (e > g) grp = line.substring(g + 13, e); }
        if (name.length() == 0) { int t = line.indexOf("tvg-name=\""); if (t >= 0) { int e = line.indexOf('"', t + 10); if (e > t) name = line.substring(t + 10, e); } }
      } else if (line.length() > 0 && !line.startsWith("#")) {
        Item it = new Item();
        boolean isMovie = line.contains("/movie/") || line.contains("/series/");
        it.kind = isMovie ? "movie" : "live";
        it.id = String.valueOf(n++);
        it.name = clean(name.length() > 0 ? name : line);
        it.cat = grp.length() > 0 ? clean(grp) : "Other";
        it.url = line; it.img = logo;
        groups.put(it.cat, true);
        if (isMovie == type.equals("movie") && !type.equals("series")) d.items.add(it);
        name = ""; grp = "";
      }
    }
    }
    Set<String> used = new HashSet<>();
    PackedCatalogue packed = (PackedCatalogue)d.items; packed.seal();
    for (int i=0; i<packed.size(); i++) used.add(packed.cat(i));
    for (String g : groups.keySet()) if (used.contains(g)) d.cats.add(new Cat(g, g));
    return d;
  }

  static void writeCache(File f, Data d) {
    // Every field is cleaned: a tab or a newline inside a title used to shift the columns of the whole file and
    // hand back a row with the name in the URL. Written to a temp file and renamed, so a kill mid-write cannot
    // leave a half catalogue behind that the next start would happily show.
    File tmp = new File(f.getPath() + ".tmp");
    BufferedWriter w = null;
    try {
      w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8"), 1 << 16);
      for (Cat c : d.cats) w.write("C\t" + clean(c.id) + "\t" + clean(c.name) + "\n");
      for (Item i : d.items) w.write("I\t" + clean(i.id) + "\t" + clean(i.cat) + "\t" + clean(i.ext) + "\t" + clean(i.kind) + "\t" + clean(i.url) + "\t" + clean(i.name) + "\t" + clean(i.img) + "\n");
      w.close(); w = null;
      f.delete();
      if (!tmp.renameTo(f)) { tmp.delete(); f.delete(); }
    } catch (Exception e) { tmp.delete(); f.delete(); }
    finally { if (w != null) try { w.close(); } catch (Exception ignored) { } }
  }

  static Data readCache(File f) throws Exception { return readCache(f, null, null); }
  static Data readCache(File f, String acct, String kind) throws Exception {
    Data d = new Data();
    if (acct != null && kind != null) d.items = new PackedCatalogue(acct, kind);
    BufferedReader br = null;
    try {
      br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"), 1 << 16);
      PackedCatalogue.appendTsv(br,d);
    } finally { if (br != null) try { br.close(); } catch (Exception ignored) { } }
    if (d.items instanceof PackedCatalogue) ((PackedCatalogue)d.items).seal();
    if (d.items.isEmpty()) throw new IOException("empty cache");
    return d;
  }

  // Series episodes
  // Episodes are kept the way the catalogue is: one small TSV per account and series, written through a temp file and
  // renamed. Deliberately not SQLite: this read happens on the screen path, and a cache there must never be able to
  // wait on a database lock or leave anything behind for the finalizer. The file name carries the account and a hash
  // of the series id, and the first line carries the series id itself, so a file can never be handed to the wrong
  // series or the wrong account: there is no list to clear, because the wrong list is never read.
  static File epFile(Context c, Account a, String sid) {
    return new File(c.getCacheDir(), "e_" + a.id + "_" + Integer.toHexString(sid.hashCode()) + "_" + sid.length() + ".tsv");
  }
  static int num(String x) { try { return Integer.parseInt(x.trim()); } catch (Exception e) { return 0; } }
  static List<Item> episodesCache(Context c, Account a, String sid) {
    if (c == null || a == null || sid == null || sid.length() == 0) return null;
    File f = epFile(c, a, sid);
    if (!f.exists()) return null;
    BufferedReader br = null;
    try {
      br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"), 1 << 16);
      String head = br.readLine();
      if (head == null || !head.equals("S\t" + clean(sid))) return null;
      List<Item> out = new ArrayList<>();
      String l;
      while ((l = br.readLine()) != null) {
        String[] p = l.split("\t", 9);
        if (p.length < 8) continue;
        Item i = new Item();
        i.kind = "ep"; i.acct = a.id; i.sid = sid;
        i.id = p[1]; i.sn = num(p[2]); i.en = num(p[3]); i.ext = p[4]; i.url = p[5]; i.name = p[6]; i.img = p[7];
        i.sname = p.length > 8 ? p[8] : "";
        out.add(i);
      }
      return out.isEmpty() ? null : out;
    } catch (Throwable t) {
      return null;
    } finally { if (br != null) try { br.close(); } catch (Throwable ignored) { } }
  }
  static void saveEpisodes(Context c, Account a, String sid, List<Item> eps) {
    if (c == null || a == null || sid == null || sid.length() == 0 || eps == null || eps.isEmpty()) return;
    File f = epFile(c, a, sid), tmp = new File(f.getPath() + ".tmp");
    BufferedWriter w = null;
    try {
      w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8"), 1 << 16);
      w.write("S\t" + clean(sid) + "\n");
      for (Item i : eps) w.write("E\t" + clean(i.id) + "\t" + i.sn + "\t" + i.en + "\t" + clean(i.ext) + "\t" + clean(i.url) + "\t" + clean(i.name) + "\t" + clean(i.img) + "\t" + clean(i.sname) + "\n");
      w.close(); w = null;
      f.delete();
      if (!tmp.renameTo(f)) tmp.delete();
    } catch (Throwable t) {
      tmp.delete();
    } finally { if (w != null) try { w.close(); } catch (Throwable ignored) { } }
  }
  static List<Item> episodes(Account c, String seriesId) throws Exception {
    List<Item> out = new ArrayList<>();
    JsonReader r = new JsonReader(new InputStreamReader(openApi(c, "get_series_info", "&series_id=" + Store.enc(seriesId), null), "UTF-8"));
    try { readEpisodes(r, out); } finally { try { r.close(); } catch (Exception ignored) { } }
    java.util.Collections.sort(out, new java.util.Comparator<Item>() {
      public int compare(Item a, Item b) { return a.sn != b.sn ? (a.sn < b.sn ? -1 : 1) : (a.en < b.en ? -1 : (a.en > b.en ? 1 : 0)); }
    });
    return out;
  }
  static void readEpisodes(JsonReader r, List<Item> out) throws IOException {
    if (r.peek() != JsonToken.BEGIN_OBJECT) return;
    r.beginObject();
    while (r.hasNext()) {
      String n = r.nextName();
      if (n.equals("episodes")) {
        JsonToken t = r.peek();
        if (t == JsonToken.BEGIN_OBJECT) {
          r.beginObject();
          while (r.hasNext()) { String season = r.nextName(); readSeason(r, season, out); }
          r.endObject();
        } else if (t == JsonToken.BEGIN_ARRAY) {
          r.beginArray();
          int i = 1;
          while (r.hasNext()) { readSeason(r, String.valueOf(i++), out); }
          r.endArray();
        } else r.skipValue();
      } else r.skipValue();
    }
    r.endObject();
  }

  static void readSeason(JsonReader r, String season, List<Item> out) throws IOException {
    if (r.peek() != JsonToken.BEGIN_ARRAY) { r.skipValue(); return; }
    int sn = 0;
    try { sn = Integer.parseInt(season.trim()); } catch (Exception e) { }
    r.beginArray();
    while (r.hasNext()) {
      if (r.peek() != JsonToken.BEGIN_OBJECT) { r.skipValue(); continue; }
      Item it = new Item();
      it.kind = "ep";
      String title = "", num = "";
      r.beginObject();
      while (r.hasNext()) {
        String k = r.nextName();
        if (k.equals("id")) it.id = str(r);
        else if (k.equals("title")) title = clean(str(r));
        else if (k.equals("episode_num")) num = str(r);
        else if (k.equals("container_extension")) it.ext = str(r);
        else r.skipValue();
      }
      r.endObject();
      int en = 0;
      try { en = (int) Double.parseDouble(num.trim()); } catch (Exception e) { en = out.size() + 1; }
      it.sn = sn; it.en = en;
      it.name = "S" + sn + " E" + en + (title.length() > 0 ? "  " + title : "");
      it.cat = String.valueOf(sn);
      if (it.id.length() > 0) out.add(it);
    }
    r.endArray();
  }
}
