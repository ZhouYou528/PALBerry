import java.io.*;
import java.util.*;

/** Shipped application, real script changes and a simulated MMAPI reader. */
final class ScoreTest extends HarborTest {
    static int n(Object o,String name)throws Exception{return Commands.n(o,name);}
    static void loop(Object music,int track,int bytes)throws Exception{
        track(track);
        int waves=Integer.getInteger("pb.waveCreates",0);
        String property="pb.loop."+(bytes+44);
        for(int i=0;i<1900 && !Boolean.getBoolean(property);i++)Thread.sleep(10);
        Thread.sleep(350);
        require(Boolean.getBoolean(property) && n(music,"playing")==track && !(boolean)get(music,"whole")
            && Integer.getInteger("pb.waveCreates",0)==waves,"failed to loop #"+track);
    }
    static void eof()throws Exception{
        Object music=prop("music");
        key(' ');track(4);key('t');track(49);key('e');track(49);
        Commands.put(play(),"fieldMusic",70);
        loop(music,70,3514632);
        int fx=Integer.getInteger("pb.fxCount",0);
        key(' ');loop(music,37,2114508);
        require(fx==Integer.getInteger("pb.fxCount",0),"uncommanded attack during battle loop");
        key('m');track(0);
        Object trace=get(get(bench,"audio"),"trace");
        String report=(String)Sweep.method(trace,"report").invoke(trace);
        require(report.contains("audio=WAV+ ") && report.contains("loops=2 faults=0"),"loop telemetry "+report);
        System.out.println("PASS EOF #70 and #37, no new player on repeat, no S15, no early FX");
    }
    static void recover(Monitor monitor,String mode)throws Exception{
        Object audio=get(bench,"audio");
        key(' '); // skip logo, select the menu score
        if(mode.equals("both")){
            for(int i=0;i<500 && n(audio,"output")!=6;i++)Thread.sleep(10);
            Thread.sleep(400);
            require(Integer.getInteger("pb.waveCreates",0)==3 && n(audio,"output")==6,"automatic retry storm");
            key('y');key('y'); // explicit retry after both finite paths failed
        }
        for(int i=0;i<550 && System.getProperty("pb.audible")==null;i++)Thread.sleep(10);
        System.out.println("Recovery "+mode+" stage="+n(audio,"streamStage")+" mode="+n(audio,"output"));
        require("PCM".equals(System.getProperty("pb.audible")),"no PCM recovery after "+mode);
        track(4);Thread.sleep(400);
        int expected=mode.equals("closed")?62:mode.equals("early")?63:mode.equals("prefetch")?1:mode.equals("stall")?7:61;
        boolean full=mode.equals("fallback") || mode.equals("both");
        boolean one=mode.equals("clip-error") || mode.equals("clip-close") || mode.equals("clip-end");
        boolean finite=mode.startsWith("clip-") || mode.equals("direct");
        if(finite)expected=0;
        if(full || one)expected=15;
        require(n(audio,"streamStage")==expected && n(audio,"output")== (full?7:8),"wrong diagnostic");
        require(Integer.getInteger("pb.head",0)==4140,"no progressive start");
        require(n(audio,"output")!=6 && System.getProperty("pb.streaming")==null,"stale stream callback");
        require(Integer.getInteger("pb.fullLength",0)==2048904+44,"wrong menu WAV");
        int waves=Integer.getInteger("pb.waveCreates",0);
        if(full || finite)require(waves==(mode.equals("both")?4:full?3:one?2:1),"unexpected player count "+waves);
        key('u');key('i');Thread.sleep(50);
        require(Integer.getInteger("pb.waveCreates",0)==waves,"volume restarted audio");
        key('y');track(0);key('y');track(4);
        key('t');track(49);
        require(Integer.getInteger("pb.fullLength",0)==1934328+44,"wrong field WAV");
        int fx=Integer.getInteger("pb.fxCount",0);
        key('e');key(' ');track(37);Thread.sleep(600);
        require(Integer.getInteger("pb.fullLength",0)==2114508+44,"battle audio");
        require(Integer.getInteger("pb.fxCount",0)==fx,"attack played on battle entry");
        key(' ');key(' ');
        for(int i=0;i<200 && Integer.getInteger("pb.fxCount",0)==fx;i++)Thread.sleep(10);
        require(Integer.getInteger("pb.fxCount",0)>fx,"no FX after attack");
        require(Integer.getInteger("pb.streamCreates",0)==(finite?0:1),"stream repeatedly retried");
        key('m');track(0);Thread.sleep(150);
        require(System.getProperty("pb.audible")==null && monitor.paths.size()==1,"background or extra ZIP");
        Object trace=get(audio,"trace");
        String report=(String)Sweep.method(trace,"report").invoke(trace);
        if(mode.equals("clip-loop") || mode.equals("clip-state"))
            require(report.contains("loops=1 faults=0") && report.contains("audio=WAV+ "),"normal loop lost "+report);
        if(one || mode.equals("clip-gate")){
            String last=mode.equals("clip-end")?"END":mode.equals("clip-close")?"CLOSED":"ERROR";
            String cue=mode.equals("clip-gate")?"37 age_ms=-1":"4 ";
            require(report.contains("audio=WAV+ S15 ") && report.contains("faults=1 last="+last+" cue="+cue)
                && report.contains("max_wave_ms=0"),"wrong recovery "+report);
        }
        if(mode.equals("fallback"))require(report.contains("faults=2 last=ERROR") && report.contains("audio=WAV S15 "),"wrong fallback "+report);
        key('o');snap("recovery-"+mode);key('x');key('h');key('z');snap("log-"+mode);
        key('d');snap("detail-"+mode);key('x');
        System.out.println("PASS recover "+mode+" menu, volume, mute, field, battle, FX, stop and one ZIP");
    }
    static void storage(Object bank,Monitor monitor)throws Exception{
        System.out.println("Storage seek="+get(bank,"seek")+" errors="+n(bank,"errors")+" reads="+n(bank,"reads")+
            " connections="+monitor.paths.size()+" free="+Runtime.getRuntime().freeMemory());
        require(n(bank,"errors")==0 && monitor.paths.size()==1 && n(bank,"reads")>0,"storage");
    }
    static void run(Monitor monitor)throws Exception{
        System.out.println("BOOT "+get(bench,"timing")+" "+monitor.paths);
        Object music=prop("music"),bank=get(music,"bank");
        require(bank!=null && n(bank,"reads")==0 && monitor.paths.size()==1,"eager music I/O");
        require(get(prop("opening"),"logo")!=null && n(music,"playing")==0,"logo opened player");
        String failure=System.getProperty("pb.failure");
        if("direct".equals(failure) || failure!=null && failure.startsWith("clip-") || Boolean.getBoolean("pb.paged"))Commands.put(music,"compatibility",true);
        if("clip-eof".equals(failure)){eof();return;}
        if(failure!=null){recover(monitor,failure);return;}
        boolean clock=Boolean.getBoolean("pb.cueClock");
        if(clock){
            for(int i=0;i<600 && n(music,"playing")==0;i++)Thread.sleep(25);
            track(5);
            if(Boolean.getBoolean("pb.paged")){
                long headroom=Long.getLong("pb.pcmAt",0L)-Long.getLong("pb.preparedAt",0L);
                require(headroom>=80000000 && get(prop("opening"),"logo")==null,"logo leaked sound or late prepare");
                System.out.println("PASS title prepared "+headroom/1000000+" ms before start despite 135 ms native delay");
            }
        }else{
            if(Boolean.getBoolean("pb.paged")){
                for(int i=0;i<1200 && System.getProperty("pb.preparedAt")==null;i++)Thread.sleep(10);
                require((boolean)get(music,"standby") && n(music,"playing")==0,"logo not held");
            }
            key(' ');track(4);
            if(Boolean.getBoolean("pb.paged"))require(Integer.getInteger("pb.scoreStarts",0)==1,"obsolete intro started");
        }
        Object pipe=get(music,"stream");
        boolean paged=Boolean.getBoolean("pb.paged");
        if(paged)require(pipe==null && Integer.getInteger("pb.head",0)==4140,"WAV+ attack");
        else require(pipe!=null && Integer.getInteger("pb.firstOnset",-1)>=0,"silent prefetch");
        Throwable[] fail={null};
        var reader=new Thread(()->{
            try{
                var in=new DataInputStream((InputStream)pipe);byte[] b=new byte[4096];
                for(int j=0;;j++)in.readFully(b,0,j%3==0?4096:j%3==1?511:513);
            }catch(EOFException end){}catch(Throwable t){fail[0]=t;}
        });
        reader.setDaemon(true);if(!paged)reader.start();
        if(clock){
            long start=System.currentTimeMillis();
            for(int i=0;i<1120 && n(music,"playing")!=4;i++)Thread.sleep(25);
            track(4);long dt=System.currentTimeMillis()-start;
            require(dt>=24200 && dt<25500,"intro clock "+dt);
            settle();Emu.key(' ');track(31);
            int fade=val("fade");
            require(fade>=8 && fade<14,"late inn "+fade);
            if(paged)require(Long.getLong("pb.pcmAt",0L)>Long.getLong("pb.preparedAt",0L)+20000000,"inn not prepared in fade");
            settle();require(val("scene")==1,"wrong inn");
            Object fx=get(music,"sounds");
            for(int i=0;i<360 && n(fx,"playing")!=98;i++){
                if(i%4==0 && prop("talk")!=null)Emu.key(' ');
                Thread.sleep(50);
            }
            Thread.sleep(100);
            require(n(fx,"playing")==98,"pot effect missing");
            require(paged?Boolean.getBoolean("pb.wav"):n(pipe,"mixed")>0,"pot playback");
            if(paged){
                require(n(fx,"level")==Integer.getInteger("pb.scoreVolume",-1),"pot master");
                require(monitor.paths.size()==1 && n(music,"playing")==31,"extra ZIP or lost inn score");
                System.out.println("PASS WAV+ timed intro "+dt+" ms, menu, new game, pot #98, 1 ZIP");
                key('m');track(0);return;
            }
            System.out.println("PASS timed title "+dt+" ms, menu, inn, pot FX");
        }else{
            key('t');track(49);
            if(paged){
                long lead=Long.getLong("pb.pcmAt",0L)-Long.getLong("pb.preparedAt",0L);
                require(lead>=20000000,"trial not prepared during fade");
                System.out.println("PASS trial prepared "+lead/1000000+" ms before start");
            }
            int x=val("x"),y=val("y");
            for(char c:"wwssadaa".toCharArray())key(c);
            require(x!=val("x") || y!=val("y"),"walk didn't move");
            key('e');require(val("scene")==6,"trial");
            int initial=paged?Integer.getInteger("pb.fxCount",0):n(pipe,"mixed");
            Object st=prop("story"),film=get(get(get(st,"battle"),"rules"),"film");
            key(' ');
            for(int j=0;j<240 && !(boolean)prop("battlePresented");j++)Thread.sleep(15);
            require((boolean)prop("battlePresented"),"no battle shown");
            track(37);
            for(int j=0;j<240 && n(st,"battleFade")!=0;j++)Thread.sleep(15);
            Thread.sleep(250);
            require(n(st,"battleFade")==0 && n(film,"action")==0 && n(film,"cueSerial")==0,"entry sound before command");
            int fx=paged?Integer.getInteger("pb.fxCount",0):n(pipe,"mixed");
            require(fx==initial,"unexpected battle FX before command");
            if(paged){
                long lead=Long.getLong("pb.pcmAt",0L)-Long.getLong("pb.preparedAt",0L);
                require(lead>=20000000,"battle not prepared during fade");
                System.out.println("PASS battle prepared "+lead/1000000+" ms before start, no entry FX");
            }
            String reads="pb.reads."+System.getProperty("pb.currentSerial");
            int before=paged?Integer.getInteger(reads,0):n(pipe,"pulls");
            for(int i=0;i<22;i++){
                if(i==1 || i==4 || i==8)key(' ');
                Thread.sleep(115);
            }
            if(paged){
                int chunks=Integer.getInteger(reads,0)-before;
                require(chunks>=65 && Integer.getInteger("pb.fxCount",0)>fx,"paged regular reads or FX missing");
                require(n(get(music,"sounds"),"level")==Integer.getInteger("pb.scoreVolume",-1),"battle FX master");
                storage(bank,monitor);
                key('m');track(0);
                require(System.getProperty("pb.audible")==null,"score not closed");
                System.out.println("PASS WAV+ skip during prefetch, walk, battle 37, "+chunks+" reads, FX, 1 ZIP");
                return;
            }
            require(n(pipe,"pulls")-before>290 && n(pipe,"mixed")>fx && get(music,"stream")==pipe,"battle stutter");
            System.out.println("PASS walk, battle 37, "+(n(pipe,"pulls")-before)+" packets, "+n(pipe,"mixed")+" FX");
        }
        storage(bank,monitor);
        require(Integer.getInteger("pb.streamCreates",0)==1 && Integer.getInteger("pb.waveCreates",0)==0,"extra players");
        require(Integer.getInteger("pb.flush",0)>0 && Integer.getInteger("pb.prebuffer",0)==160,"buffer");
        key('m');track(0);reader.join(2000);
        require(!reader.isAlive() && fail[0]==null,"reader "+fail[0]);
        key('h');key('z');snap("overview");key('d');snap("detail");key('x');
        require(monitor.paths.size()==1,"reopened");
        System.out.println("PASS 1 ZIP, no reopen, reads "+n(bank,"reads")+", waits "+n(pipe,"waits")+", worst page "+n(bank,"worst")+" ms");
        require(n(pipe,"waits")==0,"starved");
    }
}
