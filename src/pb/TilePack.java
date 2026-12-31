package pb;
import java.io.IOException;

/** Lossless, private RAM representation of GOP chunks. The file format is
 * unchanged. Each map is independent, so a transition decodes just its own
 * tile bank. Runs use a 16-bit distance and two four-bit lengths. */
final class TilePack {
    private final int[] table=new int[16384];
    private byte[] work=new byte[65536];
    private int extra(int n,int p){
        while(n>=255){work[p++]=(byte)255;n-=255;}
        work[p++]=(byte)n;return p;
    }
    private int sequence(byte[] data,int start,int n,int match,int distance,int p){
        work[p++]=(byte)((Math.min(15,n)<<4)|Math.min(15,match));
        if(n>=15)p=extra(n-15,p);
        System.arraycopy(data,start,work,p,n);p+=n;
        if(distance!=0){
            work[p++]=(byte)distance;work[p++]=(byte)(distance>>>8);
            if(match>=15)p=extra(match-15,p);
        }
        return p;
    }
    byte[] pack(byte[] data){
        int size=data.length;
        if(size<64)return data;
        if(work.length<size+size/255+32)work=new byte[size+size/255+32];
        // Entries left by previous chunks are safe. Every candidate is checked
        // against the current buffer before emitting a back reference.
        int pos=1,base=0,p=0;
        while(pos+4<=size){
            int w=(data[pos]&255)|((data[pos+1]&255)<<8)|((data[pos+2]&255)<<16)|(data[pos+3]<<24);
            int hash=(w*0x9e3779b1)>>>18;
            int old=table[hash];table[hash]=pos;
            int d=pos-old;
            if(d<=0 || d>65535 || data[old]!=data[pos] || data[old+1]!=data[pos+1] ||
                data[old+2]!=data[pos+2] || data[old+3]!=data[pos+3]){pos++;continue;}
            int start=pos;
            pos+=4;
            while(pos<size && data[pos]==data[pos-d])pos++;
            p=sequence(data,base,start-base,pos-start-4,d,p);
            if(p>=size-16)return data;
            base=pos;
        }
        if(base<size)p=sequence(data,base,size-base,0,0,p);
        if(p>=size-16)return data;
        byte[] out=new byte[p];System.arraycopy(work,0,out,0,p);return out;
    }
    static byte[] expand(byte[] packed,int size)throws IOException{
        if(size==0)return packed;
        if(size<0 || size>524288)throw new IOException("Tile size");
        byte[] data=new byte[size];
        expandInto(packed,data,0,size);
        return data;
    }
    // Distances are relative to the start of this frame, never the preceding frame.
    static void expandInto(byte[] packed,byte[] data,int offset,int size)throws IOException{
        if(offset<0 || size<0 || size>data.length-offset)throw new IOException("Tile span");
        int p=0,pos=0;
        while(p<packed.length){
            int token=packed[p++]&255,n=token>>>4;
            if(n==15){
                int b;
                do{if(p>=packed.length)throw new IOException("Tile run");b=packed[p++]&255;n+=b;}while(b==255);
            }
            if(n>packed.length-p || n>size-pos)throw new IOException("Tile bytes");
            System.arraycopy(packed,p,data,offset+pos,n);p+=n;pos+=n;
            if(p==packed.length)break;
            if(packed.length-p<2)throw new IOException("Tile distance");
            int d=(packed[p]&255)+((packed[p+1]&255)<<8);p+=2;
            n=(token&15)+4;
            if(n==19){
                int b;
                do{if(p>=packed.length)throw new IOException("Tile length");b=packed[p++]&255;n+=b;}while(b==255);
            }
            if(d==0 || d>pos || n>size-pos)throw new IOException("Tile match");
            for(int j=0;j<n;j++){data[offset+pos]=data[offset+pos-d];pos++;}
        }
        if(pos!=size)throw new IOException("Tile count");
    }
}
