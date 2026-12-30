package com.egymayor.tv;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Back up watch history and favourites to a file, and bring them back on another box.
// The file carries no login material: no username, no server, no password, no poster URL. Each account is a keyed
// fingerprint, and the pictures are looked up again from the catalogue once an item is matched. Import only ever
// adds, and a file that does not validate writes nothing at all.
public class BackupActivity extends BaseActivity {
  private static final int REQ_EXPORT = 31, REQ_IMPORT = 32;
  private String pendingExport;
  private TextView status;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Store.init(this);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(U.BG);   // the same background as the main screen, one value in the app
    U.overscan(root);   // TV safe area

    TextView t = new TextView(this);
    t.setText("History and favourites \u00b7 " + Updater.versionLabel(this));
    t.setTextSize(24); t.setTextColor(Color.WHITE);
    t.setPadding(U.dp(this, 12), U.dp(this, 8), 0, 0);
    root.addView(t);

    TextView hint = new TextView(this);
    hint.setText("The file holds what you watched and where you stopped, and your favourites. It holds no usernames, "
        + "no server addresses, no passwords and no picture links, and it is only readable by this app. Treat it as "
        + "private and do not share it.");
    hint.setTextColor(Color.LTGRAY);
    hint.setPadding(U.dp(this, 12), U.dp(this, 4), U.dp(this, 12), U.dp(this, 10));
    root.addView(hint);

