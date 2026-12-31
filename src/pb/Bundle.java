package pb;

import java.io.*;

/**
 * Storage-independent import. No path from the archive is ever used as an
 * output path. Only the fixed, canonical leaf names below reach Store.create.
 * Uses two short seeks for the central directory and a forward data pass.
 */
public final class Bundle {
    public interface Store {
        long size() throws IOException;
        InputStream open() throws IOException;
        void begin(int total) throws IOException;
        OutputStream create(String name) throws IOException;
        void progress(String name, int done, int total) throws IOException;
        void commit() throws IOException;
        void abort();
    }
    // Only the game runtime can retain the last uncompressed music entry.
    // A successful transfer passes ownership of the existing ZIP stream.
    interface Tail {
        void music(InputStream stream,int position,int length)throws IOException;
    }
    // This defines the scope of the DOS data check, not the set of every
    // possible distribution. Audio, fonts and legacy saves are optional.
    private static final String[] DOS={
        "ABC.MKF","BALL.MKF","DATA.MKF","F.MKF","FBP.MKF","FIRE.MKF",
        "GOP.MKF","MAP.MKF","MGO.MKF","PAT.MKF","RGM.MKF","RNG.MKF",
        "SSS.MKF","M.MSG","WORD.DAT",
        "VOC.MKF","WOR16.ASC","WOR16.FON"
    };
    private static final String[] SAMPLE={"TEST.MKF","CHECK.DAT"};
    private static final int[] CRC=new int[256];
    static {
        for(int i=0;i<256;i++) {
            int x=i;
            for(int j=0;j<8;j++) x=(x>>>1)^((x&1)==0?0:0xedb88320);
            CRC[i]=x;
        }
    }
    private static final class Entry {
        String name,original;
        int pos, crc, method, flags, raw, packed;
    }
    private final Store store;
    private final String[] names;
    private final int required;
    private final Entry[] items;
    int checksum(String name){
        for(int i=0;i<n;i++)if(items[i].name.equals(name))return items[i].crc;
        return 0;
    }
    private final Inflate inflater=new Inflate();
    private final byte[] block=new byte[8192];
    private int n,total,cd,done,crc,bytes,tableSize,last,value;
    private OutputStream sink;
    private Entry current;
    private boolean used,accelerated;
    // The same central-directory metadata identifies menu assets across installs.
    int identity(){
        int key=0x424d3031;
        for(int i=0;i<n;i++){
            Entry e=items[i];
            key=31*(31*(31*key+e.name.hashCode())+e.crc)+e.raw;
        }
        return key;
    }
    boolean accelerate(){
        try{accelerated=BBZip.supported();}
        catch(NoClassDefFoundError absent){}
        catch(RuntimeException unsupported){}
        return accelerated;
    }

    static int checksum(byte[] data){
        int x=-1;
        for(int i=0;i<data.length;i++)x=CRC[(x^data[i])&255]^(x>>>8);
        return ~x;
    }
    public Bundle(Store store,boolean demo) {
        this.store=store;
        names=demo?SAMPLE:DOS;
        required=demo?2:15;
        items=new Entry[names.length];
    }
    // Read only the runtime entries, from the same validated archive as import.
    Bundle(Store store,String[] play) {
        this(store,play,play.length);
    }
    Bundle(Store store,String[] play,int minimum) {
        this.store=store;names=play;required=minimum;items=new Entry[names.length];
    }
    public int files(){ return n; }
    public int bytes(){ return done; }

