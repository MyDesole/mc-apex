<script setup>
import {pose,frame as makeFrame} from '../../shared/motion.mjs'
import MotionTrack from "./MotionTrack.vue"
import {t as __t,locale as __locale} from '../i18n.js'

import {ref,computed,onMounted,onUnmounted,nextTick} from 'vue'
import {categories as rawCategories,makePart,makeEmitter,validateDocument} from '../../shared/workshop.mjs'
import {renderSkin,placeholderSkin} from '../skinRenderer.js'
import {workshopFaces} from '../workshopRenderer.js'
import ShapeEditor from './ShapeEditor.vue'
import {expandedSelection,translateParts,bounds,skinBounds,faces as rawFaces,dockParts} from '../../shared/assembly.mjs'
import {shapePresets} from '../../shared/geometry.mjs'
import VectorControl from './VectorControl.vue'
import {cameraFor,axisDelta,axisColors,moveInView,snapValue} from '../workshopTools.js'
import Icon from './Icon.vue'
const categories=Object.fromEntries(Object.entries(rawCategories).map(([id,name])=>[id,__t(name)])),faces=rawFaces.map(f=>({...f,title:__t(f.title)}))
const clone=value=>JSON.parse(JSON.stringify(value))
const api=window.apex,projects=ref([]),cloud=ref(null),project=ref(null),selected=ref(''),canvas=ref(null),message=ref(''),busy=ref(false),playing=ref(true),time=ref(0),mode=ref('move'),dirty=ref(false),showCloud=ref(false)
const titleInput=ref(null),partSearch=ref(''),hiddenIds=ref(new Set()),selectionOnly=ref(false)
const selectedIds=ref([]),isolated=ref(false),dockTarget=ref('skin:head'),dockFace=ref(2),dockGap=ref(0)
const activeIds=computed(()=>new Set(selectedIds.value.length?selectedIds.value:selected.value?[selected.value]:[]))
const chosen=computed(()=>project.value?[...project.value.document.parts,...project.value.document.emitters].filter(p=>activeIds.value.has(p.id)):[])
const chosenParts=computed(()=>chosen.value.filter(p=>p.size))
const visibleParts=computed(()=>{
 const query=partSearch.value.trim().toLocaleLowerCase()
 return (project.value?.document.parts||[]).filter(p=>!query||`${p.name} ${p.group||''}`.toLocaleLowerCase().includes(query))
})
function togglePart(id){
 const next=new Set(hiddenIds.value)
 if(next.has(id))next.delete(id)
 else next.add(id)
 hiddenIds.value=next
}
const previewDocument=computed(()=>{
 const doc=project.value?.document
 if(!doc)return null
 return {...doc,parts:doc.parts.filter(p=>!hiddenIds.value.has(p.id)
  &&(!isolated.value||p.id===selected.value)&&(!selectionOnly.value||activeIds.value.has(p.id))),
  emitters:isolated.value?[]:doc.emitters.filter(e=>!selectionOnly.value||activeIds.value.has(e.id))}
})
function select(id,event={}){if(!project.value)return;const doc=project.value.document,ids=expandedSelection(doc.parts,[id],!!event.shiftKey),next=new Set(event.ctrlKey||event.metaKey||event.shiftKey?activeIds.value:[]);if((event.ctrlKey||event.metaKey||event.shiftKey)&&next.has(id))ids.forEach(id=>next.delete(id));else ids.forEach(id=>next.add(id));selectedIds.value=[...next];selected.value=next.has(id)?id:[...next][0]||'';}
function groupParts(ungroup=false){if(busy.value||!chosenParts.value.length)return;snapshot();const existing=new Set(project.value.document.parts.map(p=>p.group).filter(Boolean));let n=1;while(existing.has(__t("Группа ")+n))n++;const group=__t("Группа ")+n;for(const p of chosenParts.value)if(ungroup)delete p.group;else p.group=group;change()}
function isolate(){if(!part.value)return;isolated.value=!isolated.value;if(isolated.value){selectedIds.value=[part.value.id];focusPart();playing.value=false}else autoFrame()}
function dock(){if(busy.value||!chosenParts.value.length)return;try{const doc=project.value.document,target=dockTarget.value.startsWith('skin:')?skinBounds[dockTarget.value.slice(5)]:bounds(doc.parts.filter(p=>p.id===dockTarget.value),time.value);if(!target||target.min.some(n=>!Number.isFinite(n)))throw Error(__t("Выберите другую деталь для стыковки"));const copies=clone(chosenParts.value);dockParts(copies,target,faces[dockFace.value],time.value,Number(dockGap.value));snapshot();copies.forEach(copy=>Object.assign(doc.parts.find(p=>p.id===copy.id),copy));isolated.value=false;autoFrame();change()}catch(e){message.value=e.message}}
const part=computed(()=>project.value?.document.parts.find(p=>p.id===selected.value)),emitter=computed(()=>project.value?.document.emitters.find(p=>p.id===selected.value)),target=computed(()=>part.value||emitter.value)
const track=ref(null),grid=ref(true),snap=ref(.25),view=ref('perspective'),lockedAxis=ref(-1)
let camera=cameraFor('wings'),gizmos=[]
let texture,frame,timer,drag=null,hits=[],yaw=-.4,pitch=.1,zoom=1,lastTime=0
const undo=ref([]),redo=ref([])
function snapshot(){if(!project.value)return;undo.value.push(JSON.stringify(project.value.document));if(undo.value.length>80)undo.value.shift();redo.value=[]}
function change(){dirty.value=true;clearTimeout(timer);timer=setTimeout(()=>save().catch(()=>{}),900)}
function remember(){snapshot()}
function history(back){if(busy.value)return;const from=back?undo.value:redo.value,to=back?redo.value:undo.value;if(!from.length)return;to.push(JSON.stringify(project.value.document));project.value.document=JSON.parse(from.pop());const ids=new Set([...project.value.document.parts,...project.value.document.emitters].map(p=>p.id));selectedIds.value=selectedIds.value.filter(id=>ids.has(id));if(!ids.has(selected.value))selected.value=selectedIds.value[0]||[...ids][0]||'';if(!selectedIds.value.length&&selected.value)selectedIds.value=[selected.value];isolated.value=false;change()}
async function run(fn){if(busy.value)return;cancelDrag();busy.value=true;message.value='';try{return await fn()}catch(e){message.value=e.message}finally{busy.value=false}}
async function list(){projects.value=(await api.workshop('list')).projects}
async function open(p){await save();if(!p.document)p=(await api.workshop('open',{id:p.id})).project;project.value=clone(p);selected.value=p.document.parts[0]?.id||p.document.emitters[0]?.id||'';selectedIds.value=selected.value?[selected.value]:[];isolated.value=false;selectionOnly.value=false;hiddenIds.value=new Set();partSearch.value='';undo.value=[];redo.value=[];dirty.value=false;autoFrame();playing.value=false;time.value=0;await nextTick()}
async function create(category,template='basic'){await run(async()=>{await save();const data=await api.workshop('create',{category,template});await list();await open(data.project)})}
function autoFrame(){camera=cameraFor(project.value.document.category);yaw=camera.yaw;pitch=camera.pitch;zoom=1;view.value='perspective'}
function focusPart(){
 if(!target.value)return
 const selectedBounds=chosenParts.value.length?bounds(chosenParts.value,time.value):null
 if(selectedBounds){
  const {min,max}=selectedBounds
  const centre=min.map((n,i)=>(n+max[i])/2)
  centre[1]-=8
  camera={focus:centre,span:Math.max(8,...max.map((n,i)=>n-min[i]))*1.65}
 }else{
  camera={focus:[...target.value.position],span:24}
  camera.focus[1]-=8
 }
 zoom=1
}
function setView(value){view.value=value;const angles={front:[0,0],back:[Math.PI,0],left:[Math.PI/2,0],right:[-Math.PI/2,0],top:[0,Math.PI/2-.001],perspective:[-.4,.15]};[yaw,pitch]=angles[value]}
function stopDrag(){if(drag?.tool==='select'){const d=drag,l=Math.min(d.x,d.lastX),r=Math.max(d.x,d.lastX),t=Math.min(d.y,d.lastY),b=Math.max(d.y,d.lastY),box=canvas.value.getBoundingClientRect(),ratio=canvas.value.width/box.width,next=new Set(d.add?activeIds.value:[]);if(r-l>3||b-t>3)for(const h of hits){const xs=h.points.map(p=>p[0]/ratio+box.left),ys=h.points.map(p=>p[1]/ratio+box.top);if(Math.max(...xs)>=l&&Math.min(...xs)<=r&&Math.max(...ys)>=t&&Math.min(...ys)<=b)expandedSelection(project.value.document.parts,[h.id]).forEach(id=>next.add(id))}selectedIds.value=[...next];selected.value=[...next][0]||''}
 if(drag?.before&&drag.before!==JSON.stringify(project.value.document)){
  undo.value.push(drag.before)
  if(undo.value.length>80)undo.value.shift()
  redo.value=[]
  change()
 }
 drag=null
}
function cancelDrag(){
 if(drag?.before&&project.value)project.value.document=JSON.parse(drag.before)
 drag=null
}
function wheel(e){zoom=Math.max(.25,Math.min(7,zoom*Math.exp(-e.deltaY*.001)))}
async function importTexture(){if(!part.value)return;await run(async()=>{const {texture}=await api.workshop('textureImport');if(!texture)return;const d=clone(project.value.document);d.textures??=[];if(d.textures.length>=4)throw Error(__t("До 4 текстур в проекте. Сначала удалите неиспользуемую."));d.textures.push(texture);const p=d.parts.find(p=>p.id===part.value.id);p.surface={texture:texture.id,mode:'face',offset:[0,0],repeat:[1,1],speed:1};validateDocument(d);snapshot();project.value.document=d;change()})}
function setTexture(id){snapshot();if(!id)delete part.value.surface;else part.value.surface={texture:id,mode:'face',offset:[0,0],repeat:[1,1],speed:1};change()}
function dropTexture(id){if(project.value.document.parts.some(p=>p.surface?.texture===id)){message.value=__t("Эта текстура используется деталями. Сначала снимите её с них.");return}snapshot();project.value.document.textures=project.value.document.textures.filter(t=>t.id!==id);change()}
let saving=null
async function save(){clearTimeout(timer);if(drag?.before){timer=setTimeout(()=>save().catch(()=>{}),900);return}if(saving){await saving;if(dirty.value)return save();return}if(!project.value||!dirty.value)return;const p=clone(project.value);p.title=p.title.trim()||__t("Новая работа");dirty.value=false;saving=api.workshop('save',{id:p.id,title:p.title,document:validateDocument(p.document),localRevision:p.localRevision}).then(data=>{if(project.value?.id===p.id)project.value.localRevision=data.project.localRevision;const i=projects.value.findIndex(p=>p.id===data.project.id);if(i>=0)projects.value[i]=data.project;else projects.value.unshift(data.project)}).catch(e=>{dirty.value=true;message.value=e.message;throw e}).finally(()=>saving=null);return saving}
function titleForSubmission(title){
 const value=title.trim().toLocaleLowerCase()
 return value&&!['новая работа','new project'].includes(value)
}
async function deleteProject(entry, cloudCopy=false){
 if(!entry||busy.value)return
 const deleted=await run(async()=>{
  const text=entry.revision>0
   ?__t("Удалить проект с компьютера и из облака? Заявка на модерации будет отозвана.")
   :__t("Удалить локальный проект?")
  if(!confirm(`${entry.title}\n\n${text}`))return false
  if(project.value?.id===entry.id){
   clearTimeout(timer)
   if(saving)await saving
  }
  const local=project.value?.id===entry.id?project.value:projects.value.find(p=>p.id===entry.id)
  await api.workshop('delete',{id:entry.id,localRevision:local?.localRevision,
   ...(cloudCopy?{revision:entry.revision}:{})})
  if(project.value?.id===entry.id){
   clearTimeout(timer)
   dirty.value=false
   project.value=null
   selected.value=''
   selectedIds.value=[]
  }
  await list()
  return true
 })
 if(!deleted&&dirty.value&&!saving)change()
 if(deleted&&showCloud.value)await run(async()=>cloud.value=await api.workshop('cloud'))
}
async function sync(submit=false){
 if(submit&&!titleForSubmission(project.value.title)){
  message.value=__t("Введите название работы перед отправкой на модерацию.")
  titleInput.value?.focus()
  titleInput.value?.select()
  return
 }
 await run(async()=>{await save();if(submit){await api.workshop('submit',{id:project.value.id});message.value=__t("Отправлено на модерацию. После одобрения — в магазине, 30% продаж вам.");project.value.revision=(await api.workshop('open',{id:project.value.id})).project.revision}else{const data=await api.workshop('sync',{id:project.value.id});project.value.revision=data.project.revision;message.value=__t("Сохранено в облако")}await list()})}

