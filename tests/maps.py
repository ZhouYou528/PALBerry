"""Test the packaged JAR with a private copy of a DOS DataN folder. No import or writes to the original."""
from pathlib import Path
import os, shutil, sys, tempfile, subprocess
source=Path(sys.argv[1]).resolve()
from run import DEPS, jar, build, descriptor, buildjava
cp=os.pathsep.join(map(str,[DEPS/'microemulator-2.0.4.jar',DEPS/'microemu-jsr-75-2.0.4.jar',jar]))
with tempfile.TemporaryDirectory(dir=build) as d:
    home=Path(d)
    bins=home/'tests'
    buildjava(bins,cp,['tests/Emu.java','tests/PixelTest.java','tests/Maps.java'])
    data=home/'store/home/user/PALBerry/Data1'
    data.mkdir(parents=True)
    for f in ('MAP.MKF','GOP.MKF','PAT.MKF'):
        shutil.copyfile(source/f,data/f)
    if '--tile-cache' in sys.argv:
        (data/'READY.TXT').touch()
        hashes=[]
        previous=os.getenv('PB_PREVIOUS_DIR')
        builds=[Path(previous).resolve()/descriptor.name,descriptor] if previous else [descriptor]
        for active in builds:
            print(next(line for line in active.read_text().splitlines() if line.startswith('MIDlet-Version:')),flush=True)
            active_cp=cp.replace(str(jar),str(active.with_suffix('.jar')))
            for heap in (32,48):
                out=subprocess.check_output(['java',f'-Xms{heap}m',f'-Xmx{heap}m',f'-Dpb.tiles={heap}',
                    '-Dpb.old='+str(active!=descriptor).lower(),
                    '-Djava.awt.headless=true','-Duser.home='+d,'-Dpb.jad='+str(active),
                    '-cp',active_cp+os.pathsep+str(bins),'Maps'],text=True,timeout=120)
                line,=[v for v in out.splitlines() if v.startswith('CACHE ')]
                print(line,flush=True)
                hashes.append(line.split()[-1])
        if len(set(hashes))!=1:raise AssertionError('map pixels changed')
        print('PASS identical ARGB across 223 maps, pan and cache reset')
        sys.exit(0)
    shutil.copyfile(source/'READY.TXT',data/'READY.TXT')
    subprocess.run(['java','-Xmx48m','-Djava.awt.headless=true','-Duser.home='+d,
        '-Dpb.jad='+str(descriptor),'-cp',cp+os.pathsep+str(bins),'Maps'],check=True,timeout=90)
