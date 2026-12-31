import java.nio.file.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.zip.CRC32;
import javax.microedition.rms.*;
import org.microemu.*;
import org.microemu.app.Headless;
import org.microemu.cldc.file.FileSystem;
import org.microemu.microedition.ImplFactory;
import org.microemu.util.ExtendedRecordListener;

/** Only touches the temporary emulator profile constructed by saves.py. */
public class SaveMenuTest extends Field {
    static final String prefix="PB.DOS1.";
    static final Path folder=base.resolve("store/home/user/PALBerry");
    static byte[] raw(String suffix)throws Exception{
        RecordStore s=RecordStore.openRecordStore(prefix+suffix,false);
        try{return s.getRecord(1);}finally{s.closeRecordStore();}
    }
    static void same(String suffix,byte[] expected)throws Exception{
        require(Arrays.equals(expected,raw(suffix)),"changed "+suffix);
    }
    static void keys(String keys)throws Exception{
        for(char c:keys.toCharArray()){
            key(c);
            for(int i=0;i<600 && (boolean)get(bench,"busy");i++)Thread.sleep(30);
            require(!(boolean)get(bench,"busy"),"stuck");
        }
    }
    static Object menu()throws Exception{return get(bench,"saves");}
    static void success()throws Exception{
        require(!(boolean)get(menu(),"bad") && (int)get(menu(),"mode")==0,"operation "+get(menu(),"note"));
    }
    static void seed()throws Exception{
        show('g');keys(" tk ");check(4,1072,1032);
        keys("tks ");require(val("scene")!=4 && !Arrays.equals(raw("1"),raw("2")),"distinct saves");
        // Synthetic automatic slot containing the old writer's second payload.
        byte[] b=raw("2");RecordStore copy=RecordStore.openRecordStore(prefix+"4",true);
        copy.addRecord(b,0,b.length);copy.closeRecordStore();keys("mq");
        System.out.println("PASS previous JAR creates two distinct manual slots");
    }
    static final class Fault implements ExtendedRecordListener {
        boolean hit;
        public void recordStoreEvent(int kind,long time,String name){}
        public void recordAdded(RecordStore store,int id){}
        public void recordChanged(RecordStore store,int id){}
        public void recordDeleted(RecordStore store,int id){}
        public void recordEvent(int event,long time,RecordStore store,int id){
            try{
                if(!hit && event==RECORD_CHANGE && store.getName().equals(prefix+"2")){
                    hit=true;throw new IllegalStateException("simulated failure after RMS write");
                }
            }catch(RecordStoreException e){throw new AssertionError(e);}
        }
    }
    static void migration()throws Exception{
        byte[] one=raw("1"),two=raw("2"),auto=raw("4");
        keys("hl");require(menu()!=null,"vault");snap("slots");
        keys("bx");same("1",one);
        keys("by");success();same("Keep.1",one);snap("backed-up");
        keys("rd");snap("restore");keys(" x");same("2",two);
        Fault fault=new Fault();
        MIDletBridge.getRecordStoreManager().setRecordListener(fault);
        keys("rdy");
        MIDletBridge.getRecordStoreManager().setRecordListener(null);
        require(fault.hit && (boolean)get(menu(),"bad"),"write failure injection");
        same("2",two);same("2B",two);keys("x");
        System.out.println("PASS cancelled write, verified undo and post-write failure rollback");
        keys("rdy");success();same("2",one);same("2B",two);
        keys("py");success();same("2",two);same("Keep.1",one);
        keys("wee");success();
        Path file=folder.resolve("Save1.pbs"),bad=folder.resolve("Save2.pbs");
        require(Files.mismatch(file,bad)==-1,"exports differ");
        byte[] b=Files.readAllBytes(bad);b[b.length-1]^=1;Files.write(bad,b);
        keys("iy");require((boolean)get(menu(),"bad"),"corruption");same("1",one);keys("x");
        Files.write(bad,new byte[16]);keys("iy");require((boolean)get(menu(),"bad"),"short file");keys("x");
        b=Files.readAllBytes(file);b[22+12]=99;
        CRC32 sum=new CRC32();sum.update(b,22,b.length-22);ByteBuffer.wrap(b).putInt(18,(int)sum.getValue());
        Files.write(bad,b);keys("iy");require((boolean)get(menu(),"bad"),"invalid direction");same("1",one);keys("x");
        keys("isa");snap("import-confirm");keys("y");success();same("3",one);
        keys("sby");success();same("Keep.4",auto);keys("ray");success();same("3",auto);
        same("4",auto);same("1",one);same("2",two);
        System.out.println("PASS independent backup, restore, previous copy, duplicate exports, CRC, truncation, semantic validation, auto source");
        keys("xxq");
    }
    static void reload()throws Exception{
        same("1",raw("Keep.1"));same("2",raw("4"));same("3",raw("4"));
        show('g');keys(" s ");keys(" ");check(4,1072,1032);
        Object session=play();keys("mhlrdy");success();same("2",raw("1"));
        keys("xxg");require(play()==session && (boolean)get(bench,"playing"),"changed active session");check(4,1072,1032);
        keys("mq");System.out.println("PASS restart, legacy slot load, active-game restore and resume");
    }
    public static void main(String[] args){
        try{
            Headless.main(new String[]{"--resizableDevice","640","480","--rms","file",Path.of(args[0]).toUri().toString()});
            diskProfile();new FileSystem().registerImplementation(Map.of("fsRoot",base.toString()+"/"));
            Thread.sleep(1150);display=MIDletBridge.getMIDletAccess().getDisplayAccess();bench=display.getCurrent();
            if(args[1].equals("seed"))seed();else if(args[1].equals("migration"))migration();else reload();
            System.exit(0);
        }catch(Throwable err){err.printStackTrace();System.exit(1);}
    }
}
