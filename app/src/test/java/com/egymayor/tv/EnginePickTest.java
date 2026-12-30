package com.egymayor.tv;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The engine order, pinned: a player he chose for everything, then one he chose for this kind of content, then the
 *  content-type default (films and series Media3, live built-in), then what last worked here. An automatic write from
 *  an old build must never outrank the default, which is what the one-time migration is for. */
@RunWith(RobolectricTestRunner.class)
public class EnginePickTest {
  private Context c;

  @Before public void setUp() {
    c = ApplicationProvider.getApplicationContext();
    Store.sp(c).edit().clear().commit();
  }

  private static Item film() { Item i = new Item(); i.kind = "movie"; i.ext = "mkv"; return i; }
  private static Item live() { Item i = new Item(); i.kind = "live"; return i; }
  private static Item episode() { Item i = new Item(); i.kind = "ep"; i.ext = "mp4"; return i; }
  private static Item quran() { Item i = new Item(); i.kind = "quran"; return i; }
  private static Item quranRadio() { Item i = new Item(); i.kind = "quranradio"; return i; }

  @Test public void contentTypeDecidesWhenHeHasNotChosen() {
    assertEquals(1, Store.engine(c, film()));       // films: Media3
    assertEquals(1, Store.engine(c, episode()));    // series episodes are mp4 and still Media3
    assertEquals(1, Store.engine(c, quran()));      // Quran: Media3
    assertEquals(1, Store.engine(c, live()));       // live: Media3 now, his change of 29 Dec
    assertEquals(0, Store.engine(c, quranRadio())); // Quran radio is live, so the built-in player
  }

  @Test public void whatLastWorkedNeverOverrulesTheDefault() {
    // A server that once played on the built-in player must not pin every film and series to it.
    Store.rememberServerEng(c, film(), new String[]{"http://example.test/movie/x.mkv"}, 0);
    assertEquals(1, Store.engine(c, film()));
    Store.rememberServerEng(c, live(), new String[]{"http://example.test/live/1.ts"}, 0);
    assertEquals(1, Store.engine(c, live()));
  }

  @Test public void hisGlobalChoiceWins() {
    Store.setEngine(c, 0);
    assertEquals(0, Store.engine(c, film()));
  }

  @Test public void hisPerTypeChoiceWinsOverTheDefault() {
    Store.setEngineType(c, "movie", 0);
    assertEquals(0, Store.engine(c, film()));
    assertEquals(1, Store.engine(c, live()));   // and only for that kind: live keeps its own default, which is Media3
  }

  @Test public void anOldUnstampedValueIsIgnoredButNeverDeleted() {
    Store.setEngine(c, 1);
    // an old build's automatic write: a value with no stamp
    Store.sp(c).edit().putInt("engtype_" + "movie", 0).commit();
    Store.migrateEngineChoices(c);
    assertEquals(1, Store.engine(c, film()));   // the global choice decides
    Store.setEngine(c, -1);
    assertEquals(1, Store.engine(c, film()));   // and with no global choice the content-type default does, not the old value
    assertEquals(0, Store.sp(c).getInt("engtype_" + "movie", -1));   // his stored value is still there, untouched
    Store.setEngineType(c, "movie", 0);         // a choice made on this build is stamped and counts
    assertEquals(0, Store.engine(c, film()));
  }
}
