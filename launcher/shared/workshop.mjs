import {frame} from './motion.mjs'
import {validPolygon,triangulate,dragonParts} from './geometry.mjs'
export const categories={wings:'Крылья',hat:'Головной убор',cape:'Плащ',aura:'Аура'}
const fail=()=>{throw new Error('Некорректный проект мастерской')}
export function validateDocument(input){
 if(!input||JSON.stringify(input).length>480000||![1,2,3].includes(input.version)||!categories[input.category]||!Array.isArray(input.parts)||input.parts.length>256||!Array.isArray(input.emitters)||input.emitters.length>8)fail()
 const number=(n,min,max)=>typeof n==='number'&&Number.isFinite(n)&&n>=min&&n<=max
 const vector=(v,min,max)=>Array.isArray(v)&&v.length===3&&v.every(n=>number(n,min,max))
 const color=c=>typeof c==='string'&&/^#[a-f0-9]{6}$/i.test(c)
 const textures=input.textures||[];if(!Array.isArray(textures)||textures.length>4)fail();let bytes=0;const textureIds=new Set();
 for(const t of textures){if(typeof t.id!=='string'||!/^[-\w]{1,48}$/.test(t.id)||textureIds.has(t.id)||typeof t.name!=='string'||t.name.length>64||!Number.isInteger(t.width)||!Number.isInteger(t.height)||!number(t.width,1,128)||!number(t.height,1,128)||!Array.isArray(t.frames)||!t.frames.length||t.frames.length>16)fail();textureIds.add(t.id);let duration=0;for(const f of t.frames){if(!Number.isInteger(f.duration)||!number(f.duration,20,60000)||typeof f.pixels!=='string'||!/^[A-Za-z0-9+/]*={0,2}$/.test(f.pixels)||f.pixels.length!==4*Math.ceil(t.width*t.height*4/3))fail();let raw;try{raw=atob(f.pixels)}catch{fail()}if(raw.length!==t.width*t.height*4)fail();bytes+=raw.length;duration+=f.duration}if(duration>60000)fail()}if(bytes>262144)fail();
 const ids=new Set(),identity=p=>{if(typeof p.id!=='string'||!/^[-\w]{1,48}$/.test(p.id)||ids.has(p.id))fail();ids.add(p.id)}
 const parts=input.parts.map(p=>{identity(p);const a=p.animation;
 if(a?.keys!==undefined){
   if(!Array.isArray(a.keys)||a.keys.length<1||a.keys.length>64)fail()
   a.keys.forEach((k,i)=>{
     if(!k||!number(k.t,0,.999999)||i&&a.keys[i-1].t>=k.t||!['smooth','linear','hold'].includes(k.ease)||
       !vector(k.position,-64,64)||!vector(k.rotation,-360,360)||!vector(k.size,.1,48))fail()
   })
 }
 if(typeof p.name!=='string'||!p.name.length||p.name.length>48||!['head','body'].includes(p.anchor)||!vector(p.position,-64,64)||!vector(p.size,.1,48)||!vector(p.rotation,-360,360)||!color(p.color)||!number(p.opacity,.05,1)||!a||!Number.isInteger(a.axis)||!number(a.axis,0,2)||!number(a.amplitude,0,180)||!number(a.period,.25,60)||!number(a.phase,-360,360))fail();if(p.group!==undefined&&(typeof p.group!=="string"||!p.group.trim()||p.group.length>48))fail();const shape=p.shape,pivot=p.pivot;if(shape&&(shape.type!=='polygon'||!validPolygon(shape.points)))fail();if(shape){try{triangulate(shape.points)}catch{fail()}}if(pivot&&!vector(pivot,-64,64))fail();const surface=p.surface;if(surface&&(!textureIds.has(surface.texture)||!['face','box'].includes(surface.mode)||!Array.isArray(surface.offset)||surface.offset.length!==2||!surface.offset.every(n=>number(n,-8,8))||!Array.isArray(surface.repeat)||surface.repeat.length!==2||!surface.repeat.every(n=>number(n,.1,8))||!number(surface.speed,.1,4)))fail();return {...(p.group?{group:p.group}:{}),...(shape?{shape:{type:"polygon",points:shape.points.map(p=>[...p])}}:{}),...(pivot?{pivot:[...pivot]}:{}),...(surface?{surface:{texture:surface.texture,mode:surface.mode,offset:[...surface.offset],repeat:[...surface.repeat],speed:surface.speed}}:{}),id:p.id,name:p.name,anchor:p.anchor,position:[...p.position],size:[...p.size],rotation:[...p.rotation],color:p.color,opacity:p.opacity,animation:{axis:a.axis,amplitude:a.amplitude,period:a.period,phase:a.phase,...(a.keys?{keys:a.keys.map(k=>frame(k,k.t,k.ease))}:{})}}})
 ids.clear();const emitters=input.emitters.map(e=>{identity(e);if(!['orbit','rise','snow','spark'].includes(e.kind)||!color(e.color)||!Number.isInteger(e.count)||!number(e.count,1,8)||!number(e.radius,0,32)||!number(e.speed,.1,5)||!vector(e.position,-64,64))fail();return{id:e.id,kind:e.kind,color:e.color,count:e.count,radius:e.radius,speed:e.speed,position:[...e.position]}})
 return {version:parts.some(p=>p.shape||p.pivot)?3:textures.length?2:input.version,category:input.category,parts,emitters,...(textures.length?{textures:JSON.parse(JSON.stringify(textures))}:{})}
}
export function makePart(overrides={}){return {id:crypto.randomUUID().replaceAll('-',''),name:'Деталь',anchor:'body',position:[0,0,3],size:[4,4,1],rotation:[0,0,0],color:'#bba0ed',opacity:1,animation:{axis:1,amplitude:0,period:3,phase:0},...overrides}}
export function makeEmitter(){return{id:crypto.randomUUID().replaceAll('-',''),kind:'orbit',color:'#cbb5ff',count:6,radius:12,speed:1,position:[0,0,0]}}
export function template(category,style='basic'){
 if(category==='wings'&&style==='dragon')return {version:3,category,parts:dragonParts(makePart),emitters:[]}
 const d={version:1,category,parts:[],emitters:[]}
 if(category==='wings')for(const side of [-1,1])for(let n=0;n<6;n++)d.parts.push(makePart({name:`Перо ${side<0?'Л':'П'}${n+1}`,position:[side*(5+n*1.6),2+n*1.3,4],size:[2,12-n,1],rotation:[0,side*20,side*(-28+n*5)],color:n%2?'#ddd0ff':'#8c69be',animation:{axis:1,amplitude:side<0?15:15,period:3,phase:side<0?180:0}}))
 if(category==='hat'){d.parts.push(makePart({name:'Обод',anchor:'head',position:[0,-8,0],size:[9,1,9]}));for(let n=0;n<5;n++)d.parts.push(makePart({name:`Зубец ${n+1}`,anchor:'head',position:[-4+n*2,-10,-4],size:[1,3,1],color:'#eee3ff'}))}
 if(category==='cape')for(let n=0;n<7;n++)d.parts.push(makePart({name:`Полоса ${n+1}`,position:[0,1+n*2,3.5+n*.25],size:[10,2,1],color:n%2?'#6c4a99':'#bba0ed',animation:{axis:0,amplitude:4,period:3,phase:n*18}}))
 if(category==='aura')d.emitters.push(makeEmitter())
 return d
}
