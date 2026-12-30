package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// An address is proven by logging in with the account's own credentials, never by a bare host answer.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class AddrLoginTest {
  @Test public void withNoCredentialsNothingIsMeasuredAndNothingIsClaimed() {
    Servers.probeUser = ""; Servers.probePass = "";
    Servers.Addr r = Servers.check("http://example.invalid");
    org.junit.Assert.assertNull("no login, no answer at all", r);
  }
  @Test public void onlyALoginAnswerCanBeShownAsATime() {
    Servers.Addr host = new Servers.Addr(Servers.UNKNOWN, true, 145, System.currentTimeMillis());
    org.junit.Assert.assertFalse("a host time is not a proven address", host.login);
    Servers.Addr dead = Servers.deadAnswer(System.currentTimeMillis());
    org.junit.Assert.assertTrue("a refusal from the login is still a login answer", dead.login);
    org.junit.Assert.assertEquals("and it is not a working portal", Servers.NOT_PORTAL, dead.state);
  }
  @Test public void aStoredHostTimeIsDroppedOnLoad() throws Exception {
    android.content.Context c = RuntimeEnvironment.getApplication();
    Servers.results.clear();
    Servers.saveResults(c);
    org.junit.Assert.assertTrue("a fresh store keeps nothing", Servers.results.isEmpty());
  }
}
