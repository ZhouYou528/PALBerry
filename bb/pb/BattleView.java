package pb;
import javax.microedition.lcdui.Graphics;
import java.io.IOException;

/** The game clock advances poses. Painting never consumes a turn, a random
 * draw, a sound cue or a frame. Positions are centre/bottom in DOS pixels. */
final class BattleView {
    final Classic q;
    final Combat b;
    private final Party p;
    private final int[] d;
    DuelSurface screen;
    boolean available;
    private final int[] x=new int[8],y=new int[8],pose=new int[8],tone=new int[8],
        old=new int[8],idle=new int[5],idles=new int[5],speed=new int[5],origX=new int[8],
        origY=new int[8],sprite=new int[8],life=new int[8],
        popup=new int[8],born=new int[8],left=new int[8],top=new int[8];
    private final byte[][] images=new byte[8][];
    private final byte[] effects;
    private static final int[] PX={240,200,256,180,234,270},PY={170,176,152,180,170,146};
    private static final int[] KICK={8,4,6},RUN={4,7,9,10};
    int action,step,length,clock,actor,target,ref,hit,period;
    private int sound,sound2,soundAt,fireAt,pre,spell,delay,repeats,wave,shape,summonAt,guard,stagger;
    private int waveBase,flash,beat;
    int quake,amplitude;
    private boolean settled;
    int menuStart;
    // Cosmetic scatter has its own generator. Rendering extra times cannot
    // change damage, loot or the sequence of actions in the following turn.
    private int motion;
    void windStart(int seed){motion=seed;}
    private int entering,fallen;
    int cueSerial,cueId;
    private final int[] downX=new int[3],downY=new int[3];
    private int driftX,driftY,fadeAt,label;
    int returnAt;
    private static final int APPEAR=24, BLEND=84;
    private int ambient,summonRate;
    private static final int[] JOIN_X={216,244,274},JOIN_Y={158,172,186};
    private int cursorInk(){
        // DOS cycles six bright entries every ~110 ms. Derive the phase
        // from game ticks so repaints cannot make the highlight run faster.
        return 249+(5+((clock-menuStart)*5)/11)%6;
    }
    private boolean special;
    private byte[] magic,god;
    BattleView(Classic rules){
        q=rules;b=q.b;p=q.p;d=q.d;effects=p.files.parts[Banks.DATA][10];
    }
    void clear(){
        if(screen!=null)screen.release();
        for(int i=0;i<3;i++)downX[i]=downY[i]=0;
        entering=fallen=cueSerial=cueId=0;
        action=step=clock=length=quake=beat=0;settled=available=false;magic=god=null;
        for(int i=0;i<8;i++){images[i]=null;popup[i]=0;}
    }
    boolean busy(){return action!=0;}
    void open()throws IOException{
        byte[][][] src=p.files.parts;
        if(src[Banks.FBP]==null||src[Banks.FIGHTERS]==null||src[Banks.ENEMIES]==null ||
           src[Banks.SPELLS]==null)return;
        if(!p.files.resident)b.story.game.releaseField(true);
        if(screen==null)screen=new DuelSurface(src,p.files.edition.codec);
        int field=d[Party.FIELD];
        screen.load(field,d[Party.PALETTE],d[Party.NIGHT]!=0);
        waveBase=field*12+2<=b.fields.length?MapData.word(b.fields,field*12):0;
        for(int i=0;i<5;i++){speed[i]=1;idle[i]=0;}
        available=true;sync();
    }
    private void sync()throws IOException{
        int n=d[Party.COUNT],base=n*(n-1)/2,last=b.slots-1;
        byte[] positions=p.files.parts[Banks.DATA][13];
        for(int i=0;i<5;i++){
            if(b.id[i]==0){images[i]=null;continue;}
            int row=p.files.property(b.id[i],0),a=(i*5+last)*4;
            origX[i]=MapData.word(positions,a);
            origY[i]=MapData.word(positions,a+2)+(short)b.value(i,5);
            if(images[i]==null || sprite[i]!=row){
                images[i]=screen.sprite(Banks.ENEMIES,row);
                sprite[i]=row;idle[i]=0;
                idles[i]=Math.max(1,b.value(i,0));speed[i]=Math.max(1,b.value(i,3));
            }
        }
        for(int i=0;i<n;i++){
            int f=p.special(q.role(i),1),j=5+i;
            if(images[j]==null || sprite[j]!=f)images[j]=screen.sprite(Banks.FIGHTERS,f);
            sprite[j]=f;origX[j]=PX[base+i];origY[j]=PY[base+i];
        }
        before();
    }
    int hp(int j){return j>=5?q.hp(j-5):b.hp[j];}
    void before(){
        for(int i=0;i<5+d[Party.COUNT];i++)old[i]=hp(i);
    }
    boolean changed(){
        for(int i=0;i<5+d[Party.COUNT];i++)if(old[i]!=hp(i))return true;
        return false;
    }
    private void audio(int id){
        if(id==0)return;
        cueSerial++;cueId=Math.abs((short)id);
        Music m=b.story.game.music;
        if(m!=null)m.effect(cueId);
    }
    private int attr(int index){return b.spellData(spell,index);}
    private int fx(int side){
        byte[] index=p.files.parts[Banks.DATA][11];
        int pos=4*sprite[actor]+2*side;
        return pos+2>index.length?0:MapData.word(index,pos);
    }
    int spellFrames(int row)throws IOException{
        if(!available)return 0;
        int n=DuelSurface.count(screen.sprite(Banks.SPELLS,b.spellData(row,0)));
        int tail=Math.min(n,Math.max(1,n-b.spellData(row,7)));
        return n+tail*Math.max(0,Math.min(32,b.spellData(row,8)))+Math.max(0,b.spellData(row,9));
    }
    private int interval(){return Math.max(10,Math.min(500,(attr(5)+5)*10));}
    // Save the outgoing indexed frame once. The new roster can then be
    // decoded once, even when the display has to catch up several ticks.
    void change(int who,int forms,int arrivals)throws IOException{
        position();
        screen.begin(waveBase,clock,0,0);
        for(int i=4;i>=0;i--)if(images[i]!=null && (arrivals&(1<<i))==0 && hp(i)>0)
            screen.actor(images[i],pose[i],x[i],y[i],0);
        partyLayer(false);
        screen.hold();
        sync();
        action=forms!=0?Classic.FORM:Classic.ARRIVE;
        actor=who;target=-1;step=0;magic=god=null;entering=arrivals;
        hit=fadeAt=0;length=returnAt=forms!=0?72:120;
        period=15;audio(forms!=0?47:212);
    }
    void action(int kind,int source,int dest,int id,boolean critical)throws IOException{
        if(!available)return;
        action=kind;actor=source<3?source+5:source-5;target=dest;ref=id;
        label=entering=fallen=0;motion=b.ai.dice;
        special=critical;driftX=driftY=step=0;magic=god=null;
        period=50;hit=flash=0;length=6;sound=sound2=wave=guard=stagger=0;soundAt=fireAt=-1;
        int r=actor>=5?q.role(actor-5):0;
        if(action==Classic.HIT){
            hit=8;length=14;sound=p.stat(r,critical?71:69);soundAt=4;
            sound2=p.stat(r,70);fireAt=7;
        }else if(action==Classic.ENEMY){
            guard=id;
            pre=q.enemyWarmup(actor);hit=q.enemyImpact(actor);
            length=hit+10;sound=b.value(actor,6);soundAt=0;
            if(target>=5 && old[target]>0 && hp(target)==0)fallen=1;
            sound2=critical && target>=5?p.stat(q.role(guard!=0?guard-1:target-5),73):b.value(actor,10);
            fireAt=hit;
        }else if(kind==Classic.CAST || kind==Classic.JOIN || kind==Classic.SORCERY){
            spell=p.magicRow(id);
            shape=attr(1);pre=kind==Classic.SORCERY?q.spellWarmup(actor):17;
            if(kind==Classic.JOIN)pre=21;
            soundAt=kind==Classic.SORCERY?1:kind==Classic.JOIN?2:6;
            sound=kind==Classic.SORCERY?b.value(actor,8):kind==Classic.JOIN?29:p.stat(r,72);
            if(shape==9){
                god=screen.sprite(Banks.FIGHTERS,10+attr(4));
                ambient=attr(8);summonRate=interval();
                summonAt=APPEAR+BLEND;
                pre=summonAt+Math.max(1,DuelSurface.count(god)-1);
                int next=attr(0);
                if(next>=0 && (next+1)*32<=b.spells.length)spell=next;
                shape=attr(1);
            }
            magic=screen.sprite(Banks.SPELLS,attr(0));
            int n=DuelSurface.count(magic);
            delay=Math.max(0,Math.min(n-1,attr(7)));
            repeats=Math.max(0,Math.min(32,attr(8)));
            stagger=Math.max(0,attr(9));
            wave=attr(10);
            hit=pre+Math.max(1,n+(n-delay)*repeats)+stagger;
            flash=shape==4 || shape==5?15:0;
            hit+=flash;
            fireAt=pre+delay;sound2=attr(15);length=hit+10;
        }else if(kind==Classic.ITEM || kind==Classic.THROW){
            hit=22;length=29;sound=p.stat(r,72);soundAt=6;sound2=28;fireAt=7;
            if(kind==Classic.THROW && b.casting>0){
                action(Classic.CAST,source,dest,b.casting,false);label=id;return;
            }
        }else if(kind==Classic.FLEE){hit=2;length=special?13:6;}
        else if(kind==Classic.STEAL){hit=5;length=10;}
        else if(kind==Classic.TICK)length=10;
        fadeAt=length;
        for(int i=0;i<5;i++)if(old[i]>0 && b.hp[i]==0 && images[i]!=null){
            length+=DuelSurface.DEFEAT_TICKS;
            break;
        }
        returnAt=length;
        if(action==Classic.JOIN)length+=8;
        if(god!=null)length+=BLEND;
        signal();
    }
    private boolean appearing(){return god!=null && step>=APPEAR && step<summonAt;}
    private boolean leaving(){return god!=null && step>=returnAt;}
    boolean fading(){return busy() && (step>=fadeAt && step<returnAt || appearing() || leaving());}
    int transitionEnd(){return appearing()?summonAt:leaving()?length:returnAt;}
    private void signal()throws IOException{
        if(magic!=null && b.blow!=0 && step>=(god==null?pre:summonAt) && step<hit){
            motion=ScriptVm.nextRoll(motion);
            int dx=(int)(((long)motion*Math.abs(b.blow)+(1<<23))>>>24);
            driftX+=b.blow<0?-dx:dx;
            // DOS derives vertical travel from the total displacement.
            driftY=driftX/2;
        }
        if(action==Classic.FORM || action==Classic.ARRIVE){
            period=step%5<2?16:15;
            return;
        }
        if(step==hit)numbers();
        if(action==Classic.ENEMY && step==hit+5)idle[actor]=0;
        if(label!=0 && step==pre-2)audio(27);
        if(step==soundAt)audio(sound);
        if(step==fireAt)audio(sound2);
        if(action==Classic.ENEMY && step==pre && step<hit)audio(b.value(actor,7));
        if(magic!=null && step>fireAt && step<hit-flash-stagger){
            int loop=DuelSurface.count(magic)-delay;
            if(loop>0 && (step-fireAt)%loop==0)audio(sound2);
        }
        if(step==hit+2)for(int i=5;i<5+d[Party.COUNT];i++)if(old[i]>0 && hp(i)==0)
            audio(p.stat(q.role(i-5),68));
        // A defeat cue belongs to the first dissolve tick. There can be
        // several dead enemies, but DOS has a single effect channel.
        if(step==fadeAt)for(int i=0;i<5;i++)if(old[i]>0 && b.hp[i]==0 && b.id[i]!=0){
            audio(b.value(i,9));break;
        }
        // 66 palette steps in about a second. Only this cosmetic transition
        // can skip intermediate ticks if the display misses a refresh.
        period=fading()?DuelSurface.DEFEAT_MS:
               god!=null && step<pre?(step<7?50:step<23?20:step==23?270:step==summonAt?165:summonRate):
               label!=0 && step>=6 && step<pre?45:flash>0 && step>=hit-flash && step<hit?40:
               magic!=null && step>=pre && step<hit?interval():
               magic!=null && actor>=5 && action!=Classic.JOIN && step>=6 && step<16?40:50;
    }
    // An idle battle still advances the original animation clock. Only
    // schedule a full composite when something on that tick actually moves.
    boolean idleChanges(Interaction ui){
        if(!available || ui.action=='C')return false;
        if(waveBase!=0 || quake!=0 || ui.targeting || (clock&1)!=0)return true;
        if(ui.action!=0 && (clock-menuStart)*5/11!=(clock-menuStart+1)*5/11)return true;
        for(int i=0;i<5;i++){
            if(images[i]!=null && idles[i]>1 && b.status[9*i+1]==0 && b.status[9*i+2]==0
                && (beat+1)%speed[i]==0)return true;
        }
        for(int i=0;i<8;i++)if(popup[i]!=0 && clock-born[i]<10)return true;
        return false;
    }
    void tick()throws IOException{
        clock++;if(quake>0)quake--;
        if(!available)return;
        if(!fading() && (!busy() || magic==null || step>=hit ||
            step<(god!=null?6:action==Classic.JOIN?19:pre))){
            beat++;
            for(int i=0;i<5;i++)if(images[i]!=null && b.status[9*i+1]==0 && b.status[9*i+2]==0 &&
                beat%speed[i]==0)idle[i]=(idle[i]+1)%idles[i];
        }
        if(!busy())return;
        if(++step>=length){
            if(b.result==Combat.WON){
                // Capture the last pose even if no paint ran on this tick.
                step--;position();settled=true;
            }
            if(fallen!=0){downX[target-5]=28;downY[target-5]=13;}
            for(int j=0;j<d[Party.COUNT];j++)if(q.hp(j)>0)downX[j]=downY[j]=0;
            fallen=entering=action=step=0;period=50;sync();
        }
        else signal();
    }
    private void position()throws IOException{
        for(int i=0;i<5+d[Party.COUNT];i++){
            x[i]=origX[i];y[i]=origY[i];tone[i]=0;
            life[i]=busy() && (step<hit || (action==Classic.ITEM && old[i]==0))?old[i]:hp(i);
            if(i<5){pose[i]=idle[i];continue;}
            int slot=i-5;
            if(life[i]==0){x[i]+=downX[slot];y[i]+=downY[slot];}
            pose[i]=life[i]<=0 && !q.state(slot,4)?2:q.state(slot,2) || life[i]<Math.min(100,d[42+q.role(slot)]/5)?1:q.guard[slot]!=0?3:0;
        }
        if(!busy() || action==Classic.FORM || action==Classic.ARRIVE)return;
        int a=actor,t=target,m=step-hit,k=step;
        if(action==Classic.HIT){
            if(k<4)pose[a]=7;
            else if(k<=12){
                int span=t>=3?(t-a+5)*8:0;
                pose[a]=k<7?8:9;
                x[a]=(t<0?150:x[t])-span+(k<6?64:k==6?54:k<9?38:40);
                y[a]=(t<0?100:y[t])+span+(k<6?20:k==6?18:k<9?14:15);
            }
            for(int i=0;i<5;i++)if(i==t || t<0){
                if(m==0)tone[i]=6;
                if(m>=2 && m<=5){int delta=KICK[Math.min(2,m-2)];x[i]-=delta;y[i]-=delta/2;}
            }
        }else if(action==Classic.ENEMY){
            int warm=b.value(a,1);
            if(k<2*warm)pose[a]=idles[a]+k/2;
            else if(k<pre || (k==pre && b.value(a,2)>0)){
                int back=Math.min(k+1,pre)-2*warm;
                x[a]-=back*2;y[a]-=back;
            }
            else if(m<=4){
                int f=idles[a]+warm-1+(Math.min(k,hit-1)-pre)/Math.max(1,b.value(a,4));
                pose[a]=Math.min(Math.max(0,f),DuelSurface.count(images[a])-1);
                x[a]=x[t]-44;y[a]=y[t]-16;
            }
            if(special && guard!=0 && k>pre && m<7){
                int j=4+guard;pose[j]=3;
                if(m>0 && m<=4){x[a]-=10;y[a]-=8;}
                x[j]=x[t]-(m>0?20:24);y[j]=y[t]-(m>0?10:12);
                if(m>=2){x[t]+=2;y[t]++;}
            }else if(guard==0 && t>=5){
                if(special && k>pre && m<6)pose[t]=3;
                if(!special && m>=0 && m<7){
                    pose[t]=old[t]<Math.min(100,d[42+q.role(t-5)]/5)?1:4;
                    if(m==0)tone[t]=6;
                }
                if(m>0 && m<7){x[t]+=m==1?8:10;y[t]+=m==1?4:5;}
                if(fallen!=0 && m>=7){
                    x[t]+=m==7?20:m==8?25:m==9?27:28;y[t]+=m==7?10:m==8?12:13;
                }
            }
        }else if(action==Classic.GUARD)pose[a]=3;
        else if(action==Classic.FLEE){
            if(special)for(int j=5;j<5+d[Party.COUNT];j++){x[j]+=step*16;y[j]+=step*8;pose[j]=k%2==0?0:3;}
            else{x[a]+=k*2;y[a]+=k;}
        }else if(action==Classic.STEAL){
            pose[a]=10;int n=Math.min(5,k);
            x[a]=x[t]+64-(t-a+5)*8-8*n-n*(n-1)/2;y[a]=y[t]+22+(t-a+5)*8-n*4;
            if(n==5)tone[t]=6;
        }else if(action==Classic.ITEM || action==Classic.THROW){
            pose[a]=k<6?0:5;x[a]-=RUN[Math.min(k,3)];y[a]-=Math.min(k+2,4);
            if(k>=7 && k<hit && t>=0)tone[t]=Math.min(k-5,25-k);
        }else if(action!=Classic.TICK){
            if(a>=5){
                if(action==Classic.JOIN)formation(k,a);
                else{
                    int j=a;
                    x[j]-=RUN[Math.min(k,3)];y[j]-=Math.min(4,k+2);
                    pose[j]=k<6?0:k<fireAt?5:6;
                    if(god!=null && k>=8 && k<APPEAR)tone[j]=k-7;
                }
            }else if(k<pre && b.value(a,1)>0)pose[a]=idles[a]+Math.min(k/2,b.value(a,1)-1);
            if(magic!=null && k>=(god==null?pre:summonAt) && k<hit && b.blow!=0){
                for(int j=a<5?5:0;j<(a<5?5+d[Party.COUNT]:5);j++){
                    x[j]+=driftX;y[j]+=driftY;
                }
            }
            if(action==Classic.SORCERY && k>=pre && m<0)
                for(int j=0;j<d[Party.COUNT];j++)if((q.defended&(1<<j))!=0)pose[j+5]=3;
            if(flash!=0){
                int phase=m+flash;
                if(phase>0 && m<0)for(int j=5;j<5+d[Party.COUNT];j++){
                    if(j==t || shape==5)tone[j]=Math.min(phase+1,19-phase);
                }
                if(m>=7)for(int j=5;j<5+d[Party.COUNT];j++){
                    x[j]=origX[j];y[j]=origY[j];pose[j]=q.hp(j-5)==0?2:q.low(j-5)?1:0;
                }
            }
            for(int j=0;j<(action==Classic.JOIN?5:5+d[Party.COUNT]);j++)if(hp(j)<old[j] && m>=0 && m<7){
                if(j<5){
                    int add=(m&1)==0?8>>(m/2):0;
                    if(m<2)tone[j]=6;
                    x[j]-=add;y[j]-=add/2;
                }else{
                    if(m<3)tone[j]=6;
                    pose[j]=4;x[j]+=8-(8>>m);y[j]+=4-(4>>m);
                }
            }
        }
    }
    // Each half-step rounds down, including when travelling to the left.
    // Reconstruct from the origin so that repainting cannot advance a pose.
    private void formation(int k,int lead){
        for(int j=5;j<5+d[Party.COUNT];j++){
            int place=j==lead?0:j<lead?j-4:j-5;
            for(int m=0;m<6 && m<k;m++){
                x[j]=(x[j]+JOIN_X[place])>>1;y[j]=(y[j]+JOIN_Y[place])>>1;
            }
            int begin=18-4*place;
            pose[j]=k<begin?0:k<begin+3?5:6;
            if(j==lead && pose[j]==5)tone[j]=6;
            if(k>=returnAt){
                pose[j]=0;
                for(int m=returnAt;m<=k;m++){
                    x[j]=(x[j]+origX[j])>>1;y[j]=(y[j]+origY[j])>>1;
                }
            }
        }
    }
    private void effect()throws IOException{
        if(!busy())return;
        if((action==Classic.ITEM || action==Classic.THROW) && step>=7 && step<hit)spellLabel();
        if(action==Classic.HIT && step>=7 && step<=9){
            int i=target;
            int x0=i<0?150:origX[i],y0=i<0?100:origY[i]-DuelSurface.height(images[i],idle[i])/3+10;
            if(special && i>=0){x0-=16;y0+=16;}
            screen.actor(effects,fx(1)*3+step-7,x0,y0,0);
            if(step==hit && i>=0)screen.actor(images[i],pose[i],x[i],y[i],tone[i]);
        }else if(magic!=null || god!=null){
            if(actor>=5 && (label!=0 || god!=null) && step>=7 && step<(god!=null?APPEAR:pre))spellLabel();
            if(actor>=5 && label==0 && action!=Classic.JOIN && god==null && step>=6 && step<16)
                screen.actor(effects,fx(0)*10+step+9,x[actor],y[actor],0);
            if(god!=null && step>=APPEAR && !leaving())deity();
            if(step<pre || step>=hit-flash || magic==null)return;
            int n=DuelSurface.count(magic),i=step-pre;
            if(i>=n)i=delay+(i-delay)%(n-delay);
            if(step>=hit-stagger)i=n-1;
            int dx=attr(2),dy=attr(3);
            if(shape==1){
                // Back to front. The three spell sprites overlap.
                for(int j=2;j>=0;j--){
                    int cx=j==0?70:j==1?100:160,cy=j==0?140:j==1?110:100;
                    if(actor<5){cx=PX[3+j];cy=PY[3+j];}
                    screen.actor(magic,i,cx+dx,cy+dy,0);
                }
            }else if(shape==2 || shape==3){
                screen.actor(magic,i,(shape==3?160:actor<5?240:120)+dx,(shape==3?200:100)+dy,0);
            }else if(shape==5){
                for(int j=5;j<5+d[Party.COUNT];j++)screen.actor(magic,i,x[j]+dx,y[j]+dy,0);
            }else if(target>=0)screen.actor(magic,i,x[target]+dx,y[target]+dy,0);
        }
    }
    private void hud(Interaction ui)throws IOException{
        for(int j=0;j<d[Party.COUNT];j++){
            int r=q.role(j),l=90+78*j;
            screen.tile(18,l,165,0);
            if(r<5)screen.tile(48+r,l-3,160,q.hp(j)==0?256:0);
            screen.digits(q.hp(j),l+48,169,19);screen.tile(39,l+47,171,0);
            screen.digits(d[42+r],l+70,173,19);
            screen.digits(d[60+r],l+48,185,56);screen.tile(39,l+47,187,0);
            screen.digits(d[48+r],l+70,189,56);
        }
        if(ui.targeting)return;
        int idx=ui.action=='J'?1:ui.action!=0?3:ui.icon;
        screen.tile(40,28,140,idx==0?0:256);
        screen.tile(41,0,155,idx==1?0:256);
        screen.tile(42,55,155,idx==2?0:d[Party.COUNT]>1?256:272);
        screen.tile(43,27,170,idx==3?0:256);
        if(ui.action=='J' || ui.action=='F' || ui.action=='T')return;
        int j=b.turn+5;
        screen.tile((clock&2)==0?68:69,x[j]-8,y[j]-74,0);
    }
    private void magicMenu(Interaction ui)throws IOException{
        MenuArt art=b.story.game.art;
        screen.strip(10,7,5);screen.strip(184,7,4);
        art.font.indexed(screen.textPlane(),art.words,21,20,17,0,false);
        screen.digits(b.story.cash,94,22,19);
        int role=q.role(b.turn),mp=d[60+role],cost=b.cost(ui.list[ui.choice]);
        screen.digits(cost,220,20,19);screen.tile(39,222,20,0);screen.digits(mp,246,20,56);
        screen.box(10,45,16,4);
        int top=Math.max(0,ui.choice/3-4)*3;
        for(int i=top;i<ui.count && i<top+15;i++){
            int col=(i-top)%3,row=(i-top)/3;
            int ink=b.cost(ui.list[i])>mp || q.state(b.turn,3)?0x1c:i==ui.choice?cursorInk():0x4f;
            art.font.indexed(screen.textPlane(),art.words,ui.list[i],34+87*col,57+18*row,ink,true);
        }
        int xx=58+87*(ui.choice%3),yy=68+18*((ui.choice-top)/3);
        screen.tile(69,xx+3,yy+2,512);
        screen.tile(69,xx,yy,0);
        if(ui.targetsAlly() && d[Party.COUNT]>1)screen.tile(68,origX[5+ui.ally]-8,origY[5+ui.ally]-74,0);
    }
    private void itemMenu(Interaction ui)throws IOException{
        MenuArt art=b.story.game.art;
        screen.box(2,-8,17,7);
        int top=Math.max(0,Math.min((ui.count-1)/3-7,ui.choice/3-3))*3;
        for(int i=top;i<ui.count && i<top+24;i++){
            int x=16+100*((i-top)%3),y=4+18*((i-top)/3);
            int item=ui.list[i],qty=b.story.items.count(item);
            art.font.indexed(screen.textPlane(),art.words,item,x,y,i==ui.choice?cursorInk():0x4f,true);
            if(qty>1)screen.digits(qty,x+90,y+6,19);
            if(i==ui.choice){
                screen.tile(69,x+27,y+13,512);screen.tile(69,x+24,y+11,0);
            }
        }
    }
    private void otherMenu(Interaction ui)throws IOException{
        MenuArt art=b.story.game.art;
        screen.small(4,16,4);
        for(int i=0;i<5;i++)art.font.indexed(screen.textPlane(),art.words,56+i,17,28+18*i,
                i==(ui.action=='B'?ui.choice:1)?(ui.action=='B'?cursorInk():0x2b):0x4e,true);
        if(ui.action=='D'){
            screen.small(24,50,1);
            for(int i=0;i<2;i++)art.font.indexed(screen.textPlane(),art.words,23+i,37,62+18*i,
                    ui.choice==i?cursorInk():0x4e,true);
        }
    }
    private void victory()throws IOException{
        MenuArt art=b.story.game.art;
        if(!settled)position();
        screen.begin(waveBase,clock,0,0);
        for(int i=d[Party.COUNT]+4;i>=5;i--)
            screen.actor(images[i],pose[i],x[i],y[i],0);
        screen.strip(82,66,8,512);screen.strip(76,60,8);
        screen.strip(66,106,10,512);screen.strip(60,100,10);
        art.font.indexed(screen.textPlane(),art.words,30,90,70,0,false);
        art.font.indexed(screen.textPlane(),art.words,9,70,110,0,false);
        art.font.indexed(screen.textPlane(),art.words,10,194,110,0,false);
        screen.digits(b.experience,206,75,19);
        screen.digits(b.reward,184,114,19);
        Growth pages=b.growth;
        if(pages.full>=0)levelPage(art,pages,pages.full);
        if(pages.bonus>=0)gainLine(art,pages,pages.bonus,false);
        if(pages.learned>=0)gainLine(art,pages,pages.learned,true);
    }
    private void levelPage(MenuArt art,Growth pages,int id)throws IOException{
        int name=p.stat(pages.get(id,0),3);
        // Previous panels darken the same 4-bit shade again. Four shifts
        // exhaust all 16 brightness levels, even after a large XP grant.
        for(int j=0;j<=id && j<4;j++){
            screen.strip(84,6,10,512);screen.box(86,40,8,7,512);
        }
        screen.strip(78,0,10);
        art.font.indexed(screen.textPlane(),art.words,name,110,10,0,false);
        art.font.indexed(screen.textPlane(),art.words,48,158,10,0,false);
        art.font.indexed(screen.textPlane(),art.words,32,190,10,0,false);
        screen.box(80,34,8,7);
        for(int i=0;i<8;i++){
            int y=47+18*i;
            art.font.indexed(screen.textPlane(),art.words,48+i,96,y,0xbb,true);
            screen.tile(47,177,y+6,0);
            for(int col=0;col<2;col++){
                int end=152+col*65;
                if(i==1 || i==2){
                    screen.digits(pages.stat(id,i+7,col!=0),end,y+2,19);
                    screen.tile(39,end-2,y+5,0);
                    screen.digits(pages.stat(id,i,col!=0),end+20,y+8,29);
                }else screen.digits(pages.stat(id,i,col!=0),end,y+4,19);
            }
        }
    }
    private void gainLine(MenuArt art,Growth pages,int id,boolean spell)throws IOException{
        int name=p.stat(pages.get(id,0),3),value=pages.get(id,2);
        int x=spell?60:76,y=spell?100:60,n=spell?10:8;
        int layers=spell?1:Math.min(4,id-pages.full);
        for(int j=0;j<layers;j++)screen.strip(x+6,y+6,n,512);
        screen.strip(x,y,n);
        art.font.indexed(screen.textPlane(),art.words,name,x+10,y+10,0,false);
        if(spell){
            art.font.indexed(screen.textPlane(),art.words,33,118,110,0,false);
            art.font.indexed(screen.textPlane(),art.words,value,150,110,25,false);
        }else{
            art.font.indexed(screen.textPlane(),art.words,48+pages.get(id,1),134,70,0,false);
            art.font.indexed(screen.textPlane(),art.words,32,166,70,0,false);
            screen.digits(value,210,74,19);
        }
    }
    private void spellLabel()throws IOException{
        MenuArt art=b.story.game.art;
        boolean item=action==Classic.ITEM || action==Classic.THROW;
        art.font.indexed(screen.textPlane(),art.words,label!=0?label:ref,
            x[actor]+(item?10:-30),y[actor]-(item?122:116),14,true);
    }
    private void deity()throws IOException{
        int row=p.magicRow(ref);
        screen.actor(god,Math.max(0,Math.min(step-summonAt,DuelSurface.count(god)-1)),
            240+b.spellData(row,2),165+b.spellData(row,3),0);
    }
    private void partyLayer(boolean lit)throws IOException{
        if(b.hidden!=0)return;
        if(action==Classic.JOIN && step<returnAt){
            for(int place=0;place<d[Party.COUNT];place++){
                int i=place==0?actor:place+4<actor?place+4:place+5;
                screen.actor(images[i],pose[i],x[i],y[i],tone[i]);
            }
        }else for(int i=d[Party.COUNT]+4;i>=5;i--)
            screen.actor(images[i],lit && i==actor?5:pose[i],x[i],y[i],lit && i==actor?15:tone[i]);
    }
    private void enemies(Interaction ui)throws IOException{
        for(int i=4;i>=0;i--){
            if(images[i]==null || (life[i]<=0 && (!busy() || old[i]==0 || step>=returnAt)))continue;
            if(action==Classic.ARRIVE && (entering&(1<<i))!=0)
                tone[i]=step<78?6:2048+step-78;
            if(life[i]<=0 && fading())tone[i]=1024+step-fadeAt;
            if(!busy() && ui.targeting && (b.selected==i || ui.allTargets()) && (clock&1)==1)tone[i]=7;
            screen.actor(images[i],pose[i],x[i],y[i],tone[i]);
        }
    }
    void compose(Interaction ui)throws IOException{
        if(ui.action=='V'){victory();return;}
        position();
        boolean fx=busy() && magic!=null && step>=pre && step<hit-flash;
        if(appearing() || leaving()){
            screen.begin(waveBase,clock,appearing()?0:ambient,0);
            enemies(ui);
            if(appearing()){partyLayer(true);spellLabel();}else deity();
            screen.hold();
        }
        int light=god!=null && step>=APPEAR && !leaving()?ambient:0;
        screen.begin(fx?waveBase+wave:waveBase,clock,light,quake>0?(clock%2==0?amplitude:-amplitude):fx && step>=hit-stagger?(step%2==0?2:-2):0);
        enemies(ui);
        if(god==null || step<APPEAR || leaving())partyLayer(false);
        if(action==Classic.FORM || action==Classic.ARRIVE){
            if(action==Classic.FORM || step<78)screen.dissolve(step);
            return;
        }
        effect();
        if(appearing() || leaving())screen.dissolve(step-(appearing()?APPEAR:returnAt));
        if(!busy() && b.result==Combat.PLAY){
            hud(ui);
            if(ui.action=='J' && !ui.targeting)magicMenu(ui);
            if((ui.action=='F' || ui.action=='T') && !ui.targeting)itemMenu(ui);
            if(ui.action=='B' || ui.action=='D')otherMenu(ui);
        }
        for(int i=0;i<popup.length;i++)if(popup[i]!=0 && clock-born[i]<10){
            int row=top[i]-(clock-born[i]);
            if(row>=0)screen.digits(Math.abs(popup[i]),left[i],row,popup[i]>0?19:29);
        }
    }
    private void numbers(){
        for(int i=0;i<5+d[Party.COUNT];i++){
            if(action==Classic.JOIN && i>=5)continue;
            int delta=hp(i)-old[i];
            if(i<5 && delta<0 && b.impact[i]>-delta)delta=-b.impact[i];
            if(delta==0)continue;
            int v=Math.abs(delta),digits=v>=10000?5:v>=1000?4:v>=100?3:v>=10?2:1;
            int cx=origX[i],cy=origY[i];
            if(action==Classic.ENEMY && i>=5 && delta<0 && digits==1)cx+=6;
            if(flash!=0 && i==actor){cx-=10;cy-=4;}
            popup[i]=delta;born[i]=clock;
            left[i]=Math.min(320,Math.max(digits*6,cx+(digits/2)*6));
            // The front and rear monsters can overlap the screen edge.
            // Start above their feet, leaving room to float up for seven ticks.
            top[i]=Math.max(7,cy-(i<5?118:78));
        }
    }
    void paint(Graphics g,Interaction ui)throws IOException{
        // Hold the first fully composed image throughout the fade. Animation
        // time, player input and combat scripts resume only at full brightness.
        if(b.story.battleFade!=0 && screen.ready()){
            screen.show(g);return;
        }
        compose(ui);
        screen.present(g,b.story.game.battlePage());
    }
}