function shapeType(type){snapshot();if(type==='box')delete part.value.shape;else part.value.shape={type:'polygon',points:shapePresets.dragon.map(p=>[...p])};change()}
function pivotToggle(){snapshot();if(part.value.pivot)delete part.value.pivot;else part.value.pivot=[0,0,0];change()}
function add(){snapshot();const p=makePart({anchor:project.value.document.category==='hat'?'head':'body',position:project.value.document.category==='hat'?[0,-9,0]:[0,0,3]});project.value.document.parts.push(p);selected.value=p.id;selectedIds.value=[p.id];change()}
function addEffect(){if(project.value.document.emitters.length>=8)return;snapshot();const e=makeEmitter();project.value.document.emitters.push(e);selected.value=e.id;selectedIds.value=[e.id];change()}
function duplicate(mirror=false){
 const doc=project.value.document
 const source=chosenParts.value
 if(!source.length)return
 if(doc.parts.length+source.length>256){
  message.value=__t("Лимит 256 деталей на проект.")
  return
 }
 const groups=new Map()
 const names=new Set(doc.parts.map(part=>part.group))
 const copies=source.map(original=>{
  const copy=clone(original)
  copy.id=crypto.randomUUID().replaceAll('-','')
  copy.name=(copy.name+__t(" копия")).slice(0,48)
  if(copy.group){
   if(!groups.has(copy.group)){
    let number=1, name
    do{name=__t("Группа ")+number++}while(names.has(name))
    names.add(name)
    groups.set(copy.group,name)
   }
   copy.group=groups.get(copy.group)
  }
  for(const frame of [copy,...(copy.animation.keys||[])]){
   if(mirror){
    frame.position[0]*=-1
    frame.rotation[1]*=-1
    frame.rotation[2]*=-1
   }else frame.position[0]=Math.min(64,frame.position[0]+2)
  }
  if(mirror){
   if(copy.pivot)copy.pivot[0]*=-1
   if(copy.shape)copy.shape.points=copy.shape.points.map(([x,y])=>[-x,y]).reverse()
   copy.animation.phase=(copy.animation.phase+180)%360
  }
  return copy
 })
 snapshot()
 doc.parts.push(...copies)
 selectedIds.value=copies.map(copy=>copy.id)
 selected.value=copies[0].id
 change()
}
function remove(){if(!chosen.value.length)return;snapshot();for(const key of ['parts','emitters'])project.value.document[key]=project.value.document[key].filter(p=>!activeIds.value.has(p.id));selected.value='';selectedIds.value=[];isolated.value=false;change()}
// Keep the bind pose intact. Editing between two keys creates a new pose.
function editable(p){
 if(!p?.animation?.keys)return p
 const a=p.animation,t=Math.floor(time.value/a.period%1*1000+.00001)%1000/1000
 const sample=pose(p,t*a.period)
 return new Proxy(p,{
   get(obj,key){return ['position','rotation','size'].includes(key)?sample[key]:obj[key]},
   set(obj,key,value){
     if(!['position','rotation','size'].includes(key)){obj[key]=value;return true}
     playing.value=false
     let k=a.keys.find(k=>k.t===t)
     if(!k){
       if(a.keys.length>=64){message.value=__t("Лимит 64 кадра на деталь");return true}
       a.keys.push(makeFrame(sample,t));a.keys.sort((x,y)=>x.t-y.t);k=a.keys.find(k=>k.t===t)
     }
     k[key]=sample[key]=value
     return true
   }
 })
}
const transform=computed(()=>editable(target.value))
function down(event){
 if(busy.value||!project.value)return;const r=canvas.value.getBoundingClientRect(),ratio=canvas.value.width/r.width,x=(event.clientX-r.left)*ratio,y=(event.clientY-r.top)*ratio;
 const handle=gizmos.find(g=>{const [ax,ay]=g.a,[bx,by]=g.b,t=Math.max(0,Math.min(1,((x-ax)*(bx-ax)+(y-ay)*(by-ay))/((bx-ax)**2+(by-ay)**2)));return Math.hypot(x-ax-t*(bx-ax),y-ay-t*(by-ay))<9*ratio});
 const orbit=event.button===2||mode.value==='orbit',pan=event.button===1||event.altKey;
 if(!orbit&&!pan&&!handle){const hit=[...hits].reverse().find(h=>{let inside=false;for(let i=0,j=h.points.length-1;i<h.points.length;j=i++){const a=h.points[i],b=h.points[j];if((a[1]>y)!==(b[1]>y)&&x<(b[0]-a[0])*(y-a[1])/(b[1]-a[1])+a[0])inside=!inside}return inside});if(hit){if(!activeIds.value.has(hit.id)||event.ctrlKey||event.metaKey||event.shiftKey)select(hit.id,event)}else{drag={tool:'select',x:event.clientX,y:event.clientY,lastX:event.clientX,lastY:event.clientY,add:event.ctrlKey||event.shiftKey};canvas.value.setPointerCapture(event.pointerId);return;}}
 if(!orbit&&!pan&&mode.value==='select')return;
 const tool=pan?'pan':orbit?'orbit':mode.value;drag={x:event.clientX,y:event.clientY,yaw,pitch,focus:[...camera.focus],tool,axis:handle?.axis??lockedAxis.value,unit:handle?.unit,ratio,scale:hits.scale,position:transform.value?[...transform.value.position]:null,size:part.value?[...transform.value.size]:null,rotation:part.value?[...transform.value.rotation]:null,members:chosen.value.map(editable).map(p=>({id:p.id,position:[...p.position]}))};
 if(!['pan','orbit'].includes(tool)){drag.before=JSON.stringify(project.value.document);playing.value=false}canvas.value.setPointerCapture(event.pointerId)
}
function move(e){if(!drag)return;if(drag.tool==='select'){drag.lastX=e.clientX;drag.lastY=e.clientY;return}const d=drag,dx=(e.clientX-d.x)*d.ratio,dy=(e.clientY-d.y)*d.ratio;
 if(d.tool==='orbit'){yaw=d.yaw+dx/d.ratio*.009;pitch=Math.max(-1.55,Math.min(1.55,d.pitch+dy/d.ratio*.007));return}
 const world=moveInView(dx/d.scale,dy/d.scale,d.yaw,d.pitch);
 if(d.tool==='pan'){camera.focus=d.focus.map((n,i)=>n-world[i]);return}
 if(!transform.value)return;const fine=e.shiftKey?.1:1,step=e.ctrlKey||e.metaKey?(snap.value?0:.25):snap.value;
 if(d.tool==='rotate'&&part.value){const axis=d.axis<0?1:d.axis;transform.value.rotation=d.rotation.map((n,i)=>i===axis?Math.max(-360,Math.min(360,snapValue(n+dx/d.ratio*.5*fine,step?15:0))):n)}
 else {const key=d.tool==='resize'?'size':'position',start=d[key];if(!start)return;transform.value[key]=start.map((n,i)=>{if(d.axis>=0&&i!==d.axis)return n;const delta=d.unit&&d.axis===i?axisDelta(dx,dy,d.unit):world[i];return Math.max(key==='size'?.1:-64,Math.min(key==='size'?48:64,snapValue(n+delta*fine,step)))})
 if(key==='position'&&d.members.length>1){const delta=transform.value.position.map((n,i)=>n-d.position[i]);for(const start of d.members){const p=chosen.value.map(editable).find(p=>p.id===start.id);if(p)p.position=[...start.position]}translateParts(chosen.value.map(editable),delta)}
 }
}
function drawGizmos(c){gizmos=[];if(!target.value||!hits.project||['orbit','select'].includes(mode.value))return;const ratio=c.width/c.getBoundingClientRect().width,ctx=c.getContext('2d'),point=[...transform.value.position];point[1]-=8;const origin=hits.project(point);
 for(let axis=0;axis<3;axis++){const unitPoint=[...point];unitPoint[axis]+=1;const unit=hits.project(unitPoint).map((n,i)=>n-origin[i]),length=Math.hypot(...unit);if(length<.1)continue;const end=origin.map((n,i)=>n+unit[i]/length*66*ratio);gizmos.push({axis,a:origin,b:end,unit});ctx.strokeStyle=axisColors[axis];ctx.fillStyle=axisColors[axis];ctx.lineWidth=(lockedAxis.value===axis?3:2)*ratio;ctx.beginPath();ctx.moveTo(...origin);ctx.lineTo(...end);ctx.stroke();ctx.beginPath();ctx.arc(...end,4*ratio,0,Math.PI*2);ctx.fill();ctx.font=`${11*ratio}px sans-serif`;ctx.fillText(['X','Y','Z'][axis],end[0]+7*ratio,end[1]+4*ratio)}
}
async function importFile(){await run(async()=>{await save();const data=await api.workshop('import');if(data.project){await list();await open(data.project)}})}
function key(e){if(busy.value||!project.value||['INPUT','SELECT','TEXTAREA'].includes(e.target.tagName)||e.target.isContentEditable)return;const k=e.key.toLowerCase(),ctrl=e.ctrlKey||e.metaKey;
 if(e.code==='Space'){e.preventDefault();playing.value=!playing.value;return}
 if(!ctrl&&e.code==='KeyI'&&part.value){e.preventDefault();track.value?.record();return}
 
 if(ctrl&&k==='d'){e.preventDefault();duplicate();return}
 if(ctrl&&k==='z'){e.preventDefault();history(!e.shiftKey);return}if(ctrl&&k==='s'){e.preventDefault();save();return}if(ctrl&&k==='a'){e.preventDefault();selectedIds.value=project.value.document.parts.map(p=>p.id);selected.value=selectedIds.value[0]||'';return}if(ctrl&&k==='g'){e.preventDefault();groupParts(e.shiftKey);return}
 if(!ctrl&&(k==='g'||k==='r'||(k==='s'&&e.shiftKey))){
  e.preventDefault()
  mode.value=k==='g'?'move':k==='r'?'rotate':'resize'
  return
 }
 if(['x','y','z'].includes(k)){const axis=['x','y','z'].indexOf(k);lockedAxis.value=lockedAxis.value===axis?-1:axis;if(drag?.before){drag.axis=lockedAxis.value;drag.unit=null}return}if(k==='f'){focusPart();return}if(e.key==='Home'){autoFrame();return}if(e.key==='Escape'){if(drag){cancelDrag();return}if(isolated.value){isolated.value=false;autoFrame()}lockedAxis.value=-1;drag=null;return}if(e.key==='Delete'||e.key==='Backspace'){e.preventDefault();remove();return}
 const directions={a:[-1,0,0],d:[1,0,0],w:[0,0,-1],s:[0,0,1],q:[0,1,0],e:[0,-1,0],arrowleft:[-1,0,0],arrowright:[1,0,0],arrowup:[0,-1,0],arrowdown:[0,1,0],pageup:[0,-1,0],pagedown:[0,1,0]};if(directions[k]&&chosen.value.length){e.preventDefault();snapshot();const step=(snap.value||.25)*(e.shiftKey?.1:1);translateParts(chosen.value.map(editable),directions[k].map(n=>n*step));playing.value=false;change()}}

