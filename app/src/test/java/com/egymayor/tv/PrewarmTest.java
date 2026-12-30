package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The prewarm rule: it cannot start on a host that has not proved it carries two connections, never crosses hosts, and
// never starts while the channel in front of it is still filling.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class PrewarmTest {
  @Test public void aHostThatHasNotProvedItselfIsNeverPrewarmed() {
    System.out.println("PREWARM off=" + PlayerActivity.prewarmAllowed(false, "a.tv", "a.tv", false));
    org.junit.Assert.assertFalse("flag off means today's cold path, always",
        PlayerActivity.prewarmAllowed(false, "a.tv", "a.tv", false));
  }

  @Test public void aProvenHostOnTheSameHostIsPrewarmed() {
    org.junit.Assert.assertTrue(PlayerActivity.prewarmAllowed(true, "a.tv", "a.tv", false));
    org.junit.Assert.assertTrue("case does not matter", PlayerActivity.prewarmAllowed(true, "A.TV", "a.tv", false));
  }

  @Test public void itNeverCrossesHostsOrRunsWhileTheChannelIsFilling() {
    System.out.println("PREWARM cross=" + PlayerActivity.prewarmAllowed(true, "a.tv", "b.tv", false)
        + " buffering=" + PlayerActivity.prewarmAllowed(true, "a.tv", "a.tv", true));
    org.junit.Assert.assertFalse("another host is a second panel and a different rule", PlayerActivity.prewarmAllowed(true, "a.tv", "b.tv", false));
    org.junit.Assert.assertFalse("the playing channel comes first", PlayerActivity.prewarmAllowed(true, "a.tv", "a.tv", true));
    org.junit.Assert.assertFalse("no host, no prewarm", PlayerActivity.prewarmAllowed(true, "", "", false));
  }

  @Test public void aFailedPrewarmPinsTheHostToTheColdPathForGood() {
    android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
    Store.setWarmAllowed(c, "fail.tv", false);
    org.junit.Assert.assertFalse("a failed host is not retried", Store.warmAllowed(c, "fail.tv"));
    Store.setWarmAllowed(c, "ok.tv", true);
    org.junit.Assert.assertTrue("and a good one stays good", Store.warmAllowed(c, "ok.tv"));
    org.junit.Assert.assertFalse("the two are independent", Store.warmAllowed(c, "fail.tv"));
  }
}
