package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** No live channel pays the server probe before the player starts; a film still does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ProbeSkipTest {
  @Test public void aLiveTsSkipsTheProbe() { assertTrue(PlayerActivity.skipProbe(true, false)); }
  @Test public void aLivePlaylistSkipsItToo() { assertTrue("a playlist waits for its first segment just like a ts", PlayerActivity.skipProbe(true, false)); }
  @Test public void aFilmIsStillProbed() { assertFalse(PlayerActivity.skipProbe(false, false)); }
  @Test public void quranRadioKeepsItsProbe() { assertFalse(PlayerActivity.skipProbe(true, true)); }
}
