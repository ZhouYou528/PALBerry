package pb;
import java.io.IOException;

/** DOS YJ_1 block codec. No knowledge of maps, rendering or filenames. */
final class Yj1Codec implements ChunkCodec {
    static final Yj1Codec INSTANCE=new Yj1Codec();
    private static int word(byte[] b,int i){return MapData.word(b,i);}
    private static int integer(byte[] b,int i){return MapData.integer(b,i);}
    private static void need(boolean b)throws IOException{if(!b)throw new IOException("Bad YJ1 block");}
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
    public byte[] decode(byte[] b)throws IOException{
        need(b!=null && b.length>=16 && integer(b,0)==0x315f4a59);
        int lengthOut=integer(b,4);
        need(lengthOut>=4 && lengthOut<=131072);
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
        byte[] out=new byte[lengthOut];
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
}
