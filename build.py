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
MODULE='PALBerry'
PACKAGE='palberrygame'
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
    data=Path("ui/sword.png").read_bytes()
    if data[:8]!=bytes.fromhex("89504e470d0a1a0a") or struct.unpack(">II",data[16:24])!=(72,72):
        raise ValueError("Expected a 72px launcher PNG")
    return data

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
    from net.dependency import dependency
    tls=dependency(DEPS,BUILD,sdk,opts.fetch)
    info=BUILD/'BuildInfo.java'
    # The game uses Big5. Launcher labels have a separate, self-contained mask.
    menus={'Bench.java','SaveMenu.java','SaveArchive.java','BootMenu.java','GameFiles.java','Atlas.java','SettingsMenu.java','Updater.java','BattleLog.java','AudioLog.java'}
    mask=Path('ui/labels.mask').read_bytes()
    size=struct.unpack('>H',mask[:2])[0]
    glyphs=mask[2:2+size].decode('utf-8')
    required={c for p in [Path('src/pb/Dashboard.java')]+[Path('bb/pb')/name for name in menus]
              for c in p.read_text(encoding='utf-8') if ord(c)>127}
    assert len(mask)==2+size+144*len(glyphs) and not required-set(glyphs),'Run python3 ui/make_labels.py'

    han=''.join(sorted({ch for src in Path('bb/pb').glob('*.java') if src.name not in menus
                        for ch in src.read_text(encoding='utf-8') if '\u4e00'<=ch<='\u9fff'}))
    codes=''.join('\\u%04x'%int.from_bytes(c.encode('big5'),'big') for c in han)
    info.write_text("package pb; final class BuildInfo {\n"
        +f'    static final String ROOTS="/{PACKAGE}.roots"; static final String VERSION="{VERSION}", NAME="{MODULE}", PROBE="/{PROBE}";\n'
        +f'    static final String HAN="{han}", BIG="{codes}";\n'
        +"}\n",encoding='utf-8')
    run('java','-jar',DEPS/'ecj-3.32.0.jar','-source','1.3','-target','cldc1.1','-encoding','UTF-8','-g:none','-bootclasspath',sdk,'-cp',str(classes)+os.pathsep+str(tls),'-d',classes,info,*sorted(Path('src').rglob('*.java')),*sorted(Path('bb').rglob('*.java')))
    temp=BUILD/'verified.jar'
    if temp.exists(): temp.unlink()
    # Map every class, including nested classes and the precompiled Cibyl probe.
    # Keep member names and descriptors compatible with the MIDP callbacks.
    mapping=BUILD/'packages.map'
    names=sorted(f.stem for f in (classes/'pb').glob('*.class'))
    mapping.write_text(''.join(f'pb.{name} -> {PACKAGE}.{name}:\n' for name in names))
    with zipfile.ZipFile(tls) as lib,mapping.open('a') as out:
        for item in lib.namelist():
            if item.endswith('.class'):
                cls=item[:-6].replace('/','.')
                out.write(cls+' -> '+cls.replace('bbl21.',PACKAGE+'.lib.')+':\n')
    run('java','-jar',DEPS/'proguard-base-6.2.2.jar','-injars',tls,'-injars',classes,'-outjars',temp,
        '-libraryjars',sdk,'-microedition','-keep,allowobfuscation','class pb.** { *; }','-dontoptimize','-dontnote',
        '-keepattributes','InnerClasses,EnclosingMethod,Exceptions','-keepclassmembers','class * { *; }','-applymapping',mapping,'-target','1.1')
    with zipfile.ZipFile(temp) as z:
        if any(not f.startswith(PACKAGE+'/') for f in z.namelist() if f.endswith('.class')) or not all(f'{PACKAGE}/{n}.class' in z.namelist() for n in names):
            raise RuntimeError("Incomplete class relocation")
    fields=[f'MIDlet-Name: {MODULE}',f'MIDlet-Version: {VERSION}','MIDlet-Vendor: PALBerry Lab',
            f'MIDlet-1: {MODULE},/{ICON},{PACKAGE}.PALBerry',f'MIDlet-Icon: /{ICON}',
            'MicroEdition-Configuration: CLDC-1.1','MicroEdition-Profile: MIDP-2.0',
            'MIDlet-Permissions-Opt: javax.microedition.io.Connector.file.read,javax.microedition.io.Connector.file.write,javax.microedition.io.Connector.socket']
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
        add(j,PACKAGE+'.roots',Path('net/roots.bin').read_bytes())
        add(j,'labels.mask',mask)
        add(j,'title.png',Path('ui/title.png').read_bytes())
        add(j,PACKAGE+'.txt',Path('net/NOTICES.txt').read_bytes()+b'\n'+Path('ui/NOTICE.txt').read_bytes())
    size=jar.stat().st_size
    jad=work/(MODULE+'.jad')
    jad.write_bytes(('\r\n'.join(fields+['MIDlet-Jar-URL: '+jar.name,'MIDlet-Jar-Size: '+str(size)])+'\r\n').encode())
    if not shutil.which('jar') and os.name=='posix':
        # Minimal JRE images may expose jdk.jartool only via its module.
        tools=BUILD/'tools'
        tools.mkdir(exist_ok=True)
        binary=tools/'jar'
        binary.write_text('#!/bin/sh\nexec java -m jdk.jartool/sun.tools.jar.Main "$@"\n')
        binary.chmod(0o755)
        os.environ['PATH']=str(tools)+os.pathsep+os.environ['PATH']
    run('java','-jar',DEPS/'rapc.jar','-quiet','-nolimit','-nooptimize','-midlet','-nojar','import='+str(sdk),'codename='+MODULE,'jad='+jad.name,jar.name,cwd=work)
    cod=work/(MODULE+'.cod')
    raw=cod.read_bytes()
    parts={cod.name:raw}
    if raw[:2]==b'PK':
        with zipfile.ZipFile(io.BytesIO(raw)) as z:
            parts={k:z.read(k) for k in z.namelist()}
            assert len(parts)==len(z.namelist())
    if any(p.stat().st_size for p in work.glob('*.csl')): raise RuntimeError('Signature requirements detected')
    lines=jad.read_text().splitlines()
    props=dict(s.split(': ',1) for s in lines if ': ' in s)
    urls=[k for k in props if k.startswith('RIM-COD-URL')]
    assert len(urls)==len(parts) and len(parts)<=25
    for i,attr in enumerate(urls):
        tail='-'+str(i) if i else ''
        key=MODULE+tail+'.cod'
        assert attr=='RIM-COD-URL'+tail and props[attr]==key
        assert parts[key].startswith(b'\xde\xc0\xff\xff')
        assert len(parts[key])==int(props['RIM-COD-Size'+tail])
        assert hashlib.sha1(parts[key]).digest()==bytes.fromhex(props['RIM-COD-SHA1'+tail])
    if props['RIM-COD-Module-Name']!=MODULE or props['MIDlet-Name']!=MODULE or props['MIDlet-1']!=f'{MODULE},/{ICON},{PACKAGE}.PALBerry':
        raise RuntimeError('Application identity mismatch')
    if set(props['RIM-COD-Module-Dependencies'].split(','))!={'net_rim_cldc','net_rim_networkapi'}:
        raise RuntimeError('Unexpected module dependency')

    # RAPC writes a zero jar size with -nojar. Keep the included JAR addressable.
    lines=['MIDlet-Jar-Size: '+str(size) if line.startswith('MIDlet-Jar-Size:') else line for line in lines]
    jad.write_bytes(('\r\n'.join(lines)+'\r\n').encode())
    for p in [jar,jad]:shutil.copy(p,DIST)
    for name,b in parts.items():(DIST/name).write_bytes(b)
    # RAPC may use fewer siblings on the next build. Only remove generated
    # sibling names for this module after its descriptor has been checked.
    for old in DIST.glob(MODULE+'-*.cod'):
        if old.name not in parts and re.fullmatch(re.escape(MODULE)+r'-[0-9]+\.cod',old.name):
            old.unlink()
    print(len(parts),'COD modules')
    print('RAPC package:',MODULE,PACKAGE,len(raw),'bytes of COD;',size,'bytes of JAR')
    if opts.test:run(sys.executable,'tests/run.py')
if __name__=='__main__':main()
