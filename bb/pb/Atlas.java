package pb;
import java.io.*;
import java.util.Enumeration;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import javax.microedition.lcdui.*;

/** Offline map browser. Open only a completed local import, never a network resource. */
final class Atlas {
    static final String NO_DATA="No imported data";
    private final Cache cache;
    MapData data;
    private Image[] frames;
    // createRGBImage copies its input. Only the canvas thread decodes tiles.
    private final int[] scratch=new int[64*32];
    // A 64 x 32 ARGB tile needs 8 KiB before display-specific overhead.
    // Leave room for terrain and cutscene snapshots on small heaps.
    private final int[] recent=Runtime.getRuntime().totalMemory()<=33554432L?new int[48]:null;
    private int head,used;
    int x,y,id;
    static FileConnection open(String s)throws IOException{
        return (FileConnection)Connector.open(s,Connector.READ);
    }
    static String latest()throws IOException{
        FileConnection base=open(DeviceFiles.ROOT);
        int best=0;
        try{
            if(base.exists()){
                Enumeration items=base.list();
                while(items.hasMoreElements()){
                    String n=(String)items.nextElement();
                    if(n.endsWith("/"))n=n.substring(0,n.length()-1);
                    if(!n.startsWith("Data") || n.length()>7)continue;
                    int d;
                    try{d=Integer.parseInt(n.substring(4));}catch(NumberFormatException e){continue;}
                    if(d<=best || !n.equals("Data"+d))continue;
                    FileConnection ready=open(DeviceFiles.ROOT+n+"/READY.TXT");
                    try{if(ready.exists() && !ready.isDirectory())best=d;}finally{ready.close();}
                }
            }
        }finally{base.close();}
        if(best==0)throw new IOException(NO_DATA);
        return DeviceFiles.ROOT+"Data"+best+"/";
    }
    static byte[][] readArchive(String dir,String name,int limit,TilePool pool)throws IOException{
        FileConnection f=open(dir+name+".MKF");
        try{
            long size=f.fileSize();
            InputStream in=f.openInputStream();
            try{return MapData.archive(in,size,limit,null,pool);}finally{in.close();}
        }finally{f.close();}
    }
    /** Session data only. Only compressed data and the palette are shared between modes. */
    static final class Cache {
        final byte[][] maps,tiles;
        TilePool pool;
        byte[] tiles(int i)throws IOException{return pool==null?tiles[i]:pool.expand(i,tiles[i]);}
        final byte[] palette;
        final byte[][] colors;
        final String dir;
        Cache(byte[][] m,byte[][] t,byte[][] colors)throws IOException{
            maps=m;tiles=t;this.colors=colors;palette=colors[0];dir=null;
            verify();
        }
        Cache(Bench screen)throws IOException{
            dir=latest();
            colors=readArchive(dir,"PAT",65536,null);
            palette=colors[0];
            if(palette==null || palette.length<768)throw new IOException("Bad palette");
            screen.status("正在读取地图");
            maps=readArchive(dir,"MAP",4194304,null);
            screen.status("正在读取地图图像");
            pool=new TilePool(1024);
            tiles=readArchive(dir,"GOP",16777216,pool);
            verify();
        }
        private void verify()throws IOException{
            if(palette==null || palette.length<768)throw new IOException("Bad palette");
            if(maps.length<2 || maps.length!=tiles.length || maps[1]==null)
                throw new IOException("Bad map index");
            for(int i=1;i<maps.length;i++){
                if((maps[i]==null)!=(tiles[i]==null))throw new IOException("Map pair mismatch");
            }
        }
    }
    private final ChunkCodec codec;
    Atlas(Cache stored)throws IOException{this(stored,Yj1Codec.INSTANCE);}
    Atlas(Cache stored,ChunkCodec codec)throws IOException{
        this.codec=codec;
        cache=stored;
        load(1);
    }
    void release(){
        if(frames!=null)for(int i=0;i<frames.length;i++)frames[i]=null;
        head=used=0;
    }
    void load(int number)throws IOException{
        release();
        MapData next=new MapData(cache.maps[number],cache.tiles(number),cache.palette,codec);
        frames=new Image[next.frames];data=next;id=number;
        x=864;y=924;
    }
    private void step(int delta)throws IOException{
        int next=id,last=cache.maps.length-1;
        do{next=(next-1+delta+last)%last+1;}while(cache.maps[next]==null);
        load(next);
    }
    boolean key(int k)throws IOException{
        if(k=='M')return false;
        if(k=='N')step(1);
        if(k=='B')step(-1);
        if(k=='A')x=Math.max(0,x-32);
        if(k=='D')x=Math.min(1728,x+32);
        if(k=='W')y=Math.max(0,y-24);
        if(k=='S')y=Math.min(1848,y+24);
        return true;
    }
    void paint(Graphics g,int w,int h)throws IOException{
        int left=(w-640)/2,top=(h-400)/2;
        g.setClip(0,0,w,h);
        g.setColor(0x091525);g.fillRect(0,0,w,h);
        g.setClip(left,top,640,400);
        try{
            draw(g,left,top,x,y,320,200);
        }finally{g.setClip(0,0,w,h);}
        int gap=(top-g.getFont().getHeight())/2;
        g.setColor(0x74eed7);
        g.drawString("MAP   "+id+"      /      "+x+", "+y+"      RAM",14,gap,Graphics.TOP|Graphics.LEFT);
        g.setColor(0xeff4ff);
        g.drawString("WASD  Pan     B / N  Map     M  Back",14,h-top+gap,Graphics.TOP|Graphics.LEFT);
    }

