package pb;

import java.io.IOException;
import javax.microedition.lcdui.*;

/** Decode only visible frames. The compressed source lives in the session cache. */
final class Actors {
    private final byte[][] src;
    private final int[] tag=new int[24];
    private final Image[][] frames=new Image[24][];
    private int slot,evict,pixels;
    // Keep the hero resident, but bound other decoded images by pixel area.
    private final int[] area=new int[24];
    private void discard(int i){
        if(frames[i]!=null)for(int n=0;n<frames[i].length;n++)frames[i][n]=null;
        pixels-=area[i];area[i]=0;
    }
    void recolor(){discard(0);tag[0]=0;frames[0]=null;raw[0]=null;release();}
    void release(){
        for(int i=1;i<tag.length;i++){
            discard(i);tag[i]=0;frames[i]=null;raw[i]=null;
        }
    }
    private final byte[][] raw=new byte[24][];
    private final ChunkCodec codec;
    Actors(byte[][] mgo,ChunkCodec c){src=mgo;codec=c;}
    static Image picture(MapData pal,byte[] data,int start,int end)throws IOException{
        int a=MapData.start(data,start,end);
        int w=MapData.word(data,a),h=MapData.word(data,a+2);
        return Image.createRGBImage(pal.pixels(data,start,end,320,200,true),w*2,h*2,true);
    }
    // Preserve DOS indices (including opaque black) for palette effects.
    // A skipped pixel is zero. A painted pixel is its palette index plus one.
    int[] indices(int ref,int frame)throws IOException{
        for(int i=0;i<tag.length;i++)if(tag[i]==ref && raw[i]!=null){
            int n=frames[i].length,k=frame<0?0:frame%n;
            byte[] b=raw[i];
            int a=MapData.word(b,2*k)*2,z=k==n-1?b.length:MapData.word(b,2*k+2)*2;
            int[] keys=new int[256];
            for(int j=0;j<256;j++)keys[j]=j+1;
            return MapData.pixels(b,a,z,320,200,true,keys);
        }
        throw new IOException("Sprite not cached");
    }
    Image image(MapData pal,int ref,int frame)throws IOException{
        if(ref<1||ref>=src.length || src[ref]==null)return null;
        int index=0;
        while(index<tag.length && tag[index]!=ref)index++;
        if(index==tag.length){
            index=ref==2?0:1+(slot++%23);
            discard(index);
            byte[] unpacked=codec.decode(src[ref]);
            int count=MapData.word(unpacked,0)-1;
            if(count<1||count>256||count*2+2>unpacked.length)throw new IOException("Bad actor frames");
            // Several DOS entries have a spare header word after the image
            // offsets. It may point beyond the decoded end of the chunk.
            while(count>1 && 2*MapData.word(unpacked,2*count-2)>=unpacked.length)count--;
            frames[index]=new Image[count];raw[index]=unpacked;tag[index]=ref;
        }
        frame=frame<0?0:frame%frames[index].length;
        if(frames[index][frame]==null){
            byte[] b=raw[index];
            int a=MapData.word(b,frame*2)*2,z=MapData.word(b,frame*2+2)*2;
            if(frame==frames[index].length-1)z=b.length;
            if(index!=0){
                int ptr=MapData.start(b,a,z);
                int size=4*MapData.word(b,ptr)*MapData.word(b,ptr+2);
                if(size<1||size>256000)throw new IOException("Bad sprite size");
                while(pixels+size>262144)discard(1+(evict++%23));
                area[index]+=size;pixels+=size;
            }
            frames[index][frame]=picture(pal,b,a,z);
        }
        return frames[index][frame];
    }
}
