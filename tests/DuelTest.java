import java.lang.reflect.*;
import java.util.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.nio.file.Files;
import javax.imageio.ImageIO;
import javax.microedition.lcdui.Image;

/** Capture the compiled release JAR running in MicroEmulator. Generated
 * images stay in the private, temporary test directory, outside source and OTA. */
class DuelTest extends HarborTest {
    static Object ui,battle,party,rules,film,canvas;
    static int[] pixels=new int[640*400],data;
    static int n(Object o,String k)throws Exception{return Commands.n(o,k);}
    static int[] a(Object o,String k)throws Exception{return Commands.array(o,k);}
    static int count,framesChecked;
    static StringBuilder times=new StringBuilder();
    static void start(int team,int members,int scene)throws Exception{
        Sweep.method(story,"reset").invoke(story);
        enter.invoke(play(),1,1344,288,0);
        emit(1000,0x75,1,members>=2?2:0,members>=3?3:0);
        emit(1001,0x4a,scene);
        emit(1002,7,team,0,0);emit(1003,0);
        begin.invoke(story,1,1000,0);
        tick.invoke(story,clock+=55);arriveBattle();
        require(n(ui,"mode")==7 && (boolean)get(film,"available"),"missing DOS fight "+team);
        canvas=get(film,"screen");count=members;
    }
    static void capture(String name)throws Exception{
        render();
        Image page=(Image)get(canvas,"page");
        page.getRGB(pixels,0,640,0,0,640,400);
        byte[] raw=(byte[])get(canvas,"frame");int[] palette=a(canvas,"colors");
        String dir=System.getenv("PB_COMPARE");
        BufferedImage image=dir==null?null:new BufferedImage(320,200,BufferedImage.TYPE_INT_RGB);
        for(int i=0;i<64000;i++){
            int at=i/320*1280+(i%320)*2,color=palette[raw[i]&255];
            if(pixels[at]!=color||pixels[at+1]!=color||pixels[at+640]!=color||pixels[at+641]!=color)
                throw new AssertionError("stale pixel "+name+" offset="+i);
            if(image!=null)image.setRGB(i%320,i/320,color);
        }
        framesChecked++;
        if(image!=null)times.append(name).append(" ").append(clock).append("\n");
        if(image!=null)ImageIO.write(image,"png",Files.createDirectories(Path.of(dir)).resolve(name+".png").toFile());
    }
    static void track(String name)throws Exception{
        int k=0,last=0;
        long start=clock;
        while(n(film,"action")!=0 || (boolean)get(rules,"pending")){
            require(k<1200,"action hang");
            if(n(film,"cueSerial")!=last){
                last=n(film,"cueSerial");
                cues.append(name+" "+k+" "+(clock-start)+" "+n(film,"cueId")+"\n");
            }
            capture(String.format("%s-%03d-%d-%02d",name,k++,n(film,"action"),n(film,"step")));
            fightTick();
        }
    }
    static void sprites()throws Exception{
        byte[][][] parts=(byte[][][])get(prop("files"),"parts");
        Method sprite=Sweep.method(canvas,"sprite",int.class,int.class),
               actor=Sweep.method(canvas,"actor",byte[].class,int.class,int.class,int.class,int.class),
               count=Sweep.method(canvas,"count",byte[].class);
        for(int bank=16;bank<=18;bank++){
            int n=0,groups=0;
            for(int id=0;id<parts[bank].length;id++)if(parts[bank][id]!=null){
                byte[] data=(byte[])sprite.invoke(canvas,bank,id);groups++;
                int total=(int)count.invoke(null,data);
                for(int i=0;i<total;i++){
                    actor.invoke(canvas,data,i,160,178,0);n++;
                    actor.invoke(canvas,data,i,-3,10,6);
                    actor.invoke(canvas,data,i,313,220,0);
                }
            }
            require(groups==new int[]{19,153,55}[bank-16],"missing sprites");
            require(n==new int[]{149,626,837}[bank-16],"frame count "+bank+" "+n);
            System.out.println("PASS bank="+bank+" groups="+groups+" decoded frames="+n);
        }
        for(int i=0;i<parts[12].length;i++)if(parts[12][i]!=null){
            Sweep.method(canvas,"load",int.class,int.class,boolean.class).invoke(canvas,i,0,false);
        }
        System.out.println("PASS all supplied backdrops");
    }
    // Restore the recorded DOS growth counters at the instant before EXP
    // is awarded. The spell still has to hit both enemies in the live JAR.
    static void award()throws Exception{
        start(0,1,8);
        for(int t=0;t<5;t++)fightTick();
        data[108]=0;data[192]=313;send('J');send(' ');send(' ');
        byte[] enemies=(byte[])get(battle,"enemies");
        byte lo=enemies[94],hi=enemies[95];
        int old=n(story,"part");
        try{
            Commands.put(story,"part",17);
            enemies[94]=(byte)600;enemies[95]=2;
            String values=System.getenv("PB_LEVEL");
            if(values==null)values="3190709 7 4 0 18 3 0 16 5 0 5 5 1 16 4 0 4 4 0 5 4 0";
            Scanner src=new Scanner(values);
            Commands.put(get(battle,"ai"),"dice",src.nextInt());
            Object growth=get(battle,"growth");
            int[] used=a(growth,"used");
            int xp=n(party,"PRACTICE"),lev=n(party,"SECONDARY");
            for(int i=0;i<7;i++){
                data[xp+i]=src.nextInt();data[lev+i]=src.nextInt();used[i]=src.nextInt();
            }
            resolve();
            require(n(ui,"action")=='V' && data[36]==7 && data[n(party,"EXP")]==235,"six levels");
            require(data[198]==349,"new skill");
            int cash=stat("cash"),k=0;
            StringBuilder out=new StringBuilder();
            for(int j:new int[]{6,7,8,9,10,17,18,19,20,21,33})out.append(data[j*6]).append(" ");
            out.append(data[n(party,"EXP")]);
            for(int i=0;i<7;i++)out.append(" ").append(data[xp+i]).append(" ").append(data[lev+i]);
            if(System.getenv("PB_COMPARE")!=null)
                Files.writeString(Path.of(System.getenv("PB_COMPARE"),"result.txt"),out);
            if(System.getenv("PB_LEVEL")==null)
                require(data[42]==232 && data[48]==157 && data[108]==34 && data[xp+3]==495 && data[lev+3]==9,
                    "DOS growth values "+out);
            while(n(ui,"action")=='V' && n(ui,"mode")==7){
                require(k<=30,"award loop");
                capture("award-"+k++);send(' ');
            }
            require(k>=8 && k==1+n(growth,"count") && cash==stat("cash"),"award count or double grant");
            System.out.println("PASS "+k+" result pages, six levels, training and learned spell "+out);
        }finally{enemies[94]=lo;enemies[95]=hi;Commands.put(story,"part",old);}
    }
    static void strikes()throws Exception{
        start(0,1,8);
        Object dice=get(battle,"ai");
        Method strike=Sweep.method(rules,"strike",int.class,int.class,dice.getClass());
        Method before=Sweep.method(film,"before"),step=Sweep.method(film,"tick");
        int[] hp=a(battle,"hp"),impact=a(battle,"impact");
        int i=0;
        String base=System.getenv("PB_ATTACKS");
        String rows=base!=null?Files.readString(Path.of(base)):"10341865 23 6267066 44 16520565 68 14935432 138";
        Scanner inputs=new Scanner(rows);
        while(inputs.hasNextInt()){
            int seed=inputs.nextInt(),expected=inputs.nextInt();
            hp[0]=28;impact[0]=0;
            before.invoke(film);
            Commands.put(dice,"dice",seed);
            strike.invoke(rules,0,0,dice);
            require(impact[0]==expected && hp[0]==Math.max(0,28-expected),
                "DOS strike "+i+" seed="+seed+" damage="+impact[0]+" expected="+expected);
            for(int k=0;k<9;k++)step.invoke(film);
            require(a(film,"popup")[0]==-expected,"uncapped popup");
            if(base!=null)capture("damage-"+i);
            i++;
        }
        require(i==(base==null?4:104),"incomplete attack recording");
        System.out.println("PASS "+i+" DOS physical rolls and uncapped numbers");
    }
    static void incoming()throws Exception{
        start(0,1,8);
        Object dice=get(battle,"ai");
        Method enemy=Sweep.method(rules,"monster",int.class,dice.getClass());
        a(rules,"actors")[0]=a(battle,"id")[0];
        byte[] bank=(byte[])get(battle,"enemies");
        int pos=70+2*21,blocks=0,seen=0;
        byte lo=bank[pos],hi=bank[pos+1];
        try{
            String path=System.getenv("PB_INCOMING");
            Scanner table=new Scanner(path==null?Path.of("tests","dos_enemy.tsv"):Path.of(path));
            table.nextLine();
            while(table.hasNextInt()){
                int power=table.nextInt(),seed=table.nextInt(),damage=table.nextInt();
                bank[pos]=(byte)power;bank[pos+1]=(byte)(power>>8);
                data[54]=150;
                Commands.put(dice,"dice",seed);
                enemy.invoke(rules,0,dice);
                require(data[54]==150-damage && (boolean)get(film,"special")==(damage==0),
                        "enemy "+seen+" seed="+seed+" got "+(150-data[54])+" expected "+damage);
                seen++;
                if(damage==0)blocks++;
            }
            require(seen==135 && (path==null?blocks==54:blocks>0 && blocks<seen),"enemy reference coverage");
        }finally{bank[pos]=lo;bank[pos+1]=hi;}
        System.out.println("PASS "+seen+" DOS incoming strikes including "+blocks+" automatic blocks");
    }
    static void mechanics()throws Exception{
        // Timing, result and game script checks are independent of paint.
        start(0,1,8);
        data[120]=0; // the equipment adds 3, so even the slowest enemy moves first
        send(' ');send(' ');
        require(n(film,"action")==8 && a(battle,"hp")[0]==28,"enemy priority");
        int at=n(film,"step"),hp=data[54],head=n(rules,"head");
        render();render();send('Z');send(' ');
        require(n(film,"step")==at && data[54]==hp && n(rules,"head")==head,
                "paint or repeat key advanced turn");
        resolve();
        require(n(battle,"round")==1,"round accounting");
        start(0,1,8);
        int status=n(party,"STATUS");
        data[status+3]=2;
        send('J');send(' ');
        require(n(ui,"action")=='J' && data[60]==100 && !(boolean)get(rules,"pending"),"silent cast");
        send('X');send('Z');resolve();
        require(data[status+3]==1 && a(rules,"guard")[0]==0,"temporary effects");
        start(0,1,8);
        data[status+8]=2;
        data[status+5]=2;
        send(' ');send(' ');resolve();
        require(a(battle,"hp")[0]==0 && a(battle,"hp")[1]==0,"dual strike retarget");
        require(!(boolean)get(battle,"running") && data[status+5]==0 && data[status+8]==0,"combat cleanup");
        // A one-entry party facing a boss cannot spend a joint order or escape.
        start(0,1,8);send('H');send('P');
        require(!(boolean)get(rules,"pending") && n(battle,"result")==-1,"invalid order");
        // One heal remains. Queueing an item does not remove it and the next
        // party member cannot promise the same consumable.
        start(0,2,8);
        Object items=get(story,"items");
        Sweep.method(items,"change",int.class,int.class).invoke(items,86,1);
        send('F');send(' ');send('F');send(' ');
        require(Commands.count(86)==1 && n(battle,"turn")==1 && !(boolean)get(rules,"pending"),"double reservation");
        send('X');send('X');
        require(n(battle,"turn")==0 && Commands.count(86)==1,"cancel spent an item");
        // Original formation 188 has a blank on either side of the boss.
        start(188,3,8);
        require(n(battle,"slots")==3 && n(battle,"selected")==1,"sparse formation");
        // Worst case: five double moves plus three party members. This
        // modifies only the in-memory test image and is restored immediately.
        byte[] groups=(byte[])get(battle,"teams"),original=Arrays.copyOf(groups,10);
        try{
            for(int j=0;j<10;j+=2){groups[j]=(byte)414;groups[j+1]=1;}
            start(0,3,8);
            send('Z');send('Z');send('Z');
            require(n(rules,"count")==13,"queue truncated");
            int[] speeds=a(rules,"speed"),order=a(rules,"order"),occ=new int[8];
            for(int j=0;j<13;j++){
                if(j>0)require(speeds[j-1]>=speeds[j],"speed inversion");
                occ[order[j]]++;
            }
            require(Arrays.equals(occ,new int[]{1,1,1,2,2,2,2,2}),"missing queue slots");
        }finally{System.arraycopy(original,0,groups,0,10);}
        System.out.println("PASS timing, AI priority, silence, status expiry, dual strike, targeting, item locks, sparse slots and 13 orders");
    }
    static void combinations()throws Exception{
        int status=n(party,"STATUS");
        Method can=Sweep.method(rules,"can",int.class),join=Sweep.method(rules,"canJoin"),
            end=Sweep.method(rules,"step"),living=Sweep.method(battle,"living");
        start(0,3,8);
        data[55]=data[43];data[56]=data[44];
        // All combinations of confusion, immobilization, sleep, silence,
        // puppet, bravery, protection, speed and dual attack.
        for(int alive=0;alive<2;alive++)for(int mask=0;mask<512;mask++){
            data[54]=alive*150;
            for(int i=0;i<9;i++)data[status+i]=(mask>>i)&1;
            boolean allowed=(alive!=0 || (mask&16)!=0) && (mask&6)==0;
            require((boolean)can.invoke(rules,0)==allowed,"eligibility "+mask);
            require((boolean)join.invoke(rules)==(alive!=0 && (mask&15)==0),"join restriction "+mask);
        }
        start(0,1,8);
        data[54]=0;data[status+4]=2;data[status+6]=1001;
        require((int)living.invoke(battle)==0,"puppet cannot act");
        end.invoke(rules);
        require(data[status+4]==1 && n(battle,"result")==-1,"premature defeat");
        end.invoke(rules);
        require(data[status+4]==0 && n(battle,"result")==0 && data[status+6]==999,"puppet expiry");
        Object vm=get(battle,"ai");
        Method enemy=Sweep.method(rules,"monster",int.class,vm.getClass());
        for(int mask=0;mask<16;mask++){
            start(0,2,8);
            a(rules,"actors")[0]=398;
            a(battle,"magic")[0]=316;a(battle,"rate")[0]=10;
            for(int i=0;i<4;i++)a(battle,"status")[i]=(mask>>i)&1;
            enemy.invoke(rules,0,vm);
            int action=n(film,"action");
            if((mask&6)!=0)require(action==0,"immobilized enemy "+mask);
            else if((mask&1)!=0)require(action==8 && a(battle,"hp")[1]<28,"confused enemy "+mask);
            else require(action==((mask&8)==0?9:8),"silenced enemy "+mask);
        }
        start(0,2,8);
        a(battle,"readyAt")[0]=41400;
        a(rules,"actors")[0]=398;
        a(rules,"order")[0]=3;
        Commands.put(rules,"pending",true);
        Commands.put(rules,"count",1);
        end.invoke(rules);
        require(get(play(),"talk")!=null && n(film,"action")==0 && a(battle,"readyAt")[0]==41400,
            "attack before enemy speech");
        int victim=n(rules,"chosen"),roll=n(vm,"dice");
        for(int press=0;press<10 && get(play(),"talk")!=null;press++)send(' ');
        require(get(play(),"talk")==null && n(vm,"dice")==roll,"speech consumed dice or hung");
        fightTick();
        require(n(rules,"chosen")==victim && a(battle,"readyAt")[0]==41405 &&
            n(film,"action")==8 && n(rules,"head")==1,"wrong continuation after enemy speech");
        System.out.println("PASS enemy speech pauses attack and resumes once");
        System.out.println("PASS 1024 party status combinations, 16 enemy combinations and puppet expiry");
    }
    static void actors()throws Exception{
        start(0,2,8);
        Object dice=get(battle,"ai");
        Method enemy=Sweep.method(rules,"monster",int.class,dice.getClass());
        a(rules,"actors")[0]=a(battle,"id")[0];
        Method before=Sweep.method(film,"before"),step=Sweep.method(film,"tick");
        Method trigger=Sweep.method(battle,"hook",int.class,int.class);
        Method compose=Sweep.method(film,"compose",ui.getClass());
        data[54]=1;data[55]=data[43];data[31*6]=1;
        before.invoke(film);Commands.put(dice,"dice",11870404);
        enemy.invoke(rules,0,dice);
        require(n(film,"guard")==2 && data[54]==1,"cover to second party slot "+n(film,"guard")+" hp="+data[54]+" target="+n(film,"target")+" party="+Arrays.toString(Arrays.copyOfRange(data,54,59))+" dice="+n(dice,"dice"));
        for(int i=0;i<6;i++)step.invoke(film);
        capture("cover");
        require(a(film,"pose")[6]==3 && a(film,"x")[6]==a(film,"x")[5]-24,"cover position");
        for(int k=0;k<20 && n(film,"action")!=0;k++)step.invoke(film);
        capture("covered");
        require(a(film,"x")[6]==a(film,"origX")[6] && data[54]==1,"cover recovery");

        start(0,1,8);
        a(rules,"actors")[0]=a(battle,"id")[0];
        data[54]=1;before.invoke(film);Commands.put(dice,"dice",6267066);
        enemy.invoke(rules,0,dice);
        require(data[54]==0,"KO");
        for(int i=0;i<6;i++)step.invoke(film);
        capture("wound");require(a(film,"pose")[5]==1,"wounded low HP pose");
        for(int i=0;i<7;i++)step.invoke(film);
        capture("fallen");require(a(film,"pose")[5]==2,"KO pose");
        for(int i=0;i<4;i++)step.invoke(film);
        int status=n(party,"STATUS");
        data[status+1]=4;data[status+5]=1001;
        emit(1030,0x22,0,5,0);emit(1031,0);
        trigger.invoke(battle,1030,0);
        capture("revived");
        require(data[54]==75 && data[status+1]==0 && data[status+5]==1001 &&
                a(film,"pose")[5]==0,"revive HP and status lifetimes");
        // Check the next sprite sync after summoning a new slot and changing
        // its identity. The incoming form inherits HP but not the old image.
        int[] hp=a(battle,"hp");
        Commands.put(battle,"slots",3);
        emit(1030,0x9e,433,1,0);trigger.invoke(battle,1030,0);
        Method sync=Sweep.method(film,"sync");
        sync.invoke(film);compose.invoke(film,ui);
        Object first=((Object[])get(film,"images"))[2];
        require(n(battle,"slots")==3 && hp[2]==390 && first!=null,"summon slot");
        hp[2]=217;emit(1030,0x9f,470,0,0);trigger.invoke(battle,1030,2);
        sync.invoke(film);capture("form");
        require(hp[2]==217 && a(battle,"id")[2]==470 &&
                ((Object[])get(film,"images"))[2]!=first,"transformation sprite");
        System.out.println("PASS cover, recovery, KO, revive, summoned slot and form change");
    }
    static void catalog()throws Exception{
        int teams=((byte[])get(battle,"teams")).length/10;
        Method compose=Sweep.method(film,"compose",ui.getClass());
        Method advance=Sweep.method(film,"tick");
        Method action=Sweep.method(film,"action",int.class,int.class,int.class,int.class,boolean.class);
        int rendered=0;
        for(int team=0;team<teams;team++){
            try{
                start(team,3,8);
                compose.invoke(film,ui);
                advance.invoke(film);compose.invoke(film,ui);
                require(n(battle,"selected")>=0,"empty lineup");
                rendered++;
            }catch(Exception e){throw new AssertionError("lineup "+team,e);}
        }
        require(rendered==380,"lineups");
        System.out.println("PASS "+rendered+" enemy layouts loaded and rendered");
        start(0,3,8);
        int frames=0,steps=0;
        Method row=Sweep.method(party,"magicRow",int.class);
        byte[] info=(byte[])get(battle,"spells");
        for(int ref=295;ref<=397;ref++){
            int idx=(int)row.invoke(party,ref);
            int type=info[idx*32+2]&255;
            try{
                action.invoke(film,2,0,type==4 || type==5?5:0,ref,false);
                do{
                    require(n(film,"length")<1200,"unbounded effect "+ref);
                    compose.invoke(film,ui);advance.invoke(film);frames++;
                }while(n(film,"action")!=0);
                steps++;
            }catch(Exception e){throw new AssertionError("spell "+ref+" row "+idx,e);}
        }
        System.out.println("PASS "+steps+" spell animations scheduled, "+frames+" compositor ticks");
    }
    // Use the actual JAR's action clock. An extra LCD repaint must not
    // replay a cue or advance the event stream.
    static void sequence(String name,int kind)throws Exception{
        require(n(film,"action")==kind,name+" action "+n(film,"action"));
        int prev=0;
        Method tick=Sweep.method(film,"tick");
        for(int k=0;n(film,"action")!=0;k++){
            require(k<200,name+" stuck");
            int serial=n(film,"cueSerial");
            if(serial>prev)
                cues.append(name+" "+k+" "+(clock-origin)+" "+n(film,"cueId")+"\n");
            prev=serial;
            capture(String.format("%s-%03d",name,k));render();
            require(n(film,"cueSerial")==serial,"audio on paint");
            clock+=n(film,"period");tick.invoke(film);
        }
    }
    static long origin;
    static StringBuilder cues=new StringBuilder();
    static void durations(String path)throws Exception{
        int status=n(party,"STATUS"),trials=0;
        Method run=Sweep.method(battle,"hook",int.class,int.class);
        for(String line:Files.readAllLines(Path.of(path))){
            String[] parts=line.split(" ");
            int hp=Integer.parseInt(parts[0]),duration=Integer.parseInt(parts[1]),op=Integer.parseInt(parts[2]);
            start(0,2,8);
            data[54]=hp;data[55]=240;
            Arrays.fill(data,status,status+9,duration);
            for(int i=0;i<9;i++)emit(1030+i,op,op==0x22?0:i,op==0x22?5:op==0x2d?231+i:0,0);
            emit(1039,0);run.invoke(battle,1030,0);
            require(data[54]==Integer.parseInt(parts[3]),"status HP "+line);
            for(int i=0;i<9;i++)require(data[status+i]==Integer.parseInt(parts[4+i]),"timer "+i+" "+line);
            trials++;
        }
        require(trials==42,"status script coverage");
        System.out.println("PASS "+trials+" DOS status transitions incl. revive, dispel and reapplication");
    }
    static void programs(String path)throws Exception{
        Object vm=get(battle,"ai");
        Method ready=Sweep.method(battle,"ready",int.class);
        HashSet<Integer> ids=new HashSet<>(),branches=new HashSet<>(),indices=new HashSet<>();
        int trials=0,errors=0;
        for(String line:Files.readAllLines(Path.of(path))){
            String[] fields=line.split(" ");
            int id=Integer.parseInt(fields[0]),entry=Integer.parseInt(fields[1]);
            int seed=Integer.parseInt(fields[4]);
            for(int i=0;i<5;i++)seed=(seed*0xfd43fd+0xc39ec3)&0xffffff;
            start(0,2,8);
            data[54]=1;data[55]=240;
            a(battle,"magic")[0]=Integer.parseInt(fields[2]);
            a(battle,"rate")[0]=Integer.parseInt(fields[3]);
            a(battle,"readyAt")[0]=entry;
            Commands.put(battle,"enemyTurn",true);
            Commands.put(vm,"dice",seed);
            ready.invoke(battle,0);
            int spell=a(battle,"magic")[0],rate=a(battle,"rate")[0],next=a(battle,"readyAt")[0];
            if(spell!=Integer.parseInt(fields[5]) || rate!=Integer.parseInt(fields[6]) ||
                next!=Integer.parseInt(fields[7])){
                System.out.println("HOOK "+line+" got "+spell+" "+rate+" "+next);errors++;
            }
            ids.add(id);trials++;
            if(entry==41969){
                branches.add(spell);
                int index=(((seed*0xfd43fd+0xc39ec3)&0xffffff)*14)>>>24;
                indices.add(index);
            }
        }
        require(trials==152 && ids.size()==22 && indices.size()==14 && branches.size()>=11,"ready script coverage");
        require(errors==0,"ready script mismatches "+errors);
        System.out.println("PASS "+trials+" ready script snapshots from "+ids.size()+" enemy objects");
    }
    static void compareChoices(String path)throws Exception{
        Object vm=get(battle,"ai");
        Method enemy=Sweep.method(rules,"monster",int.class,vm.getClass());
        Method before=Sweep.method(film,"before");
        int trials=0,sweep=0;
        byte[] bank=(byte[])get(battle,"enemies");
        int pos=70+2*22;
        byte savedLow=bank[pos],savedHigh=bank[pos+1];
        HashSet<Integer> spells=new HashSet<>();
        for(String line:Files.readAllLines(Path.of(path))){
            String[] fields=line.split(" ");
            String kind=fields[0];
            int seed=Integer.parseInt(fields[1]);
            int first=Integer.parseInt(fields[2]),second=Integer.parseInt(fields[3]);
            // The DOS snapshot precedes four initiative draws.
            for(int i=0;i<4;i++)seed=(seed*0xfd43fd+0xc39ec3)&0xffffff;
            start(0,2,8);
            data[54]=150;data[55]=240;
            a(rules,"actors")[0]=398;
            Commands.put(battle,"enemyTurn",true);
            Commands.put(vm,"dice",seed);
            if(fields.length==6){
                int modifier=Integer.parseInt(fields[4]);
                bank[pos]=(byte)modifier;bank[pos+1]=(byte)(modifier>>8);
                data[114]=data[115]=Integer.parseInt(fields[5]);sweep++;
            }
            boolean boss=kind.equals("boss");
            if(boss)a(battle,"readyAt")[0]=41928;
            else{
                a(battle,"magic")[0]=316;
                a(battle,"rate")[0]=kind.equals("mixed")?5:kind.equals("physical")?0:10;
            }
            before.invoke(film);enemy.invoke(rules,0,vm);
            int act=n(film,"action"),victim=n(rules,"chosen");
            bank[pos]=savedLow;bank[pos+1]=savedHigh;
            if(boss){
                spells.add(first);
                require(a(battle,"magic")[0]==first && a(battle,"rate")[0]==second &&
                    (first==65535?act==0:act!=0 && n(film,"ref")==first),line+" selected "+a(battle,"magic")[0]+" action "+act);
            }else{
                boolean cast=390-first-second>20;
                int loss=390-first-second;
                if(loss>0)require(victim==(first<150?0:1),line+" victim "+victim);
                if(cast){
                    require(act==9 && n(film,"ref")==316 &&
                        (fields.length==6 || ((n(rules,"defended")&(1<<victim))!=0)==(loss<40)),line+" magic guard");
                    require(data[54]==first && data[55]==second,line+" magic damage got "+data[54]+" "+data[55]);
                }else require(act==8 && data[54]==first && data[55]==second,line+" physical "+data[54]+" "+data[55]);
            }
            trials++;
        }
        require(trials==332 && sweep==204 && spells.size()==4,"enemy reference coverage");
        System.out.println("PASS "+trials+" DOS enemy choices, 4 boss branches");
    }
    static void special()throws Exception{
        byte[] teams=(byte[])get(battle,"teams"),save=Arrays.copyOf(teams,10);
        Object vm=get(battle,"ai");
        Method enemy=Sweep.method(rules,"monster",int.class,vm.getClass()),before=Sweep.method(film,"before");
        int[] ready=a(battle,"readyAt");
        try{
            Arrays.fill(teams,2,10,(byte)255);
            if(System.getenv("PB_DURATIONS")!=null)durations(System.getenv("PB_DURATIONS"));
            if(System.getenv("PB_PROGRAMS")!=null)programs(System.getenv("PB_PROGRAMS"));
            if(System.getenv("PB_MATRIX")!=null)compareChoices(System.getenv("PB_MATRIX"));
            for(String name:new String[]{"cover","knock","form","arrive","revive","protect"}){
                Arrays.fill(teams,2,10,(byte)255);
                if(name.equals("arrive"))teams[2]=teams[3]=0;
                start(0,2,8);
                data[54]=1;data[55]=240;data[186]=1;
                a(rules,"actors")[0]=398;
                a(film,"idle")[0]=name.equals("revive")?0:1;
                Commands.put(film,"beat",name.equals("revive")?3:0);
                boolean change=name.equals("arrive") || name.equals("form");
                if(change){
                    emit(1030,name.equals("form")?0x9f:0x9e,name.equals("form")?470:433,1,0);
                    emit(1031,0x67,65535,0,0);emit(1032,0);
                    ready[0]=1030;
                }
                if(name.equals("revive")){
                    data[54]=150;data[55]=0;data[n(party,"STATUS")+9+2]=2;
                    Object items=get(story,"items");
                    Sweep.method(items,"change",int.class,int.class).invoke(items,97,1);
                    before.invoke(film);
                    a(rules,"intent")[0]=3;a(rules,"refs")[0]=97;a(rules,"target")[0]=1;
                    Sweep.method(rules,"player",int.class,vm.getClass()).invoke(rules,0,vm);
                    require(data[55]==120 && data[n(party,"STATUS")+11]==0,"revive & clear");
                    origin=clock;sequence(name,3);continue;
                }
                if(name.equals("protect"))data[54]=150;
                Commands.put(vm,"dice",name.equals("knock")?4919735:name.equals("protect")?12829030:11870404);
                before.invoke(film);enemy.invoke(rules,0,vm);
                origin=clock;sequence(name,name.equals("arrive")?13:name.equals("form")?12:8);
                if(change){
                    require(n(rules,"resume")==0,"missing continuation");
                    enemy.invoke(rules,0,vm);
                    require(n(rules,"resume")==-1 && n(film,"action")==0,"duplicate ready event");
                }
                if(name.equals("knock"))require(data[54]==0,"knockout");
                if(name.equals("cover"))require(data[54]==1 && data[55]==240,"cover damage");
            }
        }finally{System.arraycopy(save,0,teams,0,10);}
        System.out.println("PASS special poses and cue dispatch");
        Path out=Path.of(System.getenv("PB_COMPARE"));
        Files.writeString(out.resolve("time.txt"),times);
        Files.writeString(out.resolve("cues.txt"),cues);
    }
    static void run()throws Exception{
        init();battle=get(story,"battle");ui=get(story,"ui");party=get(story,"party");data=a(party,"data");
        rules=get(battle,"rules");film=get(rules,"film");
        ((Random)get(get(story,"main"),"random")).setSeed(9900);
        ((Random)get(get(battle,"ai"),"random")).setSeed(9900);
        if(System.getenv("PB_GROWTH")!=null){GrowthTest.checkAll();return;}
        if(System.getenv("PB_SPECIAL")!=null){special();return;}
        for(int m=1;m<=3;m++){
            start(0,m,8);
            for(int k=0;k<20;k++){capture("idle"+m+"-"+k);fightTick();}
            if(m>1){
                send(' ');send(' ');
                require(n(battle,"turn")==1 && a(battle,"hp")[0]==28,"attack before party ready");
                send('X');require(n(battle,"turn")==0,"cancel previous intent");
            }
        }
        start(0,1,8);for(int t=0;t<3;t++)fightTick();send(' ');require((boolean)get(ui,"targeting"),"select target");
        send(' ');track("hit");
        System.out.println("After hit "+Arrays.toString(a(battle,"hp"))+" hp="+data[54]);
        start(0,1,8);send('J');capture("menu");send(' ');track("heal");
        require(data[60]==94,"heal MP");
        start(0,1,8);for(int t=0;t<5;t++)fightTick();data[54]=75;send('J');send(' ');require(data[54]==150 && data[60]==94,"75 HP, 6 MP before counterattack");track("cure");
        require(data[60]==94 && data[54]>75,"healing");
        start(0,1,8);for(int t=0;t<5;t++)fightTick();data[108]=0;data[192]=312;send('J');send(' ');send(' ');require(a(battle,"impact")[0]==58,"zero-power wind damage plus battlefield");track("spell");
        require(data[60]==95 && a(battle,"hp")[0]==0,"elemental hit");
        start(0,1,8);send('Z');track("guard");
        start(0,3,8);data[55]=data[43];send('H');send(' ');track("join");
        require(data[54]<150 && data[55]<240 && data[56]<220,"cooperative HP");
        start(0,1,8);send('J');
        for(int i=0;i<=14;i++){capture("ink-"+i);fightTick();}
        send('X');send('B');
        for(int i=0;i<=14;i++){capture("misc-"+i);fightTick();}
        send('S');send(' ');
        require(n(ui,"action")=='D',"items submenu");
        for(int i=0;i<=14;i++){capture("items-"+i);fightTick();}
        send('X');send('W');send('W');send(' ');
        require(n(ui,"action")=='C',"status from misc");render();send('X');send('X');
        require(n(ui,"action")==0 && n(battle,"round")==0,"inspection consumed turn");
        for(int ref:new int[]{313,322,314,316}){
            String name=ref==313?"win":ref==322?"rain":ref==314?"hell":"bolt";
            start(0,1,8);for(int t=0;t<5;t++)fightTick();
            data[108]=0;data[192]=ref;send('J');send(' ');send(' ');
            if(ref!=314)require(a(battle,"impact")[0]==(ref==313?114:ref==322?190:72),
                    "uncapped damage "+ref);
            if(ref==313 || ref==322)require(a(battle,"impact")[1]==a(battle,"impact")[0],
                    "both targets "+ref);
            track(name);
            // Measured damage against team 0 with magic power fixed at zero.
            // Check the target set and the mana spent once.
            if(ref==313 || ref==322 || ref==316){
                int mp=ref==313?89:ref==322?88:93;
                require(data[60]==mp && a(battle,"hp")[0]==0,"spell cost or first target "+ref);
                if(ref==316)require(a(battle,"hp")[1]==28,"single target spell hit both");
                else require(a(battle,"hp")[1]==0,"area damage "+ref);
            }
            if(ref==313){
                require(n(ui,"action")=='V' && n(battle,"reward")==2 && n(battle,"experience")==2,"two kills");
                capture("reward");int cash=stat("cash");send(' ');
                require(n(ui,"mode")==0 && stat("cash")==cash,"dismissal repeated reward");
            }
        }
        start(0,1,8);
        Object bags=get(story,"items");
        Sweep.method(bags,"change",int.class,int.class).invoke(bags,66,2);
        send('T');
        for(int i=0;i<25;i++){capture("bag-"+i);fightTick();}
        send(' ');send(' ');
        require(Commands.count(66)==1 && a(battle,"impact")[0]==140,"talisman");
        track("toss");
        start(0,1,8);for(int t=0;t<5;t++)fightTick();data[108]=0;data[192]=315;
        send('J');send(' ');send(' ');
        require(data[60]==36 && a(battle,"impact")[0]==a(battle,"impact")[1],"summon wind");
        String wind=System.getenv("PB_WIND");
        if(wind!=null)Commands.put(film,"motion",Integer.parseInt(wind));
        track("summon");
        award();strikes();incoming();
        if(System.getenv("PB_COMPARE")!=null)Files.writeString(Path.of(System.getenv("PB_COMPARE"),"time.txt"),times);
        if(System.getenv("PB_COMPARE")!=null)Files.writeString(Path.of(System.getenv("PB_COMPARE"),"cues.txt"),cues);
        mechanics();combinations();actors();catalog();sprites();
        Collections.sort(frames);
        System.out.println("PASS checked "+framesChecked+" full doubled frames. Desktop paint p95_us="+frames.get(frames.size()*95/100)/1000);
    }
}
