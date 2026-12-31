"""Run the shipped bytecode against an isolated TLS origin. Only the test classpath
contains the temporary root. Never edit the shipping JAR, JAD or an actual device."""
import time,zipfile,http.server,ssl,subprocess,sys,os,tempfile,threading,struct,hashlib,shutil
from pathlib import Path
from chapi import compile_chapi
from run import DEPS,jar,build,descriptor,buildjava,PACKAGE,MODULE,VERSION
name='palberry.berry-slug-3696.chatgpt.site'
def materials(v,module,bodies):
    info='PALBerry/1\n'+v+'\n'+''.join(str(len(b))+' '+hashlib.sha256(b).hexdigest()+'\n' for b in bodies)
    return info.encode(),b''.join(bodies)
def worker(path):
    code="""import app from './ota/dist/server/index.js';process.stdout.write(Buffer.from(await (await app.fetch(new Request('https://example.com"""+path+"""'))).arrayBuffer()));"""
    return subprocess.check_output(['node','--input-type=module','-e',code])
jad=descriptor.read_bytes()
parts=[(jar.parent/l.split(': ')[1]).read_bytes() for l in jad.decode().splitlines() if l.startswith('RIM-COD-URL')]
current,payload=materials(VERSION,MODULE,parts+[jad])
assert [current,payload]==[worker('/stable.txt'),worker('/'+MODULE+'.pbu')]
# A synthetic newer descriptor is never installed. The test corrupts a buffered COD before I.
future,body=materials('9.9.9',MODULE,parts+[jad.replace(VERSION.encode(),b'9.9.9')])
routes=[('/stable.txt',current)]*(4 if '--native' in sys.argv else 3)+[('/'+MODULE+'.pbu',payload),('/stable.txt',future),('/PALBerry.pbu',b'x'+body[1:]),('/PALBerry.pbu',body),('/stable.txt',future),('/PALBerry.pbu',body)]
client=descriptor
if '--previous' in sys.argv:
    client=Path(sys.argv[sys.argv.index('--previous')+1]).resolve()/descriptor.name
    assert client.read_bytes()!=jad and '--native' not in sys.argv
    routes=[('/stable.txt',current),('/'+MODULE+'.pbu',payload)]
