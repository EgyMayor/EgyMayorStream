package com.egymayor.tv;

import android.media.MediaDataSource;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/**
 * The built-in player's byte supply, owned by us.
 *
 * <p>The platform player decides when it has "enough" to prepare, and on a live TS at his bitrates that decision costs
 * seconds. With this source the player pulls from us, and we decide what it gets and when.
 *
 * <p>It READS AHEAD. A single reader thread pulls from the server continuously into a bounded buffer, and the player is
 * served from that buffer, blocking only when it is empty. Serving on demand - one read from the server per read from the
 * player - is what left the player with no reserve: any hiccup on the server landed on the picture at once, while the
 * audio kept going because it is a fraction of the bitrate. Muse on the same box holds 27 s ahead of the picture and does
 * not freeze; this is the reserve that was missing.
 *
 * <p>The contract, unchanged:
 * <ul>
 *   <li>One sequential stream. A position we cannot serve is an {@link IOException}, never EOF - EOF would tell the
 *       player the stream had ended.</li>
 *   <li>A wait is a blocking read, not a short read: a temporary pause is never reported as the end.</li>
 *   <li>Bounded twice: the buffer holds {@link #bufferCap()} bytes (about 20 s at his bitrate, capped by memory), and one
 *       connection carries at most {@link #CAP_BYTES} before it rolls.</li>
 *   <li>The last {@link #RING} bytes played are kept, so the platform TS parser can re-read what it has already seen.</li>
 *   <li>{@link #close()} stops the reader and closes the connection, so a retry never opens a second request on a panel
 *       that allows one connection per account.</li>
 * </ul>
 */
final class LiveSource extends MediaDataSource {
  // Not final so the harness can lower it and prove a roll; nothing in the app ever changes it.
  static long CAP_BYTES = 64L * 1024 * 1024;   // one connection's worth of bytes, then the reader rolls it
  static final int RING = 256 * 1024;          // the most recent bytes played, kept so a re-read is served
  static final long SKIP_MAX = 4L * 1024 * 1024;     // how far ahead a forward skip is served before it is called a fault
  static final int SECONDS_AHEAD = 20;         // what the buffer is worth in time, at whatever rate the server gives us
  static final int BUF_MIN = 1024 * 1024, BUF_MAX = 4 * 1024 * 1024;

  private final String url;
  private final Map<String, String> headers = new HashMap<>();
  private HttpURLConnection conn;
  private InputStream in;

  // Player side.
  private long served;                 // bytes the PLAYER has taken: the position it asks for next
  private long pulled;                 // bytes the READER has taken from the server
  private final byte[] buf = new byte[BUF_MAX];
  private final Object lock = new Object();
  private boolean closed, readerDead;
  private String deadWhy = "";

  // The byte budget is per CONNECTION, not per source: at the cap the reader rolls the connection, and served/pulled keep
  // counting so the position the player asks for stays monotonic.
  private long connBytes;
  private long rolls;
  private long lastRollAt;

  // The rewind window, on top of the buffer.
  private final byte[] ring = new byte[RING];
  private long ringStart;
  private int ringLen;

  // Timing of the first connection.
  private long dnsMs = -1, tcpMs = -1, respMs = -1, firstByteMs = -1, openAt;
  private long firstAt, lastAt;        // when the first and the last byte arrived from the server
  private long lastPos = -1;           // the last position the player asked for
  private long lastReadAt;             // when the player was last served
  private long starvedMs;                   // total time the player was left waiting for bytes: the network under the stream
  private long windowStart, windowReads;    // reads the READER pulled from the server, 5 s window
  private long takeStart, takeReads;        // reads the PLAYER took from us, 5 s window

  private Thread reader;

  /** The playlist form's own feeder, when this address is one. Null for a byte stream, which is the path below. */
  private final HlsFeed hls;
  /** Why this address keeps the platform player's own client, in words. Empty when we serve it. */
  private String why = "";
  /** The playlist reached its end: the player is told the stream ended, once, and never before. */
  private boolean endedStream;

