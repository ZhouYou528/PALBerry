import { readFileSync as read, writeFileSync, mkdirSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import assert from 'node:assert/strict';
process.chdir(fileURLToPath(new URL('.', import.meta.url)));
const root = process.argv[2] || 'release';
const version = read(root+'/VERSION', 'utf8').trim();
assert.match(version, /^\d{1,3}\.\d{1,3}\.\d{1,3}$/);
const name = 'PALBerry' + version.split('.').join(version.length === 5 ? '' : 'x');
const types = {jad: 'text/vnd.sun.j2me.app-descriptor', cod: 'application/vnd.rim.cod', jar: 'application/java-archive'};
const files = {};
function put(path, type, buf) { files[path] = [type, Buffer.from(buf).toString('base64')]; }
const content = {};
for (const [ext, type] of Object.entries(types)) {
  const path = '/' + name + '.' + ext;
  content[ext] = read(root+path);
  put(path, type, content[ext]);
}
const fields = Object.fromEntries(content.jad.toString('ascii').trim().split(/\r?\n/).map(line=>line.split(': ')));
assert.equal(fields['MIDlet-Version'], version);
assert.equal(fields['MIDlet-Name'], name);
assert.equal(fields['RIM-COD-Module-Name'], name);
for (const [key, ext] of [['RIM-COD','cod'], ['MIDlet-Jar','jar']]) {
  assert.equal(fields[key+'-URL'], name+'.'+ext);
  assert.equal(Number(fields[key+'-Size']), content[ext].length);
}
assert.equal(fields['RIM-COD-SHA1'].replaceAll(' ',''), createHash('sha1').update(content.cod).digest('hex'));
const html = read('index.html','utf8').replaceAll('@MODULE@', name)
  .replaceAll('@VERSION@',version).replaceAll('@SIZE@',(content.cod.length/1024).toFixed(1));
put('/', 'text/html; charset=utf-8', html);
put('/lanterns.png', 'image/png', read('lanterns.png'));
files['/latest.jad'] = files['/'+name+'.jad'];
put('/latest.json', 'application/json', JSON.stringify({version, module:name, jad:name+'.jad',
  sha256:createHash('sha256').update(content.cod).digest('hex')}));
mkdirSync('dist/server',{recursive:true});
writeFileSync('dist/server/index.js', read('worker.mjs','utf8').replace('/*PAYLOAD*/ {}', JSON.stringify(files)));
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
assert.equal((await get('/PAL_DOS.zip')).status,404);
assert.equal((await get('/','POST')).status,405);
console.log('OK '+name+' OTA GET / HEAD, JAD, COD, JAR, MIME and routes');
