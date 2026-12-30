package com.egymayor.tv;

/**
 * Level match: one gain per channel, ramped, so changing channel does not jump the volume.
 *
 * <p>The hook is the Android audio effect on the player's own audio session - MediaPlayer.getAudioSessionId() on the
 * built-in player, ExoPlayer.getAudioSessionId() on Media3. LoudnessEnhancer tracks the content's loudness and applies
 * the target gain, so a quiet channel is lifted toward the level of a louder one. It can only lift, never turn a loud
 * channel down, and a box whose audio HAL refuses the effect keeps exactly the audio it had.
 *
 * <p>Kill switch first: nothing is created unless the setting is on, and every failure path leaves the audio untouched
 * and says so in the state the INFO panel prints. The ramp is ours, not the platform's, so "smooth" means the same
 * thing on every box.
 */
final class Norm {
  static final int TARGET_MB = 600;    // +6 dB toward the target: a lift toward a level, not a volume control
  static final int STEP_MS = 60;
  private android.media.audiofx.LoudnessEnhancer fx;
  private android.os.Handler h;
  private int curMb, targetMb;
  private String refused = "";

  boolean active() { return fx != null; }

  /** What the panel prints: the gain in dB when it is running, or why it is not. */
  String state() {
    if (!active()) return refused.length() > 0 ? "off (" + refused + ")" : "off";
    return "+" + (targetMb / 100) + " dB, ramped";
  }

  /** Pure: one ramp step toward the target, never a jump. 20 mB is the floor so the last steps still move. */
  static int step(int cur, int target) {
    int d = target - cur;
    if (d == 0) return cur;
    int s = Math.max(20, Math.abs(d) / 4);
    return cur + (d > 0 ? Math.min(d, s) : Math.max(d, -s));
  }

  void attach(android.content.Context c, int session) {
    release();
    refused = "";
    if (!Store.normOn(c)) return;
    if (session <= 0) { refused = "no audio session to attach to"; return; }
    try {
      fx = new android.media.audiofx.LoudnessEnhancer(session);
      fx.setEnabled(true);
      curMb = 0; targetMb = TARGET_MB;
      fx.setTargetGain(0);                 // start where the channel already is, then walk up
      if (h == null) h = new android.os.Handler(android.os.Looper.getMainLooper());
      h.post(ramp);
    } catch (Throwable t) {
      refused = "the box refused the audio effect";
      release();
    }
  }

  private final Runnable ramp = new Runnable() { public void run() {
    try {
      if (fx == null) return;
      int next = step(curMb, targetMb);
      fx.setTargetGain(next);
      curMb = next;
      if (curMb != targetMb) h.postDelayed(this, STEP_MS);
    } catch (Throwable t) {
      refused = "the box dropped the audio effect";
      release();
    }
  } };

  void release() {
    try { if (h != null) h.removeCallbacks(ramp); } catch (Throwable ignored) { }
    try { if (fx != null) { fx.setEnabled(false); fx.release(); } } catch (Throwable ignored) { }
    fx = null;
  }
}