class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version="HTTP/1.1"
    def do_GET(self):
        expected,b=routes.pop(0)
        assert self.path==expected and self.headers['Host']==name
        self.send_response(200)
        self.send_header("Connection","close")
        if len(routes)%2:
            self.send_header("Transfer-Encoding","chunked")
            self.end_headers()
            for i in range(0,len(b),4081):
                c=b[i:i+4081];self.wfile.write(('%x\r\n'%len(c)).encode()+c+b'\r\n')
            self.wfile.write(b'0\r\n\r\n')
        else:
            self.send_header("Content-Length",str(len(b)));self.end_headers()
            if b is body and len(routes)==2:
                self.wfile.write(b[:len(b)//2]);self.wfile.flush()
                time.sleep(1.2)
                self.wfile.write(b[len(b)//2:])
            else:self.wfile.write(b)
with tempfile.TemporaryDirectory(dir=build) as d:
    w=Path(d);bins=w/'tests'
    cp=os.pathsep.join(map(str,[DEPS/'microemulator-2.0.4.jar',DEPS/'microemu-jsr-75-2.0.4.jar',client.with_suffix('.jar')]))
    buildjava(bins,cp,['tests/Emu.java','tests/PixelTest.java','tests/Maps.java','tests/Update.java'])
    compile_chapi(w,bins)
    # The macOS LibreSSL default for EC test certificates may be rejected
    # by the host TLS server. Sign all temporary fixtures explicitly.
    def sslcmd(command,*args):
        subprocess.run(['openssl',command,'-sha256',*args],cwd=w,check=True,stderr=subprocess.DEVNULL)
    key=['-newkey','ec','-pkeyopt','ec_paramgen_curve:prime256v1'] if '--ec' in sys.argv else ['-newkey','rsa:2048']
    sslcmd('req','-new','-x509','-nodes',*key,'-keyout','root.key','-out','root.crt','-days','2','-subj','/CN=Temporary Test Authority')
    for cert,issuer,cn,usage in [('issuer','root','Test Intermediate','basicConstraints=critical,CA:true\nkeyUsage=critical,keyCertSign,cRLSign'),
                                ('test','issuer',name,'basicConstraints=CA:false\nkeyUsage=critical,digitalSignature\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:*.'+name.split('.',1)[1])]:
        (w/'ext').write_text(usage+'\n')
        sslcmd('req','-new','-nodes',*key,'-keyout',cert+'.key','-out',cert+'.csr','-subj','/CN='+cn)
        sslcmd('x509','-req','-in',cert+'.csr','-CA',issuer+'.crt','-CAkey',issuer+'.key','-CAcreateserial','-out',cert+'.crt','-days','1','-extfile','ext')
    (w/'chain.pem').write_bytes((w/'test.crt').read_bytes()+(w/'issuer.crt').read_bytes())
    root=ssl.PEM_cert_to_DER_cert((w/'root.crt').read_text())
    # MicroEmulator loads resources from the named JAR rather than the desktop classpath.
    isolated=w/jar.name
    with zipfile.ZipFile(client.with_suffix('.jar')) as inp,zipfile.ZipFile(isolated,'w',zipfile.ZIP_DEFLATED) as test:
        for n in inp.namelist():
            test.writestr(n,struct.pack('>H',len(root))+root if n==PACKAGE+'.roots' else inp.read(n))
    (w/descriptor.name).write_bytes(client.read_bytes())
    if '--native' in sys.argv:
        # Isolate transport policy from TLS. This simulates OS return values only.
        api="net.rim.device.api.io.transport"
        stubs={
           'ConnectionFactory':"""public final class ConnectionFactory{
               ConnectionAttemptListener listener;
               public void setPreferredTransportTypes(int[] list){
                   if(list.length!=1||list[0]!=6)throw new AssertionError("implicit carrier");
               }
               public void setAttemptsLimit(int count){if(count!=1)throw new AssertionError("retry");}
               public void setConnectionTimeout(long timeout){}
               public void setConnectionAttemptListener(ConnectionAttemptListener l){listener=l;}
               public ConnectionDescriptor getConnection(String url,int mode,String uid){
                  if(mode!=6||uid!=null||!url.equals("socket://palberry.berry-slug-3696.chatgpt.site:443"))
                      throw new AssertionError("wrong URL or transport");
                  try{
                     if("true".equals(System.getProperty("test.deny")))
                         throw new SecurityException("denied");
                     return new ConnectionDescriptor(javax.microedition.io.Connector.open(url+";deviceside=true;interface=wifi"));
                  }catch(Exception e){listener.attemptFailed(null,1,url,e);return null;}
               }
           }""",
           'TransportInfo':"""public class TransportInfo{public static boolean isTransportTypeAvailable(int t){return true;}}""",
           'TransportDescriptor':'public class TransportDescriptor{}',
           'ConnectionDescriptor':"""public class ConnectionDescriptor{
               javax.microedition.io.Connection c;
               public ConnectionDescriptor(javax.microedition.io.Connection x){c=x;}
               public javax.microedition.io.Connection getConnection(){return c;}
           }""",
           'ConnectionAttemptListener':"""public interface ConnectionAttemptListener{
               void attemptFailed(TransportDescriptor d,int n,String url,Exception ex);
           }"""
        }
        files=[]
        for stub_name,stub_body in stubs.items():
            f=w/(stub_name+'.java');f.write_text("package "+api+";"+stub_body);files.append(str(f))
        subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','8','-target','8','-cp',cp,'-d',bins,*files],check=True)
        with zipfile.ZipFile(isolated,'a') as test:
            for stub in (bins/'net').rglob('*.class'):test.write(stub,stub.relative_to(bins))
    testcp=cp.replace(str(client.with_suffix('.jar')),str(isolated))
    ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.maximum_version=ctx.minimum_version=ssl.TLSVersion.TLSv1_2
    ctx.load_cert_chain(w/'chain.pem',w/'test.key')
    with http.server.HTTPServer(('127.0.0.1',0),Handler) as server:
        server.socket=ctx.wrap_socket(server.socket,server_side=True)
        t=threading.Thread(target=server.serve_forever,daemon=True);t.start()
        try:
            for negative in ([True,False] if client==descriptor else [False]):
                subprocess.run(['java','-Dtest.untrusted='+str(negative).lower(),'-Xmx32m','-Djava.awt.headless=true','-Duser.home='+d,
                '-Dtest.upgrade='+(VERSION if client!=descriptor else ''),'-Dtest.native='+str('--native' in sys.argv).lower(),'-Dtest.ec='+str('--ec' in sys.argv).lower(),'-Dtest.port='+str(server.server_port),'-cp',str(bins)+os.pathsep+(cp if negative else testcp),'Update',descriptor if negative else w/descriptor.name],timeout=100,check=True)
            assert not routes
        finally:
            server.shutdown()
            if os.getenv('PB_PRIVATE_FRAMES'):
                out=Path(os.environ['PB_PRIVATE_FRAMES']);out.mkdir(parents=True,exist_ok=True)
                for p in w.glob('*.png'):shutil.copyfile(p,out/p.name)
