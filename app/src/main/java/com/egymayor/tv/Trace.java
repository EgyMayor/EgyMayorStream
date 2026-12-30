package com.egymayor.tv;

/**
 * A short rolling list of what the player actually did, for the information panel: the open, each start, the first byte,
 * the first frame, every retry with its reason, every engine error and every reload. One screenshot of the panel then
 * carries the sequence, so a live failure can be read instead of asked about.
 *
 * It is an instrument only: one array write where the work already happens, nothing reordered, nothing blocked, and it
 * never changes what the player does. Times are seconds since this channel was opened.
 */
final class Trace {
  static final int MAX = 12;
  private static final long[] at = new long[MAX];
  private static final String[] what = new String[MAX];
  private static int count, next;
  private static long base;

  private Trace() { }

  /** A channel opened: the list starts again, so the panel never shows the previous channel's history. */
  static void reset() {
    base = android.os.SystemClock.elapsedRealtime();
    count = 0; next = 0;
    for (int i = 0; i < MAX; i++) { at[i] = 0; what[i] = null; }
  }

  /** One event. The label is ours, never a server string, so it can never carry an address. */
  static void add(String label) {
    if (label == null || label.length() == 0) return;
    // The labels are ours, but a caller may hand one that quotes a server: scrubbed here as well, so the panel and the
    // export can never disagree about what is safe to show.
    label = U.scrubUrls(label);
    if (base == 0) base = android.os.SystemClock.elapsedRealtime();
    at[next] = android.os.SystemClock.elapsedRealtime() - base;
    what[next] = label.length() > 90 ? label.substring(0, 90) : label;
    next = (next + 1) % MAX;
    if (count < MAX) count++;
  }

  static int size() { return count; }

  /** How long this channel has been watched: since the list was reset. */
  static long watchingMs() { return base == 0 ? 0 : android.os.SystemClock.elapsedRealtime() - base; }

  /** The list oldest first, "1.2s open live | 1.4s start ...". Empty when nothing has happened yet. */
  static String lines() {
    if (count == 0) return "";
    StringBuilder b = new StringBuilder();
    int start = count == MAX ? next : 0;
    for (int i = 0; i < count; i++) {
      int k = (start + i) % MAX;
      if (what[k] == null) continue;
      if (b.length() > 0) b.append(" | ");
      b.append(String.format(java.util.Locale.US, "%.1fs ", at[k] / 1000f)).append(what[k]);
    }
    return b.toString();
  }
}