  /** What the last source on this box was doing when it died, kept after it is gone: the panel used to say
   *  "SOURCE ?" with no explanation once there was no engine to ask. */
  static String lastReport = "";

  /** Our own supply's own fault, in its own words: the reader died, the server ended the stream, a read timed out with
   *  nothing arriving, a position could not be served. This is the only thing that may put the supply off for an
   *  address. The platform player's error names nothing about the feed and never reaches this. */
  interface Fault { void fault(String why); }
  private Fault fault;
  private boolean faulted;

  LiveSource(String url, String userAgent, boolean range) { this(url, userAgent, range, null, 0); }

  LiveSource(String url, String userAgent, boolean range, Fault f) { this(url, userAgent, range, f, 0); }

  LiveSource(String url, String userAgent, boolean range, Fault f, long cushionMs) {
    this.url = url;
    this.fault = f;
    headers.put("User-Agent", userAgent);
    if (range) headers.put("Range", "bytes=0-");
    // The playlist form is read before the player is pointed at the source: a playlist we cannot feed must leave the
    // address on the platform player's own client, which works, and never become a player error on a channel that
    // would have played. One request, on this thread, before anything is opened for the stream itself.
    HlsFeed h = null;
    if (isPlaylist(url)) {
      try { h = HlsFeed.open(url, userAgent, cushionMs); }
      catch (Throwable t) { h = null; why = "the playlist did not answer"; }
      if (h != null && !h.usable()) { why = h.why(); h = null; }
      if (h == null && why.length() == 0) why = "the playlist could not be read";
    }
    hls = h;
    // The reader is what fills the buffer, so it starts with the source: nothing on the player's path opens the
    // connection any more, and a source whose reader never started would block the first read for ever.
    startReader();
  }

  /** True when this address is a playlist rather than a byte stream. */
  static boolean isPlaylist(String url) {
    return url != null && url.toLowerCase(java.util.Locale.ROOT).contains(".m3u8");
  }

  /** Whether this source can serve this address at all. False means the caller keeps the direct URL, with {@link #why()}. */
  boolean usable() { return !isPlaylist(url) || hls != null; }
  /** Why the direct URL is in use for a playlist address, in his words. Empty when this source serves it. */
  String why() { return why; }
  boolean isHls() { return hls != null; }

  /** True when this box and this stream can use the source at all. Anything else keeps the direct URL. */
  static boolean supported(String url, boolean live) {
    if (!live || url == null) return false;
    if (android.os.Build.VERSION.SDK_INT < 23) return false;          // MediaDataSource is API 23+
    // A playlist is ours too, read by HlsFeed: the platform player's own HLS client is what made every number on the
    // panel meaningless on the commonest live form he has. Whether a particular playlist can be served is decided by
    // reading it (HlsFeed.open), not by the address: an encrypted or byte-ranged one keeps the direct URL.
    return true;
  }

  /** The buffer in bytes: twenty seconds at the rate this connection is actually giving us, inside a memory bound. */
  int bufferCap() {
    long rate = kbps();                                  // kbit/s measured on this connection
    if (rate <= 0) return BUF_MIN * 3;
    long bytes = rate * 1000 / 8 * SECONDS_AHEAD;        // twenty seconds of it
    return (int) Math.max(BUF_MIN, Math.min(BUF_MAX, bytes));
  }

  // ---------------------------------------------------------------- the reader

  private void startReader() {
    if (reader != null) return;
    reader = new Thread(new Runnable() { public void run() { fillLoop(); } }, "live-source-fill");
    reader.setDaemon(true);
    reader.start();
  }

