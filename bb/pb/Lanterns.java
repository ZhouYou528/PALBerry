package pb;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/** Four cached transparent sprite frames. No new objects in the draw loop. */
final class Lanterns {
    private static final String[] SHAPE={
        "     kkkk     ",
        "    kggggk    ",
        "   orrrrrro   ",
        "  orpaayaprr  ",
        "  orpayyaprr  ",
        "  orpywwyprr  ",
        "  orpywwyprr  ",
        "  orpayyaprr  ",
        "  orpaayaprr  ",
        "   orrrrrro   ",
        "    kggggk    ",
        "     kkkk     ",
        "      rr      ",
        "      or      ",
        "      r       ",
        "      g       "};
    private final Image[] frames=new Image[4];
    Lanterns(){
        int[] pal={0xff451e32,0xffef9a45,0xff9d3438,0xffcf4240,0xffef623e,0xffff9d46,0xffffcb58,0xffffefa7};
        for(int n=0;n<4;n++){
            int scale=1+(n>>1);
            int w=14*scale,h=16*scale;
            int[] pix=new int[w*h];
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                int sy=y/scale,sx=x/scale;
                if(sy>=14 && (n&1)==1)sx=Math.max(0,sx-1);
                int color="kgorpayw".indexOf(SHAPE[sy].charAt(sx));
                if(color>=0)pix[y*w+x]=pal[color==7&&(n&1)==1?6:color];
            }
            frames[n]=Image.createRGBImage(pix,w,h,true);
        }
    }
    void paint(Graphics g,int x,int y,int tick,int offset,int count){
        for(int i=0;i<count;i++){
            boolean near=i%3==1;
            int span=near?674:660;
            int drift=((offset*(near?2:1)+tick*(1+(i&1)))%span);
            int sx=(i*239+130+span-drift)%span-30;
            int sy=251-(i*83+tick*(1+i%3)/3)%294;
            int pose=((tick+i*5)/6)&1;
            g.drawImage(frames[(near?2:0)+pose],x+sx,y+sy,Graphics.TOP|Graphics.LEFT);
        }
    }
}
