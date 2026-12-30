package com.egymayor.tv;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// Which stored value decides the engine, and in what order. Written to answer one report from the box: a series, a film
// and a Quran item all opened on the built-in player while the Player menu said Auto. Each case seeds exactly one of
// the stored keys and asks the two functions the player screen asks, in the order it asks them.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class EngineDecisionTest {
  static Context app() { Store.init(RuntimeEnvironment.getApplication()); return RuntimeEnvironment.getApplication(); }
  static void clear(Context c) { Store.sp(c).edit().clear().commit(); }
  static Item item(String kind, String id, String url) {
    Item it = new Item(); it.acct = "a1"; it.kind = kind; it.id = id; it.name = "Thing"; it.url = url; it.sid = "s1";
    return it;
  }
  // the two calls PlayerActivity makes: Store.engine at open, then engineForStream over it in Auto
  // the single decision the player screen makes when it opens a stream
  static int decide(Context c, Item it) {
    return PlayerActivity.engineAtOpen(c, it, new String[]{it.url}, "quranradio".equals(it.kind));
  }
  static void show(String what, String got) { System.out.println("DECIDE " + what + " -> " + got); }
  static void show(String what, int code) { show(what, "engine=" + code); }

  @Test public void freshInstallUsesTheTypeDefault() {
    Context c = app(); clear(c);
    Item mv = item("movie", "m1", "http://h.example/a.mp4");
    Item ep = item("ep", "e1", "http://h.example/b.mp4");
    show("fresh movie", decide(c, mv)); show("fresh ep", decide(c, ep));
    show("fresh quran radio", decide(c, item("quranradio", "q1", "http://h.example/q.mp3")));
    show("fresh live ts", decide(c, item("live", "l1", "http://h.example/c.ts")));
    show("fresh live m3u8", decide(c, item("live", "l2", "http://h.example/c.m3u8")));
    org.junit.Assert.assertEquals("fresh movie is Media3", 1, decide(c, mv));
    org.junit.Assert.assertEquals("fresh ep is Media3", 1, decide(c, ep));
    org.junit.Assert.assertEquals("fresh Quran is Media3", 1, decide(c, item("movie", "q2", "http://h.example/q2.mp4")));
    // His change of 29 Dec: Media3 is the default for every section, live included.
    org.junit.Assert.assertEquals("fresh live stays on the built-in player, as he wants it", 0, decide(c, item("live", "l1", "http://h.example/c.ts")));
    org.junit.Assert.assertEquals("fresh live HLS is Media3", 1, decide(c, item("live", "l2", "http://h.example/c.m3u8")));
    org.junit.Assert.assertEquals("Quran radio stays on the built-in player", 0, decide(c, item("quranradio", "q1", "http://h.example/q.mp3")));
    org.junit.Assert.assertEquals("nothing remembered for a fresh movie", -1, Store.playEngine(c, mv));
  }

  @Test public void aGlobalEngineOutranksEveryType() {
    Context c = app(); clear(c);
    Store.setEngine(c, 0);
    show("global built-in, movie", decide(c, item("movie", "m1", "http://h.example/a.mp4")));
    show("global built-in, ep", decide(c, item("ep", "e1", "http://h.example/b.mp4")));
    show("global built-in, live", decide(c, item("live", "l1", "http://h.example/c.ts")));
    org.junit.Assert.assertFalse("auto is off once he picked globally", Store.engineAuto(c));
    org.junit.Assert.assertEquals("his global pick is what runs", 0, decide(c, item("movie", "m1", "http://h.example/a.mp4")));
    org.junit.Assert.assertEquals("and on Quran radio too", 0, decide(c, item("quranradio", "q1", "http://h.example/q.mp3")));
  }

  @Test public void aStampedPerTypeChoiceOutranksTheDefaultAndStillShowsAuto() {
    Context c = app(); clear(c);
    Store.setEngineType(c, "movie", 0);
    Item mv = item("movie", "m1", "http://h.example/a.mp4");
    show("stamped movie=built-in", decide(c, mv));
    org.junit.Assert.assertTrue("Auto still reads as the setting", Store.engineAuto(c));
    org.junit.Assert.assertEquals("his per-type pick is what runs, not the default", 0, decide(c, mv));
    org.junit.Assert.assertEquals("an untouched kind keeps the default", 1, decide(c, item("ep", "e1", "http://h.example/b.mp4")));
  }

  @Test public void aValueFromAnOlderBuildIsIgnoredWithoutItsStamp() {
    Context c = app(); clear(c);
    Store.sp(c).edit().putInt("engtype_movie", 0).commit();   // old build, no engw_ stamp
    Item mv = item("movie", "m1", "http://h.example/a.mp4");
    show("old unstamped engtype_movie=0", decide(c, mv));
    org.junit.Assert.assertEquals("the type default still decides", 1, decide(c, mv));
  }

  @Test public void aPerItemEngineFromAnOlderBuildOverridesTheTypeDefaultInAuto() {
    Context c = app(); clear(c);
    Item mv = item("movie", "m1", "http://h.example/a.mp4");
    Store.sp(c).edit().putInt("eng_" + Store.key(mv), 0).commit();   // written by an older build when a stream played
    show("legacy eng_ movie=built-in", decide(c, mv));
    org.junit.Assert.assertEquals("the type default decides, whatever the old record says", 1, decide(c, mv));
  }

  @Test public void aPerItemEngineFromAnOlderBuildOverridesHisManualPickToo() {
    Context c = app(); clear(c);
    Item mv = item("movie", "m1", "http://h.example/a.mp4");
    Store.setEngineType(c, "movie", 1);                               // he picked Media3 by hand in the menu
    Store.sp(c).edit().putInt("eng_" + Store.key(mv), 0).commit();     // an older build had recorded built-in for it
    show("manual Media3 + legacy eng_=0", decide(c, mv));
    org.junit.Assert.assertEquals("his pick runs, the old record does not", 1, decide(c, mv));
  }

  @Test public void aPerServerValueNeverDecidesTheEngine() {
    Context c = app(); clear(c);
    Item mv = item("movie", "m1", "http://h.example/a.mp4");
    Store.rememberServerEng(c, mv, new String[]{mv.url}, 0);
    show("engsrv2 built-in, movie", decide(c, mv));
    org.junit.Assert.assertEquals("the server record is report-only", 1, decide(c, mv));
    org.junit.Assert.assertEquals(-1, Store.playEngine(c, mv));
  }
}
