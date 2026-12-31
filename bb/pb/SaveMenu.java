package pb;

/** Canvas thread only. Changing a saved slot does not load it into the running game. */
final class SaveMenu {
    private static final int GOLD=0xffda96,FG=0xfff1d5,MUTED=0xa0b8ce,BG=0x091525;
    private static final String[] LABEL={"手动档 1","手动档 2","手动档 3","自动档"};
    private final String[] rows=new String[4];
    private final boolean[] copy=new boolean[4],prior=new boolean[4];
    private int slot,mode,target,file;
    private int[] files;
    private String note="",summary="";
    private byte[] selected;
    private boolean bad;
    SaveMenu(){refresh();}
    private void refresh(){
        for(int i=0;i<4;i++){
            try{rows[i]=SaveArchive.summary(SaveStore.read(SaveArchive.PREFIX,i+1,false));}
            catch(Exception e){rows[i]="读取失败";}
            try{copy[i]=SaveStore.read(SaveArchive.MANUAL,i+1,false)!=null;}
            catch(Exception e){copy[i]=false;}
            try{prior[i]=SaveStore.read(SaveArchive.PREFIX,i+1,true)!=null;}
            catch(Exception e){prior[i]=false;}
        }
    }
    private void cancel(){
        mode=file=0;files=null;selected=null;summary=note="";bad=false;
    }
    private void error(String msg){bad=true;note=msg;}
    private void chooseFile(){
        selected=null;summary="";note="";bad=false;
        try{
            byte[] data=SaveArchive.read(files[file]);
            summary=SaveArchive.summary(data);selected=data;
        }catch(SecurityException e){error("请允许读取文件");}
        catch(Exception e){error("文件损坏或版本不符，无法导入");}
    }
    private void begin(int k)throws Exception{
        if(k=='I'){
            files=SaveArchive.list();
            if(files.length==0){error("请将 Save1.pbs 等文件放入 PALBerry 目录");return;}
            file=0;mode='I';chooseFile();return;
        }
        byte[] data=SaveStore.read(k=='R'?SaveArchive.MANUAL:SaveArchive.PREFIX,slot+1,k=='P');
        if(data==null){
            error(k=='R'?"此槽还没有手动备份":k=='P'?"此槽没有上次副本":"请先在游戏中存档");return;
        }
        summary=SaveArchive.summary(data);
        if(k=='E'){
            note="已导出  PALBerry / "+SaveArchive.export(data);return;
        }
        selected=data;mode=k;
    }
    boolean key(int k,Bench app){
        if(k=='X'){if(mode==0)return false;cancel();return true;}
        if(mode==0){
            note="";bad=false;
            if(k=='W' || k=='S'){slot=(slot+(k=='W'?3:1))%4;return true;}
            if("BREIP".indexOf(k)<0)return true;
            target=slot%3;
            try{begin(k);}
            catch(SecurityException denied){error("请允许文件访问");}
            catch(Exception failure){error(k=='E'?"导出失败，请检查空间和权限":"读取失败，请检查文件或尝试其他副本");}
            return true;
        }
        if(mode=='I' && (k=='W' || k=='S')){
            file=(file+(k=='W'?-1:1)+files.length)%files.length;chooseFile();return true;
        }
        if(mode!='B' && (k=='A' || k=='D')){
            target=(target+(k=='A'?2:1))%3;
            if(selected!=null){bad=false;note="";}
            return true;
        }
        // Require a distinct confirmation key. Neither Space nor repeated
        // navigation can write a slot. Slot 4 is source-only.
        if(k!='Y' || selected==null)return true;
        boolean backup=mode=='B';
        int dest=backup?slot+1:target+1;
        try{
            app.installSave(selected,backup,dest);
            cancel();refresh();
            if(!backup)slot=dest-1;
            note=backup?"已单独备份，原存档未改动":"已恢复到手动档 "+dest+"，请在游戏中读档";
        }catch(SecurityException denied){error("请允许读取游戏资源");}
        catch(Exception failure){error("操作失败，请检查资源、目标槽和空间");}
        return true;
    }
    private static void center(Dashboard.Screen g,String s,int w,int y,int color){
        int end=s.length();
        while(end>0 && g.width(s)>w-16)s=s.substring(0,--end);
        g.text(s,(w-g.width(s))/2,y,color);
    }
    void draw(Dashboard.Screen g,int w,int h){
        g.fill(0,0,w,h,BG);
        int top=Math.max(0,(h-480)/2),height=Math.min(h,480),width=Math.min(570,w-24),left=(w-width)/2;
        int step=height/10;
        center(g,"存档管理",w,top+step/2,GOLD);
        int y=top+step*3/2;
        if(mode==0){
            for(int i=0;i<4;i++){
                int fg=i==slot?BG:FG;
                g.fill(left,y,width,step-4,i==slot?0xffe6af:0x15243a);
                int line=y+(step-4-g.line())/2;
                g.text(LABEL[i],left+14,line,fg);
                g.text(rows[i],left+width/4,line,fg);
                if(copy[i])g.text("已备份",left+width-86,line,fg);
                y+=step;
            }
            center(g,prior[slot]?"有上次副本，可按 P 恢复":"仅管理已存进度，不保存当前画面",w,y+5,MUTED);
            center(g,"B 备份   R 恢复备份   P 上次副本",w,top+step*7,FG);
            center(g,"E 导出   I 导入   W/S 选槽   X 返回",w,top+step*8,FG);
        }else{
            boolean backup=mode=='B';
            String title=mode=='I'?"文件  Save"+files[file]+".pbs   "+(file+1)+"/"+files.length:
                LABEL[slot]+(backup?"  建立备份":mode=='R'?"  手动备份":"  上次副本");
            center(g,title,w,top+step*2,FG);
            center(g,summary,w,top+step*3,MUTED);
            g.fill(left,top+step*4,width,step+10,0x172942);
            center(g,backup?(copy[slot]?"替换此槽的手动备份":"单独保存此槽的备份"):
                "写入 "+LABEL[target]+"    "+rows[target],w,top+step*4+8,GOLD);
            center(g,backup?"不影响游戏内的存档":rows[target].equals("空槽")?"将写入空槽，自动档不变":"将覆盖目标槽，原进度保留为上次副本",w,top+step*6,FG);
            if(!backup)center(g,(mode=='I'?"W/S 选择文件    ":"")+"A/D 选择目标槽",w,top+step*7,MUTED);
            center(g,selected==null?"X 取消":"Y 确认    X 取消",w,top+step*8,GOLD);
        }
        if(note.length()>0)center(g,note,w,top+step*9,bad?0xffad94:0x93efd8);
    }
}
