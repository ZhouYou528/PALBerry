import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Path;
import javax.microedition.io.Connection;
import org.microemu.*;
import org.microemu.app.Headless;
import org.microemu.microedition.ImplFactory;
import org.microemu.microedition.io.ConnectorAdapter;

/** Measure only the canvas loop. No real files, network or device power estimates. */
public class Idle extends Maps {
    static final ThreadMXBean threads=ManagementFactory.getThreadMXBean();
    static Thread canvas;
    static Object bench,ui;
    static boolean baseline;
    static void sample(String label) throws Exception {
        Thread.sleep(350);
        long id=canvas.getId();
        long waits=threads.getThreadInfo(id).getWaitedCount();
        int frame=(int)get(ui,"tick");
        long cpu=threads.getThreadCpuTime(id);
        Thread.sleep(2000);
        long used=threads.getThreadCpuTime(id)-cpu;
        int drawn=(int)get(ui,"tick")-frame;
        var info=threads.getThreadInfo(id);
        long extra=info.getWaitedCount()-waits;
        System.out.println(label+" 2s: launcherFrames="+drawn+" newWaits="+extra+
            " cpuMillis="+(used/1000000.0)+" state="+info.getThreadState());
        if(!baseline && (drawn!=0 || extra!=0 || info.getThreadState()!=Thread.State.WAITING))
            throw new AssertionError("not dormant: "+label);
    }
    static void lifecycle(String method)throws Exception{
        var call=bench.getClass().getDeclaredMethod(method);
        call.setAccessible(true);call.invoke(bench);
    }
    static void exercise(Path descriptor)throws Exception{
        Headless.main(new String[]{"--resizableDevice","640","480","--rms","memory",descriptor.toUri().toString()});
        Thread.sleep(3200);
        MIDletAccess midlet=MIDletBridge.getMIDletAccess();
        display=midlet.getDisplayAccess();
        bench=display.getCurrent();ui=get(bench,"ui");
        for(var entry:Thread.getAllStackTraces().entrySet())
            for(StackTraceElement e:entry.getValue())
                if(e.getClassName().equals(bench.getClass().getName()) && e.getMethodName().equals("run"))
                    canvas=entry.getKey();
        if(canvas==null)throw new AssertionError("canvas not found");
        sample("launcher");
        midlet.pauseApp();sample("pauseApp");midlet.startApp();
        key('h');
        if(!(boolean)get(ui,"help"))throw new AssertionError("key after resume");
        sample("help");
        lifecycle("hideNotify");sample("hideNotify");lifecycle("showNotify");
        key('h');if((boolean)get(ui,"help"))throw new AssertionError("key after show");
        ImplFactory.registerGCF("socket",new ConnectorAdapter(){
            public Connection open(String uri,int mode,boolean timeout)throws IOException{
                throw new SecurityException("test denial");
            }
        });
        key('u');
        Object updater=get(bench,"update");
        for(int i=0;i<240 && get(updater,"work")!=null;i++)Thread.sleep(50);
        if(!((String)get(updater,"status")).contains("Access denied"))throw new AssertionError("test fixture");
        sample("update result");
        key('x');if(get(bench,"update")!=null)throw new AssertionError("key not handled");
        for(int i=0;i<15;i++){
            midlet.pauseApp();midlet.startApp();
            lifecycle("hideNotify");lifecycle("showNotify");
        }
        key('h');if(!(boolean)get(ui,"help"))throw new AssertionError("rapid resume");
        key('q');canvas.join(2000);
        if(canvas.isAlive())throw new AssertionError("exit did not wake main loop");
        System.out.println("PASS idle lifecycle, wake and exit");
    }
    public static void main(String[] args){
        try{baseline=args.length>1;exercise(Path.of(args[0]));System.exit(0);}
        catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
