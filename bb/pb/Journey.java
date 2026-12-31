package pb;

import java.io.IOException;
import javax.microedition.lcdui.*;

/** An exploration mode using local DOS data. All gameplay runs on the canvas thread. */
final class Journey {
    // scene, start x/y, direction. Test locations only, never used for door destinations.
    static final int[][] STOPS={{4,1072,1032,2},{3,1280,1360,1},{1,528,792,0},
        {4,1248,896,2},{4,1152,1632,2},{3,1264,1464,1}};
    final FieldData f;
    final GameFiles files;
    final Atlas map;
    final Actors actors;
    final MenuArt art;
    private final int[] order;
    final int[] face;
    private final int[] turn;
    final int[] autoStep;
    private int orderSize;
    private Image terrain;
    private int cacheX,cacheY;
    private boolean fullRefill;
    private void strip(Graphics g,int left,int top,int width,int height)throws IOException{
        if(width<=0 || height<=0)return;
        g.setClip(left*2,top*2,width*2,height*2);
        g.setColor(0);g.fillRect(left*2,top*2,width*2,height*2);
        map.draw(g,left*2,top*2,cacheX+left,cacheY+top,width,height);
    }
    // Keep the overlap on a normal walk. On teleports, palette changes
    // or an unsupported native copy, redraw the complete two-layer field.
    private void refill(int x,int y)throws IOException{
        int dx=x-cacheX,dy=y-cacheY,ax=Math.abs(dx),ay=Math.abs(dy);
        Graphics bg=terrain.getGraphics();
        cacheX=x;cacheY=y;
        if(!fullRefill && ax<=96 && ay<=64){
            int left=Math.max(-dx,0),top=Math.max(-dy,0);
            try{
                bg.copyArea(2*Math.max(0,dx),2*Math.max(0,dy),2*(384-ax),2*(232-ay),
                    2*left,2*top,Graphics.TOP|Graphics.LEFT);
            }catch(RuntimeException unsupported){fullRefill=true;}
            catch(OutOfMemoryError low){fullRefill=true;}
            if(!fullRefill){
                strip(bg,dx>0?384-ax:0,0,ax,232);
                strip(bg,left,dy>0?232-ay:0,384-ax,ay);
                return;
            }
        }
        strip(bg,0,0,384,232);
    }
    int scene,x,y,dir,preset;
    private int fromX,fromY,phase,step,hold=-1,pending=-1,afterStep;
    private long due,heartbeat,expire;
    private int pulse;
    private final int[] cursor,wait;
    private boolean repaint=true;
    private String note="";
    private String volumeText;
    private Image percent;
    private long volumeUntil;
    private String advice;
    private long adviceUntil;
    final Departure departure=new Departure();
    int panel,slot=1,pick,choice,member;
    private int climb;
    final Journal.Summary[] slots=new Journal.Summary[Journal.AUTO];
    final boolean[] invalid=new boolean[Journal.AUTO];
    boolean replace,equip;
    private boolean debug,fromMenu;
    private int current;
    Talk talk;
    final Shade shade=new Shade();
    private Opening opening;
    final Music music;
    int fieldMusic,battleMusic;
    boolean awaitEntry;
    private boolean missingScore;
    final Story story;
    final Edition edition;
    private int incoming=-1;
    int soundArea(){
        if(fade==Shade.BLACK && incoming>=0)return action==TITLE?AudioLog.MENU:AudioLog.MAP;
        if(opening!=null)return opening.menu?AudioLog.MENU:AudioLog.INTRO;
        if(story.effects.dissolving!=0)return AudioLog.STONE;
        if(story.battleFade!=0 || story.ui.mode==7 || returnFade!=0 || battlePresented)
            return story.battleFade==0 && returnFade==0 && !story.battle.rules.film.busy()?AudioLog.WAIT:AudioLog.FIGHT;
        return phase!=0 || hold>=0 || climb!=0?AudioLog.WALK:AudioLog.MAP;
    }
    void scoreFrame(boolean front){
        // On WAV devices prepare the new player during the field fade.
        // The normal cue at full black releases its start gate.
        if(front && audio.score()){
            int track=0;
            if(story.battleFade>0 && story.battleFade<Shade.BLACK){
                track=story.party.data[Party.BGM];
                if(track==battleMusic)track=0;
            }else if(returnFade>0 && returnFade<Shade.BLACK){
                if(fieldMusic!=story.party.data[Party.BGM])track=fieldMusic;
            }else if(story.effects.mode==0x50){
                track=story.nextMusic();
                if(track==fieldMusic)track=0;
            }
            if(track>0 && music.prepareChange(track))return;
        }
        int next=0;
        if(fade==0){
            if(opening!=null)next=opening.upcoming();
        }else if(incoming>0 && fade>=(action==NEW?5:4) && fade<Shade.BLACK){
            next=incoming;
        }
        boolean title=opening!=null && (fade==0 || action==TITLE);
        music.request(cue(),front,title,next);
    }
    int cue(){
        // Start the destination at full black, before synchronous map work.
        if(fade!=0 && fade<=Shade.BLACK && incoming>=0)
            return fade==Shade.BLACK?incoming:0;
        if(opening!=null){
            if(fade!=0 && fade<=Shade.BLACK && (action==NEW || action==TITLE))return 0;
            return opening.music();
        }
        // The first fully black frame precedes loading the battle. Queue
        // playback here, in parallel with loading and the entire fade-in.
        if(audio.score() && (story.battleFade>=Shade.BLACK || story.ui.mode==7 && story.battle.running))
            return music.battleCue(story.party.data[Party.BGM]);
        if(returnFade>=Shade.BLACK)return fieldMusic;
        if(audio.score() && (returnFade!=0 || battlePresented))
            return music.battleCue(story.party.data[Party.BGM]);
        if(story.battleFade!=0 || story.battle.running || story.ui.mode==7 ||
           battlePresented || returnFade!=0)return battleMusic;
        if(story.blackout && !story.effects.busy()){
            int track=story.nextMusic();
            if(track>0)return track;
        }
        return fieldMusic;
    }
    void enterBattle(){
        awaitEntry=false;
        battleMusic=music==null?0:music.enterBattle();
    }
    void shown(boolean foreground){
        if(!awaitEntry || story.battleFade!=0 || !battlePresented || !foreground)return;
        awaitEntry=false;
        if(!story.battle.running || !audio.score())return;
        int track=story.party.data[Party.BGM];
        if(track>0 && !missingScore && music.battleCue(track)==0){
            message("Audio "+track+" unavailable");missingScore=true;
        }
    }
    private boolean replay,confirm;
    private int fade,action,destination;
    private long fadeDue;
    // The LCD buffer holds both the DOS view and the two OS 7 help bars.
    // Keep its final presented pixels until the outgoing fade reaches black.
    private static final int[] DARKEN={0,1,1,1,2,2,3,4};
    boolean battlePresented;
    int returnFade,battleResult;
    private int dimmed;
    private long returnDue;
    private Journal loading;
    private static final int TITLE=1,NEW=2,LOAD=3,DOOR=4,STOP=5,REPLAY=6,RETURN=7,TRIAL=8,PRACTICE=9;
    static final int INK=0x091525,MINT=0x74eed7,GOLD=0xffdc98,WHITE=0xeff4ff;
    final BattleLog log;
    final AudioSettings audio;
    Journey(GameFiles data,BattleLog diagnostics,AudioSettings settings)throws IOException{
        log=diagnostics;audio=settings;
        files=data;
        edition=data.edition;
        map=new Atlas(data.maps,edition.codec);
        f=edition.field(data.parts[Banks.SSS],data.parts[Banks.MESSAGE][0]);
        files.world=f;
        art=new MenuArt(data,new DosFont(data.parts[Banks.FONT_NAMES][0],data.parts[Banks.FONT_BITS][0]),map.data,f);
        actors=new Actors(data.parts[Banks.MGO],edition.codec);
        order=new int[f.limit+1];face=new int[f.limit];turn=new int[f.limit];autoStep=new int[f.limit];
        cursor=new int[f.limit];wait=new int[f.limit];
        story=edition.story(this);
        jump(0);
        for(int i=0;i<12;i++)actors.image(map.data,2,i);
        open(false);
        music=new Music(files,log,audio);
    }
    private void open(boolean again){
        confirm=false;replay=again;
        try{opening=new Opening(files,art,edition);}
        catch(IOException unavailable){opening=null;message("無法讀取開場");}
    }
    void resume(){
        stopMotion();
        // The launcher or another foreground app may have replaced the pixels.
        if(returnFade>0 && returnFade<Shade.BLACK){
            returnFade=Shade.BLACK-1;returnDue=0;
        }
        if(opening!=null)opening.resume();
    }
    private void transition(int kind,int arg){
        stopMotion();fade=1;fadeDue=0;action=kind;destination=arg;
        music.stopEffects();
        incoming=-1;
        if(kind==TITLE)incoming=4;
        if(kind==TRIAL || kind==STOP)incoming=f.music(STOPS[kind==TRIAL?0:arg][0],fieldMusic);
        if(kind==PRACTICE)incoming=f.music(6,fieldMusic);
        if(kind==RETURN)incoming=fieldMusic;
        if(kind==REPLAY)incoming=0;
        if(kind==LOAD && loading!=null)incoming=loading.track;
        if(kind==DOOR && f.portal[arg]>0 && (story.part==0 || f.portal[arg]!=1))
            incoming=f.music(f.portal[arg],fieldMusic);
        if(kind==NEW && story.supported()){
            // wake() resets scene patches and runs the original entry script.
            int pc=FieldData.u(f.scenes,2);
            if(f.op(pc)==0x43)incoming=f.arg(pc,0);
        }
        if(incoming==(opening==null?fieldMusic:opening.music()))incoming=-1;
        if(incoming>=0 && kind!=NEW && kind!=TITLE)music.fadeOut(100);
        if(opening!=null && (kind==NEW || kind==TITLE))music.fadeOut(kind==NEW?300:100);
    }
    // Do all loading after the fully black frame has actually been flushed.
    private void change()throws IOException{
        if(action==TITLE){opening.finish();return;}
        if(action==REPLAY){
            releaseField(false);
            open(!story.world.done);return;
        }
        opening=null;
        if(action==NEW || action==TRIAL){
            story.reset();
            for(int i=1;i<f.limit;i++){f.changed[i]=0;f.taken[i]=false;}
            slot=1;preset=0;
            if(action==NEW && story.supported())story.wake();
            else jump(0);
        }else if(action==LOAD){
            Journal j=loading;loading=null;
            story.reset();j.restore(this);
            fieldMusic=j.track;
            System.arraycopy(j.changed,0,f.changed,0,f.limit);
            System.arraycopy(j.taken,0,f.taken,0,f.limit);
            enter(j.scene,j.x,j.y,j.dir);preset=j.preset;
            // Restore the saved cue (possibly a script override), not the
            // scene's default, which is only used on first entry.
            fieldMusic=j.track;
            message(j.recovered?"已回復備份":slot==Journal.AUTO?"讀取自動存檔":"讀取完畢  "+slot);
        }else if(action==PRACTICE){
            int id=destination;
            enter(6,FieldData.u(f.objects,(id-1)*32+2),FieldData.u(f.objects,(id-1)*32+4),0);
            for(int d=0;d<4;d++){
                int a=x+FieldData.dx(d),b=y+FieldData.dy(d);
                if(!map.data.blocked(a,b) && !f.occupied(6,a,b)){
                    x=a;y=b;dir=(d+2)%4;story.party.align(this);break;
                }
            }
            // Practice bypasses the story VM. Read the scene's battle
            // setup only, leaving event and progression scripts untouched.
            int pc=f.sceneEntry(scene,1);
            for(int j=0;j<2;j++,pc++){
                int op=f.op(pc);
                if(op==0x4a)story.party.data[Party.FIELD]=f.arg(pc,0);
                else if(op==0x45)story.party.data[Party.BGM]=f.arg(pc,0);
                else break;
            }
            message("空格 試戰");
        }else if(action==STOP)jump(destination);
        else if(action==DOOR)enter(f.portal[destination],f.arrivalX[destination],f.arrivalY[destination],dir);
    }
    boolean hasTitle(){return opening!=null;}
    boolean canTrial(){return opening!=null && !replay && panel==0 && fade==0;}
    void choose(int choice,int action){
        if(opening==null)return;
        opening.finish();opening.choice=choice;
        if(action!=0)titleKey(action);
    }
    private void titleKey(int k){
        if(!opening.menu){
            if(k==' '||k=='X')transition(TITLE,0);
        }else if(panel==2){
            if(k=='X'||k=='B'){panel=0;note="";return;}
            slotKey(k);
        }else if(k=='X'){
            if(confirm)confirm=false;
            else if(replay)transition(RETURN,0);
        }else if(k=='T' && !replay){transition(TRIAL,0);
        }else if(direction(k)>=0){
            opening.choice^=1;confirm=false;
        }else if(k==' '){
            if(opening.choice==1){readSlots(2);return;}
            if(replay && !confirm){confirm=true;return;}
            transition(NEW,0);
        }
    }
    private void readSlots(int mode){
        panel=mode;replace=false;fromMenu=false;note="";
        if(mode==1 && slot==Journal.AUTO)slot=1;
        for(int n=0;n<(mode==1?3:Journal.AUTO);n++){
            try{
                slots[n]=new Journal.Summary(Journal.read(n+1,this));invalid[n]=false;
            }catch(Exception e){slots[n]=null;invalid[n]=!"Empty slot".equals(e.getMessage());}
        }
    }
    private void slotKey(int k){
        note="";
        int count=panel==1?3:Journal.AUTO;
        if(k=='W'||k=='A'){slot=(slot+count-2)%count+1;replace=false;}
        else if(k=='S'||k=='D'){slot=slot%count+1;replace=false;}
        else if(k==' '){journal(panel==1);fromMenu=false;}
    }
    void message(String msg){
        note=msg;expire=System.currentTimeMillis()+1600;repaint=true;
    }
    void enter(int s,int xx,int yy,int direction)throws IOException{
        FieldData.check(s>0 && s<=f.worldScenes);
        int id=f.map(s);
        FieldData.check(id>0 && id<files.maps.maps.length && files.maps.maps[id]!=null);
        if(map.id!=id)map.load(id);
        if(story.party.data[Party.PALETTE]!=0 || story.party.data[Party.NIGHT]!=0)story.effects.palette();
        if(story.part==0 || s!=1)fieldMusic=f.music(s,fieldMusic);
        departure.clear();advice=null;
        scene=s;x=xx;y=yy;dir=direction;talk=null;current=climb=panel=0;phase=0;step=0;
        fromX=x;fromY=y;hold=pending=-1;afterStep=0;cacheX=-10000;repaint=true;note="";
        if(story.world.live()){
            story.entered();return;
        }
        for(int i=f.first(s);i<f.first(s+1);i++){
            f.reset(i);cursor[i]=f.obj(i,5);wait[i]=0;
            face[i]=f.obj(i,10)&3;turn[i]=0;autoStep[i]=f.obj(i,11);
        }
        // Resolve off-screen changes once at entry, including after an RMS load.
        int first=f.first(s),end=f.first(s+1);
        for(int j=f.deferred;j<f.world.length && f.world[j]!=0;j++){
            int pc=f.world[j]-1,i=f.arg(pc,0);
            if(i<first || i>=end)continue;
            int op=f.op(pc),a=f.arg(pc,1),b=f.arg(pc,2);
            if(op==0x13){FieldData.check(a<2048 && b<2048);f.nx[i]=a;f.ny[i]=b;}
            else if(op==0x16){face[i]=a&3;autoStep[i]=b;}
            else if(op==0x24){FieldData.check(a==0 || f.op(a)>=0);cursor[i]=a;}
        }
        story.entered();
    }
    void invalidateColors(){
        actors.recolor();map.release();art.release();cacheX=-10000;repaint=true;
    }
    void scriptLoad()throws IOException{
        try{loading=Journal.read(slot,this);}
        catch(Exception e){throw new IOException("Reload failed");}
        transition(LOAD,0);
    }
    void scriptEnd(){transition(REPLAY,0);}
    void freeze(int event){
        advice=null;stopMotion();phase=0;current=event;talk=null;note="";panel=0;
    }
    private void jump(int n)throws IOException{
        int[] start=STOPS[n];enter(start[0],start[1],start[2],start[3]);preset=n;
    }
    private void through(int event)throws IOException{
        int target=f.portal[event];
        if(story.episode.blocked(event,story.part)){stopMotion();message(story.hint());return;}
        if(target<0){
            stopMotion();
            int sx=f.obj(event,1),sy=f.obj(event,2);
            int dx=f.arrivalX[event]-sx,dy=f.arrivalY[event]-sy;
            if(f.landing(event)){sx=x;sy=y;}
            if(map.data.blocked(sx+dx,sy+dy) || f.occupied(scene,sx+dx,sy+dy)){
                message("此處無法通過");return;
            }
            climb=f.script(event);phase=0;
            x=sx;y=sy;due=System.currentTimeMillis();
            return;
        }
        transition(DOOR,event);
    }
    private int direction(int k){
        return k=='S'?0:k=='A'?1:k=='W'?2:k=='D'?3:-1;
    }
    void release(int k){if(direction(k)==hold)hold=-1;}
    void stopMotion(){hold=pending=-1;afterStep=0;repaint=true;}
    private void start(int d,long now)throws IOException{
        dir=d;repaint=true;
        int xx=x+FieldData.dx(d),yy=y+FieldData.dy(d);
        if(story.world.live()){
            if(xx<0 || yy<0 || xx>=2048 || yy>=2048)return;
            if(map.data.blocked(xx,yy)||f.occupied(scene,xx,yy)){
                hold=-1;step=0;story.world.contact(false,xx,yy,false);return;
            }
            story.world.relocated();
            story.party.follow(x,y,d);fromX=x;fromY=y;x=xx;y=yy;
            phase=1;step^=1;due=now+36;return;
        }
        int door=f.door(scene,x,y,xx,yy);
        if(door!=0){through(door);return;}
        if(scene==1 && f.distance(2,x,y)==32 && f.distance(8,xx,yy)==0 && story.passage(8))return;
        if(map.data.blocked(xx,yy)||f.occupied(scene,xx,yy)){
            hold=-1;step=0;return;
        }
        story.party.follow(x,y,d);fromX=x;fromY=y;x=xx;y=yy;
        phase=1;step^=1;due=now+36;
    }
    private void use()throws IOException{use(false);}
    private void use(boolean takeOnly)throws IOException{
        stopMotion();
        if(talk!=null){
            if(!talk.next(map.data)){talk=null;current=0;}
            return;
        }
        if(story.world.live()){
            if(!takeOnly && story.world.canBreak() && story.useItem(Campaign.HAMMER))return;
            if(!story.world.contact(true,x,y,takeOnly))message("附近無物");
            return;
        }
        if(!takeOnly && story.contact(true))return;
        int i=f.nearby(scene,x,y,dir,takeOnly);
        if(i==0){message(f.collectedHere(scene,x,y)?"已經拾取":"附近無物");return;}
        if(f.portal[i]!=0){through(i);return;}
        if(story.passage(i))return;
        int dx=f.obj(i,1)-x,dy=f.obj(i,2)-y;
        dir=FieldData.facing(dx,dy);
        if(f.obj(i,9)==3){face[i]=(dir+2)%4;turn[i]=10;}
        Talk t=new Talk(f,i,art,files.parts[Banks.RGM]);
        if(t.next(map.data)){
            current=i;talk=t;
            if(f.loot[i]>0)f.taken[i]=true;
        }else message("此處尚未開放");
    }
    void checkpoint(){
        try{Journal.write(Journal.AUTO,this);}
        catch(Exception e){message("自動存檔失敗");}
    }
    private void journal(boolean save){
        try{
            if(save){
                if(slot==Journal.AUTO)return;
                if(!replace && (slots[slot-1]!=null || invalid[slot-1])){replace=true;return;}
                Journal.write(slot,this);
                message("儲存完畢  "+slot);
            }else{
                loading=Journal.read(slot,this);
                transition(LOAD,0);return;
            }
        }catch(Exception e){message("Empty slot".equals(e.getMessage())?"空白檔案":"無法讀寫");}
        if(opening==null)panel=0;
        replace=false;repaint=true;
    }
    void key(int k,boolean held)throws IOException{
        repaint=true;
        if(k=='Y' || k=='U' || k=='I' || k=='-' || k=='+'){
            if(audio.enabled==0){
                volumeText="M 返回  O 設定";percent=null;
                volumeUntil=System.currentTimeMillis()+1600;
                return;
            }
            String error=k=='Y'?music.toggle():music.adjust(k=='-' || k=='U'?-10:10);
            percent=null;
            if(error!=null){volumeText=null;message(error);}
            else{
                volumeText="音量  "+music.percent()+"%";
                volumeUntil=System.currentTimeMillis()+1200;
            }
            return;
        }
        boolean dismiss=advice!=null;
        advice=null;
        if(k=='M'){
            volumeText=null;percent=null;
            fade=0;loading=null;confirm=false;
            panel=0;if(story.pc==0){talk=null;current=0;}stopMotion();
            releaseField(story.battle.rules.film.available);fromMenu=false;return;
        }
        if(fade!=0 || story.battleFade!=0 || returnFade!=0)return;
        if(opening!=null){titleKey(k);return;}
        if(story.pc!=0){
            story.key(k);
            return;
        }
        if(climb!=0)return;
        if(talk!=null){
            if(k==' ')use();
            else if(k=='X'){talk=null;current=0;}
            return;
        }
        if(panel!=0){
            if(panel==7 || panel==6 && story.world.live() && direction(k)>=0){
                int count=story.party.data[Party.COUNT];
                if(direction(k)>=0)member=(member+count+(k=='W'||k=='A'?-1:1))%count;
                else if(k=='X'||k=='B')panel=4;
                else if(k==' '){
                    if(story.world.apply(art.ids[pick],story.party.data[Party.MEMBERS+member],equip)){
                        panel=0;fromMenu=false;
                    }else message("無法使用");
                }
                return;
            }
            if(k=='X'||k=='B'){
                panel=fromMenu && panel!=5?5:0;fromMenu=false;replace=false;return;
            }
            if(panel==5){
                if(k=='W'||k=='A')choice=(choice+4)%5;
                else if(k=='S'||k=='D')choice=(choice+1)%5;
                else if(k==' '){
                    panel=0;key(MenuArt.KEYS.charAt(choice),false);fromMenu=true;
                }
                return;
            }
            if(panel==1||panel==2){
                slotKey(k);
            }else if(panel==4){
                if(art.size==0 && k==' ' && story.part==0){transition(STOP,4);fromMenu=false;return;}
                if(k=='F'){panel=0;fromMenu=false;return;}
                if(art.size>0){
                    int flags=files.property(art.ids[pick],5);
                    if((k==' ' || k=='E' && story.world.live() && (flags&2)!=0) && story.usable(art.ids[pick])){
                        equip=k=='E' || (flags&1)==0;
                        if(story.world.live() && story.party.data[Party.COUNT]>1 && (equip || (flags&16)==0)){
                            member=0;panel=7;return;
                        }
                        panel=0;fromMenu=false;
                        if(!(story.world.live()?story.world.apply(art.ids[pick],story.party.leader(),equip):story.useItem(art.ids[pick])))message(story.world.live()?"無法使用":"靠近醉道士");
                        return;
                    }
                    if(k=='A')pick=(pick+art.size-1)%art.size;
                    if(k=='D')pick=(pick+1)%art.size;
                    if(k=='W')pick=pick<2?art.size-1:pick-2;
                    if(k=='S')pick=pick+2>=art.size?0:pick+2;
                }
            }else{panel=fromMenu?5:0;fromMenu=false;}
            return;
        }
        if(k=='T' && story.part>0){
            if(!dismiss){
                advice=story.world.live()?story.world.advice():story.episode.advice(story);
                adviceUntil=System.currentTimeMillis()+5000;
                note="";stopMotion();
            }
            return;
        }
        // The logical destination is reserved at step start. Never snap
        // the camera there to pick up an item or start a conversation.
        if(afterStep!=0)return;
        if(phase!=0 && (k==' ' || k=='P')){
            stopMotion();afterStep=k;return;
        }
        int d=direction(k);
        if(d>=0){
            note="";hold=held?d:-1;
            if(phase==0)start(d,System.currentTimeMillis());
            else pending=d;
            return;
        }
        stopMotion();phase=0;note="";fromMenu=false;
        if(k==' '){use();return;}
        if(k=='P'){use(true);return;}
        if(k=='T'){transition(STOP,(preset+1)%STOPS.length);return;}
        if(k=='E' && story.part==0){
            // Select a visible encounter without respawning defeated enemies.
            int monster=story.episode.practice(story);
            if(monster!=0){transition(PRACTICE,monster);return;}
            message("暫無敵人");return;
        }
        if(k=='O'){transition(REPLAY,0);return;}
        replace=false;
        if(k=='K'||k=='L')readSlots(k=='K'?1:2);
        if(k=='H')panel=3;
        if(k=='F'){
            art.collect(f,story.items);if(story.world.live())art.worn(story.party);
            pick=0;panel=4;
            int preferred=story.world.live()?(story.world.canBreak()?Campaign.HAMMER:0):
                    story.episode.requiredItem(story);
            if(preferred!=0){
                for(int i=0;i<art.size;i++)if(art.ids[i]==preferred){pick=i;break;}
            }
        }
        if(k=='C'){member=0;panel=6;}
        if(k=='B'){panel=5;choice=0;}
        if(k=='V')debug=!debug;
    }
    // A single bounded ambient instruction per heartbeat. Ignore quest side effects.
    private void ambient(int i){
        int pc=cursor[i],op=f.op(pc);
        if(op<1){cursor[i]=0;return;}
        if(wait[i]>0){wait[i]--;return;}
        int a=f.arg(pc,0),b=f.arg(pc,1);
        cursor[i]++;
        if(op==1)return;
        if(op==2){cursor[i]=a;return;}
        if(op==9){wait[i]=a;return;}
        if(op==6){if((pulse*37+i)%100>=a)cursor[i]=b;return;}
        if(op==20){autoStep[i]=a;face[i]=0;}
        else if(op==135)autoStep[i]++;
        else if(op==15){
            if(a<4)face[i]=a;
            if(b!=65535)autoStep[i]=b;
        }else if((op==16||op==17) && (f.op(f.obj(i,5))==17 || f.obj(i,5)==0) && f.obj(i,9)==3){
            int half=f.arg(pc,2);
            if(a>=64||b>=128||half>1){cursor[i]=0;return;}
            int dx=a*32+half*16-f.nx[i],dy=b*16+half*8-f.ny[i];
            if(dx==0 && dy==0){autoStep[i]=0;return;}
            cursor[i]=pc;
            int n=op==16?4:2;
            int xx=f.nx[i]+Math.max(-2*n,Math.min(2*n,dx));
            int yy=f.ny[i]+Math.max(-n,Math.min(n,dy));
            if(Math.abs(x-xx)+2*Math.abs(y-yy)<20)return;
            face[i]=FieldData.facing(dx,dy);
            f.nx[i]=xx;f.ny[i]=yy;autoStep[i]++;
        }else{cursor[i]=0;return;}
        repaint=true;
    }
    boolean canRest(){
        if(fade!=0 || story.battleFade!=0 || returnFade!=0 || phase!=0 || climb!=0 || note.length()>0 || advice!=null)return false;
        if(opening!=null)return opening.menu;
        return story.pc==0 || talk!=null || story.waiting();
    }
    // Absolute deadlines preserve motion timing even when painting is slow.
    long nextTick(long now){
        if(returnFade!=0)return returnDue==0?now:returnDue;
        if(fade!=0)return fadeDue==0?now:fadeDue;
        long next=note.length()>0?expire:Long.MAX_VALUE;
        if(volumeText!=null)next=Math.min(next,volumeUntil);
        if(opening!=null)return Math.min(next,opening.nextTick(now));
        if(story.pc!=0)return Math.min(next,story.nextTick(now));
        if(talk!=null || panel!=0)return next;
        if(advice!=null)next=Math.min(next,adviceUntil);
        if(departure.actor!=0)next=Math.min(next,departure.next(now));
        next=Math.min(next,heartbeat==0?now:heartbeat);
        if(phase>0 || climb!=0)next=Math.min(next,due);
        return next;
    }
    private boolean leaveBattle(long now)throws IOException{
        if(returnFade==0){
            battlePresented=false;stopMotion();dimmed=0;
            music.stopEffects();
            battleResult=story.battle.result;
            log.event(BattleLog.LEAVE,battleResult);
        }else if(now<returnDue)return false;
        if(returnFade==Shade.BLACK){
            // The preceding flush was fully black. Apply rewards, rollback,
            // NPC visibility and the first post-fight script slice just once.
            if(story.pc!=0)story.tick(now);
            if(fade!=0){
                // A script may request load or title instead of a field.
                change();fade=0;
            }
            if(story.battleFade!=0){
                // Chained encounter. Stay dark until the new battle loads.
                story.battleFade=Shade.BLACK;
                returnFade=0;return true;
            }
            log.event(BattleLog.MAP_IN,scene);
        }
        if(++returnFade==2*Shade.BLACK)returnFade=0;
        returnDue=now+(returnFade==Shade.BLACK?55:28);
        return true;
    }
    boolean tick(long now)throws IOException{
        if(volumeText!=null && now>=volumeUntil){volumeText=null;percent=null;repaint=true;}
        // Closing a reward can happen in key(), before the next tick.
        if(returnFade!=0 || (battlePresented && story.ui.mode!=7))return leaveBattle(now);
        if(advice!=null && now>=adviceUntil){advice=null;repaint=true;}
        if(note.length()>0 && now>=expire){note="";repaint=true;}
        if(fade!=0){
            if(fadeDue!=0 && now<fadeDue)return false;
            if(fadeDue!=0){
                if(fade==Shade.BLACK)change();
                if(++fade==2*Shade.BLACK)fade=0;
            }
            int pace=(action==NEW || action==TITLE && fade>Shade.BLACK)?80:28;
            fadeDue=now+(fade==Shade.BLACK?55:pace);
            return true;
        }
        if(opening!=null){
            int previous=opening.music();
            if(opening.tick(now,music))repaint=true;
            if(previous==5 && opening.music()==0)music.fadeOut(550);
            if(opening.done()){
                // The panorama has already faded to black. Flush that frame
                // once, then switch to the menu without flashing the title.
                transition(TITLE,0);fade=Shade.BLACK;fadeDue=now+55;
            }
            return repaint;
        }
        if(story.pc!=0){
            if(story.tick(now))repaint=true;
            // Automatic settlement, escape and defeat can close on a tick.
            if(battlePresented && story.ui.mode!=7)return leaveBattle(now);
            return repaint;
        }
        if(talk==null && panel==0){
            if(departure.update(now,x,y))repaint=true;
            if(climb==0 && phase==0 && story.contact(false))return true;
            if(climb!=0 && now>=due){
                while(f.op(climb)==21 || f.op(climb)==9){
                    if(f.op(climb)==21)dir=f.arg(climb,0)&3;
                    climb++;
                }
                if(f.op(climb)==110){
                    x+=(short)f.arg(climb,0);y+=(short)f.arg(climb,1);
                    climb++;step^=1;due=now+60;
                }else climb=0;
                repaint=true;
            }
            if(phase>0 && now>=due){
                if(++phase>=5){
                    phase=0;int d=pending>=0?pending:hold;pending=-1;
                    // Automatic events own this landing, even before boarding.
                    int queued=afterStep;afterStep=0;
                    if(story.contact(false))return true;
                    if(queued!=0)use(queued=='P');
                    else if(d>=0)start(d,now);
                }
                due=now+36;repaint=true;
            }
            if(now>=heartbeat){
                heartbeat=now+145;pulse++;
                story.heartbeat();
                if(story.world.live()){if(story.world.idle())repaint=true;return repaint;}
                for(int i=f.first(scene);i<f.first(scene+1);i++){
                    if(i==departure.actor)continue;
                    if(turn[i]>0 && --turn[i]==0){face[i]=f.obj(i,10)&3;repaint=true;}
                    if(turn[i]==0 && cursor[i]!=0 && f.visible(i) && f.obj(i,8)>0 &&
                        f.distance(i,x,y)<560)ambient(i);
                }
            }
        }
        return repaint;
    }
    private int baseline(int i,int py){
        return i==0?py+10:(i==departure.actor?departure.y():f.ny[i])+(short)f.obj(i,3)*8+9;
    }
    private void sortVisible(int py){
        orderSize=1;order[0]=0;
        for(int i=f.first(scene);i<f.first(scene+1);i++){
            boolean leaving=i==departure.actor;
            if((!leaving && i!=story.effects.dissolving && !f.visible(i))||f.obj(i,8)==0)continue;
            int xx=(leaving?departure.x():f.nx[i])-map.x,yy=(leaving?departure.y():f.ny[i])-map.y;
            if(xx< -80||xx>400||yy< -64||yy>390)continue;
            int k=orderSize++;
            while(k>0 && baseline(order[k-1],py)>baseline(i,py)){
                order[k]=order[k-1];k--;
            }
            order[k]=i;
        }
    }
    private void actor(Graphics g,int left,int top,int px,int py,int ev)throws IOException{
        int num,frame,bottom;
        if(ev==0){
            num=story.hero;frame=story.pose>=0?story.pose:dir*3+((phase==1||phase==2||phase==3||climb!=0)?1+step:0);
            bottom=py+4+story.party.data[Party.LEVEL];
        }else{
            boolean leaving=ev==departure.actor;
            px=leaving?departure.x():f.nx[ev];py=leaving?departure.y():f.ny[ev];
            num=f.obj(ev,8);
            int stride=f.obj(ev,9);
            frame=leaving?departure.step():autoStep[ev];
            if(stride==3){frame&=3;frame=frame==3?2:frame==2?0:frame;}
            frame+=(leaving?departure.face():face[ev])*stride;bottom=py+7;
        }
        Image sprite=actors.image(map.data,num,frame);
        if(sprite==null)return;
        int w=sprite.getWidth()/2,h=sprite.getHeight()/2;
        if(bottom<map.y||bottom-h>map.y+200||px+w/2<map.x||px-w/2>map.x+320)return;
        int sx=left+2*(px-map.x)-w,sy=top+2*(bottom-map.y)-2*h;
        if(ev!=0 && ev==story.effects.dissolving)story.effects.dissolve(g,sprite,num,frame,sx,sy,left,top);
        else g.drawImage(sprite,sx,sy,Graphics.TOP|Graphics.LEFT);
        if(ev==0||f.obj(ev,9)==3)map.cover(g,left,top,px,bottom-4,w,h);
    }
    void paint(Graphics g,int w,int h)throws IOException{
        int left=(w-640)/2,top=(h-400)/2;
        if(returnFade>0 && returnFade<Shade.BLACK){
            // Blend over the retained GameCanvas, including the final reward
            // or dialogue overlay. Never allocate a second full-screen Image.
            g.setClip(0,0,w,h);
            if(dimmed!=returnFade){
                shade.draw(g,0,0,w,h,DARKEN[returnFade]);dimmed=returnFade;
            }
            repaint=false;return;
        }
        int dim=returnFade!=0?returnFade:story.battleFade!=0?story.battleFade:fade;
        if(dim==Shade.BLACK || story.blackout){
            g.setClip(0,0,w,h);g.setColor(0);g.fillRect(0,0,w,h);
        }else{
            if(opening==null)field(g,w,h,left,top);
            else{
                g.setColor(0);g.fillRect(0,0,w,h);
                g.setClip(left,top,640,400);
                try{
                    opening.paint(g,left,top,shade,confirm);
                    if(panel==2){
                        shade.draw(g,left,top,640,400,5);
                        g.translate(left,top);
                        try{art.menu(g,this);}finally{g.translate(-left,-top);}
                    }
                }finally{g.setClip(0,0,w,h);}
                if(top>=40 && volumeText!=null){band(g,left,top-40);volume(g,left,top);}
                if(dim==0 && top>=36 && opening.menu && (replay || panel==2))
                    art.label(g,"X  返回",left+500,top-35,MenuArt.IVORY);
                if(dim==0 && panel==2 && top>=36){
                    art.label(g,note.length()>0?note:"W/S  選擇   空格  確定",left+32,top+405,MenuArt.IVORY);
                }
            }
            if(dim==0 && top>=40 && opening!=null && opening.menu && panel==0 && !replay)
                art.label(g,"W/S  選擇   空格  確定",left+25,top+405,MenuArt.IVORY);
            if(dim!=0)shade.draw(g,0,0,w,h,Math.min(dim,2*Shade.BLACK-dim));
        }
        repaint=false;
    }
    private void field(Graphics g,int w,int h,int left,int top)throws IOException{
        int px=phase==0?x:fromX+(x-fromX)*phase/4;
        int py=phase==0?y:fromY+(y-fromY)*phase/4;
        map.x=Math.max(0,Math.min(1728,px-160+story.effects.cameraX));
        map.y=Math.max(0,Math.min(1848,py-112+story.effects.cameraY));
        // A script still owns input between dialogue pages and while actors move.
        // Resolve the field target once, only when Space and P are available.
        boolean explore=story.pc==0 && talk==null && panel==0 && climb==0 &&
            fade==0 && returnFade==0 && story.battleFade==0 && story.ui.mode==0 && !story.effects.busy();
        int focus=0;
        if(explore)focus=story.world.live()?story.world.select(true,x,y,false):f.nearby(scene,x,y,dir);
        g.setClip(left,top,640,400);
        try{
            if(story.ui.mode!=7 || !story.battle.rules.film.available)story.effects.paint(g,left,top);
            if(story.ui.mode!=0){
                g.translate(left,top);
                try{story.ui.paint(g);}finally{g.translate(-left,-top);}
            }
            if(explore)markers(g,left,top,focus);
            if(advice!=null && explore){
                art.box(g,left+30,top+16,580,124,9);
                art.label(g,"當前任務",left+66,top+40,MenuArt.GOLD);
                art.label(g,"T 收起",left+484,top+40,MenuArt.IVORY);
                art.label(g,advice,left+66,top+82,MenuArt.IVORY);
            }
            if(talk!=null)talk.paint(g,left,top);
            else if(panel!=0){
                g.translate(left,top);
                try{art.menu(g,this);}finally{g.translate(-left,-top);}
            }
        }finally{g.setClip(0,0,w,h);}
        if(top>=36)bars(g,left,top,explore,focus);
    }
    void releaseField(boolean keepSurface){
        if(!keepSurface)terrain=null;
        cacheX=-10000;map.release();actors.release();art.release();
    }
    // The map and full DOS battlefield are mutually exclusive. Share the
    // mutable LCD surface instead of keeping two large native images live.
    Image battlePage(){
        if(terrain==null)terrain=Image.createImage(768,464);
        cacheX=-10000;
        return terrain;
    }
    void base(Graphics g,int left,int top)throws IOException{base(g,left,top,-1);}
    void base(Graphics g,int left,int top,int stopBefore)throws IOException{
        int px=phase==0?x:fromX+(x-fromX)*phase/4;
        int py=phase==0?y:fromY+(y-fromY)*phase/4;
        if(terrain==null){terrain=Image.createImage(768,464);cacheX=-10000;}
        if(map.x<cacheX||map.x>cacheX+64||map.y<cacheY||map.y>cacheY+32)
            refill(map.x-32,map.y-16);
            g.drawImage(terrain,left+2*(cacheX-map.x),top+2*(cacheY-map.y),Graphics.TOP|Graphics.LEFT);
            Party team=story.party;
            int count=team.data[Party.COUNT];
            for(int j=count+1;j>0;j--){
                int ref=j>=count?team.data[Party.FOLLOW+j-count]:team.stat(team.data[Party.MEMBERS+j],2);
                if(ref==0)continue;
                int frame=team.pose[j]>=0?team.pose[j]:team.facing[j]*3+(phase>0?1+step:0);
                Image img=actors.image(map.data,ref,frame);
                if(img!=null)g.drawImage(img,left+(team.trailX[j-1]-map.x)*2,
                    top+(team.trailY[j-1]+4-map.y)*2,Graphics.BOTTOM|Graphics.HCENTER);
            }
            // A subregion being captured uses this same depth order.
            if(stopBefore<0)sortVisible(py);
            for(int i=0;i<orderSize && order[i]!=stopBefore;i++)actor(g,left,top,px,py,order[i]);
    }
    private void markers(Graphics g,int left,int top,int focus){
        for(int i=f.first(scene);i<f.first(scene+1);i++){
            if(!f.visible(i))continue;
            if(f.distance(i,x,y)<=96 && f.pickup(i)!=0){
                int cx=left+2*(f.nx[i]-map.x),cy=top+2*(f.ny[i]-map.y)-25;
                if(i==110 || i==111)cy-=16;
                int n=i==focus?10:6;
                g.setColor(0x5b260b);
                g.fillRect(cx-3,cy-n-1,7,2*n+3);g.fillRect(cx-n-1,cy-3,2*n+3,7);
                g.setColor(i==focus?0xffef69:0xffc36b);
                g.fillRect(cx-1,cy-n,3,2*n+1);g.fillRect(cx-n,cy-1,2*n+1,3);
                g.setColor(0xffffff);g.fillRect(cx-2,cy-2,5,5);
            }
            if(f.portal[i]==0 || f.reach(i,x,y)>170)continue;
            if(f.landing(i) && f.distance(i,x,y)>32)continue;
            int cx=left+2*(f.markerX(i)-map.x),cy=top+2*(f.markerY(i)-map.y)-19;
            for(int j=0;j<8;j++){
                g.setColor(0x48260d);g.fillRect(cx-10+j,cy+j*2,21-j*2,4);
                g.setColor(i==focus?0xfff79b:0xeeb776);
                g.fillRect(cx-8+j,cy+j*2,17-j*2,2);
            }
        }
    }
    private void band(Graphics g,int x,int y){
        g.setColor(0x28170e);g.fillRect(x,y,640,40);
        g.setColor(0x87532f);g.fillRect(x,y,640,2);g.fillRect(x,y+38,640,2);
        for(int i=0;i<2;i++){
            int a=x+i*628;
            g.setColor(0xd5ad73);g.drawRect(a+2,y+12,7,15);
            g.setColor(0x804023);g.fillRect(a+4,y+17,4,6);
        }
    }
    // Four by seven pixel digits at 3x keep the value legible even with
    // a small system font. Reuse the same tile until the next key press.
    private static final int[] DIGITS={0x6999996,0x2622227,0x691248f,0xe11611e,0x11359f1,
        0xf88e11e,0x688e996,0xf112244,0x6996996,0x6997116};
    private static final int[] PERCENT={25,26,2,4,8,11,19};
    private void volume(Graphics g,int l,int t){
        if(volumeText.charAt(0)=='M'){
            art.label(g,volumeText,l+198,t-35,MenuArt.GOLD);return;
        }
        int length=volumeText.length()-4,width=length*16+2;
        if(percent==null){
            try{
                Image tile=Image.createImage(width,24);
                Graphics p=tile.getGraphics();
                p.setColor(0x28170e);p.fillRect(0,0,width,24);
                for(int i=0;i<length;i++){
                    boolean mark=i==length-1;
                    int bits=mark?0:DIGITS[volumeText.charAt(4+i)-'0'];
                    for(int pass=1;pass>=0;pass--){
                        p.setColor(pass==0?MenuArt.GOLD:0x1b0b03);
                        for(int j=0;j<7;j++){
                            int row=mark?PERCENT[j]:(bits>>(24-4*j))&15;
                            for(int k=0;k<(mark?5:4);k++)if((row&((mark?16:8)>>k))!=0)
                                p.fillRect(16*i+3*k+2*pass,3*j+2*pass,3,3);
                        }
                    }
                }
                percent=tile;
            }catch(OutOfMemoryError low){art.label(g,volumeText,l+246,t-35,MenuArt.GREEN);return;}
        }
        int start=l+320-(76+width)/2;
        art.label(g,"音量",start,t-35,MenuArt.GREEN);
        g.drawImage(percent,start+76,t-30,Graphics.TOP|Graphics.LEFT);
    }
    private String shortcut(boolean explore){
        if(fade!=0 || story.battleFade!=0 || returnFade!=0 || afterStep!=0)return "";
        int mode=story.ui.mode;
        if(mode==10)return "X  否";
        if(mode==0x26 || mode==0x27 || panel>0)return "X  返回";
        if(mode!=0)return "";
        if(story.pc!=0)return story.skipping()?"":"X 快進";
        if(talk!=null)return "X  返回";
        return explore?"B  選單":"";
    }
    private void bars(Graphics g,int l,int t,boolean explore,int i){
        int b=t+400;
        band(g,l,t-40);band(g,l,b);
        boolean changing=fade!=0 || story.battleFade!=0 || returnFade!=0;
        int mode=story.ui.mode;
        String title=panel==7?"選擇隊員":panel==5?"選單":panel>0?MenuArt.ROWS[panel==1?2:panel==2?3:panel==3?4:panel==4?1:0]:MenuArt.place(scene,x,y);
        String cmd="";
        if(!changing && panel==0 && talk==null && note.length()>0)cmd=note;
        else if(explore && afterStep==0 && volumeText==null){
            if(story.world.canBreak())cmd="空格 破石像";
            else if(i>0){
                int item=f.pickup(i);
                if(item!=0){cmd="拾取";if(!debug && item>0)art.word(g,item,l+282,t-35,MenuArt.GOLD);}
                else if(story.episode.requiredItem(story)!=0 && i==story.goal())cmd=story.hint();
                else if(story.world.live()?f.op(f.script(i))==7:story.episode.encounter(story,i))cmd="空格 戰鬥";
                else if(story.shop(i))cmd="買入";
                else if(story.episode.passage(story,i))cmd="密道";
                else if(f.landing(i))cmd=i==3?"上樓":"下樓";
                else cmd=f.portal[i]>0?"進入":f.portal[i]<0?"上下樓":"交談";
            }else if((story.world.live()?story.world.select(true,x,y,true):f.nearby(scene,x,y,dir,true))>0)
                cmd="P  拾取";
            else cmd=story.hint();
        }
        if(debug && explore)cmd=scene+"   "+x+", "+y+"    "+current;
        int width=0;
        if(volumeText==null && cmd.length()>=8)for(int j=0;j<cmd.length();j++){
            char c=cmd.charAt(j);width+=c<128?g.getFont().charWidth(c):32;
        }
        if(width<=262)art.label(g,title,l+24,t-35,MenuArt.GOLD);
        if(volumeText!=null)volume(g,l,t);
        else art.label(g,cmd,l+(width>262?24:202),t-35,MenuArt.GREEN);
        if(changing || afterStep!=0)return;
        boolean battle=mode==7 && talk==null;
        if(width<=436){
            if(battle)art.label(g,"回合 "+(story.battle.round+1),l+472,t-35,MenuArt.IVORY);
            else art.label(g,shortcut(explore),l+500,t-35,MenuArt.IVORY);
        }
        String line="";
        if(battle){
            if(story.ui.action=='V')line="空格  繼續";
            else if(story.ui.action=='C')line="A/D 切換隊員   X 返回";
            else if(story.ui.repeat)line="自動攻擊   X 停止";
            else if(story.battle.rules.film.busy())line="";
            else if(story.ui.targeting)line="WASD 選擇   空格 確定   X 返回";
            else if(story.ui.action!=0)line=story.ui.targetsAlly()?"W/S 選擇  A/D 隊員  空格 確定  X 返回":"W/S 選擇   空格 確定   X 返回";

            else line="WASD 選擇  空格 確定  R 自動";
        }
        else if(mode==10)line="A/D  選擇   空格  確定";
        else if(mode==0x26 || mode==0x27){
            if(story.ui.count>0)line=mode==0x26?"W/S  選擇   空格  買入":"W/S  選擇   空格  賣出";
        }
        else if(mode==0x4d || talk!=null)line="空格  繼續";
        else if(story.pc!=0)line="";
        else if(panel==7)line="W/S 隊員   空格 確定";
        else if(panel==6 && story.world.live())line="A/D 切換隊員";
        else if(panel==4){
            if(art.size>0){
                int id=art.ids[pick];
                line=story.usable(id)?"WASD 選擇   空格 使用":"WASD  選擇";
                if(story.world.live() && (files.property(id,5)&3)==3)line="WASD 選擇   空格 使用   E 裝備";
            }
            else if(story.part==0)line="空格  前往水果店";
        }else if(panel==1 || panel==2 || panel==5)line="W/S  選擇     空格  確定";
        else if(explore){
            if(scene==1 && f.distance(8,x,y)==32 && f.distance(2,x,y)==32)
                line="A  密道    D  下樓";
            else if(i==3 && f.portal[i]<0)line="空格  上樓    WASD  行走";
            else if(story.part>0)line="WASD 行走   空格 互動   T 提示";
            else if(f.nearby(scene,x,y,dir,true)!=0)line="空格 拾取    P 取物    F 物品    T 換景";
            else line="WASD 行走  空格 互動  T 換景  E 試戰";
        }
        art.label(g,line,l+23,b+5,MenuArt.IVORY);
    }
}
