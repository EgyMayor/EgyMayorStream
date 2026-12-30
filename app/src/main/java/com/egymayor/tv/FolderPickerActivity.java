package com.egymayor.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

// The app's own folder browser, for the boxes that have no document picker at all. It exists so he can choose where an
// export goes, with a remote and with a mouse: the path is always on screen, ".." goes up, New folder makes one, and a
// path can be typed instead of clicked through.
//
// It is opened in one of two modes:
//   MODE_FOLDER - he picks a folder; the result is the folder path.
//   MODE_FILE   - he picks a file; the result is the file path. Folders still open, and only files ending in the
//                 given extension are listed, so an import cannot pick the wrong kind of file by accident.
class FolderPickerActivity extends Activity {
  static final String EXTRA_MODE = "mode", EXTRA_TITLE = "title", EXTRA_EXT = "ext", EXTRA_NAME = "name";
  static final String EXTRA_PATH = "path", EXTRA_NEW_NAME = "newName";
  static final int MODE_FOLDER = 0, MODE_FILE = 1;

  int mode = MODE_FOLDER;
  String ext = ".json", newName = "";
  File dir;
  TextView pathTv, status;
  ListView list;
  final List<File> rows = new ArrayList<>();
  String lastKey = "lastExportDir";

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    // This screen does not go through BaseActivity, so it asks for the app's full screen itself.
    Edge.install(this, true);
    mode = getIntent().getIntExtra(EXTRA_MODE, MODE_FOLDER);
    ext = getIntent().getStringExtra(EXTRA_EXT);
    if (ext == null) ext = ".json";
    newName = getIntent().getStringExtra(EXTRA_NAME);
    if (newName == null) newName = "";
    String saved = Store.sp(this).getString(lastKey, "");
    String start = getIntent().getStringExtra(EXTRA_PATH);
    dir = pickStart(start != null ? start : saved);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(U.BG);
    root.setPadding(U.dp(this, 16), U.dp(this, 12), U.dp(this, 16), U.dp(this, 12));

    TextView title = new TextView(this);
    title.setText(getIntent().getStringExtra(EXTRA_TITLE) == null ? (mode == MODE_FILE ? "Choose a file" : "Choose a folder") : getIntent().getStringExtra(EXTRA_TITLE));
    title.setTextColor(U.TXT); title.setTextSize(22);
    root.addView(title);

    pathTv = new TextView(this);
    pathTv.setTextColor(U.accent(this)); pathTv.setTextSize(14);
    pathTv.setPadding(0, U.dp(this, 6), 0, U.dp(this, 6));
    root.addView(pathTv);

