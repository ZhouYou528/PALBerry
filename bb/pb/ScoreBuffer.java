package pb;

import javax.microedition.media.Player;
import net.rim.device.api.media.control.StreamingBufferControl;

/** Optional BlackBerry extension. Kept out of the portable audio stream. */
final class ScoreBuffer {
    static void tune(Player p,boolean discard){
        try{
            StreamingBufferControl c=(StreamingBufferControl)p.getControl("net.rim.device.api.media.control.StreamingBufferControl");
            if(c!=null){if(discard)c.flush();else c.setBufferTime(160);}
        }catch(RuntimeException unsupported){}
    }
}
