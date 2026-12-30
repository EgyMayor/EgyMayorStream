package com.egymayor.tv;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * The playlist form, read by us.
 *
 * <p>His channel is served as an .m3u8, and until now that address was handed to the platform player whole: it opened
 * the connection, chose the variant, fetched the segments and kept whatever cushion it liked. Nothing we measured
 * existed on that path - no bytes, no hold, no arrival rate - which is why the allocator work changed nothing on the
 * commonest live case he has.
 *
 * <p>This class is the reading half only: text in, decisions out. It holds no connection and no state, so every rule in
 * it is decided by a test rather than by watching a channel. {@link HlsFeed} does the fetching, and the player still
 * pulls bytes from {@link LiveSource} exactly as it does for a TS stream.
 *
 * <p>The rules that matter, each one a decision he would notice if it were wrong:
 * <ul>
 *   <li>ONE variant for the life of the stream. Switching variants mid-play would change the resolution under him and
 *       break the single sequential byte stream the player is reading.</li>
 *   <li>The variant is the best one this box can decode: highest bandwidth at or below 1080 lines. A 4K variant on a
 *       1080p TV is a stream it cannot decode, and a panel that offers one usually offers the 1080p one beside it.</li>
 *   <li>A live playlist is joined at the live edge minus the cushion, never at its first segment: the first segment of
 *       a rolling window is the oldest one, and starting there would play minutes behind and then race.</li>
 *   <li>A segment that has already rolled out of the window is skipped forward, never treated as the end of the
 *       stream.</li>
 * </ul>
 */
final class Hls {

  /** The ceiling for the variant we choose: his box is 1920x1080 and the decoder lists that size. */
  static final int MAX_HEIGHT = 1080;

  private Hls() { }

  // ---------------------------------------------------------------- the master playlist

  static final class Variant {
    String uri = "";
    long bw;
    int w, h;
    String codecs = "";
    String audio = "";      // an AUDIO group name: this variant carries no sound of its own
    String label() {
      String size = w > 0 && h > 0 ? w + "x" + h : "size not stated";
      return size + (bw > 0 ? " " + (bw / 1000) + " kbit/s" : "");
    }
  }

  static boolean isMaster(String text) { return text != null && text.contains("#EXT-X-STREAM-INF"); }

  /** Every variant a master playlist offers, with its address made absolute against the playlist's own address. */
  static List<Variant> variants(String master, String base) {
    List<Variant> out = new ArrayList<>();
    if (master == null) return out;
    String[] lines = master.split("\r?\n");
    Variant pending = null;
    for (String raw : lines) {
      String line = raw.trim();
      if (line.length() == 0) continue;
      if (line.startsWith("#EXT-X-STREAM-INF:")) {
        pending = new Variant();
        String a = line.substring("#EXT-X-STREAM-INF:".length());
        pending.bw = num(attr(a, "BANDWIDTH"), -1);
        String res = attr(a, "RESOLUTION");
        int x = res == null ? -1 : res.toLowerCase(java.util.Locale.ROOT).indexOf('x');
        if (x > 0) {
          pending.w = (int) num(res.substring(0, x), 0);
          pending.h = (int) num(res.substring(x + 1), 0);
        }
        String c = attr(a, "CODECS");
        pending.codecs = c == null ? "" : c;
        String au = attr(a, "AUDIO");
        pending.audio = au == null ? "" : au;
        continue;
      }
      if (line.startsWith("#")) continue;
      if (pending != null) {
        pending.uri = resolve(base, line);
        out.add(pending);
        pending = null;
      }
    }
    return out;
  }

