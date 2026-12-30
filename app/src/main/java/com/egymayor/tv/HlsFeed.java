package com.egymayor.tv;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The playlist form, fetched by us.
 *
 * <p>This is the half of the byte supply that talks to the server: it reads the master playlist, chooses one variant,
 * keeps reading the media playlist as it rolls, and fetches the segments in order. {@link LiveSource} still owns the
 * buffer the player reads from, so nothing on the player's side changes: it pulls bytes at its own pace, gets a
 * monotonic position, and never sees an end while the stream is live.
 *
 * <p>Everything here runs on the source's one reader thread, one connection at a time, because the panel allows one
 * connection per account and a second request on top of the first is what stalls his channels.
 *
 * <p>The rules that are not obvious, and the reason for each:
 * <ul>
 *   <li>A segment that has rolled out of the window is skipped forward, not treated as the end. A live playlist that
 *       dropped the segment we wanted is late, not finished.</li>
 *   <li>Nothing is called a fault until the retry the reader itself makes has also failed: a single 500 from a panel
 *       must not put our supply off this address.</li>
 *   <li>An AES-128 playlist is decrypted with the key the playlist names. Anything else is declined before the player
 *       is handed the source, so the address keeps the platform player's own HLS client.</li>
 * </ul>
 */
final class HlsFeed {

  /** The most a single segment may be, so one bad playlist cannot take the box's memory with it. */
  static final int SEG_MAX = 24 * 1024 * 1024;
  /** How long a live playlist may go without a new segment before the reader says so. */
  static final long PLAYLIST_STALE_MS = 30000;

  private final String url;
  private final String ua;
  private final long cushionMs;

  private String variantUri = "";
  private String variantLabel = "";
  private long variantKbps;
  private String variantWhy = "";

  private Hls.Media media;
  private long wantSeq;            // the media sequence number of the next segment to fetch
  private boolean mapSent;
  private String mapUri = "";
  private boolean ended;
  private String why = "";

  private long reloads, segments, jumps, discos, bytesOut, failedFetches;
  private long lastPlaylistAt, firstPlaylistMs = -1;
  private final Map<String, byte[]> keys = new HashMap<>();

  // What is held, for the panel: one entry per segment handed to the buffer {start byte, length, duration ms}.
  private final ArrayDeque<long[]> held = new ArrayDeque<>();
  private long peakHeldMs;

  // The segment being handed over RIGHT NOW, streamed as it arrives. Waiting for a whole segment before giving the
  // player its first byte put the download in front of the first frame: a 6 s segment of a 9.5 Mbit/s channel is about
  // 7 MB, and the player needs a keyframe, not the file. Encrypted segments are the exception - AES-CBC needs the whole
  // segment - so those are read into memory first.
  private java.io.InputStream segIn;
  private Hls.Seg segOpen;
  private long segGot;
  private java.net.HttpURLConnection segConn;
  private byte[] pending;      // an init section or a decrypted segment, handed out before the next segment is opened
  private int pendingAt;

  // ---- the probe, taken off the start path ------------------------------------------------------------------
  // The playlist has to be read before the player can be pointed at the source, and that read is the only request
  // standing between his press and the picture on this form. So it is asked for as soon as the channel is picked, on a
  // thread of its own, and the start takes the answer if it is there. One address, a few seconds of life: a playlist
  // that is older than that is re-read, because a live playlist rolls.
  static final long WARM_MS = 20000;
  private static String warmUrl = "", warmText = "";
  private static long warmAt;
  private static boolean warming;

  /** Read this address's playlist ahead of the start, if it is a playlist and nothing is being read already. */
  static void warm(final String url, final String ua) {
    if (url == null || !LiveSource.isPlaylist(url)) return;
    synchronized (HlsFeed.class) {
      if (warming) return;
      if (warmUrl.equals(url) && android.os.SystemClock.elapsedRealtime() - warmAt < WARM_MS) return;
      warming = true;
    }
    Thread t = new Thread(new Runnable() { public void run() {
      try {
        HlsFeed f = new HlsFeed(url, ua, 0);
        String text = f.fetchText(url);
        if (text != null) {
          synchronized (HlsFeed.class) { warmUrl = url; warmText = text; warmAt = android.os.SystemClock.elapsedRealtime(); }
        }
      } catch (Throwable ignored) { }
      finally { synchronized (HlsFeed.class) { warming = false; } }
    } }, "playlist-warm");
    t.setDaemon(true);
    t.start();
  }

