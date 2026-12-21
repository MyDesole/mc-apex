export function pose(part,time){
  const a=part.animation, keys=a.keys
  if(!keys?.length){
    const rotation=[...part.rotation]
    rotation[a.axis]+=Math.sin(time*2*Math.PI/a.period+a.phase*Math.PI/180)*a.amplitude
    return {...part,rotation}
  }
  const t=(time/a.period%1+1)%1
  let i=keys.findIndex(k=>k.t>t)
  if(i<0)i=0
  const left=keys[(i+keys.length-1)%keys.length],right=keys[i]
  let f=(t-left.t+(t<left.t?1:0))/(right.t-left.t+(i===0?1:0))
  if(left.ease==='smooth')f=f*f*(3-2*f)
  if(left.ease==='hold')f=0
  const result={...part}
  for(const field of ['position','rotation','size'])result[field]=left[field].map((v,j)=>v+(right[field][j]-v)*f)
  return result
}
export function frame(p,t,ease='smooth'){
  return {t,ease,position:[...p.position],rotation:[...p.rotation],size:[...p.size]}
}
