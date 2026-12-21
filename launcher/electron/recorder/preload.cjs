const {contextBridge,ipcRenderer}=require('electron');
contextBridge.exposeInMainWorld('capture',{onCommand:fn=>ipcRenderer.on('capture:command',(_,value)=>fn(value)),reply:(id,value,error)=>ipcRenderer.send('capture:reply',{id,value,error})});