  /** The warmed playlist for this address, or null when there is none that is still fresh. */
  private static String takeWarm(String url) {
    synchronized (HlsFeed.class) {
      if (!url.equals(warmUrl) || warmText.length() == 0) return null;
      if (android.os.SystemClock.elapsedRealtime() - warmAt > WARM_MS) { warmText = ""; return null; }
      String t = warmText;
      warmText = "";                     // one use: the next open reads the playlist as it is then
      return t;
    }
  }

  private HlsFeed(String url, String ua, long cushionMs) {
    this.url = url; this.ua = ua; this.cushionMs = cushionMs;
  }

  /**
   * Read the playlist and take up a position at the live edge minus the cushion. Throws when the address does not
   * answer at all; sets {@link #why()} when it answers and is a form we cannot feed (then the caller keeps the direct
   * URL). A probe, so it runs before the player is pointed at the source: a playlist we cannot serve must never become
   * a player error on a channel that would have played.
   */
  static HlsFeed open(String url, String ua, long cushionMs) throws IOException {
    HlsFeed f = new HlsFeed(url, ua, cushionMs);
    f.begin();
    return f;
  }

  private void begin() throws IOException {
    long t0 = android.os.SystemClock.elapsedRealtime();
    String text = takeWarm(url);
    if (text == null) text = fetchText(url);
    firstPlaylistMs = android.os.SystemClock.elapsedRealtime() - t0;
    if (text == null) throw new IOException("the playlist did not answer");
    if (Hls.isMaster(text)) {
      List<Hls.Variant> vs = Hls.variants(text, url);
      int pick = Hls.pickVariant(vs);
      if (pick < 0) { why = "the playlist names no playable variant"; return; }
      Hls.Variant v = vs.get(pick);
      String vno = Hls.whyNotVariant(v);
      if (vno.length() > 0) { why = vno; return; }
      variantUri = v.uri; variantLabel = v.label(); variantKbps = v.bw / 1000;
      text = fetchText(variantUri);
      if (text == null) { why = "the variant playlist did not answer"; return; }
    } else {
      variantUri = url;
    }
    Hls.Media m = Hls.media(text, variantUri);
    String no = Hls.whyNot(m);
    if (no.length() > 0) { why = no; return; }
    media = m;
    lastPlaylistAt = android.os.SystemClock.elapsedRealtime();
    int at = Hls.startIndex(m, cushionMs);
    wantSeq = m.segs.get(at).seq;
    if (at > 0) { jumps++; bytesOut = 0; }   // joining the live edge is the first of these, not a fault
  }

  /** Why this playlist is left to the platform player, in words. Empty when we serve it. */
  String why() { return why; }
  boolean usable() { return why.length() == 0 && media != null; }
  boolean ended() { return ended; }
  String label() {
    String v = variantLabel.length() > 0 ? variantLabel : "single variant";
    return v + (media != null && media.target > 0 ? ", " + media.target + " s segments" : "")
        + (media != null && !media.method.equals("NONE") ? ", " + media.method : "");
  }
  long variantKbps() { return variantKbps; }
  String variantWhy() { return variantWhy; }

  /**
   * The next bytes for the buffer, streamed: a segment is handed over as it arrives instead of after it has all been
   * read, so the decoder can start on the first keyframe. Zero means "nothing new yet" - the reader waits and asks
   * again, which is not an end and not an error.
   */
  int read(byte[] out, int off, int len) throws IOException {
    if (media == null || ended) return 0;
    if (pending != null) {
      int n = Math.min(len, pending.length - pendingAt);
      System.arraycopy(pending, pendingAt, out, off, n);
      pendingAt += n;
      if (pendingAt >= pending.length) {
        pending = null; pendingAt = 0;
        // A decrypted segment is handed over from memory, so its end is here, not at an end-of-stream read.
        if (segOpen != null) finishSeg();
      }
      return n;
    }
    for (int attempt = 0; attempt < 4; attempt++) {
      if (segIn == null && !openNextSegment()) return 0;
      int n;
      try { n = segIn.read(out, off, Math.min(len, 64 * 1024)); }
      catch (IOException e) { closeSeg(); throw e; }
      if (n < 0) { finishSeg(); continue; }
      if (n == 0) continue;
      segGot += n;
      return n;
    }
    return 0;
  }

