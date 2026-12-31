"""Verify profile selection without bundling game data."""
import os,sys,subprocess,tempfile
from pathlib import Path
from run import build,buildjava,jar,DEPS,PACKAGE
with tempfile.TemporaryDirectory(dir=build) as home:
    cp=os.pathsep.join(map(str,[DEPS/'microemulator-2.0.4.jar',jar]))
    buildjava(Path(home),cp,['tests/EditionTest.java'])
    subprocess.run(['java','-Xmx24m','-cp',home+os.pathsep+cp,PACKAGE+'.EditionTest',sys.argv[1]],check=True)
