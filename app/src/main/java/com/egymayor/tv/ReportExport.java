package com.egymayor.tv;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public final class ReportExport extends ContentProvider {
  static final int SAVE_REPORT = 815;
  static final String PATH = "/" + ReportLog.NAME;
  static File file(Context c) { return new File(c.getCacheDir(), ReportLog.NAME); }
  static Uri uri(Context c) { return Uri.parse("content://" + c.getPackageName() + ".report" + PATH); }
  @Override public boolean onCreate() { return true; }
  private boolean allowed(Uri u) { return u != null && PATH.equals(u.getPath()); }
  @Override public String getType(Uri u) { return allowed(u) ? "text/plain" : null; }
  @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
    if (!allowed(u) || !"r".equals(mode)) throw new FileNotFoundException();
    return ParcelFileDescriptor.open(file(getContext()), ParcelFileDescriptor.MODE_READ_ONLY);
  }
  @Override public Cursor query(Uri u, String[] projection, String s, String[] args, String order) {
    if (!allowed(u)) return null;
    String[] names = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
    MatrixCursor c = new MatrixCursor(names, 1); Object[] row = new Object[names.length];
    for (int i = 0; i < names.length; i++) {
      if (OpenableColumns.DISPLAY_NAME.equals(names[i])) row[i] = ReportLog.NAME;
      else if (OpenableColumns.SIZE.equals(names[i])) row[i] = file(getContext()).length();
    }
    c.addRow(row); return c;
  }
  @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
  @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
  @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }

  static void offer(Activity a) {
    ReportLog.screen("Settings");
    new Thread(() -> {
      try {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); ReportLog.snapshot(out);
        byte[] raw = out.toByteArray();
        String display = summary(new String(raw, "UTF-8"), BuildConfig.VERSION_NAME);
        a.runOnUiThread(() -> { if (!a.isFinishing() && !a.isDestroyed()) show(a, display); });
      } catch (Exception e) { a.runOnUiThread(() -> U.toast(a, "Could not read the local report")); }
    }, "report-preview").start();
  }
  static String summary(String raw, String version) {
    String[] lines = raw.split("\n");
    StringBuilder headline = new StringBuilder("No hang or crash recorded.");
    List<String> net = new ArrayList<>(); String mem = "No memory warning recorded.";
    String lastAction = "",lastRejected="",budget="";
    java.util.LinkedHashMap<String,String> timings=new java.util.LinkedHashMap<>();
    int radioResolved=0, serversDropped=0;
    for (int i = 0; i < lines.length; i++) {
      String line = lines[i];
      if(line.startsWith("Snapshot budget "))budget=line.substring(16);
      int tn=line.indexOf(" catalogue_timing tab=");
      if(tn>=0){String[] values=line.substring(tn+22).split(" ");if(values.length==4)timings.put(values[0],values[0]+": first "+timeLabel(values[1])+", full "+timeLabel(values[2])+", requests "+values[3].replace("requests=",""));}
      if(line.contains(" quran_radio_resolved "))radioResolved++;
      if(line.contains(" servers_dropped "))serversDropped++;
      int dropped=line.indexOf(" work_dropped ");if(dropped>=0)lastRejected=line.substring(dropped+1);
      if (line.contains(" item kind=")) lastAction = line.substring(Math.min(25, line.length()));
      if (line.contains(" MAIN_STALL ") || line.contains(" UNCAUGHT ")) {
        headline = new StringBuilder(line.replace(" MAIN_STALL", "  Hang").replace(" UNCAUGHT", "  Crash"));
        if (!lastAction.isEmpty()) headline.append("\nBefore it: ").append(lastAction);
        int frames = 0;
        for (int j = i + 1; j < lines.length && !lines[j].matches("^\\d{4}-.*") && frames < 9; j++) {
          if (!lines[j].isEmpty()) { headline.append('\n').append(lines[j].trim()); frames++; }
        }
      }
      if (line.contains(" main_recovered ") && headline.toString().contains("Hang")) {
        int from = line.indexOf("delay_ms=");
        if (from >= 0) { int last = line.indexOf(' ', from); headline.append("\nRecovered after ").append(line.substring(from + 9, last < 0 ? line.length() : last)).append(" ms"); }
      }
      int nt = line.indexOf(" network type=");
      if (nt >= 0 && slow(line)) { net.add(line.substring(nt + 1)); if (net.size() > 3) net.remove(0); }
      int ml = line.indexOf(" memory trim=");
      if (ml >= 0) mem = line.substring(ml + 1);
    }
    if(!timings.isEmpty()){
      headline.append("\n\nCatalogue opens (app draw)");for(String value:timings.values())headline.append('\n').append(value);
    }
    if(serversDropped>0)headline.append("\n\nServer list\n").append(serversDropped).append(" server address group(s) were dropped: they answered but not as a portal.");
    if(radioResolved>0)headline.append("\n\nQuran radio\n").append(radioResolved).append(radioResolved==1?" station had":" stations had").append(" its address fetched on demand.");
    if(!budget.isEmpty())headline.append("\nSampled heap peak and poster cache\n").append(budget.replace(" poster_bytes=","\nposter_bytes=").replace(" poster_entries=","  poster_entries="));
    if(!lastRejected.isEmpty())headline.append("\n\nLatest dropped background work: ").append(lastRejected);
    headline.append("\n\nRecent slow network calls\n");
    if (net.isEmpty()) headline.append("None recorded."); else for (int i = net.size()-1; i >= 0; i--) headline.append(net.get(i)).append('\n');
    return headline.append("\n\nApp ").append(version).append("   •   ").append(mem).toString();
  }
  private static String timeLabel(String value){int i=value.indexOf('=');String n=i<0?"-1":value.substring(i+1);return "-1".equals(n)?"pending / none":n+" ms";}
  static boolean slow(String line) {
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("duration_ms=([0-9]+)").matcher(line);
    if (!m.find()) return false;
    try { return Long.parseLong(m.group(1)) >= 500; } catch (RuntimeException ignored) { return false; }
  }
  static void show(Activity a, String display) {
    ScrollView scroll = new ScrollView(a);
    scroll.setFocusable(true); scroll.setFillViewport(true);
    TextView text = new TextView(a);
    text.setText(display); text.setTextSize(17); text.setTextIsSelectable(false);
    int pad = U.dp(a, 12); text.setPadding(pad, pad, pad, pad);
    scroll.addView(text);
    AlertDialog dlg = new AlertDialog.Builder(a).setTitle("Diagnostic report")
        .setView(scroll).setPositiveButton("Export file", (d,w) -> exportMenu(a)).setNegativeButton("Close", null).create();
    dlg.show(); U.dlg(dlg); scroll.requestFocus();
  }
  static void exportMenu(Activity a) {
    U.dlg(new AlertDialog.Builder(a).setTitle(ReportLog.NAME).setItems(new String[]{"Share file", "Save to Downloads or a folder"}, (d,w) -> {
      if (w == 0) {
        new Thread(() -> {
          try (OutputStream out = new FileOutputStream(file(a))) { ReportLog.snapshot(out); }
          catch (Exception e) { a.runOnUiThread(() -> U.toast(a, "Could not prepare the file")); return; }
          a.runOnUiThread(() -> share(a));
        }, "report-share").start();
      } else save(a);
    }).setNegativeButton("Cancel", null).show());
  }
  static void share(Activity a) {
    Uri u = uri(a); Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    i.setClipData(ClipData.newRawUri(ReportLog.NAME, u));
    try { a.startActivity(Intent.createChooser(i, "Share report")); } catch (ActivityNotFoundException e) { U.toast(a, "No sharing app. Use Save instead."); }
  }
  static void save(Activity a) {
    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
        .putExtra(Intent.EXTRA_TITLE, ReportLog.NAME);
    try { a.startActivityForResult(i, SAVE_REPORT); }
    catch (ActivityNotFoundException noPicker) { saveTo(a, null); }
  }
  static void saveTo(Activity a, Uri u) {
    new Thread(() -> {
      try {
        String where = "selected folder";
        if (u != null) {
          try (OutputStream out = a.getContentResolver().openOutputStream(u, "w")) {
            if (out == null) throw new IOException(); ReportLog.snapshot(out);
          }
        } else if (Build.VERSION.SDK_INT >= 29) {
          ContentValues v = new ContentValues();
          v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, ReportLog.NAME);
          v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain");
          v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
          v.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
          ContentResolver cr = a.getContentResolver();
          Uri dest = cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
          if (dest == null) throw new IOException();
          try {
            try (OutputStream out = cr.openOutputStream(dest)) { if (out == null) throw new IOException(); ReportLog.snapshot(out); }
            v.clear(); v.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0); cr.update(dest, v, null, null);
          } catch (Exception e) { cr.delete(dest, null, null); throw e; }
          where = "Downloads";
        } else {
          File directory = a.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
          if (directory == null || !directory.isDirectory() && !directory.mkdirs()) throw new IOException();
          File target = new File(directory, ReportLog.NAME);
          try (OutputStream out = new FileOutputStream(target)) { ReportLog.snapshot(out); }
          where = target.getAbsolutePath();
        }
        final String location = where;
        a.runOnUiThread(() -> U.dlg(new AlertDialog.Builder(a).setTitle("Report saved").setMessage(location + "\n" + ReportLog.NAME).setPositiveButton("OK", null).show()));
      } catch (Exception e) { a.runOnUiThread(() -> U.toast(a, "Could not save. You can photograph the report instead.")); }
    }, "report-save").start();
  }
}
