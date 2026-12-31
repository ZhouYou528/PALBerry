package pb;

import java.util.Calendar;
import java.util.Date;
import javax.microedition.rms.RecordStore;
import javax.microedition.rms.RecordStoreNotFoundException;

/**
 * One encounter per launch or explicit arm. No JSR-75, network, or save slots.
 * Each checkpoint replaces the OLDER of two self-contained private RMS records.
 * A missing final mark means interrupted, not necessarily a device reset.
 */
final class BattleLog {
    private static final String[] STORES={"PBfightA1","PBfightB1"};
    private static final String[] MODES={"Silent","MIDI only","FX only","Field + FX","DOS AdLib + FX","General MIDI + FX","DOS AdLib","General MIDI"};
    static final int FADE=1,LOAD=2,READY=3,PAINT=4,FLUSH=5,SHOWN=6,BRIGHT=7,LIVE=8,
        TICK=9,COMMAND=10,ACTION=11,ROUND=12,
        STOP_MIDI=13,MIDI_LOAD=14,MIDI_PREP=15,MIDI_START=16,MIDI_ON=17,MIDI_FAIL=18,
        FX_DECODE=19,FX_LOAD=20,FX_START=21,FX_ON=22,FX_FAIL=23,
        END=24,QUIT=25,LOW=26,ERROR=27,ABORT=28,STOP_FX=29,QUIET_M=30,QUIET_F=31,CLOSED=32,LEAVE=33,MAP_IN=34,
        HOLD=35,RENDER=36,PCM_LOAD=37,PCM_PREP=38,PCM_START=39,PCM_ON=40,PCM_FAIL=41,PCM_STOP=42,PCM_OFF=43;
    private static final String[] LABEL={"-","Fade out","Load team","Battle ready","First paint",
        "First flush","First shown","Entry cue","Fully shown","Logic tick","Command","Action","Round",
        "MIDI close","MIDI create","MIDI prefetch","MIDI start","MIDI on","MIDI failed",
        "FX decode","FX create","FX start","FX on","FX failed",
        "Returned","App exit","Heap error","Java error","VM abort","FX close","MIDI closed","FX closed","OS close","Battle out","Map in",
        "Field held","PCM render","PCM create","PCM prefetch","PCM start","PCM on","PCM fallback","PCM close","PCM closed"};
    private static final int MAGIC=0x31474250,SIZE=8,BASE=20,STEP=4,OLD=(BASE+SIZE*STEP)*4,
        GAME=52,INITIAL=53,POWER=54,LOWEST=55,DISPLAY=56,LEN=57*4;
    private static final String CHECK="PBfightTest1";
    private int check;
    private boolean checked,noPower;
    // Word offsets. No user text, filenames, saved data or personal identifiers.
    private static final int SEQ=2,STATUS=3,TOTAL=4,MODE=5,SCENE=6,PC=7,TEAM=8,FIELD=9,
        CLOCK=10,TURN=11,ACT=12,FRAME=13,MIDI=14,WAV=15,WHEN=16,FLAGS=17,MIN=18,VERSION=19;
    private final byte[] buf=new byte[LEN];
    private int seq,slot=1,ticks,audioCount;
    private boolean armed=true,failed,first,live,command,action,round;
    private long start;
    private volatile boolean active;
    private static int at(byte[] b,int n){return MapData.integer(b,n*4);}
    private int get(int n){return at(buf,n);}
    private static void put(byte[] b,int n,int v){
        for(int i=0;i<4;i++)b[n*4+i]=(byte)(v>>>(8*i));
    }
    private void set(int n,int v){put(buf,n,v);}
    private static boolean valid(byte[] b){
        if(b==null || (b.length!=LEN && b.length!=OLD) || at(b,1)!=MAGIC || at(b,SEQ)<=0 ||
            at(b,TOTAL)<1 || at(b,TOTAL)>100 || at(b,MODE)<0 || at(b,MODE)>=MODES.length)return false;
        int sum=at(b,0);put(b,0,0);
        return sum==Bundle.checksum(b);
    }
    private static byte[] read(int n)throws Exception{
        RecordStore r;
        try{r=RecordStore.openRecordStore(STORES[n],false);}
        catch(RecordStoreNotFoundException absent){return null;}
        try{
            if(r.getNumRecords()!=1)return new byte[0];
            int length=r.getRecordSize(1);
            return length==LEN || length==OLD?r.getRecord(1):new byte[0];
        }
        finally{r.closeRecordStore();}
    }
    void load(){
        testStore(false);
        int bad=0;
        for(int i=0;i<2;i++){
            try{
                byte[] b=read(i);
                if(b==null)continue;
                if(!valid(b)){bad++;continue;}
                if(at(b,SEQ)>seq){
                    seq=at(b,SEQ);slot=i;System.arraycopy(b,0,buf,0,b.length);
                    for(int j=b.length;j<LEN;j++)buf[j]=0;
                }
            }catch(Exception e){bad++;}
            catch(OutOfMemoryError low){bad++;}
        }
        // Don't destroy a previous interrupted run, even if the user starts
        // another game before taking a photo. Explicitly arm to replace it.
        failed=bad!=0;
        armed=!failed && (seq==0 || get(STATUS)==END || get(STATUS)==QUIT);
        // Retaining an interrupted log has no effect on playback or navigation.
    }
    // T verifies a separate store even if the player never loads any game
    // data. Compare its code with the one read on the next cold launch.
    private void testStore(boolean write){
        checked=write;
        int id=0;
        try{
            if(write){
                id=1000+(int)((System.currentTimeMillis()&0x7fffffffL)%9000);
                if(id==check)id=id==9999?1000:id+1;
                byte[] test=new byte[LEN];
                put(test,1,MAGIC);put(test,SEQ,id);put(test,TOTAL,1);
                put(test,0,Bundle.checksum(test));
                RecordStore r=RecordStore.openRecordStore(CHECK,true);
                try{
                    if(r.getNumRecords()==0)r.addRecord(test,0,LEN);
                    else r.setRecord(1,test,0,LEN);
                }finally{r.closeRecordStore();}
            }
            RecordStore r=RecordStore.openRecordStore(CHECK,false);
            try{
                byte[] b=r.getRecordSize(1)==LEN?r.getRecord(1):null;
                check=valid(b) && (!write || id==at(b,SEQ))?at(b,SEQ):-1;
            }finally{r.closeRecordStore();}
        }catch(RecordStoreNotFoundException absent){check=write?-1:0;}
        catch(Exception unavailable){check=-1;}
        catch(OutOfMemoryError low){check=-1;}
    }
    private void save()throws Exception{
        int dst=1-slot;
        set(0,0);set(SEQ,seq+1);set(0,Bundle.checksum(buf));
        RecordStore r=RecordStore.openRecordStore(STORES[dst],true);
        try{
            if(r.getNumRecords()==0)r.addRecord(buf,0,LEN);
            else r.setRecord(1,buf,0,LEN);
        }finally{r.closeRecordStore();}
        seq++;slot=dst;
    }
    private int battery(){
        if(!noPower){
            try{return PowerSample.read();}
            catch(Throwable unavailable){noPower=true;} // Optional native API on other VMs.
        }
        return 0;
    }
    private static String volts(int power){
        return power==0?"Power n/a":((power>>>16)&255)+"% "+(power&65535)+"mV"+
           ((power&(1<<24))!=0?" ext":"")+((power&(1<<25))!=0?" low":"");
    }
    private void append(int code,int value){
        // A player's callback must not erase the last known display state.
        if((code>=PAINT && code<=LIVE && code!=BRIGHT) || code==LEAVE || code==MAP_IN)set(DISPLAY,code);
        if(code>=FADE && code<=ROUND)set(GAME,code);
        if(code==FADE || code==SHOWN || code==LIVE || code==TICK ||
            code==ACTION || code==MIDI_START || code==PCM_START || code==FX_START){
            int b=battery(),mv=b&65535;
            if(code==FADE)set(INITIAL,b);
            if(b!=0){
                set(POWER,b);
                if(get(LOWEST)==0 || mv<get(LOWEST))set(LOWEST,mv);
            }
        }
        int n=get(TOTAL),index=BASE+(n%SIZE)*STEP;
        int heap=(int)(Runtime.getRuntime().freeMemory()/1024);
        if(n==0 || heap<get(MIN))set(MIN,heap);
        set(index,code);set(index+1,value);set(index+2,(int)(System.currentTimeMillis()-start));
        set(index+3,heap);set(TOTAL,n+1);
        try{save();}
        catch(Exception error){failed=true;active=false;}
        catch(OutOfMemoryError low){failed=true;active=false;}
    }
    boolean recording(){return active;}
    synchronized void begin(Story s,int pc,int team){
        if(!armed || active)return;
        armed=false;
        for(int i=0;i<LEN;i++)buf[i]=0;
        start=System.currentTimeMillis();
        set(1,MAGIC);set(MODE,s.game.audio.mode());set(SCENE,s.game.scene);set(PC,pc);set(TEAM,team);
        set(FIELD,s.party.data[Party.FIELD]);set(WHEN,(int)(start/1000));
        set(FLAGS,(s.game.files.resident?1:0)|(s.game.music.muted()?2:0));
        int v=0,part=0;
        for(int j=0;j<BuildInfo.VERSION.length();j++){
            int c=BuildInfo.VERSION.charAt(j);if(c=='.'){v=v*100+part;part=0;}
            else if(c>='0' && c<='9')part=part*10+c-'0';
        }
        set(VERSION,v*100+part);
        first=true;live=false;command=action=round=false;ticks=audioCount=0;
        active=true;append(FADE,team);
    }
    synchronized void event(int code,int value){if(active)append(code,value);}
    // Store the latest stage on EACH worker, even when the other worker
    // or the game loop records the most recent event.
    synchronized void audio(int code,int id){
        if(!active || audioCount>=18)return;
        audioCount++;
        set((code>=FX_DECODE && code<=FX_FAIL) || code==STOP_FX || code==QUIET_F?WAV:MIDI,code*65536+(id&65535));
        append(code,id);
    }
    synchronized void input(int key){
        if(active && !command){command=true;append(COMMAND,key);}
    }
    synchronized void step(Combat b){
        if(!active)return;
        BattleView view=b.rules.film;
        int t=++ticks;
        int code=0,value=t;
        if(!action && view.busy()){action=true;code=ACTION;value=view.action;}
        else if(!round && b.round>0){round=true;code=ROUND;value=b.round;}
        else if(t==1 || t==5 || t==20 || t==60 || t==120 || t==240 || t==600)code=TICK;
        if(code==0)return;
        set(CLOCK,view.clock);set(TURN,b.round);set(ACT,view.action);set(FRAME,view.step);
        append(code,value);
    }
    // Paint and flush are separate native boundaries. Do not write per frame.
    boolean firstFrame(){return active && first;}
    boolean waitingForScreen(){return active && !live;}
    synchronized void presented(int fade){
        if(!active)return;
        if(first){first=false;append(SHOWN,fade);}
        if(fade==0 && !live){live=true;append(LIVE,0);}
    }

