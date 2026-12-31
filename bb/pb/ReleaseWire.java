package pb;

import java.io.*;
import javax.microedition.io.*;
import bbl21.bc.crypto.tls.BBClient;
import bbl21.me.security.SecureRandom;

/** Anonymous, fixed-origin TLS. User chooses Wi-Fi or direct carrier TCP.
 * One request per operation, even for a release containing many CODs. */
final class ReleaseWire {
    private volatile StreamConnection socket;
    private volatile InputStream input;
    private volatile OutputStream output;
    private volatile boolean closed;
    volatile int received;
    volatile String stage="Starting";
    // All routes use the same authenticated TLS origin. Only N selects the carrier.
    static final int WIFI='U',STANDARD='W',FACTORY='R',MOBILE='N';
    private final int route;
    ReleaseWire(int selected){route=selected;}
    static String label(int route){
        if(route==WIFI)return "Wi-Fi 8443";
        if(route==STANDARD)return "Wi-Fi 443";
        if(route==FACTORY)return "OS Wi-Fi 443";
        return "Mobile 443";
    }
    private void check()throws IOException{if(closed)throw new IOException("Cancelled");}
    void close(){
        closed=true;
        try{if(socket!=null)socket.close();}catch(Exception ignored){}
        try{if(output!=null)output.close();}catch(Exception ignored){}
        try{if(input!=null)input.close();}catch(Exception ignored){}
    }
    private static String path(Ota plan){return plan==null?"stable.txt":plan.module+".pbu";}
    String address(Ota plan){
        return "https://"+UpdateTLS.HOST+(route==WIFI?":8443/":"/")+path(plan);
    }
    byte[] request(Ota plan)throws IOException{
        stage="Preparing TLS";
        SecureRandom random=UpdateTLS.entropy();check();
        if(route==FACTORY){
            stage="W1 Wi-Fi";
            try{socket=new WifiDial().open();}
            catch(NoClassDefFoundError unavailable){throw new IOException("No OS interface");}
        }else{
            if(route!=WIFI && route!=STANDARD && route!=MOBILE)throw new IOException("Unknown route");
            stage=route==WIFI?"W3 Wi-Fi":route==STANDARD?"W2 Wi-Fi":"N1 Mobile";
            // Some MIDP policies deny opening raw TCP on the HTTPS port.
            // Connect to the site's alternate TLS listener without changing SNI,
            // Host, trusted roots, HTTP paths or package verification.
            int port=route==WIFI?8443:443;
            socket=(StreamConnection)Connector.open("socket://"+UpdateTLS.HOST+":"+port+";deviceside=true"+
                (route==MOBILE?"":";interface=wifi"),Connector.READ_WRITE,true);
        }
        check();stage="Read stream";input=socket.openInputStream();
        check();stage="Write stream";output=socket.openOutputStream();check();
        stage="TLS 1.2";
        UpdateTLS peer=new UpdateTLS();
        BBClient pipe;
        try{pipe=peer.connect(input,output,random);}
        catch(IOException failure){
            if(peer.issue!=null)throw new IOException(peer.issue);
            throw new IOException("Handshake");
        }
        check();stage="HTTPS";
        String path=path(plan);
        String header="GET /"+path+" HTTP/1.1\r\nHost: "+UpdateTLS.HOST+
            "\r\nUser-Agent: PALBerry/"+BuildInfo.VERSION+"\r\nAccept-Encoding: identity\r\nConnection: close\r\n\r\n";
        OutputStream out=pipe.getOutputStream();out.write(header.getBytes("UTF-8"));out.flush();
        return reply(pipe.getInputStream(),plan==null?4096:plan.bytes,plan!=null,this);
    }
    private static String line(InputStream in)throws IOException{
        StringBuffer b=new StringBuffer();
        while(b.length()<2048){
            int x=in.read();
            if(x<0)throw new EOFException("Short response");
            if(x==10)return b.toString();
            if(x!=13)b.append((char)x);
        }
        throw new IOException("Long header");
    }
    static byte[] reply(InputStream in,int limit,boolean exact)throws IOException{
        return reply(in,limit,exact,null);
    }
    private static void read(DataInputStream in,byte[] body,int at,int length,ReleaseWire job)throws IOException{
        int end=at+length;
        while(at<end){
            int next=Math.min(end-at,8192);
            in.readFully(body,at,next);
            at+=next;
            if(job!=null)job.received=at;
        }
    }
    private static byte[] reply(InputStream in,int limit,boolean exact,ReleaseWire job)throws IOException{
        String s=line(in);
        if(!s.startsWith("HTTP/1.1 200 ") && !s.startsWith("HTTP/1.0 200 "))
            throw new IOException("HTTP "+(s.length()>=12?s.substring(9,12):"error"));
        int len=-1;
        boolean chunks=false;
        for(int i=0;;i++){
            if(i>64)throw new IOException("Headers");
            s=line(in).toLowerCase();
            if(s.length()==0)break;
            int split=s.indexOf(':');
            if(split<1)throw new IOException("Header");
            String key=s.substring(0,split),v=s.substring(split+1).trim();
            if(key.equals("content-length")){
                if(len>=0 || v.length()>7)throw new IOException("Length");
                try{len=Integer.parseInt(v);}catch(NumberFormatException bad){throw new IOException("Length");}
                if(len<1||len>limit)throw new IOException("Size");
            }else if(key.equals("transfer-encoding")){
                if(!v.equals("chunked"))throw new IOException("Transfer");
                chunks=true;
            }else if(key.equals("content-encoding") && !v.equals("identity"))throw new IOException("Encoding");
        }
        DataInputStream stream=new DataInputStream(in);
        if(!chunks){
            if(len<1 || (exact && len!=limit))throw new IOException("Length");
            byte[] body=new byte[len];read(stream,body,0,len,job);return body;
        }
        if(len>=0)throw new IOException("Ambiguous length");
        byte[] body=new byte[limit];
        int at=0;
        for(;;){
            s=line(in);
            int semi=s.indexOf(';');
            if(semi>=0)s=s.substring(0,semi);
            int n;
            try{n=Integer.parseInt(s.trim(),16);}catch(NumberFormatException bad){throw new IOException("Chunk");}
            if(n==0)break;
            if(n<0||n>limit-at)throw new IOException("Chunk size");
            read(stream,body,at,n,job);at+=n;
            if(line(in).length()!=0)throw new IOException("Chunk delimiter");
        }
        if(at==limit)return body;
        if(exact||at==0)throw new IOException("Short download");
        byte[] out=new byte[at];System.arraycopy(body,0,out,0,at);return out;
    }
}
