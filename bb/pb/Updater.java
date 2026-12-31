package pb;
import java.io.IOException;

/** Owner-triggered OTA. Neither checking nor downloading opens an installer. */
final class Updater {
    private final PALBerry app;
    private static final int CHECK=1,DOWNLOAD=2,INSTALL=3,EXPORT=4,TEST=5,BROWSER=6;
    private volatile Work work;
    private volatile Ota plan;
    private volatile byte[][] ready;
    private volatile OtaServer local;
    private volatile String status="Checking release";
    private volatile int route=ReleaseWire.WIFI;
    private volatile boolean newer,confirmExport;
    private volatile String saved;
    private volatile int complete;
    Updater(PALBerry owner){app=owner;start(CHECK);}
    private synchronized void start(int op){
        if(work!=null)return;
        // B may reuse a live I session. Avoid opening a second socket or
        // interrupting a handler still reading the verified release.
        if(op!=BROWSER || local==null || !local.reusable())closeLocal();
        complete=0;
        if(op==CHECK){plan=null;ready=null;saved=null;newer=false;}
        status=op==CHECK?"Checking version":op==DOWNLOAD?"Downloading":
            op==EXPORT?"Saving for Files":op==TEST?"Checking JAD handler":"Checking files";
        work=new Work(op);
        new Thread(work).start();
    }
    private void closeLocal(){
        OtaServer channel=local;
        local=null;
        if(channel!=null)channel.close();
    }
    synchronized void cancel(){
        closeLocal();
        if(work==null)return;
        final Work pending=work;work=null;
        pending.stop=true;
        if(pending.wire!=null)new Thread(new Runnable(){
            public void run(){pending.wire.close();}
        }).start();
    }
    synchronized boolean key(int key){
        if(confirmExport){
            confirmExport=false;
            if(key==' ')start(EXPORT);
            else status="Verified in RAM. Ready to install.";
            return true;
        }
        if(key=='X'||key=='M'){cancel();return false;}
        boolean select=key==ReleaseWire.WIFI || key==ReleaseWire.STANDARD ||
            key==ReleaseWire.FACTORY || key==ReleaseWire.MOBILE;
        if(work!=null && work.op==CHECK && select && key!=route)cancel();
        if(work!=null)return true;
        if(select){
            route=key;start(CHECK);
        }else if(ready!=null){
            if(saved!=null)return true;
            if(key=='B')start(BROWSER);
            else if(local==null || !local.running()){
                if(key=='I')start(INSTALL);
                else if(key=='F' && newer){closeLocal();confirmExport=true;status="File prompts expected";}
            }
        }else if(key=='D' && plan!=null && newer)start(DOWNLOAD);
        else if(key=='T' && plan!=null)start(TEST);
        else if(key=='V' && plan!=null && !newer)start(DOWNLOAD);
        return true;
    }
    static String errorName(Throwable t){
        if(t instanceof SecurityException)return "Access denied";
        if(t instanceof IllegalArgumentException)return "IllegalArgumentException";
        if(t instanceof javax.microedition.io.ConnectionNotFoundException)return "No handler";
        String type=t.getClass().getName();
        return type.substring(type.lastIndexOf('.')+1);
    }
    private final class Work implements Runnable {
        private String localStage="L0 Verify";
        private void stage(String label){localStage=label;status=label;}
        private void listen(OtaServer channel)throws IOException{
            stage("L2 Listen");
            try{
                channel.listen("");return;
            }catch(IllegalArgumentException syntax){
                // Some transports require a BlackBerry-specific suffix.
            }catch(javax.microedition.io.ConnectionNotFoundException unsupported){}
            // Do not retry a denial, an I/O error, or switch networks.
            check();stage("L2b Listen");
            channel.listen(route==ReleaseWire.MOBILE?";deviceside=true":";interface=wifi");
        }
        private void browser(OtaServer channel)throws IOException{
            stage("L4 Browser");
            String problem;
            try{
                if(!app.platformRequest(channel.url()))return;
                // A pending request cannot be served after the supporting app exits.
                try{app.platformRequest("");}catch(Exception ignored){}
                problem="Browser requires exit";
            }catch(javax.microedition.io.ConnectionNotFoundException missing){
                problem=errorName(missing);
            }catch(IllegalArgumentException invalid){
                problem=errorName(invalid);
            }
            throw new IOException(problem);
        }
        final int op;
        final ReleaseWire wire;
        volatile boolean stop;
        volatile long deadline=System.currentTimeMillis()+60000;
        Work(int action){
            op=action;
            wire=op==CHECK || op==DOWNLOAD?new ReleaseWire(route):null;
            if(wire==null)deadline=0;
        }
        private void check()throws IOException{if(stop)throw new IOException("Cancelled");}
        public void run(){
            String msg=null;
            Ota next=null;byte[][] pack=null;
            boolean fresh=false;String exported=null;
            OtaServer channel=null;
            try{
                if(op==CHECK){
                    next=new Ota(wire.request(null));check();
                    fresh=next.newer(BuildInfo.VERSION);
                    if(!fresh && !next.version.equals(BuildInfo.VERSION))throw new IOException("Older release");
                    msg=fresh?"New version available":"Up to date";
                }else if(op==DOWNLOAD){
                    Ota p=plan;
                    byte[] data=wire.request(p);
                    check();wire.close();deadline=0;
                    status="Checking SHA-256";
                    int offset=0;
                    pack=new byte[p.size.length][];
                    for(int i=0;i<p.size.length;i++){
                        check();byte[] part=new byte[p.size[i]];
                        System.arraycopy(data,offset,part,0,part.length);
                        p.check(i,part);offset+=part.length;complete=i+1;
                        pack[i]=part;
                    }
                    msg=newer?"Verified in RAM. Ready to install.":"Download verified. Same version.";
                }else if(op==TEST){
                    msg=new JadInstaller(app.getClass().getName()).inspect();
                }else{
                    Ota p=plan;
                    byte[][] data=ready;
                    if(data==null || data.length!=p.size.length)throw new IOException("No verified update");
                    for(int i=0;i<data.length;i++){check();p.check(i,data[i]);}
                    if(op==EXPORT){
                        check();
                        OtaFiles files=new OtaFiles(p);
                        for(int i=0;i<data.length;i++){
                            check();files.put(i,data[i]);complete=i+1;
                        }
                        exported=files.label;msg="Open JAD in Files.";
                    }else{
                        check();stage("L1 Prepare");
                        channel=op==BROWSER?local:null;
                        if(channel==null){
                            channel=new OtaServer(p,data);
                            check();listen(channel);
                            stage("L3 Start");
                            synchronized(Updater.this){
                                check();
                                if(work!=this || !app.foreground())throw new IOException("Return to app");
                                local=channel;channel.start();
                            }
                        }
                        // Both handlers need the MIDlet alive until the final COD.
                        check();
                        if(op==BROWSER){
                            if(!app.foreground() || !channel.running())throw new IOException("Retry browser");
                            browser(channel);
                            msg="Keep PALBerry running";
                        }else{
                            stage("L4 System");
                            JadInstaller installer=new JadInstaller(app.getClass().getName());
                            check();
                            boolean exit=installer.launch(channel);
                            msg=exit?"Needs exit. Try B.":"Confirm in system installer";
                        }
                        channel.waiting(msg);
                    }
                }
            }catch(Throwable t){
                String detail=t instanceof NoClassDefFoundError?"API unavailable":
                    (op==TEST || "L4 System".equals(localStage))?JadInstaller.failure(t):
                    t instanceof SecurityException?"Access denied":
                    t instanceof IOException?t.getMessage():t instanceof OutOfMemoryError?"Low memory":errorName(t);
                if(detail==null || detail.length()==0 || detail.length()>32 || detail.indexOf('/')>=0 ||
                    detail.indexOf('\n')>=0 || detail.indexOf('\r')>=0)detail=errorName(t);
                if(channel!=null){channel.close();synchronized(Updater.this){if(local==channel)local=null;}}
                msg=(op==TEST?"JAD":op==INSTALL || op==BROWSER?localStage:op==EXPORT?"Files":deadline==0?"Verify":wire.stage)+" - "+detail;
                pack=null;next=null;
            }finally{if(wire!=null)wire.close();}
            synchronized(Updater.this){
                if(work!=this || stop)return;
                if(op==CHECK){plan=next;newer=next!=null && fresh;}
                if(op==DOWNLOAD)ready=pack;
                if(op==EXPORT)saved=exported;
                status=msg;work=null;
            }
        }
    }
    private static void center(Dashboard.Screen g,String t,int y,int color){
        g.text(t,(640-g.width(t))/2,y,color);
    }
    // Keep scheme, host, port and resource intact. Break at URL delimiters
    // whenever possible, using actual device metrics rather than character count.
    private static void wrap(Dashboard.Screen g,String t,int y,int color){
        for(int from=0;from<t.length();){
            int end=t.length();
            if(g.width(t.substring(from))>536){
                int split=-1;
                end=from;
                while(end<t.length() && g.width(t.substring(from,end+1))<=536){
                    char ch=t.charAt(end++);
                    if(ch=='/' || ch=='.' || ch=='-' || ch==' ')split=end;
                }
                if(split>from+8)end=split;
                if(end==from)end++;
            }
            center(g,t.substring(from,end),y,color);
            from=end;y+=Math.max(26,g.line()+1);
        }
    }
    private static String caption(String line){
        if(line==null)return "";
        if(line.equals("New version available"))return "发现新版本";
        if(line.equals("Up to date"))return "已是最新版本";
        if(line.equals("Checking SHA-256"))return "正在校验 SHA-256";
        if(line.equals("Verified in RAM. Ready to install."))return "校验通过，可以安装";
        if(line.equals("Download verified. Same version."))return "校验通过，版本相同";
        if(line.equals("Network timeout"))return "连接超时";
        if(line.equals("Open JAD in Files."))return "请在文件管理器中打开 JAD";
        if(line.equals("File prompts expected"))return "保存文件可能需要多次确认";
        if(line.equals("Saving for Files"))return "正在保存文件";
        if(line.equals("Checking files"))return "正在校验文件";
        if(line.equals("Files sent. Confirm in installer."))return "文件已发送，请确认安装";
        if(line.equals("Confirm in system installer"))return "请在系统安装器中确认";
        if(line.equals("Keep PALBerry running"))return "请保持游戏运行";
        return line;
    }
    private long pollAt;
    private String lastLine;
    private boolean lastBusy,lastRunning;
    private int lastCount,lastBytes;
    long nextPaint(){return pollAt;}
    boolean paint(Dashboard.Screen g,int w,int h,boolean force){
        Work job=work;
        if(job!=null && job.deadline!=0 && System.currentTimeMillis()>job.deadline){
            cancel();status="Network timeout";job=null;
        }
        OtaServer channel=local;
        boolean running=channel!=null && channel.running();
        pollAt=job!=null?System.currentTimeMillis()+200:running?System.currentTimeMillis()+400:0;
        String line=channel==null?status:channel.status();
        ReleaseWire wire=job!=null && job.deadline!=0?job.wire:null;
        int bytes=wire==null?-1:wire.received;
        if(wire!=null)line=wire.stage;
        int count=complete;
        if(!force && lastRunning==running && lastBusy==(job!=null) && lastCount==count && lastBytes==bytes && line.equals(lastLine))return false;
        lastRunning=running;lastBusy=job!=null;lastCount=count;lastLine=line;lastBytes=bytes;
        int y=(h-400)/2;
        int gold=0xffdc8a,cream=0xffe8c4,jade=0x83eed4;
        g.fill(0,0,w,h,0x28170e);Dashboard.frame(g,25,y+46,590,308);
        center(g,"PALBerry    在线更新",y+5,gold);
        center(g,"当前 "+BuildInfo.VERSION+"     /     "+ReleaseWire.label(route),y+69,cream);
        Ota p=plan;
        if(p!=null)center(g,"服务器 "+p.version+"     "+((p.bytes+1023)/1024)+" KiB",y+107,gold);
        if(wire!=null){
            String stage=line.equals("HTTPS")?(p==null?"正在检查版本":"正在下载安装包"):"正在连接    "+line;
            center(g,stage,y+146,jade);
            wrap(g,wire.address(p),y+183,cream);
            if(p!=null){
                int percent=(int)((long)bytes*100/p.bytes);
                g.fill(97,y+281,446,8,0x271107);
                g.fill(97,y+281,446*percent/100,8,jade);
                center(g,(bytes/1024)+" / "+((p.bytes+1023)/1024)+" KiB     "+percent+"%",y+299,cream);
            }
        }else{
            wrap(g,caption(line),y+146,jade);
            if(job!=null && p!=null && count>0){
                g.fill(97,y+259,446,8,0x271107);g.fill(97,y+259,446*count/p.size.length,8,jade);
            }
        }
        if(job!=null){
            center(g,"X  取消",y+366,cream);
        }else if(saved!=null && p!=null){
            wrap(g,saved,y+227,cream);
            center(g,p.module+".jad",y+297,gold);
            center(g,"X  返回",y+366,cream);
        }else if(confirmExport){
            center(g,"空格  确认保存",y+239,gold);
            center(g,"X  取消",y+366,cream);
        }else if(ready!=null){
            if(running){
                center(g,"安装期间请勿退出",y+240,cream);
                center(g,"B  改用浏览器安装",y+289,gold);
                center(g,"X  结束",y+366,cream);
            }else{
                center(g,newer?"I  系统安装":"I  测试安装器，请取消安装",y+240,gold);
                center(g,"B  浏览器安装",y+289,cream);
                center(g,newer?"F  保存到文件      X  返回":"X  返回",y+366,cream);
            }
        }else{
            if(p!=null)center(g,newer?"D  下载    T  安装器信息":"V  验证下载    T  安装器信息",y+239,gold);
            else center(g,route==ReleaseWire.WIFI?"W  尝试 Wi-Fi 443":"U  尝试 Wi-Fi 8443",y+239,gold);
            center(g,"U  8443     W  443     R  系统 Wi-Fi",y+294,cream);
            center(g,"N  移动网络      X  返回",y+366,cream);
        }
        return true;
    }
}
