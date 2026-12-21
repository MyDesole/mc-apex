const {spawn}=require('node:child_process'), {once}=require('node:events'), fs=require('node:fs'),net=require('node:net')
const mf=require(process.env.MINEFLAYER_PATH || 'mineflayer')
const java=spawn(process.env.PROBE_JAVA,['-Xms256m','-Xmx850m','-jar','server.jar','nogui'],{cwd:process.env.PROBE_SERVER})
const file=fs.createWriteStream(process.env.PROBE_SERVER+'/network.log');let log=''
for(const fd of[java.stdout,java.stderr])fd.on('data',d=>{log+=d;file.write(d)})
const sleep=ms=>new Promise(r=>setTimeout(r,ms)),cmd=s=>java.stdin.write(s+'\n')
async function wait(f,label,ms=12000){let start=Date.now();while(!f()){if(java.exitCode!==null||Date.now()-start>ms)throw Error(label+' '+log.slice(-1800));await sleep(50)}}
async function relay(port,rtt){
 const sockets=new Set(),timers=new Set()
 const server=net.createServer(client=>{
  const upstream=net.connect(25666,'127.0.0.1');sockets.add(client);sockets.add(upstream)
  for(const [a,b] of [[client,upstream],[upstream,client]]){
   a.on('data',data=>{let t=setTimeout(()=>{timers.delete(t);if(!b.destroyed)b.write(data)},rtt/2);timers.add(t)})
   a.on('error',()=>b.destroy());a.on('close',()=>b.destroy())
  }
 })
 await new Promise(resolve=>server.listen(port,'127.0.0.1',resolve))
 return ()=>{for(const t of timers)clearTimeout(t);for(const s of sockets)s.destroy();server.close()}
}
async function join(name,port){const bot=mf.createBot({host:'127.0.0.1',port,version:'1.8.9',username:name,auth:'offline'});bot.on('error',()=>{});await once(bot,'spawn');bot.physicsEnabled=false;return bot}
;(async()=>{try{
 await wait(()=>log.includes('Done ('),'startup',60000)
 for(const aPing of[20,60,150])for(const vPing of[20,60,150]){
  const closeA=await relay(25667,aPing),closeV=await relay(25668,vPing)
  let a,v
  try{
   a=await join('NetAttacker',25667);v=await join('NetTarget',25668)
   for(const scene of['clear','wall']){
    const start=log.length;cmd('netprobe '+aPing+' '+vPing+' '+scene)
    await wait(()=>log.slice(start).includes('NETWORK_READY'),'setup')
    await sleep(700)
    await sleep(1200)
    await sleep(800)
    const begin=Date.now();let lastHit=0
    const origin=v.entity.position.clone()
    while(Date.now()-begin<2000){
     const t=(Date.now()-begin)/1000
     const z=origin.z+t*3.0,x=origin.x
     v.entity.position.set(x,65,z)
     v.entity.onGround=true
     v._client.write('position_look',{x,y:65,z,yaw:0,pitch:0,onGround:true})
     const target=Object.values(a.entities).find(e=>e.username==='NetTarget')
     if(target){
      a.entity.position.set(target.position.x,65,z-2.45)
      a.entity.onGround=true
      a._client.write('position_look',{x:target.position.x,y:65,z:z-2.45,yaw:0,pitch:0,onGround:true})
      if(Date.now()-lastHit>=650){a._client.write('use_entity',{target:target.id,mouse:1});lastHit=Date.now()}
     }
     await sleep(50)
    }
    await sleep(600)
    const count=(log.slice(start).match(/NETWORK_DAMAGE NetAttacker /g)||[]).length
    if(count<2)throw Error('Insufficient chase hits '+aPing+'/'+vPing+' '+scene+' '+count)
    console.log('CHASE_PASS',aPing,vPing,scene,'damage events',count)
   }
  }finally{if(a)a.quit();if(v)v.quit();await sleep(250);closeA();closeV()}
 }
 if (/moved too quickly|moved wrongly|Can't keep up/.test(log)) throw Error('Movement or tick warnings during network probe')
}finally{cmd('stop');await Promise.race([once(java,'exit'),sleep(6000)]);if(java.exitCode===null)java.kill('SIGTERM')}})().catch(e=>{console.error(e.message);process.exitCode=1})
