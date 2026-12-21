<script setup>
import { ref } from 'vue'
import { feedApi } from '@/services/feed/feed.js'
import LinkifiedText from '@/components/core/LinkifiedText.vue'
import UserName from '@/components/players/UserName.vue'
const props = defineProps({ comment: { type: Object, required: true }, canReply: Boolean, busy: Boolean })
const emit = defineEmits(['reply', 'remove', 'updated'])
const editing = ref(false), draft = ref(''), saving = ref(false), error = ref('')
function startEdit() { draft.value = props.comment.body; editing.value = true; error.value = '' }
async function saveEdit() {
  if (saving.value || !draft.value.trim()) return
  saving.value = true; error.value = ''
  try { const data = await feedApi.updateComment(props.comment.id, draft.value.trim()); emit('updated', data.comment); editing.value = false }
  catch (e) { error.value = Object.values(e.errors || {}).flat()[0] || e.message }
  finally { saving.value = false }
}
const when = value => new Date(value).toLocaleString('ru-RU', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })
</script>
<template>
  <div class="feed-comment">
    <RouterLink class="feed-comment__avatar" :to="`/user/${comment.author.username}`" tabindex="-1"><img v-if="comment.author.avatar_url" :src="comment.author.avatar_url" alt="" loading="lazy"><span v-else>{{ comment.author.username.charAt(0) }}</span></RouterLink>
    <div class="feed-comment__body"><RouterLink class="feed-comment__name" :to="`/user/${comment.author.username}`"><UserName :user="comment.author" compact /></RouterLink>
      <p v-if="!editing"><RouterLink v-if="comment.reply_to" class="feed-comment__mention" :to="`/user/${comment.reply_to.username}`">{{ comment.reply_to.username }}, </RouterLink><LinkifiedText :text="comment.body" /></p>
      <form v-else class="feed-comment-edit" @submit.prevent="saveEdit"><label :for="`comment-edit-${comment.id}`">Редактирование комментария</label><textarea :id="`comment-edit-${comment.id}`" v-model="draft" maxlength="2000" rows="3" :disabled="saving"></textarea><div><button type="button" :disabled="saving" @click="editing = false">Отмена</button><button type="submit" :disabled="saving || !draft.trim()">{{ saving ? 'Сохраняем…' : 'Сохранить' }}</button></div><p v-if="error" role="alert">{{ error }}</p></form>
      <footer><time :datetime="comment.created_at">{{ when(comment.created_at) }}</time><span v-if="comment.edited_at" :title="when(comment.edited_at)">изменено</span><button v-if="comment.can_edit && !editing" type="button" :disabled="busy" @click="startEdit">Изменить</button><button v-if="canReply" type="button" @click="$emit('reply', comment)">Ответить</button><button v-if="comment.can_delete" type="button" :disabled="busy" aria-label="Удалить комментарий" @click="$emit('remove', comment)">Удалить</button></footer>
      <slot />
    </div>
  </div>
</template>
<style scoped>
.feed-comment{display:flex;gap:10px;padding:12px 0;min-width:0}.feed-comment__avatar{width:32px;height:32px;border-radius:50%;background:#302d37;color:#c5b5d8;display:grid;place-items:center;flex-shrink:0;text-decoration:none;font-size:13px;font-weight:600;overflow:hidden}.feed-comment__avatar img{width:100%;height:100%;object-fit:cover}.feed-comment__body{flex:1;min-width:0}.feed-comment__name{font-size:13px;font-weight:600;text-decoration:none;color:#c5b2df}.feed-comment p{font-size:14px;line-height:1.55;white-space:pre-wrap;overflow-wrap:anywhere;margin:4px 0 6px;color:#dddbe3}.feed-comment footer{display:flex;gap:14px;align-items:center;flex-wrap:wrap;font-size:11px;color:#8f8b9b}.feed-comment footer button{font:inherit;border:0;background:transparent;padding:0;color:#a89aba;cursor:pointer}.feed-comment footer button:last-child{margin-left:auto}.feed-comment__mention{color:#b3a0cd;text-decoration:none}.feed-comment :is(a,button):focus-visible{outline:2px solid #bba1dd;outline-offset:3px}
.feed-comment__avatar{position:relative;aspect-ratio:1;min-width:0;min-height:0}.feed-comment__avatar img{position:absolute;inset:0;display:block;width:100%;height:100%;max-width:none;object-fit:cover;border-radius:50%}
.feed-comment-edit{display:grid;gap:8px;margin:8px 0}.feed-comment-edit label{font-size:12px;color:#aaa1b7}.feed-comment-edit textarea{box-sizing:border-box;width:100%;padding:10px;border:1px solid #44384e;border-radius:7px;background:#100e15;color:#eee;font:inherit;resize:vertical}.feed-comment-edit>div{display:flex;justify-content:flex-end;gap:8px}.feed-comment-edit button{border:1px solid #493957;border-radius:6px;padding:6px 12px;background:transparent;color:#d4c6e4;font:inherit;font-size:12px;cursor:pointer}.feed-comment-edit button[type=submit]{background:#6e5188;color:#fff}
</style>
