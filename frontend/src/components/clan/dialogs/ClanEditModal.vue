<script setup>
import { highlightColor, highlightEffect, DEFAULT_HIGHLIGHT_EFFECT } from '@/data/clan/clanHighlight.js'
import ClanHighlightStylePicker from '@/components/clan/dialogs/ClanHighlightStylePicker.vue'
import { confirm as confirmDialog } from '@/utils/dialog.js'
import { computed, ref, onUnmounted } from 'vue'
import ClanStudioShell from './ClanStudioShell.vue'
import ClanCoutureDecor from '@/components/clan/ClanCoutureDecor.vue'
import { clansApi } from '@/services/clan/clans.js'

const props = defineProps({
  clan: { type: Object, required: true },
  // Купленное оформление подсветки: цвета и эффекты из магазина
  highlightStyles: {
    type: Object,
    default: () => ({ colors: [], effects: [] }),
  },
})

const emit = defineEmits(['close', 'updated'])

const tab=ref('identity')
const errors=ref({})
const loading = ref(false)
const error = ref('')

const form = ref({
  name: props.clan.name,
  tag: props.clan.tag,
  description: props.clan.description || '',
  banner_color: props.clan.banner_color || '#7c3aed',
  is_open: props.clan.is_open,
  entry_fee: props.clan.entry_fee ?? 0,
  socials: {
    discord: props.clan.socials?.discord || '',
    telegram: props.clan.socials?.telegram || '',
    youtube: props.clan.socials?.youtube || '',
    vk: props.clan.socials?.vk || '',
    website: props.clan.socials?.website || '',
  },
})

const avatarFile = ref(null)
const avatarPreview = ref(props.clan.avatar_url)
const coverFile = ref(null)
const coverPreview = ref(props.clan.cover_url)

const styleLabel = computed(() => {
  if (!props.clan?.is_highlighted) return ''

  const color = props.clan.highlight_color
      ? highlightColor(props.clan.highlight_color).name
      : null

  const effectKey = props.clan.highlight_effect ?? DEFAULT_HIGHLIGHT_EFFECT

  const effect = effectKey === DEFAULT_HIGHLIGHT_EFFECT
      ? null
      : highlightEffect(effectKey).name

  return [color, effect].filter(Boolean).join(' · ')
})

function formatUntil(value) {
  if (!value) return ''

  return new Date(value).toLocaleDateString('ru-RU', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  })
}

function onAvatarChange(e) {
  const file = e.target.files[0]
  if (!file) return

  avatarFile.value = file
  revoke(avatarPreview.value)
  avatarPreview.value = URL.createObjectURL(file)
}

function onCoverChange(e) {
  const file = e.target.files[0]
  if (!file) return

  coverFile.value = file
  revoke(coverPreview.value)
  coverPreview.value = URL.createObjectURL(file)
}

function revoke(value){if(value?.startsWith('blob:'))URL.revokeObjectURL(value)}
onUnmounted(()=>{revoke(avatarPreview.value);revoke(coverPreview.value)})
async function removeImage(kind){
 if(!await confirmDialog(kind==='avatar'?'Удалить аватар клана?':'Удалить загруженную обложку?'))return
 loading.value=true;error.value=''
 try{
  if(kind==='avatar'){await clansApi.removeAvatar(props.clan.id);revoke(avatarPreview.value);avatarFile.value=null;avatarPreview.value=null}
  else{await clansApi.removeCover(props.clan.id);revoke(coverPreview.value);coverFile.value=null;coverPreview.value=null}
  emit('updated')
 }catch(e){error.value=e.message||'Не удалось удалить изображение.'}finally{loading.value=false}
}
async function submit() {
  loading.value = true
  error.value = ''
  errors.value = {}

  try {
    const payload = { ...form.value }

    if (avatarFile.value) {
      payload.avatar = avatarFile.value
    }

    if (coverFile.value) {
      payload.cover = coverFile.value
    }

    await clansApi.update(props.clan.id, payload)

    emit('updated')
    emit('close')
  } catch (e) {
    errors.value=e.errors??{}
    error.value = e.message || 'Ошибка сохранения'
  } finally {
    loading.value = false
  }
}

const colorPresets = [
  '#7c3aed',
  '#8b5cf6',
  '#06b6d4',
  '#22c55e',
  '#f97316',
  '#ef4444',
  '#facc15',
  '#ec4899',
]
</script>

