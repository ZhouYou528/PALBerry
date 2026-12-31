"""Compare a previous build with the current JAR, or assert idle behavior on its own."""
from run import DEPS,jar,build,descriptor,buildjava
from pathlib import Path
import os,sys,tempfile,subprocess
with tempfile.TemporaryDirectory(dir=build) as d:
    bins=Path(d)/'tests'
    cp=os.pathsep.join(map(str,[DEPS/'microemulator-2.0.4.jar',DEPS/'microemu-jsr-75-2.0.4.jar',jar]))
    buildjava(bins,cp,['tests/Emu.java','tests/PixelTest.java','tests/Maps.java','tests/Idle.java'])
    for path in [Path(p).resolve() for p in sys.argv[1:]]+[descriptor]:
        active=cp.replace(str(jar),str(path.with_suffix('.jar')))
        print(next(line for line in path.read_text().splitlines() if line.startswith("MIDlet-Version:")),flush=True)
        subprocess.run(['java','-Xmx32m','-Djava.awt.headless=true','-Duser.home='+d,'-cp',
            str(bins)+os.pathsep+active,'Idle',path]+([] if path==descriptor else ['baseline']),check=True,timeout=50)
