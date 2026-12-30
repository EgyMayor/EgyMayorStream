package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// Our own byte supply is remembered per ADDRESS and it comes back on its own. Only our own source's faults may put it
// off: the platform player's error names nothing about the feed, so it never touches it.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class DataSourceSwitchTest {
  static final String A = "http://host-a.example:8080/live/user/pass/1.ts";
  static final String A2 = "http://host-a.example:8080/live/user/pass/2.ts";
  static final String B = "http://host-b.example:8080/live/user/pass/1.ts";

  @Test public void anAddressThatNeverFailedIsAllowed() {
    android.content.Context c = RuntimeEnvironment.getApplication();
    org.junit.Assert.assertTrue(Store.dataSourceOk(c, A));
    org.junit.Assert.assertEquals("and there is no reason to print", "", Store.dataSourceWhy(c, A));
  }

  @Test public void aFaultTakesThePathFromThatAddressOnly() {
    android.content.Context c = RuntimeEnvironment.getApplication();
    Store.sourceFault(c, A, "reader stopped: connection reset");
    org.junit.Assert.assertFalse("off on the address that failed", Store.dataSourceOk(c, A));
    org.junit.Assert.assertTrue("another channel on the same host is untouched", Store.dataSourceOk(c, A2));
    org.junit.Assert.assertTrue("and another host too", Store.dataSourceOk(c, B));
    String why = Store.dataSourceWhy(c, A);
    System.out.println("BREAKER why=" + why);
    org.junit.Assert.assertTrue("the line names the address, the fault and the wait",
        why.contains("off for this address") && why.contains("reader stopped") && why.contains("back in"));
  }

  @Test public void theKeyCarriesNoAccountNameOrPassword() {
    String k = Store.addrKey("http://host-a.example:8080/live/myuser/mypass/1.ts");
    System.out.println("BREAKER key=" + k);
    org.junit.Assert.assertTrue("a key is made", k.length() > 0);
    org.junit.Assert.assertFalse("no account name, password or host in the key",
        k.contains("myuser") || k.contains("mypass") || k.contains("host-a"));
  }

  @Test public void itComesBackOnItsOwnAfterAMinuteOrTwo() {
    android.content.Context c = RuntimeEnvironment.getApplication();
    Store.sourceFault(c, A, "the server ended the stream");
    org.junit.Assert.assertFalse(Store.dataSourceOk(c, A));
    long past = System.currentTimeMillis() - Store.DATASOURCE_COOLDOWN_MS - 1000L;
    Store.sp(c).edit().putString("dsa_" + Store.addrKey(A), past + "|x|0").apply();
    org.junit.Assert.assertTrue("reversible, not for good", Store.dataSourceOk(c, A));
    org.junit.Assert.assertEquals("", Store.dataSourceWhy(c, A));
  }

  @Test public void theCooldownIsMinutesNotHalfAnHour() {
    System.out.println("BREAKER cooldown=" + Store.DATASOURCE_COOLDOWN_MS + " ms");
    org.junit.Assert.assertTrue("short enough that the next few zaps try it again", Store.DATASOURCE_COOLDOWN_MS <= 5L * 60L * 1000L);
  }

  @Test public void aNewVersionCodeForgetsEveryMark() {
    android.content.Context c = RuntimeEnvironment.getApplication();
    Store.sourceFault(c, A, "reader stopped");
    Store.rangeFailed(c, A, "error 1/-1");
    Store.sp(c).edit().putInt("ds_code", -12345).apply();
    Store.sweepSourceMarks(c);
    org.junit.Assert.assertTrue("the supply may be tried again", Store.dataSourceOk(c, A));
    org.junit.Assert.assertTrue("and so may the ranged request", Store.rangeAllowed(c, A));
  }
}
