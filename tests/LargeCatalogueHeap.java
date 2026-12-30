import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

class LargeCatalogueHeap {
  static final int MOVIES=218262,SERIES=82738;
  static final Runtime RT=Runtime.getRuntime();
  static long heap(){return RT.totalMemory()-RT.freeMemory();}
  static void fixture(File f,int n,String type)throws IOException{
    try(BufferedWriter w=new BufferedWriter(new FileWriter(f))){
      for(int i=0;i<100;i++)w.write("C\tcat"+i+"\tFixture category "+i+"\n");
      for(int i=0;i<n;i++)w.write("I\t"+(i+100000)+"\tcat"+(i%100)+"\t\t"+type+"\t\tFixture catalogue title number "+i+"\thttps://example.invalid/posters/fixture-"+type+"-"+i+".jpg\n");
    }
  }
  static Data load(File f,String type,boolean packed)throws Exception{
    Data d=new Data();if(packed)d.items=new PackedCatalogue("fixture-account",type);
    try(BufferedReader r=new BufferedReader(new FileReader(f),65536)){PackedCatalogue.appendTsv(r,d);}
    if(packed)((PackedCatalogue)d.items).seal();return d;
  }
  static int[] derive(Data d,boolean packed){
    HashMap<String,Integer> counts=new HashMap<>(); int[] visible=new int[d.items.size()];
    List<Item> duplicate=packed?null:new ArrayList<>();
    for(int i=0;i<d.items.size();i++){
      String c;
      if(packed)c=((PackedCatalogue)d.items).cat(i);
      else{Item x=d.items.get(i);duplicate.add(x);c=x.cat;}
      counts.put(c,counts.getOrDefault(c,0)+1);visible[i]=i;
    }
    if(counts.size()!=100)throw new AssertionError(counts);
    for(int i=0;i<Math.min(24,visible.length);i++)if(d.items.get(visible[i]).name.isEmpty())throw new AssertionError();
    return visible;
  }
  public static void main(String[] args)throws Exception{
    boolean packed=args[0].equals("packed"); File dir=new File(args[1]);dir.mkdirs();
    File series=new File(dir,"series.tsv"), movies=new File(dir,"movie.tsv");
    if(!series.isFile())fixture(series,SERIES,"series");if(!movies.isFile())fixture(movies,MOVIES,"movie");
    System.gc(); Thread.sleep(100); long base=heap();AtomicLong peak=new AtomicLong(base);
    Thread sampler=new Thread(()->{while(true){peak.accumulateAndGet(heap(),Math::max);try{Thread.sleep(2);}catch(InterruptedException e){return;}}});sampler.setDaemon(true);sampler.start();
    try {
      Data s=load(series,"series",packed),m=null,current=s;
      if(derive(s,packed).length!=SERIES)throw new AssertionError();
      for(boolean movie:new boolean[]{true,false,true,false}){
        long at=System.nanoTime();
        if(movie){if(m==null)m=load(movies,"movie",packed);current=m;if(packed)s=null;}
        else{if(s==null)s=load(series,"series",packed);current=s;if(packed)m=null;}
        int[] index=derive(current,packed); if(index.length!=(movie?MOVIES:SERIES))throw new AssertionError();
        System.out.printf(Locale.US,"%s %s %.1fms heap %.1f MiB peak %.1f cap %.1f base %.1f%n",args[0],movie?"S>M":"M>S",(System.nanoTime()-at)/1e6,heap()/1048576.0,peak.get()/1048576.0,RT.maxMemory()/1048576.0,base/1048576.0);
      }
    } catch(OutOfMemoryError e){System.out.println("Data-load OOM with capped heap");throw e;} finally{sampler.interrupt();}
  }
}
