<script setup>
import { computed, ref, watch } from 'vue'
const props = defineProps({ user: Object, size: {type: Number, default: 36} })
const failed = ref(false)
const url = computed(() => {
  const value = props.user?.avatar_url
  if (!value) return null
  try { const u = new URL(value, 'https://mc-apex.ru'); return u.origin === 'https://mc-apex.ru' ? u.href : null } catch { return null }
})
watch(url, () => failed.value = false)
</script>
<template><span class="avatar" :style="{width:size+'px',height:size+'px'}"><img v-if="url && !failed" :src="url" alt="" decoding="async" @error="failed = true"><span v-else>{{ user?.username?.slice(0,1)?.toUpperCase() || 'A' }}</span></span></template>
