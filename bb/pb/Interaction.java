package pb;
import java.io.IOException;
import javax.microedition.lcdui.Graphics;

/** Modal script commands suspend the VM. Fast-forward cannot answer a
 * question, spend money, reload a slot or choose a battle outcome. */
final class Interaction {
    final Story s;
    final Journey game;
    int mode,choice,destination,count,action,ally;
    boolean repeat,targeting;
    int icon,intent,reference;
    static final String[] OTHER={"圍攻","道具","防禦","逃跑","狀態"};
    final int[] list=new int[QuestItems.MAX];
    Interaction(Story s){this.s=s;game=s.game;}
    void reset(){mode=choice=count=action=ally=0;repeat=targeting=false;icon=intent=reference=0;}
    void open(int op,ScriptVm v)throws IOException{
        reset();mode=op;destination=v.a;
        if(op==10)choice=1; // DOS places the cursor on No when a question opens.
        if(op==7){settle(v);return;}
        if(op==0x26){
            byte[] stores=game.files.parts[Banks.DATA][0];
            int base=v.a*18;
            FieldData.check(base+18<=stores.length);
            for(int j=0;j<9;j++){
                int item=MapData.word(stores,base+2*j);
                if(item==0)break;
                list[count++]=item;
            }
        }else if(op==0x27)sale();
    }
    private void sale(){
        count=0;
        for(int j=0;j<s.items.size;j++){
            int id=s.items.ids[j];
            if((game.files.property(id,5)&32)!=0)list[count++]=id;
        }
        if(choice>=count)choice=Math.max(0,count-1);
    }
    private void settle(ScriptVm v)throws IOException{
        Combat b=s.battle;
        if(b.rules.film.busy() || b.rules.pending)return;
        if(b.result!=Combat.PLAY && b.running)b.finish(v);
        if(!b.message() && !b.running){
            if(b.result==Combat.WON && b.rules.film.available && (b.reward>0 || b.experience>0 || b.growth.count>0)){
                action='V';choice=0;repeat=targeting=false;
            }else reset();
        }
    }
    private void options(int k){
        int[] p=s.party.data;
        ally=s.battle.turn;
        int r=p[Party.MEMBERS+ally];
        choice=count=0;
        if(k=='J'){
            for(int i=32;i<64;i++){
                int ref=p[i*6+r];
                if(ref>0 && (game.files.property(ref,5)&2)!=0)list[count++]=ref;
            }
        }else for(int i=0;i<s.items.size;i++){
            int ref=s.items.ids[i];
            if(k=='T'?(game.files.property(ref,5)&4)!=0:(game.files.property(ref,5)&17)==1 && game.files.property(ref,2)>0)
                list[count++]=ref;
        }
        if(count!=0){action=k;s.battle.rules.film.menuStart=s.battle.rules.film.clock;}
        else game.message(k=='J'?"尚無仙術":"沒有可用物品");
    }
    boolean targetsAlly(){
        if(action!='F' && action!='J')return false;
        int flags=game.files.property(list[choice],5);
        return action=='F' || (flags&24)==0;
    }
    boolean allTargets(){
        return intent==Classic.HIT?s.party.special(s.battle.rules.role(s.battle.turn),4)!=0:
               (s.party.files.property(reference,5)&16)!=0;
    }
    void tick(ScriptVm v)throws IOException{
        Combat b=s.battle;
        Classic q=b.rules;
        if(action=='V'){if(!b.growth.advance())reset();return;}
        if(q.film.busy() || q.pending){
            q.film.tick();
            if(!q.film.busy() && q.pending)q.step();
            settle(v);
        }else if(b.running && (repeat || q.d[Party.AUTO]!=0 || !q.can(b.turn) || q.state(b.turn,0) || q.hp(b.turn)==0)){
            order(Classic.HIT,0,b.selected,v);
        }else q.film.tick();
    }
    private void order(int kind,int id,int dest,ScriptVm v)throws IOException{
        if(!s.battle.rules.choose(kind,id,dest)){
            game.message("無法使用");return;
        }
        action=icon=choice=intent=reference=0;targeting=false;
        settle(v);
    }
    private void aim(int type,int item,ScriptVm v)throws IOException{
        intent=type;reference=item;
        Combat b=s.battle;
        if((type==Classic.HIT && b.next(b.selected)==b.selected) || (type==Classic.JOIN && !b.rules.canJoin())){
            order(type,item,b.selected,v);return;
        }
        targeting=true;
    }
    void key(int k,ScriptVm v)throws IOException{
        boolean yes=k==' ',no=k=='X';
        int d=k=='A'||k=='W'?-1:k=='D'||k=='S'?1:0;
        if(mode==7){
            Combat b=s.battle;
            if(game.talk!=null){
                if(yes || no){
                    if(b.speaking)b.message();
                    else settle(v);
                }
                return;
            }
            if(action=='V'){if((yes || no) && !b.growth.advance())reset();return;}
            Classic q=b.rules;
            if(repeat && no){repeat=false;return;}
            if(q.pending || q.film.busy())return;
            if(targeting){
                if(no){targeting=false;return;}
                if(d!=0 && !allTargets())for(int n=0;n<5;n++){
                    b.selected=(b.selected+5+d)%5;
                    if(b.hp[b.selected]>0)break;
                }
                if(yes)order(intent,reference,b.selected,v);
                return;
            }
            if(action=='C'){
                if(yes || no){action='B';choice=4;return;}
                int size=q.d[Party.COUNT];
                ally=(ally+d+size)%size;return;
            }
            if(action=='D'){
                if(no){action='B';choice=1;return;}
                if(d!=0)choice^=1;
                if(yes){int pick=choice;action=0;options(pick==0?'F':'T');
                    if(action==0){action='D';choice=pick;}}
                return;
            }
            if(action=='B'){
                if(no){action=icon=0;return;}
                choice=(choice+OTHER.length+d)%OTHER.length;
                if(!yes)return;
                if(choice==1){action='D';choice=0;return;}
                if(choice==4){action='C';ally=b.turn;return;}
                k="RFZP".charAt(choice);action=icon=0;
            }
            if(action!=0){
                if(no){action=icon=0;return;}
                if((k=='A' || k=='D') && targetsAlly()){
                    int n=s.party.data[Party.COUNT];
                    ally=(ally+d+n)%n;return;
                }
                if(d!=0){choice=(choice+d+count)%count;return;}
                if(!yes)return;
                int kind=action=='J'?Classic.CAST:action=='T'?Classic.THROW:Classic.ITEM;
                if((kind==Classic.CAST && b.cost(list[choice])>q.d[60+q.role(b.turn)]) || targetsAlly())
                    order(kind,list[choice],ally,v);
                else aim(kind,list[choice],v);
                return;
            }
            if(d!=0){icon=k=='W'?0:k=='A'?1:k=='D'?2:3;return;}
            if(k==' ')k="AJHB".charAt(icon);
            if(no && q.undo()){icon=0;return;}
            if(k=='R'){repeat=true;return;}
            if(k=='B'){action='B';choice=0;q.film.menuStart=q.film.clock;return;}
            if(k=='J'||k=='F'||k=='T'){options(k);return;}
            if(k=='H'){aim(Classic.JOIN,q.spell(b.turn),v);return;}
            if(k=='Z'){order(Classic.GUARD,0,0,v);return;}
            if(k=='P'||no){
                if(!b.boss)order(Classic.FLEE,0,0,v);
                else game.message("無法逃跑");
                return;
            }
            if(yes)aim(Classic.HIT,0,v);
            return;
        }
        if(mode==0x4d){reset();return;}
        if(mode==10){
            if(d!=0)choice^=1;
            if(yes || no){if(no || choice==1)v.branch(destination);reset();}
            return;
        }
        if(no){reset();return;}
        if(count==0)return;
        choice=(choice+count+d)%count;
        if(!yes)return;
        int id=list[choice],price=game.files.property(id,1);
        if(mode==0x26){
            if(s.cash<price || s.items.count(id)>=99 ||
               (s.items.size==QuestItems.MAX && s.items.count(id)==0)){game.message("無法購買");return;}
            s.items.change(id,1);s.cash-=price;
        }else{
            if(s.cash+price/2>999999)return;
            s.items.change(id,-1);s.cash+=price/2;sale();
        }
    }
    void paint(Graphics g)throws IOException{
        MenuArt a=game.art;
        if(mode==7){
            BattleView film=s.battle.rules.film;
            if(action=='C'){a.memberStatus(g,s.party,ally);return;}
            if(film.available)film.paint(g,this);
            else a.fight(g,s.battle,s.party);
            if(targeting || (film.available && (action=='J' || action=='F' || action=='T' || action=='B' || action=='D' || action=='V')))return;
            if(action=='D'){
                a.box(g,28,74,186,142,9);
                a.word(g,23,68,110,choice==0?MenuArt.GOLD:MenuArt.IVORY);
                a.word(g,24,68,154,choice==1?MenuArt.GOLD:MenuArt.IVORY);
                return;
            }
            if(action=='B'){
                a.box(g,8,34,186,278,9);
                for(int j=0;j<OTHER.length;j++){
                    if(j==choice)MenuArt.pointer(g,38,85+44*j);
                    a.label(g,OTHER[j],68,70+44*j,choice==j?MenuArt.GOLD:MenuArt.IVORY);
                }
            }else if(action!=0){
                a.box(g,20,12,600,246,9);
                int start=choice/4*4;
                a.label(g,action=='J'?"仙術":"物品",55,35,MenuArt.GOLD);
                if(targetsAlly())a.word(g,s.party.stat(s.party.data[Party.MEMBERS+ally],3),336,35,MenuArt.GREEN);
                for(int i=start;i<count && i<start+4;i++){
                    int y=84+(i-start)*39;
                    if(i==choice)MenuArt.pointer(g,56,y+15);
                    a.word(g,list[i],90,y,i==choice?MenuArt.GOLD:MenuArt.IVORY);
                    a.label(g,action=='J'?"真氣 "+s.battle.cost(list[i]):"共 "+s.items.count(list[i])+" 件",387,y,MenuArt.GREEN);
                }
            }
        }else if(mode==10 || mode==0x4d){
            a.box(g,146,148,348,106,0);
            if(mode==10){
                MenuArt.pointer(g,188+choice*146,199);
                a.label(g,"是",218,184,choice==0?MenuArt.GOLD:MenuArt.IVORY);
                a.label(g,"否",364,184,choice==1?MenuArt.GOLD:MenuArt.IVORY);
            }else a.label(g,"按鍵繼續",243,184,MenuArt.GOLD);
        }else{
            a.box(g,22,16,596,368,0);
            a.label(g,(mode==0x26?"買入":"賣出")+"   文錢 "+s.cash,55,46,MenuArt.GOLD);
            if(count==0)a.label(g,"無物品",218,180,MenuArt.IVORY);
            int first=choice/6*6;
            for(int j=first;j<count && j<first+6;j++){
                int id=list[j],y=96+(j-first)*42;
                if(j==choice)MenuArt.pointer(g,55,y+14);
                a.word(g,id,85,y,j==choice?MenuArt.GOLD:MenuArt.IVORY);
                a.label(g,"x"+s.items.count(id),321,y,MenuArt.GREEN);
                a.label(g,""+game.files.property(id,1)/(mode==0x26?1:2),480,y,MenuArt.IVORY);
            }
        }
    }
}
