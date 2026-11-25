import { renderSkin3d } from '@/utils/skinRender3d.js'
const cache=new Map()
let queue=Promise.resolve()
export function rankingSkin(skin,key){
  if(cache.has(key))return cache.get(key)
  const task=queue.then(async()=>{
    const frame=await renderSkin3d(skin,{width:150,height:210,pose:'walking'})
    return frame?.toDataURL() ?? null
  })
  queue=task.catch(()=>null)
  cache.set(key,task)
  if(cache.size>90)cache.delete(cache.keys().next().value)
  return task
}
