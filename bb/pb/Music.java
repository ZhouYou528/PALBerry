package pb;

import javax.microedition.media.Manager;
import javax.microedition.media.Player;
import javax.microedition.media.PlayerListener;
import javax.microedition.media.control.VolumeControl;

/** One on-demand DOS AdLib bank for all scenes. Only the worker touches the MMAPI player. */
final class Music implements Runnable,PlayerListener,ScoreBank.Request {
    private int desired;
    private volatile int playing;
    private volatile int ticket;
    private volatile boolean compatibility;
    private int cause;
    private boolean whole;
    public boolean current(int serial){return ticket==serial;}
    private boolean titleCue,standby;
    private long requestTime;
    private final ScoreBank bank;
    final Sounds sounds;
    // MMAPI player setup and disposal share one device, even though the
    // two channels play independently. The game thread never takes this lock.
    private final Object device=new Object();
    private final BattleLog log;
    final AudioSettings audio;
    boolean muted(){return muted;}
    synchronized int percent(){return muted || !audio.music() && !audio.effects()?0:level;}
    synchronized int battleCue(int track){
        return bank!=null && bank.has(track)?track:0;
    }
    synchronized boolean prepareChange(int track){
        // A continuous PCM stream switches in place at black. Only the
        // finite player needs to close the field clip and prefetch a new one.
        if(!compatibility || muted || closed || bank==null || !bank.has(track))return false;
        request(0,true,false,track);
        return true;
    }
    synchronized int enterBattle(){
        sounds.request(0,0);
        int keep=!closed && !paused && !muted && audio.music() && playing==desired?desired:0;
        if(log.recording() && audio.music())log.audio(BattleLog.HOLD,keep);
        return keep;
    }
    synchronized void effect(int id){
        if(!closed && !paused && !muted && audio.effects())sounds.request(id,outputLevel(level));
    }
    void stopEffects(){sounds.request(0,0);}
    private volatile int level=65;
    synchronized void applySettings(){
        if(muted!=audio.muted || !audio.music())ticket++;
        level=audio.level;muted=audio.muted;requestTime=System.currentTimeMillis();
        if(muted || !audio.effects())sounds.request(0,0);
        if(started || desired!=0)signal();
    }
    synchronized String adjust(int amount){
        int value=Math.max(0,Math.min(100,level+amount));
        return changeVolume(value,value==0);
    }
    private String changeVolume(int value,boolean mute){
        if(!audio.volume(value,mute))return "音量儲存失敗";
        error=false;applySettings();
        return null;
    }
    // The 9900 attenuates quiet AdLib recordings heavily below mid-scale.
    // Lift the low end in addition to the fixed DOS decoder gain.
    private int outputLevel(int value){
        return value<40?(value*3+1)/2:(2*value+101)/3;
    }
    private void apply(Player p){
        try{
            VolumeControl v=(VolumeControl)p.getControl("VolumeControl");
            if(v!=null)v.setLevel(outputLevel(level));
        }catch(RuntimeException ignored){}
    }
    private boolean muted,paused,closed,changed,started;
    private int fadeTime;
    synchronized void fadeOut(int ms){
        if(desired!=0 && !standby && !closed && !paused && !muted){
            fadeTime=ms;desired=0;ticket++;signal();
        }
    }
    synchronized boolean pending(int track){
        return started && !closed && !paused && !muted && !error &&
            desired==track && playing!=desired;
    }
    private void fade(Player p,int ms){
        if(p==null || ms<=0)return;
        try{
            VolumeControl control=(VolumeControl)p.getControl("VolumeControl");
            if(control==null)return;
            int initial=outputLevel(level);
            long start=System.currentTimeMillis();
            for(int n=1;n<=20;n++){
                synchronized(this){
                    if(changed || closed)return;
                    long delay=start+ms*n/20-System.currentTimeMillis();
                    if(delay>0)try{wait(Math.min(delay,ms/20+1));}catch(InterruptedException e){return;}
                    if(changed || closed)return;
                }
                control.setLevel(initial*(20-n)/20);
            }
        }catch(RuntimeException ignored){}
    }
    private volatile boolean error;