  /** One thread, one connection at a time: it pulls until the buffer is full, waits for the player to make room, and
   *  rolls the connection at the cap itself, so there is never a reopen on top of a reopen. */
  private void fillLoop() {
    if (hls != null) { fillHls(); return; }
    byte[] chunk = new byte[16 * 1024];
    while (true) {
      if (!awaitRoom()) return;
      int n;
      try {
        if (connBytes >= CAP_BYTES) roll();
        open();
        n = in.read(chunk, 0, chunk.length);           // blocks: a pause is never reported as EOF
      } catch (Throwable t) {
        synchronized (lock) {
          if (closed) return;
          readerDead = true;
          deadWhy = "reader stopped: " + (t.getMessage() == null ? t.toString() : t.getMessage());
          lastReport = stateLocked();
          lock.notifyAll();
        }
        notifyFault(deadWhy);
        return;
      }
      if (n < 0) {
        synchronized (lock) {
          if (closed) return;
          readerDead = true; deadWhy = "the server ended the stream"; lastReport = stateLocked(); lock.notifyAll();
        }
        notifyFault(deadWhy);
        return;
      }
      if (n == 0) continue;
      write(chunk, 0, n);
    }
  }

  /**
   * The playlist form's feeder: whole segments in order, handed to the same buffer the player reads from. Nothing on
   * the player's side of this class changes - it pulls bytes at its own pace and its position stays monotonic - which is
   * the whole point of doing the playlist here rather than in a second player.
   *
   * <p>A segment is written in pieces, waiting for room between them: a 6 s segment of a 10 Mbit/s channel is larger
   * than the whole buffer, and writing it in one go would overwrite bytes the player has not taken yet.
   */
  private void fillHls() {
    try {
      byte[] chunk = new byte[16 * 1024];
      while (true) {
        if (!awaitRoom()) return;
        int n = hls.read(chunk, 0, chunk.length);
        if (n == 0) {
          if (hls.ended()) {
            synchronized (lock) { endedStream = true; lock.notifyAll(); }
            return;
          }
          if (hls.playlistIdleMs() > HlsFeed.PLAYLIST_STALE_MS) {
            synchronized (lock) {
              if (closed) return;
              readerDead = true;
              deadWhy = "the playlist sent no new segment for " + (HlsFeed.PLAYLIST_STALE_MS / 1000) + " s";
              lastReport = stateLocked();
              lock.notifyAll();
            }
            notifyFault(deadWhy);
            return;
          }
          try { Thread.sleep(150); } catch (InterruptedException e) { return; }
          continue;
        }
        write(chunk, 0, n);
      }
    } catch (Throwable t) {
      synchronized (lock) {
        if (closed) return;
        readerDead = true;
        deadWhy = "the playlist feed stopped: " + (t.getMessage() == null ? t.toString() : t.getMessage());
        lastReport = stateLocked();
        lock.notifyAll();
      }
      notifyFault(deadWhy);
    }
  }

  /** Wait until the buffer has room for more. False when the source was closed while waiting. */
  private boolean awaitRoom() {
    synchronized (lock) {
      if (closed) return false;
      while (!closed && pulled - served >= bufferCap()) {
        try { lock.wait(200); } catch (InterruptedException e) { return false; }
      }
      return !closed;
    }
  }

  /** Put bytes in the ring buffer at the reader's own position, and count them. */
  private void write(byte[] chunk, int off, int n) {
    synchronized (lock) {
      if (closed || n <= 0) return;
      long now = android.os.SystemClock.elapsedRealtime();
      if (windowStart == 0 || now - windowStart > 5000) { windowStart = now; windowReads = 0; }
      windowReads++;
      // Copy into the ring buffer at the reader's own position. The player can only be behind us, so the window
      // [served, pulled) is never larger than the buffer, and the modulo write is always safe.
      int at = (int) (pulled % BUF_MAX);
      int room = Math.min(n, BUF_MAX - at);
      System.arraycopy(chunk, off, buf, at, room);
      if (room < n) System.arraycopy(chunk, off + room, buf, 0, n - room);
      pulled += n; connBytes += n;
      if (firstAt == 0) firstAt = now;
      if (firstByteMs < 0 && openAt > 0) firstByteMs = now - openAt;
      lastAt = now;
      lock.notifyAll();
    }
  }

