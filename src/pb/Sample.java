package pb;

import java.io.*;

/** Runs the production ZIP path against two synthetic entries, entirely in RAM. */
public final class Sample extends OutputStream implements Bundle.Store {
    private byte[] archive;
    private int bytes;
    public void check() throws IOException {
        InputStream stream=getClass().getResourceAsStream(BuildInfo.PROBE);
        if(stream==null) throw new IOException("Missing self test");
        try {
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            byte[] b=new byte[1024];
            int n;
            while((n=stream.read(b))>0) buf.write(b,0,n);
            archive=buf.toByteArray();
        } finally {stream.close();}
        new Bundle(this,true).run();
    }
    public long size(){ return archive.length; }
    public InputStream open(){return new ByteArrayInputStream(archive);}
    public OutputStream create(String name){return this;}
    public void begin(int total){ bytes=0; }
    public void write(int v){bytes++;}
    public void write(byte[] b,int pos,int len){bytes+=len;}
    public void progress(String name,int done,int total){}
    public void commit() throws IOException {
        if(bytes!=131080) throw new IOException("Self-test length");
    }
    public void abort(){}
}
