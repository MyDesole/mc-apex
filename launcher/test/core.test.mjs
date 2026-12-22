import test from 'node:test';
import http from 'node:http';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { mkdtemp, rm } from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
const require = createRequire(import.meta.url);
const { route, createSocial, ORIGIN } = require('../electron/social.cjs');
const { createBridge } = require('../electron/bridge.cjs');
const { validateSettings, saveSettings, readSettings } = require('../electron/settings.cjs');
const { offlineUuid, verifyJava } = require('../electron/game.cjs');
test('social calls accept only known operations and validate message and IDs', () => {
  for (const action of ['https://evil.test', '../logout', 'execute', 'logout']) assert.throws(() => route(action));
  for (const id of [-1, 0, '1/../../admin', 1.5, Infinity]) assert.throws(() => route('history', { id }));
  assert.throws(() => route('send', { id: 1, body: ' ' }));
  assert.throws(() => route('send', { id: 1, body: 'a'.repeat(2001) }));
  assert.deepEqual(route('send', { id: 12, body: ' Привет ' }), ['POST', '/api/chat/conversations/12/messages', { body: 'Привет' }]);
  assert.equal(route('history', { id: 4, before: 12 })[1], '/api/chat/conversations/4?limit=50&messages_only=1&before_id=12');
});
test('site requests keep credentials in main session and attach CSRF for mutations', async () => {
  const requests = [];
  const session = { cookies: { get: async () => [{ value: 'token%3D' }] }, fetch: async (url, options) => {
    requests.push({ url, options }); return { ok: true, json: async () => ({ message: { id: 123 } }) };
  } };
  const call = createSocial(session);
  await call('send', { id: 9, body: 'Привет' });
  assert.equal(requests.length,1);assert.equal(requests[0].url,ORIGIN+'/api/chat/conversations/9/messages');
  assert.equal(requests[0].options.headers['X-XSRF-TOKEN'], 'token=');
  assert.equal(requests[0].options.redirect, 'error');
  assert.equal(requests[0].options.headers.Origin, ORIGIN);
  assert.deepEqual(JSON.parse(requests[0].options.body), { body: 'Привет' });
});
test('expired site session returns login error, no response payload to renderer', async () => {
  const call = createSocial({ fetch: async () => ({ ok: false, status: 401, json: async () => ({ secret: 'private' }) }) });
  await assert.rejects(call('account'), /Войдите/);
});
test('bridge restricts localhost, token, browser origins and allowed actions', async t => {
  const calls = [];
  const bridge = await createBridge(async (action, args) => { calls.push(action); return { friends: [] }; }, () => ({ hud: { fps: true } }));
  t.after(() => bridge.close());
  const url = `http://127.0.0.1:${bridge.port}/rpc`;
  const request = (action, extra = {}) => fetch(url, { method: 'POST', headers: { Authorization: 'Bearer ' + bridge.token, ...extra }, body: JSON.stringify({ action }) });
  assert.equal((await fetch(url, { method: 'POST', body: '{}' })).status, 403);
  assert.equal((await request('friends', { Authorization: 'Bearer ' + '0'.repeat(64) })).status, 403);
  assert.equal((await request('friends', { Origin: 'https://evil.test' })).status, 403);
  const badHost = await new Promise(resolve => { const r = http.request(url, { method: 'POST', headers: { Host: 'evil.test', Authorization: 'Bearer ' + bridge.token } }, res => { res.resume(); resolve(res.statusCode) }); r.end('{}'); });
  assert.equal(badHost, 403);
  assert.equal((await request('friends', { Authorization: 'Bearer ' + 'é'.repeat(64) })).status, 403);
  assert.equal((await request('execute')).status, 403);
  assert.deepEqual(await (await request('friends')).json(), { friends: [] });
  assert.deepEqual(await (await request('settings')).json(), { fps: true });
  assert.deepEqual(calls, ['friends']);
});
test('bridge limits message flooding', async t => {
  const bridge = await createBridge(async () => ({ ok: true }), () => ({ hud: {} })); t.after(() => bridge.close());
  const request = () => fetch(`http://127.0.0.1:${bridge.port}/rpc`, { method: 'POST', headers: { Authorization: 'Bearer ' + bridge.token }, body: JSON.stringify({ action: 'send' }) });
  for (let i = 0; i < 15; i++) assert.equal((await request()).status, 200);
  assert.equal((await request()).status, 429);
});
test('settings persist only supported values and reject invalid launch inputs', async t => {
  const root = await mkdtemp(path.join(os.tmpdir(), 'apex-settings-')); t.after(() => rm(root, { recursive: true, force: true }));
  for (const memory of [0, -1, 20000, 1.5]) assert.throws(() => validateSettings({ memory }));
  assert.throws(() => validateSettings({ javaPath: 'java\n-command' }));
  await saveSettings(root, { memory: 4096, hud: { fps: false }, extraJVMArgs: 'evil' });
  const settings = await readSettings(root);
  assert.equal(settings.memory, 4096); assert.equal(settings.hud.fps, false); assert.equal(settings.hud.cps, true); assert.equal(settings.extraJVMArgs, undefined);
});
test('offline UUID matches Minecraft offline player naming', () => {
  assert.equal(offlineUuid('Notch'), 'b50ad385829d3141a2167e7d7539ba7f');
  assert.notEqual(offlineUuid('Notch'), offlineUuid('notch'));
});
test('game process keeps its window visible and bridge secrets out of JVM arguments', async t => {
  const { launchGame } = require('../electron/game.cjs');
  let captured;
  await launchGame({ launch:async options => { captured=options;return {pid:123}; }, root:'/tmp/apex-launch-window-test', settings:{memory:3072,fullscreen:false}, user:{minecraft_username:'ApexProbe'}, bridge:{port:12345,token:'a'.repeat(64)}, installed:{javaPath:'/test/java',version:{id:'apex-1.8.9'}} });
  assert.equal(captured.extraExecOption.windowsHide, false);
  assert.equal(captured.server, undefined);
  assert.equal(captured.extraExecOption.env.APEX_BRIDGE_PORT, '12345');
  assert.equal(captured.extraJVMArgs.some(a => a.includes('a'.repeat(64))), false);
});
test('window recovery only accepts a numeric game process', () => {
  const { windowCommand } = require('../electron/game-window.cjs');
  for (const pid of [0,-1,'1; Start-Process calc',1.1,NaN]) assert.throws(() => windowCommand(pid,true));
  const command = windowCommand(123,true);
  assert.match(command, /Find\(123, \$true\)/);
  assert.match(command, /GetWindowThreadProcessId/);
  assert.match(command, /IsWindowVisible/);
});
test('client preferences migrate old HUD settings and never expose launcher secrets', () => {
  const {clientPreferences,applyClientPreferences,validateSettings,MODULES}=require('../electron/settings.cjs');
  const old=validateSettings({javaPath:'/private/java',memory:4096,hud:{fps:false}});
  assert.equal(old.hud.fps,false);assert.equal(old.hud.ping,true);assert.equal(old.layout.fps.scale,1);assert.equal(old.hud.nameTags,false);
  const snapshot=clientPreferences(old);assert.equal(snapshot.javaPath,undefined);assert.equal(snapshot.memory,undefined);
  assert.throws(()=>applyClientPreferences(old,{javaPath:'/evil'}));
  assert.throws(()=>applyClientPreferences(old,{memory:1024}));
  const changed=applyClientPreferences(old,{hud:{zoom:false,evil:true},layout:{fps:{x:-10,y:100,scale:Infinity}},appearance:{opacity:999,accent:'url(evil)',crosshair:'code',zoomFactor:-20}});
  assert.equal(changed.javaPath,'/private/java');assert.equal(changed.memory,4096);assert.equal(changed.hud.evil,undefined);assert.equal(changed.hud.zoom,false);
  assert.deepEqual(changed.layout.fps,{x:0,y:1,scale:1});assert.equal(changed.appearance.opacity,90);assert.equal(changed.appearance.accent,'#a78bfa');assert.equal(changed.appearance.crosshair,'cross');assert.equal(changed.appearance.zoomFactor,2);
  assert.notEqual(clientPreferences(changed).revision,snapshot.revision);
});
test('game bridge synchronizes only client preferences', async t => {
  const {validateSettings,applyClientPreferences}=require('../electron/settings.cjs');let current=validateSettings({memory:4096});
  const bridge=await createBridge(async()=>{throw new Error('No website calls expected')},()=>current,async patch=>current=applyClientPreferences(current,patch));t.after(()=>bridge.close());
  const call=async(action,args)=>{const response=await fetch(`http://127.0.0.1:${bridge.port}/rpc`,{method:'POST',headers:{Authorization:'Bearer '+bridge.token},body:JSON.stringify({action,args})});return{status:response.status,data:await response.json()}};
  const before=await call('clientPreferences');assert.equal(before.status,200);assert.equal(before.data.javaPath,undefined);
  const changed=await call('updateClientPreferences',{hud:{fps:false},layout:{fps:{x:.5,y:.5,scale:1.2}}});assert.equal(changed.status,200);assert.equal(current.hud.fps,false);assert.equal(current.layout.fps.x,.5);assert.equal(current.memory,4096);
  assert.equal((await call('updateClientPreferences',{javaPath:'bad'})).status,400);
});