  /** Take the next segment and open it, or return false when the playlist has nothing new. */
  private boolean openNextSegment() throws IOException {
    if (!mapSent) {
      mapSent = true;
      String mp = mapUri.length() > 0 ? mapUri : (media.segs.isEmpty() ? "" : media.segs.get(0).mapUri);
      if (mp.length() > 0) {
        byte[] b = fetchBytes(mp, null);
        if (b != null && b.length > 0) { pending = b; pendingAt = 0; bytesOut += b.length; return true; }
      }
    }
    for (int attempt = 0; attempt < 4; attempt++) {
      int i = indexFor(wantSeq);
      if (i >= media.segs.size()) {
        if (media.endList) { ended = true; return false; }
        reload();
        i = indexFor(wantSeq);
        if (i >= media.segs.size()) return false;
      }
      Hls.Seg s = media.segs.get(i);
      if (s.seq > wantSeq) { jumps++; wantSeq = s.seq; }
      if (s.keyUri.length() > 0) {
        // Encrypted: the whole segment has to be here before it can be opened, so this one is read and decrypted.
        byte[] body = fetchSegment(s);
        if (body == null) { failedFetches++; reload(); continue; }
        beginSeg(s);
        pending = body; pendingAt = 0;
        return true;
      }
      HttpURLConnection c = null;
      try {
        c = (HttpURLConnection) new URL(s.uri).openConnection();
        boolean quick = EngState.quickAttempt;
        c.setConnectTimeout(quick ? 2500 : 8000);
        c.setReadTimeout(quick ? 2500 : 12000);
        c.setRequestProperty("User-Agent", ua);
        Api.track(c);
        segIn = c.getInputStream();
        segConn = c;
        beginSeg(s);
        return true;
      } catch (Throwable t) {
        if (c != null) { Api.untrack(c); try { c.disconnect(); } catch (Throwable ignored) { } }
        failedFetches++;
        reload();
      }
    }
    throw new IOException("the playlist kept naming segments the server would not send");
  }

  private void beginSeg(Hls.Seg s) {
    segOpen = s; segGot = 0;
    if (!mapUri.equals(s.mapUri)) { mapUri = s.mapUri; if (mapUri.length() > 0) mapSent = false; }
    if (s.disco) discos++;
  }

  private void finishSeg() {
    Hls.Seg s = segOpen;
    closeSeg();
    if (s == null) return;
    wantSeq = s.seq + 1;
    segments++;
    note((int) Math.min(Integer.MAX_VALUE, segGot), Math.max(1, Math.round(s.dur * 1000)));
    segOpen = null;
  }

  private void closeSeg() {
    try { if (segIn != null) segIn.close(); } catch (Throwable ignored) { }
    if (segConn != null) { Api.untrack(segConn); try { segConn.disconnect(); } catch (Throwable ignored) { } }
    segIn = null; segConn = null;
  }

  /** Close everything this feed has open: the segment being streamed and any connection under it. */
  void close() { closeSeg(); }

  // ---------------------------------------------------------------- the playlist

  private void reload() throws IOException {
    String text = fetchText(variantUri);
    if (text == null) return;                        // one silent reload is not a fault; the reader asks again
    Hls.Media m = Hls.media(text, variantUri);
    if (m.segs.isEmpty()) return;
    if (m.endList) ended = false;                    // endlist is only the end when we have reached it
    media = m;
    reloads++;
    lastPlaylistAt = android.os.SystemClock.elapsedRealtime();
    long firstSeq = m.segs.get(0).seq;
    if (wantSeq < firstSeq) { jumps++; wantSeq = firstSeq; }   // fell out of the window entirely
  }

  private int indexFor(long seq) {
    if (media == null) return 0;
    for (int i = 0; i < media.segs.size(); i++) if (media.segs.get(i).seq >= seq) return i;
    return media.segs.size();
  }

