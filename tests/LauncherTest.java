import java.nio.file.*;
import java.util.HashSet;
import java.util.Map;
import org.microemu.*;
import org.microemu.app.Headless;
import org.microemu.cldc.file.FileSystem;
import org.microemu.microedition.ImplFactory;
public class LauncherTest extends Maps {
    static final String PACK="Device/PALBerry/PAL_DOS.zip";
    static void checkPath(Object canvas,Object ui,int w)throws Exception{
        check(PACK.equals(get(ui,"DATA_PATH")));
        var width=canvas.getClass().getDeclaredMethod("width",String.class);
        width.setAccessible(true);
        int px=(int)width.invoke(canvas,PACK);
        check(px>0 && px<=w-24);
        String[][] tips=(String[][])get(ui,"TIPS");
        for(String hint:tips[1])check((int)width.invoke(canvas,hint)<=w-32);
        check((int)width.invoke(canvas,tips[0][1])<=w-32);
        System.out.println("PASS full path "+PACK+" "+px+"px on "+w);
    }
    static void missing(Object canvas,Object ui,String label)throws Exception{
        waitIdle(canvas);
        check(get(canvas,"play")==null && get(ui,"packTitle")!=null);
        check(((String)get(ui,"note")).endsWith(PACK));
        snap(label);
    }
    static void check(boolean ok)throws Exception{if(!ok)throw new AssertionError("launcher");}
    static void waitIdle(Object canvas)throws Exception{
        for(int i=0;i<500 && (boolean)get(canvas,"busy");i++)Thread.sleep(30);
        check(!(boolean)get(canvas,"busy"));
    }
    static void sources(Object canvas,boolean trial)throws Exception{
        key('h');
        if(trial){key('n');key(' ');}
        else{
            key('c');key(' ');waitIdle(canvas);
            check(((String)get(get(canvas,"ui"),"note")).contains("核心资源通过"));
            key('i');waitIdle(canvas);
            check(Files.isRegularFile(base.resolve("store/home/user/PALBerry/Data1/READY.TXT")));
            key('j');
        }
        waitIdle(canvas);
        Object play=get(canvas,"play");
        check((boolean)get(canvas,"playing") && (boolean)get(get(play,"files"),"zip")==trial);
        if(trial){
            for(int i=0;i<120 && (int)get(play,"fade")!=0;i++)Thread.sleep(30);
            check(get(play,"opening")==null && (int)get(play,"scene")==4);
        }
        key('m');key('q');
        System.out.println(trial?"PASS H N Space enters trial from ZIP":"PASS H C verify, I J import and directory start");
    }
    public static void main(String[] args){
        try{
            boolean compact=args.length==3;
            Headless.main(new String[]{"--resizableDevice",compact?args[1]:"640",compact?args[2]:"480","--rms","memory",Path.of(args[0]).toUri().toString()});
            new FileSystem().registerImplementation(Map.of("fsRoot",base.toString()+"/"));
            Thread.sleep(1050);display=MIDletBridge.getMIDletAccess().getDisplayAccess();
            Monitor monitor=new Monitor();ImplFactory.registerGCF("file",monitor);
            Object canvas=display.getCurrent(),ui=get(canvas,"ui");
            if(compact){
                snap("home-"+args[1]);key('h');key('c');snap("path-"+args[1]);
                checkPath(canvas,ui,Integer.parseInt(args[1]));
                Path pack=base.resolve("store/home/user/PALBerry/PAL_DOS.zip");
                Files.move(pack,base.resolve("offline.zip"));
                key('c');missing(canvas,ui,"guide-"+args[1]);key('x');
                check(get(ui,"packTitle")==null && (int)get(ui,"section")==1);
                Files.move(base.resolve("offline.zip"),pack);
                key('x');key('n');snap("device-"+args[1]);
                key('w');check((int)get(ui,"tool")==7);snap("end-"+args[1]);
                key('x');key('f');key('k');
                String report=Files.readString(base.resolve("store/home/user/PALBerry/Report"+(args[1].equals("480")?3:4)+".txt"));
                check(report.contains("canvas="+args[1]+"x"+args[2]));
                key('x');key('x');key('g');
                check(!(boolean)get(canvas,"playing") && get(canvas,"play")==null);
                key('q');System.out.println("PASS small-screen test panel and report "+args[1]);System.exit(0);
            }
            if(args.length>1 && !args[1].equals("old")){
                sources(canvas,args[1].equals("trial"));System.exit(0);
            }
            snap("launcher");
            if(args.length>1)System.exit(0);
            check(get(canvas,"heading")!=null);
            for(char c:"advzpmrijkbft".toCharArray()){display.keyPressed(c);display.keyReleased(c);}
            Thread.sleep(600);
            check(monitor.paths.isEmpty() && !(boolean)get(canvas,"logOpen") && !(boolean)get(canvas,"soundOpen")
                && get(canvas,"atlas")==null && get(canvas,"play")==null && !(boolean)get(ui,"details"));
            key('s');key(' ');check(get(canvas,"settings")!=null);key('x');
            key('w');check((int)get(ui,"cursor")==4);key('w');key(' ');snap("advanced");
            check((boolean)get(ui,"help"));
            String[][] names=(String[][])get(ui,"ROWS"),tips=(String[][])get(ui,"TIPS");
            String[] keys=(String[])get(ui,"KEYS");
            check(((String[])get(ui,"MAIN"))[3].equals("高级功能") && keys[0].equals("LCFN"));
            check(keys[3].equals("TMPVABRK") && keys[1].equals("CIJ") && keys[2].equals("VDZK"));
            HashSet<String> seen=new HashSet<>();
            var width=canvas.getClass().getDeclaredMethod("width",String.class);
            width.setAccessible(true);
            for(int page=0;page<4;page++){
                if(page>0){
                    key('s');key(' ');check((int)get(ui,"section")==page);snap("page"+page);
                }
                check(tips[page].length==names[page].length && names[page].length==keys[page].length());
                for(int i=0;i<tips[page].length;i++){
                    String tip=tips[page][i];
                    check((int)get(ui,"tool")==i && !tip.isEmpty() && seen.add(tip));
                    int pixels=(int)width.invoke(canvas,tip);
                    check(pixels>0 && pixels<=556);
                    System.out.println("Hint "+keys[page].charAt(i)+" "+names[page][i]+" "+pixels+"px "+tip);
                    key('s');
                }
                check((int)get(ui,"tool")==0 && monitor.paths.isEmpty());
                if(page>0){key('x');check((int)get(ui,"tool")==page);}
            }
            key('d');check((boolean)get(canvas,"logOpen"));key('x');
            key('z');check((boolean)get(canvas,"soundOpen"));key('x');
            key('r');check((boolean)get(ui,"help") && !(boolean)get(ui,"reading"));
            key('x');check(!(boolean)get(ui,"help") && (int)get(ui,"cursor")==0 && monitor.paths.isEmpty());
            key('h');key('n');key('w');check((int)get(ui,"tool")==7);
            key('k');
            Path report=base.resolve("store/home/user/PALBerry/Report1.txt");
            check(Files.readString(report).contains("canvas=640x480") && !(boolean)get(ui,"reading"));
            key('x');key('f');key('v');check((boolean)get(ui,"monitor"));snap("live-toggle");
            key('k');
            String info=Files.readString(report.resolveSibling("Report2.txt"));
            check(info.contains("battle=") && info.contains("audio=") && info.contains("platform="));
            key('x');key('x');
            Path archive=base.resolve("store/home/user/PALBerry/PAL_DOS.zip");
            checkPath(canvas,ui,640);
            Path wrong=base.resolve("store/home/user/Documents/PALBerry/PAL_DOS.zip");
            Files.createDirectories(wrong.getParent());Files.move(archive,wrong);
            key('h');key('c');key('c');missing(canvas,ui,"missing-check");key('x');
            key('i');missing(canvas,ui,"missing-import");key('x');
            key('j');missing(canvas,ui,"missing-dir");key('x');
            key('h');key('m');missing(canvas,ui,"missing-map");key('x');
            key('g');
            missing(canvas,ui,"missing");
            Files.move(wrong,archive);
            key(' ');waitIdle(canvas);
            check(get(ui,"packTitle")==null && (boolean)get(get(get(canvas,"play"),"files"),"zip"));
            System.out.println("PASS wrong Documents path, missing ZIP check/import/directory/map/game, ZIP retry");
            check((boolean)get(canvas,"playing"));Thread.sleep(1400);
            check(!get(canvas,"sample").equals("FPS --"));key('m');snap("resume");
            check((boolean)get(ui,"resume"));
            Object session=get(canvas,"play");
            key('h');key('j');key('i');
            check(!(boolean)get(canvas,"playing") && get(canvas,"play")==session);
            key('x');
            key(' ');check((boolean)get(canvas,"playing"));key('m');key('q');
            System.out.println("PASS launcher, W/S, Space, 19 advanced hints, diagnostics, summary, return and resume");System.exit(0);
        }catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
}
