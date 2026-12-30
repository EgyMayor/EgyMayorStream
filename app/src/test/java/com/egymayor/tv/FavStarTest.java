package com.egymayor.tv;

import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// The player's star: what it acts on, and that what it writes is what the Favourites category reads.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class FavStarTest {
  static Item live(String id, String name) {
    Item it = new Item(); it.acct = "a1"; it.kind = "live"; it.id = id; it.name = name; it.url = "http://h/" + id; return it;
  }
  static Item film(String id, String name) {
    Item it = new Item(); it.acct = "a1"; it.kind = "movie"; it.id = id; it.name = name; it.url = "http://h/" + id; return it;
  }
  static Item episode(String seriesId, String seriesName, int n) {
    Item it = new Item(); it.acct = "a1"; it.kind = "ep"; it.id = "e" + n; it.name = "S1 E" + n + "  Title " + n;
    it.sid = seriesId; it.sname = seriesName; it.sn = 1; it.en = n; it.url = "http://h/e" + n; return it;
  }
  // How MainActivity builds the series item (its seriesOf) - the star must land on the same key, or Favourites would
  // hold a series the list cannot match.
  static Item seriesTheWayMainBuildsIt(Item ep) {
    Item s = new Item(); s.acct = ep.acct; s.kind = "series"; s.id = ep.sid; s.name = ep.sname; s.img = ep.img; return s;
  }

  @Test public void aChannelAndAFilmStarThemselves() {
    Item c = live("c1", "Channel One"), f = film("m1", "A Film");
    org.junit.Assert.assertSame("a channel is its own favourite", c, PlayerActivity.favTarget(c));
    org.junit.Assert.assertSame("and so is a film", f, PlayerActivity.favTarget(f));
    System.out.println("FAVSTAR live -> " + PlayerActivity.favTarget(c).kind + " movie -> " + PlayerActivity.favTarget(f).kind);
  }

  @Test public void anEpisodeStarsItsSeries() {
    Item ep = episode("s9", "The Series", 3);
    Item t = PlayerActivity.favTarget(ep);
    System.out.println("FAVSTAR ep -> kind=" + t.kind + " id=" + t.id + " name=" + t.name);
    org.junit.Assert.assertEquals("the series, not the episode", "series", t.kind);
    org.junit.Assert.assertEquals("s9", t.id);
    org.junit.Assert.assertEquals("The Series", t.name);
    org.junit.Assert.assertEquals("and on the same key the series screen would store",
        Store.key(seriesTheWayMainBuildsIt(ep)), Store.key(t));
  }

  @Test public void anEpisodeWithNoSeriesStandsForItself() {
    Item ep = episode("", "", 1);
    org.junit.Assert.assertSame(ep, PlayerActivity.favTarget(ep));
  }

  @Test public void theStarWritesWhatTheFavouritesCategoryReads() {
    Context c = RuntimeEnvironment.getApplication();
    Store.init(c);
    Store.sp(c).edit().clear().commit();
    Item ep = episode("s9", "The Series", 3);
    Item target = PlayerActivity.favTarget(ep);
    org.junit.Assert.assertFalse("not a favourite yet", Store.isFav(c, target));
    org.junit.Assert.assertTrue("the press adds it", Store.toggleFav(c, target));
    org.junit.Assert.assertTrue("and it reads back as one", Store.isFav(c, target));
    org.junit.Assert.assertTrue("the series row the list builds matches it", Store.isFav(c, seriesTheWayMainBuildsIt(ep)));
    org.junit.Assert.assertFalse("the episode itself is not a favourite", Store.isFav(c, ep));
    org.junit.Assert.assertFalse("the second press removes it", Store.toggleFav(c, target));
    org.junit.Assert.assertFalse(Store.isFav(c, target));
    System.out.println("FAVSTAR store round trip ok");
  }
}
