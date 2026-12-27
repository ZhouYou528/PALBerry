package pb;
import javax.microedition.lcdui.Image;
import javax.microedition.lcdui.Graphics;

public final class PixelTest{
    static final int w=640,h=480;
    private static void compare(Image a, Image b, int[] p, int[] q, int mode, int frame){
        a.getRGB(p,0,w,0,0,w,h);
        b.getRGB(q,0,w,0,0,w,h);
        for(int i=0;i<p.length;i++)if(p[i]!=q[i])
            throw new AssertionError("mode "+mode+" frame "+frame+" x="+i%w+" y="+i/w+" "+p[i]+" vs "+q[i]);
    }
    public static void run(){
        Image a=Image.createImage(w,h), b=Image.createImage(w,h);
        int[] p=new int[w*h], q=new int[w*h];
        RenderLab one=new RenderLab(new Scene(),a.getGraphics(),w,h);
        RenderLab two=new RenderLab(new Scene(),b.getGraphics(),w,h);
        one.prepare();two.prepare();
        for(int mode=1;mode<6;mode++){
            if(!one.supported(0)||!two.supported(mode))throw new AssertionError("unavailable");
            one.reset();two.reset();
            int extra=mode==1?0:mode==2?8:24;
            for(int i=0;i<110;i++){
                int offset=i<60?i*8:1700-(i-60)*23;
                if(i==34)two.reset();
                one.drawAt(0,i,offset,107,150,extra);
                two.drawAt(mode,i,offset,107,150,extra);
                compare(a,b,p,q,mode,i);
            }
            System.out.println("OK  "+RenderLab.LABEL[mode]+" 110 frames identical to full cache, wrap, reverse, jumps and reset");
        }
        one.reset();two.reset();
        int bulky=0,fine=0;
        for(int i=0;i<101;i++){
            one.draw(4,i);two.draw(5,i);
            if(i>0){bulky+=one.refills;fine+=two.refills;}
            compare(a,b,p,q,4,i);
        }
        if(bulky!=50||fine!=100)throw new AssertionError("refill counts "+bulky+"/"+fine);
        System.out.println("OK  Fast vs Split identical pixels on 101 frames, 50 vs 100 incremental columns");
        one.drawAt(1,38,256,80,137,0);two.drawAt(1,38,256,80,137,24);
        a.getRGB(p,0,w,0,0,w,h);b.getRGB(q,0,w,0,0,w,h);
        int changes=0;
        for(int i=0;i<p.length;i++)if(p[i]!=q[i]){
            if(i/w<40 || i/w>=440)throw new AssertionError("sprite beyond viewport");
            changes++;
        }
        if(changes<200)throw new AssertionError("invisible sprites");
        System.out.println("OK  transparent sprites visible and confined to the viewport");
    }
}
