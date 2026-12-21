function classifySources(sources,windows=[],pid=null){
 const handles=new Map(windows.map(w=>[String(w.handle),w]));
 return sources.filter(s=>s.id.startsWith('window:')).map(s=>{let handle;try{handle=BigInt(s.id.split(':')[1]).toString()}catch{handle=''}const window=handles.get(handle);const owned=Boolean(pid&&window?.pid===pid);return{id:s.id,name:s.name,owned,minimized:Boolean(window?.minimized),game:Boolean(window||/^Minecraft(?:\s|$)|^APEX\s+Client(?:\s|$)|^Lunar\s+Client(?:\s|$)/i.test(s.name))}}).filter(s=>s.game).sort((a,b)=>Number(b.owned)-Number(a.owned)||a.name.localeCompare(b.name));
}
module.exports={classifySources};