  // ---------------------------------------------------------------- the player

  @Override public int readAt(long position, byte[] buffer, int offset, int size) throws IOException {
    lastPos = position;
    synchronized (lock) {
      if (closed) throw new IOException("source closed");
      if (position < 0) throw new IOException("negative position");
      // A re-read of recent bytes is normal for the TS parser and it is ours to serve.
      if (position < served) {
        int back = fromRing(position, buffer, offset, size);
        if (back > 0) return back;
        lastReport = stateLocked() + " - refused a rewind to " + position;
        throw new IOException("this source serves one sequential stream; position " + position + " is behind " + served);
      }
      // A jump ahead. Inside what the reader already holds it costs nothing; a fresh source takes a position over from a
      // dead one and serves from the live edge of its own connection; anything else is a fault, never EOF.
      if (position > served) {
        long skip = position - served;
        if (skip <= pulled - served) {
          served = position;                                  // it is already in the buffer: skip over it
        } else if (pulled == 0 && skip > SKIP_MAX) {
          served = position; pulled = position;               // a brand new source taking over the player's position
        } else if (skip <= SKIP_MAX) {
          long deadline = android.os.SystemClock.elapsedRealtime() + 12000;
          while (!closed && !readerDead && pulled - served < skip && android.os.SystemClock.elapsedRealtime() < deadline) {
            try { lock.wait(200); } catch (InterruptedException e) { throw new IOException("interrupted"); }
          }
          if (pulled - served >= skip) served = position;
          else { lastReport = stateLocked() + " - could not reach position " + position; notifyFault("could not reach position " + position); throw new IOException("this source could not reach position " + position); }
        } else {
          lastReport = stateLocked() + " - refused a jump of " + skip + " bytes";
          notifyFault("the player asked for a position " + skip + " bytes ahead of the feed");
          throw new IOException("this source serves one sequential stream; position " + position + " is " + skip + " bytes ahead of " + served);
        }
      }
      // Serve from the buffer, blocking only while it is empty.
      long deadline = android.os.SystemClock.elapsedRealtime() + 12000;
      long waitFrom = android.os.SystemClock.elapsedRealtime();
      try {
      while (!closed && pulled == served && !readerDead && !endedStream) {
        if (android.os.SystemClock.elapsedRealtime() > deadline) {
          lastReport = stateLocked() + " - nothing arrived for 12 s";
          notifyFault("no data arrived from the server for 12 s");
          throw new IOException("no data arrived from the server for 12 s");
        }
        try { lock.wait(200); } catch (InterruptedException e) { throw new IOException("interrupted"); }
      }
      } finally {
        if (pulled == served) starvedMs += android.os.SystemClock.elapsedRealtime() - waitFrom;
      }
      if (closed) throw new IOException("source closed");
      // The playlist reached its end and the buffer is drained: that is a real end of stream, and the one case where
      // -1 is the truth. A live stream never gets here.
      if (pulled == served && endedStream) return -1;
      if (pulled == served) {                                  // the reader died with the buffer empty
        lastReport = stateLocked() + " - " + deadWhy;
        throw new IOException(deadWhy.length() > 0 ? deadWhy : "the stream ended");
      }
      int n = (int) Math.min(size, pulled - served);
      int at = (int) (served % BUF_MAX);
      int first = Math.min(n, BUF_MAX - at);
      System.arraycopy(buf, at, buffer, offset, first);
      if (first < n) System.arraycopy(buf, 0, buffer, offset + first, n - first);
      served += n;
      hold(buffer, offset, n);                                 // the rewind window on top of the buffer
      long now = android.os.SystemClock.elapsedRealtime();
      if (takeStart == 0 || now - takeStart > 5000) { takeStart = now; takeReads = 0; }
      takeReads++;
      lastReadAt = now;
      return n;
    }
  }

  // ---------------------------------------------------------------- connection

