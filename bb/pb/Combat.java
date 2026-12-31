package pb;
import java.io.IOException;

/** Five fixed enemy slots. Damage, poison, AI and transform commands share
 * the same state with the turn input controller. */
final class Combat {
    final int[] impact=new int[5],id=new int[5],hp=new int[5],magic=new int[5],rate=new int[5],
        stock=new int[5],poison=new int[80],status=new int[45];
    final byte[] enemies,teams,spells,fields;
    final Classic rules;
    boolean stole;
    private final int[] startAt=new int[5],readyAt=new int[5],endAt=new int[5];
    final ScriptVm ai;
    final Growth growth;
    private final int[] lines=new int[3*96];
    private Talk speech;
    private int readLine,writeLine,remaining;
    boolean speaking;
    private int pausedStyle,pausedPortrait;
    final Story story;
    final Party party;
    boolean boss,enemyTurn,running,scriptedEnd;
    int arrived,changedForm;
    int slots,experience,levels,reward,hidden,blow,casting,result,selected,loss,flee,round,turn;
    static final int PLAY=-1,LOST=0,WON=1,ESCAPED=2;
    Combat(Story host){
        story=host;party=host.party;growth=new Growth(party);ai=new ScriptVm(host.f.code,host.f.limit,new java.util.Random());
        byte[][] data=party.files.parts[Banks.DATA];
        enemies=data[1];teams=data[2];spells=data[4];fields=data[5];rules=new Classic(this);
    }
    private int row(int ref)throws IOException{
        int r=party.files.property(ref,0);
        FieldData.check(ref>0 && ref*12+2<=party.files.parts[Banks.SSS][2].length &&
            (r+1)*70<=enemies.length);return r;
    }
    int value(int i,int k)throws IOException{return MapData.word(enemies,70*row(id[i])+k*2);}
    private void spawn(int i,int ref)throws IOException{
        row(ref);id[i]=ref;slots=Math.max(slots,i+1);
        startAt[i]=party.files.property(ref,2);endAt[i]=party.files.property(ref,3);
        readyAt[i]=party.files.property(ref,4);
        hp[i]=value(i,11);magic[i]=value(i,15);rate[i]=value(i,16);stock[i]=value(i,20);
        for(int j=0;j<16;j++)poison[i*16+j]=0;
        for(int j=0;j<9;j++)status[i*9+j]=0;
    }
    void reset(){
        speaking=false;
        rules.reset();growth.reset();speech=null;scriptedEnd=running=enemyTurn=boss=false;result=PLAY;
        arrived=changedForm=slots=experience=levels=reward=hidden=blow=casting=selected=turn=round=readLine=writeLine=0;
        for(int i=0;i<5;i++)id[i]=hp[i]=0;
    }
    void start(ScriptVm v)throws IOException{
        FieldData.check(!running && (v.a+1)*10<=teams.length);
        reset();loss=v.b;flee=v.c;boss=flee==0;
        for(int i=0;i<5;i++){
            int ref=MapData.word(teams,10*v.a+2*i);
            if(ref==65535)break;
            slots=i+1; // zero is a visible gap in the formation
            if(ref!=0)spawn(i,ref);
        }
        selected=next(-1);FieldData.check(selected>=0);running=true;
        if(living()<0){result=LOST;return;}
        turn=living();resetTurn();roundStart();rules.film.open();
    }
    void resetTurn(){arrived=changedForm=0;for(int i=0;i<5;i++)impact[i]=0;stole=false;remaining=768;blow=casting=0;}
    // Enemy callbacks have their own cursor. Never replace the suspended
    // field PC or let recursive enemy data monopolize the input thread.
    int hook(int at,int actor)throws IOException{
        if(at==0)return 0;
        ai.start(at,actor,false);
        return dispatch(at,false,62,0);
    }
    private int dispatch(int at,boolean interruptible,int style,int portrait)throws IOException{
        for(;;){
            FieldData.check(--remaining>=0);
            int op=ai.step();
            if(op==ScriptVm.END)return ai.resume!=0?ai.resume:at;
            if(op==ScriptVm.MORE)continue;
            int family=ScriptVm.kind(op);
            if(family==ScriptVm.BATTLE && op!=7){apply(ai,op);continue;}
            if(family==ScriptVm.PARTY){party.apply(story,ai,op);continue;}
            switch(op){
            case 5:case 0x85:case 0x8e:break;
            case 0x3b:case 0x3c:case 0x3d:case 0x3e:style=op;portrait=ai.a;break;
            case 65535:
                if(story.f.op(ai.at-1)!=65535 || ai.at==at){
                    FieldData.check(writeLine+3<=lines.length);
                    lines[writeLine++]=ai.at;lines[writeLine++]=style;lines[writeLine++]=portrait;
                }
                if(interruptible && story.f.op(ai.pc)!=65535){
                    pausedStyle=style;pausedPortrait=portrait;speaking=true;
                    return at;
                }
                break;
            case 0x1e:
                int money=story.cash+(short)ai.a;
                if(money<0)ai.branch(ai.b);else story.cash=Math.min(999999,money);
                break;
            case 0x1f:story.items.change(ai.a,ai.b==0?1:(short)ai.b);break;
            case 0x20:
                int qty=ai.b==0?1:ai.b;
                if(story.items.count(ai.a)>=qty)story.items.change(ai.a,-qty);
                else {story.success=false;ai.branch(ai.c);}
                break;
            case 0x41:story.success=false;break;
            case 0x43:case 0x77:party.data[Party.BGM]=op==0x43?ai.a:0;break;
            case 0x35:
                rules.film.quake=ai.a;rules.film.amplitude=ai.b==0?4:Math.min(24,ai.b);break;
            case 0x47:story.effects.execute(op,ai,false,0);break;
            case 0x90:story.f.world[story.f.scriptSlot(ai.a,ai.c)]=1+(ai.b==0?0:ai.address(ai.b));break;
            default:throw new IOException("Enemy script");
            }
        }
    }
    boolean message()throws IOException{
        Journey g=story.game;
        if(g.talk!=null && g.talk.next(g.map.data))return true;
        g.talk=null;
        while(readLine<writeLine){
            if(speech==null)speech=new Talk(story.f,0,g.art,g.files.parts[Banks.RGM]);
            Talk t=speech;
            t.page(lines[readLine++],lines[readLine++],lines[readLine++]);
            if(t.next(g.map.data)){g.talk=t;return true;}
        }
        readLine=writeLine=0;return false;
    }
    void roundStart()throws IOException{
        for(int i=0;i<5 && result==PLAY;i++)if(hp[i]>0)startAt[i]=hook(startAt[i],i);
    }
    void ready(int i)throws IOException{
        int address=readyAt[i];
        if(address==0)return;
        if(speaking){
            speaking=false;
            readyAt[i]=dispatch(address,true,pausedStyle,pausedPortrait);
        }else{
            ai.start(address,i,false);
            readyAt[i]=dispatch(address,true,62,0);
        }
    }
    void poisons()throws IOException{
        int[] p=party.data;
        for(int j=0;j<p[Party.COUNT];j++){
            int r=p[Party.MEMBERS+j];
            for(int k=0;k<16 && p[54+r]!=0;k++){
                int ref=p[Party.POISON+16*r+k];
                if(ref>0)hook(party.files.property(ref,2),r);
            }
        }
        for(int i=0;i<5;i++)for(int k=0;k<16 && hp[i]>0;k++){
            int ref=poison[i*16+k];
            if(ref>0)hook(party.files.property(ref,4),i);
        }
    }
    int next(int old){
        for(int j=1;j<=5;j++){
            int i=(old+j)%5;
            if(id[i]!=0 && hp[i]>0)return i;
        }
        return -1;
    }
    private int enemy(int i)throws IOException{
        FieldData.check(i>=0 && i<5 && id[i]!=0);return i;
    }
    void damage(int i,int amount)throws IOException{
        enemy(i);amount=Math.max(0,amount);
        if(hp[i]>0)impact[i]+=amount;
        hp[i]=Math.max(0,hp[i]-amount);
    }
    void cast(int target,int spell,int strength)throws IOException{
        int index=party.magicRow(spell),p=index*32;
        FieldData.check(p+32<=spells.length);
        if(party.data[Party.MAGIC+index]<0 && spellData(index,13)<0)return;
        for(int j=0;j<5;j++)if(hp[j]>0 && (target<0 || j==target)){
            int elem=spellData(index,14);
            int res=value(j,elem>=1&&elem<=5?26+elem:26);
            int amount=rules.magic(strength,defense(j),index,res,1,ai);
            damage(j,Math.max(1,amount));
        }
        casting=spell;
    }
    void apply(ScriptVm v,int op)throws IOException{
        int i=v.actor,a=v.a,b=v.b,c=v.c,j,k,m,count;
        if(op==7){start(v);return;}
        FieldData.check(running);
        int r=party.data[Party.MEMBERS+turn];
        switch(op){
        case 0x21:
            if(a==0)damage(i,b);
            else for(j=0;j<5;j++)if(id[j]!=0)damage(j,b);
            break;
        case 0x28:case 0x2a:
            if(a==0)enemy(i);
            for(j=0;j<5;j++)if((a!=0 || j==i) && id[j]!=0){
                k=Party.find(poison,j*16,16,b);
                if(op==0x2a){if(k>=0)poison[k]=0;}
                else if(k<0 && v.roll(10)>=party.files.property(id[j],1)){
                    k=Party.find(poison,j*16,16,0);if(k>=0)poison[k]=b;
                }
            }
            break;
        case 0x2e:
            enemy(i);FieldData.check(a<9);
            if(v.roll(10)>party.files.property(id[i],1))status[i*9+a]=b;
            else v.branch(c);
            break;
        case 0x33:
            enemy(i);k=value(i,34);
            if(k!=0)party.data[Party.COLLECT]+=k;else v.branch(a);break;
        case 0x39:
            damage(i,a);party.heal(r,a,0);break;
        case 0x3a:if(boss)v.branch(a);else result=ESCAPED;break;
        case 0x42:cast((short)c<0?i:c,a,b);break;
        case 0x5b:enemy(i);damage(i,Math.min(a,hp[i]/2+1));break;
        case 0x5c:hidden=a;break;
        case 0x5e:enemy(i);if(Party.find(poison,i*16,16,a)<0)v.branch(b);break;
        case 0x60:hp[enemy(i)]=0;break;
        case 0x64:enemy(i);if(hp[i]*100>value(i,11)*a)v.branch(b);break;
        case 0x66:cast((short)i,a,b*5+party.stat(r,17)*v.roll(4));break;
        case 0x67:enemy(i);magic[i]=a;rate[i]=b==0?10:b;break;
        case 0x68:if(enemyTurn)v.branch(a);break;
        case 0x69:result=WON;for(j=0;j<5;j++)id[j]=hp[j]=0;break;
        case 0x6a:
            stole=true;enemy(i);if(stock[i]==0 || (a!=0 && v.roll(10)>=a))break;
            k=value(i,19);
            if(k==0){m=(stock[i]+1)/2;story.cash=Math.min(999999,story.cash+m);stock[i]-=m;}
            else{story.items.change(k,1);stock[i]--;}break;
        case 0x6b:blow=(short)a;break;
        case 0x89:scriptedEnd=true;result=a;break;
        case 0x91:
            enemy(i);for(j=0;j<i;j++)if(id[j]==id[i]){v.branch(a);break;}break;
        case 0x92:casting=a;break;
        case 0x9c:case 0x9e:
            enemy(i);count=0;
            for(j=0;j<slots;j++)if(id[j]==0 || hp[j]==0)count++;
            m=op==0x9c?Math.max(1,a):Math.max(1,(short)b);
            if(op==0x9c){
                if(count==0 || count!=slots-1 || hp[i]<=1){if(b!=0)v.branch(b);break;}
                m=Math.min(m,count);hp[i]=(hp[i]+m)/(m+1);
            }else if(count<m || hidden>0 || status[i*9]!=0 || status[i*9+1]!=0 || status[i*9+2]!=0 || status[i*9+3]!=0){
                if(c!=0)v.branch(c);break;
            }
            for(j=0;j<slots && m>0;j++)if(id[j]==0 || hp[j]==0){
                spawn(j,op==0x9c || a==65535 || a==0?id[i]:a);
                if(op==0x9c)hp[j]=hp[i];
                arrived|=1<<j;m--;
            }
            break;
        case 0x9f:
            enemy(i);
            if(hidden>0 || status[i*9]!=0 || status[i*9+1]!=0 || status[i*9+2]!=0)break;
            // A new form keeps the same combatant, script cursor and ailments.
            row(a);id[i]=a;magic[i]=value(i,15);rate[i]=value(i,16);stock[i]=value(i,20);
            changedForm|=1<<i;break;
        default:throw new IOException("Combat opcode");
        }
    }
    int living(){
        for(int j=0;j<party.data[Party.COUNT];j++)
            if(party.data[54+party.data[Party.MEMBERS+j]]>0)return j;
        for(int j=0;j<party.data[Party.COUNT];j++)
            if(rules.state(j,4))return j;
        return -1;
    }
    int cost(int spell)throws IOException{
        int pos=party.magicRow(spell)*32+24;
        FieldData.check(pos+2<=spells.length);
        return MapData.word(spells,pos);
    }
    int spellData(int row,int col){return (short)MapData.word(spells,32*row+2*col);}
    int defense(int i)throws IOException{return Math.max(0,(short)value(i,23)+(value(i,14)+6)*4);}
    void finish(ScriptVm v)throws IOException{
        if(result==WON){
            resetTurn();
            for(int i=0;i<5;i++)if(id[i]!=0)hook(endAt[i],i);
            int before=story.cash;
            for(int j=0;j<5;j++)if(id[j]!=0){
                story.cash=Math.min(999999,story.cash+value(j,13));
                experience+=value(j,12);
            }
            if(story.world.live()){
                levels=party.gain(experience,ai,growth);
                for(int j=0;j<party.data[Party.COUNT];j++){
                    int r=party.data[Party.MEMBERS+j];
                    // The dead do not earn XP. Recover half the deficit in
                    // each pool after level changes, truncating toward zero.
                    for(int pos=54+r;pos<=60+r;pos+=6){
                        int missing=party.data[pos-12]-party.data[pos];
                        party.data[pos]+=missing/2;
                    }
                }
            }
            reward=story.cash-before;
        }else if(result==ESCAPED && flee!=0)v.branch(flee);
        else if(result==LOST && !scriptedEnd && loss!=0)v.branch(loss);
        else if(result==LOST && story.world.live()){
            // A cutscene fight may end after a fixed number of turns. A
            // zero defeat pointer also allows the field script to continue.
            for(int j=0;j<party.data[Party.COUNT];j++){
                int at=54+party.data[Party.MEMBERS+j];
                if(party.data[at]==0)party.data[at]=1;
            }
        }
        party.data[Party.AUTO]=0;
        for(int i=Party.EXTRA;i<Party.POISON;i++)party.data[i]=0;
        for(int i=0;i<party.data[Party.COUNT];i++)party.cleanse(party.data[Party.MEMBERS+i],3);
        running=false;
    }
}
