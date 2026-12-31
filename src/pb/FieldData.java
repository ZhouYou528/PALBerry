package pb;

import java.io.IOException;

/** Read-only DOS scene, object, opcode and message tables for the Yuhang field trial.
 * Indexes in the scene and object tables are one-based; messages are zero-based.
 * Only short, recognized instruction patterns are allowed to change trial state.
 */
final class FieldData {
    final byte[] objects,scenes,index,code,text;
    final int lastScene,worldScenes,limit,legacyLimit;
    final int[] layer,vanish,world;
    final int deferred;
    void defer(int pc)throws IOException{
        int op=op(pc),id=arg(pc,0);
        check((op==0x13 || op==0x16 || op==0x24) && id>0 && id<limit);
        for(int j=deferred;j<world.length;j++){
            int prev=world[j]-1;
            if(prev<0 || (op(prev)==op && arg(prev,0)==id)){world[j]=pc+1;return;}
        }
        throw new IOException("Deferred event limit");
    }
    int sceneEntry(int s,int k){int patch=world[3*s+k];return patch==0?u(scenes,8*(s-1)+k*2):patch-1;}
    int scriptSlot(int id,int k)throws IOException{
        int slot=3*(worldScenes+1)+id*4+k;
        check(id>=0 && k>=0 && k<4 && slot<deferred);return slot;
    }
    final int[] portal,arrivalX,arrivalY,loot,starts;
    final boolean[] taken;
    final int[] changed;
    final int[] nx,ny,state,mode;
    static int u(byte[] data,int i){return MapData.word(data,i);}
    static void check(boolean ok)throws IOException{if(!ok)throw new IOException("Invalid DOS field data");}
    final String savePrefix;
    FieldData(byte[][] sss,byte[] messages,int sceneLimit,String savePrefix)throws IOException{
        this.savePrefix=savePrefix;
        check(sss.length>=5 && sss[0]!=null && sss[1]!=null && sss[2]!=null && sss[3]!=null && sss[4]!=null);
        objects=sss[0];scenes=sss[1];index=sss[3];code=sss[4];text=messages;
        check(objects.length%32==0 && scenes.length%8==0 && scenes.length>=112 &&
            code.length%8==0 && index.length%4==0 && index.length>=8);
        int prev=0;
        for(int i=0;i<index.length;i+=4){
            int next=MapData.integer(index,i);
            check(next>=prev && next<=text.length);prev=next;
        }
        lastScene=sceneLimit;check(lastScene>=1 && lastScene<scenes.length/8);
        worldScenes=scenes.length/8-1;
        deferred=3*(worldScenes+1)+4*(sss[2].length/12);
        world=new int[deferred+64];
        for(int s=1;s<=worldScenes;s++){
            check(first(s)>=1 && first(s)<=first(s+1) && first(s+1)<=objects.length/32+1);
        }
        legacyLimit=first(lastScene+1);
        limit=first(worldScenes+1);
        check(limit<=8192);
        layer=new int[limit];vanish=new int[limit];
        nx=new int[limit];ny=new int[limit];
        state=new int[limit];mode=new int[limit];resetFlags();
        portal=new int[limit];arrivalX=new int[limit];arrivalY=new int[limit];
        loot=new int[limit];starts=new int[limit];taken=new boolean[limit];changed=new int[limit];
        for(int i=1;i<limit;i++){
            reset(i);int a=obj(i,4);
            starts[i]=a;
            if(a==0||op(a)<0)continue;
            int p=op(a)==70?a:a+1;
            int q=p==a?a+1:a;
            if(op(p)==70 && op(q)==89){
                int target=arg(q,0),half=arg(p,2);
                int x=arg(p,0)*32+half*16, y=arg(p,1)*16+half*8;
                if(target>0 && target<=worldScenes && half<=1 && x<2048 && y<2048){
                    portal[i]=target;arrivalX[i]=x;arrivalY[i]=y;
                }
            }
            // Accept only short, straight staircase sequences ending on the walking grid.
            if(op(a)==21 && op(a+1)==110){
                int at=a,x=nx[i],y=ny[i];
                while(at<a+48 && (op(at)==21||op(at)==9||op(at)==110)){
                    if(op(at)==110){
                        int dx=(short)arg(at,0),dy=(short)arg(at,1);
                        if(Math.abs(dx)>16||Math.abs(dy)>16||arg(at,2)!=0)break;
                        x+=dx;y+=dy;
                    }
                    at++;
                }
                if(op(at)==0 && x>=0 && x<2048 && y>=0 && y<2048 && (x&15)==0 &&
                    (y&7)==0 && ((x>>4)&1)==((y>>3)&1)){
                    portal[i]=-1;arrivalX[i]=x;arrivalY[i]=y;
                }
            }
            // Sound, box, text, add item, hide current event, stop.
            int begin=op(a)==71?a+1:a;
            if(op(begin)==62 && op(begin+1)==65535 && op(begin+2)==31 &&
                op(begin+3)==73 && arg(begin+3,0)==65535 && arg(begin+3,1)==0 &&
                op(begin+4)==0 && arg(begin+2,1)<=1)loot[i]=arg(begin+2,0);
        }
    }
    int first(int scene){return 1+u(scenes,(scene-1)*8+6);}
    int map(int scene){return sceneEntry(scene,0);}
    // In the supported area the music change, if any, is the first entry command.
    int music(int scene,int previous){
        int pc=sceneEntry(scene,1);
        return op(pc)==0x43?arg(pc,0):previous;
    }
    void reset(int i){
        nx[i]=u(objects,(i-1)*32+2);ny[i]=u(objects,(i-1)*32+4);
    }
    void resetFlags(){
        for(int i=0;i<world.length;i++)world[i]=0;
        for(int i=1;i<limit;i++){
            layer[i]=(short)u(objects,(i-1)*32+6);vanish[i]=0;
            state[i]=(short)u(objects,(i-1)*32+12);
            mode[i]=u(objects,(i-1)*32+14);
        }
    }
    int obj(int i,int field){return field==3?layer[i]:field==6?state[i]:field==7?mode[i]:field==1?nx[i]:field==2?ny[i]:u(objects,(i-1)*32+field*2);}
    int op(int pc){return pc<=0 || pc>=code.length/8?-1:u(code,pc*8);}
    int arg(int pc,int k){return u(code,pc*8+2+2*k);}
    int message(int id)throws IOException{
        check(id>=0 && id<index.length/4);return MapData.integer(index,id*4);
    }
    boolean visible(int i){return vanish[i]==0 && !taken[i] && (short)obj(i,6)>0;}
    int script(int i){return changed[i]<0?0:changed[i]!=0?changed[i]:starts[i];}
    // The legacy loot table is a save-file index for one-item previews.
    // P must run the current script, including its own hide / resume rules.
    // A negative result means cash or a container without a known item.
    int pickup(int i){
        int p=script(i);
        if(p<=0)return 0;
        if(p==starts[i] && loot[i]!=0)return loot[i];
        // In the island chest the first "empty" page advances to a second layer.
        if(i==364 && p==9553)return -1;
        if(i==1920 && p==20189)p=20200; // bundle on the merchant
        if(i==1986 && p==25959)p++; // inspect the defeated toad
        boolean chest=op(p)==4 && arg(p,0)==883;
        if(chest)p++;
        for(int end=p+12;p<end;p++){
            switch(op(p)){
            case 0x1e:return (short)arg(p,0)>0?-1:0;
            case 0x1f:return arg(p,0)==0?-1:arg(p,0);
            case 0x49:if(arg(p,1)!=0)return chest?-1:0;break;
            case 5:case 0x14:case 0x3b:case 0x3d:case 0x3e:case 0x47:case 65535:break;
            default:return chest?-1:0;
            }
        }
        return 0;
    }
    int distance(int i,int x,int y){return Math.abs(x-obj(i,1))+2*Math.abs(y-obj(i,2));}
    boolean occupied(int scene,int x,int y){
        for(int i=first(scene);i<first(scene+1);i++)
            if(visible(i) && (short)obj(i,6)>=2 && distance(i,x,y)<16)return true;
        return false;
    }
    // Trigger cells can sit behind the facade. Visual anchors sit on the threshold.
    // Offsets are in logical map pixels relative to the DOS trigger.
    int markerX(int i){
        int d=0;
        switch(i){
        case 1:case 33:case 13:case 18:case 45:case 175:case 180:case 187:case 197:case 199:d=16;break;
        case 19:case 193:case 186:d=-16;break;
        case 46:case 50:case 51:case 52:case 53:case 98:case 99:case 137:case 140:case 171:d=-12;break;
        case 54:case 101:d=10;break;
        case 3:d=-26;break; // First wooden tread, clear of the player at its foot.
        case 95:d=-40;break;
        case 142:d=-24;break;
        }
        return nx[i]+d;
    }
    int markerY(int i){
        switch(i){
        case 1:case 33:case 13:case 18:case 19:case 45:case 175:case 180:
        case 186:case 187:case 193:case 197:case 199:return ny[i]-14;
        case 3:return ny[i]-6;
        case 95:return ny[i]-2;
        default:return ny[i];
        }
    }
    int reach(int i,int x,int y){
        return Math.abs(x-markerX(i))+2*Math.abs(y-markerY(i));
    }
    // In the wood store the two event points are just off the landings.
    // Apply the scripted displacement from the walkable tile, not the marker.
    boolean landing(int i){return i==2 || i==3;}
    int door(int scene,int x,int y,int xx,int yy){
        for(int i=first(scene);i<first(scene+1);i++){
            if(!visible(i) || portal[i]==0 || obj(i,7)<4)continue;
            if(i==3 && distance(i,x,y)==32 && xx<x && yy<y)return i;
            int d=distance(i,xx,yy),range=portal[i]<0?16:(obj(i,7)-4)*32+16;
            if(d<range && d<distance(i,x,y))return i;
            if(i==95 && reach(i,xx,yy)<=32 && reach(i,xx,yy)<reach(i,x,y))return i;
        }
        return 0;
    }
    static int dx(int d){return d<2?-16:16;}
    static int dy(int d){return d==0||d==3?8:-8;}
    static int facing(int x,int y){return x<0?(y<=0?1:0):(y<0?2:3);}
    int nearby(int scene,int x,int y,int dir){
        return nearby(scene,x,y,dir,false);
    }
    int nearby(int scene,int x,int y,int dir,boolean takeOnly){
        int best=0,score=1000;
        for(int i=first(scene);i<first(scene+1);i++){
            if(!visible(i)||script(i)==0 || obj(i,7)==0)continue;
            int d=distance(i,x,y);
            boolean item=d<=96 && pickup(i)!=0;
            if(takeOnly && !item)continue;
            int ahead=distance(i,x+dx(dir),y+dy(dir));
            if(portal[i]>0){
                int edge=reach(i,x,y);
                if(d>32 && edge>(i==95?96:40))continue;
                if(edge<d){d=edge;ahead=reach(i,x+dx(dir),y+dy(dir));}
            }else if(d>(item?(takeOnly?96:80):portal[i]<0?32:48))continue;
            int s=ahead+d;
            // The attendant can face the player across the stand. Keep both
            // reachable piles actionable regardless of the player's facing.
            // Keep ordinary Space priority for newly searchable scenery.
            // A practice enemy and an herb start on the very same cell.
            if(item && (takeOnly || loot[i]!=0))s=d+(ahead>>2)-(i==110 || i==111?64:32);
            if(s<score){score=s;best=i;}
        }
        return best;
    }
    boolean collectedHere(int scene,int x,int y){
        for(int i=first(scene);i<first(scene+1);i++)
            if(taken[i] && distance(i,x,y)<=80)return true;
        return false;
    }
}
