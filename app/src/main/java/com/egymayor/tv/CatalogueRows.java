package com.egymayor.tv;

import java.util.*;

/** Category and title lookup without materializing playback rows. */
interface CatalogueRows {
  String cat(int row);
  String account(int row);
  String id(int row);
  String name(int row);
  String art(int row);
  /** Case-insensitive substring search on the row's name. Implementations may search their own storage. */
  boolean nameContainsFolded(int row, String q);
}

/** Immutable prefix of provider blocks. Appending shares the earlier blocks, never their mutable display objects. */
final class AccountCatalogue extends AbstractList<Item> implements CatalogueRows,RandomAccess {
  final List<Block> blocks;
  final int[] ends;
  AccountCatalogue(List<Block> rows){blocks=new ArrayList<>(rows);ends=new int[blocks.size()];int end=0;for(int i=0;i<ends.length;i++){end+=blocks.get(i).rows.size();ends[i]=end;}}
  static final class Block {
    final Account provider;final List<Item> rows;final Map<String,String> categories=new HashMap<>();final String other;
    Block(Account a,Data d){provider=a;rows=d.items;for(Cat c:d.cats)categories.put(c.id,U.qcat(a.id,c.id));other=U.qcat(a.id,"Other");}
    String category(String s){String c=categories.get(s);return c==null?other:c;}
  }
  int block(int p){if(p<0||p>=size())throw new IndexOutOfBoundsException();int k=Arrays.binarySearch(ends,p+1);return k>=0?k:-k-1;}
  int local(int p,int k){return p-(k==0?0:ends[k-1]);}
  public int size(){return ends.length==0?0:ends[ends.length-1];}
  public String account(int p){return blocks.get(block(p)).provider.id;}
  public String cat(int p){int k=block(p),i=local(p,k);Block b=blocks.get(k);return b.category(b.rows instanceof CatalogueRows?((CatalogueRows)b.rows).cat(i):b.rows.get(i).cat);}
  public String id(int p){int k=block(p),i=local(p,k);List<Item> r=blocks.get(k).rows;return r instanceof CatalogueRows?((CatalogueRows)r).id(i):r.get(i).id;}
  public String name(int p){int k=block(p),i=local(p,k);List<Item> r=blocks.get(k).rows;return r instanceof CatalogueRows?((CatalogueRows)r).name(i):r.get(i).name;}
  public String art(int p){int k=block(p),i=local(p,k);List<Item> r=blocks.get(k).rows;return r instanceof CatalogueRows?((CatalogueRows)r).art(i):r.get(i).img;}
  public boolean nameContainsFolded(int p,String q){int k=block(p),i=local(p,k);List<Item> r=blocks.get(k).rows;
    if(r instanceof CatalogueRows)return ((CatalogueRows)r).nameContainsFolded(i,q);
    String n=r.get(i).name; return (n==null?"":n).toLowerCase(java.util.Locale.ROOT).contains(q);}
  public Item get(int p){int k=block(p);Block b=blocks.get(k);Item r=b.rows.get(local(p,k));if(!(b.rows instanceof PackedCatalogue))r=r.copy();r.acct=b.provider.id;r.cat=b.category(r.cat);return r;}
  AccountCatalogue ordered(List<Account> order){Map<String,Block> pending=new LinkedHashMap<>();List<Block> out=new ArrayList<>();for(Block b:blocks)pending.put(b.provider.id,b);for(Account a:order){Block b=pending.remove(a.id);if(b!=null)out.add(b);}out.addAll(pending.values());return new AccountCatalogue(out);}
  long heapEstimate(){long n=64;for(Block b:blocks)n+=b.rows instanceof PackedCatalogue?((PackedCatalogue)b.rows).estimatedBytes():512L*b.rows.size();return n;}
}
