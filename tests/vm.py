"""Test the packaged VM and optionally inspect a local SSS bank, without exporting any assets."""
import os,sys,subprocess,tempfile
from pathlib import Path
from run import build,buildjava,jar,DEPS,PACKAGE
with tempfile.TemporaryDirectory(dir=build) as home:
    cp=os.pathsep.join(map(str,[DEPS/'microemulator-2.0.4.jar',jar]))
    buildjava(Path(home),cp,['tests/EditionTest.java','tests/ScriptTest.java'])
    subprocess.run(['java','-Xmx16m','-Xverify:all','-cp',home+os.pathsep+cp,PACKAGE+'.ScriptTest',*sys.argv[1:]],check=True)
