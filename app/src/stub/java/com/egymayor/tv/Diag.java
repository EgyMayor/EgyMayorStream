package com.egymayor.tv;

import android.content.Context;

// Release build's stand-in for the timing readout. A normal build compiles this file instead of the real
// Diag.java in src/diag/java, so no timing code, log tag or file writing ends up in the release APK at all.
// Every call site stays the same, which keeps the diagnostic build made from the same source.
final class Diag {
  static void begin(String k) { }
  static long end(String k, String extra) { return 0; }
  static void note(String k, String v) { }
  static void since(String k, String extra) { }
  static void session(Context c) { }
  static void flush(Context c) { }
}
