package pb;
import java.io.IOException;
import java.io.InputStream;

/** Decoder for a single DOS map and its two planes. No game data is embedded.
 * Format reference: SDLPAL (yj1.c, map.c and palcommon.c). */
public final class MapData {
    private static void need(boolean ok) throws IOException {
        if(!ok)throw new IOException("Bad DOS map data");
    }
    private static int word(byte[] b,int i){
        return (b[i]&255)|((b[i+1]&255)<<8);
    }
    private static int integer(byte[] b,int i){return word(b,i)|(word(b,i+2)<<16);}
    private static void advance(InputStream s,int n)throws IOException{
        while(n>0){
            int d=(int)s.skip(n);
            if(d<=0){need(s.read()>=0);d=1;}
            n-=d;
        }
    }
    private static void read(InputStream s,byte[] b, int count)throws IOException{
        int p=0;
        while(p<count){int n=s.read(b,p,count-p);need(n>0);p+=n;}
    }
    public static byte[] chunk(InputStream s,int id,long size)throws IOException{
        byte[] header=new byte[8];
        read(s,header,4);
        int table=integer(header,0);
        need(id>=0 && id<8192 && (table&3)==0 && id*4+8<=table && table<=size);
        int from=table;
        if(id>0){
            advance(s,id*4-4);read(s,header,4);from=integer(header,0);
        }
        read(s,header,4);
        int end=integer(header,0);
        need(from>=table && end>from && end<=size && end-from<=262144);
        int pos=id*4+8;
        need(from>=pos);
        advance(s,from-pos);
        byte[] out=new byte[end-from];read(s,out,out.length);
        return out;
    }
    private static final class Bits {
        private final byte[] bytes;
        private int pos,stop,buffer,remaining;
        Bits(byte[] b){bytes=b;}
        void start(int a,int z){pos=a;stop=z;remaining=0;buffer=0;}
        int take(int n)throws IOException{
            need(n>=0 && n<=16);
            if(n>remaining){
                need(pos+2<=stop);
                buffer=(buffer<<16)|word(bytes,pos);
                pos+=2;remaining+=16;
            }
            remaining-=n;
            return (buffer>>>remaining)&((1<<n)-1);
        }
        int run(int header)throws IOException{
            if(take(1)==1)return bytes[header+22]&255;
            int tag=take(2);
            return tag==0?bytes[header+23]&255:take(bytes[header+18+tag]&255);
        }
    }
    public static byte[] unpack(byte[] b)throws IOException{
        need(b.length>=16 && integer(b,0)==0x315f4a59 && integer(b,4)==65536);
        int size=integer(b,8),blocks=word(b,12),nodes=(b[15]&255)*2;
        int data=16+nodes+2*((nodes+15)/16);
        need(size>=data && size<=b.length && blocks>=1 && blocks<=256);
        Bits in=new Bits(b);
        in.start(16+nodes,data);
        // Negative entries encode literals. Other entries point to sibling pairs.
        int[] tree=new int[nodes];
        for(int i=0;i<nodes;i++){
            int v=b[i+16]&255;
            tree[i]=in.take(1)==0?~v:2*v;
            need(tree[i]<nodes);
        }
        byte[] out=new byte[65536];
        int p=0;
        for(int part=0;part<blocks;part++){
            int h=data;
            need(h+4<=size);
            int len=word(b,h),used=word(b,h+2),target=p+len;
            need(len>0 && target<=out.length);
            if(used==0){
                data=h+4+len;need(data<=size);
                System.arraycopy(b,h+4,out,p,len);p=target;
                continue;
            }
            data=h+used;
            need(used>24 && data<=size && nodes>=2);
            in.start(h+24,data);
            boolean literal=true;
            while(p<target){
                int runs=in.run(h);
                need(runs>0 && runs<=target-p);
                for(int i=0;i<runs;i++){
                    if(literal){
                        int v=0,limit=nodes;
                        while(v>=0){need(limit-->0);v=tree[v+in.take(1)];}
                        out[p++]=(byte)~v;
                    }else{
                        int tag=in.take(2);
                        int length=tag!=0 && in.take(1)!=0 ? in.take(b[h+15+tag]&255) : word(b,h+4+2*tag);
                        int back=in.take(b[h+12+in.take(2)]&255);
                        need(back>0 && back<=p && length>0 && length<=target-p);
                        for(int j=0;j<length;j++){out[p]=out[p-back];p++;}
                    }
                }
                literal=!literal;
            }
        }
        need(p==out.length);
        return out;
    }
    private final byte[] tiles,atlas;
    private final int[] palette=new int[256];
    public final int frames;
    public MapData(byte[] map,byte[] gop,byte[] pat)throws IOException{
        tiles=unpack(map);atlas=gop;
        need(gop.length>=4 && pat.length>=768);
        frames=word(gop,0)-1;
        need(frames>0 && frames<=512 && (frames+1)*2<=gop.length);
        for(int i=0;i<256;i++)palette[i]=0xff000000|((pat[i*3]&63)<<18)
            |((pat[i*3+1]&63)<<10)|((pat[i*3+2]&63)<<2);
    }
    public int tile(int x,int y,int half,int plane){
        if(x<0||x>=64||y<0||y>=128)return -1;
        int bits=word(tiles,y*512+x*8+half*4+plane*2);
        return (bits&255)+((bits&4096)>>4)-plane;
    }
    public int[] bitmap(int frame)throws IOException{
        need(frame>=0 && frame<frames);
        int a=2*word(atlas,2*frame),z=2*word(atlas,2*frame+2);
        if(z==0 && frame==frames-1)z=atlas.length;
        need(a>=2*(frames+1) && z<=atlas.length && a+4<=z);
        if(integer(atlas,a)==2)a+=4;
        need(a+4<=z);
        int w=word(atlas,a),h=word(atlas,a+2);a+=4;
        need(w>0 && w<=32 && h>0 && h<=16);
        int[] dst=new int[64*32];
        int end=w*h,at=0;
        while(at<end){
            need(a<z);
            int op=atlas[a++]&255;
            if(op>=128 && op<=128+w){at+=op-128;need(at<=end);}
            else{
                need(a+op<=z && at+op<=end);
                for(int k=0;k<op;k++){
                    int pos=at/w*128+at%w*2,c=palette[atlas[a++]&255];
                    dst[pos]=dst[pos+1]=dst[pos+64]=dst[pos+65]=c;at++;
                }
            }
        }
        return dst;
    }
}
