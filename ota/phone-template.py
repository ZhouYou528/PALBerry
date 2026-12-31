"""PALBerry local installer. Use only on a trusted home Wi-Fi network.
This process exposes public installation files from memory, with no file
browser, uploads, shell commands, update requests or third-party libraries.
"""
import base64
from http.server import BaseHTTPRequestHandler, HTTPServer
import ipaddress
import json
import socket
import sys
import time

MODULE = '@MODULE@'
VERSION = '@VERSION@'
NETWORKS = [ipaddress.ip_network(n) for n in (
    '192.168.0.0/16', '10.0.0.0/8', '172.16.0.0/12', '127.0.0.0/8')]

def local(ip):
    return any(ipaddress.IPv4Address(ip) in net for net in NETWORKS)

def wifi_ip():
    # Prefer Wi-Fi on iOS even when a separate VPN owns the default route.
    if sys.platform in ('darwin', 'ios'):
        try:
            import fcntl
            with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
                # Darwin SIOCGIFADDR, struct ifreq for en0.
                addr = fcntl.ioctl(sock, 0xc0206921, b'en0'.ljust(32, b'\0'))
                ip = socket.inet_ntoa(addr[20:24])
                if local(ip):
                    return ip
        except (OSError, ImportError, AttributeError, OverflowError, ValueError):
            pass
    # Ask the OS for the preferred interface. No UDP data is sent.
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
        sock.connect(('192.0.2.1',9))
        return sock.getsockname()[0]

PAGE = ("""<!doctype html><html><head><meta charset="utf-8">
<title>PALBerry</title><meta name="viewport" content="width=device-width"></head>
<body style="margin:7%;font:20px/1.5 sans-serif;color:white;background:#111c30">
<h2>PALBerry &nbsp; v{version}</h2>
<a style="display:block;background:#ffdf9e;color:#151f32;padding:16px;text-align:center;font-weight:bold" href="/{name}.jad">Install {name}</a>
<p>Already imported? Press G in {name}.</p>
<p>Keep the other phone awake until installation finishes.</p></body></html>"""
        .format(version=VERSION,name=MODULE)).encode('ascii')

class Handler(BaseHTTPRequestHandler):
    timeout = 5
    def log_message(self,*args):
        pass

    def do_GET(self):
        if not local(self.client_address[0]):
            return self.send_error(403)
        path = self.path.split('?',1)[0]
        if path not in FILES:
            return self.send_error(404)
        mime, data = FILES[path]
        self.send_response(200)
        self.send_header('Content-Type',mime)
        self.send_header('Content-Length',str(len(data)))
        self.send_header('Cache-Control','no-store, no-transform')
        self.end_headers()
        if self.command == 'GET':
            self.wfile.write(data)
            if path.endswith('.cod'):
                print('Sent ' + path[1:] + '. Keep this window open until finished.',flush=True)

    do_HEAD = do_GET

def run():
    ip = sys.argv[1] if len(sys.argv)>1 else wifi_ip()
    if not local(ip):
        raise ValueError('Select your private Wi-Fi IPv4 address.')
    try:
        server = HTTPServer((ip,9900),Handler)
    except OSError:
        server = HTTPServer((ip,0),Handler)
    with server:
        server.timeout = 1
        print('PALBerry '+VERSION+'  |  Private Wi-Fi only',flush=True)
        print('BlackBerry browser:  http://'+ip+':'+str(server.server_port)+'/',flush=True)
        print('Keep this app open. Stops after 10 min or Ctrl+C.',flush=True)
        until = time.monotonic()+600
        while time.monotonic()<until:
            server.handle_request()

# Build-time public JAD, COD and JAR, encoded as data only.
BUNDLE = r"""@BUNDLE@"""
FILES = {url:(kind,base64.b64decode(data,validate=True))
         for url,(kind,data) in json.loads(BUNDLE).items()}
FILES['/'] = ('text/html; charset=utf-8', PAGE)
if __name__ == '__main__':
    try:
        run()
    except KeyboardInterrupt:
        print('Stopped.')
    except (ValueError, OSError) as err:
        print('Cannot start:',err)
        print('Check Wi-Fi and local network access. Retry with your Wi-Fi IPv4 address:')
        print('python3 '+sys.argv[0]+' YOUR_WIFI_IP')
