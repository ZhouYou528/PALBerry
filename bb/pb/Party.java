package pb;

import java.io.*;

/** The role table is column-major in DATA. Keep the mutable image separate
 * from the original bank. Slot 6 is for temporary battle modifiers. */
final class Party {
    static final int ROLES=6,WORDS=450,EXTRA=7*WORDS,STATUS=8*WORDS,
        POISON=STATUS+54, MEMBERS=POISON+96, FOLLOW=MEMBERS+3,
        COUNT=FOLLOW+2,BGM=COUNT+1,FIELD=BGM+1,COLLECT=FIELD+1,
        MAGIC=COLLECT+1,AUTO=MAGIC+128,PALETTE=AUTO+1,NIGHT=PALETTE+1,
        CHASE=NIGHT+1,TIME=CHASE+1,LEVEL=TIME+1,EXP=LEVEL+1,SECONDARY=EXP+ROLES,
        PRACTICE=SECONDARY+7*ROLES,DICE=PRACTICE+7*ROLES,SIZE=DICE+1;
    final int[] data=new int[SIZE];
    final int[] trailX=new int[5],trailY=new int[5],facing=new int[5],pose=new int[5];
    final GameFiles files;
    int equipped=-1;
    Party(GameFiles files){this.files=files;reset();}
    void reset(){
        for(int n=0;n<SIZE;n++)data[n]=0;
        byte[] raw=files.parts[Banks.DATA][3];
        for(int j=0;j<WORDS;j++)data[j]=MapData.word(raw,j*2);
        data[COUNT]=1;data[CHASE]=1;
        for(int i=0;i<128;i++)data[MAGIC+i]=-1;
        equipped=-1;
    }
    void align(Journey g){
        for(int i=0;i<5;i++){
            trailX[i]=g.x;trailY[i]=g.y;facing[i]=g.dir;pose[i]=-1;
        }
    }
    // Transport translates the entire formation, including its short trail.
    // Sampling the leader's steps here makes passengers run across the boat.
    void ride(int dx,int dy){
        for(int j=0;j<trailX.length;j++){
            trailX[j]+=dx;trailY[j]+=dy;
            if(j>0)pose[j]=facing[j]*3;
        }
    }
    void follow(int x,int y,int dir){
        for(int i=4;i>=1;i--){
            trailX[i]=trailX[i-1];trailY[i]=trailY[i-1];facing[i]=facing[i-1];pose[i]=-1;
        }
        trailX[0]=x;trailY[0]=y;facing[0]=dir;
    }
    int leader(){return data[MEMBERS];}
    int role(int i)throws IOException{FieldData.check(i>=0 && i<6);return i;}
    int slot(int attr,int r)throws IOException{
        FieldData.check(attr>=0 && attr<75);
        return attr*6+role(r);
    }
    int special(int r,int attr){
        int pos=6*attr+r,value=data[pos];
        for(int j=1;j<=7;j++)if(data[pos+WORDS*j]!=0)value=data[pos+WORDS*j];
        return value;
    }
    int stat(int r,int attr){
        int idx=attr*6+r,v=data[idx];
        if(attr>=17 && attr<=27)for(int k=1;k<=7;k++)v+=data[idx+WORDS*k];
        return v;
    }
    void equipBonuses(FieldData table){
        for(int r=0;r<6;r++)for(int s=0;s<6;s++){
            int item=data[(11+s)*6+r],pc=files.property(item,3);
            if(item==0 || table.op(pc)!=0x18)continue;
            // A weapon can change both fighter art and attack scope
            // via 0x1A after the 0x17 stat modifiers.
            for(int j=0;j<24;j++){
                int op=table.op(++pc);
                if(op!=0x17 && (op!=0x1a || table.arg(pc,2)!=0))break;
                int col=op==0x17?1:0,attr=table.arg(pc,col);
                if(attr<75)data[(s+1)*WORDS+attr*6+r]=(short)table.arg(pc,col+1);
            }
        }
    }
    int equipped(int id){
        int n=0;
        for(int j=0;j<data[COUNT];j++)for(int i=11;i<=16;i++)
            if(data[i*6+data[MEMBERS+j]]==id)n++;
        return n;
    }
    void changeEquipment(QuestItems items,int r,int field,int id)throws IOException{
        int p=slot(field,r);
        FieldData.check(field>=11 && field<=16);
        int old=data[p];
        if(old!=id){
            if(id!=0)items.change(id,-1);
            if(old!=0)items.change(old,1);
            data[p]=id;
        }
        for(int i=r;i<WORDS;i+=6)data[(field-10)*WORDS+i]=0;
    }
    boolean heal(int r,int hp,int mp){
        if(data[54+r]==0)return false;
        data[54+r]=Math.max(0,Math.min(data[42+r],data[54+r]+hp));
        data[60+r]=Math.max(0,Math.min(data[48+r],data[60+r]+mp));
        return true;
    }
    static int find(int[] a,int pos,int length,int value){
        for(int i=pos;i<pos+length;i++)if(a[i]==value)return i;
        return -1;
    }
    void cleanse(int r,int level){
        for(int j=POISON+r*16;j<POISON+r*16+16;j++)
            if(data[j]!=0 && files.property(data[j],0)<=level)data[j]=0;
    }
    private void setParty(Story story,ScriptVm v)throws IOException{
        int count=0;
        for(int j=0;j<3;j++){
            int id=j==0?v.a:j==1?v.b:v.c;
            if(id!=0)data[MEMBERS+count++]=role(id-1);
        }
        if(count==0){data[MEMBERS]=0;count=1;}
        data[COUNT]=count;story.hero=stat(leader(),2);
        for(int j=POISON;j<MEMBERS;j++)data[j]=0;
        align(story.game);
    }
    int magicRow(int id)throws IOException{
        FieldData.check(id>0 && id*12+2<=files.parts[Banks.SSS][2].length);
        int row=files.property(id,0);
        FieldData.check(row<128);return row;
    }
    private void level(int r,ScriptVm v){
        if(data[36+r]<99){
            data[36+r]++;
            for(int attr=7;attr<=21;attr++){
                if(attr>8 && attr<17)continue;
                int p=attr*6+r;int add=attr==7?10+v.roll(8):attr==8?8+v.roll(6):
                    attr<=18?4+v.roll(2):attr<=20?2+v.roll(2):2;
                data[p]=Math.min(999,data[p]+add);
            }
        }
    }
    // Experience and the role-specific spell schedule come from DATA.MKF.
    int gain(int points,ScriptVm v,Growth pages)throws IOException{
        byte[][] table=files.parts[Banks.DATA];
        FieldData.check(table.length>14 && table[14]!=null && table[14].length>=200 && table[6]!=null);
        int levels=0;
        for(int j=0;j<data[COUNT];j++){
            int r=data[MEMBERS+j];
            if(data[54+r]<=0)continue;
            int xp=data[EXP+r]+points;
            for(;;){
                int cost=MapData.word(table[14],data[36+r]*2);
                FieldData.check(cost>0);
                if(cost>xp)break;
                if(data[36+r]>=99){xp%=cost;break;}
                pages.snapshot(r,false);
                xp-=cost;level(r,v);levels++;
                data[54+r]=data[42+r];data[60+r]=data[48+r];
                pages.snapshot(r,true);
            }
            data[EXP+r]=xp;
            pages.distribute(r,points,table[14],v);
            if(r>=5)continue;
            for(int pos=4*r;pos+4<=table[6].length;pos+=20){
                int need=MapData.word(table[6],pos),id=MapData.word(table[6],pos+2);
                if(id==0 || need==0 || need>data[36+r])continue;
                int empty=-1;
                for(int n=32*6+r;n<64*6;n+=6){
                    if(data[n]==id){empty=-1;break;}
                    if(data[n]==0 && empty<0)empty=n;
                }
                if(empty>=0){data[empty]=id;pages.event(r,Growth.LEARN,id);}
            }
        }
        return levels;
    }
    void apply(Story s,ScriptVm v,int op)throws IOException{
        int a=v.a,b=v.b,c=v.c,r,p,n,k;
        switch(op){
        case 0x17:
            FieldData.check(a>=11 && a<=16);
            data[(a-10)*WORDS+slot(b,v.actor)]=(short)c;break;
        case 0x18:changeEquipment(s.items,v.actor,a,b);equipped=a-11;break;
        case 0x19:case 0x1a:case 0x30:
            p=slot(a,c==0?v.actor:c-1);
            if(op==0x30)data[EXTRA+p]=data[p]*(short)b/100;
            else if(op==0x19)data[p]=(data[p]+(short)b)&65535;
            else if(equipped<0)data[p]=b;
            else data[WORDS*(equipped+1)+p]=(short)b;
            break;
        case 0x1b:case 0x1c:case 0x1d:case 0x22:
        case 0x29:case 0x2b:case 0x2c:
            boolean any=false;
            for(int j=0;j<(a==0?1:data[COUNT]);j++){
                r=a==0?role(v.actor):data[MEMBERS+j];
                if(op<=0x1d)any|=heal(r,op==0x1c?0:(short)b,op==0x1b?0:(short)b);
                else if(op==0x22){
                    if(data[54+r]==0){
                        data[54+r]=data[42+r]*Math.min(10,b)/10;
                        cleanse(r,3);
                        // Only revival preserves signed timers of 999 or
                        // more. Explicit removal and battle exit clear them.
                        for(k=0;k<9;k++)if((short)data[STATUS+r*9+k]<999)data[STATUS+r*9+k]=0;
                        any=true;
                    }
                }else if(op==0x2c)cleanse(r,b);
                else{
                    p=POISON+r*16;
                    n=find(data,p,16,b);
                    if(op==0x2b){if(n>=0)data[n]=0;}
                    else if(n<0 && v.roll(100)>=stat(r,22)){
                        n=find(data,p,16,0);if(n>=0)data[n]=b;
                    }
                }
            }
            if(op<=0x22 && !any)s.success=false;
            break;
        case 0x23:
            FieldData.check(b<=6);
            for(k=1;k<=6;k++)if(b==0 || k==b)changeEquipment(s.items,a,10+k,0);
            break;
        case 0x2d:case 0x2f:
            FieldData.check(a<9);p=STATUS+role(v.actor)*9+a;
            if(op==0x2f)data[p]=0;
            else if(a<4){
                // Bad statuses never extend an existing timer.
                if(data[p]==0)data[p]=b;
            }else if(a==4 && data[54+v.actor]!=0)s.success=false;
            else if(data[p]<b)data[p]=b;
            break;
        case 0x31:data[EXTRA+6+role(v.actor)]=a;break;
        case 0x34:
            if(data[COLLECT]<=0){v.branch(a);break;}
            n=Math.min(9,1+v.roll(data[COLLECT]));
            s.items.change(MapData.word(files.parts[Banks.DATA][0],2*(n-1)),1);
            data[COLLECT]-=n;break;
        case 0x45:data[BGM]=a;break;
        case 0x4a:data[FIELD]=a;break;
        case 0x55:case 0x56:
            r=role(b==0?v.actor:b-1);n=-1;
            for(int j=32;j<64;j++){
                p=j*6+r;
                if(data[p]==a){if(op==0x56)data[p]=0;n=-1;break;}
                if(data[p]==0 && n<0)n=p;
            }
            if(op==0x55 && n>=0)data[n]=a;
            break;
        case 0x57:
            p=60+role(v.actor);
            data[MAGIC+magicRow(a)]=(data[p]*(b==0?8:b))&65535;data[p]=0;break;
        case 0x5a:data[54+role(v.actor)]/=2;break;
        case 0x5d:if(find(data,POISON+16*role(v.actor),16,a)<0)v.branch(b);break;
        case 0x5f:data[54+role(v.actor)]=0;break;
        case 0x61:
            p=POISON+16*role(v.actor);
            for(k=0;k<16;k++)if(data[p+k]!=0 && files.property(data[p+k],0)<99)break;
            if(k==16)v.branch(a);break;
        case 0x62:case 0x63:data[CHASE]=op==0x62?0:3;data[TIME]=a;break;
        case 0x65:
            FieldData.check(b<files.parts[Banks.MGO].length);
            data[12+role(a)]=b;
            if(a==leader()){s.hero=b;s.pose=0;}
            break;
        case 0x74:
            for(k=0;k<data[COUNT];k++){
                r=data[MEMBERS+k];if(data[54+r]<data[42+r]){v.branch(a);break;}
            }
            break;
        case 0x75:setParty(s,v);break;
        case 0x79:
            for(k=0;k<data[COUNT];k++)if(stat(data[MEMBERS+k],3)==a){v.branch(b);break;}
            break;
        case 0x86:if(equipped(a)<Math.max(1,b))v.branch(c);break;
        case 0x88:
            n=Math.min(s.cash,5000);s.cash-=n;data[MAGIC+magicRow(a)]=n*2/5;break;
        case 0x8a:data[AUTO]=1;break;
        case 0x8d:
            r=role(v.actor);
            for(k=0;k<a && data[36+r]<99;k++)level(r,s.battle.ai);
            data[EXP+r]=0;
            break;
        case 0x98:
            FieldData.check(a<files.parts[Banks.MGO].length && b<files.parts[Banks.MGO].length);
            data[FOLLOW]=a;data[FOLLOW+1]=b;align(s.game);break;
        case 0xa1:align(s.game);break;
        default:throw new IOException("Role opcode");
        }
    }
}
