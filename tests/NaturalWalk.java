import java.util.*;
import java.lang.reflect.Method;

/** Full campaign through Journey.key and simulated time. No field writes,
 * script entry calls, direct warps, stat boosts or forced enemy respawns. */
final class NaturalWalk extends CampaignTest {
    static final String KEYS="SAWD";
    static int walked,saves,incidental,battles,waited,losses;
    static final Set<Integer> scenes=new TreeSet<>();
    static final boolean trace=System.getenv("PB_TRACE")!=null;
    static final int[] back=new int[16384];
    static final char[] move=new char[16384];
    static final boolean[] trail=new boolean[16384];
    static final int[] dock=new int[16384];
    static Method visible;
    static String location()throws Exception{
        return " scene="+val("scene")+" xy="+val("x")+","+val("y")+" dir="+val("dir")+" part="+stat("part")+" pc="+stat("pc")+" owner="+n(world,"owner")+" note="+prop("note");
    }
    static void fade()throws Exception{
        for(int i=0;i<80 && val("fade")!=0;i++)update.invoke(play(),clock+=90);
        require(val("fade")==0,"fade stuck");
    }
    static void press(char key)throws Exception{
        int x=val("x"),y=val("y");
        send(key);
        if(KEYS.indexOf(key)>=0 && (x!=val("x") || y!=val("y")))walked++;
        for(int i=0;i<128 && stat("pc")==0;i++){
            if(val("phase")==0 && val("climb")==0 && val("fade")==0)break;
            update.invoke(play(),clock+=40);
        }
        if(stat("pc")==0 && prop("talk")==null)update.invoke(play(),clock+=10);
        if(stat("pc")==0 && (val("phase")!=0 || val("climb")!=0 || val("fade")!=0))
            throw new AssertionError("movement timeout"+location());
    }
    static void inn(int part,String keys)throws Exception{
        for(char key:keys.toUpperCase(Locale.ROOT).toCharArray()){
            if(stat("pc")!=0)break;
            press(key);
        }
        require(stat("pc")!=0,"opening trigger "+part+location());
        complete();
        require(stat("part")==part,"opening result "+part+location());
    }
    static final boolean extras="true".equals(System.getenv("PB_EXTRAS"));
    static void openingSide(int id)throws Exception{
        walk(id);
        require(stat("pc")!=0 && stat("who")==id,"optional "+id+location());
        complete();
    }
    static void beginning()throws Exception{
        require(prop("opening")!=null,"no title");
        if(!(boolean)get(prop("opening"),"menu")){send(' ');fade();}
        require((boolean)get(prop("opening"),"menu"),"title not ready");
        send(' ');fade();
        inn(1,"");
        String kitchen="aawwwwwaaaaaaaaawwwwwaaaaaaaaaawwwwwwwwwwww ";
        inn(2,"sssssssssssaaaaaaaaaaaaaaaaa");
        inn(3,"aaaaassssdssssssssssssdddd");
        inn(4,"ssssssssd ");
        inn(5,kitchen);
        inn(6,"sss ");
        inn(7,"ssssssssddddddddddwwdwwwwdddwddwwawwwwddddddddddddww");
        if(extras){
            String out=path(14);
            openingSide(14);saveCheck();
            require(Commands.count(153)==1,"dart");
            for(int j=out.length()-1;j>=0;j--)press(KEYS.charAt((KEYS.indexOf(out.charAt(j))+2)%4));
        }
        inn(8,"ssssssaaaaaaaaaaaassssdsssssssssssssssdddsssssddf ");
        inn(9,kitchen);
        require(stat("cash")==550 && Commands.count(272)==0,"inn payment");
        int[][] moves={{19,45,96,125},{124},{116},{95,50,36},{37},{33,45},{45,96,124}};
        for(int i=0;i<moves.length;i++){
            for(int id:moves[i]){
                if(extras && i==0 && id==96){
                    openingSide(85);openingSide(84);saveCheck();
                    openingSide(85);openingSide(85);openingSide(84);openingSide(83);saveCheck();
                    require(Commands.count(237)==1 && stat("part")==9,"boots");
                }
                walk(id);
                if(stat("pc")!=0)break;
            }
            complete();
            require(stat("part")==10+i && stat("cash")==550,"pier route "+i+location());
        }
        require(Commands.count(279)==1,"missing hammer");
        if(extras){
            openingSide(129);saveCheck();require(stat("cash")==525 && Commands.count(92)>0,"fruit");
            System.out.println("PASS optional Yuhang before boarding");
        }
        System.out.println("PASS new story -> inn -> pier, checkpoints 1-16");
    }
    static void saveCheck()throws Exception{
        int scene=val("scene"),x=val("x"),y=val("y"),dir=val("dir"),cash=stat("cash");
        int[] stats=data.clone(),flags=vector("changed").clone(),states=vector("state").clone();
        int[] modes=vector("mode").clone(),auto=a(world,"auto").clone();
        boolean[] taken=((boolean[])get(f,"taken")).clone();
        int dice=n(get(battle,"ai"),"dice");
        Object bag=get(story,"items");
        int[] ids=Arrays.copyOf(a(bag,"ids"),n(bag,"size")),qty=Arrays.copyOf(a(bag,"counts"),ids.length);
        send('K');require(val("panel")==1,"save menu"+location());
        send(' ');if((boolean)prop("replace"))send(' ');
        require(val("panel")==0 && prop("note").toString().contains("儲存完畢"),"save failed"+location());
        send('L');send(' ');require(prop("loading")!=null && !(boolean)get(prop("loading"),"recovered"),"load slot");
        fade();
        bag=get(story,"items");
        require(val("scene")==scene && val("x")==x && val("y")==y && val("dir")==dir && stat("cash")==cash &&
            n(get(battle,"ai"),"dice")==dice && Arrays.equals(stats,a(party,"data")) &&
            Arrays.equals(flags,vector("changed")) && Arrays.equals(states,vector("state")) &&
            n(bag,"size")==ids.length && Arrays.equals(ids,Arrays.copyOf(a(bag,"ids"),ids.length)) &&
            Arrays.equals(qty,Arrays.copyOf(a(bag,"counts"),ids.length)),"chapter changed on load"+location());
        require(Arrays.equals(modes,vector("mode")) && Arrays.equals(auto,a(world,"auto")) &&
            Arrays.equals(taken,(boolean[])get(f,"taken")),"changed NPC or pickup after load"+location());
        saves++;
        if("true".equals(System.getenv("PB_COMPARE_SAVES")))
            System.out.println("SLOT "+saves+" "+HexFormat.of().formatHex(checkpoint()));
    }
    // Plan over the actual lattice, keeping the initial offset for scenes
    // that place the player off the standard tile centre. Replan after each
    // moving obstruction or battle. Never use a portal as a shortcut.
    static String keys(int z,char last){
        StringBuilder s=new StringBuilder();
        if(last!=0)s.append(last);
        while(back[z]!=-1){s.append(move[z]);z=back[z];}
        return s.reverse().toString();
    }
    static String planPath(int id,boolean item,int tx,int ty,boolean allowFight)throws Exception{
        int scene=val("scene"),px=val("x"),py=val("y");
        int ox=px%16,oy=py%8,parity=((px>>4)^(py>>3))&1;
        int h=0,t=0,key=(py>>3)*64+(px>>5);
        map=get(prop("map"),"data");
        queue[t++]=key;seen[key]=++attempts;back[key]=-1;
        if(scene==17){
            Arrays.fill(dock,0);
            byte[] bank=(byte[])get(f,"code");
            for(int j=244;j<=260;j++){
                int end=-1;
                for(int q=pc(j);q<pc(j)+12;q++){
                    int op=word(bank,q*8);
                    if(op==0x7a)break;
                    if(op==0x44)end=(2*word(bank,q*8+4)+word(bank,q*8+6))*64+word(bank,q*8+2);
                }
                if(end>=0)dock[end]=j;
                dock[(vector("ny")[j]>>3)*64+(vector("nx")[j]>>5)]=j;
            }
        }
        int previous=n(world,"previous");
        boolean platform=previous!=0 && (scene==192 || scene==185) && landing(previous)>=0 && vector("mode")[previous]>=4;
        int radius=item?32:Math.max(96,vector("mode")[id]*32);
        while(h<t){
            int z=queue[h++],row=z>>6,y=row*8+oy,x=(z&63)*32+((row^parity)&1)*16+ox;
            int dist=Math.abs(x-tx)+2*Math.abs(y-ty);
            if(item && id==0){
                int d=back[z]<0?val("dir"):KEYS.indexOf(move[z]);
                int xx=x+(d<2?-16:16),yy=y+(d==0||d==3?8:-8);
                if(xx>=0 && yy>=0 && xx<2048 && yy<2048 && trail[(yy>>3)*64+(xx>>5)] &&
                    !(boolean)blocked.invoke(map,xx,yy) && !(boolean)occupied.invoke(f,scene,xx,yy))return keys(z,(char)0);
            }else if(item && dist<=64){
                int d=back[z]<0?val("dir"):KEYS.indexOf(move[z]);
                if(dist<=48 || (id<4925 || id>4929) && Math.abs(x+(d<2?-16:16)-tx)+2*Math.abs(y+(d==0||d==3?8:-8)-ty)<=32)return keys(z,(char)0);
            }
            if(!item && dist<=radius){
                if((int)select.invoke(world,true,x,y,false)==id)return keys(z,' ');
                // Face a speaker behind the crowd by pressing against a wall.
                if(vector("mode")[id]==3 && dist>=64 && dist<=96){
                    for(int d=0;d<4;d++){
                        int xx=x+(d<2?-16:16),yy=y+(d==0||d==3?8:-8);
                        if(Math.abs(xx-tx)+2*Math.abs(yy-ty)<dist && (boolean)blocked.invoke(map,xx,yy)
                                && (int)select.invoke(world,false,xx,yy,false)==0)return keys(z,KEYS.charAt(d))+" ";
                    }
                }
            }
            for(int d=0;d<4;d++){
                int xx=x+(d<2?-16:16),yy=y+(d==0||d==3?8:-8);
                if(xx<0 || yy<0 || xx>=2048 || yy>=2048)continue;
                int k=(yy>>3)*64+(xx>>5);
                if(seen[k]==attempts)continue;
                int auto=(int)select.invoke(world,false,xx,yy,false);
                if(auto==0 && platform && Math.abs(vector("nx")[previous]-xx)+2*Math.abs(vector("ny")[previous]-yy)<
                        (vector("mode")[previous]-4)*32+16)auto=previous;
                // After a step the previous object's lock clears. A return
                // platform at the landing may already be selectable again.
                if(auto==0 && scene==17 && dock[k]!=0){
                    int j=dock[k];
                    if(vector("nx")[j]!=xx || vector("ny")[j]!=yy)continue;
                    auto=j;
                }
                if(auto!=0){
                    if(!item && auto==id)return keys(z,KEYS.charAt(d));
                    int dest=landing(auto);
                    if(dest>=0){
                        if(seen[dest]!=attempts){
                            seen[dest]=attempts;queue[t++]=dest;back[dest]=z;move[dest]=KEYS.charAt(d);
                        }
                        continue;
                    }
                    if(!allowFight || (auto==797 && item) || !(monster(auto) || oneTime(auto)))continue;
                }
                if((boolean)blocked.invoke(map,xx,yy) || ((boolean)occupied.invoke(f,scene,xx,yy) && !(auto>0 && monster(auto))))continue;
                seen[k]=attempts;queue[t++]=k;back[k]=z;move[k]=KEYS.charAt(d);
            }
        }
        return null;
    }
    static int landing(int id)throws Exception{
        if(vector("portal")[id]==-1)return (vector("arrivalY")[id]>>3)*64+(vector("arrivalX")[id]>>5);
        if(vector("portal")[id]==0 && (val("scene")==192 || val("scene")==185) && pc(id)>=29585 && pc(id)<30370){
            byte[] bank=(byte[])get(f,"code");
            int dest=-1;
            for(int j=pc(id);j<pc(id)+14;j++){
                int op=word(bank,j*8);
                if(op==0)break;
                if(op==0x7a || op==0x46 || op==0x44)dest=(2*word(bank,j*8+4)+word(bank,j*8+6))*64+word(bank,j*8+2);
            }
            return dest;
        }
        if(val("scene")!=17 || id<244 || id>260)return -1;
        int p=pc(id);
        byte[] bank=(byte[])get(f,"code");
        for(int j=p;j<p+12;j++){
            int op=word(bank,j*8);
            if(op==0x7a){
                int half=word(bank,j*8+6);
                return (word(bank,j*8+4)*2+half)*64+word(bank,j*8+2);
            }
            if(op<=2)break;
        }
        throw new AssertionError("landing not found "+id);
    }
    static boolean oneTime(int id)throws Exception{
        int off=pc(id)*8;
        byte[] code=(byte[])get(f,"code");
        if(word(code,off)==0x24 && word(code,off+2)==id)off+=8;
        return word(code,off)==0x40 && word(code,off+2)==65535 && word(code,off+4)<4;
    }
    static boolean monster(int id)throws Exception{
        int p=pc(id);
        byte[] bank=(byte[])get(f,"code");
        return word(bank,p*8)==7 && (p>=40000 || word(bank,p*8+8)==0x9a);
    }
    static void other(int id)throws Exception{
        int scene=val("scene");
        if(landing(id)>=0){
            if(trace)System.out.println("ride "+id+location());
            complete();return;
        }
        if(oneTime(id)){
            System.out.println("Encountered story event "+id+location());
            complete();
            require(val("scene")==scene && vector("mode")[id]<4,"story trigger "+id+location());
            return;
        }
        if(!monster(id))throw new AssertionError("unexpected contact "+id+" script="+pc(id)+location());
        incidental++;
        complete();
        require(scene==val("scene"),"incidental warp "+id+location());
        if(prop("note").toString().contains("戰敗")){
            System.out.println("Field rollback "+id+location());
            require(n(world,"blocked")==id && ++losses<=32,"rollback "+id+location());
        }
    }
    // A scene can contain disconnected rooms. Search the door graph by
    // entrance tile, then execute the chosen sequence using normal inputs.
    static boolean detouring;
    static List<Integer> detour(int target,int tx,int ty)throws Exception{
        record Room(int scene,int x,int y,List<Integer> path){}
        int home=val("scene");
        int[] nx=vector("nx"),ny=vector("ny"),port=vector("portal"),mode=vector("mode");
        int[] ax=vector("arrivalX"),ay=vector("arrivalY"),state=vector("state");
        Object atlas=prop("map"),codec=get(atlas,"codec");
        byte[][] banks=(byte[][])get(get(atlas,"cache"),"maps");
        Method decode=Sweep.method(codec,"decode",byte[].class),mapId=Sweep.method(f,"map",int.class);
        ArrayDeque<Room> pending=new ArrayDeque<>();
        pending.add(new Room(home,val("x"),val("y"),List.of()));
        Set<Integer> doors=new HashSet<>();
        while(!pending.isEmpty() && doors.size()<200){
            Room room=pending.remove();
            int sc=room.scene(),lo=first(sc),hi=first(sc+1);
            byte[] tiles=(byte[])decode.invoke(codec,(Object)banks[(int)mapId.invoke(f,sc)]);
            int h=0,t=0;
            int start=(room.y()>>3)*64+(room.x()>>5);
            seen[start]=++attempts;queue[t++]=start;
            int[] gate=new int[16384];
            for(int i=lo;i<hi;i++){
                if(!(boolean)visible.invoke(f,i))continue;
                int r=mode[i]>=4 && pc(i)>0 && !monster(i) && !oneTime(i)?mode[i]-4:-1;
                if(r<0 && state[i]<2)continue;
                for(int row=Math.max(0,(ny[i]>>3)-2*r-2);row<=Math.min(255,(ny[i]>>3)+2*r+2);row++){
                    for(int col=Math.max(0,(nx[i]>>5)-r-2);col<=Math.min(63,(nx[i]>>5)+r+2);col++){
                        int d=Math.abs(col*32+(row&1)*16-nx[i])+2*Math.abs(row*8-ny[i]);
                        if(d<r*32+16)gate[row*64+col]=i;
                        else if(state[i]>=2 && d<16)gate[row*64+col]=-1;
                    }
                }
            }
            while(h<t){
                int z=queue[h++],row=z>>6,x=(z&63)*32+(row&1)*16,y=row*8;
                if(sc==home && !room.path().isEmpty() && Math.abs(x-tx)+2*Math.abs(y-ty)<=48)return room.path();
                for(int d=0;d<4;d++){
                    int xx=x+(d<2?-16:16),yy=y+(d==0||d==3?8:-8);
                    if(xx<0 || yy<0 || xx>=2048 || yy>=2048)continue;
                    int k=(yy>>3)*64+(xx>>5);
                    if(seen[k]==attempts)continue;
                    int e=gate[k];
                    if(e>0 && e==target && sc==home && !room.path().isEmpty())return room.path();
                    if(e>0 && port[e]!=0 && doors.add(e)){
                        List<Integer> p=new ArrayList<>(room.path());p.add(e);
                        pending.add(new Room(port[e]<0?sc:port[e],ax[e],ay[e],p));
                    }
                    if(e!=0 || (tiles[(yy>>4)*512+(xx>>4)*4+1]&32)!=0)continue;
                    seen[k]=attempts;queue[t++]=k;
                }
            }
        }
        return List.of();
    }
    static void approach(int id)throws Exception{navigate(id,true);}
    static void navigate(int id,boolean item)throws Exception{
        int scene=val("scene");
        scenes.add(scene);
        for(int attempt=0;attempt<80;attempt++){
            int tx=id==0?576:vector("nx")[id],ty=id==0?864:vector("ny")[id];
            if(id!=0 && !(boolean)visible.invoke(f,id)){
                int remain=vector("vanish")[id];
                if(remain==0)throw new AssertionError("inactive "+id+" state="+vector("state")[id]+location());
                waitField(Math.abs(remain),id);
                if(stat("pc")!=0 && n(world,"owner")==id)return;
                continue;
            }
            String path=planPath(id,item,tx,ty,false);
            if(path==null)path=planPath(id,item,tx,ty,true);
            // Villagers can hold the whole width of the bridge.
            if(path==null && scene==206 && attempt<8){
                waitField(51,id);
                if(stat("pc")!=0 && n(world,"owner")==id)return;
                continue;
            }
            if(id!=0 && path==null && !detouring && attempt<3){
                List<Integer> via=detour(id,tx,ty);
                if(!via.isEmpty()){
                    System.out.println("Detour for "+id+" via "+via);
                    detouring=true;
                    try{for(int door:via)event(door);}finally{detouring=false;}
                    require(val("scene")==scene,"maze exit"+location());
                    continue;
                }
            }
            if(path==null)planPath(id,item,tx,ty,true);
            if(path==null && scene==17){
                for(int j=238;j<=263;j++){
                    int x=vector("nx")[j],y=vector("ny")[j];
                    System.out.println(j+" at "+x+","+y+" reachable="+(seen[(y>>3)*64+(x>>5)]==attempts)+" blocked="+blocked.invoke(map,x,y)+" pc="+pc(j));
                }
            }
            if(path==null){
                for(int row=Math.max(0,(ty>>3)-9);row<(ty>>3)+10;row++){
                    String grid="";
                    for(int col=Math.max(0,(tx>>5)-7);col<=Math.min(63,(tx>>5)+7);col++){
                        int x=col*32+(row&1)*16,y=row*8,z=row*64+col;
                        grid+=(row%2==1?" ":"")+(x==tx && y==ty?'@':seen[z]==attempts?'.':(boolean)blocked.invoke(map,x,y)?'#':(boolean)occupied.invoke(f,scene,x,y)?'x':(int)select.invoke(world,false,x,y,false)>0?'!':'_')+(row%2==1?"":" ");
                    }
                    System.out.println(row*8+" "+grid);
                }
                for(int j=first(scene);j<first(scene+1);j++){
                    if((boolean)visible.invoke(f,j) && vector("mode")[j]>0 && pc(j)>0){
                        int x=vector("nx")[j],y=vector("ny")[j];
                        boolean nearby=false;
                        for(int k=0;k<seen.length;k++)if(seen[k]==attempts && Math.abs(x-((k&63)*32+((k>>6)&1)*16))+2*Math.abs(y-(k>>6)*8)<=64)nearby=true;
                        if(nearby || vector("mode")[j]>=4)System.out.println("candidate "+j+" at "+x+","+y+" near="+nearby+" mode="+vector("mode")[j]+" pc="+pc(j)+" portal="+vector("portal")[j]);
                    }
                }
            }
            if(path==null)throw new AssertionError("no walk to "+id+" at "+tx+","+ty+location());
            if(trace && (scene==17 || scene==192))System.out.println("route "+id+" pos "+val("x")+","+val("y")+" "+path);
            if(item && path.isEmpty())return;
            for(char k:path.toCharArray()){
                if(k==' ' && ((int)select.invoke(world,true,val("x"),val("y"),false)!=id ||
                        (boolean)Sweep.method(world,"canBreak").invoke(world)))break;
                int x=val("x"),y=val("y");
                press(k);
                if(stat("pc")!=0){
                    int hit=n(world,"owner");
                    if(!item && hit==id)return;
                    other(hit);break;
                }
                if(x==val("x") && y==val("y"))break;
            }
        }
        throw new AssertionError("walk timeout "+id+location());
    }
    static void event(int id)throws Exception{
        if(trace && (!monster(id) || events%200==0))System.out.println("walk "+id+location());
        require(id>=first(val("scene")) && id<first(val("scene")+1),"out of scene "+id+location());
        // A scripted defeat can leave survivors at one hit point.
        // Use the medicine earned in earlier encounters via F and ally selection.
        if(id==1562)for(int j=0;j<data[n(party,"COUNT")];j++){
            int role=data[n(party,"MEMBERS")+j];
            while(data[54+role]+49<data[42+role]){
                int before=data[54+role];
                useItem(99,j);
                require(data[54+role]>before,"failed to heal "+role);
            }
        }
        boolean enemy=monster(id);
        navigate(id,false);
        require(n(world,"owner")==id && stat("pc")!=0,"failed to trigger "+id+location());
        events++;if(enemy)battles++;
        try{complete();}catch(Exception|AssertionError e){throw new AssertionError("event "+id+location(),e);}
        if(!enemy && prop("note").toString().contains("戰敗"))losses++;
    }
    static void waitField(int ticks,int target)throws Exception{
        for(int j=0;j<=ticks;j++){
            update.invoke(play(),clock+=150);waited++;
            if(stat("pc")!=0){
                int hit=n(world,"owner");
                if(hit==target)return;
                other(hit);
            }
            if(target!=0 && (boolean)visible.invoke(f,target))return;
        }
    }
    static boolean special(String token)throws Exception{
        if(token.equals("save"))saveCheck();
        else if(token.equals("trap")){
            if(trace)System.out.println("deer at "+vector("nx")[797]+","+vector("ny")[797]+" pc="+pc(797));
            Arrays.fill(trail,false);
            int x=vector("nx")[797],y=vector("ny")[797];
            byte[] code=(byte[])get(f,"code");
            for(int i=14789;i<14824;i++){
                int off=i*8,op=word(code,off);
                if(op!=0x82 && op!=0x10)continue;
                int half=word(code,off+6);
                int tx=word(code,off+2)*32+half*16,ty=word(code,off+4)*16+half*8;
                while(x!=tx || y!=ty){
                    x+=Math.max(-16,Math.min(16,tx-x));y+=Math.max(-8,Math.min(8,ty-y));
                    if(((x>>4)&1)==((y>>3)&1))trail[(y>>3)*64+(x>>5)]=true;
                }
            }
            approach(0);item(285);
            System.out.println("trap at "+vector("nx")[798]+","+vector("ny")[798]+location());
            require(vector("state")[798]>0 && Commands.count(285)==0,"trap placement");
            for(int i=0;i<5 && pc(797)!=14840;i++){
                event(797);
                waitField(80,0);
                if(trace)System.out.println("deer moved "+vector("nx")[797]+","+vector("ny")[797]+" pc="+pc(797));
            }
            require(pc(797)==14840 && vector("state")[798]==0,"missed trap "+pc(797));
        }
        else if(token.startsWith("i")){
            String[] args=token.substring(1).split(",");
            if(args.length>1)approach(Integer.parseInt(args[1]));
            item(Integer.parseInt(args[0]));
            if(args.length>1 && Integer.parseInt(args[1])>=4925 && val("scene")==272)
                require(vector("state")[Integer.parseInt(args[1])]==3,"altar offering "+token+location());
        }else if(token.equals("auto"))waitField(35,0);
        else if(token.equals("rest")){ /* wait for the actual target in navigate */ }
        else if(token.startsWith("train")){
            String[] args=token.substring(5).split(",");
            int id=Integer.parseInt(args[0]),level=Integer.parseInt(args[1]),lead=data[n(party,"MEMBERS")],count=0;
            while(data[36+lead]<level){
                if(++count>1400)throw new AssertionError("no progress "+id);
                event(id);
                if(prop("note").toString().contains("戰敗")){
                    System.out.println("Training rollback "+id+location());
                    require(n(world,"blocked")==id && ++losses<=32,"training loss "+id+location());
                }
            }
            System.out.println("PASS earned level="+data[36+lead]+" foe="+id+" fights="+count);
        }else return false;
        return true;
    }
    static int[] expected,credits;
    static Object film,ai;
    static int checkedActions,checkedTicks,paintChecks,lastClock,lastAction,members;
    static int checkedEntries;
    static void startBattle()throws Exception{
        if(credits==null){
            credits=a(get(battle,"growth"),"used");
            expected=new int[credits.length];
            film=get(get(battle,"rules"),"film");ai=get(battle,"ai");members=n(party,"MEMBERS");
        }
        Arrays.fill(expected,0);lastClock=lastAction=-1;
        require(Arrays.equals(expected,credits),"stale training at entry");
        if(!Boolean.getBoolean("pb.old")){
            require(n(film,"cueSerial")==0,"unexpected battle sound "+n(film,"cueId")+location());
            checkedEntries++;
        }
    }
    // Observe the action that the battle engine actually played. The last
    // DOS draw is the training roll. Recompute with independent host rounding
    // and check all seven counters for every role on every animation tick.
    static void checkBattle()throws Exception{
        int action=n(film,"action"),time=n(film,"clock");
        boolean fresh=action!=0 && n(film,"step")==0 && (time!=lastClock || action!=lastAction);
        if(fresh && (action==1 || action==2 || action==4 || action==5 || action==11)){
            int actor=n(film,"actor")-5;
            int role=data[members+actor],base=7*role;
            if(action==1 || action==2 || action==11){
                int k=base+(action==1?0:1);
                expected[k]=(int)Math.rint(expected[k]+n(ai,"dice")/8388608.0);
                expected[k+2]++;
            }else if(action==4){
                // An ally struck in confusion uses the guard pose.
                if(n(film,"target")==actor+5)expected[base+4]+=2;
            }else if(n(battle,"result")!=2)expected[base+6]+=2;
            if(checkedActions++%257==0){
                int dice=n(ai,"dice");
                render();render();paintChecks++;
                require(dice==n(ai,"dice"),"paint consumed a training draw");
            }
        }
        checkedTicks++;
        if(!Arrays.equals(expected,credits))throw new AssertionError("action "+action+" step="+n(film,"step")+
            " expected="+Arrays.toString(expected)+" got="+Arrays.toString(credits)+location());
        lastClock=time;lastAction=action;
    }
    // Cross-JVM check. Only the application writes RMS. The test sidecar
    // contains a digest of the saved bytes and the state after menu load.
    static byte[] checkpoint()throws Exception{
        var sha=java.security.MessageDigest.getInstance("SHA-256");
        Class<?> store=play().getClass().getClassLoader().loadClass(play().getClass().getPackageName()+".SaveStore");
        Method m=store.getDeclaredMethod("read",String.class,int.class,boolean.class);
        m.setAccessible(true);
        sha.update((byte[])m.invoke(null,get(f,"savePrefix"),1,false));
        var out=new java.io.DataOutputStream(new java.security.DigestOutputStream(java.io.OutputStream.nullOutputStream(),sha));
        Object bag=get(story,"items");
        int size=n(bag,"size");
        for(int[] v:new int[][]{
            {val("scene"),val("x"),val("y"),val("dir"),stat("cash"),stat("part"),n(get(battle,"ai"),"dice")},
            a(party,"data"),vector("changed"),vector("state"),vector("mode"),vector("world"),a(world,"auto"),
            Arrays.copyOf(a(bag,"ids"),size),Arrays.copyOf(a(bag,"counts"),size)}){
            out.writeInt(v.length);
            for(int i:v)out.writeInt(i);
        }
        for(boolean b:(boolean[])get(f,"taken"))out.writeBoolean(b);
        out.close();
        return sha.digest();
    }
    static void resumeFinal()throws Exception{
        // The previous app created slot 1. Make a private backup and restore
        // to slot 2 through actual launcher actions before loading that copy.
        var action=Sweep.method(bench,"action",int.class);
        for(char key:"HLBYRDY".toCharArray())action.invoke(bench,(int)key);
        Object saves=get(bench,"saves");
        require(!(boolean)get(saves,"bad") && n(saves,"slot")==1 && n(saves,"mode")==0,
            "late save recovery "+get(saves,"note"));
        action.invoke(bench,(int)'X');action.invoke(bench,(int)'X');
        System.out.println("PASS late previous save -> private backup -> manual slot 2");
        if(!(boolean)get(prop("opening"),"menu")){send(' ');fade();}
        if(n(prop("opening"),"choice")==0)send('S');
        send(' ');
        require(val("panel")==2 && val("slot")==1,"title load menu");
        send('S');require(val("slot")==2,"select restored copy");
        send(' ');
        require(prop("loading")!=null && !(boolean)get(prop("loading"),"recovered"),"upgrade lost primary slot");
        fade();
        require(Arrays.equals(java.nio.file.Files.readAllBytes(base.resolve("checkpoint.sha")),checkpoint()),
            "upgrade changed late save"+location());
        System.out.println("PASS previous primary slot and restored state match at"+location());
        saveCheck();
        finishStory();
        require(checkedActions>0 && rounds>0,"final battle skipped");
        System.out.println("PASS upgraded save, re-save, final battle, ending and title; actions="+checkedActions);
    }
    static void run()throws Exception{
        init();fast=false;
        world=get(story,"world");party=get(story,"party");battle=get(story,"battle");ui=get(story,"ui");data=a(party,"data");
        first=Sweep.method(f,"first",int.class);script=Sweep.method(f,"script",int.class);
        select=Sweep.method(world,"select",boolean.class,int.class,int.class,boolean.class);
        deadline=Sweep.method(play(),"nextTick",long.class);
        visible=Sweep.method(f,"visible",int.class);
        long seed=Long.getLong("pb.seed",9900L);
        ((Random)get(get(story,"main"),"random")).setSeed(seed);
        ((Random)get(get(battle,"ai"),"random")).setSeed(seed+1);
        ((Random)get(get(world,"runner"),"random")).setSeed(seed+2);
        System.out.println("Natural campaign seed="+seed);
        if(Boolean.getBoolean("pb.restart")){resumeFinal();return;}
        beginning();arrival();routeTest();
        if(Boolean.getBoolean("pb.old")){
            require(saves==20 && val("scene")==281,"missing old checkpoint"+location());
            java.nio.file.Files.write(base.resolve("checkpoint.sha"),checkpoint());
            System.out.println("PASS previous JAR at last save"+location()+" steps="+walked+" saves="+saves);
            return;
        }
        require(checkedActions>0 && paintChecks>0 && saves>0 && frames.size()>0,"missing run coverage");
        Collections.sort(frames);
        System.out.println("PASS natural seed="+seed+" steps="+walked+" scenes="+scenes.size()+" saves="+saves+
            " events="+events+" encounters="+(battles+incidental)+" entryChecks="+checkedEntries+" incidental="+incidental+" waits="+waited+
            " rollbacks="+losses+" actions="+checkedActions+" ticks="+checkedTicks+" repaints="+paintChecks+
            " pages="+pages+" inputs="+rounds+" paints="+frames.size()+" p95_us="+frames.get(frames.size()*95/100)/1000);
    }
}
