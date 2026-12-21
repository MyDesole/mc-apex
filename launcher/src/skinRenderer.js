// Orthographic textured cuboids: no WebGL contexts or animation loops per gallery card.
const rect=(x,y,w,h)=>[x,y,w,h]
export function boxFaces(x,y,z,w,h,d,u,v,tw,th,td,layer=false){
  const vertices=[[x,y,z],[x+w,y,z],[x+w,y+h,z],[x,y+h,z],[x,y,z+d],[x+w,y,z+d],[x+w,y+h,z+d],[x,y+h,z+d]]
  return [
    [[0,1,2,3],rect(u+td,v+td,tw,th),.94],
    [[5,4,7,6],rect(u+td+tw+td,v+td,tw,th),.65],
    [[4,0,3,7],rect(u,v+td,td,th),.7],
    [[1,5,6,2],rect(u+td+tw,v+td,td,th),.78],
    [[4,5,1,0],rect(u+td,v,tw,td),1],
    [[3,2,6,7],rect(u+td+tw,v,tw,td),.58],
  ].map(([indices,uv,light])=>({points:indices.map(i=>vertices[i]),uv,light,layer}))
}
function part(x,y,z,w,h,d,u,v,pad=0){return boxFaces(x-pad,y-pad,z-pad,w+pad*2,h+pad*2,d+pad*2,u,v,w,h,d,pad>0)}
export function skinFaces(legacy=false,slim=false){
  const arm=slim&&!legacy?3:4
  const faces=[...part(-4,-16,-4,8,8,8,0,0),...part(-4,-8,-2,8,12,4,16,16),...part(-4-arm,-8,-2,arm,12,4,40,16),...part(4,-8,-2,arm,12,4,legacy?40:32,legacy?16:48),...part(-4,4,-2,4,12,4,0,16),...part(0,4,-2,4,12,4,legacy?0:16,legacy?16:48),...part(-4,-16,-4,8,8,8,32,0,.24)]
  if(!legacy)faces.push(...part(-4,-8,-2,8,12,4,16,32,.18),...part(-4-arm,-8,-2,arm,12,4,40,32,.18),...part(4,-8,-2,arm,12,4,48,48,.18),...part(-4,4,-2,4,12,4,0,32,.18),...part(0,4,-2,4,12,4,0,48,.18))
  return faces
}
export function placeholderSkin(){
  const skin=document.createElement('canvas');skin.width=skin.height=64
  const c=skin.getContext('2d');c.clearRect(0,0,64,64)
  // Opaque base layer, transparent jacket/hat layers, so real skins can replace this without a jump.
  c.fillStyle='#755f99';c.fillRect(0,0,32,16);c.fillRect(0,16,64,16);c.fillRect(16,48,32,16)
  c.fillStyle='#b48b71';c.fillRect(0,0,32,16);c.fillRect(40,20,16,12);c.fillRect(32,52,16,12)
  c.fillStyle='#3e3030';c.fillRect(0,0,32,8);c.fillRect(8,8,8,2);c.fillRect(24,8,8,8)
  c.fillStyle='#28232f';c.fillRect(0,16,16,16);c.fillRect(16,48,16,16)
  c.fillStyle='#e7e2ee';c.fillRect(9,11,2,1);c.fillRect(13,11,2,1)
  c.fillStyle='#38313f';c.fillRect(10,11,1,1);c.fillRect(13,11,1,1)
  c.fillStyle='#8c5e52';c.fillRect(11,14,2,1)
  c.fillStyle='#4b3b64';c.fillRect(20,25,8,7)
  return skin
}
const faceTiles=new WeakMap()
function tile(texture,uv,light){let cache=faceTiles.get(texture);if(!cache){cache=new Map();faceTiles.set(texture,cache)}const key=uv.join(',')+':'+light;if(cache.has(key))return cache.get(key);const [u,v,w,h]=uv,canvas=document.createElement('canvas');canvas.width=w;canvas.height=h;const c=canvas.getContext('2d');c.drawImage(texture,u,v,w,h,0,0,w,h);if(light<1){c.globalCompositeOperation='source-atop';c.fillStyle=`rgba(0,0,0,${1-light})`;c.fillRect(0,0,w,h)}cache.set(key,canvas);return canvas}
export function renderSkin(canvas,texture,{yaw=-.38,pitch=.12,slim=false,extraFaces=[],zoom=1,selected=null,hideSkin=false,editor=null,grid=null}={}){
  const ctx=canvas.getContext('2d'),width=canvas.width,height=canvas.height
  ctx.clearRect(0,0,width,height);ctx.imageSmoothingEnabled=false
  const cy=Math.cos(yaw),sy=Math.sin(yaw),cp=Math.cos(pitch),sp=Math.sin(pitch)
  const project=([x,y,z])=>{const rx=x*cy+z*sy,rz=-x*sy+z*cy;return[rx,y*cp-rz*sp,y*sp+rz*cp]}
  const faces=[...(hideSkin?[]:skinFaces(texture.height===32,slim)),...extraFaces].map(face=>({...face,points:face.points.map(project)}))
  const extent=faces.flatMap(f=>f.points),minX=Math.min(...extent.map(p=>p[0])),maxX=Math.max(...extent.map(p=>p[0])),minY=Math.min(...extent.map(p=>p[1])),maxY=Math.max(...extent.map(p=>p[1]))
  const scale=editor?Math.min(width/(editor.span*1.25),height/editor.span)*zoom:extraFaces.length?Math.min(width/55,height/44)*zoom:Math.min(width*.82/(maxX-minX),height*.92/(maxY-minY)),offsetX=extraFaces.length?width/2:width/2-(minX+maxX)/2*scale,offsetY=extraFaces.length?height*.46:height/2-(minY+maxY)/2*scale
  const focus=editor?project(editor.focus):[0,0,0]
  const screen=v=>{const p=project(v);return [(editor?width/2:offsetX)+(p[0]-focus[0])*scale,(editor?height/2:offsetY)+(p[1]-focus[1])*scale]}
  if(grid&&editor){ctx.lineWidth=1;const origin=editor.focus.map(n=>Math.round(n/grid.step)*grid.step),extent=grid.extent||16;for(let n=-extent;n<=extent;n+=grid.step){for(let axis=0;axis<2;axis++){const a=[...origin],b=[...origin],dim=grid.plane==='xy'?1:2;a[0]+=(axis===0?n:-extent);b[0]+=(axis===0?n:extent);a[dim]+=(axis===0?-extent:n);b[dim]+=(axis===0?extent:n);const p=screen(a),q=screen(b);ctx.beginPath();ctx.moveTo(...p);ctx.lineTo(...q);ctx.strokeStyle=n===0?'#b39ac244':'#b39ac21a';ctx.stroke()}}}
  const hits=[];hits.project=screen;hits.scale=scale
  // Smaller z is closer to the viewer. Layer faces participate in the same depth sort.
  faces.sort((a,b)=>b.points.reduce((n,p)=>n+p[2],0)-a.points.reduce((n,p)=>n+p[2],0))
  for(const face of faces){
    const p=face.points.map(v=>[(editor?width/2:offsetX)+(v[0]-focus[0])*scale,(editor?height/2:offsetY)+(v[1]-focus[1])*scale])
    const cross=(p[1][0]-p[0][0])*(p[p.length-1][1]-p[0][1])-(p[1][1]-p[0][1])*(p[p.length-1][0]-p[0][0])
    if(cross<=.001)continue
    if(face.color&&!face.textureImage){ctx.globalAlpha=face.opacity??1;ctx.beginPath();ctx.moveTo(...p[0]);for(let i=1;i<p.length;i++)ctx.lineTo(...p[i]);ctx.closePath();ctx.fillStyle=face.color;ctx.fill();if((Array.isArray(selected)?selected.includes(face.id):face.id===selected)&&face.outline!==false){ctx.strokeStyle='#eee4ff';ctx.lineWidth=1.5;ctx.stroke()}ctx.globalAlpha=1;if(face.id)hits.push({id:face.id,points:p});continue}
    if(face.textureImage&&face.uvPoints){const ctxImage=face.textureImage,uv=face.uvPoints.map(([u,v])=>[u*ctxImage.width,v*ctxImage.height]),u1=uv[1][0]-uv[0][0],v1=uv[1][1]-uv[0][1],u2=uv[2][0]-uv[0][0],v2=uv[2][1]-uv[0][1],det=u1*v2-u2*v1;if(Math.abs(det)>1e-8){const x1=p[1][0]-p[0][0],y1=p[1][1]-p[0][1],x2=p[2][0]-p[0][0],y2=p[2][1]-p[0][1],a=(x1*v2-x2*v1)/det,b=(y1*v2-y2*v1)/det,c=(u1*x2-u2*x1)/det,d=(u1*y2-u2*y1)/det;ctx.save();ctx.globalAlpha=face.opacity??1;ctx.beginPath();ctx.moveTo(...p[0]);for(let i=1;i<p.length;i++)ctx.lineTo(...p[i]);ctx.closePath();ctx.clip();ctx.transform(a,b,c,d,p[0][0]-a*uv[0][0]-c*uv[0][1],p[0][1]-b*uv[0][0]-d*uv[0][1]);ctx.drawImage(ctxImage,0,0);ctx.restore()}if(face.id)hits.push({id:face.id,points:p});continue}
    const [u,v,w,h]=face.uv
    ctx.save();ctx.globalAlpha=face.opacity??1;ctx.beginPath();ctx.moveTo(...p[0]);for(let i=1;i<p.length;i++)ctx.lineTo(...p[i]);ctx.closePath();ctx.clip()
    ctx.transform((p[1][0]-p[0][0])/w,(p[1][1]-p[0][1])/w,(p[p.length-1][0]-p[0][0])/h,(p[p.length-1][1]-p[0][1])/h,p[0][0],p[0][1])
    ctx.drawImage(tile(face.textureImage||texture,face.uv,face.light),0,0,w,h)
    ctx.restore()
    if(face.id){hits.push({id:face.id,points:p});if((Array.isArray(selected)?selected.includes(face.id):face.id===selected)&&face.outline!==false){ctx.beginPath();ctx.moveTo(...p[0]);for(let i=1;i<p.length;i++)ctx.lineTo(...p[i]);ctx.closePath();ctx.strokeStyle='#eee4ff';ctx.lineWidth=1.5;ctx.stroke()}}
  }
  return hits
}
