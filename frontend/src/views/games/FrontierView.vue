<script setup>
import { onMounted, onUnmounted, useTemplateRef } from 'vue'
import markup from '@/game/frontier/board.html?raw'
import { mountFrontier } from '@/game/frontier/board.js'
import '@/game/frontier/board.css'

const host = useTemplateRef('host')
let dispose
onMounted(() => { dispose = mountFrontier(host.value.firstElementChild) })
onUnmounted(() => dispose?.())
</script>

<template>
  <main class="frontier-page">
    <div ref="host" v-html="markup"></div>
  </main>
</template>

<style scoped>
.frontier-page{width:min(1120px,100%);margin:18px auto;padding-inline:12px}
</style>
