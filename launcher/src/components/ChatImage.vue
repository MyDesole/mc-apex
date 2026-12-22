<script setup>
import {ref,onMounted,onUnmounted} from 'vue'
const props=defineProps({attachment:Object}), src=ref(''), el=ref(), failed=ref(false), viewer=ref()
const windowOpen=()=>window.apex.openSite("/messages")
const observer=new IntersectionObserver(async ([entry])=>{
  if(!entry.isIntersecting)return
  observer.disconnect()
  try{
    const a=props.attachment,url=new URL(a.url,'https://mc-apex.ru')
    src.value=url.origin==='https://mc-apex.ru'&&url.pathname.startsWith('/storage/')?url.href:await window.apex.call('chatImage',{id:a.id})
  }catch{failed.value=true}
})
onMounted(()=>observer.observe(el.value))
onUnmounted(()=>observer.disconnect())
</script>
<template>
<button ref="el" class="chat-photo" @click="failed?windowOpen():src&&viewer.showModal()"><img v-if="src" :src="src" @error="failed=true;src=''" :alt="attachment.name"><span v-else>{{failed?attachment.name:'…'}}</span></button>
<dialog ref="viewer" @click="viewer.close()"><img v-if="src" :src="src" :alt="attachment.name"></dialog>
</template>
<style scoped>
.chat-photo{display:block;width:min(320px,40vw);height:184px;background:#0002;border-radius:8px;overflow:hidden;cursor:zoom-in;margin-top:8px}
img{width:100%;height:100%;object-fit:contain}
dialog{background:transparent;padding:0;border:0;cursor:zoom-out;max-width:90vw;height:85vh;margin:auto}
dialog::backdrop{background:#080610e6}
</style>
