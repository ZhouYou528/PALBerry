import java.io.*;
import java.util.*;
import java.util.zip.ZipFile;
import javax.microedition.rms.RecordStore;

/** Compare every decoded frame with the in-memory path. Corruption is
 * injected only into a temporary emulator RMS, after the comparison. */
final class MovieTest extends VmPlayback {
    static void run()throws Exception{
        Object files=prop("files"),pages=get(files,"movies"),codec=get(prop("map"),"codec");
        require(pages!=null,"test needs paged ZIP");
        var source=Arrays.stream(pages.getClass().getDeclaredMethods()).filter(m->m.getName().equals("movie")).findFirst().get();
        source.setAccessible(true);
        var constructor=source.getReturnType().getDeclaredConstructor(byte[].class,source.getParameterTypes()[1]);
        constructor.setAccessible(true);
        // Play each movie over the opening room, with a pickup in P range.
        // Keep the script active even on the last frame when mode drops to 0.
        Sweep.method(story,"wake").invoke(story);
        Object effects=get(story,"effects"),vm=get(story,"main");
        var execute=Sweep.method(effects,"execute",int.class,vm.getClass(),boolean.class,long.class);
        var update=Sweep.method(effects,"update",long.class,boolean.class);
        require(stat("pc")!=0 && prop("talk")==null,"opening gap");
        int held=val("fieldMusic");
        int movies=0,frames=0,max=0;
        try(var zip=new ZipFile(base.resolve("store/home/user/PALBerry/PAL_DOS.zip").toFile())){
            var entry=zip.stream().filter(i->i.getName().toUpperCase(Locale.ROOT).endsWith("RNG.MKF")).findFirst().get();
            try(var in=new DataInputStream(zip.getInputStream(entry))){
                int[] offsets=new int[Integer.reverseBytes(in.readInt())/4];
                offsets[0]=offsets.length*4;
                for(int i=1;i<offsets.length;i++)offsets[i]=Integer.reverseBytes(in.readInt());
                for(int id=0;id+1<offsets.length;id++){
                    int n=offsets[id+1]-offsets[id];
                    if(n==0)continue;
                    max=Math.max(max,n);
                    Object whole=constructor.newInstance(in.readNBytes(n),codec);
                    Commands.put(vm,"a",id);
                    execute.invoke(effects,0x36,vm,false,clock);
                    for(String arg:new String[]{"a","b","c"})Commands.put(vm,arg,0);
                    execute.invoke(effects,0x37,vm,false,clock);
                    Object paged=get(effects,"movie");
                    var advance=Sweep.method(whole,"advance",int.class);
                    int count=(int)get(whole,"frames");
                    require(count==(int)get(paged,"frames"),"frame count");
                    for(int j=1;j<=count;j++){
                        advance.invoke(whole,j);
                        require((boolean)update.invoke(effects,clock+=100,false),"movie tick");
                        require(Arrays.equals((byte[])get(whole,"frame"),(byte[])get(paged,"frame")),"movie "+id+" frame "+j);
                        FieldHints.locked();
                        TransitionTest.quiet(held,"movie "+id+" frame "+j);
                        frames++;
                    }
                    movies++;
                }
            }
        }
        require(movies==12 && frames>1400 && max>1048576,"movie coverage");
        System.out.println("PASS "+movies+" movies "+frames+" identical indexed frames, no field hints, largest entry "+max);
        // First movie crosses a page boundary. Its header must stay readable
        // when the next page fails, and advancing into that page must fail.
        RecordStore store=RecordStore.openRecordStore("PBmedia13.1",false);
        try{
            byte[] b=store.getRecord(1);b[b.length-1]^=1;store.setRecord(1,b,0,b.length);
        }finally{store.closeRecordStore();}
        Object bad=source.invoke(pages,0,codec);
        try{
            Sweep.method(bad,"advance",int.class).invoke(bad,(int)get(bad,"frames"));
            throw new AssertionError("bad media page accepted");
        }catch(java.lang.reflect.InvocationTargetException e){
            if(!(e.getCause() instanceof IOException))throw e;
        }
        System.out.println("PASS deferred read and damaged RMS page rejected");
    }
}
