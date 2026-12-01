<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { paintAttack, paintCast } from './petBattleEffects.js'

const props = defineProps({
  element: String,
  species: String,
  source: { type: String, required: true },
  target: { type: String, required: true },
  ultimate: Boolean,
  duration: { type: Number, required: true },
})
const canvas = ref(null)
let frame
let observer

onMounted(() => {
  const node = canvas.value
  const scene = node.parentElement
  const context = node.getContext('2d')
  if (!context) return

  const still = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  let size, from, to
  function measure() {
    const box = scene.getBoundingClientRect()
    size = { width: box.width, height: box.height }
    const ratio = Math.min(1.5, window.devicePixelRatio || 1)
    node.width = Math.round(box.width * ratio)
    node.height = Math.round(box.height * ratio)
    context.setTransform(ratio, 0, 0, ratio, 0, 0)

    function anchor(side) {
      const pet = scene.querySelector(`[data-fx-fighter="${side}"]`)?.getBoundingClientRect()
      if (!pet) return { x: box.width / 2, y: box.height * .65 }
      return { x: pet.left + pet.width / 2 - box.left, y: pet.top + pet.height * .59 - box.top }
    }
    from = anchor(props.source)
    to = anchor(props.target)
    if (still) render(.62)
  }

  function render(time) {
    context.clearRect(0, 0, size.width, size.height)
    const geometry = { from, to, ...size }
    if (props.species) paintAttack(context, props.species, geometry, time)
    else paintCast(context, props, geometry, time)
  }

  measure()
  observer = new ResizeObserver(measure)
  observer.observe(scene)
  if (still) return

  let started
  function tick(now) {
    started ??= now
    const time = Math.min(1, (now - started) / props.duration)
    render(time)
    if (time < 1) frame = requestAnimationFrame(tick)
  }
  frame = requestAnimationFrame(tick)
})

onBeforeUnmount(() => {
  cancelAnimationFrame(frame)
  observer?.disconnect()
})
</script>

<template>
  <canvas ref="canvas" class="pb-fx-layer" :data-element="element" :data-species="species" :data-ultimate="ultimate" aria-hidden="true" />
</template>

<style scoped>
.pb-fx-layer {
  position:absolute;
  inset:0;
  width:100%;
  height:100%;
  z-index:2!important;
  pointer-events:none;
}
</style>
