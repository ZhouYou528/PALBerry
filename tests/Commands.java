import java.lang.reflect.*;
import java.util.*;

/** Behavioral fixtures for the 0.3.0 gap list, against the actual phone JAR.
 * No original dialogue, imagery, binaries or script sequences are fixtures. */
final class Commands extends VmPlayback {
    static final String GAP="07 0a 12 17 18 19 1a 1b 1c 1d 21 22 23 26 27 28 29 2a 2b 2c 2d 2e 2f 30 31 33 34 35 36 37 38 39 3a 3f 41 42 44 45 47 4a 4b 4c 4d 4e 4f 50 51 52 53 54 55 56 57 59 5a 5b 5c 5d 5e 5f 60 61 62 63 64 65 66 67 68 69 6a 6b 6d 71 73 74 75 76 77 78 79 7a 7b 7c 7d 7e 7f 80 81 82 84 86 88 89 8a 8b 8c 8d 8e 90 91 92 93 96 97 98 99 9b 9c 9e 9f a0 a1 a3 a4 a5 a6";
    static final Set<Integer> seen=new TreeSet<>();
    static Object main,party,battle,ui,effects;
    static int[] data;
    static int last;
    static void ok(boolean condition){
        if(!condition)throw new AssertionError("command 0x"+Integer.toHexString(last));
        seen.add(last);
    }
    static void put(Object o,String name,Object value)throws Exception{
        var field=o.getClass().getDeclaredField(name);field.setAccessible(true);field.set(o,value);
    }
    static int n(Object o,String name)throws Exception{return (int)get(o,name);}
    static int[] array(Object o,String name)throws Exception{return (int[])get(o,name);}
    static int index(String name)throws Exception{return n(party,name);}
    static int count(int id)throws Exception{
        Object bag=get(story,"items");
        return (int)Sweep.method(bag,"count",int.class).invoke(bag,id);
    }
    static void reset()throws Exception{
        Sweep.method(story,"reset").invoke(story);
        enter.invoke(play(),1,1344,288,0);
        data=array(party,"data");
    }
    static void load(int actor,int op,int a,int b,int c)throws Exception{
        last=op;emit(1000,op,a,b,c);emit(1001,0);
        Sweep.method(main,"start",int.class,int.class,boolean.class).invoke(main,1000,actor,false);
        if((int)Sweep.method(main,"step").invoke(main)!=op)throw new AssertionError("decode");
    }
    static void role(int op,int a,int b,int c)throws Exception{
        load(0,op,a,b,c);
        Sweep.method(party,"apply",story.getClass(),main.getClass(),int.class).invoke(party,story,main,op);
    }
    static void roles()throws Exception{
        reset();int xp=index("EXTRA"),p=index("POISON"),t=index("STATUS"),magic=index("MAGIC");
        role(0x75,1,2,3);ok(data[index("COUNT")]==3 && data[index("MEMBERS")+2]==2);
        role(0x65,0,208,0);ok(stat("hero")==208 && data[12]==208);
        role(0x98,3,4,0);ok(data[index("FOLLOW")+1]==4);
        array(party,"trailX")[4]=0;role(0xa1,0,0,0);ok(array(party,"trailX")[4]==val("x"));
        int initial=data[102];role(0x19,17,-3,1);ok(data[102]==initial-3);
        role(0x1a,17,50,0);ok(data[102]==50);
        role(0x30,17,-20,0);ok(data[xp+102]==-10);
        role(0x31,99,0,0);ok(data[xp+6]==99);
        role(0x1b,0,-30,0);ok(data[54]==data[42]-30);
        role(0x1c,0,-7,0);ok(data[60]==data[48]-7);
        role(0x1d,0,4,0);ok(data[54]==data[42]-26 && data[60]==data[48]-3);
        int hp=data[54];role(0x5a,0,0,0);ok(data[54]==hp/2);
        role(0x74,1122,0,0);ok(n(main,"pc")==1122);
        role(0x5f,0,0,0);ok(data[54]==0);
        role(0x22,0,5,0);ok(data[54]==data[42]/2);
        role(0x2d,3,5,0);ok(data[t+3]==5);role(0x2f,3,0,0);ok(data[t+3]==0);
        role(0x2d,2,2,0);role(0x2d,2,7,0);ok(data[t+2]==2);
        role(0x2d,6,2,0);role(0x2d,6,7,0);role(0x2d,6,1,0);ok(data[t+6]==7);
        role(0x2d,4,3,0);ok(data[t+4]==0);
        data[54]=0;
        role(0x2d,4,3,0);role(0x2d,5,5,0);ok(data[t+4]==3 && data[t+5]==5);
        data[t+8]=1001;role(0x2f,8,0,0);ok(data[t+8]==0);
        data[t+6]=998;data[t+8]=999;
        role(0x22,0,5,0);ok(data[t+4]==0 && data[t+6]==0 && data[t+8]==999);
        for(int i=0;i<8;i++)data[132+450*i]=0;
        role(0x29,0,553,0);ok(data[p]==553);
        role(0x5d,551,1123,0);ok(n(main,"pc")==1123);
        role(0x2b,0,553,0);ok(data[p]==0);
        role(0x61,1124,0,0);ok(n(main,"pc")==1124);
        data[p]=553;role(0x2c,0,1,0);ok(data[p]==0);
        role(0x45,37,0,0);ok(data[index("BGM")]==37);
        role(0x4a,7,0,0);ok(data[index("FIELD")]==7);
        role(0x62,2,0,0);ok(data[index("CHASE")]==0 && data[index("TIME")]==2);
        role(0x63,1,0,0);ok(data[index("CHASE")]==3);
        Sweep.method(story,"heartbeat").invoke(story);ok(data[index("CHASE")]==1);
        role(0x79,data[20],1125,0);ok(n(main,"pc")==1125);
        role(0x86,555,1,1126);ok(n(main,"pc")==1126);
        role(0x55,370,1,0);ok(known(370));role(0x56,370,1,0);ok(!known(370));
        int mp=data[60];role(0x57,370,0,0);ok(data[60]==0 && data[magic+75]==mp*8);
        put(story,"cash",5800);role(0x88,370,0,0);ok(stat("cash")==800 && data[magic+75]==2000);
        role(0x8a,0,0,0);ok(data[index("AUTO")]==1);
        int level=data[36];role(0x8d,1,0,0);ok(data[36]==level+1);
        data[index("COLLECT")]=1;role(0x34,1127,0,0);ok(count(100)==1 && data[index("COLLECT")]==0);
        Object items=get(story,"items");
        Sweep.method(items,"change",int.class,int.class).invoke(items,197,1);
        role(0x18,11,197,0);ok(data[66]==197 && count(197)==0);
        role(0x17,11,19,-7);ok(data[450+114]==-7);
        role(0x23,0,1,0);ok(data[66]==0 && count(197)==1 && data[450+114]==0);
    }
    static boolean known(int id){
        for(int i=32;i<64;i++)if(data[i*6]==id)return true;
        return false;
    }
    static void combat(int actor,int op,int a,int b,int c)throws Exception{
        load(actor,op,a,b,c);
        Sweep.method(battle,"apply",main.getClass(),int.class).invoke(battle,main,op);
    }
    static void foes()throws Exception{
        reset();combat(0,7,0,1140,1141);
        int[] hp=array(battle,"hp"),id=array(battle,"id"),poison=array(battle,"poison");
        ok(id[0]==398 && id[1]==398 && hp[0]==28);
        combat(0,0x21,1,2,0);ok(hp[0]==26 && hp[1]==26);
        combat(0,0x28,0,553,0);ok(poison[0]==553);
        combat(0,0x5e,551,1142,0);ok(n(main,"pc")==1142);
        Sweep.method(battle,"poisons").invoke(battle);ok(hp[0]==6);
        combat(0,0x2a,0,553,0);ok(poison[0]==0);
        combat(0,0x2e,3,2,1143);ok(array(battle,"status")[3]==2 || n(main,"pc")==1143);
        combat(0,0x33,1144,0,0);ok(data[index("COLLECT")]==1);
        data[54]-=10;combat(0,0x39,3,0,0);ok(hp[0]==3 && data[54]==data[42]-7);
        combat(1,0x64,50,1145,0);ok(n(main,"pc")==1145);
        combat(1,0x5b,5,0,0);ok(hp[1]==21);
        combat(1,0x67,344,0,0);ok(array(battle,"magic")[1]==344 && array(battle,"rate")[1]==10);
        put(battle,"enemyTurn",true);combat(1,0x68,1146,0,0);ok(n(main,"pc")==1146);
        combat(1,0x91,1147,0,0);ok(n(main,"pc")==1147);
        array(battle,"stock")[0]=10;combat(0,0x6a,10,0,0);ok(stat("cash")==5);
        combat(0,0x6b,-3,0,0);ok(n(battle,"blow")==-3);
        combat(0,0x92,2,0,0);ok(n(battle,"casting")==2);
        combat(0,0x60,0,0,0);ok(hp[0]==0);
        combat(1,0x9c,1,0,0);ok(hp[0]==11 && hp[1]==11);
        combat(1,0x9e,433,1,1148);ok(n(main,"pc")==1148 && id[2]==0);
        put(battle,"slots",3);
        combat(1,0x9e,433,1,1148);ok(id[2]==433 && hp[2]==390);
        int[] status=array(battle,"status");
        status[19]=1;combat(2,0x9f,470,0,0);ok(id[2]==433);
        status[19]=0;status[21]=3;poison[32]=553;
        int cursor=array(battle,"readyAt")[2];
        combat(2,0x9f,470,0,0);ok(id[2]==470 && hp[2]==390 &&
            status[21]==3 && poison[32]==553 && array(battle,"readyAt")[2]==cursor);
        // Spell 24 has signed power -999, a visual/scripted effect.
        // A direct damage spell must still decrease the target's HP.
        combat(0,0x42,24,0,0);ok(hp[0]==11);
        combat(0,0x42,373,12,0);ok(hp[0]<11);
        combat(1,0x66,344,10,0);ok(hp[1]<11);
        combat(0,0x5c,4,0,0);ok(n(battle,"hidden")==4);
        combat(0,0x3a,1150,0,0);ok(n(battle,"result")==2);
        combat(0,0x89,0,0,0);ok(n(battle,"result")==0);
        combat(0,0x69,0,0,0);ok(n(battle,"result")==1 && hp[2]==0);
    }

