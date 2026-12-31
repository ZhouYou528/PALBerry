package pb;

import java.io.*;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;

/** Explicit export only. Neither install path requires file permissions. */
final class OtaFiles {
    private static final String USER="file:///store/home/user/";
    private static final String DOCS=USER+"documents/";
    private final String base;
    final String label;
    private final Ota update;
    private static FileConnection file(String url)throws IOException{
        return (FileConnection)Connector.open(url,Connector.READ_WRITE);
    }
    OtaFiles(Ota info)throws IOException{
        update=info;
        String root=DOCS;
        try{prepare(root);}
        catch(IOException e){root=USER;prepare(root);}
        catch(IllegalArgumentException e){root=USER;prepare(root);}
        base=root+info.folder+"/";
        label=(root.equals(DOCS)?"Documents / ":"Device / ")+info.folder;
    }
    private void prepare(String root)throws IOException{
        FileConnection folder=file(root+update.folder+"/");
        try{
            // Some JSR 75 implementations cache isDirectory() when opened.
            if(!folder.exists())folder.mkdir();
            else if(!folder.isDirectory() || !folder.canWrite())throw new IOException("folder");
        }finally{folder.close();}
    }
    private String path(int i){return base+update.name(i);}
    private void verify(FileConnection f,int i)throws IOException{
        if(f.fileSize()!=update.size[i])throw new IOException("conflict");
        DataInputStream in=new DataInputStream(f.openInputStream());
        byte[] data=new byte[update.size[i]];
        try{in.readFully(data);}finally{in.close();}
        update.check(i,data);
    }
    void put(int i,byte[] data)throws IOException{
        update.check(i,data);
        FileConnection f=file(path(i));
        boolean created=false,ready=false;
        try{
            if(!f.exists()){
                f.create();created=true;
                OutputStream out=f.openOutputStream();
                try{out.write(data);out.flush();}finally{out.close();}
            }
            verify(f,i);ready=true;
        }finally{
            if(created && !ready)try{f.delete();}catch(IOException ignored){}
            f.close();
        }
    }
}
