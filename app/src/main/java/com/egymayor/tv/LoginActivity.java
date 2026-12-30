package com.egymayor.tv;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;

public class LoginActivity extends BaseActivity {
  EditText name, server, user, pass, m3u;
  TextView status;

  View e0Label;
  EditText field(LinearLayout root, String hint, boolean pw) { return field(root, null, hint, pw); }
  EditText field(LinearLayout root, String label, String hint, boolean pw) {
    e0Label = null;
    // Every field says what it is, above it, for good: a hint alone disappears the moment the field holds anything,
    // and a box with a value and no label is what he saw on his own screen.
    if (label == null) label = hint == null ? "" : hint;
    int cut = label.indexOf(" e.g.");
    if (cut > 0) label = label.substring(0, cut);
    cut = label.indexOf("  e.g.");
    if (cut > 0) label = label.substring(0, cut);
    if (pw) label = "Password";
    if (label.trim().length() > 0) {
      TextView l = new TextView(this);
      l.setText(label.trim()); l.setTextSize(12); l.setTextColor(U.DIM);
      l.setPadding(U.dp(this, 2), U.dp(this, 8), 0, U.dp(this, 2));
      root.addView(l);
      e0Label = l;
    }
    EditText e = new EditText(this);
    e.setTag(e0Label);   // the label travels with its field: hiding one hides the other
    e.setHint(hint); e.setSingleLine(true);
    e.setTextColor(Color.WHITE); e.setHintTextColor(U.DIM);
    e.setInputType(InputType.TYPE_CLASS_TEXT | (pw ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_URI));
    root.addView(e, U.lp(this, -1, -2, 0, 2));
    return e;
  }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    super.onCreate(b);
    Diag.since("appOpen", "LoginActivity");
    Img.trimAsync(this);   // same poster cache cap, applied as soon as the app opens
    Store.init(this);
    editId = getIntent().getStringExtra("edit");

