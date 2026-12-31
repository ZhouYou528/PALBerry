import java.util.*;
import java.nio.*;
import java.lang.reflect.Method;

/** Exercise all destinations without scripts spending items or picking a branch.
 * Hold only the two test monitors while the desktop game thread is paused.
 * This observes requested cues and tickets independently of speaker timing. */
final class TransitionTest extends HarborTest {
    static Object music,fx,world,vm,ui,film;
    static Method score,cue,shortcut;
    static int n(Object obj,String field)throws Exception{return Commands.n(obj,field);}
    static void put(Object obj,String field,Object value)throws Exception{Commands.put(obj,field,value);}
    static void verify(boolean movies)throws Exception{
        init();
        music=prop("music");fx=get(music,"sounds");world=get(story,"world");vm=get(story,"main");ui=get(story,"ui");
        film=get(get(get(story,"battle"),"rules"),"film");
        cue=Sweep.method(play(),"cue");score=Sweep.method(play(),"scoreFrame",boolean.class);
        shortcut=Sweep.method(play(),"shortcut",boolean.class);
        synchronized(music){synchronized(fx){
            put(music,"compatibility",true);put(music,"started",true);put(music,"paused",false);
            put(fx,"started",true);
            if(movies){MovieTest.run();return;}
            hints();scenes();scriptSounds();returnMusic();
        }}
    }
    static String hint(boolean explore)throws Exception{return (String)shortcut.invoke(play(),explore);}
    static void hints()throws Exception{
        require(hint(true).equals("B  選單"),"walk");
        for(int i=1;i<=7;i++){
            put(play(),"panel",i);require(hint(false).equals("X  返回"),"panel "+i);
        }
        put(play(),"panel",0);put(story,"pc",123);
        require(hint(false).equals("X 快進"),"script");
        put(story,"fast",true);require(hint(false).isEmpty(),"double skip");put(story,"fast",false);
        for(int m:new int[]{10,0x26,0x27,0x4d,7}){
            put(ui,"mode",m);
            require(hint(false).equals(m==10?"X  否":m==0x26 || m==0x27?"X  返回":""),"modal "+m);
        }
        put(ui,"mode",0);put(story,"pc",0);
        for(String key:new String[]{"fade","returnFade","afterStep","battleFade"}){
            Object obj=key.equals("battleFade")?story:play();
            put(obj,key,1);require(hint(true).isEmpty(),key);put(obj,key,0);
        }
        System.out.println("PASS field, 7 menus, dialogue, fast skip, choices, shops, wait, battle, arrival and return hints");
    }
    static void quiet(int track,String name)throws Exception{
        require(n(fx,"requested")==0 && n(film,"cueSerial")==0,"unrequested FX "+name);
        require((int)cue.invoke(play())==track,"wrong score "+name+" got "+cue.invoke(play())+" want "+track);
    }
    static void scenes()throws Exception{
        byte[] code=(byte[])get(f,"code");
        ByteBuffer op=ByteBuffer.wrap(code).order(ByteOrder.LITTLE_ENDIAN);
        var sceneEntry=Sweep.method(f,"sceneEntry",int.class,int.class);
        int scenes=n(f,"worldScenes"),prepared=0,kept=0,deliberate=0;
        Set<Integer> maps=new HashSet<>();
        int index=1000;
        byte[] original=Arrays.copyOfRange(code,index*8,index*8+24);
        var reset=Sweep.method(story,"reset");
        for(int i=1;i<=scenes;i++){
            reset.invoke(story);put(story,"part",17);
            int pc=(int)sceneEntry.invoke(f,i,1);
            require(pc<index || pc>index+2,"fixture collides");
            maps.add((int)sceneEntry.invoke(f,i,0));
            int next=0;
            for(int p=pc;p>0 && p<pc+10;p++){
                int k=op.getShort(8*p)&65535;
                if(k==0x43 || k==0xa3){next=op.getShort(8*p+(k==0x43?2:4))&65535;break;}
                if(k==0x47)deliberate++;
                if(!Set.of(0x4a,0x45,0x53,0x54,0x8b,0x71,0x15).contains(k))break;
            }
            int prior=next==49?31:49;
            put(play(),"fieldMusic",prior);score.invoke(play(),true);
            int ticket=n(music,"ticket");
            emit(index,0x59,i);emit(index+1,0x50,0);emit(index+2,0);
            begin.invoke(story,0,index,0);tick.invoke(story,clock+=100);
            require(n(get(story,"effects"),"mode")==0x50,"fade out "+i);
            score.invoke(play(),true);
            if(next>0){
                require(n(music,"desired")==next && (boolean)get(music,"standby"),"missing prepare "+i+" track "+next);
                prepared++;
            }else{
                require(n(music,"ticket")==ticket,"false switch "+i);kept++;
            }
            quiet(prior,"fade "+i);
            int held=n(music,"ticket");
            for(int j=0;j<4;j++){
                tick.invoke(story,clock+=35);score.invoke(play(),true);
                quiet(j==3 && next>0?next:prior,"scene "+i+" phase "+j);
            }
            require(!(boolean)get(music,"standby") && n(music,"ticket")==held,"player churn "+i);
            tick.invoke(story,clock+=35);score.invoke(play(),true);
            require(val("scene")==i,"not entered "+i);
            quiet(next>0?next:prior,"arrival "+i);
            require(n(music,"ticket")==held,"restart on load "+i);
            FieldHints.locked();
        }
        System.arraycopy(original,0,code,index*8,24);
        require(scenes==293 && maps.size()==221 && prepared>42 && deliberate>0,
            "coverage scenes="+scenes+" distinct map ids="+maps.size()+" prepared="+prepared+" sound hooks="+deliberate);
        System.out.println("PASS "+scenes+" destinations across "+maps.size()+" maps, "+prepared+" prepared, "+kept+" held, "+deliberate+" scripted FX deferred to VM");
        reset.invoke(story);
    }
    static void scriptSounds()throws Exception{
        byte[] code=(byte[])get(f,"code");
        ByteBuffer op=ByteBuffer.wrap(code).order(ByteOrder.LITTLE_ENDIAN);
        Object effects=get(story,"effects");
        var execute=Sweep.method(effects,"execute",int.class,vm.getClass(),boolean.class,long.class);
        int count=0,playable=0;
        for(int p=0;p<code.length/8;p++)if((op.getShort(p*8)&65535)==0x47){
            int id=op.getShort(p*8+2)&65535;
            put(vm,"a",id);put(fx,"requested",0);
            execute.invoke(effects,0x47,vm,true,clock);
            require(n(fx,"requested")==0,"skip "+p);
            execute.invoke(effects,0x47,vm,false,clock);
            int request=n(fx,"requested");
            require(request==id,"wrong effect "+p);
            if(request!=0)playable++;
            advance.invoke(story,true);
            require(n(fx,"requested")==0,"stale FX after skip "+p);
            count++;
        }
        require(count==308 && playable==308,"script coverage");
        System.out.println("PASS "+count+" sound instructions, "+playable+" playable, no queued sound after skip");
    }
    static void returnMusic()throws Exception{
        Sweep.method(story,"reset").invoke(story);
        Object party=get(story,"party"),audio=prop("audio");
        int[] data=Commands.array(party,"data");
        data[n(party,"BGM")]=37;
        for(int map:new int[]{49,37}){
            put(play(),"fieldMusic",map);put(play(),"returnFade",1);
            Sweep.method(music,"request",int.class,boolean.class).invoke(music,37,true);
            int before=n(music,"ticket");
            for(int j=1;j<=15;j++){
                put(play(),"returnFade",j);score.invoke(play(),true);
                quiet(j<8?37:map,"return "+j);
                require(n(music,"desired")==map && (boolean)get(music,"standby")==(map!=37 && j<8),"return gate "+j);
                require(n(music,"ticket")==before+(map==37?0:1),"restart "+j);
            }
        }
        put(play(),"fieldMusic",49);put(play(),"returnFade",4);
        score.invoke(play(),true);
        require((boolean)get(music,"standby"),"not staged");
        score.invoke(play(),false);
        require((boolean)get(music,"paused") && !(boolean)get(music,"standby"),"background");
        put(audio,"channels",2);score.invoke(play(),true);
        require(n(music,"desired")==0 && !(boolean)get(music,"standby"),"music disabled");
        put(audio,"channels",3);score.invoke(play(),true);
        require(n(music,"desired")==49 && (boolean)get(music,"standby"),"resume");
        put(play(),"returnFade",8);score.invoke(play(),true);
        require(!(boolean)get(music,"standby"),"resume release");
        System.out.println("PASS battle return, same-track continuity, changed track, background, music off and resume");
    }
}
