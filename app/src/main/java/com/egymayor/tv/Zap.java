package com.egymayor.tv;

/**
 * The five marks of one zap, so the INFO panel can show where the time went on his box. This is an instrument only: each
 * mark is one nanoTime call and one array write, taken where the work already happens, and nothing on the start path is
 * moved or reordered to place them.
 */
final class Zap {
  static final int READ_A = 0, READ_B = 1, ENGINE = 2, CONNECT = 3, FRAME = 4, BYTES = 5;
  // The wait BEFORE the stream work: his press, the player screen appearing, and resolving the channel's address. These
  // are not segments of the zap - they are the seconds that pass before the zap begins, and they were invisible.
  static final int URL_A = 6, URL_B = 7, PICK = 8;
  static final String[] NAME = { "read", "engine", "connect", "bytes", "frame" };
  static final long[] at = new long[9];
  // What the bytes segment was made of, in words, filled in where the source knows it. Cleared with the zap.
  static String detail = "";
  static long begin;
  static long screenAt;   // when the player screen was created, so the total starts there and not at the stream
  static long ms() { return System.nanoTime() / 1000000L; }
  // The marks of the zap itself are cleared here; the two that belong to the wait BEFORE it (the address being asked
  // for) are not, because they happen before the engine exists and would otherwise be wiped the moment it starts.
  static void begin() {
    begin = ms();
    screenGap = (screenAt > 0 && screenAt <= begin) ? begin - screenAt : 0;
    for (int i = 0; i <= BYTES; i++) at[i] = 0;
    detail = "";
    // An attempt that started and never reached a picture leaves its press mark standing, and the next start - which is
    // usually an automatic reconnect with no press of its own - was then measured from that old press. His panel read
    // "pick to engine 355547 ms" on a channel that had been playing. The wait marks belong to one attempt, so an
    // attempt that never finished hands none of them on. The first start after a press keeps them: that press is its own.
    // The press mark belongs to the attempt the press started. A start with no press of its own - an automatic
    // reconnect - clears it, so the panel can never measure a reconnect from a press that happened minutes earlier.
    if (pressFresh) { pressFresh = false; }
    else { at[URL_A] = 0; at[URL_B] = 0; at[PICK] = 0; }
  }
  /** A new player screen: the wait marks of the previous zap cannot belong to this one. They are stamped again in
   *  play(), after this call, so clearing them here can only ever remove a stale value - which is what made a film
   *  panel print "pick to engine 61194 ms" while the picture was already playing. */
  static void screen() { screenAt = ms(); at[URL_A] = 0; at[URL_B] = 0; at[PICK] = 0; }
  static void mark(int i) { if (i >= 0 && i < at.length && at[i] == 0) { at[i] = ms(); if (i == FRAME) done = true; } }
  /** A mark that always writes, for a value stamped twice on purpose (PICK: at the press and again at the address). */
  static void markForce(int i) { if (i >= 0 && i < at.length) { at[i] = ms(); if (i == FRAME) done = true; } }
  static long screenGap;   // the wait before this zap began: creating the screen and reaching the request
  // When he pressed. The figure he judges us by is the first picture drawn, counted from this press and not from the
  // request, so it carries the screen opening and everything before the stream too. The first press of a zap wins; a
  // second press while that zap is still waiting is the same zap. The next press after a picture starts a new one.
  static long tapAt;
  static boolean pressFresh;   // a press has been stamped and no start has used it yet
  static boolean done;
  /**
   * His press. EVERY mark is cleared here, before anything else runs: a mark that can only be cleared by a completed zap
   * survives every zap that fails to reach a picture, and the next press then measures from it - which is how his panel
   * came to read "picture 714312 ms from the tap". PICK is stamped here too, so it always has a value even if the player
   * screen never reaches its own stamp; play() re-stamps it with markForce when the address is known.
   */
  static void tap() {
    if (tapAt == 0 || done) {
      tapAt = ms(); done = false;
      for (int i = 0; i < at.length; i++) at[i] = 0;
      detail = "";
      at[PICK] = tapAt;
      pressFresh = true;
    }
  }
  /** A press that always starts a new zap, even if the last one never reached a picture (a Next on a stream that hung). */
  static void tapNew() { tapAt = ms(); done = false; for (int i = 0; i < at.length; i++) at[i] = 0; detail = ""; at[PICK] = tapAt; pressFresh = true; }
  /**
   * "screen 320 ms  read 3 ms  engine 12 ms  connect 14 ms  bytes 400 ms  frame 2100 ms  total 2500 ms", or the part of
   * it that has happened yet. The total is per zap and freezes at the first frame: it is the number he judges us by, so it
   * must not keep counting while the channel plays. The wait before the zap began is shown once, as "screen".
   */
  static String line() {
    if (begin == 0) return "";
    StringBuilder b = new StringBuilder("ZAP ");
    // The figure that matters, first on the line and counted from his press: the first picture actually drawn. It is
    // the one number his eyes can check, and the only one worth comparing with anything else.
    boolean screenInZap = tapAt > 0 && screenAt > tapAt && (begin == 0 || screenAt <= begin);
    if (tapAt > 0) {
      if (at[FRAME] != 0) b.append("picture ").append(at[FRAME] - tapAt).append(" ms from the tap (all attempts)  ");
      else b.append("picture not yet  ");
      // Where the seconds before the stream went, in the order they happen: his press to the player screen, the screen
      // to the address being asked for, the ask itself, and the ask to the engine starting. Together with the segments
      // below they add up to the picture figure, so a slow zap is readable instead of a single number.
      // The screen time only belongs to this zap when the screen was created between his press and the engine starting.
      // A player screen is not always new: a reused one keeps its old screenAt, and then these two fields printed the age
      // of that screen instead of a step of the zap - his panel read "screen to ask 32810 ms" and "open 32.8 s" next to
      // a picture of 5273 ms. A number that cannot belong to the zap is not printed at all.
      if (screenInZap) b.append("wait: tap to screen ").append(screenAt - tapAt).append(" ms  ");
      if (screenInZap && at[URL_A] != 0 && at[URL_A] > screenAt) b.append("screen to ask ").append(at[URL_A] - screenAt).append(" ms  ");
      if (at[URL_B] != 0 && at[URL_A] != 0) b.append("ask ").append(at[URL_B] - at[URL_A]).append(" ms  ");
      if (at[PICK] != 0 && at[URL_B] != 0 && at[PICK] > at[URL_B]) b.append("ask to pick ").append(at[PICK] - at[URL_B]).append(" ms  ");
      if (at[PICK] != 0 && begin > at[PICK]) b.append("pick to engine ").append(begin - at[PICK]).append(" ms  ");
      else if (at[URL_B] != 0 && begin > at[URL_B]) b.append("ask to engine ").append(begin - at[URL_B]).append(" ms  ");
    }
    // Not a cost and not part of the total: how long the screen had been open before he pressed. It is labelled as
    // elapsed time in seconds so it can never be read as a step of the zap.
    if (screenInZap && screenGap > 0) b.append("open ").append(String.format(java.util.Locale.US, "%.1f", screenGap / 1000.0)).append(" s  ");
    // Two lines, split at the natural point: the press and the picture on the first, the phases after the engine was
    // asked on the second. One long line wrapped where it liked and left a stray "ms" alone on its own line, which is
    // a panel that cannot be read at a glance.
    if (tapAt > 0) b.append("\n");
    // Explicit segments, each from the mark before it to its own mark. The frame is the end of the line, never a
    // segment of its own, and a segment whose start or end has not happened yet is simply not printed.
    long readFrom = at[READ_A] != 0 ? at[READ_A] : begin;
    long[] from = { readFrom, at[READ_B] != 0 ? at[READ_B] : readFrom, at[ENGINE] != 0 ? at[ENGINE] : readFrom,
                    at[CONNECT] != 0 ? at[CONNECT] : readFrom, at[BYTES] != 0 ? at[BYTES] : readFrom };
    int[] to = { READ_B, ENGINE, CONNECT, BYTES, FRAME };
    boolean any = false;
    for (int i = 0; i < NAME.length; i++) {
      long t = at[to[i]];
      if (t == 0) continue;
      b.append(NAME[i]).append(' ').append(Math.max(0, t - from[i])).append(" ms  ");
      any = true;
    }
    if (detail.length() > 0) b.append("  [").append(detail).append("]");
    if (at[FRAME] != 0) b.append("last start ").append(at[FRAME] - begin).append(" ms (the phases above are this attempt only)");
    else if (any) b.append("last start so far ").append(ms() - begin).append(" ms");
    return b.toString().trim();
  }
}
