import java.nio.file.Path;
import javax.microedition.rms.RecordStore;
import java.util.*;
import org.microemu.*;
import org.microemu.app.Headless;
import org.microemu.cldc.file.FileSystem;
import org.microemu.microedition.ImplFactory;

/** Exercise the private DOS opening through keys, without injecting scene coordinates. */
public class StoryTest extends Field {
    static int story(String key)throws Exception{return (int)get(prop("story"),key);}
    static void level(int expected)throws Exception{
        if(!audio)return;
        boolean legacy=Boolean.getBoolean("pb.old");
        int out=legacy?expected:expected<40?(expected*3+1)/2:(expected*2+101)/3;
        String control=legacy?"pb.volume":"pb.liveVolume";
        for(int i=0;i<100 && !Integer.toString(out).equals(System.getProperty(control));i++)Thread.sleep(10);
        require(Integer.toString(out).equals(System.getProperty(control)),"MMAPI level "+out);
        require((int)get(prop("music"),"level")==expected,"user level "+expected);
    }
    static void checkBanner(String name)throws Exception{
        if(Boolean.getBoolean("pb.old"))return;
        var before=javax.imageio.ImageIO.read(base.resolve("scroll.png").toFile());
        var after=javax.imageio.ImageIO.read(base.resolve(name+".png").toFile());
        boolean banner=false;
        for(int y=0;y<480;y++)for(int x=0;x<640;x++)
            if(before.getRGB(x,y)!=after.getRGB(x,y)){
                if(y>=40)throw new AssertionError(name+" overlay outside top bar at "+x+","+y);
                banner=true;
            }
        require(banner && prop("volumeText")!=null,name+" missing temporary top banner");
    }
    static void touch(int x)throws Exception{
        display.pointerPressed(x,457);display.pointerReleased(x,457);Thread.sleep(180);
    }
    static void page()throws Exception{
        // The room's automatic trigger starts on the first tick AFTER the fade.
        // Allow that tick before checking the script cursor on a busy emulator.
        for(int i=0;i<300 && prop("talk")==null;i++)Thread.sleep(20);
        require(prop("talk")!=null,"dialogue at "+story("pc"));
    }
    static void advance(int part,boolean skip)throws Exception{
        int pages=0;
        if(skip)key('x');
        for(int i=0;i<1400 && story("pc")!=0;i++){
            if(prop("talk")!=null){
                require(!skip,"skipped text");
                System.out.println("page "+(++pages)+" pc "+story("pc"));
                require(pages<60,"page loop");
                if(pages==6 || pages==10 || pages==13 || pages==18)snap("part"+part+"page"+pages);
                key(' ');
            }else Thread.sleep(20);
        }
        require(story("pc")==0 && story("part")==part,"expected story "+part+" at "+story("pc"));
        System.out.println("FINISHED part "+part+" pages="+pages+" cash="+story("cash"));
    }
    static void walk(String path)throws Exception{
        for(int i=0;i<path.length();i++){
            key(path.charAt(i));
            for(int j=0;j<150 && val("climb")!=0;j++)Thread.sleep(15);
            System.out.println("step "+val("scene")+" "+val("x")+" "+val("y")+" pc="+story("pc"));
            if(story("pc")!=0)break;
        }
    }
    static void inn(boolean skip)throws Exception{
        String kitchen="aawwwwwaaaaaaaaawwwwwa",counter="aaaaaaaaawwwwwwwwwwww";
        walk(kitchen);check(1,656,1272);walk(counter);check(1,704,1104);
        key(' ');page();draw("kitchen");advance(5,skip);
        walk("sss");key(' ');page();advance(6,skip);draw("tray");
        require(story("hero")==208 && ((int[])get(prop("f"),"state"))[21]==0,"picked up tray");
        key('l');key('w');draw("auto");key(' ');check(1,656,1128);
        require(story("part")==6 && story("hero")==208,"checkpoint kept tray");
        key('k');require(val("slot")==1,"auto is read only");key('x');
        walk("ssssssssdddddddddd");check(3,1024,1488);
        walk("wwdwwwwdddwddwwawwwwddddddddddddww");page();draw("delivery");advance(7,skip);
        check(1,1312,1072);
        key('f');draw("wine");
        require(((int[])get(prop("art"),"ids"))[0]==272 && ((int[])get(prop("art"),"counts"))[0]==1,"wine received");
        key(' ');require(story("part")==7 && story("pc")==0 && val("panel")==0,"too far to give wine");
        key('l');key('w');key(' ');
        require(story("part")==7 && story("hero")==2,"wine checkpoint restored");
        walk("ssssss");check(3,1408,1424);
        walk("aaaaaaaaaaaassssdsssssssssssssssdddsssssdd");check(3,1024,1664);
        key('f');key(' ');page();draw("give");advance(8,skip);
        key('f');require((int)get(prop("art"),"size")==0,"wine consumed");key('x');
        int[] state=(int[])get(prop("f"),"state");
        require(state[63]==0 && state[64]==0 && state[65]==0,"cleared entrance");
        walk(kitchen);walk(counter);key(' ');page();advance(9,skip);draw("errand");
        require(story("cash")==550,"errand reward");
        key(' ');key('x');require(story("cash")==550 && story("pc")==0,"no repeated reward");
        // Approach the woodpile from the kitchen using only the normal keys.
        walk("sssssssssssdddddddddd");check(3,1024,1488);
        walk("wwdwwwwdddwddwwwdddddddddw");check(1,544,784);
        walk("awwwwwwwwwwww");check(1,720,680);draw("woodpile");
        key('q');require(!(boolean)get(bench,"quit") && (boolean)get(bench,"playing"),"Q in field");
        walk(" ");check(1,656,616);draw("landing");
        walk("d");check(1,720,680);
        walk("a");check(1,656,616);
        key(' ');require(story("pc")!=0,"up hatch");
        advance(9,skip);check(1,1344,288);draw("bedroom");
        walk("w");check(1,1360,280);
        key(' ');require(story("pc")!=0,"down hatch");
        advance(9,skip);check(1,656,616);
        walk("d");check(1,720,680);
        require(story("hero")==2 && story("cash")==550 && story("part")==9,"hatch kept progress");
        System.out.println("PASS two-way stairs, bedroom hatch and unchanged errand");
        RecordStore store=RecordStore.openRecordStore("PB.DOS1.4",false);
        byte[] data=store.getRecord(1);data[31]^=8;
        store.setRecord(1,data,0,data.length);store.closeRecordStore();
        key('l');draw("recovered");key(' ');
        require(story("part")==8 && story("cash")==500 && prop("note").equals("已回復備份"),"CRC fallback");
        key('l');key('s');key(' ');
        require(story("part")==4 && story("cash")==500,"manual slot isolated");
        System.out.println("PASS kitchen, delivery, inventory gates, event state, errand and backup");
    }
    static void testStory()throws Exception{
        Headless.main(new String[]{"--resizableDevice","640","480","--rms","file",
                Path.of(System.getProperty("pb.jad")).toUri().toString()});
        diskProfile();
        new FileSystem().registerImplementation(Map.of("fsRoot",base.toString()+"/"));
        Thread.sleep(1100);
        MIDletAccess midlet=MIDletBridge.getMIDletAccess();
        display=midlet.getDisplayAccess();bench=display.getCurrent();
        Monitor monitor=new Monitor();ImplFactory.registerGCF("file",monitor);
        show('g');monitor.locked=true;
        int opens=monitor.paths.size();
        boolean shortRun=Boolean.getBoolean("pb.short"),restart=Boolean.getBoolean("pb.restart");
        require(((boolean)get(prop("files"),"quick"))==restart,"menu cache persistence");
        System.out.println("BOOT "+get(bench,"timing"));
        if(!Boolean.getBoolean("pb.old")){
            require(!(boolean)get(prop("opening"),"menu") && get(prop("opening"),"logo")!=null,"start with logo");
            key('q');require(!(boolean)get(bench,"quit"),"Q during logo");
        }
        key(' ');
        draw("scroll");
        if(restart){
            if(audio){
                require((boolean)get(prop("music"),"muted"),"mute survived restart");
                track(0);key('y');track(4);level(45);
            }
            key('s');key(' ');key(' ');track(31);draw("restored");
            require(story("cash")==500 && story("part")==2 && story("pc")==0,"reward saved");
            key('b');draw("cashRestored");key('x');
            walk("aaaaassssdssssssssssssdddd");draw("lowerRoom");
            page();advance(3,shortRun);draw("goToDoor");
            walk("ssssssssd");draw("monk");
            key(' ');page();draw("monkTalk");advance(4,shortRun);draw("end");
            require(story("cash")==500,"no duplicate reward");
            key('k');key(' ');key(' ');
            key('o');key(' ');key(' ');key(' ');page();advance(1,true);
            require(story("cash")==0 && val("scene")==1,"new story resets money");
            key('l');key(' ');track(31);
            require(story("cash")==500 && story("part")==4 && val("scene")==3,"restore end of section");
            inn(shortRun);
        }else{
            if(audio){
                String playing=track(4);
                if(!Boolean.getBoolean("pb.old")){
                    touch(494);level(65);touch(600);level(65);touch(550);track(4);
                }
                level(65);key('u');level(55);key('i');level(65);
                key('u');level(55);key('i');level(65);
                key('-');level(55);key('+');level(65);
                for(int n=0;n<5;n++)key('i');
                level(100);draw("maximum");checkBanner("maximum");
                require(playing.equals(track(4)),"volume change restarted music");
                for(int n=0;n<11;n++)key('u');
                require(((int)get(prop("music"),"level"))==0,"volume floor");
                track(0);draw("zero");checkBanner("zero");key('y');track(4);level(65);
                key('y');track(0);key('y');track(4);
                key('u');key('u');level(45);draw("volume");checkBanner("volume");
            }else{
                key('u');key('i');key('y');
                require((int)get(prop("music"),"playing")==0,"missing bank opened a player");
            }
            key(' ');page();draw("wake");check(1,1312,288);
            String music=track(31);level(45);
            if(audio){
                int page=story("pc");
                key('i');level(55);key('u');level(45);
                require(page==story("pc") && prop("talk")!=null,"volume skipped text");
            }
            if(!Boolean.getBoolean("pb.old")){
                int pc=story("pc");
                key('q');require(!(boolean)get(bench,"quit") && story("pc")==pc,"Q during dialogue");
            }
            key('s');check(1,1312,288);
            Object firstPipe=audio && !Boolean.getBoolean("pb.old")?get(prop("music"),"stream"):null;
            key('m');track(0);key('g');track(31);
            require(prop("talk")!=null,"pause kept page");
            music=track(31);advance(1,shortRun);draw("ready");
            if(Boolean.getBoolean("pb.voc") && !shortRun && !Boolean.getBoolean("pb.old"))
                if(firstPipe==null)require(Boolean.getBoolean("pb.wav"),"no WAV reached MMAPI");
                else require((int)get(firstPipe,"mixed")+(int)get(get(prop("music"),"stream"),"mixed")>0,"no FX reached PCM stream");
            require(((int[])get(prop("f"),"state"))[4]==1,"room exit enabled");
            check(1,1344,288);
            key('t');check(1,1344,288);
            key('f');key(' ');check(1,1344,288);key('x');
            walk("sssssssssss");draw("hall");check(3,1568,1504);
            if(audio)require(music.equals(track(31)),"music restarted at door");
            walk("aaaaaaaaaaaaaaaaa");page();draw("greeting");
            advance(2,shortRun);draw("reward");
            require(story("cash")==500 && story("innX")==1136 && story("innY")==1624,"guest reward + innkeeper destination");
            require(((int[])get(prop("f"),"state"))[60]==0,"guests left desk");
            key('b');draw("money");key('x');
            key('k');key(' ');draw("savedStory");
            if(audio){key('y');track(0);}
        }
        require(opens==monitor.paths.size(),"story reopened files");
        key('m');key('q');require((boolean)get(bench,"quit"),"exit from home");System.out.println("PASS story session restart="+restart);
    }
    public static void main(String[] args){
        try{testStory();System.exit(0);}catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
