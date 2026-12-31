package pb;
import java.io.IOException;
import javax.microedition.lcdui.*;

/** Deadline-driven screen commands. Allocation of a frame buffer is confined
 * to scripts that actually display a movie, scroll, wave or capture a scene. */
final class Cutscene {
    private final Journey g;
    private final Story host;
    private Movie movie;
    private byte[] picture,previous;
    private int[] strip;
    private Image backup,waveFrame;
    private boolean restored;
    private int rng,first,last,frame,step,sprite,phase,duration,ink,opacity;
    private int wave,change,shake,amplitude;
    int dissolving;
    private FieldFade local;
    private long deadline;
    int mode,cameraX,cameraY;
    Cutscene(Story s){host=s;g=s.game;}
    boolean busy(){return mode!=0;}
    long next(){return deadline;}
    void clear(){
        cameraX=cameraY=mode=opacity=sprite=wave=change=shake=phase=dissolving=0;restored=false;
        local=null;backup=waveFrame=null;picture=previous=null;movie=null;strip=null;
    }
    void reset(){clear();rng=cameraX=cameraY=0;}
    int shakeX(){return shake<=0?0:((shake&1)==0?amplitude:-amplitude);}
    void pulse(){if(shake>0)shake--;wave=Math.max(0,Math.min(64,wave+change));phase++;}
    private byte[] chunk(int bank,int n)throws IOException{
        byte[][] entries=g.files.parts[bank];
        FieldData.check(entries!=null && n>=0 && n<entries.length && entries[n]!=null);
        return entries[n];
    }
    private byte[] page(int n)throws IOException{
        byte[] d=g.edition.codec.decode(chunk(Banks.FBP,n));
        FieldData.check(d.length==64000);return d;
    }
    private void capture()throws IOException{
        // A completed wave leaves a full-resolution mutable image. Reuse
        // that surface for the next screen save, especially on small heaps.
        if(backup==null && waveFrame!=null && wave==0){
            backup=waveFrame;waveFrame=null;
        }
        if(backup==null){
            try{backup=Image.createImage(640,400);}
            catch(OutOfMemoryError low){return;}
        }
        Graphics canvas=backup.getGraphics();
        g.base(canvas,0,0);draw(canvas,0,0);
    }
    void palette()throws IOException{
        int[] d=host.party.data;
        g.map.data.palette(chunk(Banks.PAT,d[Party.PALETTE]),d[Party.NIGHT]!=0);
        g.invalidateColors();
    }
    private void fade(int op,int color,int count,boolean in,long now){
        mode=op;duration=Math.min(24,Math.max(3,count));step=in?-1:1;
        ink=color;opacity=in?8:0;frame=0;deadline=now+30;
    }
    void arrive(long now){
        picture=previous=null;sprite=0;restored=false;
        fade(0x51,0,4,true,now);
    }
    void execute(int op,ScriptVm v,boolean fast,long now)throws IOException{
        int a=v.a,b=v.b,c=v.c;int[] d=host.party.data;
        restored=false;
        switch(op){
        case 0x35:shake=a;amplitude=b==0?4:Math.min(24,b);break;
        case 0x36:rng=a;movie=null;break;
        case 0x37:
            if(fast || g.files.parts[Banks.RNG]==null)break;
            if(movie==null || a<frame)movie=g.files.animation(rng);
            mode=op;first=Math.min(a,movie.frames);frame=movie.position();
            last=b==0?movie.frames:Math.min(movie.frames,b+1);
            step=Math.max(16,800/(c==0?16:c));deadline=now;
            break;
        case 0x47:if(!fast && g.music!=null)g.music.effect(a);break;
        case 0x4f:case 0x50:case 0x51:case 0x73:case 0x93:case 0x9b:case 0x8c:
            if(op==0x73 || op==0x9b){picture=previous=null;sprite=0;}
            if(fast)break;
            // The hammer script has already hidden its target and played
            // the impact. Only its sprite changes between these two scenes.
            int actor=host.world.owner;
            if(op==0x73 && host.world.statue(actor) && g.f.state[actor]==0){
                local=null;dissolving=actor;mode=op;frame=0;duration=DuelSurface.DEFEAT_TICKS;opacity=0;
                deadline=now+DuelSurface.DEFEAT_MS;break;
            }
            int color=op==0x4f?0x960000:op==0x8c?g.map.data.color(a&255):0;
            boolean in=op==0x51 || op==0x73 || op==0x9b || (op==0x93 && (short)a>0) || (op==0x8c && c!=0);
            int speed=op==0x8c?b:Math.abs((short)a);
            fade(op,color,speed==0?4:speed*2,in,now);break;
        case 0x53:case 0x54:case 0x80:case 0x8b:
            if(op==0x8b)d[Party.PALETTE]=a;
            else d[Party.NIGHT]=op==0x80?1-d[Party.NIGHT]:op==0x54?1:0;
            palette();break;
        case 0x71:wave=Math.min(a,64);change=(short)b;break;
        case 0x77:
            if(!fast && g.music!=null)g.music.fadeOut(a==0?2000:Math.min(10,a)*3000);
            g.fieldMusic=0;break;
        case 0xa3:g.fieldMusic=b;break;
        case 0x76:case 0xa4:case 0xa5:case 0x96:
            if(fast || g.files.parts[Banks.FBP]==null)break;
            // On smaller heaps do not retain the 768x464 field, map tiles
            // and character images behind an opaque full-screen picture.
            // Backup and wave images belong to the script and remain intact.
            if(!g.files.resident && a!=65535 && wave==0)g.releaseField(false);
            if(op==0x76)sprite=0;
            if(op==0xa5 && b!=65535)sprite=b;
            previous=op==0x96 || (op==0xa4 && a==68)?page(69):picture;
            picture=a==65535?null:page(op==0x96?68:a);
            if(op==0xa4 || op==0x96){
                mode=op;frame=0;duration=op==0x96?200:50;
                step=Math.max(24,Math.min(100,c*3));deadline=now+step;
            }else if((op==0x76?b:c)!=0)fade(op,0,op==0x76?b:c,true,now);
            break;
        case 0xa6:if(!fast)capture();break;
        case 0x8e:
            restored=backup!=null && !fast;
            if(restored){mode=op;deadline=now+35;}
            break;
        default:throw new IOException("Screen opcode");
        }
    }
    boolean update(long now,boolean skip)throws IOException{
        if(skip){local=null;mode=opacity=dissolving=0;picture=previous=null;movie=null;return true;}
        if(now<deadline)return false;
        pulse();
        if(dissolving!=0){
            int ticks=(int)(Math.min(96,now-deadline)/DuelSurface.DEFEAT_MS)+1;
            frame+=ticks;
            if(frame>=duration){local=null;mode=dissolving=0;}
            deadline=Math.max(now+1,deadline+ticks*DuelSurface.DEFEAT_MS);return true;
        }
        if(mode==0x8e){mode=0;return true;}
        if(mode==0x37){
            // Decode at most one delta, even when seeking or after a long pause.
            if(frame<last)movie.advance(++frame);
            if(frame>first){
                if(!g.files.resident && picture!=movie.frame && wave==0)g.releaseField(false);
                picture=movie.frame;
            }
            deadline=now+(frame<=first?1:step);
            if(frame>=last)mode=0;
        }else if(mode==0xa4 || mode==0x96){
            deadline=now+step;
            if(++frame>=duration){mode=0;previous=null;}
        }else{
            deadline=now+30;int q=8*(++frame)/duration;
            opacity=step>0?q:8-q;
            if(frame>=duration){if(mode==0x50)host.blackout=true;mode=0;}
        }
        return true;
    }
    void resumeScript(){
        opacity=0;restored=false;
    }
    void dissolve(Graphics canvas,Image image,int ref,int pose,int x,int y,int left,int top)throws IOException{
        if(local==null){
            try{local=new FieldFade(g,image,ref,pose,dissolving,left-x,top-y);}
            catch(OutOfMemoryError low){mode=dissolving=0;return;}
        }
        local.draw(canvas,x,y,frame);
    }
    private void draw(Graphics canvas,int x,int y)throws IOException{
        if(picture==null)return;
        if(strip==null)strip=new int[640*8];
        int shift=mode==0x96 || mode==0xa4?200-200*frame/duration:0;
        for(int row=0;row<200;row+=4){
            for(int j=0;j<4;j++){
                int line=row+j-shift;
                byte[] src=line<0?previous:picture;
                int pos=(line<0?line+200:line)*320,k=1280*j;
                for(int i=0;i<320;i++){
                    int rgb=src==null?0:g.map.data.color(src[pos+i]&255);
                    strip[k]=strip[k+1]=strip[k+640]=strip[k+641]=rgb;k+=2;
                }
            }
            canvas.drawRGB(strip,0,640,x,y+row*2,640,8,false);
        }
        if(sprite>0){
            Image img=g.actors.image(g.map.data,sprite,phase/2);
            if(img!=null)canvas.drawImage(img,x+320,y+200,Graphics.HCENTER|Graphics.VCENTER);
        }
    }
    void paint(Graphics canvas,int x,int y)throws IOException{
        if(restored && backup!=null)canvas.drawImage(backup,x,y,Graphics.TOP|Graphics.LEFT);
        else if(wave>0){
            if(waveFrame==null){
                try{waveFrame=Image.createImage(640,400);}
                catch(OutOfMemoryError low){
                    wave=change=0;g.base(canvas,x,y);draw(canvas,x,y);return;
                }
            }
            Graphics plane=waveFrame.getGraphics();g.base(plane,0,0);draw(plane,0,0);
            canvas.setColor(0);canvas.fillRect(x,y,640,400);
            for(int i=0;i<400;i+=8){
                int d=(Math.abs(((i/8+phase)&15)-8)-4)*wave/4;
                canvas.drawRegion(waveFrame,0,i,640,8,0,x+d,y+i,Graphics.LEFT|Graphics.TOP);
            }
        }else if(picture!=null)draw(canvas,x,y);
        else g.base(canvas,x+shakeX(),y);
        if(opacity!=0)g.shade.tint(canvas,x,y,640,400,opacity,ink);
    }
}
