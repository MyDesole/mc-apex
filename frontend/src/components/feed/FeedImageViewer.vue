<script setup>
import { nextTick, onBeforeUnmount, useTemplateRef, watch } from 'vue'
const props = defineProps({ modelValue: Boolean, attachment: { type: Object, required: true } })
const emit = defineEmits(['update:modelValue'])
const dialog = useTemplateRef('dialog')
function close() { emit('update:modelValue', false) }
watch(() => props.modelValue, async open => {
  if (!open) { dialog.value?.close(); return }
  await nextTick()
  if (props.modelValue && dialog.value && !dialog.value.open) dialog.value.showModal()
}, { immediate: true })
onBeforeUnmount(() => dialog.value?.close())
</script>
<template>
  <Teleport to="body"><dialog ref="dialog" class="feed-image-viewer" aria-label="Просмотр фотографии" @cancel.prevent="close" @click="$event.target === dialog && close()"><button type="button" class="feed-image-viewer__close" aria-label="Закрыть фотографию" autofocus @click="close">×</button><img :src="attachment.url" :alt="attachment.name || 'Фотография из публикации'"><p v-if="attachment.name">{{ attachment.name }}</p></dialog></Teleport>
</template>
<style>
.feed-image-viewer{position:fixed;inset:0;margin:auto;padding:48px 16px 16px;width:100vw;max-width:100vw;height:100dvh;max-height:100dvh;border:0;background:transparent;color:#e5e2eb;overflow:auto;text-align:center}.feed-image-viewer::backdrop{background:#08060df2}.feed-image-viewer[open]{display:flex;flex-direction:column;justify-content:center;align-items:center;gap:12px}.feed-image-viewer>img{display:block;max-width:100%;max-height:calc(100dvh - 110px);width:auto;height:auto;object-fit:contain;min-height:0;flex-shrink:1}.feed-image-viewer>p{margin:0;font:12px var(--font-body,system-ui);color:#b4a9bd;overflow-wrap:anywhere;max-width:80vw}.feed-image-viewer__close{position:fixed;right:20px;top:16px;width:36px;height:36px;border:1px solid #62566e;border-radius:6px;background:#211b2a;color:#eee;font:28px/1 system-ui;cursor:pointer}.feed-image-viewer__close:focus-visible{outline:2px solid #bba1dd;outline-offset:3px}
</style>
