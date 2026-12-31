package pb;

import java.io.IOException;
import javax.microedition.content.ContentHandler;
import javax.microedition.content.ContentHandlerException;
import javax.microedition.content.Invocation;
import javax.microedition.content.Registry;

/** Only invoke a registered JAD handler. No file URL or generic web request. */
final class JadInstaller {
    private static final String TYPE="text/vnd.sun.j2me.app-descriptor";
    private static final String INSTALL=ContentHandler.ACTION_INSTALL,OPEN=ContentHandler.ACTION_OPEN;
    private final Registry registry;
    private final ContentHandler[] typed,suffix;
    private final String counts;

    JadInstaller(String application){
        registry=Registry.getRegistry(application);
        typed=registry.forType(TYPE);
        ContentHandler[] bySuffix;
        try{bySuffix=registry.forSuffix(".jad");}
        catch(IllegalArgumentException unsupported){bySuffix=new ContentHandler[0];}
        suffix=bySuffix;
        counts="M"+typed.length+" S"+suffix.length;
    }

    /** Only report handlers for the JAD type or extension, not a generic share target. */
    private ContentHandler match(ContentHandler[] list,String action){
        for(int i=0;i<list.length;i++){
            ContentHandler h=list[i];
            if(!h.hasType(TYPE) && !h.hasSuffix(".jad"))continue;
            if(action==null ? h.getActionCount()==0 : h.hasAction(action))return h;
        }
        return null;
    }
    String inspect(){
        String label="No handler";
        if(match(typed,INSTALL)!=null || match(suffix,INSTALL)!=null)label="Install";
        else if(match(typed,OPEN)!=null || match(suffix,OPEN)!=null)label="Open";
        else if(match(typed,null)!=null || match(suffix,null)!=null)label="Default";
        return "JAD  "+label+"   "+counts;
    }
    boolean launch(OtaServer server)throws IOException{
        if(!server.running())throw new IOException("Session ended");
        String url=server.jad();
        String[] actions={INSTALL,OPEN,null};
        for(int i=0;i<actions.length;i++){
            String action=actions[i];
            for(int route=0;route<2;route++){
                boolean byType=route==0;
                // Pin the ID even for OPEN so a generic HTTP handler cannot win by URL.
                ContentHandler specific=match(byType?typed:suffix,action);
                if(specific==null)continue;
                String id=specific.getID();
                if(id==null || id.length()==0)continue;
                Invocation req=new Invocation(url,byType?TYPE:null);
                req.setResponseRequired(false);
                if(action!=null)req.setAction(action);
                req.setID(id);
                try{
                    return registry.invoke(req);
                }catch(ContentHandlerException e){
                    int reason=e.getErrorCode();
                    // Never queue a second request after acceptance, denial or a busy handler.
                    if(reason!=ContentHandlerException.NO_REGISTERED_HANDLER &&
                        reason!=ContentHandlerException.TYPE_UNKNOWN)throw e;
                }
            }
        }
        throw new ContentHandlerException("JAD",ContentHandlerException.NO_REGISTERED_HANDLER);
    }
    static String failure(Throwable e){
        if(e instanceof ContentHandlerException){
            int n=((ContentHandlerException)e).getErrorCode();
            if(n==ContentHandlerException.NO_REGISTERED_HANDLER)return "No JAD handler";
            if(n==ContentHandlerException.AMBIGUOUS)return "Multiple JAD handlers";
            if(n==ContentHandlerException.CAPACITY_EXCEEDED)return "Installer busy";
            return "CHAPI "+n;
        }
        if(e instanceof NoClassDefFoundError)return "CHAPI not available";
        return Updater.errorName(e);
    }
}
