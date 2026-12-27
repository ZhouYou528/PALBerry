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
    public static void main(String[] args)throws Exception{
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
