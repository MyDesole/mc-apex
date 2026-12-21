const fs=require('node:fs/promises'),path=require('node:path');
const base=__dirname,root=process.argv[2];
process.env.NODE_PATH=base+'/release-0.4.3/win-unpacked/resources/app.asar/node_modules';
require('node:module').Module._initPaths();
const {Agent}=require('undici');
const dispatcher=new Agent(),original=dispatcher.dispatch.bind(dispatcher);
let blocked=0,downloads=0;
dispatcher.dispatch=(options,handler)=>{
 if(new URL(String(options.origin)).hostname!=='mc-apex.ru'){
  blocked++;queueMicrotask(()=>handler.onError(new Error('UPSTREAM_BLOCKED')));return true;
 }
 downloads++;return original(options,handler);
};
const originalFetch=global.fetch;
global.fetch=(url,options)=>{
 if(new URL(url).hostname!=='mc-apex.ru'){blocked++;throw new Error('UPSTREAM_FETCH_BLOCKED');}
 return originalFetch(url,options);
};
(async()=>{
 await fs.mkdir(root,{recursive:true});let stage='';
 try{
  const result=await require('./electron/game.cjs').installGame({
   root,settings:{performance:'fast',javaPath:''},modRoot:base+'/resources',
   update:s=>{stage=s.message;fs.appendFile(path.join(root,'probe.log'),stage+'\n').catch(()=>{});},
   runtimeOptions:{dispatcher},
  });
  await fs.writeFile(path.join(root,'result.json'),JSON.stringify({result:'FRESH_WINDOWS_INSTALL_PASS',java:result.javaPath,version:result.version.id,downloads,blocked}));
 }catch(error){
  await fs.writeFile(path.join(root,'error.txt'),stage+'\n'+error.stack+'\n'+JSON.stringify(error.cause));process.exitCode=1;
 }finally{await dispatcher.close();}
})();
