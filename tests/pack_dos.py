"""Build a private, indexed, single-bank PAL_DOS.zip from a user's PBH pack.
No re-encoding. The public site contains neither input nor output."""
from pathlib import Path
import struct,sys,zipfile,zlib
PAGE=54*512
FILES="ABC.MKF BALL.MKF DATA.MKF F.MKF FBP.MKF FIRE.MKF GOP.MKF MAP.MKF MGO.MKF PAT.MKF RGM.MKF RNG.MKF SSS.MKF M.MSG WORD.DAT WOR16.ASC WOR16.FON VOC.MKF".split()
def pack(m):
    count=struct.unpack_from('<I',m)[0]//4-1
    assert 0<count<=256
    offsets=struct.unpack_from('<%dI'%(count+1),m)
    assert offsets[0]==4*(count+1) and offsets[-1]==len(m)
    songs={}
    for i,(b,e) in enumerate(zip(offsets,offsets[1:])):
        if b==e:continue
        assert i>0 and b<e and m[b:b+4] in (b'PBH1',b'PBH2')
        x=m[b+4:e]
        assert 0<len(x)<=54*106666 and len(x)%54==0
        songs[i]=[x[j:j+PAGE] for j in range(0,len(x),PAGE)]
    assert len(songs)==86
    # Logical page numbers are contiguous within a cue. The first page
    # of every cue is physically first. Common early cues lead the tails.
    rank=[5,4,31,49,37,77,70,38]
    ids=sorted(songs,key=lambda i:rank.index(i) if i in rank else len(rank)+i)
    pages=[a for i in ids for a in songs[i]]
    table=b''.join(struct.pack('<II',i,len(b''.join(songs[i]))) for i in ids)
    table+=b''.join(struct.pack('<I',zlib.crc32(a)) for a in pages)
    yield struct.pack('<4sIII',b'PBD1',len(ids),len(pages),zlib.crc32(table))
    yield table
    for i in ids:yield songs[i][0]
    for i in ids:yield from songs[i][1:]
def build(src,dest):
    with zipfile.ZipFile(src) as old,zipfile.ZipFile(dest,'x',compression=8,compresslevel=9) as out:
        for name in FILES:out.writestr(name,old.read(name))
        with out.open(zipfile.ZipInfo("PBHQ.DAT"),"w") as f:
            for b in pack(old.read('PBAD.MKF')):f.write(b)
    with zipfile.ZipFile(dest) as z:
        assert z.testzip() is None and z.namelist()==FILES+['PBHQ.DAT']
        print(dest,Path(dest).stat().st_size,'bytes, bank',z.getinfo('PBHQ.DAT').file_size)
if __name__=='__main__':build(*sys.argv[1:])