    LinearLayout btns = new LinearLayout(this);
    Button exp = U.btn(this, "Export to a file");
    exp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { exportStart(); } });
    Button imp = U.btn(this, "Import from a file");
    imp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { importStart(); } });
    btns.addView(exp, new LinearLayout.LayoutParams(0, -2, 1));
    btns.addView(imp, new LinearLayout.LayoutParams(0, -2, 1));
    root.addView(btns, U.lp(this, -1, -2, 0, 4));

    status = new TextView(this);
    status.setTextColor(Color.LTGRAY);
    status.setPadding(U.dp(this, 12), U.dp(this, 10), U.dp(this, 12), 0);
    status.setText(counts());
    root.addView(status, new LinearLayout.LayoutParams(-1, 0, 1));

    setContentView(root);
    if (exp != null) exp.requestFocus();
  }

  private String counts() {
    int h = 0, l = 0, f = 0;
    try { h = new org.json.JSONArray(Store.sp(this).getString("hist", "[]")).length(); } catch (Throwable t) { }
    try { l = new org.json.JSONArray(Store.sp(this).getString("lhist", "[]")).length(); } catch (Throwable t) { }
    try { f = new org.json.JSONArray(Store.sp(this).getString("favs", "[]")).length(); } catch (Throwable t) { }
    return "On this box: " + h + " in Continue watching, " + l + " recently watched channels, " + f + " favourites.";
  }

  // ------------------------------------------------------------------ export

  private void exportStart() {
    try {
      pendingExport = Backup.exportJson(this);
      Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
      i.setType("application/json");
      i.addCategory(Intent.CATEGORY_OPENABLE);
      i.putExtra(Intent.EXTRA_TITLE, "egymayor-history.json");
      startActivityForResult(i, REQ_EXPORT);
    } catch (Exception e) {
      chooseFolder();               // no picker on this box: permission, then the app's own browser
    }
  }

  private void chooseFolder() {
    if (!Exports.canBrowse(this)) { saveWithoutPicker(); return; }
    if (Exports.needPermission(this)) {
      U.dlg(new android.app.AlertDialog.Builder(this).setTitle("Allow saving a file")
          .setMessage("Android needs your permission before the app can save an export into a folder you choose.")
          .setPositiveButton("Continue", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, Exports.REQ_PERM);
          } }).setNegativeButton("Not now", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { saveWithoutPicker(); } }).show());
      return;
    }
    openBrowser();
  }
  private void openBrowser() {
    try { startActivityForResult(Exports.folder(this, FolderPickerActivity.MODE_FOLDER, "Save the export in", ".json", "egymayor-history.json", null), Exports.REQ_FOLDER); }
    catch (Exception e) { saveWithoutPicker(); }
  }
  @Override public void onRequestPermissionsResult(int rq, String[] perms, int[] res) {
    if (rq != Exports.REQ_PERM) return;
    if (res != null && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) openBrowser();
    else saveWithoutPicker();
  }

  // No document picker on this box: write into the app's own folder instead, which needs no permission at all.
  private void saveWithoutPicker() {
    try {
      if (pendingExport == null) pendingExport = Backup.exportJson(this);
      String path = Exports.writeHere(this, "egymayor-history.json", pendingExport);
      pendingExport = null;
      U.dlg(new android.app.AlertDialog.Builder(this).setTitle("Exported")
          .setMessage("This box has no file picker, so the file was saved in the app's own folder:\n\n" + path
              + "\n\nIt holds no account details, but keep it private all the same.")
          .setPositiveButton("Close", null).show());
    } catch (Exception e) { U.toast(this, "Export failed: " + e.getMessage()); }
  }

  // ------------------------------------------------------------------ import

  private void importStart() {
    try {
      Intent i = new Intent(Intent.ACTION_GET_CONTENT);
      i.setType("*/*");
      i.addCategory(Intent.CATEGORY_OPENABLE);
      startActivityForResult(i, REQ_IMPORT);
    } catch (Exception e) {
      chooseImportFolder();
    }
  }
  private void chooseImportFolder() {
    if (!Exports.canBrowse(this)) { U.toast(this, "No file picker on this device"); return; }
    try { startActivityForResult(Exports.folder(this, FolderPickerActivity.MODE_FILE, "Open a history file", ".json", "", null), Exports.REQ_FOLDER + 1); }
    catch (Exception e) { U.toast(this, "No file picker on this device"); }
  }

  @Override protected void onActivityResult(int rq, int rs, Intent data) {
    if (rs != RESULT_OK || data == null) return;
    if (rq != Exports.REQ_FOLDER && rq != Exports.REQ_FOLDER + 1 && data.getData() == null) return;
    if (rq == Exports.REQ_FOLDER) {
      String dir = data.getStringExtra(FolderPickerActivity.EXTRA_PATH);
      try {
        if (pendingExport == null) pendingExport = Backup.exportJson(this);
        final String full = Exports.writeInto(dir, "egymayor-history.json", pendingExport);
        pendingExport = null;
        U.dlg(new android.app.AlertDialog.Builder(this).setTitle("Exported")
            .setMessage("Saved to:\n\n" + full + "\n\nIt holds no account details, but keep it private all the same.")
            .setPositiveButton("Close", null).show());
      } catch (Exception e) { saveWithoutPicker(); }
      return;
    }
    if (rq == Exports.REQ_FOLDER + 1) {
      final String path = data.getStringExtra(FolderPickerActivity.EXTRA_PATH);
      try { mergeWith(new String(Exports.readAll(new java.io.File(path)), "UTF-8"), Backup.acctByFp(this)); }
      catch (Exception e) { U.toast(this, "Import failed: " + e.getMessage()); }
      return;
    }
    if (rq == REQ_EXPORT) {
      try {
        if (pendingExport == null) throw new Exception("nothing to write");
        OutputStream out = getContentResolver().openOutputStream(data.getData());
        if (out == null) throw new Exception("the file could not be opened");
        try { out.write(pendingExport.getBytes("UTF-8")); } finally { try { out.close(); } catch (Exception ignored) { } }
        pendingExport = null;
        U.toast(this, "Exported. It holds no account details, but keep it private all the same.");
      } catch (Exception e) {
        saveWithoutPicker();        // the chosen file could not be written: fall back, never fail silently
      }
      return;
    }
    if (rq == REQ_IMPORT) {
      String txt;
      try {
        InputStream in = getContentResolver().openInputStream(data.getData());
        if (in == null) throw new Exception("the file could not be opened");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        try {
          while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
            if (bos.size() > 8 * 1024 * 1024) throw new Exception("that file is larger than 8 MB, it is not a history file");
          }
        } finally { try { in.close(); } catch (Exception ignored) { } }
        txt = bos.toString("UTF-8");
      } catch (Exception e) {
        U.toast(this, "Import failed: " + e.getMessage());
        return;
      }
      mergeWith(txt, Backup.acctByFp(this));
    }
  }

  // Merge against what this box already has. If the file names an account that is not here, he picks which account
  // to put those entries on, or skips them; nothing is matched on a name.
  private void mergeWith(final String txt, final Map<String, String> acctByFp) {
    final BackupLogic.Result r = Backup.merge(this, txt, acctByFp);
    if (!r.ok) {
      U.dlg(new AlertDialog.Builder(this).setTitle("Nothing was imported")
          .setMessage(r.reason + "\n\nYour history and favourites are exactly as they were.")
          .setPositiveButton("Close", null).show());
      return;
    }
    if (!r.missing.isEmpty()) {
      final List<Account> accts = Backup.accounts(this);
      final List<String> names = new ArrayList<>();
      for (Account a : accts) names.add(a.name == null || a.name.length() == 0 ? a.id : a.name);
      names.add("Skip those entries");
      U.dlg(new AlertDialog.Builder(this).setTitle("Which account on this box?")
          .setMessage("Some entries in the file belong to an account that is not on this box. Choose the account to put "
              + "them on, or skip them. Nothing is matched by name.")
          .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
              if (w >= accts.size()) { finishMerge(r); return; }
              String acct = accts.get(w).id;
              Map<String, String> map = new java.util.HashMap<>(acctByFp);
              for (String fp : r.missing) map.put(fp, acct);
              mergeWith(txt, map);
            }
          })
          .setNegativeButton("Cancel", null).show());
      return;
    }
    finishMerge(r);
  }

  private void finishMerge(BackupLogic.Result r) {
    if (r.added == 0 && r.updated == 0) {
      U.dlg(new AlertDialog.Builder(this).setTitle("Nothing to import")
          .setMessage("Everything in that file is already on this box.\n\n" + Backup.summary(this, r))
          .setPositiveButton("Close", null).show());
      return;
    }
    Backup.apply(this, r);
    status.setText(counts());
    U.dlg(new AlertDialog.Builder(this).setTitle("Imported")
        .setMessage(Backup.summary(this, r))
        .setPositiveButton("Close", null).show());
  }
}
