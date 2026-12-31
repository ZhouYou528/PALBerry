package pb;

/** Procedural test pattern. One indexed frame, one static layer, one RGB strip. */
public final class Scene {
    public static final int W=320,H=200;
    private final byte[] sky=new byte[W*H], pixels=new byte[W*H];
    private final int[] colors=new int[256];
    private final int[] ridge=new int[512];
    private final int[] strip=new int[W*2*16];
    private static int mix(int a,int b,int t,int max){
        return 0xff000000|((((a>>16)&255)*(max-t)+((b>>16)&255)*t)/max<<16)
            |((((a>>8)&255)*(max-t)+((b>>8)&255)*t)/max<<8)|(((a&255)*(max-t)+(b&255)*t)/max);
    }
    public Scene(){
        for(int y=0;y<128;y++) colors[y]=y<72?mix(0x10152e,0x5c547c,y,72):mix(0x5c547c,0xff956d,y-72,55);
        for(int y=0;y<72;y++) colors[128+y]=mix(0x365b76,0x09162a,y,71);
        colors[200]=0xff736184; colors[201]=0xff473e62; colors[202]=0xff282945;
        colors[203]=0xff151e33; colors[204]=0xff091525; colors[205]=0xff49627c;
        colors[206]=0xffed9871; colors[207]=0xffffdd96; colors[208]=0xfffff1be;
        colors[209]=0xff74eed7; colors[210]=0xff172740; colors[211]=0xff437387;
        for(int y=0;y<H;y++) for(int x=0;x<W;x++){
            int dx=x-215,dy=y-86;
            int col=y;
            if(dx*dx+dy*dy<=32*32) col=y<86?208:207;
            sky[y*W+x]=(byte)col;
        }
        int seed=19;
        for(int i=0;i<95;i++){
            seed=Kernel.javaRun(seed,2);
            sky[((seed>>>16)&63)*W+((seed&65535)%W)]=(byte)(i%5==0?208:200);
        }
        // Periodic midpoint displacement. The last sample joins the first.
        for(int step=512;step>=2;step>>=1)
            for(int i=0;i<512;i+=step){
                seed=Kernel.javaRun(seed,1);
                int m=(ridge[i]+ridge[(i+step)&511])/2;
                ridge[i+step/2]=m+(((seed>>>24)-126)*(Math.min(step,128)+14)>>9);
            }
    }
    public void render(int tick){render(tick,true);}
    void render(int tick,boolean calibrate){
        System.arraycopy(sky,0,pixels,0,sky.length);
        for(int layer=0;layer<4;layer++){
            int shift=(tick>>(3-layer))+layer*131;
            for(int x=0;x<W;x++){
                int y=98+layer*10+ridge[(x+shift)&511]*(5-layer)/5;
                if(y<32)y=32;
                for(;y<132;y++)pixels[y*W+x]=(byte)(200+layer);
            }
        }
        for(int y=135;y<200;y++){
            int phase=Kernel.javaRun((y+137)*1867,2);
            int d=y-134, len=(phase&15)+2;
            int move=(phase+tick*(1+(d>>4)))&255;
            for(int i=0;i<3;i++){
                int x=(move+i*111)%320;
                for(int j=0;j<len && x+j<320;j++) pixels[y*W+x+j]=(byte)(y<167?205:210);
            }
            if((y&3)!=0){
                int p=215+((Kernel.javaRun(y*73+(tick>>2),2)>>>25)-64)*(10+d)/128;
                int r=1+((phase>>>6)&15);
                for(int x=p-r;x<=p+r;x++)pixels[y*W+x]=(byte)(y<157?207:y<181?206:211);
            }
        }
        // Fast foreground and calibration marks make tearing and clipping visible.
        for(int x=0;x<W;x++){
            int edge=x<160?x:319-x;
            int start=160+edge/2+ridge[(tick*2+x)&511]/3;
            for(int y=start;y<H;y++) pixels[y*W+x]=(byte)204;
        }
        if(!calibrate)return;
        for(int n=0;n<4;n++) for(int i=0;i<7;i++){
            int sx=n%2==0?1:-1, sy=n<2?W:-W;
            int corner=(n%2==0?0:W-1)+(n<2?0:W*(H-1));
            pixels[corner+sx*i]=pixels[corner+sy*i]=(byte)209;
        }
        int x=tick%320;
        for(int y=196;y<200;y++) pixels[y*W+x]=(byte)207;
    }
    public interface Target { void blit(int[] p,int x,int y,int w,int h); }

    // A periodic, synthetic landscape for the scrolling and small-area tests.
    public void panorama(byte[] map) {
        System.arraycopy(sky,0,map,0,sky.length);
        for(int layer=0;layer<4;layer++){
            for(int x=0;x<W;x++){
                int h=ridge[(x*512/W+layer*131)&511];
                int y=99+layer*12+h*(5-layer)/5;
                for(int a=Math.max(32,y);a<136;a++)map[a*W+x]=(byte)(200+layer);
            }
        }
        for(int y=136;y<H;y++){
            int p=Kernel.javaRun(91*y,3);
            for(int i=0;i<5;i++){
                int x=(p&65535)%W;
                int end=Math.min(W,x+3+((p>>>16)&15));
                for(;x<end;x++)map[y*W+x]=(byte)(y<165?205:210);
                p=Kernel.javaRun(p,1);
            }
            int c=215+(((p>>>24)-128)*(y-126))/320;
            int radius=2+((p>>>13)&15);
            if((y&3)!=0)for(int x=c-radius;x<=c+radius;x++)
                map[y*W+x]=(byte)(y<154?207:y<174?206:211);
        }
        // Two tiny beacons, with reflections as fixed tracking marks.
        for(int i=0;i<2;i++){
            int x=i==0?82:271;
            for(int j=0;j<14;j++)map[(136-j)*W+x]=(byte)204;
            for(int j=-2;j<=2;j++)map[124*W+x+j]=(byte)204;
            for(int j=-1;j<=1;j++)for(int y=125;y<129;y++)map[y*W+x+j]=(byte)207;
            for(int y=137;y<151;y+=3)map[y*W+x]=(byte)206;
        }
    }
    public void column(byte[] source,int x,int size,int[] dst) {
        int p=0;
        for(int y=0;y<H;y++){
            int src=y*W+x;
            for(int k=0;k<size;k++){
                int c=colors[source[src+k]&255];
                dst[p++]=c;dst[p++]=c;
            }
            System.arraycopy(dst,p-size*2,dst,p,size*2);
            p+=size*2;
        }
    }
    public void paint(Target screen, int x,int y,int scale) {
        int i=0, width=W*scale;
        int rows=8;
        int[] dst=strip;
        for(int row=0;row<H;row+=rows) {
            int p=0;
            if(scale==1) {
                for(int k=0;k<W*rows;k++) dst[p++]=colors[pixels[i++]&255];
            } else {
                for(int line=0;line<rows;line++){
                    for(int k=0;k<W;k++) {
                        int c=colors[pixels[i++]&255];
                        dst[p++]=c; dst[p++]=c;
                    }
                    System.arraycopy(dst,p-width,dst,p,width);
                    p+=width;
                }
            }
            screen.blit(dst,x,y+row*scale,width,rows*scale);
        }
    }
}
