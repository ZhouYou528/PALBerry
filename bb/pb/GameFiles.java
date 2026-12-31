package pb;
import java.io.*;
import javax.microedition.io.file.FileConnection;

/** One read-only ZIP connection for the common case. Never writes to the import. */
final class GameFiles implements Bundle.Store,Bundle.Tail {
    final byte[][][] parts=new byte[Banks.NAMES.length][][];
    Atlas.Cache maps;
    private final Bench screen;
    private FileConnection file;
    private int pct=-1;
    private long stamp;
    boolean zip,quick;
    Edition edition;
    FieldData world;
    // The 9900 reports free application RAM. Prefer the zero-write path
    // only when the whole working set fits with a generous margin.
    final boolean resident=Runtime.getRuntime().freeMemory()>=50331648L;
    ScoreBank score;
    public void music(InputStream stream,int start,int length)throws IOException{
        score=new ScoreBank(stream,start,length,file);
        file=null;
    }
    void release(){
        if(score!=null){score.close();score=null;}
    }
    private TilePool pool;
    MediaPages movies,samples;
    Movie animation(int id)throws IOException{
        byte[][] rng=parts[Banks.RNG];
        FieldData.check(rng!=null && id>=0 && id<rng.length);
        if(rng[id]!=null)return new Movie(rng[id],edition.codec);
        if(movies!=null)return movies.movie(id,edition.codec);
        throw new IOException("Missing movie");
    }
    int property(int id,int index){
        if(world!=null && index>=2 && index<6 && id>=0){
            int slot=3*(world.worldScenes+1)+id*4+index-2;
            if(slot<world.deferred && world.world[slot]!=0)return world.world[slot]-1;
        }
        byte[] objects=parts[Banks.SSS][2];
        int pos=id*edition.objectSize+index*2;
        return pos>=0 && pos+1<objects.length?MapData.word(objects,pos):0;
    }
    private GameFiles identify()throws IOException{
        edition=Edition.detect(maps.maps,parts[Banks.MGO],parts[Banks.SSS]);
        edition.validate(parts);
        return this;
    }
    private Bundle archive;
    boolean nativeZip;
    int key;
    private Bundle selected(){return new Bundle(this,Banks.NAMES,Banks.FBP);}
    private void extract()throws IOException{
        archive=selected();
        nativeZip=archive.accelerate();
        if(nativeZip){
            try{archive.run();return;}
            catch(IOException bad){if(screen.stopped())throw bad;}
            catch(RuntimeException unsupported){}
            // A native codec failure must not strand an otherwise valid ZIP.
            nativeZip=false;
            for(int i=0;i<parts.length;i++)parts[i]=null;
            pool=null;
            archive=selected();
        }
        archive.run();
    }
    private GameFiles(Bench b){screen=b;}
    static GameFiles read(Bench b,Atlas.Cache cached,boolean useZip)throws IOException{
        if(cached==null && useZip){
            GameFiles trial=new GameFiles(b);
            boolean accepted=false;
            try{
                trial.file=Atlas.open(DeviceFiles.ZIP);
                if(trial.file.exists() && trial.file.fileSize()<=536870912L){
                    trial.extract();
                    trial.archive=null;
                    trial.maps=new Atlas.Cache(trial.parts[Banks.MAP],trial.parts[Banks.GOP],trial.parts[Banks.PAT]);
                    trial.maps.pool=trial.pool;
                    trial.zip=true;
                    trial.identify();accepted=true;return trial;
                }
            }catch(IOException e){
                // A valid but incompatible pack must never silently load an old Data directory.
                if(b.stopped() || trial.zip || e.getMessage()!=null && e.getMessage().startsWith("Missing "))throw e;
                b.hideBoot();b.status("正在检查本机资源");
            }finally{if(!accepted)trial.release();if(trial.file!=null){trial.file.close();trial.file=null;}}
        }
        GameFiles result=new GameFiles(b);
        result.maps=cached!=null?cached:new Atlas.Cache(b);
        if(result.maps.dir==null)throw new IOException("Please restart");
        result.parts[Banks.PAT]=result.maps.colors;
        for(int i=Banks.MGO;i<result.parts.length;i++){
            if(i==Banks.VOC || i==Banks.SCORE)continue;
            if(b.stopped())throw new IOException("Cancelled");
            b.status("正在读取游戏资源");
            if(i>=Banks.FBP){
                // Optional intro data. A missing movie must never prevent access to saves.
                try{result.readIntro(i);}catch(IOException missing){result.parts[i]=null;}
                catch(SecurityException denied){result.parts[i]=null;}
                continue;
            }
            FileConnection f=Atlas.open(result.maps.dir+Banks.NAMES[i]);
            try{
                long size=f.fileSize();
                if(size<=0||size>Banks.LIMIT[i]*1024)throw new IOException("Need "+Banks.NAMES[i]);
                InputStream in=f.openInputStream();
                try{
                    if(Banks.grouped(i))result.parts[i]=MapData.archive(in,size,Banks.LIMIT[i]*1024);
                    else{
                        byte[] data=new byte[(int)size];
                        new DataInputStream(in).readFully(data);
                        result.parts[i]=new byte[][]{data};
                    }
                }finally{in.close();}
            }finally{f.close();}
        }
        return result.identify();
    }
    private void readIntro(int id)throws IOException{
        FileConnection f=Atlas.open(maps.dir+Banks.NAMES[id]);
        try{
            if(!f.exists()||f.fileSize()>Banks.LIMIT[id]*1024)return;
            InputStream in=f.openInputStream();
            try{
                Collector output=new Collector(id);
                byte[] block=new byte[8192];
                int n;
                while((n=in.read(block))>0)output.write(block,0,n);
                output.close();
            }finally{in.close();}
        }finally{f.close();}
    }
    public long size()throws IOException{return file.fileSize();}
    public InputStream open()throws IOException{return file.openInputStream();}
    public void begin(int total){
        key=archive.identity();
        quick=screen.showBoot(key);
    }
    public void commit(){}
    public void abort(){}
    public void progress(String name,int n,int total)throws IOException{
        if(screen.stopped())throw new IOException("Cancelled");
        int p=(int)(n*100L/total);
        if(quick){screen.bootProgress(p);return;}
        long now=System.currentTimeMillis();
        if(p!=pct && now-stamp>240){
            stamp=now;pct=p;screen.status("正在读取游戏资源  "+p+"%");
        }
    }
    public OutputStream create(String name)throws IOException{
        int n=0;
        while(n<Banks.NAMES.length && !Banks.NAMES[n].equals(name))n++;
        if(n==Banks.NAMES.length)throw new IOException("Unknown file");
        return new Collector(n);
    }
    // Split large archives directly at their MKF boundaries. Never allocate a full GOP file.
    private final class Collector extends OutputStream {
        final int id;
        private byte[] index=new byte[4];
        private int used,entry,at,size,end;
        private int[] lengths;
        private MediaPages media;
        private final ByteArrayOutputStream text;
        Collector(int i){id=i;text=Banks.grouped(i)?null:new ByteArrayOutputStream();}
        public void write(int b)throws IOException{write(new byte[]{(byte)b},0,1);}
        public void write(byte[] b,int pos,int n)throws IOException{
            if(n<0||n>Banks.LIMIT[id]*1024-size)throw new IOException("Large "+Banks.NAMES[id]);
            size+=n;
            if(text!=null){text.write(b,pos,n);return;}
            while(n>0){
                if(index!=null){
                    int take=Math.min(index.length-used,n);
                    System.arraycopy(b,pos,index,used,take);used+=take;pos+=take;n-=take;
                    if(used!=index.length)continue;
                    if(used==4){
                        int len=MapData.integer(index,0);
                        if(len<8 || len>4100 || (len&3)!=0)throw new IOException("MKF header");
                        index=new byte[len];
                        continue;
                    }
                    int prev=used;
                    byte[][] chunks=new byte[used/4-1][];
                    lengths=new int[chunks.length];
                    for(int j=0;j<chunks.length;j++){
                        int v=MapData.integer(index,4+j*4);
                        if(v<prev||v>Banks.LIMIT[id]*1024)throw new IOException("MKF bounds");
                        lengths[j]=v-prev;
                        // Stream past unrelated cutscenes, even multi-megabyte entries.
                        boolean keep=Banks.keep(id,j);
                        if(keep && v>prev){
                            if(v-prev>(id==Banks.RNG?1572864:524288))throw new IOException("MKF bounds");
                            else if(id!=Banks.GOP && (resident || (id!=Banks.VOC && (id!=Banks.RNG || j==6))))
                                chunks[j]=new byte[v-prev];
                        }
                        prev=v;
                    }
                    if(id==Banks.GOP)pool=new TilePool(lengths.length);
                    if(!resident && id==Banks.RNG)media=movies=new MediaPages(id,lengths);
                    if(!resident && id==Banks.VOC)media=samples=new MediaPages(id,lengths);
                    end=prev;parts[id]=chunks;index=null;
                }else{
                    byte[][] chunks=parts[id];
                    while(entry<chunks.length && lengths[entry]==0)entry++;
                    if(entry==chunks.length)throw new IOException("Trailing data");
                    if(id==Banks.GOP && at==0)chunks[entry]=new byte[lengths[entry]];
                    byte[] target=chunks[entry];
                    int take=Math.min(n,lengths[entry]-at);
                    if(media!=null)media.write(b,pos,take);
                    if(target!=null)System.arraycopy(b,pos,target,at,take);
                    pos+=take;at+=take;n-=take;
                    if(at==lengths[entry]){
                        if(id==Banks.GOP)chunks[entry]=pool.store(entry,target);
                        entry++;at=0;
                    }
                }
            }
        }
        public void close()throws IOException{
            if(text!=null)parts[id]=new byte[][]{text.toByteArray()};
            else if(index!=null||size!=end)throw new IOException("Truncated MKF");
            else if(media!=null)media.finish();
            else if(id==Banks.GOP)pool.finish();
        }
    }
}
