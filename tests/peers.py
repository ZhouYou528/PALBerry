from pathlib import Path
import os,sys,subprocess,tempfile
inputs=[Path(f).resolve() for f in sys.argv[1:]]
if len(inputs)<2:sys.exit('Usage: python3 tests/peers.py old.jad new.jad ...')
root=Path(__file__).resolve().parents[1]
deps=Path(os.environ.get('PB_DEPS',root/'.deps')).resolve()
jars=[next(p.with_name(line.split(': ',1)[1]) for line in p.read_text().splitlines() if line.startswith('MIDlet-Jar-URL: ')) for p in inputs]
with tempfile.TemporaryDirectory() as td:
    subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-d',td,str(root/'tests/Peers.java')],check=True)
    cp=os.pathsep.join(map(str,[td,deps/'microemulator-2.0.4.jar',*jars]))
    subprocess.run(['java','-Xverify:all','-cp',cp,'Peers',*map(str,inputs)],check=True)