  /**
   * The variant to play: the highest bandwidth this box can decode. A variant whose height is stated above the ceiling
   * is not a candidate; when no variant states a height, bandwidth alone decides. Zero when there is nothing to choose.
   */
  static int pickVariant(List<Variant> v) {
    if (v == null || v.isEmpty()) return -1;
    int best = -1;
    boolean anySized = false;
    for (Variant x : v) if (x.h > 0) { anySized = true; break; }
    for (int i = 0; i < v.size(); i++) {
      Variant x = v.get(i);
      if (anySized && x.h > MAX_HEIGHT) continue;
      if (best < 0 || x.bw > v.get(best).bw) best = i;
    }
    // Every variant is above the ceiling: the smallest one is the only honest choice, since the decoder can refuse all
    // of them and the panel will then say what the decoder said.
    if (best < 0) {
      for (int i = 0; i < v.size(); i++) if (best < 0 || v.get(i).h < v.get(best).h) best = i;
    }
    return best;
  }

  // ---------------------------------------------------------------- the media playlist

  static final class Seg {
    String uri = "";
    double dur;             // seconds, as the playlist states it
    boolean disco;          // #EXT-X-DISCONTINUITY was seen before this segment
    String mapUri = "";     // #EXT-X-MAP in force for this segment (fragmented MP4)
    String keyUri = "";     // #EXT-X-KEY in force for this segment
    String iv = "";         // the explicit IV from the key line, when it names one
    long seq;               // this segment's media sequence number
  }

  static final class Media {
    int target;             // #EXT-X-TARGETDURATION, seconds
    long mediaSeq;          // #EXT-X-MEDIA-SEQUENCE
    boolean endList;        // #EXT-X-ENDLIST: this playlist will not grow again
    String method = "NONE"; // the encryption in force, as the playlist last stated it
    String keyUri = "";
    String keyFormat = "";
    boolean byteRange;      // the playlist addresses parts of one file, which we do not fetch
    List<Seg> segs = new ArrayList<>();
  }

