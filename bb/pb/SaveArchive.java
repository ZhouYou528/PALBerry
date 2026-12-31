package pb;
import java.io.*;
import java.util.Enumeration;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;

/** Save files contain only a bounded Journal, never a path or executable data. */
final class SaveArchive {
    private static final int MAGIC=0x50425301;
    static final String PREFIX=DosEdition.SAVES,MANUAL=PREFIX+"Keep.";
    static String name(int i)throws IOException{
        if(i<1 || i>999)throw new IOException("Save number");
        return "Save"+i+".pbs";
    }
    // Only enumerate the application's own fixed namespace. No path from a file
    // or directory entry is ever passed to Connector.open.
    static int[] list()throws IOException{
        boolean[] present=new boolean[1000];int n=0;
        FileConnection dir=Atlas.open(DeviceFiles.ROOT);
        try{
            if(dir.exists())for(Enumeration e=dir.list();e.hasMoreElements();){
                String s=(String)e.nextElement();
                if(s.length()<9 || s.length()>11 || !s.startsWith("Save") || !s.endsWith(".pbs"))continue;
                int id;
                try{id=Integer.parseInt(s.substring(4,s.length()-4));}catch(NumberFormatException bad){continue;}
                if(id>0 && id<1000 && !present[id] && s.equals(name(id))){present[id]=true;n++;}
            }
        }finally{dir.close();}
        int[] result=new int[n];
        for(int id=1;id<present.length;id++)if(present[id])result[--n]=id;
        return result;
    }
    static byte[] read(int id)throws IOException{
        FileConnection file=Atlas.open(DeviceFiles.ROOT+name(id));
        try{
            long size=file.fileSize();
            if(size<32 || size>SaveStore.MAX+64)throw new IOException("Invalid length");
            DataInputStream in=new DataInputStream(file.openInputStream());
            try{
                if(in.readInt()!=MAGIC || !PREFIX.equals(in.readUTF()))throw new IOException("Other edition");
                int length=in.readInt(),crc=in.readInt();
                if(length<24 || length>SaveStore.MAX-4 || size!=14+PREFIX.length()+length)
                    throw new IOException("Invalid save");
                byte[] bytes=new byte[length];in.readFully(bytes);
                if(in.read()!=-1 || Bundle.checksum(bytes)!=crc)throw new IOException("Bad checksum");
                return bytes;
            }finally{in.close();}
        }finally{file.close();}
    }
    static String export(byte[] bytes)throws IOException{
        DeviceFiles.mkdir(DeviceFiles.ROOT,false);
        String leaf=DeviceFiles.freeName("Save",".pbs");
        int id=Integer.parseInt(leaf.substring(4,leaf.length()-4));
        FileConnection file=(FileConnection)Connector.open(DeviceFiles.ROOT+name(id),Connector.READ_WRITE);
        try{
            if(file.exists())throw new IOException("Already exists");
            file.create();
            DataOutputStream out=new DataOutputStream(file.openOutputStream());
            try{
                out.writeInt(MAGIC);out.writeUTF(PREFIX);out.writeInt(bytes.length);
                out.writeInt(Bundle.checksum(bytes));out.write(bytes);out.flush();
            }finally{out.close();}
        }finally{file.close();}
        byte[] verify=read(id);
        if(verify.length!=bytes.length)throw new IOException("Read back");
        for(int i=0;i<bytes.length;i++)if(verify[i]!=bytes[i])throw new IOException("Read back");
        return leaf;
    }
    // Observe only the static legacy header for the launcher. The complete
    // payload is checked against the actual edition before installing a restore.
    static String summary(byte[] data)throws IOException{
        if(data==null)return "空槽";
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(data));
        int magic=in.readInt(),limit=in.readUnsignedShort(),scene=in.readUnsignedShort();
        int x=in.readUnsignedShort(),y=in.readUnsignedShort(),dir=in.readUnsignedByte();
        in.readUnsignedByte();in.readUnsignedByte();
        int cash=in.readInt();
        if(magic<0x50424632 || magic>0x50424635 || limit==0 || scene==0 || x>=2048 || y>=2048 ||
            dir>3 || cash<0 || cash>999999 || data.length<23+7*(limit-1))throw new IOException("Save header");
        String place=scene==1 && x<960 && y>=960?"厨房":scene<=2?"客房":scene==3?"客栈":
            scene==4?"余杭镇":scene==5?"渔港":scene==6?"十里坡":scene>=15 && scene<=18?"仙灵岛":
            scene==19 || scene==20?"水月宫":"场景 "+scene;
        return place+"    "+cash+" 文";
    }
}
