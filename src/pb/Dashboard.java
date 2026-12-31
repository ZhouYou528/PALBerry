package pb;


/** The device and desktop preview share the exact same rendering and controls. */
public final class Dashboard {
    public interface Screen extends Scene.Target {
        void fill(int x,int y,int w,int h,int color);
        void text(String value,int x,int y,int color);
        int width(String value);
        int line();
        void heading(int x,int y);
        void blit(int[] p,int x,int y,int w,int h);
    }
    private static final int BG=0x091525, FG=0xeff4ff, MUTED=0xa0b8ce, MINT=0x74eed7, GOLD=0xffda96;
    static final String DATA_FOLDER="PALBerry/", DATA_NAME="PAL_DOS.zip";
    static final String DATA_PATH="Device/"+DATA_FOLDER+DATA_NAME;
    private String packTitle;
    private Scene scene;
    public Scene scene(){if(scene==null)scene=new Scene();return scene;}
    void releaseScene(){scene=null;}
    private final int[] frames=new int[128];
    private int sample, tick, count, hz, lastKey;
    private String result="CPU not run";
    private long epoch;
    private boolean single, turbo, help, details;
    private String fps="-- fps", tail="P95 -- ms", heap="", key="KEY --";
    private String zip="ZIP pending",cpu="G   Yuhang   /   Walk and talk",note="";
    private boolean err;
    String soundHint;
    private boolean reading, saved;
    private String[] metrics;
    private String saveStatus="";
    public String systemLine(){
        updateHeap();
        return heap+"    /    "+zip;
    }
    public void showResults(String[] rows,String status,boolean ok){
        metrics=rows; saveStatus=status; saved=ok; help=false; reading=true;
    }
    boolean toolsOpen(){return help;}
    public boolean reading(){return reading;}
    public void dismiss(){home();}
    public void toggleResults(){
        if(metrics==null){message("暂无报告，按 A 运行性能测试",false);help=true;return;}
        reading=!reading;help=false;reset();
    }
    public void reset(){epoch=0;count=sample=0;fps="-- fps";tail="P95 -- ms";}
    public void mode(boolean one,boolean fast){
        single=one; turbo=fast; help=false;reset();
    }
    public boolean single(){return single;}
    public String cpuResult(){return cpu+"  /  "+result;}
    public void message(String text, boolean error){packTitle=null;note=text;err=error;}
    void packProblem(String title){
        message(title+"  "+DATA_PATH,true);
        packTitle=title;
    }
    public void pressed(int code, int action) {
        lastKey=code;
        key="KEY "+code;
        if(action=='H') help=!help;
        if(action=='V') details=!details;
        if(action=='F'){turbo=!turbo; reset();}
        if(action==' '){single=!single;reset();}
    }
    public boolean turbo(){return turbo;}
    public boolean measuring(){
        return !reading && !help && (single || details || turbo);
    }
    public boolean launcher(){return !reading && !help && !measuring();}
    public void init(){
        try {new Sample().check();zip="ZIP OK";}
        catch(Exception e){zip="ZIP FAIL";}
        updateHeap();
    }
    private void updateHeap(){
        Runtime r=Runtime.getRuntime();
        heap=(r.freeMemory()/1024)+" KiB free";
    }
    public void compare(){
        int j=7,c=7,n=0, seed=0x5730;
        // Pick a common workload before measuring. Repeat both kernels equally.
        long begin=System.currentTimeMillis();
        do {
            j=Kernel.javaRun(j,2048); c=Kernel.translatedRun(c,2048); n++;
        } while(n<4096 && System.currentTimeMillis()-begin<120);
        if(j!=c){cpu="C != Java";message("Warmup mismatch",true);return;}
        int loops=Math.min(32768,n*4);
        j=c=seed;
        long a=System.currentTimeMillis();
        for(int i=0;i<loops;i++) j=Kernel.javaRun(j,2048);
        long b=System.currentTimeMillis();
        for(int i=0;i<loops;i++) c=Kernel.translatedRun(c,2048);
        long d=System.currentTimeMillis();
        cpu=(c==j?"OK":"MISMATCH")+"  Java "+(b-a)+"   C "+(d-b)+" ms";
        result=(loops*2048)+" steps  /  result "+c;
        message(result, j!=c);
        reset();
    }
    public void sample(long end,int ms) {
        if(epoch==0){epoch=end;return;}
        frames[sample++&127]=Math.min(60000,Math.max(0,ms));
        count++;
        long elapsed=end-epoch;
        if(elapsed>=1000){
            hz=(int)((count*1000L+elapsed/2)/elapsed);
            fps=hz+" fps"; epoch=end;count=0;
            int size=Math.min(128,sample);
            int below=0,above=60000;
            while(below<above){
                int pivot=(below+above)/2, k=0;
                for(int i=0;i<size;i++) if(frames[i]<=pivot) k++;
                if(k*100>=size*95) above=pivot; else below=pivot+1;
            }
            tail="P95 "+above+" ms";
            updateHeap();
        }
    }
    public String report(int w,int h){
        Runtime r=Runtime.getRuntime();
        return BuildInfo.NAME+" "+BuildInfo.VERSION+"\r\ncanvas="+w+"x"+h+" scale="+scale(w,h)+"\r\n"
          +"mode="+(turbo?"uncapped":"30 cap")+"\r\n"
          +fps+" "+tail+" (active frame)\r\nheapTotal="+r.totalMemory()+" heapFree="+r.freeMemory()
          +"\r\nkey="+lastKey+"\r\n"+cpu+"\r\n"+result+"\r\n"+zip+"\r\n"+(result.equals(note)?"":note)+"\r\n";
    }
    private int scale(int w,int h){return !single && w>=640 && h>=400?2:1;}
    private static void fit(Screen g,String s,int x,int y,int max,int color){
        if(g.width(s)>max){
            int hi=s.length(),lo=0;
            while(lo<hi){
                int m=(lo+hi+1)/2;
                if(g.width(s.substring(0,m)+"...")<=max) lo=m; else hi=m-1;
            }
            s=s.substring(0,lo)+"...";
        }
        g.text(s,x,y,color);
    }
    private void drawResults(Screen g,int w,int h) {
        int line=g.line(), pad=w/28, gap=Math.max(1,(h-line*10)/14);
        int y=gap, x=pad+10, room=w-2*x;
        g.fill(0,0,w,h,BG);
        fit(g,BuildInfo.NAME+"     /     RESULTS",pad,y,w-2*pad,MINT);
        y+=line+gap;
        fit(g,metrics[0],pad,y,w-2*pad,MUTED);
        y+=line+gap;
        int col=Math.max(w/4,g.width("Stream   ")+12);
        for(int i=0;i<6;i++){
            int color=i<2?MINT:i<4?GOLD:0x9ac0ff;
            g.fill(pad,y,w-2*pad,line+gap,0x12263b);
            g.fill(pad,y,3,line+gap,color);
            fit(g,RenderLab.LABEL[i],x,y+gap/2,col-4,color);
            fit(g,metrics[i+1],x+col,y+gap/2,room-col,FG);
            y+=line+gap+((i&1)==1?gap/2:1);
        }
        fit(g,saveStatus,pad,y+gap/2,w-2*pad,saved?MINT:0xffa497);
        fit(g,"R  Back     S  Save again     A  Retest     Q  Exit",pad,h-line-gap,w-2*pad,MUTED);
    }
    static void frame(Screen g,int x,int y,int w,int h){
        g.fill(x+5,y+5,w,h,0x1d1011);
        g.fill(x,y,w,h,0x4c1610);
        g.fill(x+3,y+3,w-6,h-6,0xc69766);
        g.fill(x+5,y+5,w-10,h-10,0x611f17);
        for(int i=0;i<4;i++){
            int u=x+((i&1)==0?7:w-19),v=y+(i<2?7:h-19);
            g.fill(u,v,12,12,0xc69766);g.fill(u+2,v+2,8,8,0x611f17);
            g.fill(u+5,v+5,2,2,0xffdda1);
        }
    }
    private static final String HOME="GOUHQ", ADVANCED="高级功能";
    private static final String[] MAIN={"进入游戏","声音设置","检查更新",ADVANCED,"退出游戏"};
    private static final String[] TITLES={ADVANCED,"资源管理","运行诊断","机型测试"};
    private static final String[] KEYS={"LCFN","CIJ","VDZK","TMPVABRK"};
    private static final String[][] ROWS={
        {"存档管理","资源管理","运行诊断","机型测试"},
        {"检查资源包","导入资源","从目录启动"},
        {"游戏性能监视","战斗日志","声音日志","导出诊断报告"},
        {"余杭试走","浏览地图","行船演示","性能监视","性能测试","运算测试","查看报告","保存摘要"}
    };
    private static final String[][] TIPS={
        {"备份、恢复或导出已保存的进度","查看路径、检查或导入资源","查看游戏帧率、战斗及声音记录","试走、地图、演示和性能对比工具"},
        {"检查 ZIP 版本及核心资源","将 ZIP 解压到新的导入目录","用导入目录，部分声音受限"},
        {"在游戏中显示帧率、耗时和可用内存","查看战斗过程和供电记录","查看配乐启动耗时和音效记录","将机型、性能和日志摘要保存到本机"},
        {"余杭试走和试战，不写主线自动档","自由查看已加载或导入的地图","控制小船，体验画面滚动和灯笼效果","查看演示帧率、可用内存和按键",
         "测试六种绘图方式并自动保存报告","对比两种计算方式的结果和用时","回看本次启动后最近的性能测试","将当前设备和性能摘要另存为文本"}
    };
    private int cursor,tool,section;
    boolean resume,monitor;
    private void home(){
        help=details=single=turbo=reading=false;
        cursor=tool=section=0;message("",false);reset();
    }
    private void page(int n,int focus){
        section=n;tool=focus;help=true;message("",false);
    }
    // Keep letter shortcuts available after H on older test devices.
    int navigate(int k){
        if(packTitle!=null){
            message("",false);
            if(k==' ')return 'G';
            if(k=='X')return 0;
        }
        if(k=='X' && help && section>0){page(0,section);return 0;}
        if(k=='X' || k=='H' && help){home();return 0;}
        if(k=='H'){home();page(0,0);return 0;}
        if(reading || measuring())return k;
        if(k=='G' || k=='O' || k=='U' || k=='Y')return k;
        if(k=='W' || k=='S'){
            int d=k=='S'?1:-1,n=KEYS[section].length();
            if(help)tool=(tool+d+n)%n;
            else cursor=(cursor+d+HOME.length())%HOME.length();
            message("",false);return 0;
        }
        if(k==' '){
            k=help?KEYS[section].charAt(tool):HOME.charAt(cursor);
            if(k=='H'){page(0,0);return 0;}
            if(!help)return k;
        }
        if(!help)return k=='Q'?k:0;
        int index=KEYS[section].indexOf(k);
        if(section==0 && index>0){page(index,0);return 0;}
        if(index<0 && section!=0)return 0;
        if(index<0 && "TMIJDZPVABRK".indexOf(k)<0)return 0;
        if(index>=0)tool=index;
        message("",false);
        if(k=='V' && section==2){monitor=!monitor;return 0;}
        if(k=='K' && section==2)return 'E';
        if(k=='V' || k=='A' || k=='B'){help=false;details=k!='V';}
        return k=='K'?'S':k;
    }
    private static void center(Screen g,String s,int x,int y,int color){
        g.text(s,x-g.width(s)/2,y,color);
    }
    private static void rule(Screen g,int x,int y,int w){
        int mid=x+w/2;
        g.fill(x,y,mid-x-10,1,0x937551);
        g.fill(mid+10,y,x+w-mid-10,1,0x937551);
        for(int i=-4;i<=4;i++){
            int d=4-Math.abs(i);
            g.fill(mid-d,y+i,2*d+1,1,GOLD);
        }
    }
    private static void option(Screen g,int x,int y,int w,int h,String key,String label,boolean chosen){
        if(chosen){
            g.fill(x,y,w,h,0xf6d590);
            g.fill(x+2,y+2,w-4,h-4,0xffe6af);
        }
        int ink=chosen?0x172038:0xfff1d5;
        int ty=y+(h-g.line())/2;
        center(g,key,x+27,ty,chosen?0x683c26:0xebb979);
        g.fill(x+52,y+9,1,h-18,chosen?0xb38a55:0x535065);
        g.text(label,x+76,ty,ink);
        if(chosen)for(int j=-4;j<=4;j++)g.fill(x+w-20,y+h/2+j,5-Math.abs(j),1,0x89462c);
    }
    private void start(Screen g,int left,int top,int w,int h){
        int x=left+64,y=top+105;
        g.fill(0,0,w,top,0x10152e);
        g.fill(0,top+400,w,h-top-400,0x09162a);
        g.heading(left+14,top-12);
        g.fill(x-5,y-7,244,240,0x101932);
        g.fill(x-4,y-6,242,238,0xaf8859);
        g.fill(x-3,y-5,240,236,0x131d34);
        for(int i=0;i<MAIN.length;i++){
            option(g,x,y+46*i,234,42,HOME.substring(i,i+1),i==0 && resume?"继续游戏":MAIN[i],cursor==i);
        }
        String notice=err || note.length()>0?note:soundHint;
        if(notice!=null && notice.length()>0){
            g.fill(left+10,top+349,620,43,0x101932);
            fit(g,notice,left+24,top+370-g.line()/2,590,err?0xffb096:GOLD);
        }
        int foot=top+400+(h-top-400-g.line())/2;
        g.text("W / S  选择     空格  确认",left+28,foot,MUTED);
        g.text("v"+BuildInfo.VERSION,left+612-g.width("v"+BuildInfo.VERSION),foot,MUTED);
    }
    // Smaller devices can still collect profiles before the gameplay viewport
    // has been ported. The game and its fixed 2x benchmarks retain their guard.
    private void compact(Screen g,int w,int h){
        int box=Math.min(w-28,328),x=(w-box)/2,step=Math.min(52,(h-80)/5);
        int top=(h-5*step)/2;
        g.fill(0,0,w,h,BG);
        center(g,"仙剑奇侠传",w/2,(top-g.line())/2,GOLD);
        for(int i=0;i<MAIN.length;i++)
            option(g,x,top+step*i,box,step-3,HOME.substring(i,i+1),MAIN[i],cursor==i);
        String hint=note.length()>0?note:"W/S 选择   空格 确认    v"+BuildInfo.VERSION;
        fit(g,hint,Math.max(12,(w-g.width(hint))/2),h-(top+g.line())/2,w-24,err?0xffb096:MUTED);
    }
    // Keep the file name intact even if a device has a wider system font.
    private static void packPath(Screen g,int w,int y,int cap){
        if(g.width(DATA_PATH)<=cap)center(g,DATA_PATH,w/2,y,MINT);
        else{
            int line=Math.max(24,g.line());
            center(g,"Device/"+DATA_FOLDER,w/2,y-line/2,MINT);
            center(g,DATA_NAME,w/2,y+(line+1)/2,MINT);
        }
    }
    private void packGuide(Screen g,int w,int h){
        int height=Math.min(h,432),top=(h-height)/2,mid=w/2;
        int span=Math.min(w-36,530),left=(w-span)/2;
        g.fill(0,0,w,h,BG);
        center(g,packTitle,mid,top+height/12-g.line()/2,GOLD);
        rule(g,left,top+height/6,span);
        center(g,"Files  >  File Folders  >  Device",mid,top+height/4-g.line()/2,FG);
        center(g,w<440?"内置存储新建 PALBerry":"在内置存储新建 PALBerry 文件夹",mid,top+height*3/8-g.line()/2,FG);
        packPath(g,w,top+height*13/24-g.line()/2,w-24);
        center(g,"保留 ZIP 文件，请勿解压",mid,top+height*17/24-g.line()/2,MUTED);
        rule(g,left,top+height*5/6,span);
        center(g,w>=640 && h>=400?"G  进入游戏     X  返回":"X  返回",mid,top+height*11/12-g.line()/2,FG);
    }
    private void tools(Screen g,int w,int h){
        int width=Math.min(640,w),left=(w-width)/2,height=Math.min(480,h),top=(h-height)/2;
        int pad=width/14, head=height/6, foot=height*7/8;
        g.fill(0,0,w,h,BG);
        center(g,TITLES[section],w/2,top+(head-g.line())/2,GOLD);
        if(section==3 && width>=480){
            String memory=Runtime.getRuntime().freeMemory()/1024+" KiB";
            int y=top+(head-g.line())/2;
            g.text(w+" x "+h,left+pad,y,MUTED);
            g.text(memory,left+width-pad-g.width(memory),y,MUTED);
        }
        rule(g,left+pad,top+head,width-2*pad);
        int step=(foot-head-(height>=320?58:42))/4;
        int col=section==3 && width>=480?2:1,box=(width-pad*2)/col-12;
        int first=section==3 && col==1?tool/4*4:0;
        int end=Math.min(first+col*4,ROWS[section].length);
        int start=top+head+(height>=320?10:5)+(4-(end-first)/col)*step/2;
        if(section==1){
            int above=head+4,below=foot-(height>=320?48:36);
            int lines=height>=320 || g.width(DATA_PATH)>width-24?2:1;
            int line=Math.max(24,g.line());
            start=top+above+lines*line+4;
            step=(top+below-start)/3;
            if(lines==2 && g.width(DATA_PATH)<=width-24)
                center(g,"内置存储，ZIP 无需解压",w/2,top+above+(line-g.line())/2,MUTED);
            int pathY=g.width(DATA_PATH)>width-24?line:lines*line-line/2;
            packPath(g,w,top+above+pathY-g.line()/2,width-24);
        }
        for(int i=first;i<end;i++){
            int x=left+pad+6+(i-first)/4*(box+12),y=start+i%4*step;
            String label=section==2 && i==0 && width<430?"监视":ROWS[section][i];
            option(g,x,y,box,step-5,KEYS[section].substring(i,i+1),label,tool==i);
            if(col==1){
                String suffix=section==2 && i==0?(monitor?"已开启":"已关闭"):section==0 && tool!=i?">":"";
                g.text(suffix,x+box-36-g.width(suffix),y+(step-5-g.line())/2,tool==i?0x683c26:MUTED);
            }
        }
        String hint=note.length()>0?note:TIPS[section][tool];
        int cap=width-32;
        fit(g,hint,(w-Math.min(cap,g.width(hint)))/2,top+foot-(height>=320?43:32),cap,err?0xffb096:MUTED);
        rule(g,left+pad,top+foot,width-2*pad);
        center(g,w<480?"W/S 选择  空格 确认  X 返回":"W / S  选择     空格  确认     X  返回",w/2,top+foot+(height-foot-g.line())/2,FG);
    }
    public void draw(Screen g,int w,int h){
        if(packTitle!=null){packGuide(g,w,h);return;}
        if(help){tools(g,w,h);return;}
        if(reading){drawResults(g,w,h);return;}
        if(launcher() && (w<640 || h<460)){compact(g,w,h);return;}
        int scale=scale(w,h), left=(w-320*scale)/2, top=(h-200*scale)/2;
        g.fill(0,0,w,h,BG);
        scene().render(tick++ & 0x7fffffff,!launcher());
        scene.paint(g,left,top,scale);
        if(launcher()){
            start(g,left,top,w,h);return;
        }
        int l=g.line(), bar=Math.max(28,l+10), pad=Math.max(8,w/40);
        int by=(bar-l)/2;
        if(top<bar) {
            g.fill(0,0,w,bar,BG);g.fill(0,h-bar,w,bar,BG);
        }
        String info=scale+"x  /  "+(turbo?"MAX":"30")+"    "+fps;
        int r=w-pad-g.width(info);
        fit(g,BuildInfo.NAME+"   /   "+BuildInfo.VERSION,pad,by,r-pad-6,MINT);
        g.text(info,r,by,FG);
        int card=Math.min(w-pad*2, Math.max(w/3,g.width("P95 000 ms   ")+28));
        int cy=scale==1?bar+6:Math.max(top+14,bar+5);
        if(h>320){
            g.fill(pad,cy,card,4*l+18,0x0e1b30);
            g.fill(pad,cy,3,4*l+18,MINT);
            fit(g,tail,pad+12,cy+7,card-15,FG);
            fit(g,heap,pad+12,cy+7+l,card-15,MUTED);
            fit(g,key,pad+12,cy+7+2*l,card-15,MUTED);
            fit(g,zip,pad+12,cy+7+3*l,card-15,zip.equals("ZIP OK")?MINT:GOLD);
        }
        int panel=(scale==1?h-bar-9:Math.min(h-bar,top+200*scale))-2*l-13;
        g.fill(pad,panel,w-2*pad,2*l+10,0x0e1b30);
        fit(g,cpu,pad+9,panel+3,w-2*pad-18,FG);
        fit(g,note,pad+9,panel+4+l,w-2*pad-18,err?0xff9388:GOLD);
        fit(g,w>=500?"X  返回    S  保存报告    F  帧率    空格  缩放":"H  Help    Q  Exit",pad,h-bar+by,w-2*pad,MUTED);
    }
}
