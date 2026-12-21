<script setup>
/**
 * Голова игрока: лицо скина (своего или из Minecraft), иначе
 * аватарка сайта, иначе первая буква ника.
 */
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { loadSkin, renderSkinHead } from '@/utils/minecraftSkin.js'

const props = defineProps({
  user: { type: Object, required: true },
  size: { type: Number, default: 34 },
  lazy: Boolean,
})

const portrait = ref(null)
const skinHead = ref('')
const visible = ref(!props.lazy)
let observer

onMounted(() => {
  if (!props.lazy || typeof IntersectionObserver === 'undefined') {
    visible.value = true
    return
  }

  observer = new IntersectionObserver(entries => {
    if (entries.some(entry => entry.isIntersecting)) {
      observer.disconnect()
      visible.value = true
    }
  })
  observer.observe(portrait.value)
})

onBeforeUnmount(() => observer?.disconnect())

watch(
  () => [visible.value, props.user.id, props.user.minecraft_username, props.user.skin_version],
  async ([ready, id, minecraftUsername, skinVersion], _, onCleanup) => {
    skinHead.value = ''
    if (!ready || (!minecraftUsername && !skinVersion)) return

    let stale = false
    onCleanup(() => { stale = true })
    const skin = await loadSkin(id, skinVersion)
    if (skin && !stale) skinHead.value = renderSkinHead(skin.image, 64).toDataURL()
  },
  { immediate: true },
)
</script>

<template>
  <span
      ref="portrait"
      class="player-head"
      :class="{ 'player-head--skin': skinHead }"
      :style="{ width: `${size}px`, height: `${size}px`, fontSize: `${Math.round(size * 0.42)}px` }"
  >
    <img v-if="skinHead" :src="skinHead" :alt="user.username" />
    <img v-else-if="user.avatar_url" :src="user.avatar_url" :alt="user.username" />
    <slot v-else name="placeholder">{{ user.username?.charAt(0).toUpperCase() || '?' }}</slot>
  </span>
</template>

<style scoped>
.player-head {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  overflow: hidden;

  color: #fff;
  background: linear-gradient(135deg, #3b3550, #1d1a27);
  border-radius: 6px;

  font-weight: 800;
}

.player-head img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

/* Пиксели скина не размываем */
.player-head--skin img {
  image-rendering: pixelated;
}
</style>
