package pb;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.CRC32;

/** The desktop SDK stand-in implements only seek, not a file open.
 * All audio checks use the released JAR and the owner's local pack. */
public final class ScoreBankTest {
    static final class File extends InputStream implements net.rim.device.api.io.Seekable {
        final RandomAccessFile f;
        long total;
        boolean damage;
        volatile boolean hold;
        CountDownLatch entered=new CountDownLatch(1),resume=new CountDownLatch(1);
        File(String path)throws Exception{f=new RandomAccessFile(path,"r");}
        public void setPosition(long n)throws IOException{f.seek(n);}
        public long getPosition()throws IOException{return f.getFilePointer();}
        public int read()throws IOException{throw new AssertionError("unbuffered I/O");}
        public int read(byte[] b,int offset,int n)throws IOException{
            if(hold){
                entered.countDown();
                try{resume.await(4,TimeUnit.SECONDS);}catch(InterruptedException e){throw new IOException(e);}
            }
            int k=f.read(b,offset,n);total+=k;
            if(damage && k>0)b[offset]^=1;
            return k;
        }
        public void close()throws IOException{f.close();}
    }
    static void ok(boolean b,String s){if(!b)throw new AssertionError(s);}
    static Object field(Object x,String key)throws Exception{
        var f=x.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(x);
    }
    // A JSR-75 connection that allows just one open stream at a time.
    // Emulate short skips and occasional zero-progress skips on non-Seekable devices.
    static void forwardFile(String path,int start,int length,ScoreBank ref,List<Integer> tracks)throws Exception{
        int[] opens={0},active={0},skips={0},closes={0};
        var type=javax.microedition.io.file.FileConnection.class;
        var owner=(javax.microedition.io.file.FileConnection)java.lang.reflect.Proxy.newProxyInstance(
            type.getClassLoader(),new Class[]{type},(proxy,m,args)->{
                if(m.getName().equals("close")){closes[0]++;return null;}
                if(!m.getName().equals("openInputStream"))throw new AssertionError("unexpected "+m);
                ok(active[0]==0,"overlapping streams");opens[0]++;active[0]++;
                var input=new File(path);
                if(opens[0]==1)input.setPosition(start);
                return new FilterInputStream(input){
                    public long skip(long n)throws IOException{
                        if(++skips[0]%11==0)return 0;
                        long jump=Math.min(n,137321);
                        input.setPosition(input.getPosition()+jump);
                        return jump;
                    }
                    public void close()throws IOException{active[0]--;super.close();}
                };
            });
        var seq=new ScoreBank(owner.openInputStream(),start,length,owner);
        ok(!seq.seek,"sequential test unexpectedly seekable");
        byte[] expected=new byte[132],actual=new byte[132];
        int[] ticks={0};
        int last=Collections.max(tracks);
        ok(!seq.cue(last,false).seekBlock(seq.pcmBytes(last)/132-1,t->++ticks[0]<5,1),"skip did not cancel");
        for(int id:tracks){
            int block=seq.pcmBytes(id)/132-1;
            var a=ref.cue(id,false);var b=seq.cue(id,false);
            ok(a.seekBlock(block,null,0) && b.seekBlock(block,null,0),"position");
            a.fill(expected,0,132,null,0);b.fill(actual,0,132,null,0);
            ok(Arrays.equals(actual,expected),"sequential tail "+id);
        }
        int held=0;
        for(byte[] b:(byte[][])field(seq,"pages"))if(b!=null)held++;
        seq.close();
        ok(held==tracks.size() && opens[0]>1 && active[0]==0 && closes[0]==1,"sequential retention or leak");
        System.out.println("PASS "+held+" non-seekable tails, one connection, one start per track, short/zero skips and cancellation");
    }
    public static void main(String[] args)throws Exception{
        int start=Integer.parseInt(args[1]),length=Integer.parseInt(args[2]);
        File file=new File(args[0]);file.setPosition(start);
        ScoreBank bank=new ScoreBank(file,start,length,null);
        ok(bank.seek && file.total<2500000 && bank.reads==0,"eager read or no seek");
        System.out.println("PASS indexed startup "+file.total+" of "+length+" bytes");
        int[] sizes=(int[])field(bank,"size");
        var tracks=new ArrayList<Integer>();
        for(int i=0;i<256;i++)if(bank.has(i))tracks.add(i);
        Collections.shuffle(tracks,new Random(9900));
        ok(tracks.size()==86,"count");
        forwardFile(args[0],start,length,bank,tracks);
        Properties reference=new Properties();
        if(args.length>3)try(var f=new FileReader(args[3])){reference.load(f);}
        int blocks=0;long decoded=0;
        byte[] buffer=new byte[4096],first=new byte[4096];
        long pre=file.total;
        for(int i:tracks)bank.cue(i,false).fill(first,0,4096,null,0);
        ok(file.total==pre,"cold switch read");
        int[] checks={0};
        ok(bank.wave(5,false,t->++checks[0]<=2,0)==null && file.total==pre,"cancelled foreground WAV");
        for(int i:tracks){
            var c=bank.cue(i,false);
            int count=sizes[i]/54*132;
            var crc=new CRC32();crc.update(Sounds.header(count/2,32000),0,44);
            for(int k=0;k<count;k+=4096){
                int n=Math.min(4096,count-k);
                c.fill(buffer,0,n,null,0);crc.update(buffer,0,n);
                if(k==0)System.arraycopy(buffer,0,first,0,n);
                decoded+=n;blocks++;
            }
            if(args.length>3)ok(Long.toString(crc.getValue()).equals(reference.getProperty(""+i)),"CRC "+i);
            c.fill(buffer,0,4096,null,0);ok(Arrays.equals(first,buffer),"loop "+i);
            var compat=new CRC32();compat.update(bank.wave(i,false,t->true,0));
            ok(crc.getValue()==compat.getValue(),"compatibility PCM mismatch "+i);
            try(var clip=new NativeClip(bank,i,false,null)){
                clip.begin();
                var check=new CRC32();
                ok(clip.available()==count+44,"file length");
                for(int n;(n=clip.read(buffer,1,4093))!=-1;)check.update(buffer,1,n);
                ok(check.getValue()==crc.getValue() && clip.available()==0,"paged CRC "+i);
                clip.setPosition(44);
                clip.mark(4096);
                new DataInputStream(clip).readFully(buffer);
                ok(Arrays.equals(buffer,first),"rewind "+i);
                clip.reset();
                ok(clip.read()==0 && clip.getPosition()==45 && clip.skip(Long.MAX_VALUE)==count-1 &&
                   clip.read()==-1 && clip.read(buffer,0,0)==0,"mark skip "+i);
            }
        }
        System.out.println("PASS 86 tracks, WAV and stream identical, random order and all loops, PCM bytes "+decoded+" / CRC matches "+reference.size());
        Random r=new Random(7);
        for(int id:new int[]{4,5}){
            byte[] ref=bank.wave(id,true,t->true,0);
            try(var clip=new NativeClip(bank,id,true,null)){
                clip.begin();
                for(int k=0;k<100;k++){
                    int pos=k==0?ref.length-4096:k==1?0:r.nextInt(ref.length-4096);
                    clip.setPosition(pos);
                    new DataInputStream(clip).readFully(buffer);
                    ok(Arrays.equals(ref,pos,pos+4096,buffer,0,4096),"title seek "+pos);
                }
            }
        }
        System.out.println("PASS WAV+ 86 full CRCs, rewinds and 200 random title seeks");
        // Stall an old track indefinitely, then switch, flush and read.
        ScoreStream pipe=new ScoreStream(bank,null);
        file.hold=true;
        try(DataInputStream reader=new DataInputStream(pipe)){
            pipe.startSong(37,false,0);
            reader.readFully(new byte[44]);pipe.startClock();
            ok(file.entered.await(3,TimeUnit.SECONDS),"reader did not enter file");
            long slowest=0;int changes=0;
            for(int id:new int[]{5,4,31,49,37,70}){
                long t=System.nanoTime();
                try(var clip=new NativeClip(bank,id,false,null)){
                    clip.begin();
                    ok(clip.skip(44)==44,"skip header");
                    var pcm=new DataInputStream(clip);
                    for(int n=0;n<16;n++)pcm.readFully(buffer);
                    ok(clip.getPosition()==65580,"short attack");
                }
                slowest=Math.max(slowest,System.nanoTime()-t);
            }
            ok(file.resume.getCount()==1 && slowest<250000000,"WAV+ required a cold tail");
            System.out.println("PASS WAV+ first 65536 bytes with file blocked, max "+slowest/1000+" us");
            slowest=0;
            for(int id:tracks){
                long t=System.nanoTime();
                pipe.select(id,false,System.currentTimeMillis());
                reader.readFully(buffer,0,511);reader.readFully(buffer,511,3585);
                slowest=Math.max(slowest,System.nanoTime()-t);
                bank.cue(id,false).fill(first,0,4096,null,0);
                ok(Arrays.equals(buffer,first),"switch "+id);changes++;
            }
            ok(file.resume.getCount()==1 && slowest<100000000,"switch blocked");
            pipe.select(38,false,System.currentTimeMillis());file.hold=false;file.resume.countDown();
            var ref=bank.cue(38,false);
            for(int i=0;i<42;i++){
                ref.fill(first,0,4096,null,0);reader.readFully(buffer);
                ok(Arrays.equals(first,buffer),"late old data "+i);
            }
            ok(pipe.waits==0,"wait after switch");
            System.out.println("PASS "+changes+" changes during stale read, max select to first 4096 bytes "+slowest/1000+" us, waits "+pipe.waits);
        }finally{file.hold=false;file.resume.countDown();}
        // Damage an unloaded page only. Startup and audio prefixes stay valid.
        file.damage=true;
        try{
            var c=bank.cue(37,false);
            for(int i=0;i<20;i++)c.fill(buffer,0,4096,null,0);
            throw new AssertionError("page CRC not enforced");
        }catch(IOException expected){ok(expected.getMessage().contains("Bad DOS"),"wrong failure");}
        bank.close();ok(!file.f.getChannel().isOpen(),"ZIP not released");
        System.out.println("PASS damaged page blocked and stream released");

        File seq=new File(args[0]);seq.setPosition(start);
        ScoreBank forward=new ScoreBank(new FilterInputStream(seq){},start,length,null);
        ok(!forward.seek,"simulated sequential stream");
        // First physical tail in this pack belongs to the landscape cue.
        seq.damage=true;
        try{
            var c=forward.cue(5,false);
            for(int i=0;i<20;i++)c.fill(buffer,0,4096,null,0);
            throw new AssertionError("corrupt sequential page accepted");
        }catch(IOException expected){ok(expected.getMessage().contains("Bad DOS"),"wrong failure");}
        seq.damage=false;
        var menu=forward.cue(4,false);
        for(int i=0;i<20;i++)menu.fill(buffer,0,4096,null,0);
        ok(forward.reads>0 && seq.total<6000000,"sequential recovery scanned bank");
        long read=seq.total;
        try{
            var c=forward.cue(5,false);
            for(int i=0;i<20;i++)c.fill(buffer,0,4096,null,0);
            throw new AssertionError("bad page was cached");
        }catch(IOException expected){ok(seq.total==read,"damaged page retried");}
        forward.close();
        System.out.println("PASS sequential corruption isolated, next track played, bad page never reused");
    }
}
