package pb;
import java.io.*;
import net.rim.device.api.io.Seekable;

/** Optional OS 7 positioning. No new connection, filename or permissions. */
final class ScoreSeek {
    static boolean available(InputStream in,int pos){
        if(!(in instanceof Seekable))return false;
        try{
            Seekable s=(Seekable)in;
            s.setPosition(pos);
            return s.getPosition()==pos;
        }catch(IOException e){return false;}
    }
    static void move(InputStream in,int pos)throws IOException{
        Seekable s=(Seekable)in;
        s.setPosition(pos);
        if(s.getPosition()!=pos)throw new IOException("Audio seek");
    }
}