  private void open() throws IOException {
    if (conn != null) return;
    if (closed) throw new IOException("source closed");
    connBytes = 0;
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    // The same rule as the Media3 data source: an attempt with another one behind it gives up in two seconds, and the
    // last attempt keeps the long window so a genuinely slow server still gets its chance. A live TS is the exception
    // and keeps the long window on every attempt: a TS stream legitimately sends nothing until it has a keyframe, and
    // two seconds there would cut a healthy channel and rotate a player name that was never the problem.
    boolean quick = EngState.quickAttempt && !url.toLowerCase(java.util.Locale.ROOT).endsWith(".ts");
    c.setConnectTimeout(quick ? 2000 : 8000);
    c.setReadTimeout(quick ? 2000 : 12000);                           // a real timeout is an error, not an end
    for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
    Api.track(c);
    boolean first = dnsMs < 0;
    long t0 = android.os.SystemClock.elapsedRealtime();
    if (first) openAt = t0;
    // The name is resolved on its own so DNS is a number of its own and not buried in connect().
    try { InetAddress.getAllByName(c.getURL().getHost()); } catch (Throwable ignored) { }
    long t1 = android.os.SystemClock.elapsedRealtime();
    conn = c;
    c.connect();
    long t2 = android.os.SystemClock.elapsedRealtime();
    in = c.getInputStream();                                          // request sent, response headers back
    long t3 = android.os.SystemClock.elapsedRealtime();
    if (first) { dnsMs = t1 - t0; tcpMs = t2 - t1; respMs = t3 - t2; }
  }

  /** Close the current request and open a new one, keeping the counts: a roll, never an end of stream. Called only from
   *  the reader thread, so there is never a reopen on top of a reopen. */
  private void roll() throws IOException {
    rolls++; lastRollAt = android.os.SystemClock.elapsedRealtime();
    lastReport = "rolled the connection after " + connBytes + " bytes";
    try { if (in != null) in.close(); } catch (Throwable ignored) { }
    try { if (conn != null) { Api.untrack(conn); conn.disconnect(); } } catch (Throwable ignored) { }
    in = null; conn = null;
    connBytes = 0;
    open();
  }

  @Override public long getSize() { return -1; }                      // a live stream has no length

  @Override public void close() throws IOException {
    synchronized (lock) {
      lastReport = stateLocked();
      closed = true;
      lock.notifyAll();
    }
    try { if (in != null) in.close(); } catch (Throwable ignored) { }
    try { if (conn != null) { Api.untrack(conn); conn.disconnect(); } } catch (Throwable ignored) { }
    in = null; conn = null;
    try { if (hls != null) hls.close(); } catch (Throwable ignored) { }
  }

  // ---------------------------------------------------------------- what it did

  private void hold(byte[] b, int off, int n) {
    while (n > 0) {
      if (ringLen == RING) { ringStart++; ringLen--; }
      int at = (int) ((ringStart + ringLen) % RING);
      int room = Math.min(n, RING - at);
      System.arraycopy(b, off, ring, at, room);
      ringLen += room; off += room; n -= room;
    }
  }

  /** Serve a position we have already passed, from the bytes kept, or -1 when it is older than the window. */
  private int fromRing(long position, byte[] buffer, int offset, int size) {
    if (ringLen == 0 || position < ringStart || position >= ringStart + ringLen) return -1;
    int n = (int) Math.min(size, ringStart + ringLen - position);
    int at = (int) (position % RING);
    int first = Math.min(n, RING - at);
    System.arraycopy(ring, at, buffer, offset, first);
    if (first < n) System.arraycopy(ring, 0, buffer, offset + first, n - first);
    return n;
  }

  long servedBytes() { return served; }
  long rolls() { return rolls; }

  /** What the panel actually delivered, in kbit/s, measured across the whole connection: bytes over wall time. */
  long kbps() { long d = lastAt - firstAt; return d <= 0 ? 0 : (pulled * 8000L / d); }

