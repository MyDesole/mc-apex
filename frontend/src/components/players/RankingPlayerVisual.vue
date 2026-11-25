<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { loadSkin, renderSkinFront } from '@/utils/minecraftSkin.js'
import { rankingSkin } from '@/utils/rankingSkin.js'
const props=defineProps({ player:{ type:Object,required:true } })
const host=ref(null), figure=ref(null), avatarFailed=ref(false)
let observer, alive=true
async function load(){
  observer?.disconnect()
  const skin=await loadSkin(props.player.id,props.player.skin_version)
  if(!alive || !skin)return
  const flat=renderSkinFront(skin.image,{model:skin.model,scale:4})
  figure.value=flat.toDataURL()
  const frame=await rankingSkin(skin,`${props.player.id}@${props.player.skin_version ?? 0}`)
  if(alive && frame)figure.value=frame
}
onMounted(()=>{
  if(!('IntersectionObserver' in window)){load();return}
  observer=new IntersectionObserver(entries=>{if(entries.some(e=>e.isIntersecting))load()},{rootMargin:'160px'})
  observer.observe(host.value)
})
onUnmounted(()=>{alive=false;observer?.disconnect()})
</script>
<template>
  <span ref="host" class="ranking-visual">
    <img v-if="figure" class="ranking-visual__skin" :src="figure" :alt="`Скин ${player.username} в позе шага`" width="150" height="210" />
    <img v-else-if="player.avatar_url && !avatarFailed" class="ranking-visual__avatar" :src="player.avatar_url" :alt="`Аватар ${player.username}`" width="54" height="54" loading="lazy" @error="avatarFailed=true" />
    <span v-else class="ranking-visual__letter" aria-hidden="true">{{ player.username?.charAt(0).toUpperCase() }}</span>
  </span>
</template>
<style scoped>
.ranking-visual{width:70px;height:91px;display:grid;place-items:center;filter:drop-shadow(0 6px 7px #02010a66)}.ranking-visual__skin{width:65px;height:91px;object-fit:contain}.ranking-visual__avatar{width:54px;height:54px;object-fit:cover;border-radius:11px;border:1px solid #cab1ec55}.ranking-visual__letter{display:grid;place-items:center;width:46px;height:46px;background:#392c50;border-radius:10px;color:#e8d9f9;font-size:22px}
@media(max-width:760px){.ranking-visual{width:55px}.ranking-visual__skin{width:55px}}
@media(max-width:500px){.ranking-visual{width:43px;height:78px}.ranking-visual__skin{width:49px;height:81px}.ranking-visual__avatar{width:37px;height:37px}.ranking-visual__letter{width:37px;height:37px}}
</style>