    void draw(Graphics g,int left,int top,int originX,int originY,int width,int height)throws IOException{
        for(int plane=0;plane<2;plane++){
            for(int row=originY/8-2;row<=(originY+height+8)/8;row++){
                int dy=row*8-8-originY;
                for(int col=originX/32-2;col<=(originX+width+32)/32;col++){
                    int dx=col*32+16*(row&1)-16-originX;
                    if(dx<=-32 || dx>=width || dy<=-16 || dy>=height)continue;
                    tile(g,col,row,plane,left+2*dx,top+2*dy);
                }
            }
        }
    }
    private void tile(Graphics g,int c,int r,int p,int dx,int dy)throws IOException{
        int v=data.tile(c,r>>1,r&1,p);
        if(v<0 || v>=frames.length){
            if(p>0)return;
            v=0;
        }
        if(frames[v]==null){
            if(recent!=null){
                if(used==recent.length)frames[recent[head]]=null;
                else used++;
                recent[head]=v;
                if(++head==recent.length)head=0;
            }
            frames[v]=Image.createRGBImage(data.bitmap(v,scratch),64,32,true);
        }
        g.drawImage(frames[v],dx,dy,Graphics.TOP|Graphics.LEFT);
    }
    // Repaint only the portions of elevated tiles that intersect this actor.
    void cover(Graphics g,int left,int top,int px,int py,int width,int height)throws IOException{
        int gx=g.getClipX(),gy=g.getClipY(),gw=g.getClipWidth(),gh=g.getClipHeight();
        int ox=px-width/2,oy=py+4-height;
        g.clipRect(left+(ox-x)*2,top+(oy-y)*2,width*2,height*2);
        try{
            for(int plane=0;plane<2;plane++)
            for(int r=oy/8-2;r<=(py+12)/8;r++)
            for(int c=ox/32-1;c<=(ox+width)/32+1;c++){
                int h=data.height(c,r,plane);
                if(h==0 || r*8+h*16<py+4 || r*8+7+plane+h*8<py+10)continue;
                int tx=c*32+(r&1)*16-16;
                tile(g,c,r,plane,left+2*(tx-x),top+2*(r*8-8-y));
            }
        }finally{g.setClip(gx,gy,gw,gh);}
    }
}
