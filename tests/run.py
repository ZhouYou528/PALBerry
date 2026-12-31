import sys,os,io,struct,random,zipfile,subprocess,tempfile,hashlib
from pathlib import Path
base=Path(__file__).resolve().parents[1]
os.chdir(base)
build=base/'build'
sys.path.insert(0,str(base))
from build import DIST, DEPS, MAVEN, VERSION, MODULE, PACKAGE, ICON, PROBE
jar=DIST/(MODULE+'.jar')
descriptor=DIST/(MODULE+'.jad')
names=[n+'.MKF' for n in 'ABC BALL DATA F FBP FIRE GOP MAP MGO PAT RGM RNG SSS'.split()]
def mkf(b):return struct.pack('<II',8,len(b)+8)+b
def normal():
    return {**{n:mkf(bytes(range(256))*144) for n in names},'M.MSG':b'Test text','WORD.DAT':b'ABCD'}
class Pipe(io.BytesIO):
    def seek(self,*a):raise io.UnsupportedOperation()
def pack(d,level=6,prefix='vol/PAL_DOS/',store=False,stream=False):
    out=Pipe() if stream else io.BytesIO()
    with zipfile.ZipFile(out,'w',0 if store else 8,compresslevel=level) as z:
        for name,b in d.items(): z.writestr(prefix+name,b)
    return out.getvalue()
def writecases(root):
    tests=[]
    def put(name,data):
        f=root/(name+'.zip')
        f.write_bytes(data);tests.append(str(f))
    f=normal()
    plain=pack(f,store=True)
    put('pass-stored',plain)
    put('pass-deflate',pack(f))
    put('pass-descriptors',pack(f,stream=True))
    put('pass-utf8',pack({n.lower():v for n,v in f.items()},prefix='测试目录/'))
    put('pass-extra',pack(dict(f,**{'VOC.MKF':mkf(b'optional'),'SKIP.BIN':b'ignore'})))
    put('pass-long-table',pack(dict(f,**{'GOP.MKF':struct.pack('<I',40000)*10000})))
    put('pass-uncompressed-blocks',pack(f,level=0))
    rnd=random.Random(5)
    for i in range(8):
        data=rnd.randbytes(84000+100*i)+bytes(range(252))*880+bytes([i])*12000
        put('pass-seed-'+str(i),pack(dict(f,**{'MAP.MKF':mkf(data)}),level=i+1))
    big=normal()
    big['GOP.MKF']=mkf(bytes(range(256))*(11*4096))
    big['MGO.MKF']=mkf(b'm'*8*1024*1024)
    big['RNG.MKF']=mkf(b'r'*7*1024*1024)
    put('pass-large',pack(big))
    put('stop-storage',pack(f))
    put('bad-missing',pack({n:v for n,v in f.items() if n!='M.MSG'}))
    put('bad-empty',pack(dict(f,**{'WORD.DAT':b''})))
    put('bad-duplicate',pack(dict(f,**{'abc.mkf':mkf(b'123')})))
    put('bad-parent',pack(f,prefix='../'))
    put('bad-absolute',pack(f,prefix='/'))
    put('bad-backslash',pack(f,prefix='X:\\'))
    put('bad-short',plain[:-12])
    put('bad-mixed',pack({'sub/'+k if k=='WORD.DAT' else k:v for k,v in f.items()}))
    put('bad-3-byte-table',pack(dict(f,**{'GOP.MKF':b'123'})))
    put('bad-table-overflow',pack(dict(f,**{'GOP.MKF':struct.pack('<II',8,900)})))
    put('bad-table-unordered',pack(dict(f,**{'GOP.MKF':struct.pack('<IIII',16,17,16,17)+b'0'})))
    put('bad-table-length',pack(dict(f,**{'GOP.MKF':struct.pack('<II',9,8)})))
    def flip(buf,pos,mask):
        data=bytearray(buf);data[pos]^=mask;return data
    put('bad-crc',flip(plain,128,1))
    put('bad-name',flip(plain,31,1))
    put('bad-deflate',flip(pack(f),30+len('vol/PAL_DOS/ABC.MKF'),6))
    c=plain.index(b'PK\x01\x02')
    put('bad-encrypted',flip(plain,c+8,1))
    put('bad-size',flip(plain,c+24,8))
    put('bad-offset',flip(plain,c+42,16))
    put('bad-method',flip(plain,c+10,64))
    return tests
