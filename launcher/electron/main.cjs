const {t:__t}=require('./i18n.cjs');
let workshop,diagnostics;
const { app, BrowserWindow, session, ipcMain, shell, dialog, protocol, net, clipboard, nativeImage, desktopCapturer, safeStorage, WebContentsView } = require('electron');
const path = require('node:path');
const fs = require('node:fs/promises');
const {createWriteStream}=require('node:fs');
const { pathToFileURL } = require('node:url');
const { ORIGIN, createSocial, authorizeBroadcast } = require('./social.cjs');
const { readSettings, saveSettings, applyClientPreferences } = require('./settings.cjs');
const { createBridge } = require('./bridge.cjs');
const { installGame, launchGame } = require('./game.cjs');
const {LauncherUpdater}=require('./updater.cjs');
const { NotificationHub,sitePath }=require('./notifications.cjs');
const { findGameWindow } = require('./game-window.cjs');
const DEV = !app.isPackaged && process.env.APEX_LAUNCHER_DEV === '1';
protocol.registerSchemesAsPrivileged([{ scheme: 'apex', privileges: { standard: true, secure: true, supportFetchAPI: true } }]);
// Preserve installed profiles and browser sessions across the display-name change.
if(app.isPackaged)app.setPath('userData',path.join(app.getPath('appData'),'apex-launcher'));
if (!app.requestSingleInstanceLock()) app.exit(0);
app.on('second-instance', () => { if (window && !window.isDestroyed()) { window.show(); window.restore(); window.focus(); } });
let window, authWindow, web, social, bridge, game, settings, root, notificationHub, updater, messenger;
let messengerSequence = 0;
require('./i18n.cjs').setLocaleProvider(()=>settings?.appearance?.language||'ru');
let clientRuntime,recorder,gameAccounts,media,yandexPlayer;
let applyingUpdate=false;
let settingsQueue=Promise.resolve();
function changeSettings(change) {
  const task=settingsQueue.then(async()=>{settings=await saveSettings(root,change(settings));update({settingsChanged:Date.now()});return settings;});
  settingsQueue=task.catch(()=>{});return task;
}
let state = { phase: 'idle', message: __t("Готов к запуску") };
function update(value) { if(value.phase==='error')diagnostics?.record('state',value.message);if(value.recordingError)diagnostics?.record('recorder',value.recordingError);state = { ...state, ...value }; if (window && !window.isDestroyed()) window.webContents.send('apex:state', state); }
function ownSender(event) {
  const url = new URL(event.senderFrame.url);
  if (event.sender !== window?.webContents || event.senderFrame !== window.webContents.mainFrame || !(DEV ? url.origin === 'http://127.0.0.1:5188' : url.protocol === 'apex:' && url.host === 'launcher')) throw new Error(__t("Доступ запрещён"));
}
function handle(channel, fn) { ipcMain.handle(channel, async (event, ...args) => { ownSender(event); try{return await fn(...args)}catch(error){diagnostics?.record(channel,error);if(error?.message)error.message=__t(error.message);throw error} }); }
function lockWindow(win, allowed) {
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith(ORIGIN + '/')) shell.openExternal(url);
    return { action: 'deny' };
  });
  win.webContents.on('will-navigate', (event, url) => { if (!allowed(url)) event.preventDefault(); });
  win.webContents.on('will-redirect', (event, url) => { if (!allowed(url)) event.preventDefault(); });
}
async function login() {
  if (authWindow && !authWindow.isDestroyed()) { authWindow.focus(); return; }
  authWindow = new BrowserWindow({ width: 1000, height: 780, parent: window, title: __t("Вход в APEX"), webPreferences: { session: web, nodeIntegration: false, contextIsolation: true, sandbox: true } });
  lockWindow(authWindow, url => new URL(url).origin === ORIGIN);
  await authWindow.loadURL(ORIGIN + '/login');
  const timer = setInterval(async () => {
    try {
      const { user } = await social('account');
      if (user && authWindow && !authWindow.isDestroyed()) { authWindow.close(); update({ accountChanged: Date.now() }); }
    } catch { /* Login remains open until the site authenticates the user. */ }
  }, 2500);
  authWindow.once('closed', () => { clearInterval(timer); authWindow = null; });
}
async function startGame() {
  if (game || ['installing', 'starting'].includes(state.phase)) throw new Error(__t("Minecraft уже запускается"));
  update({ phase:'installing',message:__t("Проверка аккаунта APEX") });
  try {
    const {user}=await social('account');
    if(!/^[a-zA-Z0-9_]{3,16}$/.test(user?.minecraft_username||''))throw new Error(__t("Привяжите Minecraft-ник в профиле сайта"));
    const minecraftProfile=await gameAccounts.forLaunch(user);
    update({phase:'installing',message:__t("Подготовка клиента")});
    const gameRoot = path.join(root, 'minecraft');
    const installed = await installGame({ root: gameRoot, settings, modRoot: app.isPackaged ? process.resourcesPath : path.join(__dirname, '../resources'), update });
    const accountId = user.id;
    bridge = await createBridge(async (action, args) => {
      const current = await social('accountIdentity');
      if (current.user?.id !== accountId) throw new Error(__t("Аккаунт изменился. Перезапустите Minecraft."));

      if (action === 'openMessenger') {
        window.restore();
        window.show();
        window.focus();
        update({ openMessenger: { id: args?.id, key: ++messengerSequence } });
        return {};
      }
      return social(action, args);
    }, () => settings, patch => changeSettings(current => applyClientPreferences(current,patch)), {snapshot:after=>notificationHub.userId===accountId?notificationHub.snapshot(after):{events:[],cursor:0}},{rpc:async(action,args)=>{if(['musicStatus','musicControl','musicSelect','musicOpen','autoClip'].includes(action))return clientRuntime.rpc(action,args);const current=await social('accountIdentity');if(current.user?.id!==accountId)throw new Error(__t("Аккаунт изменился. Перезапустите Minecraft."));return clientRuntime.rpc(action,args);}});
    update({ phase: 'starting', message: __t("Запуск Minecraft") });
    game = await launchGame({ root: gameRoot, settings, user, bridge, installed, minecraftProfile });
    update({ phase: 'starting', message: __t("Открываем окно Minecraft") });
    const log=createWriteStream(path.join(root,'game.log'),{flags:'w',mode:0o600,highWaterMark:64*1024});log.on('error',()=>{});
    game.stdout?.pipe(log,{end:false});game.stderr?.pipe(log,{end:false});
    game.once('close', code => { recorder?.call('stop').catch(()=>{}); log.end();window?.restore(); game = null; bridge?.close(); bridge = null; if (BrowserWindow.getAllWindows().length === 0) app.quit(); update({ phase: code ? 'error' : 'idle', message: code ? __t("Игра завершилась с кодом {0}. Лог находится рядом с папкой игры.",[code]) : __t("Готов к запуску") }); });
    game.once('error', error => update({ phase: 'error', message: error.message }));
    const startedGame = game;
    (async () => {
      for (let attempt = 0; attempt < 30 && game === startedGame; attempt++) {
        const visible = await findGameWindow(startedGame.pid, { focus: true }).catch(() => false);
        if (game !== startedGame) return;
        if (visible) { update({ phase: 'running', message: __t("Minecraft открыт") });if(settings.minimizeOnPlay)window?.minimize(); return; }
        await new Promise(resolve => setTimeout(resolve, 1500));
      }
      if (game === startedGame) update({ phase: 'running', message: __t("Игра работает. Нажмите «Вернуться в игру», чтобы показать окно.") });
    })();
  } catch(error){bridge?.close();bridge=null;const stage=state.message;const message=require('./downloads.cjs').launchError(error,stage);await fs.writeFile(path.join(root,'install-error.json'),JSON.stringify({time:new Date().toISOString(),stage,message,code:error?.cause?.code||error?.code||null},null,2),{mode:0o600}).catch(()=>{});update({phase:'error',message});throw new Error(message);}
}
app.whenReady().then(async () => {
  root = app.getPath('userData'); settings = await readSettings(root);state.message=require('./i18n.cjs').t(__t("Готов к запуску")); state.launcherVersion=app.getVersion();
  updater=new LauncherUpdater({root,version:app.getVersion(),appDirectory:path.dirname(app.getPath('exe')),executable:path.basename(app.getPath('exe')),emit:update,fetchImpl:(url,options)=>net.fetch(url,options)});
  if(app.isPackaged){setTimeout(()=>{if(!game)updater.check()},12000).unref();setInterval(()=>{if(!game)updater.check()},30*60*1000).unref();}
  web = session.fromPartition('persist:apex-account');
  web.setPermissionRequestHandler((contents, permission, callback, details) => {
    if (!messenger) return callback(false);
    messenger.requestPermission(contents, permission, details).then(callback, () => callback(false));
  });
  web.setPermissionCheckHandler((contents, permission, origin, details) =>
    messenger?.checkPermission(contents, permission, origin, details) ?? false);
  social = createSocial(web);
  diagnostics=require('./diagnostics.cjs').createDiagnostics({root,version:app.getVersion(),getSettings:()=>settings,getState:()=>state,social});
  handle('apex:diagnostic-send',error=>diagnostics.send(typeof error==='string'?error.slice(0,5000):''));
  handle('apex:renderer-error',error=>{diagnostics.record('renderer',String(error).slice(0,8000));return {saved:true}});
  process.on('unhandledRejection',error=>diagnostics.record('unhandledRejection',error));
  process.on('uncaughtExceptionMonitor',error=>diagnostics.recordFatal(error));
  app.on('render-process-gone',(_event,_contents,details)=>diagnostics.record('renderer-process',JSON.stringify(details)));

  workshop=require('./workshop.cjs').createWorkshop({root,social,dialog,BrowserWindow,getWindow:()=>window});
  handle('apex:workshop',(action,args)=>workshop.call(action,args));
  gameAccounts=new (require('./game-accounts.cjs').GameAccounts)({root,social,secure:safeStorage,fetchImpl:(url,options)=>net.fetch(url,options),open:url=>shell.openExternal(url),emit:update,isRunning:()=>Boolean(game)||['installing','starting'].includes(state.phase)});
  handle('apex:game-accounts',(action,args)=>gameAccounts.call(action,args));
  recorder=require('./recorder.cjs').createRecorder({BrowserWindow,desktopCapturer,session,ipcMain,root,emit:update,getGamePid:()=>game?.pid||null});
  yandexPlayer=require('./yandex-player.cjs').createYandexPlayer({BrowserWindow,WebContentsView,session,ipcMain,language:()=>settings.appearance.language,returnToGame:async()=>{if(game&&await findGameWindow(game.pid,{focus:true}).catch(()=>false))return;window?.show();window?.restore();window?.focus();}});
  media=require('./media.cjs').createMedia({root,nativeImage,shell,openPlayer:()=>yandexPlayer.open()});
  clientRuntime=require('./client-runtime.cjs').createClientRuntime({root,social,web,media,getSettings:()=>settings,changeSettings,shell,clipboard,nativeImage,record:(action,args)=>recorder.call(action,args),emit:value=>{update(value);if(value.openClientLibrary){window?.show();window?.restore();window?.focus();}},isRunning:()=>Boolean(game),diagnostics});
  handle('apex:client-tool',(action,args)=>clientRuntime.tool(action,args));
  notificationHub=new NotificationHub({call:social,authorize:(socket,id)=>authorizeBroadcast(web,socket,id),emit:update});
  social('account').then(data=>notificationHub.start(data.user?.id)).catch(()=>{});
  protocol.handle('apex', request => {
    const url = new URL(request.url);
    const file = path.resolve(__dirname, '../dist', '.' + decodeURIComponent(url.pathname === '/' ? '/index.html' : url.pathname));
    const base = path.resolve(__dirname, '../dist') + path.sep;
    if (url.host !== 'launcher' || !file.startsWith(base)) return new Response('Forbidden', { status: 403 });
    return net.fetch(pathToFileURL(file).href);
  });
  window = new BrowserWindow({ show: app.isPackaged || process.env.APEX_LAUNCHER_TEST !== '1', width: 1380, height: 900, minWidth: 1000, minHeight: 680, frame: false, backgroundColor: '#0d0c11', title: 'APEX Client', autoHideMenuBar: true,
    webPreferences: { preload: path.join(__dirname, 'preload.cjs'), contextIsolation: true, nodeIntegration: false, sandbox: true,backgroundThrottling:true } });
  require('./window-lifecycle.cjs').bindMainWindow({window, app, isGameRunning:()=>Boolean(game)});
  lockWindow(window, url => DEV ? new URL(url).origin === 'http://127.0.0.1:5188' : url.startsWith('apex://launcher/'));
  messenger = require('./messenger.cjs').createMessenger({
    WebContentsView, window, session: web, shell,
    requestMicrophone: async () => {
      const result = await dialog.showMessageBox(window, {
        type: 'question', title: 'APEX Client',
        message: __t('Разрешить микрофон для голосовых сообщений?'),
        buttons: [__t('Разрешить'), __t('Отмена')], defaultId: 1, cancelId: 1,
      });
      return result.response === 0;
    },
    onError: error => {
      if (error) diagnostics?.record('messenger', error);
      update({ messengerError: Date.now() });
    },
  });
  handle('apex:messenger', (bounds, destination) => messenger.show(bounds, destination));
  handle('apex:call', async (action,args)=>{const data=await social(action,args);if(action==='account'){if(notificationHub.userId!==data.user?.id){clientRuntime.reset();messenger.close();}notificationHub.start(data.user?.id);}return data;});
  handle('apex:notifications',()=>notificationHub.snapshot());
  handle('apex:notification-open',async id=>{const item=notificationHub.items.find(n=>n.id===id);if(!item)throw new Error(__t("Уведомление не найдено"));if(item.id)await notificationHub.read(item.id);return shell.openExternal(ORIGIN+sitePath(item.url));});
  handle('apex:login', login);
  handle('apex:logout', async () => { messenger.close(); gameAccounts.pending?.abort(); bridge?.close(); bridge = null; notificationHub.stop();clientRuntime.reset();await recorder.call('stop');await web.clearStorageData(); await web.closeAllConnections(); });
  handle('apex:settings', () => settings);
  handle('apex:save-settings', value => changeSettings(current => ({...current,...value,hud:{...current.hud,...value.hud},layout:{...current.layout,...value.layout},appearance:{...current.appearance,...value.appearance}})));
  handle('apex:state', () => state);
  handle('apex:update-check',()=>updater.check());
  handle('apex:update-restart',()=>{if(game)throw new Error(__t("Сначала завершите Minecraft"));if(!updater.ready)throw new Error(__t("Обновление ещё не готово"));updater.restart=true;app.quit();});
  handle('apex:apply-performance',async()=>{if(game)throw new Error(__t("Сначала завершите Minecraft"));const gameRoot=path.join(root,'minecraft');await fs.mkdir(gameRoot,{recursive:true});await fs.rm(path.join(gameRoot,'.apex-performance'),{force:true});await fs.rm(path.join(gameRoot,'.apex-optifine-profile'),{force:true});await require('./optimizations.cjs').applyPerformance(gameRoot,settings.performance);if(settings.optifine)await require('./optifine.cjs').applyOptifinePreset(gameRoot,settings.performance);return {applied:settings.performance};});
  handle('apex:import-sources',()=>require('./game-settings.cjs').listSources());
  handle('apex:import-game-settings',async id=>{if(game)throw new Error(__t("Сначала завершите Minecraft"));return require('./game-settings.cjs').importSettings(path.join(root,'minecraft'),id,settings.performance);});
  handle('apex:choose-java', async () => { const result = await dialog.showOpenDialog(window, { title: __t("Java 8 — java.exe или javaw.exe"), properties: ['openFile'] }); return result.canceled ? null : result.filePaths[0]; });
  handle('apex:launch', startGame);
  handle('apex:focus-game', async () => {
    if (!game) throw new Error(__t("Minecraft ещё не запущен"));
    if (!await findGameWindow(game.pid, { focus: true })) throw new Error(__t("Окно игры ещё создаётся. Попробуйте через несколько секунд."));
  });
  handle('apex:window', action => {
    if (action === 'minimize') window.minimize();
    else if (action === 'maximize') window.isMaximized() ? window.unmaximize() : window.maximize();
    else if (action === 'close') window.close();
    else throw new Error(__t("Недоступное действие"));
  });
  handle('apex:open-site', page => { if (!['/', '/feed', '/players', '/profile', '/support', '/guides', '/clans', '/duels', '/news', '/messages'].includes(page) && !/^\/news\/[1-9]\d*$/.test(page)) throw new Error(__t("Недоступная страница")); return shell.openExternal(ORIGIN + page); });
  handle('apex:open-game-folder', async () => { const dir = path.join(root, 'minecraft'); await fs.mkdir(dir, { recursive: true }); return shell.openPath(dir); });
  await window.loadURL(DEV ? 'http://127.0.0.1:5188' : 'apex://launcher/');
}).catch(error=>{
  diagnostics?.record('startup',error);
  dialog.showErrorBox('APEX Client', 'Не удалось открыть клиент. Попробуйте запустить его снова.\n\n'+String(error?.message||error));
  app.exit(1);
});
app.on('window-all-closed', () => { if (!game) app.quit(); });
app.on('before-quit', event => { if (game) { event.preventDefault(); window?.hide(); } else {yandexPlayer?.dispose();media?.dispose();bridge?.close();notificationHub?.stop();if(updater?.ready){event.preventDefault();if(applyingUpdate)return;applyingUpdate=true;updater.apply(process.pid).then(()=>app.exit(0)).catch(error=>{applyingUpdate=false;update({launcherUpdate:{phase:'error',message:error.message}});window?.show();});}} });
