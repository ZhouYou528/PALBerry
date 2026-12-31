package pb;
import java.io.*;

/** Finite PCM with an exact RIFF length and rewind. Keep the attack in RAM,
 * then stay at most eight chunks ahead. Only the producer visits the bank. */
class ScoreClip extends InputStream implements Runnable,ScoreBank.Request {
    private static final int BLOCKS=128,CHUNK=BLOCKS*132,AHEAD=8;
    private final byte[] header=Sounds.header(0,32000),one=new byte[1];
    private final byte[][] data=new byte[AHEAD+1][];
    private final int[] tag=new int[AHEAD+1];
    private final ScoreBank.Cursor source;
    private final int size;
    private final AudioLog trace;
    private int pos,mark;
    volatile int consumed;
    private volatile boolean closed;
    private boolean failed;

    ScoreClip(ScoreBank bank,int track,boolean opening,AudioLog log)throws IOException{
        size=bank.pcmBytes(track);trace=log;
        Sounds.put(header,4,size+36);Sounds.put(header,40,size);
        source=bank.cue(track,opening);
        // No file access here. The bank holds the first 512 blocks of each song.
        data[0]=new byte[Math.min(size,CHUNK)];
        source.fill(data[0],0,data[0].length,this,0);
    }
    void begin(){if(size>CHUNK)new Thread(this).start();}
    public boolean current(int ticket){return !closed;}
    public synchronized void close(){closed=true;notifyAll();}
    private int slot(int n){return n==0?0:1+(n-1)%AHEAD;}
    private int missing(){
        int first=Math.max(1,(pos-44)/CHUNK);
        for(int n=first;n<first+AHEAD && n*CHUNK<size;n++)
            if(tag[slot(n)]!=n)return n;
        return -1;
    }
    public void run(){
        try{
            for(;;){
                int n,s;
                synchronized(this){
                    while(!closed && missing()<0)wait();
                    if(closed)return;
                    n=missing();s=slot(n);
                    tag[s]=-1;
                }
                int len=Math.min(CHUNK,size-n*CHUNK);
                if(data[s]==null)data[s]=new byte[CHUNK];
                long t=System.currentTimeMillis();
                if(!source.seekBlock(n*BLOCKS,this,0) || !source.fill(data[s],0,len,this,0))return;
                if(trace!=null)trace.produced((int)(System.currentTimeMillis()-t));
                synchronized(this){tag[s]=n;notifyAll();}
            }
        }catch(Exception stopped){}
        catch(OutOfMemoryError low){}
        finally{
            synchronized(this){if(!closed)failed=true;notifyAll();}
        }
    }
    public synchronized long getPosition(){return pos;}
    public synchronized void setPosition(long p)throws IOException{
        if(p<0 || p>size+44 || closed)throw new IOException("WAV seek");
        pos=(int)p;notifyAll();
    }
    public synchronized int available(){return closed?0:size+44-pos;}
    public boolean markSupported(){return true;}
    public synchronized void mark(int limit){mark=pos;}
    public synchronized void reset()throws IOException{setPosition(mark);}
    public synchronized long skip(long n)throws IOException{
        if(n<=0 || closed)return 0;
        int delta=(int)Math.min(n,(long)available());
        setPosition(pos+delta);
        return delta;
    }
    public synchronized int read()throws IOException{
        return read(one,0,1)<0?-1:one[0]&255;
    }
    public synchronized int read(byte[] out,int off,int len)throws IOException{
        if(off<0 || len<0 || len>out.length-off)throw new IndexOutOfBoundsException();
        if(len==0)return 0;
        int done=0;
        while(done<len && !closed && pos<size+44){
            int take;
            if(pos<44){
                take=Math.min(len-done,44-pos);
                System.arraycopy(header,pos,out,off+done,take);
            }else{
                int k=pos-44,n=k/CHUNK,s=slot(n);
                if(tag[s]!=n){
                    if(failed)throw new IOException("WAV producer");
                    long start=System.currentTimeMillis();
                    notifyAll();
                    try{wait();}catch(InterruptedException e){throw new IOException("WAV stopped");}
                    if(trace!=null)trace.clipWait((int)(System.currentTimeMillis()-start));
                    continue;
                }
                take=Math.min(len-done,Math.min(size-k,CHUNK-k%CHUNK));
                System.arraycopy(data[s],k%CHUNK,out,off+done,take);
                if((k+take)%CHUNK==0)notifyAll();
            }
            pos+=take;done+=take;
        }
        consumed+=done;
        return done==0?-1:done;
    }
}
