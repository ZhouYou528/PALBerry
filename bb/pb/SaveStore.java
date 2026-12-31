package pb;
import java.io.IOException;
import javax.microedition.rms.*;

/** Each slot and backup has its own RMS store. The first record remains
 * byte-compatible with the pre-island save. Larger payloads have an explicit
 * length, pieces below 16 KiB and a checksum over the complete byte stream. */
final class SaveStore {
    private static final int CHUNK=15360,HEADER=0x50425335;
    static final int MAX=196608;
    private static String key(String prefix,int slot)throws IOException{
        if(slot<1 || slot>4 || prefix.length()>30)throw new IOException("Save slot");
        return prefix+slot;
    }
    private static void pack(byte[] data,int at,int value){
        for(int i=0;i<4;i++)data[at+i]=(byte)(value>>>(8*i));
    }
    private static byte[] payload(RecordStore r)throws Exception{
        if(r.getNumRecords()==0)return null;
        int size=r.getRecordSize(1);
        if(size<=4 || size>16384)throw new IOException("Save size");
        byte[] buf=r.getRecord(1),plain;
        if(size==12 && MapData.integer(buf,4)==HEADER){
            int count=MapData.integer(buf,8);
            if(count<=16380 || count>MAX-4)throw new IOException("Save length");
            plain=new byte[count];
            for(int offset=0;offset<count;offset+=CHUNK){
                int id=2+offset/CHUNK;
                if(r.getRecordSize(id)!=Math.min(CHUNK,count-offset))throw new IOException("Save chunk");
                r.getRecord(id,plain,offset);
            }
        }else{
            plain=new byte[size-4];
            System.arraycopy(buf,4,plain,0,plain.length);
        }
        if(MapData.integer(buf,0)!=Bundle.checksum(plain))throw new IOException("Save checksum");
        return plain;
    }
    static byte[] read(String prefix,int slot,boolean backup)throws Exception{
        RecordStore r;
        try{r=RecordStore.openRecordStore(key(prefix,slot)+(backup?"B":""),false);}
        catch(RecordStoreNotFoundException absent){return null;}
        try{return payload(r);}finally{r.closeRecordStore();}
    }
    static void put(String prefix,int slot,byte[] data,boolean backup)throws Exception{
        if(data.length==0 || data.length>MAX-4)throw new IOException("Save size");
        boolean split=data.length>16380;
        byte[] bytes=new byte[split?12:data.length+4];
        pack(bytes,0,Bundle.checksum(data));
        if(split){pack(bytes,4,HEADER);pack(bytes,8,data.length);}
        else System.arraycopy(data,0,bytes,4,data.length);
        RecordStore r=RecordStore.openRecordStore(key(prefix,slot)+(backup?"B":""),true);
        try{
            if(r.getNumRecords()==0)r.addRecord(bytes,0,bytes.length);
            if(split)for(int pos=0;pos<data.length;pos+=CHUNK){
                int id=2+pos/CHUNK,n=Math.min(CHUNK,data.length-pos);
                if(id<=r.getNumRecords())r.setRecord(id,data,pos,n);
                else r.addRecord(data,pos,n);
            }
            r.setRecord(1,bytes,0,bytes.length);
            byte[] actual=payload(r);
            if(actual==null || actual.length!=data.length)throw new IOException("Save size");
            for(int i=0;i<data.length;i++)if(actual[i]!=data[i])throw new IOException("Save check");
        }finally{r.closeRecordStore();}
    }
    // Management only. Validate the source before this call. Never rotate a
    // damaged primary into a good recovery record, even after an interrupted write.
    static void replace(String prefix,int slot,byte[] data,Journey game)throws Exception{
        byte[] prior=read(prefix,slot,false);
        if(prior!=null){
            new Journal(prior,game,false);
            put(prefix,slot,prior,true);
        }
        try{put(prefix,slot,data,false);}
        catch(Exception error){
            try{
                if(prior!=null)put(prefix,slot,prior,false);
                else RecordStore.deleteRecordStore(key(prefix,slot));
            }catch(Exception ignored){} // the prior verified recovery record survives
            throw error;
        }
    }
}
