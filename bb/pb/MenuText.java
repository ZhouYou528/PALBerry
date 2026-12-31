package pb;

import java.io.DataInputStream;
import javax.microedition.lcdui.Image;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/** Pre-game text works without system Chinese or access to the game archive. */
final class MenuText {
    private String chars="";
    private byte[] bits;
    private final int[] tile=new int[24*24];
    private final Image[] glyphs=new Image[80];
    private final int[] tags=new int[80],inks=new int[80];
    private int next;
    MenuText(){
        try{
            DataInputStream in=new DataInputStream(getClass().getResourceAsStream("/labels.mask"));
            try{
                String names=in.readUTF();
                bits=new byte[names.length()*144];in.readFully(bits);chars=names;
            }finally{in.close();}
        }catch(Exception unavailable){}
    }
    void release(){
        for(int i=0;i<glyphs.length;i++)glyphs[i]=null;
        next=0;
    }
    // A null graphics target measures exactly the same runs as the painter.
    int run(Graphics g,Font f,String s,int x,int y,int color){
        int origin=x,from=0;
        if(g!=null)g.setColor(color);
        for(int i=0;i<=s.length();i++){
            int index=i==s.length()?-1:s.charAt(i)<128?-1:chars.indexOf(s.charAt(i));
            if(index<0 && i<s.length())continue;
            if(i>from){
                if(g!=null)g.drawSubstring(s,from,i-from,x,y,Graphics.LEFT|Graphics.TOP);
                x+=f.substringWidth(s,from,i-from);
            }
            if(index>=0){
                if(g!=null){
                    int slot=0;
                    while(slot<glyphs.length && (glyphs[slot]==null || tags[slot]!=index || inks[slot]!=color))slot++;
                    if(slot==glyphs.length){
                        slot=next;next=(next+1)%glyphs.length;
                        int pos=index*144;
                        for(int j=0;j<tile.length;j+=4){
                            int b=bits[pos++]&255;
                            for(int k=0;k<4;k++,b<<=2)tile[j+k]=color|(((b>>6)&3)*85<<24);
                        }
                        glyphs[slot]=Image.createRGBImage(tile,24,24,true);
                        tags[slot]=index;inks[slot]=color;
                    }
                    g.drawImage(glyphs[slot],x,y+(f.getHeight()-24)/2,Graphics.LEFT|Graphics.TOP);
                }
                x+=24;
            }
            from=i+1;
        }
        return x-origin;
    }
}
