package com.egymayor.tv;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

// The List control: Auto at the top, then every container we can name, and the pick survives a restart. Old values keep
// their meaning (0 was TS, 1 was M3U), so an install that had one set does not change under him.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class ListControlTest {
  @Test public void autoIsFirstAndEveryContainerFollows() {
    Context c = RuntimeEnvironment.getApplication();
    System.out.println("LISTCONTROL rows=" + (Store.FORMS.length + 1) + " forms=" + java.util.Arrays.deepToString(Store.FORMS));
    org.junit.Assert.assertTrue("more than the two old rows", Store.FORMS.length >= 8);
    org.junit.Assert.assertEquals("TS stays 0 so an old pick means what it meant", "TS", Store.FORMS[0][0]);
    org.junit.Assert.assertEquals("M3U8 stays 1 for the same reason", "M3U8", Store.FORMS[1][0]);
    Store.setListForm(c, -1);
    org.junit.Assert.assertEquals("Auto", U.formCur(c));
  }

  @Test public void everyPickIsKeptAndNamed() {
    Context c = RuntimeEnvironment.getApplication();
    for (int i = 0; i < Store.FORMS.length; i++) {
      Store.setListForm(c, i);
      org.junit.Assert.assertEquals(Store.FORMS[i][0], U.formCur(c));
      org.junit.Assert.assertEquals("stored as itself", i, Store.listForm(c));
    }
    Store.setListForm(c, -1);
    org.junit.Assert.assertEquals(-1, Store.listForm(c));
  }

  @Test public void aValueFromAnotherVersionCannotPointAtNothing() {
    Context c = RuntimeEnvironment.getApplication();
    Store.sp(c).edit().putInt("listform", 99).apply();
    System.out.println("LISTCONTROL 99 -> " + Store.listForm(c) + " (" + U.formCur(c) + ")");
    org.junit.Assert.assertEquals("an out of range value reads as Auto, never as a crash", -1, Store.listForm(c));
  }
}
