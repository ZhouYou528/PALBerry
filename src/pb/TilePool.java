package pb;
import java.io.IOException;

/** Share byte-identical GOP frames between maps. IDs live only in the import
 * cache. Each map keeps its own offset table, including the last sentinel. */
final class TilePool {
    private final byte[][] frames=new byte[32768][];
    private int used;
    private char[] slots=new char[65536];
    private TilePack codec=new TilePack();
    // Negative lengths are indexed, positive lengths are whole-bank compressed.
    private final int[] lengths;
    TilePool(int maps){lengths=new int[maps];}

    private int intern(byte[] bank,int start,int end){
        int n=end-start,h=n;
        for(int p=start;p<end;p++)h=h*31+bank[p];
        int slot=(h^(h>>>16))&65535;
        // Bound work even on adversarial inputs. A collision can only cost RAM.
        for(int i=0;i<32;i++){
            int id=slots[slot]-1;
            if(id<0){slots[slot]=(char)(used+1);break;}
            byte[] old=frames[id];
            if(old.length==n){
                int p=0;
                while(p<n && old[p]==bank[start+p])p++;
                if(p==n)return id;
            }
            slot=(slot+1)&65535;
        }
        byte[] frame=new byte[n];
        System.arraycopy(bank,start,frame,0,n);
        frames[used]=frame;
        return used++;
    }
    private boolean indexable(byte[] bank,int count){
        int pos=2*(count+1);
        if(count<1 || count>512 || pos>bank.length || count+used>frames.length)return false;
        for(int i=1;i<=count;i++){
            int end=2*MapData.word(bank,i*2);
            if(i==count && end==0)end=bank.length;
            if(end<=pos || end>bank.length)return false;
            pos=end;
        }
        return pos==bank.length;
    }
    byte[] store(int map,byte[] bank){
        int count=bank.length<4?0:MapData.word(bank,0)-1;
        if(!indexable(bank,count)){
            byte[] packed=codec.pack(bank);
            lengths[map]=packed==bank?0:bank.length;
            return packed;
        }
        int pos=2*(count+1),p=pos;
        byte[] ids=new byte[pos+2*count];
        System.arraycopy(bank,0,ids,0,pos);
        for(int i=1;i<=count;i++){
            int end=i==count?bank.length:2*MapData.word(bank,i*2);
            int id=intern(bank,pos,end);
            ids[p++]=(byte)id;ids[p++]=(byte)(id>>>8);
            pos=end;
        }
        lengths[map]=-bank.length;
        return ids;
    }
    void finish(){
        if(slots==null)return;
        slots=null;
        for(int i=0;i<used;i++)frames[i]=codec.pack(frames[i]);
        codec=null;
    }
    byte[] expand(int map,byte[] ids)throws IOException{
        int size=lengths[map];
        if(size>=0)return TilePack.expand(ids,size);
        byte[] bank=new byte[-size];
        int header=2*MapData.word(ids,0),pos=header,p=header;
        System.arraycopy(ids,0,bank,0,pos);
        while(p<ids.length){
            int end=p+2==ids.length?bank.length:2*MapData.word(ids,p-header+2);
            byte[] frame=frames[MapData.word(ids,p)];
            if(frame.length==end-pos)System.arraycopy(frame,0,bank,pos,frame.length);
            else TilePack.expandInto(frame,bank,pos,end-pos);
            pos=end;p+=2;
        }
        return bank;
    }
}
