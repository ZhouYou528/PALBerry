package pb;
import java.io.*;
import javax.microedition.lcdui.Graphics;
import javax.microedition.rms.RecordStore;

/** Optional, disposable cache of the menu background and just its two labels.
 * Never holds maps, scripts, sound, or saved game state. No FileConnections. */
final class BootMenu {
    private static final String STORE="PBTitle1";
    private final byte[] words;
    private final DosFont font;
    private final Opening background;
    boolean shortcut;
    int choice,action;
    private BootMenu(byte[] data,int key)throws IOException{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(data));
        in.readInt();
        if(in.readInt()!=key)throw new IOException("New ZIP");
        int length=in.readUnsignedShort();
        if(length<16 || length>48000)throw new IOException("Title size");
        byte[] page=new byte[length],palette=new byte[768];
        in.readFully(page);in.readFully(palette);
        words=new byte[90];in.readFully(words,70,20);
        int n=in.readUnsignedByte();
        if(n<1 || n>10)throw new IOException("Font size");
        byte[] names=new byte[2*n],pixels=new byte[1666+30*n];
        in.readFully(names);in.readFully(pixels,1666,n*30);
        if(in.available()!=0)throw new IOException("Title length");
        font=new DosFont(names,pixels);
        background=new Opening(page,palette);
    }
    static BootMenu load(int key){
        RecordStore r=null;
        try{
            r=RecordStore.openRecordStore(STORE,false);
            if(r.getRecordSize(1)>50000)return null;
            byte[] bytes=r.getRecord(1);
            int sum=MapData.integer(bytes,0);
            bytes[0]=bytes[1]=bytes[2]=bytes[3]=0;
            if(Bundle.checksum(bytes)!=sum)return null;
            return new BootMenu(bytes,key);
        }catch(Exception invalid){return null;}
        catch(OutOfMemoryError low){return null;}
        finally{if(r!=null)try{r.closeRecordStore();}catch(Exception ignored){}}
    }
    static void store(GameFiles files){
        RecordStore r=null;
        try{
            byte[][][] a=files.parts;
            byte[] page=a[Banks.FBP][files.edition.menuPage],words=a[Banks.WORDS][0],names=a[Banks.FONT_NAMES][0],pixels=a[Banks.FONT_BITS][0];
            if(page==null || page.length>48000)return;
            byte[] labels=new byte[20],glyphs=new byte[300];int n=0;
            for(int w=7;w<=8;w++)for(int j=w*10;j<w*10+10;){
                int c=words[j++]&255;
                if(c<33)break;
                if(c<128)continue;
                if(j==w*10+10)return;
                int d=words[j++]&255;
                for(int k=0;k<names.length;k+=2)if((names[k]&255)==c && (names[k+1]&255)==d){
                    labels[2*n]=(byte)c;labels[2*n+1]=(byte)d;
                    System.arraycopy(pixels,1666+15*k,glyphs,30*n,30);n++;break;
                }
            }
            if(n==0)return;
            ByteArrayOutputStream bytes=new ByteArrayOutputStream(page.length+1200);
            DataOutputStream out=new DataOutputStream(bytes);
            out.writeInt(0);out.writeInt(files.key);out.writeShort(page.length);out.write(page);
            out.write(a[Banks.PAT][0],0,768);out.write(words,70,20);out.writeByte(n);
            out.write(labels,0,2*n);out.write(glyphs,0,30*n);out.flush();
            byte[] b=bytes.toByteArray();int crc=Bundle.checksum(b);
            for(int i=0;i<4;i++)b[i]=(byte)(crc>>>(8*i));
            r=RecordStore.openRecordStore(STORE,true);
            if(r.getNumRecords()==0)r.addRecord(b,0,b.length);
            else r.setRecord(1,b,0,b.length);
        }catch(Exception ignored){}
        catch(OutOfMemoryError low){}
        finally{if(r!=null)try{r.closeRecordStore();}catch(Exception ignored){}}
    }
    void paint(Bench screen,Graphics g,int x,int y,int pct){
        g.setColor(0);g.fillRect(x,y-40,640,480);
        if(!shortcut){
            String progress="正在读取游戏资源  "+pct+"%";
            screen.text(progress,x+320-screen.width(progress)/2,y+160,0xffe6af);
            g.setColor(0x46352a);g.fillRect(x+120,y+202,400,4);
            g.setColor(0xe2b875);g.fillRect(x+120,y+202,4*pct,4);
            String skip="空格  跳过开场";
            screen.text(skip,x+320-screen.width(skip)/2,y+222,0xe2b875);
            return;
        }
        background.menu(g,x,y,font,words,choice);
        g.setColor(0x46352a);g.fillRect(x+16,y+10,608,3);
        g.setColor(0xe2b875);g.fillRect(x+16,y+10,608*pct/100,3);
        screen.text(action==0?"W / S  选择     空格  确认":"加载中  "+pct+"%    X  取消选择",x+18,y+15,0xffe6af);
    }
}
