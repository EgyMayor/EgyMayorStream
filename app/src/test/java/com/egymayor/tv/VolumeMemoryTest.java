package com.egymayor.tv;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// The held volume release, held to its two promises: restoring a stored boost changes nothing about which engine, which
// decoder or which buffer a channel opens with, and a channel with no stored boost behaves exactly as it does today.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class VolumeMemoryTest {
  static Context app() { Store.init(RuntimeEnvironment.getApplication()); return RuntimeEnvironment.getApplication(); }
  static void clear(Context c) { Store.sp(c).edit().clear().commit(); }
  static Item item(String acct, String kind, String id, String url) {
    Item it = new Item(); it.acct = acct; it.kind = kind; it.id = id; it.name = "Thing " + id; it.url = url; it.sid = "s1";
    return it;
  }

  @Test public void aBoostIsRememberedForOneChannelOnly() {
    Context c = app(); clear(c);
    Item quiet = item("a1", "movie", "m1", "http://h.example/a.mp4");
    Item other = item("a1", "movie", "m2", "http://h.example/b.mp4");
    Item otherAcct = item("a2", "movie", "m1", "http://h.example/a.mp4");
    Item live = item("a1", "live", "l1", "http://h.example/c.ts");
    Store.setBoostDb(c, quiet, 4);
    System.out.println("VOLUME stored 4dB on m1 -> m1=" + Store.boostDb(c, quiet) + " m2=" + Store.boostDb(c, other)
        + " otherAcct=" + Store.boostDb(c, otherAcct) + " live=" + Store.boostDb(c, live));
    org.junit.Assert.assertEquals("the channel he raised comes back at his level", 4, Store.boostDb(c, quiet));
    org.junit.Assert.assertEquals("another film is untouched", 0, Store.boostDb(c, other));
    org.junit.Assert.assertEquals("the same id on another account is another channel", 0, Store.boostDb(c, otherAcct));
    org.junit.Assert.assertEquals("a live channel with the same account is another channel", 0, Store.boostDb(c, live));
  }

  @Test public void storingABoostChangesNothingTheEngineReads() {
    Context c = app(); clear(c);
    Item mv = item("a1", "movie", "m1", "http://h.example/a.mp4");
    Item live = item("a1", "live", "l1", "http://h.example/c.ts");
    Store.setEngineType(c, "movie", 1);
    int engBefore = PlayerActivity.engineAtOpen(c, mv, new String[]{mv.url}, false);
    int liveBefore = PlayerActivity.engineAtOpen(c, live, new String[]{live.url}, false);
    int playBefore = Store.playEngine(c, mv);
    int vdecBefore = Store.vdecFor(c, mv);
    int bufBefore = Store.bufSec(c);
    int typeBefore = Store.engineType(c, mv);
    Store.setBoostDb(c, mv, 7);
    int engAfter = PlayerActivity.engineAtOpen(c, mv, new String[]{mv.url}, false);
    System.out.println("VOLUME engine " + engBefore + "->" + engAfter + " live " + liveBefore + "->"
        + PlayerActivity.engineAtOpen(c, live, new String[]{live.url}, false)
        + " playEngine " + playBefore + "->" + Store.playEngine(c, mv)
        + " vdec " + vdecBefore + "->" + Store.vdecFor(c, mv) + " buf " + bufBefore + "->" + Store.bufSec(c));
    org.junit.Assert.assertEquals("the engine is unchanged", engBefore, engAfter);
    org.junit.Assert.assertEquals("live is unchanged", liveBefore, PlayerActivity.engineAtOpen(c, live, new String[]{live.url}, false));
    org.junit.Assert.assertEquals("the remembered player is unchanged", playBefore, Store.playEngine(c, mv));
    org.junit.Assert.assertEquals("the decoder is unchanged", vdecBefore, Store.vdecFor(c, mv));
    org.junit.Assert.assertEquals("the buffer is unchanged", bufBefore, Store.bufSec(c));
    org.junit.Assert.assertEquals("the per-type choice is unchanged", typeBefore, Store.engineType(c, mv));
  }

  @Test public void aChannelWithNoStoredBoostIsExactlyAsBefore() {
    Context c = app(); clear(c);
    Item mv = item("a1", "movie", "m1", "http://h.example/a.mp4");
    System.out.println("VOLUME fresh channel boost=" + Store.boostDb(c, mv)
        + " stored keys=" + Store.sp(c).getAll().keySet());
    org.junit.Assert.assertEquals("nothing is stored for a channel he never raised", 0, Store.boostDb(c, mv));
    org.junit.Assert.assertTrue("and no entry is written for it", Store.sp(c).getAll().isEmpty());
  }

  @Test public void turningTheBoostOffLeavesNoEntryBehind() {
    Context c = app(); clear(c);
    Item mv = item("a1", "movie", "m1", "http://h.example/a.mp4");
    Store.setBoostDb(c, mv, 5);
    Store.setBoostDb(c, mv, 0);
    System.out.println("VOLUME after turning it off boost=" + Store.boostDb(c, mv)
        + " stored keys=" + Store.sp(c).getAll().keySet());
    org.junit.Assert.assertEquals(0, Store.boostDb(c, mv));
    org.junit.Assert.assertTrue("the entry is gone, not a stored zero", Store.sp(c).getAll().isEmpty());
  }

  @Test public void theBoostStaysInsideTheRangeTheVolumeBarOffers() {
    Context c = app(); clear(c);
    Item mv = item("a1", "movie", "m1", "http://h.example/a.mp4");
    Store.setBoostDb(c, mv, 99);
    org.junit.Assert.assertEquals("ten steps past 100 is the most the bar offers", 10, Store.boostDb(c, mv));
    Store.setBoostDb(c, mv, -5);
    org.junit.Assert.assertEquals("and nothing below zero", 0, Store.boostDb(c, mv));
    Store.sp(c).edit().putInt("boost_" + Store.playKey(c, mv), 42).commit();   // a value from a broken write
    org.junit.Assert.assertEquals("an out-of-range stored value reads as no boost", 0, Store.boostDb(c, mv));
  }
}
