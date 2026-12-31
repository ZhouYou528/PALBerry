package pb;

import java.io.IOException;

/** Beyond the opening, the DOS event and scene pointers are the progression
 * state. No linear chapter counter or list of authorized NPCs is required. */
final class Campaign {
    static final int ARRIVAL=17;
    final Story host;
    final Journey g;
    final FieldData f;
    final int[] auto,wait;
    private final ScriptVm runner;
    private int previous,lockedX,lockedY,blocked;
    int used,selected,owner,delay,follow,arrivalX=-1,arrivalY;
    boolean travel,important,done;
    Campaign(Story h){
        host=h;g=h.game;f=h.f;
        auto=new int[f.limit];wait=new int[f.limit];
        runner=new ScriptVm(f.code,f.limit,new java.util.Random());
    }
    boolean live(){return host.part==ARRIVAL;}
    void reset(){
        previous=blocked=0;done=false;clear();
    }
    void clear(){arrivalX=-1;owner=used=selected=delay=follow=0;travel=important=false;}
    void init(){
        for(int i=1;i<f.limit;i++){
            f.reset(i);
            auto[i]=f.obj(i,5);wait[i]=0;
            g.face[i]=f.obj(i,10)&3;g.autoStep[i]=f.obj(i,11);
        }
    }
    private void migrate()throws IOException{
        init();
        for(int n=f.deferred;n<f.world.length && f.world[n]!=0;n++){
            int p=f.world[n]-1,i=f.arg(p,0),a=f.arg(p,1),b=f.arg(p,2);
            switch(f.op(p)){
            case 0x13:f.nx[i]=a;f.ny[i]=b;break;
            case 0x16:g.face[i]=a;g.autoStep[i]=b;break;
            case 0x24:auto[i]=a;break;
            }
        }
        // Opening poses that were implicit in F2-F4.
        f.nx[84]=f.arg(5316,0)*32+16;f.ny[84]=f.arg(5316,1)*16+8;
        auto[84]=11;g.face[84]=0;
        if(host.innX>0){f.nx[57]=host.innX;f.ny[57]=host.innY;}
        for(int i=1;i<f.limit;i++)if(f.taken[i] && f.loot[i]!=0){
            host.items.change(f.loot[i],1);f.state[i]=0;f.taken[i]=false;
        }
        host.part=ARRIVAL;
    }
    void board()throws IOException{
        host.begin(117,f.script(117),0);
        migrate();
        owner=117;important=true;
    }
    void enter(){
        previous=blocked=0;
        host.party.align(g);
    }
    void relocated(){previous=blocked=0;}
    void lock(int id){previous=id;lockedX=g.x;lockedY=g.y;}
    void failed(){blocked=owner;lock(owner);clear();}
    // A one-way departure can span a scene switch. The walking actor
    // remains visible until its hide instruction, but cannot greet the
    // party again while finishing that exit, including after a reload.
    private boolean leaving(int i){
        int p=auto[i];
        if(p<=0)return false;
        int op=f.op(p);
        if(op==0x10 || op==0x11 || op==0x7c || op==0x82)p++;
        return f.op(p)==0x49 && f.arg(p,0)==65535 && f.arg(p,1)==0;
    }
    private boolean near(int i,int x,int y,boolean manual){
        int mode=f.mode[i];
        if(mode==0 || !f.visible(i) || f.script(i)<=0 || f.op(f.script(i))==0)return false;
        int radius=mode>=4?(mode-4)*32+16:manual?mode*32+1:0;
        int d=f.distance(i,x,y);
        if(manual && d>=radius){
            // The island's five-charm chest sits across a blocked strip.
            // The nearest tile connected to the lotus landing is 96 away.
            if(i==264)radius=97;
            else radius=d<=80 && f.pickup(i)!=0?81:49;
        }
        return d<radius && !leaving(i);
    }
    boolean contact(boolean manual,int x,int y,boolean take)throws IOException{
        if(lockedX!=g.x || lockedY!=g.y)previous=blocked=0;
        int pick=select(manual,x,y,take);
        if(pick==0)return false;
        start(pick);return true;
    }
    int select(boolean manual,int x,int y,boolean take){
        int pick=0,score=9999;
        for(int i=f.first(g.scene),end=f.first(g.scene+1);i<end;i++){
            if(!manual && (i==previous || i==blocked || f.mode[i]<4))continue;
            if(!near(i,x,y,manual) || (take && f.pickup(i)==0))continue;
            int d=f.distance(i,x,y);
            if(manual){
                int facing=f.distance(i,x+FieldData.dx(g.dir),y+FieldData.dy(g.dir));
                if(facing<d){
                    // A distant speaker can stand behind the front row of
                    // bystanders. A deliberate turn must reach the back row.
                    if(f.mode[i]==3 && d>=64 && d<=96)d-=96;
                    d-=24;
                }
                if(f.mode[i]>=4)d+=24;
            }
            // Two chests share a tile. Once one is empty, Space and P must
            // both reach the other without moving either event in the save.
            if(d<score || (manual && d==score && f.nx[i]==f.nx[pick] && f.ny[i]==f.ny[pick]
                    && f.script(pick)==887 && f.pickup(i)!=0)){score=d;pick=i;}
        }
        return pick;
    }
    void start(int i)throws IOException{
        host.begin(i,f.script(i),0);
        owner=i;lock(i);
        if(f.mode[i]<4 && f.obj(i,9)==3){
            g.dir=FieldData.facing(f.nx[i]-g.x,f.ny[i]-g.y);
            g.face[i]=(g.dir+2)&3;g.autoStep[i]=0;
        }
    }
    boolean usable(int item){
        int flags=g.files.property(item,5);
        return (host.items.count(item)>0 || (flags&3)==3 && host.party.equipped(item)>0) &&
            ((flags&1)!=0 && g.files.property(item,2)>0 || (flags&2)!=0 && g.files.property(item,3)>0);
    }
    static final int HAMMER=279;
    boolean statue(int i){return live() && g.scene==17 && i>=238 && i<=243;}
    boolean canBreak(){
        if(g.scene!=17 || !live() || !usable(HAMMER))return false;
        // Follow the hammer's target list in script order. The item VM
        // remains responsible for facing, sound, consumption and the lotus.
        int p=g.files.property(HAMMER,2);
        for(int n=0;n<6 && f.op(p)==0x81;n++){
            int id=f.arg(p,0);
            if(statue(id) && host.itemTarget(id,f.arg(p,1)))return true;
            p=f.arg(p,2);
        }
        return false;
    }
    boolean use(int item,int role)throws IOException{
        return apply(item,role,(g.files.property(item,5)&1)==0);
    }
    boolean apply(int item,int role,boolean equip)throws IOException{
        if(!usable(item))return false;
        int flags=g.files.property(item,5);
        if(equip && ((flags&2)==0 || host.items.count(item)==0 || g.files.property(item,3)<=0))return false;
        if(equip && (flags&(64<<role))==0)return false;
        int p=g.files.property(item,equip?3:2);
        host.begin(role,p,0);
        used=item;selected=equip?3:2;
        return true;
    }
    void commitCursor(ScriptVm v,int entry)throws IOException{
        if(v.resume!=0){
            if(owner>0 && f.script(owner)==entry)f.changed[owner]=v.resume;
            if(owner<0 && f.sceneEntry(-owner,1)==entry)f.world[-owner*3+1]=v.resume+1;
            if(used!=0 && selected==2)f.world[f.scriptSlot(used,0)]=v.resume+1;
        }
        if(used!=0 && selected==2 && host.success && (g.files.property(used,5)&8)!=0 &&
            host.items.count(used)>0)host.items.change(used,-1);
        used=selected=owner=0;
    }
    // Animated entities maintain one independent cursor apiece, even if a
    // cutscene finishes or changes maps. Only the current scene consumes time.
    void install(int i,int pc)throws IOException{
        FieldData.check(i>0 && i<f.limit && (pc==0 || f.op(pc)>=0));
        auto[i]=pc;wait[i]=0;
    }
    boolean pulse()throws IOException{
        boolean dirty=false;
        for(int i=f.first(g.scene),end=f.first(g.scene+1);i<end;i++){
            int p=auto[i];
            if(p==0 || !f.visible(i))continue;
            if(wait[i]>0){wait[i]--;continue;}
            if(f.op(p)==0x4c && (host.pc!=0 || f.distance(i,g.x,g.y)>768))continue;
            runner.start(p,i,true);
            runner.iterations=-wait[i];wait[i]=0;
            for(int n=0;n<16;n++){
                int op=runner.step();
                if(op==ScriptVm.END){auto[i]=0;break;}
                if(op==ScriptVm.MORE){
                    int code=f.op(runner.at);
                    if(runner.nested() || code==3 || code==4 || code==6)continue;
                    break;
                }
                if(op!=9 && op!=0x47 && f.distance(i,g.x,g.y)<640)dirty=true;
                if(op==9)wait[i]=Math.max(0,runner.a-1);
                else if(op==0x47){
                    if(f.distance(i,g.x,g.y)<400)host.effects.execute(op,runner,host.skipping(),0);
                }else if(op==0x15){g.dir=runner.a&3;host.pose=g.dir*3+runner.b;}
                else if((op==0x7d || op==0x6c) && runner.a==65535 &&
                    (f.nx[i]+(short)runner.b<0 || f.nx[i]+(short)runner.b>=2048 ||
                     f.ny[i]+(short)runner.c<0 || f.ny[i]+(short)runner.c>=2048)){
                    // Continuous travel tracks leave the map. Retire just this
                    // cursor until the next explicit placement and activation.
                    auto[i]=0;break;
                }else if(op!=5 && op!=0xffff)host.event(runner,op);
                if(!runner.nested())break;
            }
            if(auto[i]==p)auto[i]=runner.pc;
            if(runner.iterations>0)wait[i]=-runner.iterations;
        }
        return dirty;
    }
    boolean idle(){
        try{return pulse();}
        catch(IOException bad){
            if(runner.actor>0 && runner.actor<f.limit)auto[runner.actor]=0;
            g.message("Auto "+runner.at);return true;
        }
    }
    String hint(){
        if(host.items.count(273)>0 && g.scene<=20)return "回客棧送藥";
        if(g.scene==15)return f.script(226)==8660 || f.script(226)==9449?"前往仙靈島":"碼頭找張四";
        if(g.scene==16)return "穿過樹林";
        if(g.scene==17)return f.state[263]>0?"走上蓮花":"破石像";
        if(g.scene==272)return "祭壇";
        return "";
    }
    // Hints are calculated on demand only. Never advance an NPC cursor
    // merely to see which of the available script branches may be useful.
    String advice(){
        int scene=g.scene;
        if(scene==17 && f.state[263]<=0){
            int n=0;
            for(int i=238;i<=243;i++)if(f.state[i]>0)n++;
            return "靠近石像按空格  尚有 "+n+" 座";
        }
        if(scene<=20 && host.items.count(273)>0)
            return scene==2?"靠近李大娘按 F 使用紫金丹":"帶藥回客棧找李大娘";
        if(scene==15 && (f.script(226)==8660 || f.script(226)==9449))return "往右上方穿過樹林";
        if(scene==15)return "到岸邊找張四乘船";
        if(scene>=14 && scene<=20 && f.script(226)==9454)return "返回岸邊找張四";
        if(scene==17)return "走上蓮花繼續前進";
        if(scene==18 || scene==19 || scene==20)
            return host.party.data[Party.COUNT]>1?"到水月宮內查看":"到水月宮尋找仙藥";
        if(scene==11 && f.visible(196))return "靠近道士按空格";
        if(scene==1 && f.visible(28))return "查看客房裡的布袋";
        if(scene==3 && f.visible(57))return "找李大娘說話";
        if(scene==5 && f.visible(127))return "到碼頭找船家";
        if(scene==49 && host.items.count(285)>0)return "面向空地放捕獸夾";
        if(scene==173 || (scene>=214 && scene<=226 && f.visible(3019)))
            return "傀儡蟲  "+host.items.count(152)+" / 36";
        if(scene==272)return f.visible(4923)?"靠近祭壇使用聖靈珠":"面向石柱使用對應靈珠";
        if(scene==281)return f.visible(5056)?"先存檔再往前走":"進入大殿尋找教主";
        int nearest=0,range=9999;
        for(int i=f.first(scene),end=f.first(scene+1);i<end;i++){
            if(f.mode[i]==0 || !f.visible(i) || f.script(i)<=0 || f.op(f.script(i))==0)continue;
            int d=f.distance(i,g.x,g.y);
            if(d>=range || f.op(f.script(i))==7 || f.pickup(i)!=0)continue;
            if(d<range){range=d;nearest=i;}
        }
        if(nearest==0)return "位置 "+g.x+" "+g.y;
        if(range<=48)return f.portal[nearest]!=0?"靠近入口按空格":"面向目標按空格或按 F";
        int dx=f.nx[nearest]-g.x,dy=f.ny[nearest]-g.y;
        String direction=(Math.abs(dx)>24?(dx<0?"左":"右"):"")+(Math.abs(dy)>12?(dy<0?"上":"下"):"");
        return (f.portal[nearest]!=0?"附近入口在":"附近互動點在")+direction+"方";
    }
}
