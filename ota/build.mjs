import { existsSync, readFileSync as read, writeFileSync, mkdirSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import assert from 'node:assert/strict';
process.chdir(fileURLToPath(new URL('.', import.meta.url)));
const root = process.argv[2] || 'release';
const version = read(root+'/VERSION', 'utf8').trim();
assert.match(version, /^\d{1,3}\.\d{1,3}\.\d{1,3}$/);
const name = 'PALBerry';
const types = {jad: 'text/vnd.sun.j2me.app-descriptor', cod: 'application/vnd.rim.cod', jar: 'application/java-archive'};
const files = {}, relay = {}, bundles = {}, archives = {};
function put(path, type, buf) { files[path] = [type, Buffer.from(buf).toString('base64')]; }
function stage(module, ver, current=false) {
  const content = {}, paths = [];
  for (const [ext, type] of Object.entries(types)) {
    const path = '/' + module + '.' + ext;
    content[ext] = read(root+path);
    put(path, type, content[ext]);
    paths.push(path);
  }
  const fields = Object.fromEntries(content.jad.toString('ascii').trim().split(/\r?\n/).map(line=>line.split(': ')));
  assert.equal(fields['MIDlet-Version'], ver);
  assert.equal(fields['MIDlet-Name'], module);
  assert.equal(fields['RIM-COD-Module-Name'], module);
  for (const [key, ext] of [['RIM-COD','cod'], ['MIDlet-Jar','jar']]) {
    assert.equal(fields[key+'-URL'], module+'.'+ext);
    assert.equal(Number(fields[key+'-Size']), content[ext].length);
  }
  assert.equal(fields['RIM-COD-SHA1'].replaceAll(' ',''), createHash('sha1').update(content.cod).digest('hex'));
  const count=Object.keys(fields).filter(k=>k.startsWith('RIM-COD-URL')).length;
  assert(count>0 && count<=25);
  const parts=[];
  for(let i=0;i<count;i++){
    const suffix=i?'-'+i:'', filename=module+suffix+'.cod', p='/'+filename;
    const bytes=i?read(root+p):content.cod;
    assert.equal(fields['RIM-COD-URL'+suffix],filename);
    assert.equal(+fields['RIM-COD-Size'+suffix],bytes.length);
    assert.equal(fields['RIM-COD-SHA1'+suffix].replaceAll(' ',''),createHash('sha1').update(bytes).digest('hex'));
    if(i){put(p,types.cod,bytes);paths.push(p);}
    parts.push(p);
  }
  parts.push('/'+module+'.jad');
  if(current || count>1){
    bundles['/'+module+'.pbu']=parts;
    if(current || module==='PALBerry023'){
      const entries=parts.map(p=>{const b=Buffer.from(files[p][1],'base64');
        return b.length+' '+createHash('sha256').update(b).digest('hex');});
      put(current?'/stable.txt':'/legacy.txt','text/plain; charset=utf-8','PALBerry/1\n'+ver+'\n'+entries.join('\n')+'\n');
    }
  }
  if(current || module!=='PALBerry014'){
    const path='/phone'+(current?ver.replaceAll('.',''):module.slice(8))+'.py';
    relay[path]={module,ver,paths};
    if(current)relay['/phone.py']=relay[path];
  }
  const path = '/'+module+'-WiFi.zip';
  if(current || existsSync(root+path)) {
    const zip=read(root+path);
    // The current Wi-Fi archive stores its already-compressed JAR. Share those
    // bytes with the JAR download and phone script instead of embedding them twice.
    const pos=zip.indexOf(content.jar);
    if(pos<0)put(path,'application/zip',zip);
    else archives[path]=[zip.subarray(0,pos).toString('base64'),'/'+module+'.jar',
                         zip.subarray(pos+content.jar.length).toString('base64')];
  }
  return content;
}
const content = stage(name,version,true);
let previous = '';
for(const [module,ver] of [['PALBerry023','0.2.3'],['PALBerry022','0.2.2'],['PALBerry021','0.2.1'],['PALBerry020','0.2.0'],['PALBerry019','0.1.9'],['PALBerry018','0.1.8'],['PALBerry015','0.1.5'],['PALBerry014','0.1.4']]){
  if(module===name || !existsSync(root+'/'+module+'.jad')) continue;
  stage(module,ver);
  previous += '<a href="'+module+'.jad">旧版 '+ver+'</a>';
  if(relay['/phone'+module.slice(8)+'.py']) previous+='<a href="phone'+module.slice(8)+'.py">'+ver+' 手机中转</a>';
}
const html = read('index.html','utf8').replaceAll('@MODULE@', name)
  .replaceAll('@PREVIOUS@',previous).replaceAll('@VERSION@',version).replaceAll('@SIZE@',(bundles['/'+name+'.pbu'].slice(0,-1).reduce((sum,p)=>sum+Buffer.from(files[p][1],'base64').length,0)/1024).toFixed(1));
put('/', 'text/html; charset=utf-8', html);
put('/lanterns.png', 'image/png', read('lanterns.png'));
files['/latest.txt']=files['/stable.txt'];
files['/latest.jad'] = files['/'+name+'.jad'];
put('/latest.json', 'application/json', JSON.stringify({version, module:name, jad:name+'.jad',
  sha256:createHash('sha256').update(content.cod).digest('hex')}));
mkdirSync('dist/server',{recursive:true});
writeFileSync('dist/server/index.js', read('worker.mjs','utf8').replace('/*PAYLOAD*/ {}', ()=>JSON.stringify({files,relay,bundles,archives,template:read('phone-template.py','utf8')})));
const worker = (await import('./dist/server/index.js')).default;
const get = (path,method='GET') => worker.fetch(new Request('https://example.org'+path,{method}));
for (const [p,[type, b64]] of Object.entries(files)) {
  const r = await get(p);
  assert.equal(r.status,200);
  assert.equal(r.headers.get('content-type'),type);
  assert.equal(Buffer.from(await r.arrayBuffer()).toString('base64'), b64);
  const h = await get(p,'HEAD');
  assert.equal(+h.headers.get('content-length'),Buffer.from(b64,'base64').length);
  assert.equal(await h.text(),'');
}
for(const path of Object.keys(archives)){
  const r=await get(path);
  assert.equal(r.headers.get('content-type'),'application/zip');
  assert(Buffer.from(await r.arrayBuffer()).equals(read(root+path)));
}
for(const [path,parts] of Object.entries(bundles)){
  const result=await get(path);
  assert(Buffer.from(await result.arrayBuffer()).equals(Buffer.concat(parts.map(p=>Buffer.from(files[p][1],'base64')))));
}
for(const [path,{paths}] of Object.entries(relay)){
  const script=await (await get(path)).text();
  const data=JSON.parse(script.match(/BUNDLE = r"""(.*?)"""/)[1]);
  assert.deepEqual(Object.keys(data),paths);
  for(const p of paths)assert.deepEqual(data[p],files[p]);
}
for (const path of ['/PALBerry-source.zip','/PALBerry023-source.zip','/PALBerry022.zip','/PAL_DOS.zip','/MIDI.MKF','/PALBerryMusic.py','/1.RPG','/Report1.txt','/Data1/MAP.MKF','/phone-template.py']){
  assert.equal((await get(path)).status,404);
}
assert.equal((await get('/','POST')).status,405);
console.log('OK '+name+' OTA GET / HEAD, JAD, COD, JAR, MIME and routes');
