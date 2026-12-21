const {t:__t}=require('./i18n.cjs');
const fs=require('node:fs/promises'),path=require('node:path'),{randomUUID}=require('node:crypto');
function canonical(value){if(Array.isArray(value))return value.map(canonical);if(value&&typeof value==='object')return Object.fromEntries(Object.keys(value).sort().map(key=>[key,canonical(value[key])]));return value}
function generated(document){if(require('./i18n.cjs').language()==='en')for(const p of document.parts){const match=p.name.match(/^(Перо|Перепонка|Ребро|Шип|Зубец|Полоса|Обод)(.*)$/);if(match)p.name=__t(match[1])+match[2].replace(/Л/g,'L').replace(/П/g,'R');else p.name=__t(p.name)}return document}
function createWorkshop({root,social,dialog,getWindow,BrowserWindow}){
 let serial=Promise.resolve();const operation=async(action,args={})=>{
  const {validateDocument,template}=await import('../shared/workshop.mjs');
  const {user}=await social('account');if(!Number.isSafeInteger(user?.id))throw new Error(__t("Войдите в APEX"));
  const directory=path.join(root,'workshop',String(user.id));await fs.mkdir(directory,{recursive:true});
  const valid=id=>{if(!/^[a-f0-9-]{36}$/.test(id||''))throw new Error(__t("Некорректный проект"));return path.join(directory,id+'.json')};
  const read=async id=>JSON.parse(await fs.readFile(valid(id),'utf8'));
  const assertOwner=async()=>{const current=await social('account');if(current.user?.id!==user.id)throw new Error(__t("Аккаунт APEX изменился"))};
  const write=async p=>{await assertOwner();const file=valid(p.id),temp=file+'.tmp';await fs.writeFile(temp,JSON.stringify(p),{mode:0o600});await fs.rename(temp,file);return p};
  if(action==='list'){const projects=[];for(const name of await fs.readdir(directory))if(/^[a-f0-9-]{36}\.json$/.test(name)){const p=await read(name.slice(0,-5));const {document,...metadata}=p;projects.push({...metadata,category:document.category})};return {projects:projects.sort((a,b)=>b.updated_at.localeCompare(a.updated_at))}}
  if(action==='textureImport')return require('./texture-import.cjs').importTexture({dialog,BrowserWindow,window:getWindow()});
  if(action==='open')return {project:await read(args.id)};
  if(action==='create'){const category=['wings','hat','aura','cape'].includes(args.category)?args.category:'wings';return {project:await write({id:randomUUID(),title:__t("Новая работа"),revision:0,localRevision:1,updated_at:new Date().toISOString(),document:generated(template(category,args.template==='dragon'?'dragon':'basic'))})}}
  if(action==='save'){const p=await read(args.id);if(p.localRevision!==args.localRevision)throw new Error(__t("Проект изменён в другом редакторе. Откройте его заново."));if(typeof args.title!=='string'||!args.title.trim()||args.title.length>80)throw new Error(__t("Название: от 1 до 80 символов"));return {project:await write({...p,title:args.title.trim(),document:validateDocument(args.document),localRevision:p.localRevision+1,updated_at:new Date().toISOString()})}}
  async function synchronize(p){let remote;try{remote=(await social('workshopOpen',{id:p.id})).project}catch(error){if(error.status!==404)throw error}const document=validateDocument(p.document),equal=remote&&remote.title===p.title&&JSON.stringify(canonical(validateDocument(remote.document)))===JSON.stringify(canonical(document));if(remote&&!equal&&remote.revision!==p.revision)throw Error(__t("Облачный проект изменён в другом редакторе. Загрузите его свежую версию."));if(equal)return write({...p,revision:remote.revision,document:validateDocument(remote.document)});const data=await social('workshopSave',{id:p.id,title:p.title,revision:p.revision,document,ownerId:user.id});return write({...p,revision:data.project.revision,document:validateDocument(data.project.document)})}
  if(action==='sync')return {project:await synchronize(await read(args.id))};
  if(action==='cloud'){const data=await social('workshop');for(const p of data.projects){try{p.cloudLocalRevision=(await read(p.id)).localRevision}catch{}}return data}
  if(action==='pull'){const {project:p}=await social('workshopOpen',{id:args.id});if(!p)throw new Error(__t("Проект не найден"));let previous;try{previous=await read(p.id)}catch{}if(previous&&args.localRevision!==previous.localRevision)throw new Error(__t("Подтвердите замену текущей локальной версии"));return {project:await write({...p,localRevision:(previous?.localRevision||0)+1})}}
  if(action==='delete'){
    const file=valid(args.id);
    const local=await read(args.id).catch(error=>{if(error.code!=='ENOENT')throw error;return null});
    if(local && local.localRevision!==args.localRevision)throw new Error(__t("Проект изменён в другом редакторе. Откройте его заново."));
    const revision=args.revision??local?.revision;
    await assertOwner();
    if(revision>0)await social('workshopDelete',{id:args.id,ownerId:user.id,revision});
    if(local)await fs.unlink(file);
    return {ok:true};
  }
  if(action==='submit'){
    const local=await read(args.id);
    const title=local.title.trim().toLowerCase();
    if(!title||['новая работа','new project'].includes(title))throw new Error(__t("Введите название работы перед отправкой на модерацию."));
    const p=await synchronize(local);
    return social('workshopSubmit',{id:p.id,ownerId:user.id,revision:p.revision});
  }
  if(action==='export'){const p=await read(args.id);const result=await dialog.showSaveDialog(getWindow(),{defaultPath:p.title.replace(/[^\p{L}\p{N} _-]/gu,'')+'.apexcosmetic',filters:[{name:__t("APEX косметика"),extensions:['apexcosmetic']}]});if(result.canceled)return {canceled:true};await fs.writeFile(result.filePath,JSON.stringify({title:p.title,document:p.document},null,2));return {saved:true}}
  if(action==='import'){const result=await dialog.showOpenDialog(getWindow(),{properties:['openFile'],filters:[{name:__t("APEX косметика"),extensions:['apexcosmetic']}]});if(result.canceled)return {canceled:true};const file=result.filePaths[0];if((await fs.stat(file)).size>500000)throw new Error(__t("Файл больше 500 КБ"));const data=JSON.parse(await fs.readFile(file,'utf8'));return {project:await write({id:randomUUID(),title:String(data.title||__t("Импорт")).slice(0,80),revision:0,localRevision:1,updated_at:new Date().toISOString(),document:validateDocument(data.document)})}}
  throw new Error(__t("Недоступная операция мастерской"));
 };return {call(action,args){const pending=serial.then(()=>operation(action,args));serial=pending.catch(()=>{});return pending}};
}
module.exports={createWorkshop};
