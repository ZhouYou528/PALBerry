package pb;

import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;

/** All test methods use the same 640x400 viewport, leaving the legend outside it. */
final class RenderLab {
    static final int CACHE=0,STREAM=1,PLUS8=2,PLUS24=3,FAST=4,SPLIT=5;
    static final String[] LABEL={"Cache","Stream","Plus8","Plus24","Fast","Split"};
    static final int W=640, H=400;
    private static final int TL=Graphics.TOP|Graphics.LEFT;
    private final Scene scene;
    private final Graphics out;
    private final int left,top,screenW,screenH;
    private Image background;
    private Terrain terrain;
    private Lanterns sprites;
    private byte[] map;
    int x,y,width,height;
    long prepareEnd,paintEnd;
    int calls,refills;
    RenderLab(Scene s,Graphics out,int w,int h){
        scene=s; this.out=out; screenW=w; screenH=h;
        left=(w-W)/2;top=(h-H)/2;
    }
    private Image fixed(){
        Image image=Image.createImage(W,H);
        Graphics g=image.getGraphics();
        int[] rgb=new int[32*400];
        for(int i=0;i<320;i+=16){
            scene.column(map,i,16,rgb);
            g.drawRGB(rgb,0,32,i*2,0,32,H,false);
        }
        return image;
    }
    void prepare(){
        if(map==null){map=new byte[320*200];scene.panorama(map);}
        if(terrain==null)try{terrain=new Terrain(scene,map);}
            catch(OutOfMemoryError e){terrain=null;}catch(RuntimeException e){terrain=null;}
        if(sprites==null)try{sprites=new Lanterns();}
            catch(OutOfMemoryError e){sprites=null;}catch(RuntimeException e){sprites=null;}
        if(background==null)try{background=fixed();}
            catch(OutOfMemoryError e){background=null;}catch(RuntimeException e){background=null;}
        reset();
    }
    boolean supported(int mode){
        if(mode==CACHE)return background!=null;
        return terrain!=null && (mode==STREAM||sprites!=null);
    }
    void reset(){if(terrain!=null)terrain.clear();}
    private static int wave(int t,int half){
        int n=t%(half*2);
        return n<=half?n:2*half-n;
    }
    void draw(int mode,int tick){
        int offset=tick*(mode>=FAST?8:2);
        int px=44+wave(tick*2,230);
        int py=144+wave(tick/2,29);
        drawAt(mode,tick,offset,px,py,mode<PLUS8?0:mode==PLUS8?8:24);
    }
    void drawAt(int mode,int tick,int offset,int px,int py,int count){
        x=left;y=top;width=W;height=H;
        refills=mode==CACHE?0:terrain.move(offset,mode==SPLIT?8:16);
        prepareEnd=System.currentTimeMillis();
        out.setClip(x,y,width,height);
        try{
            if(mode==CACHE){
                int dx=offset%320;
                out.drawImage(background,left-dx*2,top,TL);
                calls=1;
                if(dx!=0){out.drawImage(background,left+W-dx*2,top,TL);calls++;}
            }else calls=terrain.paint(out,left,top,offset);
            if(count>0)sprites.paint(out,left,top,tick,offset,count);
            boat(left+2*px,top+2*py,tick);
        }finally{out.setClip(0,0,screenW,screenH);}
        paintEnd=System.currentTimeMillis();
    }
    // Original 34x24 logical pixel calibration sprite. Every paint stays inside
    // the bounding box, including the wake, bob, mast pennant and reflection.
    static final int BOAT_W=68, BOAT_H=48;
    private void box(int x,int y,int w,int h,int color){
        out.setColor(color); out.fillRect(x,y,w,h);
    }
    private void boat(int x,int y,int tick){
        int sway=(tick>>2)&1;
        y+=sway*2;
        int ink=0x101930;
        box(x+8,y+42,48,2,0x437387);
        box(x+22,y+44,24,2,0x27495e);
        box(x+2,y+38,62,2,0xffdca3);
        box(x+4*sway,y+40,12,2,0xffecbc);
        box(x+30,y,2,36,ink);
        box(x+20,y+2,10,4,0xd85946);
        box(x+18,y+2*sway+2,4,2,0xff9962);
        // Warm square sail and a smaller triangular jib.
        for(int i=0;i<12;i++){
            int k=i<6?i:12-i;
            box(x+14-k,y+8+2*i,16+k,2,i%4==3?0xcc6744:0xffad61);
            if(i>=2)box(x+34,y+8+2*i,2*i-2,2,i%4==3?0xe4a46e:0xffefb3);
        }
        box(x+4,y+32,58,4,ink);
        box(x+8,y+36,50,2,ink);
        box(x+14,y+38,40,2,ink);
        box(x+6,y+32,50,2,0x935248);
        box(x+58,y+30,6,2,ink);
        box(x+46,y+34,4,2,0xffdd88);
    }
}
