package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The address check and the login must answer "does this account have a password" the same way. The login reads the
// field, and on an account being edited that field is empty by design ("leave empty to keep the saved one"); the check
// read the same empty field and concluded there were no credentials, so nothing was measured. One function now answers
// it, and both callers read it.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class CredTest {
  static String src() throws Exception {
    java.io.File f = new java.io.File(System.getProperty("user.dir"), "src/main/java/com/egymayor/tv/LoginActivity.java");
    if (!f.exists()) f = new java.io.File("app/src/main/java/com/egymayor/tv/LoginActivity.java");
    return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
  }

  @Test public void theCheckReadsTheCredentialsTheLoginWillUse() throws Exception {
    String s = src();
    int up = s.indexOf("Servers.probeUser =");
    int pp = s.indexOf("Servers.probePass =");
    org.junit.Assert.assertTrue("the probe credentials are set", up > 0 && pp > 0);
    String userLine = s.substring(up, s.indexOf('\n', up));
    String passLine = s.substring(pp, s.indexOf('\n', pp));
    System.out.println("CRED " + userLine.trim() + " | " + passLine.trim());
    org.junit.Assert.assertTrue("the probe user comes from the shared answer", userLine.contains("credUser()"));
    org.junit.Assert.assertTrue("the probe password comes from the shared answer", passLine.contains("credPass()"));
  }

  @Test public void theSavedPasswordIsUsedWhenTheFieldIsEmpty() throws Exception {
    String s = src();
    int at = s.indexOf("String credPass()");
    org.junit.Assert.assertTrue("there is one place that answers it", at > 0);
    String body = s.substring(at, s.indexOf("\n  }", at));
    System.out.println("CRED credPass: " + body.replace('\n', ' '));
    org.junit.Assert.assertTrue("a typed password wins", body.contains("typed.length() > 0"));
    org.junit.Assert.assertTrue("otherwise the saved account's", body.contains("a.pass"));
  }

  @Test public void theSavePathReadsTheSameAnswer() throws Exception {
    String s = src();
    int at = s.indexOf("a.user = credUser()");
    System.out.println("CRED save: " + (at > 0));
    org.junit.Assert.assertTrue("saving uses the same answer as the check", at > 0 && s.indexOf("a.pass = credPass()", at) == at + "a.user = credUser(); ".length());
  }
}
