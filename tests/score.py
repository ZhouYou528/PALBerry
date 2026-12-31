"""Test a local indexed pack. Optional reference is a per-cue WAV CRC list."""
import tempfile,os,sys,zipfile,subprocess,struct
from pathlib import Path
from run import DEPS,build,buildjava,jar,PACKAGE
p=Path(sys.argv[1])
with zipfile.ZipFile(p) as z,p.open('rb') as f:
    q=z.getinfo("PBHQ.DAT")
    assert q.compress_type==0 and not any(x in z.namelist() for x in ("MUS.MKF","MIDI.MKF","PBGM.MKF"))
    f.seek(q.header_offset+26)
    start=q.header_offset+30+sum(struct.unpack("<HH",f.read(4)))
with tempfile.TemporaryDirectory(dir=build) as t:
    work=Path(t)
    cp=os.pathsep.join(map(str,[work,jar,DEPS/'microemulator-2.0.4.jar',DEPS/'microemu-jsr-75-2.0.4.jar']))
    buildjava(work,cp,['tests/Seekable.java','tests/ScoreBankTest.java'])
    subprocess.run(['java','-Xmx32m','-cp',cp,PACKAGE+'.ScoreBankTest',str(p),str(start),str(q.file_size),*sys.argv[2:]],check=True,timeout=90)
