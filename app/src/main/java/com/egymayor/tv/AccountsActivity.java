package com.egymayor.tv;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

public class AccountsActivity extends BaseActivity {
  List<String> labels = new ArrayList<>();      // the whole line, for the dialog title
  List<String> lefts = new ArrayList<>();       // the name, the part that can be long
  List<String> hosts = new ArrayList<>();       // the address it came from, on its own line
  List<String> rights = new ArrayList<>();      // expiry and connection state, in its own room on the right
  List<Boolean> heads = new ArrayList<>();      // a row that names a server the accounts under it belong to
  List<String> ids = new ArrayList<>();
  String activeId = "";
  Rows<String> ad;
  static final int EXPIRED = Color.rgb(220, 120, 120);

  // One row, three parts on one line: the name, the address it came from shortened to host and port, and the expiry
  // and state in its own right-aligned room. The name is the only part that gives way, with an ellipsis, so the
  // address and the expiry are never cut off the edge of a 640 dp screen.
  LinearLayout accountRowView() {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(U.dp(this, 14), U.dp(this, 11), U.dp(this, 12), U.dp(this, 11));
    TextView name = new TextView(this);
    name.setTextSize(16); name.setTextColor(U.TXT); name.setSingleLine(true);
    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
    name.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
    name.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
    // The address is shown exactly as it is stored, the whole thing, wrapping onto a second line rather than being
    // shortened or cut. Nothing about the address is decided by the width of the screen.
    TextView host = new TextView(this);
    host.setTextSize(12); host.setTextColor(U.DIM);
    host.setSingleLine(false);
    host.setEllipsize(null);
    host.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
    host.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
    host.setPadding(U.dp(this, 10), 0, 0, 0);
    TextView right = new TextView(this);
    right.setTextSize(14); right.setSingleLine(true); right.setTextColor(U.DIM);
    // A fact that does not fit ends in an ellipsis at the column's own edge instead of being sliced by the row's
    // width, which is what left "s in 2276 days · Activ" on his phone.
    right.setEllipsize(android.text.TextUtils.TruncateAt.END);
    right.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
    right.setPadding(U.dp(this, 14), 0, 0, 0);
    right.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
    // name, address, facts: each takes a share and shortens itself with an ellipsis, so no column can run over the
    // next one or be cut by the edge of the screen.
    row.addView(name, new LinearLayout.LayoutParams(0, -2, 3));
    host.setSingleLine(true);
    host.setEllipsize(android.text.TextUtils.TruncateAt.END);
    row.addView(host, new LinearLayout.LayoutParams(0, -2, 3));
    row.addView(right, new LinearLayout.LayoutParams(-2, -2));
    return row;
  }


  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Store.init(this);
    importOnOpen = getIntent().getBooleanExtra("import", false);
    firstRun = getIntent().getBooleanExtra("firstRun", false);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(U.BG);   // the same background as the main screen, one value in the app
    U.overscan(root);   // TV safe area
    TextView t = new TextView(this);
    t.setText("Accounts · " + Updater.versionLabel(this)); t.setTextSize(24); t.setTextColor(Color.WHITE);
    t.setPadding(U.dp(this, 12), U.dp(this, 8), 0, 0);
    root.addView(t);
    TextView hint = new TextView(this);
    hint.setText("Select an account to Open, Edit or Delete it."); hint.setTextColor(Color.LTGRAY);
    hint.setPadding(U.dp(this, 12), 0, 0, U.dp(this, 4));
    root.addView(hint);
    LinearLayout btns = new LinearLayout(this);
    Button add = U.btn(this, "Add account");
    add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      Intent i = new Intent(AccountsActivity.this, LoginActivity.class); i.putExtra("add", true); startActivity(i);
    } });
    Button exp = U.btn(this, "Export");
    exp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { exportAsk(); } });
    Button imp = U.btn(this, "Import");
    imp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { importStart(); } });
    btns.addView(add, new LinearLayout.LayoutParams(0, -2, 1));
    btns.addView(exp, new LinearLayout.LayoutParams(0, -2, 1));
    btns.addView(imp, new LinearLayout.LayoutParams(0, -2, 1));
    root.addView(btns, U.lp(this, -1, -2, 0, 4));
    ListView list = new ListView(this);
    U.style(this, list);
    ad = new Rows<String>(this) {
      @Override public View getView(int p, View cv, ViewGroup par) {
        LinearLayout row = cv instanceof LinearLayout ? (LinearLayout) cv : accountRowView();
        TextView name = (TextView) row.getChildAt(0), host = (TextView) row.getChildAt(1);
        TextView right = (TextView) row.getChildAt(2);
        name.setText(U.s(Rows.at(lefts, p)));
        // The address column masks the middle of the host on an account row: "profh****.shop". The whole address stays
        // in the data behind the row, and the picker and the edit screen print it whole, where he needs it.
        String hv = U.s(Rows.at(hosts, p));
        host.setText(hv.indexOf("://") < 0 ? hv : Servers.mask(hv));
        host.setVisibility(host.length() == 0 ? View.GONE : View.VISIBLE);
        right.setText(U.s(Rows.at(rights, p)));
        right.setVisibility(right.length() == 0 ? View.GONE : View.VISIBLE);
        // An account inside a week of its expiry, or one that has expired, reads red; everything else stays dim.
        String st = right.getText().toString();
        right.setTextColor(st.indexOf('\u26A0') >= 0 ? EXPIRED : U.DIM);
        // the view he is in keeps a solid background and bold text even while the cursor is elsewhere,
        // so focus (the red highlight) and "this is the current view" are two different, visible states
        boolean head = p < heads.size() && heads.get(p);
        boolean act = !head && p < ids.size() && ids.get(p) != null && ids.get(p).equals(activeId);
        row.setBackgroundDrawable(act ? U.rr(AccountsActivity.this, U.SURF3) : null);
        name.setTypeface(null, act ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        if (head) { name.setTextSize(13); name.setTextColor(U.DIM); }
        else { name.setTextSize(16); name.setTextColor(U.TXT); }
        // The shared row shape, which this screen was missing: focusable so the remote reaches it, a focused outline
        // so he can see where he is, and hover focus so a mouse highlights without selecting.
        row.setFocusable(!head);
        row.setClickable(!head);
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, U.outline(AccountsActivity.this));
        bg.addState(new int[]{}, act ? U.rr(AccountsActivity.this, U.SURF3) : new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        row.setBackgroundDrawable(bg);
        if (!head) U.pointerFocus(row);
        return row;
      }
    };
    list.setAdapter(ad);
    U.pointerRows(list);   // hover never selects on this list either
    root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    setContentView(root);
    if (importOnOpen) root.post(new Runnable() { public void run() { importStart(); } });
    list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
      public void onItemClick(AdapterView<?> p, View v, final int pos, long id) {
        final String aid = Rows.at(ids, pos);
        if (aid == null || pos >= labels.size()) return;
        if (aid.equals(Store.ALL)) { Store.setActive(AccountsActivity.this, aid); finish(); return; }
        final Account a = Store.byId(AccountsActivity.this, aid);
        if (a == null) return;
        String[] ops = {"Open", "Edit", "Delete"};
        U.dlg(new AlertDialog.Builder(AccountsActivity.this).setTitle(labels.get(pos).replace("● ", ""))
          .setItems(ops, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            if (w == 0) { Store.setActive(AccountsActivity.this, aid); finish(); }
            else if (w == 1) { Intent i = new Intent(AccountsActivity.this, LoginActivity.class); i.putExtra("edit", aid); startActivity(i); }
            else confirmDelete(aid);
          } }).setNegativeButton("Cancel", null).show());
      }
    });
    list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
      public boolean onItemLongClick(AdapterView<?> p, View v, final int pos, long id) {
        String aid = Rows.at(ids, pos);
        if (aid == null || aid.equals(Store.ALL)) return true;
        confirmDelete(aid);
        return true;
      }
    });
  }

  void confirmDelete(final String aid) {
    Account a = Store.byId(this, aid);
    if (a == null) return;
    U.dlg(new AlertDialog.Builder(AccountsActivity.this).setTitle("Delete " + line(a) + "?")
      .setPositiveButton("Delete", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
        Store.removeAccount(AccountsActivity.this, aid);
        if (Store.accounts(AccountsActivity.this).isEmpty()) { Intent i = new Intent(AccountsActivity.this, LoginActivity.class); i.putExtra("add", true); startActivity(i); }
        refresh();
      } }).setNegativeButton("Cancel", null).show());
  }

  // Two exports, and the dialog says plainly which is which: one is encrypted with a password he types, the other
  // is a readable file. The password one is offered first because it is the safe one.
  String pendingExport, pendingName; boolean pendingSealed;
  void exportAsk() {
    if (Store.accounts(this).isEmpty()) { U.toast(this, "No accounts to export"); return; }
    U.dlg(new AlertDialog.Builder(this).setTitle("Export accounts")
      .setMessage("Password-protected: the file is encrypted with a password you type now. Opening it again needs that password, here or on any other device. This is the safe one.\n\nPlain JSON: usernames and PASSWORDS are readable by anyone who gets the file. Only for moving to a device you own.")
      .setPositiveButton("Password-protected", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { askExportPassword(); } })
      .setNeutralButton("Unprotected plain file...", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
        U.dlg(new AlertDialog.Builder(AccountsActivity.this).setTitle("Plain JSON export")
          .setMessage("The file will contain your usernames and passwords in plain text. Anyone with the file can use your subscriptions. Keep it private and delete it when you are done.")
          .setPositiveButton("Write the plain file", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d2, int w2) {
            try {
              pendingExport = accountsJson(); pendingName = "egymayor-accounts.json"; pendingSealed = false;
              pickExportFile();
            } catch (Exception e) { U.toast(AccountsActivity.this, "Export failed: " + e.getMessage()); }
          } }).setNegativeButton("Cancel", null).show());
      } }).setNegativeButton("Cancel", null).show());
  }
  boolean importOnOpen, firstRun;

  void askExportPassword() {
    final EditText et = new EditText(this);
    et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    et.setHint("Password for the file");
    U.dlg(new AlertDialog.Builder(this).setTitle("Password for the file")
      .setMessage("Type a password for this file. It is not stored anywhere and cannot be recovered: without it the file cannot be opened, by you or by anyone else.")
      .setView(et).setPositiveButton("Export", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
        String pw = et.getText().toString();
        if (pw.length() < 4) { U.toast(AccountsActivity.this, "Use at least 4 characters"); return; }
        try {
          pendingExport = Vault.sealPassword(accountsJson(), pw);
          pendingName = "egymayor-accounts-locked.json"; pendingSealed = true;
          pickExportFile();
        } catch (Exception e) { U.toast(AccountsActivity.this, "Export failed: " + e.getMessage()); }
      } }).setNegativeButton("Cancel", null).show());
  }
  String accountsJson() throws Exception {
    JSONArray a = new JSONArray();
    for (Account x : Store.accounts(this)) {
      JSONObject o = new JSONObject();
      o.put("name", x.name); o.put("server", x.server); o.put("user", x.user); o.put("pass", x.pass);
      o.put("m3u", x.mode.equals("m3u") && !x.m3u.equals("local") ? x.m3u : "");
      a.put(o);
    }
    JSONObject root = new JSONObject(); root.put("accounts", a);
    return root.toString(2);
  }
  void pickExportFile() {
    try {
      Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
      i.setType("application/json"); i.addCategory(Intent.CATEGORY_OPENABLE);
      i.putExtra(Intent.EXTRA_TITLE, pendingName);
      startActivityForResult(i, 21);
    } catch (Exception e) { chooseFolder(); }
  }

  // No system picker: ask for the one permission that makes a chosen folder writable on Android 10 and below, then
  // show the app's own browser. A refusal, or an Android version where the permission is useless, goes straight to
  // the app folder rather than a browser that could not write.
  void chooseFolder() {
    if (!Exports.canBrowse(this)) { saveWithoutPicker(); return; }
    if (Exports.needPermission(this)) {
      U.dlg(new AlertDialog.Builder(this).setTitle("Allow saving a file")
          .setMessage("Android needs your permission before the app can save an export into a folder you choose.")
          .setPositiveButton("Continue", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, Exports.REQ_PERM);
          } }).setNegativeButton("Not now", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { saveWithoutPicker(); } }).show());
      return;
    }
    openBrowser();
  }
  void openBrowser() {
    try { startActivityForResult(Exports.folder(this, FolderPickerActivity.MODE_FOLDER, "Save the export in", ".json", pendingName, null), Exports.REQ_FOLDER); }
    catch (Exception e) { saveWithoutPicker(); }
  }
  @Override public void onRequestPermissionsResult(int rq, String[] perms, int[] res) {
    if (rq != Exports.REQ_PERM) return;
    if (res != null && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) openBrowser();
    else saveWithoutPicker();
  }

  // No document picker on this box: write into the app's own folder instead, which needs no permission at all.
  void saveWithoutPicker() {
    try {
      if (pendingExport == null) throw new Exception("nothing to write");
      String path = Exports.writeHere(this, pendingName, pendingExport);
      pendingExport = null;
      U.dlg(new AlertDialog.Builder(this).setTitle("Exported")
          .setMessage("This box has no file picker, so the file was saved in the app's own folder:\n\n" + path
              + "\n\n" + (pendingSealed ? "Keep the password you set: the file cannot be opened without it."
                                          : "It contains plain-text passwords, so keep it private."))
          .setPositiveButton("Close", null).show());
    } catch (Exception e) { U.toast(AccountsActivity.this, "Export failed: " + e.getMessage()); }
  }

  // No system picker for import either: the app's own browser lists folders and the .json files in them.
  void chooseImportFolder() {
    if (!Exports.canBrowse(this)) { U.toast(this, "No file picker on this device"); return; }
    try { startActivityForResult(Exports.folder(this, FolderPickerActivity.MODE_FILE, "Open an accounts file", ".json", "", null), Exports.REQ_FOLDER + 1); }
    catch (Exception e) { U.toast(this, "No file picker on this device"); }
  }

  void importStart() {
    try {
      Intent i = new Intent(Intent.ACTION_GET_CONTENT); i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
      startActivityForResult(i, 22);
    } catch (Exception e) { chooseImportFolder(); }
  }

  @Override protected void onActivityResult(int rq, int rs, Intent data) {
    if (rs != RESULT_OK || data == null) return;
    // the app's own browser answers with a path in an extra, not a content uri, so it is handled before the uri check
    if (rq != Exports.REQ_FOLDER && rq != Exports.REQ_FOLDER + 1 && data.getData() == null) return;
    if (rq == Exports.REQ_FOLDER) {
      String dir = data.getStringExtra(FolderPickerActivity.EXTRA_PATH);
      try {
        if (pendingExport == null) throw new Exception("nothing to write");
        final String full = Exports.writeInto(dir, pendingName, pendingExport);
        pendingExport = null;
        U.dlg(new AlertDialog.Builder(this).setTitle("Exported").setMessage("Saved to:\n\n" + full
            + "\n\n" + (pendingSealed ? "Keep the password you set: the file cannot be opened without it."
                                        : "It contains plain-text passwords, so keep it private."))
            .setPositiveButton("Close", null).show());
      } catch (Exception e) { saveWithoutPicker(); }
      return;
    }
    if (rq == 21) {
      try {
        if (pendingExport == null) throw new Exception("nothing to write");
        OutputStream out = getContentResolver().openOutputStream(data.getData());
        if (out == null) throw new Exception("the file could not be opened");
        try { out.write(pendingExport.getBytes("UTF-8")); } finally { try { out.close(); } catch (Exception ignored) { } }
        U.toast(this, pendingSealed
            ? "Exported, encrypted with your password. Keep that password: the file cannot be opened without it."
            : "Exported as a plain file. It contains plain-text passwords, so keep it private and delete it when you are done.");
        pendingExport = null;
      } catch (Exception e) { saveWithoutPicker(); }   // the chosen file could not be written: fall back, never fail silently
    } else if (rq == Exports.REQ_FOLDER + 1) {
      final String path = data.getStringExtra(FolderPickerActivity.EXTRA_PATH);
      try {
        String txt = new String(Exports.readAll(new java.io.File(path)), "UTF-8").trim();
        if (Vault.isPasswordExport(txt)) { askImportPassword(txt); return; }
        importJson(txt);
      } catch (Exception e) { U.toast(this, "Import failed: that file is not an accounts file this app can read. Export it again from the app you made it in, or add the account by hand."); }
      return;
    } else if (rq == 22) {
      try {
        InputStream in = getContentResolver().openInputStream(data.getData());
        if (in == null) throw new Exception("the file could not be opened");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384]; int n;
        // capped and always closed: picking a large file by mistake used to read it all into memory and kill the
        // app with an out-of-memory error, which no catch here could have caught
        try {
          while ((n = in.read(buf)) > 0) { bos.write(buf, 0, n); if (bos.size() > 8 * 1024 * 1024) throw new Exception("that file is larger than 8 MB, it is not an accounts file"); }
        } finally { try { in.close(); } catch (Exception ignored) { } }
        String txt = bos.toString("UTF-8").trim();
        if (Vault.isPasswordExport(txt)) { askImportPassword(txt); return; }
        importJson(txt);
      } catch (Exception e) {
        U.toast(this, "Import failed: that file is not an accounts file this app can read. Export it again from the app you made it in, or add the account by hand.");
        if (firstRun) finish();   // back to the first-run screen, where the manual add is still there
      }
    }
  }
  // A password-protected file: the password is typed once, the envelope is opened in memory, and the ordinary import
  // path then runs on the accounts JSON exactly as it does for a plain file.
  void askImportPassword(final String envelope) {
    final EditText et = new EditText(this);
    et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    et.setHint("Password of this file");
    U.dlg(new AlertDialog.Builder(this).setTitle("Password-protected accounts file")
      .setMessage("This file is encrypted. Type the password that was set when it was exported.")
      .setView(et).setPositiveButton("Open", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
        try { importJson(Vault.openPassword(envelope, et.getText().toString())); }
        catch (Exception e) { U.toast(AccountsActivity.this, "Wrong password, or the file is damaged"); importStart(); }
      } }).setNegativeButton("Cancel", null).show());
  }
  // The accounts array out of whatever the file holds: a bare array, an object with an "accounts" array (which is what
  // EgyMayorStreamMuse writes, and what we write too), or a single account object on its own. Anything else is refused
  // by the caller in one plain sentence.
  static JSONArray accountsArray(String txt) throws Exception {
    String t = txt == null ? "" : txt.trim();
    if (t.startsWith("\ufeff")) t = t.substring(1).trim();
    if (t.startsWith("[")) return new JSONArray(t);
    JSONObject root = new JSONObject(t);
    JSONArray a = root.optJSONArray("accounts");
    if (a != null) return a;
    if (root.has("name") || root.has("server") || root.has("host") || root.has("user") || root.has("username")) {
      a = new JSONArray(); a.put(root); return a;
    }
    throw new Exception("no accounts in this file");
  }

  void importJson(String txt) throws Exception {
    {
      {
        JSONArray a = accountsArray(txt);
        int added = 0, skipped = 0, dups = 0;
        for (int i = 0; i < a.length(); i++) {
          // Tolerant on purpose, the way the other app reads its own file: an element that is null or not an object is
          // skipped instead of killing the whole import, and the keys are read under either spelling. This is what
          // makes a file exported by EgyMayorStreamMuse import here.
          JSONObject o = a.optJSONObject(i);
          if (o == null) { skipped++; continue; }
          Account x = new Account();
          x.id = "a" + System.currentTimeMillis() + "_" + i;
          x.name = o.optString("name", o.optString("title", ""));
          x.server = o.optString("server", o.optString("host", o.optString("url", "")));
          x.user = o.optString("user", o.optString("username", ""));
          x.pass = o.optString("pass", o.optString("password", ""));
          x.m3u = o.optString("m3u", o.optString("playlist", ""));
          if (x.m3u.length() > 0) x.mode = "m3u";
          else if (x.server.length() > 0 && x.user.length() > 0) x.mode = "xtream";
          else { skipped++; continue; }
          if (x.mode.equals("xtream") && !x.server.toLowerCase().startsWith("http")) x.server = "http://" + x.server;
          if (x.name.length() == 0) x.name = Store.autoName(x, "");
          // an imported account keeps its server as its group, and a name already in use is numbered rather than repeated
          if (x.group.length() == 0) x.group = x.name;
          x.name = Store.uniqueName(this, x.name);
          // import only ADDS: an identical server+login is skipped, and a name that is already used is kept as it is
          // (two accounts may share a name); nothing existing is changed and no history is touched
          List<Account> l = Store.accounts(this);
          List<String[]> ex = new ArrayList<>();
          for (Account e : l) ex.add(new String[]{e.name, e.server, e.user, e.mode.equals("m3u") ? e.m3u : ""});
          String[] plan = HistLogic.importPlan(ex, new String[]{x.name, x.server, x.user, x.mode.equals("m3u") ? x.m3u : ""});
          if (plan[0].equals("DUP")) { dups++; continue; }
          x.name = plan[1];
          l.add(x); Store.saveAccounts(this, l);
          added++;
        }
        if (firstRun && added > 0) {
          // straight into the app with the imported accounts, not back to the first-run screen
          startActivity(new Intent(AccountsActivity.this, MainActivity.class));
          finish();
          return;
        }
        U.toast(this, "Imported " + added + " account(s)" + (dups > 0 ? ", " + dups + " already present" : "") + (skipped > 0 ? ", skipped " + skipped + " incomplete" : "") + ". History was not changed.");
        refresh();
      }
    }
  }

  @Override public void onConfigurationChanged(android.content.res.Configuration cfg) { super.onConfigurationChanged(cfg); }
  @Override protected void onResume() { super.onResume(); refresh(); }
  // one account's line: its name and the server it came from, so two accounts on different servers never read alike
  String nameOf(Account a) { return a.name.trim().length() == 0 ? Store.autoName(a, "") : a.name; }   // an old account saved without a name still reads

  // The address as it is stored, whole: no scheme stripped, no host-only shortening, nothing cut.
  String hostOf(Account a) {
    if (a.mode.equals("m3u")) return a.m3u.equals("local") ? "[M3U file]" : a.m3u;
    return a.server;
  }

  String line(Account a) { return nameOf(a) + "  " + hostOf(a); }

  // Expiry and connection state on the account's own line, from the panel data the last login check brought back.
  // An account inside a week of its expiry is flagged, and so is one that has expired.
  // The facts beside the address, in the order the other app's rows use: how fast the server answered, when it was
  // last checked, then the line's expiry and its connections. Empty fields are left out rather than printed blank.
  String factsText(Account a, Servers.Server srv) {
    StringBuilder b = new StringBuilder();
    try {
      if (srv != null) {
        String best = Servers.best(srv);
        Servers.Addr ba = best == null ? null : Servers.results.get(best);
        if (ba != null && ba.portal() && ba.alive) b.append(String.format(java.util.Locale.US, "%.2f s", ba.ms / 1000f));
        long at = Servers.checkedAt(srv);
        if (at > 0) { if (b.length() > 0) b.append("  \u00B7  "); b.append(MainActivity.age(at)); }
      }
    } catch (Throwable ignored) { }
    String st = statusText(a);
    if (st.length() > 0) { if (b.length() > 0) b.append("  \u00B7  "); b.append(st); }
    return b.toString();
  }

  String statusSuffix(Account a) { String st = statusText(a); return st.length() == 0 ? "" : "  · " + st; }

  String statusText(Account a) {
    try {
      boolean checked = Store.acctChecked(this, a.id) > 0;
      long exp = Store.acctExp(this, a.id);
      if (!checked && exp <= 0) return "";
      StringBuilder b = new StringBuilder();
      if (exp > 0) {
        long left = exp - System.currentTimeMillis() / 1000;
        long days = left / 86400;
        if (left <= 0) b.append("\u26A0 Expired");
        else if (days <= 7) b.append("\u26A0 Expires in ").append(days + 1).append(days == 0 ? " day" : " days");
        else b.append("Expires in ").append(days).append(" days");
      } else b.append("No expiry date");
      String st = Store.acctStatus(this, a.id);
      if (st.length() > 0) b.append(" · ").append(st);
      int cs = Store.acctCons(this, a.id), mx = Store.acctMax(this, a.id);
      if (cs >= 0 && mx > 0) b.append(" · ").append(cs).append("/").append(mx).append(" connections");
      return b.toString();
    } catch (Throwable t) { return ""; }
  }

  void refresh() {
    labels.clear(); lefts.clear(); hosts.clear(); rights.clear(); heads.clear(); ids.clear();
    List<Account> l = Store.accounts(this);
    String act = Store.activeId(this);
    activeId = act;
    if (l.size() > 1) {
      String all = (act.equals(Store.ALL) ? "\u25CF " : "") + "All accounts (combined)";
      labels.add(all); lefts.add(all); hosts.add(""); rights.add(""); heads.add(false); ids.add(Store.ALL);
    }
    // One row per account and nothing else. The per-server heading row that used to sit above each account made the
    // list read as doubled (a letter with "17 addresses" and then the account's own letter again), so the server code
    // is now part of the account's own row and there is no heading row at all.
    // An account whose name matches a server in the list is that server, and is listed under it. Everything else is
    // left as a loose entry of its own. Two accounts can belong to one server: each keeps its own name, credentials
    // and expiry, and both are listed under that server. Nothing is renamed, merged or deleted.
    java.util.Map<String, java.util.List<Account>> byServer = new java.util.LinkedHashMap<>();
    java.util.Map<String, Servers.Server> serverOf = new java.util.HashMap<>();
    java.util.List<Account> loose = new ArrayList<>();
    for (Account a : l) {
      Servers.Server s = "m3u".equals(a.mode) ? null : Servers.forAccount(a);
      if (s == null) { loose.add(a); continue; }
      serverOf.put(s.name, s);
      java.util.List<Account> group = byServer.get(s.name);
      if (group == null) { group = new ArrayList<>(); byServer.put(s.name, group); }
      group.add(a);
    }
    java.util.Map<String, Integer> same = new HashMap<>();
    for (Account a : l) { String k = line(a); Integer n = same.get(k); same.put(k, n == null ? 1 : n + 1); }
    // Muse's shape, which is what he compares this against: one flat list, one row per account, no group heading and
    // no address count anywhere. The server a row belongs to is in its own masked host.
    for (int i = 0; i < l.size(); i++) {
      Account a = l.get(i);
      Servers.Server srv = "m3u".equals(a.mode) ? null : Servers.forAccount(a);
      addAccountRow(a, act, same, srv, i + 1);
    }
    ad.replace(labels);
  }

  // One account row: its name, the address it will actually use, and its expiry and state.
  void addAccountRow(Account a, String act, java.util.Map<String, Integer> same, Servers.Server srv, int pos) {
    String k = line(a);
    String nm = nameOf(a), ho = hostOf(a);
    // The address it is actually on: the one he pinned, or the quickest that answered for its server.
    String use = Servers.inUse(a);
    if (use != null && use.length() > 0) ho = use;
    if (same.get(k) > 1) nm = nm + (a.mode.equals("m3u") ? "  \u00B7 file" : "  \u00B7 " + a.user);   // two accounts on one host still read apart
    String mark = act.equals(a.id) ? "\u25CF " : "";
    nm = mark + pos + ". " + nm;   // the position first, as the other app's rows carry it
    // The row shows the address it connects to with the host masked in the middle: enough of the start and the end to
    // tell two servers apart, the port kept. The whole address is on the picker and on the edit screen, where he needs it.
    String shown = "m3u".equals(a.mode) ? ho : Servers.mask(ho);
    labels.add(nm + "  " + shown + "  " + factsText(a, srv));
    lefts.add(nm);
    hosts.add(ho);
    rights.add(factsText(a, srv));
    heads.add(false);
    ids.add(a.id);
  }

}
