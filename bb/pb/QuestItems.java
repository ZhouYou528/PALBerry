package pb;

import java.io.*;

/** Script rewards are independent of one-off scenery pickups. Sorted stacks
 * are small enough to copy into a journal without serializing empty IDs. */
final class QuestItems {
    static final int MAX=255;
    final int[] ids=new int[MAX],counts=new int[MAX];
    int size;
    int count(int id){
        for(int i=0;i<size;i++)if(ids[i]==id)return counts[i];
        return 0;
    }
    void change(int id,int delta)throws IOException{
        int n=0;
        while(n<size && ids[n]<id)n++;
        boolean found=n<size && ids[n]==id;
        int value=(found?counts[n]:0)+delta;
        FieldData.check(id>0 && id<=65535 && value>=0 && value<=999 && delta!=0);
        if(value==0){
            size--;
            for(int i=n;i<size;i++){ids[i]=ids[i+1];counts[i]=counts[i+1];}
        }else{
            if(!found){
                FieldData.check(size<MAX);
                for(int i=size;i>n;i--){ids[i]=ids[i-1];counts[i]=counts[i-1];}
                ids[n]=id;size++;
            }
            counts[n]=value;
        }
    }
    void read(DataInputStream in)throws IOException{
        int total=in.readUnsignedByte();
        FieldData.check(total<=MAX);
        for(int i=0;i<total;i++){
            int id=in.readUnsignedShort(),amount=in.readUnsignedShort();
            FieldData.check(count(id)==0);
            change(id,amount);
        }
    }
    void write(DataOutputStream out)throws IOException{
        out.writeByte(size);
        for(int i=0;i<size;i++){out.writeShort(ids[i]);out.writeShort(counts[i]);}
    }
}
