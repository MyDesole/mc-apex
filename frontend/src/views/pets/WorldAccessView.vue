<script setup>
import '@/game/worldNavigation.css'
import { computed, defineAsyncComponent, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import {useAuthStore} from '@/stores/core/auth.js'
import WorldEditionPicker from './WorldEditionPicker.vue'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const preference = ref(null)
const settings = ref(null)
const key = computed(() => auth.user ? `apex.world.edition:${auth.user.id}` : null)
const ClassicWorld = defineAsyncComponent(() => import('./ClassicWorldView.vue'))
const BetaWorld = defineAsyncComponent(() => import('./WorldView.vue'))

watch(key, value => {
  settings.value?.close?.()
  preference.value = null
  if (!value) return
  try {
    const saved = localStorage.getItem(value)
    if (['classic', 'beta'].includes(saved)) preference.value = saved
  } catch {
    // The choice still works for the current visit when browser storage is disabled.
  }
}, { immediate: true })

async function choose(edition) {
  settings.value?.close?.()
  preference.value = edition
  try { localStorage.setItem(key.value, edition) } catch { /* use the current visit */ }
  if (edition === 'classic' && route.query.loc === 'quarter') {
    const query = { ...route.query }
    delete query.loc
    await router.replace({ query })
  }
}
</script>
<template>
 <div class="world-access">
   <template v-if="auth.user">
     <component v-if="preference" :is="preference === 'classic' ? ClassicWorld : BetaWorld">
       <template #settings>
         <button type="button" class="world-settings-trigger" @click="settings.showModal()">Настройки мира</button>
       </template>
     </component>
     <section v-else class="world-development" aria-labelledby="world-edition-title">
       <div class="world-development__card">
         <h1 id="world-edition-title">Выбери версию мира</h1>
         <p>Питомцы и вещи общие для обеих версий. Версию можно сменить в настройках мира.</p>
         <WorldEditionPicker @select="choose" />
       </div>
     </section>
     <Teleport to="body">
       <dialog ref="settings" class="world-settings" aria-labelledby="world-settings-title">
         <header><h2 id="world-settings-title">Настройки мира</h2><button type="button" autofocus @click="settings.close()">Закрыть</button></header>
         <WorldEditionPicker :selected="preference" @select="choose" />
       </dialog>
     </Teleport>
   </template>
   <section v-else class="world-development" aria-labelledby="world-development-title">
    <div class="world-development__card">
     <h1 id="world-development-title">Мир APEX</h1>
     <p>Войдите в аккаунт, чтобы открыть карту и играть со своими питомцами.</p>
     <RouterLink :to="{ name: 'login', query: { redirect: $route.fullPath } }">Войти <span aria-hidden="true">↗</span></RouterLink>
    </div>
   </section>
 </div>
</template>
<style scoped>
:global(html:has(.world-access > .world)) { overflow: hidden; }

.world-development{min-height:65dvh;display:grid;place-items:center;padding:48px 20px;background:radial-gradient(ellipse at 50% 40%,#7051ac12,transparent 65%)}
.world-development__card{width:min(100%,620px);padding:44px;border:1px solid #9a83c42b;border-radius:14px;background:#141321}
.world-development h1{font-size:clamp(30px,5vw,44px);line-height:1.15;letter-spacing:-1px;margin:0 0 14px;color:#f3f0fa}
.world-development p{font-size:15px;line-height:1.8;margin:0;color:#a7a3b7;max-width:430px}
.world-development a{display:inline-flex;align-items:center;gap:26px;margin-top:30px;padding:11px 16px;background:#a987e1;border:1px solid #c0a0ee;border-radius:6px;color:#181122;text-decoration:none;font-size:13px;font-weight:600}
.world-development a:hover{background:#bd9bea}.world-development a:focus-visible{outline:2px solid #dbc5ff;outline-offset:4px}
@media(max-width:600px){.world-development__card{padding:28px 24px}.world-development{padding:32px 16px}}

.world-development__card :deep(.edition-options) { margin-top:20px; }
.world-settings {
  color:#eee6d4; background:#202625; border:1px solid #676951; border-radius:8px;
  width:min(580px,calc(100% - 28px)); padding:16px; max-height:calc(100dvh - 28px);
}
.world-settings::backdrop { background:#0b100dbb; }
.world-settings header { display:flex; justify-content:space-between; align-items:center; gap:10px; margin-bottom:14px; }
.world-settings h2 { font-size:17px; margin:0; }
.world-settings header button, .world-settings-trigger {
  background:#30382f; color:#eee6d4; border:1px solid #676652; border-radius:4px;
  font:inherit; font-size:12px; padding:6px 9px; min-height:34px; cursor:pointer; white-space:nowrap;
}
.world-settings header button:hover, .world-settings-trigger:hover { border-color:#dfc087; }
@media(max-width:500px) { .world-settings-trigger { font-size:11px; padding:4px 6px; } }
</style>
