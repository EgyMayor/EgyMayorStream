package com.egymayor.tv;

import java.nio.charset.Charset;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.io.*;
import java.util.*;

/** Append on the catalogue worker, then read on demand. No Item, String[] or per-row map retained. */
final class PackedCatalogue extends AbstractList<Item> implements RandomAccess, Cloneable, CatalogueRows {
  private static final Charset UTF8 = Charset.forName("UTF-8");
  static final int PAGE = 256;
  private final List<Page> pages = new ArrayList<>();
  private final List<String> category = new ArrayList<>();
  private final HashMap<String,Integer> categoryIds = new HashMap<>();
  private final String account, kind;
  private final List<String> accountNames = new ArrayList<>();
  private final Map<String,Integer> accountIds = new HashMap<>();
  private int count;
  private final LinkedHashMap<String,int[]> ranges = new LinkedHashMap<>();
  private volatile int[][] order;
  private ByteBuffer mapped;
  private static final class Page {
    final int[] offset = new int[PAGE+1];
    final short[] category = new short[PAGE];
    final short[] accountIndex;
    Page(boolean multi) { this(multi,true); }
    Page(boolean multi,boolean allocate) { accountIndex=multi?new short[PAGE]:null; if(allocate)bytes=new byte[4096]; }
    byte[] bytes;
    int used, diskOffset;
    // >=0 means the row index for this page has not been read yet: the open path only records where it lives.
    int indexOffset=-1;
    synchronized void ensure(ByteBuffer in, int rows) throws IOException {
      if(indexOffset<0)return;
      int base=indexOffset;
      for(int j=0;j<rows;j++){
        int c=in.getShort(base+j*6)&65535,end=in.getInt(base+j*6+2);
        if(c>=65535||end<offset[j]+5||end>used||in.get(diskOffset+end-1)!=0)throw new IOException("Invalid compact row");
        category[j]=(short)c;offset[j+1]=end;
      }
      if(offset[rows]!=used)throw new IOException("Invalid compact offsets");
      indexOffset=-1;
    }
    void put(byte[] s) {
      int required = used+s.length+1;
      if (required > bytes.length) bytes = Arrays.copyOf(bytes, Math.max(required, bytes.length + bytes.length/2));
      System.arraycopy(s,0,bytes,used,s.length); used += s.length; bytes[used++] = 0;
    }
    void compact() { if (used < bytes.length) bytes = Arrays.copyOf(bytes,used); }
  }
  PackedCatalogue(String account, String kind) { this.account=account; this.kind=kind; }
  @Override public int size() { return count; }
  @Override public boolean add(Item it) {
    if(mapped!=null)throw new UnsupportedOperationException("Read-only catalogue");
    int row=count%PAGE;
    if (row==0) { if (!pages.isEmpty()) pages.get(pages.size()-1).compact(); pages.add(new Page(account==null)); }
    Page p=pages.get(pages.size()-1);
    Integer c=categoryIds.get(it.cat);
    if(c==null){ c=category.size(); if(c>=65535) throw new IllegalArgumentException("too many categories"); categoryIds.put(it.cat,c); category.add(it.cat); }
    p.category[row]=(short)(int)c;
    if (account==null) {
      int[] range=ranges.get(it.acct);if(range==null){range=new int[]{count,0};ranges.put(it.acct,range);}range[1]++;
      Integer id=accountIds.get(it.acct); if(id==null){ id=accountNames.size();if(id>=65535)throw new IllegalArgumentException("too many accounts");accountNames.add(it.acct);accountIds.put(it.acct,id); } p.accountIndex[row]=(short)(int)id; }
    // The kind is written with the row, not taken from the catalogue when the row is read back. A catalogue carries
    // one kind for the whole file, so any list built with the wrong one turned every live channel in it into a film:
    // the player then gave a channel the film profile, the film cushion and the built-in player, and it sat at
    // "Still loading" with no error. The row now says what it is, and the catalogue's kind is only the fallback for
    // a record written before this field existed.
    for(String field:new String[]{it.id,it.name,it.img,it.url,it.ext,it.kind}) p.put((field == null ? "" : field.replace('\0',' ')).getBytes(UTF8));
    p.offset[row+1]=p.used; count++; return true;
  }
  static void appendTsv(java.io.BufferedReader reader, Data d) throws java.io.IOException {
    String line;
    while ((line=reader.readLine()) != null) {
      String[] f=line.split("\t",8);
      if (f.length >= 3 && "C".equals(f[0])) d.cats.add(new Cat(f[1],f[2]));
      else if(f.length>=7 && "I".equals(f[0])) {
        Item row=new Item(); row.id=f[1];row.cat=f[2];row.ext=f[3];row.kind=f[4];row.url=f[5];row.name=f[6];
        if(f.length>=8)row.img=f[7];d.items.add(row);
      }
    }
  }
  void seal() { if(mapped==null&&!pages.isEmpty()) pages.get(pages.size()-1).compact(); }
  @Override public void clear() { if(mapped!=null)throw new UnsupportedOperationException("Read-only catalogue"); pages.clear(); category.clear(); categoryIds.clear(); accountNames.clear(); accountIds.clear(); count=0; }
  PackedCatalogue orderedView(List<Account> accounts) {
    if(account!=null || ranges.size()<2)return this;
    LinkedHashMap<String,int[]> left=new LinkedHashMap<>(ranges); int[][] next=new int[left.size()][];int i=0;
    for(Account a:accounts){int[] r=left.remove(a.id);if(r!=null)next[i++]=r;}
    for(int[] r:left.values())next[i++]=r;
    try { PackedCatalogue view=(PackedCatalogue)super.clone(); view.order=next; return view; }
    catch(CloneNotSupportedException impossible) { throw new AssertionError(impossible); }
  }
  private void load(Page p,int at) throws IOException {
    if(p.indexOffset<0)return;
    if(mapped==null)return;
    p.ensure(mapped,Math.min(PAGE,count-(at/PAGE)*PAGE));
  }
  int loadedPages(){int n=0;for(Page p:pages)if(p.indexOffset<0)n++;return n;}
  int pageCount(){return pages.size();}
  private int physical(int at) { if(order!=null)for(int[] r:order){if(at<r[1])return r[0]+at;at-=r[1];} return at; }
  public String cat(int at) { at=physical(at); Page p=pages.get(at/PAGE); try{load(p,at);}catch(IOException e){return "";} return category.get(p.category[at%PAGE] & 65535); }
  public String id(int at) { return field(at,0); }
  public String name(int at) { return field(at,1); }
  public String art(int at) { return field(at,2); }
  public String account(int at) { at=physical(at); Page p=pages.get(at/PAGE); try{load(p,at);}catch(IOException e){return account==null?"":account;} return account==null?accountNames.get(p.accountIndex[at%PAGE]&65535):account; }
  private String field(int at,int index) {
    at=physical(at);
    Page p=pages.get(at/PAGE);
    try { load(p,at); } catch (IOException bad) { return ""; }
    int row=at%PAGE, start=p.offset[row], limit=p.offset[row+1];
    for(int i=0;i<index;i++){while(start<limit && payload(p,start)!=0)start++;if(start>=limit)return "";start++;}
    int end=start; while(end<limit && payload(p,end)!=0)end++;
    if(end==start)return "";
    if(mapped==null)return new String(p.bytes,start,end-start,UTF8);
    byte[] bytes=new byte[end-start];ByteBuffer src=mapped.duplicate();src.position(p.diskOffset+start);src.get(bytes);
    return new String(bytes,UTF8);
  }
  private byte payload(Page p,int at){return mapped==null?p.bytes[at]:mapped.get(p.diskOffset+at);}
  /** Case-insensitive substring search on the stored name, without building a String for the row.
      ASCII letters fold both ways; every other byte is compared exactly, which is right for a caseless script such
      as Arabic. A query carrying a non-ASCII letter takes the String path, so the answer is what it always was. */
  public boolean nameContainsFolded(int at, String q) {
    int qn = q == null ? 0 : q.length();
    if (qn == 0) return true;
    for (int i = 0; i < qn; i++) if (q.charAt(i) > 0x7f) return name(at).toLowerCase(java.util.Locale.ROOT).contains(q);
    at = physical(at);
    Page p = pages.get(at / PAGE);
    try { load(p, at); } catch (IOException bad) { return false; }
    int row = at % PAGE, start = p.offset[row], limit = p.offset[row + 1];
    while (start < limit && payload(p, start) != 0) start++;   // past the id, to the name
    if (start >= limit) return false;
    start++;
    int end = start; while (end < limit && payload(p, end) != 0) end++;
    for (int i = start; i + qn <= end; i++) {
      int k = 0;
      while (k < qn) {
        byte b = payload(p, i + k);
        if (b < 0) break;                       // a non-ASCII byte cannot carry an ASCII query letter
        int c = b & 0xff;
        if (c >= 'A' && c <= 'Z') c += 32;
        if (q.charAt(k) != (char) c) break;
        k++;
      }
      if (k == qn) return true;
    }
    return false;
  }
  @Override public Item get(int at) {
    if(at<0 || at>=count)throw new IndexOutOfBoundsException();
    Item it=new Item(); it.id=id(at); it.name=name(at); it.img=art(at); it.url=field(at,3); it.ext=field(at,4);
    String own=field(at,5);
    it.cat=cat(at); it.kind=own.length() > 0 ? own : kind; it.acct=account(at); return it;
  }
  static long numericId(String id) { try { return Long.parseLong(id.trim()); } catch (NumberFormatException e) { return 0; } }
  static void addDeduped(Data d) {
    if (!(d.items instanceof PackedCatalogue) || d.items.size() < 2) return;
    PackedCatalogue p=(PackedCatalogue)d.items;
    // Integer slots refer to the packed ID, avoiding a retained String per stream for deduplication.
    int n=p.size(), capacity=1;
    while(capacity < n*2L) capacity <<= 1;
    int[] slots=new int[capacity], keep=new int[n]; int count=0, mask=capacity-1;
    for(int i=0;i<n;i++) {
      String id=p.id(i); int h=id.hashCode();int slot=(h ^ (h>>>16))&mask;
      while(slots[slot]!=0 && !p.id(slots[slot]-1).equals(id))slot=(slot+1)&mask;
      if(slots[slot]==0){slots[slot]=i+1;keep[count++]=i;}
    }
    if(count!=n) { final int size=count;
      d.items=new AbstractList<Item>() {
        public int size(){return size;}
        public Item get(int at){return p.get(keep[at]);}
      };
    }
  }
  private static final int CACHE_MAGIC=0x45474331; // EGC1
  static final int MAX_ROWS=1000000, MAX_STRING=1024*1024;
  static final long MAX_CACHE_BYTES=64L*1024*1024;
  private static int bounded(int value,int limit) throws IOException {
    if(value<0||value>limit)throw new IOException("Invalid compact catalogue length");return value;
  }
  private static void putString(DataOutputStream o,String s) throws IOException {
    byte[] b=(s==null?"":s).getBytes(UTF8);bounded(b.length,MAX_STRING);o.writeInt(b.length);o.write(b);
  }
  private static String takeString(DataInputStream in) throws IOException {
    byte[] b=new byte[bounded(in.readInt(),MAX_STRING)];in.readFully(b);return new String(b,UTF8);
  }
  static void writeDisk(File file,Data d,String acct,String kind) throws IOException {
    PackedCatalogue p;
    if(d.items instanceof PackedCatalogue && acct.equals(((PackedCatalogue)d.items).account)) p=(PackedCatalogue)d.items;
    else {p=new PackedCatalogue(acct,kind);for(Item it:d.items)p.add(it);p.seal();}
    if(p.count<=0||p.count>MAX_ROWS||p.estimatedBytes()>MAX_CACHE_BYTES)throw new IOException("Catalogue exceeds disk cache limits");
    File tmp=File.createTempFile(file.getName(),".part",file.getParentFile());
    try {
      try(DataOutputStream o=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp),65536))){
        o.writeInt(CACHE_MAGIC);putString(o,acct);putString(o,kind);
        o.writeInt(d.cats.size());for(Cat c:d.cats){putString(o,c.id);putString(o,c.name);}
        o.writeInt(p.category.size());for(String c:p.category)putString(o,c);
        o.writeInt(p.count);int remaining=p.count;
        for(Page page:p.pages){int rows=Math.min(PAGE,remaining);o.writeInt(page.used);
          if(p.mapped==null)o.write(page.bytes,0,page.used);
          else {ByteBuffer from=p.mapped.duplicate();from.position(page.diskOffset);byte[] buf=new byte[Math.min(65536,page.used)];for(int left=page.used;left>0;){int n=Math.min(left,buf.length);from.get(buf,0,n);o.write(buf,0,n);left-=n;}}
          for(int i=0;i<rows;i++){o.writeShort(page.category[i]);o.writeInt(page.offset[i+1]);}remaining-=rows;}
      }
      if(tmp.length()>MAX_CACHE_BYTES||!tmp.renameTo(file))throw new IOException("Could not replace compact catalogue");
    } finally {tmp.delete();}
  }
  private static Data readSmallDisk(File file,String acct,String kind) throws IOException {
    long size=file.length();if(size<=0||size>MAX_CACHE_BYTES)throw new IOException("Invalid compact catalogue size");
    try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file),65536))){
      if(in.readInt()!=CACHE_MAGIC||!acct.equals(takeString(in))||!kind.equals(takeString(in)))throw new IOException("Wrong compact catalogue");
      Data out=new Data();PackedCatalogue p=new PackedCatalogue(acct,kind);out.items=p;
      int cats=bounded(in.readInt(),65535);for(int i=0;i<cats;i++)out.cats.add(new Cat(takeString(in),takeString(in)));
      int keys=bounded(in.readInt(),65535);for(int i=0;i<keys;i++){String key=takeString(in);if(p.categoryIds.put(key,i)!=null)throw new IOException("Repeated category key");p.category.add(key);}
      int rows=bounded(in.readInt(),MAX_ROWS);if(rows==0||keys==0)throw new IOException("Empty compact catalogue");
      long payload=0;
      for(int first=0;first<rows;first+=PAGE){
        int n=Math.min(PAGE,rows-first), bytes=bounded(in.readInt(),(int)MAX_CACHE_BYTES);
        payload+=bytes;if(payload>size||bytes<5*n)throw new IOException("Invalid compact page");
        Page page=new Page(false,false);page.bytes=new byte[bytes];page.used=bytes;in.readFully(page.bytes);
        for(int j=0;j<n;j++){
          int c=in.readUnsignedShort(),end=in.readInt();
          if(c>=keys||end<page.offset[j]+5||end>bytes||page.bytes[end-1]!=0)throw new IOException("Invalid compact row");
          page.category[j]=(short)c;page.offset[j+1]=end;
        }
        if(page.offset[n]!=bytes)throw new IOException("Invalid compact offsets");p.pages.add(page);
      }
      if(in.read()!=-1)throw new IOException("Unexpected compact trailing bytes");p.count=rows;return out;
    }
  }
  private static String takeString(ByteBuffer in) throws IOException {
    int n=bounded(in.getInt(),MAX_STRING);if(n>in.remaining())throw new IOException("Truncated compact string");
    byte[] b=new byte[n];in.get(b);return new String(b,UTF8);
  }
  static Data readDisk(File file,String acct,String kind) throws IOException {
    if(file.length()<512L*1024)return readSmallDisk(file,acct,kind);
    try(FileInputStream input=new FileInputStream(file);FileChannel fc=input.getChannel()){
      long length=fc.size();if(length<=0||length>MAX_CACHE_BYTES)throw new IOException("Invalid compact catalogue size");
      ByteBuffer in=fc.map(FileChannel.MapMode.READ_ONLY,0,length);
      if(in.getInt()!=CACHE_MAGIC||!acct.equals(takeString(in))||!kind.equals(takeString(in)))throw new IOException("Wrong compact catalogue");
      Data out=new Data();PackedCatalogue p=new PackedCatalogue(acct,kind);out.items=p;
      int cats=bounded(in.getInt(),65535);for(int i=0;i<cats;i++)out.cats.add(new Cat(takeString(in),takeString(in)));
      int keys=bounded(in.getInt(),65535);for(int i=0;i<keys;i++){String key=takeString(in);if(p.categoryIds.put(key,i)!=null)throw new IOException("Repeated category key");p.category.add(key);}
      int rows=bounded(in.getInt(),MAX_ROWS);if(rows==0||keys==0)throw new IOException("Empty compact catalogue");
      for(int first=0;first<rows;first+=PAGE){
        int n=Math.min(PAGE,rows-first),bytes=bounded(in.getInt(),(int)MAX_CACHE_BYTES);
        if(bytes<5*n||bytes>in.remaining()-n*6)throw new IOException("Invalid compact page");
        Page page=new Page(false,false);page.used=bytes;page.diskOffset=in.position();in.position(page.diskOffset+bytes);
        for(int j=0;j<n;j++){
          int c=in.getShort()&65535,end=in.getInt();
          if(c>=keys||end<page.offset[j]+5||end>bytes||in.get(page.diskOffset+end-1)!=0)throw new IOException("Invalid compact row");
          page.category[j]=(short)c;page.offset[j+1]=end;
        }
        if(page.offset[n]!=bytes)throw new IOException("Invalid compact offsets");p.pages.add(page);
      }
      if(in.hasRemaining())throw new IOException("Unexpected compact trailing bytes");p.count=rows;p.mapped=in;return out;
    }catch(java.nio.BufferUnderflowException|IllegalArgumentException malformed){throw new IOException("Invalid compact catalogue",malformed);}
  }
  boolean mapped(){return mapped!=null;}
  long estimatedBytes() {
    long n=128L*category.size(); for(Page p:pages)n+=(p.bytes==null?0:p.bytes.length)+1552+(account==null?512:0); return n;
  }
}
