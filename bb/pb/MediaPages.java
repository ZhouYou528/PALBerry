package pb;

import java.io.*;
import javax.microedition.rms.RecordStore;

/** Private, replaceable cache of the two big optional banks. Separate from
 * saves. A complete, verified page is the unit of reuse after an interrupted
 * import. Never leave a FileConnection open after boot. */
final class MediaPages {
    private static final int PAGE=57344;
    private final int bank;
    private int[] offsets,checks;
    private byte[] block=new byte[PAGE];
    private int used,page;
    private boolean failed;
    MediaPages(int id,int[] lengths){
        bank=id;
        offsets=new int[lengths.length+1];
        for(int i=0;i<lengths.length;i++)offsets[i+1]=offsets[i]+lengths[i];
        checks=new int[(offsets[lengths.length]+PAGE-1)/PAGE];
    }
    private String key(int i){return "PBmedia"+bank+"."+i;}
    private void flush(){
        if(used==0 || failed)return;
        RecordStore r=null;
        try{
            byte[] bytes=block;
            if(used!=PAGE){bytes=new byte[used];System.arraycopy(block,0,bytes,0,used);}
            int hash=checks[page]=Bundle.checksum(bytes);
            r=RecordStore.openRecordStore(key(page),true);
            if(r.getNumRecords()==0)r.addRecord(bytes,0,used);
            else if(r.getRecordSize(1)!=used || Bundle.checksum(r.getRecord(1))!=hash)
                r.setRecord(1,bytes,0,used);
            used=0;page++;
        }catch(Exception noSpace){failed=true;}
        finally{if(r!=null)try{r.closeRecordStore();}catch(Exception ignored){}}
    }
    void write(byte[] src,int start,int n){
        while(!failed && n>0){
            int part=Math.min(n,PAGE-used);
            System.arraycopy(src,start,block,used,part);
            used+=part;start+=part;n-=part;
            if(used==PAGE)flush();
        }
    }
    void finish(){flush();block=null;}
    boolean ready(){return !failed && block==null && page==checks.length;}
    boolean present(int id){return ready() && id>=0 && id+1<offsets.length && offsets[id+1]>offsets[id];}
    byte[] get(int id)throws IOException{
        if(!present(id))throw new IOException("Missing media");
        byte[] result=new byte[offsets[id+1]-offsets[id]];
        new Cursor(id).read(result,0,result.length);
        return result;
    }
    Movie movie(int id,ChunkCodec codec)throws IOException{
        if(!present(id))throw new IOException("Missing movie");
        return new Movie(new Cursor(id),offsets[id+1]-offsets[id],codec);
    }
    private byte[] load(int p)throws IOException{
        RecordStore r=null;
        try{
            r=RecordStore.openRecordStore(key(p),false);
            byte[] raw=r.getRecord(1);
            if(raw.length!=Math.min(PAGE,offsets[offsets.length-1]-p*PAGE) ||
                Bundle.checksum(raw)!=checks[p])throw new IOException();
            return raw;
        }catch(Exception corrupt){throw new IOException("Media cache");}
        finally{if(r!=null)try{r.closeRecordStore();}catch(Exception ignored){}}
    }
    // Read forward through a single entry, retaining at most one verified
    // RMS page. Never hold an open RecordStore across frames or pauses.
    private final class Cursor implements Movie.Source {
        private int at,end;
        private byte[] raw;
        Cursor(int id){at=offsets[id];end=offsets[id+1];}
        public void read(byte[] dest,int offset,int length)throws IOException{
            if(length<0 || length>end-at)throw new IOException("Media bounds");
            while(length>0){
                if(raw==null)raw=load(at/PAGE);
                int n=Math.min(length,raw.length-at%PAGE);
                System.arraycopy(raw,at%PAGE,dest,offset,n);
                at+=n;offset+=n;length-=n;
                if(at==end || at%PAGE==0)raw=null;
            }
        }
    }
}
