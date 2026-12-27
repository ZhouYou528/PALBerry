#!/usr/bin/env python3
"""Build the standalone probe. Java tooling lives outside the release package."""
import re, argparse, hashlib, io, os, shutil, struct, subprocess, sys, urllib.request, zipfile, zlib
from pathlib import Path
BASE=Path(__file__).resolve().parent
os.chdir(BASE)
BUILD=BASE/'build'
# Use a single source for the identities seen by the launcher, RAPC and Java.
VERSION=(BASE/'VERSION').read_text(encoding='ascii').strip()
if not re.fullmatch(r'(?:0|[1-9][0-9]{0,2})(?:\.(?:0|[1-9][0-9]{0,2})){2}', VERSION) or max(map(int,VERSION.split('.')))>255:
    raise ValueError('VERSION requires three canonical numbers, each 0..255')
TAG=VERSION.replace('.','' if len(VERSION)==5 else 'x')
MODULE='PALBerry'+TAG
PACKAGE='pb'+TAG
ICON=PACKAGE+'.png'
PROBE=PACKAGE+'.zip'
DIST=BASE/'dist'/MODULE
DEPS=Path(os.environ.get('PB_DEPS',BASE/'.deps')).resolve()
MAVEN='https://repo.maven.apache.org/maven2/'
RIM='https://raw.githubusercontent.com/HanikLZ/bb-rpac/e4db775a1ecfe84f89f8b4b821346ab02e4eaa24/buildSrc/'
TOOLS={
 'ecj-3.32.0.jar':(MAVEN+'org/eclipse/jdt/ecj/3.32.0/ecj-3.32.0.jar','07e034c44a019c0c6394a06ee7b5c344e5518f6083c0fd046f2d8fd16a6760e2'),
 'proguard-base-6.2.2.jar':(MAVEN+'net/sf/proguard/proguard-base/6.2.2/proguard-base-6.2.2.jar','7587a3a415d6aea1946f597f4babe710a245f085bac4dc5e7cda653acfc39b03'),
 'net_rim_api.jar':(RIM+'src/main/resources/net_rim_api.jar','b36d23121983e1115bbfa638eaf969c208d673ffb217b5ffc8e3cc90c045bb49'),
 'rapc.jar':(RIM+'libs/rapc.jar','617107f0ca2b3710544fc12bd63f6da147abfd33d77e87cef1f473bdbf279d0a')
}
def ensure(fetch):
    DEPS.mkdir(exist_ok=True,parents=True)
    for f,(url,digest) in TOOLS.items():
        p=DEPS/f
        if not p.exists() and fetch:
            with urllib.request.urlopen(url,timeout=90) as r: data=r.read()
            if hashlib.sha256(data).hexdigest()!=digest: raise ValueError(f+' download differs')
            p.write_bytes(data)
        if not p.exists(): sys.exit('Missing '+str(p)+' (see README or use --fetch)')
        if hashlib.sha256(p.read_bytes()).hexdigest()!=digest: sys.exit('Unexpected dependency: '+str(p))

