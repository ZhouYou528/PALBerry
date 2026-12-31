package pb;

import java.io.IOException;
import java.util.Random;

/** Canvas-thread host for the DOS trigger and automatic script cursors. */
final class Story {
    private static final int ACTORS=12, SLICE=64, LIMIT=8192;
    final Journey game;
    final FieldData f;
    final Episode episode;
    QuestItems items=new QuestItems();
    int part,cash,pc,hero=2,pose=-1,innX,innY,trigger;
    private final ScriptVm main;
    private final ScriptVm[] tracks=new ScriptVm[ACTORS];
    private final int[] ids=new int[ACTORS],wait=new int[ACTORS];
    private final StoryFrame frame;
    private int entry,who,portrait,style,budget,active,target,itemEntry;
    private long due,moveDue;
    private boolean fast,side,ending,encounter,approaching;
    private Talk dialogue;
    boolean blackout,success;
    final Party party;
    final Campaign world;
    final Combat battle;
    final Interaction ui;
    final Cutscene effects;
    private int pendingScene,pan,panLeft,exitActor,exitScript;
    private long turnDue;
    int battleFade;
    private int slideX,slideY,slidePose,slideDir;
    private boolean sliding,alignAfter;

    Story(Journey game,Episode episode){
        this.episode=episode;this.game=game;f=game.f;
        Random random=new Random();
        main=new ScriptVm(f.code,f.limit,random);
        for(int j=0;j<ACTORS;j++)tracks[j]=new ScriptVm(f.code,f.limit,random);
        party=new Party(game.files);party.equipBonuses(f);
        world=new Campaign(this);battle=new Combat(this);effects=new Cutscene(this);ui=new Interaction(this);
        newGrowth();
        frame=new StoryFrame(f);
    }
    private void newGrowth(){
        battle.ai.seedBattle();
        battle.growth.prepare(battle.ai);
    }
    boolean supported(){return episode.supported(f);}
    private void clear(){
        for(int j=0;j<ACTORS;j++)ids[j]=0;
        active=pc=trigger=battleFade=0;pose=-1;dialogue=null;
        side=blackout=ending=encounter=approaching=sliding=false;
        ui.reset();effects.clear();battle.reset();party.equipped=-1;
        pendingScene=pan=panLeft=exitActor=exitScript=0;
    }
    void reset(){
        boolean colors=party.data[Party.PALETTE]!=0 || party.data[Party.NIGHT]!=0;
        clear();world.reset();part=cash=innX=innY=0;hero=2;
        items=new QuestItems();f.resetFlags();party.reset();party.equipBonuses(f);
        newGrowth();
        effects.reset();
        if(colors)try{effects.palette();}catch(IOException invalid){game.message("Palette failure");}
    }
    void entered(){
        if(world.live()){world.enter();return;}
        party.align(game);episode.entered(this);select();
    }
    boolean skipping(){return fast;}
    // Only walk straight-line entry setup. Do not predict a branch, choice,
    // wait, sound effect or conditionally called script.
    private int landingMusic(int scene){
        int p=f.sceneEntry(scene,1);
        for(int n=0;n<10 && p>0;n++,p++){
            int op=f.op(p);
            if(op==0x43)return f.arg(p,0);
            if(op==0xa3)return f.arg(p,1);
            if(op!=0x45 && op!=0x4a && op!=0x53 && op!=0x54 &&
                op!=0x8b && op!=0x71 && op!=0x15)break;
        }
        return 0;
    }
    int nextMusic(){
        if(fast || pc==0 || main.nested() || world.follow!=0)return 0;
        int op=f.op(main.pc);
        if(op==0x43)return f.arg(main.pc,0);
        if(op==0xa3)return f.arg(main.pc,1);
        if(op==0 && pendingScene>0 && world.travel)return landingMusic(pendingScene);
        return 0;
    }
    void heartbeat(){
        int[] p=party.data;
        if(p[Party.TIME]>0 && --p[Party.TIME]==0)p[Party.CHASE]=1;
        for(int i=f.first(game.scene),z=f.first(game.scene+1);i<z;i++){
            if(f.vanish[i]>0 && --f.vanish[i]==0 && f.state[i]<0)f.state[i]=-f.state[i];
            else if(f.vanish[i]<0)f.vanish[i]++;
        }
    }
    boolean waiting(){return ui.mode!=0 && (ui.mode!=7 || game.talk!=null || (!battle.rules.pending && !battle.rules.film.busy() && !ui.repeat && party.data[Party.AUTO]==0 && battle.rules.can(battle.turn) && !battle.rules.state(battle.turn,0)));}
    void key(int key){
        if(battleFade!=0)return;
        if(ui.mode!=0){
            try{
                if(ui.mode==7 && game.log.recording())game.log.input(key);
                ui.key(key,main);due=0;
                if(ui.mode==7 && ui.action=='V' && (key==' ' || key=='X'))
                    turnDue=-1;
            }
            catch(IOException failure){abort();}
        }else if(key==' ' || key=='X')advance(key=='X');
    }
    private boolean here(int i){
        return i>=f.first(game.scene) && i<f.first(game.scene+1);
    }
    private int itemCheck(int p){
        if(f.op(p)==5)p++;
        return f.op(p)==0x81 && f.op(p+1)==0x25 && f.op(p+2)==0 &&
            f.arg(p,0)==f.arg(p+1,0)?p:0;
    }
    // Resolve once on entry/checkpoint. No scanning the script table while walking.
    private void select(){
        trigger=0;
        if(part==0)return;
        int id=episode.requiredItem(this);
        if(id!=0){
            int p=itemCheck(game.files.property(id,2));
            if(p!=0){
                int i=f.arg(p,0);
                if(here(i) && f.visible(i) && episode.checkpoint(i,f.arg(p+1,1))==part+1)trigger=i;
            }
            return;
        }
        for(int i=f.first(game.scene),end=f.first(game.scene+1);i<end;i++){
            if(f.visible(i) && f.mode[i]!=0 && episode.checkpoint(i,f.script(i))==part+1){
                trigger=i;return;
            }
        }
    }
    void begin(int actor,int address,int next)throws IOException{
        game.departure.clear();world.clear();
        main.start(address,actor,false);
        frame.transfer(this,false);
        who=actor;pc=entry=address;target=next;itemEntry=0;
        portrait=0;style=60;budget=world.live()?65536:LIMIT;success=true;party.equipped=-1;
        fast=blackout=ending=false;side=next==0;due=moveDue=0;
        game.freeze(actor);
    }
    boolean shop(int event){
        return game.scene==12 && event==198 && f.script(event)==7763 && f.op(7767)==0x26;
    }
    boolean passage(int event)throws IOException{
        if(!f.visible(event) || f.mode[event]==0)return false;
        boolean fight=episode.encounter(this,event);
        boolean optional=part>0 && (f.pickup(event)!=0 || episode.optional(this,event));
        if(!optional && !episode.passage(this,event) && !shop(event) && !fight)return false;
        begin(event,f.script(event),0);encounter=fight;return true;
    }
    void wake()throws IOException{
        int address=FieldData.u(f.scenes,2);
        FieldData.check(episode.checkpoint(0,address)==1);
        game.enter(1,tile(address+2,0),tile(address+2,1),0);
        begin(0,address,1);tick(System.currentTimeMillis());
    }
    private int tile(int at,int axis)throws IOException{
        FieldData.check(f.op(at)>=0);
        int a=f.arg(at,axis),half=f.arg(at,2);
        FieldData.check(half<2 && a<(axis==0?64:128));
        return (a*2+half)*(axis==0?16:8);
    }
    int goal(){return episode.goal(this);}
    String hint(){return world.live()?world.hint():episode.hint(this);}
    boolean usable(int id){return world.live()?world.usable(id):episode.requiredItem(this)==id && items.count(id)>0;}
    private boolean close(int i,int radius){
        return here(i) && f.visible(i) && f.distance(i,game.x,game.y)<=32*radius+16;
    }
    // Share the script's 0x81 range check with contextual item shortcuts.
    boolean itemTarget(int i,int range){
        return here(i) && f.visible(i) &&
            (f.distance(i,game.x+FieldData.dx(game.dir),game.y+FieldData.dy(game.dir))<range*32+16 ||
             (world.live() && f.distance(i,game.x,game.y)<=Math.max(48,range*32+16)));
    }
    boolean useItem(int id)throws IOException{
        if(world.live())return world.use(id,party.leader());
        int i=trigger;
        if(i==0 || !usable(id))return false;
        int address=game.files.property(id,2),p=itemCheck(address);
        if(p==0 || i!=f.arg(p,0) || !close(i,f.arg(p,1)))return false;
        begin(i,address,part+1);itemEntry=f.arg(p+1,1);
        game.dir=FieldData.facing(f.nx[i]-game.x,f.ny[i]-game.y);
        return true;
    }
    boolean contact(boolean manual)throws IOException{
        if(world.live())return world.contact(manual,game.x,game.y,false);
        if(part==16 && game.scene==5 && manual && close(117,3) && f.script(117)==5925){
            world.board();return true;
        }
        // Trigger only the scene root installed by this episode. Generic map
        // visits and restoring an already completed save do not replay it.
        int hook=f.sceneEntry(game.scene,1);
        if(part>0 && hook>0 && episode.checkpoint(0,hook)==part+1){
            begin(0,hook,part+1);return true;
        }
        int i=trigger;
        if(i==0 || episode.requiredItem(this)!=0)return false;
        int mode=f.mode[i];
        int range=mode>=4?(mode-4)*32+16:manual?Math.max(49,mode*32+1):0;
        if(mode==0 || !f.visible(i) || f.distance(i,game.x,game.y)>=range)return false;
        int next=episode.checkpoint(i,f.script(i));
        if(next!=part+1)return false;
        begin(i,f.script(i),next);
        game.dir=FieldData.facing(f.nx[i]-game.x,f.ny[i]-game.y);
        if(f.obj(i,9)==3){game.face[i]=(game.dir+2)%4;game.autoStep[i]=0;}
        return true;
    }
    void advance(boolean skip){
        if(skip){fast=true;game.talk=null;game.departure.clear();game.music.stopEffects();}
        else if(game.talk!=null){
            try{
                boolean next=game.talk.next(game.map.data);
                pc=main.pc=game.talk.pc;
                if(next)return;
                game.talk=null;
            }catch(IOException e){abort();return;}
        }
        due=0;
    }
    private void track(int i,int address)throws IOException{
        int slot=-1;
        for(int j=0;j<ACTORS;j++){
            if(ids[j]==i){slot=j;break;}
            if(slot<0 && ids[j]==0)slot=j;
        }
        if(address==0){
            if(slot>=0 && ids[slot]!=0){ids[slot]=0;active--;}
            return;
        }
        FieldData.check(slot>=0 && here(i));
        tracks[slot].start(address,i,true);
        if(ids[slot]==0)active++;
        ids[slot]=i;wait[slot]=0;
    }
    private void state(int i,int value)throws IOException{
        int previous=f.state[i];
        f.state[i]=(short)value;
        if(!here(i))return;
        int auto=f.obj(i,5);
        if(!world.live() && previous<=0 && f.state[i]>0 && (f.op(auto)==0x10 || f.op(auto)==0x11))
            track(i,auto);
        for(int j=f.first(game.scene),end=f.first(game.scene+1);j<end;j++){
            int p=f.obj(j,5);
            if(f.op(p)==0x6f && f.arg(p,0)==i && f.arg(p,1)==value)f.state[j]=(short)value;
        }
    }
    private static int step(int delta,int max){
        return Math.min(max,Math.max(-max,delta));
    }
    private void position(int i,int x,int y)throws IOException{
        FieldData.check(x>=0 && x<2048 && y>=0 && y<2048);
        f.nx[i]=x;f.ny[i]=y;
    }
    // Shared mutations and conditions for foreground and automatic scripts.
    void event(ScriptVm v,int op)throws IOException{
        int a=v.a,b=v.b,c=v.c,i;
        if(world.live() && a==0 && (op==0x16 || op==0x24 || op==0x25 || op==0x49))return;
        if(!world.live() && (op==0x13 || op==0x16 || op==0x24) && a!=65535 && !here(v.event(a))){
            if(op==0x24 && b!=0)v.address(b);
            if(op==0x13)FieldData.check(b<2048 && c<2048);
            f.defer(v.at);
            if(op==0x24)return;
        }
        switch(op){
        case 0x0b:case 0x0c:case 0x0d:case 0x0e:
            i=v.event(v.actor);int d=op-11;
            game.face[i]=d;game.autoStep[i]++;
            position(i,f.nx[i]+FieldData.dx(d)/4,f.ny[i]+FieldData.dy(d)/4);break;
        case 0x0f:
            i=v.event(v.actor);
            if(a<4)game.face[i]=a;
            if(b!=65535)game.autoStep[i]=b;break;
        case 0x10:case 0x11:case 0x7c:case 0x82:
            i=v.event(v.actor);
            int dx=tile(v.at,0)-f.nx[i],dy=tile(v.at,1)-f.ny[i];
            if(dx==0 && dy==0){game.autoStep[i]=0;break;}
            int speed=op==0x82?8:op==0x7c?4:op==16?2:1;
            position(i,f.nx[i]+step(dx,speed*2),f.ny[i]+step(dy,speed));
            game.face[i]=FieldData.facing(dx,dy);game.autoStep[i]++;v.pc=v.at;break;
        case 0x12:position(v.event(a),game.x+(short)b,game.y+(short)c);break;
        case 0x13:position(v.event(a),b,c);break;
        case 0x14:
            i=v.event(v.actor);game.face[i]=0;game.autoStep[i]=a;break;
        case 0x16:
            i=v.event(a);game.face[i]=b&3;game.autoStep[i]=c;break;
        case 0x24:
            i=v.event(a);
            if(world.live()){world.install(i,b);break;}
            int motion=v==main?episode.motion(this,i,b):Episode.NORMAL;
            if(motion==Episode.DEPART){
                // Hold the speaker in place across pages AND inter-page waits.
                track(i,0);exitActor=i;exitScript=b;
            }else{
                track(i,b);
                if(motion==Episode.APPROACH)approaching=true;
            }
            break;
        case 0x25:f.changed[v.event(a)]=b==0?-1:v.address(b);break;
        case 0x40:if(a!=0)f.mode[v.event(a)]=b;break;
        case 0x49:state(v.event(a),b);break;
        case 0x4b:f.vanish[v.event(v.actor)]=-15;break;
        case 0x4c:
            i=v.event(v.actor);
            int range=party.data[Party.CHASE]*(a==0?8:a)*32;
            if(range>0 && f.distance(i,game.x,game.y)<range){
                int xx=game.x-f.nx[i],yy=game.y-f.ny[i],n=b==0?4:Math.min(16,b);
                int tx=f.nx[i]+step(xx,n*2),ty=f.ny[i]+step(yy,n);
                int gridY=(ty+4)&~7,gridX=((tx+8-((gridY&8)*2))&~15)+((gridY&8)*2);
                if(c!=0 || !game.map.data.blocked(gridX,gridY)){
                    position(i,tx,ty);game.face[i]=FieldData.facing(xx,yy);game.autoStep[i]++;
                }
            }
            break;
        case 0x52:
            i=v.event(v.actor);f.state[i]=-f.state[i];f.vanish[i]=a==0?800:a;break;
        case 0x6d:
            FieldData.check(a>0 && a<=f.worldScenes);
            if(b!=0 || c==0)f.world[3*a+1]=b==0?1:1+v.address(b);
            if(c!=0 || b==0)f.world[3*a+2]=c==0?1:1+v.address(c);
            break;
        case 0x7d:i=v.event(a);position(i,f.nx[i]+(short)b,f.ny[i]+(short)c);break;
        case 0x7e:f.layer[v.event(a)]=(short)b;break;
        case 0x84:
            int gx=game.x+FieldData.dx(game.dir),gy=game.y+FieldData.dy(game.dir);
            if(!here(a) || game.map.data.blocked(gx,gy) || f.occupied(game.scene,gx,gy)){
                success=false;v.branch(c);
            }else{position(a,gx,gy);state(a,b);}
            break;
        case 0x90:
            f.world[f.scriptSlot(a,c)]=1+(b==0?0:v.address(b));break;
        case 0x99:
            i=a==65535?game.scene:a;
            FieldData.check(i>0 && i<=f.worldScenes && b>0 && b<game.files.maps.maps.length &&
                game.files.maps.maps[b]!=null);
            f.world[i*3]=1+b;
            if(i==game.scene){game.map.load(b);effects.palette();}
            break;
        case 0x6c:
            i=v.event(a==0?v.actor:a);position(i,f.nx[i]+(short)b,f.ny[i]+(short)c);
            if(f.obj(i,9)!=0)game.autoStep[i]++;break;
        case 0x6f:
            if(f.state[v.event(a)]==(short)b)f.state[v.event(v.actor)]=(short)b;break;
        case 0x83:
            i=v.event(v.actor);
            if(!here(a) || f.distance(a,f.nx[i],f.ny[i])>=b*32+16)v.branch(c);
            break;
        case 0x87:game.autoStep[v.event(v.actor)]++;break;
        case 0x94:if(f.state[v.event(a)]==(short)b)v.branch(c);break;
        case 0x95:if(game.scene==a)v.branch(b);break;
        case 0x9a:
            FieldData.check(a>0 && a<=b && b<f.limit && b-a<64);
            for(i=a;i<=b;i++)state(i,c);
            break;
        default:throw new IOException("Unsupported event");
        }
    }
    private void move(int slot)throws IOException{
        if(wait[slot]>0){FieldData.check(--budget>=0);wait[slot]--;return;}
        ScriptVm v=tracks[slot];
        // A nested door call may finish synchronously, but never monopolize a frame.
        for(int n=0;n<4;n++){
            FieldData.check(--budget>=0);
            int op=v.step();
            if(op==ScriptVm.END){ids[slot]=0;active--;return;}
            // Ding's reaction (593) returns to the ambient chopping loop.
            // Journey already owns this idle animation outside conversations.
            if(op==ScriptVm.MORE && !v.nested() && f.op(v.at)==2 && v.b==0 &&
               v.pc==583 && f.obj(ids[slot],5)==v.pc){
                ids[slot]=0;active--;return;
            }
            // Hand a repeating, stationary facing loop back to the field.
            if(op==ScriptVm.MORE && f.op(v.at)==2 && !v.nested() && v.b==0 &&
               f.op(v.pc)==15 && f.op(v.pc+1)==2 && f.arg(v.pc+1,0)==v.pc && f.arg(v.pc+1,1)==0){
                int d=f.arg(v.pc,0),pose=f.arg(v.pc,1);
                if(d<4)game.face[ids[slot]]=d;
                if(pose!=65535)game.autoStep[ids[slot]]=pose;
                ids[slot]=0;active--;return;
            }
            if(op==9){wait[slot]=Math.max(0,v.a-1);return;}
            if(op!=ScriptVm.MORE)event(v,op);
            if(ids[slot]==0 || (!v.nested() && op!=ScriptVm.MORE) || v.pc==v.at)return;
            if(!v.nested()){
                int code=f.op(v.at);
                if(code!=3 && code!=6)return;
            }
        }
    }
    boolean moving(){return active!=0;}
    private void abort(){
        game.log.finish(BattleLog.ABORT,main.at);
        world.failed();game.departure.clear();frame.transfer(this,true);
        int bad=main.at;clear();game.freeze(0);game.message("Script "+bad+" stopped");
    }
    private void finish()throws IOException{
        if(world.live()){
            boolean save=world.important;
            boolean shown=battle.rules.film.available;
            int reward=battle.reward,xp=battle.experience,levels=battle.levels;
            clear();game.freeze(0);world.clear();
            if(!shown && (levels>0 || reward>0 || xp>0))game.message((levels>0?"升級  ":"勝利  ")+reward+" 文  經驗 "+xp);
            if(save)game.checkpoint();
            return;
        }
        if(who>0 && main.resume!=0 && f.script(who)==entry)f.changed[who]=main.resume;
        if(who==0 && part>0 && main.resume!=0 && f.sceneEntry(game.scene,1)==entry)
            f.world[3*game.scene+1]=main.resume+1;
        boolean save=!side;
        if(save){
            FieldData.check(target==part+1 && episode.valid(target,hero,items));
            part=target;
            if(who==episode.keeper()){innX=f.nx[who];innY=f.ny[who];}
        }
        int result=encounter?battle.result:Combat.PLAY;
        boolean shown=battle.rules.film.available;
        int reward=encounter?battle.reward:0;
        clear();game.freeze(0);select();
        if(result==Combat.WON && !shown)game.message("勝利  "+reward+" 文");
        else if(result==Combat.ESCAPED)game.message("已逃離");
        if(save)game.checkpoint();
    }
    long nextTick(long now){
        if(battleFade!=0 || ui.mode==7 && game.talk==null)return turnDue;
        if(waiting())return Long.MAX_VALUE;
        if(effects.busy())return fast?now:effects.next();
        if(game.talk!=null)return Long.MAX_VALUE;
        if(fast || (ending && exitActor!=0))return now;
        if(ending)return moving()?moveDue:now;
        if(due<=now)return now; // zero means indefinite sleep to the canvas
        return moving()?Math.min(due,moveDue):due;
    }
    boolean tick(long now){
        try{return run(now);}
        catch(IOException e){abort();return true;}
    }
    // Some same-room triggers stage the hero at a fixed mark before a
    // dialogue. Interpolate only local placements, never a map entrance,
    // screen cut, or long warp. The VM advances the instruction exactly once.
    private boolean stage(int x,int y,boolean align,boolean dark,long now){
        int distance=Math.abs(game.x-x)+2*Math.abs(game.y-y);
        if(fast || dark || pendingScene!=0 || !here(who) || world.used!=0 ||
            distance<24 || distance>128 || f.op(main.at+1)==0x59 ||
            f.op(main.at+1)==0x51 || f.op(main.at+1)==0x73)return false;
        slideX=x;slideY=y;slidePose=pose;slideDir=game.dir;
        sliding=true;alignAfter=align;
        slide(now);return true;
    }
    private boolean slide(long now){
        int dx=slideX-game.x,dy=slideY-game.y;
        if(!fast && (Math.abs(dx)>4 || Math.abs(dy)>2)){
            game.dir=FieldData.facing(dx,dy);
            game.x+=step(dx,4);game.y+=step(dy,2);
            pose=game.dir*3+1+((game.x/8+game.y/8)&1);
            due=now+30;return true;
        }
        game.x=slideX;game.y=slideY;game.dir=slideDir;pose=slidePose;
        if(alignAfter)party.align(game);
        sliding=false;return false;
    }
    private boolean run(long now)throws IOException{
        if(battleFade!=0){
            if(now<turnDue)return false;
            // The black frame was already flushed on the previous tick.
            // Leave the field script parked at its original battle operands.
            if(battleFade==Shade.BLACK){
                game.log.event(BattleLog.LOAD,main.a);
                battle.apply(main,7);
                ui.open(7,main);
                game.log.event(BattleLog.READY,battle.id[0]);
            }
            if(++battleFade==2*Shade.BLACK){
                battleFade=0;
                game.log.event(BattleLog.BRIGHT,party.data[Party.BGM]);
                game.awaitEntry=battle.running && game.audio.score();
            }
            turnDue=now+(battleFade==Shade.BLACK?55:battleFade==0?50:28);
            return true;
        }
        if(game.talk!=null || (ui.mode!=7 && waiting()))return false;
        if(ui.mode==7){
            if(turnDue<0 && ui.action=='V'){turnDue=now+2100;return false;}
            if(now<turnDue)return false;
            BattleView view=battle.rules.film;
            boolean idle=ui.action!='V' && waiting() && battle.rules.hp(battle.turn)>0;
            boolean visual=!idle || view.idleChanges(ui);
            ui.tick(main);
            if(game.log.recording())game.log.step(battle);
            int span=view.busy()?view.period:50;
            if(view.fading()){
                // Do not make initiative or spell timing depend on flush speed.
                // A slow device may catch up only inside a palette transition.
                int missed=0;
                while(now-turnDue>=span && view.step+1<view.transitionEnd() && ++missed<=6){
                    turnDue+=span;
                    view.tick();span=view.period;
                }
                turnDue=Math.max(now+1,turnDue+span);
            }else turnDue=ui.action=='V'?now+(battle.growth.shown==0?3000:2100):Math.max(turnDue+span,now+Math.min(span,10));
            return visual;
        }
        if(effects.busy())return effects.update(now,fast);
        effects.resumeScript();
        if(world.live() && !battle.running && battle.result==Combat.LOST && (!battle.scriptedEnd && battle.loss==40091)){
            frame.transfer(this,true);world.failed();clear();game.freeze(0);game.message("戰敗  已回復");return true;
        }
        if(encounter && !battle.running && battle.result==Combat.LOST){
            frame.transfer(this,true);clear();game.freeze(0);game.message("戰敗  已回復");return true;
        }
        int start=budget;
        boolean redraw=false;
        // Reserve space for a complete pass over the active cursors. This keeps
        // frame pacing independent of the order in which the actors were added.
        while(start-budget+4*active<SLICE){
            boolean leaving=ending && exitActor!=0;
            if(active!=0 && (fast || leaving || now>=moveDue)){
                effects.pulse();
                moveDue=now+Departure.STEP_MS;
                // A track can start another track. Only spend the slots reserved
                // at the beginning of this pass, even if the active set grows.
                int pending=active;
                for(int j=0;j<ACTORS && pending>0;j++){
                    if(ids[j]!=0){pending--;move(j);}
                }
                if(leaving && !fast)game.departure.sample(game);
                redraw=true;
            }
            if(!fast && now<due)return redraw;
            if(world.delay>0){
                budget--;world.pulse();world.delay--;effects.pulse();
                if(!fast){due=now+55;return true;}
                continue;
            }
            if(sliding && slide(now))return true;
            boolean dark=blackout;
            blackout=false;
            if(ending){
                if(!moving()){
                    if(pendingScene!=0){
                        int hook=f.sceneEntry(pendingScene,1);pendingScene=0;
                        if(hook!=0){main.start(hook,0,false);pc=hook;ending=false;continue;}
                    }
                    finish();return true;
                }
                if(!fast && !leaving)return redraw;
                continue;
            }
            FieldData.check(--budget>=0);
            int op=main.step();
            pc=main.pc==0?main.at:main.pc;
            if(op==ScriptVm.MORE)continue;
            if(op==ScriptVm.END){
                if(world.live()){
                    world.commitCursor(main,entry);
                    if(world.follow>0){
                        int npc=world.follow;world.follow=0;
                        if(f.visible(npc) && f.script(npc)>0){
                            world.owner=npc;entry=pc=f.script(npc);main.start(entry,npc,false);
                            world.lock(npc);continue;
                        }
                    }
                    if(pendingScene>0){
                        int scene=pendingScene;pendingScene=0;
                        int x=world.arrivalX<0?game.x:world.arrivalX;
                        int y=world.arrivalX<0?game.y:world.arrivalY;
                        game.enter(scene,x,y,game.dir);
                        int hook=f.sceneEntry(scene,1);
                        boolean fade=world.travel && !fast && game.returnFade!=Shade.BLACK && f.op(hook)!=0x51;
                        world.travel=false;world.arrivalX=-1;
                        if(hook!=0){
                            world.owner=-scene;entry=pc=hook;main.start(hook,0,false);
                        }
                        if(fade){
                            int music=landingMusic(scene);
                            if(music>0)game.fieldMusic=music;
                            ending=hook==0;effects.arrive(now);return true;
                        }
                        if(hook!=0)continue;
                    }
                    finish();return true;
                }
                if(itemEntry!=0){
                    FieldData.check(f.script(who)==itemEntry && episode.checkpoint(who,itemEntry)==target);
                    main.start(itemEntry,who,false);pc=entry=itemEntry;itemEntry=0;continue;
                }
                if(side && main.resume!=0 && f.mode[who]==4){
                    f.changed[who]=pc=entry=main.resume;main.start(entry,who,false);continue;
                }
                if(exitActor!=0){
                    FieldData.check(active==0 && pendingScene==0);
                    track(exitActor,exitScript);
                    if(!fast)game.departure.begin(game,exitActor);
                }
                ending=true;continue;
            }
            int kind=ScriptVm.kind(op);
            FieldData.check(kind!=ScriptVm.UNHANDLED);
            if(world.live() && (op==0x25 || op==0x6d || op==0x75 || op==0x1f || op==0x20 ||
                (op==0x07 && main.c==0) || op==0x99 || op==0x9a))world.important=true;
            if(kind==ScriptVm.PARTY){party.apply(this,main,op);pc=main.pc==0?main.at:main.pc;continue;}
            if(kind==ScriptVm.BATTLE){
                if(op==7){
                    game.log.begin(this,main.at,main.a);
                    fast=false;battleFade=1;turnDue=now+28;
                    game.stopMotion();
                    game.enterBattle();
                    return true;
                }
                battle.apply(main,op);
                pc=main.pc==0?main.at:main.pc;continue;
            }
            if(kind==ScriptVm.INTERACTION){
                if(op==0x4e){game.scriptLoad();clear();return true;}
                if(op==0xa0){clear();world.done=true;game.scriptEnd();return true;}
                ui.open(op,main);fast=false;return true;
            }
            if(kind==ScriptVm.DISPLAY){
                if(op==0x50 && pendingScene!=0 && world.live())world.travel=true;
                // A post-battle fade immediately following the result shares
                // the already black frame. Preserve all palette/scene changes.
                boolean covered=game.returnFade==Shade.BLACK &&
                    (op==0x50 || op==0x51 || op==0x73 || op==0x9b);
                effects.execute(op,main,fast || covered,now);
                if(effects.busy())return true;
                continue;
            }
            // DOS 0x78 has no defined operands or known visible effect.
            if(kind==ScriptVm.RESERVED){FieldData.check((main.a|main.b|main.c)==0);continue;}
            int a=main.a,b=main.b,c=main.c;
            redraw=true;
            switch(op){
            case 65535:
                if(fast)break;
                if(approaching && moving()){
                    // A slow frame must not make the speaker drift between pages.
                    pc=main.pc=main.at;due=moveDue;return redraw;
                }
                approaching=false;
                if(dialogue==null)dialogue=new Talk(f,who,game.art,game.files.parts[Banks.RGM]);
                dialogue.page(main.at,style,portrait);
                if(dialogue.next(game.map.data))game.talk=dialogue;
                pc=main.pc=dialogue.pc;return true;
            case 0x1e:
                int sum=cash+(short)a;
                if(sum<0)main.branch(b);
                else{FieldData.check(sum<=999999);cash=sum;}
                break;
            case 0x1f:if(a==0 && world.live())break;items.change(a,b==0?1:(short)b);break;
            case 0x20:
                int amount=b==0?1:b;
                if(items.count(a)>=amount)items.change(a,-amount);
                else if(world.live() && items.count(a)+party.equipped(a)>=amount){
                    for(int j=0;j<party.data[Party.COUNT] && items.count(a)<amount;j++){
                        int role=party.data[Party.MEMBERS+j];
                        for(int k=11;k<=16 && items.count(a)<amount;k++)
                            if(party.stat(role,k)==a)party.changeEquipment(items,role,k,0);
                    }
                    items.change(a,-amount);
                }else if(c!=0 || !world.live())main.pc=main.address(c);
                else success=false;
                break;
            case 0x58:if(items.count(a)<(short)b)main.branch(c);break;
            case 0x8f:cash/=2;break;
            case 0x05:case 0x09:case 0x85:
                if(world.live() && op==9){world.delay=Math.max(1,a);break;}
                if(!fast){effects.pulse();due=now+(op==5?60:Math.min(20,Math.max(1,a))*80);return true;}
                break;
            case 0x15:
                FieldData.check(c<5);game.dir=a&3;party.pose[c]=game.dir*3+b;
                if(c==0)pose=party.pose[c];break;
            case 0x3b:case 0x3c:case 0x3d:case 0x3e:style=op;portrait=a;break;
            case 0x43:game.fieldMusic=a;break;
            case 0x38:
                int teleport=f.sceneEntry(game.scene,2);
                if(battle.running || teleport==0){success=false;main.branch(a);}
                else{success=true;main.call(teleport,main.actor);}
                break;
            case 0x41:success=false;break;
            case 0x59:
                if(world.live()){
                    FieldData.check(a>=1 && a<=f.worldScenes);
                    pendingScene=a;
                    effects.cameraX=effects.cameraY=0;
                    break;
                }
                if(game.scene!=a){
                    game.enter(a,game.x,game.y,game.dir);
                    pendingScene=a;effects.cameraX=effects.cameraY=0;
                }
                break;
            case 0x7f:
                if(a==0 && b==0){effects.cameraX=effects.cameraY=0;}
                else if(c==65535){effects.cameraX=a*32-game.x;effects.cameraY=b*16-game.y;}
                else{
                    if(pan!=main.at){pan=main.at;panLeft=Math.max(1,(short)c);}
                    effects.cameraX+=(short)a;effects.cameraY+=(short)b;
                    if(--panLeft>0)main.pc=main.at;else pan=0;
                    if(!fast){due=now+50;pc=main.pc;return true;}
                }
                break;
            case 0x6e:
                party.follow(game.x,game.y,game.dir);party.data[Party.LEVEL]=(short)c*8;
                int nextX=game.x+(short)a,nextY=game.y+(short)b;
                FieldData.check(nextX>=0 && nextX<2048 && nextY>=0 && nextY<2048);
                if(stage(nextX,nextY,false,dark,now))return true;
                game.x=nextX;game.y=nextY;
                break;
            case 0x46:
                // A door can encode either order of 46/59. Keep the old
                // camera steady while it darkens, then place the party once.
                if(world.live() && (f.op(main.at+1)==0x59 || f.op(main.at-1)==0x59)){
                    world.arrivalX=tile(main.at,0);world.arrivalY=tile(main.at,1);
                }else{
                    int markX=tile(main.at,0),markY=tile(main.at,1);
                    if(stage(markX,markY,true,dark,now))return true;
                    game.x=markX;game.y=markY;party.align(game);
                }
                break;
            case 0x70:case 0x7a:case 0x7b:case 0x3f:case 0x44:case 0x97:
                int dx=tile(main.at,0)-game.x,dy=tile(main.at,1)-game.y;
                boolean riding=op==0x3f || op==0x44 || op==0x97;
                if(dx==0 && dy==0){pose=game.dir*3;break;}
                if(!riding)game.dir=FieldData.facing(dx,dy);
                int speed=op==0x97 || op==0x7b?8:op==0x7a || op==0x44?4:2;
                int sx=step(dx,speed*2),sy=step(dy,speed);
                if(world.live())world.pulse();
                if(riding){
                    int ride=main.event(main.actor);
                    position(ride,f.nx[ride]+sx,f.ny[ride]+sy);
                    party.ride(sx,sy);
                    pose=game.dir*3;
                }else{
                    party.follow(game.x,game.y,game.dir);
                    pose=game.dir*3+1+((game.x/4)&1);
                }
                game.x+=sx;game.y+=sy;pc=main.pc=main.at;
                if(!fast){due=now+55;return true;}
                break;
            case 0x81:
                if(!itemTarget(a,b)){
                    success=false;main.branch(c);
                }else{
                    success=true;
                    if(b>0)f.mode[a]=5+b;
                    if(world.live()){
                        if(b!=0)world.follow=a;game.dir=FieldData.facing(f.nx[a]-game.x,f.ny[a]-game.y);
                    }
                }
                break;
            default:
                event(main,op);
                if(!fast && ((op>=11 && op<=17) || op==0x7c || op==0x82)){due=now+42;pc=main.pc;return true;}
            }
            pc=main.pc==0?main.at:main.pc;
        }
        // Fast-forward yields to keys/lifecycle events without painting intermediate frames.
        return !fast && !(ending && exitActor!=0) && redraw;
    }
}
