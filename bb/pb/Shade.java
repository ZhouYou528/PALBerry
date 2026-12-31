package pb;
import javax.microedition.lcdui.*;

/** A reusable set of small black tiles. No full-size capture on a scene change. */
final class Shade {
    static final int BLACK=8;
    private final Image[] tiles;
    Shade(){this(BLACK);}
    Shade(int levels){tiles=new Image[levels];}
    private int color;
    void draw(Graphics g,int x,int y,int w,int h,int amount){tint(g,x,y,w,h,amount,0);}
    void tint(Graphics g,int x,int y,int w,int h,int amount,int ink){
        ink&=0xffffff;
        if(ink!=color){color=ink;for(int i=0;i<tiles.length;i++)tiles[i]=null;}
        if(amount<=0)return;
        if(amount>=tiles.length){g.setColor(color);g.fillRect(x,y,w,h);return;}
        if(tiles[amount]==null){
            int[] rgb=new int[128*32];
            int argb=((amount*256/tiles.length)<<24)|color;
            for(int i=0;i<rgb.length;i++)rgb[i]=argb;
            tiles[amount]=Image.createRGBImage(rgb,128,32,true);
        }
        int a=g.getClipX(),b=g.getClipY(),c=g.getClipWidth(),d=g.getClipHeight();
        g.clipRect(x,y,w,h);
        for(int j=0;j<h;j+=32)for(int i=0;i<w;i+=128)
            g.drawImage(tiles[amount],x+i,y+j,Graphics.TOP|Graphics.LEFT);
        g.setClip(a,b,c,d);
    }
}