    // a typed path is faster than clicking through folders with a remote
    LinearLayout typeRow = new LinearLayout(this);
    typeRow.setOrientation(LinearLayout.HORIZONTAL);
    final EditText pathEt = new EditText(this);
    pathEt.setSingleLine(true); pathEt.setTextColor(U.TXT); pathEt.setTextSize(14);
    pathEt.setHint("/storage/emulated/0/Download");
    typeRow.addView(pathEt, new LinearLayout.LayoutParams(0, -2, 1));
    Button go = U.btn(this, "Go");
    go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { goTo(pathEt.getText().toString().trim()); } });
    typeRow.addView(go, new LinearLayout.LayoutParams(-2, -2));
    root.addView(typeRow, new LinearLayout.LayoutParams(-1, -2));

    LinearLayout btns = new LinearLayout(this);
    btns.setOrientation(LinearLayout.HORIZONTAL);
    Button up = U.btn(this, "Up");
    up.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { goTo(dir != null && dir.getParentFile() != null ? dir.getParentFile().getAbsolutePath() : null); } });
    btns.addView(up, new LinearLayout.LayoutParams(0, -2, 1));
    Button mk = U.btn(this, "New folder");
    mk.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { newFolder(); } });
    btns.addView(mk, new LinearLayout.LayoutParams(0, -2, 1));
    Button here = U.btn(this, mode == MODE_FILE ? "Use this folder" : "Choose this folder");
    here.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { chooseHere(); } });
    btns.addView(here, new LinearLayout.LayoutParams(0, -2, 1));
    root.addView(btns, new LinearLayout.LayoutParams(-1, -2));

    status = new TextView(this);
    status.setTextColor(U.DIM); status.setTextSize(13);
    status.setPadding(0, U.dp(this, 6), 0, U.dp(this, 6));
    root.addView(status);

    list = new ListView(this);
    U.style(this, list);
    list.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, new ArrayList<String>()) {
      @Override public View getView(int p, View cv, ViewGroup par) {
        TextView t = (TextView) super.getView(p, cv, par);
        File f = p < rows.size() ? rows.get(p) : null;
        t.setText(f == null ? "" : label(f));
        t.setTextColor(f != null && f.isDirectory() ? U.TXT : U.DIM);
        t.setTextSize(16);
        return t;
      }
    });
    list.setOnItemClickListener(new AdapterView.OnItemClickListener() { public void onItemClick(AdapterView<?> a, View v, int p, long id) {
      if (p < 0 || p >= rows.size()) return;
      File f = rows.get(p);
      if (f.isDirectory()) goTo(f.getAbsolutePath());
      else if (mode == MODE_FILE) finishWith(f.getAbsolutePath());
    } });
    root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

    Button cancel = U.btn(this, "Cancel");
    cancel.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { setResult(RESULT_CANCELED); finish(); } });
    root.addView(cancel, new LinearLayout.LayoutParams(-1, -2));

    setContentView(root);
    list.requestFocus();
    goTo(dir == null ? null : dir.getAbsolutePath());
  }

  // start where he was last time, unless that folder has gone
  File pickStart(String p) {
    File root = Environment.getExternalStorageDirectory();
    if (p != null && p.length() > 0) { File f = new File(p); if (f.isDirectory()) return f; }
    if (root != null && root.isDirectory()) return root;
    return new File("/");
  }

  String label(File f) {
    String n = f.getName();
    if (f.isDirectory()) return "\uD83D\uDCC1  " + n;
    long kb = Math.max(1, f.length() / 1024);
    return "     " + n + "   (" + (kb > 1024 ? (kb / 1024) + " MB" : kb + " KB") + ")";
  }

  void goTo(String p) {
    if (p == null || p.length() == 0) p = dir == null ? "/" : dir.getAbsolutePath();
    File f = new File(p);
    if (!f.exists() || !f.isDirectory()) { status.setText("That folder cannot be opened: " + p); return; }
    dir = f;
    pathTv.setText(f.getAbsolutePath());
    Store.sp(this).edit().putString(lastKey, f.getAbsolutePath()).apply();
    refresh();
  }

  void refresh() {
    rows.clear();
    File[] all = dir == null ? null : dir.listFiles();
    if (all != null) {
      Arrays.sort(all, new Comparator<File>() {
        public int compare(File a, File b) {
          if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
          return a.getName().compareToIgnoreCase(b.getName());
        }
      });
      for (File f : all) {
        if (f.getName().startsWith(".")) continue;                       // nothing hidden
        if (f.isDirectory()) { rows.add(f); continue; }
        if (mode == MODE_FILE && f.getName().toLowerCase().endsWith(ext)) rows.add(f);
      }
    }
    List<String> labels = new ArrayList<>();
    for (File f : rows) labels.add(label(f));
    ((ArrayAdapter<String>) list.getAdapter()).clear();
    ((ArrayAdapter<String>) list.getAdapter()).addAll(labels);
    ((ArrayAdapter<String>) list.getAdapter()).notifyDataSetChanged();
    int folders = 0; for (File f : rows) if (f.isDirectory()) folders++;
    status.setText(rows.isEmpty() ? "This folder is empty." : folders + (folders == 1 ? " folder" : " folders") + (mode == MODE_FILE ? ", " + (rows.size() - folders) + " file(s) ending in " + ext : ""));
    list.requestFocus();
    if (!list.isInTouchMode()) list.setSelection(0);
  }

  void newFolder() {
    final EditText et = new EditText(this);
    et.setSingleLine(true);
    et.setHint("Folder name");
    U.dlg(new AlertDialog.Builder(this).setTitle("New folder").setView(et)
        .setPositiveButton("Create", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
          String n = et.getText().toString().trim();
          if (n.length() == 0) return;
          if (dir == null) return;
          File f = new File(dir, n);
          if (f.exists()) { status.setText("That folder already exists."); return; }
          if (f.mkdirs()) { goTo(f.getAbsolutePath()); } else { status.setText("The folder could not be created here."); }
        } }).setNegativeButton("Cancel", null).show());
  }

  void chooseHere() {
    if (dir == null) return;
    if (mode == MODE_FILE) { status.setText("Open a file, or type the folder you want in the path box and press Go."); return; }
    if (!dir.canWrite()) { status.setText("This app cannot write here."); return; }
    finishWith(dir.getAbsolutePath());
  }

  void finishWith(String path) {
    Intent r = new Intent();
    r.putExtra(EXTRA_PATH, path);
    setResult(RESULT_OK, r);
    finish();
  }

  @Override public boolean onKeyDown(int code, KeyEvent e) {
    if (code == KeyEvent.KEYCODE_BACK && dir != null && dir.getParentFile() != null && !dir.getAbsolutePath().equals("/")) {
      goTo(dir.getParentFile().getAbsolutePath());
      return true;
    }
    return super.onKeyDown(code, e);
  }
}
