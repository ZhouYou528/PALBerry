package pb;
import java.io.*;
import javax.microedition.io.file.FileConnection;

/** User-supplied DOS AdLib recordings. The stored last entry of the game ZIP
 * contains a checked directory, all cue starts and independently checked tails.
 * Each PBH block has two signed samples, a signed scale and 64 6-bit residuals.
 * The PCM reader and the game thread never perform file I/O. */
final class ScoreBank {
    interface Request { boolean current(int ticket); }
    static final int PAGE=512*54;
    private volatile InputStream in;
    private DataInputStream data;
    private byte[] discard;
    private final FileConnection file;
    private final int[] first=new int[256],size=new int[256];
    private final int[] offset,bytes,crc;
    private final byte[][] pages;
    private final short[] gain=new short[65536];
    private int next,position;
    final boolean seek;
    private volatile boolean closed;
    volatile int reads,errors,worst;
    private static void check(boolean ok)throws IOException{
        if(!ok)throw new IOException("Bad DOS music pack");
    }
    ScoreBank(InputStream source,int start,int length,FileConnection owner)throws IOException{
        file=owner;in=source;data=new DataInputStream(in);
        byte[] h=new byte[16];data.readFully(h);
        int tracks=MapData.integer(h,4),n=MapData.integer(h,8);
        check(MapData.integer(h,0)==0x31444250 && tracks>0 && tracks<256 && n>=tracks && n<=5000);
        byte[] table=new byte[tracks*8+n*4];data.readFully(table);
        check(Bundle.checksum(table)==MapData.integer(h,12));
        int base=start+16+table.length;
        pages=new byte[n][];offset=new int[n];bytes=new int[n];crc=new int[n];
        int a=0,p=base;
        for(int j=0;j<tracks;j++){
            int id=MapData.integer(table,8*j),len=MapData.integer(table,8*j+4);
            check(id>0 && id<256 && size[id]==0 && len>=32*54 && len%54==0 && len<=106666*54);
            size[id]=len;first[id]=a;
            while(len>0){
                check(a<n);
                bytes[a]=Math.min(PAGE,len);
                if(len==size[id]){offset[a]=p;p+=bytes[a];}
                crc[a]=MapData.integer(table,tracks*8+4*a);
                len-=bytes[a++];
            }
        }
        check(a==n);
        int tails=p;
        for(int i=0;i<n;i++)if(offset[i]==0){offset[i]=p;p+=bytes[i];}
        check(p==start+length);
        position=base;
        for(int i=0;i<n;i++)if(offset[i]<tails)pages[i]=read(i);
        boolean can=false;
        try{can=ScoreSeek.available(in,position);}
        catch(NoClassDefFoundError ignored){}
        catch(RuntimeException unsupported){}
        seek=can;
        for(int i=-32768;i<32768;i++){
            int abs=Math.abs(i),d=abs-10000;
            int v=d<=0?abs*2:20000+d*15600/(7800+d);
            gain[i+32768]=(short)(i<0?-v:v);
        }
    }
    boolean has(int id){return id>0 && id<256 && size[id]!=0;}
    int pcmBytes(int id){return size[id]/54*132;}
    private byte[] read(int page)throws IOException{
        byte[] b=new byte[bytes[page]];
        try{data.readFully(b);}catch(IOException bad){position=-1;throw bad;}
        position+=b.length;
        check(Bundle.checksum(b)==crc[page]);
        return b;
    }
    // Non-Seekable JSR-75 streams can still skip forward. Rewind with a
    // fresh stream on the existing FileConnection, as the ZIP importer does.
    // Keep all cue starts, but never retain the intervening songs.
    private boolean forward(int target,Request request,int ticket)throws IOException{
        if(request!=null && !request.current(ticket))return false;
        if(position<0 || target<position){
            position=-1;
            in.close();
            in=file.openInputStream();
            if(closed){in.close();throw new IOException("Closed music pack");}
            data=new DataInputStream(in);
            position=0;
        }
        try{
            while(position<target){
                if(closed)throw new IOException("Closed music pack");
                if(request!=null && !request.current(ticket))return false;
                int span=Math.min(target-position,1048576);
                long n=in.skip(span);
                if(n==0){
                    if(discard==null)discard=new byte[4096];
                    n=in.read(discard,0,Math.min(span,discard.length));
                }
                if(n<=0 || n>span)throw new IOException("Truncated music pack");
                position+=(int)n;
            }
            return true;
        }catch(IOException bad){position=-1;throw bad;}
    }
    // Serialize all cursor moves. A standalone stream without a file owner
    // cannot rewind, so only that case needs the legacy sequential cache.
    private synchronized byte[] page(int i,Request stream,int ticket)throws IOException{
        if(closed)throw new IOException("Closed music pack");
        if(pages[i]!=null)return pages[i];
        long start=System.currentTimeMillis();
        try{
            if(seek){
                if(position!=offset[i])ScoreSeek.move(in,offset[i]);
                position=offset[i];reads++;
                return read(i);
            }
            if(file!=null){
                if(!forward(offset[i],stream,ticket))return null;
                reads++;
                return read(i);
            }
            while(next<=i){
                if(stream!=null && !stream.current(ticket))return null;
                if(pages[next]==null){
                    check(offset[next]==position && Runtime.getRuntime().freeMemory()>6291456);
                    try{pages[next]=read(next);reads++;}
                    catch(IOException bad){
                        // A full but corrupt page is consumed. Never cache it
                        // or prevent a later, unrelated song from playing.
                        if(position!=offset[next]+bytes[next])throw bad;
                        if(next++==i)throw bad;
                        errors++;
                        continue;
                    }
                }
                next++;
            }
            check(pages[i]!=null);
            return pages[i];
        }finally{
            int ms=(int)(System.currentTimeMillis()-start);
            if(ms>worst)worst=ms;
        }
    }
    void close(){
        if(closed)return;
        closed=true;
        try{in.close();}catch(IOException ignored){}
        if(file!=null)try{file.close();}catch(IOException ignored){}
    }
    final class Cursor {
        private final int track;
        private byte[] packed;
        private int pageIndex,at,sample=132;
        private final byte[] pcm=new byte[132];
        private final int boost;
        private int blocks;
        Cursor(int id,boolean opening){
            boost=!opening?0:id==5?19:id==4?15:0;
            track=id;pageIndex=first[id];packed=pages[pageIndex];
        }
        // Independent 66-sample predictors let a WAV reader jump straight
        // to a block, even if MMAPI probes the tail before it starts.
        boolean seekBlock(int block,Request owner,int ticket)throws IOException{
            check(block>=0 && block<size[track]/54);
            int target=first[track]+block/512;
            if(target!=pageIndex){
                packed=target==first[track]?pages[target]:page(target,owner,ticket);
                if(packed==null)return false;
                pageIndex=target;
            }
            blocks=block;at=(block%512)*54;sample=132;
            return true;
        }
        // Do not use boosted samples in prediction.
        private int level(int x,int scale){
            if(scale!=8)x=Math.max(-32768,Math.min(32767,x*scale/8));
            return gain[x+32768];
        }
        private void decode()throws IOException{
            int x=(short)MapData.word(packed,at),y=(short)MapData.word(packed,at+2);
            int step=(short)MapData.word(packed,at+4);
            boolean second=step<0;
            if(second)step=-step;
            check(step>0 && step<=4520);
            int scale=boost==0?8:boost;
            if(boost==19)scale=14+Math.max(0,Math.min(5,(10182-blocks++)/1455));
            int value=level(x,scale);
            pcm[0]=(byte)value;pcm[1]=(byte)(value>>8);
            value=level(y,scale);pcm[2]=(byte)value;pcm[3]=(byte)(value>>8);
            int j=4;
            for(int k=at+6;k<at+54;k+=3){
                int bits=(packed[k]<<24)|((packed[k+1]&255)<<16)|((packed[k+2]&255)<<8);
                for(int n=0;n<4;n++){
                    int v=y+(second?y-x:0)+(bits>>26)*step;
                    if(v< -32768 || v>32767)throw new IOException("Bad DOS sample");
                    x=y;y=v;bits<<=6;
                    value=level(y,scale);pcm[j++]=(byte)value;pcm[j++]=(byte)(value>>8);
                }
            }
            if(pageIndex==first[track] && at==0)pcm[0]=pcm[1]=0;
            at+=54;
            if((pageIndex-first[track])*PAGE+at==size[track])pcm[130]=pcm[131]=0;
            sample=0;
        }
        boolean fill(byte[] dst,int off,int length,Request stream,int ticket)throws IOException{
            while(length>0){
                if(sample==132){
                    if(at==packed.length){
                        int i=(pageIndex-first[track]+1)*PAGE>=size[track]?first[track]:pageIndex+1;
                        packed=page(i,stream,ticket);
                        if(packed==null)return false;
                        pageIndex=i;at=0;
                    }
                    decode();
                }
                int n=Math.min(length,132-sample);
                System.arraycopy(pcm,sample,dst,off,n);
                sample+=n;length-=n;off+=n;
            }
            return true;
        }
    }
    // For devices that reject an open-ended stream, expose just one
    // normal, seekable WAV. Never allocate or decode the complete bank.
    byte[] wave(int id,boolean title,Request request,int ticket)throws IOException{
        check(has(id));
        int samples=size[id]/54*66;
        byte[] result=Sounds.header(samples,32000);
        Cursor source=cue(id,title);
        for(int at=44;at<result.length;at+=16384){
            if(!request.current(ticket) || !source.fill(result,at,Math.min(16384,result.length-at),request,ticket))
                return null;
        }
        return result;
    }
    Cursor cue(int id,boolean opening){return new Cursor(id,opening);}
}
