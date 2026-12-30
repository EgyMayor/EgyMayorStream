package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// Credentials and addresses, three rules:
//  1. No password leaves the account's own group - not by the pass, not by a redirect, not by a direct call.
//  2. No note in the diagnostic report prints a URL whole: an Xtream stream URL carries the username and password in
//     its path, so every note goes through one redaction.
//  3. The redirect check compares the origin, port included.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class CredScopeTest {
  static String read(String rel) throws Exception {
    java.io.File f = new java.io.File(System.getProperty("user.dir"), "src/main/java/com/egymayor/tv/" + rel);
    if (!f.exists()) f = new java.io.File("app/src/main/java/com/egymayor/tv/" + rel);
    return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
  }

  @Test public void thePassOnlyWalksTheAccountsOwnGroup() throws Exception {
    String s = read("Servers.java");
    int at = s.indexOf("static void passAgain(");
    org.junit.Assert.assertTrue("the pass exists", at > 0);
    String body = s.substring(at, s.indexOf("\n  }", at));
    System.out.println("CREDSCOPE passAgain: " + body.replace('\n', ' '));
    org.junit.Assert.assertTrue("it reads the account's group", body.contains("probeGroup"));
    org.junit.Assert.assertFalse("it no longer walks the whole server list", body.contains("for (Server s : list)"));
  }

  @Test public void loginRefusesAnAddressOutsideTheGroup() throws Exception {
    String s = read("Servers.java");
    int at = s.indexOf("static Addr login(");
    String body = s.substring(at, at + 900);
    System.out.println("CREDSCOPE login head: " + body.substring(0, 420).replace('\n', ' '));
    org.junit.Assert.assertTrue("the gate is before any request", body.contains("if (!inProbeGroup(base)) return null;"));
    int gate = body.indexOf("inProbeGroup(base)");
    int firstReq = body.indexOf("openConnection");
    org.junit.Assert.assertTrue("and it comes before the connection is opened", firstReq < 0 || gate < firstReq);
  }

  @Test public void theRedirectCheckComparesThePortToo() throws Exception {
    String s = read("Servers.java");
    int at = s.indexOf("static boolean sameGroupHost(");
    String body = s.substring(at, s.indexOf("\n  }", at));
    System.out.println("CREDSCOPE sameGroupHost: " + body.replace('\n', ' '));
    org.junit.Assert.assertTrue("the port is part of the origin", body.contains("effPort(target)") && body.contains("effPort(a)"));
  }

  @Test public void noNotePrintsAUrlWhole() throws Exception {
    for (String f : new String[] { "PlayerActivity.java", "Eng.java", "Servers.java" }) {
      String s = read(f);
      int at = 0;
      while ((at = s.indexOf("ReportLog.note(", at)) >= 0) {
        int end = s.indexOf(");", at);
        String call = s.substring(at, end < 0 ? s.length() : end);
        boolean namesAnAddress = call.contains("urls[") || call.contains("u0") || call.contains("u[0]") || call.contains("url.substring");
        if (namesAnAddress) {
          System.out.println("CREDSCOPE note: " + call.replace('\n', ' '));
          org.junit.Assert.assertTrue("a note that names an address must redact it: " + call, call.contains("ReportLog.redact("));
        }
        at += 5;
      }
    }
  }

  @Test public void theRedactionKeepsTheHostAndDropsTheCredentials() {
    String out = ReportLog.redact("http://panel.example:8080/live/ahmed/secret123/42.ts");
    System.out.println("CREDSCOPE redact -> " + out);
    org.junit.Assert.assertFalse("no username", out.contains("ahmed"));
    org.junit.Assert.assertFalse("no password", out.contains("secret123"));
    org.junit.Assert.assertFalse("no path", out.contains("/live"));
    org.junit.Assert.assertTrue("but the host and port are still there", out.contains("8080"));
  }
}
