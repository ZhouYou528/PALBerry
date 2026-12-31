package javax.microedition.media;

import java.io.*;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import javax.sound.midi.MidiSystem;
import javax.microedition.media.control.VolumeControl;

/** Optional headless MMAPI sink. Parse the real SMF and count lifecycle events.
 * This test class is never added to the application JAR. */
public final class Manager {
    private static Player streaming(InputStream input)throws Exception{
        int n=Integer.getInteger("pb.streamCreates",0);
        String failure=System.getProperty("pb.failure","");
        PlayerListener[] listener={null};
        System.setProperty("pb.streamCreates",String.valueOf(1+n));
        DataInputStream in=new DataInputStream(input);
        byte[] header=new byte[44];in.readFully(header);
        if(header[0]!='R' || header[36]!='d' || header[22]!=1 || (header[24]&255)!=0 || header[25]!=125 || header[34]!=16)
            throw new AssertionError("stream header");
        // Simulate a backend that tries to spool the whole WAV at open.
        if("prefetch".equals(failure))throw new IOException("nonseekable stream");
        if(Boolean.getBoolean("pb.spool")){
            for(int i=0;i<200;i++)in.readFully(new byte[512]);
            throw new AssertionError("unbounded prefetch");
        }
        byte[] prefetch=new byte[1024];in.readFully(prefetch);
        int onset=-1;
        for(int j=0;j<prefetch.length;j+=2)
            if(Math.abs((short)((prefetch[j]&255)|(prefetch[j+1]<<8)))>32){onset=j/2;break;}
        if(n==0){
            System.setProperty("pb.firstOnset",String.valueOf(onset));
            if(Boolean.getBoolean("pb.bb9900") && onset<0)throw new IOException("blank initial playback");
        }
        return (Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class[]{Player.class},(proxy,m,args)->{
            if(m.getName().equals("addPlayerListener"))listener[0]=(PlayerListener)args[0];
            if(m.getName().equals("getControl")){
                String id=(String)args[0];
                if(id.endsWith("StreamingBufferControl")){
                    ClassLoader loader=input.getClass().getClassLoader();
                    Class<?> type=Class.forName(id,true,loader);
                    return Proxy.newProxyInstance(loader,new Class[]{type},(control,op,a)->{
                        if(op.getName().equals("flush"))
                            System.setProperty("pb.flush",String.valueOf(Integer.getInteger("pb.flush",0)+1));
                        else System.setProperty("pb.prebuffer",a[0].toString());
                        return null;
                    });
                }
                return Proxy.newProxyInstance(Player.class.getClassLoader(),new Class[]{VolumeControl.class},
                    (v,op,a)->{System.setProperty("pb.liveVolume",a[0].toString());return a[0];});
            }
            if(m.getName().equals("start")){
                System.setProperty("pb.streaming","true");
                if(!failure.isEmpty() && !"stall".equals(failure)){
                    Thread notify=new Thread(()->{
                        try{Thread.sleep(35);}catch(InterruptedException e){return;}
                        String event=switch(failure){
                            case "early"->PlayerListener.END_OF_MEDIA;
                            case "closed"->PlayerListener.CLOSED;
                            default->PlayerListener.ERROR;
                        };
                        listener[0].playerUpdate((Player)proxy,event,"simulated stream error");
                        try{Thread.sleep(260);}catch(InterruptedException e){return;}
                        listener[0].playerUpdate((Player)proxy,PlayerListener.CLOSED,null);
                        System.setProperty("pb.stale","true");
                    });
                    notify.setDaemon(true);notify.start();
                }
                if(!Boolean.getBoolean("pb.score") && !Boolean.getBoolean("pb.controls")){
                    Thread sink=new Thread(()->{
                        byte[] b=new byte[1024];
                        try{for(;;){Thread.sleep(16);in.readFully(b);}}
                        catch(IOException|InterruptedException stopped){}
                    },"MMAPI test consumer");
                    sink.setDaemon(true);sink.start();
                }
            }
            if(m.getName().equals("close")){
                System.clearProperty("pb.streaming");
                if(listener[0]!=null)listener[0].playerUpdate((Player)proxy,PlayerListener.CLOSED,null);
            }
            return null;
        });
    }

