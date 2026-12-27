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
        folder=root/'ota'/'release'
        http,url=make_server('127.0.0.1',folder,data)
        t=threading.Thread(target=http.serve_forever,daemon=True)
        t.start()
        try:
            page=client.open(url.rstrip('/')).read()
            assert ('PAL_DOS.zip' in page.decode()) == bool(data)
            paths=[(p.name,p) for p in folder.glob('PALBerry*')]
            assert len(paths)==3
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
