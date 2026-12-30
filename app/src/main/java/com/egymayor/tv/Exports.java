package com.egymayor.tv;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;

// One place that writes a text file the user asked for when the box has no document picker.
// The picker (ACTION_CREATE_DOCUMENT) needs no permission and is the path both exports use first. Many Android TV
// boxes ship without any DocumentsUI at all, so the intent has no handler and the export died there before it wrote
// anything. This app's own external folder needs no permission on any Android version, from 4.4 to 14, and is the
// fallback: the file is written there and the full path is shown so it can be found.
class Exports {
  static final int REQ_FOLDER = 41, REQ_PERM = 42;
  // Android 10 and below can still be given shared-storage write access, and on 10 the manifest flag makes it real.
  // On 11 and above the permission is auto-denied and useless, so it is never asked for there.
  static boolean needPermission(Context c) {
    if (android.os.Build.VERSION.SDK_INT > 29) return false;
    return c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED;
  }
  static boolean canBrowse(Context c) { return android.os.Build.VERSION.SDK_INT <= 29; }
  static android.content.Intent folder(Context c, int mode, String title, String ext, String name, String path) {
    android.content.Intent i = new android.content.Intent(c, FolderPickerActivity.class);
    i.putExtra(FolderPickerActivity.EXTRA_MODE, mode);
    i.putExtra(FolderPickerActivity.EXTRA_TITLE, title);
    i.putExtra(FolderPickerActivity.EXTRA_EXT, ext);
    i.putExtra(FolderPickerActivity.EXTRA_NAME, name);
    if (path != null) i.putExtra(FolderPickerActivity.EXTRA_PATH, path);
    return i;
  }
  // Write into the folder he picked in the app's own browser. This is the path that needs the permission on 10 and
  // below; if the write fails it throws and the caller falls back to the app folder rather than pretending.
  static byte[] readAll(java.io.File f) throws Exception {
    java.io.FileInputStream in = new java.io.FileInputStream(f);
    try {
      java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
      byte[] b = new byte[16384]; int n;
      while ((n = in.read(b)) > 0) { bos.write(b, 0, n); if (bos.size() > 8 * 1024 * 1024) throw new Exception("that file is larger than 8 MB"); }
      return bos.toByteArray();
    } finally { in.close(); }
  }
  static String writeInto(String dirPath, String name, String body) throws Exception {
    java.io.File dir = new java.io.File(dirPath);
    if (!dir.isDirectory()) throw new Exception("that folder is not there any more");
    java.io.File f = new java.io.File(dir, name);
    FileOutputStream fo = new FileOutputStream(f);
    try { fo.write(body.getBytes("UTF-8")); fo.flush(); } finally { fo.close(); }
    if (!f.exists() || f.length() == 0) throw new Exception("the file was not written");
    return f.getAbsolutePath();
  }
  static String writeHere(Context c, String name, String body) throws Exception {
    File dir = c.getExternalFilesDir(null);
    if (dir == null) dir = c.getFilesDir();
    if (dir == null) throw new Exception("no writable folder");
    if (!dir.exists() && !dir.mkdirs() && !dir.exists()) throw new Exception("the folder could not be created");
    File f = new File(dir, name);
    FileOutputStream fo = new FileOutputStream(f);
    try { fo.write(body.getBytes("UTF-8")); fo.flush(); } finally { fo.close(); }
    if (!f.exists() || f.length() == 0) throw new Exception("the file was not written");
    return f.getAbsolutePath();
  }
}
