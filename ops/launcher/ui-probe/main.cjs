const {app,BrowserWindow,ipcMain}=require('electron');
const fs=require('node:fs'),path=require('node:path'),http=require('node:http');
app.setPath('userData','/tmp/apex-launcher-ui-probe');
app.whenReady().then(async()=>{let server;try{
 const workshop=require('../../../launcher/electron/workshop.cjs').createWorkshop({root:fs.mkdtempSync('/tmp/apex-workshop-ui-'),social:async action=>action==='account'?{user:{id:1}}:{},dialog:{showOpenDialog:async()=>({canceled:false,filePaths:[path.resolve(__dirname,'../../../launcher/test/fixtures/workshop/sample.gif')]})},BrowserWindow,getWindow:()=>null});ipcMain.handle('test:workshop',(_event,action,args)=>workshop.call(action,args));
 const root=path.resolve(__dirname,'../../../launcher/dist');
 server=http.createServer((req,res)=>{const file=path.resolve(root,'.'+new URL(req.url,'http://127.0.0.1').pathname);if(!file.startsWith(root+path.sep)){res.writeHead(403);res.end();return}const target=file===root?root+'/index.html':file;const mime={'.html':'text/html','.js':'text/javascript','.css':'text/css','.svg':'image/svg+xml','.woff2':'font/woff2','.webp':'image/webp'};res.setHeader('Content-Type',mime[path.extname(target)]||'application/octet-stream');fs.createReadStream(target).on('error',()=>{res.writeHead(404);res.end()}).pipe(res)});await new Promise(r=>server.listen(0,'127.0.0.1',r));
 const win=new BrowserWindow({show:false,width:1380,height:900,webPreferences:{offscreen:true,preload:path.join(__dirname,'preload.cjs'),contextIsolation:true,nodeIntegration:false,sandbox:false}});
 const textureImport=require('../../../launcher/electron/texture-import.cjs').importTexture;for(const extension of ['png','gif']){const result=await textureImport({dialog:{showOpenDialog:async()=>({canceled:false,filePaths:[path.resolve(__dirname,'../../../launcher/test/fixtures/workshop/sample.'+extension)]})},BrowserWindow,window:win});const texture=result.texture;if(texture.frames.length!==(extension==='gif'?3:1))throw Error('Animation lost frames');const rgba=Buffer.from(texture.frames[0].pixels,'base64');if(rgba.length!==16*16*4||rgba[3]!==0||rgba[(5*16+5)*4]!==255)throw Error('Texture alpha/colour corrupted');if(extension==='gif')fs.writeFileSync('/tmp/apex-workshop-sample-texture.json',JSON.stringify(texture));}
 const errors=[];win.webContents.on('console-message',(_event,level,message)=>{if(level===3){console.error(message);errors.push(message)}});
 await win.loadURL(`http://127.0.0.1:${server.address().port}/index.html`);await new Promise(r=>setTimeout(r,500));
 for(const [name,label]of [['accounts','Аккаунты Minecraft'],['friends','Друзья']]){
  await win.webContents.executeJavaScript(`document.querySelector('button[aria-label="${label}"]').click()`);await new Promise(r=>setTimeout(r,400));
  fs.writeFileSync('/tmp/apex-launcher-'+name+'.png',(await win.webContents.capturePage()).toPNG());
  if(name==='accounts'){
   await win.webContents.executeJavaScript(`document.querySelector('button[aria-label="Посмотреть WinterFox"]').click()`);await new Promise(r=>setTimeout(r,150));
   const title=await win.webContents.executeJavaScript('document.querySelector(".preview-name h2").textContent');if(title!=='WinterFox')throw Error('Account preview did not change');
   const before=await win.webContents.executeJavaScript('document.querySelector(".account-preview-model canvas").toDataURL()');
   const r=await win.webContents.executeJavaScript('(()=>{const r=document.querySelector(".account-preview-model canvas").getBoundingClientRect();return{x:r.x+r.width/2,y:r.y+r.height/2}})()');
   win.webContents.sendInputEvent({type:'mouseDown',x:Math.round(r.x),y:Math.round(r.y),button:'left',clickCount:1});win.webContents.sendInputEvent({type:'mouseMove',x:Math.round(r.x+80),y:Math.round(r.y),buttons:1});win.webContents.sendInputEvent({type:'mouseUp',x:Math.round(r.x+80),y:Math.round(r.y),button:'left',clickCount:1});await new Promise(r=>setTimeout(r,150));
   const after=await win.webContents.executeJavaScript('document.querySelector(".account-preview-model canvas").toDataURL()');if(before===after)throw Error('3D preview did not rotate');
  }
 }
 const friendText=await win.webContents.executeJavaScript('document.querySelector(".friends-page").innerText');if(friendText.includes('"type"')||!friendText.includes('Bridge Master'))throw Error('Friend rank formatting regression');
 const smoke=await win.webContents.executeJavaScript(`(async()=>{
 const click=async selector=>{document.querySelector(selector).click();await new Promise(r=>setTimeout(r,140))}
 await click('button[aria-label="Сообщения"]')
 await click('.conversation-list button')
 await click('.chat-actions button')
 if(!document.querySelector('.chat-preview').innerText.includes('Test'))return 'reply'
 const data=new DataTransfer()
 data.items.add(new File([new Uint8Array([0])],'test.png',{type:'image/png'}))
 document.querySelector('.chat textarea').dispatchEvent(new ClipboardEvent('paste',{clipboardData:data,bubbles:true}))
 await new Promise(r=>setTimeout(r,100))
 if(!document.querySelector('.chat-preview img'))return 'paste'
 await click('.chat-actions button:last-child')
 if(!document.querySelector('.forward-list'))return 'forward'
 await click('button[aria-label="Моды и HUD"]')
 const slider=document.querySelector('.inspector input[type=range]')
 slider.value='1.5';slider.dispatchEvent(new Event('change'))
 await new Promise(r=>setTimeout(r,100))
 return document.querySelector('.inspector output').innerText
 })()`)
 if(smoke!=='1.5')throw Error('Chat / inspector: '+smoke)
 fs.writeFileSync('/tmp/apex-mods16.png',(await win.webContents.capturePage()).toPNG())

 await win.webContents.executeJavaScript(`document.querySelector('button[aria-label="Мастерская"]').click()`);await new Promise(r=>setTimeout(r,200));
 await win.webContents.executeJavaScript(`document.querySelector('.ws-types button').click()`);await new Promise(r=>setTimeout(r,250));
 await win.webContents.executeJavaScript(`Array.from(document.querySelectorAll('.ws-textures button')).find(b=>b.textContent.includes('PNG / GIF')).click()`);await new Promise(r=>setTimeout(r,700));
 const count=await win.webContents.executeJavaScript(`document.querySelectorAll('.ws-parts button').length`);if(count!==12)throw Error('Workshop template missing');
 await win.webContents.executeJavaScript(`Array.from(document.querySelectorAll('.ws-actions button')).find(b=>b.textContent.trim()==='Зеркало').click()`);await new Promise(r=>setTimeout(r,100));
 if(await win.webContents.executeJavaScript(`document.querySelectorAll('.ws-parts button').length`)!==13)throw Error('Workshop mirror failed');
 await new Promise(r=>setTimeout(r,1200));
 const poses=await win.webContents.executeJavaScript(`(async()=>{
   const wait=()=>new Promise(r=>setTimeout(r,60))
   document.querySelector('.track .commands button').click()
   await wait()
   const range=document.querySelector('.ws-timeline input')
   range.value=Number(range.max)/2; range.dispatchEvent(new Event('input',{bubbles:true}))
   await wait()
   window.dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowRight',bubbles:true}))
   await wait()
   return document.querySelectorAll('.track .rail button').length
 })()`)
 if(poses!==2)throw Error('Auto-key failed: '+poses)
 fs.writeFileSync('/tmp/apex-launcher-workshop.png',(await win.webContents.capturePage()).toPNG());
 await win.webContents.executeJavaScript(`Array.from(document.querySelectorAll('.ws-types button')).find(b=>b.textContent==='Головной убор').click()`);await new Promise(r=>setTimeout(r,350));
 fs.writeFileSync('/tmp/apex-launcher-workshop-hat.png',(await win.webContents.capturePage()).toPNG());
 const size=await win.webContents.executeJavaScript(`(()=>{const r=document.querySelector('.ws-viewport canvas').getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height}})()`);if(size.h<200)throw Error('Viewport collapsed');
 await win.webContents.executeJavaScript(`document.querySelector('button[aria-label="Ваш клиент"]').click()`);await new Promise(r=>setTimeout(r,200));await win.webContents.executeJavaScript(`Array.from(document.querySelectorAll('.tools-tabs button')).find(b=>b.textContent==='Диагностика').click()`);await new Promise(r=>setTimeout(r,100));await win.webContents.executeJavaScript(`document.querySelector('.diagnostic-panel button').click()`);await new Promise(r=>setTimeout(r,100));if(!await win.webContents.executeJavaScript(`document.querySelector('.client-tools').innerText.includes('Лог отправлен MyDesole')`))throw Error('Diagnostic send UI failed');
 await win.webContents.executeJavaScript(`Array.from(document.querySelectorAll('.tools-tabs button')).find(b=>b.textContent==='Клипы').click()`);await new Promise(r=>setTimeout(r,200));if(await win.webContents.executeJavaScript(`document.querySelector('.clip-source select').value`)!=='window:42:0')throw Error('Clip source was not selected automatically');fs.writeFileSync('/tmp/apex-launcher-clips-next.png',(await win.webContents.capturePage()).toPNG());
 await win.webContents.executeJavaScript(`document.querySelector('button[aria-label="Мастерская"]').click()`);await new Promise(r=>setTimeout(r,150));await win.webContents.executeJavaScript(`document.querySelector('.ws-dragon').click()`);await new Promise(r=>setTimeout(r,250));
 if(await win.webContents.executeJavaScript(`document.querySelectorAll('.ws-parts button').length`)!==34)throw Error('Dragon template missing');if(await win.webContents.executeJavaScript(`document.querySelectorAll('.shape-editor circle').length`)!==10)throw Error('Contour editor missing points');
 fs.writeFileSync('/tmp/apex-launcher-dragon-next.png',(await win.webContents.capturePage()).toPNG());
 // Real renderer: multi-selection, grouping, keyboard move, isolate, skin docking, bulk delete/undo.
 await win.webContents.executeJavaScript(`(()=>{const b=document.querySelectorAll('.ws-parts button');b[0].click();b[1].dispatchEvent(new MouseEvent('click',{bubbles:true,ctrlKey:true}));window.dispatchEvent(new KeyboardEvent('keydown',{key:'g',ctrlKey:true,bubbles:true}));window.dispatchEvent(new KeyboardEvent('keydown',{key:'d',bubbles:true}));})()`);await new Promise(r=>setTimeout(r,1100));
 const group=await win.webContents.executeJavaScript(`(async()=>{const p=(await window.apex.workshop('list')).projects[0];return(await window.apex.workshop('open',{id:p.id})).project.document.parts.slice(0,2).map(p=>p.group)})()`);if(!group[0]||group[0]!==group[1])throw Error('Group not preserved by real editor save');
 await win.webContents.executeJavaScript(`Array.from(document.querySelectorAll('.ws-viewbar button')).find(b=>b.textContent==='Только деталь').click()`);await new Promise(r=>setTimeout(r,100));if(!await win.webContents.executeJavaScript(`document.querySelector('.ws-viewbar').innerText.includes('Вся сборка')`))throw Error('Isolation did not start');
 fs.writeFileSync('/tmp/apex-launcher-part-isolated.png',(await win.webContents.capturePage()).toPNG());
 await win.webContents.executeJavaScript(`document.querySelector('.ws-dock button').click()`);await new Promise(r=>setTimeout(r,100));if(!await win.webContents.executeJavaScript(`document.querySelector('.ws-viewbar').innerText.includes('Только деталь')`))throw Error('Dock did not exit isolation');
 await win.webContents.executeJavaScript(`window.dispatchEvent(new KeyboardEvent('keydown',{key:'a',ctrlKey:true,bubbles:true}));window.dispatchEvent(new KeyboardEvent('keydown',{key:'Delete',bubbles:true}));`);await new Promise(r=>setTimeout(r,100));if(await win.webContents.executeJavaScript(`document.querySelectorAll('.ws-parts button').length`)!==0)throw Error('Bulk delete failed');await win.webContents.executeJavaScript(`window.dispatchEvent(new KeyboardEvent('keydown',{key:'z',ctrlKey:true,bubbles:true}))`);await new Promise(r=>setTimeout(r,100));if(await win.webContents.executeJavaScript(`document.querySelectorAll('.ws-parts button').length`)!==34)throw Error('Bulk undo failed');
 fs.writeFileSync('/tmp/apex-launcher-assembly-next.png',(await win.webContents.capturePage()).toPNG());
 if(errors.length)throw Error(errors.join('\n'));
 console.log('LAUNCHER_GALLERY_AND_FRIEND_RANK_UI_PASS');server.close();app.exit(0);
 }catch(error){console.error(error);server?.close();app.exit(1)}});
