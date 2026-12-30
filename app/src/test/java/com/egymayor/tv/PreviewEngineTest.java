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
 * The corner preview has to ask the same question the full screen asks, and open the address that engine can actually
 * play. It failed him once by doing neither: a playlist-only channel went to the built-in player, on the playlist
 * address, and said "Preview failed" for a channel that plays in full screen.
 *
 * These assert the pair the preview resolves - engine and address - not pixels, so they are cheap.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xhdpi")
public class PreviewEngineTest {
  private static Context app() { return RuntimeEnvironment.getApplication(); }

  private static Account account() {
    Account a = new Account();
    a.id = "acct"; a.name = "acct"; a.server = "http://h"; a.user = "u"; a.pass = "p";
    return a;
  }

  /** A live channel from an account: the app builds both addresses for it, .ts first. */
  private static Item live(String id) {
    Item it = new Item();
    it.id = id; it.name = "Channel " + id; it.cat = "c"; it.kind = "live"; it.acct = "acct"; it.url = ""; it.ext = "ts";
    return it;
  }

  /** A channel carrying its own address, which is how a playlist-only channel exists. */
  private static Item playlistOnly(String id) {
    Item it = live(id);
    it.url = "http://h/live/u/p/" + id + ".m3u8";
    return it;
  }

  @Test public void aPlaylistOnlyChannelGetsTheEnginesTheFullScreenGets() {
    Context c = app();
    Store.addAccount(c, account());
    Item it = playlistOnly("10");
    int[] pair = Preview.engineAndAddress(c, it);
    int fullScreen = PlayerActivity.engineAtOpen(c, it, Store.urls(c, it), false);
    assertEquals("the preview asks for the same engine as full screen", fullScreen, pair[0]);
    // With no history a playlist-only channel is ExoPlayer, and the address it opens is the playlist it has.
    assertEquals("playlist-only goes to ExoPlayer", 1, pair[0]);
    String[] urls = Store.urls(c, it);
    assertEquals("and opens the playlist address", urls[pair[1]], urls[0]);
    assertTrue("which is a playlist", urls[pair[1]].contains(".m3u8"));
  }

  @Test public void aChannelThatWorkedOnOneEngineUsesItAgainWhateverItsAddress() {
    Context c = app();
    Store.addAccount(c, account());
    Item it = playlistOnly("11");
    // It played on the built-in player last time: that outranks the address form.
    Store.setEngineWorked(c, it, 0);
    int[] pair = Preview.engineAndAddress(c, it);
    assertEquals("the engine that worked here wins", 0, pair[0]);
    // A channel that carries only a playlist has nothing else to open, so that is the address it gets; what changed is
    // the engine, which is the one that actually worked here.
    String[] urls = Store.urls(c, it);
    assertEquals("its only address", 0, pair[1]);
    assertEquals("which is the playlist it has", urls[0], urls[pair[1]]);
  }

  @Test public void aPlaylistFirstChannelOnTheBuiltInPlayerNeverPlaysItsPlaylist() {
    Context c = app();
    Store.addAccount(c, account());
    Item it = live("12");
    // His pick for live is the built-in player.
    Store.setEngineType(c, "live", 0);
    int[] pair = Preview.engineAndAddress(c, it);
    assertEquals("his stamp", 0, pair[0]);
    String[] urls = Store.urls(c, it);
    assertTrue("the preview opens the .ts address", urls[pair[1]].contains(".ts"));
    // And with the playlist first in the list - a channel that proved HLS first - the built-in player still opens the
    // .ts address, which is the rule that keeps the platform player off a playlist it has no control over.
    String[] playlistFirst = {"http://h/live/u/p/12.m3u8", "http://h/live/u/p/12.ts"};
    assertEquals("the .ts index, not the playlist", 1, PlayerActivity.addressFor(0, playlistFirst));
  }
}