    synchronized void finish(int code,int value){
        if(!active)return;
        active=false;set(STATUS,code);append(code,value);
    }
    synchronized void select(int k){
        if(active)return;
        if(k=='T'){testStore(true);return;}
        if(k=='R')armed=true;
    }
    private static String label(int code){return code>=0 && code<LABEL.length?LABEL[code]:"?";}
    private static String sound(int packed){return packed==0?"-":label(packed>>>16)+" "+(packed&65535);}
    private static final int GOLD=0xffdd99,INK=0x140f17,WHITE=0xfff2cf,MINT=0x82eed8;
    private static void line(Dashboard.Screen g,int w,int h,int row,String s,int color){
        int n=s.length();
        while(n>0 && g.width(s)>w-32)s=s.substring(0,--n);
        g.text(s,16,((2*row+1)*h/32)-g.line()/2,color);
    }
    private static String two(int value){return value<10?"0"+value:Integer.toString(value);}
    private String time(){
        Calendar c=Calendar.getInstance();
        c.setTime(new Date((get(WHEN)&0xffffffffL)*1000L));
        return two(c.get(Calendar.HOUR_OF_DAY))+":"+two(c.get(Calendar.MINUTE))+":"+two(c.get(Calendar.SECOND));
    }
    synchronized String report(){
        int n=get(TOTAL),status=get(STATUS);
        StringBuffer text=new StringBuffer("battle="+(n==0?"none":active?"recording":status==0?"interrupted":label(status)));
        text.append(" scene=").append(get(SCENE)).append(" team=").append(get(TEAM))
            .append(" round=").append(get(TURN)).append(" power=").append(volts(get(POWER))).append("\r\n");
        for(int i=Math.max(0,n-SIZE);i<n;i++){
            int p=BASE+i%SIZE*STEP;
            text.append(get(p+2)).append("ms ").append(label(get(p))).append(" value=")
                .append(get(p+1)).append(" free_kib=").append(get(p+3)).append("\r\n");
        }
        return text.toString();
    }
    synchronized void draw(Dashboard.Screen g,int w,int h){
        g.fill(0,0,w,h,INK);g.fill(0,0,w,h/16,0x601c19);
        int count=get(TOTAL),status=get(STATUS);
        String state=count==0?"No battle":active?"Recording":status==0?"INCOMPLETE":label(status);
        line(g,w,h,0,"Battle log   "+state+(failed?"   RMS error":count==0?"":"   "+time()),GOLD);
        if(count==0){
            line(g,w,h,3,"还没有战斗记录",WHITE);
            line(g,w,h,5,"此页只显示本机战斗记录",MINT);
            line(g,w,h,7,"只记录下一场战斗",WHITE);
            line(g,w,h,9,"按 T 测试日志存储",WHITE);
            line(g,w,h,10,"重开后按 H、D 核对数字",WHITE);
            line(g,w,h,11,volts(battery())+"   /   Device only",GOLD);
        }else{
            int v=get(VERSION);
            line(g,w,h,1,"v"+(v/10000)+"."+(v/100%100)+"."+(v%100)+"  Map "+get(SCENE)+"  PC "+get(PC)+"  Team "+get(TEAM)+"  BG "+get(FIELD),WHITE);
            String name=v<607 && get(MODE)==3?"Normal":v==608 && get(MODE)==4?"Battle PCM + FX":MODES[get(MODE)];
            line(g,w,h,2,name+((get(FLAGS)&2)!=0?" muted":"")+((get(FLAGS)&1)!=0?" RAM":" RMS")+"  Min "+get(MIN)+" KiB",MINT);
            line(g,w,h,3,"LCD "+label(get(DISPLAY))+"   "+label(get(GAME))+"   #"+get(CLOCK),WHITE);
            line(g,w,h,4,sound(get(MIDI))+"    /    "+sound(get(WAV)),GOLD);
            int power=get(POWER);
            line(g,w,h,5,volts(power)+(power==0?"":"  in "+(get(INITIAL)&65535)+"  min "+get(LOWEST)),WHITE);
            for(int i=0;i<SIZE-1 && i<count;i++){
                int base=BASE+(count-1-i)%SIZE*STEP;
                g.fill(0,h*(6+i)/16,w,h/16,i==0?0x632320:(i&1)==0?0x271f26:INK);
                line(g,w,h,6+i,"+"+get(base+2)+"ms  "+label(get(base))+" "+get(base+1)+"  "+get(base+3)+"K",i==0?GOLD:WHITE);
            }
        }
        line(g,w,h,13,active?"Recording this battle":armed?"将记录下一场战斗":"日志已保留",MINT);
        line(g,w,h,14,active?"M from game does not end logging":"R  重新记录下一场",GOLD);
        String test=check==0?"":check<0?"FAILED":(checked?"Saved ":"Read ")+check;
        line(g,w,h,15,(active?"":"T 测试  "+test+"    ")+"X 返回   Q 退出",check<0?GOLD:WHITE);
    }
}
