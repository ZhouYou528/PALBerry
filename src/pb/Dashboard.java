package pb;


/** The device and desktop preview share the exact same rendering and controls. */
public final class Dashboard {
    public interface Screen extends Scene.Target {
        void fill(int x,int y,int w,int h,int color);
        void text(String value,int x,int y,int color);
        int width(String value);
        int line();
        void blit(int[] p,int x,int y,int w,int h);
    }
    private static final int BG=0x091525, FG=0xeff4ff, MUTED=0xa0b8ce, MINT=0x74eed7, GOLD=0xffda96;
    private final Scene scene=new Scene();
    public Scene scene(){ return scene; }
    private final int[] frames=new int[128];
    private int sample, tick, count, hz, lastKey;
    private String result="CPU not run";
    private long epoch;
    private boolean single, turbo, help;
    private String fps="-- fps", tail="P95 -- ms", heap="", key="KEY --";
    private String zip="ZIP pending",cpu="A   Full test + save to device",note="P   Sail demo      M   Maps      U   OTA";
    private boolean err;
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
    public boolean reading(){return reading;}
    public void dismiss(){reading=false;help=false;reset();}
    public void toggleResults(){
        if(metrics==null){message("Press A to run the first test",false);help=false;return;}
        reading=!reading;help=false;reset();
    }
    public void reset(){epoch=0;count=sample=0;fps="-- fps";tail="P95 -- ms";}
    public void mode(boolean one,boolean fast){
        single=one; turbo=fast; help=false;reset();
    }
    public boolean single(){return single;}
    public String cpuResult(){return cpu+"  /  "+result;}
    public void message(String text, boolean error){note=text;err=error;}
    public void pressed(int code, int action) {
        lastKey=code;
        key="KEY "+code;
        if(action=='H') help=!help;
        if(action=='F'){turbo=!turbo; reset();}
        if(action==' '){single=!single;reset();}
    }
    public boolean turbo(){return turbo;}
    public void init(){
        try {new Sample().check();zip="ZIP OK";}
        catch(Exception e){zip="ZIP FAIL";message("Test: "+e.toString(),true);}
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
    public void draw(Screen g,int w,int h){
        if(reading){drawResults(g,w,h);return;}
        int scale=scale(w,h), left=(w-320*scale)/2, top=(h-200*scale)/2;
        g.fill(0,0,w,h,BG);
        scene.render(tick++ & 0x7fffffff);
        scene.paint(g,left,top,scale);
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
        fit(g,w>=500?"M  Map    I  Import    U  OTA    H  Help    Q  Exit":"H  Help    Q  Exit",pad,h-bar+by,w-2*pad,MUTED);
        if(help){
            int y=Math.max(0,(h-l*10)/2-8);
            g.fill(4,y,w-8,l*10+16,BG);
            String[] lines={"A    Full test + save to device","SPACE    Toggle 1x / 2x","F    Toggle 30 fps / uncapped","B    Time Java vs Cibyl","I    Import ZIP     M    Map browser","S    Write a new report + read back","H    Return to test      Q    Quit","R    View last test results","P    Sail demo / return","U    Open OTA page"};
            for(int i=0;i<lines.length;i++) fit(g,lines[i],pad,y+8+i*l,w-2*pad,i==0?MINT:i==9?GOLD:FG);
        }
    }
}
