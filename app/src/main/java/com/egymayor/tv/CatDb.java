package com.egymayor.tv;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

// The catalogue store on disk. One SQLite database for every account and every section, written once per fetch and
// read back on a section switch, so a switch is instant even after the app was killed or the copy in memory is gone.
// SQLite ships with Android, so the Lite build stays free of native libraries; Realm would add a .so to every ABI and
// FFmpeg is only ever an audio decoder here.
// Nothing in here is allowed to break the screen: any failure returns null or false, and the caller falls back to the
// network exactly as it did before this store existed.
class CatDb extends SQLiteOpenHelper {
  static final int VERSION = 2;   // 2 carries every item and category field the screens read
  static final String NAME = "cat.db";
  private static CatDb one;

  static synchronized CatDb get(Context c) {
    if (one == null) one = new CatDb(c.getApplicationContext());
    return one;
  }
  CatDb(Context c) { super(c, NAME, null, VERSION); }

  @Override public void onCreate(SQLiteDatabase d) {
    // Every field the screens read is here. Version 1 dropped sn, sid, sname and en, so a section read back from it
    // lost the channel numbers, the series a episode belongs to and the episode numbering: a cache that silently
    // changes what the list shows is worse than no cache.
    d.execSQL("CREATE TABLE items(acct TEXT NOT NULL, kind TEXT NOT NULL, id TEXT NOT NULL, cat TEXT, ext TEXT, url TEXT, name TEXT, img TEXT, sn INTEGER NOT NULL DEFAULT 0, sid TEXT, sname TEXT, en INTEGER NOT NULL DEFAULT 0, pos INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(acct,kind,id))");
    d.execSQL("CREATE TABLE cats(acct TEXT NOT NULL, kind TEXT NOT NULL, id TEXT NOT NULL, name TEXT, count INTEGER NOT NULL DEFAULT 0, tag TEXT, cacc TEXT, PRIMARY KEY(acct,kind,id))");
    // the read is one range scan on (acct,kind) per table: the primary key already leads with those two columns, so
    // this index would be a duplicate of it and is deliberately not created
    d.execSQL("CREATE TABLE meta(acct TEXT NOT NULL, kind TEXT NOT NULL, at INTEGER NOT NULL, n INTEGER NOT NULL, PRIMARY KEY(acct,kind))");
  }
  @Override public void onUpgrade(SQLiteDatabase d, int from, int to) {
    // The store is a cache: the cheapest correct upgrade is to drop it and let the next fetch write it again.
    d.execSQL("DROP TABLE IF EXISTS items");
    d.execSQL("DROP TABLE IF EXISTS cats");
    d.execSQL("DROP TABLE IF EXISTS meta");
    onCreate(d);
  }

  // Write one section in a single transaction. Returns false on any failure, so the caller can leave the old copy
  // and the old file alone instead of believing it has a catalogue it does not have.
  static boolean save(Context c, String acct, String kind, Data data) {
    if (c == null || acct == null || kind == null || data == null || data.items.isEmpty()) return false;
    SQLiteDatabase d = null;
    SQLiteStatement si = null, sc = null, sm = null;
    try {
      d = get(c).getWritableDatabase();
      d.beginTransaction();
      d.delete("items", "acct=? AND kind=?", new String[]{acct, kind});
      d.delete("cats", "acct=? AND kind=?", new String[]{acct, kind});
      si = d.compileStatement("INSERT OR REPLACE INTO items(acct,kind,id,cat,ext,url,name,img,sn,sid,sname,en,pos) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)");
      int pos = 0;
      for (Item i : data.items) {
        si.bindString(1, acct); si.bindString(2, kind); si.bindString(3, U.s(i.id));
        si.bindString(4, U.s(i.cat)); si.bindString(5, U.s(i.ext)); si.bindString(6, U.s(i.url));
        si.bindString(7, U.s(i.name)); si.bindString(8, U.s(i.img));
        si.bindLong(9, i.sn); si.bindString(10, U.s(i.sid)); si.bindString(11, U.s(i.sname)); si.bindLong(12, i.en);
        si.bindLong(13, pos++);
        si.executeInsert();
      }
      sc = d.compileStatement("INSERT OR REPLACE INTO cats(acct,kind,id,name,count,tag,cacc) VALUES(?,?,?,?,?,?,?)");
      for (Cat x : data.cats) {
        sc.bindString(1, acct); sc.bindString(2, kind); sc.bindString(3, U.s(x.id)); sc.bindString(4, U.s(x.name));
        sc.bindLong(5, x.count); sc.bindString(6, U.s(x.tag)); sc.bindString(7, U.s(x.acct));
        sc.executeInsert();
      }
      sm = d.compileStatement("INSERT OR REPLACE INTO meta(acct,kind,at,n) VALUES(?,?,?,?)");
      sm.bindString(1, acct); sm.bindString(2, kind); sm.bindLong(3, System.currentTimeMillis()); sm.bindLong(4, data.items.size());
      sm.executeInsert();
      d.setTransactionSuccessful();
      return true;
    } catch (Throwable t) {
      return false;
    } finally {
      if (si != null) { try { si.close(); } catch (Throwable t) { } }
      if (sc != null) { try { sc.close(); } catch (Throwable t) { } }
      if (sm != null) { try { sm.close(); } catch (Throwable t) { } }
      if (d != null) { try { d.endTransaction(); } catch (Throwable t) { } }
    }
  }

