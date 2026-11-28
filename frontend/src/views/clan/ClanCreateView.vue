<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/core/auth.js'
import { clansApi } from '@/services/clan/clans.js'
import ClanStudioShell from '@/components/clan/dialogs/ClanStudioShell.vue'
import { clanLink } from '@/utils/links.js'

const router = useRouter()
const auth=useAuthStore()

const form = ref({
  name: '',
  tag: '',
  description: '',
  banner_color: '#7c3aed',
  is_open: true,
})

const loading = ref(false)
const errors = ref({})
const generalError = ref('')

const balance=computed(()=>Number(auth.user?.apex_coins??0))
const previewLetter = computed(() => {
  return form.value.tag?.charAt(0)?.toUpperCase() || 'C'
})

async function submit() {
  loading.value = true
  errors.value = {}
  generalError.value = ''

  try {
    const data = await clansApi.create({
      name: form.value.name.trim(),
      tag: form.value.tag.trim().toUpperCase(),
      description: form.value.description.trim() || null,
      banner_color: form.value.banner_color,
      is_open: form.value.is_open,
    })

    await auth.fetchMe()
    router.push(clanLink(data.clan))
  } catch (e) {
    if (e.status === 422 && e.errors) {
      errors.value = e.errors
    } else {
      generalError.value = e.message || 'Не удалось создать клан'
    }
  } finally {
    loading.value = false
  }
}

const colorPresets = [
  '#7c3aed', '#8b5cf6', '#06b6d4', '#22c55e',
  '#f97316', '#ef4444', '#facc15', '#ec4899',
]
</script>

<template>
 <ClanStudioShell :dialog="false" title="Создать клан" subtitle="Соберите команду. Придумайте имя, тег и выберите свой цвет." :busy="loading" @close="router.back()">
  <template #preview><div class="studio-preview-label">ВАШ БУДУЩИЙ КЛАН</div><div class="studio-preview-card" :style="{background:`radial-gradient(at 90% 0%,${form.banner_color}55,transparent 80%),#171522`}"><div class="studio-preview-avatar" :style="{borderColor:form.banner_color}">{{ previewLetter }}</div><small>[{{ form.tag||'TAG' }}]</small><strong>{{ form.name||'Название клана' }}</strong><p>{{ form.description||'Ваша команда начинается здесь.' }}</p></div><div class="studio-summary"><div><span>Создание клана</span><b>20 000 ApexCoin</b></div><div><span>Ваш баланс</span><b>{{ balance.toLocaleString('ru-RU') }} ApexCoin</b></div></div><p class="studio-hint">Отмечайтесь в клане хотя бы раз в неделю. После недели без отметок клан замерзает, разморозка стоит 10 000 ApexCoin.</p></template>
  <form id="clan-create-form" @submit.prevent="submit"><fieldset class="studio-fieldset" :disabled="loading"><div class="studio-two"><label class="studio-field">Название клана<input v-model="form.name" required minlength="3" maxlength="32" placeholder="Название вашей команды"/><small v-if="errors.name" class="studio-field-error">{{ errors.name[0] }}</small></label><label class="studio-field">Тег<input v-model="form.tag" required minlength="2" maxlength="8" placeholder="APX" @input="form.tag=form.tag.toUpperCase()"/><small>2–8 символов рядом с никами участников.</small><small v-if="errors.tag" class="studio-field-error">{{ errors.tag[0] }}</small></label></div><label class="studio-field">Описание<textarea v-model="form.description" maxlength="1000" rows="4" placeholder="Каких игроков ищете и во что играете?"/><small>{{ form.description.length }} / 1000</small></label><div class="studio-field"><span>Акцентный цвет</span><div class="studio-inline"><button v-for="color in colorPresets" :key="color" type="button" class="studio-swatch" :aria-label="color" :aria-pressed="form.banner_color===color" :style="{background:color}" @click="form.banner_color=color"/><input v-model="form.banner_color" type="color" aria-label="Свой цвет"/></div></div><label class="studio-inline studio-hint"><input v-model="form.is_open" type="checkbox"/>Принимать заявки на вступление</label><p class="studio-hint">После создания появится мастерская: герб, девиз, обложки и анимации. Их можно выбрать позднее.</p></fieldset></form><div v-if="generalError||Object.keys(errors).length" class="studio-error" role="alert">{{ generalError }}<div v-for="(messages,key) in errors" :key="key">{{ messages[0] }}</div></div>
  <template #footer><span class="studio-hint">{{ balance<20000?'Для создания нужно ещё '+(20000-balance).toLocaleString('ru-RU')+' ApexCoin.':'20 000 ApexCoin спишутся после создания.' }}</span><button type="button" class="studio-btn studio-btn--quiet" :disabled="loading" @click="router.back()">Отмена</button><button type="submit" form="clan-create-form" class="studio-btn" :disabled="loading||!form.name.trim()||!form.tag.trim()||balance<20000">{{ loading?'Создаём…':'Создать клан · 20 000' }}</button></template>
 </ClanStudioShell>
</template>