function render(now){const dt=Math.min(.05,(now-lastTime)/1000);lastTime=now;if(playing.value)time.value+=dt;const c=canvas.value;if(c&&project.value){const r=c.getBoundingClientRect(),ratio=Math.min(devicePixelRatio,2),w=Math.round(r.width*ratio),h=Math.round(r.height*ratio);if(c.width!==w||c.height!==h){c.width=w;c.height=h}hits=renderSkin(c,texture,{yaw,pitch,extraFaces:workshopFaces(previewDocument.value,time.value),hideSkin:isolated.value,zoom,selected:[...activeIds.value],editor:camera,grid:grid.value?{step:1,extent:16,plane:view.value==='top'?'xz':'xy'}:null});drawGizmos(c);if(drag?.tool==='select'){const ctx=c.getContext('2d'),d=drag;ctx.fillStyle='#bba0ed18';ctx.strokeStyle='#bba0ed';ctx.lineWidth=ratio;ctx.fillRect((d.x-r.left)*ratio,(d.y-r.top)*ratio,(d.lastX-d.x)*ratio,(d.lastY-d.y)*ratio);ctx.strokeRect((d.x-r.left)*ratio,(d.y-r.top)*ratio,(d.lastX-d.x)*ratio,(d.lastY-d.y)*ratio)}}frame=requestAnimationFrame(render)}
onMounted(async()=>{texture=placeholderSkin();await run(list);api.call('cosmetics').then(data=>{if(!data.skin_url)return;const img=new Image();img.crossOrigin='anonymous';img.onload=()=>texture=img;img.src=data.skin_url}).catch(()=>{});frame=requestAnimationFrame(render);window.addEventListener('keydown',key)})
onUnmounted(()=>{cancelAnimationFrame(frame);clearTimeout(timer);window.removeEventListener('keydown',key);cancelDrag();save().catch(()=>{})})
</script>
<template>
<div class="workshop">
 <header class="ws-toolbar"><strong>{{__t("Мастерская")}}</strong><span v-if="project">{{dirty?__t("Сохраняем…"):__t("Черновик сохранён")}}</span><button @click="showCloud=!showCloud;run(async()=>cloud=await api.workshop('cloud'))"><Icon name="cloud" :size="15"/>{{__t("Облако и продажи")}}</button><button @click="importFile"><Icon name="download" :size="15"/>{{__t("Импорт")}}</button><button v-if="project" @click="run(async()=>{if(dirty&&!confirm(__t(&quot;Загрузить сохранённую версию и отменить текущие правки?&quot;)))return;const data=await api.workshop('open',{id:project.id});project=data.project;dirty=false;undo=[];redo=[];await list()})"><Icon name="refresh" :size="15"/>{{__t("Перезагрузить")}}</button><button v-if="project" @click="run(async()=>{await save();await api.workshop('export',{id:project.id})})"><Icon name="upload" :size="15"/>{{__t("Экспорт")}}</button></header>
 <p v-if="message" class="ws-message" role="status">{{message}}</p>
 <section v-if="showCloud" class="ws-cloud"><h3>{{__t("Автору — 30% продаж в ApexCoin")}}</h3><p v-if="cloud">{{__t("Продаж:")}} {{cloud.sales}} {{__t("· Начислено:")}} {{cloud.earned.toLocaleString(__locale())}} AC</p><div v-for="p in cloud?.projects" :key="p.id"><span>{{p.title}} {{__t("· облачная версия")}} {{p.revision}}</span><button @click="run(async()=>{if(project?.id===p.id&&dirty&&!confirm(__t(&quot;Заменить локальный черновик облачной версией?&quot;)))return;const local=projects.find(x=>x.id===p.id);const data=await api.workshop('pull',{id:p.id,localRevision:local?.localRevision});await list();project=null;await open(data.project)})">{{__t("Загрузить")}}</button><button class="ws-delete" :disabled="busy" @click="deleteProject(p,true)">{{__t("Удалить")}}</button></div><p v-for="s in cloud?.submissions" :key="s.id">{{s.title}} · {{ {pending:__t("На модерации"),approved:__t("В магазине"),rejected:__t("Отклонено")}[s.status] }} <span v-if="s.note">— {{s.note}}</span></p></section>
 <div class="ws-layout">
  <aside class="ws-projects"><label>{{__t("Новая работа")}}</label><div class="ws-types"><button v-for="(name,id) in categories" :key="id" @click="create(id)">{{name}}</button></div><button class="ws-dragon" @click="create('wings','dragon')"><Icon name="spark" :size="14"/>{{__t("Крылья дракона")}}</button><label>{{__t("Мои проекты")}}</label><button v-for="p in projects" :key="p.id" class="ws-project" :class="{active:project?.id===p.id}" @click="run(()=>open(p))"><strong>{{p.title}}</strong><small>{{categories[p.document?.category||p.category]}} · {{new Date(p.updated_at).toLocaleDateString(__locale())}}</small></button></aside>
  <template v-if="project"><section class="ws-center"><div class="ws-tools"><input ref="titleInput" :disabled="busy" v-model="project.title" maxlength="80" :aria-label='__t("Название проекта")' @input="change"><button class="ws-icon" :aria-label='__t("Отменить")' :title='__t("Отменить · Ctrl+Z")' :disabled="!undo.length" @click="history(true)"><Icon name="undo" :size="16"/></button><button class="ws-icon" :aria-label='__t("Повторить")' :title='__t("Повторить · Ctrl+Shift+Z")' :disabled="!redo.length" @click="history(false)"><Icon name="redo" :size="16"/></button><button class="ws-mode" :class="{active:mode==='select'}" @click="mode='select'">{{__t("Выделить")}}</button><button class="ws-mode" :class="{active:mode==='orbit'}" @click="mode='orbit'"><Icon name="compass" :size="15"/>{{__t("Обзор")}}</button><button class="ws-mode" :class="{active:mode==='move'}" @click="mode='move'"><Icon name="move" :size="15"/>{{__t("Двигать")}}</button><button class="ws-mode" :class="{active:mode==='resize'}" :disabled="!part" @click="mode='resize'">{{__t("Размер")}}</button><button class="ws-mode" :class="{active:mode==='rotate'}" :disabled="!part" @click="mode='rotate'">{{__t("Поворот")}}</button></div><div class="ws-viewbar"><select :aria-label='__t("Ракурс")' :value="view" @change="setView($event.target.value)"><option value="perspective">{{__t("Перспектива")}}</option><option value="front">{{__t("Спереди")}}</option><option value="back">{{__t("Сзади")}}</option><option value="left">{{__t("Слева")}}</option><option value="right">{{__t("Справа")}}</option><option value="top">{{__t("Сверху")}}</option></select><label>{{__t("Ось")}}<select v-model.number="lockedAxis"><option :value="-1">{{__t("Свободно")}}</option><option v-for="(axis,index) in ['X','Y','Z']" :key="axis" :value="index">{{axis}}</option></select></label><button :class="{active:grid}" @click="grid=!grid">{{__t("Сетка")}}</button><label>{{__t("Привязка")}}<select v-model.number="snap"><option :value="0">{{__t("Выкл.")}}</option><option :value=".25">{{__t("¼ пикселя")}}</option><option :value=".5">{{__t("½ пикселя")}}</option><option :value="1">{{__t("1 пиксель")}}</option><option :value="2">{{__t("2 пикселя")}}</option></select></label><button :class="{active:isolated}" :disabled="!part" @click="isolate">{{isolated?__t("Вся сборка"):__t("Только деталь")}}</button><span v-if="chosen.length>1">{{__t("Выбрано:")}} {{chosen.length}}</span><button :disabled="chosenParts.length<2" @click="groupParts()">{{__t("Группа")}}</button><button :disabled="!chosenParts.some(p=>p.group)" @click="groupParts(true)">{{__t("Разгруппировать")}}</button><button :title='__t("Весь предмет · Home")' @click="autoFrame">{{__t("Вписать")}}</button><button :disabled="!target" :title='__t("Выбранная деталь · F")' @click="focusPart">{{__t("К детали")}}</button></div><div class="ws-viewport"><canvas ref="canvas" @pointerdown="down" @pointermove="move" @pointerup="stopDrag" @pointercancel="cancelDrag" @contextmenu.prevent @wheel.prevent="wheel"></canvas><span class="ws-hint">{{__t("G — двигать · R — поворот · Shift+S — размер · Shift — точнее · ПКМ — обзор")}}</span></div><MotionTrack ref="track" v-if="part&&!busy" :key="part.id" :part="part" :parts="chosenParts" :time="time" :playing="playing" @seek="playing=false;time=$event" @snapshot="snapshot" @change="change"/><div class="ws-timeline"><button class="ws-icon" :aria-label="playing?__t(&quot;Пауза&quot;):__t(&quot;Воспроизвести&quot;)" :title="playing?__t(&quot;Пауза&quot;):__t(&quot;Воспроизвести&quot;)" @click="playing=!playing"><Icon :name="playing?'pause':'play'" :size="15"/></button><input type="range" min="0" :max="part?.animation.period??60" step="0.001" :value="time%(part?.animation.period??60)" @input="playing=false;time=+$event.target.value" :aria-label='__t("Время анимации")' @change="playing=false"><output>{{Number(time).toFixed(1)}} {{__t("с")}}</output></div><footer><button class="ws-delete" :disabled="busy" @click="deleteProject(project)"><Icon name="trash" :size="15"/>{{__t("Удалить проект")}}</button><button :disabled="busy" @click="sync()"><Icon name="cloud" :size="15"/>{{__t("В облако")}}</button><button class="primary" :disabled="busy" @click="sync(true)"><Icon name="send" :size="15"/>{{__t("На модерацию")}}</button></footer></section>
  <aside class="ws-inspector"><div class="ws-section-head"><strong>{{__t("Детали ·")}} {{project.document.parts.length}}/256</strong><button class="ws-icon" :title='__t("Добавить деталь")' :aria-label='__t("Добавить деталь")' :disabled="project.document.parts.length>=256" @click="add"><Icon name="plus" :size="16"/></button></div><div class="ws-outliner-tools"><input v-model="partSearch" type="search" :aria-label='__t("Поиск деталей")' :placeholder='__t("Поиск деталей")'><button :class="{active:selectionOnly}" :aria-pressed="selectionOnly" @click="selectionOnly=!selectionOnly">{{__t("Только выбранное")}}</button></div><div class="ws-parts"><div v-for="p in visibleParts" :key="p.id" class="ws-part-row"><button :key="p.id" :class="{active:activeIds.has(p.id)}" @click="select(p.id,$event)"><i :style="{background:p.color}"></i>{{p.name}}<small v-if="p.group" class="ws-group">{{p.group}}</small></button><button class="ws-visibility" :aria-pressed="!hiddenIds.has(p.id)" :aria-label="`${__t(hiddenIds.has(p.id)?'Показать':'Скрыть')} ${p.name}`" @click="togglePart(p.id)"><Icon :name="hiddenIds.has(p.id)?'eye-off':'eye'" :size="13"/></button></div><button v-for="(e,i) in project.document.emitters" :key="e.id" :class="{active:selected===e.id}" @click="select(e.id,$event)">{{__t("✦ Эффект")}} {{i+1}}</button></div><button :disabled="project.document.emitters.length>=8" @click="addEffect"><Icon name="spark" :size="14"/>{{__t("Эффект")}}</button>
   <fieldset :disabled="busy" v-if="target" class="ws-properties" @focusin="remember" @change="change"><template v-if="part"><section class="ws-dock"><strong>{{__t("Разместить / состыковать")}}</strong><select v-model="dockTarget"><optgroup :label='__t("На скин")'><option value="skin:head">{{__t("Голова")}}</option><option value="skin:body">{{__t("Тело")}}</option><option value="skin:leftArm">{{__t("Левая рука")}}</option><option value="skin:rightArm">{{__t("Правая рука")}}</option><option value="skin:legs">{{__t("Ноги")}}</option></optgroup><optgroup :label='__t("К детали")'><option v-for="p in project.document.parts.filter(p=>!activeIds.has(p.id))" :key="p.id" :value="p.id">{{p.name}}</option></optgroup></select><select v-model.number="dockFace"><option v-for="(face,i) in faces" :key="i" :value="i">{{face.title}}</option></select><label>{{__t("Зазор")}}<input type="number" v-model.number="dockGap" min="-8" max="8" step=".25"></label><button @click="dock">{{__t("Разместить")}}</button></section><label>{{__t("Форма")}}<select :value="part.shape?'polygon':'box'" @change="shapeType($event.target.value)"><option value="box">{{__t("Куб")}}</option><option value="polygon">{{__t("Свой контур")}}</option></select></label><ShapeEditor v-if="part.shape" v-model="part.shape.points" @start="remember" @change="change"/><label>{{__t("Название")}}<input v-model="part.name" maxlength="48"></label><label>{{__t("Крепление")}}<select v-model="part.anchor"><option value="body">{{__t("Тело")}}</option><option value="head">{{__t("Голова")}}</option></select></label></template><template v-if="emitter"><label>{{__t("Эффект")}}<select v-model="emitter.kind"><option value="orbit">{{__t("Орбита")}}</option><option value="rise">{{__t("Восходящий")}}</option><option value="snow">{{__t("Снег")}}</option><option value="spark">{{__t("Искры")}}</option></select></label><label>{{__t("Частиц")}}<input type="number" v-model.number="emitter.count" min="1" max="8"></label><label>{{__t("Радиус")}}<input type="number" v-model.number="emitter.radius" min="0" max="32" step=".5"></label><label>{{__t("Скорость")}}<input type="number" v-model.number="emitter.speed" min=".1" max="5" step=".1"></label></template><label>{{__t("Цвет")}}<input type="color" v-model="target.color"></label><template v-for="(name,key) in {position:__t(&quot;Позиция&quot;),size:__t(&quot;Размер&quot;),rotation:__t(&quot;Поворот&quot;)}" :key="key"><VectorControl v-if="transform[key]" :model-value="transform[key]" :label="name" :min="key==='size'?.1:key==='rotation'?-360:-64" :max="key==='size'?48:key==='rotation'?360:64" :step="key==='rotation'?1:(snap||.1)" @start="remember" @update:model-value="transform[key]=$event" @change="change"/></template><template v-if="part"><button @click="pivotToggle">{{part.pivot?__t("Обычная ось вращения"):__t("Настроить шарнир")}}</button><VectorControl v-if="part.pivot" v-model="part.pivot" :label='__t("Шарнир относительно центра")' :min="-64" :max="64" :step="snap||.1" @start="remember" @change="change"/><section class="ws-textures"><strong>{{__t("Текстура")}}</strong><select :value="part.surface?.texture||''" @change="setTexture($event.target.value)"><option value="">{{__t("Без текстуры")}}</option><option v-for="t in project.document.textures||[]" :key="t.id" :value="t.id">{{t.name}} · {{t.frames.length>1?'GIF':'PNG'}}</option></select><button :disabled="busy" @click="importTexture"><Icon name="download" :size="14"/>PNG / GIF</button><template v-if="part.surface"><label>{{__t("Наложение")}}<select v-model="part.surface.mode" @change="change"><option value="face">{{__t("Картинка на каждой грани")}}</option><option value="box">{{__t("Развёртка куба")}}</option></select></label><div class="ws-texture-uv" v-for="(name,key) in {repeat:__t(&quot;Повтор&quot;),offset:__t(&quot;Смещение&quot;)}" :key="key"><span>{{name}}</span><input v-for="i in [0,1]" :key="i" type="number" v-model.number="part.surface[key][i]" :aria-label="`${name} ${i?'V':'U'}`" :min="key==='repeat'?.1:-8" max="8" step=".1" @change="change"></div><label>{{__t("Скорость GIF")}}<input type="range" v-model.number="part.surface.speed" min=".1" max="4" step=".1" @change="change"></label></template><button v-for="t in (project.document.textures||[]).filter(t=>!project.document.parts.some(p=>p.surface?.texture===t.id))" :key="t.id" @click="dropTexture(t.id)">{{__t("Удалить")}} {{t.name}}</button></section><label>{{__t("Непрозрачность")}}<input type="range" v-model.number="part.opacity" min=".05" max="1" step=".05"></label><strong>{{__t("Анимация")}}</strong><label>{{__t("Ось")}}<select v-model.number="part.animation.axis"><option :value="0">X</option><option :value="1">Y</option><option :value="2">Z</option></select></label><label>{{__t("Размах")}}<input type="number" v-model.number="part.animation.amplitude" min="0" max="180"></label><label>{{__t("Период, с")}}<input type="number" v-model.number="part.animation.period" min=".25" max="60" step=".25"></label><label>{{__t("Фаза")}}<input type="number" v-model.number="part.animation.phase" min="-360" max="360"></label><div class="ws-actions"><button @click="duplicate()"><Icon name="copy" :size="14"/>{{__t("Копия")}}</button><button @click="duplicate(true)"><Icon name="mirror" :size="14"/>{{__t("Зеркало")}}</button></div></template><button class="ws-delete" @click="remove"><Icon name="trash" :size="14"/>{{__t("Удалить")}}</button></fieldset>
  </aside></template><div v-else class="ws-empty"><Icon name="grid" :size="36"/><h2>{{__t("Выбери проект или шаблон")}}</h2></div>
 </div>
