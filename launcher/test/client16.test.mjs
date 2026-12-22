import test from 'node:test'
import assert from 'node:assert/strict'
import {pose,frame} from '../shared/motion.mjs'
import {template,validateDocument} from '../shared/workshop.mjs'
import social from '../electron/social.cjs'
test('motion interpolates the loop and preserves keys through local saves',()=>{
 const d=template('hat'),p=d.parts[0]
 p.position=[0,0,0]
 p.animation.period=2
 p.animation.keys=[frame(p,0,'linear'),frame({...p,position:[8,0,0]},.5)]
 const saved=validateDocument(d).parts[0]
 assert.equal(pose(saved,.5).position[0],4)
 assert.equal(pose(saved,1.5).position[0],4)
 assert.deepEqual(pose(saved,0),pose(saved,2))
 p.animation.keys[1].t=0
 assert.throws(()=>validateDocument(d))
})
test('messenger sends image replies as multipart then forwards by message id',async()=>{
 const calls=[]
 const request=social.createSocial({cookies:{get:async()=>[{value:'csrf'}]},fetch:async(url,init)=>{
 calls.push({url,...init});return Response.json({attachment:{id:3}})}})
 await request('uploadImage',{bytes:new Uint8Array([1,2]),type:'image/png'})
 await request('send',{id:4,image:3,reply:2})
 await request('forward',{message:7,id:8})
 assert.equal(calls[0].body.get('file').type,'image/png')
 assert.equal(calls[0].headers['Content-Type'],undefined)
 assert.deepEqual(JSON.parse(calls[1].body),{body:'',attachments:[3],reply_to_id:2})
 assert.ok(calls[2].url.endsWith('/chat/messages/7/forward'))
 assert.deepEqual(JSON.parse(calls[2].body),{conversation_id:8})
 await assert.rejects(request('uploadImage',{bytes:new Uint8Array([3]),type:'image/svg+xml'}))
})
