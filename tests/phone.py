"""Simulate a BlackBerry browser on an isolated loopback address. Run after node ota/build.mjs."""
import sys, subprocess, tempfile, urllib.request, urllib.error, urllib.parse
from pathlib import Path
import json, re
root=Path(__file__).resolve().parents[1]
release=root/'ota/release'
v=(release/'VERSION').read_text().strip()
name= 'PALBerry'
client=urllib.request.build_opener(urllib.request.ProxyHandler({}))
with tempfile.TemporaryDirectory() as d:
    relay=Path(d)/'pal9900.py'
    source="""import worker from './ota/dist/server/index.js';
const response=await worker.fetch(new Request('https://example.org/phone.py'));
process.stdout.write(await response.text());"""
    script=subprocess.check_output(['node','--input-type=module','-e',source],cwd=root)
    if len(sys.argv)>1:
        remote=Path(sys.argv[1]).read_bytes()
        assert remote==script, 'published relay differs from staged build'
        script=remote
    relay.write_bytes(script)
    packaged=json.loads(re.search(rb'BUNDLE = r"""(.*?)"""',script).group(1))
    count=sum(n.endswith('.cod') for n in packaged)
    assert set(packaged)=={'/'+name+'.'+e for e in ['jad','jar','cod']}|{'/'+name+'-'+str(i)+'.cod' for i in range(1,count)}
    (Path(d)/'secret.txt').write_text("private")
    child=subprocess.Popen([sys.executable,str(relay),'127.0.0.1'],cwd=d,stdout=subprocess.PIPE,text=True)
    try:
        print(child.stdout.readline().strip())
        address=child.stdout.readline().strip().split()[-1]
        assert address.startswith('http://127.0.0.1:')
        html=client.open(address,timeout=4).read().decode()
        jad=urllib.parse.urljoin(address,re.search(r'href="([^"]+.jad)"',html).group(1))
        res=client.open(jad,timeout=4)
        assert res.headers.get_content_type()=='text/vnd.sun.j2me.app-descriptor'
        body=res.read()
        assert body==(release/(name+'.jad')).read_bytes()
        fields=dict(line.split(': ',1) for line in body.decode().splitlines() if ': ' in line)
        assert count==sum(k.startswith('RIM-COD-URL') for k in fields)
        for i in range(count+1):
            tail='-'+str(i) if 0<i<count else ''
            key,mime=('RIM-COD','application/vnd.rim.cod') if i<count else ('MIDlet-Jar','application/java-archive')
            url=urllib.parse.urljoin(jad,fields[key+'-URL'+tail])
            head=client.open(urllib.request.Request(url,method='HEAD'),timeout=4)
            assert head.headers.get_content_type()==mime and head.read()==b''
            assert int(head.headers['Content-Length'])==int(fields[key+'-Size'+tail])
            downloaded=client.open(url,timeout=4).read()
            assert downloaded==(release/fields[key+'-URL'+tail]).read_bytes()
        for path in ['secret.txt','../secret.txt','pal9900.py','PAL_DOS.zip','%2e%2e/secret.txt']:
            try:client.open(address+path,timeout=4)
            except urllib.error.HTTPError as exc:assert exc.code==404
            else:raise AssertionError(path)
        print('OK: JAD + COD + JAR, MIME, lengths, content, no local files exposed')
    finally:
        child.terminate()
        child.wait(timeout=6)
