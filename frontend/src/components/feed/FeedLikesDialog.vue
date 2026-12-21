<script setup>
import { nextTick, onBeforeUnmount, ref, useTemplateRef, watch } from 'vue'
import { feedApi } from '@/services/feed/feed.js'
import { useFeedRealtime } from '@/composables/feed/useFeedRealtime.js'
import UserName from '@/components/players/UserName.vue'
const props = defineProps({ modelValue: Boolean, postId: { type: Number, required: true } })
const emit = defineEmits(['update:modelValue'])
const dialog = useTemplateRef('dialog'), people = ref([]), page = ref(0), more = ref(false), loading = ref(false), error = ref(''), total = ref(0)
let revision = 0
function close() { emit('update:modelValue', false) }
async function load(reset = false) {
  if (loading.value && !reset) return
  const ticket = reset ? ++revision : revision
  if (reset) { people.value = []; page.value = 0; more.value = false; total.value = 0 }
  loading.value = true; error.value = ''
  try {
    const result = await feedApi.likes(props.postId, page.value + 1)
    if (ticket !== revision) return
    people.value.push(...result.data.filter(p => !people.value.some(existing => existing.id === p.id)))
    page.value = result.current_page; more.value = result.current_page < result.last_page; total.value = result.total
  } catch (e) { if (ticket === revision) error.value = e.message || 'Не удалось загрузить лайки.' }
  finally { if (ticket === revision) loading.value = false }
}
watch(() => [props.modelValue, props.postId], async () => {
  if (props.modelValue) { await nextTick(); if (!props.modelValue || !dialog.value) return; if (!dialog.value.open) dialog.value.showModal(); void load(true) }
  else { revision++; loading.value = false; dialog.value?.close() }
}, { immediate: true })
useFeedRealtime(events => { if (props.modelValue && events.some(e => e.kind === 'catchup' || (e.post_id === props.postId && e.kind === 'reaction'))) void load(true) })
onBeforeUnmount(() => { revision++; dialog.value?.close() })
</script>
<template>
  <Teleport to="body"><dialog ref="dialog" class="feed-likes-dialog" :aria-labelledby="`feed-likes-title-${postId}`" @cancel.prevent="close" @click="($event.target === dialog) && close()" @close="close">
    <header><h2 :id="`feed-likes-title-${postId}`">Понравилось<span v-if="total"> · {{ total }}</span></h2><button type="button" aria-label="Закрыть список лайков" @click="close">×</button></header>
    <div class="feed-likes-dialog__body"><RouterLink v-for="person in people" :key="person.id" :to="`/user/${person.username}`" @click="close"><span class="feed-likes-dialog__avatar"><img v-if="person.avatar_url" :src="person.avatar_url" alt="" loading="lazy"><span v-else>{{ person.username.charAt(0) }}</span></span><UserName :user="person" compact/><span aria-hidden="true">↗</span></RouterLink><p v-if="loading" role="status">Загрузка…</p><p v-else-if="!people.length && !error">Лайков пока нет.</p><div v-if="error" role="alert"><p>{{ error }}</p><button type="button" @click="load()">Попробовать ещё раз</button></div><button v-if="more" class="feed-likes-dialog__more" type="button" :disabled="loading" @click="load()">Показать ещё</button></div>
  </dialog></Teleport>
</template>
<style src="./FeedLikesDialog.css"></style>
