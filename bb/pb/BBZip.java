package pb;

import java.io.*;
import net.rim.device.api.compress.ZLibInputStream;
import net.rim.device.api.util.CRC32;

/** The inflater must never read the following entry or close the shared ZIP stream. */
final class BBZip extends InputStream {
    private final InputStream in;
    private int remain;
    private BBZip(InputStream in,int length){this.in=in;remain=length;}
    public int read()throws IOException{
        if(remain==0)return -1;
        int v=in.read();if(v<0)throw new EOFException("ZIP read");
        remain--;return v;
    }
    public int read(byte[] b,int off,int n)throws IOException{
        if(n==0)return 0;
        if(remain==0)return -1;
        int k=in.read(b,off,Math.min(n,remain));
        if(k<=0)throw new EOFException("ZIP read");
        remain-=k;return k;
    }
    public void close(){}
    static int checksum(int crc,byte[] b,int length){return CRC32.update(crc,b,0,length);}
    static boolean supported(){
        byte[] sample={49,50,51,52,53,54,55,56,57};
        return ~checksum(-1,sample,9)==0xcbf43926;
    }
    static void extract(InputStream in,Bundle out,int packed,int raw,byte[] block)throws IOException{
        BBZip bound=new BBZip(in,packed);
        InputStream z=new ZLibInputStream(bound,true,8192);
        try{
            while(raw>0){
                int n=z.read(block,0,Math.min(raw,block.length));
                if(n<=0)throw new EOFException("Short deflate");
                out.push(block,n);raw-=n;
            }
            if(z.read()!=-1 || bound.remain!=0)throw new IOException("Deflate length");
        }finally{z.close();}
    }
}
