package com.egymayor.tv;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// His report: he picks Media3 for movies again and again and it comes back as Built-in. The cause is an old global value
// outranking the per-type pick, so the pick was written and never read. These tests hold the pick to sticking.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class EngineSticksTest {
  static Context app() { Store.init(RuntimeEnvironment.getApplication()); return RuntimeEnvironment.getApplication(); }
  static void clear(Context c) { Store.sp(c).edit().clear().commit(); }
  static Item item(String kind, String id, String url) {
    Item it = new Item(); it.acct = "a1"; it.kind = kind; it.id = id; it.name = "Thing"; it.url = url; it.sid = "s1"; it.ext = "mp4";
    return it;
  }
  static int decide(Context c, Item it) { return PlayerActivity.engineAtOpen(c, it, new String[]{it.url}, "quranradio".equals(it.kind)); }

  @Test public void aPickForMoviesSticksEvenWithAnOldGlobalValue() {
    Context c = app(); clear(c);
    Store.setEngine(c, 0);                          // an old "built-in for everything", set once and forgotten
    Store.setEngineType(c, "movie", 1);             // his pick: Media3 for movies
    int got = decide(c, item("movie", "m1", "http://h.example/a.mp4"));
    System.out.println("STICKS movie with global=built-in and his pick=Media3 -> " + got);
    org.junit.Assert.assertEquals("his pick is what runs", 1, got);
  }

  @Test public void aPickForSeriesAndQuranSticksToo() {
    Context c = app(); clear(c);
    Store.setEngine(c, 0);
    Store.setEngineType(c, "ep", 1);
    Store.setEngineType(c, "series", 1);
    Store.setEngineType(c, "movie", 1);      // a Quran item is a film kind in this app, so this is his pick for it
    int ep = decide(c, item("ep", "e1", "http://h.example/b.mp4"));
    int se = decide(c, item("series", "s1", "http://h.example/c.mp4"));
    int quran = decide(c, item("movie", "q1", "http://h.example/q.mp4"));
    System.out.println("STICKS ep=" + ep + " series=" + se + " quran(movie kind)=" + quran);
    org.junit.Assert.assertEquals("an episode runs Media3", 1, ep);
    org.junit.Assert.assertEquals("a series runs Media3", 1, se);
    org.junit.Assert.assertEquals("and so does a Quran item, which is a film kind and follows the movie pick", 1, quran);
  }

  @Test public void withNoPickOfHisTheDefaultsStillHold() {
    Context c = app(); clear(c);
    System.out.println("STICKS no pick: movie=" + decide(c, item("movie", "m1", "http://h.example/a.mp4"))
        + " live=" + decide(c, item("live", "l1", "http://h.example/c.ts"))
        + " quranradio=" + decide(c, item("quranradio", "q1", "http://h.example/q.mp3")));
    org.junit.Assert.assertEquals("movies default to Media3", 1, decide(c, item("movie", "m1", "http://h.example/a.mp4")));
    org.junit.Assert.assertEquals("live defaults to the built-in player", 0, decide(c, item("live", "l1", "http://h.example/c.ts")));
    org.junit.Assert.assertEquals("Quran radio stays on the built-in player", 0, decide(c, item("quranradio", "q1", "http://h.example/q.mp3")));
  }

  @Test public void aGlobalPickStillAppliesWhereHeMadeNoPerTypePick() {
    Context c = app(); clear(c);
    Store.setEngine(c, 1);                          // "Media3 for everything"
    System.out.println("STICKS global Media3, live -> " + decide(c, item("live", "l1", "http://h.example/c.ts")));
    org.junit.Assert.assertEquals("his global pick still runs where he made no other", 1, decide(c, item("live", "l1", "http://h.example/c.ts")));
  }
}
