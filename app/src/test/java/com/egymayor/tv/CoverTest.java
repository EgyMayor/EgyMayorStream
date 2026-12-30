package com.egymayor.tv;

import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * A channel that has not drawn a frame yet must not show the previous channel's picture: the surface keeps its last
 * frame, and that is what made a dead channel look alive in his photo. The cover is over the surface while a channel
 * opens and gone once that channel has drawn.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w640dp-h360dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CoverTest {
  PlayerActivity open() {
    Item it = new Item();
    it.id = "1"; it.name = "Test channel"; it.kind = "live"; it.acct = "";
    it.url = "http://example.invalid/live.ts"; it.cat = "Test";
    java.util.List<Item> one = new java.util.ArrayList<>(); one.add(it);
    PlayerActivity.items = one; PlayerActivity.start = 0;
    return Robolectric.buildActivity(PlayerActivity.class).setup().get();
  }

  @Test public void theSurfaceIsCoveredWhileAChannelOpensAndClearedWhenItDraws() {
    PlayerActivity a = open();
    assertTrue("there is a cover", a.cover != null);
    a.showCover();
    assertEquals("black over the surface while the channel opens", 1f, a.cover.getAlpha(), 0.001f);
    a.clearCover();
    assertEquals("gone once this channel has drawn a frame", 0f, a.cover.getAlpha(), 0.001f);
  }

}