  /** How long the playlist has gone without a new segment, in ms. */
  long playlistIdleMs() {
    return lastPlaylistAt == 0 ? 0 : android.os.SystemClock.elapsedRealtime() - lastPlaylistAt;
  }

  // ---------------------------------------------------------------- what is held

  private void note(int len, long durMs) {
    synchronized (held) { held.addLast(new long[]{bytesOut, len, durMs}); }
    bytesOut += len;
    long h = heldMs(bytesOut);
    if (h > peakHeldMs) peakHeldMs = h;
  }

  private void prune(long served) {
    synchronized (held) {
      while (!held.isEmpty()) {
        long[] e = held.peekFirst();
        if (e[0] + e[1] <= served) held.removeFirst(); else break;
      }
    }
  }

  /** What the buffer still holds, in ms of stream, from the segment durations we know. */
  long heldMs(long served) {
    long sum = 0;
    synchronized (held) {
      Object[] all = held.toArray();
      for (int i = all.length - 1; i >= 0; i--) {
        long[] e = (long[]) all[i];
        if (e[0] >= served) { sum += e[2]; continue; }
        long left = e[0] + e[1] - served;
        if (left <= 0) break;
        sum += e[2] * left / Math.max(1, e[1]);
        break;
      }
    }
    return sum;
  }
  long peakHeldMs() { return peakHeldMs; }
  long segments() { return segments; }
  long reloads() { return reloads; }
  long jumps() { return jumps; }
  long discos() { return discos; }
  long firstPlaylistMs() { return firstPlaylistMs; }

  /** The supply's own state, in one line, for the panel and for the report. */
  String state() {
    return "playlist " + label() + ", " + segments + " segments, " + reloads + " reloads"
        + (jumps > 0 ? ", joined " + jumps + " times (the window moved)" : "")
        + (discos > 0 ? ", " + discos + " discontinuities" : "")
        + (failedFetches > 0 ? ", " + failedFetches + " segment fetches failed" : "")
        + (ended ? ", the playlist ended" : "");
  }

  // ---------------------------------------------------------------- the connection

  private byte[] fetchSegment(Hls.Seg s) throws IOException {
    if (s.keyUri.length() == 0) return fetchBytes(s.uri, null);
    byte[] key = key(s.keyUri);
    if (key == null) throw new IOException("the segment key did not answer");
    byte[] body = fetchBytes(s.uri, null);
    if (body == null) return null;
    byte[] iv = Hls.parseIv(s.iv);
    if (iv == null) iv = Hls.ivFor(s.seq);
    try { return Hls.decrypt(body, key, iv); }
    catch (Throwable t) { throw new IOException("the encrypted segment could not be opened"); }
  }

  private byte[] key(String uri) throws IOException {
    byte[] k = keys.get(uri);
    if (k != null) return k;
    byte[] b = fetchBytes(uri, null);
    if (b == null || b.length != 16) return null;
    keys.put(uri, b);
    return b;
  }

  private String fetchText(String u) throws IOException {
    byte[] b = fetchBytes(u, null);
    return b == null ? null : new String(b, "UTF-8");
  }

  /** One request, one connection, tracked so the one-connection rule holds across the whole app. */
  private byte[] fetchBytes(String u, String range) throws IOException {
    HttpURLConnection c = null;
    try {
      c = (HttpURLConnection) new URL(u).openConnection();
      boolean quick = EngState.quickAttempt;
      c.setConnectTimeout(quick ? 2500 : 8000);
      c.setReadTimeout(quick ? 2500 : 12000);
      c.setRequestProperty("User-Agent", ua);
      if (range != null) c.setRequestProperty("Range", range);
      Api.track(c);
      InputStream in = c.getInputStream();
      ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
      byte[] buf = new byte[16 * 1024];
      int n;
      while ((n = in.read(buf, 0, buf.length)) > 0) {
        out.write(buf, 0, n);
        if (out.size() > SEG_MAX) throw new IOException("a playlist file is larger than a segment should be");
      }
      in.close();
      return out.toByteArray();
    } catch (IOException e) {
      throw e;
    } catch (Throwable t) {
      throw new IOException(t.getMessage() == null ? t.toString() : t.getMessage());
    } finally {
      if (c != null) { Api.untrack(c); try { c.disconnect(); } catch (Throwable ignored) { } }
    }
  }
}