    Music(GameFiles files,BattleLog diagnostics,AudioSettings settings){
        log=diagnostics;audio=settings;bank=files.score;
        // OS 7 native random access. Avoid probing the four-hour player on
        // each cold boot: the 9900 reports S6E after that player starts.
        compatibility=bank!=null && bank.seek;
        sounds=new Sounds(files.samples,files.parts[Banks.VOC],device,log,audio);
        applySettings();
    }
    synchronized String toggle(){
        return changeVolume(muted && level==0?65:level,!muted);
    }
    void request(int track,boolean foreground){
        request(track,foreground,false);
    }
    void request(int track,boolean foreground,boolean title){
        request(track,foreground,title,0);
    }
    synchronized void request(int track,boolean foreground,boolean title,int next){
        boolean hold=compatibility && track==0 && foreground && next>0 && !muted;
        if(hold)track=next;
        if(!audio.music() || bank==null || !bank.has(track))track=0;
        if(!foreground)sounds.request(0,0);
        title=title && (track==4 || track==5);
        hold=hold && track>0;
        if(closed)return;
        if(desired==track && paused==!foreground && titleCue==title){
            if(standby==hold)return;
            if(!hold){
                // Same ticket and same player. Release the start gate.
                standby=false;requestTime=System.currentTimeMillis();notifyAll();return;
            }
        }
        standby=hold;ticket++;
        if(desired!=track)error=false;
        requestTime=System.currentTimeMillis();
        titleCue=title;desired=track;paused=!foreground;
        signal();
    }
    private void signal(){
        changed=true;
        if(!started && !closed && desired>0 && !paused && !muted){
            try{new Thread(this).start();started=true;}
            catch(OutOfMemoryError low){error=true;}
            catch(RuntimeException denied){error=true;}
        }
        notifyAll();
    }
    void shutdown(){
        synchronized(this){sounds.close();closed=true;ticket++;notifyAll();}
        if(bank!=null)bank.close();
    }
    static void release(Player p){
        if(p==null)return;
        try{p.stop();}catch(Exception ignored){}
        try{p.deallocate();}catch(RuntimeException ignored){}
        try{p.close();}catch(RuntimeException ignored){}
    }
    private volatile ScoreStream stream;
    String status(){
        if(bank==null)return "No DOS HQ  ";
        if(audio.output==AudioSettings.ERROR)return "WAV error "+AudioSettings.code(audio.streamStage)+"  ";
        if(bank.errors!=0)return "HQ read error  ";
        if(compatibility)return (whole?"WAV ":"WAV+ ")+(cause>0?AudioSettings.code(cause)+"  ":"")+
            bank.reads+" / "+bank.worst+"ms  ";
        return (bank.seek?"HQ ":"HQ seq ")+bank.reads+" / "+bank.worst+"ms  ";
    }
    private static void buffer(Player p,boolean flush){
        try{ScoreBuffer.tune(p,flush);}
        catch(NoClassDefFoundError absent){}
    }
    private void select(ScoreStream pipe,Player p,int track,boolean title,long requested)throws java.io.IOException{
        if(log.recording())log.audio(track==0?BattleLog.PCM_STOP:BattleLog.PCM_START,track);
        pipe.select(track,title,requested);
        if(p!=null)buffer(p,true);
        if(log.recording())log.audio(track==0?BattleLog.PCM_OFF:BattleLog.PCM_ON,track);
    }
    // One PCM player across cues. It is closed on pause / mute rather
    // than letting a native consumer keep the game alive in the background.
    private Player livePlayer;
    private int backendError;
    private boolean ended;
    private boolean clipRetry;
    private long clipStarted;
    public synchronized void playerUpdate(Player p,String event,Object data){
        if(livePlayer!=p || closed || backendError!=0)return;
        if(PlayerListener.ERROR.equals(event))backendError=61;
        else if(PlayerListener.CLOSED.equals(event))backendError=62;
        else if(PlayerListener.END_OF_MEDIA.equals(event))ended=true;
        else if(compatibility && ended && PlayerListener.STARTED.equals(event)){
            // JSR-135 posts END_OF_MEDIA even when looping indefinitely.
            ended=false;audio.trace.looped();notifyAll();return;
        }
        else return;
        // A callback may wake the owner. It never creates another player.
        changed=true;notifyAll();
    }
    public void run(){
        if(!compatibility){
            runStream();
            synchronized(this){
                if(closed)return;
                compatibility=true;
                cause=audio.streamStage==0?6:audio.streamStage;
            }
        }
        // Rebuild a failed finite player once, always after release. If
        // the replacement also fails, keep the materialized WAV fallback.
        for(;;){
            synchronized(this){
                if(closed)return;
                backendError=0;ended=false;changed=true;error=false;
            }
            runClips();
            synchronized(this){
                if(closed)return;
                if(whole)break;
                cause=audio.streamStage;
                if(cause==15 && !clipRetry)clipRetry=true;
                else whole=true;
            }
        }
        synchronized(this){
            if(!closed){
                backendError=0;ended=false;error=true;started=false;
                audio.output=AudioSettings.ERROR;
                if(log.recording())log.audio(BattleLog.PCM_FAIL,desired);
            }
        }
    }
    private void runStream(){
        Player p=null;
        int current=0,previous=-1;boolean opening=false;
        long probe=0;
        try{
            for(;;){
                int id,ms;
                boolean active,title;long requested;
                synchronized(this){
                    while(!closed && !changed){
                        long now=System.currentTimeMillis();
                        if(current!=0 && (now>=probe || probe-now>3000)){
                            if(previous==stream.pulls){
                                audio.streamStage=7;throw new java.io.IOException("PCM stalled");
                            }
                            previous=stream.pulls;probe=now+2000;
                        }
                        try{wait(current==0?0:probe-now);}catch(InterruptedException ignored){}
                    }
                    if(closed)return;
                    if(backendError!=0 || ended && stream!=null && !stream.complete()){
                        audio.streamStage=backendError!=0?backendError:63;throw new java.io.IOException("PCM backend");
                    }
                    active=!paused && !muted && audio.music();
                    title=titleCue;requested=requestTime;
                    changed=false;id=desired;ms=fadeTime;fadeTime=0;
                }
                if(active && id==0 && current!=0)fade(p,ms);
                synchronized(device){
                    boolean reset;
                    synchronized(this){
                        if(changed || closed)continue;
                        reset=!active || ended;
                        if(reset){livePlayer=null;ended=false;}
                    }
                    if(reset){
                        if(stream!=null){sounds.route(null);stream.close();stream=null;}
                        playing=current=0;release(p);p=null;
                        if(!active)continue;
                    }
                    int track=id;
                    if(p==null){
                        // Never open a blank stream during the logo. The first
                        // pull must be backed by the real title or menu cue.
                        if(track==0)continue;
                        stream=new ScoreStream(bank,audio.trace);
                        stream.startSong(track,title,requested);
                        audio.streamStage=1;
                        p=Manager.createPlayer(stream,"audio/x-wav");
                        synchronized(this){livePlayer=p;}
                        p.addPlayerListener(this);
                        audio.streamStage=2;p.realize();buffer(p,false);
                        audio.streamStage=3;p.prefetch();
                        audio.streamStage=4;apply(p);p.start();stream.startClock();
                        sounds.route(stream);audio.output=bank.seek?AudioSettings.HQ:AudioSettings.SEQUENTIAL;audio.streamStage=0;
                    }else{
                        if(current!=id || opening!=title)
                            select(stream,p,track,title,requested);
                        apply(p);
                    }
                    if(current!=id){previous=stream.pulls;probe=System.currentTimeMillis()+2000;}
                    opening=title;playing=current=id;
                }
            }
        }catch(Exception unsupported){}
        catch(OutOfMemoryError low){audio.streamStage=16;}
        finally{
            synchronized(device){
                synchronized(this){
                    livePlayer=null;
                    if(!closed){
                        if(backendError!=0)audio.streamStage=backendError;
                        audio.trace.streamFailure(audio.streamStage,stream==null?0:stream.pulls);
                    }
                }
                if(stream!=null){sounds.route(null);stream.close();stream=null;}
                playing=0;release(p);
            }
        }
    }