    static void runOne(int op,int a,int b,int c)throws Exception{
        last=op;emit(1000,op,a,b,c);emit(1001,0);emit(1130,0);
        begin.invoke(story,1,1000,0);finish(0);
        require(!prop("note").toString().contains("stopped"),"failed op "+Integer.toHexString(op));
    }
    static void fieldOps()throws Exception{
        reset();int[] x=vector("nx"),y=vector("ny"),world=vector("world");
        runOne(0x12,1,-64,16);ok(x[1]==1280 && y[1]==304);
        runOne(0x4c,8,4,1);ok(x[1]==1288 && y[1]==300);
        runOne(0x7c,41,18,0);ok(x[1]==1312 && y[1]==288);
        runOne(0x82,42,17,1);ok(x[1]==1360 && y[1]==280);
        runOne(0x7d,65535,-16,8);ok(x[1]==1344 && y[1]==288);
        runOne(0x7e,1,-1,0);ok(vector("layer")[1]==-1);
        runOne(0x4b,0,0,0);ok(vector("vanish")[1]==-15);
        vector("state")[1]=1;
        runOne(0x52,2,0,0);ok(vector("state")[1]==-1 && vector("vanish")[1]==2);
        for(int j=0;j<2;j++)Sweep.method(story,"heartbeat").invoke(story);
        ok(vector("state")[1]==1 && vector("vanish")[1]==0);
        runOne(0x81,200,1,1130);ok(!(boolean)get(story,"success"));
        runOne(0x84,200,1,1130);ok(!(boolean)get(story,"success"));
        runOne(0x38,1130,0,0);ok(!(boolean)get(story,"success"));
        runOne(0x41,0,0,0);ok(!(boolean)get(story,"success"));
        runOne(0x78,0,0,0);ok((boolean)get(story,"success") && val("x")==1344);
        runOne(0x6d,2,1130,1130);ok(world[7]==1131 && world[8]==1131);
        runOne(0x90,435,1130,0);ok((int)Sweep.method(prop("files"),"property",int.class,int.class).invoke(prop("files"),435,2)==1130);
        runOne(0x7a,41,17,0);ok(val("x")==1312 && val("y")==272);
        runOne(0x7b,42,18,0);ok(val("x")==1344 && val("y")==288);
        runOne(0x3f,41,17,0);ok(x[1]==1312 && y[1]==272 && val("x")==1312);
        runOne(0x44,42,18,0);ok(x[1]==1344 && y[1]==288 && val("x")==1344);
        runOne(0x97,41,17,0);ok(x[1]==1312 && y[1]==272 && val("y")==272);
        last=0x7f;emit(1000,0x7f,1,-2,4);emit(1001,0);
        begin.invoke(story,1,1000,0);
        for(int j=1;j<=4;j++){
            tick.invoke(story,clock+=55);
            ok(n(effects,"cameraX")==j && n(effects,"cameraY")==-2*j);
        }
        finish(0);ok(n(effects,"cameraX")==0 && n(effects,"cameraY")==0);
        runOne(0x59,2,0,0);ok(val("scene")==2 && n(effects,"cameraX")==0);
        runOne(0x99,65535,164,0);ok(n(prop("map"),"id")==164 && world[6]==165);
    }
    static void effect(int op,int a,int b,int c)throws Exception{
        load(0,op,a,b,c);
        Sweep.method(effects,"execute",int.class,main.getClass(),boolean.class,long.class).invoke(effects,op,main,false,clock);
        Method update=Sweep.method(effects,"update",long.class,boolean.class);
        int ticks=0;
        while(n(effects,"mode")!=0){
            if(++ticks>220)throw new AssertionError("runaway effect");
            clock=Math.max(clock,(long)get(effects,"deadline"));update.invoke(effects,clock,false);
            if(ticks==1 || ticks%50==0)render();
        }
    }
    static void pictures()throws Exception{
        reset();effect(0x35,3,4,0);ok(n(effects,"amplitude")==4);
        effect(0x36,0,0,0);ok(n(effects,"rng")==0);
        effect(0x37,0,2,16);ok(n(effects,"frame")==3 && ((byte[])get(effects,"picture")).length==64000);
        // The headless harness enters the script engine without the
        // display's normal foreground callback.
        Object music=get(play(),"music");
        Method request=Sweep.method(music,"request",int.class,boolean.class);
        request.invoke(music,0,false);
        Object sounds=get(music,"sounds");
        effect(0x47,98,0,0);
        ok(n(sounds,"requested")==0);
        request.invoke(music,0,true);
        effect(0x47,98,0,0);
        if(Boolean.getBoolean("pb.voc")){
            for(int j=0;j<100 && !Boolean.getBoolean("pb.wav");j++)Thread.sleep(10);
            ok(Boolean.getBoolean("pb.wav"));
            Method clip=Sweep.method(sounds,"clip",int.class);
            byte[] first=(byte[])clip.invoke(sounds,98);
            ok(first.length>44 && (first.length>16384 || first==clip.invoke(sounds,98)));
        }else ok(!Boolean.getBoolean("pb.wav"));
        effect(0x4f,1,0,0);ok(n(effects,"ink")==0x960000);
        effect(0x50,0,0,0);ok(n(effects,"opacity")==8);
        put(story,"blackout",false);
        for(int op:new int[]{0x51,0x73,0x9b,0x93}){
            effect(op,1,0,0);ok(n(effects,"opacity")==0 && n(effects,"frame")>=3);
        }
        effect(0x8c,5,4,0);ok(n(effects,"opacity")==8 && n(effects,"duration")==8);
        effect(0x54,0,0,0);ok(data[index("NIGHT")]==1);
        effect(0x80,0,0,0);ok(data[index("NIGHT")]==0);
        effect(0x54,0,0,0);effect(0x53,0,0,0);ok(data[index("NIGHT")]==0);
        effect(0x8b,5,0,0);ok(data[index("PALETTE")]==5);effect(0x8b,0,0,0);
        effect(0x71,5,-1,0);render();ok(n(effects,"wave")==5);effect(0x71,0,0,0);
        effect(0xa3,7,49,0);ok(val("fieldMusic")==49);
        effect(0x77,0,0,0);ok(val("fieldMusic")==0);
        effect(0x76,71,2,0);ok(((byte[])get(effects,"picture")).length==64000);
        Object wave=get(effects,"waveFrame");
        effect(0xa6,0,0,0);ok(wave!=null && get(effects,"backup")==wave && get(effects,"waveFrame")==null);
        effect(0x8e,0,0,0);render();ok((boolean)get(effects,"restored"));
        effect(0xa4,68,0,15);ok(n(effects,"frame")==50);
        effect(0x96,0,0,0);ok(n(effects,"frame")==200);
        effect(0xa5,70,635,7);ok(n(effects,"sprite")==635);render();
    }
    static void input(char key)throws Exception{
        Sweep.method(story,"key",int.class).invoke(story,(int)key);
    }
    static void modal(int op,int a,int b,int c)throws Exception{
        last=op;emit(1000,op,a,b,c);emit(1001,0);
        begin.invoke(story,1,1000,0);advance.invoke(story,true);tick.invoke(story,++clock);
        if(op==7)arriveBattle();
    }
    static void actions()throws Exception{
        reset();emit(1130,0x1e,2);emit(1131,0);
        modal(0x0a,1130,0,0);render();input('X');finish(0);ok(stat("cash")==2);
        modal(0x4d,0,0,0);render();ok(n(ui,"mode")==0x4d);input(' ');finish(0);
        modal(7,0,0,1130);render();input('X');finish(0);ok(stat("cash")==4);
        modal(7,0,0,0);input('X');ok(n(ui,"mode")==7);
        for(int j=0;j<45 && n(ui,"mode")!=0;j++){input(' ');HarborTest.resolve();}
        finish(0);ok(stat("cash")==6);
        enter.invoke(play(),12,896,576,1);put(story,"cash",500);
        Sweep.method(play(),"use").invoke(play());
        last=0x26;
        for(int j=0;j<25 && n(ui,"mode")==0;j++){
            if(prop("talk")!=null)input(' ');
            tick.invoke(story,clock+=200);
        }
        ok(n(ui,"mode")==0x26 && n(ui,"count")==6);render();input(' ');
        ok(stat("cash")==300 && count(167)==1);input('X');finish(0);
        vector("state")[5000]=-3;vector("layer")[5000]=7;vector("vanish")[5000]=30;
        vector("changed")[5000]=-1;data[54]=45;vector("world")[4]=1131;
        Sweep.method(play(),"checkpoint").invoke(play());put(play(),"slot",4);
        modal(0x27,0,0,0);render();input(' ');ok(count(167)==0 && stat("cash")==400);
        input('X');finish(0);
        modal(0x4e,0,0,0);ok(val("action")==3 && prop("loading")!=null);
        Sweep.method(play(),"change").invoke(play());
        ok(count(167)==1 && stat("cash")==300 && data[54]==45 && vector("world")[4]==1131 &&
           vector("state")[5000]==-3 && vector("changed")[5000]==-1 && vector("layer")[5000]==7 && vector("vanish")[5000]==30);
        modal(0xa0,0,0,0);ok(val("action")==6 && stat("pc")==0);
    }
    static void positioning()throws Exception{
        for(int op:new int[]{0x3f,0x44,0x97}){
            reset();
            vector("nx")[1]=val("x")+10;vector("ny")[1]=val("y")+6;
            int[] x=array(party,"trailX"),y=array(party,"trailY");
            x[0]-=16;y[0]+=8;
            emit(1000,op,39,15,0);emit(1001,9,1);emit(1002,0);
            begin.invoke(story,1,1000,0);
            int samples=0;
            do{
                tick.invoke(story,clock+=60);samples++;
                require(stat("pose")==0 && val("dir")==0,"walking aboard "+op);
                require(vector("nx")[1]-val("x")==10 && vector("ny")[1]-val("y")==6,"passenger drift");
                require(val("x")-x[0]==16 && y[0]-val("y")==8,"companion drift");
            }while(stat("pc")==1000 && samples<80);
            require(samples>2 && val("x")==1248 && val("y")==240,"boat destination");
            finish(0);
        }
        for(int mode=0;mode<3;mode++){
            reset();emit(1000,mode==2?0x6e:0x46,mode==2?-32:41,mode==2?-16:17,0);
            emit(1001,9,1);emit(1002,0);begin.invoke(story,1,1000,0);
            int x=val("x"),y=val("y");
            tick.invoke(story,clock+=55);
            require(val("x")==x-4 && val("y")==y-2,"instant event placement");
            if(mode==1)advance.invoke(story,true);
            finish(0);
            require(val("x")==1312 && val("y")==272,"changed event destination");
        }
        System.out.println("PASS passenger offsets at 3 speeds, smooth local placement and skip");
    }
    static void exercise()throws Exception{
        main=get(story,"main");ui=get(story,"ui");effects=get(story,"effects");
        party=get(story,"party");battle=get(story,"battle");
        positioning();roles();foes();
        fieldOps();pictures();actions();
        var missing=new TreeSet<Integer>();
        for(String s:GAP.split(" "))missing.add(Integer.parseInt(s,16));
        if(missing.size()!=117)throw new AssertionError("gap list");
        missing.removeAll(seen);
        if(!missing.isEmpty())throw new AssertionError("untested "+missing);
        System.out.println("PASS 117 command fixtures incl. reserved 0x78, merchant, battle and F4 reload");
    }
}
