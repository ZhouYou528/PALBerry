import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;

/** Local interaction fixtures. Map, selector, key handler, VM, RMS and renderer
 * come from the release JAR. The starting scene and prerequisite flags are set
 * by the test. NaturalWalk separately tests walking the main route. */
final class SideTest extends CampaignTest {
    static final boolean active=System.getenv("PB_SIDE_FILE")!=null;
    static Method pickup,nearby;
    static int previousId,rows,sites,keys,failed,mode,question;
    static final Map<Integer,Integer> dest=new TreeMap<>();
    static final Set<Integer> asked=new HashSet<>();
    static void answer()throws Exception{
        Object vm=get(story,"main");
        int q=n(vm,"at");
        require(dest.containsKey(q) && dest.get(q)==n(ui,"destination"),"question "+q);
        int input=asked.add(q) && q==question?mode:0;
        require(n(ui,"choice")==1,"DOS initial selection "+q);
        if(input==0 || input==3)send('A');
        send(input==2?'X':' ');
        require(n(vm,"pc")==(input==0 || input==3?q+1:dest.get(q)),"branch "+q+" key "+input+" got "+n(vm,"pc"));
    }
    static void at(int scene,int id)throws Exception{
        reset(scene,id);
        put(play(),"slot",1);
        put(play(),"note","");
        if(scene<=12)put(story,"part",9);
        if(vector("state")[id]<=0)vector("state")[id]=id==415?1:2;
    }
    static boolean place(int id,boolean take)throws Exception{
        int scene=val("scene"),tx=vector("nx")[id],ty=vector("ny")[id];
        Object terrain=get(prop("map"),"data");
        int best=Integer.MAX_VALUE;
        for(int y=Math.max(0,(ty-48+7)&~7);y<=ty+48 && y<2048;y+=8){
            for(int x=16*((y/8)&1);x<=tx+96 && x<2048;x+=32){
                int dist=Math.abs(tx-x)+2*Math.abs(ty-y);
                if(dist>96 || dist>=best || (boolean)blocked.invoke(terrain,x,y) ||
                    (boolean)occupied.invoke(f,scene,x,y))continue;
                for(int d=0;d<4;d++){
                    int old=val("dir");
                    put(play(),"dir",d);
                    int focus=stat("part")==17?(int)select.invoke(world,true,x,y,take):
                        (int)nearby.invoke(f,scene,x,y,d,take);
                    if(focus==id){
                        put(play(),"x",x);put(play(),"y",y);best=dist;break;
                    }
                    put(play(),"dir",old);
                }
            }
        }
        return best!=Integer.MAX_VALUE;
    }
    static void press(int id,boolean take)throws Exception{
        require(place(id,take),"unselectable "+id+" "+NaturalWalk.location());
        send(take?'P':' ');
        require(stat("who")==id && stat("pc")!=0,"wrong actor "+id+NaturalWalk.location());
        keys++;
        complete();
    }
    static Map<Integer,Integer> bag()throws Exception{
        Object b=get(story,"items");
        Map<Integer,Integer> items=new TreeMap<>();
        for(int j=0;j<n(b,"size");j++)items.put(a(b,"ids")[j],a(b,"counts")[j]);
        return items;
    }
    static void item(String[] row)throws Exception{
        int id=Integer.parseInt(row[1]),scene=Integer.parseInt(row[2]),entry=Integer.parseInt(row[3]);
        int resume=Integer.parseInt(row[4]),hide=Integer.parseInt(row[5]),cash=Integer.parseInt(row[6]);
        boolean fresh=previousId!=id;
        if(fresh){
            if(id==5172){
                // Start with both chests present, open the front one, reload.
                at(scene,5161);press(5161,true);NaturalWalk.saveCheck();
                require(Commands.count(138)==1 && place(id,false),"overlapping chests");
            }else at(scene,id);
            previousId=id;sites++;
        }
        int before=stat("cash"),part=stat("part");
        Map<Integer,Integer> expected=bag();
        for(int j=7;j<row.length;j++){
            String[] t=row[j].split("=");
            expected.merge(Integer.parseInt(t[0]),Integer.parseInt(t[1]),Integer::sum);
        }
        boolean take=fresh || entry!=resume || cash>0 || row.length>7;
        require(pc(id)==entry,"entry "+pc(id));
        require(((int)pickup.invoke(f,id)!=0)==take,"P label "+entry);
        if(take)press(id,true);
        else if(id==5161)require(place(5172,false),"back chest not selected");
        else if(((byte[])get(f,"code"))[8*entry]!=0)press(id==5172?5161:id,false);
        else require(!place(id,true),"exhausted "+id);
        require(stat("cash")==before+cash && bag().equals(expected),
            "effects "+bag()+" vs "+expected+" cash "+(stat("cash")-before)+" vs "+cash);
        require(stat("part")==part && pc(id)==resume && (vector("state")[id]==0)==(hide!=0),
            "cursor "+pc(id)+" state "+vector("state")[id]);
        if(take){
            NaturalWalk.saveCheck();
            if(hide!=0)require(!place(id,true),"hidden after load "+id);
        }
        System.out.println("PASS pickup "+String.join(" ",row));
        rows++;
    }
    static final int[][] choices={
        // question, scene, actor, current script override, net price on Yes, item
        {8161,5,129,0,25,92},{8272,9,189,0,0,0},{8278,9,189,0,0,0},
        {11861,30,541,0,100,0},{11893,29,537,0,50,0},{11978,23,438,0,20,80},
        {15426,50,846,0,100,75},{18894,81,0,18751,0,0},{18991,84,1659,18989,100,0},
        {19796,91,1758,0,300,0},{20356,131,2368,0,2000,0},{20371,131,2368,20368,0,0},
        {20632,127,2300,0,100,86},{21589,111,2161,0,30,80},{21905,100,1900,0,10,0},
        {22133,100,1901,0,0,0},{22148,100,1901,0,0,0},{22197,100,1901,22193,100,0},
        {23680,108,2078,23674,-30000,0},{23700,108,2078,23694,-30000,0},
        {23760,128,2321,23719,15000,0},{24244,100,1893,0,0,287},{24295,118,2241,24286,0,288},
        {24770,100,1913,0,0,0},{25614,102,1958,0,-1000,0},{27923,148,2511,0,0,0}
    };
    static void choice(int[] fixture,int input)throws Exception{
        int q=fixture[0],scene=fixture[1],id=fixture[2],entry=fixture[3],cost=fixture[4],reward=fixture[5];
        mode=input;question=q;asked.clear();
        int initial=input==3?cost-1:19999;
        at(scene,id==0?first(scene):id);
        put(story,"cash",initial);
        String action="key";
        if(id==0){
            action="scene";
            begin.invoke(story,0,entry,0);put(world,"owner",-scene);complete();
        }else{
            if(entry!=0)vector("changed")[id]=entry;
            if(place(id,false))press(id,false);
            else{
                action="root";
                require(stat("part")==17,"missing opening contact "+id);
                start.invoke(world,id);complete();
            }
        }
        boolean yes=input==0;
        int expected=initial-(yes || q==11978 && input!=3?cost:0);
        if(yes && (q==22133 || q==22148))expected=initial/2;
        require(asked.contains(q)==(q!=11978 || input!=3),"question "+asked);
        if(q!=27923)require(stat("cash")==expected,"balance "+stat("cash")+" vs "+expected);
        if(reward!=0)require(Commands.count(reward)==(yes?1:0),"reward "+reward);
        if(q==8272 || q==8278)require(pc(189)==(yes?8324:8270),"story return "+pc(189));
        if(q==11893)require((pc(538)==11911)==yes,"loan flag");
        if(q==18991)require((pc(1660)==19001)==yes,"other guard");
        if(q==21905)require((pc(2369)==21954)==(input==1 || input==2),"beggar");
        if(q==22133 || q==22148)require((pc(1901)==22193)==yes,"secret");
        if(q==22197)require((pc(2389)==24420)==yes,"next clue");
        if(q==23760)require((vector("state")[2321]==0)==yes,"priest");
        if(q==24770)require((vector("state")[1913]==0)==yes,"body");
        if(q==25614)require((vector("state")[1958]==0)==yes,"escort");
        if(q==27923)require((pc(2511)==28025)==yes,"rescue");
        NaturalWalk.saveCheck();
        System.out.println("PASS choice "+q+" "+input+" "+action+" scene="+val("scene")+" cash="+stat("cash")+" next="+(id==0?0:pc(id)));
    }
    static void branches()throws Exception{
        fast=false;
        Set<Integer> covered=new TreeSet<>();
        for(int[] fixture:choices){
            covered.add(fixture[0]);
            for(int input=0;input<(fixture[4]>0?4:3);input++){
                try{choice(fixture,input);}
                catch(Throwable e){
                    System.out.println("FAIL choice "+fixture[0]+" "+input+" "+e+NaturalWalk.location()+debug());
                    if(++failed<=2)e.printStackTrace();
                }
            }
        }
        require(covered.equals(dest.keySet()),"DOS question table");
    }
    static void stock(int id,int amount)throws Exception{
        Object bag=get(story,"items");
        Sweep.method(bag,"change",int.class,int.class).invoke(bag,id,amount);
    }
    static void move(int scene,int id)throws Exception{
        enter.invoke(play(),scene,vector("nx")[id],vector("ny")[id],0);
    }
    static void hand(int event,int item)throws Exception{
        require(place(event,false),"item target "+event);
        require(Commands.count(item)>0,"missing "+item);
        item(item);
        NaturalWalk.saveCheck();
    }
    static void checkpoint(int id,int expected)throws Exception{
        require(pc(id)==expected,"next "+id+" got "+pc(id)+" expected "+expected);
        NaturalWalk.saveCheck();
    }
    static void storyChain(int test)throws Exception{
        question=mode=0;asked.clear();fast=true;
        switch(test){
        case 0:
            at(4,85);press(85,false);checkpoint(84,5653);
            press(84,false);checkpoint(85,5701);
            press(85,false);checkpoint(83,5620);
            press(85,false);checkpoint(84,5672);
            press(84,false);press(83,false);
            require(Commands.count(237)==1 && stat("part")==9,"boots");
            break;
        case 1:
            at(10,192);vector("changed")[192]=6434;
            press(192,false);checkpoint(192,6441);
            press(192,false);require(Commands.count(107)==1,"doctor");
            data[54]=50;press(192,false);require(data[54]==data[42],"doctor heal");
            break;
        case 2:
            at(23,428);
            int[] food={76,80,78},stage={10803,10812,10819,10826};
            for(int j=0;j<3;j++){
                press(428,false);checkpoint(428,stage[j]);
                stock(food[j],1);press(428,false);checkpoint(428,stage[j+1]);
                require(Commands.count(food[j])==0,"food "+food[j]);
            }
            press(428,false);break;
        case 3:
            at(100,1893);press(1893,false);checkpoint(1893,24259);
            move(118,2243);hand(2243,287);
            require(Commands.count(287)==1,"letter misdelivery");
            hand(2241,287);require(Commands.count(287)==0 && Commands.count(288)==1,"jade");
            move(100,1893);hand(1893,288);
            require(Commands.count(288)==1 && vector("state")[1890]>0,"second guard");
            hand(1890,288);require(pc(2241)==24373 && Commands.count(288)==0,"jade returned");
            move(118,2241);press(2241,false);break;
        case 4:
            at(101,1920);press(1920,true);checkpoint(1920,20213);
            move(137,2408);hand(2408,271);
            require(Commands.count(270)==1 && Commands.count(271)==0,"gourd");break;
        case 5:
            at(86,1706);press(1706,true);move(97,1858);hand(1858,271);
            require(Commands.count(271)==0 && Commands.count(270)==0,"bundle");break;
        case 6:
            at(176,3086);press(3086,true);checkpoint(3086,30391);
            move(192,3482);hand(3482,291);hand(3483,291);
            require(Commands.count(291)==0 && vector("state")[3486]==1,"bananas");break;
        case 7:
            at(249,4589);press(4589,false);checkpoint(4589,37482);
            move(254,4640);hand(4640,292);
            require(Commands.count(292)==0 && vector("state")[4640]==0,"kerchief");break;
        case 8:
            at(247,4576);press(4576,true);checkpoint(4576,37888);
            require(vector("state")[4578]==2,"child");
            for(int k=11;k<=16;k++)if(data[6*k]==166){
                Object b=get(story,"items");
                Sweep.method(party,"changeEquipment",b.getClass(),int.class,int.class,int.class).invoke(party,b,0,k,0);
                stock(166,-1);
            }
            press(4578,false);checkpoint(4578,37913);
            stock(166,1);press(4578,false);
            require(Commands.count(166)==0 && Commands.count(265)>0,"sword exchange");break;
        case 9:
            at(49,831);stock(284,1);hand(831,284);
            require(Commands.count(282)==1 && pc(877)==14252,"fishing");
            move(51,877);press(877,false);require(Commands.count(284)==0,"rod returned");break;
        case 10:
            at(47,768);stock(289,1);hand(768,289);
            require(vector("mode")[768]==0 && Commands.count(289)==0,"key");break;
        case 11:
            at(9,189);press(189,false);checkpoint(189,8324);
            press(189,false);checkpoint(189,8329);
            press(189,false);checkpoint(189,8329);break;
        case 12:
            at(108,2078);put(story,"cash",0);
            press(2078,false);checkpoint(2078,23674);
            press(2078,false);require(stat("cash")==30000 && !asked.contains(23680),"funds cap");
            put(story,"cash",29999);press(2078,false);checkpoint(2078,23694);
            require(stat("cash")==59999,"funds");
            put(story,"cash",0);press(2078,false);checkpoint(2078,23710);
            press(2078,false);require(stat("cash")==30000,"allowance exhausted");break;
        case 13:
            at(100,1901);put(story,"cash",601);
            press(1901,false);checkpoint(1901,22193);
            require(stat("cash")==300,"half");
            press(1901,false);checkpoint(2389,24420);require(stat("cash")==200,"secret");break;
        case 14:
            at(100,1893);press(1893,false);move(118,2241);
            question=24295;mode=1;hand(2241,287);
            require(Commands.count(287)==0 && Commands.count(288)==0,"declined jade");break;
        case 15:
            at(29,537);put(story,"cash",49);press(537,false);checkpoint(537,11891);
            require(stat("cash")==49 && pc(538)!=11911,"failed loan");
            put(story,"cash",50);press(537,false);checkpoint(538,11911);
            require(stat("cash")==0,"exact loan");break;
        case 16:
            at(5,129);put(story,"cash",25);press(129,false);
            require(stat("cash")==0 && Commands.count(92)==1,"fruit");
            press(129,false);require(Commands.count(92)==1,"insufficient funds");break;
        }
        NaturalWalk.saveCheck();
    }
    static void gates(int test)throws Exception{
        int[][] checks={{52,898,14688,281,283,282},{100,1914,24930,81,83,82,86},
                        {173,3019,32824,152},{228,4270,36359,195}};
        int[] row=checks[test];
        for(int missing=3;missing<=row.length;missing++){
            at(row[0],row[1]);vector("changed")[row[1]]=row[2];
            for(int j=3;j<row.length;j++){
                int amount=(test==2?36:1)-(j==missing?1:0);
                if(amount>0)stock(row[j],amount);
            }
            Map<Integer,Integer> before=bag();
            press(row[1],false);
            if(missing<row.length){
                require(before.equals(bag()) && pc(row[1])==row[2],"partial cost "+row[missing]+" cursor="+pc(row[1]));
            }else{
                for(int j=3;j<row.length;j++)require(Commands.count(row[j])==0,"not consumed "+row[j]);
                if(test==0)require(Commands.count(286)==1,"medicine");
                if(test==1)require(vector("state")[1914]==0,"ritual");
                if(test==2)require(val("scene")==174,"cave exit");
            }
            NaturalWalk.saveCheck();
        }
    }
    static void additional(int test)throws Exception{
        fast=true;mode=question=0;asked.clear();
        switch(test){
        case 21:case 22:case 23:
            // Ling'er must be present AND the party must have 400 wen.
            at(23,434);
            if(test!=21){
                data[n(party,"COUNT")]=2;data[n(party,"MEMBERS")+1]=1;
            }
            put(story,"cash",test==22?399:400);
            press(434,false);
            require(Commands.count(199)==(test==23?1:0) && stat("cash")==(
                test==21?400:test==22?399:0),"silver pin "+bag()+" cash="+stat("cash"));
            checkpoint(434,test==23?10753:10754);
            press(434,false);
            require(Commands.count(199)==(test==23?1:0),"repeat vendor");break;
        case 24:case 25:
            at(127,2304);put(story,"cash",test==24?499:500);
            press(2304,false);checkpoint(2304,24481);press(2304,false);
            require(stat("cash")== (test==24?499:0),"fortune fee");
            if(test==24){checkpoint(2304,24481);put(story,"cash",500);press(2304,false);}
            checkpoint(2304,24503);press(2304,false);break;
        case 26:case 27:
            at(64,1251);stock(274,1);
            if(test==27){
                Object bag=get(story,"items");
                Sweep.method(party,"changeEquipment",bag.getClass(),int.class,int.class,int.class)
                    .invoke(party,bag,0,16,274);
            }
            press(1251,false);
            require((pc(1251)==16271)==(test==27),"equipped bead");break;
        case 28:case 29:
            at(202,3604);
            if(test==29){data[n(party,"COUNT")]=2;data[n(party,"MEMBERS")+1]=4;}
            press(3604,false);
            require((vector("mode")[3604]==2)==(test==29),"guard party");
            if(test==28){checkpoint(3604,33228);press(3604,false);}
            break;
        case 30:
            at(100,1893);
            for(int ref:new int[]{260,263,264,265,266,271,273,279,284,286,287,288,289,291,292}){
                stock(ref,1);Map<Integer,Integer> before=bag();
                item(ref);
                require(bag().equals(before),"lost item outside quest "+ref);
            }
            break;
        case 31:
            at(247,4576);press(4576,true);press(4578,false);
            require(Commands.count(265)==1 && val("scene")==203 && Commands.count(166)==0,
                    "equipped sword exchange");break;
        case 32:
            at(50,847);put(story,"cash",100);
            press(847,false);require(Commands.count(75)==1 && stat("cash")==0,"rice");
            press(847,false);require(Commands.count(75)==1,"duplicate rice");break;
        case 33:
            at(84,1660);vector("changed")[1660]=18989;
            press(1660,false);require(pc(1659)==19001 && stat("cash")==89900,"paired guards");break;
        case 34:
            at(131,2368);press(2368,false);checkpoint(2368,20368);
            move(131,2368);question=20371;mode=1;press(2368,false);
            require(pc(2368)==20402 && stat("cash")==88000,"second visit");break;
        case 35:
            at(100,1900);put(story,"cash",10);
            press(1900,false);require(stat("cash")==0,"last ten");
            press(1900,false);require(stat("cash")==0,"no debt");break;
        case 36:
            // F2-F4 store scenery items as booleans, the live world uses
            // stacks. Exercise mixed old flags and new direct rewards.
            at(1,14);
            int old=vector("loot")[5];require(old!=0,"legacy table");
            ((boolean[])get(f,"taken"))[5]=true;
            press(14,true);NaturalWalk.saveCheck();
            require(Commands.count(old)==0 && Commands.count(153)==1,"legacy preview");
            Sweep.method(world,"migrate").invoke(world);
            require(Commands.count(old)==1 && Commands.count(153)==1 &&
                vector("state")[5]==0 && vector("state")[14]==0 &&
                !((boolean[])get(f,"taken"))[5],"legacy transfer");
            NaturalWalk.saveCheck();
            require(!place(5,true) && !place(14,true),"migrated item returned");break;
        case 37:
            // A declined storyteller can be restarted, including after
            // quitting the first time and saying No to the second question.
            at(9,189);question=8278;mode=2;press(189,false);checkpoint(189,8270);
            asked.clear();mode=0;press(189,false);checkpoint(189,8324);break;
        }
        NaturalWalk.saveCheck();
    }
    static void openingVisits()throws Exception{
        for(int id:new int[]{62,78,83,84,85,86,87,113,119,128,130,131,132,133,176,177,181,200,201}){
            int scene=1;while(first(scene+1)<=id)scene++;
            at(scene,id);put(story,"part",9);
            Set<Integer> visits=new LinkedHashSet<>();
            try{
                while(pc(id)>0 && visits.add(pc(id))){
                    require(visits.size()<15,"runaway");
                    if(place(id,false))press(id,false);
                    else{
                        require((boolean)Sweep.method(story,"passage",int.class).invoke(story,id),"passage "+pc(id));
                        complete();
                    }
                    NaturalWalk.saveCheck();
                    require(stat("part")==9 && stat("cash")==90000,"changed checkpoint");
                }
                System.out.println("PASS opening "+id+" "+visits);
            }catch(Throwable e){
                System.out.println("FAIL opening "+id+" "+visits+" "+e+NaturalWalk.location());failed++;
            }
        }
    }
    static void sequences()throws Exception{
        openingVisits();
        for(int j=0;j<38;j++){
            try{
                if(j<17)storyChain(j);else if(j<21)gates(j-17);else additional(j);
                System.out.println("PASS sequence "+j);
            }catch(Throwable e){
                System.out.println("FAIL sequence "+j+" "+e+NaturalWalk.location()+debug());
                if(++failed<=2)e.printStackTrace();
            }
        }
    }
    static void revisit(List<String> lines)throws Exception{
        int visits=0,checked=0;
        fast=true;question=mode=0;
        for(String line:lines){
            if(!line.startsWith("R "))continue;
            String[] row=line.split(" ");
            int id=Integer.parseInt(row[1]),s=Integer.parseInt(row[2]),entry=Integer.parseInt(row[3]);
            int expected=Integer.parseInt(row[4]);
            try{
                reset(s,id>0?id:first(s));asked.clear();
                if(id>0){
                    vector("changed")[id]=entry;vector("state")[id]=1;
                    start.invoke(world,id);
                }else{
                    vector("world")[3*s+1]=entry+1;
                    begin.invoke(story,0,entry,0);put(world,"owner",id);
                }
                complete();
                if(expected>=0){
                    int next=id>0?pc(id):vector("world")[3*s+1]-1;
                    require(next==expected,"return "+next);
                    checked++;
                }
                System.out.println("PASS revisit "+line);visits++;
            }catch(Throwable e){
                System.out.println("FAIL revisit "+line+" "+e+NaturalWalk.location()+debug());
                if(++failed<=2)e.printStackTrace();
            }
        }
        require(visits>1000,"missing cursors");
        System.out.println("Revisits="+visits+" dialogue returns="+checked);
    }
    static void run()throws Exception{
        audit=true;fast=true;
        select=Sweep.method(world,"select",boolean.class,int.class,int.class,boolean.class);
        nearby=Sweep.method(f,"nearby",int.class,int.class,int.class,int.class,boolean.class);
        pickup=Sweep.method(f,"pickup",int.class);
        List<String> lines=Files.readAllLines(Path.of(System.getenv("PB_SIDE_FILE")));
        String only=System.getenv("PB_SIDE_ONLY");
        for(String line:lines){
            String[] row=line.split(" ");
            if(row[0].equals("Q"))dest.put(Integer.parseInt(row[1]),Integer.parseInt(row[2]));
            if(!row[0].equals("P"))continue;
            if(only!=null)continue;
            try{item(row);}
            catch(Throwable e){
                System.out.println("FAIL pickup "+line+" "+e+NaturalWalk.location()+debug());
                if(++failed<=2)e.printStackTrace();
                if(failed>40)throw e;
            }
        }
        if(only==null || only.equals("choices")){branches();sequences();}
        if(only==null || only.equals("revisit"))revisit(lines);
        System.out.println("Side sites="+sites+" rows="+rows+" keys="+keys+" saves="+NaturalWalk.saves+" errors="+failed);
        require(failed==0 && (sites==708 && rows==1183 || "choices".equals(only) || "revisit".equals(only)) && dest.size()==26,"side diagnostics");
    }
}