    private static void need(boolean b,String reason) throws IOException {
        if(!b) throw new IOException(reason);
    }
    private static int u16(byte[] b,int i){return (b[i]&255)|((b[i+1]&255)<<8);}
    private static int i32(byte[] b,int i){return u16(b,i)|(u16(b,i+2)<<16);}
    private static void skip(InputStream s, int count) throws IOException {
        need(count>=0,"Overlapping ZIP records");
        while(count!=0) {
            long k=s.skip(count);
            if(k<1) {
                if(s.read()<0) throw new EOFException("Truncated ZIP");
                k=1;
            }
            count-=(int)k;
        }
    }
    // Preserve the raw name for local-header matching, including non-ASCII
    // parent directories. Only ASCII leaves can match our fixed allow list.
    private static String name(DataInputStream s,int len) throws IOException {
        need(len>0 && len<=512,"Bad ZIP name length");
        byte[] b=new byte[len];
        s.readFully(b);
        char[] c=new char[len];
        for(int i=0;i<len;i++) {
            int ch=b[i]&255;
            need(ch>=32 && ch!=92 && ch!=58,"Unsafe ZIP path");
            c[i]=(char)ch;
        }
        String r=new String(c);
        need(!r.startsWith("/") && ("/"+r+"/").indexOf("/../")<0,"Unsafe ZIP path");
        return r;
    }

    private void directory() throws IOException {
        long l=store.size();
        need(l>=22 && l<=536870912L,"ZIP size outside 22 B - 512 MiB");
        int size=(int)l, tail=Math.min(size,65557);
        byte[] b=new byte[tail];
        DataInputStream s=new DataInputStream(store.open());
        try {
            skip(s,size-tail); s.readFully(b);
        } finally { s.close(); }
        int p=tail-22;
        while(p>=0 && (i32(b,p)!=0x06054b50 || p+22+u16(b,p+20)!=tail)) p--;
        need(p>=0,"No ZIP directory");
        cd=i32(b,p+16);
        int len=i32(b,p+12), count=u16(b,p+10);
        need(i32(b,p+4)==0 && count==u16(b,p+8) && count<=2048,"Split or large ZIP");
        need(cd>=0 && len>=0 && cd+(long)len==size-tail+p,"Invalid ZIP directory");
        byte[] h=new byte[46];
        boolean[] seen=new boolean[names.length];
        String dir=null;
        int consumed=0;
        boolean inTail=cd>=size-tail;
        s=new DataInputStream(inTail?new ByteArrayInputStream(b,cd-(size-tail),len):store.open());
        try {
            if(!inTail)skip(s,cd);
            for(int j=0;j<count;j++) {
                s.readFully(h);
                need(i32(h,0)==0x02014b50 && u16(h,34)==0,"Bad ZIP record");
                int namelen=u16(h,28), extra=u16(h,30)+u16(h,32);
                String original=name(s,namelen);
                skip(s,extra);
                consumed+=46+namelen+extra;
                need(consumed<=len,"ZIP index overflow");
                if(original.startsWith("__MACOSX/") || original.endsWith("/")) continue;
                int split=original.lastIndexOf('/')+1;
                String leaf=original.substring(split).toUpperCase();
                int id=0;
                while(id<names.length && !names[id].equals(leaf)) id++;
                if(id==names.length) continue;
                need(!seen[id],"Duplicate "+leaf);
                seen[id]=true;
                String prefix=original.substring(0,split);
                if(dir==null) dir=prefix;
                need(dir.equals(prefix),"Mixed data folders");
                Entry e=new Entry();
                e.original=original; e.name=names[id];
                e.flags=u16(h,8); e.method=u16(h,10);
                e.crc=i32(h,16); e.packed=i32(h,20); e.raw=i32(h,24); e.pos=i32(h,42);
                need((e.flags&~0x080e)==0,"Encrypted or unsupported ZIP");
                need(e.method==8 || (e.method==0 && e.packed==e.raw),"Use Store or Deflate");
                boolean bank=store instanceof Tail && leaf.equals("PBHQ.DAT");
                need(!bank || e.method==0,"Music entry must be stored");
                need(e.raw>0 && e.raw<=(bank?112:32)*1024*1024 && e.packed>0 && e.pos>=0
                    && e.pos+30L+e.packed<=cd,"Bad entry size "+leaf);
                if(!bank)total+=e.raw;
                need(total<=64*1024*1024,"Data exceeds budget");
                int k=n++;
                while(k>0 && items[k-1].pos>e.pos){items[k]=items[k-1];k--;}
                items[k]=e;
            }
            need(consumed==len,"Directory length mismatch");
        } finally { s.close(); }
        for(int k=0;k<required;k++) need(seen[k],"Missing "+names[k]);
    }

