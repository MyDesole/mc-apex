const {t:__t}=require('./i18n.cjs');
const fs=require('node:fs/promises'),path=require('node:path'),os=require('node:os'),{randomUUID}=require('node:crypto');
function scrub(input){return String(input)
 .replace(/((?:cookie|set-cookie|authorization)["']?\s*[:=]\s*)[^\r\n]+/gi,__t("$1[скрыто]"))
 .replace(/Bearer\s+[^\s"',;]+/gi,__t("Bearer [скрыто]"))
 .replace(/((?:access[_-]?token|refresh[_-]?token|client[_-]?token|id[_-]?token|password|passwd|authorization|cookie|set-cookie|xsrf[-_]?token|apex_bridge_token|\btoken|client_secret|api[_-]?key|secret)["']?\s*[:=]\s*["']?)[^\r\n"',;]+/gi,__t("$1[скрыто]"))
 .replace(/(--(?:accessToken|clientToken|password)\s+)[^\s]+/gi,__t("$1[скрыто]"))
 .replace(/eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+/g,__t("[JWT скрыт]"))
 .replace(/^[^\n]*\[CHAT\][^\n]*$/gm,__t("[Игровое сообщение скрыто]"))
 .replace(/[A-Z]:[\\/]+Users[\\/]+[^\\/\s"']+/gi,__t("C:/Users/[пользователь]"))
 .replace(/\/home\/[^/\s"']+/g,__t("/home/[пользователь]"))
 .replace(/[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/gi,__t("[email скрыт]"));}
async function tail(file,limit){try{const stat=await fs.lstat(file);if(!stat.isFile()||stat.isSymbolicLink())return '';const handle=await fs.open(file,'r');try{const length=Math.min(limit,stat.size),bytes=Buffer.alloc(length);await handle.read(bytes,0,length,stat.size-length);return bytes.toString('utf8')}finally{await handle.close()}}catch{return ''}}
function createDiagnostics({root,version,getSettings,getState,social}){
 let queue=Promise.resolve(),pending=null,retry=null,recent=[];
 const log=path.join(root,'launcher.log');
 function record(type,error){const now=Date.now();recent=recent.filter(t=>now-t<10000);if(recent.length>=20)return;recent.push(now);const entry=JSON.stringify({time:new Date().toISOString(),type:String(type).slice(0,100),error:scrub(error?.stack||error).slice(0,8000)})+'\n';queue=queue.then(async()=>{await fs.mkdir(root,{recursive:true});if((await fs.stat(log).catch(()=>({size:0}))).size>256000){await fs.rename(log,log+'.previous').catch(()=>{});}await fs.appendFile(log,entry,{mode:0o600})}).catch(()=>{});}
 async function collect(error){await queue;const settings=getSettings(),state=getState(),files=[];
 for(const [name,limit]of [['launcher.log',40000],['game.log',90000],['install-error.json',8000]]){const value=await tail(path.join(root,name),limit);if(value)files.push('--- '+name+' ---\n'+value)}
 const crashRoot=path.join(root,'minecraft','crash-reports');try{const filesWithDates=await Promise.all((await fs.readdir(crashRoot)).filter(n=>/^crash-[\w.-]+\.txt$/.test(n)).sort().slice(-100).map(async name=>({name,mtime:(await fs.lstat(path.join(crashRoot,name))).mtimeMs})));const latest=filesWithDates.sort((a,b)=>b.mtime-a.mtime)[0];if(latest)files.push(__t("--- Последний crash-report ---\n")+await tail(path.join(crashRoot,latest.name),35000))}catch{}
 const metadata={version,time:new Date().toISOString(),platform:process.platform,arch:process.arch,osRelease:os.release(),cpu:os.cpus()[0]?.model,ramMB:Math.round(os.totalmem()/1048576),phase:state.phase,message:state.message,memoryMB:settings.memory,optifine:settings.optifine,performanceMode:settings.performanceMode,modules:settings.hud,error:String(error||'').slice(0,5000)};
 const text=scrub('APEX DIAGNOSTIC REPORT\n'+JSON.stringify(metadata,null,2)+'\n\n'+files.join('\n\n'));return Buffer.from(text).subarray(0,180000).toString('utf8');}
 async function send(error){let account;try{account=await social('account')}catch(e){const directory=path.join(root,'diagnostics');await fs.mkdir(directory,{recursive:true});await fs.writeFile(path.join(directory,'offline-latest.txt'),await collect(error),{mode:0o600});throw Error(__t("Не удалось связаться с APEX. Лог сохранён на компьютере; повторите отправку позже."))}const {user}=account;if(!Number.isSafeInteger(user?.id))throw Error(__t("Войдите в APEX, чтобы отправить лог"));if(!retry||retry.owner!==user.id||Date.now()-retry.time>300000){const report_id=randomUUID(),report=await collect(error);const directory=path.join(root,'diagnostics');await fs.mkdir(directory,{recursive:true});await fs.writeFile(path.join(directory,report_id+'.txt'),report,{mode:0o600});const names=(await fs.readdir(directory)).filter(n=>/^[a-f0-9-]{36}\.txt$/.test(n));if(names.length>10){const old=await Promise.all(names.map(async name=>({name,mtime:(await fs.stat(path.join(directory,name))).mtimeMs})));for(const item of old.sort((a,b)=>b.mtime-a.mtime).slice(10))await fs.unlink(path.join(directory,item.name));}retry={owner:user.id,time:Date.now(),report_id,report};}
 const result=await social('diagnosticSend',{report_id:retry.report_id,report:retry.report,launcher_version:version,expected_user_id:retry.owner});retry=null;return result;}
 return {record,collect,recordFatal(error){try{const sync=require('node:fs');sync.mkdirSync(root,{recursive:true});if(sync.existsSync(log)&&sync.statSync(log).size>256000)sync.renameSync(log,log+'.previous');sync.appendFileSync(log,JSON.stringify({time:new Date().toISOString(),type:'fatal',error:scrub(error?.stack||error).slice(0,8000)})+'\n',{mode:0o600})}catch{}},send(error){if(!pending)pending=send(error).finally(()=>pending=null);return pending}};
}
module.exports={scrub,tail,createDiagnostics};