  // Read one section back. Null means "the store has nothing usable", never "the section is empty": an empty list is
  // still a real answer the screens must show as empty, not as a failure.
  static Data load(Context c, String acct, String kind) {
    if (c == null || acct == null || kind == null) return null;
    Cursor cur = null;
    try {
      SQLiteDatabase d = get(c).getReadableDatabase();
      Data out = new Data();
      if(!"ep".equals(kind))out.items=new PackedCatalogue(acct,kind);
      cur = d.query("cats", new String[]{"id", "name", "count", "tag", "cacc"}, "acct=? AND kind=?", new String[]{acct, kind}, null, null, "rowid");
      while (cur.moveToNext()) {
        Cat x = new Cat(U.s(cur.getString(0)), U.s(cur.getString(1)));
        x.count = cur.getInt(2); x.tag = U.s(cur.getString(3)); x.acct = U.s(cur.getString(4));
        out.cats.add(x);
      }
      cur.close(); cur = null;
      cur = d.query("items", new String[]{"id", "cat", "ext", "url", "name", "img", "sn", "sid", "sname", "en"}, "acct=? AND kind=?", new String[]{acct, kind}, null, null, "pos");
      while (cur.moveToNext()) {
        Item i = new Item();
        i.id = U.s(cur.getString(0)); i.cat = U.s(cur.getString(1)); i.ext = U.s(cur.getString(2));
        i.url = U.s(cur.getString(3)); i.name = U.s(cur.getString(4)); i.img = U.s(cur.getString(5));
        i.sn = cur.getInt(6); i.sid = U.s(cur.getString(7)); i.sname = U.s(cur.getString(8)); i.en = cur.getInt(9);
        i.kind = kind; i.acct = acct;
        out.items.add(i);
      }
      if (out.items.isEmpty()) return null;
      if(out.items instanceof PackedCatalogue)((PackedCatalogue)out.items).seal();
      return out;
    } catch (Exception t) {
      return null;
    } finally { if (cur != null) { try { cur.close(); } catch (Throwable t) { } } }
  }

  // When this section was last written, or 0 when it was never written.
  static long writtenAt(Context c, String acct, String kind) {
    if (c == null || acct == null || kind == null) return 0;
    Cursor cur = null;
    try {
      cur = get(c).getReadableDatabase().query("meta", new String[]{"at"}, "acct=? AND kind=?", new String[]{acct, kind}, null, null, null);
      return cur.moveToFirst() ? cur.getLong(0) : 0;
    } catch (Throwable t) {
      return 0;
    } finally { if (cur != null) { try { cur.close(); } catch (Throwable t) { } } }
  }

  static void clear(Context c, String acct) {
    if (c == null || acct == null) return;
    SQLiteDatabase d = null;
    try {
      d = get(c).getWritableDatabase();
      d.delete("items", "acct=?", new String[]{acct});
      d.delete("cats", "acct=?", new String[]{acct});
      d.delete("meta", "acct=?", new String[]{acct});
    } catch (Throwable t) {
    } finally { }
  }

  static void clearAll(Context c) {
    if (c == null) return;
    try {
      SQLiteDatabase d = get(c).getWritableDatabase();
      d.delete("items", null, null); d.delete("cats", null, null); d.delete("meta", null, null);
    } catch (Throwable t) { }
  }

  // 1.1.26 wrote this database on every device. With the store off again it is dead weight in his storage, so the
  // first start of a build without the flag removes it. Nothing is read from it before this runs.
  static void dropIfUnused(Context c) {
    try { if (c != null && !Api.catDb(c)) c.getApplicationContext().deleteDatabase(NAME); } catch (Throwable t) { }
  }
  static long bytes(Context c) {
    try {
      File f = c.getApplicationContext().getDatabasePath(NAME);
      return f != null && f.exists() ? f.length() : 0;
    } catch (Throwable t) { return 0; }
  }
}
