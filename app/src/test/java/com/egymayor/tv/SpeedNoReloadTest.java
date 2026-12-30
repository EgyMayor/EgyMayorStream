package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// Changing speed must be a parameter on the player that is already playing: no release, no reopen, no lost position.
// It used to reopen the stream whenever tunneling was on, which is the reconnect he saw. These hold that shut.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class SpeedNoReloadTest {
  static String read(String rel) throws Exception {
    java.io.File f = new java.io.File(System.getProperty("user.dir"), "src/main/java/com/egymayor/tv/" + rel);
    if (!f.exists()) f = new java.io.File("app/src/main/java/com/egymayor/tv/" + rel);
    return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
  }
  static String method(String src, String signature) {
    int at = src.indexOf(signature);
    org.junit.Assert.assertTrue("the method is in the file: " + signature, at >= 0);
    int open = src.indexOf('{', at);
    int depth = 0;
    for (int i = open; i < src.length(); i++) {
      char c = src.charAt(i);
      if (c == '{') depth++;
      else if (c == '}') { depth--; if (depth == 0) return src.substring(at, i + 1); }
    }
    return src.substring(at);
  }

  @Test public void changingSpeedNeverReopensTheStream() throws Exception {
    String body = method(read("PlayerActivity.java"), "void applySpeed(boolean warn)");
    System.out.println("SPEED applySpeed: " + body.replace('\n', ' '));
    org.junit.Assert.assertFalse("no engine release on a speed change", body.contains("releaseEng()"));
    org.junit.Assert.assertFalse("no restart on a speed change", body.contains("startEngine("));
    org.junit.Assert.assertTrue("the speed is set on the running player", body.contains("eng.setSpeed("));
  }

  @Test public void theEngineIsNeverTunneledSoSpeedCanApplyInPlace() throws Exception {
    String src = read("PlayerActivity.java");
    System.out.println("SPEED tunnel lines: " + src.contains("ExoEng.tunnelOn = false;"));
    org.junit.Assert.assertTrue("tunneling is off where the engine is built", src.contains("ExoEng.tunnelOn = false;"));
    org.junit.Assert.assertFalse("and it is never switched on for films", src.contains("ExoEng.tunnelOn = !live"));
  }

  @Test public void bothEnginesChangeSpeedWithoutARestart() throws Exception {
    String eng = read("Eng.java");
    String exo = method(eng, "public boolean setSpeed(float s) { try { p.setPlaybackSpeed(s); return true; }");
    String builtin = method(eng, "public boolean setSpeed(float s) {");
    String builtinApply = method(eng, "void applySpeed() {");
    System.out.println("SPEED exo: " + exo.replace('\n', ' '));
    System.out.println("SPEED builtin: " + builtin.replace('\n', ' '));
    org.junit.Assert.assertTrue("Media3 takes the speed on the running player", exo.contains("p.setPlaybackSpeed(s)"));
    org.junit.Assert.assertTrue("the built-in player takes it on the running player", builtinApply.contains("mp.setPlaybackParams(pp)"));
    org.junit.Assert.assertFalse("Media3 does not restart", exo.contains("releaseEng") || exo.contains("startEngine"));
    org.junit.Assert.assertFalse("the built-in player does not restart", builtin.contains("releaseEng") || builtin.contains("startEngine"));
  }
}