def buildjava(path,cp,sources):
    path.mkdir(exist_ok=True,parents=True)
    # Exercise the relocated classes in the final JAR, including package-private APIs.
    generated=[]
    for source in sources:
        f=Path(source)
        body=f.read_text().replace("import pb.*;","import "+PACKAGE+".*;")
        body=body.replace("package pb;","package "+PACKAGE+";").replace("pb.PixelTest.run();",PACKAGE+".PixelTest.run();")
        target=path/f.name
        target.write_text(body)
        generated.append(str(target))
    return subprocess.run(['java','-m' ,'jdk.compiler/com.sun.tools.javac.Main','-d',str(path),'-cp',cp,*generated],check=True)
def checkdist():
    jad=dict(line.split(': ',1) for line in descriptor.read_text().splitlines() if ': ' in line)
    for kind in ['RIM-COD','MIDlet-Jar']:
        f=DIST/jad[kind+'-URL']
        assert int(jad[kind+'-Size'])==f.stat().st_size
    assert jad['MIDlet-Version']==VERSION
    assert jad['MIDlet-Name']==jad['RIM-COD-Module-Name']==MODULE
    assert jad['MIDlet-1']==MODULE+',/'+ICON+','+PACKAGE+'.PALBerry'
    assert bytes.fromhex(jad['RIM-COD-SHA1'])==hashlib.sha1((DIST/jad['RIM-COD-URL']).read_bytes()).digest()
    for i in range(sum(k.startswith('RIM-COD-URL') for k in jad)):
        tail='-'+str(i) if i else ''
        assert jad['RIM-COD-URL'+tail]==MODULE+tail+'.cod'
        body=(DIST/(MODULE+tail+'.cod')).read_bytes()
        assert len(body)==int(jad['RIM-COD-Size'+tail]) and hashlib.sha1(body).digest()==bytes.fromhex(jad['RIM-COD-SHA1'+tail])
    assert set(jad['RIM-COD-Module-Dependencies'].split(','))=={'net_rim_cldc','net_rim_networkapi'}
    with zipfile.ZipFile(jar) as z:
        assert z.testzip()==None and PACKAGE+'/PALBerry.class' in z.namelist()
        assert {PROBE,ICON,"labels.mask","title.png"}<=set(z.namelist())
        assert z.read(ICON)==Path('ui/sword.png').read_bytes() and z.read('title.png')==Path('ui/title.png').read_bytes()
        manifest=z.read('META-INF/MANIFEST.MF').decode().replace('\r\n ','')
        mf=dict(line.split(': ',1) for line in manifest.splitlines() if ': ' in line)
        for k in ['MIDlet-Version','MIDlet-Name','MIDlet-Vendor','MIDlet-1','MIDlet-Icon','MIDlet-Permissions-Opt']:
            assert jad[k]==mf[k],k
        for n in z.namelist():
            if n in ['META-INF/MANIFEST.MF',PROBE,ICON,'labels.mask','title.png',PACKAGE+'.roots',PACKAGE+'.txt']:continue
            assert n.startswith(PACKAGE+'/') and n.endswith('.class')
            assert b'pb/' not in z.read(n), n
    print("OK  matching JAD, COD, manifest, class paths, launcher icon, private resources:",MODULE,flush=True)