<template>
 <ClanStudioShell title="Настройки клана" subtitle="Информация, изображения и правила вступления — в одном месте." :busy="loading" @close="emit('close')">
  <template #preview><div class="studio-preview-label">ПРЕДПРОСМОТР</div><div class="studio-preview-card" :style="{'--clan-color':form.banner_color,background:form.banner_color+'22'}"><ClanCoutureDecor :cosmetics="clan.style?.cosmetics"/><img v-if="coverPreview&&!clan.style?.cosmetics?.banner" :src="coverPreview" alt="" class="studio-cover-preview"/><div class="studio-preview-avatar" :style="{borderColor:form.banner_color}"><img v-if="avatarPreview" :src="avatarPreview" alt="Аватар клана"/><span v-else>{{ form.tag?.slice(0,2)||'К' }}</span></div><small>[{{ form.tag||'TAG' }}]</small><strong>{{ form.name||'Название клана' }}</strong><p>{{ form.description||'Здесь появится описание вашего клана.' }}</p></div><div class="studio-summary"><div><span>Вступление</span><b>{{ form.is_open?'По заявке':'Закрыто' }}</b></div><div><span>Вступительный взнос</span><b>{{ Number(form.entry_fee||0).toLocaleString('ru-RU') }} ApexCoin</b></div></div><p class="studio-hint">Премиальные обложки, анимации герба и отделка находятся в мастерской клана.</p></template>
  <nav class="studio-tabs" aria-label="Раздел настроек"><button v-for="[key,label] in [['identity','Основное'],['images','Изображения'],['socials','Ссылки'],['entry','Вступление'],['highlight','Подсветка']]" :key="key" type="button" :aria-selected="tab===key" @click="tab=key">{{ label }}</button></nav>
  <form id="clan-edit-form" @submit.prevent="submit"><fieldset :disabled="loading" class="studio-fieldset">
   <template v-if="tab==='identity'"><div class="studio-two"><label class="studio-field">Название<input v-model="form.name" required maxlength="32"/><small v-if="errors.name" class="studio-field-error">{{ errors.name[0] }}</small></label><label class="studio-field">Тег<input v-model="form.tag" required maxlength="8" @input="form.tag=form.tag.toUpperCase()"/><small v-if="errors.tag" class="studio-field-error">{{ errors.tag[0] }}</small></label></div><label class="studio-field">Описание<textarea v-model="form.description" maxlength="1000" rows="4"/><small>{{ form.description.length }} / 1000</small></label><div class="studio-field"><span>Акцент клана</span><div class="studio-inline"><button v-for="color in colorPresets" :key="color" type="button" class="studio-swatch" :style="{background:color}" :aria-label="color" :aria-pressed="form.banner_color===color" @click="form.banner_color=color"/><input v-model="form.banner_color" type="color" aria-label="Свой цвет"/></div></div></template>
   <template v-else-if="tab==='images'"><label class="studio-field studio-upload">Аватар<input type="file" accept="image/jpeg,image/png,image/webp,image/gif" @change="onAvatarChange"/><small>Квадратное изображение будет смотреться лучше всего.</small><button v-if="avatarPreview" type="button" class="studio-btn studio-btn--quiet" @click="removeImage('avatar')">Удалить аватар</button></label><label class="studio-field studio-upload">Своя обложка<input type="file" accept="image/jpeg,image/png,image/webp,image/gif" @change="onCoverChange"/><img v-if="coverPreview" :src="coverPreview" alt="Своя обложка"/><small v-if="clan.style?.cosmetics?.banner">Сейчас выбрана премиальная обложка. Отключите её в мастерской, чтобы показать загруженную.</small><button v-if="coverPreview" type="button" class="studio-btn studio-btn--quiet" @click="removeImage('cover')">Удалить обложку</button></label></template>
   <template v-else-if="tab==='socials'"><label v-for="[key,label] in [['discord','Discord'],['telegram','Telegram'],['youtube','YouTube'],['vk','ВКонтакте'],['website','Сайт']]" :key="key" class="studio-field">{{ label }}<input v-model="form.socials[key]" :type="key==='website'?'url':'text'" placeholder="Ссылка или контакт"/><small v-if="errors['socials.'+key]" class="studio-field-error">{{ errors['socials.'+key][0] }}</small></label></template>
   <template v-else-if="tab==='entry'"><label class="studio-inline studio-hint"><input v-model="form.is_open" type="checkbox"/>Принимать заявки на вступление</label><label class="studio-field">Вступительный взнос, ApexCoin<input v-model.number="form.entry_fee" type="number" min="0" max="100000"/><small>0 — без взноса. Взнос поступает в казну клана.</small></label></template>
   <template v-else><p class="studio-hint">{{ clan.is_highlighted?'Подсветка активна'+(clan.highlight_until?' до '+formatUntil(clan.highlight_until):''):'Здесь можно применить цвета и эффекты подсветки из магазина.' }}</p><ClanHighlightStylePicker :clan="clan" :styles="highlightStyles" @updated="emit('updated')"/></template>
  </fieldset></form><div v-if="error" class="studio-error" role="alert">{{ error }}<div v-for="(messages,key) in errors" :key="key">{{ messages[0] }}</div></div>
  <template #footer><span class="studio-hint">Удаление изображений применяется сразу.</span><button type="button" class="studio-btn studio-btn--quiet" :disabled="loading" @click="emit('close')">Закрыть</button><button type="submit" form="clan-edit-form" class="studio-btn" :disabled="loading">{{ loading?'Сохраняем…':'Сохранить изменения' }}</button></template>
 </ClanStudioShell>
</template>
