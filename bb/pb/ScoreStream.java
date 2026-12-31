package pb;
import java.io.*;

/** Single continuous PCM player. The music worker publishes the first 64 ms
 * from memory. A separate reader builds the rest, outside all player locks.
 * Only the audio callback mixes effects. Stale reads cannot cross a switch. */
final class ScoreStream extends InputStream implements Runnable,ScoreBank.Request {
    private static final int SIZE=4*3600*64000, PACKET=512, DEPTH=192, LEAD=192, BURST=4096;
    private final ScoreBank bank;
    private final AudioLog trace;
    private final byte[] header=Sounds.header(0,32000),one=new byte[1],out=new byte[PACKET];
    private final byte[] queue=new byte[DEPTH*PACKET],start=new byte[BURST],block=new byte[PACKET];
    private int head,pos=PACKET,sent,delivered,blocked,front,count,fx;
    private long returned,due,firstReturn;
    private byte[] effect;
    private boolean failed,silent=true,closed,running;
    private volatile int generation;
    private ScoreBank.Cursor cursor;
    volatile int pulls,waits,mixed;
    boolean complete(){return sent>=SIZE;}
    public boolean current(int ticket){return generation==ticket;}
    ScoreStream(ScoreBank source,AudioLog log){
        bank=source;trace=log;
        Sounds.put(header,4,SIZE+36);Sounds.put(header,40,SIZE);
    }
    void startSong(int id,boolean opening,long request)throws IOException{
        select(id,opening,request);
        new Thread(this).start();
        // The device asks for 160 ms at startup. Restore the 256 ms
        // pre-roll and bounded wait before handing off to the decoder.
        synchronized(this){
            long end=System.currentTimeMillis()+80;
            while(count<32 && !failed && !closed){
                long left=end-System.currentTimeMillis();
                if(left<=0 || left>80)break;
                try{wait(left);}catch(InterruptedException stop){break;}
            }
        }
    }
    void select(int id,boolean opening,long request)throws IOException{
        ScoreBank.Cursor next=null;
        if(id!=0){
            if(!bank.has(id))throw new IOException("Missing track");
            next=bank.cue(id,opening);
            next.fill(start,0,BURST,null,0);
        }
        synchronized(this){
            if(closed)throw new IOException("Stopped music");
            generation++;cursor=next;silent=id==0;
            delivered=blocked=front=count=0;returned=0;
            firstReturn=request;
            pos=PACKET-(sent&1);out[PACKET-1]=0;
            if(!silent){
                System.arraycopy(start,0,queue,0,BURST);
                count=BURST/PACKET;
            }
            if(trace!=null)trace.song(id,request);
            due=System.currentTimeMillis();
            notifyAll();
        }
    }
    synchronized void startClock()throws IOException{
        if(closed)throw new IOException("PCM stream closed");
        running=true;due=System.currentTimeMillis();returned=0;notifyAll();
    }
    public void run(){
        try{
            for(;;){
                int ticket;ScoreBank.Cursor source;
                synchronized(this){
                    while(!closed && (silent || count==DEPTH))wait();
                    if(closed)return;
                    ticket=generation;source=cursor;
                }
                long t=System.currentTimeMillis();
                try{
                    if(!source.fill(block,0,PACKET,this,ticket))continue;
                }catch(IOException bad){
                    synchronized(this){
                        if(ticket==generation){
                            bank.errors++;silent=true;count=0;notifyAll();
                        }
                    }
                    continue;
                }
                synchronized(this){
                    if(ticket!=generation)continue;
                    if(trace!=null)trace.produced((int)(System.currentTimeMillis()-t));
                    int index=front+count;
                    if(index>=DEPTH)index-=DEPTH;
                    System.arraycopy(block,0,queue,index*PACKET,PACKET);
                    if(++count==1 || !running && count==32)notifyAll();
                }
            }
        }catch(InterruptedException interrupted){}
        finally{synchronized(this){failed=!closed;notifyAll();}}
    }
    synchronized void effect(byte[] wave){
        if(!closed){effect=wave;fx=44;}
    }
    // The VOC decoder produces ramped 16 kHz mono. Linear 2x interpolation
    // preserves pitch and duration. Never mutate the cached clip or queued music.
    private void mix(){
        byte[] pcm=effect;
        if(pcm==null)return;
        int j=fx;
        for(int i=0;i<PACKET && j<pcm.length;i+=4,j+=2){
            int a=(pcm[j]&255)|(pcm[j+1]<<8);
            int b=j+3<pcm.length?(pcm[j+2]&255)|(pcm[j+3]<<8):0;
            add(i,a);add(i+2,(a+b)>>1);
        }
        mixed++;fx=j;
        if(j>=pcm.length)effect=null;
    }
    private void add(int i,int sample){
        int v=((out[i]&255)|(out[i+1]<<8))+sample;
        // Bend only the overlapping peaks. The dry track is bit-exact.
        if(v>30000){int d=v-30000;v=30000+2600*d/(2600+d);}
        if(v< -30000){int d=-30000-v;v=-30000-2600*d/(2600+d);}
        out[i]=(byte)v;out[i+1]=(byte)(v>>8);
    }
    private void take()throws IOException{
        long begin=running && !silent && count==0?System.currentTimeMillis():0;
        while(!closed && !failed && !silent && count==0){
            try{wait();}catch(InterruptedException e){throw new IOException("PCM interrupted");}
        }
        if(closed)return;
        if(failed)throw new IOException("PCM producer");
        if(begin!=0){
            int cost=(int)(System.currentTimeMillis()-begin);
            if(cost>=8)waits++;
            if(cost>blocked)blocked=cost;
        }
        if(silent){
            for(int i=0;i<PACKET;i++)out[i]=0;
        }else{
            System.arraycopy(queue,front*PACKET,out,0,PACKET);
            if(++front==DEPTH)front=0;
            if(--count==DEPTH-4)notifyAll();
        }
        mix();pos=0;pulls++;
    }
    public synchronized int read()throws IOException{
        if(!closed && pos<PACKET && sent<SIZE){sent++;return out[pos++]&255;}
        return read(one,0,1)<0?-1:one[0]&255;
    }
    public synchronized int read(byte[] dst,int off,int len)throws IOException{
        if(dst==null)throw new NullPointerException();
        if(off<0 || len<0 || off>dst.length-len)throw new IndexOutOfBoundsException();
        if(len==0)return 0;
        if(closed || sent>=SIZE)return -1;
        if(head<header.length){
            int n=Math.min(len,header.length-head);
            System.arraycopy(header,head,dst,off,n);head+=n;return n;
        }
        if(len<=PACKET-pos && len<=SIZE-sent){
            System.arraycopy(out,pos,dst,off,len);pos+=len;sent+=len;
            return len;
        }
        // Size the callback to the native request, including odd tails.
        // Pace one batch, never one sleep per 8 ms sample packet. An empty
        // queue after a partial read must return useful audio immediately.
        if(!running && sent>=65536){closed=true;notifyAll();throw new IOException("PCM prebuffer");}
        int target=Math.min(Math.min(len,BURST),running?SIZE-sent:65536-sent);
        int need=(target+pos-1)/PACKET;
        long begin=System.currentTimeMillis();
        int gap=returned==0?0:(int)(begin-returned);
        int debt=0;
        if(running && need>0){
            while(!closed){
                long now=System.currentTimeMillis(),lead=due-now;
                if(lead>1000 || lead< -32){
                    if(returned!=0 && lead<0 && lead>=-60000)debt=(int)-lead;
                    due=now;break;
                }
                int pause=(int)lead+need*8-LEAD;
                if(pause<=0)break;
                try{wait(Math.max(32,pause));}catch(InterruptedException e){throw new IOException("PCM interrupted");}
            }
        }
        int n=0,first=pulls,before=mixed;
        blocked=0;
        while(!closed && n<target){
            if(pos==PACKET){
                if(n>0 && !silent && count==0)break;
                take();
                if(closed)break;
                due+=8;
            }
            int chunk=Math.min(target-n,PACKET-pos);
            System.arraycopy(out,pos,dst,off+n,chunk);
            pos+=chunk;sent+=chunk;n+=chunk;
        }
        if(n==0)return -1;
        if(running && !silent && first!=pulls){
            returned=System.currentTimeMillis();
            delivered+=pulls-first;
            if(trace!=null && firstReturn!=0){
                trace.onset((int)(returned-firstReturn));firstReturn=0;
            }
            if(trace!=null)trace.pulled(count*8,pulls-first,mixed-before,len,n,gap,
                    (int)(returned-begin),blocked,debt,returned,delivered>64);
        }
        return n;
    }
    public synchronized void close(){closed=true;generation++;notifyAll();}
}
