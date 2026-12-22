<script setup>
import {ref,onMounted,onUnmounted,nextTick} from 'vue'
import {renderSkin,placeholderSkin} from '../../../../launcher/src/skinRenderer.js'
import {workshopFaces} from '../../../../launcher/src/workshopRenderer.js'
import {api as http} from '@/services/core/api.js'
const rows=ref([]),selected=ref(null),canvas=ref(null),price=ref(200000),note=ref(''),error=ref(''),busy=ref(false),filter=ref('pending')
let frame,texture,yaw=-.4,drag=null
async function load(){try{const data=await http.get('/admin/workshop');rows.value=data.submissions}catch(e){error.value=e.response?.data?.message||e.message}}
async function select(row){selected.value=row;note.value=row.note||'';price.value=row.price||200000;await nextTick()}
async function review(status){if(busy.value)return;busy.value=true;error.value='';try{await http.put('/admin/workshop/'+selected.value.id,{status,price:price.value,note:note.value});selected.value=null;await load()}catch(e){error.value=e.response?.data?.message||e.message}finally{busy.value=false}}
async function archive(){
  const work=selected.value
  if(busy.value||work?.status!=='approved'||!confirm(`Удалить «${work.title}» из магазина? У владельцев косметика останется.`))return
  busy.value=true
  error.value=''
  try{
    await http.delete('/admin/workshop/'+work.id)
    if(selected.value?.id===work.id)selected.value=null
    await load()
  }catch(e){error.value=e.response?.data?.message||e.message}
  finally{busy.value=false}
}
function draw(now){if(canvas.value&&selected.value){const c=canvas.value,r=c.getBoundingClientRect();c.width=Math.round(r.width*devicePixelRatio);c.height=Math.round(r.height*devicePixelRatio);renderSkin(c,texture,{yaw,extraFaces:workshopFaces(selected.value.document,now/1000)})}frame=requestAnimationFrame(draw)}
onMounted(()=>{texture=placeholderSkin();load();frame=requestAnimationFrame(draw)})
onUnmounted(()=>cancelAnimationFrame(frame))
</script>
<template><section class="workshop-review"><header><h2>Мастерская игроков</h2><select v-model="filter"><option value="pending">На модерации</option><option value="approved">Одобрено</option><option value="rejected">Отклонено</option></select><button class="review-button" @click="load">Обновить</button></header><p v-if="error" role="alert">{{error}}</p><div class="review-layout"><div><button v-for="row in rows.filter(r=>r.status===filter)" :key="row.id" class="review-row" @click="select(row)"><strong>{{row.title}}</strong><span>{{row.author}} · {{row.category}}</span></button><p v-if="!rows.some(r=>r.status===filter)">Работ пока нет.</p></div><div v-if="selected" class="review-detail"><h3>{{selected.title}} · {{selected.author}}</h3><canvas ref="canvas" @pointerdown="drag={x:$event.clientX,yaw};$event.target.setPointerCapture($event.pointerId)" @pointermove="drag&&(yaw=drag.yaw+($event.clientX-drag.x)*.01)" @pointerup="drag=null"></canvas><p>{{selected.document.parts.length}} деталей · {{selected.document.emitters.length}} эффектов · автору 30%</p><template v-if="selected.status==='pending'"><label>Цена в ApexCoin<input type="number" v-model.number="price" min="10000" max="10000000"></label><label>Комментарий автору<textarea v-model="note" maxlength="2000"></textarea></label><div><button class="review-button review-button--danger" :disabled="busy" @click="review('rejected')">Отклонить</button><button class="review-button review-button--primary" :disabled="busy||price<10000" @click="review('approved')">Одобрить и добавить в магазин</button></div></template><template v-else><p v-if="selected.note">{{selected.note}}</p><button v-if="selected.status==='approved'" class="review-button review-button--danger" :disabled="busy" @click="archive">Удалить из магазина</button></template></div><p v-else>Выберите работу для просмотра.</p></div></section></template>
<style scoped>
.review-button{min-height:34px;padding:7px 12px;border:1px solid #ffffff16;border-radius:6px;background:#211b29;color:#cbbfd9;font-size:12px;line-height:18px;font-weight:500;cursor:pointer;transition:background-color .14s,border-color .14s}.review-button:hover{background:#2c2336;border-color:#a98bc44d}.review-button:focus-visible{outline:2px solid #b99ad6;outline-offset:3px}.review-button:disabled{opacity:.4;cursor:default}.review-button--primary{background:#765496;color:#f1e7fc;border-color:#ab87cb55}.review-button--primary:hover{background:#8661a8}.review-button--danger{background:transparent;color:#c48a9c}.review-button--danger:hover{background:#a44c6814;border-color:#a44c6826}.workshop-review header{display:flex;align-items:center;gap:12px}.workshop-review h2{margin-right:auto}.review-layout{display:grid;grid-template-columns:260px minmax(0,1fr);gap:20px;margin-top:20px}.review-row{width:100%;display:flex;flex-direction:column;align-items:flex-start;gap:8px;margin-bottom:8px;padding:14px;background:#ffffff06;border:1px solid #ffffff12;border-radius:8px;color:inherit;cursor:pointer}.review-row span{color:#999;font-size:12px}.review-detail canvas{display:block;width:100%;height:420px;touch-action:none;background:radial-gradient(ellipse,#44325544,transparent 70%)}.review-detail label{display:flex;flex-direction:column;gap:7px;margin:12px 0}.review-detail input,.review-detail textarea{background:#ffffff08;color:inherit;padding:10px;border:1px solid #ffffff16;border-radius:5px}.review-detail textarea{min-height:80px}.review-detail button{padding:10px;margin-right:8px}.workshop-review select,.workshop-review header button{background:#25202f;color:inherit;border:1px solid #ffffff12;border-radius:5px;padding:8px}
</style>
