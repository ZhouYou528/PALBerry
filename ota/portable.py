"""Build a private, self-contained phone installer from verified release files."""
import hashlib
from pathlib import Path
import re
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'dist' / 'PALBerry'


def package(target):
    version = (ROOT/'VERSION').read_text().strip()
    jad = (APP/'PALBerry.jad').read_bytes()
    fields = dict(line.split(': ', 1) for line in jad.decode().splitlines() if ': ' in line)
    if fields['MIDlet-Name'] != 'PALBerry' or fields['MIDlet-Version'] != version:
        raise ValueError('Build the matching PALBerry version first')
    parts = {'PALBerry.jad': jad, 'PALBerry.jar': (APP/'PALBerry.jar').read_bytes()}
    if fields['MIDlet-Jar-URL'] != 'PALBerry.jar' or len(parts['PALBerry.jar']) != int(fields['MIDlet-Jar-Size']):
        raise ValueError('JAR mismatch')
    count = sum(k.startswith('RIM-COD-URL') for k in fields)
    if not 1 <= count <= 25:
        raise ValueError('Invalid sibling count')
    for i in range(count):
        suffix = '-'+str(i) if i else ''
        name = fields['RIM-COD-URL'+suffix]
        if name != 'PALBerry'+suffix+'.cod':
            raise ValueError('Unexpected COD name')
        data = (APP/name).read_bytes()
        if len(data) != int(fields['RIM-COD-Size'+suffix]) or (
                hashlib.sha1(data).digest() != bytes.fromhex(fields['RIM-COD-SHA1'+suffix])):
            raise ValueError('COD mismatch '+name)
        parts[name] = data

    # Keep each payload once. Reading by the fixed inventory avoids exposing
    # neighbouring files, even if others are later added to the ZIP.
    template = (ROOT/'ota/phone-template.py').read_text()
    first = template.index('# Build-time public JAD')
    last = template.index("FILES['/']", first)
    loader = """import zipfile
types = {'.jad':'text/vnd.sun.j2me.app-descriptor', '.cod':'application/vnd.rim.cod',
         '.jar':'application/java-archive'}
with zipfile.ZipFile(sys.argv[0]) as package:
    FILES = {'/'+name:(types[name[-4:]], package.read(name)) for name in %r}
""" % (list(parts),)
    if not re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+', version):
        raise ValueError('Bad release version')
    code = (template[:first]+loader+template[last:]).replace('@MODULE@', 'PALBerry').replace('@VERSION@', version)
    compile(code, '__main__.py', 'exec')
    with zipfile.ZipFile(target, 'x', zipfile.ZIP_DEFLATED) as z:
        for name, blob in parts.items():
            z.writestr(name, blob)
        z.writestr('__main__.py', code)


if __name__ == '__main__':
    package(Path(sys.argv[1]))
