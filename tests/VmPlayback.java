import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.*;
import javax.microedition.lcdui.Graphics;
import org.microemu.*;
import org.microemu.app.Headless;
import org.microemu.cldc.file.FileSystem;
import org.microemu.microedition.ImplFactory;

/** Private, in-memory replay of the shipped JAR. The game thread is paused.
 * Compare final state with a virtual clock, without rendering or input sleeps. */
public class VmPlayback extends Field {
    static Object story,f;
    static Method tick,advance,enter,contact,next,begin;
    static long clock;
    static Graphics screen;
    static Method paint;
    static List<Long> costs=new ArrayList<>(),frames=new ArrayList<>();
    static void render()throws Exception{
        long start=System.nanoTime();
        paint.invoke(play(),screen,640,480);
        frames.add(System.nanoTime()-start);
    }
    static int peak,tracks,steps;
    static int stat(String n)throws Exception{return (int)get(story,n);}
    static int[] vector(String n)throws Exception{return (int[])get(f,n);}
    static void arriveBattle()throws Exception{
        require(stat("battleFade")==1,"battle should start on the field");
        for(int i=1;i<16;i++){
            require(stat("battleFade")==i,"battle fade stage "+i);
            long at=(long)next.invoke(story,clock);
            require(at>clock && at-clock<=55,"entry deadline");
            tick.invoke(story,clock=at);
        }
        require(stat("battleFade")==0,"unfinished fade");
    }
    static void finish(int speed)throws Exception{
        boolean skipped=false;
        Object buffers=null;
        int pages=0;
        for(int i=0;stat("pc")!=0;i++){
            require(i<9000,"hang");
            Object talk=prop("talk");
            if(talk!=null){
                if(buffers==null)buffers=talk;
                require(buffers==talk,"dialogue buffers replaced");
                pages++;
            }
            if(!skipped && (speed==1 || speed==2 && pages==2)){
                advance.invoke(story,true);skipped=true;
            }else if(talk!=null)advance.invoke(story,false);
            if(prop("talk")!=null){
                if(speed==0)render();
                continue; // next page waits for another key
            }
            int before=stat("budget");
            long due=(long)next.invoke(story,clock);
            require(due!=Long.MAX_VALUE && due>0,"sleeping after key");
            clock=Math.max(clock,due);
            long start=System.nanoTime();
            boolean changed=(boolean)tick.invoke(story,clock);
            costs.add(System.nanoTime()-start);
            if(changed && speed==0)render();
            int used=before-stat("budget");
            peak=Math.max(peak,used);steps+=used;
            tracks=Math.max(tracks,stat("active"));
            require(used<=64,"dispatch limit "+used);
        }
        require(stat("active")==0,"actor left running");
    }
    static List<String> playRoute(int speed)throws Exception{
        Sweep.method(story,"reset").invoke(story);
        Method reset=Sweep.method(f,"reset",int.class);
        for(int i=1;i<vector("nx").length;i++)reset.invoke(f,i);
        Arrays.fill(vector("changed"),0);
        Arrays.fill((boolean[])get(f,"taken"),false);
        List<String> state=new ArrayList<>();
        Sweep.method(story,"wake").invoke(story);
        int[][] route={{1,1312,288},{3,1264,1360},{3,1136,1592},{3,1024,1664},
            {1,704,1104},{1,656,1128},{1,1248,1104},{3,1024,1664},{1,704,1104}};
        for(int part=1;part<=route.length;part++){
            int[] pos=route[part-1];
            if(part>1){
                enter.invoke(play(),pos[0],pos[1],pos[2],0);
                boolean ok=part==8?(boolean)Sweep.method(story,"useItem",int.class).invoke(story,272):
                    (boolean)contact.invoke(story,true);
                require(ok,"unreachable checkpoint "+part+" trigger="+stat("trigger"));
            }
            finish(speed);
            require(stat("part")==part,"part "+part+" "+prop("note"));
            StringBuilder s=new StringBuilder();
            for(String n:new String[]{"x","y","dir","fieldMusic"})s.append(val(n)).append(',');
            for(String n:new String[]{"cash","hero","innX","innY"})s.append(stat(n)).append(',');
            Object items=get(story,"items");
            s.append(Sweep.method(items,"count",int.class).invoke(items,272));
            for(String n:new String[]{"state","mode","changed","nx","ny"})
                {
                    var bytes=ByteBuffer.allocate(4*vector(n).length);
                    bytes.asIntBuffer().put(vector(n));
                    s.append(Arrays.toString(java.security.MessageDigest.getInstance("SHA-256").digest(bytes.array())));
                }
            state.add(s.toString());
        }
        require(stat("cash")==550,"wrong final reward");
        return state;
    }
    static void emit(int i,int... words)throws Exception{
        ByteBuffer code=ByteBuffer.wrap((byte[])get(f,"code")).order(ByteOrder.LITTLE_ENDIAN);
        code.position(8*i);
        for(int j=0;j<4;j++)code.putShort((short)(j<words.length?words[j]:0));
    }
    static void faultTests()throws Exception{
        // Only the ephemeral test copy of the program is changed here.
        int prior=stat("cash"),x=val("x"),pos=vector("nx")[20],old=vector("state")[20];
        int pc=vector("changed")[20];
        Object items=get(story,"items");
        for(int[] bad:new int[][]{{0x7fff},{4,105},{3,105},{0x49,55555,2},{0x24,20,65535}}){
            emit(100,0x1e,29);emit(101,0x49,20,0);emit(102,0x25,20,100);
            emit(103,0x1f,272);emit(104,0x6c,20,1,1);emit(105,bad);
            begin.invoke(story,20,100,0);finish(1);
            require(prop("note").toString().contains("stopped"),"fault not caught");
            require(stat("cash")==prior && val("x")==x && vector("nx")[20]==pos &&
                vector("state")[20]==old && vector("changed")[20]==pc && stat("part")==9 &&
                (int)get(items,"size")==0,"partial changes escaped");
        }
        // A stop exactly at the slice boundary must schedule the commit
        // without relying on a further key press or an ambient heartbeat.
        for(int n=200;n<263;n++)emit(n,0x15,0,0);
        emit(263,0);
        begin.invoke(story,20,200,0);finish(0);
        require(prop("note").equals(""),"boundary did not commit");
        emit(100,0x1e,-551,102);emit(101,0x7fff);
        emit(102,0x58,272,1,104);emit(103,0x7fff);
        emit(104,0x94,20,old,106);emit(105,0x7fff);
        emit(106,0x95,1,108);emit(107,0x7fff);
        emit(108,0x20,272,1,110);emit(109,0x7fff);
        emit(110,0x1e,-30);emit(111,0x8f);emit(112,0);
        begin.invoke(story,20,100,0);finish(1);require(stat("cash")==260,"conditional flow");
        System.out.println("PASS unknown opcode, recursive call, runaway loop, bad event/PC rollback and branches");
    }
    static void test()throws Exception{
        Headless.main(new String[]{"--resizableDevice","640","480","--rms","file",
            Path.of(System.getProperty("pb.jad")).toUri().toString()});
        diskProfile();
        new FileSystem().registerImplementation(Map.of("fsRoot",base.toString()+"/"));
        Thread.sleep(1100);
        display=MIDletBridge.getMIDletAccess().getDisplayAccess();bench=display.getCurrent();
        Monitor monitor=new Monitor();ImplFactory.registerGCF("file",monitor);
        if(Boolean.getBoolean("pb.bb9900"))
            org.microemu.app.util.MIDletSystemProperties.setProperty("microedition.platform","BlackBerry9900/7.1.0.714");
        String settings=System.getProperty("pb.settings");
        if(settings!=null){SettingsTest.run(settings,monitor);return;}
        String logTest=System.getProperty("pb.logTest");
        if(logTest!=null && BattleLogTest.home(logTest,monitor))return;
        show('g');monitor.locked=true;
        if(Boolean.getBoolean("pb.score")){ScoreTest.run(monitor);return;}
        int opens=monitor.paths.size();key('m');MIDletBridge.getMIDletAccess().pauseApp();Thread.sleep(200);
        require(!(boolean)get(bench,"playing"),"must be paused");
        story=prop("story");f=prop("f");
        System.out.println("Media in RAM="+get(prop("files"),"resident"));
        if(Boolean.getBoolean("pb.diskRms"))require(!(boolean)get(prop("files"),"resident"),"not exercising RMS");
        if(!Boolean.getBoolean("pb.natural")){
            Sweep.method(play(),"change").invoke(play());
            require(prop("opening")==null,"still at title");
        }
        screen=(Graphics)get(bench,"graph");
        paint=Sweep.method(play(),"paint",Graphics.class,int.class,int.class);
        tick=Sweep.method(story,"tick",long.class);
        next=Sweep.method(story,"nextTick",long.class);
        contact=Sweep.method(story,"contact",boolean.class);
        advance=Sweep.method(story,"advance",boolean.class);
        begin=Sweep.method(story,"begin",int.class,int.class,int.class);
        enter=Sweep.method(play(),"enter",int.class,int.class,int.class,int.class);
        clock=System.currentTimeMillis();
        if(Boolean.getBoolean("pb.movies") || Boolean.getBoolean("pb.transitions")){
            TransitionTest.verify(Boolean.getBoolean("pb.movies"));
            require(monitor.paths.size()==opens,"transitions reopened files");return;
        }
        if(logTest!=null){BattleLogTest.check(logTest,monitor,opens);return;}
        if(Boolean.getBoolean("pb.duel")){DuelTest.run();require(monitor.paths.size()==opens,"battle reopened files");return;}
        // Optional two-process upgrade test. The first JVM runs the previous
        // release against a fresh RMS directory, the second loads those bytes.
        if(Boolean.getBoolean("pb.natural")){
            NaturalWalk.run();
            require(monitor.paths.size()==opens,"field files reopened");
            return;
        }
        if(Boolean.getBoolean("pb.world") && !Boolean.getBoolean("pb.old")){
            // Seed before reading the old slot. Once a save has its own
            // combat state the normal load code must take precedence.
            Object ai=get(get(story,"battle"),"ai");
            ((java.util.Random)get(ai,"random")).setSeed(Long.getLong("pb.seed",9900L)+1);
            Sweep.method(ai,"seedBattle").invoke(ai);
        }
        if(Boolean.getBoolean("pb.old")){
            // Hidden training starts with random values in the old game too.
            // Replaying just the pier's combat state leaves those uncontrolled.
            if(System.getenv("PB_OLD_DICE")!=null){
                Object ai=get(get(story,"battle"),"ai");
                ((java.util.Random)get(ai,"random")).setSeed(Long.getLong("pb.seed",9900L)+1);
            }
            playRoute(1);
            require(stat("part")==9 && monitor.paths.size()==opens,"old errand");
            if(Boolean.getBoolean("pb.world")){
                // Reproduce a particular old combat stream in a disposable
                // fixture. The upgraded client still has to load it via RMS.
                HarborTest.route(1);
                String dice=System.getenv("PB_OLD_DICE");
                if(dice!=null){
                    Commands.put(get(get(story,"battle"),"ai"),"dice",Integer.parseInt(dice));
                    Sweep.method(play(),"checkpoint").invoke(play());
                }
                System.out.println("PASS old JAR saved pier");
            }else System.out.println("PASS previous release saved the errand");
            return;
        }
        if(Boolean.getBoolean("pb.restart")){
            HarborTest.init();Commands.put(play(),"slot",1);
            HarborTest.send('L');HarborTest.send('W');HarborTest.send(' ');
            require(prop("loading")!=null && val("slot")==4,"prior auto slot");
            HarborTest.pump();
            if(Boolean.getBoolean("pb.world")){
                require(stat("part")==16,"prior pier");
                String dice=System.getenv("PB_OLD_DICE");
                if(dice!=null)require(Commands.n(get(get(story,"battle"),"ai"),"dice")==Integer.parseInt(dice),"combat stream changed on load");
                CampaignTest.runCampaign();
                require(monitor.paths.size()==opens,"reopened files after upgrade");
                return;
            }
            require(stat("part")==9 && stat("cash")==550,"prior errand");
            HarborTest.route(1);
            require(monitor.paths.size()==opens,"reopened files after upgrade");
            System.out.println("PASS previous errand via RMS to current pier");
            return;
        }
        if(Boolean.getBoolean("pb.world")){
            playRoute(1);HarborTest.route(1);CampaignTest.runCampaign();
            require(monitor.paths.size()==opens,"field files reopened");return;
        }
        FieldHints.opening();
        List<String> normal=playRoute(0);
        List<String> harbor=HarborTest.route(0);
        for(int i=1;i<=2;i++){
            List<String> skipped=playRoute(i);
            require(harbor.equals(HarborTest.route(i)),"harbor mode "+i);
            for(int j=0;j<normal.size();j++)require(normal.get(j).equals(skipped.get(j)),
                "mode "+i+" diverged at checkpoint "+(j+1));
        }
        Collections.sort(costs);
        System.out.println("PASS normal, skip, mixed: 16 equal checkpoints, active NPC peak="+tracks+
            " dispatch peak="+peak+" ticks="+costs.size()+" total steps="+steps+
            " desktop VM tick p95_us="+costs.get(costs.size()*95/100)/1000+
            " max_us="+costs.get(costs.size()-1)/1000+" (no rendering)");
        Collections.sort(frames);
        System.out.println("Desktop 640x480 paints="+frames.size()+" p95_us="+
            frames.get(frames.size()*95/100)/1000+" max_us="+frames.get(frames.size()-1)/1000+
            " (no physical display flush)");
        HarborTest.battles();
        HarborTest.contacts();
        playRoute(1);
        faultTests();
        Commands.exercise();
        require(monitor.paths.size()==opens,"storage reopened");
    }
    public static void main(String[] args){
        try{test();if(FieldHints.audit)FieldHints.report();System.exit(0);}catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
}
