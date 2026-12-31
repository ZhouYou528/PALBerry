package pb;

import java.io.IOException;
import javax.microedition.io.Connection;
import javax.microedition.io.StreamConnection;
import net.rim.device.api.io.transport.ConnectionAttemptListener;
import net.rim.device.api.io.transport.ConnectionDescriptor;
import net.rim.device.api.io.transport.ConnectionFactory;
import net.rim.device.api.io.transport.TransportDescriptor;
import net.rim.device.api.io.transport.TransportInfo;

/** OS 7 only. One selected transport, never implicit carrier or MDS fallback. */
final class WifiDial implements ConnectionAttemptListener {
    private volatile Exception reason;
    public boolean attempting(TransportDescriptor transport,int attempt,String url){return true;}
    public void attemptSucceeded(int attempt,ConnectionDescriptor result){}
    public void attemptFailed(TransportDescriptor transport,int attempt,String url,Exception error){reason=error;}
    public void attemptAborted(String url,Exception error){reason=error;}
    StreamConnection open()throws IOException{
        int wifi=TransportInfo.TRANSPORT_TCP_WIFI;
        ConnectionFactory factory=new ConnectionFactory();
        factory.setPreferredTransportTypes(new int[]{wifi});
        factory.setAttemptsLimit(1);
        factory.setConnectionTimeout(18000);
        factory.setConnectionAttemptListener(this);
        ConnectionDescriptor d=factory.getConnection("socket://"+UpdateTLS.HOST+":443",wifi,null);
        if(d==null){
            if(reason instanceof SecurityException)throw (SecurityException)reason;
            if(!TransportInfo.isTransportTypeAvailable(wifi))throw new IOException("Wi-Fi offline");
            throw new IOException(reason instanceof IOException?"TCP failed":"No route");
        }
        Connection c=d.getConnection();
        if(c instanceof StreamConnection)return (StreamConnection)c;
        if(c!=null)c.close();
        throw new IOException("No socket");
    }
}
