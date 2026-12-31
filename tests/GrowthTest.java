import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Test the actual MIDlet classes. Only the harness can see the DOS observations. */
final class GrowthTest extends DuelTest {
    static final int[] FIELDS={6,7,8,9,10,17,18,19,20,21};
    static int xp,lev,primary,first,serial;
    static Object ai,g;
    static int[] used;
    static final Map<String,Integer> totals=new LinkedHashMap<>();
    static void equal(int value,int expected,String label){
        if(value!=expected)throw new AssertionError("row "+serial+" "+label+
            " java="+value+" DOS="+expected);
    }
    static void snapshot(int role,int[] row,int at,boolean set){
        for(int i=0;i<26;i++){
            int j=i-12;
            int index=i<10?FIELDS[i]*6+role:i==10?primary+role:i==11?36+role:
                (j%2==0?xp:lev)+role*7+j/2;
            if(set)data[index]=row[at+i];
            else equal(data[index],row[at+i],"role "+role+" field "+i);
        }
    }
    static void reloadState()throws Exception{
        Object game=play();
        Class<?> type=game.getClass().getDeclaredField("loading").getType();
        Method write=type.getDeclaredMethod("write",int.class,game.getClass());
        Method read=type.getDeclaredMethod("read",int.class,game.getClass());
        write.setAccessible(true);read.setAccessible(true);
        int part=stat("part");
        int[] prior=data.clone();int q=n(ai,"dice");
        write.invoke(null,2,game);
        Object save=read.invoke(null,2,game);
        Sweep.method(story,"reset").invoke(story);
        Sweep.method(save,"restore",game.getClass()).invoke(save,game);
        equal(n(ai,"dice"),q,"RMS random state");
        equal(stat("part"),part,"RMS part");
        require(Arrays.equals(prior,data),"RMS changed party at "+serial);
    }
    static void action(int[] row)throws Exception{
        start(0,1,8);
        int kind=row[0],spell=row[1];
        if(spell==296)data[54]=75;
        if(spell>0 && spell!=296){data[108]=0;data[192]=spell;}
        a(rules,"intent")[0]=kind;a(rules,"refs")[0]=spell;a(rules,"target")[0]=0;
        used[kind-1]=row[3];
        Commands.put(ai,"dice",row[2]);
        Sweep.method(film,"before").invoke(film);
        Sweep.method(rules,"player",int.class,ai.getClass()).invoke(rules,0,ai);
        equal(n(ai,"dice"),row[4],"action "+kind+" spell "+spell+" RNG");
        for(int i=0;i<7;i++)equal(used[i],row[5+i],"counter "+i+" for "+kind+"/"+spell);
        // Repainting without a logic tick must not grant practice again.
        render();render();
        equal(n(ai,"dice"),row[4],"paint changed RNG");
        for(int i=0;i<7;i++)equal(used[i],row[5+i],"repaint changed counter "+i);
    }
    static void checkAll()throws Exception{
        Sweep.method(story,"reset").invoke(story);enter.invoke(play(),1,1344,288,0);
        ai=get(battle,"ai");g=get(battle,"growth");used=a(g,"used");
        xp=n(party,"PRACTICE");lev=n(party,"SECONDARY");primary=n(party,"EXP");first=n(party,"MEMBERS");
        Method reset=Sweep.method(battle,"reset"),prepare=Sweep.method(g,"prepare",ai.getClass());
        Method finish=Sweep.method(battle,"finish",ai.getClass());
        long[] times=new long[5000];int samples=0;
        for(String line:Files.readAllLines(Path.of(System.getenv("PB_GROWTH")))){
            serial++;
            String tag=line.substring(0,line.indexOf(' '));
            int[] z=Arrays.stream(line.substring(tag.length()+1).split(" ")).mapToInt(Integer::parseInt).toArray();
            totals.merge(tag,1,Integer::sum);
            if(tag.equals("action")){action(z);continue;}
            if(tag.equals("init")){
                Sweep.method(party,"reset").invoke(party);
                Commands.put(ai,"dice",z[0]);prepare.invoke(g,ai);
                equal(n(ai,"dice"),z[1],"new party dice");
                for(int i=0;i<35;i++){
                    equal(data[xp+i],z[2+2*i],"initial xp "+i);
                    equal(data[lev+i],z[3+2*i],"initial level "+i);
                }
                prepare.invoke(g,ai);equal(n(ai,"dice"),z[1],"initialized twice");
                continue;
            }
            reset.invoke(battle);
            int r=z[0];
            data[first]=r;data[n(party,"COUNT")]=1;
            Commands.put(story,"part",17);
            if(tag.equals("team")){
                Commands.put(ai,"dice",z[0]);data[n(party,"COUNT")]=z[2];
                int at=3;
                for(int i=0;i<z[2];i++){
                    int role=data[first+i]=z[at++];
                    snapshot(role,z,at,true);at+=26;
                    System.arraycopy(z,at,used,role*7,7);at+=7;
                }
                Commands.put(battle,"experience",z[1]);Commands.put(battle,"result",n(battle,"WON"));
                finish.invoke(battle,ai);
                equal(n(ai,"dice"),z[at++],"team end dice");
                for(int i=0;i<z[2];i++){
                    snapshot(data[first+i],z,at,false);at+=26;
                }
                equal(at,z.length,"team width");
                continue;
            }
            boolean chain=tag.equals("chain");
            if(tag.equals("level")){
                // Use each DOS base stat roll a second time through the
                // script opcode, independent of the field VM's own RNG.
                snapshot(r,z,3,true);
                Commands.put(ai,"dice",z[1]);
                Object field=get(story,"main");
                Commands.put(field,"actor",r);Commands.put(field,"a",1);
                Sweep.method(party,"apply",story.getClass(),ai.getClass(),int.class)
                    .invoke(party,story,field,0x8d);
                equal(n(ai,"dice"),z[36],"script level RNG");
                for(int i=0;i<10;i++)if(i!=3 && i!=4)
                    equal(data[6*FIELDS[i]+r],z[37+i],"script level base stat "+i);
            }
            if(chain)equal(n(ai,"dice"),z[1],"continuity");else Commands.put(ai,"dice",z[1]);
            snapshot(r,z,3,!chain);
            System.arraycopy(z,29,used,r*7,7);
            Commands.put(battle,"experience",z[2]);Commands.put(battle,"result",n(battle,"WON"));
            long start=System.nanoTime();
            finish.invoke(battle,ai);
            times[samples++]=System.nanoTime()-start;
            equal(n(ai,"dice"),z[36],"end dice");
            snapshot(r,z,37,false);
            if(chain && totals.get("chain")%50==0)reloadState();
        }
        require(serial==1077 && totals.get("team")==20 && totals.get("level")==495 && totals.get("init")==32 && totals.get("chain")==299
            && totals.get("action")==124 && totals.get("tie")==6 && totals.get("split")==40
            && totals.get("bonus")==35 && totals.get("cap")==20 && totals.get("capped")==5 && totals.get("begin")==1,
            "incomplete matrix "+totals);
        Arrays.sort(times,0,samples);
        System.out.println("PASS DOS settlement "+totals+" rows="+serial+
            " host median/p95 us="+times[samples/2]/1000+"/"+times[samples*95/100]/1000);
        Sweep.method(story,"reset").invoke(story);
        enter.invoke(play(),1,1344,288,0);
        for(int q:new int[]{0,0xffffff}){Commands.put(ai,"dice",q);reloadState();}
        // One missing pair in a partially populated legacy slot must
        // not disturb existing zero XP or the other 33 pairs.
        data[xp]=0;data[lev+17]=0;data[xp+17]=0;
        int[] prior=data.clone();
        Commands.put(ai,"dice",123);
        prepare.invoke(g,ai);
        long q=(123L*0xfd43fd+0xc39ec3)&0xffffff;
        equal(n(ai,"dice"),(int)((q*0xfd43fd+0xc39ec3)&0xffffff),"two missing draws");
        require(data[lev+17]>0,"missing secondary level");
        for(int i=0;i<35;i++)if(i!=17){
            equal(data[lev+i],prior[lev+i],"legacy level");
            equal(data[xp+i],prior[xp+i],"legacy xp");
        }
        reloadState();
        System.out.println("PASS 495 scripted growth checks, sparse legacy XP, RMS party and RNG endpoints");
    }
}
