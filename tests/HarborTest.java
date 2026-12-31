import java.lang.reflect.Method;
import java.util.*;

/** Walk the release JAR from the inn save to the pier using real door cells.
 * The private resource ZIP is the only source of maps, events and dialogue. */
class HarborTest extends VmPlayback {
    static Method keyDown,update,door,occupied,blocked;
    static Object map;
    static void init()throws Exception{
        keyDown=Sweep.method(play(),"key",int.class,boolean.class);
        update=Sweep.method(play(),"tick",long.class);
        door=Sweep.method(f,"door",int.class,int.class,int.class,int.class,int.class);
        occupied=Sweep.method(f,"occupied",int.class,int.class,int.class);
        map=get(prop("map"),"data");
        blocked=Sweep.method(map,"blocked",int.class,int.class);
    }
    static void send(char c)throws Exception{keyDown.invoke(play(),(int)c,false);}
    static void pump()throws Exception{
        for(int j=0;j<120 && stat("pc")==0 && prop("talk")==null;j++){
            update.invoke(play(),clock+=75);
            if(val("phase")==0 && val("fade")==0 && val("climb")==0){
                update.invoke(play(),clock+=75);break;
            }
        }
    }
    static String path(int id)throws Exception{
        map=get(prop("map"),"data");
        int start=val("x")*2048+val("y"),scene=val("scene");
        int tx=vector("nx")[id],ty=vector("ny")[id],range=Math.max(32,(vector("mode")[id]-4)*32),portal=vector("portal")[id];
        HashMap<Integer,String> seen=new HashMap<>();
        ArrayDeque<Integer> q=new ArrayDeque<>();q.add(start);seen.put(start,"");
        while(!q.isEmpty()){
            int pos=q.remove(),x=pos/2048,y=pos%2048;
            String path=seen.get(pos);
            if(portal==0 && Math.abs(tx-x)+2*Math.abs(ty-y)<=range)return path;
            for(int d=0;d<4;d++){
                int xx=x+(d<2?-16:16),yy=y+(d==0||d==3?8:-8);
                if(xx<0||yy<0||xx>=2048||yy>=2048)continue;
                int e=(int)door.invoke(f,scene,x,y,xx,yy);
                if(e!=0){
                    if(e==id)return path+"SAWD".charAt(d);
                    continue;
                }
                int a=xx*2048+yy;
                if(seen.containsKey(a) || (boolean)blocked.invoke(map,xx,yy) ||
                    (boolean)occupied.invoke(f,scene,xx,yy))continue;
                q.add(a);seen.put(a,path+"SAWD".charAt(d));
            }
        }
        throw new AssertionError("no path "+id+" from "+scene+" "+val("x")+","+val("y")+" to "+tx+","+ty+" visited "+seen.size());
    }
    static void walk(int id)throws Exception{
        int scene=val("scene"),portal=vector("portal")[id];
        for(int attempt=0;attempt<4;attempt++){
            String path=path(id);
            for(int j=0;j<path.length();j++){
                if(CampaignTest.natural){
                    NaturalWalk.scenes.add(scene);
                    NaturalWalk.press(path.charAt(j));
                }else{send(path.charAt(j));pump();}
                if(stat("pc")!=0 || val("scene")!=scene)break;
            }
            if(stat("pc")!=0 || val("scene")==portal)return;
            if(portal==0 && path(id).length()==0){send(' ');return;}
        }
        throw new AssertionError("stuck "+id+" scene="+val("scene")+" "+val("x")+","+val("y"));
    }
    static void reload(int part)throws Exception{
        int x=val("x"),y=val("y"),scene=val("scene");
        Commands.put(play(),"slot",1);
        send('L');send('W');send(' ');require(prop("loading")!=null && val("slot")==4,"auto load");pump();
        require(val("panel")==0 && val("scene")==scene && val("x")==x && val("y")==y &&
            stat("part")==part && stat("pc")==0 && prop("loading")==null,"restore "+part+" "+prop("note"));
    }
    // The ordinary playback driver used to advance every page instantly. A
    // reader holding each page for several seconds must see a stationary speaker.
    static void readSlowly(int part)throws Exception{
        int actor=part==12?84:60,tx=-1,ty=-1,pages=0;
        Method deadline=Sweep.method(play(),"nextTick",long.class);
        long last=clock;
        for(int pass=0;stat("pc")!=0;pass++){
            require(pass<400,"locked after dialogue "+part);
            if(prop("talk")!=null){
                if(pages==0){tx=vector("nx")[actor];ty=vector("ny")[actor];}
                pages++;
                require((long)deadline.invoke(play(),clock)==Long.MAX_VALUE,"polling during dialogue");
                for(int i=0;i<5;i++){
                    update.invoke(play(),clock+=1000);
                    require(vector("nx")[actor]==tx && vector("ny")[actor]==ty &&
                        vector("state")[actor]>0,"speaker left while reading "+part+" page "+pages+" dx="+(vector("nx")[actor]-tx)+" dy="+(vector("ny")[actor]-ty)+" state="+vector("state")[actor]);
                    if(part==15)require(((int[])prop("face"))[actor]==((val("dir")+2)&3)
                        && ((int[])prop("autoStep"))[actor]==0,"speaker facing");
                }
                if(pages==1){render();send('T');require(prop("talk")!=null && prop("advice")==null,"T over dialogue");}
                last=clock;send(' ');
                if(prop("talk")!=null)continue;
            }
            long at=(long)deadline.invoke(play(),clock);
            require(at!=Long.MAX_VALUE && at>0,"needs another key");
            clock=Math.max(clock,at);
            int before=stat("budget");
            update.invoke(play(),clock);
            require(before-stat("budget")<=64,"unbounded exit");
        }
        require(pages>=2 && clock-last<250,"waited "+(clock-last)+" ms for "+actor);
        Object departure=prop("departure");
        require((int)get(departure,"actor")==actor && (int)get(departure,"count")>2,
            "missing departure "+actor);
        if(part==15)require(vector("state")[60]==0 && vector("state")[25]==2,"leader state");
        render();
        System.out.println("PASS slow reader "+part+" pages="+pages+" delay_ms="+(clock-last)+
            " exit frames="+get(departure,"count"));
    }
    static void control(int part)throws Exception{
        int beforeX=val("x"),beforeY=val("y");
        Object exit=prop("departure");
        int id=part==12?84:60;
        send('T');
        require(prop("advice")!=null && prop("advice").toString().contains(part==12?"洪大夫":"張四"),"task details");
        render();
        if(System.getenv("PB_PRIVATE_FRAMES")!=null){
            ((javax.microedition.lcdui.game.GameCanvas)bench).flushGraphics();snap("tip"+part);
        }
        send('T');require(prop("advice")==null,"T dismissal");
        send('T');
        String nextSteps=path(part==12?95:45);
        require(nextSteps.length()>0,"no walking route");
        send(nextSteps.charAt(0));
        require(prop("advice")==null && (beforeX!=val("x") || beforeY!=val("y")) &&
            stat("pc")==0 && val("phase")>0,"movement after last space");
        pump();
        require((int)get(exit,"actor")==id && (int)get(exit,"index")>0,"no independent walking");
        render();
        // Reload the just-written slot during the exit. Player position should
        // return to the checkpoint without re-running the event or its reward.
        Commands.put(play(),"slot",1);
        send('L');send('W');send(' ');pump();
        require(stat("pc")==0 && stat("part")==part && beforeX==val("x") && beforeY==val("y")
            && (int)get(exit,"actor")==0 && Commands.count(279)==(part==15?1:0),"reload during exit");
        send('T');long until=(long)prop("adviceUntil");
        update.invoke(play(),until-1);require(prop("advice")!=null,"early dismissal");
        update.invoke(play(),until);require(prop("advice")==null,"late dismissal");
        System.out.println("PASS instant walk, task hint, auto reload during departure "+part);
    }
    static List<String> route(int speed)throws Exception{
        init();List<String> result=new ArrayList<>();
        int[][] moves={{19,45,96,125},{124},{116},{95,50,36},{37},{33,45},{45,96,124}};
        reload(9);
        for(int n=0;n<moves.length;n++){
            int part=10+n;
            for(int id:moves[n]){
                walk(id);
                if(stat("pc")!=0)break;
            }
            require(stat("pc")!=0,"event "+part+" missing "+stat("trigger"));
            boolean slow=speed==0 && (part==12 || part==15);
            if(slow)readSlowly(part);else finish(speed);
            require(stat("part")==part,"checkpoint "+part+" got "+stat("part")+" error "+prop("note"));
            require(stat("cash")==550 && Commands.count(279)==(part>=15?1:0),"payment "+part);
            if(part==12)require(vector("world")[13]==5360 && vector("state")[36]==2,"entry not consumed");
            if(part==13)require(vector("state")[36]==0,"doctor returned");
            result.add(part+":"+stat("trigger")+":"+stat("cash")+":"+val("fieldMusic")+":"+
                Arrays.hashCode(vector("changed"))+":"+Arrays.hashCode(vector("world"))+":"+Arrays.hashCode(vector("state")));
            if(slow)control(part);
            else if(speed!=2)reload(part);
            if(speed==0)render();
        }
        require(vector("state")[124]==0 && vector("state")[118]==2 && vector("changed")[117]==5925,"boat");
        System.out.println("PASS harbor "+speed+" walked 9-16, one reward, no replay");
        return result;
    }
    static void fightTick()throws Exception{
        long due=(long)next.invoke(story,clock);
        require(due!=Long.MAX_VALUE,"clock stuck in encounter");
        tick.invoke(story,clock=Math.max(clock+1,due));
    }
    static void resolve()throws Exception{
        Object rules=get(get(story,"battle"),"rules"),film=get(rules,"film");
        for(int j=0;Commands.n(film,"action")!=0 || (boolean)get(rules,"pending");j++){
            require(j<5000,"turn did not resolve");fightTick();
        }
    }
    static javax.microedition.lcdui.Image lcd()throws Exception{
        var canvas=javax.microedition.lcdui.game.GameCanvas.class;
        var image=Arrays.stream(canvas.getDeclaredFields())
            .filter(field->field.getType()==javax.microedition.lcdui.Image.class).findFirst().orElseThrow();
        image.setAccessible(true);
        return (javax.microedition.lcdui.Image)image.get(bench);
    }
    static long light(javax.microedition.lcdui.Image frame,int[] scan){
        long sum=0;
        for(int y=0;y<480;y++){
            frame.getRGB(scan,0,640,0,y,640,1);
            for(int c:scan)sum+=(c&255)+((c>>>8)&255)+((c>>>16)&255);
        }
        return sum;
    }
    static void visualReturn(int trial)throws Exception{
        Object ui=get(story,"ui"),terrain=prop("terrain");
        Method present=Sweep.method(bench,"presentPlay"),wake=Sweep.method(play(),"nextTick",long.class);
        present.invoke(bench);
        if(trial==0){send('X');resolve();}
        else if(trial==2){
            Commands.array(get(story,"party"),"data")[54]=0;
            send(' ');resolve();if(Commands.n(ui,"mode")==7)send(' ');
        }else{
            for(int turn=0;turn<60 && Commands.n(ui,"mode")==7;turn++){
                if(Commands.n(ui,"action")=='V'){
                    present.invoke(bench);
                    if(trial==3)break;
                }
                send(' ');resolve();
            }
        }
        require(Commands.n(ui,"mode")== (trial==3?7:0),"unexpected result "+trial);
        var frame=lcd();
        int[] scan=new int[640];
        long previous=light(frame,scan);
        int x=val("x"),y=val("y");
        for(int step=1;step<=16;step++){
            if(step>1){
                send(' ');send('X');send('D');
                long due=(long)wake.invoke(play(),clock);
                require(due>clock && !(boolean)update.invoke(play(),due-1),"early return step "+step);
                clock=due;
            }else clock+=4000;
            require((boolean)update.invoke(play(),clock),"missed return redraw "+step);
            require(val("returnFade")==step%16 && Commands.n(ui,"mode")==0,"exit "+trial+" phase "+step);
            present.invoke(bench);
            long level=light(frame,scan);
            require(step<=8?level<previous:level>previous,"exit flash "+trial+"/"+step+" "+previous+" -> "+level);
            require((step==8)==(level==0),"exit blackout "+step);
            if(step==3 || step==16){
                present.invoke(bench);
                require(light(frame,scan)==level,"double dim or stale field");
            }
            require(prop("terrain")==terrain && val("phase")==0 && val("x")==x && val("y")==y,"exit input or surface");
            previous=level;
        }
        System.out.println("PASS 16 exit frames "+new String[]{"escape","victory","defeat","timed reward"}[trial]+", one blackout, stable redraw");
    }
    static void visualEntry()throws Exception{
        Object battle=get(story,"battle"),rules=get(battle,"rules"),film=get(rules,"film");
        Object terrain=prop("terrain"),ui=get(story,"ui");
        // Read the live emulator back buffer. A second image and two full
        // RGB arrays would measure the test harness instead of the game.
        var frame=lcd();
        var graphics=screen;
        int[] scan=new int[640];
        long previous=Long.MAX_VALUE;
        for(int phase=1;phase<=16;phase++){
            require(stat("battleFade")==phase%16,"entry phase "+phase);
            require((boolean)get(battle,"running")==(phase>8),"premature battle");
            if(phase<16){
                send(' ');send('X');send('R');
                require(!(boolean)get(rules,"pending") && !(boolean)get(ui,"repeat"),"input leaked into combat");
                require(Commands.n(film,"clock")==0,"premature animation");
            }
            require(Commands.n(film,"cueSerial")==0,"entry sound at phase "+phase);
            paint.invoke(play(),graphics,640,480);
            long light=light(frame,scan);
            require(phase<=8?light<previous:light>previous,"non-monotone fade "+phase);
            require((phase==8)==(light==0),"missing or repeated blackout "+phase);
            previous=light;
            if(phase>8 && (boolean)get(film,"available"))
                require(get(get(film,"screen"),"page")==terrain,"second full size image");
            if(phase<16){
                long due=(long)next.invoke(story,clock);
                require(due>clock && !(boolean)tick.invoke(story,due-1),"busy spin in intro");
                tick.invoke(story,clock=due);
            }
        }
        int skipped=0;
        long[] lines=new long[480];
        for(int y=0;y<480;y++){frame.getRGB(scan,0,640,0,y,640,1);lines[y]=Arrays.hashCode(scan);}
        for(int i=0;i<120;i++){
            long due=(long)next.invoke(story,clock);
            require(due>clock,"idle busy loop");
            boolean dirty=(boolean)tick.invoke(story,clock=due);
            paint.invoke(play(),graphics,640,480);
            for(int y=0;y<480;y++){
                frame.getRGB(scan,0,640,0,y,640,1);
                int row=Arrays.hashCode(scan);
                if(!dirty && row!=lines[y])throw new AssertionError("missed idle change "+i+" row "+y);
                lines[y]=row;
            }
            if(!dirty)skipped++;
        }
        require(Commands.n(film,"cueSerial")==0,"attack sound while waiting for input");
        require(skipped>0,"never skipped idle frames");
        System.out.println("PASS 16 entry frames, shared LCD page, no early commands, identical idle frames skipped="+skipped+"/120");
    }
    static void contacts()throws Exception{
        for(int phase=1;phase<=4;phase++)for(int mode=0;mode<3;mode++){
            Sweep.method(story,"reset").invoke(story);Arrays.fill(vector("changed"),0);
            Arrays.fill((boolean[])get(f,"taken"),false);
            if(mode==2){
                Commands.put(story,"part",1);
                enter.invoke(play(),3,1024,1488,2);
                vector("mode")[57]=4;vector("state")[57]=1;vector("changed")[57]=4701;
                vector("nx")[57]=1040;vector("ny")[57]=1480;Commands.put(story,"trigger",57);
            }else enter.invoke(play(),4,mode==0?1152:1056,mode==0?1632:1040,2);
            send(mode==0?'S':'W');
            require(val("phase")==1,"no step "+mode);
            int x=val("x"),y=val("y");
            for(int k=1;k<phase;k++)update.invoke(play(),clock+=100);
            require(val("phase")==phase && stat("pc")==0,"auto event snapped before arrival "+mode);
            send(mode==0?'P':' ');send(' ');
            for(int k=phase;k<=4;k++){
                require(val("phase")==k && prop("talk")==null && stat("pc")==0,"unfinished step lost");
                update.invoke(play(),clock+=100);
            }
            require(val("x")==x && val("y")==y && val("phase")==0 && val("afterStep")==0,"interaction moved hero");
            if(mode==2)require(stat("pc")==4701 && stat("who")==57,"automatic event must win");
            else require(val("current")== (mode==0?110:85) && prop("talk")!=null,"missed contact "+mode);
        }
        System.out.println("PASS pickups, manual dialogue and auto trigger from all 4 walk phases");
    }
    static void battles()throws Exception{
        Object b=get(story,"battle"),ui=get(story,"ui");
        byte[] save;
        javax.microedition.rms.RecordStore rms=javax.microedition.rms.RecordStore.openRecordStore("PB.DOS1.4",false);
        save=rms.getRecord(1);
        send('E');require(val("fade")==0 && stat("part")==16,"practice leaked to story");
        for(int trial=0;trial<4;trial++){
            Sweep.method(story,"reset").invoke(story);Arrays.fill(vector("changed"),0);
            enter.invoke(play(),4,1072,1032,2);send('E');pump();
            require(val("scene")==6 && !(boolean)blocked.invoke(get(prop("map"),"data"),val("x"),val("y")),"trial spawn");
            Object audio=get(bench,"audio");
            int saved=Commands.n(audio,"channels");
            Commands.put(audio,"channels",3-trial);
            render();send(' ');pump();tick.invoke(story,++clock);
            if(trial==0)visualEntry();else arriveBattle();
            require(Commands.n(get(get(b,"rules"),"film"),"cueSerial")==0,"unexpected entry FX channels="+(3-trial));
            Commands.put(audio,"channels",saved);
            require(Commands.n(ui,"mode")==7 && stat("who")==153,"battle not running");
            render();
            if(trial==0 && System.getenv("PB_PRIVATE_FRAMES")!=null){
                ((javax.microedition.lcdui.game.GameCanvas)bench).flushGraphics();
                snap("practice");
            }
            int[] data=Commands.array(get(story,"party"),"data");
            visualReturn(trial);finish(1);
            if(trial==0){
                require(stat("cash")==0 && vector("vanish")[153]==-15,"escape");
            }else if(trial!=2){
                require(stat("cash")==2 && vector("state")[153]<0 && vector("vanish")[153]>0,"victory");
                int prior=stat("cash");send(' ');require(stat("cash")==prior && stat("pc")==0,"reward twice");
            }else{
                // Lose the opening turn, then verify that no story slot was loaded.
                require(stat("cash")==0 && data[54]>0 && vector("state")[153]>0 && val("fade")==0,"defeat rollback");
            }
        }
        for(int id=151;id<=166;id++){
            Sweep.method(story,"reset").invoke(story);
            Arrays.fill(vector("changed"),0);
            enter.invoke(play(),6,vector("nx")[id],vector("ny")[id],0);
            send(' ');tick.invoke(story,clock+=100);arriveBattle();
            require(Commands.n(ui,"mode")==7 && stat("who")==id,"enemy "+id);
            require(Commands.n(get(get(b,"rules"),"film"),"cueSerial")==0,"entry attack at enemy "+id);
            send('S');send('W');render();
            for(int n=0;n<300 && Commands.n(ui,"mode")!=0;n++){send(' ');resolve();}
            require(Commands.n(ui,"mode")==0,"no end "+id);
            finish(0);
            require(!prop("note").toString().contains("stopped") && val("fade")==0 &&
                (vector("state")[id]<0 || prop("note").toString().contains("戰敗")),"outcome "+id+" "+prop("note"));
        }
        require(Arrays.equals(save,rms.getRecord(1)),"story autosave changed");rms.closeRecordStore();
        System.out.println("PASS trial battle, escape, victory, no double reward, loss rollback, unchanged story save");
    }
}
