import java.io.*;
import java.nio.file.*;
import pb.*;

public final class CoreTest implements Bundle.Store {
    private final File zip;
    private final boolean simulate;
    private boolean started, finished, aborted;
    private int count,total;
    private CoreTest(File f,boolean simulate){zip=f;this.simulate=simulate;}
    public long size(){return zip.length();}
    public InputStream open()throws IOException{return new FileInputStream(zip);}
    public void begin(int expected){started=true;total=expected;}
    public OutputStream create(String leaf){
        check(!leaf.contains("/") && !leaf.contains("..") && leaf.equals(leaf.toUpperCase()),"leaf");
        return OutputStream.nullOutputStream();
    }
    public void progress(String leaf,int n,int max)throws IOException{
        check(n>count && n<=max && max==total,"progress");
        count=n;
        if(simulate && n>=32768)throw new IOException("Interrupted storage");
    }
    public void commit(){check(total==count,"size");finished=true;}
    public void abort(){aborted=true;}
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    private static void zipTest(String arg)throws Exception{
        File input=new File(arg);
        String name=input.getName();
        boolean good=name.startsWith("pass"), simulate=name.startsWith("stop");
        CoreTest dest=new CoreTest(input,simulate);
        Bundle bundle=new Bundle(dest,false);
        try{
            bundle.run();
            check(good && dest.finished && !dest.aborted && dest.started && bundle.files()>=15,"unexpected accept "+name);
            System.out.println("OK  "+name+"  "+bundle.files()+" files  "+bundle.bytes()+" bytes");
        }catch(IOException ex){
            if(good)throw new IOException(name,ex);
            check(!dest.finished && dest.aborted==dest.started,"rollback "+name);
            if(simulate)check(dest.aborted && dest.count>=32768,"no interrupted write");
            System.out.println("OK  "+name+"  rejected / "+ex);
        }
    }
    private static void badIndex(byte[] data,int size,int limit)throws IOException{
        try{
            MapData.archive(new ByteArrayInputStream(data),size,limit);
            throw new AssertionError("Invalid MKF accepted");
        }catch(IOException expected){}
    }
    private static void archiveTest()throws IOException{
        byte[] input={16,0,0,0,16,0,0,0,19,0,0,0,21,0,0,0,11,12,13,21,22};
        ByteArrayInputStream in=new ByteArrayInputStream(input){
            public synchronized int read(byte[] b,int off,int len){
                return super.read(b,off,Math.min(len,2));
            }
        };
        byte[][] data=MapData.archive(in,input.length,1024);
        check(in.available()==0 && data.length==3 && data[0]==null,"index");
        check(data[1].length==3 && data[1][2]==13 && data[2][0]==21,"cached chunks");
        check(java.util.Arrays.equals(data[2],new byte[]{21,22}),"last payload");
        badIndex(input,21,20);
        badIndex(input,20,21);
        badIndex(input,22,22);
        badIndex(java.util.Arrays.copyOf(input,19),21,21);
        for(int[] change:new int[][]{{0,15},{4,12},{8,22},{8,-1},{12,20}}){
            byte[] bad=input.clone();
            bad[change[0]]=(byte)change[1];
            badIndex(bad,21,21);
        }
        System.out.println("OK  MKF cache, short reads, empty chunks, limits and rejected indexes");
    }
    public static void main(String[] args)throws Exception{
        archiveTest();
        int tries=0;
        for(int x=-900;x<900;x+=3)for(int n=0;n<3000;n+=181){
            check(Kernel.translatedRun(x,n)==Kernel.javaRun(x,n),"translated C");
            tries++;
        }
        System.out.println("OK  "+tries+" Cibyl / Java comparisons");
        FrameStats stats=new FrameStats();
        for(int i=1;i<=100;i++)stats.record(0,0,0,i,256000,1);
        check(stats.p95()==95 && stats.fps().equals("19.8") && stats.report("test").contains("over50=50"),"frame totals");
        FrameStats longTail=new FrameStats();
        for(int i=0;i<40;i++)longTail.record(10,20,1,i<37?31:3500,4500,1);
        check(longTail.tail().equals(">1000"),"overflow");
        System.out.println("OK  combined frame histogram, deadline count, overflow and FPS");
        new Sample().check();
        System.out.println("OK  built-in self-test");
        for(String file:args)zipTest(file);
    }
}
