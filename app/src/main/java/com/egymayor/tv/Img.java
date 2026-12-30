package com.egymayor.tv;
import android.content.Context;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;

// Tiny poster loader: memory LRU + disk cache of original compressed images, 3 worker threads, only loads what the list asks for.
class Img {
  static void clearMem() { if (mem != null) mem.evictAll(); }
  static int mode(Context c) { android.content.SharedPreferences sp = Store.sp(c); int m = sp.contains("pmode") ? sp.getInt("pmode", 1) : (sp.getBoolean("posters", true) ? 1 : 0); return m < 0 ? 1 : m; }  // -1 = Auto = only when idle
  static volatile android.util.LruCache<String, Bitmap> mem;
  static volatile int bitmapBudget, imageBudget, decodeBudget;
  static int imageBudget(int heapClassMiB){return Math.max(4,Math.min(12,heapClassMiB/8))*1024*1024;}
  static void trimMemory(int level){
    if(mem==null)return;
    if(level==android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW){mem.trimToSize(bitmapBudget/2);purgeQueue();}
    else {mem.evictAll();purgeQueue();}
  }
  static File dir;
  static ThreadPoolExecutor ex;
  static Handler ui = new Handler(Looper.getMainLooper());
  static boolean enabled(Context c) { return mode(c) > 0; }
  // Set while a list is moving. Nothing is decoded then: the rows that were skipped are filled in when the scroll
  // stops, one row at a time, instead of decoding pictures for rows he has already scrolled past.
  static volatile boolean scrolling = false;
  static volatile int generation;
  static void setScrolling(boolean b) { boolean changed=scrolling!=b;scrolling=b;if(changed&&b)purgeQueue(); }
  static void purgeQueue() { generation++; viewportKeys=java.util.Collections.emptySet(); try { if (ex != null) ex.getQueue().clear(); } catch (Throwable t) { } synchronized (waiting) { waiting.clear(); } }
  static void setEnabled(Context c, boolean b) { Store.sp(c).edit().putBoolean("posters", b).apply(); }
  static synchronized void init(Context c) {
    if (mem != null) return;
    android.app.ActivityManager am=(android.app.ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
    imageBudget=imageBudget(am==null?64:am.getMemoryClass());bitmapBudget=imageBudget/2;decodeBudget=imageBudget-bitmapBudget;
    android.util.LruCache<String, Bitmap> cache = new android.util.LruCache<String, Bitmap>(bitmapBudget) { protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); } };
    dir = new File(c.getApplicationContext().getCacheDir(), "p"); dir.mkdirs();
    // Three on the low-memory box (was two): a first screen of a dozen posters is then four rounds of downloads
    // instead of six, which is the bulk of the wait for pictures to appear.
    int th = U.lowRam(c) ? 3 : 4;
    // newest request first, bounded: rows scrolled away are dropped instead of piling up
    ex = new ThreadPoolExecutor(th, th, 10, TimeUnit.SECONDS, new LinkedBlockingDeque<Runnable>(80) { @Override public boolean offer(Runnable r) { if (remainingCapacity() == 0) { Runnable old = pollLast(); if (old instanceof Job) ((Job)old).discard(); } return offerFirst(r); } });
    ex.allowCoreThreadTimeOut(true);
    mem = cache;
  }
  // poster cache cap: over 200 MB it is cut back to about 180 MB, oldest file first. Only this folder is
  // touched; the cached channel lists live in the cache root and are never part of the trim.
  static final long CAP = 200L * 1024 * 1024, TARGET = 180L * 1024 * 1024;
  static int writes = 0;
  static void trim() {
    try {
      File[] fs = dir == null ? null : dir.listFiles();
      if (fs == null || fs.length == 0) return;
      long total = 0;
      for (File f : fs) total += f.length();
      if (total <= CAP) return;
      java.util.Arrays.sort(fs, new java.util.Comparator<File>() { public int compare(File a, File b) { return Long.compare(a.lastModified(), b.lastModified()); } });
      for (File f : fs) { if (total <= TARGET) break; long n = f.length(); if (f.delete()) total -= n; }
    } catch (Throwable t) { }
  }
  // the trim runs off the main thread: on app start and again when the app goes to the background, so it needs no
  // service, job or alarm to keep the cache in bounds
  // The pool and the cache folder used to be built on the UI thread, on the first card that asked for a poster.
  // They are built on their own thread now; a row that binds before it is ready is filled on its next bind.
  static void initAsync(final Context c) {
    if (mem != null) return;
    try { new Thread(new Runnable() { public void run() { try { init(c); } catch (Throwable t) { } } }, "poster-init").start(); } catch (Throwable t) { }
  }
  static void trimAsync(final Context c) {
    try { new Thread(new Runnable() { public void run() { try { init(c); trim(); } catch (Throwable t) { } } }, "poster-trim").start(); } catch (Throwable t) { }
  }
  static void clearCache(Context c) {
    try { if (mem != null) mem.evictAll(); } catch (Throwable t) { }
    try { File d2 = new File(c.getApplicationContext().getCacheDir(), "p"); File[] fs = d2.listFiles(); if (fs != null) for (File f : fs) f.delete(); } catch (Throwable t) { }
  }
  static long cacheBytes(Context c) {
    long n = 0;
    try { File d2 = new File(c.getApplicationContext().getCacheDir(), "p"); File[] fs = d2.listFiles(); if (fs != null) for (File f : fs) n += f.length(); } catch (Throwable t) { }
    return n;
  }
  // A request's dimensions are immutable. Two views only share decoded pixels if both dimensions match.
  static final class Request {
    final String url, key; final int width, height; final boolean crop;
    Request(String url, int width, int height, boolean crop) {
      this.width = Math.max(1, width); this.height = Math.max(1, height); this.crop = crop;
      this.url = variant(url, this.width, this.height, crop);
      key = this.url + "|" + this.width + "x" + this.height + "|" + crop;
    }
  }
  // TMDB documents /t/p/<size>/<file>. Only upgrade that exact CDN's known low-resolution variants.
  // Other providers are given their exact URL; never guess a query parameter or send it to a third party.
  static String variant(String url, int width, int height, boolean crop) {
    if (!crop || url == null) return url;
    String prefix = "https://image.tmdb.org/t/p/";
    if (!url.startsWith(prefix)) return url;
    int end = url.indexOf('/', prefix.length());
    if (end < 0 || !url.substring(prefix.length(), end).matches("w(92|154|185|342|500|780)")) return url;
    int current = Integer.parseInt(url.substring(prefix.length() + 1, end));
    int need = Math.max(width, (int)Math.ceil(height * 2.0 / 3.0));
    if (need <= current) return url;
    for (int n : new int[]{154,185,342,500,780}) if (need <= n) return prefix + "w" + n + url.substring(end);
    return prefix + "original" + url.substring(end);
  }
  private static volatile java.util.Set<String> viewportKeys=java.util.Collections.emptySet();
  private static final java.util.HashMap<String, java.util.ArrayList<java.lang.ref.WeakReference<ImageView>>> waiting = new java.util.HashMap<>();
  static void unbind(ImageView v){
    Object key=v.getTag();v.setTag(null);v.setImageDrawable(null);
    if(!(key instanceof String))return;
    synchronized(waiting){java.util.ArrayList<java.lang.ref.WeakReference<ImageView>> refs=waiting.get(key);if(refs==null)return;
      for(java.util.Iterator<java.lang.ref.WeakReference<ImageView>> i=refs.iterator();i.hasNext();){ImageView held=i.next().get();if(held==null||held==v)i.remove();}
    }
  }
  static boolean load(Context c, ImageView iv, String url, boolean allowFetch, int width, int height, boolean crop) {
    Request r = new Request(url, width, height, crop);
    if(!r.key.equals(iv.getTag()))unbind(iv);
    iv.setTag(r.key);
    if (mem == null) { iv.setImageDrawable(null); initAsync(c); return false; }
    Bitmap b = mem.get(r.key);
    if (b != null) { iv.setImageBitmap(b); return true; }
    iv.setImageDrawable(null);
    if (allowFetch && !scrolling) request(r, iv);
    return false;
  }
  static void request(final Request r, final ImageView iv) {
    if (r.url == null || r.url.isEmpty() || ex == null) return;
    final java.util.ArrayList<java.lang.ref.WeakReference<ImageView>> listeners;
    synchronized (waiting) {
      java.util.ArrayList<java.lang.ref.WeakReference<ImageView>> w = waiting.get(r.key);
      if (w != null) { if (iv != null) {boolean seen=false;for(java.util.Iterator<java.lang.ref.WeakReference<ImageView>> i=w.iterator();i.hasNext();){ImageView v=i.next().get();if(v==null||!r.key.equals(v.getTag()))i.remove();else if(v==iv)seen=true;}if(!seen)w.add(new java.lang.ref.WeakReference<>(iv));} return; }
      // When a fast scroll outpaces the queue, the oldest pending request is discarded with its listeners.
      listeners = new java.util.ArrayList<>(2);
      if (iv != null) listeners.add(new java.lang.ref.WeakReference<>(iv));
      waiting.put(r.key, listeners);
    }
    try { ex.execute(new Job(r, listeners)); }
    catch (Throwable t) { synchronized (waiting) { if (waiting.get(r.key) == listeners) waiting.remove(r.key); } }
  }
  static final class Job implements Runnable {
    final int epoch = generation;
    final Request r; final java.util.ArrayList<java.lang.ref.WeakReference<ImageView>> listeners;
    Job(Request r, java.util.ArrayList<java.lang.ref.WeakReference<ImageView>> listeners) { this.r = r; this.listeners = listeners; }
    boolean wanted(){if(epoch!=generation)return false;if(viewportKeys.contains(r.key))return true;
      synchronized(waiting){for(java.lang.ref.WeakReference<ImageView> ref:listeners){ImageView v=ref.get();if(v!=null&&r.key.equals(v.getTag()))return true;}return false;}}
    void discard() { synchronized (waiting) { if (waiting.get(r.key) == listeners) waiting.remove(r.key); } }
    public void run() {
      Bitmap b = mem.get(r.key);
      try { if (!wanted()) return; if (b == null) { b = fetch(r, epoch,this); if (b != null && wanted()) mem.put(r.key, b); } }
      finally { discard(); }
      if (b == null || epoch!=generation) return;
      final Bitmap result = b;
      ui.post(new Runnable() { public void run() {
        if (epoch != generation) return;
        for (java.lang.ref.WeakReference<ImageView> ref : listeners) {
          ImageView view = ref.get(); if (view != null && r.key.equals(view.getTag())) view.setImageBitmap(result);
        }
      } });
    }
  }
  static void warmViewport(Context c,java.util.List<Request> requests){
    java.util.HashSet<String> keep=new java.util.HashSet<>();for(Request r:requests)keep.add(r.key);
    viewportKeys=keep;
    if(ex!=null)for(Runnable work:ex.getQueue())if(work instanceof Job){Job job=(Job)work;
      if(!job.wanted()&&ex.remove(job))job.discard();
    }
    // Current and next rows have priority. Off-window decoded art is discarded first; original files stay on disk.
    android.util.LruCache<String,Bitmap> cache=mem;
    if(cache!=null&&cache.size()>bitmapBudget/2)for(String key:cache.snapshot().keySet()){
      if(cache.size()<=bitmapBudget/2)break;
      if(!keep.contains(key))cache.remove(key);
    }
    warm(c,requests);
  }
  static void warm(Context c, java.util.List<Request> requests) {
    if (requests.isEmpty()) return;
    if (mem == null) { initAsync(c); return; }
    if (scrolling) return;
    for (int i = requests.size() - 1; i >= 0; i--) {
      Request r = requests.get(i);
      if (mem.get(r.key) == null) request(r, null);
    }
  }
  static double scaleFor(int w, int h, Request r) {
    double wr = r.width / (double)w, hr = r.height / (double)h;
    return Math.min(1, r.crop ? Math.max(wr, hr) : Math.min(wr, hr));
  }
  static int sampleFor(int w, int h, Request r) {
    double scale = scaleFor(w, h, r);
    int s = 1;
    while (s < 32768 && 1.0 / (2 * s) >= scale) s *= 2;
    // Cap intermediate decode to about 8 MiB in ARGB. Also bound pathological panorama/strip sources.
    while (s < 32768 && ((long)(w / s) * (h / s) > 2_000_000 || w / s > 4096 || h / s > 4096)) s *= 2;
    return s;
  }
  static Bitmap decodeBytes(byte[] bytes, Request r) {
    BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
    if (o.outWidth <= 0 || o.outHeight <= 0) return null;
    double scale = scaleFor(o.outWidth, o.outHeight, r);
    int w = Math.max(1, (int)Math.round(o.outWidth * scale));
    int h = Math.max(1, (int)Math.round(o.outHeight * scale));
    o.inJustDecodeBounds = false; o.inScaled = false;
    o.inSampleSize = sampleFor(o.outWidth, o.outHeight, r);
    o.inPreferredConfig = Bitmap.Config.ARGB_8888;
    Bitmap b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
    if (b == null) return null;
    double down = Math.min(1, Math.min(w / (double)b.getWidth(), h / (double)b.getHeight()));
    if (down < 1) {
      Bitmap resized = Bitmap.createScaledBitmap(b, Math.max(1,(int)Math.round(b.getWidth()*down)), Math.max(1,(int)Math.round(b.getHeight()*down)), true);
      if (resized != b) b.recycle();
      return resized;
    }
    return b;
  }
  private static final Object decodeLock=new Object();
  static Bitmap decodeFile(File f,Request r,int epoch){
    long t0=ReportLog.now();
    try { return decodeFileNow(f,r,epoch); }
    finally {
      long ms=ReportLog.now()-t0;
      // A poster that takes a tenth of a second is one that arrives late while the list is moving. The file size is
      // what says whether the sample step and the budget are right, and it is the only number a report needs.
      if(ms>=120)ReportLog.note("poster_decode ms="+ms+" file_kib="+(f==null?0:f.length()/1024));
    }
  }
  static Bitmap decodeFileNow(File f,Request r,int epoch){
    synchronized(decodeLock){
      if(epoch!=generation)return null;
      BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
      BitmapFactory.decodeFile(f.getPath(),o);if(o.outWidth<=0||o.outHeight<=0)return null;
      int originalWidth=o.outWidth,originalHeight=o.outHeight;
      int sample=sampleFor(originalWidth,originalHeight,r);
      while(sample<32768 && (long)Math.max(1,(originalWidth+sample-1)/sample)*Math.max(1,(originalHeight+sample-1)/sample)*4>decodeBudget)sample*=2;
      o.inSampleSize=sample;o.inJustDecodeBounds=false;o.inScaled=false;o.inPreferredConfig=Bitmap.Config.ARGB_8888;
      Bitmap b=BitmapFactory.decodeFile(f.getPath(),o);
      if(b==null)return null;
      if(r.crop&&b.getWidth()>=r.width&&b.getHeight()>=r.height&&b.getByteCount()+4L*r.width*r.height<=decodeBudget){
        Bitmap card=Bitmap.createBitmap(r.width,r.height,Bitmap.Config.ARGB_8888);
        float ratio=Math.max(r.width/(float)b.getWidth(),r.height/(float)b.getHeight());
        float w=b.getWidth()*ratio,h=b.getHeight()*ratio;
        new Canvas(card).drawBitmap(b,null,new RectF((r.width-w)/2,(r.height-h)/2,(r.width+w)/2,(r.height+h)/2),new Paint(Paint.FILTER_BITMAP_FLAG));
        b.recycle();return card;
      }
      double ratio=scaleFor(originalWidth,originalHeight,r);
      int w=Math.max(1,(int)Math.round(originalWidth*ratio)),h=Math.max(1,(int)Math.round(originalHeight*ratio));
      double down=Math.min(1,Math.min(w/(double)b.getWidth(),h/(double)b.getHeight()));
      if(down<1 && b.getByteCount()*2L<=decodeBudget){
        Bitmap scaled=Bitmap.createScaledBitmap(b,Math.max(1,(int)Math.round(b.getWidth()*down)),Math.max(1,(int)Math.round(b.getHeight()*down)),true);
        if(scaled!=b)b.recycle();b=scaled;
      }
      return b;
    }
  }
  static Bitmap fetch(Request r, int epoch) {return fetch(r,epoch,null);}
  static Bitmap fetch(Request r, int epoch,Job job) {
    HttpURLConnection u=null;File tmp=null;
    try {
      byte[] id=java.security.MessageDigest.getInstance("SHA-256").digest(r.url.getBytes("UTF-8"));
      StringBuilder k=new StringBuilder("src-");for(byte v:id){int b=v&255;if(b<16)k.append('0');k.append(Integer.toHexString(b));}
      File f=new File(dir,k.toString());
      // A file that will not decode is deleted, not left in place: the download below refuses to replace an existing
      // file, so keeping it meant the same picture was fetched again on every bind and never repaired.
      if(f.isFile()){Bitmap b=decodeFile(f,r,epoch);if(b!=null){f.setLastModified(System.currentTimeMillis());return b;}f.delete();}
      if(epoch!=generation||(job!=null&&!job.wanted()))return null;
      u=(HttpURLConnection)new URL(r.url).openConnection();u.setConnectTimeout(8000);u.setReadTimeout(10000);u.setRequestProperty("User-Agent",Api.UA);
      if(ReportLog.response("image",u)!=200||epoch!=generation)return null;
      tmp=File.createTempFile("poster-",".tmp",dir);
      try(InputStream input=u.getInputStream();OutputStream output=new FileOutputStream(tmp)){
        byte[] buf=new byte[8192];int n,total=0;
        while((n=input.read(buf))!=-1){total+=n;if(epoch!=generation||(job!=null&&!job.wanted())||total>6_000_000)return null;output.write(buf,0,n);}
      }
      if(job!=null&&!job.wanted())return null;
      Bitmap b=decodeFile(tmp,r,epoch);if(b==null||epoch!=generation)return null;
      if(!f.isFile())tmp.renameTo(f);if((++writes&31)==0)trim();return b;
    }catch(Exception|OutOfMemoryError e){return null;}
    finally{if(tmp!=null)tmp.delete();if(u!=null)u.disconnect();}
  }
}
