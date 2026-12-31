package pb;

import java.io.*;
import javax.microedition.io.*;
import bbl21.bc.util.encoders.Hex;

/** Temporary, device-only handoff of the verified release. No file access, proxy
 * or redirects. MIDP may bind all interfaces, so reject non-loopback peers
 * before reading anything. The OS installer resolves the relative COD URLs. */
final class OtaServer implements Runnable {
    private static final String LOCAL="127.0.0.1";
    private volatile StreamConnectionNotifier listener;
    private final String host,prefix;
    private final int port;
    private volatile boolean pageRead;
    private volatile String pending;
    private final Ota plan;
    private final byte[][] parts;
    private final long expires;
    private final boolean[] sent;
    private volatile boolean stopped;
    private volatile StreamConnection active;
    private volatile long limit;
    private volatile int count;
    private volatile String reason;
    private static final int LIFETIME=180000;
    OtaServer(Ota release,byte[][] data)throws IOException{
        plan=release;parts=data;sent=new boolean[release.size.length];
        // Some BlackBerry transports reject the portless MIDP socket:// form.
        // Request a non-privileged port explicitly, below the signed short limit.
        byte[] nonce=new byte[18];UpdateTLS.entropy().nextBytes(nonce);
        port=20000+(((nonce[16]&255)*256+(nonce[17]&255))%12000);
        host=LOCAL+":"+port;
        byte[] token=new byte[16];
        System.arraycopy(nonce,0,token,0,16);
        prefix="/"+new String(Hex.encode(token),"UTF-8")+"/";
        expires=System.currentTimeMillis()+LIFETIME;
    }
    void listen(String options)throws IOException{
        // Only acceptAndOpen is needed. No reliance on getLocalPort().
        Connection c=Connector.open("socket://:"+port+options);
        if(!(c instanceof StreamConnectionNotifier)){
            drop(c);throw new IOException("No local listener");
        }
        listener=(StreamConnectionNotifier)c;
    }
    String url(){return "http://"+host+prefix+"install.html";}
    String jad(){return "http://"+host+prefix+plan.name(parts.length-1);}
    void waiting(String message){pending=message;}
    boolean running(){return !stopped;}
    boolean reusable(){return !stopped && count==0 && expires-System.currentTimeMillis()>60000;}
    private synchronized void watch(StreamConnection s){
        active=s;limit=System.currentTimeMillis()+12000;notifyAll();
    }
    private void watchdog(){
        while(!stopped){
            StreamConnection stalled;
            synchronized(this){
                long now=System.currentTimeMillis();
                if(stopped || now>=expires)break;
                long wake=active==null?expires:Math.min(limit,expires);
                if(wake>now){
                    try{wait(wake-now);}catch(InterruptedException end){break;}
                    continue;
                }
                stalled=active;active=null;
            }
            drop(stalled);
        }
        close();
    }
    void start(){
        new Thread(this).start();
        new Thread(new Runnable(){
            public void run(){watchdog();}
        }).start();
    }
    private static void drop(Connection c){if(c!=null)try{c.close();}catch(Exception ignored){}}
    void close(){
        synchronized(this){if(stopped)return;stopped=true;notifyAll();}
        drop(listener);drop(active);
    }
    String status(){
        if(reason!=null)return reason;
        if(count==parts.length)return "Files sent. Confirm in installer.";
        if(stopped)return "Local session ended";
        if(count>0)return "Sent "+count+" / "+parts.length+" files";
        if(pageRead)return "Browser OK. Choose Install.";
        return pending!=null?pending:"Starting installer";
    }
    private static boolean loopback(String peer){
        // Some MIDP runtimes return InetAddress.toString(), including its slash.
        return LOCAL.equals(peer) || "/127.0.0.1".equals(peer) || "localhost/127.0.0.1".equals(peer);
    }
    public void run(){
        try{
            while(!stopped && System.currentTimeMillis()<expires){
                StreamConnection s=listener.acceptAndOpen();
                try{
                    watch(s);
                    if(stopped)break;
                    if(s instanceof SocketConnection && loopback(((SocketConnection)s).getAddress())){
                        serve(s);
                    }
                }catch(IOException ignored){} // browser closed a speculative connection
                finally{drop(s);watch(null);}
            }
        }catch(Throwable failure){
            if(!stopped)reason="L5 Accept - "+Updater.errorName(failure);
        }
        finally{close();}
    }
    private static String line(InputStream in)throws IOException{
        StringBuffer b=new StringBuffer();
        while(b.length()<2048){
            int c=in.read();
            if(c<0)throw new EOFException();
            if(c==10)return b.toString();
            if(c==13){
                if(in.read()!=10)throw new IOException("Header");
                return b.toString();
            }
            if(c<32 && c!=9)throw new IOException("Header");
            b.append((char)c);
        }
        throw new IOException("Long header");
    }
    private void serve(StreamConnection s)throws IOException{
        InputStream in=s.openInputStream();
        OutputStream out=null;
        try{
            String first=line(in);
            boolean head=first.startsWith("HEAD ");
            if(!head && !first.startsWith("GET "))return;
            int stop=first.indexOf(' ',head?5:4);
            if(stop<0 || !(first.endsWith(" HTTP/1.0")||first.endsWith(" HTTP/1.1")) ||
                stop!=first.length()-9)return;
            String path=first.substring(head?5:4,stop);
            boolean matched=false;
            for(int n=0;;n++){
                if(n>=64)return;
                String header=line(in);
                if(header.length()==0)break;
                int k=header.indexOf(':');
                if(k<1)return;
                if(header.substring(0,k).toLowerCase().equals("host")){
                    if(matched || !host.equals(header.substring(k+1).trim()))return;
                    matched=true;
                }
            }
            if(!matched || stopped)return;
            int index=-1;
            String type="text/plain";
            byte[] data=null;
            boolean page=path.equals(prefix+"install.html");
            if(page){
                type="text/html";
                String body=
                    "<h2><a href='"+plan.name(parts.length-1)+"'>Install PALBerry "+plan.version+
                    "</a></h2><p>Keep PALBerry running while downloading.</p>";
                data=("<html><head><title>PALBerry</title></head><body>"+body+"</body></html>").getBytes("UTF-8");
            }else{
                for(int i=0;i<parts.length;i++){
                    if(path.equals(prefix+plan.name(i))){
                        index=i;data=parts[i];
                        type=i==parts.length-1?"text/vnd.sun.j2me.app-descriptor":"application/vnd.rim.cod";
                        break;
                    }
                }
            }
            int length=data==null?0:data.length;
            String response="HTTP/1.1 "+(data==null?"404 Not Found":"200 OK")+"\r\nContent-Type: "+type+
                "\r\nContent-Length: "+length+"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
            out=s.openOutputStream();out.write(response.getBytes("UTF-8"));
            if(!head && data!=null)out.write(data);
            out.flush();
            if(!head && page)pageRead=true;
            if(!head && index>=0 && !sent[index]){sent[index]=true;count++;}
        }finally{
            try{if(out!=null)out.close();}finally{in.close();}
        }
    }
}
