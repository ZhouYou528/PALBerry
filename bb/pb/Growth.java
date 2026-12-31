package pb;
import java.io.IOException;

/** DOS secondary experience and the sequence of result pages. Counters
 * belong to one battle. Only the levels and XP belong in the save. */
final class Growth {
    static final int LEVEL=0, LEARN=8;
    private static final int[] STATS={6,7,8,17,18,19,20,21,9,10};
    private final int[] used=new int[Party.ROLES*7];
    private final Party party;
    // Each event uses four words: role, label, value, offset in snapshots.
    private short[] pages=new short[32], stats=new short[60];
    int count,shown,full,bonus,learned;
    private int write;
    Growth(Party p){party=p;}
    void reset(){
        count=shown=write=0;
        full=bonus=learned=-1;
        for(int i=0;i<used.length;i++)used[i]=0;
    }
    void credit(int r,int type,int amount){used[r*7+type-1]+=amount;}
    private static short[] space(short[] old,int need){
        if(need<=old.length)return old;
        short[] next=new short[old.length*2];
        System.arraycopy(old,0,next,0,old.length);
        return next;
    }
    int get(int i,int col){return pages[i*4+col]&65535;}
    int stat(int i,int field,boolean after){
        return stats[get(i,3)+field+(after?10:0)]&65535;
    }
    void event(int role,int type,int value){
        pages=space(pages,count*4+4);
        int o=count++*4;
        pages[o]=(short)role;pages[o+1]=(short)type;
        pages[o+2]=(short)value;pages[o+3]=(short)write;
    }
    boolean advance(){
        if(shown>=count)return false;
        int type=get(shown,1);
        if(type==LEVEL){full=shown;bonus=learned=-1;}
        else if(type==LEARN)learned=shown;
        else bonus=shown;
        shown++;
        return true;
    }
    void snapshot(int role,boolean after){
        if(!after)event(role,LEVEL,0);
        stats=space(stats,write+10);
        for(int i=0;i<10;i++)stats[write++]=(short)party.stat(role,STATS[i]);
    }
    // The DOS conversion rounds the whole value to nearest, ties to even.
    // All arguments are nonnegative. Keep remainders exact on CLDC.
    private static int nearest(int old,long num,int den){
        int whole=(int)(num/den);
        long twice=(num-(long)whole*den)*2;
        whole+=old;
        if(twice>den || (twice==den && (whole&1)!=0))whole++;
        return whole;
    }
    // RND*2 is added to the existing counter before the conversion.
    void train(int r,int type,ScriptVm v){
        int i=r*7+type-1;
        used[i]=nearest(used[i],2*v.draw(),1<<24);
    }
    // New games draw 2 values per category in role order. Old sparse
    // saves may lack some entries. Never reroll a recorded zero XP.
    void prepare(ScriptVm v){
        int[] d=party.data;
        for(int r=0;r<5;r++)for(int j=0;j<7;j++){
            int i=7*r+j;
            if(d[Party.SECONDARY+i]!=0)continue;
            d[Party.SECONDARY+i]=Math.min(99,d[36+r]+2+nearest(0,2*v.draw(),1<<24));
            d[Party.PRACTICE+i]=nearest(0,20*v.draw(),1<<24);
        }
    }
    void distribute(int r,int amount,byte[] costs,ScriptVm v)throws IOException{
        if(r>=5)return;
        int[] d=party.data;
        int total=0;
        for(int i=7*r;i<7*r+7;i++)total+=used[i];
        if(total==0)return;
        for(int i=7*r;i<7*r+7;i++){
            if(used[i]==0)continue;
            int attr=i%7+1,k=Party.SECONDARY+i;
            int xp=nearest(d[Party.PRACTICE+i],2L*amount*used[i],total);
            for(;;){
                int cost=MapData.word(costs,d[k]*2);
                FieldData.check(cost>0);
                if(xp<cost)break;
                if(d[k]>=99){xp%=cost;break;}
                xp-=cost;
                d[k]++;
                int index=6*STATS[attr]+r;
                int add=1+v.roll(2);
                d[index]=Math.min(999,d[index]+add);
                // DOS adds to the current pool too, before half recovery.
                if(attr<=2)d[index+12]+=add;
                event(r,attr,add);
            }
            d[Party.PRACTICE+i]=xp;
        }
    }
}