def icon():
    # Compact bitmap badge with the build ID. Retain the original P motif.
    glyphs={
        '0':'75557','1':'26227','2':'71747','3':'71717','4':'55711',
        '5':'74717','6':'74757','7':'71111','8':'75757','9':'75717','x':'05250'}
    rows=('111110','110011','110011','111110','110000','110000')
    badge=TAG if len(TAG)<=8 else TAG.split('x')[-1]
    size=min(4,64//(4*len(badge)-1))
    x0=(72-(4*len(badge)-1)*size)//2
    y0=56-5*size//2
    def pixel(x,y):
        if y>=42:
            u,v=x-x0,y-y0
            if 0<=v<5*size and 0<=u<4*len(badge)*size:
                c=u//size
                if c%4<3 and int(glyphs[badge[c//4]][v//size])&(4>>(c%4)):return 0
            return 2
        if 12<=x<42 and 6<=y<36 and rows[(y-6)//5][(x-12)//5]=='1':return 1
        if 46<=x<62 and 15<=y<31 and x-46>=30-y:return 2
        if 43<=x<65 and 33<=y<36:return 1
        return 0
    def chunk(t,raw): return struct.pack('>I',len(raw))+t+raw+struct.pack('>I',zlib.crc32(t+raw))
    data=bytearray()
    for y in range(72):
        data.append(0)
        for x in range(72):
            v=pixel(x,y)
            data.extend((b'\x10\x1e\x35',b'\x74\xee\xd7',b'\xff\xcc\x88')[v])
    return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>2I5B',72,72,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(data))+chunk(b'IEND',b'')

def add(z,n,data,compress=zipfile.ZIP_DEFLATED):
    info=zipfile.ZipInfo(n,(2026,12,27,0,0,0))
    info.external_attr=0o100644<<16
    z.writestr(info,data,compress_type=compress)

def sample():
    out=io.BytesIO()
    with zipfile.ZipFile(out,'w') as z:
        add(z,'Sample/TEST.MKF',struct.pack('<II',8,131072)+(bytes(range(256))*512)[:-8])
        add(z,'Sample/CHECK.DAT',b'PB-V0.10',zipfile.ZIP_STORED)
    return out.getvalue()

def run(*args,cwd=BASE):
    subprocess.run([str(a) for a in args],check=True,cwd=cwd)

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--fetch',action='store_true',help='Obtain the four pinned build dependencies if absent')
    parser.add_argument('--test',action='store_true')
    opts=parser.parse_args()
    ensure(opts.fetch)
    for folder in [BUILD/'classes',BUILD/'rapc']:
        if folder.exists(): shutil.rmtree(folder)
        folder.mkdir(parents=True)
    DIST.mkdir(exist_ok=True,parents=True)
    classes=BUILD/'classes'
    (classes/'pb').mkdir()
    shutil.copy('probe/Cibyl.class',classes/'pb')
    sdk=DEPS/'net_rim_api.jar'
    info=BUILD/'BuildInfo.java'
    info.write_text("package pb; final class BuildInfo {\n"
        +f'    static final String VERSION="{VERSION}", NAME="{MODULE}", PROBE="/{PROBE}";\n'
        +"}\n",encoding='ascii')
    run('java','-jar',DEPS/'ecj-3.32.0.jar','-source','1.3','-target','cldc1.1','-encoding','UTF-8','-g:none','-bootclasspath',sdk,'-cp',classes,'-d',classes,info,*sorted(Path('src').rglob('*.java')),*sorted(Path('bb').rglob('*.java')))
    temp=BUILD/'verified.jar'
    if temp.exists(): temp.unlink()
    # Map every class, including nested classes and the precompiled Cibyl probe.
    # Keep member names and descriptors compatible with the MIDP callbacks.
    mapping=BUILD/'packages.map'
    names=sorted(f.stem for f in (classes/'pb').glob('*.class'))
    mapping.write_text(''.join(f'pb.{name} -> {PACKAGE}.{name}:\n' for name in names))
    run('java','-jar',DEPS/'proguard-base-6.2.2.jar','-injars',classes,'-outjars',temp,
        '-libraryjars',sdk,'-microedition','-dontshrink','-dontoptimize','-dontnote',
        '-keepattributes','InnerClasses,EnclosingMethod,Exceptions','-keepclassmembers','class * { *; }','-applymapping',mapping,'-target','1.1')
    with zipfile.ZipFile(temp) as z:
        if {f for f in z.namelist() if f.endswith('.class')}!={f'{PACKAGE}/{n}.class' for n in names}:
            raise RuntimeError("Incomplete class relocation")
    fields=[f'MIDlet-Name: {MODULE}',f'MIDlet-Version: {VERSION}','MIDlet-Vendor: PALBerry Lab',
            f'MIDlet-1: {MODULE},/{ICON},{PACKAGE}.PALBerry',f'MIDlet-Icon: /{ICON}',
            'MicroEdition-Configuration: CLDC-1.1','MicroEdition-Profile: MIDP-2.0',
            'MIDlet-Permissions-Opt: javax.microedition.io.Connector.file.read,javax.microedition.io.Connector.file.write']
    def wrap(s):
        return s if len(s)<70 else s[:68]+'\r\n '+wrap(s[68:])
    manifest='Manifest-Version: 1.0\r\n'+'\r\n'.join(map(wrap,fields))+'\r\n\r\n'
    work=BUILD/'rapc'
    jar=work/(MODULE+'.jar')
    with zipfile.ZipFile(jar,'w') as j, zipfile.ZipFile(temp) as inp:
        add(j,'META-INF/MANIFEST.MF',manifest.encode())
        for p in sorted(inp.namelist()):
            if p.endswith('.class'): add(j,p,inp.read(p))
        add(j,ICON,icon());add(j,PROBE,sample())
    size=jar.stat().st_size
    jad=work/(MODULE+'.jad')
    jad.write_bytes(('\r\n'.join(fields+['MIDlet-Jar-URL: '+jar.name,'MIDlet-Jar-Size: '+str(size)])+'\r\n').encode())
    run('java','-jar',DEPS/'rapc.jar','-quiet','-midlet','-nojar','import='+str(sdk),'codename='+MODULE,'jad='+jad.name,jar.name,cwd=work)
    cod=work/(MODULE+'.cod')
    raw=cod.read_bytes()
    if raw[:2]==b'PK': raise RuntimeError('Unexpected sibling CODs')
    if (work/(MODULE+'.csl')).exists() and (work/(MODULE+'.csl')).stat().st_size: raise RuntimeError('Signature requirements detected')
    lines=jad.read_text().splitlines()
    props=dict(s.split(': ',1) for s in lines if ': ' in s)
    if int(props['RIM-COD-Size'])!=len(raw) or props['RIM-COD-URL']!=cod.name:raise RuntimeError('RAPC descriptor mismatch')
    if props['RIM-COD-Module-Name']!=MODULE or props['MIDlet-Name']!=MODULE or props['MIDlet-1']!=f'{MODULE},/{ICON},{PACKAGE}.PALBerry':
        raise RuntimeError('Application identity mismatch')
    if props['RIM-COD-Module-Dependencies']!='net_rim_cldc':
        raise RuntimeError('Unexpected module dependency')
    if bytes.fromhex(props['RIM-COD-SHA1'])!=hashlib.sha1(raw).digest():
        raise RuntimeError('COD checksum mismatch')
    # RAPC writes a zero jar size with -nojar. Keep the included JAR addressable.
    lines=['MIDlet-Jar-Size: '+str(size) if line.startswith('MIDlet-Jar-Size:') else line for line in lines]
    jad.write_bytes(('\r\n'.join(lines)+'\r\n').encode())
    for p in [jar,cod,jad]:shutil.copy(p,DIST)
    print('RAPC package:',MODULE,PACKAGE,len(raw),'bytes of COD;',size,'bytes of JAR')
    if opts.test:run(sys.executable,'tests/run.py')
if __name__=='__main__':main()
