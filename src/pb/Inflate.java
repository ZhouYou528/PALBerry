package pb;

import java.io.IOException;
import java.io.InputStream;

/** RFC 1951 raw stream, classic ZIP methods 0 and 8. All buffers are bounded. */
final class Inflate {
    private static final int[] ORDER = {16,17,18,0,8,7,9,6,10,5,11,4,12,3,13,2,14,1,15};
    private static final int[] LENGTH = {3,4,5,6,7,8,9,10,11,13,15,17,19,23,27,31,35,43,51,59,67,83,99,115,131,163,195,227,258};
    private static final int[] EXTRA = {0,0,0,0,0,0,0,0,1,1,1,1,2,2,2,2,3,3,3,3,4,4,4,4,5,5,5,5,0};
    private static final int[] DIST = {1,2,3,4,5,7,9,13,17,25,33,49,65,97,129,193,257,385,513,769,1025,1537,2049,3073,4097,6145,8193,12289,16385,24577};
    private final byte[] in = new byte[8192], ring = new byte[32768];
    private final int[] lens = new int[320];
    private final Tree lit = new Tree(), dist = new Tree();
    private int left, pos, end, bits, nb, count, expected;
    private InputStream source;
    private Bundle out;

    private static void check(boolean ok) throws IOException {
        if (!ok) throw new IOException("Bad deflate stream");
    }
    private int read(int n) throws IOException {
        while (nb < n) {
            if (pos == end) {
                check(left > 0);
                end = source.read(in,0,Math.min(left,in.length));
                check(end > 0);
                pos = 0;
                left -= end;
            }
            bits |= (in[pos++] & 255) << nb;
            nb += 8;
        }
        int v = bits & ((1 << n) - 1);
        bits >>>= n;
        nb -= n;
        return v;
    }

    // Canonical Huffman tree organised by bit length, without pointer allocation.
    private static final class Tree {
        final int[] sizes = new int[16], symbols = new int[288], offset = new int[16];
        // The wire order is least significant bit first. Longer codes and
        // buffer boundaries still use the fully checked bit reader.
        final int[] fast=new int[512];
        void build(int[] lengths, int first, int size, boolean codes) throws IOException {
            int i;
            for (i=0;i<16;i++) sizes[i]=0;
            for (i=0;i<size;i++) sizes[lengths[first+i]]++;
            int free=1, start=0;
            for (i=1;i<16;i++) {
                free=free*2-sizes[i];
                check(free>=0);
                offset[i]=start;
                start+=sizes[i];
            }
            check(free==0 || (!codes && (start==0 || (start==1 && sizes[1]==1))));
            for (i=0;i<size;i++) {
                int len=lengths[first+i];
                if(len!=0) symbols[offset[len]++]=i;
            }
            for(i=0;i<512;i++)fast[i]=0;
            int code=0,k=0;
            for(int len=1;len<=9;len++){
                code<<=1;
                for(int j=0;j<sizes[len];j++,code++){
                    int mirror=0,v=code;
                    for(int r=0;r<len;r++){mirror=(mirror<<1)|(v&1);v>>>=1;}
                    int pair=(symbols[k++]<<4)|len;
                    for(int x=mirror;x<512;x+=1<<len)fast[x]=pair;
                }
            }
        }
    }
    private int symbol(Tree t) throws IOException {
        if(nb<9 && pos+1<end){
            bits|=((in[pos]&255)|((in[pos+1]&255)<<8))<<nb;
            pos+=2;nb+=16;
        }
        if(nb>=9){
            int pair=t.fast[bits&511];
            if(pair!=0){
                int n=pair&15;bits>>>=n;nb-=n;return pair>>>4;
            }
        }
        int index=0, code=0;
        for (int len=1;len<16;len++) {
            code=(code<<1)|read(1);
            int n=t.sizes[len];
            if(code<n) return t.symbols[index+code];
            code-=n;
            index+=n;
        }
        throw new IOException("Invalid Huffman code");
    }
    private void tables(boolean fixed) throws IOException {
        int i;
        if(fixed) {
            for(i=0;i<288;i++) lens[i]=i<144?8:i<256?9:i<280?7:8;
            for(i=288;i<320;i++) lens[i]=5;
            lit.build(lens,0,288,false);
            dist.build(lens,288,32,false);
            return;
        }
        int nl=257+read(5), nd=1+read(5), nc=4+read(4);
        check(nl<=286);
        for(i=0;i<19;i++) lens[ORDER[i]]=i<nc?read(3):0;
        lit.build(lens,0,19,true);
        i=0;
        while (i<nl+nd) {
            int c=symbol(lit);
            if(c<16) lens[i++]=c;
            else {
                check(c!=16 || i!=0);
                int v=c==16?lens[i-1]:0;
                int repeat=c==16?3+read(2):c==17?3+read(3):11+read(7);
                check(i+repeat<=nl+nd);
                while(repeat-->0) lens[i++]=v;
            }
        }
        check(lens[256]!=0);
        lit.build(lens,0,nl,false);
        dist.build(lens,nl,nd,false);
    }
    private void put(int b) throws IOException {
        check(count<expected);
        ring[count++ & 32767]=(byte)b;
        if((count&32767)==0) out.push(ring,32768);
    }
    void decode(InputStream input, Bundle target, int packed, int plain) throws IOException {
        source=input;
        out=target;
        left=packed;
        expected=plain;
        pos=end=bits=nb=count=0;
        boolean last;
        do {
            last=read(1)!=0;
            int type=read(2);
            check(type!=3);
            if(type==0) {
                bits>>>=nb&7;nb-=nb&7;
                int len=read(16);
                check((len^read(16))==65535);
                while(len-->0) put(read(8));
                continue;
            }
            tables(type==1);
            for(;;) {
                int c=symbol(lit);
                if(c==256) break;
                if(c<256) put(c);
                else {
                    int k=c-257;
                    check(k<29);
                    int n=LENGTH[k]+read(EXTRA[k]);
                    int d=symbol(dist);
                    check(d<30);
                    int back=DIST[d]+read(d<4?0:(d>>1)-1);
                    check(back<=count && n<=expected-count);
                    int start=count&32767,src=(count-back)&32767;
                    if(start+n<=32768 && src+n<=32768 && n<=back){
                        System.arraycopy(ring,src,ring,start,n);
                        count+=n;
                        if((count&32767)==0)out.push(ring,32768);
                    }else while(n-->0)put(ring[(count-back)&32767]);
                }
            }
        } while (!last);
        check(count==plain && left==0 && pos==end && nb<8);
        if((count&32767)!=0) out.push(ring,count&32767);
        source=null;
        out=null;
    }
}
