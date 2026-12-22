<script setup>
import { computed, nextTick, onUnmounted, ref, useTemplateRef, watch } from 'vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { feedComposer } from '@/composables/feed/useFeedComposer.js'
import { feedApi } from '@/services/feed/feed.js'
import FeedPostContent from './FeedPostContent.vue'

const auth = useAuthStore(), dialog = useTemplateRef('dialog')
const body = ref(''), identity = ref('personal'), clans = ref([]), file = ref(null), preview = ref(null)
const error = ref(''), loading = ref(false), publishing = ref(false)
const source = computed(() => feedComposer.source?.is_repost ? feedComposer.source.original : feedComposer.source)
const draftAttachment = computed(() => file.value ? { url: preview.value, name: file.value.name, size: file.value.size, kind: file.value.type.startsWith('image/') ? 'image' : (file.value.type.startsWith('video/') || file.value.type === 'application/mp4') ? 'video' : 'file' } : null)
function clearFile() { if (preview.value) URL.revokeObjectURL(preview.value); preview.value = null; file.value = null }
const dropActive = ref(false), fileInput = useTemplateRef('fileInput')
let dragDepth = 0
const fileSize = computed(() => file.value ? `${(file.value.size / 1048576).toFixed(1)} МБ` : '')
function acceptFiles(files) {
  error.value = ''
  if (loading.value || publishing.value || feedComposer.source) return
  if (files.length > 1) { error.value = 'К одному посту можно прикрепить только один файл.'; return }
  const selected = files[0]
  if (!selected) return
  if (selected.size > 20 * 1024 * 1024) { error.value = 'Вложение должно быть не больше 20 МБ.'; return }
  if (!['image/jpeg','image/png','image/webp','image/gif','video/mp4','application/mp4','video/webm','application/pdf','text/plain','application/zip','application/x-zip-compressed'].includes(selected.type)) { error.value = 'Поддерживаются JPG, PNG, GIF, WebP, MP4, WebM, PDF, TXT и ZIP.'; return }
  clearFile(); file.value = selected; preview.value = URL.createObjectURL(selected)
}
function selectFile(event) { acceptFiles([...event.target.files ?? []]); event.target.value = '' }
function dragEnter(event) { if (event.dataTransfer?.types?.includes('Files') && !feedComposer.source) { dragDepth++; dropActive.value = true } }
function dragLeave() { if (--dragDepth <= 0) { dragDepth = 0; dropActive.value = false } }
function dropFile(event) { dragDepth = 0; dropActive.value = false; acceptFiles([...event.dataTransfer?.files ?? []]) }
function pasteFile(event) { const files = [...event.clipboardData?.files ?? []]; if (files.length) { event.preventDefault(); acceptFiles(files) } }
function close() { if (publishing.value) return; clearFile(); dropActive.value = false; dragDepth = 0; feedComposer.open = false; dialog.value?.close() }
watch(() => feedComposer.session, async () => {
  const session = feedComposer.session, account = auth.user?.id
  if (!account) { feedComposer.open = false; return }
  body.value = ''; error.value = ''; clans.value = []; clearFile(); identity.value = 'personal'; loading.value = true
  await nextTick(); dialog.value?.showModal()
  try {
    const data = await feedApi.publishers()
    if (session !== feedComposer.session || account !== auth.user?.id || !feedComposer.open) return
    clans.value = data.clans ?? []
    if (feedComposer.clanId && clans.value.some(c => c.id === feedComposer.clanId)) identity.value = String(feedComposer.clanId)
  } catch (e) { if (session === feedComposer.session && account === auth.user?.id) error.value = e.message || 'Не удалось загрузить доступные страницы.' }
  finally { if (session === feedComposer.session) loading.value = false }
})
watch(() => auth.user?.id, () => { feedComposer.open = false; dialog.value?.close(); clearFile() })
async function publish() {
  if (publishing.value || loading.value || (!body.value.trim() && !file.value && !source.value)) return
  const account = auth.user?.id
  const data = new FormData()
  data.append('body', body.value.trim())
  if (identity.value !== 'personal') data.append('clan_id', identity.value)
  if (source.value) data.append('original_post_id', source.value.id)
  if (file.value) data.append('attachment', file.value)
  publishing.value = true; error.value = ''
  try {
    const result = await feedApi.create(data)
    if (account !== auth.user?.id) return
    window.dispatchEvent(new CustomEvent('apex:feed-published', { detail: result.post }))
    feedComposer.open = false; dialog.value?.close(); clearFile()
  } catch (e) { if (account === auth.user?.id) error.value = Object.values(e.errors || {}).flat()[0] || e.message || 'Не удалось опубликовать пост.' }
  finally { publishing.value = false }
}
onUnmounted(clearFile)
</script>
<template>
  <Teleport to="body"><dialog ref="dialog" class="feed-composer" aria-labelledby="feed-composer-title" :class="{ 'is-dragging': dropActive }" @cancel.prevent="close" @dragenter.prevent="dragEnter" @dragover.prevent @dragleave.prevent="dragLeave" @drop.prevent="dropFile">
    <header><h2 id="feed-composer-title">{{ feedComposer.source ? 'Репост' : 'Новый пост' }}</h2><button type="button" aria-label="Закрыть редактор поста" :disabled="publishing" @click="close">×</button></header>
    <form @submit.prevent="publish"><fieldset :disabled="loading || publishing">
      <label for="feed-identity">Опубликовать от имени</label><select id="feed-identity" v-model="identity"><option value="personal">{{ auth.user?.username }} · личная страница</option><option v-for="clan in clans" :key="clan.id" :value="String(clan.id)">[{{ clan.tag }}] {{ clan.name }}</option></select>
      <label for="feed-body">{{ feedComposer.source ? 'Добавить комментарий' : 'Текст поста' }}</label><textarea id="feed-body" v-model="body" rows="5" maxlength="5000" placeholder="Чем поделишься? Можно просто прикрепить фото или видео." @paste="pasteFile"></textarea>
      <div v-if="draftAttachment" class="feed-composer__preview"><FeedPostContent :post="{ attachment: draftAttachment }"/><div class="feed-composer__file-info"><span><strong>{{ file.name }}</strong><small>{{ fileSize }}</small></span><button class="feed-composer__remove" type="button" aria-label="Убрать вложение" @click="clearFile">×</button></div></div>
      <FeedPostContent v-if="source" :post="source" quoted />
      <button v-if="!feedComposer.source" type="button" class="feed-composer__dropzone" :class="{ 'is-active': dropActive }" @click="fileInput?.click()"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 15v4a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-4M12 16V3m-5 5 5-5 5 5"/></svg><span><strong>{{ dropActive ? 'Отпусти файл здесь' : file ? 'Перетащи другой файл или выбери' : 'Перетащи файл сюда' }}</strong><small>{{ file ? 'Текущее вложение будет заменено' : 'или нажми, чтобы выбрать · до 20 МБ' }}</small></span></button>
      <input v-if="!feedComposer.source" ref="fileInput" class="feed-composer__file-input" type="file" tabindex="-1" aria-label="Выбрать вложение" accept="image/jpeg,image/png,image/webp,image/gif,video/mp4,video/webm,application/pdf,text/plain,application/zip" @change="selectFile">
      <p class="feed-composer__hint">Фото, MP4 / WebM, PDF, TXT или ZIP. Один файл на пост.</p><p v-if="auth.user && !auth.user.is_verified" class="feed-composer__hint">Без верификации — до 3 публикаций за час, включая репосты и посты от клана.</p>
    </fieldset><p v-if="error" class="feed-error" role="alert">{{ error }}</p><footer><span>{{ body.length }} / 5000</span><button type="submit" :disabled="loading || publishing || (!body.trim() && !file && !source)">{{ publishing ? 'Публикуем…' : 'Опубликовать' }}</button></footer></form>
  </dialog></Teleport>
</template>
<style src="./FeedComposerDialog.css"></style>