</div>
</template>
<style scoped>
.ws-group{margin-left:auto;font-size:9px;color:#a598b5;max-width:85px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}

.ws-dock{display:flex;flex-direction:column;gap:7px;padding:8px 0 12px;border-bottom:1px solid #ffffff12}.ws-dock strong{font-size:11px}.ws-dock select{font-size:11px}.ws-dock label{display:flex;align-items:center;gap:8px;font-size:11px}

.workshop .ws-dragon{font-size:10px;white-space:normal;line-height:14px}

.ws-viewbar{display:flex;align-items:center;flex-wrap:wrap;gap:6px;padding:7px 12px;border-bottom:1px solid #ffffff0c}.ws-viewbar select{width:auto;max-width:130px;font-size:10px;padding:5px;height:26px}.ws-viewbar label{display:flex;align-items:center;gap:6px;font-size:10px;color:#8f829e}.workshop .ws-viewbar button{font-size:10px;min-height:26px;padding:3px 7px}.ws-textures{padding:10px 0;border-block:1px solid #ffffff10;display:flex;flex-direction:column;gap:8px}.ws-textures>strong{font-size:11px}.ws-textures label{display:flex;flex-direction:column;gap:6px}.ws-texture-uv{display:flex;align-items:center;gap:5px}.ws-texture-uv span{min-width:60px;font-size:10px;color:#9f92ad}.ws-texture-uv input{width:60px;padding:5px}.ws-textures select{font-size:11px}

.workshop{--ws-line:#ffffff12;min-width:0;color:#e8e4ef}.workshop button{display:inline-flex;align-items:center;justify-content:center;gap:7px;min-height:32px;background:#211b29;color:#c8bdd5;border:1px solid #ffffff12;border-radius:6px;padding:6px 10px;font-size:12px;font-weight:400;line-height:18px;white-space:nowrap;cursor:pointer}.workshop button:hover{background:#2c2336;color:#e4d7f0;border-color:#a98bc44d}.workshop button.active{background:#382a47;color:#dfc9f3;border-color:#9c7abd55}.workshop button:disabled{opacity:.4;cursor:default}.workshop input,.workshop select{min-width:0;color:inherit;background:#0e0d12;border:1px solid #ffffff16;border-radius:5px;padding:7px;width:100%;box-sizing:border-box}.ws-toolbar{display:flex;align-items:center;flex-wrap:wrap;gap:8px;min-height:36px;margin-bottom:12px}.ws-toolbar strong{font-size:20px;margin-right:auto}.ws-toolbar span{font-size:11px;color:#8f899a}.ws-layout{display:grid;grid-template-columns:166px minmax(280px,1fr) 230px;height:calc(100vh - 180px);min-height:450px;max-height:800px;border:1px solid var(--ws-line);border-radius:10px;overflow:hidden;background:#111015}.ws-projects{padding:12px;border-right:1px solid var(--ws-line);display:flex;flex-direction:column;gap:6px;min-height:0;overflow:auto}.ws-projects>label{color:#8f899a;font-size:11px;margin:6px 0}.ws-types{display:grid;grid-template-columns:1fr 1fr;gap:5px;margin-bottom:12px}.ws-types button{font-size:11px;padding:6px;min-height:32px;white-space:normal;line-height:14px}.workshop .ws-project{display:block;text-align:left;width:100%}.ws-project strong,.ws-project small{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.ws-project small{font-size:10px;color:#8f899a;margin-top:5px}.ws-center{min-height:0;display:flex;flex-direction:column;min-width:0}.ws-tools{flex-wrap:wrap;display:flex;align-items:center;gap:6px;padding:10px 12px;border-bottom:1px solid var(--ws-line)}.ws-tools input{flex:1;width:90px;height:32px;background:transparent;border-color:transparent;padding:6px 2px}.ws-tools input:focus{border-color:#9c7abd55;background:#18131e;padding-left:8px}.workshop .ws-icon{width:32px;min-width:32px;height:32px;padding:7px;background:transparent;border-color:transparent}.workshop .ws-icon:hover{background:#ffffff08;border-color:#ffffff12}.workshop .ws-icon:disabled{opacity:.22}.workshop .ws-mode{font-size:11px}.workshop .ws-icon+ .ws-mode{margin-left:6px}.ws-viewport{position:relative;flex:1;min-height:100px;background:radial-gradient(ellipse at 50% 40%,#32283f55,transparent 65%);overflow:hidden}.ws-grid{position:absolute;inset:65% -50% -70%;background-image:linear-gradient(#ffffff08 1px,transparent 1px),linear-gradient(90deg,#ffffff08 1px,transparent 1px);background-size:28px 28px;transform:perspective(200px) rotateX(60deg);pointer-events:none}.ws-viewport canvas{position:absolute;width:100%;height:100%;touch-action:none}.ws-hint{position:absolute;bottom:12px;left:0;right:0;text-align:center;font-size:10px;color:#777080;pointer-events:none}.ws-timeline{display:flex;align-items:center;gap:8px;padding:10px;border-top:1px solid var(--ws-line)}.ws-timeline input{flex:1;accent-color:#bba0ed}.ws-timeline output{font-size:11px;min-width:40px}.ws-center footer{display:flex;justify-content:flex-end;gap:8px;padding:10px;border-top:1px solid var(--ws-line)}.workshop .primary{background:#765496;border-color:#ab87cb55;color:#f1e7fc}.workshop .primary:hover{background:#8661a8}.ws-inspector{border-left:1px solid var(--ws-line);padding:10px;min-height:0;overflow:auto;font-size:11px}.ws-section-head{display:flex;align-items:center;justify-content:space-between;margin-bottom:7px}.ws-parts{max-height:150px;overflow:auto;display:flex;flex-direction:column;gap:3px;margin-bottom:7px}.ws-parts button{justify-content:flex-start;text-align:left;font-size:11px;min-height:28px;border-color:transparent;background:transparent;padding:4px 8px;overflow:hidden;text-overflow:ellipsis}.ws-parts i{display:inline-block;width:8px;height:8px;border-radius:2px;margin-right:8px}.ws-properties{border:0;padding:0;min-width:0;margin-inline:0;display:flex;flex-direction:column;gap:10px;margin-top:15px}.ws-properties>label{display:flex;flex-direction:column;gap:5px;color:#aaa1b7}.ws-properties input[type=color]{height:30px;padding:2px}.ws-vector{display:flex;gap:4px}.ws-vector label{flex:1;min-width:0;font-size:9px}.ws-vector input{padding:6px 3px;margin-top:3px}.ws-actions{display:flex;gap:5px}.ws-actions button{flex:1;font-size:11px;padding:6px 8px}.workshop .ws-delete{color:#b88b9c;background:transparent;border-color:transparent;justify-content:flex-start;padding-left:8px}.workshop .ws-delete:hover{color:#e1a6bb;background:#a44c6814;border-color:#a44c6826}.ws-empty{grid-column:span 2;display:flex;flex-direction:column;align-items:center;justify-content:center;color:#8f899a;font-size:12px}.ws-empty h2{color:#e8e4ef;font-size:20px}.ws-message{padding:10px;background:#a77bdd14;border-radius:6px;font-size:12px}.ws-cloud{padding:16px;margin-bottom:12px;background:#1a1721;border-radius:8px;font-size:12px}.ws-cloud>div{display:flex;justify-content:space-between;align-items:center;gap:10px;margin:5px 0}@media(max-width:1050px){.ws-layout{grid-template-columns:130px minmax(220px,1fr) 195px}.ws-tools{flex-wrap:wrap}.ws-toolbar span{display:none}}
.ws-outliner-tools{display:grid;gap:6px;margin:6px 0}
.ws-part-row{display:flex;align-items:stretch}
.ws-part-row>button:first-child{min-width:0;flex:1}
.ws-part-row .ws-visibility{flex:none;width:30px;padding:4px}
.ws-visibility[aria-pressed="false"]{opacity:.55}
.workshop .ws-tools{flex-wrap:wrap}
.workshop .ws-tools>input{flex:1 1 175px}
.workshop .ws-empty{background:#121017}
</style>
