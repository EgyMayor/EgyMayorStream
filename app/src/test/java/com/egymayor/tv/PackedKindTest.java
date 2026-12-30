package com.egymayor.tv;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

/**
 * The row carries its own kind. A catalogue has one kind for the whole file, and a list built with the wrong one used
 * to turn every live channel in it into a film - the player then gave a channel the film profile, the film cushion and
 * the built-in player, and it sat at "Still loading" with no error. The row now says what it is.
 */
public class PackedKindTest {
  private static Item row(String id, String kind) {
    Item it = new Item();
    it.id = id; it.name = "name " + id; it.cat = "cat"; it.kind = kind; it.acct = "acct";
    it.url = "http://host/live/u/p/" + id + ".ts"; it.ext = "ts";
    return it;
  }

  @Test public void aLiveRowInAMovieCatalogueStaysLive() {
    PackedCatalogue p = new PackedCatalogue("acct", "movie");
    p.add(row("1", "live"));
    p.seal();
    assertEquals("live", p.get(0).kind);
  }

  @Test public void aMovieRowInALiveCatalogueStaysAMovie() {
    PackedCatalogue p = new PackedCatalogue("acct", "live");
    p.add(row("2", "movie"));
    p.seal();
    assertEquals("movie", p.get(0).kind);
  }

  @Test public void everyRowKeepsItsOwnKindInOrder() {
    PackedCatalogue p = new PackedCatalogue("acct", "live");
    p.add(row("1", "live"));
    p.add(row("2", "movie"));
    p.add(row("3", "ep"));
    p.seal();
    assertEquals("live", p.get(0).kind);
    assertEquals("movie", p.get(1).kind);
    assertEquals("ep", p.get(2).kind);
    // and the row's own fields still read back as they were written
    assertEquals("2", p.get(1).id);
    assertEquals("http://host/live/u/p/2.ts", p.get(1).url);
  }
}