  /** Read a media playlist. Addresses are made absolute against {@code base}, which must be the playlist's own final
   *  address (after any redirect), because segment addresses are usually relative to it. */
  static Media media(String text, String base) {
    Media m = new Media();
    if (text == null) return m;
    String[] lines = text.split("\r?\n");
    double dur = -1;
    boolean disco = false;
    String map = "", key = "", iv = "", method = "NONE", keyFormat = "";
    long seq = 0;
    for (String raw : lines) {
      String line = raw.trim();
      if (line.length() == 0) continue;
      if (line.startsWith("#EXT-X-TARGETDURATION:")) { m.target = (int) num(line.substring(22), 0); continue; }
      if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) { m.mediaSeq = num(line.substring(22), 0); seq = m.mediaSeq; continue; }
      if (line.startsWith("#EXT-X-ENDLIST")) { m.endList = true; continue; }
      if (line.startsWith("#EXT-X-BYTERANGE")) { m.byteRange = true; continue; }
      if (line.startsWith("#EXT-X-DISCONTINUITY-SEQUENCE")) continue;
      if (line.startsWith("#EXT-X-DISCONTINUITY")) { disco = true; continue; }
      if (line.startsWith("#EXT-X-MAP:")) {
        String u = attr(line.substring(11), "URI");
        map = u == null ? "" : resolve(base, u);
        continue;
      }
      if (line.startsWith("#EXT-X-KEY:")) {
        String a = line.substring(11);
        String mm = attr(a, "METHOD");
        method = mm == null ? "NONE" : mm.toUpperCase(java.util.Locale.ROOT);
        String u = attr(a, "URI");
        key = u == null ? "" : resolve(base, u);
        String i = attr(a, "IV");
        iv = i == null ? "" : i;
        String kf = attr(a, "KEYFORMAT");
        keyFormat = kf == null ? "" : kf;
        continue;
      }
      if (line.startsWith("#EXTINF:")) {
        String d = line.substring(8);
        int c = d.indexOf(',');
        dur = numD(c >= 0 ? d.substring(0, c) : d, 0);
        continue;
      }
      if (line.startsWith("#")) continue;
      // A URI line: one segment.
      Seg s = new Seg();
      s.uri = resolve(base, line);
      s.dur = dur < 0 ? 0 : dur;
      s.disco = disco;
      s.mapUri = map;
      s.keyUri = key;
      s.iv = iv;
      s.seq = seq++;
      m.segs.add(s);
      dur = -1; disco = false;
    }
    m.method = method; m.keyUri = key; m.keyFormat = keyFormat;
    return m;
  }

  /**
   * Where to join a live playlist: the last segments whose stated durations add up to at least the cushion, so the
   * player starts with the hold he asked for already behind it. At least one segment, and never earlier than the window
   * the playlist still carries.
   */
  static int startIndex(Media m, long cushionMs) {
    if (m == null || m.segs.isEmpty()) return 0;
    long want = Math.max(0, cushionMs);
    double sum = 0;
    int i = m.segs.size() - 1;
    for (; i >= 0; i--) {
      sum += m.segs.get(i).dur * 1000.0;
      if (sum >= want) break;
    }
    return Math.max(0, Math.min(m.segs.size() - 1, i));
  }

  /**
   * Why a chosen variant cannot be fed from our bytes. A variant that names an AUDIO group carries no sound of its own,
   * and joining the two streams is the platform player's own HLS client's job, not ours: a video-only stream here would
   * be his sound-with-no-picture fault made permanent, so the address keeps the direct URL instead.
   */
  static String whyNotVariant(Variant v) {
    if (v == null) return "the playlist names no playable variant";
    if (v.audio.length() > 0)
      return "this playlist keeps its sound in a separate stream (audio group " + v.audio + "), which only the platform player can join";
    if (v.uri.length() == 0) return "the chosen variant has no address";
    return "";
  }

  /**
   * Whether this playlist is one we can feed the platform player from our own bytes. An AES-128 playlist is served
   * after decryption with the key the playlist names. Anything else - SAMPLE-AES, a key format that is not the identity
   * one, a DRM system - cannot be turned into plain bytes here, and the address keeps the platform player's own HLS
   * client instead: the direct URL is a working path, and it is better than a source that hands the decoder ciphertext.
   */
  static boolean canServe(Media m) {
    if (m == null) return false;
    if (m.segs.isEmpty() || m.byteRange) return false;
    if (m.method.equals("NONE")) return true;
    if (!m.method.equals("AES-128")) return false;
    if (m.keyUri.length() == 0) return false;
    return m.keyFormat.length() == 0 || m.keyFormat.equals("identity");
  }

  /** Why a playlist cannot be served from our own bytes, in his words. Empty when it can. */
  static String whyNot(Media m) {
    if (m == null) return "the playlist could not be read";
    if (m.segs.isEmpty()) return "the playlist names no segments";
    if (m.byteRange) return "the playlist addresses parts of one file by byte range, which only the platform player fetches";
    if (canServe(m)) return "";
    if (!m.method.equals("AES-128") && !m.method.equals("NONE"))
      return "the playlist is encrypted with " + m.method + ", which only the platform player can decode";
    if (m.keyUri.length() == 0) return "the playlist is encrypted and names no key";
    return "the playlist's key format (" + m.keyFormat + ") is not one we can unwrap";
  }

  // ---------------------------------------------------------------- the arithmetic

  /** The IV for a segment that has none of its own: its media sequence number, 128 bits big-endian. */
  static byte[] ivFor(long seq) {
    byte[] iv = new byte[16];
    for (int i = 15; i >= 0; i--) { iv[i] = (byte) (seq & 0xff); seq >>= 8; }
    return iv;
  }

  /** An IV written as 0x... in the playlist, or null when the text is not one. */
  static byte[] parseIv(String s) {
    if (s == null) return null;
    String t = s.trim();
    if (t.startsWith("0x") || t.startsWith("0X")) t = t.substring(2);
    if (t.length() == 0 || t.length() % 2 != 0 || t.length() > 32) return null;
    byte[] out = new byte[16];
    int off = 16 - t.length() / 2;
    for (int i = 0; i < t.length(); i += 2) {
      int hi = Character.digit(t.charAt(i), 16), lo = Character.digit(t.charAt(i + 1), 16);
      if (hi < 0 || lo < 0) return null;
      out[off + i / 2] = (byte) ((hi << 4) | lo);
    }
    return out;
  }

  /**
   * Decrypt one AES-128 segment: CBC, and the padding is part of the format, so it is taken off here. A segment whose
   * padding is not the shape the format states is handed back as it arrived rather than truncated on a guess.
   */
  static byte[] decrypt(byte[] in, byte[] key, byte[] iv) throws Exception {
    javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CBC/NoPadding");
    c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"),
        new javax.crypto.spec.IvParameterSpec(iv));
    byte[] out = c.doFinal(in);
    int pad = out.length == 0 ? 0 : (out[out.length - 1] & 0xff);
    if (pad > 0 && pad <= 16 && pad <= out.length) {
      boolean ok = true;
      for (int i = out.length - pad; i < out.length; i++) if ((out[i] & 0xff) != pad) { ok = false; break; }
      if (ok) {
        byte[] t = new byte[out.length - pad];
        System.arraycopy(out, 0, t, 0, t.length);
        return t;
      }
    }
    return out;
  }

  // ---------------------------------------------------------------- small helpers

  /** A relative address from a playlist, made absolute against the playlist's own address. */
  static String resolve(String base, String ref) {
    if (ref == null) return "";
    String r = ref.trim();
    if (r.length() == 0) return "";
    String l = r.toLowerCase(java.util.Locale.ROOT);
    if (l.startsWith("http://") || l.startsWith("https://")) return r;
    try { return new URI(base).resolve(r).toString(); }
    catch (Throwable t) {
      int slash = base.lastIndexOf('/');
      return slash > 0 ? base.substring(0, slash + 1) + r : r;
    }
  }

  /** One attribute of an #EXT-X- line. Quoted values may contain commas, which is why this is not a split. */
  static String attr(String line, String name) {
    if (line == null || name == null) return null;
    int i = 0;
    while (i < line.length()) {
      int eq = line.indexOf('=', i);
      if (eq < 0) return null;
      String k = line.substring(i, eq).trim();
      int at = k.lastIndexOf(',');
      if (at >= 0) k = k.substring(at + 1).trim();
      int v = eq + 1;
      String val;
      if (v < line.length() && line.charAt(v) == '"') {
        int close = line.indexOf('"', v + 1);
        if (close < 0) return null;
        val = line.substring(v + 1, close);
        i = close + 1;
        int comma = line.indexOf(',', i);
        i = comma < 0 ? line.length() : comma + 1;
      } else {
        int comma = line.indexOf(',', v);
        val = line.substring(v, comma < 0 ? line.length() : comma).trim();
        i = comma < 0 ? line.length() : comma + 1;
      }
      if (k.equalsIgnoreCase(name)) return val;
    }
    return null;
  }

  /** A duration as the playlist states it: seconds, with its fraction kept. */
  static double numD(String s, double def) {
    if (s == null) return def;
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if ((c >= '0' && c <= '9') || (c == '.' && b.indexOf(".") < 0)) b.append(c);
      else if (b.length() > 0) break;
    }
    if (b.length() == 0) return def;
    try { return Double.parseDouble(b.toString()); } catch (Throwable t) { return def; }
  }

  static long num(String s, long def) {
    if (s == null) return def;
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if ((c >= '0' && c <= '9') || (c == '.' && b.indexOf(".") < 0)) b.append(c);
      else if (b.length() > 0) break;
    }
    if (b.length() == 0) return def;
    try { return (long) Double.parseDouble(b.toString()); } catch (Throwable t) { return def; }
  }
}
