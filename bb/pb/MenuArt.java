package pb;
import java.io.IOException;
import javax.microedition.lcdui.*;

/** Only indices and layout are built in. All artwork is read from the player's copy. */
final class MenuArt {
    static final int GOLD=0xffef99,IVORY=0xffeed0,GREEN=0x75e1b0,FADE=0xcbab8f;
    static final String[] ROWS={"狀態","物品","存檔","讀檔","說明"};
    static final String KEYS="CFKLH";
    final DosFont font;
    private final byte[] tiles,role;
    final byte[] words;
    private final byte[][] balls,faces;
    private final FieldData field;
    private final GameFiles files;
    private final MapData pal;
    private final Image[] pieces=new Image[71];
    private Image portrait;
    private final int[] stats=new int[22];
    final int[] ids,counts;
    int size;
    MenuArt(GameFiles files,DosFont type,MapData map,FieldData f)throws IOException{
        font=type;pal=map;field=f;this.files=files;
        tiles=files.parts[Banks.DATA][9];role=files.parts[Banks.DATA][3];
        words=files.parts[Banks.WORDS][0];balls=files.parts[Banks.BALL];faces=files.parts[Banks.RGM];
        FieldData.check(tiles!=null && role!=null && role.length>=264 && MapData.word(tiles,0)>=72);
        ids=new int[f.limit+QuestItems.MAX];counts=new int[ids.length];
        for(int i=0;i<stats.length;i++)stats[i]=MapData.word(role,i*12);
        // Apply only the initial equipment's straight stat adjustments.
        for(int i=11;i<=16;i++){
            int pc=property(stats[i],3);
            if(f.op(pc)!=24||f.arg(pc,1)!=stats[i])continue;
            for(int n=0;n<12 && f.op(++pc)==23;n++){
                int attr=f.arg(pc,1);
                if(attr>=17 && attr<=21)stats[attr]+=(short)f.arg(pc,2);
            }
        }
    }
    private int property(int i,int k){return files.property(i,k);}
    void collect(FieldData f,QuestItems items){
        size=items.size;
        System.arraycopy(items.ids,0,ids,0,size);
        System.arraycopy(items.counts,0,counts,0,size);
        for(int i=1;i<f.limit;i++)if(f.taken[i] && f.loot[i]>0){
            int j=0;
            while(j<size && ids[j]!=f.loot[i])j++;
            if(j==size){ids[j]=f.loot[i];counts[j]=0;size++;}
            counts[j]++;
        }
    }
    // A quest relic can still be invoked after a party member equips it.
    void worn(Party p){
        for(int j=0;j<p.data[Party.COUNT];j++)for(int attr=11;attr<=16;attr++){
            int ref=p.stat(p.data[Party.MEMBERS+j],attr);
            if(ref==0 || (property(ref,5)&3)!=3 || Party.find(ids,0,size,ref)>=0)continue;
            ids[size]=ref;counts[size++]=p.equipped(ref);
        }
    }
    void release(){
        portrait=null;font.release();
        for(int i=0;i<pieces.length;i++)pieces[i]=null;
    }
    private void tile(Graphics g,int id,int x,int y)throws IOException{
        if(pieces[id]==null){
            int a=MapData.word(tiles,id*2)*2,end=MapData.word(tiles,id*2+2)*2;
            if(end==0 && id==70)end=tiles.length;
            pieces[id]=Actors.picture(pal,tiles,a,end);
        }
        g.drawImage(pieces[id],x,y,Graphics.LEFT|Graphics.TOP);
    }
    // The same triangular marker as a doorway, rotated to point at the selection.
    static void pointer(Graphics g,int x,int cy){
        for(int j=0;j<8;j++){
            g.setColor(0x48260d);g.fillRect(x+j*2,cy-10+j,4,21-j*2);
            g.setColor(0xffef93);g.fillRect(x+j*2,cy-8+j,2,17-j*2);
        }
    }
    private void fill(Graphics g,int id,int x,int y,int w,int h)throws IOException{
        int a=g.getClipX(),b=g.getClipY(),c=g.getClipWidth(),d=g.getClipHeight();
        g.clipRect(x,y,w,h);
        for(int yy=0;yy<h;yy+=36)for(int xx=0;xx<w;xx+=32)tile(g,id,x+xx,y+yy);
        g.setClip(a,b,c,d);
    }
    // Frame 0 is woven ochre, 9 is red brocade. Crop only repeated centres.
    void box(Graphics g,int x,int y,int w,int h,int base)throws IOException{
        int bottom=base==9?44:40;
        int a=g.getClipX(),b=g.getClipY(),c=g.getClipWidth(),d=g.getClipHeight();
        g.clipRect(x,y,w,h);
        int rx=x+w-44,by=y+h-bottom;
        for(int j=y+40;j<by;j+=36){
            for(int i=x+44;i<rx;i+=32)tile(g,base+4,i,j);
            tile(g,base+3,x,j);tile(g,base+5,rx,j);
        }
        for(int i=x+44;i<rx;i+=32){tile(g,base+1,i,y);tile(g,base+7,i,by);}
        tile(g,base,x,y);tile(g,base+2,rx,y);
        tile(g,base+6,x,by);tile(g,base+8,rx,by);
        g.setClip(a,b,c,d);
    }
    private void paper(Graphics g,int x,int y,int w)throws IOException{
        for(int n=16;n<w-16;n+=32)tile(g,45,x+n,y);
        tile(g,44,x,y);tile(g,46,x+w-16,y);
    }
    void label(Graphics g,String name,int x,int y,int ink){font.label(g,name,x,y,ink);}
    void word(Graphics g,int id,int x,int y,int ink){font.word(g,words,id,x,y,ink);}
    private void number(Graphics g,int n,int end,int y,int base)throws IOException{
        do{end-=12;tile(g,base+(n%10),end,y);n/=10;}while(n>0);
    }
    private void meter(Graphics g,int n,int max,int end,int y)throws IOException{
        number(g,n,end-46,y,19);tile(g,39,end-45,y);number(g,max,end,y,56);
    }
    void panel(Graphics g,int x,int y)throws IOException{
        tile(g,18,x,y);tile(g,48,x,y);
        meter(g,stats[9],stats[7],x+145,y+8);meter(g,stats[10],stats[8],x+145,y+40);
    }
    private void item(Graphics g,int id,int x,int y)throws IOException{
        int i=property(id,0);
        if(i>=balls.length || balls[i]==null)return;
        byte[] b=balls[i];
        Image art=Actors.picture(pal,b,0,b.length);
        g.drawImage(art,x,y,Graphics.LEFT|Graphics.TOP);
    }
    private void gauge(Graphics g,int x,int y,int width,int value,int max,int color){
        g.setColor(0xd8b579);g.fillRect(x,y,width,12);
        g.setColor(0x311310);g.fillRect(x+1,y+1,width-2,10);
        if(max>0 && value>0){
            int fill=(width-4)*Math.min(value,max)/max;
            g.setColor(color);g.fillRect(x+2,y+2,fill,8);
            g.setColor(IVORY);g.fillRect(x+2,y+2,fill,1);
        }
    }
    // All bars and numbers are drawn from live values on demand. Reuse the
    // menu tiles, including the original small party portrait.
    void fight(Graphics g,Combat b,Party p)throws IOException{
        int rows=0;
        for(int i=0;i<5;i++)if(b.id[i]!=0 && b.hp[i]>0)rows++;
        int top=16+(5-rows)*18;
        box(g,20,top,600,60+rows*38,9);
        int y=top+30;
        for(int j=0;j<5;j++)if(b.id[j]!=0 && b.hp[j]>0){
            boolean target=b.selected==j;
            if(target)pointer(g,56,y+15);
            word(g,b.id[j],88+Math.max(-12,Math.min(12,b.blow)),y,target || b.casting>0?GOLD:IVORY);
            gauge(g,306,y+10,174,b.hp[j],b.value(j,11),target?0xffb140:0xe77a51);
            number(g,b.hp[j],578,y+7,target?56:19);
            y+=38;
        }
        int r=p.data[Party.MEMBERS+b.turn];
        box(g,20,271,600,121,0);
        if(r==0)tile(g,48,51,298);
        word(g,p.stat(r,3),133,316,GOLD);
        for(int k=0;k<2;k++){
            y=296+41*k;
            int v=p.stat(r,9+k),max=p.stat(r,7+k);
            label(g,k==0?"體力":"真氣",250,y,IVORY);
            gauge(g,328,y+10,114,v,max,k==0?GREEN:0x7bc3ff);
            meter(g,v,max,578,y+7);
        }
    }
    private void status(Graphics g)throws IOException{
        fill(g,4,0,0,640,400);
        String[] names={"修行","體力","真氣","武術","靈力","防禦","身法","吉運"};
        for(int i=0;i<8;i++){
            int y=26+i*45;
            label(g,names[i],16,y,IVORY);
            if(i==1||i==2)meter(g,stats[8+i],stats[6+i],177,y+7);
            else number(g,stats[i==0?6:14+i],146,y+7,19);
        }
        word(g,stats[3],226,22,GOLD);
        if(portrait==null){
            byte[] pic=faces[stats[0]];
            portrait=Actors.picture(pal,pic,0,pic.length);
        }
        g.drawImage(portrait,270-portrait.getWidth()/2,68,Graphics.TOP|Graphics.LEFT);
        int[] dx={378,504,504,382,270,161},dy={10,44,167,275,281,268};
        for(int j=0;j<6;j++){
            int id=stats[11+j],x=dx[j],y=dy[j];
            if(id==0)continue;
            g.setColor(0x4c2b17);g.fillRect(x-3,y-3,102,100);
            g.setColor(0x998967);g.fillRect(x,y,96,94);
            item(g,id,x,y);
            word(g,id,x+16,y+82,IVORY);
        }
    }
    private void bag(Graphics g,int sel,Journey play)throws IOException{
        box(g,10,8,620,258,9);
        if(size==0){
            label(g,"身上尚無物品",224,76,IVORY);
            label(g,play.story.part==0?"按空格前往水果店":play.story.hint(),192,152,GOLD);
            panel(g,16,294);
            return;
        }
        int first=sel/10*10;
        for(int j=first;j<size && j<first+10;j++){
            int x=42+(j-first)%2*288,y=36+(j-first)/2*43;
            if(j==sel)pointer(g,x+5,y+15);
            word(g,ids[j],x+34,y,j==sel?GOLD:IVORY);
            number(g,counts[j],x+238,y+7,j==sel?56:19);
        }
        if(first>0)tile(g,69,300,17);
        if(first+10<size)tile(g,67,300,244);
        tile(g,70,12,269);item(g,ids[sel],28,285);
        box(g,144,272,486,120,0);
        word(g,ids[sel],177,297,GOLD);
        label(g,"共",462,297,IVORY);
        number(g,counts[sel],548,304,19);
        label(g,"件",558,297,IVORY);
        int pc=property(ids[sel],2),op=field.op(pc);
        if(play.story.usable(ids[sel]))label(g,play.story.world.live()?((property(ids[sel],5)&3)==3?(play.story.items.count(ids[sel])>0?"空格 使用   E 裝備":"空格 使用   已裝備"):
                (property(ids[sel],5)&2)!=0?"空格  裝備":"空格  使用"):"靠近醉道士後使用",177,337,IVORY);
        else if(op>=27 && op<=29 && field.arg(pc,0)==0 && (short)field.arg(pc,1)>0){
            label(g,op==27?"體力":op==28?"真氣":"體力真氣",177,337,IVORY);
            g.setColor(GREEN);
            g.fillRect(317,351,16,4);g.fillRect(323,345,4,16);
            number(g,field.arg(pc,1),392,344,56);
        }else{
            label(g,"單價",177,337,IVORY);
            number(g,property(ids[sel],1),331,344,19);
            label(g,"文錢",345,337,IVORY);
        }
    }
    void memberStatus(Graphics g,Party p,int slot)throws IOException{
        loadStats(p,p.data[Party.MEMBERS+slot]);status(g);
    }
    private void loadStats(Party p,int r){
        if(stats[0]!=p.stat(r,0))portrait=null;
        for(int n=0;n<stats.length;n++)stats[n]=p.stat(r,n);
    }
    void menu(Graphics g,Journey play)throws IOException{
        Party p=play.story.party;
        int mode=play.panel;
        int r=mode==6 || mode==7?p.data[Party.MEMBERS+play.member]:p.leader();
        loadStats(p,r);
        if(mode==7){
            box(g,34,42,572,316,9);
            word(g,ids[play.pick],74,74,GOLD);
            for(int i=0;i<p.data[Party.COUNT];i++){
                int row=144+i*60,who=p.data[Party.MEMBERS+i];
                if(i==play.member)pointer(g,67,row+13);
                word(g,p.stat(who,3),97,row,i==play.member?GOLD:IVORY);
                meter(g,p.stat(who,9),p.stat(who,7),378,row+5);
                meter(g,p.stat(who,10),p.stat(who,8),540,row+5);
            }
            return;
        }
        if(mode==6){status(g);return;}
        if(mode==4){bag(g,play.pick,play);return;}
        if(mode==5){
            box(g,18,16,164,268,0);
            for(int i=0;i<ROWS.length;i++){
                int y=45+44*i;
                if(i==play.choice)pointer(g,46,y+15);
                label(g,ROWS[i],77,y,i==play.choice?GOLD:IVORY);
            }
            if(play.story.part>0){
                paper(g,202,16,218);label(g,"文錢",222,32,IVORY);
                number(g,play.story.cash,387,39,19);
                label(g,play.story.hint(),215,98,GOLD);
            }
            panel(g,20,316);
        }else if(mode==3){
            box(g,54,16,532,368,9);
            String[] keys={"W A S D","SPACE","B    C","P    F","K    L","T    V","X    M","O   M Q","Y   U I"};
            String[] actions={"行走","交談    拾取    進入","選單    狀態","拾取    物品","存檔    讀檔",play.story.part==0?"換景    位置":"提示    位置","關閉    返回","開場    退出","音樂    音量 - +"};
            for(int i=0;i<keys.length;i++){
                label(g,keys[i],104,38+i*36,GOLD);
                label(g,actions[i],270,38+i*36,IVORY);
            }
        }else{
            paper(g,58,16,224);word(g,mode==1?11:12,106,34,GOLD);
            box(g,56,92,528,228,9);
            for(int n=0;n<(mode==1?3:Journal.AUTO);n++){
                int y=mode==1?131+57*n:118+47*n;int ink=n+1==play.slot?GOLD:IVORY;
                if(n+1==play.slot)pointer(g,90,y+15);
                label(g,n+1==Journal.AUTO?"自動":"第"+"一二三".charAt(n)+"格",128,y,ink);
                Journal.Summary save=play.slots[n];
                if(save==null)label(g,play.invalid[n]?"無法讀取":"空白",282,y,FADE);
                else{
                    label(g,place(save.scene,save.x,save.y),282,y,ink);
                    if(save.recovered)label(g,"備份",422,y,GOLD);
                    else{label(g,"物品",408,y,FADE);number(g,save.count,538,y+7,56);}
                }
            }
            if(play.replace){paper(g,78,326,480);label(g,"再按空格覆蓋此進度",174,343,GOLD);}
            else{
                panel(g,60,326);
                Journal.Summary sel=play.slots[play.slot-1];
                if(sel!=null){
                    paper(g,264,326,320);
                    label(g,"位置",286,345,IVORY);
                    number(g,sel.x,442,352,19);tile(g,39,453,352);
                    number(g,sel.y,533,352,19);
                }
            }
        }
    }
    static String place(int scene,int x,int y){
        if(scene==15 || scene==16 || scene==17 || scene==18)return "仙靈島";
        if(scene==19 || scene==20)return "水月宮";
        if(scene==1 && x<960 && y>=960)return "廚房";
        return scene==5?"漁港":scene==6?"十里坡":scene==4?"餘杭鎮":scene==3?"客棧":scene<=2?"客房":"";
    }
}