    private static int count,waves,blocks;
    public static Player createPlayer(InputStream input,String mime)throws Exception{
        System.setProperty("pb.player",mime);
        if(mime.equals("audio/x-wav")){
            if(input.getClass().getName().endsWith(".ScoreStream"))return streaming(input);
            final boolean[] score={false},loop={false};
            final PlayerListener[] listener={null};
            boolean paged=input.getClass().getName().endsWith("Clip");
            String fault=System.getProperty("pb.failure","");
            int length=input.available();
            byte[] clip=paged?input.readNBytes(4140):input.readAllBytes();
            if(paged){
                int declared=java.nio.ByteBuffer.wrap(clip).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(40);
                if(declared+44!=length || clip.length!=4140 || !input.markSupported())throw new AssertionError("bad paged header");
                input.reset();
                if(!Arrays.equals(input.readNBytes(4140),clip))throw new AssertionError("unstable attack");
                System.setProperty("pb.head",""+clip.length);
            }
            int hashWav=Arrays.hashCode(clip);
            java.util.zip.CRC32 checksum=new java.util.zip.CRC32();
            checksum.update(clip);
            long crc=checksum.getValue();
            try(var audio=javax.sound.sampled.AudioSystem.getAudioInputStream(new ByteArrayInputStream(clip))){
                var fmt=audio.getFormat();
                if(!Boolean.getBoolean("pb.old") && (fmt.getChannels()!=1 || (fmt.getSampleRate()!=16000 && fmt.getSampleRate()!=32000) || fmt.getSampleSizeInBits()!=16 ||
                   fmt.isBigEndian() || audio.getFrameLength()<1))throw new AssertionError("PCM "+fmt);
                System.setProperty("pb.waveCreates",Integer.toString(++waves));
            }
            int wave=waves;
            return (Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class[]{Player.class},(proxy,m,args)->{
                if(m.getName().equals("getState"))return "clip-state".equals(fault)?Player.STARTED:Player.PREFETCHED;
                if(m.getName().equals("prefetch") && paged){
                    if("clip-gate".equals(fault) && length==2114508+44 && System.getProperty("pb.gateError")==null){
                        System.setProperty("pb.gateError","yes");
                        listener[0].playerUpdate((Player)proxy,PlayerListener.ERROR,"new cue in standby");
                    }
                    if(Boolean.getBoolean("pb.cueClock"))Thread.sleep(135);
                    // Hold the trial battle player past the first bright frame.
                    if(length==2114508+44 && "direct".equals(System.getProperty("pb.failure")))Thread.sleep(1100);
                    System.setProperty("pb.preparedAt",""+System.nanoTime());
                }
                if(m.getName().equals("setLoopCount"))loop[0]=score[0]=args[0].equals(-1);
                if(m.getName().equals("addPlayerListener")){
                    listener[0]=(PlayerListener)args[0];score[0]=true;
                }
                if(m.getName().equals("getControl"))
                    return Proxy.newProxyInstance(Player.class.getClassLoader(),new Class[]{VolumeControl.class},
                        (v,method,a)->{
                            if(method.getName().equals("setLevel") && score[0])System.setProperty("pb.scoreVolume",a[0].toString());
                            return a[0];
                        });
                if(m.getName().equals("start")){
                    if(score[0]){
                        if(Boolean.getBoolean("pb.stopInPCM"))Runtime.getRuntime().halt(72);
                        if(Boolean.getBoolean("pb.rejectScore"))throw new IllegalStateException("simulated WAV failure");
                        if(System.getProperty("pb.audible")!=null)throw new AssertionError("score overlap");
                        if(loop[0]){
                            if(System.getProperty("pb.streaming")!=null)throw new AssertionError("live player not released");
                            if(clip[25]!=125 || length<=65536)throw new AssertionError("truncated track");
                            System.setProperty("pb.fullLength",""+length);
                            if(paged){
                                int serial=waves;
                                System.setProperty("pb.currentSerial",""+serial);
                                System.setProperty("pb.scoreStarts",""+(Integer.getInteger("pb.scoreStarts",0)+1));
                                Thread consumer=new Thread(()->{
                                    byte[] chunk=new byte[2048];
                                    try{
                                        for(int k=1;;k++){
                                            Thread.sleep("clip-eof".equals(fault)?5:32);
                                            int got=input.read(chunk);
                                            if(got<0){
                                                if(Integer.getInteger("pb.currentSerial",-1)!=serial)return;
                                                listener[0].playerUpdate((Player)proxy,PlayerListener.END_OF_MEDIA,null);
                                                input.reset();
                                                if("clip-eof".equals(fault))Thread.sleep(40);
                                                listener[0].playerUpdate((Player)proxy,PlayerListener.STARTED,Long.valueOf(0));
                                                System.setProperty("pb.loop."+length,"true");
                                                continue;
                                            }
                                            if(got>0)System.setProperty("pb.reads."+serial,""+k);
                                        }
                                    }catch(InterruptedException|IOException released){}
                                },"finite MMAPI reader");
                                consumer.setDaemon(true);consumer.start();
                            }
                            if(("fallback".equals(fault) && paged) || ("both".equals(fault) && wave<=3) ||
                                    ("clip-error".equals(fault) && wave==1)){
                                listener[0].playerUpdate((Player)proxy,PlayerListener.ERROR,"simulated WAV error");
                            }
                            if("clip-close".equals(fault) && wave==1)
                                listener[0].playerUpdate((Player)proxy,PlayerListener.CLOSED,null);
                            if(wave==1 && ("clip-loop".equals(fault) || "clip-end".equals(fault) || "clip-state".equals(fault))){
                                Thread loopEvent=new Thread(()->{
                                    try{
                                        Thread.sleep(35);
                                        listener[0].playerUpdate((Player)proxy,PlayerListener.END_OF_MEDIA,null);
                                        if("clip-loop".equals(fault)){
                                            Thread.sleep(45);
                                            listener[0].playerUpdate((Player)proxy,PlayerListener.STARTED,Long.valueOf(0));
                                        }
                                    }catch(InterruptedException ignored){}
                                });
                                loopEvent.setDaemon(true);loopEvent.start();
                            }
                        }
                        if(listener[0]!=null && !loop[0]){
                            if(Boolean.getBoolean("pb.rejectWaves"))throw new IOException("finite WAV rejected");
                            if(clip.length>262188 || clip.length<49196)throw new AssertionError("unbounded packet");
                            var chk=new java.util.zip.CRC32();chk.update(clip,44,clip.length-44);
                            System.setProperty("pb.block."+(++blocks),(clip.length-44)+"/"+chk.getValue());
                            System.setProperty("pb.blocks",String.valueOf(blocks));
                            Thread callback=new Thread(()->{
                                try{Thread.sleep((clip.length-44)/64);}catch(InterruptedException ignored){}
                                listener[0].playerUpdate((Player)proxy,PlayerListener.END_OF_MEDIA,null);
                            });
                            callback.setDaemon(true);callback.start();
                        }
                        System.setProperty("pb.audible","PCM");
                        System.setProperty("pb.scoreHash",Integer.toString(hashWav));
                        System.setProperty("pb.scoreCRC",Long.toString(crc));
                        System.setProperty("pb.pcmAt",Long.toString(System.nanoTime()));
                        return null;
                    }
                    if(Boolean.getBoolean("pb.stopInWav"))Runtime.getRuntime().halt(73);
                    System.setProperty("pb.fxCount",""+(Integer.getInteger("pb.fxCount",0)+1));
                    System.setProperty("pb.fxAt",Long.toString(System.nanoTime()));
                    System.setProperty("pb.wav","true");
                }
                if(score[0] && (m.getName().equals("stop") || m.getName().equals("close"))){
                    if(paged)System.clearProperty("pb.currentSerial");
                    if(System.clearProperty("pb.audible")!=null)System.setProperty("pb.pcmOff",Long.toString(System.nanoTime()));
                    if(paged && m.getName().equals("close"))listener[0].playerUpdate((Player)proxy,PlayerListener.CLOSED,null);
                }
                return null;
            });
        }
        if(!mime.equals("audio/midi"))throw new IOException("unexpected type");
        byte[] bytes=input.readAllBytes();
        long micros=MidiSystem.getSequence(new ByteArrayInputStream(bytes)).getMicrosecondLength();
        if(micros<=0)throw new IOException("empty track");
        int hash=Arrays.hashCode(bytes);
        if(Integer.toString(hash).equals(System.getProperty("pb.blockMidi")))throw new AssertionError("native MIDI slot 37/38");
        System.out.println("Parsed MIDI "+micros/1000+" ms");
        int serial=++count;
        final boolean[] loop={false};
        return (Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class[]{Player.class},(proxy,m,args)->{
            switch(m.getName()){
            case "setLoopCount":loop[0]=args[0].equals(-1);return null;
            case "getControl":
                return Proxy.newProxyInstance(Player.class.getClassLoader(),new Class[]{VolumeControl.class},
                    (v,method,a)->{
                        if(method.getName().equals("setLevel"))System.setProperty("pb.volume",a[0].toString());
                        return a[0];
                    });
            case "start":
                if(Boolean.getBoolean("pb.stopInMidi"))Runtime.getRuntime().halt(72);
                if(!loop[0] || System.getProperty("pb.audible")!=null)throw new AssertionError("overlap / missing loop");
                System.setProperty("pb.serial",Integer.toString(serial));
                System.setProperty("pb.audible",Integer.toString(hash));return null;
            case "stop":case "close":System.clearProperty("pb.audible");return null;
            case "realize":case "prefetch":case "deallocate":return null;
            default:throw new AssertionError(m.getName());
            }
        });
    }
}
