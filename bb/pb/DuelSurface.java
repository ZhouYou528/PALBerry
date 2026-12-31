package pb;

import java.io.IOException;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/** Indexed 320x200 battle buffer. Composite before expanding to avoid rounding
 * the half widths of odd-sized players differently on different devices. */
final class DuelSurface {
    final byte[] frame=new byte[64000];
    byte[] ground;
    private final byte[] previous=new byte[64000];
    private final int[] colors=new int[256],band=new int[640*16];
    private final byte[][][] banks;
    private final ChunkCodec codec;
    private final int[] labels=new int[14];
    private final byte[][] cache=new byte[14][];
    private int cursor;
    private Image page;
    private Graphics buf;
    private boolean invalid=true;
    DuelSurface(byte[][][] parts,ChunkCodec decoder){
        banks=parts;codec=decoder;
    }
    void load(int id,int palette,boolean night)throws IOException{
        byte[][] pages=banks[Banks.FBP],pats=banks[Banks.PAT];
        FieldData.check(id>=0 && id<pages.length && pages[id]!=null);
        byte[] src=pats[palette>=0 && palette<pats.length && pats[palette]!=null?palette:0];
        FieldData.check(src.length>=768);
        int a=night && src.length>=1536?768:0;
        for(int i=0;i<256;i++){
            int v=((src[a++]&63)<<16)|((src[a++]&63)<<8)|(src[a++]&63);
            colors[i]=0xff000000|(v<<2)|((v>>>4)&0x030303);
        }
        ground=codec.decode(pages[id]);
        FieldData.check(ground.length==64000);
        for(int i=0;i<cache.length;i++){cache[i]=null;labels[i]=0;}
        cursor=0;invalid=true;
    }
    byte[] sprite(int bank,int id)throws IOException{
        if(bank==Banks.DATA)return banks[bank][id];
        int tag=bank*65536+id;
        for(int i=0;i<labels.length;i++)if(labels[i]==tag)return cache[i];
        byte[][] group=banks[bank];
        if(group==null || id<0 || id>=group.length || group[id]==null)return null;
        byte[] art=codec.decode(group[id]);
        int count=MapData.word(art,0);
        FieldData.check(count>=2 && count<=512 && count*2<=art.length);
        int slot=cursor++%cache.length;
        labels[slot]=tag;cache[slot]=art;
        return art;
    }
    // The last word is often padding, but a number of DOS ABC groups
    // have a real terminal frame. Reject stale pointers into earlier frames.
    static int count(byte[] art){
        if(art==null || art.length<4)return 0;
        int n=MapData.word(art,0);
        if(n<2 || n*2>art.length)return 0;
        int end=MapData.word(art,n*2-2)*2;
        if(end>MapData.word(art,n*2-4)*2 && end+4<=art.length){
            int w=MapData.word(art,end),h=MapData.word(art,end+2);
            if(w>0 && w<=320 && h>0 && h<=200)return n;
        }
        return n-1;
    }
    static int offset(byte[] art,int tile)throws IOException{
        int pos=MapData.word(art,tile*2)*2;
        FieldData.check(pos+4<=art.length);
        if(MapData.integer(art,pos)==2)pos+=4;
        FieldData.check(pos+4<=art.length);return pos;
    }
    static int height(byte[] art,int tile)throws IOException{
        return art==null || tile<0 || tile>=count(art)?0:MapData.word(art,offset(art,tile)+2);
    }
    static int shade(int c,int delta){
        int bright=(c&15)+delta;
        return (c&240)|(bright<0?0:bright>15?15:bright);
    }
    private static final int[] WAVE={0,3,6,9,11,13,15,16,16,16,15,13,11,9,6,3,0,-3,-6,-9,-11,-13,-15,-16,-16,-16,-15,-13,-11,-9,-6,-3};
    // A sprite can disappear or move. Compare both the last presented
    // footprint and today's, never just the new rectangle. Direct text,
    // palette-wide transitions and moving backgrounds opt out.
    private final int[] lo=new int[25],hi=new int[25],prevLo=new int[25],prevHi=new int[25];
    private boolean whole,prevWhole;
    byte[] textPlane(){whole=true;return frame;}
    void begin(int wave,int step,int light,int shake){
        whole=(wave|shake|light)!=0;
        for(int j=0;j<25;j++){lo[j]=320;hi[j]=-1;}
        if(wave==0 && shake==0)System.arraycopy(ground,0,frame,0,64000);
        else for(int y=0;y<200;y++){
            int dx=(WAVE[(step+y)&31]*wave/16+shake)%320;
            if(dx<0)dx+=320;
            System.arraycopy(ground,y*320+dx,frame,y*320,320-dx);
            if(dx!=0)System.arraycopy(ground,y*320,frame,y*320+320-dx,dx);
        }
        if(light!=0)for(int i=0;i<frame.length;i++){
            int color=frame[i]&255;
            frame[i]=(byte)((color&15)+light<0?0:shade(color,light));
        }
    }
    // Only summons need a whole-scene transition. Keep one reusable
    // indexed plane instead of allocating RGB snapshots for each tick.
    private byte[] source;
    void hold(){
        if(source==null)source=new byte[64000];
        System.arraycopy(frame,0,source,0,64000);
    }
    void dissolve(int tick){whole=true;fadeSpan(source,0,0,0,64000,tick);}
    void tile(int id,int x,int y,int shift)throws IOException{
        blit(banks[Banks.DATA][9],id,x,y,shift,false);
    }
    void strip(int x,int y,int n)throws IOException{
        strip(x,y,n,0);
    }
    void strip(int x,int y,int n,int shift)throws IOException{
        tile(44,x,y,shift);
        for(int j=0;j<n;j++)tile(45,x+8+16*j,y,shift);
        tile(46,x+8+16*n,y,shift);
    }
    void small(int x,int y,int rows)throws IOException{
        for(int s=6;s>=0;s-=6){
            int yy=y+s,shade=s==0?0:512;
            for(int j=0;j<rows+2;j++){
                int id=j==0?0:j>rows?6:3;
                tile(id,x+s,yy,shade);
                tile(id+1,x+s+22,yy,shade);
                tile(id+2,x+s+38,yy,shade);
                yy+=j==0?20:18;
            }
        }
    }
    void box(int x,int y,int cols,int rows)throws IOException{box(x,y,cols,rows,0);}
    void box(int x,int y,int cols,int rows,int shade)throws IOException{
        for(int j=0;j<=rows+1;j++){
            int t=9+(j==0?0:j>rows?6:3);
            tile(t,x,y,shade);
            for(int i=0;i<cols;i++)tile(t+1,x+22+16*i,y,shade);
            tile(t+2,x+22+16*cols,y,shade);
            y+=j==0?20:18;
        }
    }
    // DOS blends one out of six interleaved groups of pixels on each
    // palette step. Use the already composed lower layer as the destination.
    private static final int[] PHASE={0,2,4,1,5,3};
    static final int DEFEAT_TICKS=66,DEFEAT_MS=16;
    static int blend(int ink,int back,int lane,int step){
        int n=step-PHASE[lane];
        if(n<0)return ink;
        int from=ink&15,delta=(back&15)-from,amount=n/6;
        return (back&240)+from+Math.min(amount,Math.max(-amount,delta));
    }
    private void fadeSpan(byte[] b,int src,int dst,int lo,int hi,int step){
        int lane=(dst+lo)%6;
        for(int i=lo;i<hi;i++){
            frame[dst+i]=(byte)blend(b[src+i]&255,frame[dst+i]&255,lane,step);
            if(++lane==6)lane=0;
        }
    }
    void actor(byte[] b,int id,int x,int y,int shift)throws IOException{
        blit(b,id,x,y,shift,true);
    }
    // RLE skip runs can straddle scanlines. Advance the source even when
    // both edges of a large effect are outside the viewport.
    private void blit(byte[] b,int id,int x,int y,int shift,boolean feet)throws IOException{
        if(b==null || id<0 || id>=count(b))return;
        int p=offset(b,id),w=MapData.word(b,p),h=MapData.word(b,p+2);
        FieldData.check(w>0 && h>0 && w<=320 && h<=200);
        if(feet){x-=w/2;y-=h;}
        if(x>=320 || y>=200 || x+w<=0 || y+h<=0)return;
        if(!whole){
            int end=Math.min(199,y+h-1)>>3;
            int a=Math.max(0,x),z=Math.min(319,x+w-1);
            for(int j=Math.max(0,y)>>3;j<=end;j++){
                if(a<lo[j])lo[j]=a;
                if(z>hi[j])hi[j]=z;
            }
        }
        int size=w*h,i=0;p+=4;
        while(i<size){
            FieldData.check(p<b.length);
            int code=b[p++]&255;
            if(code>=128 && code<=128+w){i+=code-128;continue;}
            FieldData.check(p+code<=b.length);
            while(code>0){
                int col=i%w,row=y+i/w,len=Math.min(code,w-col);
                if(row>=200)return;
                if(row>=0){
                    int left=x+col,lo=Math.max(-left,0),hi=Math.min(len,320-left);
                    if(hi>lo){
                        int a=row*320+left;
                        if(shift==0)System.arraycopy(b,p+lo,frame,a+lo,hi-lo);
                        // Arrival's second pass only changes the new sprite.
                        // Rebuild its six palette lanes from the action tick
                        // so skipped paints never require another snapshot.
                        else if(shift>=2048)for(int j=lo;j<hi;j++){
                            int ink=b[p+j]&255,age=Math.max(0,shift-2048-PHASE[(a+j)%6]);
                            frame[a+j]=(byte)shade(ink,Math.max(0,Math.min(6,15-(ink&15))-age/6));
                        }
                        else if(shift>=1024)fadeSpan(b,p,a,lo,hi,shift-1024);
                        else if(shift==512)for(int j=lo;j<hi;j++){
                            int c=frame[a+j]&255;
                            frame[a+j]=(byte)((c&240)|((c&15)>>1));
                        }
                        else for(int j=lo;j<hi;j++){
                            int c=b[p+j]&255;
                            frame[a+j]=(byte)(shift>=256?((c&15)<4?0:((shift&240)|((c&15)-4))):shade(c,shift));
                        }
                    }
                }
                i+=len;p+=len;code-=len;
            }
        }
    }
    void digits(int n,int right,int y,int base)throws IOException{
        do{tile(base+n%10,right-=6,y,0);n/=10;}while(n>0);
    }
    // Reuse one cached LCD image. Only changed spans are scaled and passed
    // through drawRGB. Quiescent input frames do not decode or allocate.
    boolean ready(){return page!=null && !invalid;}
    void release(){
        page=null;buf=null;ground=source=null;invalid=true;
        for(int i=0;i<cache.length;i++){cache[i]=null;labels[i]=0;}
    }
    void present(Graphics g,Image surface){
        if(page!=surface){page=surface;buf=page.getGraphics();invalid=true;}
        for(int y=0;y<200;y+=8){
            int k=y>>3,p=y*320;
            int start=whole || prevWhole?0:Math.min(lo[k],prevLo[k]);
            int last=whole || prevWhole?319:Math.max(hi[k],prevHi[k]);
            prevLo[k]=lo[k];prevHi[k]=hi[k];
            if(!invalid && start>last)continue;
            int l=last+1,r=start-1;
            if(invalid){l=0;r=319;}
            else for(int row=0;row<8 && (l>start || r<last);row++){
                int line=p+row*320;
                int a=start;
                while(a<l && previous[line+a]==frame[line+a])a++;
                l=a;
                if(l>last)continue;
                for(int x=last;x>r && x>=l;x--)if(previous[line+x]!=frame[line+x]){r=x;break;}
            }
            if(r<l)continue;
            int w=(r-l+1)*2,dst=0;
            for(int row=0;row<8;row++){
                int a=p+row*320;
                for(int x=l;x<=r;x++){
                    int c=colors[frame[a+x]&255];
                    band[dst++]=c;band[dst++]=c;
                }
                System.arraycopy(band,dst-w,band,dst,w);dst+=w;
            }
            System.arraycopy(frame,p,previous,p,2560);
            buf.drawRGB(band,0,w,2*l,2*y,w,16,false);
        }
        prevWhole=whole;invalid=false;show(g);
    }
    void show(Graphics g){
        g.drawImage(page,0,0,Graphics.LEFT|Graphics.TOP);
    }
}
