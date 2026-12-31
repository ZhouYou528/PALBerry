import java.lang.reflect.*;
import java.util.*;

/** Exercises the installed JAR using a separately supplied game. Tests using
 * isolated event roots are diagnostics, not a claim that all routes were walked. */
class CampaignTest extends HarborTest {
    static final boolean natural=Boolean.getBoolean("pb.natural");
    static Object world,battle,party,ui;
    static int[] data;
    static Method first,start,script,deadline;
    static int n(Object o,String s)throws Exception{return Commands.n(o,s);}
    static int[] a(Object o,String s)throws Exception{return Commands.array(o,s);}
    static void put(Object o,String s,Object v)throws Exception{Commands.put(o,s,v);}
    static boolean fast=true,audit;
    static int pages,rounds,high,commands,events;
    static int pc(int id)throws Exception{return (int)script.invoke(f,id);}
    static int first(int scene)throws Exception{return (int)first.invoke(f,scene);}
    // The opening rescue is balanced around the sword technique learned
    // the previous night. Select it from the actual menu, never inject a spell.
    static boolean castKnown(int ref)throws Exception{return castKnown(ref,-1);}
    static boolean castKnown(int ref,int slot)throws Exception{
        send('J');if(n(ui,"action")!='J')return false;
        int[] list=a(ui,"list");
        for(int j=0;j<n(ui,"count");j++){
            if(list[n(ui,"choice")]==ref){
                for(int j2=0;j2<3 && slot>=0 && n(ui,"ally")!=slot;j2++)send('D');
                send(' ');if((boolean)get(ui,"targeting"))send(' ');return true;
            }
            send('S');
        }
        send('X');return false;
    }
    // Play a real party turn, choosing affordable damage spells in boss
    // encounters. The generic route still trains on field encounters.
    static boolean plan()throws Exception{
        int r=data[n(party,"MEMBERS")+n(battle,"turn")];
        int mp=data[60+r],hp=data[54+r];
        if(hp==0 || mp==0 || data[n(party,"STATUS")+r*9+3]>0)return false;
        int[] targetHp=a(battle,"hp");
        int foe=a(battle,"id")[n(battle,"selected")];
        boolean train=Boolean.getBoolean("pb.train");
        if(train && foe==462 && r==0 && data[58]>0){
            if(data[n(party,"STATUS")+42]==0 && mp>=18 && castKnown(310,1))return true;
            if(data[58]<540 && mp>=40 && castKnown(299,1))return true;
        }
        if(foe==546){
            // The final boss attacks the whole group. Protect the healer
            // and use the warrior's single-target heal on wounded allies.
            if(r==0){
                int status=n(party,"STATUS");
                if(train && data[55]>0 && data[55]<480 && mp>=40 && castKnown(299,1))return true;
                if(data[58]>0 && data[58]<540 && mp>=40 && castKnown(299,2))return true;
                if(train && data[55]>0 && data[status+15]==0 && mp>=18 && castKnown(310,1))return true;
            }
            if(r==1 && data[n(party,"STATUS")+42]==0 && data[58]>0 && mp>=11 && castKnown(309,2))return true;
            if(r==4 && hp<360 && mp>=40 && castKnown(299))return true;
        }
        // The routing fixture without field training earns much less gold.
        // Reserve its money for the two longest encounters.
        boolean spend=foe==519 || foe==546 ||
            train && (foe==462 || foe==528 || foe==474 || foe==512 || foe>=539 && foe<=545);
        if(spend && (r==2 || r==4) && stat("cash")>1000 && castKnown(394))return true;
        if(data[102+r]>=800 && targetHp[n(battle,"selected")]<800)return false;
        if(data[36+r]>=9 && ((boolean)get(battle,"boss") || targetHp[n(battle,"selected")]>=1100)){
            int st=n(party,"STATUS")+9*r;
            if(r==1 && targetHp[n(battle,"selected")]>2000 && data[st+6]==0 && mp>=11 && castKnown(309))return true;
            if(mp>=40 && r==1){
                for(int i=0;i<data[n(party,"COUNT")];i++){
                    int other=data[n(party,"MEMBERS")+i];
                    if(data[54+other]>0 && data[54+other]<=data[42+other]*7/10 && castKnown(300))return true;
                }
            }
            if(hp*2<data[42+r] && mp>=40 && castKnown(299))return true;
            if(hp*2<data[42+r] && mp>=18 && castKnown(298))return true;
            if(targetHp[n(battle,"selected")]>800){
                if(data[st+6]==0 && mp>=18 && castKnown(310))return true;
                if(data[st+5]==0 && mp>=13 && castKnown(311))return true;
                if(data[st+5]!=0 || data[102+r]>=800)return false;
            }
        }
        if(hp<data[42+r]*2/5 && r==1 && mp>=10 && castKnown(297))return true;
        int[] foes=a(battle,"hp");
        int alive=0,best=0,score=0;
        for(int h:foes)if(h>0)alive++;
        byte[] spells=(byte[])get(battle,"spells");
        Method property=Sweep.method(prop("files"),"property",int.class,int.class);
        for(int i=32;i<64;i++){
            int m=data[6*i+r];if(m<=0)continue;
            int flags=(int)property.invoke(prop("files"),m,5);
            if((flags&10)!=10)continue;
            int o=32*(int)property.invoke(prop("files"),m,0);
            if(o+32>spells.length || word(spells,o+24)>mp)continue;
            int power=(short)word(spells,o+26);
            if((flags&16)!=0)power*=alive;
            if(power>score){score=power;best=m;}
        }
        return best!=0 && castKnown(best);
    }
    static void complete()throws Exception{
        boolean skipped=false;
        Set<Integer> refused=new HashSet<>();
        for(int t=0;stat("pc")!=0;t++){
            if(t>20000)throw new AssertionError("hang "+stat("pc"));
            if(stat("battleFade")!=0){arriveBattle();if(natural)NaturalWalk.startBattle();continue;}
            int mode=n(ui,"mode");
            if(FieldHints.audit)FieldHints.inspect(mode);
            if(mode!=0){
                if(natural && mode==7)NaturalWalk.checkBattle();
                if(mode==7 && prop("talk")==null){
                    Object rules=get(battle,"rules");
                    if((boolean)get(rules,"pending") || n(get(rules,"film"),"action")!=0){
                        fightTick();
                        if(!fast && !audit && t%73==1)render();
                        continue;
                    }
                    rounds++;
                    if(!audit && !(boolean)get(ui,"targeting") && n(ui,"action")==0 &&
                        ((boolean)get(battle,"boss") || a(battle,"hp")[n(battle,"selected")]>100) && plan())continue;
                    if(audit && rounds%40==0)render();
                }
                if(mode==10 && SideTest.active)SideTest.answer();
                else if(mode==10){
                    if(Boolean.getBoolean("pb.no") && refused.add(stat("pc")))send('X');
                    else{
                        // The previous JAR used Yes as its initial selection.
                        if(n(ui,"choice")!=0)send('A');
                        send(' ');
                    }
                }else send(mode==38 || mode==39?'X':' ');
                skipped=false;
            }else if(fast && !skipped && !FieldHints.audit){send('X');skipped=true;}
            else if(prop("talk")!=null){pages++;send(' ');}
            if(stat("pc")==0)break;
            if(prop("talk")!=null)continue;
            if(n(ui,"mode")==0){
                long next=(long)deadline.invoke(play(),clock);
                if(next==Long.MAX_VALUE)throw new AssertionError("asleep "+stat("pc"));
                clock=Math.max(clock,next);
            }
            int before=stat("budget");update.invoke(play(),clock);
            int used=before-stat("budget");high=Math.max(high,used);commands+=used;
            if(used>64)throw new AssertionError("slice "+used);
            if(!fast && t%(natural?83:audit?47:13)==0)try{render();}catch(Exception e){System.out.println("render at"+debug());throw e;}
        }
        if(prop("note").toString().contains("stopped") || prop("note").toString().startsWith("Auto "))
            throw new AssertionError(prop("note").toString()+debug());
        if(prop("note").toString().contains("失敗"))throw new AssertionError("journal write");
    }
    static Method select;
    static int searched,attempts;
    static int[] queue=new int[16384],seen=new int[16384];
    // Breadth-first search over the loaded map. Enemies that can be
    // defeated may move out of the way. Freeze wandering actors, then
    // exercise the real interaction selector at the chosen destination.
    static boolean reach(int id,boolean probe)throws Exception{
        int scene=val("scene"),px=val("x"),py=val("y"),dir=val("dir");
        int tx=vector("nx")[id],ty=vector("ny")[id],mode=vector("mode")[id];
        int h=0,t=0;map=get(prop("map"),"data");
        int sx=px/16,sy=py/8;
        if(((sx+sy)&1)!=0)sx^=1;
        int key=(sy<<6)+(sx>>1);
        seen[key]=++attempts;queue[t++]=key;
        int closest=Integer.MAX_VALUE;
        while(h<t){
            int z=queue[h++],y=(z>>6)*8,x=(z&63)*32+((y&8)<<1);
            int dist=Math.abs(tx-x)+Math.abs(ty-y)*2;
            closest=Math.min(closest,dist);
            for(int d=0;d<4;d++){
                int xx=x+(d<2?-16:16),yy=y+(d==0||d==3?8:-8);
                if(dist<=Math.max(96,mode*32)){
                    put(play(),"dir",d);
                    boolean manual=(int)select.invoke(world,true,x,y,false)==id;
                    if(manual || mode>=4 && (int)select.invoke(world,false,xx,yy,false)==id){
                        if(probe){put(play(),"dir",dir);return true;}
                        searched++;
                        put(play(),"x",x);put(play(),"y",y);
                        if(manual)send(' ');
                        else send("SAWD".charAt(d));
                        for(int j=0;j<6 && stat("pc")==0;j++)update.invoke(play(),clock+=70);
                        require(stat("pc")!=0 && n(world,"owner")==id,"contact "+id+" got "+n(world,"owner"));
                        return true;
                    }
                }
                if(xx<0 || yy<0 || xx>=2048 || yy>=2048)continue;
                int a=(yy/8<<6)+xx/32;
                if(seen[a]==attempts)continue;
                seen[a]=attempts;
                if((boolean)blocked.invoke(map,xx,yy))continue;
                if((boolean)occupied.invoke(f,scene,xx,yy)){
                    boolean fixed=false;
                    for(int i=first(scene);i<first(scene+1);i++){
                        if(vector("state")[i]>=2 && Math.abs(vector("nx")[i]-xx)+Math.abs(vector("ny")[i]-yy)*2<16 &&
                           (pc(i)<40000 || vector("mode")[i]==0))fixed=true;
                    }
                    if(fixed)continue;
                }
                queue[t++]=a;
            }
        }
        put(play(),"dir",dir);
        if(probe)return false;
        throw new AssertionError("no path to "+id+" scene="+scene+" at="+px+","+py+" nearest="+closest+" visited="+t);
    }
    static void act(int id)throws Exception{
        if(natural){NaturalWalk.event(id);return;}
        int scene=val("scene");
        require(id>=first(scene) && id<first(scene+1) && vector("state")[id]>0 && pc(id)>0,
                "not active "+scene+" id "+id+" state "+vector("state")[id]+" pc "+pc(id));

        events++;
        require((boolean)Sweep.method(f,"visible",int.class).invoke(f,id),"hidden "+id);
        if(select!=null)reach(id,false);
        else start.invoke(world,id);
        try{complete();}catch(Exception|AssertionError e){throw new AssertionError("event "+id+debug(),e);}
    }
    static void loadAuto()throws Exception{
        Commands.put(play(),"slot",1);
        send('L');send('W');send(' ');
        require(prop("loading")!=null && val("slot")==4,"campaign slot missing");
        for(int n=0;n<64 && val("fade")!=0;n++)update.invoke(play(),clock+=68);
        require(val("fade")==0 && stat("pc")==0 && stat("part")==17,"world load");
    }
    static void item(int id)throws Exception{ useItem(id,0); }
    static void useItem(int id,int ally)throws Exception{
        send('F');
        int[] bag=a(prop("art"),"ids");
        int len=n(prop("art"),"size");
        for(int i=0;i<len && bag[val("pick")]!=id;i++)send('D');
        require(len>0 && bag[val("pick")]==id,"missing item "+id);
        if(!audit)render();
        send(' ');
        if(val("panel")==7){
            for(int i=0;i<ally;i++)send('S');
            render();send(' ');
        }
        require(stat("pc")!=0,"item not invoked "+id);
        complete();
    }
    static void stone(int id)throws Exception{
        Object effect=get(story,"effects");
        int x=val("x"),y=val("y");
        require((boolean)Sweep.method(world,"canBreak").invoke(world),"no hammer shortcut "+id);
        if(id==239 || id==242){
            send('F');
            require(val("panel")==4 && a(prop("art"),"ids")[val("pick")]==279,"hammer not preselected");
        }
        send(' ');
        require(n(world,"used")==279 && stat("pc")!=0,"bypassed hammer script");
        update.invoke(play(),clock+=60);
        require(n(world,"owner")==id && vector("state")[id]>0,"wrong hammer target");
        render();
        var frame=lcd();
        int[] before=new int[640*400],row=new int[640];
        frame.getRGB(before,0,640,0,40,640,400);
        int[] phases={0,2,4,1,5,3};
        int[] palette=a(get(prop("map"),"data"),"palette");
        int[] pairs=null,after=new int[640*400];
        int w=0,h=0,px=0,py=0;
        long begin=0;
        for(int step=0;step<=66;step++){
            long due=(long)deadline.invoke(play(),clock);
            require(due-clock==(step==0?60:16),"stone deadline "+step);
            require(!(boolean)update.invoke(play(),due-1),"early stone paint");
            update.invoke(play(),clock=due);
            require(n(effect,"dissolving")== (step==66?0:id) && n(effect,"opacity")==0,"stone blackout "+id);
            render();
            if(step==0){
                Object fade=get(effect,"local");
                pairs=a(fade,"pairs");w=n(fade,"w");h=n(fade,"h");begin=clock;
                px=2*(vector("nx")[id]-n(prop("map"),"x"))-w/2;
                py=2*(vector("ny")[id]+7-n(prop("map"),"y"))-h;
                require(w*h<=32768,"stone surface "+w+"x"+h);
                put(effect,"dissolving",0);render();
                frame.getRGB(after,0,640,0,40,640,400);
                put(effect,"dissolving",id);render();
            }else if(step==66)require(clock-begin==1056 && get(effect,"local")==null,"stone timing / release");
            else require(a(get(effect,"local"),"pairs")==pairs,"allocated another fade buffer");
            int changes=0;
            for(int j=0;j<400;j++){
                frame.getRGB(row,0,640,0,j+40,640,1);
                for(int i=0;i<640;i++){
                    int original=before[j*640+i];
                    if(i<px || i>=px+w || j<py || j>=py+h){
                        if(row[i]!=original)throw new AssertionError("map flashed "+id+" "+i+","+j);
                        continue;
                    }
                    int code=pairs[(j-py)*w+i-px];
                    if(code==0 || original!=palette[(code>>8)-1] || (after[j*640+i]==original && original!=palette[code&255])){
                        if(row[i]!=original)throw new AssertionError("occlusion lost "+id+" "+i+","+j);
                        continue;
                    }
                    int ink=(code>>8)-1,back=code&255;
                    int tick=step-phases[((py/2+(j-py)/2)*320+px/2+(i-px)/2)%6];
                    int delta=(back&15)-(ink&15);
                    int color=step==66?back:tick<0?ink:(back&240)+(ink&15)+Integer.signum(delta)*Math.min(Math.abs(delta),tick/6);
                    if(row[i]!=palette[color])throw new AssertionError("defeat palette mismatch "+id+" "+step+" "+i+","+j+" origin="+px+","+py+" actual="+Integer.toHexString(row[i])+" expected="+Integer.toHexString(palette[color]));
                    if(original!=row[i])changes++;
                }
            }
            if(step==66)require(changes>1000,"stone not removed");
            if(step==2 && id==241 && !Boolean.getBoolean("pb.controls")){
                send('X');update.invoke(play(),++clock);
                require(n(effect,"dissolving")==0 && n(effect,"mode")==0,"stale stone on skip");
                break;
            }
        }
        complete();
        require(x==val("x") && y==val("y") && !(boolean)Sweep.method(world,"canBreak").invoke(world),"ghost hammer target");
    }
    static void arrival()throws Exception{
        fast=false;
        walk(117);
        if(stat("pc")==0)send(' ');
        require(stat("pc")!=0,"boarding unavailable");
        complete();
        require(val("scene")==15 && stat("part")==17 && val("x")==752 && val("y")==808,"landing");
        if(natural)NaturalWalk.saveCheck();else loadAuto();
        require(val("scene")==15 && Commands.count(279)==1,"arrival save");
        if(natural)act(227);else{walk(227);complete();}require(val("scene")==16,"door on beach");
        System.out.println("PASS pier save -> boarding -> island -> restore and walk to forest");
        act(229);require(val("scene")==17,"grove");
        require(!(boolean)Sweep.method(world,"canBreak").invoke(world),"distant hammer shortcut");
        item(279);require(Commands.count(279)==1,"premature item use");
        for(int id=238;id<=243;id++){
            if(natural)NaturalWalk.approach(id);
            else {put(play(),"x",vector("nx")[id]-16);put(play(),"y",vector("ny")[id]+8);put(play(),"dir",2);
            }
            if(natural){send(' ');require(n(world,"used")==279,"hammer not usable "+id);complete();}
            else stone(id);
            require(vector("state")[id]==0,"statue "+id);
            require(Commands.count(279)==(id==243?0:1),"hammer consumption");
            if(id==240){
                if(natural && NaturalWalk.extras){
                    require(Commands.count(237)==1 && Commands.count(153)==1,"opening items after boarding");
                    act(264);
                    for(int j=67;j<72;j++)require(Commands.count(j)>0,"missing charm "+j);
                }
                if(natural)NaturalWalk.saveCheck();
                else {Sweep.method(play(),"checkpoint").invoke(play());loadAuto();}
                require(vector("state")[238]==0 && vector("state")[240]==0 && vector("state")[241]==2,"statue restore");
            }
        }
        require(vector("state")[263]==1,"lotus not unlocked");
        if(natural)System.out.println("PASS six stones and mid-puzzle restore");
        else System.out.println("PASS 6 local stone dissolves, Space, bag, skip, one hammer consumed, mid-puzzle save");
        act(263);act(266);
        if(natural){
            act(214);require(Commands.count(92)>0 && vector("state")[214]==0,"hidden pickup");
            act(204);act(205);
        }
        act(203);act(271);act(269);act(343);
        require(Commands.count(273)==1,"medicine");
        if(natural && NaturalWalk.extras){
            act(364);NaturalWalk.saveCheck();act(364);NaturalWalk.saveCheck();
            act(364);NaturalWalk.saveCheck();act(364);
            require(Commands.count(61)>=3 && Commands.count(179)==1,"chest layers");
            System.out.println("PASS optional island chests");
        }
        act(349);act(343);act(342);act(268);act(202);act(265);act(230);act(226);
        require(val("scene")==5 && Commands.count(273)==1,"return to pier");
        System.out.println("PASS return with medicine");
        act(116);act(95);act(50);
        if(natural)NaturalWalk.approach(35);
        else {put(play(),"x",vector("nx")[35]-16);put(play(),"y",vector("ny")[35]+8);put(play(),"dir",2);}
        item(273);
        require(val("scene")==1 && Commands.count(273)==0,"medicine delivery");
        System.out.println("PASS delivery, new scene entry and wake up");
        if(natural){act(10);if(val("x")>1000)act(10);act(1);act(60);}
        else act(4);
        act(45);act(97);act(150);act(171);act(196);
        act(195);if(natural)act(172);act(170);steps("train161,8");act(149);act(95);act(57);if(natural){act(61);act(46);act(8);}else act(51);
        steps("28");
        require(data[n(party,"COUNT")]==2 && pc(57)==7031,"rescue count="+data[n(party,"COUNT")]+" pc="+pc(57)+" note="+prop("note")+" stats="+Arrays.toString(Arrays.copyOfRange(data,36,66)));
        if(natural)NaturalWalk.saveCheck();else loadAuto();
        require(data[n(party,"COUNT")]==2,"party after restore");
        act(4);act(57);act(45);act(96);act(124);act(117);
        act(227);act(229);require(val("scene")==18,"shortcut");act(266);act(203);act(269);if(natural)act(353);act(350);
        require(val("scene")==19 && data[n(party,"COUNT")]==2,"second island");
        System.out.println("PASS second island visit, new party");
        act(268);act(202);act(265);act(230);act(226);
        act(116);act(95);steps("60");
        require(val("scene")==1 && pc(57)==7294,"inn fight");
        act(18);act(57);act(4);act(69);act(4);
        if(natural){
            NaturalWalk.saveCheck();
            require((int)select.invoke(world,false,val("x"),val("y"),false)!=69,"departure retriggered");
            NaturalWalk.waitField(75,0);
            require(vector("state")[69]==0,"unfinished departure");
        }
        act(50);act(39);act(38);act(33);act(45);act(96);act(126);act(127);
        require(val("scene")==22,"Suzhou");
        System.out.println("PASS Yuhang to Suzhou");
        act(412);steps("414");act(421);act(420);act(421);steps("420");act(413);act(415);act(411);act(402);
        if(natural && NaturalWalk.extras){
            int old=stat("cash");act(438);act(428);
            require(Commands.count(80)>0 && stat("cash")==old-20,"vendor");
            NaturalWalk.saveCheck();
            System.out.println("PASS optional Suzhou");
        }
        act(454);act(494);steps("525");act(508);act(natural?503:501);act(493);act(424);
    }
    static void reset(int scene,int id)throws Exception{
        Sweep.method(story,"reset").invoke(story);
        Arrays.fill(vector("changed"),0);
        Arrays.fill((boolean[])get(f,"taken"),false);
        put(story,"part",17);put(story,"cash",90000);
        Sweep.method(world,"init").invoke(world);
        put(play(),"fade",0);put(play(),"loading",null);
        enter.invoke(play(),scene,vector("nx")[id],vector("ny")[id],0);
        for(int i=0;i<6;i++){
            data[54+i]=data[42+i]=999;data[60+i]=data[48+i]=999;
            data[102+i]=500;data[114+i]=500;
        }
    }
    static String debug()throws Exception{
        return " pc="+n(get(story,"main"),"at")+" runner="+n(get(world,"runner"),"at")+" ai="+n(get(battle,"ai"),"at");
    }
    static int word(byte[] raw,int pos){return (raw[pos]&255)+((raw[pos+1]&255)<<8);}
    static final boolean traceCases="true".equals(System.getenv("PB_TRACE_CASES"));
    static void links()throws Exception{
        audit=true;fast=!Boolean.getBoolean("pb.steady");
        byte[] code=(byte[])get(f,"code");
        int count=0,bad=0;
        Set<String> visited=new HashSet<>();
        for(int p=8;p<code.length;p+=8){
            int op=word(code,p),id=word(code,p+2),root=word(code,p+4);
            if((op!=0x25 && op!=0x6d) || id==0 || id==65535 || root==0)continue;
            if(!visited.add(op+"-"+id+"-"+root))continue;
            int s=1;
            if(op==0x6d)s=id;
            else while(id>=first(s+1))s++;
            try{
                reset(s,op==0x6d?first(s):id);
                if(op==0x6d){
                    begin.invoke(story,0,root,0);put(world,"owner",-s);
                }else{
                    vector("state")[id]=1;vector("changed")[id]=root;start.invoke(world,id);
                }
                complete();count++;
                if(traceCases)System.out.println("PASS link "+s+" "+(op==0x6d?0:id)+" "+root);
            }catch(Exception|AssertionError ex){
                bad++;System.out.println("FAIL link "+s+" "+id+" "+root+debug()+" "+ex);
            }
        }
        System.out.println("links="+count+" failed="+bad);
        require(count>200 && bad==0,"links");
    }
    static void sprites()throws Exception{
        Object actors=prop("actors"),pal=get(prop("map"),"data");
        Method render=Sweep.method(actors,"image",pal.getClass(),int.class,int.class);
        int total=0,bad=0,empty=0;
        for(int ref=1;ref<((byte[][])get(actors,"src")).length;ref++){
            int length=1;
            for(int frame=0;frame<length;frame++){
                try{
                    if(render.invoke(actors,pal,ref,frame)==null)empty++;
                    total++;
                }catch(InvocationTargetException e){
                    bad++;int j=0;while(a(actors,"tag")[j]!=ref)j++;
                    byte[] b=((byte[][])get(actors,"raw"))[j];
                    int pos=frame*2;
                    int begin=2*((b[pos]&255)+(b[pos+1]&255)*256),end=2*((b[pos+2]&255)+(b[pos+3]&255)*256);
                    System.out.println("sprite "+ref+"/"+frame+" "+begin+" "+end+" "+b.length+" "+(begin<b.length-4?Arrays.toString(Arrays.copyOfRange(b,begin,begin+8)):""));
                }
                if(frame==0){
                    int[] tags=a(actors,"tag");
                    for(int j=0;j<tags.length;j++)if(tags[j]==ref){
                        length=((Object[][])get(actors,"frames"))[j].length;
                        break;
                    }
                }
            }
        }
        System.out.println("sprites frames="+total+" empty="+empty+" failed="+bad);
        require(bad==0,"sprites");
    }
    static void catalog()throws Exception{
        audit=true;fast=!Boolean.getBoolean("pb.steady");
        int roots=0,bad=0,maps=0,auto=0;
        Method pulse=Sweep.method(world,"pulse");
        Method begin=Sweep.method(story,"begin",int.class,int.class,int.class);
        Method entry=Sweep.method(f,"sceneEntry",int.class,int.class);
        for(int s=1;s<=n(f,"worldScenes");s++){
            int lo=first(s),hi=first(s+1);
            try{
                reset(s,lo);render();maps++;
                for(int t=0;t<48;t++)pulse.invoke(world);
                auto++;
            }catch(Exception ex){
                bad++;System.out.println("FAIL map "+s+debug()+" "+ex.getCause());
            }
            for(int id=lo-1;id<hi;id++){
                int addr=id<lo?(int)entry.invoke(f,s,1):vector("starts")[id];
                if(addr<=0)continue;
                try{
                    reset(s,Math.max(lo,id));
                    if(id==lo-1){
                        addr=(int)entry.invoke(f,s,1);if(addr<=0)continue;
                        begin.invoke(story,0,addr,0);put(world,"owner",-s);
                    }else{
                        addr=pc(id);if(addr<=0)continue;
                        vector("state")[id]=1;start.invoke(world,id);
                    }
                    complete();roots++;
                    if(traceCases)System.out.println("PASS event "+s+" "+(id==lo-1?0:id)+" "+addr);
                }catch(AssertionError|Exception e){
                    bad++;
                    System.out.println("FAIL "+s+" "+id+" "+addr+debug()+" "+(e.getCause()!=null?e.getCause():e));
                }
            }
            if(s%20==0)System.out.println("catalog "+s+" roots="+roots+" failed="+bad);
        }
        System.out.println("catalog maps="+maps+" auto="+auto+" roots="+roots+" failed="+bad);
        require(bad==0 && maps==293 && roots==4085,"catalog");
    }
    static void ending()throws Exception{
        fast=false;
        int oldRounds=rounds;
        reset(278,4998);
        // This isolated encounter bypasses all levelling. Use the same
        // baseline as the non-training campaign, not a level-one party.
        for(int i=0;i<5;i++){
            data[36+i]=59;
            data[102+i]=data[114+i]=800;
        }
        // Populate the learned spells from the game's DATA table.
        int slot=n(party,"MEMBERS");
        data[n(party,"COUNT")]=3;data[slot]=0;data[slot+1]=1;data[slot+2]=4;
        Object ai=get(battle,"ai"),growth=get(battle,"growth");
        Sweep.method(growth,"reset").invoke(growth);
        Sweep.method(party,"gain",int.class,ai.getClass(),growth.getClass()).invoke(party,0,ai,growth);
        act(4998);
        require(vector("state")[5056]==1,"final unlock "+prop("note")+debug());
        act(4993);
        act(5056);
        require((boolean)get(world,"done"),"ending "+prop("note")+debug());
        System.out.println("PASS separate last boss and ending, actions="+(rounds-oldRounds));
    }
    static void steps(String line)throws Exception{
        for(String token:line.split(" ")){
            if(token.isEmpty())continue;
            if(natural && NaturalWalk.special(token))continue;
            if(token.startsWith("train")){
                if(Boolean.getBoolean("pb.train") || token.startsWith("train16")){
                    String[] args=token.substring(5).split(",");
                    int foe=Integer.parseInt(args[0]),level=Integer.parseInt(args[1]),n=0;
                    int leader=data[n(party,"MEMBERS")];
                    if(select!=null && data[36+leader]<level && !reach(foe,true)){
                        byte[] code=(byte[])get(f,"code");
                        String available="";
                        for(int j=first(val("scene"));j<first(val("scene")+1);j++){
                            if(vector("state")[j]>0 && pc(j)>=40000 && word(code,pc(j)*8)==7 && reach(j,true))
                                available+=j+" ";
                        }
                        throw new AssertionError("no path to "+foe+" scene "+val("scene")+" try "+available);
                    }
                    while(data[36+leader]<level && ++n<1400){
                        steps(foe+" rest");
                    }
                    require(n<1400,"training timeout "+foe+" "+Arrays.toString(Arrays.copyOfRange(data,36,60)));
                    System.out.println("Training "+foe+" fights="+n+" level="+data[36+leader]);
                }
                continue;
            }
            if(token.startsWith("e")){
                String[] args=token.substring(1).split(",");
                useItem(Integer.parseInt(args[0]),Integer.parseInt(args[1]));
                continue;
            }
            if(token.equals("trap")){
                put(play(),"x",528);put(play(),"y",888);put(play(),"dir",2);
                item(285);continue;
            }
            if(token.startsWith("i")){
                String[] args=token.substring(1).split(",");
                if(args.length>1){
                    int id=Integer.parseInt(args[1]);
                    put(play(),"x",vector("nx")[id]-16);put(play(),"y",vector("ny")[id]+8);put(play(),"dir",2);
                }
                item(Integer.parseInt(args[0]));continue;
            }
            if(token.equals("save")){
                int first=n(party,"SECONDARY"),dice=n(get(battle,"ai"),"dice");
                int[] training=Arrays.copyOfRange(data,first,data.length);
                Sweep.method(play(),"checkpoint").invoke(play());
                Arrays.fill(data,first,data.length,-1);
                put(get(battle,"ai"),"dice",dice^0xffffff);
                loadAuto();
                require(n(get(battle,"ai"),"dice")==dice,"combat dice reload");
                require(Arrays.equals(training,Arrays.copyOfRange(a(party,"data"),first,data.length)),"secondary XP reload");
                continue;
            }
            if(token.equals("rest")){
                Method beat=Sweep.method(story,"heartbeat");
                for(int i=0;i<800;i++)beat.invoke(story);
                continue;
            }
            if(token.equals("auto")){for(int i=0;i<35;i++)Sweep.method(world,"pulse").invoke(world);continue;}
            int id=Integer.parseInt(token);
            require(id>=first(val("scene")) && id<first(val("scene")+1) && vector("mode")[id]>0 && (vector("state")[id]>0 || natural && vector("vanish")[id]>0),"disabled "+id);
            if(!natural && select==null){put(play(),"x",vector("nx")[id]);put(play(),"y",vector("ny")[id]);}
            act(id);
            // Retry via the actual rollback mechanism for random KO spells.
            for(int retry=0;retry<8 && prop("note").toString().contains("戰敗");retry++){
                if(!natural && retry==1 && id==679){
                    // At low levels the nine-headed snake can wipe out a
                    // weakened party. Use earned herbs via the bag before
                    // engaging again, without editing HP or battle rolls.
                    System.out.println("Snake retry, available herbs="+Commands.count(99));
                    for(int slot=0;slot<data[n(party,"COUNT")] && Commands.count(99)>0;slot++){
                        int role=data[n(party,"MEMBERS")+slot];
                        if(data[54+role]>0 && data[54+role]+49<data[42+role])useItem(99,slot);
                    }
                }
                act(id);
            }
            if(prop("note").toString().contains("戰敗"))
                throw new AssertionError("lost "+id+" levels/hp "+Arrays.toString(Arrays.copyOfRange(data,36,60)));
        }
    }
    static void recovery()throws Exception{
        Method save=Sweep.method(play(),"checkpoint");
        save.invoke(play());
        int[] original=a(world,"auto").clone();
        Arrays.fill(a(world,"auto"),1,4001,11);
        int[] big=a(world,"auto").clone();
        save.invoke(play());loadAuto();
        require(Arrays.equals(big,a(world,"auto")),"multi-record save");
        javax.microedition.rms.RecordStore store=javax.microedition.rms.RecordStore.openRecordStore(get(f,"savePrefix")+"4",false);
        try{
            require(store.getNumRecords()>=3,"no extra records");
            byte[] chunk=store.getRecord(2);
            chunk[9]^=1;
            store.setRecord(2,chunk,0,chunk.length);
        }finally{store.closeRecordStore();}
        loadAuto();
        require(Arrays.equals(original,a(world,"auto")),"backup");
        save.invoke(play());loadAuto();
        require(Arrays.equals(original,a(world,"auto")),"repair");
        System.out.println("PASS split saves, checksum fault, backup and repair");
    }
    static void point(int scene,String name)throws Exception{
        require(val("scene")==scene && stat("pc")==0,name+" scene="+val("scene")+debug());
        if(!(boolean)get(world,"done")){
            send('T');require(prop("advice")!=null,"missing hint");render();send('T');
            require(prop("advice")==null && stat("pc")==0,"hint changed state");
        }
        if(natural && !(boolean)get(world,"done"))NaturalWalk.saveCheck();
        System.out.println("PASS "+name+" events="+events+" pages="+pages+" battle inputs="+rounds);
    }
    // Starting at the Suzhou exit, replay event IDs, not script offsets.
    // --paths resolves reachable interaction cells and sends real keys.
    // No scene or story pointer is injected.
    // Inflate base stats only to avoid grinding. Quest drops come from fights.
    static void routeTest()throws Exception{
        fast=!Boolean.getBoolean("pb.steady");
        if(natural)require(!fast && Boolean.getBoolean("pb.train"),"natural route requires normal growth and pacing");
        if(!Boolean.getBoolean("pb.train"))for(int i=0;i<6;i++){
            data[54+i]=data[42+i]=999;data[60+i]=data[48+i]=999;
            data[102+i]=800;data[114+i]=800;
        }
        steps("551 622 590 602 601 591 583 574 572 597 590 603 634 633 692 704 764 train679,16 675 766 674 673 772 771");
        if(natural){steps("785 i289,768");require(Commands.count(289)==0 && vector("state")[768]==1,"locked gate");}
        steps("769");
        point(48,"snake cave");
        steps("796 797 790 803 886 906 904 898 885 804 877 871 801 798 790 i284,831 803 887 885 801 trap auto 797");
        steps("790 803 898 886 i286,905 904 885 802 927 939 942 938 960 959 e274,1 945 925 1201 1231 1251 1251");
        steps("1150 1136 1296 1151 1152 train1169,22 1128 1348 1344 1345 1353");
        steps("996 993 1005 1008 1011 1014 1019 1024 1029 1032 1054 i267 1250 1230 1200 924 803 886 907 904 885 802 926 935");
        point(55,"village ingredients and jade beads");
        steps("934 1455 1443 1447 1503 1414 1562 1572 1582 1647 1576 1623 1814");
        point(93,"Yangzhou");
        steps("1815 1816");if(natural)act(1825);
        steps("1803 1861 1855 1835");
        if(natural)act(1831);
        steps("1800 1698 1695 1869 1705 1706 1700 1866 1694");
        if(natural)steps("1827 1804 i271,1858 1856 1799");
        else steps("1803 i271,1858 1855 1799");
        steps("1621 1654 1726 1724 1655 1707 1701 1685");
        if(natural)act(1764);
        steps("1766 1659 1654 1736 1739 1767 1765 1768");
        point(81,"Yangzhou resolution");
        steps("1593 1675 1658 2042 2187 2040 1959 1956 1920");
        if(natural)act(1922);
        steps("1919 1984");
        if(natural)steps("1980 1919 1984 1986");
        steps("1981 2003 2046 2137 2131 2115 2111 2067 2162");
        steps("2147");
        point(100,"capital arrival");
        steps("1895 2337 2359 2371 2357 2336");
        if(natural)act(1899);
        if(natural && NaturalWalk.extras){
            steps("1893 1885 2198 i287,2241 2238 2199 i288,1893 i288,1890");
            require(Commands.count(287)==0 && Commands.count(288)==0 && pc(2241)==24373,"letter");
            NaturalWalk.saveCheck();
            System.out.println("PASS optional letter and jade");
        }
        steps("1885 2198 2236 2210 2224 2072 2278 2280 2284 2283 2281 2279 2275 2077");
        steps("2271 2238 2199 1900 1895 2337 2369 2358 2394 2395 2393 2357 2336");
        steps(natural?"1899 1900 1901":"1900 1901 1899");
        steps("1885 2198 2228 2072");
        steps("2278 2280 2285 2289 2279 2275 2081 2078 2073 2225 2211 2238 2199 1886 2298 2321 2291 2279 2275 2073");
        steps("2225 2211 2238 2199 1913 1886 2298 2307 2300 2297 1885 2198 2237 2262 2263 2264 2249 2238 2199 1914");
        steps("2221 2210 2224 2085 2071 2227 train2426,27 2422");
        point(139,"capital through to mountain");
        steps("2421 2417 2613 2615 2747 2756 2760 2782 2783 2781 2757 2756 2751 2792 2804 2811 2480 2479 2815 2857");
        steps("2483 2482 2904 2511 2507 2505 train2599,45 2582 2580 2582 2578 2628 2621 2635 2616 2955 2475 2560 2955 2561 2466 2467 2468 2469 2470");
        steps("2471 2472");
        point(174,"tower pillars");
        steps("3027 3030 3023 3086 3070 3298");
        steps("i291,3482 i291,3483");
        if(natural)require(vector("state")[3482]==0 && vector("mode")[3483]==0,"unopened tree passages");
        steps("3479 3274 3321 3167 3164 3320 3316 3299 3102 i263");
        steps("3124 3327 3114 3051 3048 3373 3371 3133 3137 3125 3326 3113 3296 3071 3030 3023 3070 3297 3108");
        point(202,"phoenix and return");
        steps("3604 3595 3672 3653 3654 3683 3682 3797 3543 3542 3798 3673 3796 3793");
        if(!natural)act(3617); // reverse staircase
        act(3616);
        point(227,"dream entry");
        steps("4253 4267 4382 4296 4273 4402 4451 4447 4270 4268 4445 4404 4467 4297 4467 4298 4478 4484 4483 4503");
        steps("4564 4562 4502 4482 4477 4297 4466 4402 4447 4270 4380 4352 4349 4314");
        if(natural){
            NaturalWalk.waitField(35,4348);
            if(stat("pc")!=0){require(n(world,"owner")==4348,"dream arrival");complete();}else act(4348);
        }else steps("auto 4348");
        steps("4572 4591 4589 4588");
        steps("4571 4596 4581 4622 4619 4579 i292,4640 4635 4580 4595 4572 4588 4571 4596 4579 4635 4580 4595 4577");
        steps("4576 4578");
        point(203,"dream return");
        if(natural)act(3617);
        steps("3614 3792 3670 3594 3107 3296 3071 3030");
        point(173,"birth");
        // Allow the same snakes to respawn under their normal game timers.
        int before=Commands.count(152);
        steps("3011 3070 3297 3108 3596 3875");
        if(natural)act(3887);
        steps("3884 3901");
        // Farm the three single-enemy IDs when testing without stat boosts.
        // Each fight must yield its real drop before this route advances.
        boolean training=Boolean.getBoolean("pb.train");
        for(int loop=0;loop<(training?12:5);loop++){
            if(loop>0)steps("rest");
            steps(training?"3927 3933 3939":"3924 3927 3930 3933 3935 3937 3939");
        }
        steps("3918 3906 3883 3876 3594 3107 3296 3071");
        int drops=Commands.count(152);
        require(drops>=36 && drops>before,"missing drops "+drops);
        steps("3019");
        require(Commands.count(152)==drops-36,"wrong quantity");
        point(174,"36 quest drops");
        steps("3030 3023 3070 3297 3108 4659 4706 4813");
        if(natural)act(4843);
        act(4865);
        if(natural)act(4844);
        steps("4842 i260,4923 i263,4925 i264,4927 save i265,4929");
        steps("i266,4926 i267,4928");
        point(291,"altar and rain");
        steps("train5225,59 5222 5252 5306 5006 5126 5106 5063");
        point(277,"underground passage");
        steps("4991 5051 4998 4993 save");
        if(natural && Boolean.getBoolean("pb.old"))return;
        finishStory();
    }
    static void finishStory()throws Exception{
        steps("5056");
        point(281,"ending");
        require((boolean)get(world,"done"),"ending not reached");
        for(int n=0;n<32 && val("fade")!=0;n++)update.invoke(play(),clock+=70);
        require(prop("opening")!=null && !(boolean)prop("replay"),"return to title");
    }
    static void audioEntry()throws Exception{
        if(!audio || !Boolean.getBoolean("pb.voc")){
            start.invoke(world,231);update.invoke(play(),clock+=100);arriveBattle();return;
        }
        Object music=prop("music"),sounds=get(music,"sounds");
        Method request=Sweep.method(music,"request",int.class,boolean.class);
        Method cue=Sweep.method(play(),"cue"),present=Sweep.method(bench,"presentPlay");
        Method clip=Sweep.method(sounds,"clip",int.class);
        byte[][] bank=(byte[][])get(sounds,"memory");
        Object source=get(sounds,"source");
        Method read=source==null?null:Sweep.method(source,"get",int.class);
        Method exists=source==null?null:Sweep.method(source,"present",int.class);
        int checked=0;
        for(int i=1;i<bank.length;i++){
            if(source==null?bank[i]==null:!(boolean)exists.invoke(source,i))continue;
            byte[] raw=source==null?bank[i]:(byte[])read.invoke(source,i);
            byte[] out=(byte[])clip.invoke(sounds,i);
            if(out.length<=16384)require(clip.invoke(sounds,i)==out,"shared FX cache "+i);
            int offset=word(raw,20),rate=1000000/(256-(raw[offset+4]&255));
            int length=word(raw,offset+1)+((raw[offset+3]&255)<<16)-2;
            int samples=(int)Math.round(length*16000.0/rate);
            require(out.length==44+samples*2 && word(out,24)==16000 && word(out,34)==16 &&
                word(out,22)==1 && word(out,44)==0 && word(out,out.length-2)==0,"bad PCM "+i);
            long energy=0;
            for(int j=0;j<samples;j++){
                int pos=j*rate/16000,frac=j*rate%16000;
                int a=raw[offset+6+pos]&255,b=raw[offset+6+Math.min(pos+1,length-1)]&255;
                int previous=((a-128)<<8)+(b-a)*frac*256/16000;
                int value=(short)word(out,44+2*j);
                int expected=previous*5/8;
                if(j<32)expected=expected*j/32;
                if(j>samples-65)expected=expected*(samples-1-j)/64;
                require(Math.abs(value)<=20480 && value==expected,"FX gain or ramp "+i);
                energy+=(long)value*value;
            }
            require(energy>0,"muted FX "+i);
            checked++;
        }
        System.out.println("PASS "+checked+" FX, mono 16-bit 16kHz, duration, uniform 5/8 gain, shared cache, peak and ramps");
        // Replay the exact encounter in the recovered log. Check every
        // requested track, even if the worker would otherwise coalesce it.
        require(pc(231)==40195,"island event");
        data[n(party,"BGM")]=37;data[n(party,"FIELD")]=6;
        put(play(),"fieldMusic",49);
        request.invoke(music,49,true);
        track(49);
        for(int i=0;i<100 && n(music,"playing")!=49;i++)Thread.sleep(5);
        require(n(music,"playing")==49,"field player did not start");
        int waves=Integer.getInteger("pb.waveCreates",0);
        Method scoreFrame=Sweep.method(play(),"scoreFrame",boolean.class);
        start.invoke(world,231);update.invoke(play(),clock+=100);
        for(int phase=1;phase<=16;phase++){
            require(stat("battleFade")==phase%16,"island entry phase "+phase);
            int id=(int)cue.invoke(play());
            require(id==(phase<8?49:37),"player switch at "+phase+" to "+id);
            scoreFrame.invoke(play(),true);
            present.invoke(bench);
            require(n(get(get(battle,"rules"),"film"),"cueSerial")==0,"island entry FX at phase "+phase);
            if(phase<16)fightTick();
        }
        require(data[n(party,"BGM")]==37 && n(get(story,"main"),"a")==16,"battle operands changed");
        track(37);
        require(Integer.getInteger("pb.waveCreates",0)==waves,"extra hardware player on entry");
        request.invoke(music,37,false);track(0);
        request.invoke(music,cue.invoke(play()),true);track(37);
        Object pipe=get(music,"stream");
        Sweep.method(music,"effect",int.class).invoke(music,98);
        var reader=new java.io.DataInputStream((java.io.InputStream)pipe);
        for(int i=0;i<60 && n(pipe,"mixed")==0;i++)reader.readFully(new byte[512]);
        require(n(pipe,"mixed")>0,"no action FX");
        System.out.println("PASS map 16 PC 40195 team 16 BG 6 with BGM 37, no entry player opens, resume and action FX");
    }
    static void controls()throws Exception{
        reset(6,151);
        int members=n(party,"MEMBERS"),cnt=n(party,"COUNT");
        data[cnt]=2;data[members+1]=1;
        Arrays.fill(data,192,384,0);data[192]=296;
        data[60]=0;data[55]=50;
        Object bag=get(story,"items");
        Sweep.method(bag,"change",int.class,int.class).invoke(bag,86,2);
        start.invoke(world,151);update.invoke(play(),clock+=100);arriveBattle();
        require(n(ui,"mode")==7,"no combat");
        send('R');require((boolean)get(ui,"repeat"),"auto not active");
        send('X');require(!(boolean)get(ui,"repeat") && n(ui,"mode")==7,"auto cancel");
        send('J');render();send(' ');
        require(n(ui,"action")=='J' && n(battle,"turn")==0,"mana");
        send('X');send('F');send('D');render();send(' ');
        require(Commands.count(86)==2 && data[55]==50 && n(battle,"turn")==1,"queued heal");
        send('Z');
        // Inspect after the item action and before any later counter-hit.
        // The second member's guard may outrank the healer.
        for(int i=0;i<100 && Commands.count(86)==2;i++)fightTick();
        require(Commands.count(86)==1 && data[55]==65,"heal target "+data[55]);
        resolve();
        require(Commands.count(86)==1,"double consumption");
        data[55]=data[54]=0;send('Z');complete();
        require(prop("note").toString().contains("戰敗") && data[54]==999 && data[55]==50 &&
               Commands.count(86)==2 && vector("state")[151]==1,"rollback");
        data[60]=999;data[54]=100;
        start.invoke(world,151);update.invoke(play(),clock+=100);arriveBattle();
        send('J');send(' ');
        require(data[60]==999 && n(battle,"turn")==1,"queued cast");
        send('Z');resolve();
        require(data[60]<999,"cast and spend");
        send('R');
        for(int j=0;j<3000 && n(ui,"mode")==7;j++)update.invoke(play(),clock+=150);
        require(n(ui,"mode")==0,"auto did not stop");complete();
        require(vector("state")[151]<0 && vector("vanish")[151]>0,"victory timer");
        System.out.println("PASS battle keys, insufficient MP, target heal, loss rollback, magic, auto and respawn timer");
        // On the island the enemy's own script requests another blackout
        // after hiding it. This must happen before the first field pixels.
        reset(16,231);
        audioEntry();
        visualReturn(1);
        if(audio && Boolean.getBoolean("pb.voc")){
            Object music=prop("music");
            Method request=Sweep.method(music,"request",int.class,boolean.class);
            for(int id:new int[]{37,38}){
                request.invoke(music,id,true);
                require(n(music,"desired")==id && System.getProperty("pb.serial")==null,"unsafe playback "+id);
            }
            request.invoke(music,0,false);track(0);
        }
        require(vector("state")[231]<0 && vector("vanish")[231]>0 &&
            stat("pc")==0 && n(get(story,"effects"),"mode")==0,"second island blackout");
        System.out.println("PASS island enemy removal and scripted fade share the same blackout");
        reset(17,243);
        fast=false;
        require(!(boolean)Sweep.method(world,"canBreak").invoke(world),"hammer absent");
        bag=get(story,"items");
        Method add=Sweep.method(bag,"change",int.class,int.class);
        add.invoke(bag,86,2);add.invoke(bag,279,1);
        for(int id=243;id>=238;id--){
            put(play(),"x",vector("nx")[id]-16);put(play(),"y",vector("ny")[id]+8);
            put(play(),"dir",id&3);
            stone(id);
            require(Commands.count(279)==(id==238?0:1) && Commands.count(86)==2,"item consumed out of order");
        }
        require(vector("state")[263]==1,"reverse order lotus");
        System.out.println("PASS all 6 stone dissolves in reverse order, 4 facings, 66 defeat ticks, palette and occlusion");
    }
    static void runCampaign()throws Exception{
        init();
        world=get(story,"world");party=get(story,"party");battle=get(story,"battle");ui=get(story,"ui");data=a(party,"data");
        long seed=Long.getLong("pb.seed",9900L);
        ((Random)get(get(story,"main"),"random")).setSeed(seed);
        ((Random)get(get(world,"runner"),"random")).setSeed(seed+2);
        System.out.println("Campaign seed="+seed+" initial combat state="+n(get(battle,"ai"),"dice"));
        first=Sweep.method(f,"first",int.class);script=Sweep.method(f,"script",int.class);
        if(Boolean.getBoolean("pb.paths") && !Boolean.getBoolean("pb.ending"))select=Sweep.method(world,"select",boolean.class,int.class,int.class,boolean.class);
        start=Sweep.method(world,"start",int.class);deadline=Sweep.method(play(),"nextTick",long.class);
        if(SideTest.active){SideTest.run();return;}
        if(Boolean.getBoolean("pb.controls")){controls();return;}
        if(Boolean.getBoolean("pb.sprites")){sprites();return;}
        if(Boolean.getBoolean("pb.links")){links();return;}
        if(Boolean.getBoolean("pb.audit")){catalog();return;}
        if(Boolean.getBoolean("pb.ending"))ending();
        else {arrival();recovery();routeTest();}
        if(select!=null)require(searched==events,"missing access checks");
        Collections.sort(frames);
        System.out.println("Desktop paints="+frames.size()+" p95_us="+frames.get(frames.size()*95/100)/1000);
        System.out.println("PASS campaign pages="+pages+" peak="+high+" total="+commands);
    }
}
