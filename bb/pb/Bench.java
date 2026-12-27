package pb;
import javax.microedition.lcdui.*;
import javax.microedition.lcdui.game.GameCanvas;
import java.io.IOException;

final class Bench extends GameCanvas implements Runnable, Dashboard.Screen {
    private final PALBerry app;
    private final Dashboard ui=new Dashboard();
    private final Font font=selectFont();
    private static Font selectFont() {
        Font f=Font.getFont(Font.FACE_SYSTEM,Font.STYLE_PLAIN,Font.SIZE_LARGE);
        if(f.getHeight()<=28 && f.stringWidth("M  Map    I  Import    U  OTA    H  Help    Q  Exit")<604)return f;
        f=Font.getFont(Font.FACE_SYSTEM,Font.STYLE_PLAIN,Font.SIZE_MEDIUM);
        if(f.getHeight()<=28 && f.stringWidth("M  Map    I  Import    U  OTA    H  Help    Q  Exit")<604)return f;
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
    Bench(PALBerry m){
        super(false);
        app=m;
        setFullScreenMode(true);
        graph=getGraphics();graph.setFont(font);
    }
    synchronized void activate(boolean flag){
        active=flag;resuming=true;
        if(!started){started=true;new Thread(this).start();}
    }
    protected void showNotify(){shown=true;resuming=true;}
    protected void hideNotify(){shown=false;resuming=true;}
    void stopNow(){stop=true;}
    boolean stopped(){return stop||quit;}
    protected synchronized void keyPressed(int code){
        if(code=='q'||code=='Q'){quit=true;return;}
        if(amount<queue.length && !busy){queue[(first+amount++)%queue.length]=code;}
    }
    private synchronized int take(){
        if(amount==0)return 0;
        int code=queue[first];first=(first+1)%queue.length;amount--;return code;
    }
    private volatile Atlas atlas;
    private boolean dirty;
    private void atlasKey(int k){
        busy=true;
        try{
            if(atlas==null){
                if(!largeEnough())throw new IOException("Need 640 x 400");
                ui.dismiss();lab=null;status("Opening map...");
                atlas=new Atlas();
            }else if(!atlas.key(k)){
                atlas=null;ui.message("M   Browse maps      U   OTA",false);ui.reset();
            }
            dirty=true;
        }catch(Exception e){atlas=null;ui.message("Map: "+e.getMessage(),true);}
        catch(OutOfMemoryError e){atlas=null;ui.message("Not enough memory for map",true);}
        finally{busy=false;}
    }
    private void updatePage(){
        ui.dismiss();
        try{
            boolean close=app.platformRequest("https://palberry.berry-slug-3696.chatgpt.site/");
            ui.message(close?"Press Q to open the OTA page":"Opening OTA in browser",false);
        }catch(Exception e){ui.message("OTA browser unavailable",true);}
    }
    private void action(int code){
        int k=code;
        if(k>='a'&&k<='z')k=k-32;
        if(code<0){
            try{if(getGameAction(code)==FIRE) k=' ';}catch(IllegalArgumentException ignored){}
        }
        if(demo){demoKey(k);return;}
        if(atlas!=null || k=='M'){
            if(k<0)try{
                int a=getGameAction(k);
                if(a==UP)k='W';if(a==DOWN)k='S';if(a==LEFT)k='A';if(a==RIGHT)k='D';
            }catch(IllegalArgumentException ignored){}
            atlasKey(k);return;
        }
        if(k=='U'){updatePage();return;}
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
                if(k=='I'){status("Checking PAL_DOS.zip...");ui.message(new DeviceFiles(this).load(),false);}
                if(k=='S'){
                    String info=ui.report(getWidth(),getHeight())+"platform="+System.getProperty("microedition.platform")+"\r\n";
                    status("Saving to device..."); ui.message(DeviceFiles.report(info),false);
                }
            }catch(SecurityException e){ui.message("Device permission denied",true);}
            catch(IOException e){ui.message(e.getMessage()==null?"Device I/O error":e.getMessage(),true);}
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
    protected void keyRepeated(int code){if((demo || atlas!=null) && isDirection(code))keyPressed(code);}
    private boolean isDirection(int c){
        if(c>='a' && c<='z')c-=32;
        return c=='W'||c=='S'||c=='A'||c=='D'||c<0;
    }
    private void demoTitle(){
        legend("SAIL    /    "+(scroll?"Scroll":"Fixed")+"    /    Lanterns "+extra,
                "WASD   Move    SPACE   View    F   Lights    P   Back");
    }
    private void demoKey(int k){
        if(k=='P'){demo=false;ui.reset();ui.message("A   Auto     P   Sail     H   Help",false);return;}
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
    public int width(String s){return font.stringWidth(s);}
    public int line(){return font.getHeight();}
    public void text(String s,int x,int y,int color){
        graph.setColor(color);graph.drawString(s,x,y,Graphics.LEFT|Graphics.TOP);
    }
    public void fill(int x,int y,int w,int h,int color){
        graph.setColor(color);graph.fillRect(x,y,w,h);
    }
    public void blit(int[] p,int x,int y,int w,int h){graph.drawRGB(p,0,w,x,y,w,h,false);}
    private void refresh(){
        if(!shown || !active || stopped())return;
        ui.draw(this,getWidth(),getHeight());flushGraphics();
    }
    void status(String value){ui.message(value,false);refresh();}
    private static void sleep(int duration){
        try{Thread.sleep(duration);}catch(InterruptedException ignored){}
    }
    public void run(){
        ui.init();
        while(!stopped()){
            if(!active || !shown){sleep(90);continue;}
            if(resuming){
                resuming=false;ui.reset();dirty=true;
                if(demo){
                    lab.reset();
                    demoTitle();
                }
            }
            int code=take();
            if(code!=0)action(code);
            if(atlas!=null){
                if(!dirty){sleep(20);continue;}
                try{atlas.paint(graph,getWidth(),getHeight());flushGraphics();dirty=false;continue;}
                catch(Exception e){atlas=null;ui.message("Map: "+e.getMessage(),true);}
                catch(OutOfMemoryError e){atlas=null;ui.message("Map memory low",true);}
            }
            if(demo){
                try{sail();continue;}
                catch(RuntimeException e){demo=false;ui.message("Demo unavailable",true);}
                catch(OutOfMemoryError low){demo=false;lab=null;ui.message("Low memory",true);}
            }
            if(ui.reading()){refresh();sleep(100);continue;}
            long start=System.currentTimeMillis();
            refresh();
            long end=System.currentTimeMillis();
            int used=(int)(end-start);
            ui.sample(end,used);
            if(!ui.turbo() && used<33)sleep(Math.min(33,33-used));else Thread.yield();
        }
        if(quit&&!stop) app.exit();
    }
}
