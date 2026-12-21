const { contextBridge, ipcRenderer } = require('electron');
const invoke=(channel,...args)=>ipcRenderer.invoke(channel,...args).catch(error=>{const message=String(error?.message||error).replace(/^Error invoking remote method '[^']+': (?:(?:Error|TypeError|RangeError): )?/,'');throw new Error(message)});
contextBridge.exposeInMainWorld('apex', {
  sendDiagnostics:error=>invoke('apex:diagnostic-send',error),
  workshop:(action,args)=>invoke('apex:workshop',action,args),
  gameAccounts:(action,args)=>invoke('apex:game-accounts',action,args),
  clientTool:(action,args)=>invoke('apex:client-tool',action,args),
  call: (action, args) => invoke('apex:call', action, args),
  messenger: (bounds, destination) => invoke('apex:messenger', bounds, destination),
  login: () => invoke('apex:login'),
  logout: () => invoke('apex:logout'),
  settings: () => invoke('apex:settings'),
  saveSettings: value => invoke('apex:save-settings', value),
  applyPerformance:()=>invoke('apex:apply-performance'),
  importSources:()=>invoke('apex:import-sources'),
  importGameSettings:id=>invoke('apex:import-game-settings',id),
  chooseJava: () => invoke('apex:choose-java'),
  checkUpdates:()=>invoke('apex:update-check'),
  restartUpdate:()=>invoke('apex:update-restart'),
  notifications:()=>invoke('apex:notifications'),
  openNotification:id=>invoke('apex:notification-open',id),
  launch: () => invoke('apex:launch').catch(error=>{throw new Error(error.message.replace(/^Error invoking remote method '[^']+': (?:Error|TypeError): /,''))}),
  focusGame: () => invoke('apex:focus-game'),
  window: action => invoke('apex:window', action),
  state: () => invoke('apex:state'),
  openSite: page => invoke('apex:open-site', page),
  openGameFolder: () => invoke('apex:open-game-folder'),
  onState: callback => { const fn = (_, value) => callback(value); ipcRenderer.on('apex:state', fn); return () => ipcRenderer.removeListener('apex:state', fn); },
});

for(const type of ['error','unhandledrejection'])window.addEventListener(type,event=>{const error=event.error||event.reason||event.message;invoke('apex:renderer-error',String(error?.stack||error)).catch(()=>{})});
