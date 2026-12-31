package pb;

import javax.microedition.rms.RecordStore;

/** The old source byte is retained for RMS compatibility. */
final class AudioSettings {
    final AudioLog trace=new AudioLog();
    int enabled=3,level=65;
    static final int HQ=4,SEQUENTIAL=5,ERROR=6,WAVE=7,PAGED=8;
    static String code(int stage){
        return stage==61?"S6E":stage==62?"S6C":stage==63?"S6T":"S"+stage;
    }
    volatile int output,streamStage;
    boolean muted,missing;
    private volatile int channels=3;
    boolean music(){return (channels&1)!=0;}
    boolean effects(){return (channels&2)!=0;}
    boolean score(){return music() && !missing;}
    int mode(){return score()?(effects()?4:6):effects()?2:0;}
    void detach(){missing=false;output=streamStage=0;}
    void load(){
        RecordStore store=null;
        try{
            store=RecordStore.openRecordStore("PBVolume",false);
            byte[] b=store.getRecord(1);
            // v0.6.9 and earlier stored only level and mute.
            if((b.length==2 || (b.length==5 && b[2]==1 && b[3]>=0 && b[3]<=2 &&
                    b[4]>=0 && b[4]<=3)) && b[0]>=0 && b[0]<=100 && (b[1]==0 || b[1]==1)){
                level=b[0];muted=b[1]!=0 || level==0;
                if(b.length==5){enabled=b[4];}
            }
        }catch(Exception absent){}
        finally{if(store!=null)try{store.closeRecordStore();}catch(Exception ignored){}}
        channels=enabled;
    }
    private boolean write(int mask,int volume,boolean mute){
        RecordStore store=null;
        try{
            byte[] b={(byte)volume,(byte)(mute?1:0),1,1,(byte)mask};
            store=RecordStore.openRecordStore("PBVolume",true);
            if(store.getNumRecords()==0)store.addRecord(b,0,b.length);
            else store.setRecord(1,b,0,b.length);
            return true;
        }catch(Exception failure){return false;}
        finally{if(store!=null)try{store.closeRecordStore();}catch(Exception ignored){}}
    }
    boolean save(int mask,int volume,boolean mute){
        if(!write(mask,volume,mute))return false;
        enabled=mask;level=volume;muted=mute;
        channels=enabled;
        return true;
    }
    boolean volume(int value,boolean mute){
        return save(enabled,value,mute);
    }
}
