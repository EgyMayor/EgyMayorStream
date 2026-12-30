package com.egymayor.tv;

import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

/**
 * A heavy channel that has already delivered nothing on Media3 does not go back to Media3 on the rate alone. The
 * evidence outranks the rule, and the answer is chosen before the start - never a switch while it plays.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class HeavyAfterFailureTest {
  private static Context app() { return RuntimeEnvironment.getApplication(); }

  private static Item channel() {
    Item it = new Item();
    it.id = "9"; it.name = "Heavy"; it.kind = "live"; it.acct = "";
    it.url = ""; it.ext = "ts"; it.cat = "Test";
    return it;
  }

  @Test public void aHeavyChannelThatFailedOnMedia3GoesToBuiltIn() {
    Context c = app();
    Store.init(c);
    Item it = channel();
    Store.setBitrate(c, it, 24_000_000);        // the rate that sends it to Media3
    Store.setEngineFailed(c, it, 1);            // and it delivered nothing there
    String[] urls = {"http://h/live/u/p/9.ts", "http://h/live/u/p/9.m3u8"};
    assertEquals("Built-in, from what the channel did", 0, PlayerActivity.engineAtOpen(c, it, urls, false));
  }

  @Test public void aHeavyChannelWithNoHistoryStillGoesToMedia3() {
    Context c = app();
    Store.init(c);
    Item it = channel();
    Store.setBitrate(c, it, 24_000_000);
    String[] urls = {"http://h/live/u/p/9.ts", "http://h/live/u/p/9.m3u8"};
    assertEquals("the rate still decides when nothing is known", 1, PlayerActivity.engineAtOpen(c, it, urls, false));
  }

  @Test public void aHeavyChannelThatWorkedOnMedia3StaysThere() {
    Context c = app();
    Store.init(c);
    Item it = channel();
    Store.setBitrate(c, it, 24_000_000);
    Store.setEngineWorked(c, it, 1);
    String[] urls = {"http://h/live/u/p/9.ts", "http://h/live/u/p/9.m3u8"};
    assertEquals("a success outranks everything", 1, PlayerActivity.engineAtOpen(c, it, urls, false));
  }
}