    private ScoreClip openClip(int id,boolean title)throws java.io.IOException{
        if(bank.seek){
            try{return NativeClip.create(bank,id,title,audio.trace);}
            catch(NoClassDefFoundError absent){}
        }
        return new ScoreClip(bank,id,title,audio.trace);
    }
    // Called under the Music monitor. The listener never calls MMAPI.
    private void clipFault(int id,boolean preparing)throws java.io.IOException{
        audio.streamStage=15;
        long now=System.currentTimeMillis();
        audio.trace.clipFault(id,backendError==0?63:backendError,preparing?-1:(int)(now-clipStarted),whole);
        // Keep time already spent playing out of startup measurements.
        if(!preparing)requestTime=now;
        throw new java.io.IOException("WAV backend");
    }
    // END_OF_MEDIA and the following STARTED need not be delivered together.
    // Only the worker waits, and only at a loop boundary. A new request,
    // mute, pause or shutdown must not wait for this check.
    private void checkLoop(Player p,int serial)throws java.io.IOException{
        synchronized(this){
            if(!current(serial) || closed)return;
            if(backendError!=0)clipFault(playing,false);
            if(!ended)return;
            long deadline=System.currentTimeMillis()+250;
            while(ended && current(serial) && !closed && backendError==0){
                long rest=deadline-System.currentTimeMillis();
                if(rest<=0 || rest>250)break;
                try{wait(rest);}catch(InterruptedException interrupted){break;}
            }
            if(!current(serial) || closed)return;
            if(backendError!=0)clipFault(playing,false);
            if(!ended)return;
        }
        // Some backends continue playback without a second STARTED.
        boolean running=false;
        synchronized(device){
            try{running=p.getState()==Player.STARTED;}catch(RuntimeException ignored){}
        }
        synchronized(this){
            if(!current(serial) || closed)return;
            if(backendError!=0 || ended && !running)clipFault(playing,false);
            if(ended){ended=false;audio.trace.looped();}
        }
    }
    // One finite player at a time. Retire the read-ahead worker before
    // releasing the player so a blocked consumer can finish promptly.
    private void runClips(){
        Player p=null;
        ScoreClip clip=null;
        int cachedId=0;
        boolean cachedTitle=false;
        byte[] cached=null;
        try{
            for(;;){
                int id,serial,ms;
                boolean title;
                long requested;
                synchronized(this){
                    while(!changed && !closed)try{wait();}catch(InterruptedException ignored){}
                    if(closed)return;
                    changed=false;serial=ticket;title=titleCue;
                    id=paused || muted || !audio.music()?0:desired;
                    ms=fadeTime;fadeTime=0;requested=requestTime;
                }
                if(p!=null && id==playing && title==cachedTitle){
                    checkLoop(p,serial);
                    if(!current(serial))continue;
                    synchronized(device){apply(p);}
                    continue;
                }
                if(p!=null && id==0)fade(p,ms);
                if(p!=null){
                    synchronized(this){
                        // An old cue being retired cannot poison its successor.
                        if(id!=0 && id!=playing && backendError==0 && !ended)clipRetry=false;
                        livePlayer=null;backendError=0;ended=false;
                    }
                }
                if(clip!=null){clip.close();clip=null;}
                if(p!=null){
                    synchronized(device){release(p);p=null;}
                    audio.trace.clip(0,0);playing=0;
                }
                if(id==0)continue;
                if(log.recording())log.audio(BattleLog.PCM_LOAD,id);
                audio.streamStage=10;
                if(!whole){
                    clip=openClip(id,title);cachedTitle=title;
                }else if(cachedId!=id || cachedTitle!=title){
                    cached=null;cachedId=0;
                    // The streaming paths have failed. Keep room for
                    // map changes, save rollback and the native player itself.
                    Runtime runtime=Runtime.getRuntime();
                    long needed=bank.pcmBytes(id)+2097152L;
                    if(runtime.freeMemory()<needed)runtime.gc();
                    if(runtime.freeMemory()<needed){
                        audio.streamStage=16;throw new java.io.IOException("WAV memory");
                    }
                    long before=System.currentTimeMillis();
                    cached=bank.wave(id,title,this,serial);
                    if(cached==null)continue;
                    audio.trace.wave(id,(int)(System.currentTimeMillis()-before));
                    cachedId=id;cachedTitle=title;
                }
                if(!current(serial))continue;
                long ready=System.currentTimeMillis();
                synchronized(device){
                    if(!current(serial))continue;
                    audio.streamStage=11;
                    java.io.InputStream input=clip;
                    if(clip!=null)clip.begin();
                    else input=new java.io.ByteArrayInputStream(cached);
                    p=Manager.createPlayer(input,"audio/x-wav");
                    synchronized(this){livePlayer=p;}
                    p.addPlayerListener(this);
                    audio.streamStage=12;p.realize();p.setLoopCount(-1);
                    if(clip!=null)buffer(p,false);
                    if(log.recording())log.audio(BattleLog.PCM_PREP,id);
                    audio.streamStage=13;p.prefetch();
                }
                // No MMAPI lock while waiting. A seek, mute, skip or pause
                // invalidates the ticket; no stale intro or old save can start.
                synchronized(this){
                    while(current(serial) && standby && backendError==0 && !ended && !closed)
                        try{wait();}catch(InterruptedException ignored){}
                    if(current(serial) && (backendError!=0 || ended))clipFault(id,true);
                    requested=requestTime;
                }
                synchronized(device){
                    if(!current(serial)){
                        synchronized(this){livePlayer=null;ended=false;backendError=0;}
                        if(clip!=null){clip.close();clip=null;}
                        release(p);p=null;continue;
                    }
                    audio.trace.prepared(id,ready,requested,clip==null?0:clip.consumed);
                    audio.streamStage=14;apply(p);
                    if(log.recording())log.audio(BattleLog.PCM_START,id);
                    p.start();
                    clipStarted=System.currentTimeMillis();
                    audio.trace.clip(id,requested);
                    playing=id;audio.output=whole?AudioSettings.WAVE:AudioSettings.PAGED;audio.streamStage=cause;
                    if(log.recording())log.audio(BattleLog.PCM_ON,id);
                }
            }
        }catch(Exception failed){}
        catch(OutOfMemoryError low){audio.streamStage=16;}
        finally{
            synchronized(this){livePlayer=null;}
            if(clip!=null)clip.close();
            synchronized(device){release(p);}
            audio.trace.clip(0,0);playing=0;
        }
    }
}
