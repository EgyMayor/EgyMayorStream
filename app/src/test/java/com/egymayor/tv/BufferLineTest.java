package com.egymayor.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// The buffer line keeps three numbers apart, and says which limit is binding rather than leaving him to compare lines.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class BufferLineTest {
  @Test public void aLearnedTargetAboveTheCeilingSaysTheCeilingBoundIt() {
    String s = ExoEng.bufferBound(45000, 24000, 8000, 32);
    System.out.println("BUFLINE learned=45000 eff=24000 held=8000 -> " + s);
    org.junit.Assert.assertTrue("names the memory budget", s.contains("32 MB"));
    org.junit.Assert.assertTrue("says capped", s.contains("capped"));
  }

  @Test public void aFullBufferSaysTheCushionIsTheLimit() {
    String s = ExoEng.bufferBound(24000, 24000, 24000, 32);
    System.out.println("BUFLINE learned=24000 eff=24000 held=24000 -> " + s);
    org.junit.Assert.assertTrue(s.contains("cushion"));
  }

  @Test public void aBufferStillFillingSaysSoInsteadOfClaimingAFailure() {
    String s = ExoEng.bufferBound(24000, 24000, 3000, 32);
    System.out.println("BUFLINE learned=24000 eff=24000 held=3000 -> " + s);
    org.junit.Assert.assertTrue(s.contains("filling"));
  }
}
