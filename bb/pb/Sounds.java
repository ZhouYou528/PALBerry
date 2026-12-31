package pb;

import java.io.*;
import javax.microedition.media.Manager;
import javax.microedition.media.Player;
import javax.microedition.media.control.VolumeControl;

/** DOS Creative Voice PCM -> a single in-memory MMAPI WAV channel.
 * A superseded effect is discarded. Never open a device file from a script. */
final class Sounds implements Runnable {
    private final MediaPages source;
    private Player current;
    // Accessed only while holding device. A running music stream already owns
    // the PCM output. Do not start a second hardware player for a short hit.
    private ScoreStream sink;
    void route(ScoreStream next){
        if(sink!=null)sink.effect(null);
        if(next!=null)stop();
        sink=next;
    }
    private int requested,level;
    private boolean dirty,started,closed;
    private final byte[][] memory;
    private final Object device;
    private final BattleLog log;
    final AudioSettings audio;
    private int playing;
    Sounds(MediaPages source,byte[][] bank,Object lock,BattleLog diagnostics,AudioSettings settings){log=diagnostics;audio=settings;this.source=source;memory=bank;device=lock;}
    boolean available(){return memory!=null;}
    synchronized void request(int id,int volume){
        if(memory==null || closed)return;
        if(id<=0 || volume<=0 || id>=memory.length || (source==null?memory[id]==null:!source.present(id)))id=0;
        if(id==0 && !started)return;
        requested=id;level=volume;dirty=true;
        if(!started){
            try{new Thread(this).start();started=true;}
            catch(OutOfMemoryError low){dirty=false;return;}
            catch(RuntimeException denied){dirty=false;return;}
        }
        notifyAll();
    }
    synchronized void close(){closed=true;notifyAll();}
    static void put(byte[] b,int i,int v){
        for(int n=0;n<4;n++){b[i+n]=(byte)v;v>>>=8;}
    }
    static byte[] header(int count){return header(count,16000);}
    static byte[] header(int count,int rate){
        byte[] w=new byte[44+count*2];
        put(w,0,0x46464952);put(w,4,w.length-8);put(w,8,0x45564157);put(w,12,0x20746d66);
        put(w,16,16);put(w,20,65537);put(w,24,rate);put(w,28,rate*2);put(w,32,0x100002);
        put(w,36,0x61746164);put(w,40,count*2);
        return w;
    }
    static byte[] wave(byte[] b)throws IOException{
        FieldData.check(b.length>=33 && b[0]==67 && b[1]==114 && b[19]==26);
        int start=MapData.word(b,20);
        FieldData.check(start>=26 && start+6<b.length && b[start]==1 && b[start+5]==0);
        int len=MapData.word(b,start+1)+((b[start+3]&255)<<16)-2;
        FieldData.check(len>0 && len<=131072 && len<=b.length-start-6);
        int hz=1000000/(256-(b[start+4]&255));
        FieldData.check(hz>=3500 && hz<=48000);
        // Use one PCM format for the device instead of switching the mixer
        // between DOS rates such as 9009 Hz. Decode on the FX worker only.
        final int rate=16000;
        int count=(int)(((long)len*rate+hz/2)/hz);
        FieldData.check(count>=1 && count<=131072);
        byte[] w=header(count);
        int end=start+6+len-1,pos=start+6,frac=0;
        for(int i=44;i<w.length;i+=2){
            int a=b[pos]&255,c=pos<end?b[pos+1]&255:a;
            int value=((a-128)<<8)+(c-a)*frac*256/rate;
            // One fixed gain for all VOC effects before the master volume.
            // Leave 4.08 dB of headroom and keep the short edge ramps.
            value=value*5/8;
            if(i<108)value=value*(i-44)/64;
            if(i>w.length-130)value=value*(w.length-2-i)/128;
            w[i]=(byte)value;w[i+1]=(byte)(value>>8);
            frac+=hz;pos+=frac/rate;frac%=rate;
        }
        return w;
    }
    // Worker-owned direct-mapped cache. Cap retained audio at 64 KiB.
    // Repeated magic effects reuse PCM instead of reading and copying VOC.
    private final int[] tags=new int[4];
    private final byte[][] clips=new byte[4][];
    private byte[] clip(int id)throws IOException{
        int slot=id&3;
        if(tags[slot]==id)return clips[slot];
        byte[] pcm=wave(source==null?memory[id]:source.get(id));
        if(pcm.length<=16384){clips[slot]=pcm;tags[slot]=id;}
        return pcm;
    }
    private void stop(){
        if(current!=null){
            if(log.recording())log.audio(BattleLog.STOP_FX,playing);
            Music.release(current);
            if(log.recording())log.audio(BattleLog.QUIET_F,playing);
        }
        current=null;
    }
    public void run(){
        try{
            for(;;){
                int id,v;
                synchronized(this){
                    while(!dirty && !closed)try{wait();}catch(InterruptedException ignored){}
                    if(closed)return;
                    dirty=false;id=requested;v=level;
                }
                synchronized(device){
                    stop();
                    if(sink!=null && id==0)sink.effect(null);
                }
                synchronized(this){if(id==0 || dirty || closed || !audio.effects())continue;}
                try{
                    if(log.recording())log.audio(BattleLog.FX_DECODE,id);
                    byte[] pcm=clip(id);
                    synchronized(device){
                        synchronized(this){if(dirty || closed)continue;}
                        if(log.recording())log.audio(BattleLog.FX_LOAD,id);
                        playing=id;
                        if(sink!=null){
                            if(log.recording())log.audio(BattleLog.FX_START,id);
                            sink.effect(pcm);
                            if(log.recording())log.audio(BattleLog.FX_ON,id);
                            continue;
                        }
                        current=Manager.createPlayer(new ByteArrayInputStream(pcm),"audio/x-wav");
                        current.realize();current.prefetch();
                        VolumeControl volume=(VolumeControl)current.getControl("VolumeControl");
                        if(volume!=null)volume.setLevel(v);
                        synchronized(this){if(dirty || closed)continue;}
                        if(log.recording())log.audio(BattleLog.FX_START,id);
                        current.start();audio.trace.clipFx();
                        if(log.recording())log.audio(BattleLog.FX_ON,id);
                    }
                }catch(Exception unsupported){
                    if(log.recording())log.audio(BattleLog.FX_FAIL,id);
                    synchronized(device){stop();}
                }catch(OutOfMemoryError low){
                    if(log.recording())log.audio(BattleLog.FX_FAIL,-id);
                    synchronized(device){stop();}
                }
            }
        }finally{synchronized(device){stop();}}
    }
}
