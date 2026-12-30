package com.egymayor.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

// A category's list must be selectable from the moment it opens. 1.1.198 put a first-row claim on the end of every list
// rebuild: it reset the selection and took the focus from a rebuild he did not cause, and he could not select a channel
// at all ("Recently watched not working", then "Can't select"). This holds the rule that came out of it: the press is
// the only place that puts the cursor on the first row, and a rebuild never touches the selection or the focus.
//
// The behavioural version of this test (press a category, press a direction, read the mark back) cannot be run here:
// the list on this screen reports no selected position and ignores direction keys under the harness, so it would assert
// nothing about a real box. This is the guard that can be run, and it fails on the exact shape that broke him.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class FirstRowTest {
  static String source() throws Exception {
    java.io.File f = new java.io.File(System.getProperty("user.dir"), "src/main/java/com/egymayor/tv/MainActivity.java");
    if (!f.exists()) f = new java.io.File("app/src/main/java/com/egymayor/tv/MainActivity.java");
    return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
  }

  static String method(String src, String signature) {
    int at = src.indexOf(signature);
    org.junit.Assert.assertTrue("the method is in the file: " + signature, at >= 0);
    int open = src.indexOf('{', at);
    int depth = 0;
    for (int i = open; i < src.length(); i++) {
      char c = src.charAt(i);
      if (c == '{') depth++;
      else if (c == '}') { depth--; if (depth == 0) return src.substring(at, i + 1); }
    }
    return src.substring(at);
  }

  // The fault, in one line: the rebuild path set the selection.
  @Test public void aRebuildNeverSetsTheSelection() throws Exception {
    String src = source();
    for (String sig : new String[]{"void notifyItemsChanged()", "void notifyItemsChangedBody()", "void applyFilter()", "void applyFilterBody()", "void applyView()"}) {
      String body = method(src, sig);
      System.out.println("FIRSTROW " + sig + " setSelection=" + body.contains("setSelection") + " requestFocus=" + body.contains("requestFocus"));
      org.junit.Assert.assertFalse("a rebuild must not set the selection: " + sig, body.contains("setSelection"));
      // applyView is allowed to carry the focus across a view change (it did that before 1.1.198); nothing else may.
      if (!sig.equals("void applyView()")) org.junit.Assert.assertFalse("a rebuild must not take the focus: " + sig, body.contains("requestFocus"));
    }
  }

  // And the press still lands on the first row, which is the behaviour 1.1.197 had and this build keeps.
  @Test public void thePressStillLandsOnTheFirstRow() throws Exception {
    String body = method(source(), "void openCategory(int pos)");
    System.out.println("FIRSTROW openCategory: " + body.replace('\n', ' '));
    org.junit.Assert.assertTrue("the press selects the first row", body.contains("setSelection(0)"));
    org.junit.Assert.assertTrue("and puts the cursor in the list", body.contains("requestFocus()"));
    org.junit.Assert.assertTrue("after the filter has filled the rows", body.indexOf("applyFilter()") < body.indexOf("setSelection(0)"));
  }
}
