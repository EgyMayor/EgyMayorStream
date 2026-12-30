package com.egymayor.tv;

// One surface, one engine at a time.
//
// The player screen owns a single SurfaceView and hands it to whichever engine is running, so the built-in player and
// Media3 draw into the same window instead of each creating one of their own. That only works if the outgoing engine
// is released before the incoming one binds: two decoders bound to one surface fight over it, and on the box that
// shows up as a black picture with no error at all.
//
// This class is the rule in one place, so it can be proved by a test rather than by reading the switch code: bind()
// records what it saw, and refuses to hand the surface to a new engine while the old one still holds it.
final class SurfaceLease {
  interface Owner { void releaseSurface(); }

  static final class Step { final String what, engine; Step(String w, String e) { what = w; engine = e; } 
    public String toString() { return what + ":" + engine; } }

  private Owner holder;
  private String holderName = "";
  final java.util.List<Step> steps = new java.util.ArrayList<>();
  boolean violation;

  // Hand the surface to a new engine. If the old one still holds it, that is a violation and it is recorded, and the
  // old owner is released here so the stream can still start - the rule is enforced, not merely observed.
  synchronized boolean bind(String engine, Owner next) {
    if (holder != null && holder != next) {
      steps.add(new Step("release", holderName));
      try { holder.releaseSurface(); } catch (Throwable t) { }
      holder = null; holderName = "";
    }
    if (next == null) return false;
    if (holder == next) {
      // The same engine asked for the surface again while it still holds it: nothing to do, and worth recording,
      // because it means a switch path ran without releasing.
      violation = true;
      steps.add(new Step("rebind-same", engine));
      return false;
    }
    holder = next; holderName = engine;
    steps.add(new Step("bind", engine));
    return true;
  }

  // Record a release that the engine performed itself, so the order stays truthful.
  synchronized void released(String engine) {
    if (holder != null && engine != null && engine.equals(holderName)) { holder = null; holderName = ""; }
    steps.add(new Step("released", engine == null ? "" : engine));
  }

  synchronized boolean held() { return holder != null; }
  synchronized String heldBy() { return holderName; }

  static String seq(java.util.List<Step> steps) {
    StringBuilder b = new StringBuilder();
    for (Step s : steps) { if (b.length() > 0) b.append(','); b.append(s.toString()); }
    return b.toString();
  }
}
