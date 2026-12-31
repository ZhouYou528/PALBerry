import java.io.*;
import java.net.Socket;
import java.net.URI;
import java.net.HttpURLConnection;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import org.microemu.*;
import org.microemu.app.Headless;
import org.microemu.cldc.file.FileSystem;
import org.microemu.microedition.ImplFactory;
import org.microemu.microedition.io.ConnectorAdapter;
import javax.microedition.io.*;
public final class Update extends Maps {
    static class Dial extends ConnectorAdapter {
        int calls,denials,local;
        boolean denyLocal,needWifi,wrongSyntax;
        int attempts;
        volatile int port=8443;
        volatile boolean mobile,deny;
        public Connection open(String name,int mode,boolean timeouts)throws IOException{
            if(name.startsWith("socket://:") || name.equals("socket://")){
                attempts++;
                if(denyLocal)throw new SecurityException("local denied");
                if(wrongSyntax)throw new IllegalArgumentException("syntax");
                if(needWifi){
                    if(!name.endsWith(";interface=wifi"))throw new IllegalArgumentException("specify interface");
                    name=name.substring(0,name.indexOf(';'));
                }
                // Use the MIDP URI parser, not a pre-bound test socket.
                Connection listener=new org.microemu.cldc.socket.Connection().open(name);
                local++;return listener;
            }
            String expected="socket://palberry.berry-slug-3696.chatgpt.site:"+port+";deviceside=true";
            if(!name.equals(expected+(mobile?"":";interface=wifi")))throw new AssertionError(name);
            if(deny){denials++;throw new SecurityException("denied");}
            calls++;
            Socket s=new Socket("127.0.0.1",Integer.getInteger("test.port"));
            s.setSoTimeout(10000);
            return new StreamConnection(){
                public void close()throws IOException{s.close();}
                public InputStream openInputStream()throws IOException{return s.getInputStream();}
                public DataInputStream openDataInputStream()throws IOException{return new DataInputStream(openInputStream());}
                public OutputStream openOutputStream()throws IOException{return s.getOutputStream();}
                public DataOutputStream openDataOutputStream()throws IOException{return new DataOutputStream(openOutputStream());}
            };
        }
    }
    static Object bench;
    static volatile URI requested;
    static volatile boolean exit,badLaunch,cancelled;
    static byte[] fetch(URI target,String type,int code,boolean head)throws Exception{
        HttpURLConnection c=(HttpURLConnection)target.toURL().openConnection(java.net.Proxy.NO_PROXY);
        c.setConnectTimeout(2500);c.setReadTimeout(3500);c.setUseCaches(false);
        if(head)c.setRequestMethod("HEAD");
        try{
            if(c.getResponseCode()!=code)throw new AssertionError("HTTP "+c.getResponseCode());
            if(code==404)return null;
            if(!type.equals(c.getContentType()))throw new AssertionError(c.getContentType());
            byte[] data=c.getInputStream().readAllBytes();
            if(head?data.length!=0:c.getContentLength()!=data.length)throw new AssertionError("length");
            return data;
        }finally{c.disconnect();}
    }
    static void closed(URI url)throws Exception{
        try(Socket s=new Socket("127.0.0.1",url.getPort())){throw new AssertionError("listener leaked");}
        catch(java.net.ConnectException expected){}
    }
    static void localBrowser(){
        MicroEmulator emulator=MIDletBridge.getMicroEmulator();
        MIDletBridge.setMicroEmulator((MicroEmulator)Proxy.newProxyInstance(Update.class.getClassLoader(),
            new Class[]{MicroEmulator.class},(obj,m,args)->{
                if(!m.getName().equals("platformRequest"))return m.invoke(emulator,args);
                if("".equals(args[0])){cancelled=true;return false;}
                URI uri=URI.create((String)args[0]);
                if(!uri.getHost().equals("127.0.0.1") || !uri.getScheme().equals("http") ||
                        uri.getPort()<20000 || uri.getPort()>=32000 ||
                        !uri.getPath().matches("/([a-f0-9]{32}/install[.]html)?"))
                    throw new AssertionError("unsafe installer target");
                requested=uri;
                if(badLaunch)throw new IllegalArgumentException("cannot launch");
                return exit;
            }));
    }
    static void mode(String scenario){
        System.setProperty("test.handler",scenario);System.clearProperty("test.request");
        System.setProperty("test.invokes","0");
    }
    static void calls(int expected){
        if(Integer.getInteger("test.invokes",0)!=expected || requested!=null)
            throw new AssertionError("wrong handler count or unsolicited browser");
    }
    static void download(URI jad,byte[][] parts)throws Exception{
        if(!"127.0.0.1".equals(jad.getHost()) || !jad.getPath().matches("/[a-f0-9]{32}/PALBerry[.]jad"))
            throw new AssertionError("target");
        int last=parts.length-1;
        String format="text/vnd.sun.j2me.app-descriptor";
        fetch(jad,format,200,true);
        byte[] content=fetch(jad,format,200,false);
        if(!Arrays.equals(parts[last],content))throw new AssertionError("jad");
        List<URI> urls=new ArrayList<>();
        for(String field:new String(content,"UTF-8").split("\n")){
            if(!field.startsWith("RIM-COD-URL"))continue;
            String name=field.substring(field.indexOf(": ")+2).trim();
            URI u=jad.resolve(name);
            if(!name.matches("PALBerry(-[1-9][0-9]*)?[.]cod") || !u.getAuthority().equals(jad.getAuthority())
                    || !u.resolve(".").equals(jad.resolve(".")))throw new AssertionError("host or path");
            urls.add(u);
        }
        if(urls.size()!=last)throw new AssertionError("COD count");
        for(int i=last-1;i>=0;i--){
            URI u=urls.get(i);
            fetch(u,"application/vnd.rim.cod",200,true);
            if(!Arrays.equals(parts[i],fetch(u,"application/vnd.rim.cod",200,false)))throw new AssertionError("cod "+i);
        }
        if(!Arrays.equals(parts[0],fetch(urls.get(0),"application/vnd.rim.cod",200,false)))
            throw new AssertionError("repeat");
    }
    static void checkWrap(Object updater)throws Exception{
        var wrap=Arrays.stream(updater.getClass().getDeclaredMethods()).filter(m->m.getName().equals("wrap")).findFirst().orElseThrow();
        wrap.setAccessible(true);
        Class<?> screen=wrap.getParameterTypes()[0];
        String url="https://palberry.berry-slug-3696.chatgpt.site:8443/PALBerry.pbu";
        for(int advance:new int[]{8,12,16,18,20}){
            StringBuilder all=new StringBuilder();
            Object target=Proxy.newProxyInstance(screen.getClassLoader(),new Class[]{screen},(obj,method,args)->{
                if(method.getName().equals("line"))return 28;
                String part=(String)args[0];
                if(method.getName().equals("width"))return part.length()*advance;
                if(!method.getName().equals("text") || (int)args[1]<52 || (int)args[2]+28>281)
                    throw new AssertionError("out of frame "+part);
                all.append(part);return null;
            });
            wrap.invoke(null,target,url,183,0);
            if(!url.contentEquals(all))throw new AssertionError("truncated URL "+all);
        }
        System.out.println("PASS complete HTTPS address, 5 font widths without progress overlap");
    }
    static void expect(char input,String result,String screenshot)throws Exception{
        key(input);
        Object u=get(bench,"update");
        if(screenshot.equals("ready"))checkWrap(u);
        boolean progress=false;
        for(int j=0;j<500 && get(u,"work")!=null;j++){
            int bytes=(int)get(u,"lastBytes");
            if(screenshot.equals("ready") && !progress && bytes>0 && bytes<(int)get(get(u,"plan"),"bytes")){
                Thread.sleep(80);snap("progress");progress=true;
            }
            Thread.sleep(50);
        }
        if(screenshot.equals("ready") && !progress)throw new AssertionError("no intermediate byte progress");
        Thread.sleep(280);snap(screenshot);String message=(String)get(u,"status");
        if(get(u,"local")==null && (long)get(u,"pollAt")!=0L)throw new AssertionError("polling idle OTA");
        System.out.println("Key "+input+" "+message);
        if(!message.contains(result))throw new AssertionError(result+" != "+message);
    }
    public static void main(String[] args){
        try{
            Headless.main(new String[]{"--resizableDevice","640","480","--rms","memory",Path.of(args[0]).toUri().toString()});
            new FileSystem().registerImplementation(Map.of("fsRoot",base.toString()+"/"));
            Thread.sleep(1100);
            display=MIDletBridge.getMIDletAccess().getDisplayAccess();
            bench=display.getCurrent();
            localBrowser();
            org.microemu.cldc.http.Connection.setAllowNetworkConnection(true);
            Monitor monitor=new Monitor();ImplFactory.registerGCF("file",monitor);
            Dial dial=new Dial();
            ImplFactory.registerGCF("socket",dial);
            Path folder=base.resolve("store/home/user");Files.createDirectories(folder);
            if(Boolean.getBoolean("test.untrusted")){
                expect('u',"Unknown issuer","rejected");
                System.out.println("PASS rejected unknown issuer");System.exit(0);
            }
            String target=System.getProperty("test.upgrade","");
            if(!target.isEmpty()){
                mode("install");
                expect('u',"New version","upgradeCheck");
                expect('d',"Ready to install","upgradeDownload");calls(0);
                byte[][] release=(byte[][])get(get(bench,"update"),"ready");
                if(!new String(release[release.length-1],"UTF-8").contains("MIDlet-Version: "+target+"\r\n"))
                    throw new AssertionError("unexpected upgrade version");
                expect('i',"Confirm in system installer","upgradeInvoke");calls(1);
                MIDletBridge.getMIDletAccess().pauseApp();
                download(URI.create(System.getProperty("test.request")),release);
                MIDletBridge.getMIDletAccess().startApp();
                if(dial.calls!=2 || !monitor.paths.isEmpty())throw new AssertionError("unexpected upgrade I/O");
                System.out.println("PASS old U/D/I to "+target+", JAD and "+(release.length-1)+" CODs");
                System.exit(0);
            }
            dial.deny=true;
            expect('u',"W3 Wi-Fi - Access denied","altDenied");
            dial.port=443;
            expect('w',"W2 Wi-Fi - Access denied","directDenied");
            if(Boolean.getBoolean("test.native")){
                System.setProperty("test.deny","true");
                expect('r',"W1 Wi-Fi - Access denied","blocked");
                System.setProperty("test.deny","false");
            }
            if(dial.denials!=2 || dial.calls!=0)throw new AssertionError("unexpected retry");
            dial.deny=false;
            if(Boolean.getBoolean("test.native"))expect('r',"Up to date","os");
            expect('w',"Up to date","direct");
            dial.mobile=true;
            expect('n',"Up to date","carrier");
            dial.mobile=false;dial.port=8443;
            expect('u',"Up to date","current");
            mode("install");
            expect('t',"JAD  Install","probe");calls(0);
            expect('v',"Download verified","verify");calls(0);
            expect('i',"Confirm in system installer","selfTest");calls(1);
            URI probe=URI.create(System.getProperty("test.request"));
            MIDletBridge.getMIDletAccess().pauseApp();
            download(probe,(byte[][])get(get(bench,"update"),"ready"));
            MIDletBridge.getMIDletAccess().startApp();
            System.out.println("PASS actual release via system invocation, resolved JAD/COD URLs while paused");
            expect('u',"New version","newer");
            closed(probe);
            expect('d',"digest","failed");
            if(Files.list(folder).findAny().isPresent())throw new AssertionError("unverified write");
            expect('d',"Ready to install","ready");
            Object updater=get(bench,"update");
            byte[][] ready=(byte[][])get(updater,"ready");
            int before=dial.local;
            ready[0][7]^=1;
            expect('i',"digest","damaged");
            if(requested!=null || dial.local!=before)throw new AssertionError("corrupt handoff");
            ready[0][7]^=1;
            int prior=dial.attempts;dial.denyLocal=true;
            expect('i',"L2 Listen - Access denied","localDenied");dial.denyLocal=false;
            if(dial.attempts!=prior+1)throw new AssertionError("retried a denial");
            dial.wrongSyntax=true;
            expect('i',"L2b Listen - IllegalArgumentException","badPort");
            dial.wrongSyntax=false;
            String[][] errors={{"none","No JAD handler"},{"busy","Installer busy"},{"denied","Access denied"},
                {"ambiguous","Multiple JAD handlers"},{"io","IOException"}};
            for(String[] error:errors){
                mode(error[0]);
                expect('i',error[1],error[0]);calls(error[0].equals("none")?0:1);
            }
            mode("install");System.setProperty("test.requiresExit","true");
            expect('i',"Needs exit","exit");calls(1);
            System.setProperty("test.requiresExit","false");
            URI queued=URI.create(System.getProperty("test.request"));
            exit=true;expect('b',"Browser requires exit","requiresExit");
            if(!queued.equals(requested.resolve("PALBerry.jad")))throw new AssertionError("reopened listener");
            closed(queued);closed(requested);exit=false;requested=null;
            if(!cancelled)throw new AssertionError("unserved browser request left pending");
            boolean ec=Boolean.getBoolean("test.ec");
            String handler=Boolean.getBoolean("test.native")?(ec?"suffix":"install"):(ec?"default":"open");
            mode(handler);
            dial.needWifi=true;prior=dial.attempts;
            expect('i',"Confirm in system installer","accepted");calls(1);
            if(dial.attempts!=prior+2)throw new AssertionError("wifi suffix");
            dial.needWifi=false;
            URI direct=URI.create(System.getProperty("test.request"));
            if(!(handler.equals("suffix")?"install":handler).equals(System.getProperty("test.action")))throw new AssertionError("wrong action");
            expect('i',"Confirm in system installer","same");calls(1);
            MIDletBridge.getMIDletAccess().pauseApp();
            download(direct,ready);
            MIDletBridge.getMIDletAccess().startApp();
            calls(1);
            if(!monitor.paths.isEmpty())throw new AssertionError("storage accessed");
            System.out.println("PASS direct JAD via "+handler+", no browser, 0 file opens, no duplicate submission");
            badLaunch=true;expect('b',"L4 Browser - IllegalArgumentException","failedBrowser");
            badLaunch=false;closed(direct);closed(requested);
            expect('b',"Keep PALBerry","browser");
            MIDletBridge.getMIDletAccess().pauseApp();
            String page=new String(fetch(requested,"text/html",200,false));
            if(!page.contains("href='PALBerry.jad'") || !page.contains("9.9.9"))throw new AssertionError("install page");
            URI jad=requested.resolve("PALBerry.jad");
            int last=ready.length-1;
            download(jad,ready);
            for(String invalid:new String[]{"/PALBerry.jad","PAL_DOS.zip","../PALBerry.cod","PALBerry.jad?a=1","PALBerry.jar"})
                fetch(jad.resolve(invalid),"",404,false);
            try(Socket sock=new Socket("127.0.0.1",jad.getPort())){
                sock.setSoTimeout(2500);
                sock.getOutputStream().write(("GET "+jad.getPath()+" HTTP/1.1\r\nHost: attacker.invalid\r\n\r\n").getBytes());
                // Closing with unread request headers can signal TCP reset on
                // macOS. Both transports must reject the host before byte one.
                try{
                    if(sock.getInputStream().read()!=-1)throw new AssertionError("invalid host");
                }catch(java.net.SocketException reset){
                    if(!"Connection reset".equals(reset.getMessage()))throw reset;
                }
            }
            if(!monitor.paths.isEmpty()||Files.list(folder).findAny().isPresent())throw new AssertionError("storage accessed");
            if((int)get(get(updater,"local"),"count")!=ready.length)throw new AssertionError("incomplete handoff");
            MIDletBridge.getMIDletAccess().startApp();
            System.out.println("PASS local test, loopback address, HEAD, JAD + "+last+" CODs, host/path checks, 0 file opens");
            expect('u',"New version","recheck");closed(jad);
            expect('d',"Ready to install","redownload");
            expect('f',"File prompts","cancelExport");
            expect('x',"Ready to install","noExport");
            if(!monitor.paths.isEmpty())throw new AssertionError("export on cancel");
            Path dest=folder.resolve("documents/PALBerry-9.9.9");
            Files.createDirectories(dest);Path cod=dest.resolve("PALBerry.cod");
            byte[] conflict=ready[0].clone();conflict[7]^=1;Files.write(cod,conflict);
            expect('f',"File prompts","exportConfirm");
            expect(' ',"digest","conflict");
            if(!Arrays.equals(conflict,Files.readAllBytes(cod)))throw new AssertionError("overwrote existing file");
            Files.delete(cod);monitor.paths.clear();
            expect('f',"File prompts","exportAgain");
            expect(' ',"Open JAD","saved");
            if(monitor.paths.size()!=ready.length+1)throw new AssertionError("unexpected opens "+monitor.paths);
            for(int i=0;i<=last;i++){
                String file=i==last?"PALBerry.jad":"PALBerry"+(i==0?"":"-"+i)+".cod";
                if(!Arrays.equals(ready[i],Files.readAllBytes(dest.resolve(file))))throw new AssertionError("export");
            }
            System.out.println("PASS manual export "+monitor.paths.size()+" opens, no redownload, conflicts preserved");
            if(dial.calls!=(Boolean.getBoolean("test.native")?10:9))throw new AssertionError("unexpected network call");
            key('x');key('q');System.out.println("PASS explicit Wi-Fi 8443/443, network denials, TLS, SHA-256, U/W/N/V/D/I, corrupt file blocked");System.exit(0);
        }catch(Throwable err){err.printStackTrace();System.exit(1);}
    }
}
