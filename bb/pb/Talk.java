package pb;
import java.io.IOException;
import javax.microedition.lcdui.*;

/** A bounded, read-only dialogue cursor. Branches and gameplay mutations stop the preview. */
final class Talk {
    final FieldData f;
    final int event;
    int pc,start,stop,portrait,style;
    private final byte[][] faces;
    private final MenuArt art;
    boolean scripted;
    private int budget=128;
    private int pos,end,rows;
    private final int[] letters=new int[180],columns=new int[180],lines=new int[180];
    int count,header;
    private Image image,previous;
    private int lastPortrait,previousPortrait=-1;
    Talk(FieldData field,int who,MenuArt glyphs,byte[][] rgm){
        f=field;event=who;pc=f.script(who);art=glyphs;faces=rgm;
    }
    // Reuse the line buffers and the last decoded portrait within a cutscene.
    void page(int address,int kind,int face){
        scripted=true;pc=address;style=kind;portrait=face;
        pos=end=0;budget=128;
    }
    private static boolean cosmetic(int op){
        return op==5 || op==64 || op==22 || op==71 || op==133 || op==9;
    }
    boolean next(MapData palette)throws IOException{
        int line=0,width=0;
        count=0;header=-1;
        while(line<5 && budget>0){
            if(pos>=end){
                int op=f.op(pc);
                if(op!=65535){
                    if(count>0 || scripted)break;
                    if(op>=59 && op<=62){
                        portrait=f.arg(pc,0);style=op;pc++;budget--;continue;
                    }
                    if(cosmetic(op)){pc++;budget--;continue;}
                    if(op==1 && f.op(pc+1)>=0)f.changed[event]=pc+1;
                    return false;
                }
                int id=f.arg(pc++,0);
                budget--;
                pos=f.message(id);end=f.message(id+1);
                if(pos==end)continue;
                if(end-pos>=2 && f.text[end-2]==(byte)0xa1 && f.text[end-1]==0x47){
                    if(count>0){pos=end;pc--;break;}
                    header=line;
                }
            }
            int max=portrait>0?416:544;
            while(pos<end){
                int c=f.text[pos]&255;
                if(c>=128 && pos+1<end)c=c*256+(f.text[pos+1]&255);
                int step=c<128||c==0xa140?16:32;
                if(width+step>max)break;
                pos+=c<256?1:2;
                if(c<32 || c==39||c==34||c==45||c==64)continue;
                if(c==36||c==126){
                    while(pos<end && f.text[pos]>=48 && f.text[pos]<=57)pos++;
                    continue;
                }
                if(count>=letters.length)throw new IOException("Page overflow");
                letters[count]=c;columns[count]=width;lines[count++]=line;width+=step;
            }
            if(width>0){line++;width=0;}
        }
        if(count==0)return false;
        rows=line;
        if(portrait!=lastPortrait){
            Image cached=portrait==previousPortrait?previous:null;
            if(image!=null){previous=image;previousPortrait=lastPortrait;}
            image=cached;lastPortrait=portrait;
            if(image==null && portrait>0 && portrait<faces.length && faces[portrait]!=null){
                byte[] face=faces[portrait];
                image=Actors.picture(palette,face,0,face.length);
            }
        }
        return true;
    }
    // Keep the map visible under speech. Only system messages get a solid frame.
    void paint(Graphics g,int left,int top)throws IOException{
        if(style==62 || style==59){
            int h=Math.max(100,rows*36+56),oy=top+(400-h)/2;
            art.box(g,left+12,oy,616,h,0);
            for(int i=0;i<count;i++)
                art.font.draw(g,letters[i],left+46+columns[i],oy+(h-36*rows)/2+2+36*lines[i],MenuArt.IVORY);
            return;
        }
        boolean above=style==60;
        int x=left+(image!=null && above?172:24);
        int y=top+(above?10:Math.min(220,390-rows*36));
        if(image!=null){
            int ix=above?left+6:left+634-image.getWidth();
            int iy=above?top+4:top+396-image.getHeight();
            g.drawImage(image,ix,iy,Graphics.TOP|Graphics.LEFT);
        }
        int tip=x;
        for(int i=0;i<count;i++){
            int ink=lines[i]==header?0x81ead3:0xfff7dd;
            int xx=x+columns[i],yy=y+36*lines[i];
            tip=xx+art.font.draw(g,letters[i],xx,yy,ink);
        }
        int cy=y+(rows-1)*36+15;
        tip+=8;
        if(tip+22>left+(image!=null&&!above?460:634)){tip=x;cy+=26;}
        if(cy+13>top+399){tip=left+614;cy=top+381;}
        for(int j=0;j<6;j++){
            g.setColor(0x32190d);g.fillRect(tip+2*j-2,cy+2*j-2,26-4*j,6);
        }
        g.setColor(0xffdf68);
        for(int j=0;j<6;j++){
            g.fillRect(tip+2*j,cy+2*j,22-4*j,2);
        }
    }
}
