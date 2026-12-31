"""Run against a private data archive. Optionally capture the launcher and secondary menu."""
import os,sys,tempfile,shutil,subprocess
from pathlib import Path
from run import DEPS,build,descriptor,buildjava
old='--baseline' in sys.argv
jad=(Path(os.environ['PB_PREVIOUS_DIR'])/descriptor.name if old else descriptor).resolve()
cp=os.pathsep.join(map(str,[DEPS/'microemulator-2.0.4.jar',DEPS/'microemu-jsr-75-2.0.4.jar',jad.with_suffix('.jar')]))
with tempfile.TemporaryDirectory(dir=build) as d:
    root=Path(d);bins=root/'tests'
    buildjava(bins,cp,['tests/'+n+'.java' for n in ('Emu','PixelTest','Maps','LauncherTest')])
    data=root/'store/home/user/PALBerry';data.mkdir(parents=True)
    shutil.copyfile(sys.argv[1],data/'PAL_DOS.zip')
    try:
        command=['java','-Xmx32m','-Djava.awt.headless=true','-Duser.home='+d,'-cp',str(bins)+os.pathsep+cp,'LauncherTest',jad]
        for mode in ([['old']] if old else [[],['trial'],['directory'],['480','360'],['320','240']]):
            subprocess.run(command+mode,check=True,timeout=55)
    finally:
        if os.environ.get('PB_PRIVATE_FRAMES'):
            out=Path(os.environ['PB_PRIVATE_FRAMES']);out.mkdir(exist_ok=True,parents=True)
            for img in root.glob('*.png'):shutil.copyfile(img,out/img.name)
