<script setup>
import { liteMode } from '@/composables/core/useLiteMode.js'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { loadSkin, renderSkinFront } from '@/utils/minecraftSkin.js'
import { rankingSkin } from '@/utils/rankingSkin.js'
import AvatarFrameDecor from '@/components/players/AvatarFrameDecor.vue'
import { frameById } from '@/data/players/profileCustomization.js'
const props=defineProps({ player:{ type:Object,required:true } })
const host=ref(null), figure=ref(null), avatarFailed=ref(false)
const cosmeticFrame=computed(()=>frameById(props.player.avatar_frame))
const frameStyle=computed(()=>{const f=cosmeticFrame.value;if(!f || f.id==='default' || f.decor?.image)return {};return {background:f.gradient || f.color,'--ranking-frame-glow':f.color || '#c4a5eb'}})
let observer, alive=true
async function load(){
  observer?.disconnect()
  const skin=await loadSkin(props.player.id,props.player.skin_version)
  if(!alive || !skin)return
  const flat=renderSkinFront(skin.image,{model:skin.model,scale:4})
  figure.value=flat.toDataURL()
  if(liteMode.value)return
  const frame=await rankingSkin(skin,`${props.player.id}@${props.player.skin_version ?? 0}`)
  if(alive && !liteMode.value && frame)figure.value=frame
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
    <span v-else class="ranking-visual__frame" :class="{ 'ranking-visual__frame--custom': cosmeticFrame && cosmeticFrame.id !== 'default', 'ranking-visual__frame--artwork': cosmeticFrame?.decor?.image, 'ranking-visual__frame--glow':cosmeticFrame?.glow }" :style="frameStyle">
      <AvatarFrameDecor :frame="player.avatar_frame" :size="46" />
      <img v-if="player.avatar_url && !avatarFailed" class="ranking-visual__avatar" :src="player.avatar_url" :alt="`Аватар ${player.username}`" width="40" height="40" loading="lazy" @error="avatarFailed=true" />
      <span v-else class="ranking-visual__letter" aria-hidden="true">{{ player.username?.charAt(0).toUpperCase() }}</span>
    </span>
  </span>
</template>
<style scoped>
.ranking-visual{width:70px;height:91px;display:grid;place-items:center;filter:drop-shadow(0 6px 7px #02010a66)}.ranking-visual__skin{width:65px;height:91px;object-fit:contain}
.ranking-visual__frame{position:relative;display:grid;place-items:center;box-sizing:border-box;width:46px;height:46px;border-radius:10px;padding:3px;background:#cab1ec44;isolation:isolate}.ranking-visual__frame--glow{box-shadow:0 0 14px var(--ranking-frame-glow,#c4a5eb)}.ranking-visual__frame--artwork{padding:0;background:transparent;box-shadow:none}.ranking-visual__avatar,.ranking-visual__letter{width:100%;height:100%;object-fit:cover;border-radius:7px;min-width:0;min-height:0}.ranking-visual__letter{display:grid;place-items:center;background:#392c50;color:#e8d9f9;font-size:22px}.ranking-visual__frame--artwork .ranking-visual__avatar,.ranking-visual__frame--artwork .ranking-visual__letter{border-radius:50%}
@media(max-width:760px){.ranking-visual{width:55px}.ranking-visual__skin{width:55px}}
@media(max-width:640px){.ranking-visual{width:48px;height:78px}.ranking-visual__skin{width:49px;height:81px}}
</style>
