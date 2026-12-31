"""Exercise the actual ZIP entry point and fetch every JAD sibling on loopback."""
from pathlib import Path
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]/'ota'))
from portable import package, APP


def verify(path):
    client = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    with zipfile.ZipFile(path) as z:
        assert z.testzip() is None
        files = set(z.namelist())
    jad = (APP/'PALBerry.jad').read_text()
    names = ['PALBerry.jad', 'PALBerry.jar'] + [
        s.split(': ', 1)[1] for s in jad.splitlines() if s.startswith('RIM-COD-URL')]
    assert files == {'__main__.py', *names}
    server = subprocess.Popen([sys.executable, path, '127.0.0.1'], stdout=subprocess.PIPE, text=True)
    try:
        assert server.stdout.readline().startswith('PALBerry ')
        url = server.stdout.readline().split()[-1]
        assert url.startswith('http://127.0.0.1:')
        with client.open(url, timeout=5) as r:
            assert b'href="/PALBerry.jad"' in r.read()
        for name in names:
            with client.open(url+name, timeout=5) as r:
                assert r.read() == (APP/name).read_bytes(), name
                if name.endswith('.cod'):
                    assert r.headers.get_content_type() == 'application/vnd.rim.cod'
        for blocked in ('__main__.py', 'PAL_DOS.zip', '1.RPG', 'MIDI.MKF', 'PALBerry-99.cod'):
            try:
                client.open(url+blocked, timeout=5)
                raise AssertionError(blocked)
            except urllib.error.HTTPError as e:
                assert e.code == 404
        print('PASS portable JAD, JAR,', len(names)-2, 'verified COD files and 5 blocked paths')
    finally:
        server.terminate()
        server.wait(timeout=5)


if len(sys.argv) > 1:
    verify(Path(sys.argv[1]).resolve())
else:
    with tempfile.TemporaryDirectory() as d:
        path = Path(d)/'PALBerry.zip'
        package(path)
        verify(path)
