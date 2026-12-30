package com.egymayor.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * His decision of 19 Dec, pinned: a live channel that carries a .ts address opens on the built-in player (code 0) and
 * on that address; only a channel with no .ts address at all goes to ExoPlayer (code 1). This is the rule that was
 * broken by reading "any address is a playlist", which is true of every account channel because Store.urls builds both
 * forms for each one.
 */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w640dp-h360dp-xhdpi")
public class PlaylistRuleTest {
  private static Item live() {
    Item it = new Item();
    it.id = "1"; it.name = "Channel"; it.cat = "c"; it.kind = "live"; it.acct = "acct"; it.url = ""; it.ext = "ts";
    return it;
  }

  private static int engine(String... urls) {
    Context c = RuntimeEnvironment.getApplication();
    return PlayerActivity.engineAtOpen(c, live(), urls, false);
  }

  @Test public void aChannelWithATsAddressUsesTheDefaultEngine() {
    // Live is back on the built-in player, which is his long-standing wish: a channel with a .ts address opens there,
    // and what matters here is that the address order changes nothing about the choice.
    assertEquals("ts then playlist", 0, engine("http://h/live/u/p/1.ts", "http://h/live/u/p/1.m3u8"));
    assertEquals("playlist then ts", 0, engine("http://h/live/u/p/1.m3u8", "http://h/live/u/p/1.ts"));
    assertEquals("ts alone", 0, engine("http://h/live/u/p/1.ts"));
  }

  @Test public void onlyAPlaylistOnlyChannelGoesToExoPlayer() {
    assertEquals("playlist alone", 1, engine("http://h/live/u/p/1.m3u8"));
    assertEquals("two playlists", 1, engine("http://h/live/u/p/1.m3u8", "http://h/live/u/p/1/index.m3u8"));
  }

  @Test public void aHeavyChannelGoesToExoPlayerWhenHeHasNoStamp() {
    Context c = RuntimeEnvironment.getApplication();
    Account a = new Account();
    a.id = "acct"; a.name = "acct"; a.server = "http://h"; a.user = "u"; a.pass = "p";
    Store.addAccount(c, a);
    Item it = live();
    String[] urls = {"http://h/live/u/p/1.ts", "http://h/live/u/p/1.m3u8"};
    // Never measured: the default for live, which is the built-in player.
    assertEquals("no evidence yet", 0, PlayerActivity.engineAtOpen(c, it, urls, false));
    // Measured at 24 Mbit/s: ExoPlayer, chosen before the stream starts.
    Store.setBitrate(c, it, 24_000_000L);
    assertEquals("24 Mbit/s goes to ExoPlayer", 1, PlayerActivity.engineAtOpen(c, it, urls, false));
    // Measured at 4 Mbit/s: the default, the built-in player, since the rate rule only lifts a heavy channel.
    Store.setBitrate(c, it, 4_000_000L);
    assertEquals("4 Mbit/s stays on the default, Built-in", 0, PlayerActivity.engineAtOpen(c, it, urls, false));
    // And his stamp outranks the rate.
    Store.setBitrate(c, it, 24_000_000L);
    Store.setEngineType(c, "live", 0);
    assertEquals("his pick for live wins", 0, PlayerActivity.engineAtOpen(c, it, urls, false));
  }

  @Test public void anAccountChannelCarriesBothFormsSoItIsNeverPlaylistOnly() {
    Context c = RuntimeEnvironment.getApplication();
    Account a = new Account();
    a.id = "acct"; a.name = "acct"; a.server = "http://h"; a.user = "u"; a.pass = "p";
    Store.addAccount(c, a);
    Item it = live();
    String[] built = Store.urls(c, it);
    int ts = 0, playlist = 0;
    for (String u : built) {
      if (u.contains(".ts")) ts++;
      else if (u.contains(".m3u8")) playlist++;
    }
    // This is the count behind the rule: every account channel is built with both forms, so none of them is
    // playlist-only and none of them can be taken to ExoPlayer by the playlist rule.
    assertEquals("addresses built", 2, built.length);
    assertEquals("a .ts address", 1, ts);
    assertEquals("a playlist address", 1, playlist);
    assertEquals("and the engine is the default one, Built-in", 0, PlayerActivity.engineAtOpen(c, it, built, false));
  }
}
