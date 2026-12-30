package com.egymayor.tv;
import org.junit.Test;

// Two clocks on one line, named so they cannot be read as a contradiction: the picture is counted from his press and
// spans every attempt, the phases and the last start belong to the attempt that finally drew a frame.
public class ZapLabelTest {
  @Test public void thePictureNamesItsClockAndThePhasesNameTheirs() {
    Zap.tapNew();
    Zap.begin();
    Zap.mark(Zap.READ_A);
    Zap.mark(Zap.ENGINE);
    Zap.mark(Zap.FRAME);
    String line = Zap.line();
    System.out.println("ZAPLINE " + line);
    org.junit.Assert.assertTrue("the picture says it is from the press, all attempts", line.contains("from the tap (all attempts)"));
    org.junit.Assert.assertTrue("and the segment total says it is the last start", line.contains("last start"));
    org.junit.Assert.assertFalse("the bare word total is gone", line.contains("total "));
  }
}
