package com.egymayor.tv;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// The ranged request is an experiment with a memory: an ADDRESS that failed while a range was sent gets the plain GET
// for a while, and then the range is tried once more. Never for good, and never on another address.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class RangeTrialTest {
  static final String ADDR = "http://bad.tv:8080/live/u/p/1.ts";
  static final String OTHER = "http://bad.tv:8080/live/u/p/2.ts";

  @Test public void aFreshAddressGetsTheRangeFirst() {
    Context c = RuntimeEnvironment.getApplication();
    org.junit.Assert.assertTrue("nothing learned yet, so the trial runs", Store.rangeAllowed(c, ADDR));
  }

  @Test public void anAddressThatFailedWithARangeGetsThePlainGetForAWhile() {
    Context c = RuntimeEnvironment.getApplication();
    Store.rangeFailed(c, ADDR, "error 1/-2147483648");
    System.out.println("RANGE allowed=" + Store.rangeAllowed(c, ADDR) + " other=" + Store.rangeAllowed(c, OTHER));
    org.junit.Assert.assertFalse("remembered against that address", Store.rangeAllowed(c, ADDR));
    org.junit.Assert.assertTrue("and only that address", Store.rangeAllowed(c, OTHER));
    String why = Store.rangeWhy(c, ADDR);
    System.out.println("RANGE why=" + why);
    org.junit.Assert.assertTrue("the panel says why the plain GET is sent", why.contains("plain GET"));
  }

  @Test public void itIsNeverForGood() {
    Context c = RuntimeEnvironment.getApplication();
    Store.rangeFailed(c, ADDR, "error 1/-2147483648");
    long past = System.currentTimeMillis() - Store.RANGE_COOLDOWN_MS - 1000L;
    Store.sp(c).edit().putString("rng_" + Store.addrKey(ADDR), past + "|x|0").apply();
    org.junit.Assert.assertTrue("the range comes back on its own", Store.rangeAllowed(c, ADDR));
  }

  @Test public void anEmptyAddressNeverBlocks() {
    org.junit.Assert.assertTrue(Store.rangeAllowed(RuntimeEnvironment.getApplication(), ""));
  }
}