    // MKF has a little-endian offset table. Validate it incrementally even
    // when it crosses decompression buffers. This is structural, not a
    // guarantee of edition, game compatibility, or authenticity.
    void push(byte[] data,int len) throws IOException {
        if(tableSize>=0) {
            for(int i=0;i<len && (bytes+i<tableSize || tableSize==0);i++) {
                int index=bytes+i;
                value|=(data[i]&255)<<((index&3)*8);
                if((index&3)==3) {
                    if(index==3) {
                        tableSize=value;
                        if(value<8 || (value&3)!=0 || value>current.raw)
                            throw new IOException("MKF index "+current.name);
                    }
                    if(value<last || value>current.raw || (index+1==tableSize && value!=current.raw))
                        throw new IOException("MKF offset "+current.name);
                    last=value; value=0;
                }
            }
        }
        int x=crc;
        if(accelerated)x=BBZip.checksum(x,data,len);
        else for(int i=0;i<len;i++) x=CRC[(x^data[i])&255]^(x>>>8);
        crc=x;
        sink.write(data,0,len);
        bytes+=len; done+=len;
        store.progress(current.name,done,total);
    }

    private void extract() throws IOException {
        InputStream input=store.open();
        DataInputStream s=new DataInputStream(input);
        boolean retained=false;
        int offset=0;
        byte[] h=new byte[30];
        try {
            for(int i=0;i<n;i++) {
                Entry e=items[i];
                current=e;
                skip(s,e.pos-offset);
                s.readFully(h);
                int nn=u16(h,26), extra=u16(h,28);
                need(i32(h,0)==0x04034b50 && u16(h,6)==e.flags && u16(h,8)==e.method
                    && name(s,nn).equals(e.original),"ZIP local name or flags");
                need((e.flags&8)!=0 || (i32(h,14)==e.crc && i32(h,18)==e.packed && i32(h,22)==e.raw),"ZIP metadata mismatch");
                need(e.pos+30L+nn+extra+e.packed<=(i+1<n?items[i+1].pos:cd),"Overlapping data");
                offset=e.pos+30+nn+extra+e.packed;
                skip(s,extra);
                if(store instanceof Tail && e.name.equals("PBHQ.DAT")){
                    need(i==n-1 && offset==cd && (e.flags&8)==0,"Music must be last");
                    ((Tail)store).music(input,offset-e.raw,e.raw);
                    retained=true;
                    return;
                }
                crc=-1; bytes=last=value=0;
                tableSize=e.name.endsWith(".MKF")?0:-1;
                sink=store.create(e.name);
                try {
                    if(e.method==0) {
                        int remain=e.raw;
                        while(remain>0) {
                            int part=Math.min(block.length,remain);
                            s.readFully(block,0,part); push(block,part); remain-=part;
                        }
                    } else if(accelerated)BBZip.extract(s,this,e.packed,e.raw,block);
                    else inflater.decode(s,this,e.packed,e.raw);
                    need(bytes==e.raw && ~crc==e.crc,"CRC mismatch "+e.name);
                    need(tableSize!=0,"Short MKF "+e.name);
                } finally { sink.close(); sink=null; }
            }
        } finally { if(!retained)s.close(); }
    }

    public void run() throws IOException {
        need(!used,"Importer already used"); used=true;
        directory();
        boolean committed=false;
        try {
            store.begin(total);
            extract();
            store.commit();
            committed=true;
        } finally { if(!committed) store.abort(); }
    }
}
