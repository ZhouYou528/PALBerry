package pb;
import java.io.*;
import java.util.zip.*;

/** No original data in fixtures. Mutations affect only the test process. */
public final class EditionTest {
    static byte[][] bank(ZipFile z,String name)throws Exception{
        ZipEntry e=z.stream().filter(x->x.getName().toUpperCase().endsWith(name)).findFirst().get();
        try(InputStream in=z.getInputStream(e)){return MapData.archive(in,e.getSize(),4194304);}
    }
    static void reject(byte[][] m,byte[][] a,byte[][] s,String message)throws Exception{
        try{Edition.detect(m,a,s);throw new AssertionError("accepted "+message);}
        catch(IOException err){if(!err.getMessage().contains(message))throw err;}
    }
    public static void main(String[] args)throws Exception{
        try(ZipFile z=new ZipFile(args[0])){
            byte[][] m=bank(z,"MAP.MKF"),a=bank(z,"MGO.MKF"),s=bank(z,"SSS.MKF");
            Edition e=Edition.detect(m,a,s);
            if(!(e instanceof DosEdition)||!e.savePrefix.equals("PB.DOS1.")||
                e.objectSize!=12||e.codec.decode(m[1]).length!=65536)throw new AssertionError();
            s[3][2]^=1;
            if(!Edition.detect(m,a,s).savePrefix.equals(e.savePrefix))throw new AssertionError("text index");
            s[3][2]^=1;
            for(int idx:new int[]{0,1,2,4}){
                s[idx][3]^=1;reject(m,a,s,"script");s[idx][3]^=1;
            }
            byte[][] other={new byte[12]};
            reject(m,other,s,"Mixed");
            s[2]=new byte[14];
            reject(m,a,s,"object size");
            reject(other,other,s,"Win95-like");
            reject(new byte[0][],a,s,"Empty graphics");
            reject(m,a,new byte[2][],"Missing SSS");
            System.out.println("PASS DOS profile, save key, text-only variant and incompatible format checks");
        }
    }
}
