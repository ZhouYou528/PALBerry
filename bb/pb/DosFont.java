package pb;
import java.io.IOException;
import javax.microedition.lcdui.*;

/** WOR16 font, rendered at integer 2x with a one-pixel logical shadow. */
final class DosFont {
    private final short[] glyph=new short[32768];
    private final byte[] bits;
    private final int[] line=new int[34*32];
    private final Image[] cached=new Image[64];
    private final int[] tags=new int[64],inks=new int[64];
    private int clock;
    DosFont(byte[] names,byte[] pixels)throws IOException{
        if(names.length<2 || (names.length&1)!=0 || pixels.length<1666+15*names.length)
            throw new IOException("Invalid WOR16 font");
        for(int i=0;i<names.length;i+=2)
            glyph[(names[i]&127)*256+(names[i+1]&255)]=(short)(1+i/2);
        bits=pixels;
    }
    // Battle text is composited in the same palette as the DOS sprites.
    void indexed(byte[] out,byte[] words,int id,int x,int y,int ink,boolean shadow){
        for(int i=id*10;i+1<words.length && i<id*10+10 && x<=303;i+=2,x+=16){
            int high=words[i]&255;
            if(high<128)break;
            int idx=glyph[(high&127)*256+(words[i+1]&255)]-1;
            if(idx<0)continue;
            for(int pass=shadow?0:1;pass<=1;pass++){
                int pos=1666+idx*30;
                for(int row=0;row<15;row++){
                    int mask=(bits[pos++]&255)*256+(bits[pos++]&255);
                    int at=(row+y)*320+x;
                    for(int col=0;col<16;col++)if((mask&(32768>>col))!=0){
                        int k=at+col;
                        if(pass==0){out[k+1]=0;out[k+320]=0;out[k+321]=0;}
                        else out[k]=(byte)ink;
                    }
                }
            }
        }
    }
    void release(){for(int i=0;i<cached.length;i++)cached[i]=null;}
    int draw(Graphics g,int code,int x,int y,int color){
        if(code==0xa140||code==32)return 16;
        if(code<128){
            if(code>=33){g.setColor(color);g.drawChar((char)code,x,y+2,Graphics.TOP|Graphics.LEFT);}
            return 16;
        }
        int index=glyph[code&32767]-1;
        if(index<0){g.setColor(color);g.drawRect(x+4,y+4,20,21);return 32;}
        int entry=0;
        while(entry<cached.length && (tags[entry]!=code || inks[entry]!=color || cached[entry]==null))entry++;
        if(entry==cached.length){
            entry=(clock++)&63;
            int ptr=1666+index*30;
            for(int j=0;j<line.length;j++)line[j]=0;
            for(int row=0;row<15;row++){
                int mask=(bits[ptr++]&255)*256+(bits[ptr++]&255);
                for(int j=0;j<16;j++)if((mask&(32768>>j))!=0){
                    int pos=row*68+j*2;
                    line[pos]=line[pos+1]=line[pos+34]=line[pos+35]=color|0xff000000;
                    pos+=70;
                    line[pos]=line[pos+1]=line[pos+34]=line[pos+35]=0xff190e09;
                }
            }
            cached[entry]=Image.createRGBImage(line,34,32,true);
            tags[entry]=code;inks[entry]=color;
        }
        g.drawImage(cached[entry],x,y,Graphics.TOP|Graphics.LEFT);
        return 32;
    }
    void label(Graphics g,String s,int x,int y,int ink){
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            int j=c<128?-1:BuildInfo.HAN.indexOf(c);
            if(j>=0)x+=draw(g,BuildInfo.BIG.charAt(j),x,y,ink);
            else{
                int ty=y+(30-g.getFont().getHeight())/2;
                g.setColor(0x1b0b03);g.drawChar(c,x+2,ty+2,Graphics.LEFT|Graphics.TOP);
                g.setColor(ink);g.drawChar(c,x,ty,Graphics.LEFT|Graphics.TOP);
                x+=g.getFont().charWidth(c);
            }
        }
    }
    void word(Graphics g,byte[] words,int id,int x,int y,int ink){
        for(int pos=id*10;pos<id*10+10 && pos<words.length;){
            int c=words[pos++]&255;
            if(c<33)break;
            if(c>=128 && pos<words.length)c=c*256+(words[pos++]&255);
            x+=draw(g,c,x,y,ink);
        }
    }
}
