"""Create saves using an earlier release and test management in fresh, isolated JVMs."""
import os,shutil,sys,tempfile,subprocess
from pathlib import Path
from run import DEPS,descriptor,build,buildjava
previous=Path(os.environ["PB_PREVIOUS_DIR"])/descriptor.name
cp=os.pathsep.join(map(str,[DEPS/'microemulator-2.0.4.jar',DEPS/'microemu-jsr-75-2.0.4.jar']))
with tempfile.TemporaryDirectory(dir=build) as d:
    home=Path(d);bins=home/'tests';data=home/'store/home/user/PALBerry'
    data.mkdir(parents=True)
    shutil.copyfile(sys.argv[1],data/'PAL_DOS.zip')
    buildjava(bins,cp+os.pathsep+str(descriptor.with_suffix('.jar')),['tests/'+n+'.java' for n in ('Emu','PixelTest','Maps','Field','Sweep','Manager','SaveMenuTest')])
    try:
        for stage in ('seed','migration','reload'):
            jad=(previous if stage=='seed' else descriptor).resolve()
            print(stage,next(row for row in jad.read_text().splitlines() if row.startswith('MIDlet-Version:')),flush=True)
            subprocess.run(['java','-Xmx32m','-Djava.awt.headless=true','-Dpb.diskRms=true','-Duser.home='+d,
                '-cp',os.pathsep.join((str(bins),cp,str(jad.with_suffix('.jar')))),'SaveMenuTest',jad,stage],check=True,timeout=110)
    finally:
        if os.getenv('PB_PRIVATE_FRAMES'):
            out=Path(os.environ['PB_PRIVATE_FRAMES']);out.mkdir(exist_ok=True,parents=True)
            for name in ('slots','backed-up','restore','import-confirm'):
                img=home/(name+'.png')
                if img.exists():shutil.copyfile(img,out/img.name)
