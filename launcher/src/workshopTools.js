export const axes=['X','Y','Z']
export const axisColors=['#e59aa7','#9ed2b0','#96bce8']
export const snapValue=(n,step=0)=>Math.round(n/(step||.01))*(step||.01)
export function axisDelta(dx,dy,vector){const len=vector[0]**2+vector[1]**2;return len<.01?0:(dx*vector[0]+dy*vector[1])/len}
export function projectPoint([x,y,z],yaw,pitch){const cy=Math.cos(yaw),sy=Math.sin(yaw),cp=Math.cos(pitch),sp=Math.sin(pitch),rx=x*cy+z*sy,rz=-x*sy+z*cy;return[rx,y*cp-rz*sp,y*sp+rz*cp]}
export function cameraFor(category){return category==='hat'?{focus:[0,-15,0],span:22,yaw:-.35,pitch:.1}:category==='cape'?{focus:[0,-2,3],span:37,yaw:Math.PI-.3,pitch:.1}:category==='wings'?{focus:[0,-2,3],span:45,yaw:Math.PI-.3,pitch:.1}:{focus:[0,-1,0],span:45,yaw:-.4,pitch:.1}}
export function moveInView(dx,dy,yaw,pitch){const cy=Math.cos(yaw),sy=Math.sin(yaw),cp=Math.cos(pitch),sp=Math.sin(pitch);return[dx*cy+dy*sp*sy,dy*cp,dx*sy-dy*sp*cy]}
export function frameIndex(texture,seconds,speed=1){const total=texture.frames.reduce((n,f)=>n+f.duration,0);let t=((seconds*1000*speed)%total+total)%total;for(let i=0;i<texture.frames.length;i++){if(t<texture.frames[i].duration)return i;t-=texture.frames[i].duration}return 0}
