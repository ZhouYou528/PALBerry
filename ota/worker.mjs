// The build inserts a closed list of assets. No external responses or file paths.
const {files,relay,bundles,archives,template} = /*PAYLOAD*/ {};
function unpack(b64){
  const raw=atob(b64), bytes=new Uint8Array(raw.length);
  for(let i=0;i<raw.length;i++)bytes[i]=raw.charCodeAt(i);
  return bytes;
}
export default {
  async fetch(request) {
    let key = new URL(request.url).pathname;
    // Clients through 0.2.3 can install only version-suffixed modules.
    if(key==='/latest.txt' && files['/legacy.txt'] && /^PALBerry\/0\.2\.[0-3]$/.test(request.headers.get('User-Agent') || ''))key='/legacy.txt';
    if (!['GET', 'HEAD'].includes(request.method))
      return new Response(null, { status: 405, headers: { Allow: 'GET, HEAD' } });
    const item = files[key === '/index.html' ? '/' : key];
    let type,bytes;
    if(item){type=item[0];bytes=unpack(item[1]);}
    else if(relay[key]){
      const {module,ver,paths}=relay[key];
      const payload={};
      for(const p of paths)payload[p]=files[p];
      const script=template.replaceAll('@MODULE@',module).replaceAll('@VERSION@',ver)
          .replace('@BUNDLE@',()=>JSON.stringify(payload));
      bytes=new TextEncoder().encode(script);type='text/plain; charset=utf-8';
    }else if(bundles[key] || archives[key]){
      const zip=archives[key];
      const parts=zip?[unpack(zip[0]),unpack(files[zip[1]][1]),unpack(zip[2])]:
          bundles[key].map(p=>unpack(files[p][1]));
      bytes=new Uint8Array(parts.reduce((n,b)=>n+b.length,0));
      let pos=0;
      for(const b of parts){bytes.set(b,pos);pos+=b.length;}
      type=zip?'application/zip':'application/octet-stream';
    }else return new Response(null,{status:404});
    return new Response(request.method === 'HEAD' ? null : bytes, {
      headers: {
        'Content-Type': type,
        'Content-Length': String(bytes.length),
        'Cache-Control': 'no-store, no-transform',
        'X-Content-Type-Options': 'nosniff',
        'Referrer-Policy': 'no-referrer'
      }
    });
  }
};
