<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/core/auth.js'
import { clansApi } from '@/services/clan/clans.js'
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

const colorPresets = ['#7c3aed', '#6479b9', '#4f8c9d', '#748776', '#ac8667', '#ac6f80']
</script>

<template>
  <main class="clan-create">
    <RouterLink to="/clans" class="clan-create__back"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="m14 6-6 6 6 6"/></svg>Кланы</RouterLink>
    <h1>Создать клан</h1>
    <form class="clan-create__form" @submit.prevent="submit">
      <fieldset :disabled="loading">
        <div class="clan-create__identity">
          <label class="clan-create__field">Название<input v-model="form.name" required minlength="3" maxlength="32" autocomplete="off" placeholder="Название клана"/><small v-if="errors.name" class="clan-create__error">{{ errors.name[0] }}</small></label>
          <label class="clan-create__field">Тег<input v-model="form.tag" required minlength="2" maxlength="8" autocomplete="off" placeholder="APX" @input="form.tag=form.tag.toUpperCase()"/><small>2–8 символов</small><small v-if="errors.tag" class="clan-create__error">{{ errors.tag[0] }}</small></label>
        </div>
        <div v-if="form.name.trim()||form.tag.trim()" class="clan-create__preview" aria-label="Предпросмотр названия"><span :style="{color:form.banner_color}">[{{ form.tag.trim()||'TAG' }}]</span><strong>{{ form.name.trim()||'Название клана' }}</strong></div>
        <label class="clan-create__field">Описание <span class="clan-create__optional">Необязательно</span><textarea v-model="form.description" rows="3" maxlength="1000" placeholder="О клане и его участниках"/></label>
        <div class="clan-create__field"><span>Цвет клана</span><div class="clan-create__colors"><button v-for="color in colorPresets" :key="color" type="button" :style="{background:color}" :aria-label="color" :aria-pressed="form.banner_color===color" @click="form.banner_color=color"><svg v-if="form.banner_color===color" viewBox="0 0 24 24" aria-hidden="true"><path d="m6 12 4 4 8-8"/></svg></button><label class="clan-create__custom"><input v-model="form.banner_color" type="color" aria-label="Выбрать другой цвет"/><span>Другой</span></label></div></div>
        <label class="clan-create__check"><input v-model="form.is_open" type="checkbox"/>Принимать заявки на вступление</label>
      </fieldset>
      <div v-if="generalError||Object.keys(errors).length" class="clan-create__error" role="alert">{{ generalError }}<div v-for="(messages,key) in errors" :key="key">{{ messages[0] }}</div></div>
      <footer class="clan-create__footer"><span class="clan-create__price">20 000 <small>ApexCoin</small></span><button type="button" class="clan-create__cancel" :disabled="loading" @click="router.back()">Отмена</button><button type="submit" class="clan-create__submit" :disabled="loading||form.name.trim().length<3||form.tag.trim().length<2||balance<20000">{{ loading?'Создаём…':'Создать клан' }}</button></footer>
      <p v-if="balance<20000" class="clan-create__error" role="status">Не хватает {{ (20000-balance).toLocaleString('ru-RU') }} ApexCoin.</p>
    </form>
    <details class="clan-create__terms"><summary>Условия создания</summary><p>Стоимость создания — 20 000 ApexCoin с личного баланса. Если в клане неделю нет отметок, он замерзает. Разморозка стоит 10 000 ApexCoin.</p></details>
  </main>
</template>
<style scoped>
@import './ClanCreateView.css';
</style>
