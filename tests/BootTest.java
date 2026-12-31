import java.nio.file.*;
import java.util.*;
import org.microemu.*;
import org.microemu.app.Headless;
import org.microemu.cldc.file.FileSystem;
import org.microemu.microedition.ImplFactory;
import javax.microedition.rms.RecordStore;
import javax.microedition.lcdui.*;

/** One process per run. File RMS is reused across versions, while the app JVM is not. */
public final class BootTest extends Field {
    static void tap(int code){display.keyPressed(code);display.keyReleased(code);}
    static void test()throws Exception{
        String mode=System.getProperty("test.boot");
        boolean write=mode.equals("write"), early=mode.equals("read");
        Headless.main(new String[]{"--resizableDevice","640","480","--rms","file",
                Path.of(System.getProperty("pb.jad")).toUri().toString()});
        diskProfile();
        new FileSystem().registerImplementation(Map.of("fsRoot",base.toString()+"/"));
        Thread.sleep(1050);
        display=MIDletBridge.getMIDletAccess().getDisplayAccess();bench=display.getCurrent();
        Monitor io=new Monitor();ImplFactory.registerGCF("file",io);
        if(mode.equals("damaged")){
            RecordStore store=RecordStore.openRecordStore("PBTitle1",false);
            byte[] rec=store.getRecord(1);rec[19]^=1;
            store.setRecord(1,rec,0,rec.length);store.closeRecordStore();
        }
        tap('g');
        long start=System.nanoTime();
        boolean selected=false;
        for(int i=0;i<12000;i++){
            if(early && !selected && get(bench,"boot")!=null){
                tap('s');tap(' ');selected=true;
                if(Boolean.getBoolean("test.frames")){Thread.sleep(70);snap("bootselect");}
            }
            if((boolean)get(bench,"playing") && !(boolean)get(bench,"busy"))break;
            Thread.sleep(2);
        }
        System.out.println("Mode "+mode+": "+get(bench,"timing")+" wall="+((System.nanoTime()-start)/1000000));
        require((boolean)get(bench,"playing"),"load");
        require(io.paths.size()==1 && io.paths.get(0).endsWith("/PAL_DOS.zip"),"unexpected file connections "+io.paths);
        io.locked=true;
        require(early==(boolean)get(prop("files"),"quick"),"cache state");
        require((write||early||mode.equals("changed"))==(boolean)get(prop("files"),"nativeZip"),"codec or fallback");
        if(early){
            require(selected && val("panel")==2,"early load selection");
            key(' ');check(4,1072,1032);
            require(((boolean[])get(prop("f"),"taken"))[110],"save migrated");
            key('t');key('t');key('t');key('t');key('t');key('t');
        }else if(write){
            key(' ');key('t');key('f');key(' ');check(4,1152,1632);
            key('p');key('x');require(((boolean[])get(prop("f"),"taken"))[110],"pickup");
            key('t');key('t');check(4,1072,1032);
            key('k');key(' ');
        }else {
            require(!(boolean)get(prop("opening"),"menu"),"fallback to startup");
            key(' ');key('s');key(' ');key(' ');check(4,1072,1032);
            require(((boolean[])get(prop("f"),"taken"))[110],"save survived invalid cache");
        }
        require(io.paths.size()==1,"storage reopened");
        key('m');key('q');System.out.println("PASS boot "+mode);
    }
    public static void main(String[] args){
        try{test();System.exit(0);}catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
