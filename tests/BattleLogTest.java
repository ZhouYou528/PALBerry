import java.util.*;
import java.nio.*;
import javax.microedition.rms.RecordStore;

/** Exercise the shipping MIDlet and actual RMS with separate, abruptly
 * terminated desktop processes. Never run this harness on a phone. */
final class BattleLogTest extends HarborTest {
    static Object log;
    static int word(int n)throws Exception{
        return ByteBuffer.wrap((byte[])get(log,"buf")).order(ByteOrder.LITTLE_ENDIAN).getInt(n*4);
    }
    static int last()throws Exception{return word(20+4*((word(4)-1)%8));}
    static boolean home(String stage,Monitor monitor)throws Exception{
        log=get(bench,"log");
        if(stage.equals("legacy"))return false;
        key('h');
        if(stage.equals("upgraded")){
            require(play()==null && monitor.paths.isEmpty() && !(boolean)get(bench,"logOpen"),"unexpected auto log");
            require(!(boolean)get(get(bench,"audio"),"muted"),"unexpected startup mute");
            key('d');
            require(word(19)==606 && word(3)==0 && word(5)==3 && word(6)==16 && word(7)==40195 &&
                word(8)==16 && word(9)==6 && word(56)==6 && last()==17 && word(14)==17*65536+37 &&
                word(15)==0,"legacy MIDI-on checkpoint");
            snap("old-log");
            key('x');key('d');
            require(last()==17 && !(boolean)get(log,"armed") && Commands.n(get(bench,"audio"),"channels")==3,
                "back should keep old record and saved channels");
            key('n');key('a');
            require(!(boolean)get(log,"armed") && Commands.n(get(bench,"audio"),"channels")==3,"log switched sound");
            key('x');key('o');key(' ');
            require(!(boolean)get(log,"armed"),"sound settings re-armed protected log");
            key('h');key('d');key('r');
            require(last()==17 && (boolean)get(log,"armed") && Commands.n(get(bench,"audio"),"channels")==3,
                "selecting a mode must not erase the interrupted log");
            System.out.println("PASS 0.6.6 interrupted after MIDI on 37 -> cold launch, sound on, protected log and re-arm");
            return true;
        }
        if(stage.equals("cut")){
            require(!(boolean)get(bench,"logOpen") && word(4)==0,"old log in empty RMS");
            key('d');key('t');
            int proof=Commands.n(log,"check");
            require(proof>=1000 && (boolean)get(log,"checked"),"self-test failed");
            java.nio.file.Files.writeString(base.resolve("proof"),Integer.toString(proof));
            key('s');
            require((boolean)get(bench,"logOpen") && Commands.n(get(bench,"audio"),"channels")==3,"log changed audio");
            snap("diagnostics");key('x');key('o');key('d');key('s');key('d');
            snap("silent");key(' ');
            require(Commands.n(get(bench,"audio"),"channels")==0,"select silent");
            require(monitor.paths.size()==0,"log opened a file");
            return false;
        }
        require(play()==null && monitor.paths.isEmpty(),"recovery touched game or files");
        require(!(boolean)get(log,"checked") && Commands.n(log,"check")==Integer.parseInt(
            java.nio.file.Files.readString(base.resolve("proof"))),"reboot proof mismatch");
        if(stage.equals("clean")){
            require(!(boolean)get(bench,"logOpen"),"normal exit flagged");
            key('d');require(last()==24 && word(3)==24,"clean battle missing");
            System.out.println("PASS clean exit, saved log available from D");return true;
        }
        require(!(boolean)get(bench,"logOpen") && !(boolean)get(log,"armed"),"home/log state");
        require(!(boolean)get(get(bench,"audio"),"muted"),"unexpected mute from log");
        key('d');require((boolean)get(bench,"logOpen"),"manual log unavailable");
        require(Commands.n(get(bench,"audio"),"channels")== (word(5)==6?1:word(5)),"recovery changed channel settings");
        require(word(6)==6 && word(7)>0 && word(3)==0,"lost context");
        if(stage.equals("restart")){
            require(last()==6 && word(5)==0,"first display marker missing");
            require(word(56)==6 && (word(53)&65535)==4000 && word(55)==3670 && (word(54)&65535)==3670,"power samples");
            require((word(54)>>>16)==332,"percentage / connected flag");
            snap("interrupted");
            System.out.println("PASS storage test survives interrupted VM, power baseline/low/last");
            key('x');key('d');require(last()==6 && monitor.paths.isEmpty(),"reopen changed log");
            int slot=Commands.n(log,"slot");
            RecordStore db=RecordStore.openRecordStore(slot==0?"PBfightA1":"PBfightB1",false);
            byte[] b=db.getRecord(1);b[50]^=8;db.setRecord(1,b,0,b.length);db.closeRecordStore();
            System.out.println("PASS recovered first flush after forced JVM stop, damaged newest slot for fallback");
            return true;
        }
        if(stage.equals("fallback")){
            require(last()==5 && (boolean)get(log,"failed"),"fallback did not use penultimate event");
            snap("fallback");key('r');key('x');key('o');key('d');key(' ');
            System.out.println("PASS bad CRC rejected, prior checkpoint recovered");
            return false;
        }
        if(stage.equals("wav")){
            require(word(5)==2 && (word(15)>>>16)==21 && word(14)==0,"FX or isolation");
            require(word(56)==6 && word(52)==6 && (word(54)&65535)==3960 && word(55)==3670,
                "independent LCD and audio state");
            snap("wav");
            System.out.println("PASS shutdown in WAV start with music disabled");
            key('r');key('x');key('o');key('s');key('d');key(' ');return false;
        }
        require(stage.equals("audio") && word(5)==6 && word(14)==39*65536+5 && word(15)==0,"PCM start not captured");
        snap("audio");
        System.out.println("PASS shutdown inside MMAPI start, native call recorded");
        key('r');key('x');key('o');key('d');key('s');key('d');key(' ');
        return false;
    }
    static void check(String stage,Monitor monitor,int opens)throws Exception{
        init();
        if(stage.equals("legacy")){
            // Real previous JAR, mock MMAPI. Stop the desktop process after
            // the checkpoint has committed, not during the call to start().
            Object world=get(story,"world"),party=get(story,"party"),music=prop("music");
            CampaignTest.world=world;CampaignTest.data=Commands.array(party,"data");
            CampaignTest.reset(16,231);
            CampaignTest.data[Commands.n(party,"BGM")]=37;
            CampaignTest.data[Commands.n(party,"FIELD")]=6;
            Sweep.method(world,"start",int.class).invoke(world,231);
            update.invoke(play(),clock+=100);
            var cue=Sweep.method(play(),"cue");
            var request=Sweep.method(music,"request",int.class,boolean.class);
            var present=Sweep.method(bench,"presentPlay");
            for(int phase=1;phase<=11;phase++){
                request.invoke(music,cue.invoke(play()),true);
                present.invoke(bench);
                if(phase<11)fightTick();
            }
            track(37);
            for(int i=0;i<100;i++){
                synchronized(log){if(last()==17)break;}
                Thread.sleep(5);
            }
            synchronized(log){require(last()==17 && word(15)==0,"expected MIDI before first FX");}
            Runtime.getRuntime().halt(74);
        }
        Sweep.method(story,"reset").invoke(story);
        enter.invoke(play(),4,1072,1032,2);send('E');pump();render();send(' ');pump();tick.invoke(story,++clock);
        require(stat("battleFade")==1 && (boolean)get(log,"active"),"entry not logged");
        Object music=prop("music");
        var request=Sweep.method(music,"request",int.class,boolean.class);
        var effect=Sweep.method(music,"effect",int.class);
        var present=Sweep.method(bench,"presentPlay");
        if(stage.equals("cut")){
            request.invoke(music,5,true);effect.invoke(music,98);
            require(System.getProperty("pb.player")==null && !(boolean)get(music,"started") &&
                !(boolean)get(get(music,"sounds"),"started"),"silent mode started a player");
        }
        for(int i=1;i<=16;i++){
            if(i==9)System.setProperty("pb.testMV","3670");
            present.invoke(bench);
            if(i==10)System.setProperty("pb.testMV","3960");
            if(i==9 && stage.equals("cut")){
                require(last()==6 && monitor.paths.size()==opens,"first frame not recorded");
                System.out.println("PASS full audio bypass and first frame. Stopping without cleanup");
                Runtime.getRuntime().halt(71);
            }
            if(i==11 && stage.equals("audio")){
                System.setProperty("pb.stopInWav","true");
                request.invoke(music,5,true);effect.invoke(music,98);
                Thread.sleep(4000);
                throw new AssertionError("FX start was not reached");
            }
            if(i==11 && stage.equals("fallback")){
                // Exercise the finite WAV player used on seekable devices.
                Commands.put(music,"compatibility",true);
                System.setProperty("pb.stopInPCM","true");
                effect.invoke(music,98);request.invoke(music,5,true);
                Thread.sleep(4000);
                throw new AssertionError("native start was not reached");
            }
            if(i<16)tick.invoke(story,clock=(long)next.invoke(story,clock));
        }
        require(last()==8,"fully shown missing");
        for(int i=0;i<1200;i++)tick.invoke(story,clock=(long)next.invoke(story,clock));
        require(word(4)<=16 && last()==9,"per-frame writes "+word(4));
        int n=word(4);
        for(int i=0;i<100;i++)tick.invoke(story,clock=(long)next.invoke(story,clock));
        require(word(4)==n,"unbounded writes");
        send(' ');require(last()==10,"no input captured");
        Sweep.method(log,"finish",int.class,int.class).invoke(log,24,1);
        require(monitor.paths.size()==opens && word(3)==24,"finish");
        System.out.println("PASS bounded idle writes at 1300 ticks, command, finish, no JSR-75");
    }
}
