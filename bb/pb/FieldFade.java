package pb;
import java.io.IOException;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/** Resolve the underlay once at the actor's depth. Only the affected
 * rectangle is retained. No framebuffer readback or allocation per tick. */
final class FieldFade {
    private final int[] pixels,pairs;
    private final int w,h,origin;
    private final MapData pal;
    FieldFade(Journey g,Image sprite,int ref,int pose,int actor,int dx,int dy)throws IOException{
        w=sprite.getWidth();h=sprite.getHeight();pal=g.map.data;
        // Absolute DOS framebuffer position, including the row phase.
        origin=(((-dy/2)*320-dx/2)%6+6)%6;
        pairs=g.actors.indices(ref,pose);
        Image base=Image.createImage(w,h);
        g.base(base.getGraphics(),dx,dy,actor);
        pixels=new int[w*h];
        base.getRGB(pixels,0,w,0,0,w,h);
        int last=0,back=-1;
        for(int i=0;i<pairs.length;i++){
            if(pairs[i]==0)continue;
            if(back<0 || pixels[i]!=last){
                last=pixels[i];back=index(last);
            }
            pairs[i]=(pairs[i]<<8)|back;
        }
    }
    // The device can round a palette color on a lower-depth LCD.
    private int index(int color){
        int nearest=0,score=0x7fffffff;
        for(int i=0;i<256;i++){
            int rgb=pal.color(i);
            if(rgb==color)return i;
            int r=((rgb>>16)&255)-((color>>16)&255);
            int g=((rgb>>8)&255)-((color>>8)&255);
            int b=(rgb&255)-(color&255);
            int d=r*r+g*g+b*b;
            if(d<score){nearest=i;score=d;}
        }
        return nearest;
    }
    void draw(Graphics canvas,int x,int y,int step){
        int p=0;
        for(int j=0;j<h;j++){
            int lane=(origin+2*(j>>1))%6;
            for(int i=0;i<w;i++,p++){
                int code=pairs[p];
                if(code!=0)pixels[p]=pal.color(DuelSurface.blend((code>>8)-1,code&255,lane,step));
                if((i&1)!=0 && ++lane==6)lane=0;
            }
        }
        canvas.drawRGB(pixels,0,w,x,y,w,h,false);
    }
}
