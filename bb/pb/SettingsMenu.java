package pb;

/** A draft. Opening and cancelling do not change RMS, players or crash logs. */
final class SettingsMenu {
    private static final String[] LABEL={"音乐版本","背景音乐","游戏音效","音量","静音"};
    private static final String[] HELP={"","控制开场、地图和战斗音乐","控制攻击和剧情音效","也可按 U 减小，I 增大","按 Y 切换静音，保留音量"};
    private static final int GOLD=0xffda86,WHITE=0xffefcf,JADE=0x92f2d7;
    private final AudioSettings prefs;
    private int row=1,enabled,level;
    private boolean muted,error;
    SettingsMenu(AudioSettings audio){
        prefs=audio;enabled=audio.enabled;
        level=audio.level;muted=audio.muted;
    }
    private void adjust(int delta){
        level=Math.max(0,Math.min(100,level+delta));
        muted=level==0;
    }
    private void toggle(){
        muted=!muted;
        if(!muted && level==0)level=65;
    }
    // 0 = stay, 1 = discard, 2 = committed
    int key(int k){
        if(k=='X')return 1;
        if(k==' '){
            if(prefs.save(enabled,level,muted))return 2;
            error=true;return 0;
        }
        if(k=='W'||k=='S')row=1+(row+(k=='W'?2:0))%4;
        else if(k=='A'||k=='D'){
            if(row==1 || row==2)enabled^=row;
            else if(row==3)adjust(k=='D'?5:-5);
            else toggle();
        }else if(k=='Y'){row=4;toggle();}
        else if(k=='U'||k=='-'||k=='I'||k=='+'){row=3;adjust(k=='I'||k=='+'?5:-5);}
        return 0;
    }
    private static void triangle(Dashboard.Screen g,int x,int y,int dir){
        for(int i=0;i<9;i++)g.fill(x+i*dir,y-8+i,1,17-i*2,GOLD);
    }
    private static void center(Dashboard.Screen g,String text,int x,int y,int color){
        g.text(text,x-g.width(text)/2,y-g.line()/2,color);
    }
    void draw(Dashboard.Screen g,int w,int h){
        int x=(w-640)/2,y=(h-400)/2;
        g.fill(0,0,w,h,0x28170e);
        g.fill(0,y+45,w,2,0x91633f);
        center(g,"声音设置",w/2,y+21,GOLD);
        Dashboard.frame(g,x+29,y+56,582,254);
        for(int i=0;i<5;i++){
            int mid=y+91+i*46;
            boolean active=i==row;
            if(active){
                g.fill(x+51,mid-21,538,42,0x8d3420);
                triangle(g,x+66,mid,1);
                triangle(g,x+284,mid,-1);triangle(g,x+556,mid,1);
            }
            g.text(LABEL[i],x+94,mid-g.line()/2,active?GOLD:WHITE);
            if(i==3){
                for(int j=0;j<20;j++)
                    g.fill(x+302+j*8,mid-7,6,14,level>=5*(j+1)?JADE:0x381814);
                center(g,level+"%",x+508,mid,active?GOLD:WHITE);
            }else{
                boolean on=i==4?muted:(enabled&i)!=0;
                center(g,i==0?"DOS AdLib":on?"开":"关",x+420,mid,active?GOLD:i==0||on?JADE:WHITE);
            }
        }
        String hint=HELP[row];
        if(row==1){
            if(prefs.missing)hint="未读到曲库，请更新游戏资源包";
            else if(prefs.output==AudioSettings.ERROR)hint="播放失败  "+AudioSettings.code(prefs.streamStage);
            else if(prefs.output==AudioSettings.PAGED)hint="DOS 高音质配乐，分段播放 WAV+";
            else if(prefs.output==AudioSettings.WAVE)hint="已切换到兼容播放  "+AudioSettings.code(prefs.streamStage);
            else if(prefs.output>0)hint="DOS 高音质配乐，按需加载";
        }
        if(enabled==0)hint="请开启背景音乐或游戏音效";
        if(error)hint="保存失败，按空格重试或 X 取消";
        center(g,hint,w/2,y+338,error?0xff997c:JADE);
        g.fill(0,y+362,w,2,0x91633f);
        center(g,"W/S 选择    A/D 调整    空格 保存    X 取消",w/2,y+382,WHITE);
    }
}
