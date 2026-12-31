package pb;
import java.io.IOException;
import javax.microedition.lcdui.*;

/** Play locally supplied DOS graphics at 2x. Only one delta frame is kept. */
final class Opening {
    private final MenuArt art;
    private final byte[] scroll;
    private byte[] upper,lower;
    private int[] normal,mist,blue;
    private final int[] strip=new int[640*16];
    private Image title,sky,hills;
    private Image[] birds;
    private Movie logo;
    private long last;
    private int time,elapsed;
    boolean menu;
    int choice;
    // Relative to the first title cue, not ZIP loading or the logo.
    private static final int RISE=15600,FADE=22450,LENGTH=24500;
    private boolean synced;
    private int waited;
    private Shade veil;
    private static final int[] DX={0,38,68,107,141,176,212,254,305};
    private static final int[] DY={98,119,90,137,115,78,128,103,141};

    private final ChunkCodec codec;
    Opening(GameFiles files,MenuArt ui,Edition edition)throws IOException{
        codec=edition.codec;
        art=ui;
        byte[][] bg=files.parts[Banks.FBP],pal=files.parts[Banks.PAT];
        FieldData.check(bg!=null && bg.length>60 && pal!=null && pal.length>0);
        scroll=page(bg[edition.menuPage]);normal=MapData.colors(pal[0]);
        try{
            FieldData.check(pal.length>1 && files.parts[Banks.MGO].length>73);
            mist=MapData.colors(pal[1]);
            upper=page(bg[38]);lower=page(bg[39]);
            title=frame(codec.decode(files.parts[Banks.MGO][71]),0,mist);
            byte[] data=codec.decode(files.parts[Banks.MGO][73]);
            birds=new Image[8];
            for(int i=0;i<8;i++)birds[i]=frame(data,i,mist);
            // Resolve the two indexed pages once, before opening the audio
            // device. A scrolling frame now costs at most two native blits.
            if(Runtime.getRuntime().freeMemory()>=8388608){
                try{
                    sky=pageImage(upper);hills=pageImage(lower);
                }catch(OutOfMemoryError low){sky=hills=null;}
                catch(RuntimeException unavailable){sky=hills=null;}
            }
        }catch(IOException missing){finish();return;}
        try{
            byte[][] rng=files.parts[Banks.RNG];
            if(rng!=null && rng.length>6 && pal.length>3){
                blue=MapData.colors(pal[3]);logo=new Movie(rng[6],codec);
            }
        }catch(IOException missing){logo=null;}
    }
    private byte[] page(byte[] packed)throws IOException{
        byte[] data=codec.decode(packed);
        FieldData.check(data.length==64000);return data;
    }
    private static Image frame(byte[] data,int i,int[] colors)throws IOException{
        FieldData.check(i*2+4<=data.length && MapData.word(data,0)>=i+2);
        int a=2*MapData.word(data,2*i),z=2*MapData.word(data,2*i+2);
        if(z<=a && i+2==MapData.word(data,0))z=data.length;
        int ptr=MapData.start(data,a,z);
        int[] rgb=MapData.pixels(data,a,z,i==0?80:48,i==0?200:48,true,colors);
        return Image.createRGBImage(rgb,2*MapData.word(data,ptr),2*MapData.word(data,ptr+2),true);
    }
    void finish(){
        menu=true;sky=hills=null;veil=null;logo=null;title=null;birds=null;upper=lower=null;mist=blue=null;
    }
    int music(){return menu?4:logo==null && elapsed<FADE?5:0;}
    // Both intervals are already silent. Prepare, but do not start,
    // the next finite player while the current picture fades.
    int upcoming(){
        if(menu)return 0;
        if(logo!=null)return logoEnd()-time<=480?5:0;
        return elapsed>=LENGTH-600?4:0;
    }
    private int logoEnd(){return logo.frames*55+820;}
    void resume(){last=0;}
    long nextTick(long now){
        return menu?Long.MAX_VALUE:last==0?now:last+(logo!=null?55:65);
    }
    boolean tick(long now,Music player){
        if(menu)return false;
        int step=logo!=null?55:65;
        if(last!=0 && now>=last && now-last<step)return false;
        int delta=last==0?0:(int)Math.min(60000L,Math.max(0L,now-last));
        last=now;
        if(logo==null && !synced){
            // Never block the canvas on MMAPI. Give a slow first start a
            // bounded head start, and skip the wait on mute or failure.
            waited+=delta;
            if(waited<900 && player.pending(5))return false;
            synced=true;
            delta=Math.min(delta,step);
        }
        time+=delta;
        if(logo!=null){
            int end=logoEnd();
            try{logo.advance(1+time/55);}catch(IOException broken){time=end;}
            if(time>=end){logo=null;time=0;}
        }else elapsed=time;
        return true;
    }
    boolean done(){return !menu && elapsed>=LENGTH;}
    private Image pageImage(byte[] pixels){
        Image page=Image.createImage(640,400);
        draw(page.getGraphics(),0,0,pixels,null,0,mist);
        return page;
    }
    // Two 320x200 backgrounds form a continuous vertical panorama.
    private void draw(Graphics g,int x,int y,byte[] a,byte[] b,int row,int[] colors){
        for(int v=0;v<200;v+=8){
            for(int j=0;j<8;j++){
                int r=row+v+j;
                byte[] src=r<200?a:b;
                int p=(r%200)*320,k=j*1280;
                for(int u=0;u<320;u++){
                    int c=colors[src[p++]&255];
                    strip[k]=strip[k+1]=strip[k+640]=strip[k+641]=c;k+=2;
                }
            }
            g.drawRGB(strip,0,640,x,y+v*2,640,16,false);
        }
    }
    Opening(byte[] page,byte[] palette)throws IOException{
        art=null;codec=Yj1Codec.INSTANCE;
        scroll=page(page);normal=MapData.colors(palette);finish();
    }
    void menu(Graphics g,int x,int y,DosFont font,byte[] words,int choice){
            draw(g,x,y,scroll,null,0,normal);
            for(int i=0;i<2;i++){
                int cy=y+172+40*i;
                font.word(g,words,7+i,x+256,cy,i==choice?MenuArt.GOLD:0xe0d4c5);
                if(choice==i)MenuArt.pointer(g,x+228,cy+15);
            }
    }
    void paint(Graphics g,int x,int y,Shade shade,boolean confirm){
        if(menu){
            menu(g,x,y,art.font,art.words,choice);
            if(confirm)art.label(g,"再按空格重新開始",x+192,y+333,MenuArt.GOLD);
        }else if(logo!=null){
            draw(g,x,y,logo.frame,null,0,blue);
            shade.draw(g,x,y,640,400,8-(logoEnd()-time)/65);
        }else{
            int q=Math.min(RISE,elapsed);
            int row=200-200*q/RISE;
            if(sky==null)draw(g,x,y,upper,lower,row,mist);
            else{
                int a=g.getClipX(),b=g.getClipY(),c=g.getClipWidth(),d=g.getClipHeight();
                g.clipRect(x,y,640,400);
                if(row<200)g.drawImage(sky,x,y-2*row,Graphics.TOP|Graphics.LEFT);
                if(row>0)g.drawImage(hills,x,y+400-2*row,Graphics.TOP|Graphics.LEFT);
                g.setClip(a,b,c,d);
            }
            for(int i=0;i<DX.length;i++){
                int bx=321+DX[i]-elapsed/39;
                int by=DY[i]+(200-row)/5-elapsed/380;
                if(bx>-32 && bx<320)
                    g.drawImage(birds[(elapsed/100+i*3)&7],x+bx*2,y+by*2,Graphics.TOP|Graphics.LEFT);
            }
            int reveal=title.getHeight()*q/RISE;
            if(reveal>0){
                g.setClip(x+472,y+12,158,reveal);
                g.drawImage(title,x+480,y+12,Graphics.TOP|Graphics.LEFT);
                g.setClip(x,y,640,400);
            }
            int amount=elapsed>=FADE?(elapsed-FADE)*32/(LENGTH-FADE):32-q*32/RISE;
            if(amount>0){
                if(veil==null)veil=new Shade(32);
                veil.draw(g,x,y,640,400,amount);
            }
        }
    }
}
