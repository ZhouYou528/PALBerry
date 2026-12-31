package pb;
import javax.microedition.lcdui.*;
import javax.microedition.lcdui.game.GameCanvas;
import java.io.IOException;

final class Bench extends GameCanvas implements Runnable, Dashboard.Screen {
    private final PALBerry app;
    private final BattleLog log=new BattleLog();
    private final AudioSettings audio=new AudioSettings();
    private volatile SettingsMenu settings;
    private boolean logOpen,soundOpen,inspecting;
    private SaveMenu saves;
    private long sampleStart;
    private int draws,cost,slowest;
    private String sample="FPS --";
    private final Dashboard ui=new Dashboard();
    private final Font font=selectFont();
    private static Font selectFont() {
        Font f=Font.getFont(Font.FACE_SYSTEM,Font.STYLE_PLAIN,Font.SIZE_LARGE);
        if(f.getHeight()<=28 && f.stringWidth("G  Play    M  Map    I  Import    H  Keys    Q  Exit")<604)return f;
        f=Font.getFont(Font.FACE_SYSTEM,Font.STYLE_PLAIN,Font.SIZE_MEDIUM);
        if(f.getHeight()<=28 && f.stringWidth("G  Play    M  Map    I  Import    H  Keys    Q  Exit")<604)return f;
        return Font.getFont(Font.FACE_SYSTEM,Font.STYLE_PLAIN,Font.SIZE_SMALL);
    }
    private final Graphics graph;
    private volatile boolean active,shown,stop,quit;
    private boolean started;
    private String lastReport;
    private String[] lastMetrics;
    private void saveResults(){
        try {
            String filename=DeviceFiles.report(lastReport);
            ui.showResults(lastMetrics,filename,true);
        }catch(SecurityException denied){
            ui.showResults(lastMetrics,"Access denied  /  Photo or S to retry",false);
        }catch(IOException unavailable){
            ui.showResults(lastMetrics,"No file saved  /  Photo or S to retry",false);
        }catch(RuntimeException error){
            ui.showResults(lastMetrics,"Write failed  /  Photo or S to retry",false);
        }
    }
    private volatile boolean resuming;
    private final int[] queue=new int[16];
    private int first,amount;
    private int last;
    private volatile boolean busy;
    private volatile BootMenu boot;
    private int bootPercent;
    private long bootStart;
    private String timing;
    private int menuMs;
    boolean showBoot(int key){
        if(inspecting)return false;
        if(boot==null)boot=BootMenu.load(key);
        if(boot==null)return false;
        bootPercent=-10;bootProgress(0);
        menuMs=(int)(System.currentTimeMillis()-bootStart);
        return true;
    }
    synchronized void hideBoot(){boot=null;}
    void bootProgress(int pct){
        BootMenu menu=boot;
        if(menu==null || !shown || !active)return;
        boolean changed=false;
        int c;
        while((c=take())!=0){
            c=upper(c);
            if(!menu.shortcut && (c==' ' || c=='X')){
                menu.shortcut=true;changed=true;continue;
            }
            if(c=='W' || c=='S' || c=='T')menu.shortcut=true;
            if(c=='X')menu.action=0;
            else if(menu.action==0 && (c=='W'||c=='S'))menu.choice^=1;
            else if(menu.action==0 && (c==' '||c=='T'))menu.action=c;
            changed=true;
        }
        if(!changed && pct<bootPercent+10 && pct!=100)return;
        bootPercent=pct;
        menu.paint(this,graph,(getWidth()-640)/2,(getHeight()-400)/2,pct);
        flushGraphics();
    }
    Bench(PALBerry m){
        super(false);
        app=m;
        setFullScreenMode(true);
        graph=getGraphics();graph.setFont(font);
    }
    synchronized void activate(boolean flag){
        active=flag;resuming=true;if(!flag)heldKey=0;
        if(!started){started=true;new Thread(this).start();}
        notifyAll();
    }
    protected synchronized void showNotify(){shown=true;resuming=true;notifyAll();}
    protected synchronized void hideNotify(){shown=false;heldKey=0;resuming=true;notifyAll();}
    synchronized void stopNow(){stop=true;notifyAll();}
    boolean stopped(){return stop||quit;}
    protected synchronized void keyPressed(int code){
        if((playing || settings!=null) && code<0){
            try{
                String name=getKeyName(code).toUpperCase();
                if(name.indexOf("VOL")>=0){
                    if(name.indexOf("UP")>=0 || name.indexOf("+")>=0)code='+';
                    if(name.indexOf("DOWN")>=0 || name.indexOf("-")>=0)code='-';
                }
            }catch(RuntimeException ignored){}
        }
        if(code=='q'||code=='Q'){
            // Q borders WASD. Require leaving the game with M before quitting.
            if(!playing && settings==null && saves==null && !busy && boot==null && atlas==null && !demo){quit=true;notifyAll();}
            return;
        }
        if(playing && isDirection(code) && code>0 && !busy)heldKey=upper(code);
        int k=upper(code);
        if(amount<queue.length && (!busy || (boot!=null && (k=='S'||k=='W'||k=='X'||k==' '||k=='T')))){
            queue[(first+amount++)%queue.length]=code;
            notifyAll();
        }
    }
    private synchronized int take(){
        if(amount==0)return 0;
        int code=queue[first];first=(first+1)%queue.length;amount--;return code;
    }
    private volatile int heldKey;
    private volatile boolean playing;
    private Journey play;
    private static int upper(int c){return c>='a'&&c<='z'?c-32:c;}
    protected synchronized void keyReleased(int code){
        if(heldKey==upper(code)){heldKey=0;notifyAll();}
    }
    private void stopPlay(){
        playing=false;heldKey=0;
        audio.trace.save(audio.output,audio.streamStage);
        if(play!=null){play.stopMotion();play.music.request(0,false);}
        ui.reset();
    }
    private void discardGame(){
        if(play!=null)play.music.shutdown();
        play=null;mapCache=null;audio.detach();
    }
    private void playFailure(String msg){
        stopPlay();discardGame();
        graph.setClip(0,0,getWidth(),getHeight());
        ui.message(msg,true);
    }
    private void releaseLauncher(){
        lab=null;heading=null;labels.release();ui.releaseScene();
    }
    private void playKey(int k){
        busy=true;
        try{
            if(!playing){
                if(!largeEnough())throw new IOException("Need 640 x 400");
                ui.dismiss();lab=null;heldKey=0;
                if(play==null){
                    bootStart=System.currentTimeMillis();menuMs=-1;
                    status("正在读取游戏资源");
                    GameFiles input=GameFiles.read(this,mapCache,k!='J');
                    releaseLauncher();
                    try{play=new Journey(input,log,audio);}
                    finally{if(play==null)input.release();}
                    mapCache=input.maps;
                    audio.missing=input.score==null;
                    if(input.zip && !input.quick && play.hasTitle())BootMenu.store(input);
                    if(boot!=null){
                        bootProgress(100);
                        if(boot.shortcut)play.choose(boot.choice,boot.action);
                    }
                    timing=(input.zip?(input.nativeZip?"OS":"Java"):"Data")+
                        (menuMs<0?"":" title "+menuMs)+" ready "+(System.currentTimeMillis()-bootStart)+" ms";
                }else releaseLauncher();
                if(k=='T')play.choose(0,'T');
                playing=true;play.resume();resetSample();
            }else{
                if(k<0)try{
                    int a=getGameAction(k);
                    if(a==UP)k='W';if(a==DOWN)k='S';if(a==LEFT)k='A';if(a==RIGHT)k='D';
                    if(a==FIRE)k=' ';
                }catch(IllegalArgumentException ignored){}
                play.key(k,heldKey==k);
                if(k=='M'){stopPlay();ui.dismiss();}
            }
        }catch(SecurityException e){log.finish(BattleLog.ERROR,1);stopPlay();ui.message("请允许读取文件，按 G 重试",true);}
        catch(Exception e){
            log.finish(BattleLog.ERROR,2);
            String error=e.getMessage();
            if(Atlas.NO_DATA.equals(error)){
                playFailure("");
                ui.packProblem(k=='J'?"没有已导入的目录":"未能读取游戏数据包");
            }
            else playFailure("无法进入游戏"+(error==null?"":"  "+error));
        }
        catch(OutOfMemoryError e){log.finish(BattleLog.LOW,2);playFailure("内存不足，按 Q 退出后重试");}
        finally{hideBoot();busy=false;}
    }
    // No speculative music or title UI during an offline resource/save check.
    void installSave(byte[] data,boolean backup,int slot)throws Exception{
        if(slot<1 || slot>(backup?4:3))throw new IOException("Bad destination");
        Journey game=play;
        GameFiles opened=null;
        inspecting=true;
        try{
            if(game==null){
                opened=GameFiles.read(this,null,true);
                releaseLauncher();
                game=new Journey(opened,log,new AudioSettings());
            }
            if(!SaveArchive.PREFIX.equals(game.f.savePrefix))throw new IOException("Other game");
            new Journal(data,game,false);
            SaveStore.replace(backup?SaveArchive.MANUAL:game.f.savePrefix,slot,data,game);
        }finally{
            if(opened!=null)opened.release();
            inspecting=false;
        }
    }
    private void inspectPack()throws Exception{
        GameFiles input=null;
        inspecting=true;
        try{
            if(play!=null){
                ui.message(play.files.zip?"当前使用 ZIP，重启后可检查核心资源":"当前使用导入目录，重启后可检查 ZIP",false);return;
            }
            javax.microedition.io.file.FileConnection zip=Atlas.open(DeviceFiles.ZIP);
            long size;
            try{
                if(!zip.exists()){ui.packProblem("未找到游戏数据包");return;}
                size=zip.fileSize();
            }finally{zip.close();}
            status("正在检查游戏资源");
            input=GameFiles.read(this,null,true);
            if(!input.zip)throw new IOException("ZIP unavailable");
            ui.message("DOS  "+(size/1024)+" KiB  核心资源通过  "+(input.score==null?"无配乐包":"含配乐包"),false);
        }finally{if(input!=null)input.release();inspecting=false;}
    }
    private void diagnostics()throws IOException{
        audio.trace.open();
        Runtime runtime=Runtime.getRuntime();
        StringBuffer report=new StringBuffer("PALBerry "+BuildInfo.VERSION+" diagnostics\r\n");
        report.append("platform=").append(System.getProperty("microedition.platform"))
            .append(" profile=").append(System.getProperty("microedition.profiles"))
            .append(" canvas=").append(getWidth()).append("x").append(getHeight())
            .append(" heap=").append(runtime.totalMemory()).append(" free=").append(runtime.freeMemory())
            .append("\r\nload=").append(timing==null?"pending":timing)
            .append("\r\nmonitor=").append(ui.monitor).append(" sample=").append(sample)
            .append(" slowest_ms=").append(slowest).append("\r\n")
            .append(log.report()).append(audio.trace.report());
        if(lastReport!=null)report.append(lastReport);
        ui.message(DeviceFiles.report(report.toString()),false);
    }
    private void resetSample(){
        sampleStart=0;draws=cost=0;
    }
    private void performance(long start,long painted){
        if(sampleStart==0 || painted<sampleStart || painted-sampleStart>3000){
            resetSample();sampleStart=start;sample="FPS --";
        }
        int used=(int)Math.max(0L,painted-start);
        cost+=used;draws++;slowest=Math.max(slowest,used);
        if(painted-sampleStart>=1000){
            sample=(draws*1000L/(painted-sampleStart))+" fps  "+cost/draws+" ms  "+
                Runtime.getRuntime().freeMemory()/1024+" KiB";
            sampleStart=painted;draws=cost=0;
        }
        int w=width(sample)+14,x=(getWidth()+640)/2-w,y=(getHeight()-400)/2;
        graph.setClip(0,0,getWidth(),getHeight());
        fill(x,y,w,line()+4,0x091525);text(sample,x+7,y+2,0xffda96);
    }
    private volatile Atlas atlas;
    private Atlas.Cache mapCache;
    private boolean dirty;
    private void atlasKey(int k){
        busy=true;
        try{
            if(atlas==null){
                if(!largeEnough())throw new IOException("Need 640 x 400");
                ui.dismiss();lab=null;
                Atlas.Cache ready=mapCache;
                if(ready==null){
                    status("Opening maps...");
                    ready=new Atlas.Cache(this);
                }
                atlas=new Atlas(ready);
                mapCache=ready;
            }else if(!atlas.key(k)){
                atlas=null;ui.dismiss();
            }
            dirty=true;
        }catch(SecurityException e){atlas=null;ui.message("Map access denied. M to retry",true);}
        catch(Exception e){
            atlas=null;
            if(Atlas.NO_DATA.equals(e.getMessage()))ui.packProblem("地图需先按 H 再按 I 导入");
            else ui.message("Map: "+e.getMessage(),true);
        }
        catch(OutOfMemoryError e){mapCache=null;atlas=null;ui.message("Not enough memory for map",true);}
        finally{busy=false;}
    }
    private volatile Updater update;
    boolean foreground(){return active && shown && !stopped();}
    private void cancelUpdate(){
        Updater u=update;
        if(u!=null){u.cancel();update=null;}
    }
    private void action(int code){
        int k=code;
        if(k>='a'&&k<='z')k=k-32;
        if(code<0){
            try{if(getGameAction(code)==FIRE) k=' ';}catch(IllegalArgumentException ignored){}
        }
        if(update!=null){
            if(!update.key(k)){update=null;ui.reset();}
            return;
        }
        if(saves!=null){
            if(k<0)try{
                int a=getGameAction(k);
                if(a==UP)k='W';if(a==DOWN)k='S';if(a==LEFT)k='A';if(a==RIGHT)k='D';
            }catch(IllegalArgumentException ignored){}
            busy=true;
            try{if(!saves.key(k,this))saves=null;}
            catch(OutOfMemoryError low){saves=null;ui.message("内存不足，请重启后再试",true);}
            finally{busy=false;}
            return;
        }
        if(settings!=null){
            if(k<0)try{
                int a=getGameAction(k);
                if(a==UP)k='W';if(a==DOWN)k='S';if(a==LEFT)k='A';if(a==RIGHT)k='D';
            }catch(IllegalArgumentException ignored){}
            int result=settings.key(k);
            if(result!=0){
                ui.reset();
                if(result==2){
                    if(play!=null)play.music.applySettings();
                    ui.message("设置已保存，按 G 进入游戏",false);
                }
                settings=null;
            }
            return;
        }
        if(!playing && !demo && atlas==null && !soundOpen && !logOpen){
            if(k<0)try{
                int a=getGameAction(k);
                if(a==UP)k='W';if(a==DOWN)k='S';
            }catch(IllegalArgumentException ignored){}
            k=ui.navigate(k);
            if(k==0)return;
            if(!largeEnough() && "GJTMPA".indexOf(k)>=0){
                ui.message("此功能需要 640 x 400 屏幕",true);return;
            }
            if(k=='Q'){quit=true;return;}
            if(ui.toolsOpen() && (k=='L' || k=='C' || k=='E')){
                busy=true;
                try{
                    if(k=='L')saves=new SaveMenu();
                    else if(k=='C')inspectPack();
                    else diagnostics();
                }catch(SecurityException denied){ui.message("请允许文件访问",true);}
                catch(Exception error){ui.message(k=='C'?"资源检查未通过，请检查游戏版本和文件":"操作失败，请检查空间和权限",true);}
                catch(OutOfMemoryError low){ui.message("内存不足，请重启后再试",true);}
                finally{busy=false;}
                return;
            }
            if(k=='T'){
                if(play!=null && !play.canTrial()){ui.message("请先保存进度并重新启动游戏",false);return;}
                playKey('T');return;
            }
            if((k=='I' || k=='J') && play!=null){ui.message("请先保存进度并重新启动游戏",false);return;}
        }
        if(soundOpen){
            if(k=='X' || k=='Z'){soundOpen=false;ui.reset();}
            else if(k=='A' || k=='D')audio.trace.page=(audio.trace.page+(k=='A'?7:1))%8;
            else if(k==' ')audio.trace.page=0;
            return;
        }
        if(!logOpen && !playing && !demo && atlas==null && k=='Z'){
            audio.trace.open();soundOpen=true;return;
        }
        if(!logOpen && !playing && !demo && atlas==null && k=='O'){
            ui.dismiss();settings=new SettingsMenu(audio);return;
        }
        if(logOpen){
            if(k=='X' || k=='D'){logOpen=false;ui.reset();}
            else log.select(k);
            return;
        }
        if(!playing && !demo && atlas==null && k=='D'){logOpen=true;return;}
        if(!playing && !demo && atlas==null && k=='Y' && audio.muted && audio.enabled!=0){
            if(audio.volume(audio.level==0?65:audio.level,false)){
                if(play!=null)play.music.applySettings();
                ui.message("声音已恢复，按 G 进入游戏",false);
            }else ui.message("保存失败，请按 O 重试",true);
            return;
        }
        if(demo){demoKey(k);return;}
        if(atlas!=null || (!playing && k=='M')){
            if(k<0)try{
                int a=getGameAction(k);
                if(a==UP)k='W';if(a==DOWN)k='S';if(a==LEFT)k='A';if(a==RIGHT)k='D';
            }catch(IllegalArgumentException ignored){}
            atlasKey(k);return;
        }
        if(playing || k=='G' || k=='J'){playKey(k);return;}
        if(k=='U'){ui.dismiss();lab=null;update=new Updater(app);return;}
        if(k=='P'){ui.dismiss();startDemo();return;}
        if(k=='R'){ui.toggleResults();return;}
        if(ui.reading()){
            if(k=='S'){
                busy=true;
                try {saveResults();} finally {busy=false;}
                return;
            }
            if(k!='A' && k!='I' && k!='B' && k!='H' && k!=' ') return;
            ui.dismiss();
            if(k==' ')return;
        }
        if(k!='S') last=code;
        if(k=='A'||k=='B'||k=='I'||k=='S') {
            busy=true;
            try {
                if(k=='A'){autoRun();}
                if(k=='B'){status("Timing both kernels...");ui.compare();}
                if(k=='I'){discardGame();status("Checking PAL_DOS.zip...");ui.message(new DeviceFiles(this).load(),false);}
                if(k=='S'){
                    String info=ui.report(getWidth(),getHeight())+"platform="+System.getProperty("microedition.platform")+"\r\n";
                    status("Saving to device..."); ui.message(DeviceFiles.report(info),false);
                }
            }catch(SecurityException e){ui.message("Device permission denied",true);}
            catch(IOException e){
                if(k=='I' && Dashboard.DATA_PATH.equals(e.getMessage()))ui.packProblem("未找到游戏数据包");
                else ui.message(e.getMessage()==null?"Device I/O error":e.getMessage(),true);
            }
            catch(Exception e){ui.message(e.toString(),true);}
            catch(OutOfMemoryError low){lab=null;ui.message("Low memory, try again",true);}
            finally{busy=false;ui.reset();}
        }
        ui.pressed(k=='S'?last:code,k);
    }
    private RenderLab lab;
    private volatile boolean demo;
    private boolean scroll;
    private int px,py,offset,tick,extra;
    private boolean largeEnough(){return getWidth()>=640 && getHeight()>=400;}
    private void prepareLab() throws IOException {
        if(!largeEnough()) throw new IOException("Need 640 x 400 for the 2x test");
        if(lab==null)lab=new RenderLab(ui.scene(),graph,getWidth(),getHeight());
        lab.prepare();
    }
    protected void keyRepeated(int code){
        int k=upper(code);
        if((playing || settings!=null) && (k=='U' || k=='I' || k=='-' || k=='+'))keyPressed(code);
        else if((demo || atlas!=null || (playing && code<0)) && isDirection(code))keyPressed(code);
    }
    private boolean isDirection(int c){
        if(c>='a' && c<='z')c-=32;
        return c=='W'||c=='S'||c=='A'||c=='D'||c<0;
    }
    private void demoTitle(){
        legend("SAIL    /    "+(scroll?"Scroll":"Fixed")+"    /    Lanterns "+extra,
                "WASD   Move    SPACE   View    F   Lights    P   Back");
    }
    private void demoKey(int k){
        if(k=='P'){demo=false;ui.dismiss();return;}
        if(k==' '){
            if(scroll && offset>0)offset--;
            scroll=!scroll;
            demoTitle();return;}
        if(k=='F' && lab.supported(RenderLab.PLUS8)){
            extra=extra==0?8:extra==8?24:0;
            demoTitle();return;
        }
        if(k<0)try{
            int a=getGameAction(k);
            if(a==UP)k='W'; if(a==DOWN)k='S'; if(a==LEFT)k='A'; if(a==RIGHT)k='D';
        }catch(IllegalArgumentException ignored){}
        if(k=='W')py=Math.max(128,py-4);
        if(k=='S')py=Math.min(176,py+4);
        if(k=='A')px=Math.max(0,px-8);
        if(k=='D')px=Math.min(286,px+8);
    }
    private void legend(String heading,String controls){
        int w=getWidth(),h=getHeight(),pad=(h-400)/2;
        fill(0,0,w,h,0x091525);
        if(pad>=line()){
            text(heading,16,(pad-line())/2,0x74eed7);
            text(controls,16,h-pad+(pad-line())/2,0xeff4ff);
        }
        flushGraphics();
    }
    private void startDemo(){
        try{
            prepareLab();
            if(!lab.supported(RenderLab.STREAM))throw new IOException("Background cache unavailable");
            scroll=true;px=138;py=151;offset=tick=0;
            extra=lab.supported(RenderLab.PLUS8)?8:0;
            demoTitle();
            demo=true;
        }catch(Exception failure){ui.message(failure.toString(),true);}
        catch(OutOfMemoryError low){ui.message("Low memory for demo",true);}
    }
    private void sail(){
        long start=System.currentTimeMillis();
        lab.drawAt(RenderLab.STREAM,tick,offset,px,py,extra);
        flushGraphics(lab.x,lab.y,lab.width,lab.height);
        tick=(tick+1)&0x00ffffff;
        if(scroll)offset=(offset+1)%10752000;
        int ms=(int)(System.currentTimeMillis()-start);
        if(ms>=0 && ms<33)sleep(33-ms);else Thread.yield();
    }
    private void checkRun()throws IOException{
        if(stopped()||!active||!shown||resuming)throw new IOException("Test interrupted");
    }
    private void measure(int pass,int mode,int index,FrameStats stats,StringBuffer report)throws IOException{
        checkRun();
        String name=RenderLab.LABEL[mode];
        if(!lab.supported(mode)){report.append(name).append(" skipped / memory or graphics unavailable\r\n");return;}
        legend("2x    /    "+index+" of 12     "+name,BuildInfo.NAME+"     /     Keep in foreground");
        lab.reset();
        int first=pass==0?0:80;
        // Fill the initial viewport before timing any incremental updates.
        for(int t=0;t<2;t++){
            lab.draw(mode,first+t);
            flushGraphics(lab.x,lab.y,lab.width,lab.height);
        }
        int count=0;
        long start=System.currentTimeMillis(),a=start;
        do{
            checkRun();
            lab.draw(mode,first+2+count);
            flushGraphics(lab.x,lab.y,lab.width,lab.height);
            long end=System.currentTimeMillis();
            Thread.yield();
            long now=System.currentTimeMillis();
            if(lab.prepareEnd<a||lab.paintEnd<lab.prepareEnd||end<lab.paintEnd||now<end||now-a>60000)
                throw new IOException("Clock changed");
            stats.record((int)(lab.prepareEnd-a),(int)(lab.paintEnd-lab.prepareEnd),
                    (int)(end-lab.paintEnd),(int)(now-a),lab.width*lab.height,lab.calls);
            stats.refill(lab.refills,(int)(now-a));
            count++;a=now;
        }while(a-start<1500);
        report.append("pass=").append(pass+1).append(" mode=").append(name)
            .append(" frames=").append(count).append(" elapsed_ms=").append(a-start).append("\r\n");
    }
    private void autoRun()throws IOException{
        boolean before=ui.single(),fast=ui.turbo();
        String[] rows=new String[7];
        rows[0]="2x    /    640 x 400    /    P95 in ms";
        try{
            ui.mode(false,true);
            status("CPU check  /  preparing 2x test");
            ui.compare();
            StringBuffer text=new StringBuffer(BuildInfo.NAME+" "+BuildInfo.VERSION+"  /  STREAM AUTO\r\n");
            text.append("platform=").append(System.getProperty("microedition.platform")).append("\r\n");
            text.append("canvas=").append(getWidth()).append("x").append(getHeight())
                .append(" viewport=640x400 zoom=2\r\n");
            text.append(ui.cpuResult()).append("\r\n");
            text.append("before=").append(ui.systemLine()).append("\r\n");
            prepareLab();
            text.append("ring_672x400=").append(lab.supported(RenderLab.STREAM)?"OK":"FAIL");
            text.append(" sprites=").append(lab.supported(RenderLab.PLUS8)?"OK":"FAIL");
            text.append(" image_640x400=").append(lab.supported(RenderLab.CACHE)?"OK":"FAIL").append("\r\n");
            text.append("ready=").append(ui.systemLine()).append("\r\n");
            text.append("2 x 1500 ms per mode, forward then reverse, 2 warmup frames per pass\r\n");
            FrameStats[] stats=new FrameStats[6];
            for(int i=0;i<6;i++)stats[i]=new FrameStats();
            for(int p=0;p<2;p++)for(int i=0;i<6;i++){
                int m=p==0?i:5-i;
                measure(p,m,1+i+p*6,stats[m],text);
            }
            checkRun();
            text.append("\r\n");
            for(int i=0;i<6;i++){
                FrameStats s=stats[i];
                text.append(s.report(RenderLab.LABEL[i]));
                rows[i+1]=s.count()==0?"skipped":s.fps()+" fps    /    "+s.tail()+" ms";
            }
            text.append("after=").append(ui.systemLine()).append("\r\n");
            lastReport=text.toString();lastMetrics=rows;
        }finally{ui.mode(before,fast);}
        status("Saving to device...");
        saveResults();
    }
    private final MenuText labels=new MenuText();
    public int width(String s){return labels.run(null,font,s,0,0,0);}
    private Image heading;
    public void heading(int x,int y){
        if(heading==null)try{heading=Image.createImage("/title.png");}
        catch(IOException missing){}catch(OutOfMemoryError low){}
        if(heading!=null)graph.drawImage(heading,x,y,Graphics.TOP|Graphics.LEFT);
        else text("仙剑奇侠传",x+90,y+30,0xffda96);
    }
    public int line(){return font.getHeight();}
    public void text(String s,int x,int y,int color){
        labels.run(graph,font,s,x,y,color);
    }
    public void fill(int x,int y,int w,int h,int color){
        graph.setColor(color);graph.fillRect(x,y,w,h);
    }
    public void blit(int[] p,int x,int y,int w,int h){graph.drawRGB(p,0,w,x,y,w,h,false);}
    private void refresh(){
        if(!shown || !active || stopped())return;
        ui.resume=play!=null;
        ui.soundHint=audio.enabled==0?"音乐和音效已关，按 O 设置":
            audio.muted?"已静音，按 Y 恢复声音":null;
        ui.draw(this,getWidth(),getHeight());flushGraphics();
    }
    void status(String value){
        if(saves!=null){
            if(foreground()){
                fill(0,0,getWidth(),getHeight(),0x091525);
                text(value,(getWidth()-width(value))/2,getHeight()/2,0xffda96);flushGraphics();
            }
        }else{ui.message(value,false);refresh();}
    }
    private static void sleep(int duration){
        try{Thread.sleep(duration);}catch(InterruptedException ignored){}
    }
    // Check input, visibility and the deadline under the same lock as the
    // event callbacks. A key arriving during a paint must not be lost.
    private synchronized void rest(long at,int down){
        if(!foreground() || resuming || amount!=0 || heldKey!=down)return;
        long delay=at==0?0:at-System.currentTimeMillis();
        if(at!=0 && delay<=0)return;
        try{wait(delay);}catch(InterruptedException ignored){}
    }
    private synchronized boolean awaitDisplay(){
        while(!stopped() && (!active || !shown)){
            if(playing)play.music.request(play.cue(),false);
            try{wait();}catch(InterruptedException ignored){}
        }
        boolean resumed=resuming;
        resuming=false;
        return resumed;
    }
    private static final int IDLE_MS=120000;
    private long lastInput;
    private long frameBegin;
    private void presentPlay()throws IOException{
        long begin=frameBegin;
        int fade=play.story.battleFade;
        boolean entry=log.waitingForScreen() && play.story.ui.mode==7;
        boolean firstFrame=entry && log.firstFrame();
        if(firstFrame)log.event(BattleLog.PAINT,fade);
        long tick=System.currentTimeMillis();
        play.paint(graph,getWidth(),getHeight());
        long painted=System.currentTimeMillis();
        if(ui.monitor)performance(begin,painted);
        if(firstFrame)log.event(BattleLog.FLUSH,fade);
        flushGraphics();
        long end=System.currentTimeMillis();
        audio.trace.frame((int)(tick-begin),(int)(painted-tick),(int)(end-painted),end);
        play.battlePresented=play.story.ui.mode==7 && play.returnFade==0;
        if(entry && (firstFrame || fade==0))log.presented(fade);
        if(play.awaitEntry)play.shown(foreground());
    }
    public void run(){
        ui.init();
        log.load();
        audio.load();
        while(!stopped()){
            boolean resumed=awaitDisplay();
            if(stopped())break;
            if(resumed){
                ui.reset();dirty=true;
                if(playing){play.resume();resetSample();}
                if(demo){
                    lab.reset();
                    demoTitle();
                }
            }
            int code=take();
            if(code!=0)action(code);
            if(!foreground())continue;
            long now=System.currentTimeMillis();
            if(resumed || code!=0 || lastInput==0 || now<lastInput)lastInput=now;
            long idle=now-lastInput;
            if(saves!=null){
                saves.draw(this,getWidth(),getHeight());
                flushGraphics();rest(0,heldKey);continue;
            }
            if(settings!=null){
                settings.draw(this,getWidth(),getHeight());
                flushGraphics();rest(0,heldKey);continue;
            }
            if(soundOpen){
                audio.trace.draw(this,getWidth(),getHeight());
                flushGraphics();rest(0,heldKey);continue;
            }
            if(logOpen){
                log.draw(this,getWidth(),getHeight());
                flushGraphics();rest(0,heldKey);continue;
            }
            if(update!=null){
                if(update.paint(this,getWidth(),getHeight(),resumed || code!=0))flushGraphics();
                rest(update.nextPaint(),heldKey);continue;
            }
            if(playing){
                try{
                    int down=heldKey;
                    if(down!='W')play.release('W');
                    if(down!='A')play.release('A');
                    if(down!='S')play.release('S');
                    if(down!='D')play.release('D');
                    if(idle>=IDLE_MS && play.canRest()){
                        play.music.request(play.cue(),false);
                        rest(0,down);continue;
                    }
                    frameBegin=now;
                    boolean redraw=play.tick(now);
                    int area=play.soundArea();
                    audio.trace.context(area,play.scene,now);
                    play.scoreFrame(foreground());
                    if(redraw)presentPlay();
                    if(log.recording() && play.returnFade==0 && play.story.battleFade==0 && play.story.ui.mode!=7)
                        log.finish(BattleLog.END,play.battleResult);
                    long next=play.nextTick(now);
                    // Even a slow LCD flush must leave time for the OS. A
                    // key event interrupts rest() without waiting for this gap.
                    if(redraw && (play.story.effects.dissolving!=0 || play.returnFade!=0 || play.story.battleFade!=0 || play.story.ui.mode==7))
                        next=Math.max(next,System.currentTimeMillis()+6);
                    if(idle<IDLE_MS)next=Math.min(next,lastInput+IDLE_MS);
                    else if(play.canRest())continue;
                    rest(next,down);
                    continue;
                }catch(Exception e){log.finish(BattleLog.ERROR,3);playFailure("Walk: "+e.getMessage());}
                catch(OutOfMemoryError e){log.finish(BattleLog.LOW,3);playFailure("Out of memory");}
            }
            if(atlas!=null){
                if(!dirty){rest(0,heldKey);continue;}
                try{atlas.paint(graph,getWidth(),getHeight());flushGraphics();dirty=false;continue;}
                catch(Exception e){atlas=null;ui.message("Map: "+e.getMessage(),true);}
                catch(OutOfMemoryError e){mapCache=null;atlas=null;ui.message("Map memory low",true);}
            }
            if(demo){
                if(idle>=IDLE_MS){rest(0,heldKey);continue;}
                try{sail();continue;}
                catch(RuntimeException e){demo=false;ui.message("Demo unavailable",true);}
                catch(OutOfMemoryError low){demo=false;lab=null;ui.message("Low memory",true);}
            }
            refresh();
            // Background art briefly moves on the launcher. Only an explicit
            // performance display should keep measuring frame times.
            if(!ui.measuring() || idle>=30000){
                rest(ui.launcher() && idle<2000?now+83:0,heldKey);
                continue;
            }
            long end=System.currentTimeMillis();
            int used=(int)(end-now);
            ui.sample(end,used);
            if(!ui.turbo() && used<33)sleep(Math.min(33,33-used));else Thread.yield();
        }
        audio.trace.save(audio.output,audio.streamStage);
        log.finish(quit?BattleLog.QUIT:BattleLog.CLOSED,0);
        cancelUpdate();atlas=null;discardGame();
        if(quit&&!stop) app.exit();
    }
}
