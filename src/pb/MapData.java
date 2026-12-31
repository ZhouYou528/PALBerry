package pb;
import java.io.IOException;
import java.io.InputStream;

/** Decoder for a single DOS map and its two planes. No game data is embedded.
 * Format reference: SDLPAL (yj1.c, map.c and palcommon.c). */
public final class MapData {
    private static void need(boolean ok) throws IOException {
        if(!ok)throw new IOException("Bad DOS map data");
    }
    static int word(byte[] b,int i){
        return (b[i]&255)|((b[i+1]&255)<<8);
    }
    static int integer(byte[] b,int i){return word(b,i)|(word(b,i+2)<<16);}
    private static void read(InputStream s,byte[] b, int count)throws IOException{
        int p=0;
        while(p<count){int n=s.read(b,p,count-p);need(n>0);p+=n;}
    }
    /** Read sequentially into one array per MKF entry. Keep empty IDs as null.
     * Validate the entire index before allocating the compressed payloads. */
    public static byte[][] archive(InputStream s,long size,int limit)throws IOException{
        return archive(s,size,limit,null);
    }
    // Keep a sparse index when the consumer only needs a subset of the archive.
    static byte[][] archive(InputStream s,long size,int limit,boolean[] keep)throws IOException{
        return archive(s,size,limit,keep,null);
    }
    static byte[][] archive(InputStream s,long size,int limit,boolean[] keep,TilePool pool)throws IOException{
        need(size>=8 && size<=limit);
        byte[] word=new byte[4];
        read(s,word,4);
        int first=integer(word,0);
        need(first>=8 && first<=size && (first&3)==0 && first<=4*1025);
        int count=first/4-1,offset=first;
        int[] lengths=new int[count];
        for(int i=0;i<count;i++){
            read(s,word,4);
            int end=integer(word,0);
            need(end>=offset && end<=size && end-offset<=524288);
            lengths[i]=end-offset;
            offset=end;
        }
        need(offset==size);
        byte[][] entries=new byte[count][];
        byte[] discard=null;
        for(int i=0;i<count;i++){
            if(lengths[i]==0)continue;
            if(keep!=null && (i>=keep.length || !keep[i])){
                if(discard==null)discard=new byte[4096];
                int left=lengths[i];
                while(left>0){
                    int n=Math.min(left,discard.length);read(s,discard,n);left-=n;
                }
                continue;
            }
            entries[i]=new byte[lengths[i]];
            read(s,entries[i],lengths[i]);
            if(pool!=null)entries[i]=pool.store(i,entries[i]);
        }
        if(pool!=null)pool.finish();
        return entries;
    }
    public static byte[] unpack(byte[] b)throws IOException{
        need(b!=null && b.length>=16 && integer(b,4)==65536);
        return Yj1Codec.INSTANCE.decode(b);
    }
    private final byte[] tiles,atlas;
    private final int[] palette;
    public final int frames;
    public MapData(byte[] map,byte[] gop,byte[] pat)throws IOException{
        this(map,gop,pat,Yj1Codec.INSTANCE);
    }
    MapData(byte[] map,byte[] gop,byte[] pat,ChunkCodec codec)throws IOException{
        tiles=codec.decode(map);need(tiles.length==65536);atlas=gop;
        need(gop.length>=4 && pat.length>=768);
        frames=word(gop,0)-1;
        need(frames>0 && frames<=512 && (frames+1)*2<=gop.length);
        palette=colors(pat);
    }
    static int[] colors(byte[] pat)throws IOException{
        need(pat!=null && pat.length>=768);
        int[] palette=new int[256];
        for(int i=0;i<256;i++)palette[i]=0xff000000|((pat[i*3]&63)<<18)
            |((pat[i*3+1]&63)<<10)|((pat[i*3+2]&63)<<2);
        return palette;
    }
    int color(int n){return palette[n];}
    void palette(byte[] data,boolean night)throws IOException{
        need(data.length>=768);
        int offset=night && data.length>=1536?768:0;
        for(int i=0;i<256;i++){
            int p=offset+i*3;
            palette[i]=0xff000000|((data[p]&63)<<18)|((data[p+1]&63)<<10)|((data[p+2]&63)<<2);
        }
    }
    public int tile(int x,int y,int half,int plane){
        if(x<0||x>=64||y<0||y>=128)return -1;
        int bits=word(tiles,y*512+x*8+half*4+plane*2);
        return (bits&255)+((bits&4096)>>4)-plane;
    }
    public boolean blocked(int x,int y){
        if(x<0 || x>=2048 || y<0 || y>=2048 || (x&15)!=0 || (y&7)!=0 ||
            ((x>>4)&1)!=((y>>3)&1))return true;
        return (word(tiles,(y>>4)*512+(x>>4)*4)&8192)!=0;
    }
    public int height(int col,int row,int plane){
        if(col<0||col>=64||row<0||row>=256)return 0;
        return (tiles[(row>>1)*512+col*8+(row&1)*4+plane*2+1]&15);
    }
    public int[] bitmap(int frame)throws IOException{return bitmap(frame,null);}
    int[] bitmap(int frame,int[] scratch)throws IOException{
        need(frame>=0 && frame<frames);
        int a=2*word(atlas,2*frame),z=2*word(atlas,2*frame+2);
        if(z==0 && frame==frames-1)z=atlas.length;
        need(a>=2*(frames+1));
        return pixels(atlas,a,z,32,16,false,palette,scratch);
    }
    // Index 0 in a map or picture is a real palette color. Only RLE skips are transparent.
    static int start(byte[] b,int a,int z)throws IOException{
        need(a>=0 && z<=b.length && a+4<=z);
        if(integer(b,a)==2)a+=4;
        need(a+4<=z);
        return a;
    }
    int[] pixels(byte[] b,int a,int z,int maxW,int maxH,boolean trim)throws IOException{
        return pixels(b,a,z,maxW,maxH,trim,palette);
    }
    static int[] pixels(byte[] b,int a,int z,int maxW,int maxH,boolean trim,int[] palette)throws IOException{
        return pixels(b,a,z,maxW,maxH,trim,palette,null);
    }
    private static int[] pixels(byte[] b,int a,int z,int maxW,int maxH,boolean trim,int[] palette,int[] dst)throws IOException{
        a=start(b,a,z);
        int w=word(b,a),h=word(b,a+2);a+=4;
        need(w>0 && w<=maxW && h>0 && h<=maxH);
        int stride=2*(trim?w:maxW);
        int length=stride*2*(trim?h:maxH);
        if(dst==null)dst=new int[length];
        else{
            need(dst.length==length);
            // Skipped RLE pixels and short tile rows must stay transparent.
            for(int i=0;i<length;i++)dst[i]=0;
        }
        int end=w*h,at=0;
        while(at<end){
            need(a<z);
            int op=b[a++]&255;
            if(op>=128 && op<=128+w){at+=op-128;need(at<=end);}
            else{
                need(a+op<=z && at+op<=end);
                while(op>0){
                    int x=at%w,n=Math.min(w-x,op),pos=(at/w*stride+x)*2;
                    at+=n;op-=n;
                    while(n-->0){
                        int c=palette[b[a++]&255];
                        dst[pos]=dst[pos+1]=dst[pos+stride]=dst[pos+stride+1]=c;
                        pos+=2;
                    }
                }
            }
        }
        return dst;
    }
}