def emu(bins):
    def dep(name,digest):
        f=name+'-2.0.4.jar'
        path=DEPS/f
        if not path.exists():
            if '--fetch' not in sys.argv:raise ValueError(f+' missing, add --fetch')
            import urllib.request
            with urllib.request.urlopen(MAVEN+'org/microemu/'+name+'/2.0.4/'+f,timeout=60) as r:b=r.read()
            if hashlib.sha256(b).hexdigest()!=digest:raise ValueError(name)
            path.write_bytes(b)
        assert hashlib.sha256(path.read_bytes()).hexdigest()==digest
        return str(path)
    cp=os.pathsep.join([dep('microemulator','dbd5f3eb8365d3e839d6a203149e0e3776fc1a0585e16ac1fc23f76c9fcae1c6'),dep('microemu-jsr-75','d4372cf344ee03f0261ae58bd3d2becb4aed98272bca7c6bb98749efd11b4601')])
    cp+=os.pathsep+str(jar)
    buildjava(bins,cp,['tests/Emu.java','tests/PixelTest.java'])
    home=Path(tempfile.mkdtemp(prefix='emu-',dir=build))
    card=home/'store/home/user/PALBerry'
    card.parent.mkdir(parents=True)
    payload=normal()
    (home/'good.zip').write_bytes(pack(payload))
    (home/'bad.zip').write_bytes(pack(dict(payload,**{'GOP.MKF':b'zzz'})))
    subprocess.run(['java','-Xmx128m','-Djava.awt.headless=true','-Duser.home='+str(home),'-Dpb.jad='+str(descriptor),'-Dpb.entry='+PACKAGE+'.PALBerry','-cp',cp+os.pathsep+str(bins),'Emu'],timeout=115,check=True)
    assert (card/'Data1/READY.TXT').read_text()=='existing data'
    for root in ['Data2','Data3']:
        for n,b in payload.items():assert (card/root/n).read_bytes()==b
        assert (card/root/'READY.TXT').is_file()
    assert not (card/'Data4').exists()
    assert (card/'Report1.txt').read_text()=='synthetic older report'
    assert 'scale=2' in (card/'Report2.txt').read_text()
    assert 'scale=1' in (card/'Report3.txt').read_text()
    report=(card/'Report4.txt').read_text()
    assert report.startswith(MODULE+' '+VERSION+'  /  STREAM AUTO') and report.count('mean_fps=')==6 and 'ZIP OK' in report and 'MISMATCH' not in report and 'ring_672x400=OK sprites=OK image_640x400=OK' in report
    import re
    order=['Cache','Stream','Plus8','Plus24','Fast','Split']
    assert re.findall(r'mode=(\w+)',report)==order+order[::-1]
    for mode in order:
        samples=[(int(n),int(t)) for n,t in re.findall(r'mode='+mode+r' frames=(\d+) elapsed_ms=(\d+)',report)]
        assert len(samples)==2 and min(t for n,t in samples)>=1500
        n,t,fps=re.search(r'^'+mode+r' frames=(\d+) elapsed_ms=(\d+) mean_fps=([\d.]+)',report,re.M).groups()
        assert int(n)==sum(a for a,b in samples) and int(t)==sum(b for a,b in samples)
        assert abs(float(fps)-1000*int(n)/int(t))<0.051
    assert report.count('pixels_flushed=256000.0')==6
    edges=re.findall(r'columns=(\d+) refill_frames=(\d+)',report)
    assert len(edges)==6 and edges[0]==('0','0')
    for i,(columns,boundaries) in enumerate(edges[1:],1):
        total=int(re.search(r'^'+order[i]+r' frames=(\d+)',report,re.M).group(1))
        assert int(columns)==int(boundaries)>0 and abs(total/[1,8,8,8,2,1][i]-int(boundaries))<=2
    assert (home/'fleet.png').read_bytes()!=(home/'sail.png').read_bytes()
    assert (home/'sail.png').read_bytes()!=(home/'local.png').read_bytes()
    print("OK  12 timed passes, 6 pooled rates and per-mode refill counts")
    assert not (home/'SDCard').exists()
    assert (home/'untouched').read_text()=='preserve me'
    assert (card/'PAL_DOS.zip').read_bytes()==(home/'bad.zip').read_bytes()
    assert (card/'Report5.txt').read_text().count('mean_fps=')==6
    assert (card/'Report5.txt').read_text().startswith(MODULE+' '+VERSION)
    assert (home/'blocked.png').read_bytes()!=(home/'retried.png').read_bytes()
    print('OK  MicroEmulator 640x480, device only, old Report1 and Data1 preserved, 2 imports + rollback, pause/resume, 4 reports, reopen + blocked path + retry:',home)
if __name__=='__main__':
    checkdist()
    bins=build/'testclasses'
    buildjava(bins,str(jar),['tests/CoreTest.java'])
    with tempfile.TemporaryDirectory(dir=build) as folder:
        cases=writecases(Path(folder))
        subprocess.run(['java','-Xmx16m','-Xverify:all','-cp',str(bins)+os.pathsep+str(jar),'CoreTest',*cases],check=True,timeout=40)
        print('OK ',len(cases),'archive cases',flush=True)
    if '--emu' in sys.argv:emu(bins)
