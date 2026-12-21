import {pose} from '../shared/motion.mjs'
import {polygonFaces} from '../shared/geometry.mjs'
import {frameIndex} from './workshopTools.js'
import {boxFaces} from './skinRenderer.js'
function rotate(point,angles){let[x,y,z]=point;for(let axis=2;axis>=0;axis--){const a=angles[axis]*Math.PI/180,c=Math.cos(a),s=Math.sin(a);if(axis===0)[y,z]=[y*c-z*s,y*s+z*c];if(axis===1)[x,z]=[x*c+z*s,-x*s+z*c];if(axis===2)[x,y]=[x*c-y*s,x*s+y*c]}return[x,y,z]}
const images=new Map(),fingerprints=new WeakMap()
function fingerprint(frame){let hash=fingerprints.get(frame);if(hash===undefined){hash=2166136261;for(let i=0;i<frame.pixels.length;i++)hash=Math.imul(hash^frame.pixels.charCodeAt(i),16777619)>>>0;fingerprints.set(frame,hash)}return hash}
function material(texture,surface,time,faceUV,size){
 const index=frameIndex(texture,time,surface.speed),frame=texture.frames[index],key=texture.id+':'+index+':'+fingerprint(frame)+':'+texture.width+':'+texture.height+':'+JSON.stringify(surface)+':'+faceUV.join(',')+':'+size.join(',')
 if(images.has(key))return images.get(key)
 const source=globalThis.document.createElement('canvas');source.width=texture.width;source.height=texture.height;const c=source.getContext('2d'),rgba=Uint8ClampedArray.from(atob(frame.pixels),v=>v.charCodeAt(0));c.putImageData(new ImageData(rgba,texture.width,texture.height),0,0)
 const canvas=globalThis.document.createElement('canvas');canvas.width=canvas.height=128;const ctx=canvas.getContext('2d');ctx.imageSmoothingEnabled=false
 const pattern=ctx.createPattern(source,'repeat'),[w,h,d]=size,atlas=[2*(w+d),h+d];let uv=surface.mode==='box'?[faceUV[0]/atlas[0],faceUV[1]/atlas[1],faceUV[2]/atlas[0],faceUV[3]/atlas[1]]:[0,0,1,1]
 ctx.save();ctx.scale(128/(texture.width*uv[2]*surface.repeat[0]),128/(texture.height*uv[3]*surface.repeat[1]));ctx.translate(-(uv[0]+surface.offset[0])*texture.width,-(uv[1]+surface.offset[1])*texture.height);ctx.fillStyle=pattern;ctx.fillRect((uv[0]+surface.offset[0])*texture.width,(uv[1]+surface.offset[1])*texture.height,texture.width*uv[2]*surface.repeat[0],texture.height*uv[3]*surface.repeat[1]);ctx.restore()
 images.set(key,canvas);if(images.size>192)images.delete(images.keys().next().value);return canvas
}
export function workshopFaces(document,time=0){
 const faces=[]
 for(const raw of document.parts){const part=pose(raw,time),[w,h,d]=part.size,angles=part.rotation;const pos=[...part.position];pos[1]-=8
  for(const f of (part.shape?polygonFaces(part.shape.points,part.size).map(f=>({...f,uv:[d,d,w,h],light:1})):boxFaces(-w/2,-h/2,-d/2,w,h,d,0,0,w,h,d))){const texture=part.surface&&(document.textures||[]).find(t=>t.id===part.surface.texture),image=texture?material(texture,part.surface,time,f.uv,part.size):null;faces.push({...f,id:part.id,color:part.color,opacity:part.opacity,...(image?{textureImage:image,uv:[0,0,128,128]}:{}),points:f.points.map(v=>rotate(v.map((n,i)=>n-(part.pivot?.[i]||0)),angles).map((n,i)=>n+pos[i]+(part.pivot?.[i]||0)))})}
 }
 for(const e of document.emitters)for(let i=0;i<e.count;i++){const t=time*e.speed+i*2*Math.PI/e.count,r=e.radius;let x=Math.cos(t)*r,y=Math.sin(t*.7)*2,z=Math.sin(t)*r;if(e.kind==='rise')y=-(t*4%20);if(e.kind==='snow')y=t*3%24-16;if(e.kind==='spark'){x*=Math.sin(t);z*=Math.sin(t);y=-Math.abs(Math.sin(t))*12}const p=[x+e.position[0],y+e.position[1]-8,z+e.position[2]];for(const f of boxFaces(-.25,-.25,-.25,.5,.5,.5,0,0,1,1,1))faces.push({...f,color:e.color,opacity:.8,points:f.points.map(v=>v.map((n,j)=>n+p[j]))})}
 return faces
}
