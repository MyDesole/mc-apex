const {t:__t}=require('./i18n.cjs');
const fs=require('node:fs/promises'),path=require('node:path');
const lib=require('./client-library.cjs');
const {clientPreferences,applyClientPreferences}=require('./settings.cjs');
function createClientRuntime({root,social,web,getSettings,changeSettings,shell,clipboard,nativeImage,media,record,emit,isRunning,diagnostics}){
 const autoClips=new Set();const gameRoot=path.join(root,'minecraft');let generation=0;let commands=[],sequence=0,report=null,lastMode='',cachedAt=0,cached={},refreshing=null;
 const queue=(type,value)=>{commands.push({id:++sequence,type,...value});commands=commands.slice(-40);};
 async function activePacks(){try{const options=await fs.readFile(path.join(gameRoot,'options.txt'),'utf8');return JSON.parse(options.split(/\r?\n/).find(l=>l.startsWith('resourcePacks:'))?.slice(14)||'[]')}catch{return []}}
 async function applyPacks(names){if(!Array.isArray(names)||names.length>10||names.some(n=>typeof n!=='string'))throw new Error(__t("Некорректные ресурспаки"));const available=(await lib.library(gameRoot,'packs')).map(p=>p.name);if(names.some(n=>!available.includes(n)))throw new Error(__t("Ресурспак не найден на этом компьютере"));let text='';try{text=await fs.readFile(path.join(gameRoot,'options.txt'),'utf8')}catch{}const line='resourcePacks:'+JSON.stringify(names);text=/^resourcePacks:.*$/m.test(text)?text.replace(/^resourcePacks:.*$/m,line):text+'\n'+line+'\n';await fs.mkdir(gameRoot,{recursive:true});await fs.writeFile(path.join(gameRoot,'options.txt'),text);queue('packs',{names});}
 async function profile(id){const result=await lib.applyProfile(root,id,getSettings());await changeSettings(()=>result.settings);const installed=(await lib.library(gameRoot,'packs')).map(p=>p.name);await applyPacks(result.packs.filter(n=>installed.includes(n)));return {applied:id};}
 async function postImage(name,conversation){
  const file=await lib.screenshot(gameRoot,name),limit=(conversation?12:20)*1024*1024;if((await fs.stat(file)).size>limit)throw new Error(__t("Вложение больше ")+(conversation?12:20)+__t(" МБ"));
  await web.fetch('https://mc-apex.ru/sanctum/csrf-cookie',{credentials:'include',redirect:'error'});const cookies=await web.cookies.get({url:'https://mc-apex.ru',name:'XSRF-TOKEN'});if(!cookies[0])throw new Error(__t("Войдите в APEX"));
  const headers={Accept:'application/json','X-XSRF-TOKEN':decodeURIComponent(cookies[0].value),'X-Requested-With':'XMLHttpRequest',Origin:'https://mc-apex.ru',Referer:'https://mc-apex.ru/'};
  async function post(route,body,json=false){const response=await web.fetch('https://mc-apex.ru'+route,{method:'POST',credentials:'include',redirect:'error',headers:{...headers,...(json?{'Content-Type':'application/json'}:{})},body:json?JSON.stringify(body):body,signal:AbortSignal.timeout(60000)});const result=await response.json();if(!response.ok)throw new Error(result.message||__t("Не удалось отправить изображение"));return result;}
  const form=new FormData();form.append(conversation?'file':'attachment',new Blob([await fs.readFile(file)],{type:'image/png'}),name);
  if(conversation){const upload=await post('/api/chat/attachments',form);if(!Number.isSafeInteger(upload.attachment?.id))throw new Error(__t("Сайт не вернул загруженное вложение"));await post('/api/chat/conversations/'+conversation+'/messages',{attachments:[upload.attachment.id]},true);}
  else await post('/api/feed/posts',form);
  return {sent:true};
 }
 async function tool(action,args={}){if(['musicStatus','musicControl','musicSelect','musicOpen'].includes(action))return media.call(action,args);switch(action){
 case 'sendDiagnostics':if(!diagnostics)throw Error(__t("Диагностика недоступна"));return diagnostics.send(__t("Отчёт из Minecraft"));
 case 'invite':{if(!isRunning())throw new Error(__t("Войдите на сервер через клиент, чтобы отправить игровое приглашение"));const data=await social('invite',args);queue('invite',{nickname:data.target,kind:args.kind});return data;}
 case 'invites':return social('invites');
 case 'matches':return social('matches');
 case 'acceptInvite':{if(!isRunning())throw new Error(__t("Сначала войдите на сервер"));const data=await social('acceptInvite',args);queue('acceptInvite',{nickname:data.nickname,kind:data.kind});return data;}
 case 'openLibrary':emit({openClientLibrary:Date.now(),clientToolTab:args.tab==='clips'?'clips':'profiles'});return {opened:true};
 case 'profiles':return lib.loadProfiles(root);
 case 'saveProfile':return lib.saveProfile(root,args.id,getSettings(),await activePacks());
 case 'applyProfile':return profile(args.id);
 case 'packs':{let favorites=[];try{favorites=JSON.parse(await fs.readFile(path.join(root,'pack-favorites.json'),'utf8'))}catch{}return {rows:await lib.library(gameRoot,'packs'),active:await activePacks(),favorites};}
 case 'applyPacks':await applyPacks(args.names);return {applied:true};
 case 'favoritePacks':if(!Array.isArray(args.names)||args.names.length>500||args.names.some(n=>typeof n!=='string'||n.length>150))throw new Error(__t("Некорректное избранное"));await fs.writeFile(path.join(root,'pack-favorites.json'),JSON.stringify(args.names));return {saved:true};
 case 'importPacks':return require('./resourcepacks.cjs').syncResourcepacks(gameRoot);
 case 'screenshots':return lib.library(gameRoot,'screenshots');
 case 'clips':return lib.library(gameRoot,'clips');
 case 'thumbnail':{let image;try{image=args.kind==='packs'?await lib.packIcon(gameRoot,args.name):await fs.readFile(await lib.screenshot(gameRoot,args.name));}catch(error){if(error.code==='ENOENT')return null;throw error}if(!image)return null;const decoded=nativeImage.createFromBuffer(image);if(decoded.isEmpty())return null;return decoded.resize({width:400}).toDataURL();}
 case 'preview':return 'data:image/png;base64,'+(await fs.readFile(await lib.screenshot(gameRoot,args.name))).toString('base64');
 case 'copyScreenshot':clipboard.writeImage(nativeImage.createFromPath(await lib.screenshot(gameRoot,args.name)));return {copied:true};
 case 'cropScreenshot':{const image=nativeImage.createFromPath(await lib.screenshot(gameRoot,args.name)),size=image.getSize(),rect=args.rect;if(!rect||['x','y','width','height'].some(k=>!Number.isSafeInteger(rect[k]))||rect.x<0||rect.y<0||rect.width<1||rect.height<1||rect.x+rect.width>size.width||rect.y+rect.height>size.height)throw new Error(__t("Область обрезки за пределами изображения"));const name='crop-'+Date.now()+'.png';await fs.writeFile(path.join(gameRoot,'screenshots',name),image.crop(rect).toPNG(),{flag:'wx'});return {saved:name};}
 case 'deleteScreenshot':await fs.unlink(await lib.screenshot(gameRoot,args.name));return {deleted:true};
 case 'shareScreenshot':return postImage(args.name);
 case 'sendScreenshot':{const friend=Number(args.userId),data=await social('direct',{userId:friend});return postImage(args.name,data.conversation.id);}
 case 'cloudSave':{const {revision,...preferences}=clientPreferences(getSettings());preferences.profiles=await lib.loadProfiles(root);return social('cloudSave',{preferences});}
 case 'cloudLoad':{const data=await social('cloudPreferences');if(!data.preferences)throw new Error(__t("В аккаунте пока нет настроек"));const {profiles,...prefs}=data.preferences;const previous=await fs.readFile(path.join(root,'settings.json')).catch(()=>null);if(previous)await fs.writeFile(path.join(root,'settings.before-cloud.json'),previous,{mode:0o600});await changeSettings(current=>applyClientPreferences(current,prefs));for(const id of ['duels','bedwars','gemrush'])if(profiles?.[id]){const {packs,...p}=profiles[id];await lib.saveProfile(root,id,applyClientPreferences(getSettings(),p),Array.isArray(packs)?packs:[])}return {restored:true};}
 case 'openClips':await fs.mkdir(path.join(gameRoot,'clips'),{recursive:true});return shell.openPath(path.join(gameRoot,'clips'));
 case 'openClip':if(!/\.webm$/i.test(args.name))throw new Error(__t("Некорректный клип"));return shell.openPath(await lib.contained(path.join(gameRoot,'clips'),args.name));
 case 'recordStatus':return record('status');
 case 'recordSources':return record('sources');
 case 'recordStart':return record('start',args);
 case 'recordStop':return record('stop');
 case 'saveClip':return record('save');
 default:throw new Error(__t("Недоступная операция"));}}
 async function rpc(action,args={}){if(action==='autoClip'){if(typeof args.id!=='string'||!/[a-zA-Z0-9]/.test(args.id)||!/^[-a-zA-Z0-9:_]{1,100}$/.test(args.id))throw Error('Invalid match identifier');if(autoClips.has(args.id))return {saved:false};autoClips.add(args.id);while(autoClips.size>128)autoClips.delete(autoClips.values().next().value);if(!getSettings().hud.autoClips)return {saved:false};const status=await record('status');if(!status.active||status.seconds<3)return {saved:false};return record('save');}if(['musicStatus','musicControl','musicSelect','musicOpen'].includes(action))return media.call(action,args);if(action==='clientTool'){if(!['profiles','saveProfile','applyProfile','openLibrary','sendDiagnostics'].includes(args.action))throw new Error(__t("Недоступная операция"));return tool(args.action,args.args)}if(action==='clientEvents'){
  const after=args.after??0;if(!Number.isSafeInteger(after)||after<0)throw new Error(__t("Некорректный курсор"));
  if(Date.now()-cachedAt>10000&&!refreshing){cachedAt=Date.now();const requested=generation;refreshing=Promise.allSettled([social('invites'),social('matches')]).then(([invites,matches])=>{if(requested!==generation)return;cached={invites:invites.status==='fulfilled'?invites.value.invites:[],matches:matches.status==='fulfilled'?matches.value.matches:[]}}).finally(()=>refreshing=null);}
  return {...cached,commands:commands.filter(c=>c.id>after),cursor:sequence,autoProfile:getSettings().autoProfile};
 }if(action==='modeChanged'){if(!['duels','bedwars','gemrush',''].includes(args.mode))throw new Error(__t("Неизвестный режим"));if(args.mode&&args.mode!==lastMode&&getSettings().autoProfile){lastMode=args.mode;if((await lib.loadProfiles(root))[args.mode])await profile(args.mode);}else lastMode=args.mode;return {ok:true};}
 if(action==='frameReport'){const allowed=['median','p95','p99','worst','frames','memoryUsed','memoryMax'];if(allowed.some(k=>!Number.isFinite(args[k])||args[k]<0))throw new Error(__t("Некорректная диагностика"));report=Object.fromEntries(allowed.map(k=>[k,args[k]]));emit({frameReport:report});return {saved:true};}
 if(action==='saveClip')return record('save');throw new Error(__t("Недоступная операция"));}
 return {tool,rpc,reset(){autoClips.clear();generation++;commands=[];cached={};cachedAt=0;lastMode="";}};
}
module.exports={createClientRuntime};
