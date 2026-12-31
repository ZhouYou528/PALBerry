import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.microemu.*;
import org.microemu.app.Headless;
import org.microemu.cldc.file.FileSystem;
import org.microemu.microedition.ImplFactory;

/** End-to-end test using local data supplied to the runner; never packages private inputs. */
public class Field extends Maps {
    // Optional disk-backed heap profile. MicroEmu 2.0.4 keeps every closed
    // store alive via testOpenRecordStores. Keep all open stores and save
    // slots intact. Run the stock emulator as a separate regression.
    static void diskProfile()throws Exception{
        if(!Boolean.getBoolean("pb.diskRms"))return;
        var manager=MIDletBridge.getRecordStoreManager();
        var field=manager.getClass().getDeclaredField("testOpenRecordStores");
        field.setAccessible(true);
        field.set(manager,new Hashtable<Object,Object>(){
            public synchronized Object put(Object k,Object v){
                entrySet().removeIf(e->e.getKey().toString().contains("PBmedia") &&
                    !((org.microemu.util.RecordStoreImpl)e.getValue()).isOpen());
                return super.put(k,v);
            }
        });
        System.out.println("Heap profile with disk-backed closed media stores");
    }
    static Object bench;
    static Object play(){try{return get(bench,"play");}catch(Exception e){throw new RuntimeException(e);}}
    static Object prop(String name)throws Exception{return get(play(),name);}
    static int val(String name)throws Exception{return (int)prop(name);}
    static void require(boolean pass,String what)throws Exception{
        if(!pass){snap("failure");throw new AssertionError(what);}
    }
    // Compare the rendered X key in the top band against every possible
    // duplicate in the bottom band. The first eight columns are the system X.
    static int mask(java.awt.image.BufferedImage img,int x,int y){
        int bits=0;
        for(int j=0;j<8;j++)if(((img.getRGB(x+j,y)>>16)&255)>180)bits|=1<<j;
        return bits;
    }
    static void checkHint(String name)throws Exception{
        var img=javax.imageio.ImageIO.read(base.resolve(name+".png").toFile());
        int rows=0;
        for(int y=8;y<33;y++)if(mask(img,500,y)!=0)rows++;
        require(rows>=7,name+" missing upper-right key");
        for(int x=16;x<465;x++){
            boolean match=true;
            for(int y=8;y<33;y++)if(mask(img,500,y)!=mask(img,x,440+y)){match=false;break;}
            require(!match,name+" duplicate key at "+x);
        }
    }
    static void draw(String name)throws Exception{
        Thread.sleep(120);snap(name);
        if(!Boolean.getBoolean("pb.old") && play()!=null && (val("panel")!=0 || prop("talk")!=null))
            checkHint(name);
        if(play()!=null)System.out.println("  "+val("scene")+" ("+val("x")+","+val("y")+")  event="+val("current")+" panel="+val("panel")+" "+prop("note"));
    }
    static void settle()throws Exception{
        if(play()==null)return;
        for(int n=0;n<400 && val("fade")!=0;n++)Thread.sleep(10);
        require(val("fade")==0,"stuck in fade");
    }
    static void key(char c)throws Exception{
        Emu.key(c);
        if(c!='q')settle();
    }
    static boolean audio=Boolean.getBoolean("pb.music");
    static String track(int id)throws Exception{
        if(!audio)return "";
        Object m=prop("music");
        for(int i=0;i<400 && (int)get(m,"playing")!=id;i++)Thread.sleep(5);
        require((int)get(m,"playing")==id,"DOS cue "+id+" got "+get(m,"playing"));
        return ""+id;
    }
    static void intro(boolean shortRun)throws Exception{
        if(Boolean.getBoolean("pb.noIntro")){
            require(prop("opening")==null,"missing intro fallback");
            return;
        }
        Object intro=prop("opening");
        require(intro!=null,"title data");
        if(shortRun){if(!(boolean)get(intro,"menu"))key(' ');}
        else{
            require(get(intro,"logo")!=null,"DOS logo");
            Thread.sleep(1800);snap("logo");
            for(int n=0;n<240 && (int)get(intro,"elapsed")<4050;n++)Thread.sleep(55);
            snap("splash");track(5);
            require((int)get(intro,"elapsed")>=4050,"scrolling");
            for(int n=0;n<315 && (int)get(intro,"elapsed")<16500;n++)Thread.sleep(55);
            snap("mountains");
            for(int n=0;n<230 && !(boolean)get(intro,"menu");n++)Thread.sleep(50);
            settle();
        }
        draw("title");track(4);
        require((boolean)get(intro,"menu"),"opening to menu");
        if(!shortRun && !Boolean.getBoolean("pb.restart")){
            key('s');draw("old");key(' ');draw("titleLoad");key(' ');
            require(val("panel")==2 && "空白檔案".equals(prop("note")),"no entry on empty save");
            key('x');key('w');
        }
        key('t');draw("street");
        require(prop("opening")==null,"trial selected");
    }
    static void check(int s,int x,int y)throws Exception{
        require(val("scene")==s && val("x")==x && val("y")==y,"location "+s+" "+x+","+y);
    }
    static void show(char entry)throws Exception{
        if(entry=='j' && !Boolean.getBoolean("pb.old"))key('h');
        key(entry);
        for(int i=0;i<200 && (boolean)get(bench,"busy");i++)Thread.sleep(100);
        draw("opening");
        require((boolean)get(bench,"playing"),"field load");
    }
    static void mainTest()throws Exception{
        Headless.main(new String[]{"--resizableDevice","640","480","--rms","file",
                Path.of(System.getProperty("pb.jad")).toUri().toString()});
        diskProfile();
        new FileSystem().registerImplementation(Map.of("fsRoot",base.toString()+"/"));
        Thread.sleep(1100);
        MIDletAccess midlet=MIDletBridge.getMIDletAccess();
        display=midlet.getDisplayAccess();
        bench=display.getCurrent();
        Monitor monitor=new Monitor();
        ImplFactory.registerGCF("file",monitor);
        snap("home");
        boolean zip=Boolean.getBoolean("pb.zip");
        show(zip||Boolean.getBoolean("pb.fallback")?'g':'j');
        boolean paged=Boolean.getBoolean("pb.paged");
        if(paged){
            // The desktop file connection is sequential. Exercise the same
            // finite player the native seekable ZIP selects on OS 7.
            var music=prop("music");
            var use=music.getClass().getDeclaredField("compatibility");
            use.setAccessible(true);use.set(music,true);
        }
        int opens=monitor.paths.size();
        System.out.println("Initial opens "+opens+" "+monitor.paths);
        require((boolean)get(prop("files"),"zip")==zip,"load source");
        if(zip){
            require(opens==1 && monitor.paths.get(0).endsWith("/PAL_DOS.zip"),"unexpected resource opens");
        }
        monitor.locked=true;
        boolean shortRun=Boolean.getBoolean("pb.sweep")||Boolean.getBoolean("pb.restart") ||
            Boolean.getBoolean("pb.fallback")||Boolean.getBoolean("pb.short")||!zip;
        boolean cachedIntro=Boolean.getBoolean("pb.restart") && !Boolean.getBoolean("pb.short")
                && !Boolean.getBoolean("pb.fallback") && zip;
        intro(shortRun && !cachedIntro);
        check(4,1072,1032);
        String street=track(49);
        if(!shortRun){
            key('y');track(0);draw("music");
            if(audio){
                require((boolean)get(prop("music"),"muted"),"mute");
                key('y');require(street.equals(track(49)),"resume same player");
                midlet.pauseApp();track(0);midlet.startApp();
                require(street.equals(track(49)),"resume after background");
                // Advance the idle clock only, without delaying the entire suite.
                var time=bench.getClass().getDeclaredField("lastInput");
                time.setAccessible(true);
                synchronized(bench){
                    time.setLong(bench,System.currentTimeMillis()-121000);
                    bench.notifyAll();
                }
                track(0);
                int frozen=val("pulse");
                Thread.sleep(390);
                require(frozen==val("pulse"),"idle animation");
                key('b');require(val("panel")==5,"first key consumed by idle");
                require(street.equals(track(49)),"idle resume reused player");
                key('x');
                System.out.println("PASS idle pause, wake on first key and resume music");
            }else key('y');
        }
        if(Boolean.getBoolean("pb.sweep")){
            Sweep.run();
            require(monitor.paths.size()==opens,"sweep reopened storage");
            key('q');
            return;
        }
        if(Boolean.getBoolean("pb.restart")){
            key('f');key(' ');check(4,1152,1632);
            key('s');check(4,1136,1640);
            key(' ');require(val("current")==110,"near stance, facing away");key('x');
            key('w');key('d');key('w');key('w');check(4,1200,1624);
            key('p');require(val("current")==111,"second item with P");key('x');
            key('f');draw("stack");
            Object art=prop("art");
            require((int)get(art,"size")==1 && ((int[])get(art,"counts"))[0]==2,"same fruit stacks");
            key('x');
            // Recreate the two stacks from the phone report in this temporary JVM.
            boolean[] taken=(boolean[])get(prop("f"),"taken");
            taken[66]=true;
            key('f');draw("cake");
            require((int)get(art,"size")==2 && ((int[])get(art,"counts"))[0]==1 && ((int[])get(art,"counts"))[1]==2,"mixed stacks");
            key('d');draw("fruit");key('x');taken[66]=false;
            if(!Boolean.getBoolean("pb.noIntro")){
                key('o');key(' ');key(' ');require((boolean)prop("confirm"),"new game confirmation");key('x');key('x');
                require(prop("opening")==null && ((boolean[])get(prop("f"),"taken"))[111],"replay preserves bag");
                key('o');key(' ');key('s');key(' ');draw("titleSaved");
            }else key('l');
            key(' ');draw("restored");check(4,1152,1632);
            require(((boolean[])get(prop("f"),"taken"))[110] && !((boolean[])get(prop("f"),"taken"))[111],"restore only saved items");
            key('f');require(((int[])get(art,"counts"))[0]==1,"bag restored");key('x');
            key('l');key('s');key(' ');check(3,1280,1360);
            key('l');key('s');key(' ');check(1,528,792);
            require(monitor.paths.size()==opens,"unexpected second open");
            key('m');key('q');
            System.out.println("OK three independent slots restored in a second JVM, item retained");
            return;
        }
        key('b');draw("pause");require(val("panel")==5,"main menu");
        key(' ');draw("role");require(val("panel")==6,"role panel");
        key('x');key('s');key(' ');draw("empty");require(val("panel")==4,"inventory");
        key('x');key('x');require(val("panel")==0,"return to walk");
        key('l');key(' ');require("空白檔案".equals(prop("note")),"empty slot");
        key('w');check(4,1072,1032);
        key(' ');draw("talk1");require(val("current")==85 && prop("talk")!=null,"talk to NPC");
        key(' ');draw("talk2");
        key('x');key('s');check(4,1056,1040);
        key('w');check(4,1072,1032);
        key('t');draw("inn");check(3,1280,1360);
        key('w');check(3,1280,1360);
        key(' ');draw("aunt");if(audio)require(street.equals(track(49)),"continuous through inventory, dialog and inn");require(val("current")==57,"inn NPC");
        key('x');key('t');draw("room");track(31);
        key('s');draw("downstairs");track(31);check(3,1440,1536);
        key('t');draw("door");key('a');key('s');check(4,1216,896);draw("photo");track(49);
        key(' ');draw("inside");check(3,1056,1664);
        key('t');draw("item");
        key(' ');draw("found");
        require(((boolean[])get(prop("f"),"taken"))[110],"collect");
        key(' ');key(' ');require(prop("talk")==null,"cannot collect twice");
        key('f');draw("bag");key('x');
        key('k');draw("save");key(' ');draw("saved");
        key('t');draw("stairs");check(3,1264,1464);
        key('a');Thread.sleep(900);draw("upper");check(3,1152,1360);
        key('d');Thread.sleep(900);draw("lower");check(3,1264,1464);
        key('t');check(4,1072,1032);
        if(paged){
            key('t');key('t');track(31);
            key('l');draw("slots");Emu.key(' ');track(49);
            require(val("fade")>=8 && val("fade")<15,"save audio outside black / fade-in "+val("fade"));
            settle();System.out.println("PASS WAV+ restored a different saved cue during fade");
        }else{key('l');draw("slots");key(' ');}
        draw("loaded");check(4,1152,1632);
        key('t');key('t');
        key('k');key(' ');require((boolean)prop("replace"),"overwrite needs confirmation");
        key('x');key('k');key('s');key(' ');
        key('t');key('k');key(' ');key(' ');
        key('t');key('k');key('s');key(' ');key('t');key('t');key('t');key('t');
        check(4,1072,1032);
        display.keyPressed('d');Thread.sleep(780);display.keyReleased('d');Thread.sleep(300);
        draw("held");
        int x=val("x");require(x>1088,"held movement");
        Thread.sleep(400);require(x==val("x"),"release");
        midlet.pauseApp();Thread.sleep(100);midlet.startApp();Thread.sleep(300);
        key('m');track(0);require(!(boolean)get(bench,"playing") && get(bench,"atlas")==null,"home");
        key('g');require(x==val("x") && (boolean)get(bench,"playing"),"reenter");
        key('m');key('h');move('m',1);move('n',2);move('b',1);key('m');key('g');
        require((boolean)get(bench,"playing") && get(bench,"atlas")==null && x==val("x"),"return from atlas");
        require(monitor.paths.size()==opens,"no additional reads");
        key('h');draw("keys");key('x');key('m');key('q');
        System.out.println("OK field load, walk, hold, collision, door, dialogue, items, save, pause, maps. Extra opens = 0.");
    }
    public static void main(String[] argv){
        try{mainTest();System.exit(0);}catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
