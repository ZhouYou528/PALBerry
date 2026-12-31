package pb;

import java.io.IOException;
import java.util.*;
import java.util.zip.ZipFile;

/** Synthetic flow tests. With a private ZIP, also audit the shipped decoder. */
public final class ScriptTest {
    static byte[] code=new byte[8*40];
    static ScriptVm vm=new ScriptVm(code,16,new Random(100));
    static void eq(int got,int expected){
        if(got!=expected)throw new AssertionError(got+" != "+expected);
    }
    static void emit(int at,int... words){
        for(int i=0;i<4;i++){
            int n=i<words.length?words[i]:0;
            code[at*8+i*2]=(byte)n;code[at*8+i*2+1]=(byte)(n>>8);
        }
    }
    static void reject(int at)throws Exception{
        try{
            vm.start(at,2,false);
            for(int i=0;i<50;i++)if(vm.step()==ScriptVm.END)break;
            throw new AssertionError("expected invalid program at "+at);
        }catch(IOException ok){}
    }
    static void randomStreams(){
        ScriptVm sim=new ScriptVm(code,16,new Random(20));
        Random fixture=new Random(9900);
        for(int i=0;i<2048;i++){
            int count=i<3?new int[]{0,1,4096}[i]:fixture.nextInt(4097);
            int bound=i%2==0?1+fixture.nextInt(128):129+fixture.nextInt(65399);
            int state=sim.dice=i<2?i*0xffffff:fixture.nextInt(1<<24);
            for(int j=0;j<count;j++)state=(int)((state*0xfd43fdL+0xc39ec3L)&0xffffff);
            sim.skipRolls(count);
            eq(sim.dice,state);
            state=(int)((state*0xfd43fdL+0xc39ec3L)&0xffffff);
            eq(sim.roll(bound),(int)((long)state*bound>>24));
            eq(sim.dice,state);
        }
        System.out.println("PASS 2048 random stream jumps and bounded draws");
    }
    static void flow()throws Exception{
        emit(1,8);emit(2,4,10,7);emit(3,3,2,5);emit(4,0);
        emit(10,4,20);emit(11,1);emit(20,0xffff,12,0xffff,0x8102);emit(21,0);
        vm.start(1,2,false);
        eq(vm.step(),ScriptVm.MORE);
        for(int j=0;j<5;j++){
            eq(vm.step(),ScriptVm.MORE);eq(vm.actor,7);
            eq(vm.step(),ScriptVm.MORE);eq(vm.actor,7);
            eq(vm.step(),65535);eq(vm.a,12);eq(vm.b,65535);eq(vm.c,0x8102);
            eq(vm.step(),ScriptVm.MORE);eq(vm.actor,7);
            eq(vm.step(),ScriptVm.MORE);eq(vm.actor,2);
            eq(vm.step(),ScriptVm.MORE);
        }
        eq(vm.step(),ScriptVm.END);eq(vm.resume,2);
        emit(1,2,1,3);emit(2,1);emit(3,0);vm.start(1,3,true);
        for(int p:new int[]{1,1,2,3}){eq(vm.step(),ScriptVm.MORE);eq(vm.pc,p);}
        eq(vm.step(),ScriptVm.END);
        emit(1,2,3);vm.start(1,3,false);eq(vm.step(),ScriptVm.END);eq(vm.resume,3);
        emit(1,6,1,7);emit(7,6,101,23);emit(8,0xa2,3);
        vm.start(1,3,false);vm.step();eq(vm.pc,7);vm.step();eq(vm.pc,8);vm.step();
        if(vm.pc<9 || vm.pc>11)throw new AssertionError("random jump");
        emit(1,6,1,0);vm.start(1,3,false);eq(vm.step(),ScriptVm.END);
        vm.start(1,3,true);eq(vm.step(),ScriptVm.MORE);eq(vm.pc,1);
        reject(-1);reject(0);reject(40);
        emit(1,4,1);reject(1);
        emit(1,4,2,16);reject(1);
        emit(1,3,40);reject(1);
        emit(1,0xa2,0);reject(1);
        emit(39,1);reject(39);
        System.out.println("PASS return, self, replacement, counted loops, bounds, jump, random, stack limit");
    }
    static void audit(byte[] data)throws Exception{
        int[] kinds=new int[8],counts=new int[8];
        BitSet seen=new BitSet();
        int length=data.length/8;
        eq(length*8,data.length);
        ScriptVm cursor=new ScriptVm(data,65536,new Random(0));
        for(int i=0;i<length;i++){
            int op=FieldData.u(data,i*8),kind=ScriptVm.kind(op);
            counts[kind]++;
            if(!seen.get(op)){seen.set(op);kinds[kind]++;}
            if(i==0)continue; // reserved null script
            cursor.start(i,1,false);
            int result=cursor.step();
            eq(cursor.at,i);
            for(int k=0;k<3;k++){
                int pos=i*8+2+k*2;
                eq(k==0?cursor.a:k==1?cursor.b:cursor.c,(data[pos]&255)+256*(data[pos+1]&255));
            }
            if(kind==ScriptVm.FLOW){
                if(result!=ScriptVm.MORE && result!=ScriptVm.END)throw new AssertionError("flow "+i);
            }else eq(result,op);
        }
        eq(kinds[ScriptVm.UNHANDLED],0);eq(seen.cardinality(),164);
        eq(counts[ScriptVm.RESERVED],35);eq(length,42292);
        System.out.println("PASS "+length+" records, "+seen.cardinality()+" opcode IDs incl. reserved row");
        for(int k=0;k<8;k++)System.out.println(new String[]{"unhandled","control","field","party","battle","display","interaction","reserved"}[k]+
            " codes="+kinds[k]+" records="+counts[k]);
    }
    static void packedTiles(ZipFile zip)throws Exception{
        var e=zip.stream().filter(t->t.getName().toUpperCase().endsWith("GOP.MKF")).findFirst().get();
        TilePack pack=new TilePack();
        int size=0,total=0,count=0,pooled=0,frames=0;
        TilePool pool=new TilePool(1024);
        List<byte[]> tables=new ArrayList<>();
        List<byte[]> sums=new ArrayList<>();
        var digest=java.security.MessageDigest.getInstance("SHA-256");
        try(var stream=new java.io.DataInputStream(zip.getInputStream(e))){
            int base=Integer.reverseBytes(stream.readInt());
            int[] offsets=new int[base/4];offsets[0]=base;
            for(int i=1;i<offsets.length;i++)offsets[i]=Integer.reverseBytes(stream.readInt());
            for(int i=1;i<offsets.length;i++){
                int len=offsets[i]-offsets[i-1];if(len==0)continue;
                byte[] chunk=new byte[len];stream.readFully(chunk);
                byte[] table=pool.store(count,chunk);
                tables.add(table);pooled+=table.length;
                sums.add(digest.digest(chunk));
                frames+=MapData.word(chunk,0)-1;
                byte[] out=pack.pack(chunk);size+=out.length;total+=len;count++;
                if(!Arrays.equals(chunk,TilePack.expand(out,out==chunk?0:len)))throw new AssertionError("tile "+i);
            }
        }
        pool.finish();
        for(int i=count-1;i>=0;i--)
            if(!Arrays.equals(sums.get(i),digest.digest(pool.expand(i,tables.get(i)))))
                throw new AssertionError("pool tile "+i);
        var field=TilePool.class.getDeclaredField("frames");field.setAccessible(true);
        int unique=0;
        for(byte[] b:(byte[][])field.get(pool))if(b!=null){pooled+=b.length;unique++;}
        System.out.println("PASS "+count+" pooled GOP banks: "+frames+" frames, "+unique+
            " unique, "+pooled+" bytes including map tables (excluding JVM headers and references)");
        if(size>=total || pooled>=size*3/4)throw new AssertionError("RAM target");
        poolEdges();
        System.out.println("PASS byte equality for "+count+" map graphics banks "+total+" to "+size+" bytes");
        Random r=new Random(9900);
        for(int n:new int[]{0,1,63,64,255,256,4096,65536,524288}){
            byte[] buf=new byte[n];
            for(int j=0;j<4;j++){
                if(j!=0)r.nextBytes(buf);
                if(j==2)for(int k=0;k<n;k++)buf[k]&=3;
                byte[] packed=pack.pack(buf);
                if(!Arrays.equals(buf,TilePack.expand(packed,packed==buf?0:n)))throw new AssertionError("round trip");
            }
        }
        try{TilePack.expand(new byte[]{0,0,0},4);throw new AssertionError("bad distance accepted");}
        catch(IOException expected){}
    }
    static void poolEdges()throws Exception{
        // Same length and hash, different bytes. Include both end-pointer formats
        // and nonstandard banks that must survive whole-bank fallback.
        byte[][] v={{3,0,4,0,0,0,0,31,1,0},{3,0,4,0,5,0,1,0,0,31},
            {2,0,0,0,0,31},{3,0,9,0,0,0,0,0},{2,0,3,0,1,2,3},{1},new byte[512]};
        TilePool pool=new TilePool(v.length);
        byte[][] out=new byte[v.length][];
        for(int i=0;i<v.length;i++)out[i]=pool.store(i,v[i]);
        pool.finish();
        for(int i=0;i<v.length;i++)
            if(!Arrays.equals(v[i],pool.expand(i,out[i])))throw new AssertionError("fallback "+i);
        try{TilePack.expandInto(new byte[]{0,1,0},new byte[6],2,4);throw new AssertionError("cross frame");}
        catch(IOException expected){}
        System.out.println("PASS tile collisions, offset sentinel, fallback, isolated back references");
    }
    public static void main(String[] args)throws Exception{
        randomStreams();flow();
        if(args.length>0)try(ZipFile zip=new ZipFile(args[0])){
            audit(EditionTest.bank(zip,"SSS.MKF")[4]);
            packedTiles(zip);
        }
    }
}
