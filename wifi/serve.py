#!/usr/bin/env python3
"""Short-lived, read-only HTTP transfer for a trusted home Wi-Fi network."""
import argparse
import ipaddress
import secrets
import shutil
import socket
import time
import zipfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

TYPES = {'.jad':'text/vnd.sun.j2me.app-descriptor', '.cod':'application/vnd.rim.cod',
         '.jar':'application/java-archive', '.zip':'application/zip'}
NETWORKS = [ipaddress.ip_network(n) for n in
            ('192.168.0.0/16', '172.16.0.0/12', '10.0.0.0/8', '127.0.0.0/8')]

def private(ip):
    return any(ipaddress.ip_address(ip) in net for net in NETWORKS)

def address():
    # UDP connect only asks the OS which local interface would be used.
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
        sock.connect(('192.0.2.1', 9))
        return sock.getsockname()[0]

def make_server(ip, root, data=None, port=0):
    if not private(ip):
        raise ValueError('Use --bind with a private IPv4 address on your home Wi-Fi.')
    jad, = root.glob('PALBerry*.jad')
    allowed = {jad.with_suffix(ext).name:jad.with_suffix(ext) for ext in ('.jad','.cod','.jar')}
    count=sum(line.startswith('RIM-COD-URL') for line in jad.read_text().splitlines())
    if not 1<=count<=25:raise ValueError("Invalid JAD")
    for i in range(1,count):
        key=jad.stem+'-'+str(i)+'.cod'
        allowed[key]=root/key
    if not all(p.is_file() and not p.is_symlink() for p in allowed.values()):
        raise ValueError('The JAD, COD and JAR must be together.')
    if data is not None:
        if not data.is_file() or not zipfile.is_zipfile(data):
            raise ValueError('Select a ZIP file or cancel for program only.')
        allowed['PAL_DOS.zip'] = data
    token = secrets.token_hex(6)
    prefix = '/' + token + '/'
    page = ('<!doctype html><html><head><meta charset=utf-8><title>PALBerry</title></head>'
            '<body style="font:20px/1.6 sans-serif"><h2>PALBerry Wi-Fi</h2>'
            '<p><a href="{0}{1}">Install {2} (JAD)</a></p>'.format(prefix, jad.name, jad.stem))
    if data is not None:
        page += ('<p><a href="'+prefix+'PAL_DOS.zip">Download PAL_DOS.zip</a></p>'
                 '<p>Save as <b>Device/PALBerry/PAL_DOS.zip</b>.</p>'
                 '<p>Files &gt; File Folders &gt; Device (internal storage). Create the PALBerry folder if needed. '
                 'Keep the ZIP intact. Do not use the SD card or Documents. Press G in PALBerry to play.</p>')
    page = (page+'</body></html>').encode()

    class Transfer(BaseHTTPRequestHandler):
        timeout = 20
        def log_message(self, *args):
            pass  # no request logs containing the transfer URL

        def do_GET(self):
            if not private(self.client_address[0]):
                return self.send_error(403)
            path = self.path.split('?',1)[0]
            if path in (prefix, prefix[:-1]):
                self.send_response(200)
                self.send_header('Content-Type','text/html; charset=utf-8')
                self.send_header('Content-Length',str(len(page)))
                self.send_header('Cache-Control','no-store')
                self.end_headers()
                if self.command == 'GET':
                    self.wfile.write(page)
                return
            key = path[len(prefix):]
            if not path.startswith(prefix) or key not in allowed:
                return self.send_error(404)
            target = allowed[key]
            with target.open('rb') as stream:
                self.send_response(200)
                self.send_header('Content-Type', TYPES[Path(key).suffix])
                self.send_header('Content-Length', str(target.stat().st_size))
                self.send_header('Cache-Control','no-store, no-transform')
                if key == 'PAL_DOS.zip':
                    self.send_header('Content-Disposition','attachment; filename="PAL_DOS.zip"')
                self.end_headers()
                if self.command == 'GET':
                    shutil.copyfileobj(stream,self.wfile)
        do_HEAD = do_GET

    http = ThreadingHTTPServer((ip, port), Transfer)
    http.timeout = 1
    return http, 'http://{}:{}{}'.format(ip, http.server_port, prefix)

if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--data',type=Path,help='Optional local game ZIP to send to your own phone')
    cli.add_argument('--bind', help='Wi-Fi interface IPv4 address')
    args = cli.parse_args()
    http,url = make_server(args.bind or address(),Path(__file__).resolve().parent,args.data)
    print('仅在可信家庭 Wi-Fi 下使用。HTTP 不加密，知道临时地址的局域网设备可下载。')
    print('程序和所选 ZIP' if args.data else '仅共享安装程序')
    print('手机浏览器打开 / Open in BlackBerry Browser\n\n    '+url+'\n',flush=True)
    print('按 Ctrl+C 关闭，15 分钟后自动结束。')
    end=time.monotonic()+900
    with http:
        try:
            while time.monotonic()<end:
                http.handle_request()
        except KeyboardInterrupt:
            pass
