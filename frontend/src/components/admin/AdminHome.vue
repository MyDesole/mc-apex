<script setup>
import LauncherDownloadStats from './LauncherDownloadStats.vue'
import { onMounted, ref } from 'vue'
import { adminApi } from '@/services/core/admin.js'

const clientPublic = import.meta.env.VITE_APEX_CLIENT_PUBLIC === 'true'
const settings = ref(null)
const loading = ref(true)
const saving = ref(false)
const saved = ref(false)
const error = ref('')
const tab = ref('hero')

async function load() {
  loading.value = true
  error.value = ''
  try {
    settings.value = await adminApi.siteSettings()
  } catch (e) {
    error.value = e.message || 'Не удалось загрузить настройки'
  } finally {
    loading.value = false
  }
}

async function save() {
  saving.value = true
  saved.value = false
  error.value = ''
  try {
    await adminApi.updateSiteSettings(settings.value)
    saved.value = true
    window.dispatchEvent(new Event('apex:site-settings-updated'))
    setTimeout(() => saved.value = false, 2000)
  } catch (e) {
    error.value = Object.values(e.errors || {}).flat()[0] || e.message || 'Не удалось сохранить настройки'
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <p v-if="error" role="alert" class="settings-error">{{ error }} <button v-if="!settings" type="button" @click="load">Повторить</button></p>
  <div v-if="loading" class="empty">Загрузка...</div>

  <div v-else-if="settings" class="home-editor">
    <div class="head">
      <h2>Настройки главной</h2>
      <button v-if="tab !== 'launcher'" class="btn-save" :disabled="saving" @click="save">
        {{ saving ? 'Сохранение...' : saved ? '✓ Сохранено' : 'Сохранить' }}
      </button>
    </div>

    <nav class="tabs">
      <button v-if="clientPublic" :class="{ active: tab === 'launcher' }" @click="tab = 'launcher'">Лаунчер</button>
      <button :class="{ active: tab === 'hero' }" @click="tab = 'hero'">Hero</button>
      <button :class="{ active: tab === 'socials' }" @click="tab = 'socials'">Соцсети</button>
      <button :class="{ active: tab === 'footer' }" @click="tab = 'footer'">Футер</button>
      <button :class="{ active: tab === 'rating' }" @click="tab = 'rating'">Очки рейтинга</button>
      <button :class="{ active: tab === 'quick-actions' }" @click="tab = 'quick-actions'">Быстрые действия</button>
    </nav>

    <LauncherDownloadStats v-if="clientPublic && tab === 'launcher'" />
    <div v-if="tab === 'quick-actions'" class="section">
      <h3>Кнопка ивента в виджете</h3>
      <p class="hint">Кнопка выделяется золотым цветом. Можно изменить название, описание и страницу ивента или скрыть её.</p>
      <label class="event-toggle"><input v-model="settings.quick_actions.quick_event_enabled" type="checkbox"> Показывать кнопку ивента</label>
      <div class="field"><label for="quick-event-title">Название ивента</label><input id="quick-event-title" v-model="settings.quick_actions.quick_event_title" maxlength="60" type="text"></div>
      <div class="field"><label for="quick-event-path">Страница на сайте</label><input id="quick-event-path" v-model="settings.quick_actions.quick_event_path" maxlength="250" placeholder="/winter" type="text"></div>
      <div class="field"><label for="quick-event-description">Подпись (необязательно)</label><input id="quick-event-description" v-model="settings.quick_actions.quick_event_description" maxlength="160" type="text"></div>
    </div>
    <!-- HERO -->
    <div v-if="tab === 'hero'" class="section">
      <div class="field">
        <label>Заголовок</label>
        <input v-model="settings.hero.hero_title" type="text" />
      </div>
      <div class="field">
        <label>Подзаголовок</label>
        <input v-model="settings.hero.hero_subtitle" type="text" />
      </div>
      <div class="field">
        <label>Бейдж (сверху)</label>
        <input v-model="settings.hero.hero_badge" type="text" placeholder="Season 1 · Live" />
      </div>

      <div class="row">
        <div class="field">
          <label>Кнопка 1 — текст</label>
          <input v-model="settings.hero.hero_primary_text" type="text" />
        </div>
        <div class="field">
          <label>Кнопка 1 — ссылка</label>
          <input v-model="settings.hero.hero_primary_url" type="text" />
        </div>
      </div>

      <div class="row">
        <div class="field">
          <label>Кнопка 2 — текст</label>
          <input v-model="settings.hero.hero_secondary_text" type="text" />
        </div>
        <div class="field">
          <label>Кнопка 2 — ссылка</label>
          <input v-model="settings.hero.hero_secondary_url" type="text" />
        </div>
      </div>
    </div>

    <!-- SOCIALS -->
    <div v-else-if="tab === 'socials'" class="section">
      <div class="field">
        <label>Discord</label>
        <input v-model="settings.socials.social_discord" type="text" placeholder="https://discord.gg/..." />
      </div>
      <div class="field">
        <label>Telegram</label>
        <input v-model="settings.socials.social_telegram" type="text" placeholder="https://t.me/..." />
      </div>
      <div class="field">
        <label>YouTube</label>
        <input v-model="settings.socials.social_youtube" type="text" placeholder="https://youtube.com/@..." />
      </div>
      <div class="field">
        <label>VK</label>
        <input v-model="settings.socials.social_vk" type="text" placeholder="https://vk.com/..." />
      </div>
      <div class="field">
        <label>Twitch</label>
        <input v-model="settings.socials.social_twitch" type="text" placeholder="https://twitch.tv/..." />
      </div>
      <div class="field">
        <label>Twitter / X</label>
        <input v-model="settings.socials.social_twitter" type="text" placeholder="https://x.com/..." />
      </div>
    </div>

    <!-- FOOTER -->
    <div v-else-if="tab === 'footer'" class="section">
      <div class="field">
        <label>Текст футера</label>
        <input v-model="settings.footer.footer_text" type="text" />
      </div>
    </div>

    <!-- ОЧКИ РЕЙТИНГА -->
    <div v-else-if="tab === 'rating'" class="section">
      <p class="hint">
        Очки игрока = среднее тиров (PvP + BedWars + бридж) / 3 + очки ниже
        + очки за выигранные турниры (задаются в каждом турнире).
        Сила клана — половина очков каждого участника. После сохранения
        очки всех игроков пересчитаются.
      </p>
      <div class="row">
        <div class="field">
          <label>Победа в матче турнира</label>
          <input v-model.number="settings.rating.rating_match_win" type="number" min="0" max="1000" />
        </div>
        <div class="field">
          <label>Участие в клан-варе</label>
          <input v-model.number="settings.rating.rating_war_participation" type="number" min="0" max="1000" />
        </div>
        <div class="field">
          <label>Победа в клан-варе (сверху)</label>
          <input v-model.number="settings.rating.rating_war_win" type="number" min="0" max="1000" />
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
@import "@/components/admin/AdminHome.css";
.event-toggle{display:flex;align-items:center;gap:8px;margin-bottom:16px;font-size:14px}.settings-error{color:#f5a6ac}


.hint {
  margin: 0 0 16px;
  color: var(--text-muted);
  font-size: 13px;
  line-height: 1.5;
}
</style>
