import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.microedition.io.Connection;
import org.microemu.*;
import org.microemu.app.Headless;
import org.microemu.cldc.file.FileSystem;
import org.microemu.microedition.ImplFactory;
import org.microemu.microedition.io.*;

public class Maps extends Emu {
    static class Monitor extends ConnectorAdapter {
        volatile boolean locked;
        final List<String> paths=Collections.synchronizedList(new ArrayList<>());
        final ConnectorDelegate delegate=ImplFactory.getCGFImplementation("file:///store/");
        public Connection open(String name,int mode,boolean timeouts)throws IOException{
            paths.add(name);
            if(locked)throw new IOException("Unexpected storage access during map change");
            return delegate.open(name,mode,timeouts);
        }
    }
    static Object get(Object o,String name)throws Exception{
        var f=o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
    static void move(char key,int target)throws Exception{
        display.keyPressed(key);display.keyReleased(key);
        Object bench=display.getCurrent();
        long end=System.nanoTime()+8_000_000_000L;
        while(System.nanoTime()<end){
            Thread.sleep(3);
            Object a=get(bench,"atlas");
            if(a!=null && (int)get(a,"id")==target && !(boolean)get(bench,"busy") && !(boolean)get(bench,"dirty"))return;
        }
        throw new AssertionError("Cannot reach "+target);
    }
    // Compare the same JAR at two heap sizes. Only hashes leave the JVM.
    static void tiles(Object atlas,int heap)throws Exception{
        boolean bounded=get(atlas,"recent")!=null;
        if(bounded!=(heap==32))throw new AssertionError("wrong cache mode");
        Class<?> c=atlas.getClass();
        var load=c.getDeclaredMethod("load",int.class);
        var draw=c.getDeclaredMethod("draw",javax.microedition.lcdui.Graphics.class,
            int.class,int.class,int.class,int.class,int.class,int.class);
        var release=c.getDeclaredMethod("release");
        load.setAccessible(true);draw.setAccessible(true);release.setAccessible(true);
        byte[][] banks=(byte[][])get(get(atlas,"cache"),"maps");
        var buffer=javax.microedition.lcdui.Image.createImage(640,400);
        var g=buffer.getGraphics();
        int[] row=new int[640];
        var pixels=java.nio.ByteBuffer.allocate(4*640);
        var hash=java.security.MessageDigest.getInstance("SHA-256");
        var thread=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
        long bytes=0,nanos=0;
        int peak=0,images=0;
        for(int i=1;i<banks.length;i++)if(banks[i]!=null){
            load.invoke(atlas,i);
            for(int j=0;j<3;j++){
                if(j==2)release.invoke(atlas);
                g.setColor(0);g.fillRect(0,0,640,400);
                long start=thread.getCurrentThreadAllocatedBytes(),t=System.nanoTime();
                draw.invoke(atlas,g,0,0,j==1?960:864,j==1?832:924,320,200);
                nanos+=System.nanoTime()-t;
                bytes+=thread.getCurrentThreadAllocatedBytes()-start;
                int live=0;
                for(Object tile:(Object[])get(atlas,"frames"))if(tile!=null)live++;
                peak=Math.max(peak,live);
                for(int y=0;y<400;y++){
                    buffer.getRGB(row,0,640,0,y,640,1);
                    pixels.asIntBuffer().put(row);hash.update(pixels.array());
                }
                images++;
            }
        }
        if(images!=669 || (bounded?peak!=48:peak<=48))throw new AssertionError("coverage "+images+" peak "+peak);
        System.out.println("CACHE "+heap+" peak="+peak+" frames="+images+" allocated="+bytes+" draw_ms="+nanos/1000000+" "+HexFormat.of().formatHex(hash.digest()));
    }
    static void exercise()throws Exception{
        Path root=base.resolve("store/home/user/PALBerry");
        Headless.main(new String[]{"--resizableDevice","640","480","--rms","memory",
                Path.of(System.getProperty("pb.jad")).toUri().toString()});
        new FileSystem().registerImplementation(Map.of("fsRoot",base.toString()+"/"));
        Thread.sleep(1000);
        MIDletAccess midlet=MIDletBridge.getMIDletAccess();
        display=midlet.getDisplayAccess();
        Monitor monitor=new Monitor();
        ImplFactory.registerGCF("file",monitor);
        if(!Boolean.getBoolean("pb.old"))key('h');
        move('m',1);
        int heap=Integer.getInteger("pb.tiles",0);
        if(heap>0){
            midlet.pauseApp();Thread.sleep(200);
            tiles(get(display.getCurrent(),"atlas"),heap);
            return;
        }
        snap("map1");
        int opens=monitor.paths.size();
        System.out.println("Initial file operations: "+monitor.paths);
        for(String name:List.of("PAT.MKF","MAP.MKF","GOP.MKF")){
            if(monitor.paths.stream().filter(s->s.endsWith("/"+name)).count()!=1)
                throw new AssertionError("Expected exactly one open for "+name);
        }
        monitor.locked=true;
        Files.move(root,base.resolve("offline"));
        key('d');key('s');snap("pan");
        if(Files.mismatch(base.resolve("map1.png"),base.resolve("pan.png"))==-1)throw new AssertionError("pan");
        int id=1;
        for(int d:new int[]{1,-1}){
            for(int n=0;n<223;n++){
                do{id=1+(id-1+d+225)%225;}while(id==168||id==171);
                move(d==1?'n':'b',id);
                if(n==0 && d==1)snap("map2");
            }
            if(id!=1)throw new AssertionError("wrap");
        }
        midlet.pauseApp();Thread.sleep(200);midlet.startApp();Thread.sleep(300);
        key('m');
        if(!Boolean.getBoolean("pb.old"))key('h');
        move('m',1);snap("reenter");
        if(Files.mismatch(base.resolve("map1.png"),base.resolve("reenter.png"))!=-1)throw new AssertionError("M return");
        if(monitor.paths.size()!=opens)throw new AssertionError("Extra opens: "+monitor.paths);
        System.out.println("OK 446 transitions, pause/resume and menu reentry, 0 extra file opens");
        key('m');
        if(get(display.getCurrent(),"mapCache")==null)throw new AssertionError("lost cache");
        if(!Boolean.getBoolean("pb.old"))key('h');
        key('i');
        if(get(display.getCurrent(),"mapCache")!=null)throw new AssertionError("stale cache after import");
        key('q');
    }
    public static void main(String[] args){
        try{exercise();System.exit(0);}catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
