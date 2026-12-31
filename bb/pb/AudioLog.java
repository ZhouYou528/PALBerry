package pb;

import javax.microedition.rms.RecordStore;

/** One session. Fixed counters shared by canvas, music reader and MMAPI.
 * No display, strings, heap sampling, file or RMS calls on audio threads.
 * Maxima survive long stretches of clean playback. Times are wall ms. */
final class AudioLog {
    static final int INTRO=0,MENU=1,MAP=2,WALK=3,WAIT=4,FIGHT=5,STONE=6;
    private static final String[] NAMES={"青山","菜单","地图","走路","指令","招式","石像"};
    private static final int TRACK=0,PCM=1,MIN=2,WAITED=3,WAITS=4,READ=5,GAP=6,
        SLOW=7,MAX=8,COUNT=9,COST=10,FRAME=11,TICK=12,DRAW=13,LCD=14,
        STALL=15,AT=16,RESERVE=17,SONG=18,EVENT=19,FX=20,REQUEST=21,
        SHORT=22,BEHIND=23,FRAMES=24,NEAR=25,MAPID=26,WIDTH=27;
    private static final int META=7*WIDTH,MODE=META,STAGE=META+1,SECONDS=META+2,
        HEAD=META+3,ONSET=HEAD+7,OLD=ONSET+7,
        FAILURE=OLD,FAILED_CUE=OLD+1,PULLED=OLD+2,V2=OLD+3,
        LOOPS=V2,FAULTS=V2+1,EVENT_CODE=V2+2,EVENT_ID=V2+3,EVENT_MS=V2+4,
        EVENT_MODE=V2+5,WAVE_TIME=V2+6,WAVE_ID=V2+7,ALL=V2+8,ID=0x50424132;
    private static final String STORE="PBAudioLog";
    private final int[] data=new int[ALL];
    private int current=-1,track,reserve,scene;
    private long start;
    private boolean active,previous,unsaved;
    private int clip;
    int page;
    // Called on the game thread before waking Music. Returning from M
    // continues this session. Only a new app launch replaces the old log.
    synchronized void context(int area,int map,long now){
        if(start==0){
            for(int i=0;i<ALL;i++)data[i]=0;
            start=now;previous=false;
        }
        current=area*WIDTH;scene=map;active=true;
        if(clip>0)data[current+TRACK]=clip;
    }
    synchronized void streamFailure(int reason,int packets){
        data[FAILURE]=reason;data[FAILED_CUE]=track;data[PULLED]=packets;
    }
    synchronized void looped(){if(active)data[LOOPS]++;}
    synchronized void clipFault(int id,int code,int age,boolean whole){
        if(!active)return;
        data[FAULTS]++;data[EVENT_ID]=id;data[EVENT_CODE]=code;
        data[EVENT_MS]=age;data[EVENT_MODE]=whole?1:0;
    }
    synchronized void wave(int id,int ms){
        if(active && ms>data[WAVE_TIME]){data[WAVE_TIME]=ms;data[WAVE_ID]=id;}
    }
    private String clipEvent(){
        int code=data[EVENT_CODE];
        return code==61?"ERROR":code==62?"CLOSED":code==63?"END":"-";
    }
    synchronized void clip(int id,long request){
        clip=id;
        if(id>0 && active){
            data[current+TRACK]=id;
            onset((int)(System.currentTimeMillis()-request));
        }
    }
    synchronized void clipWait(int ms){
        if(active && ms>=8){data[current+WAITS]++;max(WAITED,ms);}
    }
    synchronized void clipFx(){if(active)data[current+FX]++;}
    synchronized void prepared(int id,long ready,long request,int prefetched){
        track=id;reserve=0;
        if(active && id!=0 && request!=0){
            int p=HEAD+current/WIDTH;
            data[p]=Math.max(data[p],(int)(ready-request));
            max(REQUEST,prefetched);
        }
    }
    synchronized void song(int id,long request){
        track=id;reserve=0;
        if(active && id!=0 && request!=0){
            int p=HEAD+current/WIDTH;
            data[p]=Math.max(data[p],(int)(System.currentTimeMillis()-request));
        }
    }
    synchronized void onset(int ms){
        if(active && ms>=0){
            int p=ONSET+current/WIDTH;
            data[p]=Math.max(data[p],ms);
        }
    }
    private void max(int k,int value){
        if(value>data[current+k])data[current+k]=value;
    }
    private void event(int code,int ms,long now){
        int past=data[current+EVENT];
        if(past==1 && code!=1)return;
        if((past==1 || code!=1) && ms<=data[current+STALL])return;
        data[current+STALL]=ms;data[current+AT]=(int)((now-start)/100);
        data[current+RESERVE]=reserve;data[current+SONG]=track;
        data[current+EVENT]=code;data[current+MAPID]=scene;
    }
    synchronized void produced(int dt){
        if(!active || dt<0 || dt>60000)return;
        data[current+COUNT]++;data[current+COST]+=dt;max(MAX,dt);
        if(dt>8)data[current+SLOW]++;
    }
    synchronized void pulled(int pending,int packets,int fx,int wanted,int bytes,
                             int gap,int elapsed,int wait,int debt,long now,boolean warm){
        if(!active || track==0)return;
        int p=current;
        reserve=pending;data[p+TRACK]=track;data[p+PCM]+=packets;
        data[p+FX]+=fx;max(REQUEST,wanted);
        if(bytes<wanted)data[p+SHORT]++;
        if(warm && (data[p+MIN]==0 || data[p+MIN]>pending+1))data[p+MIN]=pending+1;
        if(wait>=8){data[p+WAITS]++;max(WAITED,wait);event(1,wait,now);}
        if(gap>=0 && gap<=60000){
            max(GAP,gap);
            if(gap>=96)event(2,gap,now);
        }
        max(BEHIND,debt);max(READ,elapsed);
    }
    synchronized void frame(int logic,int draw,int flush,long now){
        if(!active || logic<0 || draw<0 || flush<0)return;
        int total=logic+draw+flush;
        data[current+FRAMES]++;max(TICK,logic);max(DRAW,draw);max(LCD,flush);
        if(total>data[current+FRAME])data[current+NEAR]=reserve;
        max(FRAME,total);
        if(total>=80)event(3,total,now);
    }
    private static void put(byte[] b,int i,int v){
        for(int j=0;j<4;j++){b[i*4+j]=(byte)v;v>>>=8;}
    }
    private synchronized byte[] freeze(int mode,int stage){
        if(!active)return null;
        active=false;page=0;
        data[MODE]=mode;data[STAGE]=stage;
        data[SECONDS]=(int)((System.currentTimeMillis()-start)/1000);
        byte[] b=new byte[(ALL+1)*4];
        put(b,0,ID);
        for(int i=0;i<ALL;i++)put(b,i+1,data[i]);
        return b;
    }
    void save(int mode,int stage){
        byte[] b=freeze(mode,stage);
        if(b==null)return;
        RecordStore store=null;
        try{
            store=RecordStore.openRecordStore(STORE,true);
            if(store.getNumRecords()==0)store.addRecord(b,0,b.length);
            else store.setRecord(1,b,0,b.length);
            unsaved=false;
        }catch(Exception ignored){unsaved=true;}
        finally{if(store!=null)try{store.closeRecordStore();}catch(Exception ignored){}}
    }
    void open(){
        page=0;
        if(start!=0 || previous)return;
        RecordStore store=null;
        try{
            store=RecordStore.openRecordStore(STORE,false);
            int size=store.getRecordSize(1);
            if(size!=(ALL+1)*4 && size!=(V2+1)*4 && size!=(OLD+1)*4)return;
            byte[] b=store.getRecord(1);
            if(MapData.integer(b,0)!=ID)return;
            for(int i=0;i<b.length/4-1;i++)data[i]=MapData.integer(b,(i+1)*4);
            previous=true;
        }catch(Exception ignored){}
        finally{if(store!=null)try{store.closeRecordStore();}catch(Exception ignored){}}
    }
    private static final int GOLD=0xffdc98,INK=0x140f17,WHITE=0xfff2cf,MINT=0x82eed8;
    private static void line(Dashboard.Screen g,int w,int h,int row,String s,int color){
        int n=s.length();
        while(n>0 && g.width(s)>w-28)s=s.substring(0,--n);
        g.text(s,14,(2*row+1)*h/32-g.line()/2,color);
    }
    synchronized String report(){
        StringBuffer text=new StringBuffer("audio="+source()+" elapsed_s="+data[SECONDS]+" previous="+previous+"\r\n");
        text.append("loops=").append(data[LOOPS]).append(" faults=").append(data[FAULTS])
            .append(" last=").append(clipEvent()).append(" cue=").append(data[EVENT_ID])
            .append(" age_ms=").append(data[EVENT_MS]).append(" whole=").append(data[EVENT_MODE])
            .append(" max_wave_ms=").append(data[WAVE_TIME]).append(" wave_cue=").append(data[WAVE_ID]).append("\r\n");
        for(int i=0;i<7;i++){
            int p=i*WIDTH;
            text.append(NAMES[i]).append(" track=").append(data[p+TRACK]).append(" ready_ms=").append(data[HEAD+i])
                .append(" start_ms=").append(data[ONSET+i]).append(" waited_ms=").append(data[p+WAITED])
                .append(" fx=").append(data[p+FX]).append(" frames=").append(data[p+FRAMES])
                .append(" frame_max_ms=").append(data[p+FRAME]).append("\r\n");
        }
        return text.toString();
    }
    private String source(){
        return (data[MODE]==AudioSettings.HQ?"HQ":data[MODE]==AudioSettings.SEQUENTIAL?"HQ seq":
            data[MODE]==AudioSettings.PAGED?"WAV+":data[MODE]==AudioSettings.WAVE?"WAV":data[MODE]==AudioSettings.ERROR?"Error":"--")+
            (data[STAGE]>0?" "+AudioSettings.code(data[STAGE]):"");
    }
    void draw(Dashboard.Screen g,int w,int h){
        g.fill(0,0,w,h,INK);g.fill(0,0,w,h/16,0x601c19);
        line(g,w,h,0,"声音日志   "+source()+"   "+data[SECONDS]+"s   "+
             (previous?"上次":unsaved?"未保存":"本次"),GOLD);
        if(start==0 && !previous){
            line(g,w,h,5,"进入游戏后自动记录",WHITE);
            line(g,w,h,7,"按 M 回首页保存，再按 H、Z 查看",MINT);
        }else if(page==0){
            for(int i=0;i<7;i++){
                int p=i*WIDTH,row=2*i+1;
                g.fill(0,row*h/16,w,h/8,(i&1)==0?0x251f28:INK);
                if(data[p+FRAMES]+data[p+PCM]+data[p+COUNT]==0){
                    line(g,w,h,row,NAMES[i]+"    --",WHITE);continue;
                }
                if(data[MODE]>=AudioSettings.WAVE){
                    line(g,w,h,row,NAMES[i]+"  #"+data[p+TRACK]+"   就绪 "+data[HEAD+i]+"   启动 "+data[ONSET+i],GOLD);
                    line(g,w,h,row+1,"    预取 "+data[p+REQUEST]/1024+" KiB   等待 "+data[p+WAITED]+"   FX "+data[p+FX],MINT);
                    continue;
                }
                String q=data[p+MIN]==0?"-":Integer.toString(data[p+MIN]-1);
                line(g,w,h,row,NAMES[i]+"  #"+data[p+TRACK]+"   Q "+q+"   W "+data[p+WAITS]+
                    "/"+data[p+WAITED]+"   G "+data[p+GAP],data[p+WAITS]>0?0xff9380:GOLD);
                line(g,w,h,row+1,"    PCM "+data[p+MAX]+"   R "+data[p+READ]+"   LCD "+data[p+FRAME]+
                    "   FX "+data[p+FX],MINT);
            }
        }else{
            int p=(page-1)*WIDTH,n=data[p+COUNT],avg=n==0?0:(int)(10L*data[p+COST]/n);
            int event=data[p+EVENT],at=data[p+AT];
            if(data[MODE]>=AudioSettings.WAVE){
                line(g,w,h,1,NAMES[page-1]+"    #"+data[p+TRACK],GOLD);
                line(g,w,h,2,"换曲就绪 "+data[HEAD+page-1]+"    播放启动 "+data[ONSET+page-1],WHITE);
                line(g,w,h,3,"预取 "+data[p+REQUEST]+" B    音效 "+data[p+FX]+" 次",MINT);
                line(g,w,h,4,"等待 "+data[p+WAITS]+" 次    最长 "+data[p+WAITED]+" ms",WHITE);
                line(g,w,h,5,"分段解码 "+n+" 次    最长 "+data[p+MAX]+" ms",MINT);
                line(g,w,h,6,"逻辑 "+data[p+TICK]+"    绘制 "+data[p+DRAW]+"    刷屏 "+data[p+LCD],WHITE);
                line(g,w,h,7,"最慢帧 "+data[p+FRAME]+" ms",MINT);
                if(data[FAILURE]>0)line(g,w,h,9,AudioSettings.code(data[FAILURE])+"   #"+data[FAILED_CUE],GOLD);
                line(g,w,h,10,"Loop "+data[LOOPS]+"    S15 x "+data[FAULTS],MINT);
                if(data[FAULTS]>0)line(g,w,h,11,(data[EVENT_MODE]==0?"WAV+ ":"WAV ")+clipEvent()+
                    " #"+data[EVENT_ID]+(data[EVENT_MS]<0?"   预取":"   +"+data[EVENT_MS]+" ms"),GOLD);
                if(data[WAVE_ID]>0)line(g,w,h,12,"WAV #"+data[WAVE_ID]+"   解码最长 "+data[WAVE_TIME]+" ms",WHITE);
            }else{
                line(g,w,h,1,NAMES[page-1]+"    #"+data[p+TRACK]+"    "+data[p+PCM]+" x 8 ms",GOLD);
                line(g,w,h,2,"解码平均 "+avg/10+"."+avg%10+" ms    最长 "+data[p+MAX],WHITE);
                line(g,w,h,3,"解码超时 "+data[p+SLOW]+" / "+n,MINT);
                line(g,w,h,4,"等待 "+data[p+WAITS]+" 次    最长 "+data[p+WAITED],WHITE);
                line(g,w,h,5,"取数间隔 "+data[p+GAP]+"    取数耗时 "+data[p+READ],MINT);
                line(g,w,h,6,"请求 "+data[p+REQUEST]+" B    短读 "+data[p+SHORT],WHITE);
                line(g,w,h,7,"超出提前量 "+data[p+BEHIND]+" ms",MINT);
                line(g,w,h,8,"逻辑 "+data[p+TICK]+"    绘制 "+data[p+DRAW]+"    刷屏 "+data[p+LCD],WHITE);
                line(g,w,h,9,"最慢帧 "+data[p+FRAME]+"    当时缓存 "+data[p+NEAR],MINT);
                line(g,w,h,10,"换曲就绪 "+data[HEAD+page-1]+
                    (data[MODE]>=AudioSettings.WAVE?"    播放启动 ":"    首次取数 ")+data[ONSET+page-1],MINT);
                if(data[FAILURE]>0)line(g,w,h,13,AudioSettings.code(data[FAILURE])+"   #"+data[FAILED_CUE]+
                    "   PCM "+data[PULLED]+" x 8 ms",GOLD);
                if(event!=0){
                    line(g,w,h,11,(event==1?"等待解码":event==2?"取数间隔":"慢帧")+"   "+
                        data[p+STALL]+" ms   +"+at/10+"."+at%10+"s",GOLD);
                    line(g,w,h,12,"地图 "+data[p+MAPID]+"    #"+data[p+SONG]+"    缓存 "+data[p+RESERVE],WHITE);
                }
            }
        }
        line(g,w,h,15,"A/D 详情    空格 总览    X 返回    ms",GOLD);
    }
}
