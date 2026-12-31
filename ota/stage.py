"""Stage the program, Wi-Fi installer and source snapshot using explicit allow lists."""
from pathlib import Path
import shutil, zipfile
base = Path(__file__).resolve().parent
dest = base / 'release'
dest.mkdir(exist_ok=True)
version = (base.parent / 'VERSION').read_text().strip()
name = 'PALBerry'
jad=(base.parent/'dist'/name/(name+'.jad')).read_text()
count=sum(line.startswith('RIM-COD-URL') for line in jad.splitlines())
assert 1<=count<=25
extensions=['.jad','.jar','.cod']+['-'+str(i)+'.cod' for i in range(1,count)]
for ext in extensions:
    src = base.parent / 'dist' / name / (name+ext)
    shutil.copyfile(src, dest / src.name)
(dest / 'VERSION').write_text(version+'\n')

# Do not include user data, local tools, build caches or IDE state.
with zipfile.ZipFile(dest/(name+'-WiFi.zip'),'w',zipfile.ZIP_DEFLATED) as pkg:
    for ext in extensions:
        artifact=dest/(name+ext)
        pkg.write(artifact,name+'/'+artifact.name,zipfile.ZIP_STORED if ext=='.jar' else zipfile.ZIP_DEFLATED)
    for path in ('START.txt','wifi/Start.command','wifi/serve.py'):
        pkg.write(base.parent/path,name+'/'+Path(path).name)
listing=['README.md','CHANGELOG.md','START.txt','build.py','VERSION','.gitignore',
         'tests/dos_enemy.tsv','ui/make_labels.py','ui/labels.mask','ui/title.png','ui/sword.png','ui/NOTICE.txt','net/NOTICES.txt','net/roots.bin','net/dependency.py','probe/Cibyl.class','probe/Cibyl.j','probe/probe.c','probe/probe.ld','probe/regenerate.sh',
         'ota/.gitignore','ota/build.mjs','ota/index.html','ota/lanterns.png','ota/package.json',
         'ota/stage.py','ota/portable.py','ota/phone-template.py','ota/worker.mjs','wifi/Start.command','wifi/serve.py']
for glob in ('bb/pb/*.java','src/pb/*.java','tests/*.java','tests/*.py'):
    listing.extend(sorted(p.relative_to(base.parent).as_posix() for p in base.parent.glob(glob)))
private = base.parent/'build'
private.mkdir(exist_ok=True)
with zipfile.ZipFile(private/(name+'-source.zip'),'w',zipfile.ZIP_DEFLATED) as source:
    for path in listing:
        file=base.parent/path
        assert not file.is_symlink() and file.is_file()
        source.write(file,'PALBerry/'+path)
