package pb;
import java.io.*;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;

/**
 * Reads only the named ZIP. Never changes earlier imports. A new directory
 * is usable only after a verified pass writes its READY.TXT marker.
 */
final class DeviceFiles implements Bundle.Store {
    static final String ROOT="file:///store/home/user/PALBerry/";
    private static final String ZIP=ROOT+"PAL_DOS.zip";
    private final Bench bench;
    private FileConnection input, output;
    private String dir,folder;
    private int last=-1;
    private long display;
    private final String[] created=new String[24];
    private int count;

    DeviceFiles(Bench b){bench=b;}
    private static FileConnection file(String url,int mode) throws IOException {
        return (FileConnection)Connector.open(url,mode);
    }
    private static void close(FileConnection f){
        if(f!=null) try{f.close();}catch(Exception ignored){}
    }
    private static void mkdir(String path,boolean fresh) throws IOException {
        FileConnection f=file(path,Connector.READ_WRITE);
        try{
            if(!f.exists()) f.mkdir();
            else if(fresh || !f.isDirectory()) throw new IOException("Folder in use");
        }finally{close(f);}
    }
    private static String freeName(String base,String suffix)throws IOException{
        for(int i=1;i<=999;i++){
            String s=base+i+suffix;
            FileConnection f=file(ROOT+s,Connector.READ);
            try{if(!f.exists()) return s;}finally{close(f);}
        }
        throw new IOException("Too many test folders");
    }
    static String report(String value)throws IOException{
        mkdir(ROOT,false);
        String name=freeName("Report",".txt");
        byte[] bytes=value.getBytes("UTF-8");
        FileConnection f=file(ROOT+name,Connector.READ_WRITE);
        try{
            f.create();
            OutputStream s=f.openOutputStream();
            try{s.write(bytes);}finally{s.close();}
        }finally{close(f);}
        f=file(ROOT+name,Connector.READ);
        try{
            InputStream in=f.openInputStream();
            try{
                for(int i=0;i<bytes.length;i++) if(in.read()!=(bytes[i]&255)) throw new IOException("Device read mismatch");
                if(in.read()!=-1) throw new IOException("Device length mismatch");
            }finally{in.close();}
        }finally{close(f);}
        return "Device / PALBerry / "+name;
    }
    String load()throws IOException{
        input=file(ZIP,Connector.READ);
        try {
            if(!input.exists()) throw new IOException("Need Device / PALBerry / PAL_DOS.zip");
            Bundle bundle=new Bundle(this,false);
            bundle.run();
            return "OK  "+bundle.files()+" files  /  "+(bundle.bytes()/1024)+" KiB  /  "+folder;
        }finally{close(output); close(input);}
    }
    public long size()throws IOException{return input.fileSize();}
    public InputStream open()throws IOException{return input.openInputStream();}
    public void begin(int total)throws IOException{
        long free=input.availableSize();
        if(free>=0 && free<total+1048576L) throw new IOException("Device space low");
        folder=freeName("Data","/");
        String target=ROOT+folder;
        mkdir(target,true);
        dir=target;
    }
    public OutputStream create(String name)throws IOException{
        close(output);
        output=file(dir+name,Connector.READ_WRITE);
        output.create();
        created[count++]=dir+name;
        return output.openOutputStream();
    }
    public void progress(String name,int done,int total)throws IOException{
        int pct=(int)(100L*done/total);
        if(bench.stopped())throw new IOException("Import cancelled");
        long now=System.currentTimeMillis();
        if(pct!=last && (now-display>=240 || pct==100)){
            last=pct;display=now;
            bench.status("Import "+pct+"%   "+name);
        }
    }
    public void commit()throws IOException{
        OutputStream marker=create("READY.TXT");
        try {marker.write("PALBerry DOS check 1\r\n".getBytes("UTF-8"));}
        finally{marker.close();}
        close(output);output=null;
    }
    private static void cleanup(String name){
        FileConnection f=null;
        try{
            f=file(name,Connector.READ_WRITE);
            if(f.exists())f.delete();
        }catch(Exception ignored){}finally{close(f);}
    }
    public void abort(){
        close(output);output=null;
        for(int i=count-1;i>=0;i--) cleanup(created[i]);
        if(dir!=null)cleanup(dir);
    }
}
