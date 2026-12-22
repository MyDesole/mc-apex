import {test} from 'node:test'
import assert from 'node:assert/strict'
import {mkdtemp,rm} from 'node:fs/promises'
import {tmpdir} from 'node:os'
import {join} from 'node:path'
import {createRequire} from 'node:module'
import {template,validateDocument} from '../shared/workshop.mjs'
const require=createRequire(import.meta.url),{createWorkshop}=require('../electron/workshop.cjs')
test('all category templates validate; unsafe and oversized models are rejected',()=>{for(const category of ['hat','wings','cape','aura'])assert.equal(validateDocument(template(category)).category,category);const doc=template('hat');doc.parts[0].position[0]=NaN;assert.throws(()=>validateDocument(doc));doc.parts[0].position[0]=0;doc.parts[0].size[0]=-1;assert.throws(()=>validateDocument(doc));doc.parts[0].size[0]=3;doc.parts.push({...doc.parts[0]});assert.throws(()=>validateDocument(doc))})
test('shared editor store isolates accounts, rejects stale saves and preserves cloud revision',async()=>{
 const root=await mkdtemp(join(tmpdir(),'apex-workshop-test-'));let owner=1,cloud=new Map();const social=async(action,args)=>{if(action==='account')return {user:{id:owner}};if(action==='workshopSave'){assert.equal(args.ownerId,owner);const project={...args,revision:args.revision+1};cloud.set(args.id,project);return {project}};if(action==='workshop')return{projects:[...cloud.values()]};if(action==='workshopOpen')return{project:cloud.get(args.id)};if(action==='workshopSubmit')return{id:args.id}}
 const w=createWorkshop({root,social,dialog:{},getWindow:()=>null});try{const {project:p}=await w.call('create',{category:'wings'});const args={id:p.id,title:'Крылья',document:p.document,localRevision:1};const results=await Promise.allSettled([w.call('save',args),w.call('save',args)]);assert.equal(results.filter(r=>r.status==='fulfilled').length,1);const synced=await w.call('sync',{id:p.id});assert.equal(synced.project.revision,1);assert.equal(synced.project.localRevision,2);owner=2;assert.equal((await w.call('list')).projects.length,0);await assert.rejects(w.call('save',args));owner=1;assert.equal((await w.call('list')).projects.length,1);assert.equal((await w.call('submit',{id:p.id})).id,p.id)}finally{await rm(root,{recursive:true,force:true})}
})
test('game bridge blocks workshop edits',async t=>{
 const {createBridge}=require('../electron/bridge.cjs');let calls=0;
 const bridge=await createBridge(async()=>{calls++;return{ok:true}},()=>({}));t.after(()=>bridge.close());
 const send=(action,size,headers={})=>fetch(`http://127.0.0.1:${bridge.port}/rpc`,{method:'POST',headers:{Authorization:'Bearer '+bridge.token,...headers},body:JSON.stringify({action,args:{data:'a'.repeat(size)}})});
 assert.equal((await send('workshop',10)).status,403);
 assert.equal((await send('friends',20000)).status,413);
 assert.equal((await send('workshop',500000)).status,413);
 assert.equal((await send('workshop',20000,{Origin:'https://evil.test'})).status,403);
 assert.equal(calls,0);
})
test('switching APEX accounts during a save cannot write into the previous owner folder',async()=>{
 const root=await mkdtemp(join(tmpdir(),'apex-workshop-owner-'));let owner=1,switchOnWrite=false,reads=0;
 const w=createWorkshop({root,social:async()=>{reads++;if(switchOnWrite&&reads%2===0)owner=2;return{user:{id:owner}}},dialog:{},getWindow:()=>null});
 try{const {project:p}=await w.call('create',{category:'hat'});reads=0;switchOnWrite=true;await assert.rejects(w.call('save',{id:p.id,title:'Wrong owner',document:p.document,localRevision:1}),/Аккаунт APEX изменился/);switchOnWrite=false;owner=1;assert.equal((await w.call('open',{id:p.id})).project.title,'Новая работа')}finally{await rm(root,{recursive:true,force:true})}
})
test('PNG/GIF surfaces validate and preserve frames while rejecting bad pixels and dangling textures',()=>{
 const doc=template('hat');doc.textures=[{id:'sample',name:'sample.gif',width:1,height:1,frames:[{duration:100,pixels:Buffer.from([255,0,0,255]).toString('base64')},{duration:200,pixels:Buffer.from([0,255,0,255]).toString('base64')}]}];doc.parts[0].surface={texture:'sample',mode:'face',offset:[0,0],repeat:[1,1],speed:1};assert.equal(validateDocument(doc).textures[0].frames.length,2);doc.textures[0].frames[0].pixels='AAAA';assert.throws(()=>validateDocument(doc));doc.textures[0].frames[0].pixels='/wAA/w==';doc.parts[0].surface.texture='missing';assert.throws(()=>validateDocument(doc));
})
test('axis movement accounts for projection, snapping and category framing',async()=>{
 const {axisDelta,snapValue,moveInView,cameraFor,frameIndex}=await import('../src/workshopTools.js');assert.equal(axisDelta(0,20,[0,2]),10);assert.equal(axisDelta(20,0,[0,0]),0);assert.equal(snapValue(.36,.25),.25);assert.equal(snapValue(.4,.25),.5);const delta=moveInView(10,0,Math.PI/2,0);assert.ok(Math.abs(delta[0])<1e-8);assert.equal(delta[2],10);assert.ok(cameraFor('hat').span<cameraFor('wings').span);const texture={frames:[{duration:100},{duration:200}]};assert.equal(frameIndex(texture,.15),1);assert.equal(frameIndex(texture,.35),0)
})
test('submit compares semantic cloud content, saves new local edits and never overwrites a newer cloud revision',async()=>{
 const root=await mkdtemp(join(tmpdir(),'apex-workshop-submit-'));let remote,saves=0,submitted;
 const reorder=v=>Array.isArray(v)?v.map(reorder):v&&typeof v==='object'?Object.fromEntries(Object.entries(v).reverse().map(([k,x])=>[k,reorder(x)])):v;
 const w=createWorkshop({root,dialog:{},getWindow:()=>null,social:async(action,args)=>{
  if(action==='account')return{user:{id:1}};
  if(action==='workshopOpen'){if(!remote)throw Object.assign(Error('Missing'),{status:404});return{project:structuredClone(remote)}};
  if(action==='workshopSave'){saves++;remote={...args,revision:args.revision+1,document:reorder(args.document)};return{project:structuredClone(remote)}};
  if(action==='workshopSubmit'){submitted=args.revision;return{id:args.id}};
 }});
 try{
  const {project:p}=await w.call('create',{category:'cape'});
  await assert.rejects(w.call('submit',{id:p.id}),/Введите название работы/);assert.equal(saves,0);
  await w.call('save',{...p,title:'First cape'});await w.call('sync',{id:p.id});
  await w.call('submit',{id:p.id});assert.equal(saves,1);assert.equal(submitted,1);
  let local=(await w.call('open',{id:p.id})).project;local.document.parts[0].color='#ff0000';await w.call('save',{...local,title:'Changed'});
  await w.call('submit',{id:p.id});assert.equal(saves,2);assert.equal(submitted,2);assert.equal(remote.document.parts[0].color,'#ff0000');
  local=(await w.call('open',{id:p.id})).project;remote.revision++;remote.title='Another editor';local.document.parts[0].color='#00ff00';await w.call('save',local);
  await assert.rejects(w.call('submit',{id:p.id}),/Облачный проект изменён/);assert.equal(saves,2);assert.equal(remote.title,'Another editor');
 }finally{await rm(root,{recursive:true,force:true})}
});
