import sys, tempfile, threading, urllib.request, urllib.error, zipfile
from pathlib import Path
root=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'wifi'))
from serve import make_server, TYPES
client=urllib.request.build_opener(urllib.request.ProxyHandler({}))
with tempfile.TemporaryDirectory() as d:
    testzip=Path(d)/'private(1).zip'
    with zipfile.ZipFile(testzip,'w') as z:
        z.writestr('synthetic.txt','synthetic test')
    for data in (None,testzip):
        release=root/'ota'/'release'
        version=(release/'VERSION').read_text().strip()
        name= 'PALBerry'
        with zipfile.ZipFile(release/(name+'-WiFi.zip')) as archive:
            count=sum(p.endswith('.cod') for p in archive.namelist())
            assert archive.testzip() is None and 1<=count<=25 and len(archive.namelist())==5+count
            archive.extractall(d)
        folder=Path(d)/name
        http,url=make_server('127.0.0.1',folder,data)
        t=threading.Thread(target=http.serve_forever,daemon=True)
        t.start()
        try:
            page=client.open(url.rstrip('/')).read()
            assert ('PAL_DOS.zip' in page.decode()) == bool(data)
            if data:
                assert b'Device/PALBerry/PAL_DOS.zip' in page and b'Press G' in page and b'Press I' not in page
            paths=[(p.name,p) for p in folder.glob('PALBerry*')]
            assert len(paths)==2+count
            if data: paths.append(('PAL_DOS.zip',data))
            for name,p in paths:
                req=client.open(url+name)
                assert req.headers['Content-Type']==TYPES[p.suffix]
                assert req.read()==p.read_bytes()
                head=client.open(urllib.request.Request(url+name,method='HEAD'))
                assert head.read()==b'' and int(head.headers['Content-Length'])==p.stat().st_size
            for path in ['../','serve.py','%2e%2e/private.zip','VERSION']+([] if data else ['PAL_DOS.zip']):
                try: client.open(url+path)
                except urllib.error.HTTPError as err: assert err.code==404
                else: raise AssertionError(path)
        finally:
            http.shutdown()
            http.server_close()
            t.join()
print('OK program-only and optional ZIP, exact MIME/bytes, HEAD, closed file list')
