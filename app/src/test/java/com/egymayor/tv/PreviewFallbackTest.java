package com.egymayor.tv;

import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

/**
 * The corner preview picked the built-in player for a .ts channel and then gave up when it refused: his "Preview failed
 * on Built-in (basic)". Two rules: a .ts live channel opens on Media3 now that it is the default, and a preview that
 * fails on one engine tries the other before it says it failed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class PreviewFallbackTest {
  static Item live(String url) {
    Item it = new Item();
    it.id = "1"; it.name = "BEIN_SPORT_1_HD"; it.kind = "live"; it.acct = "";
    it.url = url; it.cat = "Live";
    return it;
  }

  @Test public void thePreviewFallsBackToTheOtherEngine() {
    assertEquals("built-in failed, so Media3", 1, Preview.otherEngine(0));
    assertEquals("Media3 failed, so built-in", 0, Preview.otherEngine(1));
  }
}