    // The update gate runs here, inside a screen proven to open on his box: no new launcher, no new activity, no new
    // lifecycle. Editing or adding an account never checks.
    if (getIntent().getBooleanExtra("add", false) || editId != null) { startApp(); return; }
    showChecking();
    runGate();
  }

  // A plain screen while the check runs. It is replaced by the app, or by the blocking screen; nothing else happens.
  void showChecking() {
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setGravity(android.view.Gravity.CENTER);
    root.setBackgroundColor(U.BG);
    TextView t = new TextView(this);
    t.setText("EgyMayor Stream"); t.setTextColor(U.TXT); t.setTextSize(26); t.setGravity(android.view.Gravity.CENTER);
    root.addView(t);
    TextView c = new TextView(this);
    c.setText("Checking for updates..."); c.setTextColor(U.DIM); c.setTextSize(15); c.setGravity(android.view.Gravity.CENTER);
    c.setPadding(0, U.dp(this, 12), 0, 0);
    root.addView(c);
    setContentView(root);
  }

  boolean gateDone, gateBlocked;
  void runGate() {
    final android.os.Handler ui = new android.os.Handler(getMainLooper());
    // The clock starts first: whatever the request is doing, the app is on its way within eight seconds.
    ui.postDelayed(new Runnable() { public void run() { if (!gateDone) { gateDone = true; startApp(); } } }, 8000);
    new Thread(new Runnable() { public void run() {
      Updater.Gate g = null;
      try { g = Updater.gateCheck(LoginActivity.this); } catch (Throwable ignored) { }
      final Updater.Gate r = g;
      ui.post(new Runnable() { public void run() {
        if (gateDone) return;
        gateDone = true;
        // only a parsed, higher version from a successful check blocks; everything else opens the app
        if (r != null && r.blocked && r.required > Updater.curCode(LoginActivity.this)) showBlocked(r);
        else startApp();
      } });
    } }, "gate").start();
  }

  void showBlocked(final Updater.Gate g) {
    gateBlocked = true;
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setGravity(android.view.Gravity.CENTER);
    root.setBackgroundColor(U.BG);
    root.setPadding(U.dp(this, 48), U.dp(this, 48), U.dp(this, 48), U.dp(this, 48));
    TextView t = new TextView(this);
    t.setText("Update required"); t.setTextColor(U.TXT); t.setTextSize(30); t.setGravity(android.view.Gravity.CENTER);
    root.addView(t);
    TextView m = new TextView(this);
    m.setText("You have version " + Updater.curName(this) + " (" + Updater.curCode(this) + ").\n"
        + "Version " + (g.name.length() > 0 ? g.name + " (" + g.required + ")" : String.valueOf(g.required)) + Updater.sizeText(g.size) + " is required.\n\n"
        + "This app has to be on the latest version to keep working, so it cannot be opened until the update is installed.");
    m.setTextColor(U.DIM); m.setTextSize(17); m.setGravity(android.view.Gravity.CENTER);
    m.setPadding(0, U.dp(this, 20), 0, U.dp(this, 28));
    root.addView(m);
    Button up = U.btn(this, "Update now");
    up.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      try { Updater.download(LoginActivity.this, Updater.lastInfo); } catch (Throwable t) { }
    } });
    root.addView(up, new LinearLayout.LayoutParams(U.dp(this, 280), -2));
    Button exit = U.btn(this, "Exit");
    exit.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finishAffinity(); } });
    LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(U.dp(this, 280), -2);
    el.topMargin = U.dp(this, 12);
    root.addView(exit, el);
    setContentView(root);
    up.requestFocus();
  }

  // The gate must not be walked past.
  @Override public void onBackPressed() { if (gateBlocked) return; super.onBackPressed(); }

  // The screen the app has always opened: straight to the app when an account exists, otherwise the login form.
  void startApp() {
    // Launcher entry: go straight to the app if an account exists
    // A plain launch goes into the app whether or not an account exists: Quran needs none, and the app's own Account
    // button is the way to the add-account page. The page below is reached from there, or from an explicit add/edit.
    if (!getIntent().getBooleanExtra("add", false) && editId == null) {
      final SharedPreferences spx = Store.sp(this);
      int fails = spx.getInt("startfail", 0);
      spx.edit().putInt("startfail", fails + 1).commit();   // reset by MainActivity once it has shown its first screen
      if (fails >= 2) {
        U.dlg(new AlertDialog.Builder(this).setTitle("The app did not start properly twice")
          .setMessage("Clear the cached channel lists and try again? Your accounts, history and favorites are kept.")
          .setPositiveButton("Clear cache and retry", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            for (Account a : Store.accounts(LoginActivity.this)) Api.clearCache(LoginActivity.this, a.id);
            spx.edit().putInt("startfail", 0).apply();
            startActivity(new Intent(LoginActivity.this, MainActivity.class)); finish();
          } })
          .setNegativeButton("Try again without clearing", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            spx.edit().putInt("startfail", 0).apply(); startActivity(new Intent(LoginActivity.this, MainActivity.class)); finish();
          } }).setCancelable(false).show());
        return;
      }
      startActivity(new Intent(this, MainActivity.class));
      finish();
      return;
    }
    ScrollView sv = new ScrollView(this);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    U.overscan(root);   // TV safe area
    sv.addView(root);
    sv.setBackgroundColor(U.BG);   // the same background as the main screen, one value in the app
    // The Add account page, rebuilt from his four screenshots of Muse. One card: the app's name with "Mayor" in the
    // accent colour, one line under it, then two full-width rows that open the two lists, then the fields as outlined
    // boxes with their hint inside them, then Show password, Connect, Import accounts from file and Back.
    //
    // Muse's numbers, read out of its own showLogin and Ui: the card is radius 12 dp with 32 dp of padding; every
    // child is min(520 dp, screen - 120 dp) wide and 14 dp under the one above it; a field is 38 dp tall, 15 sp, with
    // 16/7 dp of padding and its hint in the box; a button is 38 dp tall and 14 sp bold; the primary one is 15 sp on
    // the accent fill. Nothing carries a label above it: the hint inside the box is the label.
    // The card is Muse's: a 520 dp column inside 32 dp of padding, and no wider than the screen. On a phone the
    // column is the card's own inner width, because a 360 dp screen has no 520 dp to give and a column that keeps
    // asking for it clipped every hint in the box.
    final int colW = -1;   // fills the card's inner width
    // A 5 percent safe area, never more than 48 dp: the app's TV inset is 48 dp, which is 15 percent of a 360 dp phone
    // and left the card wider than the space it had (the corners were clipped off the sides and the card read square).
    int sideIn = Math.min(U.dp(this, 48), getResources().getDisplayMetrics().widthPixels / 20);
    root.setPadding(sideIn, root.getPaddingTop(), sideIn, root.getPaddingBottom());
    int cardW = Math.min(U.dp(this, 584),
        getResources().getDisplayMetrics().widthPixels - 2 * sideIn);
    LinearLayout pageCard = new LinearLayout(this);
    pageCard.setOrientation(LinearLayout.VERTICAL);
    pageCard.setGravity(Gravity.CENTER_HORIZONTAL);
    // The card's fill goes through a state list like every other box on this page: a bare GradientDrawable set as a
    // background came out with square corners in the render harness while the same shape inside a state list came out
    // round, and Muse's card is round.
    android.graphics.drawable.StateListDrawable cardBg = new android.graphics.drawable.StateListDrawable();
    cardBg.addState(new int[]{}, pageShape(U.SURF, 0, 0));
    pageCard.setBackgroundDrawable(cardBg);
    int pp = U.dp(this, 32);
    pageCard.setPadding(pp, pp, pp, pp);
    root.setGravity(Gravity.CENTER_HORIZONTAL);
    {
      LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(cardW, -2);
      plp.gravity = Gravity.CENTER_HORIZONTAL;
      plp.topMargin = U.dp(this, 8);
      root.addView(pageCard, plp);
    }
    // Muse's hint is long enough to clip in a phone's column; the button under the field says the same thing there.
    final String passHint = cardW - 2 * pp >= U.dp(this, 420)
        ? "Password (long-press to show)" : "Password";
    TextView t = new TextView(this);
    android.text.SpannableStringBuilder pageTitle = new android.text.SpannableStringBuilder("EgyMayor Stream");
    pageTitle.setSpan(new android.text.style.ForegroundColorSpan(U.accent(this)), 3, 8, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    t.setText(pageTitle); t.setTextSize(34); t.setTextColor(U.TXT);
    t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
    pageCard.addView(t, pageLp(colW));
    TextView tsub = new TextView(this);
    tsub.setText(editId != null ? "Edit account \u2014 order and lists stay." : "Your playlist. Your box. Nothing else.");
    tsub.setTextSize(15); tsub.setTextColor(U.DIM);
    pageCard.addView(tsub, pageLp(colW));
    // The two choices are rows above the form, the way Muse shows them: what he is on, and which address the login
    // will use. Tapping either opens its list; neither is a field, so nothing has to be typed into them.
    LinearLayout loginCard = pageCard;
    // The probe still runs on this screen: both lists are built from what it measured.
    Servers.refresh(this, new Runnable() { public void run() { refreshChoosers(); } },
        new Runnable() { public void run() { refreshChoosers(); } });
    serverRow = museRow();
    serverValue = serverRow;   // the same view, under the name the rest of the app already reads
    serverRow.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openServerDialog(); } });
    pageCard.addView(serverRow, pageLp(colW));
    // The address itself lives in a field of its own that only Custom account shows: a group carries its own
    // addresses, so there is nothing to type, but his own account needs somewhere to put the host.
    server = museField("Server  e.g. host:8080", false);
    server.setVisibility(View.GONE);
    pageCard.addView(server, pageLp(colW));
    serverBtn = serverRow;
    urlBtn = museRow();
    urlValue = (TextView) urlBtn;   // the row is its own text: what it says is the choice
    urlBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openUrlDialog(); } });
    pageCard.addView(urlBtn, pageLp(colW));
    // The list follows the field: typing an address of one of the groups points it at that group, and a pin from
    // another group is dropped, because it is not an address of this one.
    server.addTextChangedListener(new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
      public void onTextChanged(CharSequence s, int a, int b, int c) { }
      public void afterTextChanged(android.text.Editable e) {
        if (serverBtn == null) return;
        Servers.Server g = Servers.forAddress(e.toString());
        if (g != urlGroup) {
          urlGroup = g;
          pinOrder = g == null ? null : orderedAddresses(g);
          if (pinned.length() > 0 && Servers.forAddress(pinned) != g) pinned = "";
        }
        updateChoosers();
      }
    });
    name = museField("Account name", false);
    pageCard.addView(name, pageLp(colW));
    user = museField("Username", false);
    pageCard.addView(user, pageLp(colW));
    pass = museField(passHint, true);
    // The hint says long-press to show, so a long press does exactly that, and the button under the field does the
    // same thing for a plain click or a remote: one behaviour, two ways in.
    pass.setOnLongClickListener(new View.OnLongClickListener() {
      public boolean onLongClick(View v) { togglePass(); return true; }
    });
    pageCard.addView(pass, pageLp(colW));
    showPass = museButton("Show password");
    showPass.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { togglePass(); } });
    pageCard.addView(showPass, pageLp(colW));
    // The error sits directly above Connect, where his eye is when he presses it.
    status = new TextView(this); status.setTextColor(U.ERR); status.setTextSize(15);
    status.setVisibility(View.GONE);
    pageCard.addView(status, pageLp(colW));
    Button go = musePrimary("Connect");
    pageCard.addView(go, pageLp(colW));
    // First run on a fresh box: bring the accounts in from an export file instead of typing them. It opens the same
    // file list the export uses, asks for the password when the file is sealed, and lands in the app when it is done.
    Button imp = museButton("Import accounts from file");
    imp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      Intent i = new Intent(LoginActivity.this, AccountsActivity.class);
      i.putExtra("import", true);
      i.putExtra("firstRun", true);
      startActivity(i);
    } });
    pageCard.addView(imp, pageLp(colW));
    Button backBtn = museButton("\u2190 Back");
    backBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
    pageCard.addView(backBtn, pageLp(colW));
    // M3U is one quiet row under the card, and the fields only appear when he opens it: Muse's page has no M3U
    // section, and this keeps his way in without lengthening the page he compares against.
    m3uRow = new TextView(this);
    m3uRow.setText("Add an M3U playlist"); m3uRow.setTextSize(13); m3uRow.setTextColor(U.DIM);
    m3uRow.setPadding(U.dp(this, 4), U.dp(this, 12), U.dp(this, 4), U.dp(this, 4));
    m3uRow.setFocusable(true); m3uRow.setFocusableInTouchMode(true);
    root.addView(m3uRow);
    m3uCard = card(root, null);
    m3uCard.setVisibility(View.GONE);
    m3u = field(m3uCard, "M3U URL", false);
    Button go2 = U.btn(this, "Add M3U URL");
    Button go3 = U.btn(this, "Pick M3U file");
    m3uCard.addView(go2, U.lp(this, -1, -2, 0, 4));
    m3uCard.addView(go3, U.lp(this, -1, -2, 0, 4));
    m3uRow.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      boolean open = m3uCard.getVisibility() == View.VISIBLE;
      m3uCard.setVisibility(open ? View.GONE : View.VISIBLE);
      if (!open) m3u.requestFocus();
    } });
    setContentView(sv);

    go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { loginXtream(); } });
    go2.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      String u = m3u.getText().toString().trim();
      if (u.length() == 0) { say("Enter an M3U URL"); return; }
      String ne = nameError(); if (ne != null) { say(ne); name.requestFocus(); return; }
      Account a = newAcct("m3u");
      a.m3u = u;
      done(a);
    } });
    go3.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      try {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT); i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, 7);
      } catch (Exception e) { say("No file picker on this device. Use the M3U URL instead."); }
    } });
    prefill();
    updateChoosers();   // the saved address and the pin are only known after prefill
  }

  // ---- the two choices, each a summary row that opens its list ------------------------------------------------
  View serverBtn, urlBtn;
  LinearLayout m3uCard;
  TextView serverRow, serverValue, urlValue, m3uRow;
  Button showPass;
  boolean passShown;

  /** A row that says what is chosen and opens the list: the same shape as the rows on the screen he showed me. */
  LinearLayout summaryRow(LinearLayout parent) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setFocusable(true); row.setFocusableInTouchMode(true);
    row.setBackgroundDrawable(U.box(this, U.SURF2));
    row.setPadding(U.dp(this, 14), U.dp(this, 11), U.dp(this, 14), U.dp(this, 11));
    TextView v = new TextView(this);
    v.setTextSize(14); v.setTextColor(U.TXT); v.setSingleLine(false); v.setEllipsize(null);
    row.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
    TextView caret = new TextView(this);
    caret.setText("\u203A"); caret.setTextSize(18); caret.setTextColor(U.DIM);
    caret.setPadding(U.dp(this, 8), 0, 0, 0);
    row.addView(caret, new LinearLayout.LayoutParams(-2, -2));
    parent.addView(row, U.lp(this, -1, -2, 0, 0));
    urlBtn = row; urlValue = v;
    return row;
  }

  boolean chooserQueued;

  /** A burst of probe answers costs one redraw of the two rows, not one each. */
  void refreshChoosers() {
    if (chooserQueued || serverBtn == null) return;
    chooserQueued = true;
    serverBtn.postDelayed(new Runnable() { public void run() {
      chooserQueued = false;
      if (!isFinishing() && !isDestroyed()) updateChoosers();
    } }, 200);
  }

  /** What the login will actually use, in one place. The password field is left EMPTY on an account being edited
   *  ("leave empty to keep the saved one"), so reading the field alone said "no password" on an account that has one:
   *  the address list then claimed no credentials, and Servers.check() refused to measure anything. The save path and
   *  the address check both read this now, so the header, the row notes and the check's own guard cannot disagree with
   *  what the login does. Typed value wins; otherwise the saved account's value while editing; otherwise nothing. */
  Account credAccount() { return editId == null ? null : Store.byId(this, editId); }
  String credUser() {
    String typed = user == null ? "" : user.getText().toString().trim();
    if (typed.length() > 0) return typed;
    Account a = credAccount();
    return a == null || a.user == null ? "" : a.user;
  }
  String credPass() {
    String typed = pass == null ? "" : pass.getText().toString();
    if (typed.length() > 0) return typed;
    Account a = credAccount();
    return a == null || a.pass == null ? "" : a.pass;
  }

  /** What the two rows say: the server he is on, and the address this login will actually use. */
  void updateChoosers() {
    if (serverBtn == null || urlBtn == null) return;
    // What the address check measures with: what he has typed here. In memory only, never written anywhere, and an
    // https account never lets a password go out over http.
    Servers.probeUser = credUser();
    Servers.probePass = credPass();
    // The group whose addresses may be asked with these credentials. Set here, beside the credentials themselves, so
    // the two can never be out of step.
    Servers.probeGroup = urlGroup != null ? urlGroup : Servers.forAddress(server.getText().toString().trim());
    Servers.probeHttpsOnly = server.getText().toString().trim().toLowerCase(java.util.Locale.US).startsWith("https:");
    // A pass as soon as there is something to check with, and a fresh one when what is checked with changes.
    Servers.maybeReprobe(this, Servers.probeUser, Servers.probePass, server.getText().toString().trim());
    Servers.Server srv = urlGroup != null ? urlGroup : Servers.forAddress(server.getText().toString());
    if (srv == null) srv = Servers.forAccountName(name.getText().toString());
    // A fresh page starts on the first server of the list, the way the screen he showed me does: the row is never
    // empty, and Connect has somewhere to go without a detour through the picker.
    if (srv == null && editId == null && !customChosen && server.getText().toString().trim().length() == 0) {
      synchronized (Servers.list) { if (!Servers.list.isEmpty()) srv = Servers.list.get(0); }
      if (srv != null) {
        String use = Servers.best(srv) != null ? Servers.best(srv) : (srv.addrs.isEmpty() ? "" : srv.addrs.get(0));
        if (use.length() > 0) { server.setText(use); chosenUrl = use; }
        pinOrder = orderedAddresses(srv);
      }
    }
    urlGroup = srv;
    String where = server.getText().toString().trim();
    String host = where.length() > 0 ? Servers.mask(where) : "";
    // The server field holds the address itself, so nothing writes a label into it; the address row says what the
    // login will use.
    String bestUrl = srv == null ? null : Servers.best(srv);
    Servers.Addr ba = bestUrl == null ? null : Servers.results.get(bestUrl);
    // An address that has not been probed shows no time: "not checked yet" is honest, a number would not be.
    boolean canMeasure = Servers.probeUser.length() > 0 && Servers.probePass.length() > 0;
    // Muse's row carries the choice and nothing else: the measured time lives in the list, where every address has
    // one, and a page that claimed a time for the automatic choice read as if it had picked one.
    if (pinned.length() > 0) urlValue.setText("Connected URL: " + hostOnly(pinned));
    else urlValue.setText("Connected URL: Fastest (auto)");
    urlValue.setTextColor(U.TXT);
    // The server row says which group he is on, its masked host and how many other addresses it carries: Muse's line.
    if (serverRow != null) {
      if (srv == null) serverRow.setText("Server: Custom account");
      else {
        int others = srv.addrs.size() - 1;
        String hostTxt = hostOnly(where);
        String line = "Server: " + srv.name + (hostTxt.length() > 0 ? " " + hostTxt : "");
        if (others > 0) line += " +" + others + "\u00A0more";
        serverRow.setText(line);
      }
    }
  }

  /** A dialog button in his own casing: "Back", not "BACK". */
  void plainCaps(android.app.AlertDialog d) {
    try {
      android.widget.Button b = d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE);
      if (b != null) { b.setAllCaps(false); b.setTextSize(14); b.setTextColor(U.TXT); }
    } catch (Throwable ignored) { }
  }

  /**
   * One address row of the Change connected URL list, to the layout he picked: a fixed number column, the masked
   * address, the reason it is the one in use as a second line, and the measurement on the right. The number column and
   * the dot column are fixed width whether or not they carry anything, so every address starts on the same x.
   */
  LinearLayout addressRow(int number, String address, String note, String reason, boolean inUse, android.view.View.OnClickListener act) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setFocusable(true); row.setFocusableInTouchMode(true);
    row.setBackgroundDrawable(U.box(this, U.SURF2));
    row.setPadding(U.dp(this, 14), U.dp(this, 10), U.dp(this, 14), U.dp(this, 10));
    TextView num = new TextView(this);
    num.setText(String.valueOf(number));
    num.setTextSize(11); num.setTextColor(U.DIM);
    num.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
    num.setPadding(0, 0, U.dp(this, 8), 0);
    row.addView(num, new LinearLayout.LayoutParams(U.dp(this, 24), -2));
    // the same filled dot the chosen account row carries, in the accent; invisible rather than gone so the addresses
    // below it keep the same left edge
    TextView dot = new TextView(this);
    dot.setText("\u25CF");
    dot.setTextSize(11); dot.setTextColor(U.accent(this));
    dot.setPadding(0, 0, U.dp(this, 6), 0);
    dot.setVisibility(inUse ? View.VISIBLE : View.INVISIBLE);
    row.addView(dot, new LinearLayout.LayoutParams(U.dp(this, 16), -2));
    LinearLayout left = new LinearLayout(this);
    left.setOrientation(LinearLayout.VERTICAL);
    TextView a = new TextView(this);
    a.setText(address);
    a.setTextSize(14); a.setTextColor(inUse ? U.accent(this) : U.TXT);
    a.setSingleLine(false); a.setEllipsize(null);
    left.addView(a);
    if (reason != null && reason.length() > 0) {
      TextView b = new TextView(this);
      b.setText(reason); b.setTextSize(11); b.setTextColor(U.DIM);
      b.setSingleLine(false); b.setEllipsize(null);
      left.addView(b);
    }
    row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
    if (note != null && note.length() > 0) {
      TextView n = new TextView(this);
      n.setText(note); n.setTextSize(11); n.setTextColor(U.DIM);
      n.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
      n.setPadding(U.dp(this, 10), 0, 0, 0);
      row.addView(n, new LinearLayout.LayoutParams(-2, -2));
    }
    row.setOnClickListener(act);
    return row;
  }

  /** One row inside a dialog: a title, an optional second line, an optional note on the right, a tick when chosen. */
  LinearLayout dialogRow(String title, String sub, String note, boolean chosen, android.view.View.OnClickListener act) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setFocusable(true); row.setFocusableInTouchMode(true);
    row.setBackgroundDrawable(U.box(this, U.SURF2));
    row.setPadding(U.dp(this, 14), U.dp(this, 10), U.dp(this, 14), U.dp(this, 10));
    LinearLayout left = new LinearLayout(this);
    left.setOrientation(LinearLayout.VERTICAL);
    TextView a = new TextView(this);
    a.setText((chosen ? "\u25CF " : "") + title);
    a.setTextSize(14); a.setTextColor(chosen ? U.accent(this) : U.TXT);
    a.setSingleLine(false); a.setEllipsize(null);
    left.addView(a);
    if (sub != null && sub.length() > 0) {
      TextView b = new TextView(this);
      b.setText(sub); b.setTextSize(11); b.setTextColor(U.DIM);
      b.setSingleLine(false); b.setEllipsize(null);
      left.addView(b);
    }
    row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
    if (note != null && note.length() > 0) {
      TextView n = new TextView(this);
      // No setSingleLine here: a single-line TextView drew no text at all in the render while reporting a real width,
      // visible and opaque, so the measurement on the right of this row was invisible. A note this short never needs
      // a single-line transformation; it wraps if it ever has to.
      n.setText(note); n.setTextSize(11); n.setTextColor(U.DIM);
      n.setPadding(U.dp(this, 10), 0, 0, 0);
      row.addView(n, new LinearLayout.LayoutParams(-2, -2));
    }
    row.setOnClickListener(act);
    return row;
  }

  /** The server list: Custom first, then every group with its masked host and how many other addresses it has. */
  void openServerDialog() {
    final android.app.AlertDialog[] hold = new android.app.AlertDialog[1];
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(U.dp(this, 6), U.dp(this, 6), U.dp(this, 6), U.dp(this, 6));
    box.addView(dialogRow("Custom account", "Type the address yourself", null, server.getText().toString().trim().length() == 0 && urlGroup == null,
        new android.view.View.OnClickListener() { public void onClick(View v) {
          customChosen = true;
          server.setText(""); chosenUrl = ""; pinned = ""; urlGroup = null; pinOrder = null;
          server.setVisibility(View.VISIBLE);
          updateChoosers(); server.requestFocus();
          if (hold[0] != null) hold[0].dismiss();
        } }));
    java.util.List<Servers.Server> rows;
    synchronized (Servers.list) { rows = new java.util.ArrayList<>(Servers.list); }
    for (final Servers.Server srv : rows) {
      String use = Servers.best(srv) != null ? Servers.best(srv) : (srv.addrs.isEmpty() ? "" : srv.addrs.get(0));
      int others = srv.addrs.size() - 1;
      String line = Servers.mask(use) + (others > 0 ? " +" + others + "\u00A0more" : "");
      box.addView(dialogRow(srv.name, line, stateText(srv, use), use.length() > 0 && use.equals(server.getText().toString()),
          new android.view.View.OnClickListener() { public void onClick(View v) {
            String pick = Servers.best(srv) != null ? Servers.best(srv) : (srv.addrs.isEmpty() ? "" : srv.addrs.get(0));
            customChosen = false;
            server.setText(pick); chosenUrl = pick; pinned = "";
            server.setVisibility(View.GONE);
            urlGroup = srv; pinOrder = orderedAddresses(srv);
            updateChoosers();
            if (hold[0] != null) hold[0].dismiss();
          } }));
    }
    ScrollView sc = new ScrollView(this);
    sc.addView(box);
    android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
        .setTitle("Select server").setView(sc).create();
    hold[0] = d;
    d.show();
    plainCaps(d);
  }

  /**
   * The address list, the way the other app does it and he asked for it: one list, no headings.
   *
   * Row one is "Fastest URL (auto)" with the dot on it when nothing is pinned. Then every address of the group as
   * "<n>. <masked host>", with " · 0.54 s" once it answered and " · failed" once it did not, and nothing at all until
   * its own answer lands. The list re-sorts itself as answers arrive: fastest first, everything without an answer after
   * them in the file's own order, and the selection and the scroll position are held while it does.
   *
   * Opening the list runs a pass (Servers.passOnOpen: never on top of a running one, never again within a minute), and
   * the rows are the progress: no separate counter, no Check now row, no Back button. Picking a row pins it and closes.
   *
   * Our own rules on top: hosts masked, no credentials over http, nothing sent outside the account's group, and when
   * there is nothing to check with the list says so in place instead of leaving him guessing.
   */
  void openUrlDialog() {
    Servers.Server srv = urlGroup != null ? urlGroup : Servers.forAddress(server.getText().toString());
    if (srv == null) srv = Servers.forAccountName(name.getText().toString());
    final Servers.Server group = srv;
    final android.app.AlertDialog[] hold = new android.app.AlertDialog[1];
    final LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(U.dp(this, 6), U.dp(this, 6), U.dp(this, 6), U.dp(this, 6));
    Servers.passOnOpen(this);
    fillAddressList(box, group, hold);
    ScrollView sc = new ScrollView(this);
    sc.addView(box);
    final ScrollView scroll = sc;
    android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
        .setTitle("Change connected URL").setView(sc).create();
    hold[0] = d;
    d.show();
    plainCaps(d);
    // Each answer lands in the list as it comes in: the rows are rebuilt where they are, and the scroll stays put.
    // The rebuild only happens when a result actually changed - rebuilding every 700 ms regardless replaced the rows
    // under his finger while he was reading them, and a press on a row that is replaced mid-press is a lost press.
    final String[] lastSig = {signature(group)};
    final Runnable[] tick = new Runnable[1];
    tick[0] = new Runnable() { public void run() {
      if (hold[0] == null || !hold[0].isShowing()) return;
      String sig = signature(group);
      if (!sig.equals(lastSig[0])) {
        lastSig[0] = sig;
        int keep = scroll.getScrollY();
        box.removeAllViews();
        fillAddressList(box, group, hold);
        scroll.scrollTo(0, keep);
      }
      box.postDelayed(tick[0], 700);
    } };
    box.postDelayed(tick[0], 700);
    // Measured when the list opens, the same way the switch-account rows are: one request per address, all of them at
    // once, on their own threads, and nothing waits for them. Where the account has a username and password the login
    // pass is the measurement and these are not started, because a one-connection panel reads a second connection as
    // a fault. The row shows a dash until its own answer lands.
    // Credentials no longer suppress the probes. They used to, on the theory that the login pass measures instead -
    // but the pass is skipped when one ran in the last minute, so a list opened right after it started no probes at
    // all and every row said "not measured". The probes are held only while a pass is actually running.
    if (group != null && !Servers.passRunning) {
      final android.os.Handler hd = new android.os.Handler(getMainLooper());
      long now = System.currentTimeMillis();
      for (final String u : new java.util.ArrayList<>(group.addrs)) {
        Servers.Addr a = Servers.results.get(u);
        if (a != null && now - a.checkedAt < 60000L) continue;   // the last measurement stays while a fresh one runs
        if (Servers.probeBlocked(u)) { probeStart.put(u, now); continue; }   // blocked: the row says so, not a dash
        probeStart.put(u, now);
        Servers.probeForDisplay(u, hd, new Runnable() { public void run() { box.post(tick[0]); } });
      }
    }
  }

  /** What the list currently knows about this group's addresses: a change here is what makes the rows worth rebuilding. */
  static String signature(Servers.Server group) {
    if (group == null) return "";
    StringBuilder b = new StringBuilder();
    for (String u : group.addrs) {
      Servers.Addr a = Servers.results.get(u);
      b.append(u).append('=').append(a == null ? "-" : a.state + "/" + a.alive + "/" + a.ms + "/" + a.checkedAt).append(';');
    }
    return b.toString();
  }

  /** The whole list, rebuilt from what is known right now. */
  void fillAddressList(LinearLayout box, final Servers.Server group, final android.app.AlertDialog[] hold) {
    if (Servers.probeUser.length() == 0 || Servers.probePass.length() == 0) {
      // Nothing to check with: said here, in the list, where he is looking.
      TextView n = new TextView(this);
      n.setText("No username and password yet: these times are the host answering, not a login.");
      n.setTextColor(U.DIM); n.setTextSize(11);
      n.setPadding(U.dp(this, 14), U.dp(this, 4), U.dp(this, 10), U.dp(this, 8));
      box.addView(n);
    }
    String bestUrl = group == null ? null : Servers.best(group);
    Servers.Addr ba = bestUrl == null ? null : Servers.results.get(bestUrl);
    String autoNote = (ba != null && ba.login && ba.alive && ba.ms > 0) ? Servers.msText(ba.ms) : "";
    box.addView(dialogRow("Fastest URL (auto)", group == null ? "No server list for this account" : "quickest that answers", autoNote,
        pinned.length() == 0, new android.view.View.OnClickListener() { public void onClick(View v) {
          pinned = "";
          if (group != null) { String pick = Servers.best(group); if (pick != null) server.setText(pick); }
          updateChoosers();
          if (hold[0] != null) hold[0].dismiss();
        } }));
    if (group == null) return;
    // fastest first, then everything without an answer in the file's own order
    java.util.List<String> order = new java.util.ArrayList<>(group.addrs);
    java.util.Collections.sort(order, new java.util.Comparator<String>() {
      public int compare(String x, String y) { return Servers.compareAddrs(Servers.results.get(x), Servers.results.get(y)); }
    });
    boolean canMeasure = Servers.probeUser.length() > 0 && Servers.probePass.length() > 0;
    for (int i = 0; i < order.size(); i++) {
      final String u = order.get(i);
      Servers.Addr a = Servers.results.get(u);
      boolean answered = a != null && a.portal() && a.alive;
      boolean tried = a != null && a.state != Servers.UNKNOWN;
      // A time where one was measured, and the reason where one was not: "failed" on its own told him nothing about
      // whether the server was down, refused him, or was not an Xtream panel at all. A host that answers but is not a
      // panel still answered, so it keeps its time and says what it is. Until the first answer the row shows a dash,
      // so an empty slot never reads as a measured zero.
      // A host that answered has answered: its time is the measurement, and this list does not judge whether it is
      // an Xtream panel from a credential-free request to the root - a 403 or a 404 there proves nothing either way.
      Long startedAt = probeStart.get(u);
      boolean waiting = startedAt != null && System.currentTimeMillis() - startedAt < PROBE_SHOW_MS;
      // Only a proven login is ever shown as a time. An address that answered and refused the login is "failed"; with no
      // credentials on the account nothing is measured at all and the row says so, with no time beside it.
      String note = !canMeasure ? "not checked, no login yet"
          : a != null && a.login && a.alive && a.state != Servers.NOT_PORTAL && a.ms > 0 ? Servers.msText(a.ms)
          : tried ? "failed"
          : waiting ? "measuring..."
          : startedAt != null ? "failed"
          : "not measured";
      // The address this login is actually on, in words, so the dot is not the only signal.
      String here = server.getText().toString().trim();
      // "in use" is a fact about the row, not a measurement, so it never carries the dash with it: a row that is in
      // use and not yet measured says "in use", not "\u2014 \u00B7 in use".
      // A row that is in use says so on its own when there is no measurement yet: "not measured \u00B7 in use" reads
      // like two problems, and the one that matters is that it is the address he is on.
      // Why this address is the one in use: pinned by him, or the quickest that lets him in. It rides on the row as
      // its second line, under the address, not in the measurement slot on the right.
      boolean inUse = u.equals(here) || (pinned.length() > 0 && u.equals(pinned));
      String reason = inUse ? (pinned.length() > 0 ? "pinned by you" : "quickest that lets you in") : "";
      boolean chosen = u.equals(pinned);
      box.addView(addressRow(i + 1, Servers.mask(u), note, reason, inUse,
          new android.view.View.OnClickListener() { public void onClick(View v) {
            pinned = u; server.setText(u);
            if (urlGroup == null) urlGroup = Servers.forAddress(u);
            updateChoosers();
            if (hold[0] != null) hold[0].dismiss();
          } }));
    }
    // A fresh measurement on demand: the list is rebuilt as answers arrive, so this shows the new times in place.
    box.addView(dialogRow("Test these again", "measure every address now", "", false,
        new android.view.View.OnClickListener() { public void onClick(View v) {
          Servers.results.clear();
          Servers.passAgain(LoginActivity.this);
        } }));
  }

  // ---- the server list -------------------------------------------------------------------------------------------
  // The servers the app offers, from the small document next to the update manifest. Picking one fills the server
  // field and hands him the username; Custom leaves it empty for his own portal. Nothing is fetched from a server he
  // did not pick.
  LinearLayout serverBox;
  String chosenUrl = "";   // the address of the row he picked: it keeps showing the whole address
  // True once he has picked Custom account on this page. The fresh-page default further down fills the address field
  // with the first server's address so a new page is never empty; after he has asked for a Custom account that default
  // must not run, or the field he is about to type his own address into opens holding somebody else's address.
  boolean customChosen;
  // When each address's probe started, so a row can end in a time or in "no answer after N s" and never in a dash
  // that never changes.
  final java.util.Map<String, Long> probeStart = new java.util.HashMap<>();
  static final long PROBE_SHOW_MS = 8000;   // the probe's own deadline: past it there is no answer to wait for
  final java.util.Map<String, String> probeText = new java.util.HashMap<>();
  final java.util.Map<String, Boolean> probeOk = new java.util.HashMap<>();
  final java.util.Map<String, String> noteText = new java.util.HashMap<>();

  // One card: a rounded surface that holds a group of rows, so a phone shows a few blocks instead of one long
  // column. A row inside a card keeps a lighter fill of its own, so a pressable row still reads as a row.
  LinearLayout card(LinearLayout root, String heading) {
    if (heading != null && heading.length() > 0) {
      TextView h = new TextView(this);
      h.setText(heading); h.setTextColor(Color.LTGRAY); h.setTextSize(15);
      h.setPadding(U.dp(this, 2), U.dp(this, 12), 0, U.dp(this, 5));
      root.addView(h);
    }
    LinearLayout c = new LinearLayout(this);
    c.setOrientation(LinearLayout.VERTICAL);
    c.setBackgroundDrawable(U.box(this, U.SURF));
    c.setPadding(U.dp(this, 10), U.dp(this, 10), U.dp(this, 10), U.dp(this, 10));
    root.addView(c, U.lp(this, -1, -2, 0, 2));
    return c;
  }

  /** The row's second line: the host it would use, masked, and how many other addresses its group carries. */
  static String rowLine(Servers.Server s, String url) {
    String masked = Servers.mask(url);
    int others = s == null ? 0 : s.addrs.size() - 1;
    if (others <= 0) return masked;
    String more = "+" + others + "\u00A0more";   // one piece: a phone may wrap before it, never inside it
    return masked.length() == 0 ? more : masked + " " + more;
  }

  void buildServerList(LinearLayout root) {
    LinearLayout card = card(root, "Choose your server");
    serverBox = new LinearLayout(this);
    serverBox.setOrientation(LinearLayout.VERTICAL);
    card.addView(serverBox, U.lp(this, -1, -2, 0, 0));
    fillServerRows();
    Servers.refresh(this, new Runnable() { public void run() { refreshRows(); } },
        new Runnable() { public void run() { refreshRows(); } });
  }

  // Every probe answer used to tear the whole list down and build it again, which on a hundred addresses meant a
  // hundred rebuilds of a list that now wraps its addresses onto extra lines. The rows are built once and their text
  // is updated where they stand; the updates are also gathered, so a burst of answers costs one pass, not one each.
  final java.util.Map<String, TextView> rowStates = new java.util.HashMap<>();
  final java.util.Map<String, TextView> rowSubs = new java.util.HashMap<>();
  final java.util.Map<String, View> rowViews = new java.util.HashMap<>();
  boolean updateQueued;
  int rowRebuilds, rowUpdates;   // counted so a test can prove the list is not rebuilt on every answer

  void refreshRows() {
    if (updateQueued) return;
    updateQueued = true;
    if (serverBox == null) { updateQueued = false; return; }
    serverBox.postDelayed(new Runnable() { public void run() {
      updateQueued = false;
      if (!isFinishing() && !isDestroyed()) updateServerRows();
    } }, 200);
  }

  void updateServerRows() {
    if (serverBox == null) return;
    java.util.List<Servers.Server> rows;
    synchronized (Servers.list) { rows = new java.util.ArrayList<>(Servers.list); }
    if (rows.size() + 1 != serverBox.getChildCount()) { fillServerRows(); return; }   // the list itself changed
    for (Servers.Server s : rows) {
      TextView state = rowStates.get(s.name), sub = rowSubs.get(s.name);
      if (state == null || sub == null) { fillServerRows(); return; }
      String url = Servers.best(s) != null ? Servers.best(s) : (Servers.visibleCount(s) == 0 ? "" : Servers.visible(s).get(0));
      View rowView = rowViews.get(s.name);
      sub.setText(rowView != null && rowView.isFocused() ? url : rowLine(s, url));
      state.setText(stateText(s, url));
      state.setTextColor(stateColor(s, url));
    }
    rowUpdates++;
  }

  String stateText(Servers.Server server, String url) {
    // No credentials, no verdict: the row says nothing rather than carrying an old number.
    if (Servers.probeUser.length() == 0 || Servers.probePass.length() == 0) return "";
    int alive = Servers.aliveCount(server);
    int total = server.addrs.size();
    String count = total > 0 ? (alive + " of " + total) : "";
    Servers.Addr cur = url.length() > 0 ? Servers.results.get(url) : null;
    if (cur == null || cur.state == Servers.UNKNOWN) return count.length() > 0 ? count + " · checking" : "checking";
    if (cur.portal() && cur.alive) return count + " · " + cur.ms + " ms";
    if (cur.portal()) return count + " · offline";
    return count + " · not a portal";
  }

  int stateColor(Servers.Server server, String url) {
    Servers.Addr cur = url.length() > 0 ? Servers.results.get(url) : null;
    if (cur == null || cur.state == Servers.UNKNOWN) return U.DIM;
    if (cur.portal() && cur.alive) return U.accent(this);
    return Color.rgb(220, 120, 120);
  }

  void fillServerRows() {
    if (serverBox == null) return;
    rowStates.clear(); rowSubs.clear(); rowViews.clear();
    rowRebuilds++;
    serverBox.removeAllViews();
    java.util.List<Servers.Server> rows;
    synchronized (Servers.list) { rows = new java.util.ArrayList<>(Servers.list); }
    for (final Servers.Server s : rows) serverBox.addView(serverRow(s, null));
    serverBox.addView(serverRow(null, "Any other server: type its address below"));
  }

  // One row per server: its name in full, the address in use under it (the whole address while the row has focus),
  // how many of its addresses are alive, and whether it answers right now. One line per server, never one per address.
  View serverRow(final Servers.Server server, final String customNote) {
    final boolean custom = server == null;
    final String url = custom ? "" : (Servers.best(server) != null ? Servers.best(server) : (Servers.visibleCount(server) == 0 ? "" : Servers.visible(server).get(0)));
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setFocusable(true);
    // he points at the box with a mouse and an air pointer as well as the remote, so a row must take focus in touch
    // mode too, which is also what reveals the whole address
    row.setFocusableInTouchMode(true);
    row.setBackgroundDrawable(U.box(this, U.SURF2));
    row.setPadding(U.dp(this, 14), U.dp(this, 8), U.dp(this, 14), U.dp(this, 8));
    LinearLayout left = new LinearLayout(this);
    left.setOrientation(LinearLayout.VERTICAL);
    // The row title is the server's short code and nothing else: "H", "X", "MH", "N", "O", "U". No full name beside it.
    final TextView title = new TextView(this);
    title.setText(custom ? "Custom" : server.name);
    title.setTextSize(16); title.setTextColor(U.TXT); title.setSingleLine(true);
    final TextView sub = new TextView(this);
    sub.setTextSize(11); sub.setTextColor(U.DIM);
    // The address exactly as the list stores it, the whole thing, wrapping onto a second line rather than being
    // shortened or cut off at the edge of the screen.
    sub.setSingleLine(false);
    sub.setEllipsize(null);
    final String full = custom ? "" : url;
    final String shown = custom ? (customNote == null ? "" : customNote) : rowLine(server, url);
    sub.setText(shown);
    sub.setTag(full);
    if (chosenUrl.equals(full) && full.length() > 0) sub.setTextColor(U.TXT);
    LinearLayout head = new LinearLayout(this);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(title, new LinearLayout.LayoutParams(-2, -2));
    left.addView(head); left.addView(sub);
    row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
    final TextView state = new TextView(this);
    state.setTextSize(12); state.setSingleLine(true); state.setPadding(U.dp(this, 12), 0, 0, 0);
    if (!custom) {
      // Every address in the list is probed, not only the one in use, so the count is every address actually tried.
      state.setText(stateText(server, url));
      state.setTextColor(stateColor(server, url));
      rowStates.put(server.name, state);
      rowSubs.put(server.name, sub);
      rowViews.put(server.name, row);
    }
    row.addView(state, new LinearLayout.LayoutParams(-2, -2));
    row.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View v, boolean has) {
      if (custom) return;
      title.setTextColor(has ? U.accent(LoginActivity.this) : U.TXT);
      // the whole address while the row has focus: that is where he checks what he is about to use, and the mask
      // is only there to keep six rows readable at once
      sub.setText(has ? full : rowLine(server, url));
    } });
    row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      if (custom) { customChosen = true; LoginActivity.this.server.setText(""); chosenUrl = ""; say(""); LoginActivity.this.server.requestFocus(); return; }
      String use = Servers.best(server);
      if (use == null) use = Servers.visibleCount(server) == 0 ? "" : Servers.visible(server).get(0);
      customChosen = false;
      LoginActivity.this.server.setText(use);
      chosenUrl = use;
      say(Servers.aliveCount(server) == 0 ? "This server is not answering right now. Its saved login still works if it comes back." : "");
      user.requestFocus();
    } });
    return row;
  }

  String editId;
  // The address he picked for this account, empty for Automatic. It is written to the account when the form is saved.
  String pinned = "";
  LinearLayout urlCard, urlHead, pinBox;
  TextView urlLabel;   // the card's own heading, so it hides with the card when there is nothing to choose
  TextView urlSummary, urlToggle;
  boolean urlOpen;
  Servers.Server urlGroup;   // the group the server field points at, so the list follows what he picks or types

  /**
   * The addresses of this account's server, each with the time the launch probe measured, and Automatic at the top.
   * Picking one pins the account to it until he changes it again; Automatic is the quickest address that answered.
   * Only that server's own addresses are offered, and the whole address is printed here, where he is choosing.
   */
  void buildPinList(LinearLayout root) {
    urlLabel = new TextView(this);
    urlLabel.setText("Connected URL"); urlLabel.setTextColor(Color.LTGRAY); urlLabel.setTextSize(15);
    urlLabel.setPadding(U.dp(this, 2), U.dp(this, 12), 0, U.dp(this, 5));
    root.addView(urlLabel);
    urlCard = card(root, null);
    urlHead = new LinearLayout(this);
    urlHead.setOrientation(LinearLayout.HORIZONTAL);
    urlHead.setFocusable(true);
    urlHead.setBackgroundDrawable(U.box(this, U.SURF2));
    urlHead.setPadding(U.dp(this, 14), U.dp(this, 9), U.dp(this, 14), U.dp(this, 9));
    urlSummary = new TextView(this);
    urlSummary.setTextSize(13); urlSummary.setTextColor(U.TXT);
    urlSummary.setSingleLine(false); urlSummary.setEllipsize(null);
    urlHead.addView(urlSummary, new LinearLayout.LayoutParams(0, -2, 1));
    urlToggle = new TextView(this);
    urlToggle.setTextSize(12); urlToggle.setTextColor(U.DIM); urlToggle.setSingleLine(true);
    urlToggle.setPadding(U.dp(this, 10), 0, 0, 0);
    urlHead.addView(urlToggle, new LinearLayout.LayoutParams(-2, -2));
    urlHead.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { urlOpen = !urlOpen; fillPinRows(); } });
    urlCard.addView(urlHead, U.lp(this, -1, -2, 0, 0));
    pinBox = new LinearLayout(this);
    pinBox.setOrientation(LinearLayout.VERTICAL);
    urlCard.addView(pinBox, U.lp(this, -1, -2, 0, 0));
    // The order is fixed when the screen opens: fastest that answered first, then the ones that have not answered,
    // under a divider. A result that lands while he is looking updates the time beside an address; it never moves
    // the row out from under his thumb. Reopening the screen sorts again.
    urlGroup = Servers.forAddress(server.getText().toString());
    if (urlGroup == null) urlGroup = Servers.forAccountName(name.getText().toString());
    pinOrder = orderedAddresses(urlGroup);
    fillPinRows();
  }

  java.util.List<String> pinOrder;

  /** That server's addresses in the order the screen shows them: quickest first, then what could not be judged. */
  static java.util.List<String> orderedAddresses(Servers.Server srv) {
    java.util.List<String> answered = new java.util.ArrayList<>(), rest = new java.util.ArrayList<>();
    if (srv != null) for (String u : srv.addrs) {
      Servers.Addr a = Servers.results.get(u);
      if (a != null && a.portal() && a.alive) answered.add(u); else rest.add(u);
    }
    java.util.Collections.sort(answered, new java.util.Comparator<String>() {
      public int compare(String x, String y) {
        Servers.Addr a = Servers.results.get(x), b = Servers.results.get(y);
        long mx = a == null ? Long.MAX_VALUE : a.ms, my = b == null ? Long.MAX_VALUE : b.ms;
        return Long.compare(mx, my);
      }
    });
    answered.addAll(rest);
    return answered;
  }

  /** A measured time in seconds, the way he reads it: 0.24 s, 1.85 s. */
  static String seconds(long ms) { return String.format(java.util.Locale.US, "%.2f s", ms / 1000f); }

  void fillPinRows() {
    if (pinBox == null || urlSummary == null) return;
    Servers.Server srv = urlGroup;
    String bestUrl = srv == null ? null : Servers.best(srv);
    Servers.Addr ba = bestUrl == null ? null : Servers.results.get(bestUrl);
    // The summary says what the login will actually go out on: the address he pinned, whole, or the quickest one
    // that answered with the time the probe measured. "Fastest (auto)" on its own does not say what that is.
    String line;
    if (pinned.length() > 0) line = pinned;
    else if (ba != null && ba.portal() && ba.alive) line = "Fastest (auto)\u00A0·\u00A0" + seconds(ba.ms).replace(" ", "\u00A0");
    else line = "Fastest (auto)";
    urlSummary.setText(line);
    urlToggle.setText(urlOpen ? "Hide" : "Change");
    // nothing chosen and nothing to choose from: the heading goes with the card, so the screen does not show an
    // empty "Connected URL" block above the next section
    int urlVis = srv == null && editId == null ? View.GONE : View.VISIBLE;
    urlCard.setVisibility(urlVis);
    if (urlLabel != null) urlLabel.setVisibility(urlVis);
    pinBox.removeAllViews();
    pinBox.setVisibility(urlOpen ? View.VISIBLE : View.GONE);
    if (!urlOpen) return;
    if (srv == null || pinOrder == null || pinOrder.isEmpty()) {
      TextView t = new TextView(this);
      t.setText("No server list for this account: it uses the address saved with it.");
      t.setTextColor(U.DIM); t.setTextSize(12);
      pinBox.addView(t);
      return;
    }
    pinBox.addView(pinRow("", "Automatic", bestUrl == null ? "" : "quickest that answers"));
    boolean dividerDrawn = false;
    for (String u : pinOrder) {
      Servers.Addr a = Servers.results.get(u);
      boolean good = a != null && a.portal() && a.alive;
      if (!good && !dividerDrawn) {
        TextView d = new TextView(this);
        d.setText("Not answering"); d.setTextColor(U.DIM); d.setTextSize(11);
        d.setPadding(U.dp(this, 14), U.dp(this, 10), U.dp(this, 10), U.dp(this, 2));
        pinBox.addView(d);
        dividerDrawn = true;
      }
      String note = a == null || a.state == Servers.UNKNOWN ? "not checked yet" : (a.portal() ? seconds(a.ms) : "not a portal");
      pinBox.addView(pinRow(u, u, note));
    }
  }

  View pinRow(final String url, String label, String note) {
    final boolean chosen = url.equals(pinned);
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setFocusable(true);
    // he points at the box with a mouse and an air pointer as well as the remote, so a row must take focus in touch
    // mode too, which is also what reveals the whole address
    row.setFocusableInTouchMode(true);
    row.setBackgroundDrawable(U.box(this, U.SURF2));
    row.setPadding(U.dp(this, 14), U.dp(this, 8), U.dp(this, 14), U.dp(this, 8));
    TextView left = new TextView(this);
    left.setText((chosen ? "\u25CF " : "") + label);
    left.setTextSize(14); left.setTextColor(chosen ? U.accent(this) : U.TXT);
    left.setSingleLine(false); left.setEllipsize(null);
    TextView right = new TextView(this);
    right.setText(note); right.setTextSize(11); right.setTextColor(U.DIM); right.setSingleLine(true);
    right.setPadding(U.dp(this, 12), 0, 0, 0);
    row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
    row.addView(right, new LinearLayout.LayoutParams(-2, -2));
    row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
      pinned = url;
      if (url.length() > 0) LoginActivity.this.server.setText(url);
      fillPinRows();
    } });
    return row;
  }

  void prefill() {
    if (editId == null) return;
    Account a = Store.byId(this, editId);
    if (a == null) { editId = null; return; }
    name.setText(U.s(a.name)); server.setText(U.s(a.server)); user.setText(U.s(a.user)); pass.setHint("Password (leave empty to keep the saved one)");
    pinned = a.pin == null ? "" : a.pin;
    if (a.mode.equals("m3u") && !a.m3u.equals("local")) m3u.setText(U.s(a.m3u));
  }

  // the name is required and unique: case and surrounding spaces do not count, and the account being edited
  // does not count against itself. Returns the message to show, or null when the name is fine.
  String nameError() {
    String n = name.getText().toString().trim();
    if (n.length() == 0) return "Enter an account name";
    if (Store.nameTaken(this, n, editId)) return "That name is already used. Pick another one.";
    return null;
  }

  Account newAcct(String mode) {
    Account a = new Account();
    a.id = "a" + System.currentTimeMillis();
    a.mode = mode;
    a.name = name.getText().toString().trim();
    // The group is the server this account belongs to and it never changes; the name is what the list prints. A second
    // account on the same server is numbered here (U, U2, U3), so two identical names never appear, and numbering the
    // name cannot detach the account from its server's addresses.
    // The group is the server this account belongs to. When he picked one from the list, that is the group, whatever
    // he typed in the name field; a name he did not type is never invented for him.
    Servers.Server picked = urlGroup != null ? urlGroup : Servers.forAddress(server.getText().toString());
    a.group = picked != null ? picked.name : a.name;
    if (a.name.length() == 0) a.name = a.group;
    if (editId == null) a.name = Store.uniqueName(this, a.name);
    return a;
  }

  void done(Account a) {
    if (editId != null) {
      Account old = Store.byId(this, editId);
      a.id = editId;
      // The group is the account's identity and an edit never changes it: a renamed account keeps belonging to the
      // server it was added on. An account saved before 1.1.108 has no group stored, and its old NAME was the only link
      // to its server, so the group is taken from the old name and stored at save time. Without that, renaming a
      // legacy account would detach it from its addresses and its history.
      if (old != null) {
        if (old.group != null && old.group.length() > 0) a.group = old.group;
        else a.group = old.name == null ? "" : old.name;
      }
      java.util.List<Account> l = Store.accounts(this);
      for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(editId)) { l.set(i, a); break; }
      Store.saveAccounts(this, l);
      Store.setActive(this, a.id);
      // the cached channel lists only go when the account now points somewhere else; renaming used to wipe them
      if (old != null && (!old.server.equals(a.server) || !old.user.equals(a.user) || !old.m3u.equals(a.m3u) || !old.mode.equals(a.mode))) Api.clearCache(this, a.id);
    }
    else Store.addAccount(this, a);
    if (!getIntent().getBooleanExtra("add", false)) startActivity(new Intent(this, MainActivity.class));
    finish();
  }

  void loginXtream() {
    final Account a = newAcct("xtream");
    a.server = server.getText().toString().replaceAll("\\s+", ""); if (a.server.length() > 0) { if (!a.server.toLowerCase().startsWith("http://") && !a.server.toLowerCase().startsWith("https://")) a.server = "http://" + a.server; while (a.server.endsWith("/")) a.server = a.server.substring(0, a.server.length() - 1); } a.user = credUser(); a.pass = credPass();
    a.pin = pinned;
    if (a.server.length() == 0 || a.user.length() == 0) { say("Enter server and username"); return; }
    String ne = nameError(); if (ne != null) { say(ne); name.requestFocus(); return; }
    say("Checking login...");
    new Thread(new Runnable() { public void run() {
      final String err = Api.auth(a);
      runOnUiThread(new Runnable() { public void run() {
        if (err == null) done(a); else say(err);
      } });
    } }).start();
  }

  @Override protected void onActivityResult(int rq, int rs, Intent data) {
    if (rq == 7 && rs == RESULT_OK && data != null && data.getData() != null) {
      String ne = nameError(); if (ne != null) { say(ne); name.requestFocus(); return; }
      final Account a = newAcct("m3u");
      final android.net.Uri uri = data.getData();
      final File dst = new File(getFilesDir(), "local_" + a.id + ".m3u");
      a.m3u = "local";
      say("Reading the playlist...");
      // The copy runs off the UI thread: a large or wrong file used to freeze the screen while it was read, and a
      // failure left both streams open. Nothing is saved unless the whole file arrived.
      new Thread(new Runnable() { public void run() {
        String err = null;
        try { copyPlaylist(uri, dst); }
        catch (Throwable t) { dst.delete(); err = "Could not read file: " + (t.getMessage() == null ? t.toString() : t.getMessage()); }
        final String e = err;
        runOnUiThread(new Runnable() { public void run() {
          if (isFinishing() || isDestroyed()) return;
          if (e != null) { say(e); return; }
          done(a);
        } });
      } }).start();
    }
  }
  // streams always closed, and a size cap so picking a video or a zip by mistake cannot fill the disk
  void copyPlaylist(android.net.Uri uri, File dst) throws Exception {
    InputStream in = getContentResolver().openInputStream(uri);
    if (in == null) throw new Exception("the file could not be opened");
    FileOutputStream out = null;
    try {
      out = new FileOutputStream(dst);
      byte[] buf = new byte[65536]; long tot = 0; int n;
      while ((n = in.read(buf)) > 0) {
        tot += n;
        if (tot > 8L * 1024 * 1024) throw new Exception("that file is larger than 8 MB, it is not a playlist");
        out.write(buf, 0, n);
      }
    } finally {
      try { if (out != null) out.close(); } catch (Exception ignored) { }
      try { in.close(); } catch (Exception ignored) { }
    }
  }

  // ---- the page's own shapes, in Muse's numbers ---------------------------------------------------------------
  /** A rounded box: radius 12 dp, filled, with a hairline edge when strokeDp is above zero. */
  android.graphics.drawable.GradientDrawable pageShape(int fill, int stroke, int strokeDp) {
    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
    g.setColor(fill);
    g.setCornerRadius(U.dp(this, 12));
    if (strokeDp > 0) g.setStroke(U.dp(this, strokeDp), stroke);
    return g;
  }

  /** Every field, row and button on this page: the outlined box, and the app's accent ring when the remote is on it. */
  android.graphics.drawable.Drawable museBox(boolean accentFill) {
    android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
    s.addState(new int[]{android.R.attr.state_focused},
        U.over(pageShape(accentFill ? U.accent(this) : U.SURF2, 0, 0), U.outline(this, 12)));
    s.addState(new int[]{}, accentFill ? pageShape(U.accent(this), 0, 0) : pageShape(U.SURF2, U.SURF3, 1));
    return s;
  }

  /** Muse's field: 38 dp tall, 15 sp, hint inside the box, 16/7 dp of padding, one line. */
  EditText museField(String hint, boolean pw) {
    EditText e = new EditText(this);
    e.setHint(hint); e.setSingleLine(true);
    e.setTextSize(15); e.setTextColor(U.TXT); e.setHintTextColor(U.DIM);
    e.setBackgroundDrawable(museBox(false));
    e.setPadding(U.dp(this, 16), U.dp(this, 7), U.dp(this, 16), U.dp(this, 7));
    e.setMinHeight(U.dp(this, 38)); e.setMinimumHeight(U.dp(this, 38));
    e.setInputType(InputType.TYPE_CLASS_TEXT
        | (pw ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_URI));
    return e;
  }

  /** A row that says what is chosen and opens its list: the same outlined box, its text centred, clickable by mouse,
   *  finger and remote. */
  TextView museRow() {
    TextView v = new TextView(this);
    v.setGravity(Gravity.CENTER);
    v.setTextSize(15); v.setTextColor(U.TXT);
    v.setSingleLine(false); v.setEllipsize(null);
    v.setBackgroundDrawable(museBox(false));
    v.setPadding(U.dp(this, 16), U.dp(this, 10), U.dp(this, 16), U.dp(this, 10));
    v.setMinHeight(U.dp(this, 38));
    v.setFocusable(true); v.setFocusableInTouchMode(true); v.setClickable(true);
    U.pointerFocus(v);
    return v;
  }

  /** Muse's button: 38 dp tall, 14 sp bold, the outlined box. */
  Button museButton(String label) {
    Button b = new Button(this);
    b.setText(label); b.setAllCaps(false); b.setTextSize(14);
    b.setTypeface(b.getTypeface(), android.graphics.Typeface.BOLD);
    b.setTextColor(U.TXT);
    b.setBackgroundDrawable(museBox(false));
    b.setMinHeight(0); b.setMinimumHeight(U.dp(this, 38));
    b.setMinWidth(0); b.setMinimumWidth(0);
    b.setPadding(U.dp(this, 14), U.dp(this, 6), U.dp(this, 14), U.dp(this, 6));
    b.setSingleLine(true);
    U.clearButtonTheme(b);
    U.pointerFocus(b);
    b.setFocusable(true);
    return b;
  }

  /** The one primary button on the page: 15 sp on the accent fill. */
  Button musePrimary(String label) {
    Button b = museButton(label);
    b.setBackgroundDrawable(museBox(true));
    b.setTextColor(Color.WHITE);
    b.setTextSize(15);
    return b;
  }

  /** The page's one status line: it appears when there is something to say and takes no room when there is not. */
  void say(String msg) {
    if (status == null) return;
    status.setText(msg == null ? "" : msg);
    status.setVisibility(msg == null || msg.length() == 0 ? View.GONE : View.VISIBLE);
  }

  /** Muse's column: one width for every child, 14 dp under the one above it, centred in the card. */
  LinearLayout.LayoutParams pageLp(int w) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, -2);
    p.topMargin = U.dp(this, 14);
    p.gravity = Gravity.CENTER_HORIZONTAL;
    return p;
  }

  /** Show password, and the long press on the field: the same one state, reached two ways. */
  void togglePass() {
    passShown = !passShown;
    int sel = pass.getSelectionStart();
    pass.setInputType(InputType.TYPE_CLASS_TEXT
        | (passShown ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
    pass.setTypeface(android.graphics.Typeface.DEFAULT);
    pass.setSelection(Math.max(0, Math.min(sel, pass.getText().length())));
    if (showPass != null) showPass.setText(passShown ? "Hide password" : "Show password");
  }

  /** What a row shows for an address: the host alone, masked, with the default port left off, the way Muse writes it. */
  static String hostOnly(String url) {
    String m = Servers.mask(url == null ? "" : url);
    m = m.replaceFirst("^https?://", "");
    m = m.replaceFirst(":(80|443)$", "");
    return m;
  }
}
