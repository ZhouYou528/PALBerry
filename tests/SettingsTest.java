import javax.microedition.rms.RecordStore;
import javax.imageio.ImageIO;

/** Separate launches, the real RMS, no device file access until G. */
final class SettingsTest extends Field {
    static int number(Object o,String s)throws Exception{return (int)get(o,s);}
    static void run(String stage,Monitor monitor)throws Exception{
        Object prefs=get(bench,"audio");
        if(stage.equals("seed")){
            RecordStore store=RecordStore.openRecordStore("PBVolume",true);
            store.addRecord(new byte[]{45,1},0,2);store.closeRecordStore();
            return;
        }
        if(stage.equals("edit")){
            require(number(prefs,"level")==45 && (boolean)get(prefs,"muted"),"legacy volume");
            key('o');snap("menu");
            var img=ImageIO.read(base.resolve("menu.png").toFile());
            int ink=0;
            for(int y=49;y<73;y++)for(int x=272;x<368;x++)
                if(((img.getRGB(x,y)>>16)&255)>100)ink++;
            require(ink>260 && ink<1560,"Chinese text missing or solid blocks "+ink);
            key('d');key('i');key('x');
            require(get(bench,"settings")==null && (boolean)get(prefs,"muted")
                    && number(prefs,"level")==45 && number(prefs,"channels")==3,"cancel side effect");
            key('o');key('s');key('a');key('i');snap("volume");key(' ');
            require(number(prefs,"level")==50 && !(boolean)get(prefs,"muted") &&
                    number(prefs,"channels")==1,"music only");
        }else if(stage.equals("resume")){
            require(number(prefs,"level")==50 && number(prefs,"channels")==1,"restored");
            key('o');key('s');key('d');key('u');key('y');key(' ');
        }else{
            require(number(prefs,"level")==45 && number(prefs,"channels")==3 &&
                (boolean)get(prefs,"muted"),"restore mute");
            key('y');require(!(boolean)get(prefs,"muted"),"unmute");
        }
        require(monitor.paths.isEmpty(),"settings file access");
        System.out.println("PASS settings "+stage+" level "+number(prefs,"level"));
    }
}