  /** What the playlist feed still holds for the player, in ms of stream. -1 when this is a byte stream, which holds
   *  bytes rather than stated durations. */
  long heldMs() { synchronized (lock) { return heldMsLocked(); } }
  private long heldMsLocked() { return hls == null ? -1 : hls.heldMs(served); }
  long peakHeldMs() { return hls == null ? -1 : hls.peakHeldMs(); }
  /** The variant and segment shape this feed is playing, for the panel's SOURCE line. */
  String hlsLabel() { return hls == null ? "" : hls.label(); }
  long hlsSegments() { return hls == null ? 0 : hls.segments(); }
  long hlsReloads() { return hls == null ? 0 : hls.reloads(); }
  long hlsJumps() { return hls == null ? 0 : hls.jumps(); }
  long hlsDiscos() { return hls == null ? 0 : hls.discos(); }
  /** The bitrate the playlist states for the variant it chose, in kbit/s. 0 when it states none. */
  long variantKbps() { return hls == null ? 0 : hls.variantKbps(); }

  /** How long, in all, the player had to wait for bytes the server had not delivered yet. */
  String starvedText() { synchronized (lock) { return String.format(java.util.Locale.US, "%.1fs", starvedMs / 1000f); } }

  /** What the source last did, in one line: the reserve, the position, the reader and the player. */
  String state() { synchronized (lock) { return stateLocked(); } }

  private String stateLocked() {
    long now = android.os.SystemClock.elapsedRealtime();
    long held = Math.max(0, pulled - served);
    return "served " + served + " B, pulled " + pulled + " B, buffer " + (held / 1024) + " KB"
        + (kbps() > 0 ? " (~" + (held * 8 / 1000 / Math.max(1, kbps())) + " s)" : "")
        + ", last pos " + lastPos
        + ", " + (lastReadAt == 0 ? "no read yet" : (now - lastReadAt) + " ms since the player was served")
        + (hls != null ? ", " + hls.state() + ", ~" + heldMsLocked() + " ms held" : "")
        + ", rolls " + rolls + (rolls > 0 ? " (last " + (now - lastRollAt) + " ms before)" : "")
        + (readerDead ? ", reader stopped: " + deadWhy : "")
        + ", closed " + closed;
  }

  /** The witness we control, two numbers now: what the READER pulled from the server in the last five seconds and what
   *  the PLAYER took from us. Reads still flowing while the picture is stopped means the feed is fine and the decode is
   *  at fault; the reader stalled means it is the server or the connection; the player not taking with a full buffer
   *  means the player stopped asking. */
  String feed() {
    synchronized (lock) {
      long now = android.os.SystemClock.elapsedRealtime();
      long r = (windowStart > 0 && now - windowStart <= 5000) ? windowReads : 0;
      long t = (takeStart > 0 && now - takeStart <= 5000) ? takeReads : 0;
      long held = Math.max(0, pulled - served);
      return "reader/5s " + r + "   player/5s " + t + "   buffer " + (held / 1024) + " KB of " + (bufferCap() / 1024) + " KB"
          + (readerDead ? "   READER STOPPED" : "");
    }
  }

  /** The first connection in four numbers, or a sentence saying it has not happened yet. */
  String timing() {
    if (hls != null) return "playlist read in " + hls.firstPlaylistMs() + " ms: " + hls.label();
    if (dnsMs < 0) return "connection not opened yet";
    return "dns " + dnsMs + " ms, tcp " + tcpMs + " ms, request " + respMs + " ms, first byte "
        + (firstByteMs < 0 ? "not yet" : firstByteMs + " ms from open");
  }

  /** Tell the box once, in the source's own words, that this feed failed. One fault per source is enough: the point is
   *  the address's cooldown, not a count. */
  private void notifyFault(String why) {
    Fault f = fault;
    if (f == null || faulted) return;
    faulted = true;
    try { f.fault(why); } catch (Throwable ignored) { }
  }
}
