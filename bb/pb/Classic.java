package pb;
import java.io.IOException;

/** Collect an order for each living role, then interleave both sides. An
 * enemy gets at most two positions in the queue. The battlefield script
 * is suspended until the last impact has actually been presented. */
final class Classic {
    static final int HIT=1,CAST=2,ITEM=3,GUARD=4,FLEE=5,JOIN=6,THROW=7,
        ENEMY=8,SORCERY=9,TICK=10,STEAL=11,FORM=12,ARRIVE=13;
    private int resume=-1,chosen;
    int defended;
    final Combat b;
    final Party p;
    final int[] d;
    final int[] intent=new int[3],refs=new int[3],target=new int[3],guard=new int[3];
    final int[] order=new int[13],speed=new int[13],actors=new int[5];
    final BattleView film;
    int count,head,again,joined;
    boolean pending;
    Classic(Combat combat){
        b=combat;p=b.party;d=p.data;film=new BattleView(this);
    }
    void reset(){
        pending=false;resume=-1;defended=0;count=head=again=0;joined=-1;
        for(int j=0;j<3;j++)intent[j]=guard[j]=0;
        film.clear();
    }
    int role(int i){return d[Party.MEMBERS+i];}
    int hp(int i){return d[54+role(i)];}
    boolean state(int i,int type){return d[Party.STATUS+9*role(i)+type]!=0;}
    boolean can(int i){return (hp(i)>0 || state(i,4)) && !state(i,1) && !state(i,2);}
    boolean low(int i){return hp(i)<Math.min(100,d[42+role(i)]/5);}
    boolean canJoin(){
        if(d[Party.COUNT]<2)return false;
        for(int i=0;i<d[Party.COUNT];i++)if(!can(i)||low(i)||state(i,0)||state(i,3))return false;
        return true;
    }
    int spell(int i){return p.special(role(i),65);}
    private void put(int id,int value,ScriptVm v){
        int score=value*(900+v.roll(201))/1000,i=count++;
        while(i>0 && score>speed[i-1]){
            speed[i]=speed[i-1];order[i]=order[i-1];--i;
        }
        speed[i]=score;order[i]=id;
    }
    private void schedule(ScriptVm v)throws IOException{
        pending=true;head=count=again=0;
        for(int i=0;i<5;i++){
            actors[i]=b.id[i];
            if(b.hp[i]<=0)continue;
            int a=(b.value(i,14)+6)*3+(short)b.value(i,24);
            put(i+3,a,v);
            if(b.value(i,33)!=0)put(i+3,a,v);
        }
        for(int i=0;i<d[Party.COUNT];i++){
            if(joined>=0 && joined!=i)continue;
            int a=p.stat(role(i),20);
            if(state(i,7))a*=3;

            a=Math.min(999,a);
            int kind=intent[i];
            if(kind==JOIN)a*=10;
            else if(kind==GUARD)a*=5;
            else if(kind==ITEM || kind==CAST && (p.files.property(refs[i],5)&8)==0)a*=3;
            else if(kind==FLEE)a/=2;
            if(low(i))a/=2;
            put(i,can(i)?a:0,v);
        }
    }
    boolean choose(int action,int ref,int who)throws IOException{
        int i=b.turn,r=role(i);
        if(pending || b.result!=Combat.PLAY)return false;
        if(b.living()<0){b.result=Combat.LOST;return true;}
        if(!can(i) || state(i,0) || hp(i)==0)action=HIT;
        int flags=p.files.property(ref,5);
        if(action==CAST && ((flags&2)==0 || state(i,3) || b.cost(ref)>d[60+r]))return false;
        if(action==THROW || action==ITEM){
            int needed=1;
            if(action==THROW || (flags&8)!=0)for(int j=0;j<i;j++)
                if((intent[j]==ITEM || intent[j]==THROW) && refs[j]==ref)needed++;
            if(b.story.items.count(ref)<needed || (action==THROW?(flags&4)==0:(flags&1)==0))return false;
        }
        if(action==JOIN){
            if(!canJoin() || spell(i)==0)return false;
            ref=spell(i);joined=i;
        }
        intent[i]=action;refs[i]=ref;target[i]=who;
        if(joined<0){
            while(++i<d[Party.COUNT]){
                if(can(i)&&!state(i,0)&&hp(i)>0){b.turn=i;return true;}
                intent[i]=HIT;refs[i]=0;target[i]=b.selected;
            }
        }
        schedule(b.ai);step();return true;
    }
    boolean undo(){
        if(pending)return false;
        for(int i=b.turn-1;i>=0;i--)if(can(i)&&hp(i)>0&&!state(i,0)){
            b.turn=i;return true;
        }
        return false;
    }
    static int base(int strength,int defense){
        int diff=strength-defense;
        return Math.max(0,(5*(strength+Math.max(0,diff))-3*defense+2)/5);
    }
    int magic(int power,int defense,int row,int resistance,int unit,ScriptVm v){
        int strength=power*(1000+v.roll(101))/1000;
        int n=base(Math.max(0,strength),Math.max(0,defense))/4;
        int base=d[Party.MAGIC+row];
        if(base<0)base=b.spellData(row,13);
        n+=base;
        int element=b.spellData(row,14);
        if(element>0){
            n=n*(10*unit-resistance)/(unit*5);
            int f=d[Party.FIELD];
            if(element<=5 && f>=0 && f*12+12<=b.fields.length)
                n=n*(10+(short)MapData.word(b.fields,12*f+element*2))/10;
        }
        return n;
    }
    // Incoming spells have their own DOS rounding points. Guard affects
    // the integer base before the battlefield bonus is rounded.
    private int incomingMagic(int power,int defense,int row,int resist,int divide,ScriptVm v){
        int strength=power+((v.draw()*4+0x800000)>>>24);
        int amount=base(strength,Math.max(0,defense))/4;
        int override=d[Party.MAGIC+row];
        amount+=override<0?b.spellData(row,13):override;
        amount/=divide;
        int element=b.spellData(row,14);
        if(element>0){
            amount=amount*(200-resist)/100;
            int field=d[Party.FIELD];
            if(element<=5 && field>=0 && 12*field+12<=b.fields.length)
                amount=(amount*(10+(short)MapData.word(b.fields,12*field+2*element))+5)/10;
        }
        return Math.max(0,amount);
    }
    private void strike(int actor,int victim,ScriptVm v)throws IOException{
        int r=role(actor);
        if(state(actor,0)){
            if(d[Party.COUNT]<2)return;
            int i=ally(v,actor);
            if(i!=actor){
                int n=base(p.stat(r,17),p.stat(role(i),19))/(state(i,6)?4:2);
                p.heal(role(i),-Math.max(1,n),0);
                film.action(GUARD,actor,i+5,0,false);
            }
            return;
        }
        if(state(actor,8) && again==0)again=1;
        else again=0;
        boolean area=p.special(r,4)!=0;
        // The DOS roll for the +1/+2 precedes the critical check.
        // The hero's extra multiplier applies after rounding, not before.
        int add=area?0:1+v.roll(2);
        boolean critical=v.roll(6)==3 || state(actor,5);
        boolean extra=false;
        int divisor=1;
        for(int k=0;k<5;k++){
            int i=k==0?2:k==2?0:k==3?4:k==4?3:1;
            if(b.hp[i]<=0 || (!area && i!=victim))continue;
            int amount=base(p.stat(r,17),b.defense(i))/Math.max(1,b.value(i,32));
            amount+=add;
            if(critical)amount*=3;
            if(!area){
                amount+=(int)(((long)amount*v.draw()+(1L<<26))>>>27);
                extra=r==0 && v.roll(12)==3;
                if(extra)amount*=2;
            }
            b.damage(i,Math.max(1,amount/divisor));
            divisor=Math.min(8,divisor*2);
        }
        // Nine logical swing/impact draws occur between damage and
        // training. Repainting or skipping the effect must not reroll it.
        v.skipRolls(9);
        b.growth.train(r,1,v);
        b.growth.credit(r,3,1);
        film.action(HIT,actor,area?-1:victim,0,critical||extra);
    }
    private int ally(ScriptVm v,int exclude){
        if(d[Party.COUNT]==1)return 0;
        int slot=v.roll(d[Party.COUNT]);
        for(int n=0;n<d[Party.COUNT];n++){
            if(slot!=exclude && hp(slot)>0)return slot;
            slot=(slot+1)%d[Party.COUNT];
        }
        return exclude<0?0:exclude;
    }
    private void player(int i,ScriptVm v)throws IOException{
        if(!can(i))return;
        int kind=intent[i],id=refs[i],to=target[i],r=role(i);
        b.turn=i;
        if(state(i,0)||hp(i)==0)kind=HIT;
        if(kind==GUARD){guard[i]=1;b.growth.credit(r,5,2);film.action(GUARD,i,i+5,0,false);return;}
        if(kind==FLEE){
            int sum=0;
            for(int j=0;j<5;j++)if(b.hp[j]>0)
                sum+=Math.max(0,(short)b.value(j,25)+(b.value(j,14)+6)*3);
            v.skipRolls(4);
            boolean passed=v.roll(1+Math.max(0,p.stat(r,21)))>=v.roll(1+sum);
            if(!b.boss && (!b.story.world.live() || passed))
                b.result=Combat.ESCAPED;
            if(b.result!=Combat.ESCAPED)b.growth.credit(r,7,2);
            film.action(FLEE,i,i+5,0,b.result==Combat.ESCAPED);return;
        }
        int flags=p.files.property(id,5);
        boolean friendly=kind==ITEM || kind==CAST&&(flags&8)==0;
        if(!friendly && (to<0 || to>=5 || b.hp[to]<=0))to=b.next(-1);
        if(friendly && (to<0 || to>=d[Party.COUNT]))to=i;
        if(kind==CAST && (state(i,3) || b.cost(id)>d[60+r]))kind=friendly?GUARD:HIT;
        if(kind==JOIN && !canJoin())kind=HIT;
        if(kind==HIT){strike(i,to<5 && to>=0 && b.hp[to]>0?to:b.next(-1),v);return;}
        if(kind==GUARD){guard[i]=1;b.growth.credit(r,5,2);film.action(GUARD,i,i+5,0,false);return;}
        int victim=friendly?role(to):to;
        b.story.success=true;
        if(kind==JOIN){
            int power=0;
            for(int j=0;j<d[Party.COUNT];j++){
                int other=role(j);
                d[54+other]=Math.max(1,d[54+other]-b.cost(id));
                power+=p.stat(other,17)+p.stat(other,18);
            }
            b.cast((flags&16)!=0?-1:to,id,power/4);
        }else if(kind==ITEM || kind==THROW){
            if(b.story.items.count(id)<=0)return;
            b.hook(p.files.property(id,kind==ITEM?2:4),victim);
            if(kind==THROW || (flags&8)!=0)b.story.items.change(id,-1);
        }else{
            b.hook(p.files.property(id,2),victim);
            if(!b.story.success)return;
            d[60+r]=Math.max(0,d[60+r]-b.cost(id));
            b.hook(p.files.property(id,3),r);
            int row=p.magicRow(id);
            boolean summon=b.spellData(row,1)==9;
            int effect=summon?b.spellData(row,0):row;
            if(effect<0 || (effect+1)*32>b.spells.length)effect=row;
            int frames=film.spellFrames(effect);
            // The summon uses its effect row. The two blend screens
            // and the friendly palette flash do not advance the dice.
            v.skipRolls(summon?8:17);
            int wind=v.dice;
            v.skipRolls(frames);
            int targets=0;
            if(!friendly && (b.spellData(row,13)>0 || d[Party.MAGIC+row]>0)){
                for(int j=0;j<5;j++)if(b.hp[j]>0 && ((flags&16)!=0 || j==to))targets++;
                b.cast((flags&16)!=0?-1:to,id,p.stat(r,18));
            }
            // Offensive effects consume ten rolls including one per
            // live target in cast(). The next roll is the MP credit.
            if(!friendly)v.skipRolls(10-targets);
            b.growth.train(r,2,v);b.growth.credit(r,4,1);
            if(!b.stole){
                film.action(kind,i,friendly?to+5:to,b.casting>0?b.casting:id,false);
                film.windStart(wind);
                return;
            }
        }
        if(b.stole)kind=STEAL;
        film.action(kind,i,friendly?to+5:to,kind!=THROW && b.casting>0?b.casting:id,false);
    }
    int enemyWarmup(int j)throws IOException{
        int warm=b.value(j,1);
        FieldData.check(warm<=512);
        return warm*2+Math.max(0,3-warm);
    }
    int enemyImpact(int j)throws IOException{
        int frames=b.value(j,2),span=Math.max(1,b.value(j,4));
        FieldData.check(frames<=512 && (frames==0 || span<=512));
        int hit=enemyWarmup(j)+(frames==0?2:(frames+1)*span);
        FieldData.check(hit<=2048);
        return hit;
    }
    private void monster(int j,ScriptVm v)throws IOException{
        defended=0;
        boolean continuing=resume==j;
        resume=-1;
        if(!continuing){
            if(b.hp[j]<=0 || b.id[j]!=actors[j] || b.hidden>0 || b.status[9*j+1]>0 ||
                b.status[9*j+2]>0)return;
            // DOS chooses the victim before dispatching the ready script.
            chosen=ally(v,-1);
        }
        if(!continuing || b.speaking){
            b.ready(j);
            if(b.speaking){
                resume=j;b.message();
                return;
            }
            if(b.result!=Combat.PLAY || b.hp[j]<=0 || b.living()<0)return;
            if(film.available && (b.changedForm!=0 || b.arrived!=0)){
                film.change(j,b.changedForm,b.arrived);
                resume=j;
                return;
            }
        }
        if(b.result!=Combat.PLAY || b.hp[j]<=0 || b.hidden>0 || b.living()<0 ||
            b.status[9*j+1]>0 || b.status[9*j+2]>0)return;
        int level=(b.value(j,14)+6)*6;
        int power=Math.max(0,(short)b.value(j,21)+level);
        if(b.status[9*j]>0){
            int k=b.next(j);
            if(k!=j)b.damage(k,Math.max(1,base(power,b.defense(k))*2/Math.max(1,b.value(k,32))));
            film.action(ENEMY,5+j,k,0,false);return;
        }
        int to=hp(chosen)>0?chosen:ally(v,-1),r=role(to);
        int ref=b.magic[j];
        // This draw is made even if the spell is suppressed or absent.
        if(v.roll(10)<b.rate[j] && ref!=0 && b.status[9*j+3]==0){
            if(ref==65535)return;
            int row=p.magicRow(ref),element=b.spellData(row,14);
            int type=b.spellData(row,1),entry=p.files.property(ref,2);
            v.skipRolls(spellWarmup(j));
            for(int i=0;i<d[Party.COUNT];i++)
                if((type!=0 || i==to) && hp(i)>0 && can(i) && !state(i,0) && v.roll(3)==2)
                    defended|=1<<i;
            b.story.success=true;
            if(entry!=0 && (b.spellData(row,13)>=0 || b.story.f.op(entry)==0x68))
                b.hook(entry,r);
            if(b.story.success && p.files.property(ref,3)!=0)b.hook(p.files.property(ref,3),r);
            if(b.spellData(row,13)>0){
                // Advance the logical effect once, independent of repaint
                // count. The same sprite cache is used by the compositor.
                v.skipRolls(film.spellFrames(row));
                for(int i=0;i<d[Party.COUNT];i++){
                    if(to!=i && type==0){if(i<to)v.draw();continue;}
                    if(hp(i)<=0)continue;
                    int k=role(i);
                    int resist=100+p.stat(k,element>0&&element<=5?22+element:22);
                    int divide=(guard[i]+1)*(state(i,6)?2:1)+((defended&(1<<i))==0?0:1);
                    int n=incomingMagic(Math.max(0,(short)b.value(j,22)+level),p.stat(k,19),row,resist,divide,v);
                    p.heal(k,-n,0);
                }
            }
            film.action(SORCERY,j+5,to+5,ref,false);
        }else{
            boolean block=v.roll(17)>=10;
            int cover=-1;
            if((low(to)||state(to,0)||!can(to)) && block){
                for(int i=0;i<d[Party.COUNT];i++)if(i!=to && role(i)==d[31*6+r] &&
                    !low(i)&&can(i)&&!state(i,0))cover=i;
            }
            if(cover<0 && (state(to,0)||!can(to)))block=false;
            if(!block){
                // DOS advances the battle stream during the approach. Count
                // logical frames here, independently of LCD paints/drops.
                v.skipRolls(enemyImpact(j));
                int amount=base(power+v.roll(2),p.stat(r,19)*(1+guard[to]))/2;
                long jitter=(long)amount*v.draw()+((long)v.draw()<<3);
                amount+=(int)((jitter+(1L<<26))>>>27);
                p.heal(r,-Math.max(1,amount/(state(to,6)?2:1)),0);
                int item=b.value(j,17);
                if(item!=0 && v.roll(10)<b.value(j,18))b.hook(p.files.property(item,2),r);
            }
            film.action(ENEMY,j+5,to+5,cover+1,block);
        }
    }
    int spellWarmup(int j)throws IOException{
        return Math.max(6,3+b.value(j,1)*Math.max(1,b.value(j,4)));
    }
    void step()throws IOException{
        ScriptVm v=b.ai;
        while((resume>=0 || head<count) && b.result==Combat.PLAY){
            int a=resume>=0?resume+3:order[head++];
            b.enemyTurn=a>=3;
            if(!b.speaking)b.resetTurn();
            film.before();
            if(a<3)player(a,v);else monster(a-3,v);
            if(again==1){head--;again=2;}else again=0;
            if(b.result!=Combat.PLAY)break;
            if(b.living()<0){b.result=Combat.LOST;break;}
            if(b.next(-1)<0){b.result=Combat.WON;break;}
            if(b.hp[b.selected]<=0)b.selected=b.next(b.selected);
            if(film.busy() || b.speaking)return;
        }
        pending=false;again=0;joined=-1;b.enemyTurn=false;
        if(b.result!=Combat.PLAY)return;
        b.round++;
        film.before();b.resetTurn();b.poisons();
        if(film.changed())film.action(TICK,0,0,0,false);
        if(b.hidden>0)b.hidden--;
        for(int i=0;i<45;i++)if(b.status[i]>0)b.status[i]--;
        for(int i=Party.STATUS;i<Party.POISON;i++)if(d[i]>0)d[i]--;
        for(int i=0;i<3;i++)guard[i]=0;
        if(b.living()<0 || b.round>1000)b.result=Combat.LOST;
        else if(b.next(-1)<0 && b.result==Combat.PLAY)b.result=Combat.WON;
        if(b.result==Combat.PLAY){
            b.turn=b.living();b.roundStart();
            if(b.hp[b.selected]<=0 && b.next(-1)>=0)b.selected=b.next(b.selected);
        }
    }
}
