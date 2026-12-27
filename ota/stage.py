"""Copy only the three program files from a completed build."""
from pathlib import Path
import shutil
base = Path(__file__).resolve().parent
dest = base / 'release'
dest.mkdir(exist_ok=True)
version = (base.parent / 'VERSION').read_text().strip()
name = 'PALBerry' + version.replace('.', '' if len(version)==5 else 'x')
for ext in ('jad', 'cod', 'jar'):
    src = base.parent / 'dist' / name / (name + '.' + ext)
    shutil.copyfile(src, dest / src.name)
(dest / 'VERSION').write_text(version+'\n')
