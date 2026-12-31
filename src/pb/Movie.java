package pb;
import java.io.IOException;

/** One DOS RNG animation. Delta commands address pairs of indexed pixels. */
final class Movie {
    final byte[] frame=new byte[64000];
    interface Source {
        void read(byte[] dest,int offset,int length)throws IOException;
    }
    private final Source source;
    private final byte[] stream;
    final int frames;
    private int pos;
    private final ChunkCodec codec;
    Movie(byte[] chunk)throws IOException{this(chunk,Yj1Codec.INSTANCE);}
    Movie(byte[] chunk,ChunkCodec codec)throws IOException{
        this(chunk,null,chunk==null?0:chunk.length,codec);
    }
    Movie(Source source,int length,ChunkCodec codec)throws IOException{
        this(null,source,length,codec);
    }
    private Movie(byte[] chunk,Source source,int length,ChunkCodec codec)throws IOException{
        this.codec=codec;
        this.source=source;
        need(length>=8);
        if(source!=null){
            chunk=new byte[4];
            source.read(chunk,0,4);
        }
        int size=MapData.integer(chunk,0);
        need(size>=8 && size<=length && (size&3)==0 && size<=4100);
        if(source==null)stream=chunk;
        else{
            stream=new byte[size];
            System.arraycopy(chunk,0,stream,0,4);
            source.read(stream,4,size-4);
        }
        frames=size/4-1;
        int start=size;
        for(int i=1;i<=frames;i++){
            int end=MapData.integer(stream,4*i);
            need(end>=start && end<=length && end-start<=131072);
            start=end;
        }
    }
    private static void need(boolean b)throws IOException{
        if(!b)throw new IOException("Invalid animation");
    }
    int position(){return pos;}
    void advance(int count)throws IOException{
        while(pos<count && pos<frames){
            int a=MapData.integer(stream,4*pos),z=MapData.integer(stream,4*++pos);
            if(z==a)continue;
            byte[] block=new byte[z-a];
            if(source==null)System.arraycopy(stream,a,block,0,block.length);
            else source.read(block,0,block.length);
            delta(codec.decode(block),frame);
        }
    }
    static void delta(byte[] src,byte[] dest)throws IOException{
        int p=0,d=0;
        while(p<src.length){
            int op=src[p++]&255;
            if(op==0||op==19)return;
            int n;
            if(op==3||op==11||op==17){
                need(p<src.length);n=(src[p++]&255)+1;
            }else if(op==4||op==12||op==18){
                need(p+2<=src.length);n=MapData.word(src,p)+1;p+=2;
            }else if(op==2)n=1;
            else if(op>=6 && op<=10)n=op-5;
            else if(op>=13 && op<=16)n=op-11;
            else throw new IOException("Unknown animation command");
            need(d+2*n<=dest.length);
            if(op<=4)d+=n*2;
            else if(op<=12){
                need(p+2*n<=src.length);
                System.arraycopy(src,p,dest,d,n*2);d+=n*2;p+=n*2;
            }else{
                need(p+2<=src.length);
                for(int j=0;j<n;j++){dest[d++]=src[p];dest[d++]=src[p+1];}
                p+=2;
            }
        }
    }
}
